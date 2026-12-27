package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/** The pictures of the shop screens: pixel icons, panels, piles, slots and bars. */
final class ShopArt {
    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final float ITEM_Z = 150;
    private static final int OVER_ITEM_Z = 200;
    private static final float DIM = 0.65F;
    private static final int DASH = 3;
    private static final int GLOW_SLICES = 32;
    private static final int[] GLOW_ALPHA = {46, 31, 17, 7, 0};
    private static final int PILE = 5;
    private static final float[] PILE_SCALES = {2, 1.5F, 1};
    private static final int COIN_ROWS = 3;
    private static final int COIN_STEP = 12;
    private static final int COIN_ROW = 10;

    private ShopArt() {
    }

    enum Icon {
        PEN("......##.", ".....#.##", "....#.#.#", "...#.#.#.", "..#.#.#..", ".#.#.#...", "##.#.....", "###......"),
        COIN("..####..", ".######.", "###..###", "##.##.##", "##.##.##", "###..###", ".######.", "..####.."),
        STAR("....#....", "....#....", "...###...", "#########", ".#######.", "..#####..", "..#####..", ".##...##.", ".#.....#."),
        RIGHT("..#....", "..##...", "#####..", "######.", "#####..", "..##...", "..#...."),
        LEFT("....#..", "...##..", "..#####", ".######", "..#####", "...##..", "....#.."),
        BIN("..###..", "#######", ".#.#.#.", ".#.#.#.", ".#.#.#.", ".#.#.#.", ".#####."),
        EYE("..#####..", ".#.....#.", "#...#...#", "#..###..#", "#...#...#", ".#.....#.", "..#####.."),
        PLUS("...##...", "...##...", "...##...", "########", "########", "...##...", "...##...", "...##..."),
        MAIL("#########", "##.....##", "#.#...#.#", "#..#.#..#", "#...#...#", "#.......#", "#########"),
        BACK("...#...", "..##...", ".######", "#######", ".######", "..##...", "...#..."),
        SHOPS(".#######.", "#########", "#.#.#.#.#", "#.......#", "#.......#", "#########", "#.......#");

        private final int width;
        private final int height;
        private final List<Rect> runs;

        Icon(String... rows) {
            width = rows[0].length();
            height = rows.length;
            runs = runs(rows);
        }

        int width() {
            return width;
        }

        int height() {
            return height;
        }

        /** The horizontal lines of the icon at scale 1, each one pixel high. */
        List<Rect> runs() {
            return runs;
        }

        private static List<Rect> runs(String[] rows) {
            List<Rect> runs = new ArrayList<>();
            for (int y = 0; y < rows.length; y++) {
                String row = rows[y];
                for (int start = row.indexOf('#'); start >= 0; ) {
                    int gap = row.indexOf('.', start);
                    int end = gap < 0 ? row.length() : gap;
                    runs.add(new Rect(start, y, end - start, 1));
                    start = row.indexOf('#', end);
                }
            }
            return List.copyOf(runs);
        }
    }

    static void icon(GuiGraphics g, Icon icon, int x, int y, int scale, int color) {
        together(g, () -> runs(g, icon, x, y, scale, color));
    }

    /** Has cut corners; a color of 0 leaves that part out. */
    static void panel(GuiGraphics g, Rect r, int fill, int outline) {
        together(g, () -> {
            box(g, r.x() + 1, r.y(), r.width() - 2, r.height(), fill);
            box(g, r.x(), r.y() + 1, 1, r.height() - 2, fill);
            box(g, r.right() - 1, r.y() + 1, 1, r.height() - 2, fill);
            box(g, r.x() + 1, r.y(), r.width() - 2, 1, outline);
            box(g, r.x() + 1, r.bottom() - 1, r.width() - 2, 1, outline);
            box(g, r.x(), r.y() + 1, 1, r.height() - 2, outline);
            box(g, r.right() - 1, r.y() + 1, 1, r.height() - 2, outline);
        });
    }

