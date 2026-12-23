package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

/** Finds the marker in front of a quoted reply and draws the connector that replaces it. */
final class ChatReply {
    private static final String GAP = "(?!\\S) *";
    private static final String ARROW = "↳" + GAP;
    private static final String LABEL = "Reply:" + GAP;
    // Atomic, so a marker without a quote is never read as a shorter marker that quotes the rest.
    static final String MARKER = "(?>\\s*(?:┌─+" + GAP + "(?:" + ARROW + ")?(?:" + LABEL + ")?"
            + "|" + ARROW + "(?:" + LABEL + ")?|" + LABEL + "))";
    private static final Pattern HEADER = Pattern.compile(ChatTokens.CLOCK + "(?<marker>" + MARKER + ")(?=\\S)[^\\n]*\\n?");

    private static final int TEXT_HEIGHT = 8;
    private static final int MIDDLE = 3;
    private static final int INDENT = 3;
    private static final int STROKE = 1;
    private static final int BAR = 2;
    private static final int SPACE = 2;

    private ChatReply() {
    }

    /** The marker of a message that starts with a quoted reply, or null. */
    @Nullable
    static Match parse(String text) {
        Matcher header = HEADER.matcher(text);
        return header.find() ? new Match(header.start("marker"), header.end("marker"), header.end()) : null;
    }

    /** Fills the {@code width} reserved in front of a quote whose text ChatComponent draws at {@code y}. */
    static void draw(GuiGraphics graphics, int x, int y, int width, int alpha) {
        for (Box box : connector(x, y, width, Minecraft.getInstance().options.chatLineSpacing().get())) {
            graphics.fill(box.left, box.top, box.right, box.bottom, MenuPainter.alpha(box.color, alpha));
        }
    }

    // The boxes never overlap, because a fading connector would show the overlap.
    static List<Box> connector(int x, int y, int width, double spacing) {
        List<Box> boxes = new ArrayList<>();
        int bar = x + width - SPACE - BAR;
        int left = x + INDENT;
        int right = bar - SPACE;
        if (right > left + STROKE) {
            int middle = y + MIDDLE;
            int bottom = InlineImageLine.top(y, spacing) + InlineImageLine.lineHeight(spacing);
            int muted = MenuPainter.Tone.IDLE.color;
            boxes.add(new Box(left, middle, right, middle + STROKE, muted));
            boxes.add(new Box(left, middle + STROKE, left + STROKE, bottom, muted));
        }
        if (bar >= x) {
            boxes.add(new Box(bar, y, bar + BAR, y + TEXT_HEIGHT, MenuPainter.VIOLET));
        }
        return boxes;
    }

    /** UTF-16 offsets of the marker with its spaces, and of the line below the quote or the end of the text. */
    record Match(int start, int end, int bodyStart) {
    }

    record Box(int left, int top, int right, int bottom, int color) {
    }
}
