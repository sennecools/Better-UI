package com.senne.betterui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.Util;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NameBadgesTest {
    private static final int CHAR = 6;
    private static final float UNEVEN = 4.5F;
    private static final int GAP = 3;
    private static final int LIGHT = 0x00A00050;
    private static final ChatConfig.Values BADGES = legacy(true);
    private static final ChatConfig.Values NO_BADGES = legacy(false);
    private static final Style PLAYER = Style.EMPTY.withColor(ChatFormatting.AQUA)
            .withInsertion("Ally")
            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tell Ally "))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Ally")));
    private static final Style PLAYTIME = Style.EMPTY.withColor(0x123456).withItalic(true);
    private static final Style EVENTS = PLAYER.withColor((TextColor) null);
    private static Font font;
    private static Unsafe allocator;
    private static Object originalConfig;
    private static Language originalLanguage;
    private static Language clientLanguage;

    @BeforeAll
    static void prepareClient() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        originalConfig = field(ChatConfig.class, "values").get(null);
        originalLanguage = Language.getInstance();
        clientLanguage = ClientLanguage.loadFrom(ResourceManager.Empty.INSTANCE, List.of(), false);
        allocator = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        font = font(CHAR);
    }

    @BeforeEach
    void enableBadges() throws Exception {
        useConfig(BADGES);
        Language.inject(clientLanguage);
        BadgeRenderer.clock = () -> 0;
    }

    @AfterAll
    static void restoreClient() throws Exception {
        field(ChatConfig.class, "values").set(null, originalConfig);
        Language.inject(originalLanguage);
        BadgeRenderer.clock = Util::getMillis;
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Ally","Owner Ally", "Ally [", "[Owner Ally", "Owner] Ally", "[] Ally", "[12h] Ally", "[random] Ally",
            "Champion Ally", "Ally  240h"})
    void nameWithoutRankIsLeftToVanilla(String name) throws Exception {
        assertVanilla(Component.literal(name));
        assertVanilla(Component.literal(name).withStyle(ChatFormatting.BOLD));
    }

    @Test
    void disabledBadgesAreLeftToVanilla() throws Exception {
        Component name = Component.literal("[Owner] Ally");
        int width = badgeWidth(name) + GAP + 4 * CHAR;
        assertEquals(width, NameBadges.width(font, name));
        useConfig(NO_BADGES);
        assertVanilla(name);
        useConfig(BADGES);
        assertEquals(width, NameBadges.width(font, name));
    }

    @Test
    void badgesTakeThePlaceOfTheirLabels() throws Exception {
        assertLayout("[Owner]", "<OWNER>");
        assertLayout("[Owner] Ally 12h", "<OWNER>", "+3", "Ally 12h");
        assertLayout("Ally [Owner] 12h", "Ally ", "<OWNER>", "+3", "12h");
        assertLayout("Ally [Owner]", "Ally ", "<OWNER>");
        assertLayout("[x] [VIP] Ally", "[x] ", "<VIP>", "+3", "Ally");
        assertLayout("[All The Mods 10] Ally", "<ATM10>", "+3", "Ally");
        assertLayout("\uD83D\uDE00[VIP]\uD83D\uDE00", "\uD83D\uDE00", "<VIP>", "+3", "\uD83D\uDE00");
    }

    @Test
    void everyBadgeHasThreePixelsBehindIt() throws Exception {
        assertLayout("[VIP] [Mod] Ally", "<VIP>", "+3", "<MOD>", "+3", "Ally");
        assertLayout("[VIP]   [Mod]  Ally Cat", "<VIP>", "+3", "<MOD>", "+3", "Ally Cat");
        assertLayout("[ATM10] [Discord] [Mons] Ally", "<ATM10>", "+3", "<DISCORD>", "+3", "<MONS>", "+3", "Ally");
        assertLayout("\u00A7c[VIP]\u00A7r \u00A77 [Mod] \u00A7fAlly", "<VIP>", "+3", "<MOD>", "+3", "Ally");
        assertLayout("[VIP][Mod] Ally", "<VIP>", "+3", "<MOD>", "+3", "Ally");
        assertLayout("[VIP]Ally", "<VIP>", "+3", "Ally");
        assertLayout("[VIP][Mod]Ally", "<VIP>", "+3", "<MOD>", "+3", "Ally");
        assertLayout("\u00A7c[VIP]\u00A79[Mod]\u00A7f Ally", "<VIP>", "+3", "<MOD>", "+3", "Ally");
        assertLayout("Ally[VIP]", "Ally", "<VIP>");
        assertLayout("[VIP]  ", "<VIP>");
    }

    @Test
    void titleIsABadgeInANameWithoutBrackets() throws Exception {
        assertLayout(title("").append("Ally"), "<CHAMPION>", "+3", "Ally");
        assertLayout(title("\u265B ").append("Ally"), "*\u265B", "+3", "<CHAMPION>", "+3", "Ally");
        assertLayout(title("").append("[Insanium] Ally"), "<CHAMPION>", "+3", "<INSANIUM>", "+3", "Ally");
    }

    private static MutableComponent title(String crown) {
        return Component.empty()
                .append(Component.literal(crown + "Cham").withColor(0xFFAA00))
                .append(Component.literal("pion").withColor(0xFFFF55))
                .append(" ");
    }

    @Test
    void equippedCosmeticBecomesAnIconBetweenRankAndName() throws Exception {
        Component name = wardrobeLine("\u265B", "", Component.literal("Ally"));
        assertLayout(name, "<ATM10>", "+3", "<OWNER>", "+3", "*\u265B", "+3", "Ally  12h");
        assertLayout(Component.empty().append(Component.literal("\u2726").withColor(0xFFFF55)).append(" Ally"),
                "*\u2726", "+3", "Ally");
    }

    @Test
    void crownWithAColoredSpaceInFrontOfTheLabelsStandsBehindTheRank() throws Exception {
        Component crown = Component.literal("\u265B ").withColor(0xFFD700);
        Component name = Component.empty().append("[ATM10] ").append(crown).append(title("")).append("[Insanium] Ally");
        assertLayout(name, "<ATM10>", "+3", "<INSANIUM>", "+3", "*\u265B", "+3", "<CHAMPION>", "+3", "Ally");
        Component fitted = NameBadges.fit(font, name, "Ally", NameBadges.width(font, name) - 1);
        assertLayout(fitted, "<ATM10>", "+3", "<INSANIUM>", "+3", "*\u265B", "+3", "Ally");
        assertTrue(NameBadges.width(font, fitted) < NameBadges.width(font, name));
        assertLayout(Component.empty().append(crown).append("[Owner] Ally"), "<OWNER>", "+3", "*\u265B", "+3", "Ally");
        Component unknown = Component.literal("\u25C6 ").withColor(0xFFD700);
        assertLayout(Component.empty().append(unknown).append("[Owner] Ally"), "\u25C6 ", "<OWNER>", "+3", "Ally");
    }

    @Test
    void unknownOrUnmarkedGlyphStaysInTheFont() throws Exception {
        assertLayout(wardrobeLine("\u25C6", "", Component.literal("Ally")), "<ATM10>", "+3", "<OWNER>", "+3", "\u25C6 Ally  12h");
        assertVanilla(Component.literal("\u265B Ally"));
        assertVanilla(Component.literal("\u265B Ally").withColor(0xFFD700));
    }

    @Test
    void theNameStandsOnItsPlateBetweenTheRankAndTheRest() throws Exception {
        Component name = Component.literal("[Owner] Ally AFK");
        NamePlates.Plate plate = new NamePlates.Plate(0x5A2FB0, 0xB48CFF, "Ally");
        int rank = badgeWidth(name);
        int at = 100 + rank + GAP;
        int plateWidth = 4 * CHAR + NamePlates.EXTRA_WIDTH;
        Canvas canvas = canvas();
        assertTrue(NameBadges.draw(canvas, font, name, 100, 20, -1, plate));
        assertEquals(List.of("badge 100.." + (100 + rank + 1), "badge " + at + ".." + (at + plateWidth),
                (at + NamePlates.TEXT_OFFSET + 1) + " Ally", (at + NamePlates.TEXT_OFFSET) + " Ally",
                (at + plateWidth) + "  AFK"), canvas.events);
        assertEquals(rank + GAP + plateWidth + 4 * CHAR, NameBadges.width(font, name, plate));
        assertEquals(NameBadges.width(font, name) + NamePlates.EXTRA_WIDTH, NameBadges.width(font, name, plate));
    }

    @Test
    void aPlateNeedsNoBadgesButNeedsItsName() throws Exception {
        Component name = Component.literal("Ally");
        NamePlates.Plate plate = new NamePlates.Plate(0x5A2FB0, 0xB48CFF, "Ally");
        assertEquals(4 * CHAR + NamePlates.EXTRA_WIDTH, NameBadges.width(font, name, plate));
        useConfig(NO_BADGES);
        assertEquals(4 * CHAR + NamePlates.EXTRA_WIDTH, NameBadges.width(font, name, plate));
        assertEquals(4 * CHAR, NameBadges.width(font, name));
        Component nick = Component.literal("Sally");
        assertEquals(5 * CHAR, NameBadges.width(font, nick, plate));
        assertFalse(NameBadges.draw(canvas(), font, nick, 100, 20, -1, plate));
    }

    @Test
    void theTabListDropsThePlateBeforeItCutsAName() {
        Component name = Component.literal("Ally")
                .withStyle(style -> style.withInsertion("betterleveling:plate:5a2fb0:b48cff:Ally"));
        int plated = 4 * CHAR + NamePlates.EXTRA_WIDTH;
        NamePlates.Plate plate = NamePlates.find(name).orElseThrow();
        assertEquals(plate, TabList.fitting(font, name, plate, plated));
        assertNull(TabList.fitting(font, name, plate, plated - 1));
        assertSame(name, NameBadges.fit(font, name, "Ally", plated - 1));
    }

    @Test
    void nameTagShowsTheIconOfTheCosmeticLikeTheTabList() {
        Component name = Component.empty().append(Component.literal("\u265B").withColor(0xFFD700)).append(" Ally");
        int icon = CosmeticBadges.SIZE - 1 + GAP;
        assertEquals(icon + 4 * CHAR, NameBadges.width(font, name));
        assertEquals(icon + 4 * CHAR, NameBadges.worldWidth(font, name));
        Buffers drawn = new Buffers();
        assertTrue(NameBadges.drawInWorld(font, name, 0, 0, 0x20FFFFFF, new Matrix4f(), drawn, Font.DisplayMode.SEE_THROUGH, 0, LIGHT));
        List<Vertex> disc = drawn.vertices.stream().filter(vertex -> vertex.type == RenderType.textBackgroundSeeThrough()).toList();
        assertEquals(CosmeticBadges.SIZE, max(disc, vertex -> vertex.x));
        assertTrue(disc.stream().allMatch(vertex -> vertex.light == LIGHT && vertex.color >>> 24 <= 0x20));
    }

    @Test
    void nameTagBackgroundStopsAtThePlate() {
        String mark = "betterleveling:plate:5a2fb0:b48cff:Ally";
        Component name = Component.literal("[Owner] ").append(Component.literal("Ally").withStyle(Style.EMPTY.withInsertion(mark)))
                .append(" AFK");
        int plate = badgeWidth(name) + GAP;
        int behind = plate + 4 * CHAR + NamePlates.EXTRA_WIDTH;
        assertEquals(List.of("-1..%d".formatted(plate), "%d..%d".formatted(behind, behind + 4 * CHAR + 1)), backgrounds(name));
        assertEquals(List.of(), backgrounds(Component.literal("Ally").withStyle(Style.EMPTY.withInsertion(mark))));
        assertEquals(List.of("-1..%d".formatted(4 * CHAR + 1)), backgrounds(gradient("Ally")));
    }

    // A mod that sorts the render types drew the dark bar first, and in front it kept the badges out of the depth buffer.
    @ParameterizedTest
    @EnumSource(value = Font.DisplayMode.class, names = {"NORMAL", "SEE_THROUGH"})
    void nameTagBackgroundNeverHidesABadge(Font.DisplayMode mode) {
        int background = 0x3F010203;
        Buffers drawn = new Buffers();
        Component name = wardrobeLine("\u265B", "Mythic", gradient("Ally"));
        assertTrue(NameBadges.drawInWorld(font, name, 0, 0, 0x20FFFFFF, new Matrix4f(), drawn, mode, background, LIGHT));
        RenderType plain = mode == Font.DisplayMode.NORMAL ? RenderType.textBackground() : RenderType.textBackgroundSeeThrough();
        List<Vertex> bar = drawn.vertices.subList(0, 4);
        List<Vertex> pieces = drawn.vertices.subList(4, drawn.vertices.size());
        assertTrue(bar.stream().allMatch(vertex -> vertex.type == plain && vertex.color == background));
        assertTrue(pieces.stream().noneMatch(vertex -> vertex.color == background));
        assertTrue(max(bar, vertex -> vertex.z) < min(pieces, vertex -> vertex.z));
    }

    private static List<String> backgrounds(Component name) {
        int background = 0x3F010203;
        Buffers drawn = new Buffers();
        assertTrue(NameBadges.drawInWorld(font, name, 0, 0, -1, new Matrix4f(), drawn, Font.DisplayMode.NORMAL, background, LIGHT));
        List<Vertex> bars = drawn.vertices.stream().filter(vertex -> vertex.color == background).toList();
        return IntStream.range(0, bars.size() / 4).mapToObj(bar -> bars.subList(bar * 4, bar * 4 + 4))
                .map(bar -> Math.round(min(bar, vertex -> vertex.x)) + ".." + Math.round(max(bar, vertex -> vertex.x))).toList();
    }

    @Test
    void labelSplitOverStyledLettersIsOneBadge() throws Exception {
        Component name = Component.literal("[").append(Component.literal("O").withColor(0xFF0000)).append("wne")
                .append(Component.literal("r").withColor(0x0000FF)).append("] Ally");
        assertLayout(name, "<OWNER>", "+3", "Ally");
    }

    @Test
    void boldTextIsWiderButBoldBadgeIsNot() {
        Component name = Component.literal("[Owner] Ally").withStyle(ChatFormatting.BOLD);
        assertEquals(badgeWidth(name) + GAP + 4 * (CHAR + 1), NameBadges.width(font, name));
    }

    @Test
    void textAroundTheBadgeKeepsItsStyle() throws Exception {
        Component name = Component.empty().withStyle(ChatFormatting.GREEN)
                .append("<")
                .append(Component.literal("[Owner]").withStyle(ChatFormatting.RED))
                .append(" ")
                .append(Component.literal("Ally").withStyle(PLAYER))
                .append(Component.literal(" 12h").withStyle(PLAYTIME));
        List<Map.Entry<String, Style>> vanilla = cells(name.getVisualOrderText());
        List<Drawn> texts = draw(font, name).texts;
        assertEquals(2, texts.size());
        assertEquals(vanilla.subList(0, 1), cells(texts.get(0).text));
        assertEquals(vanilla.subList(9, vanilla.size()), cells(texts.get(1).text));
        assertTrue(cells(texts.get(1).text).contains(Map.entry("2", PLAYTIME)));
    }

    @Test
    void legacyColorsRunOnBehindTheBadge() throws Exception {
        List<Drawn> texts = draw(font, Component.literal("\u00A7c[Owner] Ally \u00A77[VIP] 12h")).texts;
        assertEquals(2, texts.size());
        assertEquals(cells(Component.literal("\u00A7cAlly ").getVisualOrderText()), cells(texts.get(0).text));
        assertEquals(cells(Component.literal("\u00A7712h").getVisualOrderText()), cells(texts.get(1).text));
    }

    @Test
    void insertionFromTheServerIsNeverTakenForABadge() throws Exception {
        Component name = Component.literal("[Owner] ")
                .append(Component.literal("Ally").withStyle(Style.EMPTY.withInsertion("betterui:badge0")));
        assertLayout(name, "<OWNER>", "+3", "Ally");
    }

    @Test
    void everyPieceStartsOnAWholePixel() throws Exception {
        Component name = Component.literal("A[VIP] B");
        Font uneven = font(UNEVEN);
        int badgeEnd = 5 + badgeWidth(name);
        assertEquals(List.of("100 A", "badge 105.." + (100 + badgeEnd + 1), 100 + badgeEnd + GAP + " B"), draw(uneven, name).events);
        assertEquals(badgeEnd + GAP + 5, NameBadges.width(uneven, name));
    }

    @Test
    void badgeFollowsTheTextDirection() throws Exception {
        assertLayout("[Owner] \u05D0\u05D1\u05D2", "<OWNER>", "+3", "\u05D2\u05D1\u05D0");
        assertLayout("\u05D0\u05D1\u05D2 [Owner]", "<OWNER>", "+3", "\u05D2\u05D1\u05D0");
    }

    @Test
    void sameNameIsLaidOutAgainForAnotherFontOrLanguage() throws Exception {
        Component name = Component.literal("\u05D0\u05D1 [Owner]");
        assertEquals(badgeWidth(name) + GAP + 2 * CHAR, NameBadges.width(font, name));
        assertEquals(badgeWidth(name) + GAP + 2 * UNEVEN, NameBadges.width(font(UNEVEN), name));
        assertLayout(name, "<OWNER>", "+3", "\u05D1\u05D0");
        Language.inject(originalLanguage);
        assertLayout(name, "\u05D0\u05D1 ", "<OWNER>");
    }

    @ParameterizedTest
    @CsvSource({"-1, -1", "-1862270977, -1862270977", "0xFFFFFF, -1"})
    void tabTextHasAShadowAndTheBadgeFadesWithIt(int color, int visible) throws Exception {
        Canvas canvas = canvas();
        assertTrue(NameBadges.draw(canvas, font, Component.literal("[Owner] Ally"), 100, 20, color));
        Drawn text = canvas.texts.getFirst();
        assertEquals(visible, text.color);
        assertTrue(text.shadow);
        assertEquals(20, text.y);
        assertFalse(canvas.badge.isEmpty());
        int alpha = visible >>> 24;
        assertTrue(canvas.badge.stream().anyMatch(vertex -> (vertex.color & 0xFFFFFF) == 0));
        assertTrue(canvas.badge.stream().allMatch(vertex ->
                vertex.color >>> 24 == ((vertex.color & 0xFFFFFF) == 0 ? alpha * 0x96 / 255 : alpha)));
    }

    @ParameterizedTest
    @CsvSource({"[Owner], 29", "[Mod], 28", "[Prudentium], 28", "[Mons], 28"})
    void aRankAndALogoStandOnTheTabRowAndARibbonTailReachesBelowIt(String name, int bottom) throws Exception {
        List<Vertex> badge = draw(font, Component.literal(name)).badge;
        assertEquals(20, min(badge, vertex -> vertex.y));
        assertEquals(bottom, max(badge, vertex -> vertex.y));
    }

    @Test
    void aTitleTakesThePixelAboveTheTabRow() throws Exception {
        List<Vertex> badge = draw(font, title("").append("Ally")).badge;
        assertEquals(19, min(badge, vertex -> vertex.y));
        assertEquals(28, max(badge, vertex -> vertex.y));
    }

    @ParameterizedTest
    @EnumSource(value = Font.DisplayMode.class, names = {"NORMAL", "SEE_THROUGH"})
    void nameTagLabelIsCentredInItsPlate(Font.DisplayMode mode) {
        Component name = Component.literal("[Owner]");
        int width = badgeWidth(name);
        Buffers drawn = new Buffers();
        assertTrue(NameBadges.drawInWorld(font, name, 0, 0, -1, new Matrix4f(), drawn, mode, 0, LIGHT));
        RenderType type = mode == Font.DisplayMode.NORMAL ? RenderType.textBackground() : RenderType.textBackgroundSeeThrough();
        assertTrue(drawn.vertices.stream().allMatch(vertex -> vertex.type == type && vertex.light == LIGHT));
        // Only the plate reaches the first row; the ribbon tails start below it.
        List<Vertex> rim = IntStream.range(0, drawn.vertices.size() / 4)
                .mapToObj(quad -> drawn.vertices.subList(quad * 4, quad * 4 + 4))
                .filter(quad -> max(quad, vertex -> vertex.y) == 1)
                .flatMap(List::stream)
                .toList();
        double left = min(rim, vertex -> vertex.x);
        double right = max(rim, vertex -> vertex.x);
        assertEquals(RankBadges.RIBBON_TAIL, left);
        assertEquals(width - RankBadges.RIBBON_TAIL, right);
        List<Vertex> ink = drawn.vertices.stream().filter(vertex -> vertex.color == -1 && vertex.x >= left).toList();
        assertEquals(1, min(ink, vertex -> vertex.y));
        assertEquals(6, max(ink, vertex -> vertex.y));
        assertEquals(3, min(ink, vertex -> vertex.x) - left);
        assertEquals(3, right - max(ink, vertex -> vertex.x));
        assertEquals(0, min(drawn.vertices, vertex -> vertex.y));
        assertEquals(9, max(drawn.vertices, vertex -> vertex.y));
        assertEquals(0, min(drawn.vertices, vertex -> vertex.x));
        assertEquals(width + 1, max(drawn.vertices, vertex -> vertex.x));
    }

    // The passes of a name tag: through walls, in plain sight, and the only one of a sneaking player.
    @ParameterizedTest
    @CsvSource({"SEE_THROUGH, 0x20FFFFFF, 0x3F000000", "NORMAL, -1, 0", "NORMAL, 0x20FFFFFF, 0x3F000000"})
    void nameTagHasOneVanillaBackgroundBehindAllPieces(Font.DisplayMode mode, int color, int background) {
        assertNameTag(font, CHAR, "Ally", mode, color, background);
        assertNameTag(font(UNEVEN), UNEVEN, "Ally", mode, color, background);
    }

    @Test
    void playtimeInANameTagStaysBehindTheName() {
        assertNameTag(font, CHAR, "Ally  240h", Font.DisplayMode.NORMAL, -1, 0x3F000000);
    }

    private static void assertNameTag(Font font, float advance, String text, Font.DisplayMode mode, int color, int background) {
        Component name = Component.literal("[Owner] " + text);
        Matrix4f pose = new Matrix4f().translate(3, 5, -7).rotateY(0.5F).scale(0.025F, -0.025F, 0.025F);
        float x = -NameBadges.worldWidth(font, name) / 2;
        float y = -10;
        Buffers drawn = new Buffers();
        assertTrue(NameBadges.drawInWorld(font, name, x, y, color, pose, drawn, mode, background, LIGHT));

        Buffers expected = new Buffers();
        int textX = badgeWidth(name) + GAP;
        float width = textX + text.length() * advance;
        if (background != 0) {
            Matrix4f behind = new Matrix4f(pose).translate(0, 0, -0.25F);
            VertexConsumer bar = expected.getBuffer(mode == Font.DisplayMode.SEE_THROUGH ? RenderType.textBackgroundSeeThrough()
                    : RenderType.textBackground());
            bar.addVertex(behind, x - 1, y - 1, 0).setColor(background).setLight(LIGHT);
            bar.addVertex(behind, x - 1, y + 9, 0).setColor(background).setLight(LIGHT);
            bar.addVertex(behind, x + width + 1, y + 9, 0).setColor(background).setLight(LIGHT);
            bar.addVertex(behind, x + width + 1, y - 1, 0).setColor(background).setLight(LIGHT);
        }
        RankBadges.Badge badge = badges(name).getFirst();
        BadgeRenderer.drawInWorld(badge, x, y, color, pose, expected, mode, LIGHT);
        font.drawInBatch(Component.literal(text), x + textX, y, color, false, pose, expected, mode, 0, LIGHT);
        assertVertices(expected.vertices, drawn.vertices);
    }

    @Test
    void playtimeIsTakenOffTheLineWithItsStyle() {
        Component line = Component.empty().withStyle(ChatFormatting.GREEN)
                .append("[Owner] ")
                .append(Component.literal("Ally").withStyle(PLAYER))
                .append(Component.literal("  24").withStyle(PLAYTIME))
                .append(Component.literal("0h").withStyle(ChatFormatting.BOLD));
        assertSplit(line, "[Owner] Ally", "  ", "240h");
    }

    @Test
    void playtimeKeepsTheLegacyColorInFrontOfIt() {
        Component line = Component.literal("\u00A7c[Owner] Ally \u00A77 240h\u00A7r ").withStyle(ChatFormatting.ITALIC);
        TabPlaytime playtime = assertSplit(line, "\u00A7c[Owner] Ally", "  ", "240h");
        Component gray = Component.literal("\u00A77240h").withStyle(ChatFormatting.ITALIC);
        assertEquals(cells(gray.getVisualOrderText()), cells(playtime.hours().getVisualOrderText()));
    }

    @Test
    void anyNameCanHaveAPlaytime() {
        assertSplit(Component.literal("Ally 0h"), "Ally", " ", "0h");
        assertSplit(Component.literal("Ally Cat7  2048h"), "Ally Cat7", "  ", "2048h");
        assertSplit(Component.literal("\uD83D\uDE00  7h"), "\uD83D\uDE00", "  ", "7h");
        assertSplit(Component.literal("[Owner]  7h"), "[Owner]", "  ", "7h");
    }

    private static TabPlaytime assertSplit(Component line, String name, String gap, String hours) {
        TabPlaytime playtime = TabPlaytime.of(line);
        assertEquals(name, playtime.name().getString());
        assertEquals(hours, playtime.hours().getString());
        List<Map.Entry<String, Style>> whole = cells(line.getVisualOrderText());
        List<Map.Entry<String, Style>> start = cells(playtime.name().getVisualOrderText());
        List<Map.Entry<String, Style>> end = cells(playtime.hours().getVisualOrderText());
        int from = start.size() + gap.length();
        assertEquals(whole.subList(0, start.size()), start);
        assertEquals(whole.subList(from, from + end.size()), end);
        return playtime;
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Ally", "240h", "  240h", "Ally240h", "Ally  12m", "Ally  240", "Ally  240H", "Ally  1d 2h", "Ally  1d  2h",
            "Ally  1,240h", "Ally  (240h)", "Ally  240h AFK", "240h Ally", "[Owner] Ally"})
    void lineWithoutHoursStaysWhole(String text) {
        Component line = Component.literal(text);
        assertNull(TabPlaytime.of(line));
    }

    private static Component tabLine(String player, String playtime) {
        return Component.empty().append("[ATM10] [Owner] ").append(title("\u265B ")).append(player).append(playtime);
    }

    @Test
    void fittingNameIsNotTouched() {
        Component name = tabLine("Ally", "");
        assertSame(name, NameBadges.fit(font, name, "Ally", NameBadges.width(font, name)));
    }

    @Test
    void tightNameGivesUpItsTitleThenTheCrownThenItsRanksAndIsCutLast() throws Exception {
        Component name = tabLine("AllyCatDog", "");
        String[][] steps = {
                {"<ATM10>", "+3", "<OWNER>", "+3", "*\u265B", "+3", "<CHAMPION>", "+3", "AllyCatDog"},
                {"<ATM10>", "+3", "<OWNER>", "+3", "*\u265B", "+3", "AllyCatDog"},
                {"<ATM10>", "+3", "<OWNER>", "+3", "AllyCatDog"},
                {"<OWNER>", "+3", "AllyCatDog"}};
        int room = NameBadges.width(font, name);
        for (String[] step : steps) {
            Component fitted = NameBadges.fit(font, name, "AllyCatDog", room);
            assertLayout(fitted, step);
            room = NameBadges.width(font, fitted) - 1;
        }
        assertFit("AllyCatDog", name, "AllyCatDog", room);
        assertFit("AllyCatDog", name, "AllyCatDog", 10 * CHAR);
        assertFit("AllyCa...", name, "AllyCatDog", 10 * CHAR - 1);
        assertFit("A...", name, "AllyCatDog", 4 * CHAR);
        assertFit("All", name, "AllyCatDog", 4 * CHAR - 1);
        assertFit("A", name, "AllyCatDog", CHAR);
    }

    @Test
    void labelsWithoutBadgesMakeRoomInTheSameOrder() throws Exception {
        useConfig(NO_BADGES);
        Component name = tabLine("Ally", "");
        assertFit("[ATM10] [Owner] \u265B Ally", name, "Ally", NameBadges.width(font, name) - 1);
        assertFit("[ATM10] [Owner] Ally", name, "Ally", 21 * CHAR);
        assertFit("[Owner] Ally", name, "Ally", 19 * CHAR);
        assertFit("Ally", name, "Ally", 11 * CHAR);
    }

    @Test
    void unknownTitleMakesWayForThePlayer() {
        Component name = Component.empty().append(Component.literal("Cool Guy").withStyle(ChatFormatting.GOLD)).append(" Ally AFK");
        assertFit("Ally AFK", name, "Ally", 16 * CHAR);
        assertFit("Ally...", name, "Ally", 7 * CHAR);
        assertFit("Cool Guy...", name, "Bob", 11 * CHAR);
    }

    @Test
    void nicknameIsTheTextBehindTheLastLabel() {
        assertFit("Mr Bobcat", tabLine("Mr Bobcat", ""), "Ally", 9 * CHAR);
        assertFit("Mr...", tabLine("Mr Bobcat", ""), "Ally", 6 * CHAR);
        assertFit("xXB...", tabLine("xXBobXx", ""), "Bob", 7 * CHAR - 1);
        assertFit("Ally", Component.literal("Ally [Owner]"), "Bob", 4 * CHAR);
    }

    @Test
    void cutNameKeepsTheStyleOfEveryLetter() {
        MutableComponent name = Component.empty().append("[Owner] ");
        String nick = "Rainbow";
        for (int index = 0; index < nick.length(); index++) {
            name.append(Component.literal(nick.substring(index, index + 1)).withStyle(PLAYER.withColor(0x100000 + index)));
        }
        List<Map.Entry<String, Style>> expected = new ArrayList<>(cells(name.getVisualOrderText()).subList(8, 11));
        for (int dot = 0; dot < 3; dot++) {
            expected.add(Map.entry(".", expected.get(2).getValue()));
        }
        assertEquals(expected, cells(NameBadges.fit(font, name, "Ally", 6 * CHAR).getVisualOrderText()));
    }

    @Test
    void legacyColorInFrontOfTheNameSurvivesTheTitleItStandsBehind() {
        Component name = Component.literal("\u00A76Cool \u00A7cAllyCatDog");
        Component red = Component.literal("\u00A7cAlly...");
        assertEquals(cells(red.getVisualOrderText()), cells(NameBadges.fit(font, name, "AllyCatDog", 7 * CHAR).getVisualOrderText()));
    }

    @Test
    void cutNeverSplitsACharacterOrTurnsTheNameAround() {
        assertFit("\uD83D\uDE00...", Component.literal("\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00"), "Ally", 4 * CHAR);
        assertFit("\u05D0\u05D1...", Component.literal("\u05D0\u05D1\u05D2\u05D3\u05D4\u05D5"), "Ally", 5 * CHAR);
    }

    @Test
    void cutNameFitsInAFontWithUnevenLetters() {
        Font uneven = font(UNEVEN);
        Component name = tabLine("AllyCatDog", "");
        for (int room = 5; room <= NameBadges.width(uneven, name); room++) {
            Component fitted = NameBadges.fit(uneven, name, "AllyCatDog", room);
            assertTrue(NameBadges.width(uneven, fitted) <= room, room + ": " + fitted.getString());
            assertNamed("AllyCatDog", fitted, room + ": " + fitted.getString());
        }
    }

    @Test
    void nameTagIsTheTabLineWithoutThePlaytime() throws Exception {
        Component name = vanillaTag("Ally", null);
        Component shown = nameTag(name, null, wardrobeLine("\u265B", "Mythic", gradient("Ally")));
        assertEquals("[ATM10] [Owner] \u265B Mythic Ally", shown.getString());
        assertLayout(shown, "<ATM10>", "+3", "<OWNER>", "+3", "*\u265B", "+3", "<MYTHIC>", "+3", "Ally");
        assertEquals(NameBadges.width(font, shown), NameBadges.worldWidth(font, shown));
        assertEquals(cells(gradient("Ally").getVisualOrderText()), lastCells(shown, 4));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Ally", "\u265B Ally", "[ATM10] \u00BB Ally  12h", "\u00A77[ATM10] [Owner] \u265B Mythic Ally  12h",
            "[Owner] Mr Bobcat  12h", "[Owner] Ally Cat"})
    void nameTagShowsNicknamesAndAwayPlayersLikeHome(String text) {
        Component line = Component.literal(text);
        Component shown = nameTag(vanillaTag("Ally", null), null, line);
        assertEquals(cells(HomeView.tag(line, "", "Ally").name().getVisualOrderText()), cells(shown.getVisualOrderText()));
    }

    @Test
    void nameTagKeepsTheColorOfTheTeam() {
        PlayerTeam team = new PlayerTeam(new Scoreboard(), "red");
        team.setColor(ChatFormatting.RED);
        Component name = vanillaTag("Ally", team);
        assertSame(name, nameTag(name, team, wardrobeLine("", "", Component.literal("Ally"))));
    }

    @Test
    void nameTagDoesNotRepeatTheRankOfTheTeam() {
        PlayerTeam team = new PlayerTeam(new Scoreboard(), "sorting");
        team.setPlayerPrefix(Component.literal("[Owner] "));
        assertEquals("[ATM10] [Owner] \u265B Ally",
                nameTag(vanillaTag("Ally", team), team, wardrobeLine("\u265B", "", Component.literal("Ally"))).getString());
    }

    @Test
    void nameTagKeepsTheFormattingOfTheTeam() {
        PlayerTeam team = team();
        Component name = vanillaTag("Ally", team);
        List<Map.Entry<String, Style>> vanilla = cells(name.getVisualOrderText());
        Component shown = nameTag(name, team, wardrobeLine("\u265B", "Tamer", Component.literal("Ally").withStyle(ChatFormatting.WHITE)));
        assertEquals("[Owner] \u265B Tamer Ally *", shown.getString());
        assertEquals(vanilla.subList(0, 8), cells(shown.getVisualOrderText()).subList(0, 8));
        assertEquals(vanilla.subList(8, 14), lastCells(shown, 6));
        assertEquals(List.of("OWNER", "TAMER"), badges(shown).stream().map(RankBadges.Badge::label).toList());

        Component colored = nameTag(name, team, wardrobeLine("", "", gradient("Ally")));
        assertEquals(name.getString(), colored.getString());
        assertEquals(vanilla.subList(12, 14), lastCells(colored, 2));
        assertEquals(tagCells(gradient("Ally"), Style.EMPTY.withBold(true)), lastCells(colored, 6).subList(0, 4));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u2726", "\u263D", "\u265B", "\u2742", "\u266B", "\u2600", "\u2764", "\u2744", "\u2694", "\u26CF", "\u26A1", "\u2620",
            "\u262F", "\uD83D\uDD31"})
    void nameTagKnowsEveryEarnedBadge(String badge) {
        PlayerTeam team = team();
        assertEquals("[Owner] " + badge + " Ally *", nameTag(vanillaTag("Ally", team), team, wardrobeLine(badge, "", Component.literal("Ally"))).getString());
    }

    @Test
    void nameTagWithoutSureCosmeticsIsLeftToVanilla() {
        Component name = vanillaTag("Ally", null);
        assertSame(name, nameTag(name, null, null));
        for (String line : List.of("", "240h", "Bob", "BigAlly", "Ally | 23ms", "[Owner]", "[Owner]  7h")) {
            assertSame(name, nameTag(name, null, Component.literal(line)), line);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Unheard Of", "Professionally A\u2026", "Myth\u2026"})
    void nameTagOfATeamKeepsTheBadgeAndGradientBesideATitleThatItDoesNotKnow(String title) {
        PlayerTeam team = team();
        Component name = vanillaTag("Ally", team);
        List<Map.Entry<String, Style>> letters = tagCells(gradient("Ally"), Style.EMPTY.withBold(true));
        Component shown = nameTag(name, team, wardrobeLine("\u265B", title, gradient("Ally")));
        assertEquals("[Owner] \u265B Ally *", shown.getString());
        assertEquals(letters, lastCells(shown, 6).subList(0, 4));
        Component colored = nameTag(name, team, wardrobeLine("", title, gradient("Ally")));
        assertEquals("[Owner] Ally *", colored.getString());
        assertEquals(letters, lastCells(colored, 6).subList(0, 4));
        assertSame(name, nameTag(name, team, wardrobeLine("", title, Component.literal("Ally").withStyle(ChatFormatting.WHITE))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Mr Ally", "\u265B Ally", "Mythic Ally", "\u265B Mythic Ally", "Unheard Of Ally", "Professionally A\u2026 Ally"})
    void nicknameNeverPassesForATitleOrBadge(String nick) {
        PlayerTeam team = team();
        Component name = vanillaTag("Ally", team);
        List<Component> nicks = List.of(gradient(nick), letters(nick, index -> index % 2 == 0 ? 0xFF5555 : 0x55FFFF),
                Component.literal(nick).withStyle(ChatFormatting.WHITE), Component.literal(nick));
        for (Component styled : nicks) {
            for (String title : List.of("", "Mythic", "Unheard Of", "Professionally A\u2026")) {
                assertSame(name, nameTag(name, team, wardrobeLine("", title, styled)), title);
                assertSame(name, nameTag(name, team, wardrobeLine("\u265B", title, styled)), title);
            }
        }
    }

    @Test
    void nameTagOfAnotherModIsLeftAlone() {
        PlayerTeam team = team();
        Component line = wardrobeLine("\u265B", "Mythic", gradient("Ally"));
        MutableComponent prefixed = Component.literal("").append("* ").append(vanillaTag("Ally", null));
        MutableComponent renamed = Component.literal("").append(Component.literal("Boss")).withStyle(EVENTS);
        MutableComponent styled = Component.literal("").append(Component.literal("Ally").withStyle(ChatFormatting.RED)).withStyle(EVENTS);
        MutableComponent recolored = vanillaTag("Ally", null).withStyle(ChatFormatting.RED);
        for (Component name : List.of(Component.literal("Ally"), prefixed, renamed, styled, recolored, vanillaTag("Ally", team))) {
            assertSame(name, nameTag(name, null, line), name.toString());
        }
        assertSame(renamed, nameTag(renamed, team, line));
    }

    @Test
    void tooWideNameTagOfATeamGivesUpOnlyItsTitle() {
        String player = "SixteenLetters16";
        PlayerTeam team = team();
        Component name = vanillaTag(player, team);
        Component shown = nameTag(player, name, team, wardrobeLine("\u265B", "Professionally AFK", gradient(player)));
        assertEquals("[Owner] \u265B " + player + " *", shown.getString());
        assertEquals(tagCells(gradient(player), Style.EMPTY.withBold(true)), lastCells(shown, player.length() + 2).subList(0, player.length()));
    }

    @Test
    void wideNameTagKeepsItsWholeTitle() {
        String player = "SixteenLetters16";
        MutableComponent letters = gradient(player).withStyle(Style.EMPTY.withInsertion("betterleveling:plate:5a2fb0:b48cff:" + player));
        Component line = Component.literal("\u260565 ").append(wardrobeLine("\u265B", "Professionally AFK", letters));
        Component shown = nameTag(player, vanillaTag(player, null), null, line);
        assertEquals("\u260565 [ATM10] [Owner] \u265B Professionally AFK " + player, shown.getString());
        PlayerStage.Tag home = HomeView.tag(line, "", player);
        assertEquals(NameBadges.width(font, home.name(), home.plate()), NameBadges.worldWidth(font, shown));
    }

    @Test
    void nameTagIsMadeAgainOnlyWhenSomethingChanged() throws Exception {
        NameBadges.NameTag tag = new NameBadges.NameTag();
        Component line = wardrobeLine("\u265B", "Mythic", gradient("Ally"));
        tag.follow(line);
        Component shown = tag.show(font, vanillaTag("Ally", null), "Ally", null);
        tag.follow(line);
        assertSame(shown, tag.show(font, vanillaTag("Ally", null), "Ally", null));

        tag.follow(wardrobeLine("", "Champion", Component.literal("Ally")));
        assertEquals("[ATM10] [Owner] Champion Ally", tag.show(font, vanillaTag("Ally", null), "Ally", null).getString());
        PlayerTeam team = team();
        assertEquals("[Owner] Champion Ally *", tag.show(font, vanillaTag("Ally", team), "Ally", team).getString());
        tag.follow(null);
        assertEquals("Ally", tag.show(font, vanillaTag("Ally", null), "Ally", null).getString());

        tag.follow(wardrobeLine("\u265B", "Mythic", Component.literal("Ally")));
        shown = tag.show(font, vanillaTag("Ally", null), "Ally", null);
        assertLayout(shown, "<ATM10>", "+3", "<OWNER>", "+3", "*\u265B", "+3", "<MYTHIC>", "+3", "Ally");
        useConfig(NO_BADGES);
        assertVanillaInWorld(tag.show(font, vanillaTag("Ally", null), "Ally", null));
    }

    private static Component nameTag(Component name, PlayerTeam team, Component line) {
        return nameTag("Ally", name, team, line);
    }

    private static Component nameTag(String player, Component name, PlayerTeam team, Component line) {
        NameBadges.NameTag tag = new NameBadges.NameTag();
        tag.follow(line);
        return tag.show(font, name, player, team);
    }

    /** The name as Player.getDisplayName makes it. */
    private static MutableComponent vanillaTag(String player, PlayerTeam team) {
        return Component.literal("").append(PlayerTeam.formatNameForTeam(team, Component.literal(player))).withStyle(EVENTS.withInsertion(player));
    }

    private static PlayerTeam team() {
        PlayerTeam team = new PlayerTeam(new Scoreboard(), "owner");
        team.setPlayerPrefix(Component.literal("[Owner] ").withStyle(ChatFormatting.RED));
        team.setPlayerSuffix(Component.literal(" *").withStyle(ChatFormatting.GRAY));
        team.setColor(ChatFormatting.BOLD);
        return team;
    }

    /** A row of Better-TabList, with an unstyled space behind the badge and the title. */
    private static Component wardrobeLine(String badge, String title, Component name) {
        MutableComponent line = Component.empty()
                .append(Component.literal("[ATM10] ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal("[Owner] ").withStyle(ChatFormatting.RED));
        if (!badge.isEmpty()) {
            line.append(Component.literal(badge).withColor(0xFFD700)).append(" ");
        }
        if (!title.isEmpty()) {
            line.append(Component.literal(title).withColor(0xE0A060)).append(" ");
        }
        return line.append(name).append(Component.literal("  12h").withStyle(ChatFormatting.GRAY));
    }

    private static MutableComponent gradient(String text) {
        return letters(text, index -> 0x2193B0 + index);
    }

    private static MutableComponent letters(String text, IntUnaryOperator color) {
        MutableComponent name = Component.empty();
        for (int index = 0; index < text.length(); index++) {
            name.append(Component.literal(text.substring(index, index + 1)).withColor(color.applyAsInt(index)));
        }
        return name;
    }

    /** The letters with the colors that they have and the other formatting of a name tag. */
    private static List<Map.Entry<String, Style>> tagCells(Component letters, Style formatting) {
        String player = letters.getString();
        return cells(letters.getVisualOrderText()).stream().map(cell -> Map.entry(cell.getKey(),
                formatting.applyTo(EVENTS.withInsertion(player)).withColor(cell.getValue().getColor()))).toList();
    }

    private static List<Map.Entry<String, Style>> lastCells(Component name, int count) {
        List<Map.Entry<String, Style>> cells = cells(name.getVisualOrderText());
        return cells.subList(cells.size() - count, cells.size());
    }

    private static void assertNamed(String player, Component fitted, String message) {
        String start = fitted.getString().replace("...", "");
        assertTrue(start.endsWith(player) || !start.isEmpty() && player.startsWith(start), message);
    }

    private static void assertFit(String expected, Component name, String player, int room) {
        Component fitted = NameBadges.fit(font, name, player, room);
        assertEquals(expected, fitted.getString());
        assertTrue(NameBadges.width(font, fitted) <= room, expected);
    }

    private static void assertVertices(List<Vertex> expected, List<Vertex> actual) {
        assertEquals(expected.size(), actual.size());
        for (int index = 0; index < expected.size(); index++) {
            Vertex vanilla = expected.get(index);
            Vertex vertex = actual.get(index);
            String at = "vertex " + index;
            assertEquals(vanilla.type, vertex.type, at);
            assertEquals(vanilla.x, vertex.x, 1.0E-4F, at);
            assertEquals(vanilla.y, vertex.y, 1.0E-4F, at);
            assertEquals(vanilla.z, vertex.z, 1.0E-4F, at);
            assertEquals(vanilla.color, vertex.color, at);
            assertEquals(vanilla.u, vertex.u, at);
            assertEquals(vanilla.light, vertex.light, at);
        }
    }

    @Test
    void aGradientNameWithoutABadgeIsDrawnHereForItsGlint() throws Exception {
        assertTrue(NameBadges.draw(canvas(), font, gradient("Ally"), 100, 20, -1));
        assertFalse(NameBadges.draw(canvas(), font, Component.literal("Ally"), 100, 20, -1));
    }

    private static void assertVanilla(Component name) throws Exception {
        Canvas canvas = canvas();
        assertFalse(NameBadges.draw(canvas, font, name, 100, 20, -1));
        assertTrue(canvas.texts.isEmpty());
        assertTrue(canvas.buffers.vertices.isEmpty());
        assertVanillaInWorld(name);
    }

    private static void assertVanillaInWorld(Component name) throws Exception {
        assertEquals(font.width(name), NameBadges.width(font, name));
        Buffers buffers = new Buffers();
        assertFalse(NameBadges.drawInWorld(font, name, 0, 0, -1, new Matrix4f(), buffers, Font.DisplayMode.NORMAL, 0x3F000000, LIGHT));
        assertTrue(buffers.vertices.isEmpty());
    }

    private static void assertLayout(String text, String... parts) throws Exception {
        assertLayout(Component.literal(text), parts);
    }

    /** The parts are {@code <LABEL>} for a badge, {@code *} and a glyph for its icon, {@code +3} for free pixels, or else text. */
    private static void assertLayout(Component name, String... parts) throws Exception {
        List<String> events = new ArrayList<>();
        int x = 100;
        for (String part : parts) {
            if (part.startsWith("<")) {
                int start = x;
                RankBadges.Badge badge = badge(name, part.substring(1, part.length() - 1));
                x += RankBadges.width(badge);
                // A rank casts a shadow one column past its width.
                events.add("badge " + start + ".." + (badge.title() || badge.icon() != null ? x : x + 1));
            } else if (part.startsWith("*")) {
                events.add("badge " + x + ".." + (x + CosmeticBadges.SIZE));
                x += CosmeticBadges.SIZE - 1;
            } else if (part.startsWith("+")) {
                x += Integer.parseInt(part.substring(1));
            } else {
                events.add(x + " " + part);
                x += part.codePointCount(0, part.length()) * CHAR;
            }
        }
        assertEquals(events, draw(font, name).events, name.getString());
        assertEquals(x - 100, NameBadges.width(font, name), name.getString());
    }

    private static int badgeWidth(Component name) {
        return RankBadges.width(badges(name).getFirst());
    }

    private static RankBadges.Badge badge(Component name, String label) {
        return badges(name).stream().filter(badge -> badge.label().equals(label)).findFirst().orElseThrow();
    }

    private static List<RankBadges.Badge> badges(Component name) {
        return RankBadges.find(name, 0, name.getString().length());
    }

    private static Canvas draw(Font font, Component name) throws Exception {
        Canvas canvas = canvas();
        assertTrue(NameBadges.draw(canvas, font, name, 100, 20, -1));
        return canvas;
    }

    private static Canvas canvas() throws Exception {
        Canvas canvas = (Canvas) allocator.allocateInstance(Canvas.class);
        canvas.buffers = new Buffers();
        canvas.events = new ArrayList<>();
        canvas.texts = new ArrayList<>();
        canvas.badge = List.of();
        field(GuiGraphics.class, "pose").set(canvas, new PoseStack());
        field(GuiGraphics.class, "bufferSource").set(canvas, canvas.buffers);
        return canvas;
    }

    private static double min(List<Vertex> vertices, ToDoubleFunction<Vertex> axis) {
        return vertices.stream().mapToDouble(axis).min().orElseThrow();
    }

    private static double max(List<Vertex> vertices, ToDoubleFunction<Vertex> axis) {
        return vertices.stream().mapToDouble(axis).max().orElseThrow();
    }

    private static List<Map.Entry<String, Style>> cells(FormattedCharSequence text) {
        List<Map.Entry<String, Style>> cells = new ArrayList<>();
        text.accept((index, style, codePoint) -> cells.add(Map.entry(Character.toString(codePoint), style)));
        return cells;
    }

    // Pixel positions are pinned to the Minecraft+ style, which keeps the original look.
    private static ChatConfig.Values legacy(boolean rankBadges) {
        return new ChatConfig.Values(false, rankBadges, "", UiStyle.MINECRAFT_PLUS, true, true, true, true);
    }

    private static void useConfig(ChatConfig.Values values) throws Exception {
        field(ChatConfig.class, "values").set(null, values);
    }

    private static Field field(Class<?> owner, String fieldName) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(fieldName);
        field.setAccessible(true);
        return field;
    }

    private static Font font(float advance) {
        FontSet glyphs = new Glyphs(advance);
        return new Font(location -> glyphs, false);
    }

    private record Drawn(FormattedCharSequence text, float y, int color, boolean shadow) {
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

    /** Glyphs without textures, which can be told apart by their texture coordinate. */
    private static final class Glyphs extends FontSet {
        private static final ResourceLocation NAME = ResourceLocation.withDefaultNamespace("default");
        private final GlyphRenderTypes types = GlyphRenderTypes.createForColorTexture(NAME);
        private final float advance;

        private Glyphs(float advance) {
            super(null, NAME);
            this.advance = advance;
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(advance);
        }

        @Override
        public BakedGlyph getGlyph(int character) {
            return new BakedGlyph(types, character, character, 0, 1, 0, advance - 1, 0, 8);
        }

        @Override
        public BakedGlyph whiteGlyph() {
            return getGlyph(-1);
        }
    }

    private static final class Vertex {
        private final RenderType type;
        private final float x;
        private final float y;
        private final float z;
        private int color;
        private float u;
        private int light;

        private Vertex(RenderType type, float x, float y, float z) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private static final class Buffers extends MultiBufferSource.BufferSource {
        private final List<Vertex> vertices = new ArrayList<>();

        private Buffers() {
            super(null, null);
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return new Recorder(type, vertices);
        }
    }

    private record Recorder(RenderType type, List<Vertex> vertices) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertices.add(new Vertex(type, x, y, z));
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

    // Made without its constructor, which needs a running client.
    private static final class Canvas extends GuiGraphics {
        private Buffers buffers;
        private List<String> events;
        private List<Drawn> texts;
        private List<Vertex> badge;
        private boolean clipped;

        private Canvas() {
            super(null, null);
        }

        @Override
        public void enableScissor(int minX, int minY, int maxX, int maxY) {
            clipped = true;
        }

        @Override
        public void disableScissor() {
            clipped = false;
        }

        // Every badge is flushed at once, so the vertices since the last flush are one badge.
        @Override
        public void flush() {
            if (buffers.vertices.isEmpty()) {
                return;
            }
            badge = List.copyOf(buffers.vertices);
            buffers.vertices.clear();
            events.add("badge " + (int) min(badge, vertex -> vertex.x) + ".." + (int) max(badge, vertex -> vertex.x));
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
            // The clipped redraws of the glint depend on the clock and do not belong to the layout.
            if (clipped) {
                return 0;
            }
            Matrix4f matrix = pose().last().pose();
            Vector3f at = matrix.transformPosition(x, y, 0, new Vector3f());
            events.add((int) at.x + " " + cells(text).stream().map(Map.Entry::getKey).collect(Collectors.joining()));
            texts.add(new Drawn(text, at.y, color, shadow));
            return 0;
        }
    }
}
