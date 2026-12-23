package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.BitSet;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/** Draws a rank badge as its logo or as its small label on a rounded box, the same way on the screen and in the world. */
final class BadgeRenderer {
    // As high as the row that the tab list draws behind a name.
    private static final int HEIGHT = 8;
    private static final int LABEL_TOP = 1;
    // Lets the label use the render types of text, because only those have a polygon offset.
    private static final ResourceLocation BLANK = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    // Far enough in front of the text background, which the font puts at 0.01, for the depth buffer to tell them apart.
    private static final float LIFT = 0.1F;
    // The middle of the capitals of the modern font, below the top of their line.
    private static final float CAPITAL_MIDDLE = 3.5F;

    private BadgeRenderer() {
    }

    /** Draws the badge on a text line at {@code y}. */
    static void draw(GuiGraphics g, Font font, RankBadges.Badge badge, int x, int y, int alpha, ChatLine.TextDrawer drawer) {
        int width = RankBadges.width(font.getSplitter(), badge);
        Matrix4f pose = g.pose().last().pose();
        RenderType type = badge.icon() == null ? RenderType.gui() : RenderType.text(logo(badge));
        Brush brush = new Brush(g.bufferSource().getBuffer(type), pose, LightTexture.FULL_BRIGHT, x, y, width, alpha);
        if (badge.icon() != null) {
            brush.logo();
        } else {
            brush.box(badge);
            if (RankBadges.modern()) {
                brush.text(font, badge, g.bufferSource(), Font.DisplayMode.NORMAL);
            } else {
                brush.label(badge);
            }
        }
        // A scissor only cuts off what is flushed before it ends.
        g.flush();
    }

    static void drawInWorld(Font font, RankBadges.Badge badge, float x, float y, int color, Matrix4f pose,
            MultiBufferSource buffers, Font.DisplayMode mode, int light) {
        boolean seeThrough = mode == Font.DisplayMode.SEE_THROUGH;
        // Sneaking names only have the translucent NORMAL pass, whose final background has to cover the badge like the glyphs.
        Matrix4f lifted = mode == Font.DisplayMode.NORMAL ? pose : new Matrix4f(pose).translate(0, 0, LIFT);
        int width = RankBadges.width(font.getSplitter(), badge);
        int alpha = fontAlpha(color);
        if (badge.icon() != null) {
            RenderType type = seeThrough ? RenderType.textSeeThrough(logo(badge)) : RenderType.text(logo(badge));
            new Brush(buffers.getBuffer(type), lifted, light, x, y, width, alpha).logo();
            return;
        }
        RenderType background = seeThrough ? RenderType.textBackgroundSeeThrough() : RenderType.textBackground();
        Brush brush = new Brush(buffers.getBuffer(background), lifted, light, x, y, width, alpha);
        brush.box(badge);
        // The label lies in the plane of the box, so it needs the polygon offset to win the depth test at any distance.
        if (RankBadges.modern()) {
            brush.text(font, badge, buffers, seeThrough ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.POLYGON_OFFSET);
            return;
        }
        RenderType text = seeThrough ? RenderType.textSeeThrough(BLANK) : RenderType.textPolygonOffset(BLANK);
        new Brush(buffers.getBuffer(text), lifted, light, x, y, width, alpha).label(badge);
    }

    private static ResourceLocation logo(RankBadges.Badge badge) {
        return ResourceLocation.fromNamespaceAndPath(BetterUi.MOD_ID, "textures/icons/" + badge.icon() + ".png");
    }

    // The font draws a color with almost no alpha as opaque, and the badge has to match the rest of the name.
    private static int fontAlpha(int color) {
        return (color & 0xFC000000) == 0 ? 255 : color >>> 24;
    }

    /** The tints that turn the gradient of a badge into its box; the label on it is always white with a dark shadow. */
    record Look(int body, int edge, int opacity) {
        static final int WHITE = 0xFFFFFF;
        // Like the opacity of GLASS above the level at which the text shaders drop the pixels of a name tag seen through a wall.
        static final int SHADOW_OPACITY = 0xDD;
        private static final Look GLASS = new Look(grey(0.22F), grey(0.6F), 0xD8);
        private static final Look FULL = new Look(WHITE, WHITE, 255);
        private static final Look CAPPED = new Look(grey(0.82F), grey(0.82F), 255);
        // Only the pastel gradients of the server get brighter than this.
        private static final float BRIGHT = 0.6F;

        static Look of(RankBadges.Badge badge) {
            if (badge.title()) {
                return GLASS;
            }
            return Arrays.stream(badge.stops()).anyMatch(stop -> luminance(stop) > BRIGHT) ? CAPPED : FULL;
        }

