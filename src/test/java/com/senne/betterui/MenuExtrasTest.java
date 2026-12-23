package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MenuExtrasTest {
    private static final MenuLayout.Cell CARD = new MenuLayout.Cell(12, 100, 60, 200, 44);

    private static MenuEntry card(int slot, String name, String... lore) {
        return new MenuEntry(slot, name, String.join("\n", lore), MenuKind.Role.CARD);
    }

    private static MenuEntry challenge(int slot) {
        return card(slot, "Mine 64 stone", "3 / 64", "|||....... 4%", "Reward: 50 XP", "Click to track");
    }

    private static MenuEntry reroll(int slot, String cost, String action) {
        return card(slot, "Reroll: Mine 64 stone", "Cost: " + cost, "Progress on this challenge is lost", action);
    }

    private static MenuEntry freeReroll(int slot) {
        return reroll(slot, "free (daily free reroll)", "Click to reroll");
    }

    @ParameterizedTest
    @ValueSource(ints = {9, 12, 17, 27, 31, 35})
    void rerollBelongsToTheChallengeAboveIt(int slot) {
        List<MenuEntry> entries = List.of(freeReroll(slot + 9), challenge(slot));
        assertEquals(slot + 9, MenuExtras.rerollSlot(entries, slot));
        assertEquals(-1, MenuExtras.rerollSlot(entries, slot + 1));
        assertEquals(-1, MenuExtras.rerollSlot(entries, slot + 9));
    }

    @Test
    void onlyARealOfferIsPaired() {
        MenuEntry bonus = card(30, "Bonus: Catch fish", "0 / 5", "Reward: 90 XP", "Click to open daily challenges");
        assertEquals(-1, MenuExtras.rerollSlot(List.of(challenge(21), bonus), 21));
        assertEquals(-1, MenuExtras.rerollSlot(List.of(challenge(12)), 12));
        assertEquals(-1, MenuExtras.rerollSlot(List.of(freeReroll(21)), 12));
        assertEquals(-1, MenuExtras.rerollSlot(List.of(card(12, "Stone", "Price: $5 each", "Click to view"),
                card(21, "Reroll", "Price: $5 each", "Click to view")), 12));
        assertEquals(21, MenuExtras.rerollSlot(List.of(challenge(12), reroll(21, "$50.00", "Click again to confirm")), 12));
    }

    @Test
    void exhaustedRerollIsPairedButCannotBeClicked() {
        List<MenuEntry> entries = List.of(challenge(12), card(21, "No rerolls left"));
        assertEquals(21, MenuExtras.rerollSlot(entries, 12));
        assertNull(MenuExtras.rerollButton(entries, CARD));
        assertEquals(MenuExtras.STRIP, MenuExtras.reserved(MenuKind.LEVELING, entries, CARD));
        for (int x = CARD.x(); x < CARD.x() + CARD.width(); x++) {
            for (int y = CARD.y(); y < CARD.y() + CARD.height(); y++) {
                assertEquals(-1, MenuExtras.inlineSlot(entries, CARD, x, y));
            }
        }
    }

    @Test
    void onlyAnInertPlaceholderCountsAsExhausted() {
        assertEquals(-1, MenuExtras.rerollSlot(List.of(card(21, "No rerolls left")), 12));
        assertEquals(-1, MenuExtras.rerollSlot(List.of(card(12, "Stone", "Price: $5 each"), card(21, "No rerolls left")), 12));
        assertEquals(-1, MenuExtras.rerollSlot(List.of(challenge(12), card(21, "No rerolls left", "Click to view")), 12));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Daily Challenges", "Today"})
    void exhaustedRerollGetsNoCard(String title) {
        List<MenuEntry> entries = List.of(challenge(20), challenge(24), card(29, "No rerolls left"), card(33, "No rerolls left"));
        List<Integer> slots = MenuLayout.compute(title, MenuKind.LEVELING, 480, 270, entries, "", 0).cells().stream()
                .map(MenuLayout.Cell::slot).toList();
        assertEquals(List.of(20, 24), slots);
    }

    @ParameterizedTest
    @CsvSource({
            "216, 89, 21",
            "295.9, 101.9, 21",
            "215.9, 95, -1",
            "296, 95, -1",
            "250, 88.9, -1",
            "250, 102, -1",
            "110, 65, -1"
    })
    void onlyTheButtonIsHit(double x, double y, int slot) {
        assertEquals(slot, MenuExtras.inlineSlot(List.of(challenge(12), freeReroll(21)), CARD, x, y));
    }

    @ParameterizedTest
    @CsvSource({"48, 30", "88, 36", "200, 44", "372, 60"})
    void buttonStaysInTheReservedStrip(int width, int height) {
        List<MenuEntry> entries = List.of(challenge(12), freeReroll(21));
        MenuLayout.Cell cell = new MenuLayout.Cell(12, 7, 9, width, height);
        MenuLayout.Cell button = MenuExtras.rerollButton(entries, cell);
        assertNotNull(button);
        assertTrue(button.x() > cell.x() + 2 && button.x() + button.width() < cell.x() + width);
        assertTrue(button.y() >= cell.y() + height - MenuExtras.STRIP && button.y() + button.height() < cell.y() + height);
        assertEquals(MenuExtras.STRIP, MenuExtras.reserved(MenuKind.LEVELING, entries, cell));
    }

    @Test
    void nothingIsReservedWithoutAnExtra() {
        List<MenuEntry> entries = List.of(challenge(12), freeReroll(21));
        assertEquals(0, MenuExtras.reserved(MenuKind.LEVELING, List.of(challenge(12)), CARD));
        assertEquals(0, MenuExtras.reserved(MenuKind.SHOP, entries, CARD));
        MenuLayout.Cell small = new MenuLayout.Cell(12, 0, 0, 200, 29);
        assertEquals(0, MenuExtras.reserved(MenuKind.LEVELING, entries, small));
        assertEquals(-1, MenuExtras.inlineSlot(entries, small, 190, 20));
    }

    @Test
    void buttonNamesThePriceAndAsksForConfirmation() {
        assertEquals(List.of("Reroll (Free)", "Reroll"), MenuExtras.rerollLabels(freeReroll(21)));
        assertEquals(List.of("Reroll (Free)", "Reroll"), MenuExtras.rerollLabels(reroll(21, "free", "Click to reroll")));
        assertEquals("Reroll ($50.00)", MenuExtras.rerollLabels(reroll(21, "$50.00", "Click to reroll")).getFirst());
        assertEquals("Confirm ($50.00)", MenuExtras.rerollLabels(reroll(21, "$50.00", "Click again to confirm")).getFirst());
    }
}
