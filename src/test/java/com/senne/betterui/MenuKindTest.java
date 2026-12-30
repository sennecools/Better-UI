package com.senne.betterui;

import com.senne.betterui.MenuKind.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class MenuKindTest {
    private static final Map<String, Set<Integer>> SIZES = Map.of("Daily Rewards", Set.of(3, 4, 6), "Sell an item", Set.of(4, 6));

    // Every slot the server can write a real icon to: title | rows | kind | cards | sidebar | controls.
    @ParameterizedTest(name = "{0} ({1} rows)")
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "Marketplace        | 6 | SHOP     | 0-35                    | 36-44 47 49 51 | 45 46 53",
            "Choose a variant   | 6 | SHOP     | 0-35                    | 49             | 45 46 53",
            "Shops              | 6 | SHOP     | 0-44                    | -              | 45 49 53",
            "Categories         | 3 | SHOP     | 0-10 13                 | -              | 22",
            "Listing            | 4 | SHOP     | 4 10-13 18 19-23        | 30 31 35       | 27",
            "Buy orders         | 6 | SHOP     | 0-44                    | 47             | 45 49 51 53",
            "New buy order      | 4 | SHOP     | 4 10-12 14 18 20 24     | -              | 27 31",
            "Sell to buy order  | 3 | SHOP     | 4 10-14                 | -              | 22",
            "My shop            | 6 | SHOP     | 0-35                    | 40 50-52       | 45-48 53",
            "Manage listing     | 4 | SHOP     | 4 10-14 16 18 19-23 25  | -              | 27 31 34",
            "Sell an item       | 4 | SHOP     | 4 10-14 18 20 24        | -              | 27 31",
            "Sell an item       | 6 | SHOP     | 4 10 11 13 15 16 20 22 24 28 29 31 33-35 40 | - | 45 49",
            "Admin shops        | 6 | SHOP     | 0-44                    | -              | 45 49 51 53",
            "Admin shop         | 6 | SHOP     | 0-44                    | 51             | 45 47 49 53",
            "New admin listing  | 5 | SHOP     | 4 19 21 22 23 25 31     | -              | 36 40",
            "Edit admin listing | 5 | SHOP     | 4 19 21 22 23 25 31     | -              | 36 40 44",
            "Confirm purchase   | 3 | SHOP     | 13                      | -              | 11 15",
            "Confirm sale       | 3 | SHOP     | 13                      | -              | 11 15",
            "Remove listing?    | 3 | SHOP     | 13                      | -              | 11 15",
            "Feature listing?   | 3 | SHOP     | 13                      | -              | 11 15",
            "Buy a slot?        | 3 | SHOP     | 13                      | -              | 11 15",
            "Cancel buy order?  | 3 | SHOP     | 13                      | -              | 11 15",
            "Accept request?    | 3 | SHOP     | 13                      | -              | 11 15",
            "Trade              | 6 | SHOP     | 1 7 9-11 15-20 24-29 33-35 | 0 8 12-14 21-23 30-32 | 48-50",
            "Confirm trade      | 6 | SHOP     | 1 7 9-11 15-20 24-29 33-35 | 0 8 12-14 21-23 30-32 | 45 49 50",
            "Economy Menu       | 3 | ECONOMY  | 10-14 16                | 4              | 22",
            "Inbox              | 6 | ECONOMY  | 0-44                    | 46             | 45 49 51 53",
            "Coinflip Lobby     | 6 | ECONOMY  | 0-44                    | -              | 45 48-50 53",
            "New Coinflip       | 3 | ECONOMY  | 10 12-16                | 4              | 18 22",
            "Accept Coinflip?   | 3 | ECONOMY  | 13                      | -              | 11 15",
            "Coinflip           | 3 | ECONOMY  | 2 6 11 13 15 20 24      | -              | 22",
            "Games              | 6 | ECONOMY  | 20 22 24                | 4              | 45 53",
            "Play Connect four  | 6 | ECONOMY  | 9-36 38-42              | 4              | 45 48 50 53",
            "Pig race           | 6 | ECONOMY  | 0-35                    | 36 40 44       | 45-53",
            "Connect four       | 6 | ECONOMY  | 1-7 10-16 19-25 28-34 37-43 46-52 | 0 8 9 17 18 26 36 44 | 45 53",
            "Daily Rewards      | 3 | DAILY    | 4 10-16                 | 8              | 0",
            "Daily Rewards      | 4 | DAILY    | 4 10-16 19-25           | 8              | 0",
            "Daily Rewards      | 6 | DAILY    | 4 10-16 19-25 28-34 37-43 46 47 | 8      | 0",
            "Level              | 3 | LEVELING | 11 13 15 22             | 4 20 24        | -",
            "Today              | 5 | LEVELING | 10 12 14 16 18-35       | -              | 0 4 40",
            "Daily Challenges   | 5 | LEVELING | 9-44                    | 4              | 0",
            "Wardrobe           | 6 | LEVELING | 9-44                    | 0-8 47-51      | 45 46 53",
            "RTP Hub            | 6 | RTP      | 0-44                    | 52             | 45 46 48-50 53",
            "Block limits       | 6 | LIMITS   | 0-44                    | 46             | 45 48-50 52 53"
    })
    void classifiesEveryViewAndSlot(String title, int rows, MenuKind kind, String cards, String sidebar,
                                    String controls) {
        assertSame(kind, MenuKind.detect(title, rows));
        Role[] expected = new Role[rows * 9];
        Arrays.fill(expected, Role.HIDDEN);
        slots(cards).forEach(slot -> expected[slot] = Role.CARD);
        slots(sidebar).forEach(slot -> expected[slot] = Role.SIDEBAR);
        slots(controls).forEach(slot -> expected[slot] = Role.CONTROL);
        assertEquals(List.of(expected),
                IntStream.range(0, rows * 9).mapToObj(slot -> kind.role(title, rows, slot)).toList());

        for (int other = 0; other <= 7; other++) {
            boolean known = SIZES.getOrDefault(title, Set.of(rows)).contains(other);
            assertSame(known ? kind : MenuKind.GENERIC, MenuKind.detect(title, other), other + " rows");
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "-, 3", "'', 3", "' ', 6", "Chest, 3", "Large Chest, 6", "Barrel, 3", "Ender Chest, 3",
            "Shulker Box, 3", "Senne's Shop, 6", "My shop chest, 6", "Old Marketplace, 6", "Levels, 3",
            "marketplace, 6", "MY SHOP, 6", "' Inbox', 6", "'Inbox ', 6", "Search, 3", "Search destinations, 3",
            "Shop name, 3", "Stake amount, 3", "Better UI, 6", "trade, 6", "'Trade ', 6", "Your coins, 3", "games, 6", "'Pig race ', 6"
    })
    void leavesOtherContainersGeneric(String title, int rows) {
        assertSame(MenuKind.GENERIC, MenuKind.detect(title, rows));
        for (int slot = 0; slot < rows * 9; slot++) {
            assertSame(Role.CARD, MenuKind.GENERIC.role(title, rows, slot));
        }
    }

    @ParameterizedTest
    @EnumSource(MenuKind.class)
    void hidesSlotsOutsideTheTopContainer(MenuKind kind) {
        for (int slot : new int[]{Integer.MIN_VALUE, -999, -1, 54, 89, Integer.MAX_VALUE}) {
            assertSame(Role.HIDDEN, kind.role("Marketplace", 6, slot));
        }
        assertSame(Role.HIDDEN, kind.role("Chest", 3, 27));
        assertSame(Role.HIDDEN, kind.role("Chest", 0, 0));
    }

    @Test
    void keepsItemsVisibleWhenTheViewBelongsToAnotherKind() {
        assertSame(Role.HIDDEN, MenuKind.SHOP.role("Marketplace", 6, 48));
        assertSame(Role.CARD, MenuKind.ECONOMY.role("Marketplace", 6, 48));
        assertSame(Role.CARD, MenuKind.SHOP.role("Marketplace", 5, 40));
    }

    @ParameterizedTest
    @CsvSource({"2, 20", "6, 24"})
    void showsBothCoinflipWinnerPanes(int top, int bottom) {
        assertSame(Role.CARD, MenuKind.ECONOMY.role("Coinflip", 3, top));
        assertSame(Role.CARD, MenuKind.ECONOMY.role("Coinflip", 3, bottom));
    }

    @Test
    void detectsAPlayerShopByItsToolbar() {
        Map<Integer, String> shop = shop();
        assertTrue(MenuKind.detectShop(6, shop::get));

        shop.putAll(Map.of(0, "Diamond", 38, "Sort: Price low", 40, "Favorites only: on", 41, "Featured only: on",
                43, "Admin shops", 44, "Remove from favorites", 45, "Previous page", 53, "Next page"));
        assertTrue(MenuKind.detectShop(6, shop::get));
        shop.keySet().forEach(slot -> assertTrue(
                MenuKind.SHOP.role("Marketplace", 6, slot) != Role.HIDDEN, "slot " + slot));
    }

    @Test
    void waitsForEveryToolbarSlotBeforeDetectingAShop() {
        Map<Integer, String> arrived = new HashMap<>();
        assertFalse(MenuKind.detectShop(6, arrived::get));
        for (Map.Entry<Integer, String> slot : shop().entrySet()) {
            assertFalse(MenuKind.detectShop(6, arrived::get));
            arrived.put(slot.getKey(), slot.getValue());
        }
        assertTrue(MenuKind.detectShop(6, arrived::get));
    }

    @Test
    void rejectsAShopToolbarWithAnyWrongSlot() {
        for (int slot : shop().keySet()) {
            for (String wrong : new String[]{null, "", " ", "Chest", "Gray Stained Glass Pane", "Sort: ", "Balance: ",
                    "Favorites only: ", "Featured only: maybe"}) {
                Map<Integer, String> changed = shop();
                changed.put(slot, wrong);
                assertFalse(MenuKind.detectShop(6, changed::get), slot + "=" + wrong);
            }
        }
        Map<Integer, String> marketplace = shop();
        marketplace.put(44, null);
        marketplace.put(46, "Main menu");
        assertFalse(MenuKind.detectShop(6, marketplace::get));
    }

    @Test
    void neverReadsSlotsOfOtherChestSizes() {
        for (int rows : new int[]{-1, 0, 1, 2, 3, 4, 5, 7}) {
            assertFalse(MenuKind.detectShop(rows, slot -> fail("read slot " + slot)));
        }
    }

    private static Map<Integer, String> shop() {
        return new HashMap<>(Map.ofEntries(Map.entry(36, "Browse shops"), Map.entry(37, "Categories"),
                Map.entry(38, "Sort: Newest"), Map.entry(39, "Search"), Map.entry(40, "Favorites only: off"),
                Map.entry(41, "Featured only: off"), Map.entry(42, "Buy orders"), Map.entry(44, "Add to favorites"),
                Map.entry(46, "Back"), Map.entry(47, "Inbox"), Map.entry(49, "Balance: $1,250.00"),
                Map.entry(51, "My shop")));
    }

    private static IntStream slots(String ranges) {
        return ranges == null ? IntStream.empty() : Arrays.stream(ranges.split(" ")).flatMapToInt(range -> {
            String[] ends = range.split("-");
            return IntStream.rangeClosed(Integer.parseInt(ends[0]), Integer.parseInt(ends[ends.length - 1]));
        });
    }
}