        /** The relative luminance of WCAG. */
        static float luminance(int color) {
            return 0.2126F * linear(FastColor.ARGB32.red(color)) + 0.7152F * linear(FastColor.ARGB32.green(color))
                    + 0.0722F * linear(FastColor.ARGB32.blue(color));
        }

        private static float linear(int channel) {
            float value = channel / 255F;
            return value <= 0.04045F ? value / 12.92F : (float) Math.pow((value + 0.055F) / 1.055F, 2.4F);
        }

        private static int grey(float level) {
            return (int) (level * 255) * 0x010101;
        }
    }

    /** Draws from the top left corner of a badge; the shapes of a box never overlap, because translucent colors would add up. */
    private record Brush(VertexConsumer buffer, Matrix4f pose, int light, float x, float y, int width, int alpha) {
        private static final int[] PLAIN = {Look.WHITE, Look.WHITE};

        void logo() {
            strip(0, 0, width, HEIGHT, PLAIN, FastColor.ARGB32.color(alpha, Look.WHITE));
        }

        /** Leaves out the pixel in every corner. */
        void box(RankBadges.Badge badge) {
            int[] stops = badge.stops();
            Look look = Look.of(badge);
            int visible = alpha * look.opacity / 255;
            int edge = FastColor.ARGB32.color(visible, look.edge);
            strip(0, 1, 1, HEIGHT - 1, stops, edge);
            strip(1, 0, width - 1, 1, stops, edge);
            strip(1, 1, width - 1, HEIGHT - 1, stops, FastColor.ARGB32.color(visible, look.body));
            strip(1, HEIGHT - 1, width - 1, HEIGHT, stops, edge);
            strip(width - 1, 1, width, HEIGHT - 1, stops, edge);
        }

        void label(RankBadges.Badge badge) {
            int ink = FastColor.ARGB32.color(alpha, Look.WHITE);
            int shade = FastColor.ARGB32.color(alpha * Look.SHADOW_OPACITY / 255, 0);
            BitSet[] rows = BadgeFont.rows(badge.label(), (width - BadgeFont.width(badge.label())) / 2);
            for (int row = 0; row < rows.length; row++) {
                pixels(rows[row], LABEL_TOP + row, ink);
                BitSet shadow = new BitSet();
                rows[row].stream().forEach(pixel -> shadow.set(pixel + 1));
                if (row + 1 < rows.length) {
                    shadow.andNot(rows[row + 1]);
                }
                pixels(shadow, LABEL_TOP + row + 1, shade);
            }
        }

        void text(Font font, RankBadges.Badge badge, MultiBufferSource buffers, Font.DisplayMode mode) {
            float left = (width - RankBadges.labelWidth(font.getSplitter(), badge)) / 2;
            float scale = RankBadges.LABEL_SCALE;
            Matrix4f scaled = new Matrix4f(pose).translate(x + left, y + HEIGHT / 2F - CAPITAL_MIDDLE * scale, 0).scale(scale, scale, 1);
            font.drawInBatch(badge.label(), 0, 0, FastColor.ARGB32.color(alpha, Look.WHITE), true, scaled, buffers, mode, 0, light);
        }

        private void pixels(BitSet row, int top, int color) {
            int end;
            for (int start = row.nextSetBit(0); start >= 0; start = row.nextSetBit(end)) {
                end = row.nextClearBit(start);
                strip(start, top, end, top + 1, PLAIN, color);
            }
        }

        // One quad per pair of stops is enough, because the GPU blends the colors in between.
        private void strip(int left, int top, int right, int bottom, int[] stops, int tint) {
            int last = stops.length - 1;
            for (int stop = 0; stop < last; stop++) {
                float start = (float) (width * stop) / last;
                float end = (float) (width * (stop + 1)) / last;
                float from = Math.max(left, start);
                float to = Math.min(right, end);
                if (from < to) {
                    int fromColor = color(stops, stop, Mth.inverseLerp(from, start, end), tint);
                    int toColor = color(stops, stop, Mth.inverseLerp(to, start, end), tint);
                    vertex(from, top, fromColor);
                    vertex(from, bottom, fromColor);
                    vertex(to, bottom, toColor);
                    vertex(to, top, toColor);
                }
            }
        }

        private static int color(int[] stops, int stop, float delta, int tint) {
            int blend = FastColor.ARGB32.lerp(delta, stops[stop], stops[stop + 1]);
            return FastColor.ARGB32.multiply(FastColor.ARGB32.opaque(blend), tint);
        }

        private void vertex(float dx, float dy, int color) {
            buffer.addVertex(pose, x + dx, y + dy, 0).setColor(color).setUv(dx / width, dy / HEIGHT).setLight(light);
        }
    }
}
