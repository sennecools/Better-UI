package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** A player name above a player in the world, on its plate or bare, with the shadow and the glint that {@link NamePlates} gives it. */
final class WorldPlate {
    private static final long STEP_MILLIS = 25;
    private static final int RUN = 4;
    private static final int WHITE = 0xFFFFFF;
    // As strong as the default background of vanilla behind a faint name.
    private static final int FAINT = 0x3F;
    private static final float MIN_LAYER = 0.05F;
    private static final float MAX_LAYER = 1;
    // Four steps of a 24-bit depth buffer, which grow with the square of the distance, in the pixels of a name tag.
    private static final float LAYER_PER_SQUARE = 2.0E-4F;
    private static final Matrix4f FLAT = new Matrix4f();
    private static final Pen PEN = new Pen();

    private final Font font;
    private final Letters name;
    private final @Nullable PlateArt art;
    private final int shade;
    private final boolean gradient;
    private final PlateArt.Runs recorder = this::record;
    private int[] runs = new int[128 * RUN];
    private int size;
    private int textWidth = -1;
    private long step = -1;
    private boolean moving;

    /** {@code name} holds only the letters of the player's name, in the colors from before {@link NamePlates#readable}. */
    WorldPlate(Font font, FormattedCharSequence name, @Nullable NamePlates.Plate plate) {
        this.font = font;
        this.name = Letters.of(plate == null ? name : NamePlates.readable(name, plate));
        art = plate == null ? null : NamePlates.art(plate, this.name);
        shade = plate == null ? 0 : PlateArt.of(plate).dark();
        gradient = NameGlint.gradient(this.name);
    }

    /** The width of the name with the ends of its plate. */
    int width() {
        refresh(Util.getMillis());
        return textWidth + (art == null ? 0 : NamePlates.EXTRA_WIDTH);
    }

    /** Draws everything from the left edge {@code x} of the plate, on a text line at {@code y}, in a color whose alpha is visible. */
    void draw(float x, float y, int color, Matrix4f pose, MultiBufferSource buffers, Font.DisplayMode mode, int light) {
        long millis = Util.getMillis();
        refresh(millis);
        float layer = layer(pose);
        float textX = x;
        if (art != null) {
            frame(x, y - 1, color >>> 24, pose, buffers, mode, light);
            textX += NamePlates.TEXT_OFFSET;
        }
        float sweep = gradient && moving ? NameGlint.sweep(millis) : -1;
        // Behind walls nothing tests the depth and the quads are sorted by distance, so a shadow could cover the letters.
        PEN.start(buffers, pose, layer, art != null && mode != Font.DisplayMode.SEE_THROUGH, shade);
        if (sweep >= 0) {
            PEN.glint(NameGlint.left(textX, textWidth, sweep), y, (color >>> 24) * NameGlint.OPACITY / 255);
        }
        font.drawInBatch(name, textX, y, color, false, FLAT, PEN, mode, 0, light);
        PEN.stop();
    }

    // Measured again as well, because a resource reload can change the glyphs under a cached name.
    private void refresh(long millis) {
        long now = millis / STEP_MILLIS;
        if (now == step) {
            return;
        }
        step = now;
        int measured = Mth.ceil(font.getSplitter().stringWidth(name));
        boolean animated = ChatConfig.chatAnimations();
        if (art != null && (animated || moving || measured != textWidth)) {
            size = 0;
            art.paint(measured + NamePlates.EXTRA_WIDTH, animated ? now * STEP_MILLIS / 1000.0 : 0, recorder);
        }
        moving = animated;
        textWidth = measured;
    }

    private void record(int from, int to, int row, int rgb) {
        if (size == runs.length) {
            runs = Arrays.copyOf(runs, 2 * size);
        }
        runs[size++] = from;
        runs[size++] = to;
        runs[size++] = row;
        runs[size++] = rgb;
    }

    /** How far apart the frame, the shadow, the letters and the glint are, so the depth buffer keeps them in order. */
    private static float layer(Matrix4f pose) {
        float square = pose.m30() * pose.m30() + pose.m31() * pose.m31() + pose.m32() * pose.m32();
        return Math.clamp(square * LAYER_PER_SQUARE, MIN_LAYER, MAX_LAYER);
    }

    /** The painted plate, or behind walls only its outline in two plain colors. */
    private void frame(float x, float y, int alpha, Matrix4f pose, MultiBufferSource buffers, Font.DisplayMode mode, int light) {
        boolean plain = mode == Font.DisplayMode.SEE_THROUGH;
        VertexConsumer out = buffers.getBuffer(plain ? RenderType.textBackgroundSeeThrough() : RenderType.textBackground());
        int opacity = alpha == 255 ? alpha : Math.min(FAINT, 2 * alpha);
        for (int run = 0, next; run < size; run = next) {
            next = run + RUN;
            int to = runs[run + 1];
            int row = runs[run + 2];
            int rgb = runs[run + 3];
            if (plain) {
                for (; next < size && runs[next + 2] == row && runs[next] == to; next += RUN) {
                    to = runs[next + 1];
                }
                rgb = row < 4 ? art.top() : art.bottom();
            }
            int color = FastColor.ARGB32.color(opacity, rgb);
            float left = x + runs[run];
            float right = x + to;
            float top = y + row;
            vertex(out, pose, left, top, 0).setColor(color).setLight(light);
            vertex(out, pose, left, top + 1, 0).setColor(color).setLight(light);
            vertex(out, pose, right, top + 1, 0).setColor(color).setLight(light);
            vertex(out, pose, right, top, 0).setColor(color).setLight(light);
        }
    }

