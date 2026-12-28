package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AdminListingViewTest {
    // The whole content of a window of 960 by 540.
    private static final Rect LARGE = new Rect(150, 110, 660, 350);
    private static final String OFFER = "Buyers pay 160 coins and get 16 items.";
    private static final int UNLIMITED_STOCK = AdminListingView.UNLIMITED_STOCK;
    private static final int BUYBACK_OFF = AdminListingView.BUYBACK_OFF;
    private static final int UNLIMITED_BUDGET = AdminListingView.UNLIMITED_BUDGET;

    private final AdminListingView view = new AdminListingView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void onlyTheTwoKnownFormsAreTaken() {
        assertTrue(view.supports("Edit admin listing", edit()));
        assertTrue(view.supports("New admin listing", empty()));
        assertTrue(view.supports("Edit admin listing", with(edit(), entry(40, "Processing...", ""))));
        assertFalse(view.supports("Edit admin listing", empty()), "an edit form can remove its listing");
        assertFalse(view.supports("New admin listing", edit()));
        assertFalse(view.supports("Manage listing", edit()));
        assertFalse(view.supports("Edit admin listing", with(edit(), entry(21, "Something else", ""))));
        assertFalse(view.supports("Edit admin listing", with(edit(), entry(30, "New button", ""))), "nothing may be left out");
    }

    // The areas that the host leaves in windows of 960x540, 667x393 and 480x270, and the smallest with the inventory in it.
    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 152", "500, 230"})
    void everyControlAndTextFits(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (List<MenuEntry> entries : List.of(edit(), empty(), tooHigh(), expensive(), unlimited(), with(edit(), entry(40, "Processing...", "")))) {
            MenuLayout layout = view.arrange(area, entries, "", 0);
            for (MenuEntry entry : entries) {
                cell(layout, entry.slot());
            }
            assertApart(area, layout.cells());
            ViewCanvas canvas = draw(-1);
            canvas.assertInside(area);
            canvas.assertTextsApart();
        }
    }

    @Test
    void theLargeFormShowsTheTermsOfTheServer() {
        view.arrange(LARGE, edit(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Iron Ingot", "Edit listing", "Your inventory",
                "Ingredients", "Players buy", "16", "160 coins", "640", "in stock", "40 purchases",
                "The server buys back", "1", "4 coins", "Turn off", "2,000", "budget", "Up to 500 items", "Safe price", "Pays 4 each",
                "Sells at 10 each", "6 between", "Only a copy: you keep yours", "Remove listing",
                "Nothing changes until you save", "Save listing")) {
            assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
        }
        assertEquals(3, canvas.icons(Icon.PEN).size(), "every typed amount has its pen");
    }

    @Test
    void anAmountWithoutRoomIsNeverCutAndCannotBeSaved() {
        for (Rect area : List.of(LARGE, new Rect(0, 0, 364, 152))) {
            view.arrange(area, with(edit(), entry(25, "Buyback budget: " + "9".repeat(60) + " coins", "")), "", 0);
            ViewCanvas canvas = draw(-1);
            assertEquals(UiPalette.DISABLED, canvas.color("Save listing"));
            assertEquals(-1, view.press(40, 0, false));
            assertEquals(25, view.press(25, 0, false), "the budget can still be changed");
        }
    }

    @Test
    void theLowFormKeepsAllTerms() {
        view.arrange(new Rect(0, 0, 364, 152), edit(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("16 items", "160 coins", "640", "4 coins", "2,000 coins", OFFER, "Safe price: 6 between")) {
            assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
        }
    }

    @Test
    void bothMouseButtonsKeepTheirMeaning() {
        view.arrange(LARGE, edit(), "", 0);
        for (int slot : List.of(19, 21, 22, 23, 25, 31, 36, 40, 44)) {
            for (int button : new int[] {0, 1}) {
                assertEquals(slot, view.press(slot, button, false));
                assertEquals(button, view.sentButton(slot, button));
            }
            assertEquals(-1, view.press(slot, 0, true), "the server ignores a shift click");
        }
        assertEquals(-1, view.press(4, 0, false), "the item is only a picture");
        Map.of(UNLIMITED_STOCK, 21, BUYBACK_OFF, 23, UNLIMITED_BUDGET, 25).forEach((id, slot) -> {
            assertEquals(slot, view.press(id, 0, false));
            assertEquals(1, view.sentButton(id, 0), "the server takes this as a right click");
            assertEquals(-1, view.press(id, 0, true));
            assertFalse(view.describe(id, any -> ItemStack.EMPTY).isEmpty());
        });
    }

    @Test
    void withoutABuybackPriceThereIsNothingToTurnOffAndNoBudget() {
        MenuLayout layout = view.arrange(LARGE, empty(), "", 0);
        assertTrue(layout.cells().stream().noneMatch(cell -> cell.slot() == BUYBACK_OFF || cell.slot() == UNLIMITED_BUDGET));
        for (int id : new int[] {25, BUYBACK_OFF, UNLIMITED_BUDGET}) {
            assertEquals(-1, view.press(id, 0, false));
        }
        assertEquals(23, view.press(23, 0, false));
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("Buyback is off"), canvas.joined());
        assertFalse(canvas.joined().contains("Safe price"), canvas.joined());
    }

    @Test
    void anUnfinishedFormCannotBeSavedAndSaysWhy() {
        view.arrange(new Rect(0, 0, 364, 152), empty(), "", 0);
        assertEquals(-1, view.press(40, 0, false));
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.RED, canvas.color("Set a price per purchase"));
        assertEquals(UiPalette.CYAN, canvas.color("Set a price"));
    }

    @Test
    void aBuybackAboveThePriceIsRefusedInTheWordsOfTheServer() {
        view.arrange(LARGE, tooHigh(), "", 0);
        assertEquals(-1, view.press(40, 0, false));
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.RED, canvas.color("Buyback pays more for 16 items than the price"));
        assertFalse(canvas.shows("Safe price"));
        assertFalse(canvas.joined().contains("between"), canvas.joined());
    }

    @Test
    void nothingCanBePressedWhileTheServerSaves() {
        view.arrange(LARGE, with(edit(), entry(40, "Processing...", "")), "", 0);
        for (int id : new int[] {19, 21, 22, 23, 25, 31, 36, 40, 44, UNLIMITED_STOCK, BUYBACK_OFF, UNLIMITED_BUDGET}) {
            assertEquals(-1, view.press(id, 0, false), "slot " + id);
        }
        assertFalse(draw(-1).shows("Safe price"));
    }

    @Test
    void aSmallAreaNeverSavesOrRemovesUnseenTerms() {
        MenuLayout layout = view.arrange(new Rect(0, 0, 364, 72), edit(), "", 0);
        assertEquals(List.of(4, 31, 36), layout.cells().stream().map(Cell::slot).toList());
        assertTrue(draw(-1).shows("Close the inventory to set the terms"));
    }

    @Test
    void stockAndBudgetThatServeNobodyAreRed() {
        view.arrange(LARGE, with(edit(), entry(21, "Stock: 4", "Sold out: 4 left, a purchase needs 16"),
                entry(25, "Buyback budget: 3 coins", "")), "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.RED, canvas.color("Sold out: 4 left"));
        assertEquals(UiPalette.RED, canvas.color("Too low for 1 item"));
    }

    @Test
    void aPriceThatDoesNotDivideIsCalledAboutAndKeepsItsCurrency() {
        view.arrange(LARGE, with(edit(), entry(19, "Price per purchase: $5.00", ""), entry(23, "Buyback price: $0.25 per item", ""),
                entry(25, "Buyback budget: Unlimited", ""), entry(40, "Save listing", "Buyers pay $5.00 and get 16 items.")), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("$5.00", "Pays $0.25 each", "Sells at about $0.31 each", "about $0.06 between", "No spending limit")) {
            assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
        }
    }

    @Test
    void missingEntriesAndTinyAreasAreHarmless() {
        assertDoesNotThrow(() -> {
            for (List<MenuEntry> entries : List.of(List.<MenuEntry>of(), edit(), List.of(entry(22, "Items per purchase: 0", "")))) {
                for (Rect area : List.of(new Rect(0, 0, 0, 0), new Rect(0, 0, 40, 110), LARGE)) {
                    view.arrange(area, entries, "", 0);
                    draw(-1);
                }
            }
        });
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.IRON_INGOT, 16), pointed);
        return canvas;
    }

    private static List<MenuEntry> edit() {
        return with(List.of(),
                entry(4, "Iron Ingot", "Click another inventory item to change"),
                entry(19, "Price per purchase: 160 coins", "What a buyer pays each time\nClick to type a price"),
                entry(21, "Stock: 640", "Left: set a limit\nRight: unlimited"),
                entry(22, "Items per purchase: 16", "What a buyer gets each time\nClick to type a number"),
                entry(23, "Buyback price: 4 coins per item", "Left: set a price\nRight: turn off"),
                entry(25, "Buyback budget: 2,000 coins", "Left: set a budget\nRight: unlimited"),
                entry(31, "Category: Ingredients", "Click to change"),
                entry(36, "Back", ""),
                entry(40, "Save listing", OFFER),
                entry(44, "Remove listing", ""));
    }

    private static List<MenuEntry> empty() {
        return with(edit(),
                entry(4, "Choose an item", "Click one in your inventory"),
                entry(19, "Price per purchase: not set", "What a buyer pays each time\nClick to type a price"),
                entry(21, "Stock: Unlimited", "Left: set a limit\nRight: unlimited"),
                entry(22, "Items per purchase: 1", "What a buyer gets each time\nClick to type a number"),
                entry(23, "Buyback price: Off", "Left: set a price\nRight: turn off"),
                entry(25, "Set a buyback price to use a budget", ""),
                entry(40, "Save listing", "Choose an item in your inventory\nSet a price per purchase"))
                .stream().filter(entry -> entry.slot() != 44).toList();
    }

    private static List<MenuEntry> unlimited() {
        return with(edit(), entry(21, "Stock: Unlimited", ""), entry(25, "Buyback budget: Unlimited", ""));
    }

    private static List<MenuEntry> tooHigh() {
        return with(edit(), entry(23, "Buyback price: 12 coins per item", ""),
                entry(40, "Save listing", "Buyback pays more for 16 items than the price"));
    }

    private static List<MenuEntry> expensive() {
        return with(edit(), entry(4, "Enchanted Netherite Chestplate of the Ancient Guardians", ""),
                entry(19, "Price per purchase: 1,234,567.89 coins", ""), entry(21, "Stock: 1000000", ""),
                entry(23, "Buyback price: 71,234.56 coins per item", ""), entry(25, "Buyback budget: 1,234,567.89 coins", ""),
                entry(40, "Save listing", "Buyers pay 1,234,567.89 coins and get 16 items."));
    }

    private static List<MenuEntry> with(List<MenuEntry> entries, MenuEntry... changes) {
        Map<Integer, MenuEntry> merged = new TreeMap<>();
        entries.forEach(entry -> merged.put(entry.slot(), entry));
        for (MenuEntry change : changes) {
            merged.put(change.slot(), change);
        }
        return List.copyOf(merged.values());
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role("Edit admin listing", 5, slot));
    }

    private static Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow(() -> new AssertionError("No cell " + slot));
    }

    private static void assertApart(Rect area, List<Cell> cells) {
        List<Rect> rects = cells.stream().map(cell -> new Rect(cell.x(), cell.y(), cell.width(), cell.height())).toList();
        for (int i = 0; i < rects.size(); i++) {
            Rect rect = rects.get(i);
            assertTrue(rect.width() >= 16 && rect.height() >= FlatButton.HEIGHT, rect + " is too small");
            assertEquals(rect, rect.intersect(area), "Outside the area");
            for (Rect other : rects.subList(i + 1, rects.size())) {
                Rect overlap = rect.intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, rect + " covers " + other);
            }
        }
    }
}
