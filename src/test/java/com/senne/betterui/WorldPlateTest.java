package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import sun.misc.Unsafe;

class WorldPlateTest {
    private static final int LIGHT = 7 << 20 | 3 << 4;
    private static final int DIM = 0x20FFFFFF;
    private static final int ADVANCE = 6;
    private static final int X = -30;
    private static final int Y = -10;
    private static final int TEXT_X = X + NamePlates.TEXT_OFFSET;
    private static final long BETWEEN_SWEEPS = 7000;
    private static final long IN_SWEEP = 1450;
    private static final NamePlates.Plate AMETHYST = new NamePlates.Plate(0x5A2FB0, 0xB48CFF, "Alex");

    private final Font font = font();

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void between() {
        at(BETWEEN_SWEEPS);
    }

    @AfterEach
    void restoreClock() {
        Util.timeSource = System::nanoTime;
    }

    static Stream<NamePlates.Plate> plates() {
        return Stream.of(AMETHYST, new NamePlates.Plate(0x1F5F8B, 0x6DD5ED, "Alex"), new NamePlates.Plate(0x8A3B14, 0xFFA64D, "Alex"),
                new NamePlates.Plate(0x1E6B45, 0x5CF2A5, "Alex"), new NamePlates.Plate(0x2A2438, 0xFFD700, "Alex"),
                new NamePlates.Plate(0xF0F0F0, 0x202020, "Alex"));
    }

    @ParameterizedTest
    @MethodSource("plates")
    void theFrameHasThePixelsOfTheMenusAndMoves(NamePlates.Plate plate) {
        for (FormattedCharSequence name : List.of(plain(), gradient())) {
            WorldPlate world = new WorldPlate(font, name, plate);
            for (long millis : new long[] {BETWEEN_SWEEPS, 7400, 7825, 8200}) {
                at(millis);
                Map<Long, Integer> expected = new HashMap<>();
                NamePlates.art(plate, NamePlates.readable(name, plate)).paint(4 * ADVANCE + NamePlates.EXTRA_WIDTH, millis / 1000.0,
                        (from, to, row, rgb) -> {
                            for (int x = from; x < to; x++) {
                                expected.put(pixel(X + x, Y - 1 + row), 0xFF000000 | rgb);
                            }
                        });
                assertEquals(expected, pixels(frame(draw(world, -1, Font.DisplayMode.NORMAL, new Matrix4f()))));
            }
        }
    }

    @ParameterizedTest
    @MethodSource("plates")
    void theLettersHaveTheReadableColorsAndTheDarkShadowOfTheMenus(NamePlates.Plate plate) {
        for (FormattedCharSequence name : List.of(plain(), gradient())) {
            List<Quad> text = text(draw(new WorldPlate(font, name, plate), -1, Font.DisplayMode.NORMAL, new Matrix4f()));
            List<Integer> colors = new ArrayList<>();
            NamePlates.readable(name, plate).accept((index, style, codePoint) -> colors.add(
                    style.getColor() == null ? 0xFFFFFF : style.getColor().getValue()));
            assertEquals(8, text.size());
            for (int letter = 0; letter < 4; letter++) {
                Quad shadow = text.get(2 * letter);
                Quad front = text.get(2 * letter + 1);
                assertEquals(0xFF000000 | PlateArt.of(plate).dark(), shadow.color);
                assertEquals(0xFF000000 | colors.get(letter), front.color);
                assertEquals(TEXT_X + letter * ADVANCE, front.x(0));
                assertEquals(Y, front.y(0));
                assertEquals(front.x(0) + 1, shadow.x(0));
                assertEquals(front.y(0) + 1, shadow.y(0));
                assertEquals(front.corners[0][3], shadow.corners[0][3]);
            }
        }
    }

