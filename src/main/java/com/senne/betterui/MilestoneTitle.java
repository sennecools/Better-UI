package com.senne.betterui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FastColor;
import org.jetbrains.annotations.Nullable;

/** The word above the level of a milestone, in the letters of the level number, with a diamond and a line on both sides. */
final class MilestoneTitle {
    static final String WORD = "MILESTONE";
    /** When the first letter starts to drop, just after the new level lands. */
    static final float START = LevelUpMotion.SLAM + 0.2F;
    /** The middle of the letters above the middle of the level, and how far the title reaches, in mock-up pixels. */
    static final int ABOVE = 116;
    static final int REACH = 157;

    // Mock-up pixels per font pixel of the title and per pixel of the lines and diamonds.
    private static final int FONT_SIZE = 6;
    private static final int PIXEL = 4;
    private static final int MARGIN = 4;
    private static final int LONGEST_LINE = 40;
    private static final int SHORTEST_LINE = 10;
    private static final int LOOSE = 6;
    private static final int DIAMOND = 4;
    // From the end of the word to the middle of the diamond, and from there to the line.
    private static final int DIAMOND_GAP = 7;
    private static final int LINE_GAP = 6;
    private static final int WHITE = 0xFFFFFF;

    // The game's own M and N close up when they are made bold.
    private static final String[] M = {"##...##", "###.###", "#######", "##.#.##", "##...##", "##...##", "##...##"};
    private static final String[] N = {"##...##", "###..##", "####.##", "##.####", "##..###", "##...##", "##...##"};

    /** Screen pixels per font pixel, and how many pixels long each line is. */
    record Fit(int size, int line) {
    }

    /** How far the line is out, from 0 to 1, the radius of the diamond and the opacity of both. */
    record Side(float line, float diamond, float alpha) {
    }

    private MilestoneTitle() {
    }

    /** The bold ink of a letter by column and row, or null for a letter that comes from the game's font. */
    @Nullable
    static boolean[][] shape(char c) {
        String[] rows = c == 'M' ? M : c == 'N' ? N : null;
        if (rows == null) {
            return null;
        }
        boolean[][] ink = new boolean[rows[0].length()][rows.length];
        for (int x = 0; x < ink.length; x++) {
            for (int y = 0; y < rows.length; y++) {
                ink[x][y] = rows[y].charAt(x) == '#';
            }
        }
        return ink;
    }

    static void draw(GuiGraphics g, int cx, int cy, float unit, float screen, LevelPalette palette, float t,
            float leave) {
        if (t <= START || leave >= 1) {
            return;
        }
        float mock = unit * screen;
        int pixel = Math.max(1, Math.round(PIXEL * mock));
        int advance = 0;
        for (int i = 0; i < WORD.length(); i++) {
            advance += LevelUpOverlay.titleAdvance(WORD.charAt(i));
        }
        int room = Math.round((g.guiWidth() - 2 * MARGIN) * screen);
        Fit fit = fit(advance, room, Math.max(1, Math.round(FONT_SIZE * mock)), pixel);
        boolean moving = ChatConfig.chatAnimations();
        int word = word(advance, fit.size());
        g.pose().pushPose();
        g.pose().translate(cx, Math.round((cy - ABOVE * unit) * screen) / screen, 0);
        g.pose().scale(1 / screen, 1 / screen, 1);
        Side side = side(t, leave, moving);
        if (side.line() > 0 && side.alpha() > 0) {
            g.drawManaged(() -> {
                side(g, -1, word, pixel, fit.line(), side, palette);
                side(g, 1, word, pixel, fit.line(), side, palette);
            });
        }
        float x = -word / 2;
        for (int i = 0; i < WORD.length(); i++) {
            char c = WORD.charAt(i);
            int step = LevelUpOverlay.titleAdvance(c) * fit.size();
            float middle = x + step / 2F;
            LevelUpMotion.Letter at = letter(i, (middle + word / 2F) / mock, t, leave, moving);
            if (at != null) {
                LevelUpOverlay.titleLetter(g, c, fit.size(), new LevelUpMotion.Letter(middle, at.y() * mock,
                        at.scale(), at.angle(), at.alpha(), at.flash()));
            }
            x += step + gap(fit.size());
        }
        g.flush();
        g.pose().popPose();
    }

