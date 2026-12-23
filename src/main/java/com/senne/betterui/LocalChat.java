package com.senne.betterui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jetbrains.annotations.Nullable;

/** Finds the chat lines of players that are on Discord too; a line, its tag, its link and its reactions may come in any order. */
final class LocalChat {
    /** Marks a line with its local id, and then with the id of its Discord message, which must not look like a body that can be edited. */
    static final String TAGGED = "betterui:local:";
    static final String LINKED = "betterui:linked:";
    static final int LIMIT = 128;
    /** The ticks that a line may come after its tag, because the chat delay option holds player messages back. */
    static final int LATE = 200;
    /** The ticks that a line may come before its tag. */
    static final int EARLY = 100;
    private static final String PUBLIC_CHAT = "chat.type.text";
    // Emotes, announcements, team chat and private messages also name a player in front of a text.
    private static final List<String> CHAT_TYPES = List.of("chat.type.", "commands.message.");

    private final Set<String> tags = Collections.newSetFromMap(newestOnly());
    private final Map<String, Tag> waiting = newestOnly();
    private final Map<String, String> links = newestOnly();
    private final Map<String, UnaryOperator<Component>> reactions = newestOnly();

    private record Tag(String sender, String text, int tick) {
    }

    /** Tags the line in which the player said this, now or when it arrives; true when the chat has to be laid out again. */
    boolean tag(List<GuiMessage> messages, String localId, String sender, String text, int tick) {
        if (!tags.add(localId)) {
            return false;
        }
        int line = find(messages, sender, text, tick);
        if (line < 0) {
            waiting.put(localId, new Tag(sender, text, tick));
            return false;
        }
        messages.set(line, tagged(messages.get(line), localId));
        return showsReactions(localId);
    }

    /** Links a tagged line to its Discord message, now or when it is tagged; true when the chat has to be laid out again. */
    boolean link(List<GuiMessage> messages, String localId, String discordId) {
        return links.putIfAbsent(localId, discordId) == null
                && DiscordChat.update(messages, (TAGGED + localId)::equals, line -> linked(line, discordId))
                && showsReactions(localId);
    }

    /** Shows the reactions on every line of a Discord message, and on a line that is linked to it later. */
    boolean reactions(List<GuiMessage> messages, String discordId, List<String> emoji, List<Integer> counts) {
        reactions.put(discordId, DiscordChat.reacted(discordId, emoji, counts));
        return DiscordChat.reactions(messages, discordId, emoji, counts);
    }

    /** The message to add to the chat, tagged if a tag was waiting for it. */
    GuiMessage arrive(GuiMessage message) {
        waiting.values().removeIf(tag -> message.addedTime() - tag.tick > LATE);
        if (isTagged(message.content())) {
            return message;
        }
        for (Iterator<Map.Entry<String, Tag>> oldestFirst = waiting.entrySet().iterator(); oldestFirst.hasNext(); ) {
            Map.Entry<String, Tag> next = oldestFirst.next();
            if (next.getValue().text.equals(said(message.content(), next.getValue().sender))) {
                oldestFirst.remove();
                return tagged(message, next.getKey());
            }
        }
        return message;
    }

    void clear() {
        tags.clear();
        waiting.clear();
        links.clear();
        reactions.clear();
    }

    private boolean showsReactions(String localId) {
        return links.containsKey(localId) && reactions.containsKey(links.get(localId));
    }

    private GuiMessage tagged(GuiMessage message, String localId) {
        Component line = message.content().copy().append(DiscordChat.marked(TAGGED + localId));
        return DiscordChat.withContent(message, links.containsKey(localId) ? linked(line, links.get(localId)) : line);
    }

    private Component linked(Component line, String discordId) {
        return reactions.getOrDefault(discordId, UnaryOperator.identity())
                .apply(line.copy().append(DiscordChat.marked(LINKED + discordId)));
    }

    // Tags come in the order of the lines, so the oldest line is next and one from before a tagged line was never relayed.
    private static int find(List<GuiMessage> newestFirst, String sender, String text, int tick) {
        int found = -1;
        for (int index = 0; index < newestFirst.size() && tick - newestFirst.get(index).addedTime() <= EARLY; index++) {
            Component line = newestFirst.get(index).content();
            String said = said(line, sender);
            if (said != null && isTagged(line)) {
                break;
            }
            if (text.equals(said)) {
                found = index;
            }
        }
        return found;
    }

    private static boolean isTagged(Component line) {
        return DiscordChat.contains(line, marker -> marker.startsWith(TAGGED));
    }

    /** What the player said to everyone in this line, or null when it is any other line. */
    @Nullable
    private static String said(Component line, String sender) {
        if (DiscordChat.isDiscord(line)) {
            return null;
        }
        Optional<TranslatableContents> type = DiscordChat.parts(line).map(Component::getContents)
                .filter(TranslatableContents.class::isInstance).map(TranslatableContents.class::cast)
                .filter(contents -> CHAT_TYPES.stream().anyMatch(contents.getKey()::startsWith)).findFirst();
        if (type.isPresent()) {
            Object[] arguments = type.get().getArgs();
            if (!type.get().getKey().equals(PUBLIC_CHAT) || arguments.length != 2) {
                return null;
            }
            Component name = component(arguments[0]);
            return isNamed(name, 0, name.getString().length(), sender) ? component(arguments[1]).getString() : null;
        }
        return saidInText(line, sender);
    }

    // For mods that flatten vanilla chat or write lines of their own.
    @Nullable
    private static String saidInText(Component line, String sender) {
        String text = line.getString();
        ChatTokens.Sender found = ChatTokens.sender(text, RankBadges.find(line, 0, text.length()));
        if (found != null) {
            return !found.discord() && isNamed(line, found.start(), found.end(), sender) ? text.substring(found.end() + 1).stripLeading() : null;
        }
        // Without a rank, only a name that is known makes this chat instead of a line such as "JourneyMap: press J".
        Matcher plain = Pattern.compile(ChatTokens.CLOCK + "(?:\\[[^\\]\\n]{1,64}] *)*+(?<name>" + Pattern.quote(sender) + ") ?[:>»]\\s")
                .matcher(text);
        return plain.find() && isNamed(line, plain.start("name"), plain.end("name"), sender) ? text.substring(plain.end()).stripLeading() : null;
    }

    // A shift-click types the name of the profile, also where a nickname is shown.
    private static boolean isNamed(Component line, int start, int end, String sender) {
        List<String> names = new ArrayList<>();
        int[] offset = {0};
        line.visit((style, part) -> {
            int from = offset[0];
            offset[0] += part.length();
            if (style.getInsertion() != null && from < end && offset[0] > start) {
                names.add(style.getInsertion());
            }
            return Optional.empty();
        }, Style.EMPTY);
        if (names.isEmpty()) {
            names.add(line.getString().substring(start, end));
        }
        Pattern word = Pattern.compile("(?<!\\w)" + Pattern.quote(sender) + "(?!\\w)");
        return names.stream().anyMatch(name -> word.matcher(name).find());
    }

    // A name or text without any style arrives as a plain string.
    private static Component component(Object argument) {
        return argument instanceof Component component ? component : Component.literal(String.valueOf(argument));
    }

    private static <V> Map<String, V> newestOnly() {
        return new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > LIMIT;
            }
        };
    }
}