    @Test
    void everyLayerIsInFrontOfTheOneBelowItAtAnyDistance() {
        at(IN_SWEEP);
        WorldPlate world = new WorldPlate(font, gradient(), AMETHYST);
        for (float distance : new float[] {2, 20, 64}) {
            Matrix4f pose = new Matrix4f().translate(0, 0, -distance).scale(0.025F, -0.025F, 0.025F);
            List<Quad> drawn = draw(world, -1, Font.DisplayMode.NORMAL, pose);
            List<Float> depths = Stream.concat(frame(drawn).stream(), text(drawn).stream())
                    .map(quad -> quad.corners[0][2]).distinct().sorted().toList();
            assertEquals(4, depths.size(), "frame, shadow, letters and glint at " + distance);
            assertTrue(frame(drawn).stream().allMatch(quad -> quad.corners[0][2] == depths.getFirst()));
            List<Quad> glint = text(drawn).stream().filter(quad -> quad.alpha() == NameGlint.OPACITY).toList();
            assertFalse(glint.isEmpty());
            assertTrue(glint.stream().allMatch(quad -> quad.corners[0][2] == depths.getLast()));
            // One step of a 24-bit depth buffer with the near plane of the game at 0.05.
            float step = distance * distance / (0.05F * (1 << 24));
            for (int layer = 1; layer < 4; layer++) {
                float apart = depths.get(layer) - depths.get(layer - 1);
                assertTrue(apart > 3 * step, distance + ": " + apart);
                assertTrue(apart < 0.026F, distance + ": " + apart);
            }
        }
    }

    @Test
    void theStripeCoversTheSamePartOfTheLettersAsInTheMenus() throws Exception {
        for (long millis = 925; millis < 2000; millis += 25) {
            at(millis);
            for (NamePlates.Plate plate : new NamePlates.Plate[] {AMETHYST, null}) {
                int textX = plate == null ? X : TEXT_X;
                Map<Long, Integer> expected = new HashMap<>();
                for (int[] box : scissors(textX, millis)) {
                    for (int x = box[0]; x < box[2]; x++) {
                        for (int y = box[1]; y < box[3]; y++) {
                            int column = x - textX;
                            // The glyphs of this test fill all of their advance but its last pixel and are 8 high.
                            if (column >= 0 && column < 4 * ADVANCE && column % ADVANCE < ADVANCE - 1 && y < Y + 8) {
                                expected.put(pixel(x, y), NameGlint.OPACITY << 24 | 0xFFFFFF);
                            }
                        }
                    }
                }
                List<Quad> glint = text(draw(new WorldPlate(font, gradient(), plate), -1, Font.DisplayMode.NORMAL, new Matrix4f()))
                        .stream().filter(quad -> quad.alpha() == NameGlint.OPACITY).toList();
                assertEquals(expected, pixels(glint), plate + " at " + millis);
                for (Quad quad : glint) {
                    for (float[] corner : quad.corners) {
                        float inGlyph = (corner[0] - textX) - ADVANCE * (float) Math.floor((quad.x(0) - textX) / ADVANCE);
                        assertEquals(inGlyph / (ADVANCE - 1), corner[3], 1e-4);
                        assertEquals((corner[1] - Y) / 8, corner[4], 1e-4);
                    }
                }
            }
        }
    }

    @Test
    void anUnderlinedOrSlantedNameGlintsInsideItsOwnQuads() {
        at(IN_SWEEP);
        List<FormattedCharSequence> letters = new ArrayList<>();
        for (int letter = 0; letter < 4; letter++) {
            Style style = Style.EMPTY.withColor(0xFF0000 + 40 * letter).withUnderlined(true).withItalic(true).withBold(true);
            letters.add(FormattedCharSequence.codepoint('A' + letter, style));
        }
        List<Quad> glint = text(draw(new WorldPlate(font, FormattedCharSequence.composite(letters), AMETHYST), -1,
                Font.DisplayMode.NORMAL, new Matrix4f())).stream().filter(quad -> quad.alpha() == NameGlint.OPACITY).toList();
        assertTrue(glint.stream().anyMatch(quad -> quad.y(0) >= Y + 8), "the underline");
        assertTrue(glint.stream().anyMatch(quad -> quad.x(0) != quad.x(1)), "the slant");
        for (Quad quad : glint) {
            for (float[] corner : quad.corners) {
                for (float value : corner) {
                    assertTrue(Float.isFinite(value));
                }
            }
            assertTrue(quad.y(0) < quad.y(1) && quad.x(0) <= quad.x(3) && quad.x(1) <= quad.x(2), "turned over");
        }
    }

