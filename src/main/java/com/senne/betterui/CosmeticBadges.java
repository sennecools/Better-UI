package com.senne.betterui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;

/** The small round icons of the badge cosmetics, drawn where a line would show their glyph. */
final class CosmeticBadges {
    static final int SIZE = 8;
    private static final int DISC = SIZE - 1;
    private static final int SHADOW = 0;
    private static final int LIGHT = 1;
    private static final int DARK = 2;
    private static final int INK_SHADOW = 3;
    private static final int INK = 4;
    private static final int LAYERS = 5;
    private static final Map<Integer, List<Run>> ICONS = new HashMap<>();

    static {
        add("✦", "..#.. ..#.. ##.## ..#.. ..#..");
        add("☽", ".##.. ##... ##... ##..# .###.");
        add("♛", "#.#.# #.#.# ##### ##### .....");
        add("❂", ".###. #...# #.#.# #...# .###.");
        add("♫", "..##. ..#.# ..#.. ###.. ##...");
        add("☀", "#.#.# .###. ##### .###. #.#.#");
        add("❤", ".#.#. ##### ##### .###. ..#..");
        add("❄", "..#.. #.#.# .###. #.#.# ..#..");
        add("⚔", "....# ...#. #.#.. .#... #.#..");
        add("⛏", ".###. ...## ..#.# .#..# #....");
        add("⚡", "...#. ..#.. .###. ..#.. .#...");
        add("☠", ".###. #.#.# ##### .###. .#.#.");
        add("☯", ".###. ##..# ##.## #..## .###.");
        add("🔱", "#.#.# #.#.# .###. ..#.. ..#..");
    }

    private CosmeticBadges() {
    }

    private record Run(int x, int y, int width, int layer) {
    }

    interface Fill {
        void fill(int x1, int y1, int x2, int y2, int argb);
    }

    static boolean known(int codePoint) {
        return ICONS.containsKey(codePoint);
    }

    /** Draws a {@link #known} badge at the top of its line, tinted with the color of its glyph. */
    static void draw(GuiGraphics g, int codePoint, int rgb, int x, int y, int alpha) {
        // Unmanaged, every run would be a draw call of its own.
        g.drawManaged(() -> paint(g::fill, codePoint, rgb, x, y, alpha));
    }

    static void paint(Fill to, int codePoint, int rgb, int x, int y, int alpha) {
        int opaque = alpha << 24;
        int[] colors = new int[LAYERS];
        colors[SHADOW] = alpha * 150 / 255 << 24;
        colors[LIGHT] = opaque | mix(rgb, 0xFFFFFF, 0.18F);
        colors[DARK] = opaque | mix(rgb, 0x000000, 0.2F);
        colors[INK_SHADOW] = opaque | mix(rgb, 0x000000, 0.55F);
        colors[INK] = opaque | 0xFFFFFF;
        for (Run run : ICONS.get(codePoint)) {
            to.fill(x + run.x(), y + run.y(), x + run.x() + run.width(), y + run.y() + 1, colors[run.layer()]);
        }
    }

    private static int mix(int from, int to, float part) {
        int mixed = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int channel = from >> shift & 0xFF;
            mixed |= Math.round(channel + ((to >> shift & 0xFF) - channel) * part) << shift;
        }
        return mixed;
    }

    // Each pixel belongs to one layer only, so that a fading badge does not show the layers below.
    private static void add(String glyph, String art) {
        String[] ink = art.split(" ");
        List<Run> runs = new ArrayList<>();
        for (int y = 0; y < SIZE; y++) {
            int start = 0;
            for (int x = 1; x <= SIZE; x++) {
                int layer = layer(ink, start, y);
                if (x == SIZE || layer(ink, x, y) != layer) {
                    if (layer >= 0) {
                        runs.add(new Run(start, y, x - start, layer));
                    }
                    start = x;
                }
            }
        }
        ICONS.put(glyph.codePointAt(0), List.copyOf(runs));
    }

    private static int layer(String[] ink, int x, int y) {
        if (ink(ink, x - 1, y - 1)) {
            return INK;
        }
        if (ink(ink, x - 1, y - 2)) {
            return INK_SHADOW;
        }
        if (disc(x, y)) {
            return y < 4 ? LIGHT : DARK;
        }
        return disc(x - 1, y - 1) ? SHADOW : -1;
    }

    private static boolean ink(String[] ink, int x, int y) {
        return y >= 0 && y < ink.length && x >= 0 && x < ink[y].length() && ink[y].charAt(x) == '#';
    }

    private static boolean disc(int x, int y) {
        boolean inside = x >= 0 && x < DISC && y >= 0 && y < DISC;
        return inside && !((x == 0 || x == DISC - 1) && (y == 0 || y == DISC - 1));
    }
}
