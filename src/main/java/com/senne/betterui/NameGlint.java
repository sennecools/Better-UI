package com.senne.betterui;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The white slanted stripe that runs now and then over a player name with a gradient. */
final class NameGlint {
    private static final long CYCLE = 3500;
    private static final long START = 900;
    private static final long SWEEP = 1100;
    static final int WIDTH = 6;
    static final int OPACITY = 235;
    private static final float LIFT = 0.05F;
    // The rows from a top to a bottom of a text line, and how far right the stripe is there, which makes it slant.
    static final int[][] SLANT = {{0, 1, 4}, {1, 4, 3}, {4, 7, 2}, {7, 9, 1}};

    private NameGlint() {
    }

    /** How far the stripe is on its way over a name, from 0 to 1, or -1 in between two sweeps. */
    static float sweep(long millis) {
        long into = millis % CYCLE - START;
        return into > 0 && into < SWEEP ? (float) into / SWEEP : -1;
    }

    /** Where the stripe is on its way over a name of the given width at {@code x}, before the slant is added. */
    static int left(float x, int width, float sweep) {
        return Mth.floor(x) - 20 + Math.round(sweep * (width + 30));
    }

    /** Whether nearly every letter has another color than the one in front of it, unlike a label in front of a plain name. */
    static boolean gradient(FormattedCharSequence name) {
        int[] count = new int[2];
        int[] last = {-1};
        boolean colored = name.accept((index, style, codePoint) -> {
            if (Character.isWhitespace(codePoint)) {
                return true;
            }
            if (style.getColor() == null) {
                return false;
            }
            int color = style.getColor().getValue();
            if (count[0]++ > 0 && color != last[0]) {
                count[1]++;
            }
            last[0] = color;
            return true;
        });
        return colored && count[1] > 0 && count[1] * 2 >= count[0] - 1;
    }

    /** Draws the stripe over a name that was just drawn at {@code x}, {@code y}; does nothing for a name without a gradient. */
    static void draw(GuiGraphics g, Font font, FormattedCharSequence name, float x, float y, int alpha) {
        draw(g, font, name, x, y, alpha, Util.getMillis());
    }

    static void draw(GuiGraphics g, Font font, FormattedCharSequence name, float x, float y, int alpha, long millis) {
        float sweep = sweep(millis);
        int visible = alpha * OPACITY / 255;
        // The font draws a color with almost no alpha as opaque.
        if (sweep < 0 || visible < 4 || !gradient(name)) {
            return;
        }
        int width = Mth.ceil(font.getSplitter().stringWidth(name));
        int left = left(x, width, sweep);
        FormattedCharSequence white = sink -> name.accept(
                (index, style, codePoint) -> sink.accept(index, style.withColor(0xFFFFFF), codePoint));
        g.pose().pushPose();
        // A shadowed text sits 0.03 in front of its position, so anything level with the shadow is hidden behind it.
        g.pose().translate(0, 0, LIFT);
        Matrix4f pose = g.pose().last().pose();
        for (int[] rows : SLANT) {
            int from = left + rows[2];
            if (from + WIDTH <= x || from >= x + width) {
                continue;
            }
            // A scissor ignores the pose, which in the chat moves and scales the text.
            Vector3f start = pose.transformPosition(from, y + rows[0], 0, new Vector3f());
            Vector3f end = pose.transformPosition(from + WIDTH, y + rows[1], 0, new Vector3f());
            g.enableScissor(Math.round(start.x), Math.round(start.y), Math.round(end.x), Math.round(end.y));
            g.drawString(font, white, x, y, FastColor.ARGB32.color(visible, 0xFFFFFF), false);
            g.disableScissor();
        }
        g.pose().popPose();
    }
}