    @ParameterizedTest
    @MethodSource("plates")
    void behindAWallThePlateIsOnlyADimOutlineInItsOwnShape(NamePlates.Plate plate) {
        at(IN_SWEEP);
        WorldPlate world = new WorldPlate(font, gradient(), plate);
        List<Quad> solid = draw(world, -1, Font.DisplayMode.NORMAL, new Matrix4f());
        List<Quad> dim = draw(world, DIM, Font.DisplayMode.SEE_THROUGH, new Matrix4f());
        List<Quad> frame = dim.stream().filter(quad -> quad.type == RenderType.textBackgroundSeeThrough()).toList();
        assertEquals(pixels(frame(solid)).keySet(), pixels(frame).keySet());
        assertTrue(frame.size() < 30, "quads: " + frame.size());
        assertTrue(frame.stream().allMatch(quad -> quad.alpha() == 0x3F));
        assertEquals(2, frame.stream().map(quad -> quad.color).distinct().count());
        List<Quad> text = dim.stream().filter(quad -> !frame.contains(quad)).toList();
        // The same letters and glint, but none of the four shadows, which could be sorted in front of them.
        assertEquals(text(solid).size() - 4, text.size());
        int shade = PlateArt.of(plate).dark();
        assertTrue(text.stream().noneMatch(quad -> (quad.color & 0xFFFFFF) == shade));
        // Below 0.1 the shader drops the pixel.
        assertTrue(text.stream().allMatch(quad -> quad.type == seeThrough() && quad.alpha() <= 0x20 && quad.alpha() >= 26));
    }

    @Test
    void aSneakingNameIsDimInItsOnlyPass() {
        List<Quad> drawn = draw(new WorldPlate(font, plain(), AMETHYST), DIM, Font.DisplayMode.NORMAL, new Matrix4f());
        assertTrue(frame(drawn).stream().allMatch(quad -> quad.alpha() == 0x3F));
        assertTrue(text(drawn).stream().allMatch(quad -> quad.alpha() == 0x20));
        assertEquals(drawn.size(), frame(drawn).size() + text(drawn).size());
    }

