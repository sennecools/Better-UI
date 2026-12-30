package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.RankBadges.Badge;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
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
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BadgeShapeTest {
    private static final int LIGHT = 0x00A00050;
    private static final int ICON_SIZE = 8;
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
        BadgeRenderer.clock = () -> 0;
        original = ChatConfig.current();
        use(UiStyle.MODERN);
    }

    @AfterEach
    void restoreConfig() {
        BadgeRenderer.clock = Util::getMillis;
        ChatConfig.set(directory.resolve("restore.json"), original);
    }

    @ParameterizedTest
    @EnumSource(UiStyle.class)
    void iconsKeepTheirSizeInEveryStyle(UiStyle style) {
        use(style);
        Badge badge = badge(Component.literal("[Discord]"));
        assertEquals(ICON_SIZE, RankBadges.width(badge));
        List<Quad> quads = draw(badge, Font.DisplayMode.NORMAL, -1);
        assertEquals(1, quads.size());
        assertEquals(RenderType.text(ResourceLocation.parse("betterui:textures/icons/discord.png")), quads.getFirst().type);
        assertTrue(quads.getFirst().covers(0.01F, 0.01F) && quads.getFirst().covers(7.99F, 7.99F));
    }

    // Rows of the pictures of bdg.py, each pixel 3 wide there: the left end of the plate and its shadow.
    @ParameterizedTest
    @CsvSource({"[Admin], 100000101, 100000101", "[Mod], 100000101, 100000101", "[VIP], 100000101, 100000101",
        "[Imperium], 321012341, 321012341", "[Supremium], 001223451, 001223451"})
    void everyTierHasItsOwnShape(String text, String left, String right) {
        Badge badge = badge(Component.literal(text));
        int width = RankBadges.width(badge);
        int tile = RankBadges.art(badge) == null ? 0 : RankBadges.TILE_ADVANCE;
        List<Quad> quads = draw(badge, Font.DisplayMode.NORMAL, -1);
        for (int row = 0; row < 7; row++) {
            assertEquals(tile + left.charAt(row) - '0', first(quads, row, tile, width), "left " + row);
            assertEquals(width - 1 - (right.charAt(row) - '0'), last(quads, row, width), "right " + row);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"[Owner]", "[Admin]", "[Mod]", "[Inferium]", "[Prudentium]", "[Tertium]", "[Imperium]", "[Supremium]",
        "[Insanium]", "[VIP]", "Champion Ally"})
    void noPixelIsDrawnTwice(String text) {
        Badge badge = badge(ColoredText.parse(text.startsWith("[") ? text : CHAMPION));
        List<Quad> quads = draw(badge, Font.DisplayMode.NORMAL, -1);
        for (int row = -1; row <= 9; row++) {
            for (int x = -1; x <= RankBadges.width(badge) + 1; x++) {
                float px = x + 0.5F;
                float py = row + 0.5F;
                assertTrue(quads.stream().filter(quad -> quad.covers(px, py)).count() <= 1, x + ", " + row);
            }
        }
    }

    // Colors as they stand in v3-badges-groot.png.
    @ParameterizedTest
    @CsvSource({
        "[Admin], 3, 4, FFFFFFFF", "[Admin], 9, 1, FFFF6F61", "[Admin], 9, 5, FFEC2F42", "[Admin], 3, 3, FFFFFFFF",
        "[Admin], 0, 6, 00000000", "[Admin], 8, 0, 00000000", "[Tertium], 10, 0, FFFFF3A8", "[Owner], 1, 2, FFFFFFFF",
        "[Owner], 14, 0, FFFFF7C4", "[Owner], 9, 2, FFFFF08A", "[Owner], 9, 4, 00000000", "[Owner], 10, 7, FFBF194F",
        "[Owner], 10, 8, 96000000", "[Imperium], 9, 3, FFD8F3FF"
    })
    void aRankLooksLikeTheMockUp(String text, int x, int y, String color) {
        List<Quad> quads = draw(badge(Component.literal(text)), Font.DisplayMode.NORMAL, -1);
        int drawn = quads.stream().filter(quad -> quad.covers(x + 0.5F, y + 0.5F)).mapToInt(quad -> quad.corners.getFirst().color)
                .findFirst().orElse(0);
        assertEquals(color, String.format("%08X", drawn));
    }

    @Test
    void aGlintRunsNowAndThenOverTheRibbonsOnly() {
        for (String rank : List.of("[Owner]", "[Insanium]", "[Admin]", "[Supremium]")) {
            Badge badge = badge(Component.literal(rank));
            BadgeRenderer.clock = () -> 0;
            List<Quad> still = draw(badge, Font.DisplayMode.NORMAL, -1);
            BadgeRenderer.clock = () -> 1450;
            List<Quad> lit = draw(badge, Font.DisplayMode.NORMAL, -1);
            boolean ribbon = badge.shape() == RankBadges.Shape.RIBBON;
            assertEquals(ribbon, !colors(still, badge).equals(colors(lit, badge)), rank);
        }
    }

    private static List<Integer> colors(List<Quad> quads, Badge badge) {
        List<Integer> colors = new ArrayList<>();
        for (int y = 0; y < 9; y++) {
            for (int x = 0; x <= RankBadges.width(badge); x++) {
                float px = x + 0.5F;
                float py = y + 0.5F;
                colors.add(quads.stream().filter(quad -> quad.covers(px, py)).mapToInt(quad -> quad.corners.getFirst().color)
                        .findFirst().orElse(0));
            }
        }
        return colors;
    }

    @Test
    void anUnknownRankIsAPlainReadablePill() {
        Badge badge = new Badge("HELPER", 0, 8, new int[] {0x800000, 0x000080}, Style.EMPTY, null, false, RankBadges.Shape.BOX);
        int width = RankBadges.width(badge);
        assertEquals(BadgeFont.width("HELPER") + 4, width);
        List<Quad> quads = draw(badge, Font.DisplayMode.NORMAL, -1);
        assertEquals(0, first(quads, 1, 0, width));
        assertEquals(0xFF800000, quads.stream().filter(quad -> quad.covers(0.5F, 1.5F)).findFirst().orElseThrow()
                .corners.getFirst().color);
        assertTrue(quads.stream().anyMatch(quad -> quad.corners.getFirst().color == -1));
    }

    // The shadow reaches one column further than the plate, so it is left out here.
    private static int first(List<Quad> quads, int row, int from, int width) {
        for (int x = from; x < width; x++) {
            if (plate(quads, x, row)) {
                return x;
            }
        }
        return -1;
    }

    private static int last(List<Quad> quads, int row, int width) {
        for (int x = width - 1; x >= 0; x--) {
            if (plate(quads, x, row)) {
                return x;
            }
        }
        return -1;
    }

    private static boolean plate(List<Quad> quads, int x, int row) {
        return quads.stream().anyMatch(quad -> quad.covers(x + 0.5F, row + 0.5F) && quad.corners.getFirst().color >>> 24 == 255);
    }

    @Test
    void aTitleSeenThroughAWallIsNotDroppedByTheTextShader() {
        List<Quad> plate = draw(badge(ColoredText.parse(CHAMPION)), Font.DisplayMode.SEE_THROUGH, 0x20FFFFFF);
        assertTrue(plate.stream().anyMatch(quad -> quad.corners.stream().allMatch(corner -> (corner.color >>> 24) / 255F >= 0.1F)));
    }

    private void use(UiStyle style) {
        ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.DEFAULTS.withStyle(style));
    }

    private static Badge badge(Component text) {
        return RankBadges.find(text, 0, text.getString().length()).getFirst();
    }

    private static List<Quad> draw(Badge badge, Font.DisplayMode mode, int color) {
        Recorder recorder = new Recorder();
        BadgeRenderer.drawInWorld(badge, 0, 0, color, new Matrix4f(), recorder, mode, LIGHT);
        return recorder.quads();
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
