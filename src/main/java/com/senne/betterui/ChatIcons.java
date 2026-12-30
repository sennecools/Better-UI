package com.senne.betterui;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.jetbrains.annotations.Nullable;

/** The icons that a server marks in a chat line with an insertion, which a game without this mod does not show. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class ChatIcons {
    static final String BEFORE = "betterui:icon:";
    static final String INSTEAD = "betterui:icon-instead:";
    static final String COIN = "coin";
    static final int SIZE = 9;
    static final int ADVANCE = 11;
    // Bounds on what a server can make the chat parse and draw.
    static final int MAX_ICON_LENGTH = 2048;
    static final int MAX_SPOTS = 32;
    private static final int MAX_STACKS = 128;
    private static final Map<String, ItemStack> STACKS = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, ItemStack> eldest) {
            return size() > MAX_STACKS;
        }
    };

    private ChatIcons() {
    }

    /** An icon at {@code start} of the message's text that replaces the characters up to {@code end}, if any. */
    record Spot(int start, int end, String icon) {
    }

    static List<Spot> find(Component message) {
        List<Spot> spots = new ArrayList<>();
        int[] offset = {0};
        String[] last = {null};
        message.visit((style, part) -> {
            int start = offset[0];
            offset[0] += part.length();
            String mark = style.getInsertion();
            boolean continues = Objects.equals(mark, last[0]);
            last[0] = mark;
            if (mark == null) {
                return Optional.empty();
            }
            if (mark.startsWith(INSTEAD)) {
                int from = continues ? spots.removeLast().start() : start;
                spots.add(new Spot(from, offset[0], mark.substring(INSTEAD.length())));
            } else if (mark.startsWith(BEFORE) && !continues) {
                spots.add(new Spot(start, start, mark.substring(BEFORE.length())));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return spots.stream().filter(spot -> spot.icon().length() <= MAX_ICON_LENGTH).limit(MAX_SPOTS).toList();
    }

    /** Keeps the mark out of the text box, where a click with Shift would put it. */
    @Nullable
    public static Style withoutMarker(@Nullable Style style) {
        String mark = style == null ? null : style.getInsertion();
        return mark != null && (mark.startsWith(BEFORE) || mark.startsWith(INSTEAD)) ? style.withInsertion(null) : style;
    }

    /** Draws the icon of a {@link Spot} in a square of {@link #SIZE}, its top left corner at {@code x, y}. */
    static void draw(GuiGraphics g, String icon, int x, int y, int alpha) {
        g.setColor(1, 1, 1, alpha / 255F);
        if (icon.equals(COIN)) {
            ShopArt.icon(g, ShopArt.Icon.COIN, x, y, 1, UiPalette.GOLD);
        } else {
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(SIZE / 16F, SIZE / 16F, 1);
            g.renderItem(stack(icon), 0, 0);
            g.pose().popPose();
        }
        g.setColor(1, 1, 1, 1);
    }

    /** The stack that this SNBT describes, or paper when this game does not know it. */
    static ItemStack stack(String snbt) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return ItemStack.EMPTY;
        }
        return STACKS.computeIfAbsent(snbt, text -> {
            try {
                return ItemStack.parse(minecraft.level.registryAccess(), TagParser.parseTag(text))
                        .orElseGet(() -> new ItemStack(Items.PAPER));
            } catch (CommandSyntaxException broken) {
                return new ItemStack(Items.PAPER);
            }
        });
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STACKS.clear();
    }
}
