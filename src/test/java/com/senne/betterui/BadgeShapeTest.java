package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.BadgeRenderer.Look;
import com.senne.betterui.RankBadges.Badge;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BadgeShapeTest {
    private static final int LIGHT = 0x00A00050;
    private static final int ICON_SIZE = 8;
    private static final int HEIGHT = 9;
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

    // Each row is what a plate of that rank leaves out on the left and on the right, from the top down.
    @ParameterizedTest
    @CsvSource({"MODERN, [VIP], 100000001, 100000001", "MODERN, [Mod], 100000001, 100000001",
        "MODERN, [Supremium], 432101234, 432101234", "MODERN, [Imperium], 432101234, 432101234",
        "MODERN, [Insanium], 001122334, 443322110", "MODERN, [Owner], 001122334, 443322110",
        "MODERN, " + SERVER_OWNER + ", 001122334, 443322110", "MODERN, " + CHAMPION + ", 100000001, 100000001",
        "MINECRAFT_PLUS, [Owner], 001122334, 443322110", "MINECRAFT_PLUS, " + CHAMPION + ", 100000001, 100000001"})
    void everyTierHasItsOwnShapeAndNoPixelIsDrawnTwice(UiStyle style, String text, String left, String right) {
        use(style);
        Badge badge = badge(ColoredText.parse(text));
        int width = RankBadges.width(badge);
        List<Quad> plate = plate(draw(badge, Font.DisplayMode.NORMAL, -1));
        assertTrue(plate.stream().allMatch(quad -> quad.solid(Look.of(badge).opacity())));
        // A plate starts one pixel above its text line.
        for (int row = -1; row <= HEIGHT; row++) {
            for (int x = -1; x <= width; x++) {
                boolean inside = row >= 0 && row < HEIGHT && x >= left.charAt(row) - '0' && x < width - (right.charAt(row) - '0');
                // Off the middle, because two stops can meet there.
                float px = x + 0.37F;
                float py = row - 1 + 0.37F;
                assertEquals(inside ? 1 : 0, plate.stream().filter(quad -> quad.covers(px, py)).count(), x + ", " + row);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = UiStyle.class, names = "VANILLA", mode = EnumSource.Mode.EXCLUDE)
    void everyStopOfTheGradientIsAtItsPlaceInItsOwnColor(UiStyle style) {
        use(style);
        Badge badge = new Badge("SUPREMIUM", 0, 11, new int[] {0x800000, 0x008000, 0x000080, 0x606000, 0x006060}, Style.EMPTY, null, false,
                RankBadges.Shape.BOX);
        int width = RankBadges.width(badge);
        // The rows between the lit top and the shaded bottom show the stops as they are.
        List<Quad> flat = plate(draw(badge, Font.DisplayMode.NORMAL, -1)).stream()
                .filter(quad -> quad.corners.stream().anyMatch(corner -> corner.y == 3)).toList();
        for (Quad quad : flat) {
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
            assertTrue(flat.stream().flatMap(quad -> quad.corners.stream())
                    .anyMatch(corner -> Math.abs(corner.x - at) < 0.001F), "stop " + stop);
        }
    }

    @Test
    void aTitleSeenThroughAWallIsNotDroppedByTheTextShader() {
        List<Quad> plate = plate(draw(badge(ColoredText.parse(CHAMPION)), Font.DisplayMode.SEE_THROUGH, 0x20FFFFFF));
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

    private static List<Quad> plate(List<Quad> quads) {
        return quads.stream().filter(quad -> quad.type == quads.getFirst().type).toList();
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
