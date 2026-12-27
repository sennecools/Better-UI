package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.StockDesk.Amount;
import com.senne.betterui.StockDesk.Feature;
import com.senne.betterui.StockDesk.Pockets;
import com.senne.betterui.StockDesk.Way;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class StockDeskTest {
    private static final ZoneId BRUSSELS = ZoneId.of("Europe/Brussels");
    private static final int[] PRESETS = {1, 16, 64};
    private static final String OLD_ADD = "Not enough with you, or your shop is full";
    private static final String NOT_NOW = "Not possible right now";
    private static final String OUTDATED = "Go back and open this again";

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void readsAListingOfTheCurrentServer() {
        StockDesk desk = desk(current(64, 40, 1000, 16));

        assertEquals("Steak", desk.item().name());
        assertEquals(List.of(64L, 4L, 16L),
                List.of(desk.item().stock(), desk.item().purchases(), desk.item().terms().bundleSize()));
        assertTrue(desk.canPrice() && desk.canBundle() && desk.back() && desk.remove());
        assertFalse(desk.processing());
        assertEquals(new Feature(25, false, "500 coins", "Put on top for a day", ""), desk.feature());
        assertOffers(desk, Way.TAKE, List.of(19, 20, 21, 22, 23), List.of(1L, 16L, 64L, 64L, 64L));
        assertOffers(desk, Way.ADD, List.of(10, 11, -1, 13, 14), List.of(1L, 16L, 64L, 40L, 40L));
        assertEquals("You have only 40", desk.reason(Way.ADD, Amount.SIXTY_FOUR, 40));
        assertEquals("", desk.reason(Way.ADD, Amount.SIXTEEN, 40));
        assertEquals("", desk.reason(Way.TAKE, Amount.TYPED, 40));
        assertEquals(Amount.SIXTEEN, desk.firstChoice());
    }

    @Test
    void namesTheReasonsOfTheCurrentServer() {
        StockDesk empty = desk(current(0, 0, 1000, 16));
        assertOffers(empty, Way.TAKE, List.of(-1, -1, -1, -1, -1), List.of(1L, 16L, 64L, 0L, -1L));
        assertOffers(empty, Way.ADD, List.of(-1, -1, -1, -1, -1), List.of(1L, 16L, 64L, 0L, -1L));
        for (Amount amount : Amount.values()) {
            assertEquals("None in stock", empty.reason(Way.TAKE, amount, 0), amount.name());
            assertEquals("You have none", empty.reason(Way.ADD, amount, 0), amount.name());
        }
        assertEquals(Amount.ONE, empty.firstChoice());

        StockDesk few = desk(current(5, 200, 13, 16));
        assertEquals("Only 5 in stock", few.reason(Way.TAKE, Amount.SIXTEEN, 200));
        assertEquals("Room for only 8 more", few.reason(Way.ADD, Amount.SIXTEEN, 200));
        assertEquals(8, few.count(Way.ADD, Amount.ALL));
        assertEquals(Amount.ALL, few.firstChoice());

        StockDesk full = desk(current(64, 200, 64, 16));
        for (Amount amount : Amount.values()) {
            assertEquals("The listing is full", full.reason(Way.ADD, amount, 200), amount.name());
        }
    }

    @Test
    void readsAListingOfAnOlderServer() {
        StockDesk desk = desk(old(20, 5, 1000));

        assertTrue(desk.canPrice() && desk.back() && desk.remove());
        assertFalse(desk.canBundle());
        assertFalse(desk.item().terms().marked());
        assertEquals(List.of(1L, 20L), List.of(desk.item().terms().bundleSize(), desk.item().purchases()));
        assertEquals("Put on top for a day", desk.feature().title());
        assertOffers(desk, Way.TAKE, List.of(19, 20, -1, 22, 23), List.of(1L, 16L, 64L, 20L, -1L));
        assertOffers(desk, Way.ADD, List.of(10, -1, -1, 13, 14), List.of(1L, 16L, 64L, 5L, -1L));
        assertEquals("Only 20 in your shop", desk.reason(Way.TAKE, Amount.SIXTY_FOUR, 5));
        assertEquals(OLD_ADD, desk.reason(Way.ADD, Amount.SIXTEEN, 5));
    }

    @Test
    void anOlderServerWithNothingLeftGivesZeroAndNotUnknown() {
        StockDesk desk = desk(old(0, 0, 1000));

        assertOffers(desk, Way.TAKE, List.of(-1, -1, -1, -1, -1), List.of(1L, 16L, 64L, 0L, -1L));
        for (Amount amount : Amount.values()) {
            assertEquals("Nothing in your shop", desk.reason(Way.TAKE, amount, 0), amount.name());
            assertEquals(OLD_ADD, desk.reason(Way.ADD, amount, 0), amount.name());
        }
    }

    @Test
    void stockWithoutANumberIsUnknownAndNotEmpty() {
        Map<Integer, MenuEntry> old = old(0, 0, 1000);
        put(old, 4, "Steak", "Price: 3 coins each", "Stock: Unlimited", "Sold: 0");
        StockDesk desk = desk(old);

        assertEquals(-1, desk.item().stock());
        assertEquals(NOT_NOW, desk.reason(Way.TAKE, Amount.SIXTEEN, 0));
        assertEquals(NOT_NOW, desk.reason(Way.TAKE, Amount.ALL, 0));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void everyMissingButtonIsNotOffered(boolean currentServer) {
        for (Way way : Way.values()) {
            for (Amount amount : Amount.values()) {
                Map<Integer, MenuEntry> menu = menu(currentServer);
                int slot = desk(menu).slot(way, amount);
                assertEquals((way == Way.ADD ? 10 : 19) + amount.ordinal(), slot);
                menu.remove(slot);
                StockDesk desk = desk(menu);

                assertEquals(-1, desk.slot(way, amount));
                assertEquals(-1, desk.count(way, amount));
                assertEquals(NOT_NOW, desk.reason(way, amount, 200));
                assertOthersOffered(desk, way, amount);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void everyRefusedButtonIsNotOffered(boolean currentServer) {
        for (Way way : Way.values()) {
            for (Amount amount : Amount.values()) {
                Map<Integer, MenuEntry> menu = menu(currentServer);
                int slot = desk(menu).slot(way, amount);
                String name = menu.get(slot).name();
                if (currentServer) {
                    put(menu, slot, name, "Unavailable: the shop is closed");
                } else {
                    put(menu, slot, name + " unavailable");
                }
                StockDesk desk = desk(menu);

                assertEquals(-1, desk.slot(way, amount));
                assertFalse(desk.reason(way, amount, 200).isEmpty());
                if (currentServer) {
                    assertEquals("The shop is closed", desk.reason(way, amount, 200));
                }
                assertOthersOffered(desk, way, amount);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "20, Withdraw 32 items",
            "20, Withdraw 160 items",
            "20, Withdraw 16 stacks",
            "20, Withdraw 1 item",
            "20, Restock 16 items",
            "20, Withdraw all (64)",
            "20, Buy 16 items",
            "20, 16 items",
            "11, Withdraw 16 items",
            "11, Restock 64 items",
            "22, Withdraw all (many)",
            "22, Withdraw 64 items",
            "23, Withdraw 16 items",
            "14, Restock all (40)"
    })
    void aButtonWithAnotherNameOrNumberIsMissing(int slot, String name) {
        Map<Integer, MenuEntry> menu = menu(true);
        put(menu, slot, name);
        Way way = slot >= 19 ? Way.TAKE : Way.ADD;
        Amount amount = Amount.values()[slot - (way == Way.TAKE ? 19 : 10)];

        assertEquals(-1, desk(menu).slot(way, amount));
        assertEquals(-1, desk(menu).count(way, amount));
        assertFalse(desk(menu).reason(way, amount, 200).isEmpty());
    }

    @Test
    void anAllWithoutANumberIsPossibleButUncounted() {
        Map<Integer, MenuEntry> menu = menu(true);
        put(menu, 22, "Withdraw all", "Items go to /inbox");

        assertEquals(22, desk(menu).slot(Way.TAKE, Amount.ALL));
        assertEquals(-1, desk(menu).count(Way.TAKE, Amount.ALL));
    }

    @Test
    void nothingCanBeMovedWhileTheServerIsBusy() {
        Map<Integer, MenuEntry> menu = menu(true);
        put(menu, 31, "Processing...");
        StockDesk desk = desk(menu);

        assertTrue(desk.processing());
        for (Way way : Way.values()) {
            for (Amount amount : Amount.values()) {
                assertEquals(-1, desk.slot(way, amount));
                assertEquals("Processing...", desk.reason(way, amount, 200));
            }
        }
        assertEquals(64, desk.count(Way.TAKE, Amount.SIXTY_FOUR));
        assertEquals(Amount.SIXTEEN, desk.firstChoice());
        assertTrue(desk.canPrice() && desk.canBundle() && desk.remove());
    }

    @ParameterizedTest
    @CsvSource({
            "0, 0, You have none",
            "0, -1, You have none",
            "0, 3, Go back and open this again",
            "5, 5, You have only 5",
            "5, -1, You have only 5",
            "5, 30, Go back and open this again",
            "5, 2, Go back and open this again"
    })
    void aReasonThatNoLongerFitsAsksToOpenTheMenuAgain(int server, long held, String reason) {
        StockDesk desk = desk(current(64, server, 1000, 16));

        assertEquals(reason, desk.reason(Way.ADD, Amount.SIXTEEN, held));
        assertEquals(-1, desk.slot(Way.ADD, Amount.SIXTEEN));
    }

    @Test
    void whatThePlayerHoldsDoesNotChangeOtherReasons() {
        assertEquals("The listing is full", desk(current(64, 5, 64, 16)).reason(Way.ADD, Amount.ONE, 30));
        assertEquals("Only 5 in stock", desk(current(5, 0, 64, 16)).reason(Way.TAKE, Amount.SIXTEEN, 30));
        assertEquals(OLD_ADD, desk(old(64, 0, 64)).reason(Way.ADD, Amount.SIXTEEN, 30));
        assertEquals("", desk(current(5, 40, 64, 16)).reason(Way.ADD, Amount.SIXTEEN, 3));
    }

    @Test
    void theOtherButtonsCountOnlyWithTheirOwnNameAndWithoutARefusal() {
        for (int slot : List.of(16, 18, 27, 34)) {
            Map<Integer, MenuEntry> missing = menu(true);
            String name = missing.remove(slot).name();
            assertOnlyOff(slot, desk(missing));

            Map<Integer, MenuEntry> renamed = menu(true);
            put(renamed, slot, name + " later");
            assertOnlyOff(slot, desk(renamed));

            Map<Integer, MenuEntry> refused = menu(true);
            put(refused, slot, name, "Unavailable: the shop is closed");
            assertOnlyOff(slot, desk(refused));
        }
    }

    @Test
    void anotherNumberOfItemsPerPurchaseGivesNoPencil() {
        Map<Integer, MenuEntry> menu = menu(true);
        put(menu, 18, "Items per purchase: 8");

        assertFalse(desk(menu).canBundle());
        assertTrue(desk(current(64, 200, 1000, 1)).canBundle());
    }

    @Test
    void otherContentsAreNoListing() {
        Map<Integer, MenuEntry> missing = menu(true);
        missing.remove(4);
        assertNull(StockDesk.of(List.copyOf(missing.values())));

        Map<Integer, MenuEntry> gone = new TreeMap<>();
        put(gone, 4, "No longer available");
        put(gone, 27, "Back");
        assertNull(StockDesk.of(List.copyOf(gone.values())));
        assertNull(StockDesk.of(List.of()));
        assertNotNull(StockDesk.of(List.copyOf(menu(true).values())));
    }

    @ParameterizedTest
    @CsvSource({
            "24h 0m, a day",
            "48h 0m, 2 days",
            "168h 0m, 7 days",
            "1h 0m, 1 hour",
            "1h 30m, 1 hour 30 minutes",
            "36h 1m, 36 hours 1 minute",
            "30m 0s, 30 minutes",
            "0m 45s, 45 seconds",
            "2m 1s, 2 minutes 1 second",
            "0m 0s, 0m 0s",
            "3h 5s, 3h 5s",
            "a while, a while"
    })
    void spellsOutHowLongAListingStaysOnTop(String server, String shown) {
        assertEquals("Put on top for " + shown, feature("Feature listing", "Price: 500 coins", "Lasts " + server).title());
    }

    @Test
    void aFeatureThatIsNotOfferedHasNoSlot() {
        assertEquals(new Feature(-1, false, "500 coins", "Put on top", ""),
                feature("Feature listing", "Price: 500 coins", "Unavailable: the shop is closed"));
        assertNull(feature("Feature"));
        Map<Integer, MenuEntry> menu = menu(true);
        menu.remove(25);
        assertNull(desk(menu).feature());
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-28 18:00 UTC, 28 Dec 19:00",
            "2026-07-01 22:30 UTC, 2 Jul 00:30",
            "2026-13-28 18:00 UTC, 2026-13-28 18:00 UTC",
            "tomorrow, tomorrow"
    })
    void showsInLocalTimeUntilWhenAListingIsOnTop(String server, String shown) {
        assertEquals(new Feature(-1, true, "", "On top", shown), feature("Already featured", "Until " + server));
    }

    @Test
    void theItemsOwnLinesDoNotCountAsTheTerms() {
        Map<Integer, MenuEntry> menu = menu(true);
        put(menu, 4, "Steak", "Price: 1 coins each", "Stock: 9999", "Unavailable: never", "Featured until 2030-01-01 00:00 UTC",
                "Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: 64", "Sold: 0");
        StockDesk desk = desk(menu);

        assertEquals("20 coins", desk.item().terms().price());
        assertEquals(64, desk.item().stock());
        assertFalse(desk.item().featured());
        assertEquals(20, desk.slot(Way.TAKE, Amount.SIXTEEN));
    }

    @ParameterizedTest
    @CsvSource({
            "0, 0, 0, OUT",
            "5, 0, 5, OUT",
            "16, 1, 0, LOW",
            "47, 2, 15, LOW",
            "48, 3, 0, GOOD",
            "70, 4, 6, GOOD"
    })
    void countsThePurchasesInStock(long stock, long purchases, long rest, ShopFacts.Level level) {
        ShopFacts item = desk(current(stock, 0, 1000, 16)).item();

        assertEquals(List.of(purchases, rest), List.of(item.purchases(), item.rest()));
        assertEquals(level, item.level());
    }

    @Test
    void removesOnlyTheLinesOfTheServerFromTheItem() {
        ItemStack own = steak(1, "Grandma's recipe", "Price: 1 coins each", "Stock: 9999");
        own.set(DataComponents.CUSTOM_NAME, Component.literal("Dinner").withStyle(ChatFormatting.RED));
        own.set(DataComponents.REPAIR_COST, 3);
        ItemStack icon = icon(own, 16);
        ItemStack before = icon.copy();
        Pockets pockets = new Pockets();

        ItemStack item = pockets.item(stacks(icon));
        assertEquals(1, item.getCount());
        assertTrue(ItemStack.matches(own, item));
        assertTrue(ItemStack.matches(before, icon));
        assertTrue(ItemStack.matches(steak(1), new Pockets().item(stacks(icon(steak(1), 64)))));
    }

    @Test
    void keepsTheItemUntilTheSlotGetsAnotherStack() {
        ItemStack icon = icon(steak(1), 16);
        Pockets pockets = new Pockets();
        ItemStack item = pockets.item(stacks(icon));

        assertSame(item, pockets.item(stacks(icon)));
        assertNotSame(item, pockets.item(stacks(icon.copy())));
        assertTrue(pockets.item(stacks(new ItemStack(Items.APPLE))).is(Items.APPLE));
        assertTrue(pockets.item(slot -> ItemStack.EMPTY).isEmpty());
    }

    @Test
    void countsOnlyStacksWithTheSameComponents() {
        ItemStack named = steak(7);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Dinner"));
        Map<Integer, ItemStack> menu = new HashMap<>(Map.of(4, icon(steak(1), 16), 35, steak(50), 36, steak(64), 40, named,
                50, steak(9, "Old"), 60, new ItemStack(Items.APPLE, 5), 71, steak(3), 72, steak(50)));
        IntFunction<ItemStack> stacks = slot -> menu.getOrDefault(slot, ItemStack.EMPTY);
        Pockets pockets = new Pockets();

        assertEquals(67, pockets.held(desk(current(64, 67, 1000, 16)), stacks));
        assertTrue(pockets.listed(menu.get(36), stacks));
        assertFalse(pockets.listed(named, stacks));
        assertFalse(pockets.listed(ItemStack.EMPTY, stacks));
        assertFalse(pockets.listed(ItemStack.EMPTY, slot -> ItemStack.EMPTY));
    }

    @Test
    void noMatchIsUnknownWhenTheServerSaysThePlayerHasSome() {
        IntFunction<ItemStack> stacks = stacks(icon(steak(1), 16));
        Pockets pockets = new Pockets();

        assertEquals(0, pockets.held(desk(current(64, 0, 1000, 16)), stacks));
        assertEquals(-1, pockets.held(desk(current(64, 5, 1000, 16)), stacks));
        assertEquals(-1, pockets.held(desk(current(64, 5, 64, 16)), stacks));
        assertEquals(-1, pockets.held(desk(old(64, 5, 1000)), stacks));
        assertEquals(0, pockets.held(desk(old(64, 0, 1000)), stacks));
        assertEquals(0, pockets.held(desk(old(64, 5, 64)), stacks));
    }

    @ParameterizedTest
    @EnumSource(Way.class)
    void startsWithAllWhenSixteenIsNotPossible(Way way) {
        StockDesk desk = desk(way == Way.TAKE ? current(3, 0, 1000, 1) : current(0, 3, 1000, 1));

        assertEquals(Amount.ALL, desk.firstChoice());
    }

    private static void assertOffers(StockDesk desk, Way way, List<Integer> slots, List<Long> counts) {
        assertEquals(slots, Stream.of(Amount.values()).map(amount -> desk.slot(way, amount)).toList());
        assertEquals(counts, Stream.of(Amount.values()).map(amount -> desk.count(way, amount)).toList());
    }

    private static void assertOthersOffered(StockDesk desk, Way changedWay, Amount changed) {
        for (Way way : Way.values()) {
            for (Amount amount : Amount.values()) {
                if (way != changedWay || amount != changed) {
                    assertTrue(desk.slot(way, amount) >= 0, way + " " + amount);
                    assertEquals("", desk.reason(way, amount, 200));
                }
            }
        }
    }

    private static void assertOnlyOff(int slot, StockDesk desk) {
        assertEquals(List.of(slot != 16, slot != 18, slot != 27, slot != 34),
                List.of(desk.canPrice(), desk.canBundle(), desk.back(), desk.remove()));
    }

    private static Feature feature(String name, String... lore) {
        Map<Integer, MenuEntry> menu = menu(true);
        put(menu, 25, name, lore);
        return desk(menu).feature();
    }

    private static StockDesk desk(Map<Integer, MenuEntry> menu) {
        return StockDesk.of(List.copyOf(menu.values()), BRUSSELS);
    }

    private static Map<Integer, MenuEntry> menu(boolean currentServer) {
        return currentServer ? current(64, 200, 1000, 16) : old(64, 200, 1000);
    }

    // The same rules as ShopListingScreen of SimpleEconomy 2.2.0.
    private static Map<Integer, MenuEntry> current(long stock, long held, long maxStock, long bundle) {
        Map<Integer, MenuEntry> menu = new TreeMap<>();
        List<String> lore = new ArrayList<>(List.of(
                bundle == 1 ? "Price: 20 coins each" : "Price: 20 coins for " + bundle + " items, 1.25 coins each",
                "Per purchase: " + items(bundle), "Stock: " + stock));
        if (stock > 0 && stock < bundle) {
            lore.add("Sold out: " + stock + " left, a purchase needs " + bundle);
        }
        lore.add("Sold: 0");
        put(menu, 4, "Steak", lore.toArray(String[]::new));
        long space = maxStock - stock;
        long most = Math.min(held, space);
        for (int i = 0; i < PRESETS.length; i++) {
            currentAdd(menu, 10 + i, PRESETS[i], "Restock " + items(PRESETS[i]), held, space);
            currentTake(menu, 19 + i, PRESETS[i], "Withdraw " + items(PRESETS[i]), stock);
        }
        currentAdd(menu, 13, Math.max(1, most), most == 0 ? "Restock all" : "Restock all (" + most + ")", held, space);
        currentTake(menu, 22, Math.max(1, stock), stock == 0 ? "Withdraw all" : "Withdraw all (" + stock + ")", stock);
        if (most > 0) {
            put(menu, 14, "Restock custom amount", "Up to " + items(most));
        }
        if (stock > 0) {
            put(menu, 23, "Withdraw custom amount", "Up to " + items(stock));
        }
        put(menu, 18, "Items per purchase: " + bundle, "Now: 20 coins for " + items(bundle));
        common(menu, "Now: 20 coins for " + items(bundle));
        return menu;
    }

    private static void currentAdd(Map<Integer, MenuEntry> menu, int slot, long quantity, String name, long held, long space) {
        if (quantity > held) {
            put(menu, slot, name, "Unavailable: you have " + (held == 0 ? "none" : "only " + held));
        } else if (quantity > space) {
            put(menu, slot, name, "Unavailable: " + (space == 0 ? "the listing is full" : "room for only " + space + " more"));
        } else {
            put(menu, slot, name);
        }
    }

    private static void currentTake(Map<Integer, MenuEntry> menu, int slot, long quantity, String name, long stock) {
        put(menu, slot, name, quantity > stock
                ? "Unavailable: " + (stock == 0 ? "none" : "only " + stock) + " in stock" : "Items go to /inbox");
    }

    // The same rules as ShopListingScreen of SimpleEconomy 2.0.0 and 2.1.0, which are equal.
    private static Map<Integer, MenuEntry> old(long stock, long held, long maxStock) {
        Map<Integer, MenuEntry> menu = new TreeMap<>();
        put(menu, 4, "Steak", "Price: 3 coins each", "Stock: " + stock, "Sold: 0");
        long most = Math.min(held, maxStock - stock);
        for (int i = 0; i < PRESETS.length; i++) {
            put(menu, 10 + i, "Restock " + PRESETS[i] + (PRESETS[i] <= most ? "" : " unavailable"));
            put(menu, 19 + i, "Withdraw " + PRESETS[i] + (PRESETS[i] <= stock ? "" : " unavailable"));
        }
        put(menu, 13, "Restock all (" + most + ")" + (most > 0 ? "" : " unavailable"));
        put(menu, 22, "Withdraw all (" + stock + ")" + (stock > 0 ? "" : " unavailable"));
        if (most > 0) {
            put(menu, 14, "Restock custom amount");
        }
        if (stock > 0) {
            put(menu, 23, "Withdraw custom amount");
        }
        common(menu, "Now: 3 coins");
        return menu;
    }

    private static void common(Map<Integer, MenuEntry> menu, String now) {
        put(menu, 16, "Change price", now);
        put(menu, 25, "Feature listing", "Price: 500 coins", "Lasts 24h 0m");
        put(menu, 27, "Back");
        put(menu, 34, "Remove listing", "Remaining stock goes to /inbox");
    }

    private static void put(Map<Integer, MenuEntry> menu, int slot, String name, String... lore) {
        menu.put(slot, new MenuEntry(slot, name, String.join("\n", lore), MenuKind.Role.CARD));
    }

    private static String items(long amount) {
        return amount + (amount == 1 ? " item" : " items");
    }

    private static ItemStack steak(int count, String... lore) {
        ItemStack stack = new ItemStack(Items.COOKED_BEEF, count);
        if (lore.length > 0) {
            stack.set(DataComponents.LORE, new ItemLore(Stream.of(lore).<Component>map(Component::literal).toList()));
        }
        return stack;
    }

    // The server puts its lines after those of the item and changes nothing else.
    private static ItemStack icon(ItemStack own, int count) {
        List<Component> lines = new ArrayList<>(own.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
        Stream.of("Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: 64", "Sold: 0")
                .map(line -> Component.literal(line).withStyle(style -> style.withItalic(false)).withStyle(ChatFormatting.GOLD))
                .forEach(lines::add);
        ItemStack icon = own.copyWithCount(count);
        icon.set(DataComponents.LORE, new ItemLore(lines));
        return icon;
    }

    private static IntFunction<ItemStack> stacks(ItemStack icon) {
        return slot -> slot == 4 ? icon : ItemStack.EMPTY;
    }
}
