package com.senne.betterui;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** The drawn parts of our screens: pixel icons, panels, piles, slots, bars, rings, blocks and buttons. */
final class ShopArt {
    private static final int GLYPH = 8;
    private static final int CAPITAL = 7;
    private static final int ITEM = 16;
    private static final float ITEM_Z = 150;
    private static final int OVER_ITEM_Z = 200;
    private static final float DIM = 0.65F;
    private static final float LIP_SHADE = 0.45F;
    private static final int DASH = 3;
    private static final int GLOW_SLICES = 32;
    private static final int[] GLOW_ALPHA = {46, 31, 17, 7, 0};
    private static final int PILE = 5;
    private static final float[] PILE_SCALES = {2, 1.5F, 1};
    private static final int COIN_ROWS = 3;
    private static final int COIN_STEP = 12;
    private static final int COIN_ROW = 10;
    private static final int CHIP_GAP = 3;
    private static final float ARC_STEP = 6;
    private static final float LEAST_TURN = 3;
    private static final int NEEDLE_HUB = 6;
    private static final int BADGE_FILL = 0xFF16303F;
    private static final int HEAP = 6;
    private static final float[] HEAP_SCALES = {2.5F, 2, 1.5F, 1};
    private static final float HEAP_DEPTH = 12.5F;
    private static final float EMPTY_PLACE = 0.8F;
    private static final int PRISM_TOP = 0xFFF2F2F2;
    private static final int PRISM_EDGE = 0xFFB3B3B3;
    private static final int PRISM_LEFT = 0xFF9E9E9E;
    private static final int PRISM_RIGHT = 0xFF737373;
    private static final int STEP_EDGE = 3;
    private static final int STEP_NUMBER = 21;
    private static final int SILVER = 0xFFB9C4D6;
    private static final int BRONZE = 0xFFC98553;
    private static final int SKIN = 64;
    private static final int SKIN_PART = 8;
    private static final float CUBE_HEIGHT = 1.14F;
    private static final int BUTTON_PAD = 4;
    private static final float BUTTON_LINE = 16;
    private static final float[] BUTTON_SCALES = {2, 1.5F, 1};
    private static final int COIN_RIM = 0xFFF7BF45;
    /** Every color of a coin that is not grey. */
    static final Set<Integer> COIN_INKS = Stream.concat(Stream.of(COIN_RIM), Icon.COIN.shades.stream().map(Shade::color))
            .collect(Collectors.toUnmodifiableSet());
    private static final ResourceLocation ORB = ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png");
    /** The orb texture is grey; the game itself tints it between green and yellow. */
    private static final int ORB_TINT = 0xFFC8FF3C;
    /** The smallest orb of the texture is 8 pixels in the middle of the first of its 4 by 4 cells. */
    private static final float ORB_FROM = 4 / 64F;
    private static final float ORB_TO = 12 / 64F;

    private ShopArt() {
    }

    enum Icon {
        PEN("......##.", ".....#.##", "....#.#.#", "...#.#.#.", "..#.#.#..", ".#.#.#...", "##.#.....", "###......"),
        COIN("..aaaa..", ".abbeea.", "abebdeec", "abebdeec", "aeebdeec", "aeebdedc", ".ceeddc.", "..cccc.."),
        STAR("....#....", "....#....", "...###...", "#########", ".#######.", "..#####..", "..#####..", ".##...##.", ".#.....#."),
        RIGHT("..#....", "..##...", "#####..", "######.", "#####..", "..##...", "..#...."),
        LEFT("....#..", "...##..", "..#####", ".######", "..#####", "...##..", "....#.."),
        BIN("..###..", "#######", ".#.#.#.", ".#.#.#.", ".#.#.#.", ".#.#.#.", ".#####."),
        EYE("..#####..", ".#.....#.", "#...#...#", "#..###..#", "#...#...#", ".#.....#.", "..#####.."),
        PLUS("...##...", "...##...", "...##...", "########", "########", "...##...", "...##...", "...##..."),
        MAIL("#########", "##.....##", "#.#...#.#", "#..#.#..#", "#...#...#", "#.......#", "#########"),
        BACK("...#...", "..##...", ".######", "#######", ".######", "..##...", "...#..."),
        SHOPS(".#######.", "#########", "#.#.#.#.#", "#.......#", "#.......#", "#########", "#.......#"),
        CHECK("......##", ".....##.", "#...##..", "##.##...", ".###....", "..#....."),
        CLOCK("..####..", ".#....#.", "#..#...#", "#..#...#", "#..###.#", "#......#", ".#....#.", "..####.."),
        PIN("..###..", "..###..", "..###..", ".#####.", "#######", "...#...", "...#..."),
        DICE("########", "#......#", "#.#..#.#", "#......#", "#.#..#.#", "#......#", "########"),
        XP(".######.", "########", "########", "########", "########", "########", "########", ".######."),
        FLAME("...#....", "...##...", "..###...", ".####.#.", ".######.", "########", "###..###", "##....##", ".#....#."),
        CROWN("#...#...#", "##.###.##", "#########", "#########", ".#######."),
        FIND(".####...", "#....#..", "#....#..", "#....#..", ".####...", "....##..", ".....##.", "......##"),
        LINK("..#####", "....###", "...#.##", "..#...#", ".#.....", "#......"),
        REFRESH("..####.#", ".#....##", "#....###", "#.......", "#......#", ".#....#.", "..####.."),
        HEART(".##.##.", "#######", "#######", "#######", ".#####.", "..###..", "...#..."),
        HEART_OPEN(".##.##.", "#..#..#", "#.....#", "#.....#", ".#...#.", "..#.#..", "...#..."),
        SORT("########", "........", "######..", "........", "####....", "........", "##......"),
        LOCK(".###.", "#...#", "#...#", "#####", "##.##", "##.##", "#####"),
        GEAR("....###....", ".##.###.##.", ".#########.", "..###.###..", "####...####", "###.....###", "####...####", "..###.###..",
                ".#########.", ".##.###.##.", "....###...."),
        CROSS("##...##", "###.###", ".#####.", "..###..", ".#####.", "###.###", "##...##"),
        SHIELD("#######", "#.....#", "#.....#", "#.....#", ".#...#.", "..#.#..", "...#...");

