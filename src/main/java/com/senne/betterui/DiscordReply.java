package com.senne.betterui;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringDecomposer;
import org.jetbrains.annotations.Nullable;

/** A Discord reply shown as "Name to Author: body"; the quote above it stays behind as the hover of "to Author". */
record DiscordReply(Component message, ChatTokens.Sender sender) {
    static final int GREY = 0x8F97A8;
    private static final Pattern INLINE = Pattern.compile(" \\(replying to (?<author>[^\\n]*?)\\)(?=:)");
    // The first line of the hover on the quote that Better Discord Link puts above a reply.
    private static final Pattern TOOLTIP = Pattern.compile("Replying to (?<author>[^\\n]+)");

    /** The rewritten line, or empty for anything but a Discord message that says whom it replies to. */
    static Optional<DiscordReply> of(Component message) {
        String text = message.getString();
        ChatTokens.Sender sender = ChatTokens.sender(text);
        if (sender == null || !sender.discord()) {
            return Optional.empty();
        }
        Matcher inline = INLINE.matcher(text).region(sender.end(), text.length());
        if (inline.lookingAt()) {
            return Optional.of(rewrite(message, sender, 0, 0, inline.end(), inline.group("author"), null));
        }
        ChatReply.Match quote = ChatReply.parse(text);
        if (quote == null || quote.bodyStart() != text.lastIndexOf('\n', sender.start()) + 1) {
            return Optional.empty();
        }
        return tooltip(message, quote).map(found -> rewrite(message, sender, quote.start(), quote.bodyStart(), sender.end(),
                found.author(), found.hover()));
    }

    private record Quote(String author, HoverEvent hover) {
    }

    private static Optional<Quote> tooltip(Component message, ChatReply.Match quote) {
        int[] end = {0};
        return message.visit((style, part) -> {
            int start = end[0];
            end[0] += part.length();
            HoverEvent hover = style.getHoverEvent();
            Component tooltip = hover == null ? null : hover.getValue(HoverEvent.Action.SHOW_TEXT);
            if (tooltip == null || start >= quote.bodyStart() || end[0] <= quote.start()) {
                return Optional.empty();
            }
            Matcher author = TOOLTIP.matcher(tooltip.getString());
            return author.lookingAt() ? Optional.of(new Quote(author.group("author"), hover)) : Optional.empty();
        }, Style.EMPTY);
    }

    /** Leaves out {@code [from, to)} and puts "to Author" in place of whatever stands between the name and {@code resume}. */
    private static DiscordReply rewrite(Component message, ChatTokens.Sender sender, int from, int to, int resume,
            String author, @Nullable HoverEvent hover) {
        Runs runs = new Runs();
        int[] offset = {0};
        int[] name = {0, 0};
        message.visit((base, part) -> {
            StringDecomposer.iterateFormatted(part, base, (index, style, codePoint) -> {
                int at = offset[0] + index;
                if (at == sender.start()) {
                    name[0] = runs.length();
                }
                if (at == resume) {
                    name[1] = runs.length();
                    runs.append(" to " + author, style.withColor(GREY).withHoverEvent(hover != null ? hover : style.getHoverEvent()));
                }
                if ((at < from || at >= to) && (at < sender.end() || at >= resume)) {
                    runs.appendCodePoint(codePoint, style);
                }
                return true;
            });
            offset[0] += part.length();
            return Optional.empty();
        }, Style.EMPTY);
        Component line = runs.finish();
        // Read back, because resolving legacy color codes can shorten it.
        String renamed = line.getString().substring(name[0], name[1]);
        return new DiscordReply(line, new ChatTokens.Sender(renamed, name[0], true));
    }

    private static final class Runs {
        private final MutableComponent line = Component.empty();
        private final StringBuilder run = new StringBuilder();
        private Style style = Style.EMPTY;
        private int length;

        int length() {
            return length;
        }

        void append(String text, Style next) {
            text.codePoints().forEach(codePoint -> appendCodePoint(codePoint, next));
        }

        void appendCodePoint(int codePoint, Style next) {
            if (!next.equals(style)) {
                flush();
                style = next;
            }
            run.appendCodePoint(codePoint);
            length += Character.charCount(codePoint);
        }

        private void flush() {
            if (!run.isEmpty()) {
                line.append(Component.literal(run.toString()).setStyle(style));
                run.setLength(0);
            }
        }

        Component finish() {
            flush();
            return line;
        }
    }
}
