package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.serialization.JsonOps;
import com.senne.betterui.RankBadges.Badge;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.providers.GlyphProviderDefinition;
import net.minecraft.client.gui.font.providers.TrueTypeGlyphProviderDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiRenderingTest {
    private static final ResourceLocation DEFAULT = Style.DEFAULT_FONT;
    private static final ResourceLocation MODERN = ResourceLocation.parse("betterui:modern");
    private static final ResourceLocation UNIFORM = ResourceLocation.withDefaultNamespace("uniform");
    private static final int DEFAULT_ADVANCE = 6;
    private static final int MODERN_ADVANCE = 5;
    private static final int OTHER_ADVANCE = 9;
    private static final int LIGHT = 0x00F000F0;

    @TempDir
    Path directory;

    private ChatConfig.Values original;
    private Fonts fonts;

    @BeforeAll
    static void prepareClient() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void prepareFonts() {
        original = ChatConfig.current();
        fonts = new Fonts();
    }

    @AfterEach
    void restoreConfig() {
        ChatConfig.set(directory.resolve("restore.json"), original);
    }

    @ParameterizedTest
    @CsvSource({
        "MODERN, betterui:modern",
        "MINECRAFT_PLUS, minecraft:default",
        "VANILLA, minecraft:default"
    })
    void onlyModernReroutesTheDefaultFont(UiStyle style, String expected) {
        use(style);
        assertEquals(expected, UiFonts.route(DEFAULT).toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"minecraft:uniform", "minecraft:alt", "minecraft:illageralt", "betterui:modern", "othermod:default"})
    void otherFontsKeepTheirIdInEveryStyle(String name) {
        ResourceLocation id = ResourceLocation.parse(name);
        for (UiStyle style : UiStyle.values()) {
            use(style);
            assertEquals(id, UiFonts.route(id), style.id());
        }
    }

    @Test
    void modernSelectsOneCachedFontAndLeavesItsOwnResultAlone() {
        use(UiStyle.MODERN);
        Font font = fonts.font(false);
        Font selected = UiFonts.select(font);

        assertNotSame(font, selected);
        assertSame(selected, UiFonts.select(font));
        assertSame(selected, UiFonts.select(selected));
    }

    @ParameterizedTest
    @EnumSource(value = UiStyle.class, names = "MODERN", mode = EnumSource.Mode.EXCLUDE)
    void otherStylesReturnTheOriginalFontEvenAfterModern(UiStyle style) {
        Font font = fonts.font(false);
        use(UiStyle.MODERN);
        UiFonts.select(font);
        use(style);

        assertSame(font, UiFonts.select(font));
        assertEquals(DEFAULT_ADVANCE * 3, UiFonts.select(font).width("abc"));
    }

    @Test
    void theSelectedFontMeasuresAndDrawsWithTheSameGlyphs() {
        use(UiStyle.MODERN);
        Font selected = UiFonts.select(fonts.font(false));
        Component text = Component.literal("abc");

        assertEquals(MODERN_ADVANCE * 3, selected.width(text));
        assertEquals(MODERN_ADVANCE * 3, selected.getSplitter().stringWidth(text), 0.001F);
        assertEquals(Set.of(MODERN), fonts.takeUsed());
        assertEquals(MODERN_ADVANCE * 3, draw(selected, text));
        assertEquals(Set.of(MODERN), fonts.takeUsed());
    }

    @Test
    void textWithItsOwnFontKeepsItNextToModernText() {
        use(UiStyle.MODERN);
        Font selected = UiFonts.select(fonts.font(false));
        Component text = Component.literal("ab").append(Component.literal("c").withStyle(style -> style.withFont(UNIFORM)));

        assertEquals(MODERN_ADVANCE * 2 + OTHER_ADVANCE, selected.width(text));
        assertEquals(MODERN_ADVANCE * 2 + OTHER_ADVANCE, draw(selected, text));
        assertEquals(Set.of(MODERN, UNIFORM), fonts.takeUsed());
    }

    @Test
    void selectingDoesNotChangeTheOriginalFont() {
        use(UiStyle.MODERN);
        Font font = fonts.font(false);
        UiFonts.select(font).width("abc");
        fonts.takeUsed();

        assertEquals(DEFAULT_ADVANCE * 3, font.width("abc"));
        assertEquals(DEFAULT_ADVANCE * 3, draw(font, Component.literal("abc")));
        assertEquals(Set.of(DEFAULT), fonts.takeUsed());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theSelectedFontKeepsTheGlyphFilter(boolean filterFishyGlyphs) {
        use(UiStyle.MODERN);
        UiFonts.select(fonts.font(filterFishyGlyphs)).width("a");

        assertEquals(Set.of(filterFishyGlyphs), fonts.filters);
    }

    @Test
    void differentOriginalsDoNotShareASelectedFont() {
        use(UiStyle.MODERN);
        Fonts others = new Fonts();
        Font first = UiFonts.select(fonts.font(false));
        Font second = UiFonts.select(others.font(false));

        assertNotSame(first, second);
        second.width("a");
        assertEquals(Set.of(), fonts.takeUsed());
        assertEquals(Set.of(MODERN), others.takeUsed());
    }

    @ParameterizedTest
    @CsvSource({"MODERN, true, true", "MINECRAFT_PLUS, false, true", "VANILLA, false, false"})
    void badgesFollowTheStyle(UiStyle style, boolean modern, boolean shown) {
        use(style);

        assertEquals(modern, RankBadges.modern());
        assertEquals(shown, ChatConfig.rankBadges());
    }

    @ParameterizedTest
    @CsvSource({"MODERN, betterui:modern", "MINECRAFT_PLUS,"})
    void badgeLabelsUseTheFontOfTheStyle(UiStyle style, String expected) {
        use(style);
        Badge badge = RankBadges.find(Component.literal("[Owner]"), 0, 7).getFirst();
        Font selected = UiFonts.select(fonts.font(false));
        BadgeRenderer.drawInWorld(selected, badge, 0, 0, -1, new Matrix4f(), type -> new Sink(), Font.DisplayMode.NORMAL, LIGHT);

        assertEquals(expected == null ? Set.of() : Set.of(ResourceLocation.parse(expected)), fonts.takeUsed());
    }

    @Test
    void theModernFontFallsBackToTheVanillaFont() throws Exception {
        List<GlyphProviderDefinition> providers = modernProviders();
        assertEquals(2, providers.size());

        TrueTypeGlyphProviderDefinition trueType = assertInstanceOf(TrueTypeGlyphProviderDefinition.class, providers.getFirst());
        assertTrue(Files.isRegularFile(resources().resolve("assets").resolve(trueType.location().getNamespace())
                .resolve("font").resolve(trueType.location().getPath())), trueType.location().toString());
        assertEquals(DEFAULT, providers.getLast().unpack().right().orElseThrow().id());
    }

    @Test
    void theGameLoadsTheBundledFontWithProportionalLetters() throws Exception {
        PackLocationInfo info = new PackLocationInfo("betterui", Component.literal("Better-UI"), PackSource.DEFAULT, Optional.empty());
        try (MultiPackResourceManager manager = new MultiPackResourceManager(PackType.CLIENT_RESOURCES,
                List.of(new PathPackResources(info, resources())));
                GlyphProvider provider = modernProviders().getFirst().unpack().left().orElseThrow().load(manager)) {
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789[]()<>:/.,!?éëïöüçñß€".codePoints().forEach(codePoint -> {
                GlyphInfo glyph = provider.getGlyph(codePoint);
                assertNotNull(glyph, Character.toString(codePoint));
                assertTrue(glyph.getAdvance() > 0 && glyph.getAdvance() <= 12, Character.toString(codePoint));
            });
            assertTrue(provider.getGlyph('i').getAdvance() < provider.getGlyph('W').getAdvance());
            assertNull(provider.getGlyph('中'));
        }
    }

    private void use(UiStyle style) {
        ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.DEFAULTS.withStyle(style));
    }

    private static int draw(Font font, Component text) {
        return font.drawInBatch(text, 0, 0, -1, false, new Matrix4f(), type -> new Sink(), Font.DisplayMode.NORMAL, 0, LIGHT);
    }

    private static List<GlyphProviderDefinition> modernProviders() throws IOException, URISyntaxException {
        JsonElement json = JsonParser.parseString(Files.readString(resources().resolve("assets/betterui/font/modern.json")));
        return GlyphProviderDefinition.Conditional.CODEC.listOf().fieldOf("providers").codec()
                .parse(JsonOps.INSTANCE, json).getOrThrow().stream().map(GlyphProviderDefinition.Conditional::definition).toList();
    }

    private static Path resources() throws URISyntaxException {
        Path json = Path.of(UiRenderingTest.class.getResource("/assets/betterui/font/modern.json").toURI());
        return json.getParent().getParent().getParent().getParent();
    }

    /** Font sets with their own advance that remember which of them were used. */
    private static final class Fonts {
        private final Map<ResourceLocation, FontSet> sets = new HashMap<>();
        private final Set<ResourceLocation> used = new HashSet<>();
        private final Set<Boolean> filters = new HashSet<>();

        Font font(boolean filterFishyGlyphs) {
            return new Font(id -> sets.computeIfAbsent(id, name -> new Glyphs(name, this)), filterFishyGlyphs);
        }

        Set<ResourceLocation> takeUsed() {
            Set<ResourceLocation> taken = Set.copyOf(used);
            used.clear();
            return taken;
        }
    }

    private static final class Glyphs extends FontSet {
        private final ResourceLocation id;
        private final Fonts fonts;
        private final int advance;

        private Glyphs(ResourceLocation id, Fonts fonts) {
            super(null, id);
            this.id = id;
            this.fonts = fonts;
            this.advance = id.equals(DEFAULT) ? DEFAULT_ADVANCE : id.equals(MODERN) ? MODERN_ADVANCE : OTHER_ADVANCE;
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            fonts.used.add(id);
            fonts.filters.add(filterFishyGlyphs);
            return new Glyph(advance);
        }

        @Override
        public BakedGlyph getGlyph(int character) {
            fonts.used.add(id);
            return new BakedGlyph(GlyphRenderTypes.createForColorTexture(id), 0, 1, 0, 1, 0, advance - 1, 0, 8);
        }

        @Override
        public BakedGlyph whiteGlyph() {
            return getGlyph(-1);
        }
    }

    private record Glyph(float advance) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return advance;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Sink implements VertexConsumer {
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
