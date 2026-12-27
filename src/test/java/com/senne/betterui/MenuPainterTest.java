package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

class MenuPainterTest {
    private static final String UNKNOWN = "A rule this version does not know";

    private static MenuEntry card(int slot, String name, String... lore) {
        return new MenuEntry(slot, name, String.join("\n", lore), MenuKind.Role.CARD);
    }

    private static MenuPainter.Badge badge(String... lore) {
        return MenuPainter.Badge.of(MenuPainter.Details.parse(String.join("\n", lore)));
    }

    private static MenuPainter.Tone tone(String line) {
        return MenuPainter.Details.parse(line).status().tone();
    }

    @Test
    void productsAndDestinationsKeepTheirPicture() {
        assertTrue(MenuPainter.showIcon(MenuKind.SHOP, card(0, "Arrow", "Price: $5 each", "Stock: 3", "Click to view")));
        assertTrue(MenuPainter.showIcon(MenuKind.SHOP, card(0, "Back", "Pays: $5 each", "Wanted: 3 of 9")));
        assertTrue(MenuPainter.showIcon(MenuKind.SHOP, card(4, "Paper", "Click another inventory item to change")));
        assertTrue(MenuPainter.showIcon(MenuKind.SHOP, card(0, "Tools & Co", "Owner: Alex", "Listings: 4")));
        assertTrue(MenuPainter.showIcon(MenuKind.ECONOMY, card(0, "Oak Door", "Quantity: 1", "Received: 2026-01-01 10:00 UTC")));
        assertTrue(MenuPainter.showIcon(MenuKind.ECONOMY, card(0, "Alex", "Stake: $50", "Creator picked: Heads")));
        assertTrue(MenuPainter.showIcon(MenuKind.RTP, card(0, "Cherry Grove", "Biome from minecraft", "Price: free")));
        assertTrue(MenuPainter.showIcon(MenuKind.LIMITS, card(0, "Hoppers", "You: 3/10", "Team: 5/20")));
        assertTrue(MenuPainter.showIcon(MenuKind.GENERIC, card(0, "Stone")));
    }

    @Test
    void stockIsNotShownAsTheItemCount() {
        assertTrue(MenuPainter.hidesCount(MenuKind.SHOP, card(0, "Arrow", "Price: $5 each", "Stock: 16", "Click to view")));
        assertFalse(MenuPainter.hidesCount(MenuKind.SHOP,
                card(0, "Arrow", "Price: $80 for 16 items", "Per purchase: 16 items", "Stock: 64")));
        assertFalse(MenuPainter.hidesCount(MenuKind.SHOP, card(0, "Arrow", "Pays: $5 each", "Wanted: 3 of 9")));
        assertFalse(MenuPainter.hidesCount(MenuKind.ECONOMY, card(0, "Arrow", "Stock: 16")));
        assertFalse(MenuPainter.hidesCount(MenuKind.GENERIC, card(0, "Arrow", "Stock: 16")));
    }

    @Test
    void actionsAreTextOnly() {
        assertFalse(MenuPainter.showIcon(MenuKind.SHOP, card(10, "Buy 16", "Total: $80")));
        assertFalse(MenuPainter.showIcon(MenuKind.SHOP, card(24, "Feature listing", "Price: $500", "Lasts 1d")));
        assertFalse(MenuPainter.showIcon(MenuKind.SHOP, card(0, "Unknown item: x", "Price: $5 each")));
        assertFalse(MenuPainter.showIcon(MenuKind.ECONOMY, card(10, "Side: Heads", "Click to switch")));
        assertFalse(MenuPainter.showIcon(MenuKind.RTP, card(40, "Search")));
        assertFalse(MenuPainter.showIcon(MenuKind.LIMITS, card(22, "No blocks placed")));
        assertFalse(MenuPainter.showIcon(MenuKind.LEVELING, card(9, "Star Trail", "Price: $5", "Click to buy")));
        assertFalse(MenuPainter.showIcon(MenuKind.DAILY, card(9, "Day 1", "Reward: $5", "Claimed")));
        assertFalse(MenuPainter.showIcon(MenuKind.GENERIC, card(0, "Next page")));
        for (MenuKind.Role role : List.of(MenuKind.Role.CONTROL, MenuKind.Role.SIDEBAR, MenuKind.Role.HIDDEN)) {
            assertFalse(MenuPainter.showIcon(MenuKind.GENERIC, new MenuEntry(0, "Stone", "", role)));
        }
    }

    @Test
    void onlyTheTodaySummaryIsLeftToTheHeader() {
        assertTrue(MenuPainter.isTodayHeader(card(10, "Daily claim")));
        assertTrue(MenuPainter.isTodayHeader(card(12, "Remaining daily XP")));
        assertTrue(MenuPainter.isTodayHeader(card(14, "Remaining XP")));
        assertTrue(MenuPainter.isTodayHeader(card(16, "Daily challenges")));
        assertFalse(MenuPainter.isTodayHeader(card(16, "Mine 64 stone")));
        assertFalse(MenuPainter.isTodayHeader(card(4, "Daily Challenges")));
    }

