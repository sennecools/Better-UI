package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SellViewTest {
    // The whole content of a window of 960 by 540 and of 667 by 393.
    private static final Rect OWNER = new Rect(150, 110, 660, 350);
    private static final Rect SKETCH = new Rect(58, 76, 551, 271);
    private static final String OFFER = "Buyers pay 20 coins and get 16 items.";
    private static final List<Integer> SLOTS = List.of(4, 10, 11, 13, 15, 16, 20, 22, 24, 28, 29, 31, 33, 34, 35, 40, 45, 49);

    private final SellView view = new SellView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theFixtureCoversEverySlotOfTheLayout() {
        assertEquals(SLOTS, IntStream.range(0, 54)
                .filter(slot -> MenuKind.SHOP.role("Sell an item", 6, slot) != MenuKind.Role.HIDDEN).boxed().toList());
        assertEquals(SLOTS, ready().stream().map(MenuEntry::slot).toList());
        assertEquals(SLOTS, empty().stream().map(MenuEntry::slot).toList());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "500, 230", "444, 218", "228, 218", "364, 152", "325, 130", "228, 110"})
    void everyControlFitsWithoutOverlap(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        MenuLayout layout = view.arrange(area, ready(), "", 0);
        assertEquals(1, layout.pages());
        assertNull(layout.pager());
        assertNull(view.searchFrame());
        assertEquals(SLOTS, layout.cells().stream().map(Cell::slot).sorted().toList());
        assertApart(area, layout.cells().stream().map(SellViewTest::rect).toList());
    }

    @ParameterizedTest
    @CsvSource({"364, 72", "325, 50", "244, 50"})
    void aLowAreaOnlyOffersTheItemAndNeverListsUnseenTerms(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        MenuLayout layout = view.arrange(area, empty(), "", 0);
        assertEquals(List.of(4, 40, 45), layout.cells().stream().map(Cell::slot).toList());
        assertApart(area, layout.cells().stream().map(SellViewTest::rect).toList());
        assertTrue(draw(-1).shows("Click one in your inventory"));

        view.arrange(area, ready(), "", 0);
        assertEquals(UiPalette.TEXT, draw(-1).color("Close the inventory to set your price"));
        assertFalse(draw(-1).shows("List for sale"));
    }

    @Test
    void ownerScaleShowsTheWholeApprovedPicture() {
        view.arrange(OWNER, ready(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Oak Log", "Category: Building", "Sell an item", "Your inventory", "A buyer gets", "16", "-16", "-1", "+1", "+16",
                "and pays", "20 coins", "-1 coin", "+1 coin", "Put in your shop", "70", "-10", "+10", "All (128)",
                "Your shop", "4 purchases of 16", "6 items left over", "You earn if all sells", "76 coins", "80 coins", "-4 tax (5%)",
                "Back", "List for sale")) {
            assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
        }
        assertFalse(canvas.joined().contains("..."), canvas.joined());
        for (String amount : List.of("16", "20 coins", "70")) {
            assertTrue(canvas.texts.stream().anyMatch(text -> text.value().equals(amount) && text.scale() >= 2), amount + " is large");
        }
        assertEquals(2, canvas.text("76 coins").scale());
        assertEquals(3, canvas.icons(Icon.PEN).size(), "every typed amount has its pen");
        // The heading, both amounts and four purchases.
        assertEquals(7, canvas.stacks.stream().filter(stack -> stack.stack().is(Items.OAK_LOG)).count());
        assertEquals(1, canvas.stacks.stream().filter(stack -> stack.stack().is(Items.BARREL)).count());
    }

    @ParameterizedTest
    @CsvSource({"551, 271, 1.5", "524, 238, 1.5", "500, 230, 1"})
    void smallerWindowsKeepThePayoutBesideItsBreakdown(int width, int height, float scale) {
        view.arrange(new Rect(0, 0, width, height), ready(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("80 coins") && canvas.shows("-4 tax (5%)"), canvas.joined());
        assertEquals(scale, canvas.text("76 coins").scale());
    }

    @Test
    void aWideWindowAlsoGivesTheTaxItsUnit() {
        Rect wide = new Rect(0, 0, 900, 350);
        view.arrange(wide, ready(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("-4 coins tax (5%)"), canvas.joined());
        assertEquals(2, canvas.text("76 coins").scale());
        view.arrange(wide, with(ready(), entry(49, "List for sale", OFFER + "\nYou put in 16 items = 1 purchase."
                + "\nGross: 2 coins\nTax: 1 coin (50.00%)\nNet payout: 1 coin")), "", 0);
        canvas = draw(-1);
        assertTrue(canvas.shows("-1 coin tax (50%)"), canvas.joined());
        assertEquals(UiPalette.GOLD, canvas.color("1 coin"));
    }

    @Test
    void theColumnsOfTheLowLayoutLineUp() {
        MenuLayout layout = view.arrange(new Rect(0, 0, 364, 152), ready(), "", 0);
        assertEquals(rect(cell(layout, 10)).x(), rect(cell(layout, 28)).x());
        assertEquals(rect(cell(layout, 13)).x(), rect(cell(layout, 22)).x());
        assertEquals(rect(cell(layout, 13)).right(), rect(cell(layout, 22)).right());
        assertEquals(rect(cell(layout, 16)).right(), rect(cell(layout, 35)).right());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "500, 230", "444, 218", "228, 218", "364, 152", "325, 130", "228, 110", "364, 72"})
    void drawingStaysInsideTheAreaAndNoTextsMeet(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (List<MenuEntry> entries : List.of(ready(), empty(), expensive(), crowded(), tooLittle(), processing())) {
            view.arrange(area, entries, "", 0);
            for (int pointed : new int[] {-1, 13, 35, 49}) {
                ViewCanvas canvas = draw(pointed);
                canvas.assertInside(area);
                canvas.assertTextsApart();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"364, 152", "325, 130", "244, 130", "228, 130"})
    void lowWindowsKeepTheAmountsAndTheWholeOffer(int width, int height) {
        view.arrange(new Rect(0, 0, width, height), ready(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("16", "20", "70", "-16", "+16", "-10", "+10", "and pays")) {
            assertTrue(canvas.joined().contains(text), "Missing: " + text + " in: " + canvas.joined());
        }
        assertTrue(canvas.joined().contains(OFFER), canvas.joined());
        assertTrue(canvas.joined().contains("You put in 70 items = 4 purchases, 6 items left over."), canvas.joined());
    }

    @Test
    void theLowLayoutKeepsThePayoutWhereThereIsRoom() {
        view.arrange(new Rect(0, 0, 364, 152), ready(), "", 0);
        assertTrue(draw(-1).shows("Net payout"));
        assertTrue(draw(-1).shows("76 coins"));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "500, 230", "228, 218", "364, 152", "228, 130"})
    void aLongPriceLosesItsUnitButNoDigits(int width, int height) {
        view.arrange(new Rect(0, 0, width, height), expensive(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.joined().contains("1,234,567.89"), canvas.joined());
        assertTrue(canvas.joined().contains("10000"), canvas.joined());
        assertEquals(49, view.press(49, 0, false));
    }

    @Test
    void aPriceWithoutRoomIsNeverCutAndCannotBeListed() {
        String price = "9".repeat(60);
        for (Rect area : List.of(OWNER, SKETCH, new Rect(0, 0, 364, 152))) {
            view.arrange(area, with(ready(), entry(22, "Price per purchase: " + price + " coins", "")), "", 0);
            ViewCanvas canvas = draw(-1);
            assertFalse(canvas.joined().contains("999"), canvas.joined());
            assertEquals(UiPalette.DISABLED, canvas.color("List for sale"));
            assertEquals(-1, view.press(49, 0, false));
            assertEquals(22, view.press(22, 0, false), "the price can still be changed");
        }
    }

    @Test
    void aCurrencySignStaysWithItsAmount() {
        view.arrange(OWNER, with(ready(), entry(22, "Price per purchase: $5.00", "Click to type a price"),
                entry(49, "List for sale", "Buyers pay $5.00 and get 16 items.\nYou put in 64 items = 4 purchases."
                        + "\nGross: $20.00\nTax: $0.50 (2.50%)\nNet payout: $19.50")), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("$5.00", "$20.00", "-$0.50 tax (2.5%)", "$19.50")) {
            assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
        }
        assertFalse(canvas.joined().contains("coins"), canvas.joined());
    }

    @ParameterizedTest
    @CsvSource({"2 coins, 0 coins (0.00%), 8 coins, 8 coins", "$2.00, $0.00 (0.00%), $8.00, $8.00", "2 coins, 0 coins (5.00%), 8 coins, 8 coins"})
    void aZeroDeductionDoesNotShowNegativeZero(String price, String tax, String payout, String amount) {
        view.arrange(OWNER, with(ready(), entry(22, "Price per purchase: " + price, "Click to type a price"),
                entry(31, "Put in stock: 64 items", "Click to type an amount"),
                entry(49, "List for sale", "Buyers pay " + price + " and get 16 items.\nYou put in 64 items = 4 purchases."
                        + "\nGross: " + payout + "\nTax: " + tax + "\nNet payout: " + payout)), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("You earn"), canvas.joined());
        assertTrue(canvas.shows(amount), canvas.joined());
        assertFalse(canvas.joined().contains(" tax"), canvas.joined());
    }

    @Test
    void morePurchasesThanFitAreCounted() {
        view.arrange(OWNER, crowded(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("10000 purchases of 1"), canvas.joined());
        long drawn = canvas.stacks.stream().filter(stack -> stack.stack().is(Items.OAK_LOG)).count() - 3;
        assertTrue(drawn > 1);
        assertTrue(canvas.shows("+" + (10000 - drawn)), canvas.joined());
        assertFalse(canvas.joined().contains("left over"));
    }

    @Test
    void aPurchaseCarriesItsCountAboveTheItemAndBelowTooltips() {
        view.arrange(OWNER, ready(), "", 0);
        ViewCanvas canvas = draw(-1);
        List<ViewCanvas.Text> counts = canvas.texts.stream().filter(text -> text.value().equals("16") && text.scale() == 1).toList();
        assertEquals(4, counts.size(), "only the purchases carry a count");
        assertTrue(counts.stream().allMatch(text -> text.z() > 150 && text.z() < 400), counts.toString());
    }

    @Test
    void withoutAnItemTheChoiceStandsOutAndTheRestSaysWhatIsMissing() {
        MenuLayout layout = view.arrange(OWNER, empty(), "", 0);
        assertTrue(view.needsItem());
        ViewCanvas canvas = draw(-1);
        assertTrue(outlined(canvas, rect(cell(layout, 4)), UiPalette.CYAN));
        assertEquals(UiPalette.TEXT, canvas.color("Choose an item"));
        assertEquals(UiPalette.TEXT, canvas.color("Choose an item first"), "the stock gives its reason");
        assertEquals(UiPalette.CYAN, canvas.color("Type a price"));
        for (String problem : List.of("Choose an item in your inventory", "Set a price per purchase")) {
            assertTrue(canvas.texts.stream().anyMatch(text -> text.value().equals(problem) && text.color() == UiPalette.RED), problem);
        }
        assertEquals(UiPalette.DISABLED, canvas.color("List for sale"));
        assertTrue(canvas.stacks.stream().noneMatch(stack -> stack.stack().is(Items.OAK_LOG)), "the placeholder pane is not an item");
        assertFalse(canvas.joined().contains("0 purchases"));
        assertFalse(canvas.joined().contains("You earn"));
    }

    @Test
    void anItemCannotPretendToBeTheEmptyStep() {
        view.arrange(OWNER, with(ready(), entry(4, "Choose an item", "Click one in your inventory\nClick another inventory item to change")), "", 0);
        assertFalse(view.needsItem());
        assertTrue(draw(-1).stacks.stream().anyMatch(stack -> stack.stack().is(Items.OAK_LOG)));
        view.arrange(OWNER, with(ready(), entry(4, "Oak Log", "")), "", 0);
        assertFalse(view.needsItem());
        view.arrange(OWNER, List.of(), "", 0);
        assertTrue(view.needsItem());
    }

    @Test
    void possibleActionsForwardTheirSlotForBothMouseButtons() {
        for (Rect area : List.of(OWNER, SKETCH, new Rect(0, 0, 364, 152))) {
            view.arrange(area, ready(), "", 0);
            for (int slot : SLOTS) {
                int expected = slot == 4 ? -1 : slot;
                assertEquals(expected, view.press(slot, 0, false));
                assertEquals(expected, view.press(slot, 1, false), "Right click takes ten coins at once");
                assertEquals(-1, view.press(slot, 0, true));
            }
            assertEquals(-1, view.press(12, 0, false));
            assertEquals(-1, view.press(-1, 0, false));
        }
    }

    @Test
    void impossibleActionsDoNothingAndLookDisabled() {
        view.arrange(OWNER, empty(), "", 0);
        for (int slot : List.of(4, 11, 20, 28, 29, 31, 33, 34, 35, 49)) {
            assertEquals(-1, view.press(slot, 0, false), "Slot " + slot);
        }
        assertEquals(13, view.press(13, 0, false));
        assertEquals(22, view.press(22, 0, false));
        assertEquals(UiPalette.DISABLED, draw(20).color("-1 coin"));
        assertEquals(UiPalette.TEXT, draw(-1).color("+1 coin"));
        assertEquals(2, draw(-1).icons(Icon.PEN).size(), "an amount without a pen cannot be typed");
    }

    @Test
    void theListButtonIsTheOnlyPrimaryOneAndWaitsForTheServer() {
        Rect submit = rect(cell(view.arrange(OWNER, ready(), "", 0), 49));
        Rect face = new Rect(submit.x() + 1, submit.y(), submit.width() - 2, submit.height());
        assertTrue(draw(-1).fills(face, UiPalette.CYAN));
        assertEquals(1, draw(-1).fills.stream().filter(fill -> fill.color() == UiPalette.CYAN && fill.area().height() > 10
                && fill.area().width() > 10).count());

        view.arrange(OWNER, processing(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertFalse(canvas.fills(face, UiPalette.CYAN));
        assertEquals(UiPalette.DISABLED, canvas.color("Processing..."));
        assertTrue(canvas.shows("4 purchases of 16"), "the picture stays while the server is busy");
        assertFalse(canvas.joined().contains("You earn"), "no payout the server does not send");
        assertEquals(-1, view.press(49, 0, false));
        assertEquals(-1, view.press(49, 0, true));
    }

    @Test
    void tooLittleStockIsShownAsAProblem() {
        view.arrange(OWNER, tooLittle(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(red(canvas).contains("You put in 12 items, a purchase needs 16."), canvas.joined());
        assertEquals(UiPalette.RED, canvas.color("0 purchases"));
        assertEquals(-1, view.press(49, 0, false));

        view.arrange(OWNER, with(ready(), entry(49, "List for sale", OFFER + "\nYou put in 70 items = 4 purchases.\nTotal is too large")), "", 0);
        assertEquals("Total is too large", red(draw(-1)));
        assertEquals(49, view.press(49, 0, false), "the server decides, as before");
    }

    @Test
    void purchasesAreOnlyGreenWhileTheyCanBeListed() {
        view.arrange(OWNER, ready(), "", 0);
        assertEquals(UiPalette.GREEN, draw(-1).color("4 purchases of 16"));
        view.arrange(OWNER, with(ready(), entry(49, "List for sale", "You have only 12 of this item")), "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.MUTED, canvas.color("4 purchases of 16"));
        assertTrue(canvas.fills.stream().noneMatch(fill -> fill.color() == UiPalette.GREEN));
        assertEquals("You have only 12 of this item", red(canvas));
    }

    @Test
    void allIsMarkedOnceEverythingIsInTheShop() {
        Rect all = rect(cell(view.arrange(OWNER, ready(), "", 0), 35));
        assertFalse(outlined(draw(-1), all, UiPalette.CYAN));
        assertTrue(outlined(draw(35), all, UiPalette.CYAN));
        view.arrange(OWNER, with(ready(), entry(31, "Put in stock: 128 items", "Click to type an amount")), "", 0);
        assertTrue(outlined(draw(-1), all, UiPalette.CYAN));
    }

    @Test
    void goldIsKeptForCoinAmounts() {
        view.arrange(OWNER, ready(), "", 0);
        List<String> gold = draw(-1).texts.stream().filter(text -> text.color() == UiPalette.GOLD).map(ViewCanvas.Text::value).sorted().toList();
        assertEquals(List.of("20", "20", "20", "20", "20 coins", "76 coins"), gold, "the price on all four purchases, the price field and the payout");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 109, 210})
    void tinyAreasAndMissingEntriesAreHarmless(int size) {
        assertDoesNotThrow(() -> {
            for (List<MenuEntry> entries : List.of(ready(), empty(), List.<MenuEntry>of(), List.of(entry(13, "Items per purchase: 1", "")),
                    with(ready(), entry(13, "Items per purchase: 0", ""), entry(31, "Put in stock: Unlimited", ""), entry(22, "", ""),
                            entry(49, "List for sale", "Net payout: "), entry(35, "", "")))) {
                view.arrange(new Rect(0, 0, size, size), entries, "", 0);
                draw(-1);
                view.arrange(OWNER, entries, "", 0);
                draw(-1);
                view.arrange(SKETCH, entries, "", 0);
                draw(-1);
            }
        });
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(slot == 4 ? Items.OAK_LOG : Items.LIME_DYE, 16), pointed);
        return canvas;
    }

    private static boolean outlined(ViewCanvas canvas, Rect box, int color) {
        return canvas.fills(new Rect(box.x() + 1, box.y(), box.width() - 2, 1), color);
    }

    private static String red(ViewCanvas canvas) {
        return String.join(" ", canvas.texts.stream().filter(text -> text.color() == UiPalette.RED).map(ViewCanvas.Text::value).toList());
    }

    private static List<MenuEntry> crowded() {
        return with(ready(), entry(13, "Items per purchase: 1", "Click to type a number"),
                entry(31, "Put in stock: 10000 items", "Click to type an amount"),
                entry(49, "List for sale", "Buyers pay 20 coins and get 1 item.\nYou put in 10000 items = 10000 purchases."
                        + "\nGross: 200,000 coins\nTax: 10,000 coins (5.00%)\nNet payout: 190,000 coins"));
    }

    private static List<MenuEntry> tooLittle() {
        return with(ready(), entry(31, "Put in stock: 12 items", "Click to type an amount"),
                entry(49, "List for sale", "You put in 12 items, a purchase needs 16."));
    }

    private static List<MenuEntry> processing() {
        return with(ready(), entry(49, "Processing...", ""));
    }

    private static List<MenuEntry> ready() {
        Map<Integer, MenuEntry> entries = new TreeMap<>();
        put(entries, 4, "Oak Log", "Click another inventory item to change");
        put(entries, 10, "-16", "Click to set 1 item");
        put(entries, 11, "-1", "Click to set 15 items");
        put(entries, 13, "Items per purchase: 16", "What a buyer gets each time\nClick to type a number");
        put(entries, 15, "+1", "Click to set 17 items");
        put(entries, 16, "+16", "Click to set 32 items");
        put(entries, 20, "-1 coin", "Left: set 19 coins\nRight: set 10 coins");
        put(entries, 22, "Price per purchase: 20 coins", "What a buyer pays each time\nClick to type a price");
        put(entries, 24, "+1 coin", "Left: set 21 coins\nRight: set 30 coins");
        put(entries, 28, "-10", "Click to set 60 items");
        put(entries, 29, "-1", "Click to set 69 items");
        put(entries, 31, "Put in stock: 70 items", "Click to type an amount");
        put(entries, 33, "+1", "Click to set 71 items");
        put(entries, 34, "+10", "Click to set 80 items");
        put(entries, 35, "All (128)", "");
        put(entries, 40, "Category: Building", "Click to change");
        put(entries, 45, "Back", "");
        put(entries, 49, "List for sale", OFFER + "\nYou put in 70 items = 4 purchases, 6 items left over."
                + "\nGross: 80 coins\nTax: 4 coins (5.00%)\nNet payout: 76 coins");
        return List.copyOf(entries.values());
    }

    private static List<MenuEntry> empty() {
        String first = "Unavailable: choose an item first";
        return with(ready(),
                entry(4, "Choose an item", "Click one in your inventory"),
                entry(10, "-16", "Unavailable: at least 1 item"),
                entry(11, "-1", "Unavailable: at least 1 item"),
                entry(13, "Items per purchase: 1", "What a buyer gets each time\nClick to type a number"),
                entry(20, "-1 coin", "Unavailable: no price set yet"),
                entry(22, "Price per purchase: not set", "What a buyer pays each time\nClick to type a price"),
                entry(28, "-10", first), entry(29, "-1", first), entry(31, "Put in stock: 0 items", first),
                entry(33, "+1", first), entry(34, "+10", first), entry(35, "All (0)", first),
                entry(49, "List for sale", "Choose an item in your inventory\nSet a price per purchase"));
    }

    private static List<MenuEntry> expensive() {
        return with(ready(),
                entry(4, "Enchanted Netherite Chestplate of the Ancient Guardians", "Click another inventory item to change"),
                entry(13, "Items per purchase: 10000", "What a buyer gets each time\nClick to type a number"),
                entry(22, "Price per purchase: 1,234,567.89 coins", "What a buyer pays each time\nClick to type a price"),
                entry(31, "Put in stock: 10000 items", "Click to type an amount"),
                entry(35, "All (10000)", ""),
                entry(40, "Category: Miscellaneous", "Click to change"),
                entry(49, "List for sale", "Buyers pay 1,234,567.89 coins and get 10000 items.\nYou put in 10000 items = 1 purchase."
                        + "\nGross: 1,234,567.89 coins\nTax: 61,728.39 coins (5.00%)\nNet payout: 1,172,839.50 coins"));
    }

    private static List<MenuEntry> with(List<MenuEntry> entries, MenuEntry... changes) {
        Map<Integer, MenuEntry> merged = new TreeMap<>();
        entries.forEach(entry -> merged.put(entry.slot(), entry));
        for (MenuEntry change : changes) {
            merged.put(change.slot(), change);
        }
        return List.copyOf(merged.values());
    }

    private static void put(Map<Integer, MenuEntry> entries, int slot, String name, String lore) {
        entries.put(slot, entry(slot, name, lore));
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role("Sell an item", 6, slot));
    }

    private static Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow();
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static void assertApart(Rect area, List<Rect> rects) {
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
