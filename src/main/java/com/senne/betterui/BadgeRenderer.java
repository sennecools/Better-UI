package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Draws a rank badge as its logo or as its small label on a plate, the same way on the screen and in the world. */
final class BadgeRenderer {
    // A rank is as high as a capital and its shadow takes the row below; a title also takes the pixel above the line.
    private static final int ROWS = 9;
    private static final int CAPITAL = 7;
    private static final int SHADOW = 0x96000000;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;
    private static final int CACHED = 256;
    // Separate the see-through badge from the other layers of the name tag.
    private static final float LIFT = 0.1F;
    // Shared, because only the render thread draws and a buffer keeps neither of them.
    private static final Matrix4f LIFTED = new Matrix4f();
    private static final Vector3f CORNER = new Vector3f();
    private static final Map<Key, Sprite> SPRITES = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Sprite> eldest) {
            return size() > CACHED;
        }
    };
    static LongSupplier clock = Util::getMillis;

    private BadgeRenderer() {
    }

    /** Draws the badge on a text line at {@code y}. */
    static void draw(GuiGraphics g, RankBadges.Badge badge, int x, int y, int alpha, ChatLine.TextDrawer drawer) {
        Matrix4f pose = g.pose().last().pose();
        if (badge.icon() != null) {
            logo(g.bufferSource().getBuffer(RenderType.text(logo(badge))), pose, LightTexture.FULL_BRIGHT, x, y, alpha);
        } else {
            sprite(badge).draw(g.bufferSource().getBuffer(RenderType.gui()), pose, LightTexture.FULL_BRIGHT, x, top(badge, y),
                    alpha, NameGlint.sweep(clock.getAsLong()));
        }
        // A scissor only cuts off what is flushed before it ends.
        g.flush();
    }

    static void drawInWorld(RankBadges.Badge badge, float x, float y, int color, Matrix4f pose,
            MultiBufferSource buffers, Font.DisplayMode mode, int light) {
        inWorld(badge).draw(x, y, color, pose, buffers, mode, light);
    }

    /** The badge looked up once for a name that is drawn in every frame. */
    static InWorld inWorld(RankBadges.Badge badge) {
        if (badge.icon() != null) {
            ResourceLocation logo = logo(badge);
            return new InWorld(null, RenderType.text(logo), RenderType.textSeeThrough(logo), 0);
        }
        return new InWorld(sprite(badge), RenderType.textBackground(), RenderType.textBackgroundSeeThrough(), top(badge, 0));
    }

    /** A badge above a player: a painted one, or else the logo of its render types. */
    record InWorld(@Nullable Sprite sprite, RenderType plain, RenderType seeThrough, float top) {
        void draw(float x, float y, int color, Matrix4f pose, MultiBufferSource buffers, Font.DisplayMode mode, int light) {
            // Sneaking names use the depth-tested NORMAL pass. The bar is already behind the badge.
            Matrix4f lifted = mode == Font.DisplayMode.NORMAL ? pose : LIFTED.set(pose).translate(0, 0, LIFT);
            VertexConsumer buffer = buffers.getBuffer(mode == Font.DisplayMode.SEE_THROUGH ? seeThrough : plain);
            if (sprite == null) {
                logo(buffer, lifted, light, x, y, fontAlpha(color));
            } else {
                sprite.draw(buffer, lifted, light, x, y + top, fontAlpha(color), NameGlint.sweep(clock.getAsLong()));
            }
        }
    }

    /** Like {@link VertexConsumer#addVertex(Matrix4f, float, float, float)}, which makes a new vector for every corner. */
    static VertexConsumer vertex(VertexConsumer buffer, Matrix4f pose, float x, float y) {
        pose.transformPosition(x, y, 0, CORNER);
        return buffer.addVertex(CORNER.x, CORNER.y, CORNER.z);
    }

    private static float top(RankBadges.Badge badge, float y) {
        return badge.title() ? y - 1 : y;
    }

    private static ResourceLocation logo(RankBadges.Badge badge) {
        return ResourceLocation.fromNamespaceAndPath(BetterUi.MOD_ID, "textures/icons/" + badge.icon() + ".png");
    }

    // A logo is as high as the row that the tab list draws behind a name.
    private static void logo(VertexConsumer buffer, Matrix4f pose, int light, float x, float y, int alpha) {
        int size = RankBadges.LOGO;
        int color = FastColor.ARGB32.color(alpha, Look.WHITE);
        vertex(buffer, pose, x, y).setColor(color).setUv(0, 0).setLight(light);
        vertex(buffer, pose, x, y + size).setColor(color).setUv(0, 1).setLight(light);
        vertex(buffer, pose, x + size, y + size).setColor(color).setUv(1, 1).setLight(light);
        vertex(buffer, pose, x + size, y).setColor(color).setUv(1, 0).setLight(light);
    }

    // The font draws a color with almost no alpha as opaque, and the badge has to match the rest of the name.
    private static int fontAlpha(int color) {
        return (color & 0xFC000000) == 0 ? 255 : color >>> 24;
    }

    private static Sprite sprite(RankBadges.Badge badge) {
        RankBadges.Art art = RankBadges.art(badge);
        Key key = new Key(badge.label(), badge.shape(), badge.title(), art == null ? IntBuffer.wrap(badge.stops()) : null);
        return SPRITES.computeIfAbsent(key, ignored -> badge.title() ? title(badge) : art == null ? plain(badge) : rank(badge, art));
    }

    /** A glass plate with a brighter rim, one pixel higher than the text on both sides. */
    private static Sprite title(RankBadges.Badge badge) {
        int width = RankBadges.width(badge);
        Look look = Look.of(badge);
        Canvas canvas = new Canvas(width);
        for (int x = 0; x < width; x++) {
            int stop = at(badge.stops(), (x + 0.5F) / width);
            int body = FastColor.ARGB32.multiply(stop, FastColor.ARGB32.color(look.opacity(), look.body()));
            int edge = FastColor.ARGB32.multiply(stop, FastColor.ARGB32.color(look.opacity(), look.edge()));
            boolean side = x == 0 || x == width - 1;
            for (int row = side ? 1 : 0; row < (side ? ROWS - 1 : ROWS); row++) {
                canvas.put(x, row, side || row == 0 || row == ROWS - 1 ? edge : body);
            }
        }
        BitSet[] rows = BadgeFont.rows(badge.label(), (width - BadgeFont.width(badge.label())) / 2);
        for (int row = 0; row < rows.length; row++) {
            for (int x = rows[row].nextSetBit(0); x >= 0; x = rows[row].nextSetBit(x + 1)) {
                canvas.put(x, row + 2, WHITE);
                if (row + 1 >= rows.length || !rows[row + 1].get(x + 1)) {
                    canvas.put(x + 1, row + 3,
                            FastColor.ARGB32.lerp(Look.SHADOW_OPACITY / 255F, canvas.get(x + 1, row + 3), BLACK));
                }
            }
        }
        return canvas.sprite(0, width);
    }

    /** A pill in the colors of the text, for a rank that has no look of its own. */
    private static Sprite plain(RankBadges.Badge badge) {
        int width = RankBadges.width(badge);
        int tint = FastColor.ARGB32.color(255, Look.of(badge).body());
        IntUnaryOperator light = x -> FastColor.ARGB32.multiply(at(badge.stops(), (float) x / (width - 1)), tint);
        IntUnaryOperator dark = x -> FastColor.ARGB32.lerp(0.25F, light.applyAsInt(x), BLACK);
        Canvas canvas = new Canvas(width + 1);
        canvas.body(0, width, badge.shape(), light, dark, 0, false);
        canvas.label(badge.label(), badge.shape().padding, x -> FastColor.ARGB32.lerp(0.4F, dark.applyAsInt(x), BLACK));
        canvas.dropShadow();
        return canvas.sprite(0, width);
    }

    /** The ribbon tails and the plate of a rank, as the mock-up of the badges draws them. */
    private static Sprite rank(RankBadges.Badge badge, RankBadges.Art art) {
        boolean ribbon = badge.shape() == RankBadges.Shape.RIBBON;
        int body = BadgeFont.width(badge.label()) + 2 * badge.shape().padding;
        int left = ribbon ? RankBadges.RIBBON_TAIL : 0;
        Canvas canvas = new Canvas(RankBadges.width(badge) + 1);
        if (ribbon) {
            canvas.tail(art, 0, 1, FastColor.ARGB32.opaque(art.darkFrom()));
            canvas.tail(art, body + 2 * left - 1, -1, FastColor.ARGB32.opaque(art.darkTo()));
        }
        IntUnaryOperator light = x -> blend((float) x / (body - 1), art.lightFrom(), art.lightTo());
        IntUnaryOperator dark = x -> blend((float) x / (body - 1), art.darkFrom(), art.darkTo());
        canvas.body(left, body, badge.shape(), light, dark, art.rim(), ribbon);
        canvas.label(badge.label(), left + badge.shape().padding, x -> FastColor.ARGB32.opaque(art.shadow()));
        canvas.dropShadow();
        return canvas.sprite(left, body);
    }

    private static int blend(float share, int from, int to) {
        return FastColor.ARGB32.lerp(share, FastColor.ARGB32.opaque(from), FastColor.ARGB32.opaque(to));
    }

    private static int at(int[] stops, float share) {
        float place = share * (stops.length - 1);
        int stop = Math.min((int) place, stops.length - 2);
        return blend(place - stop, stops[stop], stops[stop + 1]);
    }

    /** The tints that turn the gradient of a title or a plain badge into its plate. */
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

    private record Key(String label, RankBadges.Shape shape, boolean title, @Nullable IntBuffer stops) {
    }

    /** The pixels of a badge while it is painted; a later pixel replaces an earlier one, so translucent colors never add up. */
    private static final class Canvas {
        private final int width;
        private final int[] colors;
        private final BitSet glinting = new BitSet();

        Canvas(int width) {
            this.width = width;
            colors = new int[width * ROWS];
        }

        int get(int x, int y) {
            return colors[y * width + x];
        }

        void put(int x, int y, int color) {
            colors[y * width + x] = color;
            glinting.clear(y * width + x);
        }

        /** A notched ribbon end that starts at {@code outer} and runs behind the plate towards {@code step}. */
        void tail(RankBadges.Art art, int outer, int step, int color) {
            int shade = FastColor.ARGB32.opaque(art.shadow());
            for (int index = 0; index < 7; index++) {
                for (int y = 2; y <= CAPITAL; y++) {
                    if (index < 2 && (y == 4 || y == 5)) {
                        continue;
                    }
                    int pixel = index < 4 ? FastColor.ARGB32.lerp(y < 5 ? 0.08F : 0.4F, color, shade) : shade;
                    put(outer + step * index, y, y == 2 && index < 5 ? FastColor.ARGB32.opaque(art.rim()) : pixel);
                }
            }
        }

        /** The plate, light in its upper four rows and dark below; the color functions count columns from the left end of the plate. */
        void body(int left, int length, RankBadges.Shape shape, IntUnaryOperator light, IntUnaryOperator dark, int rim,
                boolean glint) {
            for (int column = 0; column < length; column++) {
                int end = Math.min(column, length - 1 - column);
                for (int y = 0; y < CAPITAL; y++) {
                    int cut = switch (shape) {
                        case BOX -> y == 0 || y == CAPITAL - 1 ? 1 : 0;
                        case POINTED -> Math.abs(y - 3);
                        case SLANTED -> y * 2 / 3;
                        case RIBBON -> 0;
                    };
                    if (end < cut) {
                        continue;
                    }
                    boolean edge = end == cut && (shape == RankBadges.Shape.SLANTED || shape == RankBadges.Shape.POINTED && y < 4);
                    int color = y < 4 ? light.applyAsInt(column) : dark.applyAsInt(column);
                    if (rim != 0 && (y == 0 || edge)) {
                        color = FastColor.ARGB32.opaque(rim);
                        if (y == 0 && end < 3 && shape != RankBadges.Shape.BOX) {
                            color = FastColor.ARGB32.lerp(0.5F, color, WHITE);
                        }
                    }
                    put(left + column, y, color);
                    glinting.set(y * width + left + column, glint && y > 0);
                }
            }
        }

        void label(String label, int left, IntUnaryOperator shadow) {
            BitSet[] rows = BadgeFont.rows(label, left);
            for (int below = 1; below >= 0; below--) {
                for (int row = 0; row < rows.length; row++) {
                    for (int x = rows[row].nextSetBit(0); x >= 0; x = rows[row].nextSetBit(x + 1)) {
                        put(x, row + 1 + below, below == 1 ? shadow.applyAsInt(x) : WHITE);
                    }
                }
            }
        }

        /** One soft shadow a pixel down and to the right of everything painted so far. */
        void dropShadow() {
            // Backwards, so the pixel up and to the left is still unshaded when it is read.
            for (int index = colors.length - 1; index > width; index--) {
                if (colors[index] == 0 && index % width > 0 && colors[index - width - 1] != 0) {
                    colors[index] = SHADOW;
                }
            }
        }

        Sprite sprite(int body, int length) {
            int[] runs = new int[colors.length * Sprite.RUN];
            int size = 0;
            for (int y = 0; y < ROWS; y++) {
                for (int x = 0, end; x < width; x = end) {
                    int index = y * width + x;
                    boolean glint = glinting.get(index);
                    for (end = x + 1; end < width && colors[y * width + end] == colors[index]
                            && glinting.get(y * width + end) == glint; end++) {
                        // The run goes on.
                    }
                    if (colors[index] != 0) {
                        runs[size++] = x;
                        runs[size++] = y;
                        runs[size++] = end;
                        runs[size++] = colors[index];
                        runs[size++] = glint ? 1 : 0;
                    }
                }
            }
            return new Sprite(Arrays.copyOf(runs, size), body, length);
        }
    }

    /** A painted badge as runs of one color in a row; {@code body} and {@code length} place the glint. */
    private record Sprite(int[] runs, int body, int length) {
        static final int RUN = 5;

        void draw(VertexConsumer buffer, Matrix4f pose, int light, float x, float y, int alpha, float shine) {
            // The band starts before the plate and leaves it behind the other end.
            float middle = shine * (length + 14) - 4;
            for (int run = 0; run < runs.length; run += RUN) {
                int left = runs[run];
                int row = runs[run + 1];
                int right = runs[run + 2];
                int color = runs[run + 3];
                color = FastColor.ARGB32.color((color >>> 24) * alpha / 255, color);
                if (shine < 0 || runs[run + 4] == 0) {
                    quad(buffer, pose, light, x + left, y + row, x + right, color);
                    continue;
                }
                for (int from = left, to; from < right; from = to) {
                    float white = white(from - body + row - middle);
                    for (to = from + 1; to < right && white(to - body + row - middle) == white; to++) {
                        // The same strength goes on.
                    }
                    quad(buffer, pose, light, x + from, y + row, x + to,
                            FastColor.ARGB32.lerp(white, color, FastColor.ARGB32.color(color >>> 24, Look.WHITE)));
                }
            }
        }

        private static float white(float distance) {
            float away = Math.abs(distance);
            return away < 2 ? 0.6F : away < 4 ? 0.3F : 0;
        }

        private static void quad(VertexConsumer buffer, Matrix4f pose, int light, float left, float top, float right, int color) {
            vertex(buffer, pose, left, top).setColor(color).setLight(light);
            vertex(buffer, pose, left, top + 1).setColor(color).setLight(light);
            vertex(buffer, pose, right, top + 1).setColor(color).setLight(light);
            vertex(buffer, pose, right, top).setColor(color).setLight(light);
        }
    }
}
