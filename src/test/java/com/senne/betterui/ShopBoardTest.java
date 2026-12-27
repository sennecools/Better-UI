package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopBoard.Grid;
import com.senne.betterui.ShopBoard.Kind;
import com.senne.betterui.ShopBoard.Tile;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ShopBoardTest {
    static final String STEAK = "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\nStock: 64\nSold: 0\nClick to manage";

    @ParameterizedTest
    @CsvSource({"0, 9", "5, 9", "8, 9", "9, 9", "5, 27", "27, 27", "35, 36", "0, 1"})
    void everyPlaceIsOneTileWithTheSlotTheServerOffers(int listings, int places) {
        ShopBoard board = ShopBoard.of(shop(listings, places, true));
        List<Integer> expected = new ArrayList<>(IntStream.range(0, listings).boxed().toList());
        if (listings < places) {
            expected.add(46);
            IntStream.range(listings + 1, places).forEach(expected::add);
        }
        expected.add(48);
        assertEquals(expected, slots(board));
        assertEquals(listings, count(board, Kind.LISTING));
        assertEquals(Math.max(0, places - listings - 1), count(board, Kind.FREE));
        assertEquals(places - listings, board.free());
        assertTrue(expected.stream().allMatch(board::offers));
        assertTrue(board.started());
    }

    @Test
    void sellingStaysPossibleWhenTheFreePlacesAreOnAnotherServerPage() {
        List<MenuEntry> entries = shop(38, 45, true);
        ShopBoard board = ShopBoard.of(entries);
        assertEquals(36, count(board, Kind.LISTING));
        assertEquals(List.of(46, 48), slots(board).subList(36, 38));
        assertEquals(38, board.used());
        assertEquals(7, board.free());
        assertTrue(board.offers(53));
        assertFalse(board.offers(45));
    }

    @Test
    void theLastServerPageStartsWithItsOwnSlots() {
        List<MenuEntry> entries = toolbar("Steve's Shop", 38, 45, true);
        IntStream.range(0, 2).forEach(slot -> entries.add(entry(slot, "Steak", STEAK)));
        IntStream.range(2, 9).forEach(slot -> entries.add(empty(slot)));
        entries.add(entry(45, "Previous page", ""));
        ShopBoard board = ShopBoard.of(entries);
        assertEquals(List.of(0, 1, 46, 3, 4, 5, 6, 7, 8, 48), slots(board));
        assertTrue(board.offers(45));
        assertFalse(board.offers(53));
    }

    @Test
    void aFullShopHasNothingToSellIn() {
        ShopBoard board = ShopBoard.of(shop(9, 9, false));
        assertEquals(IntStream.range(0, 9).boxed().toList(), slots(board));
        assertFalse(board.offers(46));
        assertFalse(board.offers(48));
        assertEquals(0, board.free());
    }

    @Test
    void moreListingsThanPlacesLeavesNoFreePlace() {
        ShopBoard board = ShopBoard.of(shop(10, 9, false));
        assertEquals(10, board.tiles().size());
        assertEquals(10, board.used());
        assertEquals(0, board.free());
    }

    @Test
    void withoutTheSellButtonTheFreePlacesKeepTheirOwnSlots() {
        List<MenuEntry> entries = shop(2, 5, true);
        entries.removeIf(entry -> entry.slot() == 46);
        assertEquals(List.of(0, 1, 2, 3, 4, 48), slots(ShopBoard.of(entries)));
    }

    @Test
    void theExtraPlaceHasThePriceOfTheServer() {
        assertEquals("1000 coins", ShopBoard.of(shop(5, 9, true)).tiles().getLast().price());
        List<MenuEntry> silent = shop(5, 9, true);
        silent.replaceAll(entry -> entry.slot() == 48 ? entry(48, "Buy an extra slot", "") : entry);
        assertEquals("", ShopBoard.of(silent).tiles().getLast().price());
    }

    @Test
    void aMissingActionIsNotOffered() {
        for (int slot : new int[]{47, 50, 51, 52}) {
            List<MenuEntry> entries = shop(5, 9, true);
            assertTrue(ShopBoard.of(entries).offers(slot));
            entries.removeIf(entry -> entry.slot() == slot);
            assertFalse(ShopBoard.of(entries).offers(slot));
            entries.add(entry(slot, "Something else", ""));
            assertFalse(ShopBoard.of(entries).offers(slot));
        }
    }

    @Test
    void withoutAShopThereIsOneThingToDo() {
        ShopBoard board = ShopBoard.of(noShop("Open your shop"));
        assertEquals(List.of(new Tile(22, Kind.START, "Open your shop", null, "")), board.tiles());
        assertFalse(board.started());
        assertTrue(board.offers(22) && board.offers(51) && board.offers(52));
        assertFalse(board.offers(47) || board.offers(50));
    }

    @Test
    void nothingCanBePressedWhileTheShopOpens() {
        ShopBoard board = ShopBoard.of(noShop("Processing..."));
        assertEquals(Kind.WAIT, board.tiles().getFirst().kind());
        assertFalse(board.started() || board.offers(22));
    }

    @Test
    void otherContentsAreNotAShop() {
        assertNull(ShopBoard.of(List.of()));
        assertNull(ShopBoard.of(List.of(entry(27, "Economy unavailable", ""))));
        assertNull(ShopBoard.of(noShop("Steak")));
        // A player shop that is called "My shop" has its own buttons in these slots.
        assertNull(ShopBoard.of(List.of(entry(22, "Open your shop", STEAK), entry(40, "Favorites only: off", "Click to change"))));
    }

    @Test
    void olderServersCountSingleItems() {
        List<MenuEntry> entries = shop(0, 9, true);
        entries.set(0, entry(0, "Steak", "Price: 3 coins each\nStock: 64\nSold: 2\nFeatured\nClick to manage"));
        Tile tile = ShopBoard.of(entries).tiles().getFirst();
        assertEquals(1, tile.facts().terms().bundleSize());
        assertEquals("3 coins", tile.facts().terms().price());
        assertEquals(64, tile.facts().purchases());
        assertTrue(tile.facts().featured());
    }

    @Test
    void aListingWithUnreadableTermsStaysReachable() {
        List<MenuEntry> entries = shop(2, 3, true);
        entries.replaceAll(entry -> entry.slot() == 1 ? entry(1, "Empty slot", "Written by hand\nClick to manage") : entry);
        ShopBoard board = ShopBoard.of(entries);
        assertEquals(List.of(0, 1, 46, 48), slots(board));
        assertEquals(new Tile(1, Kind.LISTING, "Empty slot", null, ""), board.tiles().get(1));
    }

    @Test
    void formattingCodesAreNotPartOfTheName() {
        List<MenuEntry> entries = shop(1, 9, true);
        entries.replaceAll(entry -> entry.slot() == 40 ? entry(40, "§6Steve's Shop ", entry.lore()) : entry);
        assertEquals("Steve's Shop", ShopBoard.of(entries).name());
    }

    @ParameterizedTest
    @CsvSource({"660, 282, 10, 5, 2, true", "660, 282, 11, 4, 3, false", "660, 282, 24, 6, 4, false", "660, 282, 28, 6, 4, false",
            "524, 170, 4, 4, 1, true", "524, 170, 10, 5, 2, false", "364, 122, 10, 3, 2, false", "325, 114, 10, 3, 2, false",
            "244, 114, 10, 2, 2, false", "228, 94, 10, 2, 1, false"})
    void tilesAreFullWhenTheyAllFit(int width, int height, int tiles, int columns, int rows, boolean full) {
        Grid grid = Grid.of(new Rect(7, 11, width, height), tiles);
        assertEquals(List.of(columns, rows, full), List.of(grid.columns(), grid.rows(), grid.full()));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 5, 9, 10, 11, 17, 24, 27, 28, 38})
    void tilesKeepTheirSmallestSizeAndStayInTheRoom(int tiles) {
        for (Rect room : List.of(new Rect(7, 11, 660, 282), new Rect(7, 11, 524, 170), new Rect(7, 11, 364, 122),
                new Rect(7, 11, 325, 114), new Rect(7, 11, 244, 114), new Rect(7, 11, 228, 94))) {
            Grid grid = Grid.of(room, tiles);
            assertTrue(grid.perPage() > 0);
            for (int i = 0; i < grid.perPage(); i++) {
                Rect tile = grid.tile(i);
                assertEquals(tile, tile.intersect(room), tiles + " in " + room);
                assertTrue(tile.width() >= (grid.full() ? Grid.MIN_FULL_WIDTH : Grid.MIN_WIDTH), tile.toString());
                assertTrue(tile.height() >= (grid.full() ? Grid.MIN_FULL_HEIGHT : Grid.MIN_HEIGHT), tile.toString());
                for (int other = 0; other < i; other++) {
                    Rect overlap = tile.intersect(grid.tile(other));
                    assertTrue(overlap.width() == 0 || overlap.height() == 0);
                }
            }
        }
    }

    static List<MenuEntry> shop(int listings, int places, boolean more) {
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < Math.min(36, Math.max(listings, places)); slot++) {
            entries.add(slot < listings ? entry(slot, "Steak", STEAK) : empty(slot));
        }
        entries.addAll(toolbar("Steve's Shop", listings, places, more));
        if (Math.max(listings, places) > 36) {
            entries.add(entry(53, "Next page", ""));
        }
        return entries;
    }

    static List<MenuEntry> toolbar(String name, int used, int places, boolean more) {
        return new ArrayList<>(List.of(entry(40, name, "Slots used: " + used + "/" + places + "\nBalance: 883 coins"),
                used < places ? entry(46, "Sell an item", "") : entry(46, "All slots are in use", ""),
                entry(47, "Rename shop", ""),
                more ? entry(48, "Buy an extra slot", "Price: 1000 coins") : entry(48, "Maximum slots reached", ""),
                entry(50, "View as customer", ""), entry(51, "Inbox", ""), entry(52, "Marketplace", "")));
    }

    static List<MenuEntry> noShop(String button) {
        return List.of(entry(22, button, ""), entry(51, "Inbox", ""), entry(52, "Marketplace", ""));
    }

    static MenuEntry empty(int slot) {
        return entry(slot, "Empty slot", "Click to sell an item");
    }

    static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role(MyShopView.TITLE, 6, slot));
    }

    private static List<Integer> slots(ShopBoard board) {
        assertNotNull(board);
        return board.tiles().stream().map(Tile::slot).toList();
    }

    private static long count(ShopBoard board, Kind kind) {
        return board.tiles().stream().filter(tile -> tile.kind() == kind).count();
    }
}
