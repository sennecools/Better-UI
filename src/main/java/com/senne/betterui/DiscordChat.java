package com.senne.betterui;

import com.senne.betterui.mixin.ChatComponentAccessor;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.jetbrains.annotations.Nullable;

/** Changes chat messages that are on Discord too, which carry a hidden marker with their message id. Client thread only. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class DiscordChat {
    /** Marks the body of a message that came from Discord. */
    static final String MARKER = "betterui:discord:";
    private static final String REACTIONS = ":reactions";
    private static final String EDITED = " (edited)";
    // Ends where the bot ends a link, so the characters around a swapped link stay the same.
    private static final Pattern LINK = Pattern.compile(
            "https?://[^\\s\\p{Z}\\p{C}<>\"|`§]*[^\\s\\p{Z}\\p{C}<>\"|`§.,!?;:'()\\[\\]{}*_~]", Pattern.CASE_INSENSITIVE);
    private static final LocalChat LOCAL = new LocalChat();

    /** A link and its place in a text. */
    record Link(int start, int end, String url) {
    }

    private DiscordChat() {
    }

    /** Replaces the body of a message from Discord, or only the links in a line that is linked to one, now or later. */
    public static void edit(String id, Component newContent) {
        refresh(LOCAL.edit(messages(), id, newContent));
    }

    /** Shows exactly these reactions below a message, whether it came from Discord or was linked; one that left the chat is ignored. */
    public static void reactions(String id, List<String> emoji, List<Integer> counts) {
        refresh(LOCAL.reactions(messages(), id, emoji, counts));
    }

    /** Names the line in which a player said this, whether it is already in the chat or still has to arrive. */
    public static void tagLocal(String localMessageId, String senderName, String text) {
        refresh(LOCAL.tag(messages(), localMessageId, senderName, text, Minecraft.getInstance().gui.getGuiTicks()));
    }

    /** Makes a line named by {@link #tagLocal} show the reactions of its Discord message; an edit there can only swap its links. */
    public static void link(String localMessageId, String discordMessageId) {
        refresh(LOCAL.link(messages(), localMessageId, discordMessageId));
    }

    /** The message that has to be added to the chat instead of a new one. */
    public static GuiMessage arrive(GuiMessage message) {
        return LOCAL.arrive(message);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        LOCAL.clear();
    }

    /** The style without a marker, which a shift-click would otherwise type into the chat box. */
    @Nullable
    public static Style withoutMarker(@Nullable Style style) {
        return style != null && style.getInsertion() != null && style.getInsertion().startsWith(MARKER) ? style.withInsertion(null) : style;
    }

    static boolean edit(List<GuiMessage> messages, String id, Component newContent) {
        String marker = MARKER + id;
        return update(messages, Set.of(marker, LocalChat.LINKED + id)::contains, message -> contains(message, marker::equals)
                ? edited(message, marker, newContent)
                : LocalChat.swapped(message, newContent));
    }

    // Other links alone mean that a picture arrived, so only an earlier edit keeps its label then.
    private static Component edited(Component message, String marker, Component newContent) {
        String shown = text(message, marker::equals);
        boolean labelled = isLabelled(message, marker);
        String old = labelled ? shown.substring(0, shown.length() - EDITED.length()) : shown;
        MutableComponent body = marked(marker).append(newContent);
        if (labelled || swaps(old, newContent) == null) {
            body.append(Component.literal(EDITED).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        return replace(message, marker, body);
    }

    // The label is the last part of the body; the same words written by a person are not italic.
    private static boolean isLabelled(Component message, String marker) {
        boolean[] labelled = {false};
        message.visit((style, part) -> {
            if (marker.equals(style.getInsertion())) {
                labelled[0] = part.equals(EDITED) && style.isItalic();
            }
            return Optional.empty();
        }, Style.EMPTY);
        return labelled[0];
    }

    /** The new links in the places of the old ones they replace, or null when the new text changes anything else. */
    @Nullable
    static List<Link> swaps(String text, Component newContent) {
        String newText = newContent.getString();
        List<Link> before = links(text);
        List<Link> after = links(newText);
        if (!around(text, before).equals(around(newText, after)) || !opensWhatItShows(newContent)) {
            return null;
        }
        List<Link> swaps = new ArrayList<>();
        for (int index = 0; index < before.size(); index++) {
            Link old = before.get(index);
            String url = after.get(index).url;
            if (url.equals(old.url)) {
                continue;
            }
            if (!isExact(url)) {
                return null;
            }
            swaps.add(new Link(old.start, old.end, url));
        }
        return swaps;
    }

    /** A copy with these links, whose places count from the start, each in the style of the link it replaces. */
    static MutableComponent withLinks(Component text, int start, List<Link> swaps) {
        MutableComponent next = Component.empty().setStyle(text.getStyle());
        int[] offset = {-start};
        text.visit((style, part) -> {
            int from = offset[0];
            int to = from + part.length();
            offset[0] = to;
            int copied = from;
            for (Link swap : swaps) {
                if (swap.end <= copied || swap.start >= to) {
                    continue;
                }
                if (swap.start >= from) {
                    append(next, part.substring(copied - from, swap.start - from), style);
                    append(next, swap.url, style.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, swap.url)));
                }
                copied = Math.min(swap.end, to);
            }
            append(next, part.substring(copied - from), style);
            return Optional.empty();
        }, Style.EMPTY);
        return next;
    }

    private static void append(MutableComponent message, String text, Style style) {
        if (!text.isEmpty()) {
            message.append(Component.literal(text).setStyle(style));
        }
    }

    private static List<Link> links(String text) {
        return LINK.matcher(text).results().map(link -> new Link(link.start(), link.end(), link.group())).toList();
    }

    private static List<String> around(String text, List<Link> links) {
        List<String> around = new ArrayList<>();
        int from = 0;
        for (Link link : links) {
            around.add(text.substring(from, link.start));
            from = link.end;
        }
        around.add(text.substring(from));
        return around;
    }

    private static boolean opensWhatItShows(Component text) {
        return text.visit((style, part) -> {
            ClickEvent click = style.getClickEvent();
            boolean honest = click == null || click.getAction() == ClickEvent.Action.OPEN_URL && click.getValue().equals(part);
            return honest ? Optional.empty() : Optional.of(part);
        }, Style.EMPTY).isEmpty();
    }

    // Without lookalike letters, and without a user name that poses as the host.
    private static boolean isExact(String url) {
        try {
            URI uri = new URI(url);
            return uri.getHost() != null && uri.getRawUserInfo() == null && uri.toASCIIString().equals(url);
        } catch (URISyntaxException malformed) {
            return false;
        }
    }

    static boolean reactions(List<GuiMessage> messages, String id, List<String> emoji, List<Integer> counts) {
        return update(messages, Set.of(MARKER + id, LocalChat.LINKED + id)::contains, reacted(id, emoji, counts));
    }

    /** Replaces the reactions of a message that is known to have this id. */
    static UnaryOperator<Component> reacted(String id, List<String> emoji, List<Integer> counts) {
        if (emoji.size() != counts.size()) {
            throw new IllegalArgumentException(emoji.size() + " emoji with " + counts.size() + " counts");
        }
        List<String> shown = new ArrayList<>();
        for (int index = 0; index < emoji.size(); index++) {
            if (counts.get(index) > 0) {
                shown.add(emoji.get(index) + " " + counts.get(index));
            }
        }
        String marker = MARKER + id + REACTIONS;
        return message -> {
            MutableComponent next = replace(message, marker, null);
            // Last in the whole message, because only its final line can be a reaction list.
            return shown.isEmpty() ? next : next.append(marked(marker).append("\nReactions: " + String.join(", ", shown)));
        };
    }

    private static List<GuiMessage> messages() {
        return ((ChatComponentAccessor) Minecraft.getInstance().gui.getChat()).betterui$messages();
    }

    // On the next tick, which lays out a burst of updates once and keeps the scroll position and the unread marker.
    private static void refresh(boolean changed) {
        if (changed) {
            InlineImages.layOutAgain();
        }
    }

    /** Changes every message that carries such a marker; true when that made a difference. */
    static boolean update(List<GuiMessage> messages, Predicate<String> marker, UnaryOperator<Component> change) {
        boolean changed = false;
        for (ListIterator<GuiMessage> all = messages.listIterator(); all.hasNext(); ) {
            GuiMessage message = all.next();
            if (!contains(message.content(), marker)) {
                continue;
            }
            Component next = change.apply(message.content());
            if (!next.equals(message.content())) {
                all.set(withContent(message, next));
                changed = true;
            }
        }
        return changed;
    }

    static GuiMessage withContent(GuiMessage message, Component content) {
        return new GuiMessage(message.addedTime(), content, message.signature(), message.tag());
    }

    static MutableComponent marked(String marker) {
        return Component.empty().withStyle(style -> style.withInsertion(marker));
    }

    private static boolean isMarked(Component part, String marker) {
        return marker.equals(part.getStyle().getInsertion());
    }

    /** Whether the message came from Discord; reactions alone do not say so, because linked messages have them too. */
    static boolean isDiscord(Component message) {
        return contains(message, marker -> marker.startsWith(MARKER) && !marker.endsWith(REACTIONS));
    }

    /** The text without the reactions below it. */
    static String withoutReactions(Component message) {
        return text(message, insertion -> insertion == null || !insertion.startsWith(MARKER) || !insertion.endsWith(REACTIONS));
    }

    // The insertion is null for a part without one.
    private static String text(Component message, Predicate<String> insertion) {
        StringBuilder text = new StringBuilder();
        message.visit((style, part) -> {
            if (insertion.test(style.getInsertion())) {
                text.append(part);
            }
            return Optional.empty();
        }, Style.EMPTY);
        return text.toString();
    }

    // Walks the parts instead of the text, because the body of a message with only attachments has no text.
    static boolean contains(Component message, Predicate<String> marker) {
        return parts(message).map(part -> part.getStyle().getInsertion()).filter(Objects::nonNull).anyMatch(marker);
    }

    /** The component and everything inside it, from the outside in. */
    static Stream<Component> parts(Component part) {
        Stream<Component> arguments = part.getContents() instanceof TranslatableContents translated
                ? Arrays.stream(translated.getArgs()).filter(Component.class::isInstance).map(Component.class::cast)
                : Stream.empty();
        return Stream.concat(Stream.of(part), Stream.concat(arguments, part.getSiblings().stream()).flatMap(DiscordChat::parts));
    }

    // Mods that rebuild messages can nest the body deeper, or split it into parts that all inherited the marker.
    private static MutableComponent replace(Component message, String marker, @Nullable Component replacement) {
        Iterator<Component> once = Stream.ofNullable(replacement).iterator();
        return rebuild(message, part -> !isMarked(part, marker) ? Optional.of(part) : once.hasNext() ? Optional.of(once.next()) : Optional.empty())
                .map(Component::copy).orElseGet(Component::empty);
    }

    /** A copy in which the change replaces or removes parts, from the outside in; it looks inside every part that it returns as it is. */
    static Optional<Component> rebuild(Component part, Function<Component, Optional<Component>> change) {
        Optional<Component> changed = change.apply(part);
        if (changed.isEmpty() || changed.get() != part) {
            return changed;
        }
        MutableComponent copy = MutableComponent.create(rebuild(part.getContents(), change)).setStyle(part.getStyle());
        part.getSiblings().forEach(sibling -> rebuild(sibling, change).ifPresent(copy::append));
        return Optional.of(copy);
    }

    private static ComponentContents rebuild(ComponentContents contents, Function<Component, Optional<Component>> change) {
        return contents instanceof TranslatableContents translated
                ? new TranslatableContents(translated.getKey(), translated.getFallback(), Arrays.stream(translated.getArgs())
                        .map(argument -> argument instanceof Component component ? rebuild(component, change).orElseGet(Component::empty) : argument)
                        .toArray())
                : contents;
    }
}
