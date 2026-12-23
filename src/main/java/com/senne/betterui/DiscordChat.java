package com.senne.betterui;

import com.senne.betterui.mixin.ChatComponentAccessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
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
    private static final LocalChat LOCAL = new LocalChat();

    private DiscordChat() {
    }

    /** Replaces the body of a message, and nothing else of it; a message that left the chat is ignored. */
    public static void edit(String id, Component newContent) {
        refresh(edit(messages(), id, newContent));
    }

    /** Shows exactly these reactions below a message, whether it came from Discord or was linked; one that left the chat is ignored. */
    public static void reactions(String id, List<String> emoji, List<Integer> counts) {
        refresh(LOCAL.reactions(messages(), id, emoji, counts));
    }

    /** Names the line in which a player said this, whether it is already in the chat or still has to arrive. */
    public static void tagLocal(String localMessageId, String senderName, String text) {
        refresh(LOCAL.tag(messages(), localMessageId, senderName, text, Minecraft.getInstance().gui.getGuiTicks()));
    }

    /** Makes a line named by {@link #tagLocal} show the reactions of its Discord message; edits there never change it. */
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
        Component body = marked(MARKER + id).append(newContent)
                .append(Component.literal(" (edited)").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        return update(messages, (MARKER + id)::equals, message -> replace(message, MARKER + id, body));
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

    /** A copy with the replacement, if any, in place of everything that carries the marker. */
    private static MutableComponent replace(Component message, String marker, @Nullable Component replacement) {
        return new Replacer(marker, replacement).replace(message).map(Component::copy).orElseGet(Component::empty);
    }

    // Mods that rebuild messages can nest the body deeper, or split it into parts that all inherited the marker.
    private static final class Replacer {
        private final String marker;
        @Nullable
        private Component replacement;

        private Replacer(String marker, @Nullable Component replacement) {
            this.marker = marker;
            this.replacement = replacement;
        }

        private Optional<Component> replace(Component part) {
            if (isMarked(part, marker)) {
                Optional<Component> next = Optional.ofNullable(replacement);
                replacement = null;
                return next;
            }
            MutableComponent copy = MutableComponent.create(contents(part.getContents())).setStyle(part.getStyle());
            part.getSiblings().forEach(sibling -> replace(sibling).ifPresent(copy::append));
            return Optional.of(copy);
        }

        private ComponentContents contents(ComponentContents contents) {
            return contents instanceof TranslatableContents translated
                    ? new TranslatableContents(translated.getKey(), translated.getFallback(), Arrays.stream(translated.getArgs())
                            .map(argument -> argument instanceof Component component ? replace(component).orElseGet(Component::empty) : argument)
                            .toArray())
                    : contents;
        }
    }
}