    // VertexConsumer.addVertex with a matrix makes a new vector for every corner.
    private static VertexConsumer vertex(VertexConsumer out, Matrix4f pose, float x, float y, float z) {
        return out.addVertex(pose.m00() * x + pose.m10() * y + pose.m20() * z + pose.m30(),
                pose.m01() * x + pose.m11() * y + pose.m21() * z + pose.m31(),
                pose.m02() * x + pose.m12() * y + pose.m22() * z + pose.m32());
    }

    /** A text with its final styles, so drawing it makes no new ones. */
    private record Letters(int[] codePoints, Style[] styles) implements FormattedCharSequence {
        static Letters of(FormattedCharSequence text) {
            List<Integer> codePoints = new ArrayList<>();
            List<Style> styles = new ArrayList<>();
            text.accept((index, style, codePoint) -> {
                codePoints.add(codePoint);
                styles.add(style);
                return true;
            });
            return new Letters(codePoints.stream().mapToInt(Integer::intValue).toArray(), styles.toArray(Style[]::new));
        }

        @Override
        public boolean accept(FormattedCharSink sink) {
            for (int index = 0; index < codePoints.length; index++) {
                if (!sink.accept(index, styles[index], codePoints[index])) {
                    return false;
                }
            }
            return true;
        }
    }

    /** Takes the quads of the font flat and puts each on the pose with its shadow behind it and the glint in front. */
    private static final class Pen implements MultiBufferSource, VertexConsumer {
        private final float[] xs = new float[4];
        private final float[] ys = new float[4];
        private final float[] zs = new float[4];
        private final float[] us = new float[4];
        private final float[] vs = new float[4];
        private int corner;
        private int color;
        private int blockLight;
        private int skyLight;
        private MultiBufferSource buffers;
        private VertexConsumer out;
        private Matrix4f pose;
        private float layer;
        private boolean shaded;
        private int shade;
        private int stripe;
        private float line;
        private int shine;

        void start(MultiBufferSource buffers, Matrix4f pose, float layer, boolean shaded, int shade) {
            this.buffers = buffers;
            this.pose = pose;
            this.layer = layer;
            this.shaded = shaded;
            this.shade = shade;
            corner = 0;
            shine = 0;
        }

        void glint(int stripe, float line, int shine) {
            this.stripe = stripe;
            this.line = line;
            this.shine = shine;
        }

        void stop() {
            buffers = null;
            out = null;
            pose = null;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            out = buffers.getBuffer(type);
            return this;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            xs[corner] = x;
            ys[corner] = y;
            zs[corner] = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            color = FastColor.ARGB32.color(alpha, red, green, blue);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            us[corner] = u;
            vs[corner] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        // The light is the last thing the font gives a corner.
        @Override
        public VertexConsumer setUv2(int u, int v) {
            blockLight = u;
            skyLight = v;
            if (++corner == 4) {
                corner = 0;
                quad();
            }
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        private void quad() {
            float letters = shaded ? 2 * layer : 0;
            if (shaded) {
                copy(1, layer, FastColor.ARGB32.color(color >>> 24, shade));
            }
            copy(0, letters, color);
            if (shine > 0) {
                for (int[] rows : NameGlint.SLANT) {
                    shine(rows, letters + layer);
                }
            }
        }

        private void copy(float offset, float depth, int tint) {
            for (int index = 0; index < 4; index++) {
                put(xs[index] + offset, ys[index] + offset, zs[index] + depth, tint, us[index], vs[index]);
            }
        }

        /** The part of the quad inside one step of the slanted stripe, which the menus cut out with a scissor. */
        private void shine(int[] rows, float depth) {
            // A glyph starts at its top left corner, an underline at its bottom left one.
            int first = ys[0] == ys[1] ? 3 : 0;
            float top = ys[first];
            float height = ys[(first + 1) % 4] - top;
            float from = Math.clamp((line + rows[0] - top) / height, 0F, 1F);
            float to = Math.clamp((line + rows[1] - top) / height, 0F, 1F);
            int left = stripe + rows[2];
            int right = left + NameGlint.WIDTH;
            boolean crossed = across(first, from, left) < across(first, from, right)
                    || across(first, to, left) < across(first, to, right);
            // Also false for the NaN of a quad without a size.
            if (!(from < to) || !crossed) {
                return;
            }
            cut(first, from, left, depth);
            cut(first, to, left, depth);
            cut(first, to, right, depth);
            cut(first, from, right, depth);
        }

        /** How far {@code x} is from the left to the right side of the quad, at {@code down} of its height. */
        private float across(int first, float down, float x) {
            float left = side(xs, first, down);
            return Math.clamp((x - left) / (opposite(xs, first, down) - left), 0F, 1F);
        }

        private void cut(int first, float down, float x, float depth) {
            float across = across(first, down, x);
            put(Mth.lerp(across, side(xs, first, down), opposite(xs, first, down)),
                    Mth.lerp(across, side(ys, first, down), opposite(ys, first, down)), zs[first] + depth,
                    FastColor.ARGB32.color(shine, WHITE),
                    Mth.lerp(across, side(us, first, down), opposite(us, first, down)),
                    Mth.lerp(across, side(vs, first, down), opposite(vs, first, down)));
        }

        private static float side(float[] values, int first, float down) {
            return Mth.lerp(down, values[first], values[(first + 1) % 4]);
        }

        private static float opposite(float[] values, int first, float down) {
            return Mth.lerp(down, values[(first + 3) % 4], values[(first + 2) % 4]);
        }

        private void put(float x, float y, float z, int tint, float u, float v) {
            vertex(out, pose, x, y, z).setColor(tint).setUv(u, v).setUv2(blockLight, skyLight);
        }
    }
}
