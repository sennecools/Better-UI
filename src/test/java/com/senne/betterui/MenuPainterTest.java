package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MenuPainterTest {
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
        assertEquals(new MenuPainter.Badge("Equipped", MenuPainter.Tone.GOOD, false, "Unequip"), badge("Equipped - click to unequip"));
        assertEquals("Equip", badge("Owned - click to equip").trailing());
        assertEquals(new MenuPainter.Badge("$50", MenuPainter.Tone.PRICE, false, "Buy"), badge("Price: $50", "Click to buy"));
        assertEquals("Confirm", badge("Price: $50", "Click again to confirm").trailing());
        assertEquals(new MenuPainter.Badge("Level 12", MenuPainter.Tone.BAD, true, "$50"), badge("Price: $50", "Requires level 12"));
        assertEquals(new MenuPainter.Badge("Level 9", MenuPainter.Tone.LEVEL, true, ""), badge("Unlocked by reaching level 9"));
        assertTrue(badge("Not for sale").locked());
        assertEquals("Free", badge("Cost: free (daily free reroll)", "Click to reroll").text());
        assertNull(badge("3 / 10", "Reward: 50 XP", "Click to open daily challenges"));
    }

    @Test
    void onlyPricesAreGoldAndNoStatusIsOrange() {
        for (MenuPainter.Tone tone : MenuPainter.Tone.values()) {
            assertEquals(tone == MenuPainter.Tone.PRICE, tone.color == UiPalette.GOLD, tone.name());
            assertFalse(tone.color == UiPalette.ORANGE, tone.name());
        }
        assertEquals(List.of(UiPalette.VIOLET), MenuPainter.rewardColors("50 XP"));
        assertEquals(List.of(UiPalette.VIOLET, UiPalette.GOLD), MenuPainter.rewardColors("50 XP + $10"));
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
    void gaugesShowProgressOrHowCloseTheCapIs() {
        assertEquals(UiPalette.GREEN, MenuPainter.gaugeColor(MenuKind.LIMITS, 0.5));
        assertEquals(UiPalette.ORANGE, MenuPainter.gaugeColor(MenuKind.LIMITS, 0.75));
        assertEquals(UiPalette.RED, MenuPainter.gaugeColor(MenuKind.LIMITS, 1));
        assertEquals(UiPalette.VIOLET, MenuPainter.gaugeColor(MenuKind.LEVELING, 0.5));
        assertEquals(UiPalette.CYAN, MenuPainter.gaugeColor(MenuKind.SHOP, 0.5));
        assertEquals(UiPalette.GREEN, MenuPainter.gaugeColor(MenuKind.LEVELING, 1));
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
}