        private final int width;
        private final int height;
        private final List<Rect> runs;
        private final List<Shade> shades;

        Icon(String... rows) {
            width = rows[0].length();
            height = rows.length;
            runs = runs(rows);
            shades = shades(rows);
        }

        int width() {
            return width;
        }

        int height() {
            return height;
        }

        /** The horizontal lines of the whole shape at scale 1, each one pixel high. */
        List<Rect> runs() {
            return runs;
        }

        private static List<Rect> runs(String[] rows) {
            List<Rect> runs = new ArrayList<>();
            for (int y = 0; y < rows.length; y++) {
                String row = rows[y].replaceAll("[^.]", "#");
                for (int start = row.indexOf('#'); start >= 0; ) {
                    int gap = row.indexOf('.', start);
                    int end = gap < 0 ? row.length() : gap;
                    runs.add(new Rect(start, y, end - start, 1));
                    start = row.indexOf('#', end);
                }
            }
            return List.copyOf(runs);
        }

        private static List<Shade> shades(String[] rows) {
            List<Shade> shades = new ArrayList<>();
            for (int y = 0; y < rows.length; y++) {
                String row = rows[y];
                for (int x = 0; x < row.length(); ) {
                    char ink = row.charAt(x);
                    int start = x;
                    while (x < row.length() && row.charAt(x) == ink) {
                        x++;
                    }
                    if (ink >= 'b' && ink <= 'e') {
                        shades.add(new Shade(new Rect(start, y, x - start, 1), ink(ink)));
                    }
                }
            }
            return List.copyOf(shades);
        }

        // The inks of the large coin in FlipArt; its rim, a, is the base under the others.
        private static int ink(char ink) {
            return switch (ink) {
                case 'b' -> 0xFFFFF0A6;
                case 'c' -> 0xFF8A4F14;
                case 'd' -> 0xFFC97F22;
                case 'e' -> 0xFFE9A733;
                default -> throw new IllegalArgumentException("Unknown ink: " + ink);
            };
        }
    }

    /** From our coordinates to screen pixels in one direction. */
    private record Axis(float scale, float shift) {
        static final Axis WHOLE = new Axis(1, 0);
        private static final float NOISE = 0.001F;

        /** The nearest edge of a screen pixel; a half goes down, just as the graphics card fills an area. */
        float snap(float at) {
            return (Mth.ceil(at * scale + shift - 0.5F - NOISE) - shift) / scale;
        }

        /** As thick everywhere, whatever pixel it starts on. */
        float line() {
            return Math.max(1, Math.round(scale)) / scale;
        }
    }