    /** Letter {@code index} from its resting place, in mock-up pixels; null before it shows. */
    @Nullable
    static LevelUpMotion.Letter letter(int index, float fromFirst, float t, float leave, boolean moving) {
        float since = t - START;
        if (!moving) {
            return since > 0 ? new LevelUpMotion.Letter(0, 0, 1, 0, 1 - leave, 0) : null;
        }
        float u = (since - index * 0.045F) / 0.3F;
        if (u <= 0) {
            return null;
        }
        float in = LevelUpMotion.back(u, 2);
        float wave = (float) Math.sin(since * 4.2F - index * 0.5F) * 1.5F * (1 - leave);
        float sweep = Math.min(1, sweep(since - 0.75F, fromFirst) + sweep(since - 2.6F, fromFirst));
        return new LevelUpMotion.Letter(0, -(1 - easeOut(u)) * 46 + wave - leave * 30, 1.9F - 0.9F * in,
                (1 - in) * (index % 2 == 1 ? -20 : 20), LevelUpMotion.clamp(u * 3) * (1 - leave),
                Math.max(1 - LevelUpMotion.clamp(u), sweep) * 0.8F);
    }

    static Side side(float t, float leave, boolean moving) {
        float since = t - START;
        if (!moving) {
            return since > 0 ? new Side(1, DIAMOND, 1 - leave) : new Side(0, 0, 0);
        }
        float open = since - 0.3F;
        if (open <= 0) {
            return new Side(0, 0, 0);
        }
        return new Side(easeOut(open / 0.4F) * (1 - leave),
                DIAMOND * LevelUpMotion.back(open / 0.35F, 2.5F) * (1 - leave), 1);
    }

    /** The lines get shorter first and disappear when little is left of them; only then the letters get smaller. */
    static Fit fit(int advance, int room, int size, int pixel) {
        for (int smaller = size; smaller > 0; smaller--) {
            int spare = room - wide(advance, smaller, pixel, 0);
            if (spare >= 0) {
                int line = Math.min(LONGEST_LINE, spare / (2 * pixel));
                return new Fit(smaller, line < SHORTEST_LINE ? 0 : line);
            }
        }
        return new Fit(1, 0);
    }

    /** The width of the whole title in screen pixels, with the outlines and the overshoot of the diamonds. */
    static int wide(int advance, int size, int pixel, int line) {
        return word(advance, size) + 1 + 2 * pixel * (DIAMOND_GAP + LINE_GAP + 1 + line);
    }

    /** The last pixels of a line stand loose from it. */
    static boolean lit(int place, int line) {
        int end = place - (line - LOOSE);
        return place >= 0 && place < line && (end < 0 || end % 2 == 0);
    }

    private static int word(int advance, int size) {
        return advance * size + (WORD.length() - 1) * gap(size);
    }

    private static int gap(int size) {
        return Math.round(size / 3F);
    }

    private static float sweep(float since, float fromFirst) {
        return Math.max(0, 1 - Math.abs(since * 900 - fromFirst - 20) / 60);
    }

    private static float easeOut(float t) {
        float u = 1 - LevelUpMotion.clamp(t);
        return 1 - u * u * u;
    }

    private static void side(GuiGraphics g, int direction, int word, int pixel, int line, Side side,
            LevelPalette palette) {
        int alpha = (int) (side.alpha() * 255) << 24;
        int dark = alpha | palette.dark() & WHITE;
        int radius = Math.round(side.diamond());
        int out = (int) (line * side.line());
        int thick = Math.round(line * 0.4F);
        g.pose().pushPose();
        g.pose().translate(direction * (word / 2 + DIAMOND_GAP * pixel), 0, 0);
        g.pose().scale(pixel, pixel, 1);
        // The outline of all pixels comes first, so none of it covers a neighbour.
        for (int i = 0; i < out; i++) {
            if (lit(i, line)) {
                int x = direction * (i + LINE_GAP);
                g.fill(x - 1, -2, x + 2, i < thick ? 3 : 2, dark);
            }
        }
        for (int y = -radius; y <= radius; y++) {
            int half = radius - Math.abs(y);
            g.fill(-half - 1, y - 1, half + 2, y + 2, dark);
        }
        for (int i = 0; i < out; i++) {
            if (lit(i, line)) {
                int x = direction * (i + LINE_GAP);
                int color = mix(palette.secondary(), palette.primary(), (float) i / line);
                g.fill(x, -1, x + 1, i < thick ? 2 : 1, alpha | color);
                if (i < thick) {
                    g.fill(x, -1, x + 1, 0, alpha | mix(color, WHITE, 0.6F));
                }
            }
        }
        for (int y = -radius; y <= radius; y++) {
            int half = radius - Math.abs(y);
            for (int x = -half; x <= half; x++) {
                boolean edge = y >= 0 && Math.abs(x) + y >= radius - 1;
                int color = edge ? mix(palette.secondary(), 0, 0.25F)
                        : mix(palette.secondary(), WHITE, y < 0 && x <= 0 ? 0.85F : 0.35F);
                g.fill(x, y, x + 1, y + 1, alpha | color);
            }
        }
        g.pose().popPose();
    }

    private static int mix(int from, int to, float part) {
        return FastColor.ARGB32.lerp(part, from, to) & WHITE;
    }
}