    static void dashed(GuiGraphics g, Rect r, int color) {
        together(g, () -> {
            for (int at = 0; at < r.width(); at += 2 * DASH) {
                int length = Math.min(DASH, r.width() - at);
                box(g, r.x() + at, r.y(), length, 1, color);
                box(g, r.x() + at, r.bottom() - 1, length, 1, color);
            }
            for (int at = 0; at < r.height(); at += 2 * DASH) {
                int length = Math.min(DASH, r.height() - at);
                box(g, r.x(), r.y() + at, 1, length, color);
                box(g, r.right() - 1, r.y() + at, 1, length, color);
            }
        });
    }

    /** Soft light that is gone at the radius. */
    static void glow(GuiGraphics g, int cx, int cy, int radius, int color) {
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        float step = (float) radius / (GLOW_ALPHA.length - 1);
        for (int slice = 0; slice < GLOW_SLICES; slice += 2) {
            out.addVertex(pose, cx, cy, 0).setColor(MenuPainter.alpha(color, GLOW_ALPHA[0]));
            for (int point = slice; point <= slice + 2; point++) {
                rim(out, pose, cx, cy, step, point, MenuPainter.alpha(color, GLOW_ALPHA[1]));
            }
        }
        for (int ring = 1; ring < GLOW_ALPHA.length - 1; ring++) {
            int inner = MenuPainter.alpha(color, GLOW_ALPHA[ring]);
            int outer = MenuPainter.alpha(color, GLOW_ALPHA[ring + 1]);
            for (int slice = 0; slice < GLOW_SLICES; slice++) {
                rim(out, pose, cx, cy, step * ring, slice, inner);
                rim(out, pose, cx, cy, step * (ring + 1), slice, outer);
                rim(out, pose, cx, cy, step * (ring + 1), slice + 1, outer);
                rim(out, pose, cx, cy, step * ring, slice + 1, inner);
            }
        }
        g.flush();
    }

    /** Without its count. The shade is how much of the color behind covers the item: 0 is none, 1 hides it. */
    static void item(GuiGraphics g, Font font, ItemStack stack, int x, int y, float scale, float shade, int behind) {
        if (stack.isEmpty()) {
            return;
        }
        g.pose().pushPose();
        // Items sit at z 150, so a scaled one is pulled back to stay below tooltips at z 400.
        g.pose().translate(x, y, -ITEM_Z * (scale - 1));
        g.pose().scale(scale, scale, scale);
        g.renderItem(stack, 0, 0);
        g.renderItemDecorations(font, stack, 0, 0, "");
        g.pose().popPose();
        if (shade > 0) {
            int size = Math.round(ITEM * scale);
            g.fill(x, y, x + size, y + size, OVER_ITEM_Z, MenuPainter.alpha(behind, Math.round(255 * Math.min(shade, 1))));
        }
    }

    static void slot(GuiGraphics g, Font font, Rect r, ItemStack stack, boolean dim) {
        together(g, () -> {
            box(g, r.x(), r.y(), r.width(), r.height(), UiPalette.BORDER);
            box(g, r.x() + 1, r.y() + 1, r.width() - 2, r.height() - 2, UiPalette.BACKDROP);
        });
        item(g, font, stack, r.x() + 1, r.y() + 1, (r.width() - 2F) / ITEM, dim ? DIM : 0, UiPalette.BACKDROP);
        if (stack.getCount() > 1) {
            String count = Integer.toString(stack.getCount());
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            text(g, font, count, r.right() - font.width(count), r.bottom() - GLYPH, 1, dim ? UiPalette.DISABLED : UiPalette.TEXT);
            g.pose().popPose();
        }
    }

    /** As many items as the stack has, at most five, in the middle. Draws nothing when they do not fit. */
    static void pile(GuiGraphics g, Font font, ItemStack stack, Rect r) {
        int last = Math.min(stack.getCount(), PILE) - 1;
        for (float scale : PILE_SCALES) {
            int size = Math.round(ITEM * scale);
            int step = Math.round(3.5F * scale);
            int lift = last > 0 ? Math.round(1.5F * scale) : 0;
            int width = size + last * step;
            int height = size + lift;
            if (width > r.width() || height > r.height()) {
                continue;
            }
            int left = r.x() + (r.width() - width) / 2;
            int top = r.y() + (r.height() - height) / 2;
            for (int i = 0; i <= last; i++) {
                g.pose().pushPose();
                // Blocks have depth: without a step towards the viewer they would cut through each other.
                g.pose().translate(0, 0, (i - last / 2F) * 5 * scale);
                item(g, font, stack, left + i * step, top + (i % 2 == 0 ? lift : 0), scale, 0, 0);
                g.pose().popPose();
            }
            return;
        }
    }

