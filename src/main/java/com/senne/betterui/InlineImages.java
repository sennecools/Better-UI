package com.senne.betterui;

import com.senne.betterui.mixin.ChatComponentAccessor;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

/** Finds the images of chat messages and lays the chat out again once their sizes are known or the settings change. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class InlineImages {
    static final int MAX_PER_MESSAGE = 4;
    // More than the 100 messages the chat keeps can show.
    private static final int MAX_SLOTS = 512;
    private static final char FORMAT = ChatFormatting.PREFIX_CODE;
    private static final Slot LOADING = new Slot(null, true);
    private static final Slot FAILED = new Slot(null, false);
    private static final Map<String, Slot> SLOTS = new LinkedHashMap<>();
    private static boolean stale;
    private static ChatConfig.Values laidOut = ChatConfig.current();

    private InlineImages() {
    }

    record Size(int width, int height) {
    }

    /** The place of an image in the chat: its size once known, and whether it keeps the lines its placeholder took. */
    record Slot(@Nullable Size size, boolean reserved) {
        boolean failed() {
            return equals(FAILED);
        }

        List<InlineImageLine> lines(String url, int maxWidth, int lineHeight) {
            return reserved
                    ? InlineImageLine.reserved(url, size, maxWidth, lineHeight)
                    : InlineImageLine.lines(url, size, maxWidth, lineHeight);
        }
    }

    /** An image and what it takes the place of: a link that may be empty when it has to stay, and one space or -1. */
    record Image(String url, int start, int end, int space) {
        boolean replaces(int index) {
            return index >= start && index < end || index == space;
        }
    }

    static List<Image> find(Component message, String text, List<ChatLayout.Link> links) {
        List<Image> found = new ArrayList<>();
        BitSet clickable = new BitSet();
        int[] offset = {0};
        message.visit((style, part) -> {
            int start = offset[0];
            int end = start + part.length();
            offset[0] = end;
            ClickEvent click = style.getClickEvent();
            if (click != null && start < end) {
                clickable.set(start, end);
                if (click.getAction() == ClickEvent.Action.OPEN_URL && ChatUrls.image(click.getValue())) {
                    Image last = found.isEmpty() ? null : found.getLast();
                    boolean continues = last != null && last.end == start && last.url.equals(click.getValue());
                    found.add(new Image(click.getValue(), continues ? found.removeLast().start : start, end, -1));
                }
            }
            return Optional.empty();
        }, Style.EMPTY);
        for (ChatLayout.Link link : links) {
            String url = link.click().getValue();
            int clicked = clickable.nextSetBit(link.start());
            if (ChatUrls.image(url) && (clicked < 0 || clicked >= link.end())) {
                found.add(new Image(url, link.start(), link.end(), -1));
            }
        }
        found.sort(Comparator.comparingInt(Image::start));
        Set<String> urls = new HashSet<>();
        List<Image> images = new ArrayList<>();
        for (Image image : found) {
            if (urls.contains(image.url) || urls.size() < MAX_PER_MESSAGE) {
                urls.add(image.url);
                images.add(replacing(text, image));
            }
        }
        return images;
    }

    // Only a bare URL between spaces goes, so labels stay readable and no empty brackets are left behind.
    private static Image replacing(String text, Image image) {
        int before = image.start;
        while (before >= 2 && text.charAt(before - 2) == FORMAT) {
            before -= 2;
        }
        int after = image.end;
        while (after + 1 < text.length() && text.charAt(after) == FORMAT) {
            after += 2;
        }
        boolean alone = (before == 0 || Character.isWhitespace(text.charAt(before - 1)))
                && (after == text.length() || Character.isWhitespace(text.charAt(after)));
        if (!alone || !image.url.equals(ChatFormatting.stripFormatting(text.substring(image.start, image.end)))) {
            return new Image(image.url, image.start, image.start, -1);
        }
        boolean spaced = after < text.length() && text.charAt(after) == ' ';
        return new Image(image.url, image.start, image.end, spaced ? after : -1);
    }

    @Nullable
    static Size size(String url) {
        Slot slot = SLOTS.get(url);
        return slot == null ? null : slot.size;
    }

    /** What to lay out for an image now; a failed one stays a link until it has loaded after all. */
    static Slot slot(String url) {
        if (size(url) == null) {
            settle(url);
        }
        return SLOTS.get(url);
    }

    /** Tries an image that failed again while its link is on screen. */
    static void request(String url) {
        // Lines from before the setting changed still ask until the next tick.
        if (ChatConfig.inlineImages() && ChatMedia.get(url) != null) {
            replace(url);
        }
    }

    /** Lays the chat out again for an image that is no longer what its line on screen shows. */
    static void replace(String url) {
        settle(url);
        stale = true;
    }

    static void learn(String url, Size size) {
        Slot slot = SLOTS.get(url);
        keep(url, new Slot(size, slot != null && slot.reserved));
    }

    private static void settle(String url) {
        switch (ChatMedia.state(url)) {
            case READY -> {
                ChatMedia.Frame frame = ChatMedia.get(url);
                learn(url, new Size(frame.width(), frame.height()));
            }
            case FAILED -> keep(url, FAILED);
            case MISSING, LOADING -> keep(url, SLOTS.getOrDefault(url, LOADING));
        }
    }

    private static void keep(String url, Slot slot) {
        SLOTS.put(url, slot);
        if (SLOTS.size() > MAX_SLOTS) {
            SLOTS.remove(SLOTS.keySet().iterator().next());
        }
    }

    static void layOutAgain() {
        stale = true;
    }

    // Never while drawing, because that walks over the same lines.
    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        ChatConfig.Values settings = ChatConfig.current();
        if (stale || !settings.equals(laidOut)) {
            stale = false;
            laidOut = settings;
            layOut(Minecraft.getInstance().gui.getChat());
        }
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        SLOTS.clear();
        stale = false;
    }

    private static void layOut(ChatComponent chat) {
        ChatComponentAccessor access = (ChatComponentAccessor) chat;
        List<GuiMessage.Line> before = List.copyOf(access.betterui$lines());
        int scroll = access.betterui$scroll();
        boolean unread = access.betterui$unread();
        chat.resetChatScroll();
        access.betterui$layOut();
        if (scroll > 0) {
            chat.scrollChat(scrollAfter(before, scroll, access.betterui$lines()));
            access.betterui$setUnread(unread && access.betterui$scroll() > 0);
        }
    }

    /** Keeps the message at the bottom of a scrolled chat where it is; lines are ordered from new to old. */
    static int scrollAfter(List<GuiMessage.Line> before, int scroll, List<GuiMessage.Line> after) {
        int message = 0;
        int above = 0;
        for (int line = 0; line <= scroll && line < before.size(); line++) {
            boolean last = before.get(line).endOfEntry();
            message += last ? 1 : 0;
            above = last ? 0 : above + 1;
        }
        for (int line = 0; line < after.size(); line++) {
            if (after.get(line).endOfEntry() && --message == 0) {
                int first = line;
                while (first + 1 < after.size() && !after.get(first + 1).endOfEntry()) {
                    first++;
                }
                return Math.min(line + above, first);
            }
        }
        return after.size();
    }
}
