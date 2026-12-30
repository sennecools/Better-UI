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

/** Draws a rank badge as its logo or as its small label on a plate, the same way on the screen and in the world. */
final class BadgeRenderer {
    // A logo is as high as the row that the tab list draws behind a name; a plate also takes the pixel above it.
    private static final int LOGO_HEIGHT = 8;
    private static final int PLATE_HEIGHT = 9;
    private static final int LABEL_TOP = 2;
    // Lets the label use the render types of text, because only those have a polygon offset.
    private static final ResourceLocation BLANK = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    // Far enough in front of the text background, which the font puts at 0.01, for the depth buffer to tell them apart.
    private static final float LIFT = 0.1F;

    private BadgeRenderer() {
    }

    /** Draws the badge on a text line at {@code y}. */
    static void draw(GuiGraphics g, RankBadges.Badge badge, int x, int y, int alpha, ChatLine.TextDrawer drawer) {
        int width = RankBadges.width(badge);
        Matrix4f pose = g.pose().last().pose();
        RenderType type = badge.icon() == null ? RenderType.gui() : RenderType.text(logo(badge));
        Brush brush = new Brush(g.bufferSource().getBuffer(type), pose, LightTexture.FULL_BRIGHT, x, top(badge, y), width,
                height(badge), alpha);
        if (badge.icon() != null) {
            brush.logo();
        } else {
            brush.plate(badge);
            brush.label(badge);
        }
        // A scissor only cuts off what is flushed before it ends.
        g.flush();
    }

    static void drawInWorld(RankBadges.Badge badge, float x, float y, int color, Matrix4f pose,
            MultiBufferSource buffers, Font.DisplayMode mode, int light) {
        boolean seeThrough = mode == Font.DisplayMode.SEE_THROUGH;
        // Sneaking names only have the translucent NORMAL pass, whose final background has to cover the badge like the glyphs.
        Matrix4f lifted = mode == Font.DisplayMode.NORMAL ? pose : new Matrix4f(pose).translate(0, 0, LIFT);
        int width = RankBadges.width(badge);
        int height = height(badge);
        float top = top(badge, y);
        int alpha = fontAlpha(color);
        if (badge.icon() != null) {
            RenderType type = seeThrough ? RenderType.textSeeThrough(logo(badge)) : RenderType.text(logo(badge));
            new Brush(buffers.getBuffer(type), lifted, light, x, top, width, height, alpha).logo();
            return;
        }
        RenderType background = seeThrough ? RenderType.textBackgroundSeeThrough() : RenderType.textBackground();
        new Brush(buffers.getBuffer(background), lifted, light, x, top, width, height, alpha).plate(badge);
        // The label lies in the plane of the plate, so it needs the polygon offset to win the depth test at any distance.
        RenderType text = seeThrough ? RenderType.textSeeThrough(BLANK) : RenderType.textPolygonOffset(BLANK);
        new Brush(buffers.getBuffer(text), lifted, light, x, top, width, height, alpha).label(badge);
    }

    private static int height(RankBadges.Badge badge) {
        return badge.icon() == null ? PLATE_HEIGHT : LOGO_HEIGHT;
    }

    private static float top(RankBadges.Badge badge, float y) {
        return badge.icon() == null ? y - 1 : y;
    }

    /** The pixels of one row of a plate that lie inside its shape, none for a row outside the plate. */
    static BitSet span(RankBadges.Shape shape, int width, int row) {
        BitSet span = new BitSet();
        if (row < 0 || row >= PLATE_HEIGHT) {
            return span;
        }
        int edge = Math.min(row, PLATE_HEIGHT - 1 - row);
        int left = switch (shape) {
            case BOX -> edge == 0 ? 1 : 0;
            case POINTED -> Math.max(0, 4 - edge);
            case SLANTED -> row / 2;
        };
        int right = shape == RankBadges.Shape.SLANTED ? 4 - row / 2 : left;
        span.set(left, width - right);
        return span;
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

    /** Draws from the top left corner of a badge; the parts of a plate never overlap, because translucent colors would add up. */
    private record Brush(VertexConsumer buffer, Matrix4f pose, int light, float x, float y, int width, int height, int alpha) {
        private static final int[] PLAIN = {Look.WHITE, Look.WHITE};

        void logo() {
            strip(0, 0, width, height, PLAIN, FastColor.ARGB32.color(alpha, Look.WHITE));
        }

        /** A title is a glass plate with a brighter rim; a rank is solid, lit on its top edges and shaded on its bottom ones. */
        void plate(RankBadges.Badge badge) {
            int[] stops = badge.stops();
            Look look = Look.of(badge);
            int visible = alpha * look.opacity / 255;
            int edge = FastColor.ARGB32.color(visible, look.edge);
            int body = FastColor.ARGB32.color(visible, look.body);
            int[] light = blend(stops, Look.WHITE, badge.shape() == RankBadges.Shape.SLANTED ? 0.28F : 0.35F);
            int[] dark = blend(stops, 0, 0.35F);
            boolean slanted = badge.shape() == RankBadges.Shape.SLANTED;
            for (int row = 0; row < height; row++) {
                BitSet inside = span(badge.shape(), width, row);
                // The sides of a slanted plate stay flat.
                BitSet top = slanted && row > 0 ? new BitSet() : without(inside, span(badge.shape(), width, row - 1));
                BitSet bottom = slanted && row < height - 1 ? new BitSet()
                        : without(inside, span(badge.shape(), width, row + 1));
                if (badge.title()) {
                    BitSet rim = (BitSet) top.clone();
                    rim.or(bottom);
                    rim.set(inside.nextSetBit(0));
                    rim.set(inside.length() - 1);
                    pixels(rim, row, stops, edge);
                    pixels(without(inside, rim), row, stops, body);
                } else {
                    top.andNot(bottom);
                    pixels(top, row, light, body);
                    pixels(bottom, row, dark, body);
                    pixels(without(without(inside, top), bottom), row, stops, body);
                }
            }
        }

        private static BitSet without(BitSet row, BitSet taken) {
            BitSet left = (BitSet) row.clone();
            left.andNot(taken);
            return left;
        }

        private static int[] blend(int[] stops, int color, float share) {
            return Arrays.stream(stops).map(stop -> FastColor.ARGB32.lerp(share, stop, color)).toArray();
        }

        void label(RankBadges.Badge badge) {
            int ink = FastColor.ARGB32.color(alpha, Look.WHITE);
            int shade = FastColor.ARGB32.color(alpha * Look.SHADOW_OPACITY / 255, 0);
            BitSet[] rows = BadgeFont.rows(badge.label(), (width - BadgeFont.width(badge.label())) / 2);
            for (int row = 0; row < rows.length; row++) {
                pixels(rows[row], LABEL_TOP + row, PLAIN, ink);
                BitSet shadow = new BitSet();
                rows[row].stream().forEach(pixel -> shadow.set(pixel + 1));
                if (row + 1 < rows.length) {
                    shadow.andNot(rows[row + 1]);
                }
                pixels(shadow, LABEL_TOP + row + 1, PLAIN, shade);
            }
        }

        private void pixels(BitSet row, int top, int[] stops, int tint) {
            int end;
            for (int start = row.nextSetBit(0); start >= 0; start = row.nextSetBit(end)) {
                end = row.nextClearBit(start);
                strip(start, top, end, top + 1, stops, tint);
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
            buffer.addVertex(pose, x + dx, y + dy, 0).setColor(color).setUv(dx / width, dy / height).setLight(light);
        }
    }
}
