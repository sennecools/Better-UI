package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** Finds the sender and the emotes in the plain text of a chat message. */
final class ChatTokens {
    static final String CLOCK = "^(?:\\[\\d{1,2}:\\d{2}(?::\\d{2})?(?: [AP]M)?] )?+";
    private static final String BRACKETS = "\\[[^\\]\\n]{1,64}] *";
    private static final String STAR = "[^\\s\\[\\]<>:]{0,15}[^\\s\\[\\]<>:A-Za-z] +";
    // The badges of the wardrobe, which Better-Leveling puts in front of the title and the name.
    private static final String EARNED = "[✦☽♛❂♫☀❤❄⚔⛏⚡☠☯🔱] +";
    private static final String PLAYER = "(?<name>\\w{2,16})";
    private static final String END = "(?=\\s|$)";
    private static final String START = CLOCK + "(?:" + ChatReply.MARKER + "[^\\n]*\\n)?";
    private static final Pattern DISCORD = Pattern.compile(START
            + "\\[Discord] (?<name>\\S[^\\n]{0,63}?)(?: \\(replying to [^\\n]*?\\))?:" + END);
    private static final Pattern VANILLA = Pattern.compile(START + "<(?:[^<>\\n]{0,128}[\\s\\]])?" + PLAYER + ">" + END);
    // Needs a bracketed label, a rank or an earned badge, because mods also print plain lines such as "JourneyMap: press J".
    private static final Pattern RANKED = Pattern.compile(
            START + "(?:" + BRACKETS + "|" + EARNED + ")(?:" + BRACKETS + "|" + STAR + ")*+" + PLAYER + ":" + END);
    // Links are consumed so that nothing inside them counts as an emote.
    private static final Pattern EMOTE = Pattern.compile("https?://[^\\s<>]+"
            + "|<(?<animated>a?):(?<raw>\\w{2,32}):(?<id>\\d{1,20})>"
            + "|(?:\\G|(?<![\\w:])):(?<name>\\w{2,32}):(?!\\w)");
    // Extended_Pictographic also covers code points that are still reserved for later emoji.
    private static final String PICTOGRAPH = "\\p{IsExtended_Pictographic}[\\x{FE0E}\\x{FE0F}\\p{IsEmoji_Modifier}]*+[\\x{E0020}-\\x{E007F}]*+";
    private static final Pattern UNICODE = Pattern.compile("[\\x{1F1E6}-\\x{1F1FF}]{1,2}"
            + "|[0-9#*]\\x{FE0F}?\\x{20E3}"
            + "|" + PICTOGRAPH + "(?:\\x{200D}" + PICTOGRAPH + ")*+");

    private ChatTokens() {
    }

    /** The author of a message, or null for system lines; {@code start} is the index of the name itself. */
    @Nullable
    static Sender sender(String text) {
        return sender(text, List.of());
    }

    /** Also accepts the titles among the badges in front of a name, which only their colors set apart from other words. */
    @Nullable
    static Sender sender(String text, List<RankBadges.Badge> badges) {
        Matcher discord = DISCORD.matcher(text);
        if (discord.find()) {
            return new Sender(discord.group("name"), discord.start("name"), true);
        }
        StringBuilder labelled = new StringBuilder(text);
        for (RankBadges.Badge badge : badges) {
            if (badge.title()) {
                labelled.setCharAt(badge.start(), '[');
                labelled.setCharAt(badge.end() - 1, ']');
            }
        }
        for (Matcher player : List.of(VANILLA.matcher(text), RANKED.matcher(text), RANKED.matcher(labelled))) {
            if (player.find()) {
                return new Sender(player.group("name"), player.start("name"), false);
            }
        }
        return null;
    }

    /** The index of the {@code <} in front of a vanilla sender, whose {@code >} is right behind the name, or -1 for other formats. */
    static int openingBracket(String text, Sender sender) {
        return text.charAt(sender.end()) == '>' ? text.lastIndexOf('<', sender.start()) : -1;
    }

    /** Every {@code :name:} and raw Discord {@code <:name:id>} in order, whether or not the emote exists. */
    static List<Token> emotes(String text) {
        List<Token> tokens = new ArrayList<>();
        Matcher emote = EMOTE.matcher(text);
        while (emote.find()) {
            Token token = token(emote);
            if (token != null) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    /** The emote or literal Unicode emoji that starts at the index, or null. */
    @Nullable
    static Token emojiAt(String text, int start) {
        Matcher unicode = UNICODE.matcher(text).region(start, text.length());
        if (unicode.lookingAt()) {
            return new Token(start, unicode.end(), unicode.group());
        }
        Matcher emote = EMOTE.matcher(text).region(start, text.length());
        return emote.lookingAt() ? token(emote) : null;
    }

    // A link has no name.
    @Nullable
    private static Token token(Matcher emote) {
        if (emote.group("raw") != null) {
            String file = emote.group("id") + (emote.group("animated").isEmpty() ? ".png" : ".gif");
            return new Token(emote.start(), emote.end(), emote.group("raw"), "https://cdn.discordapp.com/emojis/" + file);
        }
        return emote.group("name") == null ? null : new Token(emote.start(), emote.end(), emote.group("name"));
    }

    /** The {@code :name} being typed in front of the cursor, or null; commands, links and finished emotes have none. */
    @Nullable
    static Token unfinished(String text, int cursor) {
        if (text.stripLeading().startsWith("/")) {
            return null;
        }
        // Finishing it here makes the same rules apply as for the emotes in a sent message.
        List<Token> finished = emotes(text.substring(0, cursor) + "_:");
        Token last = finished.isEmpty() ? null : finished.getLast();
        if (last == null || last.end != cursor + 2 || last.start + 1 >= cursor || text.charAt(last.start) != ':') {
            return null;
        }
        boolean complete = emotes(text).stream().anyMatch(emote -> emote.start == last.start && emote.end > cursor);
        return complete ? null : new Token(last.start, cursor, text.substring(last.start + 1, cursor));
    }

    record Sender(String name, int start, boolean discord) {
        int end() {
            return start + name.length();
        }
    }

    /** An emote or emoji; only a raw Discord emote brings its own image, and the name of a Unicode emoji is the emoji itself. */
    record Token(int start, int end, String name, @Nullable String image) {
        Token(int start, int end, String name) {
            this(start, end, name, null);
        }

        /** Whether this is just a name between colons, which is ordinary text unless the catalog has that emote. */
        boolean named() {
            return image == null && !UNICODE.matcher(name).matches();
        }
    }
}
