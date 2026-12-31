package com.senne.betterui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.TimeSource;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldNameTest {
    private static final String PLAYER = "Alex";
    private static final String RANK = "&c[Owner] ";
    private static final int LIGHT = 0x00A00050;
    private static final int BEHIND_TEXT = 0x20FFFFFF;
    private static final int BEHIND_BACKGROUND = 0x3F000000;
    private static final Font FONT = font();
    private static Object originalConfig;
    private static Language originalLanguage;
    private static Language clientLanguage;
    private static TimeSource.NanoTimeSource originalTime;
    private static long millis;

    /** One name category each; the server leaves what is not worn out of the tab list line. */
    private enum Worn {
        MARK, RANK_LABEL, BADGE, TITLE, GRADIENT, PLATE
    }

    @BeforeAll
    static void prepareClient() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        originalConfig = config().get(null);
        originalLanguage = Language.getInstance();
        clientLanguage = ClientLanguage.loadFrom(ResourceManager.Empty.INSTANCE, List.of(), false);
        originalTime = Util.timeSource;
    }

    @BeforeEach
    void useDefaults() throws Exception {
        useConfig(true, true);
        Language.inject(clientLanguage);
        millis = 0;
        Util.timeSource = () -> millis * 1_000_000;
        BadgeRenderer.clock = () -> millis;
    }

    @AfterAll
    static void restoreClient() throws Exception {
        config().set(null, originalConfig);
        Language.inject(originalLanguage);
        Util.timeSource = originalTime;
        BadgeRenderer.clock = Util::getMillis;
    }

    @Test
    void everythingWornShowsInTheWorldAsOnHome() {
        assertLikeHome(listed(EnumSet.allOf(Worn.class)));
    }

    @ParameterizedTest
    @EnumSource(Worn.class)
    void oneCategoryAloneShowsInTheWorldAsOnHome(Worn category) {
        assertLikeHome(listed(EnumSet.of(category)));
    }

    @ParameterizedTest
    @EnumSource(Worn.class)
    void unequippingTakesOnlyThatCategoryOffTheName(Worn category) {
        NameBadges.NameTag tag = new NameBadges.NameTag();
        tag.follow(listed(EnumSet.allOf(Worn.class)));
        Component worn = show(tag);
        Set<Worn> left = EnumSet.complementOf(EnumSet.of(category));
        tag.follow(listed(left));
        Component shown = show(tag);

        assertSameLine(HomeView.tag(listed(left), RANK, PLAYER).name(), shown);
        if (category == Worn.PLATE) {
            assertEquals(NameBadges.worldWidth(FONT, shown) + NamePlates.EXTRA_WIDTH, NameBadges.worldWidth(FONT, worn));
        } else {
            assertNotEquals(cells(worn), cells(shown));
        }
    }

    @Test
    void unequippingEverythingLeavesTheVanillaName() {
        NameBadges.NameTag tag = new NameBadges.NameTag();
        tag.follow(listed(EnumSet.allOf(Worn.class)));
        show(tag);
        tag.follow(listed(EnumSet.noneOf(Worn.class)));
        Component shown = show(tag);

        assertEquals(cells(vanilla(PLAYER)), cells(shown));
        assertFalse(draw(shown, Font.DisplayMode.NORMAL, -1, 0).drawn);
    }

    @Test
    void thePlateWidensTheWorldNameAndIsDrawn() {
        Set<Worn> unplated = EnumSet.complementOf(EnumSet.of(Worn.PLATE));
        Component plain = shown(listed(unplated));
        Component plated = shown(listed(EnumSet.allOf(Worn.class)));

        assertEquals(NameBadges.worldWidth(FONT, plain) + NamePlates.EXTRA_WIDTH, NameBadges.worldWidth(FONT, plated));
        int without = draw(plain, Font.DisplayMode.NORMAL, -1, 0).vertices.size();
        assertTrue(draw(plated, Font.DisplayMode.NORMAL, -1, 0).vertices.size() > without);
    }

    @Test
    void aPlateShowsWithRankBadgesOff() throws Exception {
        useConfig(false, true);
        Component listed = listed(EnumSet.of(Worn.PLATE));
        Component shown = shown(listed);

        assertSameLine(HomeView.tag(listed, RANK, PLAYER).name(), shown);
        assertEquals(FONT.width(shown) + NamePlates.EXTRA_WIDTH, NameBadges.worldWidth(FONT, shown));
        assertTrue(draw(shown, Font.DisplayMode.NORMAL, -1, 0).drawn);
    }

    @Test
    void theLineIsBuiltAgainOnlyWhenItChanges() {
        NameBadges.NameTag tag = new NameBadges.NameTag();
        Component line = listed(EnumSet.allOf(Worn.class));
        tag.follow(line);
        Component first = show(tag);
        tag.follow(line);

        assertSame(first, show(tag));
        tag.follow(listed(EnumSet.of(Worn.TITLE)));
        Component changed = show(tag);
        assertNotEquals(cells(first), cells(changed));
        assertSame(changed, show(tag));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void plateAndNameColourOnlyMoveWithAnimationsOn(boolean animations) throws Exception {
        useConfig(true, animations);
        Component shown = shown(listed(EnumSet.of(Worn.GRADIENT, Worn.PLATE)));
        List<Vertex> first = draw(shown, Font.DisplayMode.NORMAL, -1, 0).vertices;

        boolean moved = false;
        for (millis = 100; millis <= 10_000; millis += 100) {
            moved |= !draw(shown, Font.DisplayMode.NORMAL, -1, 0).vertices.equals(first);
        }
        assertEquals(animations, moved);
    }

    // Behind blocks, and the only pass of a sneaking player: everything stays as faint as vanilla's own name.
    @ParameterizedTest
    @CsvSource({"SEE_THROUGH, true", "NORMAL, false"})
    void theFaintPassesStayDim(Font.DisplayMode mode, boolean seeThrough) {
        Component shown = shown(listed(EnumSet.allOf(Worn.class)));
        Drawing faint = draw(shown, mode, BEHIND_TEXT, BEHIND_BACKGROUND);

        assertTrue(faint.drawn);
        assertFalse(faint.vertices.isEmpty());
        for (Vertex vertex : faint.vertices) {
            assertTrue(vertex.color >>> 24 <= BEHIND_BACKGROUND >>> 24, vertex.toString());
            assertEquals(seeThrough, vertex.type.toString().contains("see_through"), vertex.toString());
            assertEquals(LIGHT, vertex.light, vertex.toString());
        }
    }

    @Test
    void aNicknameFromTheServerIsKept() {
        NameBadges.NameTag tag = new NameBadges.NameTag();
        tag.follow(listed(EnumSet.allOf(Worn.class)));
        Component shown = tag.show(FONT, vanilla("Boss"), PLAYER, null);

        assertTrue(shown.getString().contains("Boss"), shown.getString());
        assertFalse(shown.getString().contains(PLAYER), shown.getString());
    }

    private static void assertLikeHome(Component listed) {
        PlayerStage.Tag home = HomeView.tag(listed, RANK, PLAYER);
        Component shown = shown(listed);

        assertSameLine(home.name(), shown);
        if (home.plate() != null) {
            assertEquals(cells(home.name()).size(), cells(shown).size());
            assertTrue(draw(shown, Font.DisplayMode.NORMAL, -1, 0).drawn);
        }
    }

    // Letters and their colours; spacing and how the line is split into components do not matter.
    private static void assertSameLine(Component expected, Component actual) {
        assertEquals(cells(expected), cells(actual), actual.getString());
    }

    private static List<Map.Entry<String, Integer>> cells(Component line) {
        return TabPlaytime.cells(line).stream().filter(cell -> !Character.isWhitespace(cell.codePoint()))
                .map(cell -> Map.entry(Character.toString(cell.codePoint()),
                        cell.style().getColor() == null ? -1 : cell.style().getColor().getValue()))
                .toList();
    }

    private static Component shown(Component listed) {
        NameBadges.NameTag tag = new NameBadges.NameTag();
        tag.follow(listed);
        return show(tag);
    }

    private static Component show(NameBadges.NameTag tag) {
        return tag.show(FONT, vanilla(PLAYER), PLAYER, null);
    }

    /** The name as Player.getDisplayName makes it without a team. */
    private static Component vanilla(String name) {
        return Component.literal("").append(Component.literal(name)).withStyle(Style.EMPTY.withInsertion(name));
    }

    /** The row of Better-TabList for a player who wears {@code worn}. */
    private static Component listed(Set<Worn> worn) {
        MutableComponent line = Component.empty();
        if (worn.contains(Worn.MARK)) {
            line.append(Component.literal("\u260565 ").withColor(0xFFAA00));
        }
        if (worn.contains(Worn.RANK_LABEL)) {
            line.append(Component.literal("[Owner] ").withColor(0xFF5555));
        }
        if (worn.contains(Worn.BADGE)) {
            line.append(Component.literal("\u2726").withColor(0xFFFF55)).append(" ");
        }
        if (worn.contains(Worn.TITLE)) {
            line.append(Component.literal("Legend").withColor(0xFF55FF)).append(" ");
        }
        for (int index = 0; index < PLAYER.length(); index++) {
            Style style = Style.EMPTY;
            if (worn.contains(Worn.GRADIENT)) {
                style = style.withColor(0x2193B0 + index);
            }
            if (worn.contains(Worn.PLATE)) {
                style = style.withInsertion("betterleveling:plate:5a2fb0:b48cff:" + PLAYER);
            }
            line.append(Component.literal(PLAYER.substring(index, index + 1)).withStyle(style));
        }
        return line.append(Component.literal("  12h").withColor(0xAAAAAA));
    }

    private static Drawing draw(Component name, Font.DisplayMode mode, int color, int background) {
        Buffers buffers = new Buffers();
        boolean drawn = NameBadges.drawInWorld(FONT, name, -NameBadges.worldWidth(FONT, name) / 2F, 0, color, new Matrix4f(),
                buffers, mode, background, LIGHT);
        return new Drawing(drawn, buffers.vertices.stream().map(Recorded::vertex).toList());
    }

    private static Field config() throws NoSuchFieldException {
        Field field = ChatConfig.class.getDeclaredField("values");
        field.setAccessible(true);
        return field;
    }

    private static void useConfig(boolean rankBadges, boolean animations) throws Exception {
        config().set(null, new ChatConfig.Values(false, rankBadges, "", UiStyle.MINECRAFT_PLUS, true, true, animations, true));
    }

    private static Font font() {
        FontSet glyphs = new Glyphs();
        return new Font(location -> glyphs, false);
    }

    private record Drawing(boolean drawn, List<Vertex> vertices) {
    }

    private record Vertex(RenderType type, float x, float y, float z, int color, float u, int light) {
    }

    private record Glyph() implements GlyphInfo {
        @Override
        public float getAdvance() {
            return 6;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }

    /** Glyphs without textures, which can be told apart by their texture coordinate. */
    private static final class Glyphs extends FontSet {
        private static final ResourceLocation NAME = ResourceLocation.withDefaultNamespace("default");
        private final GlyphRenderTypes types = GlyphRenderTypes.createForColorTexture(NAME);

        private Glyphs() {
            super(null, NAME);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph();
        }

        @Override
        public BakedGlyph getGlyph(int character) {
            return new BakedGlyph(types, character, character, 0, 1, 0, 5, 0, 8);
        }

        @Override
        public BakedGlyph whiteGlyph() {
            return getGlyph(-1);
        }
    }

    private static final class Recorded {
        private final RenderType type;
        private final float x;
        private final float y;
        private final float z;
        private int color;
        private float u;
        private int light;

        private Recorded(RenderType type, float x, float y, float z) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        private Vertex vertex() {
            return new Vertex(type, x, y, z, color, u, light);
        }
    }

    private static final class Buffers extends MultiBufferSource.BufferSource {
        private final List<Recorded> vertices = new ArrayList<>();

        private Buffers() {
            super(null, null);
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return new Recorder(type, vertices);
        }
    }

    private record Recorder(RenderType type, List<Recorded> vertices) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertices.add(new Recorded(type, x, y, z));
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            vertices.getLast().color = alpha << 24 | red << 16 | green << 8 | blue;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            vertices.getLast().u = u;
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