    /** A stack of coins in the middle, with fewer rows in a low or narrow place. */
    static void coins(GuiGraphics g, Rect r) {
        int gapX = COIN_STEP - Icon.COIN.width();
        int gapY = COIN_ROW - Icon.COIN.height();
        int rows = Math.min(COIN_ROWS, Math.min((r.width() + gapX) / COIN_STEP, (r.height() + gapY) / COIN_ROW));
        int top = r.y() + (r.height() - (rows * COIN_ROW - gapY)) / 2;
        together(g, () -> {
            for (int row = 0; row < rows; row++) {
                int left = r.x() + (r.width() - (rows * COIN_STEP - gapX)) / 2 + (rows - 1 - row) * COIN_STEP / 2;
                for (int i = 0; i <= row; i++) {
                    runs(g, Icon.COIN, left + i * COIN_STEP, top + row * COIN_ROW, 1, UiPalette.GOLD);
                }
            }
        });
    }

    /** One block per place over the whole width, the first ones filled. */
    static void pieces(GuiGraphics g, Rect r, int filled, int places, int color) {
        int gap = r.width() >= 4 * places ? 2 : 1;
        together(g, () -> {
            for (int i = 0; i < places; i++) {
                int left = i * (r.width() + gap) / places;
                int right = (i + 1) * (r.width() + gap) / places - gap;
                box(g, r.x() + left, r.y(), right - left, r.height(), i < filled ? color : UiPalette.BORDER);
            }
        });
    }

    static void bar(GuiGraphics g, Rect r, double fraction, int color) {
        int length = (int) (r.width() * Math.clamp(fraction, 0, 1));
        together(g, () -> {
            box(g, r.x(), r.y(), r.width(), r.height(), UiPalette.BACKDROP);
            box(g, r.x(), r.y(), fraction > 0 ? Math.max(1, length) : 0, r.height(), color);
        });
    }

    /** At the depth of the pose: lift it to z 200 for a text over an item. */
    static void text(GuiGraphics g, Font font, String value, int x, int y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        // Dark text is for a bright fill, where a shadow only smears it.
        g.drawString(font, value, 0, 0, color, color != UiPalette.BACKDROP);
        g.pose().popPose();
    }

    /** The first scale at which the text fits, else 0. */
    static float scaleFor(Font font, String value, int room, float... largestFirst) {
        int width = font.width(value);
        for (float scale : largestFirst) {
            if (width * scale <= room) {
                return scale;
            }
        }
        return 0;
    }

    /** The first text that fits, else nothing, so a number is never cut. */
    static String fitting(Font font, List<String> longestFirst, int room) {
        return longestFirst.stream().filter(value -> font.width(value) <= room).findFirst().orElse("");
    }

    static int color(ShopFacts.Level level) {
        return switch (level) {
            case OUT -> UiPalette.RED;
            case LOW -> UiPalette.ORANGE;
            case GOOD -> UiPalette.GREEN;
        };
    }

    // On its own every fill is a draw call; this makes it one for the whole part.
    @SuppressWarnings("deprecation")
    private static void together(GuiGraphics g, Runnable fills) {
        g.drawManaged(fills);
    }

    private static void runs(GuiGraphics g, Icon icon, int x, int y, int scale, int color) {
        for (Rect run : icon.runs()) {
            box(g, x + run.x() * scale, y + run.y() * scale, run.width() * scale, scale, color);
        }
    }

    private static void box(GuiGraphics g, int x, int y, int width, int height, int color) {
        if (width > 0 && height > 0 && color != 0) {
            g.fill(x, y, x + width, y + height, color);
        }
    }

    private static void rim(VertexConsumer out, Matrix4f pose, int cx, int cy, float radius, int point, int color) {
        // Counterclockwise on screen, because the back of a triangle is not drawn.
        float angle = -Mth.TWO_PI * point / GLOW_SLICES;
        out.addVertex(pose, cx + Mth.cos(angle) * radius, cy + Mth.sin(angle) * radius, 0).setColor(color);
    }
}
