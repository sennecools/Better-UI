package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.StringDecomposer;
import org.jetbrains.annotations.Nullable;

/** Reads the line that lists the reactions to a message and draws each one as a pill. */
final class ChatReactions {
    static final int ICON = 7;
    static final int PADDING = 3;
    static final int GAP = 2;
    private static final int HEIGHT = 9;
    private static final int CORNER = 2;
    private static final Pattern PREFIX = Pattern.compile(ChatTokens.CLOCK + "(?<label>(?: *└─ ?)?+Reactions: )");
    // Nine digits always fit an int.
    private static final Pattern COUNT = Pattern.compile(" [x×]?(?<count>[1-9]\\d{0,8})(?:(?:, *| +)(?=\\S)|\\z)");

    private ChatReactions() {
    }

    /** The reactions on the last line of the text, or none unless that whole line is a reaction list. */
    static List<Reaction> parse(String text) {
        Matcher prefix = prefix(text);
        if (!prefix.lookingAt()) {
            return List.of();
        }
        List<Reaction> reactions = new ArrayList<>();
        Matcher count = COUNT.matcher(text);
        int next = prefix.end();
        while (next < text.length()) {
            ChatTokens.Token emoji = ChatTokens.emojiAt(text, next);
            if (emoji == null || !count.region(emoji.end(), text.length()).lookingAt()) {
                return List.of();
            }
            reactions.add(new Reaction(emoji, count.end("count"), Integer.parseInt(count.group("count"))));
            next = count.end();
        }
        return reactions;
    }

    /** Where the label in front of the reactions that {@link #parse} found starts; it ends at the first reaction. */
    static int labelStart(String text) {
        Matcher prefix = prefix(text);
        if (!prefix.lookingAt()) {
            throw new IllegalArgumentException("No reactions");
        }
        return prefix.start("label");
    }

    private static Matcher prefix(String text) {
        return PREFIX.matcher(text).region(text.lastIndexOf('\n') + 1, text.length());
    }

    /** The width of a pill with an image. */
    static int width(StringSplitter splitter, int count) {
        return width(splitter, ICON, count);
    }

    /** The width of a pill with the image, or with text in its place when that is null. */
    static int width(StringSplitter splitter, @Nullable ChatMedia.Frame frame, ChatTokens.Token emoji, int count) {
        return width(splitter, iconWidth(splitter, frame, emoji), count);
    }

    private static int width(StringSplitter splitter, int icon, int count) {
        return PADDING + icon + GAP + Mth.ceil(splitter.stringWidth(label(count))) + PADDING;
    }

    private static int iconWidth(StringSplitter splitter, @Nullable ChatMedia.Frame frame, ChatTokens.Token emoji) {
        return frame == null ? Mth.ceil(splitter.stringWidth(glyphs(emoji))) : ICON;
    }

    /** Draws one pill around a text line at {@code y}; the drawer places the count and any text of the emoji on that same line. */
    static void draw(GuiGraphics graphics, Font font, @Nullable ChatMedia.Frame frame, ChatTokens.Token emoji, int count, int x, int y,
            int alpha, ChatLine.TextDrawer drawer) {
        int icon = iconWidth(font.getSplitter(), frame, emoji);
        fillPill(graphics, x, y - 1, x + width(font.getSplitter(), icon, count), MenuPainter.alpha(MenuPainter.BORDER, alpha));
        if (frame == null) {
            drawer.draw(glyphs(emoji), x + PADDING);
        } else {
            frame.draw(graphics, x + PADDING, y, ICON, ICON, alpha);
        }
        drawer.draw(label(count), x + PADDING + icon + GAP);
    }

    // The rows never overlap, because a translucent color would show twice there.
    private static void fillPill(GuiGraphics graphics, int left, int top, int right, int color) {
        int bottom = top + HEIGHT;
        for (int inset = 1; inset <= CORNER; inset++) {
            int above = top + CORNER - inset;
            int below = bottom - CORNER + inset;
            graphics.fill(left + inset, above, right - inset, above + 1, color);
            graphics.fill(left + inset, below - 1, right - inset, below, color);
        }
        graphics.fill(left, top + CORNER, right, bottom - CORNER, color);
    }

    private static FormattedCharSequence label(int count) {
        return FormattedCharSequence.forward(Integer.toString(count), Style.EMPTY);
    }

    private static FormattedCharSequence glyphs(ChatTokens.Token emoji) {
        String text = emoji.image() == null ? emoji.name() : ":" + emoji.name() + ":";
        return sink -> StringDecomposer.iterate(text, Style.EMPTY,
                (index, style, codePoint) -> isInvisible(codePoint) || sink.accept(index, style, codePoint));
    }

    // The font has no combined emoji and draws each joiner, variation selector, skin tone and tag as a box of its own.
    private static boolean isInvisible(int codePoint) {
        return codePoint == 0x200D || codePoint == 0xFE0E || codePoint == 0xFE0F
                || codePoint >= 0x1F3FB && codePoint <= 0x1F3FF || codePoint >= 0xE0020 && codePoint <= 0xE007F;
    }

    /** One {@code :name: 3}, with UTF-16 offsets into the parsed text. */
    record Reaction(ChatTokens.Token emoji, int end, int count) {
        int start() {
            return emoji.start();
        }

        String emote() {
            return emoji.name();
        }
    }
}