    /** The sides of a part; at a fractional GUI scale they lie on whole screen pixels. */
    private record Edges(Axis across, Axis down, float left, float top, float right, float bottom) {
        static Edges of(GuiGraphics g, Rect r) {
            Axis across = Axis.WHOLE;
            Axis down = Axis.WHOLE;
            Minecraft client = Minecraft.getInstance();
            Window window = client == null ? null : client.getWindow();
            float scale = window == null ? 1 : (float) window.getGuiScale();
            Matrix4f pose = g.pose().last().pose();
            boolean straight = pose.m01() == 0 && pose.m10() == 0 && pose.m00() > 0 && pose.m11() > 0;
            if (scale != Math.round(scale) && straight) {
                across = new Axis(scale * pose.m00(), scale * pose.m30());
                down = new Axis(scale * pose.m11(), scale * pose.m31());
            }
            return new Edges(across, down, across.snap(r.x()), down.snap(r.y()), across.snap(r.right()), down.snap(r.bottom()));
        }

        /** What a line of one pixel around it leaves free. */
        Edges inside() {
            return new Edges(across, down, left + across.line(), top + down.line(), right - across.line(), bottom - down.line());
        }

        boolean whole() {
            return across == Axis.WHOLE;
        }
    }

    /** One line of a picture in its own color, over the shape of the icon. */
    private record Shade(Rect run, int color) {
    }

    enum Look {
        PRIMARY(UiPalette.CYAN, 0, UiPalette.BACKDROP, UiPalette.BACKDROP, MenuPainter.alpha(UiPalette.TEXT, 0x40)),
        GOLD(UiPalette.GOLD, 0, UiPalette.BACKDROP, UiPalette.BACKDROP, MenuPainter.alpha(UiPalette.TEXT, 0x40)),
        /** A main button right after the server said that the purchase went through. */
        BOUGHT(UiPalette.GREEN, 0, UiPalette.BACKDROP, UiPalette.BACKDROP, MenuPainter.alpha(UiPalette.TEXT, 0x40)),
        QUIET(UiPalette.BACKDROP, UiPalette.BORDER, UiPalette.TEXT, UiPalette.MUTED, MenuPainter.alpha(UiPalette.CYAN, 0x30)),
        OUTLINED(UiPalette.BACKDROP, UiPalette.CYAN, UiPalette.CYAN, UiPalette.CYAN, MenuPainter.alpha(UiPalette.CYAN, 0x30)),
        DANGER(0xFF2A1A26, 0, UiPalette.RED, UiPalette.RED, MenuPainter.alpha(UiPalette.RED, 0x30)),
        OFF(UiPalette.BACKDROP, 0, UiPalette.DISABLED, UiPalette.DISABLED, 0);

        private final int fill;
        private final int outline;
        private final int text;
        private final int icon;
        private final int light;

        Look(int fill, int outline, int text, int icon, int light) {
            this.fill = fill;
            this.outline = outline;
            this.text = text;
            this.icon = icon;
            this.light = light;
        }

        int text() {
            return text;
        }
    }

    /** What stands on a button; the label can be empty. */
    private record Caption(@Nullable Icon icon, String label, float scale) {
        int iconScale() {
            return Math.max(1, (int) scale);
        }

        int iconWidth() {
            return icon == null ? 0 : (icon.width() + (label.isEmpty() ? 0 : BUTTON_PAD)) * iconScale();
        }

        int width(Font font) {
            return iconWidth() + Math.round(font.width(label) * scale);
        }

        float height() {
            return Math.max(label.isEmpty() ? 0 : GLYPH * scale, icon == null ? 0 : icon.height() * iconScale());
        }
    }

    /** The coin and the orb keep their own colors, and only turn grey for {@link UiPalette#MUTED} and {@link UiPalette#DISABLED}. */
    static void icon(GuiGraphics g, Icon icon, int x, int y, int scale, int color) {
        together(g, () -> paint(g, icon, x, y, scale, color));
    }

    /** Has cut corners; a color of 0 leaves that part out. */
    static void panel(GuiGraphics g, Rect r, int fill, int outline) {
        together(g, () -> plate(g, r, fill, outline));
    }

    /** With square corners. */
    static void outline(GuiGraphics g, Rect r, int color) {
        Edges out = Edges.of(g, r);
        if (out.whole()) {
            g.renderOutline(r.x(), r.y(), r.width(), r.height(), color);
            return;
        }
        Edges in = out.inside();
        together(g, () -> {
            area(g, out.left(), out.top(), out.right(), in.top(), color);
            area(g, out.left(), in.bottom(), out.right(), out.bottom(), color);
            area(g, out.left(), in.top(), in.left(), in.bottom(), color);
            area(g, in.right(), in.top(), out.right(), in.bottom(), color);
        });
    }