    @Test
    void challengeHeaderCountsRerolls() {
        MenuPainter.ChallengeHeader header = MenuPainter.ChallengeHeader.of(MenuPainter.Details.parse(
                "Completed: 0 / 6\nBonus: open\nFree rerolls left: 1 / 1\nPaid rerolls left: 1 / 2"));
        assertEquals("Daily Challenges (0/6)", header.title());
        assertEquals("Rerolls: 1 Free · 1 Paid", header.rerolls().getFirst());

        MenuPainter.ChallengeHeader loading = MenuPainter.ChallengeHeader.of(MenuPainter.Details.parse("Challenges are loading"));
        assertEquals("Daily Challenges", loading.title());
        assertEquals(List.of("Challenges are loading"), loading.rerolls());
    }

    @Test
    void badgesShowHowToGetACosmetic() {
        assertEquals(new MenuPainter.Badge("Equipped", MenuPainter.Tone.ACTIVE, false, "Unequip"), badge("Equipped - click to unequip"));
        assertEquals(new MenuPainter.Badge("Owned", MenuPainter.Tone.IDLE, false, "Equip"), badge("Owned - click to equip"));
        assertEquals(new MenuPainter.Badge("$50", MenuPainter.Tone.PRICE, false, "Buy"), badge("Price: $50", "Click to buy"));
        assertEquals("Confirm", badge("Price: $50", "Click again to confirm").trailing());
        assertEquals(new MenuPainter.Badge("Level 12", MenuPainter.Tone.BAD, true, "$50"), badge("Price: $50", "Requires level 12"));
        assertEquals(new MenuPainter.Badge("Level 9", MenuPainter.Tone.PLAIN, true, ""), badge("Unlocked by reaching level 9"));
        assertTrue(badge("Not for sale").locked());
        assertEquals(new MenuPainter.Badge("Free", MenuPainter.Tone.PLAIN, false, "Reroll"), badge("Cost: free (daily free reroll)", "Click to reroll"));
        assertNull(badge("3 / 10", "Reward: 50 XP", "Click to open daily challenges"));
    }

    @Test
    void onlyCoinAmountsAreGold() {
        for (MenuPainter.Tone tone : MenuPainter.Tone.values()) {
            assertEquals(tone == MenuPainter.Tone.PRICE, tone.color == UiPalette.GOLD, tone.name());
        }
        assertEquals(List.of(new MenuPainter.Part("$5 each", UiPalette.GOLD)), MenuPainter.priceParts("$5 each"));
        assertEquals(List.of(new MenuPainter.Part("Free", UiPalette.TEXT)), MenuPainter.priceParts("Free"));
        assertEquals(List.of(new MenuPainter.Part("50 XP", UiPalette.TEXT)), MenuPainter.priceParts("50 XP"));
        assertEquals(List.of(new MenuPainter.Part("50 XP + ", UiPalette.TEXT), new MenuPainter.Part("$10", UiPalette.GOLD)),
                MenuPainter.priceParts("50 XP + $10"));
    }

    @Test
    void statusesHaveTheirOwnTone() {
        assertEquals(MenuPainter.Tone.ACTIVE, tone("Tracked"));
        assertEquals(MenuPainter.Tone.GOOD, tone("Completed"));
        assertEquals(MenuPainter.Tone.BAD, tone("Stock: 0"));
        for (String neutral : List.of("Not claimed yet", "Ready in 4m 10s", "Expires in 2d", "Tomorrow", "Upcoming", "Featured", "Featured until 10:00")) {
            assertEquals(MenuPainter.Tone.IDLE, tone(neutral), neutral);
        }
    }

