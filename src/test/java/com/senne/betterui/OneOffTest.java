package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** An item that is sold one at a time, as SimpleEconomy sends it to its buyer and its seller. */
class OneOffTest {
    private static final Rect LARGE = new Rect(37, 21, 660, 350);
    private static final Rect SMALL = new Rect(37, 21, 244, 150);
    private static final String TERMS = "Price: 20 coins each\nPer purchase: 1 item\nStock: 1\nSold one at a time";

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theBuyerSeesOneCardWithoutAnAmount() {
        List<MenuEntry> entries = List.of(entry(ListingView.TITLE, 4, 4, "Diamond Sword", TERMS + "\nShop: Wares (Alex)"),
                entry(ListingView.TITLE, 4, 10, "Buy 1 item", "Total: 20 coins"), entry(ListingView.TITLE, 4, 27, "Back", ""));
        ListingView view = new ListingView();
        for (Rect area : List.of(LARGE, SMALL)) {
            ViewCanvas canvas = draw(view, area, entries, 0);
            assertFalse(canvas.joined().contains("How many") || canvas.shows("Buy 1") || canvas.shows("1"), canvas.joined());
            assertEquals(10, view.press(10, 0, false));
        }
        ViewCanvas canvas = draw(view, LARGE, entries, 0);
        for (String text : List.of("Buy this item", "Buy", "Sold one at a time", "20 coins", "1 in stock")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
    }

    @Test
    void theOwnerOnlyChangesThePriceOrTakesItOut() {
        List<MenuEntry> entries = List.of(entry(ManageListingView.TITLE, 4, 4, "Diamond Sword", TERMS + "\nSold: 0"),
                entry(ManageListingView.TITLE, 4, 16, "Change price", "Now: 20 coins each"),
                entry(ManageListingView.TITLE, 4, 19, "Withdraw 1 item", "Items go to /inbox"),
                entry(ManageListingView.TITLE, 4, 25, "Feature listing", "Price: 500 coins\nLasts 24h 0m"),
                entry(ManageListingView.TITLE, 4, 27, "Back", ""), entry(ManageListingView.TITLE, 4, 34, "Remove listing", ""));
        ManageListingView view = new ManageListingView();
        view.restoreTypedAmount();
        for (Rect area : List.of(LARGE, SMALL)) {
            int pages = view.arrange(area, entries, "", 0).pages();
            for (int page = 0; page < pages; page++) {
                ViewCanvas canvas = draw(view, area, entries, page);
                assertFalse(canvas.shows("Amount") || canvas.shows("Add") || canvas.shows("With you") || canvas.shows("64"), canvas.joined());
                List<Integer> slots = slots(view.arrange(area, entries, "", page));
                assertTrue(slots.stream().allMatch(slot -> slot < 36 && slot != StockDesk.BUNDLE || slot == ManageListingView.TAKE), slots.toString());
            }
            assertEquals(19, view.press(ManageListingView.TAKE, 0, false));
            assertEquals(-1, view.press(ManageListingView.ADD, 0, false));
            assertEquals(16, view.press(16, 0, false));
        }
    }

    @Test
    void theSellerOnlySetsAPrice() {
        String title = "Sell an item";
        String reason = "Unavailable: sold one at a time";
        List<MenuEntry> entries = List.of(entry(title, 6, 4, "Diamond Sword", "Click another inventory item to change"),
                entry(title, 6, 13, "Items per purchase: 1", reason), entry(title, 6, 20, "-1 coin", ""),
                entry(title, 6, 22, "Price per purchase: 20 coins", ""), entry(title, 6, 24, "+1 coin", ""),
                entry(title, 6, 31, "Put in stock: 1 item", reason), entry(title, 6, 40, "Category: Combat", ""),
                entry(title, 6, 45, "Back", ""), entry(title, 6, 49, "List for sale",
                        "Buyers pay 20 coins and get 1 item.\nGross: 20 coins\nTax: 1 coin (5.00%)\nNet payout: 19 coins"));
        SellView view = new SellView();
        for (Rect area : List.of(LARGE, SMALL)) {
            ViewCanvas canvas = draw(view, area, entries, 0);
            assertFalse(canvas.joined().contains("Put in") || canvas.joined().contains("A buyer gets"), canvas.joined());
            assertEquals(List.of(4, 20, 22, 24, 40, 45, 49), slots(view.arrange(area, entries, "", 0)));
            assertEquals(List.of(-1, -1, 22, 49), List.of(view.press(13, 0, false), view.press(31, 0, false), view.press(22, 0, false),
                    view.press(49, 0, false)));
        }
    }

    private static ViewCanvas draw(MenuView view, Rect area, List<MenuEntry> entries, int page) {
        view.arrange(area, entries, "", page);
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> slot == 4 ? new ItemStack(Items.DIAMOND_SWORD) : ItemStack.EMPTY, -1);
        canvas.assertInside(area);
        canvas.assertTextsApart();
        return canvas;
    }

    private static List<Integer> slots(MenuLayout layout) {
        return layout.cells().stream().map(Cell::slot).sorted().toList();
    }

    private static MenuEntry entry(String title, int rows, int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role(title, rows, slot));
    }
}