    @ParameterizedTest
    @EnumSource(value = Font.DisplayMode.class, names = {"NORMAL", "SEE_THROUGH"})
    void everythingHasTheLightAndThePoseOfTheName(Font.DisplayMode mode) {
        at(IN_SWEEP);
        WorldPlate world = new WorldPlate(font, gradient(), AMETHYST);
        Matrix4f pose = new Matrix4f().translate(3, 5, -7).rotateY(0.5F).rotateX(0.3F).scale(0.025F, -0.025F, 0.025F);
        List<Quad> flat = draw(world, -1, mode, new Matrix4f());
        List<Quad> posed = draw(world, -1, mode, pose);
        assertEquals(flat.size(), posed.size());
        for (int index = 0; index < flat.size(); index++) {
            assertEquals(LIGHT, posed.get(index).light);
            for (int corner = 0; corner < 4; corner++) {
                float[] from = flat.get(index).corners[corner];
                float[] to = posed.get(index).corners[corner];
                Vector3f expected = pose.transformPosition(from[0], from[1], from[2], new Vector3f());
                assertEquals(0, expected.distance(to[0], to[1], to[2]), 1e-5);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = Font.DisplayMode.class, names = {"NORMAL", "SEE_THROUGH"})
    void aBareNameIsThatOfVanillaBetweenTwoSweeps(Font.DisplayMode mode) {
        WorldPlate world = new WorldPlate(font, gradient(), null);
        assertEquals(4 * ADVANCE, world.width());
        assertEquals(4 * ADVANCE + NamePlates.EXTRA_WIDTH, new WorldPlate(font, gradient(), AMETHYST).width());
        Recorder vanilla = new Recorder();
        font.drawInBatch(gradient(), X, Y, DIM, false, new Matrix4f(), vanilla, mode, 0, LIGHT);
        assertEquals(described(vanilla.quads), described(draw(world, DIM, mode, new Matrix4f())));
    }

    @Test
    void aPlainNameNeverGlints() {
        at(IN_SWEEP);
        assertEquals(8, text(draw(new WorldPlate(font, plain(), AMETHYST), -1, Font.DisplayMode.NORMAL, new Matrix4f())).size());
        assertEquals(4, draw(new WorldPlate(font, plain(), null), -1, Font.DisplayMode.NORMAL, new Matrix4f()).size());
    }

    @Test
    void withoutAnimationsNothingMoves(@TempDir Path directory) {
        ChatConfig.Values original = ChatConfig.current();
        WorldPlate world = new WorldPlate(font, gradient(), AMETHYST);
        at(IN_SWEEP);
        List<String> moving = described(draw(world, -1, Font.DisplayMode.NORMAL, new Matrix4f()));
        try {
            ChatConfig.set(directory.resolve("still.json"), ChatConfig.parse("{\"chatAnimations\":false}"));
            at(IN_SWEEP + 25);
            List<String> still = described(draw(world, -1, Font.DisplayMode.NORMAL, new Matrix4f()));
            assertNotEquals(moving, still);
            for (long millis = 0; millis < 8000; millis += 175) {
                at(millis);
                assertEquals(still, described(draw(world, -1, Font.DisplayMode.NORMAL, new Matrix4f())));
            }
        } finally {
            ChatConfig.set(directory.resolve("restore.json"), original);
        }
    }

    @Test
    void aFrameMakesNoObjectsBesidesThoseOfOneTextOfTheFont() {
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        WorldPlate world = new WorldPlate(font, gradient(), AMETHYST);
        Matrix4f pose = new Matrix4f();
        Sink sink = new Sink();
        at(IN_SWEEP);
        // The matrix and the output that Font makes for every text are 152 bytes; one vector per corner would be thousands.
        long made = allocated(threads, () -> world.draw(X, Y, -1, pose, sink, Font.DisplayMode.NORMAL, LIGHT));
        assertTrue(made <= 100 * 160, made + " bytes in 100 frames");
    }

    private static long allocated(com.sun.management.ThreadMXBean threads, Runnable draw) {
        long least = Long.MAX_VALUE;
        // The virtual machine now and then adds a block of its own, so only the cheapest round counts.
        for (int round = 0; round < 10; round++) {
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int frame = 0; frame < 100; frame++) {
                draw.run();
            }
            least = Math.min(least, threads.getCurrentThreadAllocatedBytes() - before);
        }
        return least;
    }

    private static void at(long millis) {
        Util.timeSource = () -> millis * 1_000_000;
    }

    private static FormattedCharSequence plain() {
        return FormattedCharSequence.forward("Alex", Style.EMPTY);
    }

    private static FormattedCharSequence gradient() {
        List<FormattedCharSequence> letters = new ArrayList<>();
        int[] colors = {0xFF5555, 0x1A1A6E, 0x55FF55, 0xFFD700};
        for (int letter = 0; letter < 4; letter++) {
            letters.add(FormattedCharSequence.codepoint("Alex".charAt(letter), Style.EMPTY.withColor(colors[letter])));
        }
        return FormattedCharSequence.composite(letters);
    }

    private static List<Quad> draw(WorldPlate world, int color, Font.DisplayMode mode, Matrix4f pose) {
        Recorder recorder = new Recorder();
        world.draw(X, Y, color, pose, recorder, mode, LIGHT);
        assertTrue(recorder.quads.stream().allMatch(quad -> quad.filled == 4));
        return recorder.quads;
    }

    private static List<Quad> frame(List<Quad> quads) {
        return quads.stream().filter(quad -> quad.type == RenderType.textBackground()).toList();
    }

    private static List<Quad> text(List<Quad> quads) {
        return quads.stream().filter(quad -> quad.type == RenderType.text(Glyphs.NAME)).toList();
    }

    private static RenderType seeThrough() {
        return RenderType.textSeeThrough(Glyphs.NAME);
    }

    private static List<String> described(List<Quad> quads) {
        return quads.stream().map(quad -> quad.type + " " + Integer.toHexString(quad.color) + " " + quad.light + " "
                + Arrays.deepToString(quad.corners)).toList();
    }

    /** The color of every pixel under upright quads, each of them exactly once. */
    private static Map<Long, Integer> pixels(List<Quad> quads) {
        Map<Long, Integer> pixels = new HashMap<>();
        for (Quad quad : quads) {
            for (int x = Math.round(quad.x(0)); x < Math.round(quad.x(2)); x++) {
                for (int y = Math.round(quad.y(0)); y < Math.round(quad.y(2)); y++) {
                    assertEquals(null, pixels.put(pixel(x, y), quad.color), x + ", " + y);
                }
            }
        }
        return pixels;
    }

    private static long pixel(int x, int y) {
        return (long) x << 32 | y & 0xFFFFFFFFL;
    }

    /** The boxes the menus cut the stripe out with. */
    private List<int[]> scissors(int textX, long millis) throws Exception {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        Canvas canvas = (Canvas) ((Unsafe) unsafe.get(null)).allocateInstance(Canvas.class);
        canvas.pose = new PoseStack();
        canvas.boxes = new ArrayList<>();
        NameGlint.draw(canvas, font, gradient(), textX, Y, 255, millis);
        return canvas.boxes;
    }

    private static Font font() {
        FontSet glyphs = new Glyphs();
        return new Font(location -> glyphs, false);
    }

    private static final class Canvas extends GuiGraphics {
        private PoseStack pose;
        private List<int[]> boxes;

        private Canvas() {
            super(null, null);
        }

        @Override
        public PoseStack pose() {
            return pose;
        }

        @Override
        public void enableScissor(int minX, int minY, int maxX, int maxY) {
            boxes.add(new int[] {minX, minY, maxX, maxY});
        }

        @Override
        public void disableScissor() {
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
            return 0;
        }
    }

    private record Glyph() implements GlyphInfo {
        @Override
        public float getAdvance() {
            return ADVANCE;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Glyphs extends FontSet {
        private static final ResourceLocation NAME = ResourceLocation.withDefaultNamespace("default");
        private final GlyphInfo info = new Glyph();
        private final BakedGlyph glyph =
                new BakedGlyph(GlyphRenderTypes.createForColorTexture(NAME), 0, 1, 0, 1, 0, ADVANCE - 1, 0, 8);

        private Glyphs() {
            super(null, NAME);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return info;
        }

        @Override
        public BakedGlyph getGlyph(int character) {
            return glyph;
        }

        @Override
        public BakedGlyph whiteGlyph() {
            return glyph;
        }
    }

    /** Four corners of x, y, z, u and v. */
    private static final class Quad {
        private final RenderType type;
        private final float[][] corners = new float[4][5];
        private int filled;
        private int color;
        private int light;

        private Quad(RenderType type) {
            this.type = type;
        }

        private float x(int corner) {
            return corners[corner][0];
        }

        private float y(int corner) {
            return corners[corner][1];
        }

        private int alpha() {
            return color >>> 24;
        }
    }

    private static final class Recorder implements MultiBufferSource, VertexConsumer {
        private final List<Quad> quads = new ArrayList<>();
        private RenderType type;

        @Override
        public VertexConsumer getBuffer(RenderType requested) {
            type = requested;
            return this;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (quads.isEmpty() || quads.getLast().filled == 4) {
                quads.add(new Quad(type));
            }
            Quad quad = quads.getLast();
            System.arraycopy(new float[] {x, y, z}, 0, quad.corners[quad.filled++], 0, 3);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            quads.getLast().color = FastColor.ARGB32.color(alpha, red, green, blue);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            float[] corner = quads.getLast().corners[quads.getLast().filled - 1];
            corner[3] = u;
            corner[4] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            throw new UnsupportedOperationException();
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            quads.getLast().light = v << 16 | u;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Sink implements MultiBufferSource, VertexConsumer {
        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return this;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