    static void dashed(GuiGraphics g, Rect r, int color) {
        Edges out = Edges.of(g, r);
        Edges in = out.inside();
        together(g, () -> {
            for (int at = 0; at < r.width(); at += 2 * DASH) {
                float from = out.across().snap(r.x() + at);
                float to = out.across().snap(r.x() + Math.min(at + DASH, r.width()));
                area(g, from, out.top(), to, in.top(), color);
                area(g, from, in.bottom(), to, out.bottom(), color);
            }
            for (int at = 0; at < r.height(); at += 2 * DASH) {
                float from = out.down().snap(r.y() + at);
                float to = out.down().snap(r.y() + Math.min(at + DASH, r.height()));
                area(g, out.left(), from, in.left(), to, color);
                area(g, in.right(), from, out.right(), to, color);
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
        slot(g, font, r, stack, dim ? DIM : 0, UiPalette.BACKDROP, UiPalette.BORDER, dim ? UiPalette.DISABLED : UiPalette.TEXT);
    }

    static void slot(GuiGraphics g, Font font, Rect r, ItemStack stack, float shade, int fill, int outline, int ink) {
        Edges out = Edges.of(g, r);
        Edges in = out.inside();
        together(g, () -> {
            area(g, out.left(), out.top(), out.right(), out.bottom(), outline);
            area(g, in.left(), in.top(), in.right(), in.bottom(), fill);
        });
        if (stack.isEmpty()) {
            return;
        }
        item(g, font, stack, r.x() + 1, r.y() + 1, (r.width() - 2F) / ITEM, 0, 0);
        g.pose().pushPose();
        g.pose().translate(0, 0, OVER_ITEM_Z);
        if (shade > 0) {
            together(g, () -> area(g, in.left(), in.top(), in.right(), in.bottom(), MenuPainter.alpha(fill, Math.round(255 * shade))));
        }
        if (stack.getCount() > 1) {
            String count = Integer.toString(stack.getCount());
            // At a whole scale the shadow lies on the border, as in the game; at others that looks like a break in the line.
            Edges room = out.whole() ? out : in;
            text(g, font, count, out.across().snap(room.right() - font.width(count)), out.down().snap(room.bottom() - GLYPH), 1, ink);
        }
        g.pose().popPose();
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
                    paint(g, Icon.COIN, left + i * COIN_STEP, top + row * COIN_ROW, 1, UiPalette.GOLD);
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
        float shown = Motion.fill(r, fraction);
        int length = (int) (r.width() * Math.clamp(shown, 0, 1));
        together(g, () -> {
            box(g, r.x(), r.y(), r.width(), r.height(), UiPalette.BACKDROP);
            box(g, r.x(), r.y(), shown > 0 ? Math.max(1, length) : 0, r.height(), color);
        });
    }

    /** Clockwise from 12 o'clock over a dark track; the fraction is 0 to 1, and a little is never hidden. */
    static void ring(GuiGraphics g, int cx, int cy, int radius, int width, double fraction, int color) {
        float share = share(fraction);
        together(g, () -> {
            sector(g, cx, cy, radius - width, radius, 0, 360, UiPalette.BACKDROP);
            sector(g, cx, cy, radius - width, radius, 0, share > 0 ? Math.max(LEAST_TURN, 360 * share) : 0, color);
        });
    }

    /** Clockwise degrees with 0 at 12 o'clock, so a meter is -90 to 90; the width goes inwards from the radius. */
    static void arc(GuiGraphics g, int cx, int cy, int radius, int width, float from, float to, int color) {
        together(g, () -> sector(g, cx, cy, radius - width, radius, from, Math.min(to, from + 360), color));
    }

    /** Over the arc of -90 to 90 degrees: 0 points left, 0.5 up and 1 right. */
    static void needle(GuiGraphics g, int cx, int cy, int length, double fraction) {
        if (length <= 0) {
            return;
        }
        float angle = (share(fraction) - 0.5F) * Mth.PI;
        float alongX = Mth.sin(angle);
        float alongY = -Mth.cos(angle);
        float hub = Math.min(NEEDLE_HUB, length / 4F);
        float sideX = -alongY * hub / 4;
        float sideY = alongX * hub / 4;
        float tipX = cx + alongX * length;
        float tipY = cy + alongY * length;
        together(g, () -> {
            quad(g, UiPalette.TEXT, cx - sideX, cy - sideY, cx + sideX, cy + sideY, tipX + sideX, tipY + sideY, tipX - sideX, tipY - sideY);
            sector(g, cx, cy, 0, hub, 0, 360, UiPalette.TEXT);
        });
    }

    /** A level as a tile; a value that does not fit is left out. */
    static void badge(GuiGraphics g, Font font, Rect r, String value, boolean on) {
        panel(g, r, on ? BADGE_FILL : UiPalette.BACKDROP, on ? UiPalette.CYAN : UiPalette.BORDER);
        centered(g, font, value, inset(r, 2), on ? UiPalette.CYAN : UiPalette.MUTED, 1.5F, 1);
    }

    /** The top of the text is y, with the icon in the middle of that line; returns the right edge without a gap. */
    static int chip(GuiGraphics g, Font font, Icon icon, String value, int x, int y, int color) {
        icon(g, icon, x, y + Math.floorDiv(GLYPH - icon.height(), 2), 1, color);
        text(g, font, value, x + icon.width() + CHIP_GAP, y, 1, color);
        return x + chipWidth(font, icon, value);
    }

    static int chipWidth(Font font, Icon icon, String value) {
        return icon.width() + CHIP_GAP + font.width(value);
    }

    /** Two blocks behind and four in front; the first blocks of the list go behind. Draws nothing when they do not fit. */
    static void heap(GuiGraphics g, Font font, List<ItemStack> blocks, Rect r) {
        List<ItemStack> shown = blocks.stream().filter(stack -> !stack.isEmpty()).limit(HEAP).toList();
        int behind = shown.size() / 3;
        int front = shown.size() - behind;
        for (float scale : HEAP_SCALES) {
            int size = Math.round(ITEM * scale);
            int step = Math.round(14.4F * scale);
            int lift = behind > 0 ? Math.round(8.8F * scale) : 0;
            int width = size + (front - 1) * step;
            int height = size + lift;
            if (width > r.width() || height > r.height()) {
                continue;
            }
            int left = r.x() + (r.width() - width) / 2;
            int top = r.y() + (r.height() - height) / 2;
            g.pose().pushPose();
            // Far enough back that no corner of these blocks cuts through the row in front.
            g.pose().translate(0, 0, -HEAP_DEPTH * scale);
            row(g, font, shown.subList(0, behind), left + (front - behind) * step / 2, top, step, scale);
            g.pose().popPose();
            row(g, font, shown.subList(behind, shown.size()), left, top + lift, step, scale);
            return;
        }
    }

    /** One place of a limit; an empty one shows the same item, but dark. */
    static void place(GuiGraphics g, Font font, Rect r, ItemStack stack, boolean filled) {
        panel(g, r, UiPalette.BACKDROP, filled ? 0 : UiPalette.BORDER);
        int room = Math.min(r.width(), r.height()) - 2;
        if (room <= 0) {
            return;
        }
        // Half steps keep the pixels of an item even; only a place below 18 units needs less than the whole item.
        float scale = room < ITEM ? (float) room / ITEM : room * 2 / ITEM / 2F;
        int size = Math.round(ITEM * scale);
        item(g, font, stack, r.x() + (r.width() - size) / 2, r.y() + (r.height() - size) / 2, scale, filled ? 0 : EMPTY_PLACE, UiPalette.BACKDROP);
    }

    /** Its ground is a diamond half as high as wide with the lowest corner at (cx, baseY); height 0 is a flat tile. */
    static void prism(GuiGraphics g, int cx, int baseY, int width, int height, int color) {
        if (width <= 0) {
            return;
        }
        float side = width / 2F;
        float corner = width / 4F;
        float top = baseY - Math.max(0, height);
        int left = FastColor.ARGB32.multiply(color, PRISM_LEFT);
        int right = FastColor.ARGB32.multiply(color, PRISM_RIGHT);
        together(g, () -> {
            if (height > 0) {
                quad(g, left, cx - side, top - corner, cx - side, baseY - corner, cx, baseY, cx, top);
                quad(g, right, cx, top, cx, baseY, cx + side, baseY - corner, cx + side, top - corner);
            }
            diamond(g, cx, top - corner, side, FastColor.ARGB32.multiply(color, PRISM_EDGE));
            diamond(g, cx, top - corner, side > 4 ? side - 2 : side, FastColor.ARGB32.multiply(color, PRISM_TOP));
        });
    }

    /** Only the block of the podium with its number; rank 1 is the winner. */
    static void step(GuiGraphics g, Font font, Rect r, int rank) {
        int color = switch (rank) {
            case 1 -> UiPalette.GOLD;
            case 2 -> SILVER;
            case 3 -> BRONZE;
            default -> UiPalette.MUTED;
        };
        together(g, () -> {
            box(g, r.x(), r.y(), r.width(), r.height(), UiPalette.HOVER);
            box(g, r.x(), r.y(), r.width(), Math.min(STEP_EDGE, r.height()), color);
        });
        int above = STEP_EDGE + 2;
        Rect number = new Rect(r.x() + 2, r.y() + above, r.width() - 4, Math.min(STEP_NUMBER, r.height() - above - 2));
        centered(g, font, Integer.toString(rank), number, color, 2, 1);
    }

    /** The face from the tab list, else the first letter of the name. */
    static void head(GuiGraphics g, Font font, String player, int x, int y, int size) {
        if (size <= 0) {
            return;
        }
        PlayerInfo listed = listed(player);
        if (listed != null) {
            PlayerFaceRenderer.draw(g, listed.getSkin(), x, y, size);
            return;
        }
        Rect tile = new Rect(x, y, size, size);
        panel(g, tile, UiPalette.DISABLED, 0);
        String letter = player.codePoints().filter(Character::isLetterOrDigit).mapToObj(Character::toString).findFirst().orElse("");
        centered(g, font, letter.toUpperCase(Locale.ROOT), inset(tile, size / 10), UiPalette.TEXT, 4, 3, 2, 1.5F, 1);
    }

    static int cubeHeight(int width) {
        return Math.round(width * CUBE_HEIGHT);
    }

    /** The head from the tab list as a block that shows its face on the left or right side, else the flat letter. */
    static void cube(GuiGraphics g, Font font, String player, int x, int y, int width, boolean faceRight) {
        PlayerInfo listed = listed(player);
        if (width <= 0) {
            return;
        }
        if (listed == null) {
            head(g, font, player, x, y + (cubeHeight(width) - width) / 2, width);
            return;
        }
        cube(g, listed.getSkin().texture(), x, y, width, faceRight);
    }

    static void cube(GuiGraphics g, ResourceLocation skin, int x, int y, int width, boolean faceRight) {
        float half = width / 2F;
        float quarter = cubeHeight(width) / 4F;
        int left = faceRight ? 0 : SKIN_PART;
        int right = faceRight ? SKIN_PART : 0;
        face(g, skin, SKIN_PART, 0, x + half, y, half, quarter, -half, quarter, 0);
        face(g, skin, left, SKIN_PART, x, y + quarter, half, quarter, 0, 2 * quarter, 0x33000000);
        face(g, skin, right, SKIN_PART, x + half, y + 2 * quarter, half, -quarter, 0, 2 * quarter, 0x66000000);
    }

    // One side with its hat layer, slanted by the two edges that start at its first corner.
    private static void face(GuiGraphics g, ResourceLocation skin, int u, int v, float x, float y,
                             float alongX, float alongY, float downX, float downY, int shade) {
        g.pose().pushPose();
        g.pose().mulPose(new Matrix4f(
                alongX / SKIN_PART, alongY / SKIN_PART, 0, 0,
                downX / SKIN_PART, downY / SKIN_PART, 0, 0,
                0, 0, 1, 0,
                x, y, 0, 1));
        g.blit(skin, 0, 0, SKIN_PART, SKIN_PART, u, v, SKIN_PART, SKIN_PART, SKIN, SKIN);
        g.blit(skin, 0, 0, SKIN_PART, SKIN_PART, u + SKIN / 2F, v, SKIN_PART, SKIN_PART, SKIN, SKIN);
        if (shade != 0) {
            g.fill(0, 0, SKIN_PART, SKIN_PART, shade);
        }
        g.pose().popPose();
    }

    /** The labels go from long to short: the first one that fits is drawn, if need be smaller or without the icon. */
    static void button(GuiGraphics g, Font font, Rect r, @Nullable Icon icon, List<String> labels, Look look, boolean hovered) {
        button(g, font, r, icon, labels, look, hovered, BUTTON_SCALES[0]);
    }

    /** As above, with a text that never gets larger than the given scale. */
    static void button(GuiGraphics g, Font font, Rect r, @Nullable Icon icon, List<String> labels, Look look, boolean hovered, float largest) {
        float lit = Motion.hover(r, hovered);
        int down = Math.min(1, Motion.sink(g, r));
        float shake = Motion.shake(g, r);
        // A main button has a dark lower edge; pressed, its face goes down over the edge instead of moving past its box.
        boolean main = look == Look.PRIMARY || look == Look.GOLD || look == Look.BOUGHT;
        Rect face = main ? new Rect(r.x(), r.y(), r.width(), r.height() - down) : r;
        g.pose().pushPose();
        g.pose().translate(shake, down, 0);
        Caption caption = caption(font, r, icon, labels, largest);
        int left = caption == null ? 0 : r.x() + (r.width() - caption.width(font)) / 2;
        together(g, () -> {
            plate(g, face, look.fill, look.outline);
            if (lit > 0 && look.light != 0) {
                plate(g, face, MenuPainter.alpha(look.light, Math.round((look.light >>> 24) * lit)), MenuPainter.alpha(look.light, Math.round(255 * lit)));
            }
            if (main && down == 0) {
                Edges out = Edges.of(g, r);
                Edges in = out.inside();
                area(g, in.left(), in.bottom(), in.right(), out.bottom(), Motion.mix(look.fill, 0xFF000000, LIP_SHADE));
            }
            if (caption != null && caption.icon() != null) {
                int scale = caption.iconScale();
                // A quiet button has a muted icon, but a grey coin would say that it is off.
                boolean picture = caption.icon() == Icon.COIN || caption.icon() == Icon.XP;
                int color = picture ? look.text : look == Look.QUIET ? Motion.mix(look.icon, UiPalette.CYAN, lit) : look.icon;
                paint(g, caption.icon(), left, r.y() + (r.height() - caption.icon().height() * scale) / 2, scale, color);
            }
        });
        if (caption != null && !caption.label().isEmpty()) {
            text(g, font, caption.label(), left + caption.iconWidth(), r.y() + middle(r.height(), caption.scale()), caption.scale(), look.text);
        }
        g.pose().popPose();
    }

    /** At the depth of the pose: lift it to z 200 for a text over an item. */
    static void text(GuiGraphics g, Font font, String value, float x, float y, float scale, int color) {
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

    private static void plate(GuiGraphics g, Rect r, int fill, int outline) {
        Edges out = Edges.of(g, r);
        Edges in = out.inside();
        area(g, in.left(), out.top(), in.right(), out.bottom(), fill);
        area(g, out.left(), in.top(), in.left(), in.bottom(), fill);
        area(g, in.right(), in.top(), out.right(), in.bottom(), fill);
        area(g, in.left(), out.top(), in.right(), in.top(), outline);
        area(g, in.left(), in.bottom(), in.right(), out.bottom(), outline);
        area(g, out.left(), in.top(), in.left(), in.bottom(), outline);
        area(g, in.right(), in.top(), out.right(), in.bottom(), outline);
    }

    /** Only inside {@link #together}. */
    private static void paint(GuiGraphics g, Icon icon, int x, int y, int scale, int color) {
        boolean grey = color == UiPalette.MUTED || color == UiPalette.DISABLED;
        if (icon == Icon.XP) {
            orb(g, x, y, icon.width() * scale, grey ? color : ORB_TINT);
            return;
        }
        int base = icon != Icon.COIN ? color : grey ? grey(COIN_RIM, color) : COIN_RIM;
        for (Rect run : icon.runs()) {
            line(g, run, x, y, scale, base);
        }
        for (Shade shade : icon.shades) {
            line(g, shade.run(), x, y, scale, grey ? grey(shade.color(), color) : shade.color());
        }
    }

    private static void line(GuiGraphics g, Rect run, int x, int y, int scale, int color) {
        box(g, x + run.x() * scale, y + run.y() * scale, run.width() * scale, scale, color);
    }

    private static int grey(int ink, int tint) {
        int light = (30 * FastColor.ARGB32.red(ink) + 59 * FastColor.ARGB32.green(ink) + 11 * FastColor.ARGB32.blue(ink)) / 100;
        return FastColor.ARGB32.multiply(FastColor.ARGB32.color(255, light, light, light), tint);
    }

    // From the running game, so a resource pack changes it too.
    private static void orb(GuiGraphics g, int x, int y, int size, int tint) {
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.text(ORB));
        Matrix4f pose = g.pose().last().pose();
        orb(out, pose, x, y, ORB_FROM, ORB_FROM, tint);
        orb(out, pose, x, y + size, ORB_FROM, ORB_TO, tint);
        orb(out, pose, x + size, y + size, ORB_TO, ORB_TO, tint);
        orb(out, pose, x + size, y, ORB_TO, ORB_FROM, tint);
    }

    private static void orb(VertexConsumer out, Matrix4f pose, int x, int y, float u, float v, int tint) {
        out.addVertex(pose, x, y, 0).setColor(tint).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }

    private static void box(GuiGraphics g, int x, int y, int width, int height, int color) {
        if (width > 0 && height > 0 && color != 0) {
            g.fill(x, y, x + width, y + height, color);
        }
    }

    /** Only inside {@link #together}. */
    private static void area(GuiGraphics g, float left, float top, float right, float bottom, int color) {
        if (right <= left || bottom <= top || color == 0) {
            return;
        }
        if (left == (int) left && top == (int) top && right == (int) right && bottom == (int) bottom) {
            g.fill((int) left, (int) top, (int) right, (int) bottom, color);
        } else {
            quad(g, color, left, top, left, bottom, right, bottom, right, top);
        }
    }

    private static Rect inset(Rect r, int by) {
        return new Rect(r.x() + by, r.y() + by, r.width() - 2 * by, r.height() - 2 * by);
    }

    /** Not a number, as in 0 of 0, counts as nothing. */
    private static float share(double fraction) {
        return fraction > 0 ? (float) Math.min(fraction, 1) : 0;
    }

    private static void row(GuiGraphics g, Font font, List<ItemStack> stacks, int left, int top, int step, float scale) {
        for (int i = 0; i < stacks.size(); i++) {
            item(g, font, stacks.get(i), left + i * step, top, scale, 0, 0);
        }
    }

    /** In the middle at the first scale that fits, else nothing, so a number is never cut. */
    private static void centered(GuiGraphics g, Font font, String value, Rect room, int color, float... largestFirst) {
        for (float scale : largestFirst) {
            float width = font.width(value) * scale;
            if (width <= room.width() && GLYPH * scale <= room.height()) {
                text(g, font, value, room.x() + (int) ((room.width() - width) / 2), room.y() + middle(room.height(), scale), scale, color);
                return;
            }
        }
    }

    /** The top of a line whose capitals stand in the middle, while its descenders stay inside too. */
    private static int middle(int height, float scale) {
        return (int) Math.min((height - CAPITAL * scale) / 2, height - GLYPH * scale);
    }

    @Nullable
    private static Caption caption(Font font, Rect r, @Nullable Icon icon, List<String> labels, float largest) {
        for (String label : labels) {
            Caption full = caption(font, r, icon, label, largest);
            Caption shown = full == null && icon != null ? caption(font, r, null, label, largest) : full;
            if (shown != null) {
                return shown;
            }
        }
        return caption(font, r, icon, "", largest);
    }

    @Nullable
    private static Caption caption(Font font, Rect r, @Nullable Icon icon, String label, float largest) {
        for (float scale : BUTTON_SCALES) {
            Caption caption = new Caption(icon, label, scale);
            if (scale <= largest && scale <= Math.max(1, r.height() / BUTTON_LINE) && caption.height() <= r.height()
                    && caption.width(font) <= r.width() - 2 * BUTTON_PAD) {
                return caption;
            }
        }
        return null;
    }

    @Nullable
    private static PlayerInfo listed(String player) {
        Minecraft client = Minecraft.getInstance();
        ClientPacketListener connection = client == null ? null : client.getConnection();
        return connection == null ? null : connection.getPlayerInfo(player);
    }

    private static void sector(GuiGraphics g, float cx, float cy, float inner, float outer, float from, float to, int color) {
        float hole = Math.max(0, inner);
        if (outer <= hole) {
            return;
        }
        int steps = Mth.ceil((to - from) / ARC_STEP);
        for (int i = 0; i < steps; i++) {
            float start = (from + (to - from) * i / steps) * Mth.DEG_TO_RAD;
            float end = (from + (to - from) * (i + 1) / steps) * Mth.DEG_TO_RAD;
            float startX = Mth.sin(start);
            float startY = -Mth.cos(start);
            float endX = Mth.sin(end);
            float endY = -Mth.cos(end);
            quad(g, color, cx + startX * hole, cy + startY * hole, cx + endX * hole, cy + endY * hole,
                    cx + endX * outer, cy + endY * outer, cx + startX * outer, cy + startY * outer);
        }
    }

    private static void diamond(GuiGraphics g, float cx, float cy, float side, int color) {
        quad(g, color, cx, cy - side / 2, cx - side, cy, cx, cy + side / 2, cx + side, cy);
    }

    /** Only inside {@link #together}, with the corners counterclockwise on screen like those of {@link #rim}. */
    private static void quad(GuiGraphics g, int color, float... corners) {
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        for (int i = 0; i < corners.length; i += 2) {
            out.addVertex(pose, corners[i], corners[i + 1], 0).setColor(color);
        }
    }

    private static void rim(VertexConsumer out, Matrix4f pose, int cx, int cy, float radius, int point, int color) {
        // Counterclockwise on screen, because the back of a triangle is not drawn.
        float angle = -Mth.TWO_PI * point / GLOW_SLICES;
        out.addVertex(pose, cx + Mth.cos(angle) * radius, cy + Mth.sin(angle) * radius, 0).setColor(color);
    }
}