    @Test
    void gaugesAreCyanUntilTheyAreFull() {
        for (MenuKind kind : MenuKind.values()) {
            assertEquals(UiPalette.CYAN, MenuPainter.gaugeColor(kind, 0), kind.name());
            assertEquals(UiPalette.CYAN, MenuPainter.gaugeColor(kind, 0.99), kind.name());
            assertEquals(kind == MenuKind.LIMITS ? UiPalette.RED : UiPalette.GREEN, MenuPainter.gaugeColor(kind, 1), kind.name());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            0 / 2500  | Medium
            0/2500    | Hard
            0 / 2,500 | Expert
            0/2,500   | Hard
            """)
    void challengesKeepTheirProgressRewardsTierAndUnknownLore(String progress, String tier) {
        MenuPainter.Details details = MenuPainter.Details.parse(String.join("\n", progress, ".......... 0%",
                "Reward: 1,250 XP", "Reward: $7,500.00", UNKNOWN, "Click to track", "Tier: " + tier));
        assertEquals(List.of(new MenuPainter.Gauge("Progress", progress.replace(" ", ""), 0, 2500)), details.gauges());
        assertEquals("1,250 XP + $7,500.00", details.price());
        assertEquals("Track", details.action());
        assertEquals(tier, details.value("Tier: "));
        assertEquals(List.of(UNKNOWN, "Tier: " + tier), details.notes());
        assertNull(details.status());
    }

    @Test
    void groupedAmountsLeaveOtherLoreAlone() {
        assertEquals(List.of(new MenuPainter.Gauge("You", "3/10", 3, 10)), MenuPainter.Details.parse("You: 3/10").gauges());
        assertEquals(List.of(new MenuPainter.Gauge("XP to level 5", "1,250/2,500", 1250, 2500)),
                MenuPainter.Details.parse("1,250 / 2,500 XP to level 5").gauges());
        for (String note : List.of("100 / 64 / -2500", "100 / 64 / 2,500", "100 / 2,500 / 64", "12,5 / 100", "Rerolls: 1 / 2,500")) {
            MenuPainter.Details details = MenuPainter.Details.parse(note);
            assertEquals(List.of(), details.gauges(), note);
            assertEquals(List.of(note), details.notes());
        }
        assertEquals("$1,250 each", MenuPainter.Details.parse("Price: $1,250 each").price());
    }

    @Test
    void theChallengeCardAddsTheTierOnlyWhereItFits() throws Exception {
        assertEquals(List.of("1,250/2,500", "Mine stone", "1,250 XP + ", "$7,500.00", " · Hard"),
                drawChallenge(200, "Mine stone", "Click to track").texts);
        assertEquals(List.of("1,250/2,500", "Mine stone", "Tracked", "1,250 XP + ", "$7,500.00"),
                drawChallenge(200, "Mine stone", "Tracked - click to stop").texts);
    }

    @ParameterizedTest
    @ValueSource(ints = {100, 140, 200})
    void aLongChallengeStaysInsideItsCard(int width) throws Exception {
        Canvas canvas = drawChallenge(width, "Mine 2,500 blocks of deepslate", "Tracked - click to stop");
        assertEquals(width < 200 ? "50%" : "1,250/2,500", canvas.texts.getFirst());
        Rect card = new Rect(10, 20, width, 44);
        for (Rect drawn : canvas.drawn) {
            assertEquals(drawn, drawn.width() == 0 || drawn.height() == 0 ? drawn : drawn.intersect(card));
        }
    }

    @Test
    void shopTogglesHaveAShortName() {
        assertEquals(List.of("Favorites only", "Favorites"), MenuPainter.toggleLabels("Favorites only"));
        assertEquals(List.of("Featured only", "Featured"), MenuPainter.toggleLabels("Featured only"));
        assertEquals(List.of("Own trail"), MenuPainter.toggleLabels("Own trail"));
    }

    @Test
    void buttonsAreWords() {
        assertEquals("← Back", MenuLabels.button("Back", List.of()).getFirst());
        assertEquals("‹ Prev", MenuLabels.button("Previous page", List.of("Page 1 / 3")).getFirst());
        assertEquals("Next ›", MenuLabels.button("Next page", List.of("Page 3 / 3")).getFirst());
        assertEquals("✕ Close", MenuLabels.button("Close", List.of()).getFirst());
        assertEquals("Page 2 / 5", MenuLabels.button("Page 2 of 5", List.of()).getFirst());
        assertEquals("Page 2 / 5", MenuLabels.button("Block limits", List.of("Page 2 of 5")).getFirst());
        assertEquals(List.of("Sort: Newest", "Newest"), MenuLabels.button("Sort: Newest", List.of()));
        assertEquals(new MenuLabels.Toggle("Own trail", true), MenuLabels.Toggle.parse("Own trail: on"));
        assertNull(MenuLabels.Toggle.parse("Mod: All"));
    }

    private static Canvas drawChallenge(int width, String name, String action) throws Exception {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Canvas canvas = (Canvas) ((Unsafe) field.get(null)).allocateInstance(Canvas.class);
        canvas.drawn = new ArrayList<>();
        canvas.texts = new ArrayList<>();
        FontSet glyphs = new Glyphs();
        MenuPainter.draw(canvas, new Font(location -> glyphs, false), MenuKind.LEVELING,
                card(21, name, "1,250 / 2,500", "|||||..... 50%", "Reward: 1,250 XP", "Reward: $7,500.00", UNKNOWN, action, "Tier: Hard"),
                new MenuLayout.Cell(21, 10, 20, width, 44), null, false);
        return canvas;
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

    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, ResourceLocation.withDefaultNamespace("default"));
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph();
        }
    }

    // Made without its constructor, which needs a running client.
    private static final class Canvas extends GuiGraphics {
        private List<Rect> drawn;
        private List<String> texts;

        private Canvas() {
            super(null, null);
        }

        @Override
        public void fill(int minX, int minY, int maxX, int maxY, int color) {
            drawn.add(new Rect(minX, minY, maxX - minX, maxY - minY));
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            drawn.add(new Rect(x, y, font.width(text), 8));
            texts.add(text);
            return 0;
        }
    }
}
