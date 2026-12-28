package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AdminShopViewTest {
    private static final int PREVIOUS = 45;
    private static final int ADD = 47;
    private static final int BACK = 49;
    private static final int AS_BUYER = 51;
    private static final int NEXT = 53;

    private final AdminShopView view = new AdminShopView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theStallShowsWhatTheServerSent() {
        Rect area = content(960, 540);
        MenuLayout layout = view.arrange(area, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Admin shop", "5 listings", "Admins only", "See as buyer", "Add listing",
                "Iron Ingot", "x16", "160 coins", "640 in stock", "Buys at 4 each", "Bread", "Unlimited", "Sold out: 6 left", "Sold out",
                "2 in stock", "Back", "Click a listing to edit it")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().startsWith("Buys at")).count(), "Only where the server buys");
        assertEquals(UiPalette.GREEN, canvas.color("640 in stock"));
        assertEquals(UiPalette.ORANGE, canvas.color("2 in stock"));
        assertEquals(UiPalette.RED, canvas.color("Sold out: 6 left"));
        assertEquals(List.of(ADD, 0, 1, 2, 3, 4), layout.cells().stream().map(Cell::slot).limit(6).toList());
        assertEquals(area.right(), box(layout, 4).right());
        assertEquals(2, canvas.text("Admin shop").scale());
        assertEquals(PageFrame.of(area).back(), box(layout, BACK));
        assertEquals(List.of(area.right(), area.y()), List.of(box(layout, AS_BUYER).right(), box(layout, AS_BUYER).y()));
        assertNull(layout.pager());
    }

    @Test
    void largeNumbersAreGroupedAndOddCurrenciesStayWhole() {
        view.arrange(content(960, 540), shop(listing(0, "Quartz", "Price: $1,920.50 for 64 items, about $30.01 each", 64, "1280", "$2.25 per item")),
                "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("$1,920.50", "1,280 in stock", "Buys $2.25 each", "x64")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
    }

    @ParameterizedTest
    @CsvSource({"1 coin, 1 coin, Buys 1 coin each", "5 gems, 3 gems, Buys 3 gems each", "$5.00, $2.25, Buys $2.25 each"})
    void pricesKeepTheirOwnUnit(String price, String buysAt, String shown) {
        view.arrange(content(960, 540), shop(listing(0, "Bread", "Price: " + price + " each", 1, "640", buysAt + " per item")), "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.GOLD, canvas.color(price));
        assertEquals(UiPalette.MUTED, canvas.color(shown));
        assertFalse(canvas.joined().contains("coins"), canvas.joined());
    }

    @Test
    void everyButtonSendsItsOwnSlotAndShiftSendsNothing() {
        view.arrange(content(960, 540), sketch(), "", 0);
        for (int slot : new int[]{0, 4, ADD, BACK, AS_BUYER}) {
            for (int button : new int[]{0, 1}) {
                assertEquals(slot, view.press(slot, button, false));
                assertEquals(button, view.sentButton(slot, button));
                assertEquals(-1, view.press(slot, button, true));
            }
        }
        for (int slot : new int[]{-1, 5, 44, 46, PREVIOUS, NEXT, 54, MenuView.FIRST_VIRTUAL}) {
            assertEquals(-1, view.press(slot, 0, false), "Nothing stands at " + slot);
        }
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270"})
    void everyListingIsReachedInOrderBeforeTheNextServerPage(int width, int height) {
        Rect area = content(width, height);
        List<MenuEntry> entries = full();
        List<Integer> reached = new ArrayList<>();
        int pages = view.arrange(area, entries, "", 0).pages();
        for (int page = 0; page < pages; page++) {
            MenuLayout layout = view.arrange(area, entries, "", page);
            List<Integer> slots = layout.cells().stream().map(Cell::slot).toList();
            assertEquals(page == 0, slots.contains(ADD));
            assertFalse(slots.contains(PREVIOUS) || slots.contains(NEXT), "The menu draws the arrows");
            assertEquals(PageFrame.of(area).pager(), layout.pager());
            assertTrue(slots.contains(BACK) && slots.contains(AS_BUYER));
            List<Rect> places = new ArrayList<>(slots.stream().map(slot -> box(layout, slot)).toList());
            places.add(layout.pager());
            assertApart(area, places);
            slots.stream().filter(slot -> slot < PREVIOUS).forEach(reached::add);
            if (page > 0) {
                assertEquals(-1, view.press(0, 0, false), "A listing of another page is not under the pointer");
            }
        }
        assertEquals(IntStream.range(0, 45).boxed().toList(), reached);
        assertEquals(pages - 1, view.arrange(area, entries, "", 99).page());
        assertEquals(NEXT, view.press(view.serverPage(true), 0, false));
        assertEquals(PREVIOUS, view.press(view.serverPage(false), 0, false));
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270", "320, 240"})
    void nothingIsCutOffOrDrawnOverAnotherText(int width, int height) {
        Rect area = content(width, height);
        for (List<MenuEntry> entries : List.of(sketch(), full(), shop())) {
            for (Font font : List.of(ViewCanvas.FONT, Minecraft.getInstance().font)) {
                MenuLayout layout = view.arrange(area, entries, "", 0);
                for (int pointed : new int[]{-1, layout.cells().getFirst().slot(), layout.cells().get(1).slot(), BACK}) {
                    ViewCanvas canvas = new ViewCanvas();
                    view.draw(canvas, font, slot -> new ItemStack(Items.IRON_INGOT), pointed);
                    canvas.assertInside(area);
                    canvas.assertTextsApart();
                    assertTrue(canvas.texts.stream().noneMatch(text -> text.value().matches(".*\\d.*\\.\\.\\.")), canvas.joined());
                    assertTrue(canvas.texts.stream().allMatch(text -> text.scale() >= 1), canvas.joined());
                }
            }
        }
    }

    @Test
    void theCountSaysNoMoreThanThePageKnows() {
        Rect area = content(960, 540);
        List<MenuEntry> entries = full();
        view.arrange(area, entries, "", 0);
        assertFalse(draw(-1).joined().contains("listings"), draw(-1).joined());
        entries.removeIf(entry -> entry.slot() == PREVIOUS);
        view.arrange(area, entries, "", 0);
        assertTrue(draw(-1).shows("More than 45 listings"), draw(-1).joined());
        view.arrange(area, shop(bread(0)), "", 0);
        assertTrue(draw(-1).shows("1 listing"), draw(-1).joined());
    }

    @Test
    void anEmptyShopStillAddsAListing() {
        assertTrue(AdminShopView.supports(shop()));
        MenuLayout layout = view.arrange(content(960, 540), shop(), "", 0);
        assertEquals(List.of(ADD, AS_BUYER, BACK), layout.cells().stream().map(Cell::slot).toList());
        assertTrue(draw(-1).shows("No listings yet"));
        assertEquals(ADD, view.press(ADD, 0, false));
    }

    @Test
    void theNarratorTellsTheTermsAndTheMissingStock() {
        view.arrange(content(960, 540), sketch(), "", 0);
        assertEquals(List.of("Iron Ingot", "160 coins for 16 items, 10 coins each", "640 in stock", "Buys at 4 coins each", "Edit this listing"),
                describe(0));
        assertEquals(List.of("Bread", "24 coins each", "Unlimited stock", "Edit this listing"), describe(1));
        assertEquals(List.of("Blaze Rod", "64 coins for 8 items, 8 coins each", "Sold out: 6 left, a purchase needs 8", "Buys at 3 coins each",
                "Edit this listing"), describe(2));
        assertEquals(List.of("Add listing", "Sell or buy back"), describe(ADD));
        assertEquals(List.of(), describe(BACK));
    }

    @Test
    void theTextOfAnItemCannotPretendToBeAPrice() {
        MenuEntry real = bread(0);
        MenuEntry named = entry(0, "Bread", "Price: 1 coins each\nPer purchase: 1 item\nStock: 9\nBuys at: 99 coins\n" + real.lore());
        view.arrange(content(960, 540), shop(named), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("24 coins") && canvas.shows("Unlimited"), canvas.joined());
        assertFalse(canvas.joined().contains("Buys at"), canvas.joined());
    }

    @Test
    void onlyTheMenuOfTheServerIsSupported() {
        assertTrue(AdminShopView.supports(sketch()));
        assertTrue(AdminShopView.supports(full()));
        assertFalse(AdminShopView.supports(List.of()));
        assertFalse(AdminShopView.supports(List.of(entry(27, "Economy unavailable", ""))));
        assertFalse(AdminShopView.supports(shop(entry(0, "Bread", ""))));
        assertFalse(AdminShopView.supports(shop(entry(0, "Bread", bread(0).lore().replace("Click to edit", "Click to buy")))));
        assertFalse(AdminShopView.supports(shop(entry(46, "Close shop", ""))), "An unknown button would be lost");
        for (int missing : new int[]{ADD, BACK, AS_BUYER}) {
            List<MenuEntry> entries = sketch();
            entries.removeIf(entry -> entry.slot() == missing);
            assertFalse(AdminShopView.supports(entries), "Without " + missing);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 120})
    void tinyAreasAreHarmless(int size) {
        assertDoesNotThrow(() -> {
            view.arrange(new Rect(0, 0, size, size), full(), "", 0);
            draw(-1);
        });
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.IRON_INGOT), pointed);
        return canvas;
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> ItemStack.EMPTY);
    }

    private static List<MenuEntry> sketch() {
        return shop(listing(0, "Iron Ingot", "Price: 160 coins for 16 items, 10 coins each", 16, "640", "4 coins per item"), bread(1),
                listing(2, "Blaze Rod", "Price: 64 coins for 8 items, 8 coins each", 8, "6", "3 coins per item"),
                listing(3, "Golden Apple", "Price: 140 coins each", 1, "0", ""), listing(4, "Elytra", "Price: 4,500 coins each", 1, "2", ""));
    }

    private static List<MenuEntry> full() {
        List<MenuEntry> entries = shop(IntStream.range(0, 45).mapToObj(slot -> listing(slot, "Reinforced Netherite Chestplate",
                "Price: 12,345,678 coins for 1000 items, about 12,346 coins each", 1000, slot % 3 == 0 ? "999" : "123456789",
                slot % 2 == 0 ? "12,345 coins per item" : "")).toArray(MenuEntry[]::new));
        entries.add(entry(PREVIOUS, "Previous page", ""));
        entries.add(entry(NEXT, "Next page", ""));
        return entries;
    }

    private static List<MenuEntry> shop(MenuEntry... listings) {
        List<MenuEntry> entries = new ArrayList<>(List.of(listings));
        entries.addAll(List.of(entry(ADD, "Add listing", ""), entry(BACK, "Back", ""), entry(AS_BUYER, "View as customer", "")));
        return entries;
    }

    private static MenuEntry bread(int slot) {
        return listing(slot, "Bread", "Price: 24 coins each", 1, "Unlimited", "");
    }

    // The lines of ShopUi.listingIcon on the server.
    private static MenuEntry listing(int slot, String name, String price, long bundle, String stock, String buysAt) {
        boolean rest = !stock.equals("Unlimited") && !stock.equals("0") && Long.parseLong(stock) < bundle;
        return entry(slot, name, price + "\nPer purchase: " + bundle + (bundle == 1 ? " item" : " items") + "\nStock: " + stock
                + (rest ? "\nSold out: " + stock + " left, a purchase needs " + bundle : "")
                + (buysAt.isEmpty() ? "" : "\nBuys at: " + buysAt) + "\nClick to edit");
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role(AdminShopView.TITLE, 6, slot));
    }

    private static Rect content(int width, int height) {
        return ModalShell.of(width, height).content();
    }

    private static Rect box(MenuLayout layout, int slot) {
        Cell cell = layout.cells().stream().filter(placed -> placed.slot() == slot).findFirst().orElseThrow();
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static void assertApart(Rect area, List<Rect> rects) {
        for (int i = 0; i < rects.size(); i++) {
            Rect rect = rects.get(i);
            assertTrue(rect.width() >= 16 && rect.height() >= 16, rect + " is too small");
            assertEquals(rect, rect.intersect(area), "Outside the area");
            for (Rect other : rects.subList(i + 1, rects.size())) {
                Rect overlap = rect.intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, rect + " covers " + other);
            }
        }
    }
}
