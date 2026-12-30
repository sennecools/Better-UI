package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.BadgeRenderer.Look;
import com.senne.betterui.RankBadges.Badge;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FastColor;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BadgeFontTest {
    private static final String CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int LIGHT = 0x00A00050;
    private static final int ALPHA = 0x80;

    private static final LongSupplier CLOCK = BadgeRenderer.clock;

    @BeforeAll
    static void prepareClient() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // No glint runs at this time.
        BadgeRenderer.clock = () -> 0;
    }

    @AfterAll
    static void restoreClock() {
        BadgeRenderer.clock = CLOCK;
    }

    @Test
    void everyCharacterHasItsOwnGlyphWithoutEmptyColumnsAtItsSides() {
        Set<String> shapes = new HashSet<>(Set.of(shape("?")));
        for (String character : CHARACTERS.split("")) {
            int width = BadgeFont.width(character);
            assertTrue(width >= 3 && width <= 5, character);
            assertTrue(shapes.add(shape(character)), character);
            BitSet[] rows = BadgeFont.rows(character, 0);
            assertEquals(BadgeFont.HEIGHT, rows.length);
            assertTrue(Arrays.stream(rows).noneMatch(BitSet::isEmpty), character);
            assertTrue(Arrays.stream(rows).anyMatch(row -> row.get(0)), character);
            assertEquals(width, Arrays.stream(rows).mapToInt(BitSet::length).max().orElseThrow(), character);
        }
    }

    @Test
    void noPrintableCharacterIsDrawnAsMissing() {
        String missing = shape("\u00e9");
        for (char character = '!'; character <= '~'; character++) {
            assertNotEquals(missing, shape(String.valueOf(character)), String.valueOf(character));
        }
    }

    @Test
    void noGlyphHasASolidBlock() {
        for (String character : CHARACTERS.split("")) {
            BitSet[] rows = BadgeFont.rows(character, 0);
            for (int row = 1; row < rows.length; row++) {
                BitSet both = (BitSet) rows[row].clone();
                both.and(rows[row - 1]);
                assertTrue(both.stream().noneMatch(x -> both.get(x + 1)), character);
            }
        }
    }

    @Test
    void wideLettersHaveRoomForTheirDiagonals() {
        assertEquals(String.join("\n",
                "#...#.#...#.####.",
                "##.##.#...#.#...#",
                "#.#.#.#.#.#.####.",
                "#...#.##.##.#..#.",
                "#...#.#...#.#...#"), shape("MWR"));
    }

    @ParameterizedTest
    @CsvSource({"'', 0", "I, 3", "MOD, 17", "OWNER, 29", "Owner, 29", "A1, 9", "A A, 15", "\u00e9, 3"})
    void widthCountsOnePixelBetweenGlyphsAndNoneBehindTheLast(String text, int width) {
        assertEquals(width, BadgeFont.width(text));
    }

    @Test
    void aTextIsItsGlyphsNextToEachOther() {
        assertEquals(String.join("\n",
                ".###..#...#",
                "#...#.##..#",
                "#####.#.#.#",
                "#...#.#..##",
                "#...#.#...#"), shape("An"));
        BitSet[] rows = BadgeFont.rows("AN", 0);
        BitSet[] moved = BadgeFont.rows("AN", 2);
        for (int row = 0; row < BadgeFont.HEIGHT; row++) {
            assertEquals(rows[row].stream().map(x -> x + 2).boxed().toList(), moved[row].stream().boxed().toList());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "Owner, F6A6D8, 8F7CFF, false", "Admin, FF5A5F, FF9A52, false", "Mod, 57C7FF, 7B7CFF, false", "Inferium, 54B77E, 9BE0B5, true",
        "Prudentium, 5EDB55, C7F55A, true", "Tertium, E0B53B, FFE06A, true", "Imperium, 4A8CFF, 7A5BFF, false",
        "Supremium, FF7A39, FF4E86, false", "Insanium, FF4F93, 7E5CFF, false"
    })
    void onlyTheBrightestGradientsFromTheServerAreCapped(String rank, String from, String to, boolean capped) {
        Badge badge = badge(ColoredText.parse("<gradient:#" + from + ":#" + to + ">[" + rank + "]</gradient> Ally"));
        assertEquals(capped ? new Look(0xD1D1D1, 0xD1D1D1, 255) : new Look(0xFFFFFF, 0xFFFFFF, 255), Look.of(badge));
        assertWhiteWithADarkShadow(badge);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[Owner]", "[Admin]", "[Mod]", "[Inferium]", "[Prudentium]", "[Tertium]", "[Imperium]", "[Supremium]",
        "[Insanium]", "[VIP]"})
    void everyRankIsWhiteWithADarkShadow(String text) {
        assertWhiteWithADarkShadow(badge(Component.literal(text)));
    }

    @Test
    void anUnknownRankIsWhiteWithADarkShadow() {
        Predicate<String> online = RankBadges.online;
        RankBadges.online = name -> true;
        try {
            assertWhiteWithADarkShadow(badge(Component.literal("[Helper] Ally")));
        } finally {
            RankBadges.online = online;
        }
    }

    @Test
    void aTitleIsWhiteOnTranslucentDarkGlass() {
        Badge title = badge(ColoredText.parse("<gradient:#FFAA00:#FFFF55>Champion</gradient> Ally"));
        assertTrue(title.title());
        assertWhiteWithADarkShadow(title);
        List<Quad> glass = draw(title, Font.DisplayMode.NORMAL, -1).stream().filter(quad -> quad.color != -1).toList();
        assertTrue(glass.stream().allMatch(quad -> quad.alpha() < 255 && Look.luminance(quad.color) < 0.2F));
        assertTrue(draw(title, Font.DisplayMode.SEE_THROUGH, 0x20FFFFFF).stream().allMatch(quad -> quad.alpha() / 255F >= 0.1F));
    }

    @ParameterizedTest
    @EnumSource(value = Font.DisplayMode.class, names = {"NORMAL", "SEE_THROUGH"})
    void theLabelIsMadeOfWholePixelsInsideThePlate(Font.DisplayMode mode) {
        Badge badge = badge(Component.literal("[Mod]"));
        List<Quad> quads = draw(badge, mode, ALPHA << 24 | 0xFFFFFF);
        assertTrue(quads.stream().allMatch(quad -> quad.light == LIGHT));
        int width = 9 + BadgeFont.width("MOD") + 4;
        assertEquals(width, RankBadges.width(badge));
        Map<Long, Integer> painted = painted(quads);
        int soft = 0x96 * ALPHA / 255 << 24;
        painted.forEach((pixel, color) -> {
            int x = (int) (pixel >> 32);
            int y = pixel.intValue();
            boolean shadow = color == soft;
            assertEquals(shadow ? soft >>> 24 : ALPHA, color >>> 24);
            assertTrue(x >= 0 && x < width + (shadow ? 1 : 0) && y >= 0 && y < (shadow ? 8 : 7), x + ", " + y);
        });
        Set<Long> ink = ink("MOD", 11);
        assertEquals(ink, painted.keySet().stream()
                .filter(pixel -> pixel >> 32 >= 9 && painted.get(pixel) == (ALPHA << 24 | 0xFFFFFF)).collect(Collectors.toSet()));
        int shadow = ALPHA << 24 | RankBadges.art(badge).shadow();
        ink.stream().map(pixel -> pixel + 1).filter(pixel -> !ink.contains(pixel))
                .forEach(pixel -> assertEquals(shadow, painted.get(pixel)));
    }

    @ParameterizedTest
    @CsvSource({"atm10, 16", "mons, 16", "discord, 8"})
    void logosAreBundledInTheirOwnResolution(String icon, int size) throws IOException {
        BufferedImage image = icon(icon);
        assertEquals(List.of(size, size), List.of(image.getWidth(), image.getHeight()));
    }

    @Test
    void theModpackLogosAreEquallyLarge() throws IOException {
        assertEquals(new Rectangle(16, 16), visibleBounds(icon("atm10")));
        assertEquals(visibleBounds(icon("atm10")), visibleBounds(icon("mons")));
    }

    @ParameterizedTest
    @CsvSource({"[All The Mods 10], atm10", "[Mons], mons", "[Discord], discord"})
    void aServerIsItsWholeLogo(String text, String icon) {
        ResourceLocation logo = ResourceLocation.fromNamespaceAndPath("betterui", "textures/icons/" + icon + ".png");
        assertNotNull(BadgeFontTest.class.getResource("/assets/betterui/" + logo.getPath()));
        Badge badge = badge(Component.literal(text));
        assertEquals(List.of(new Quad(RenderType.text(logo), 0, 0, 8, 8, 0, 1, -1, LIGHT)), draw(badge, Font.DisplayMode.NORMAL, -1));
        assertEquals(List.of(new Quad(RenderType.textSeeThrough(logo), 0, 0, 8, 8, 0, 1, 0x20FFFFFF, LIGHT)),
                draw(badge, Font.DisplayMode.SEE_THROUGH, 0x20FFFFFF));
    }

    private static BufferedImage icon(String name) throws IOException {
        return ImageIO.read(BadgeFontTest.class.getResource("/assets/betterui/textures/icons/" + name + ".png"));
    }

    private static Rectangle visibleBounds(BufferedImage image) {
        Rectangle bounds = new Rectangle(-1, -1);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) >>> 24 != 0) {
                    bounds.add(new Rectangle(x, y, 1, 1));
                }
            }
        }
        return bounds;
    }

    private static void assertWhiteWithADarkShadow(Badge badge) {
        RankBadges.Art art = RankBadges.art(badge);
        int tail = art != null && badge.shape() == RankBadges.Shape.RIBBON ? RankBadges.RIBBON_TAIL : 0;
        int width = RankBadges.width(badge);
        int left = badge.title() ? (width - BadgeFont.width(badge.label())) / 2
                : width - tail - badge.shape().padding - BadgeFont.width(badge.label());
        Set<Long> ink = ink(badge.label(), left);
        Map<Long, Integer> painted = painted(draw(badge, Font.DisplayMode.NORMAL, -1));
        // The icon in front of a rank is white too.
        int tile = art == null ? 0 : 9;
        assertEquals(ink, painted.keySet().stream().filter(pixel -> pixel >> 32 >= tile && painted.get(pixel) == -1)
                .collect(Collectors.toSet()), badge.label());
        // The shadow of a title falls to the side as well.
        long below = badge.title() ? pixel(1, 1) : pixel(0, 1);
        ink.stream().map(pixel -> pixel + below).filter(pixel -> !ink.contains(pixel)).forEach(pixel -> {
            int color = painted.get(pixel);
            assertTrue(Look.luminance(color) < 0.2F, badge.label());
            if (art != null) {
                assertEquals(0xFF000000 | art.shadow(), color, badge.label());
            }
        });
    }

    /** The pixels of the letters of a label that starts in column {@code left}. */
    private static Set<Long> ink(String label, int left) {
        BitSet[] rows = BadgeFont.rows(label, left);
        return IntStream.range(0, rows.length).boxed()
                .flatMap(row -> rows[row].stream().mapToObj(x -> pixel(x, row + 1))).collect(Collectors.toSet());
    }

    private static Badge badge(Component text) {
        return RankBadges.find(text, 0, text.getString().length()).getFirst();
    }

    private static List<Quad> draw(Badge badge, Font.DisplayMode mode, int color) {
        Recorder recorder = new Recorder();
        BadgeRenderer.drawInWorld(badge, 0, 0, color, new Matrix4f(), recorder, mode, LIGHT);
        return recorder.quads();
    }

    /** The color of every pixel that the quads cover, each of them exactly once. */
    private static Map<Long, Integer> painted(List<Quad> quads) {
        Map<Long, Integer> painted = new HashMap<>();
        for (Quad quad : quads) {
            for (int x = (int) Math.ceil(quad.left - 0.5); x + 0.5 < quad.right; x++) {
                for (int y = (int) quad.top; y < quad.bottom; y++) {
                    assertNull(painted.put(pixel(x, y), quad.color), x + ", " + y);
                }
            }
        }
        return painted;
    }

    private static long pixel(int x, int y) {
        return (long) x << 32 | y & 0xFFFFFFFFL;
    }

    private static String shape(String text) {
        BitSet[] rows = BadgeFont.rows(text, 0);
        return Arrays.stream(rows).map(row -> IntStream.range(0, BadgeFont.width(text)).mapToObj(x -> row.get(x) ? "#" : ".")
                .collect(Collectors.joining())).collect(Collectors.joining("\n"));
    }

    private record Quad(RenderType type, float left, float top, float right, float bottom, float fromU, float toU, int color, int light) {
        int alpha() {
            return color >>> 24;
        }
    }

    private static final class Recorder implements MultiBufferSource, VertexConsumer {
        private final List<float[]> corners = new ArrayList<>();
        private final List<RenderType> types = new ArrayList<>();
        private final List<int[]> colors = new ArrayList<>();
        private RenderType type;

        List<Quad> quads() {
            List<Quad> quads = new ArrayList<>();
            for (int index = 0; index < corners.size(); index += 4) {
                float[] from = corners.get(index);
                float[] to = corners.get(index + 2);
                quads.add(new Quad(types.get(index), from[0], from[1], to[0], to[1], from[2], to[2], colors.get(index)[0], colors.get(index)[1]));
            }
            return quads;
        }

        @Override
        public VertexConsumer getBuffer(RenderType requested) {
            type = requested;
            return this;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            corners.add(new float[] {x, y, 0});
            types.add(type);
            colors.add(new int[2]);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            colors.getLast()[0] = FastColor.ARGB32.color(alpha, red, green, blue);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            corners.getLast()[2] = u;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            throw new UnsupportedOperationException();
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            colors.getLast()[1] = v << 16 | u;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            throw new UnsupportedOperationException();
        }
    }
}
