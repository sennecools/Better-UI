package com.senne.betterui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.BadgeRenderer.Look;
import com.senne.betterui.RankBadges.Badge;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FastColor;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModernBadgeTest {
    private static final int LIGHT = 0x00A00050;
    private static final int ADVANCE = 5;
    private static final int GLYPH_WIDTH = 4;
    private static final int HEIGHT = 8;
    private static final ResourceLocation MODERN = ResourceLocation.parse("betterui:modern");
    private static final GlyphRenderTypes GLYPHS = GlyphRenderTypes.createForIntensityTexture(MODERN);
    private static final String SERVER_OWNER = "<gradient:#F6A6D8:#8F7CFF>[Owner]</gradient> Ally";
    private static final String CHAMPION = "<gradient:#FFAA00:#FFFF55>Champion</gradient> Ally";

    @TempDir
    Path directory;

    private ChatConfig.Values original;

    @BeforeAll
    static void prepareClient() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void useModern() {
        original = ChatConfig.current();
        use(UiStyle.MODERN);
    }

    @AfterEach
    void restoreConfig() {
        ChatConfig.set(directory.resolve("restore.json"), original);
    }

    @ParameterizedTest
    @CsvSource({"[VIP], 16", "[Owner], 23", "[Prudentium], 42"})
    void aLabelIsMeasuredWithTheFontThatDrawsIt(String text, int width) {
        assertEquals(width, RankBadges.width(font().getSplitter(), badge(Component.literal(text))));
    }

    @ParameterizedTest
    @EnumSource(UiStyle.class)
    void iconsKeepTheirSizeInEveryStyle(UiStyle style) {
        use(style);
        Badge badge = badge(Component.literal("[Discord]"));
        assertEquals(HEIGHT, RankBadges.width(font().getSplitter(), badge));
        List<Quad> quads = draw(badge, Font.DisplayMode.NORMAL, -1);
        assertEquals(1, quads.size());
        assertEquals(RenderType.text(ResourceLocation.parse("betterui:textures/icons/discord.png")), quads.getFirst().type);
        assertTrue(quads.getFirst().covers(0.01F, 0.01F) && quads.getFirst().covers(7.99F, 7.99F));
    }

    @ParameterizedTest
    @CsvSource({"MODERN, [VIP]", "MODERN, [Owner]", "MODERN, " + SERVER_OWNER, "MODERN, " + CHAMPION,
        "MINECRAFT_PLUS, [VIP]", "MINECRAFT_PLUS, [Owner]", "MINECRAFT_PLUS, " + SERVER_OWNER, "MINECRAFT_PLUS, " + CHAMPION})
    void theBoxOnlyMissesThePixelInEveryCorner(UiStyle style, String text) {
        use(style);
        Badge badge = badge(ColoredText.parse(text));
        int width = RankBadges.width(font().getSplitter(), badge);
        List<Quad> box = box(draw(badge, Font.DisplayMode.NORMAL, -1));
        assertTrue(box.stream().allMatch(quad -> quad.solid(Look.of(badge).opacity())));
        for (int x = -1; x <= width; x++) {
            for (int y = -1; y <= HEIGHT; y++) {
                boolean inside = x >= 0 && x < width && y >= 0 && y < HEIGHT;
                boolean corner = (x == 0 || x == width - 1) && (y == 0 || y == HEIGHT - 1);
                // Off the middle, because two stops can meet there.
                float px = x + 0.37F;
                float py = y + 0.37F;
                assertEquals(inside && !corner ? 1 : 0, box.stream().filter(quad -> quad.covers(px, py)).count(), x + ", " + y);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = UiStyle.class, names = "VANILLA", mode = EnumSource.Mode.EXCLUDE)
    void everyStopOfTheGradientIsAtItsPlaceInItsOwnColor(UiStyle style) {
        use(style);
        Badge badge = new Badge("SUPREMIUM", 0, 11, new int[] {0x800000, 0x008000, 0x000080, 0x606000, 0x006060}, Style.EMPTY, null, false);
        int width = RankBadges.width(font().getSplitter(), badge);
        for (Quad quad : box(draw(badge, Font.DisplayMode.NORMAL, -1))) {
            for (Vertex corner : quad.corners) {
                float place = corner.x / width * 4;
                int stop = Math.min((int) place, 3);
                int expected = FastColor.ARGB32.lerp(place - stop, badge.stops()[stop], badge.stops()[stop + 1]);
                for (int shift = 0; shift < 24; shift += 8) {
                    assertEquals(expected >> shift & 255, corner.color >> shift & 255, 2, "at " + corner.x);
                }
            }
        }
        for (int stop = 0; stop <= 4; stop++) {
            float at = width * stop / 4F;
            assertTrue(box(draw(badge, Font.DisplayMode.NORMAL, -1)).stream().flatMap(quad -> quad.corners.stream())
                    .anyMatch(corner -> Math.abs(corner.x - at) < 0.001F), "stop " + stop);
        }
    }

    @ParameterizedTest
    @CsvSource({"NORMAL, 128", "NORMAL, 255", "SEE_THROUGH, 32"})
    void theLabelIsCenteredNativeTextWithTheAlphaOfTheName(Font.DisplayMode mode, int alpha) {
        Badge badge = badge(Component.literal("[Owner]"));
        List<Quad> quads = draw(badge, mode, alpha << 24 | 0xFFFFFF);
        List<Quad> letters = quads.stream().filter(quad -> quad.type != quads.getFirst().type).toList();
        List<Quad> shadow = letters.subList(0, 5);
        List<Quad> label = letters.subList(5, letters.size());
        boolean seeThrough = mode == Font.DisplayMode.SEE_THROUGH;
        assertEquals(seeThrough ? RenderType.textBackgroundSeeThrough() : RenderType.textBackground(), quads.getFirst().type);
        assertEquals(5, label.size());
        assertTrue(letters.stream().allMatch(quad -> quad.type == GLYPHS.select(seeThrough ? mode : Font.DisplayMode.POLYGON_OFFSET)));
        assertTrue(quads.stream().flatMap(quad -> quad.corners.stream()).allMatch(corner -> corner.light == LIGHT));
        assertTrue(label.stream().flatMap(quad -> quad.corners.stream()).allMatch(corner -> corner.color == (alpha << 24 | 0xFFFFFF)));
        assertTrue(shadow.stream().flatMap(quad -> quad.corners.stream()).allMatch(corner -> corner.color == (alpha << 24 | 0x3F3F3F)));
        assertEquals(alpha, box(quads).stream().flatMap(quad -> quad.corners.stream()).mapToInt(corner -> corner.color >>> 24).max().orElseThrow());
        double scale = 0.75;
        double left = (23 - 5 * ADVANCE * scale) / 2;
        for (int letter = 0; letter < label.size(); letter++) {
            Quad quad = label.get(letter);
            assertEquals(left + letter * ADVANCE * scale, quad.left(), 0.001);
            assertEquals(GLYPH_WIDTH * scale, quad.right() - quad.left(), 0.001);
            assertEquals(4, (quad.top() + quad.bottom()) / 2, 0.001);
        }
    }

    @Test
    void aLabelOnALightGradientIsWhiteWithAShadowToo() {
        List<Quad> quads = draw(badge(ColoredText.parse(SERVER_OWNER)), Font.DisplayMode.NORMAL, -1);
        List<Integer> letters = quads.stream().filter(quad -> quad.type != quads.getFirst().type).map(quad -> quad.corners.getFirst().color).toList();
        assertEquals(Collections.nCopies(5, 0xFF3F3F3F), letters.subList(0, 5));
        assertEquals(Collections.nCopies(5, 0xFFFFFFFF), letters.subList(5, letters.size()));
    }

    @Test
    void aTitleSeenThroughAWallIsNotDroppedByTheTextShader() {
        List<Quad> box = box(draw(badge(ColoredText.parse(CHAMPION)), Font.DisplayMode.SEE_THROUGH, 0x20FFFFFF));
        assertTrue(box.stream().anyMatch(quad -> quad.corners.stream().allMatch(corner -> (corner.color >>> 24) / 255F >= 0.1F)));
    }

    private void use(UiStyle style) {
        ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.DEFAULTS.withStyle(style));
    }

    private static Badge badge(Component text) {
        return RankBadges.find(text, 0, text.getString().length()).getFirst();
    }

    private static Font font() {
        Glyphs glyphs = new Glyphs();
        return new Font(id -> glyphs, false);
    }

    private static List<Quad> draw(Badge badge, Font.DisplayMode mode, int color) {
        Recorder recorder = new Recorder();
        BadgeRenderer.drawInWorld(font(), badge, 0, 0, color, new Matrix4f(), recorder, mode, LIGHT);
        return recorder.quads();
    }

    private static List<Quad> box(List<Quad> quads) {
        return quads.stream().filter(quad -> quad.type == quads.getFirst().type).toList();
    }

    /** Letters that are as high as the capitals of the modern font. */
    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, MODERN);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new GlyphInfo() {
                @Override
                public float getAdvance() {
                    return ADVANCE;
                }

                @Override
                public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        @Override
        public BakedGlyph getGlyph(int character) {
            return new BakedGlyph(GLYPHS, 0, 1, 0, 1, 0, GLYPH_WIDTH, 0.25F, 6.75F);
        }
    }

    private static final class Vertex {
        private final float x;
        private final float y;
        private int color;
        private int light;

        private Vertex(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    private record Quad(RenderType type, List<Vertex> corners) {
        /** The game does not draw a quad whose corners run clockwise on the screen. */
        boolean covers(float x, float y) {
            for (int index = 0; index < 4; index++) {
                Vertex from = corners.get(index);
                Vertex to = corners.get((index + 1) % 4);
                if ((to.x - from.x) * (y - from.y) - (to.y - from.y) * (x - from.x) > 0) {
                    return false;
                }
            }
            return true;
        }

        boolean solid(int alpha) {
            return corners.stream().allMatch(corner -> corner.color >>> 24 == alpha);
        }

        double left() {
            return corners.stream().mapToDouble(corner -> corner.x).min().orElseThrow();
        }

        double right() {
            return corners.stream().mapToDouble(corner -> corner.x).max().orElseThrow();
        }

        double top() {
            return corners.stream().mapToDouble(corner -> corner.y).min().orElseThrow();
        }

        double bottom() {
            return corners.stream().mapToDouble(corner -> corner.y).max().orElseThrow();
        }
    }

    private static final class Recorder implements MultiBufferSource, VertexConsumer {
        private final List<Vertex> vertices = new ArrayList<>();
        private final List<RenderType> types = new ArrayList<>();
        private RenderType type;

        List<Quad> quads() {
            List<Quad> quads = new ArrayList<>();
            for (int index = 0; index < vertices.size(); index += 4) {
                quads.add(new Quad(types.get(index), List.copyOf(vertices.subList(index, index + 4))));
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
            vertices.add(new Vertex(x, y));
            types.add(type);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            vertices.getLast().color = FastColor.ARGB32.color(alpha, red, green, blue);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            throw new UnsupportedOperationException();
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            vertices.getLast().light = v << 16 | u;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            throw new UnsupportedOperationException();
        }
    }
}
