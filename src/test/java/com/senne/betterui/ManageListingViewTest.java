package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.StockDesk.Amount;
import com.senne.betterui.StockDesk.Way;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;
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

class ManageListingViewTest {
    private static final Rect LARGE = new Rect(37, 21, 660, 350);
    // The view of the owner's window of 667 by 393.
    private static final Rect OWNER = new Rect(58, 71, 551, 271);
    private static final Rect SMALL = new Rect(37, 21, 244, 150);
    private static final int[] PRESETS = {1, 16, 64};
    private static final int BUNDLE = 18;
    private static final int PRICE = 16;
    private static final int FEATURE = 25;
    private static final int BACK = 27;
    private static final int REMOVE = 34;

    private long now = 1000;
    private boolean animated = true;
    private final ManageListingView view = new ManageListingView(() -> now, () -> animated);

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void onlyTakesOverAListingWithTerms() {
        assertTrue(ManageListingView.supports(shop(64, 0).entries()));
        assertTrue(ManageListingView.supports(old(64, 0).entries()));
        assertFalse(ManageListingView.supports(List.of()));
        assertFalse(ManageListingView.supports(new Menu().put(4, "No longer available").put(BACK, "Back").entries()));
        assertFalse(ManageListingView.supports(shop(64, 0).without(4).entries()));
        assertTrue(view.ownHeading());
        assertNull(view.searchFrame());
    }

    @ParameterizedTest
    @EnumSource(Amount.class)
    void everyAmountGoesToItsOwnSlot(Amount amount) {
        for (Menu menu : List.of(shop(64, 200), old(64, 200))) {
            arrange(LARGE, menu);
            assertEquals(-1, view.press(1000 + amount.ordinal(), 0, false));
            assertEquals(19 + amount.ordinal(), view.press(ManageListingView.TAKE, 0, false));
            assertEquals(10 + amount.ordinal(), view.press(ManageListingView.ADD, 0, false));
        }
    }

    @ParameterizedTest
    @EnumSource(Amount.class)
    void aMissingOrRefusedAmountIsNeverSent(Amount amount) {
        for (int slot : new int[] {10 + amount.ordinal(), 19 + amount.ordinal()}) {
            int button = slot < 19 ? ManageListingView.ADD : ManageListingView.TAKE;
            int other = slot < 19 ? ManageListingView.TAKE : ManageListingView.ADD;
            arrange(LARGE, shop(64, 200).without(slot));
            view.press(1000 + amount.ordinal(), 0, false);
            assertEquals(-1, view.press(button, 0, false));
            assertTrue(view.press(other, 0, false) > 0);
            // Something else on that place is not an amount either.
            arrange(LARGE, shop(64, 200).put(slot, "Buy 16 items"));
            assertEquals(-1, view.press(button, 0, false));
        }
        arrange(LARGE, shop(0, 0));
        assertEquals(-1, view.press(ManageListingView.TAKE, 0, false));
        assertEquals(-1, view.press(ManageListingView.ADD, 0, false));
    }

    @Test
    void termsAndButtonsGoToTheirSlotOnlyWhenOffered() {
        arrange(LARGE, shop(64, 0));
        for (int slot : new int[] {BUNDLE, PRICE, FEATURE, BACK, REMOVE}) {
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(-1, view.press(slot, 0, true), "shift " + slot);
        }
        for (int slot : new int[] {4, 10, 13, 19, 22, 31, 36, 71, 1007, -1}) {
            assertEquals(-1, view.press(slot, 0, false), "slot " + slot);
        }
        for (int slot : new int[] {BUNDLE, PRICE, FEATURE, BACK, REMOVE}) {
            MenuLayout layout = arrange(LARGE, shop(64, 0).without(slot));
            assertEquals(-1, view.press(slot, 0, false));
            assertTrue(layout.cells().stream().noneMatch(cell -> cell.slot() == slot));
        }
        for (int slot : new int[] {FEATURE, BACK, REMOVE}) {
            MenuLayout layout = arrange(LARGE, shop(64, 0).put(slot, "Something else"));
            assertEquals(-1, view.press(slot, 0, false));
            assertTrue(layout.cells().stream().noneMatch(cell -> cell.slot() == slot), "a button without a picture " + slot);
        }
        arrange(LARGE, featured());
        assertEquals(-1, view.press(FEATURE, 0, false));
    }

    @Test
    void whileTheServerIsBusyOnlyBackWorks() {
        arrange(LARGE, shop(64, 200).put(31, "Processing..."));
        for (int id : new int[] {BUNDLE, PRICE, FEATURE, REMOVE, ManageListingView.TAKE, ManageListingView.ADD}) {
            assertEquals(-1, view.press(id, 0, false), "id " + id);
        }
        assertEquals(BACK, view.press(BACK, 0, false));
        ViewCanvas canvas = draw(LARGE, shop(64, 200).put(31, "Processing..."), -1);
        assertTrue(canvas.shows("Saving..."));
        assertFalse(canvas.shows("Processing..."), "the same news twice");
    }

    @Test
    void theChosenAmountStaysUntilThePlayerPicksAnother() {
        arrange(LARGE, shop(64, 0));
        assertEquals(20, view.press(ManageListingView.TAKE, 0, false));
        view.press(1003, 0, false);
        view.reset();
        arrange(LARGE, shop(48, 0));
        assertEquals(22, view.press(ManageListingView.TAKE, 0, false));
        view.reset();
        arrange(LARGE, shop(0, 0));
        arrange(LARGE, shop(500, 0));
        assertEquals(22, view.press(ManageListingView.TAKE, 0, false));
    }

    @Test
    void aTypedAmountCanBeRestored() {
        view.restoreTypedAmount();
        arrange(LARGE, shop(64, 200));
        assertEquals(23, view.press(ManageListingView.TAKE, 0, false));
        assertEquals(14, view.press(ManageListingView.ADD, 0, false));
        view.press(1000, 0, false);
        view.restoreTypedAmount();
        arrange(LARGE, shop(0, 0));
        assertEquals(-1, view.press(ManageListingView.TAKE, 0, false), "nothing to take out");
    }

    @Test
    void theFirstAmountIsOneThatWorksAlsoWhenTheServerStartsBusy() {
        arrange(LARGE, shop(64, 0).put(31, "Processing..."));
        arrange(LARGE, shop(64, 0));
        assertEquals(20, view.press(ManageListingView.TAKE, 0, false));

        ManageListingView few = new ManageListingView();
        few.arrange(LARGE, shop(5, 0).entries(), "", 0);
        assertEquals(22, few.press(ManageListingView.TAKE, 0, false));
    }

    @Test
    void cellsFollowTheOrderOfTheScreenAndTheInventoryIsNoStop() {
        List<Integer> expected = new ArrayList<>(List.of(18, 16, 1000, 1001, 1002, 1003, 1004, 1005, 1006, 25, 34, 27, 4));
        IntStream.rangeClosed(36, 71).forEach(expected::add);
        assertEquals(expected, arrange(LARGE, shop(64, 0)).cells().stream().map(Cell::slot).toList());
        assertTrue(IntStream.rangeClosed(36, 71).noneMatch(view::focusable));
        assertTrue(expected.subList(0, 13).stream().allMatch(view::focusable));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "524, 172", "364, 172", "325, 150", "244, 150", "228, 130"})
    void everyActionIsOnSomePage(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        List<Integer> found = new ArrayList<>();
        int pages = arrange(area, shop(64, 200)).pages();
        for (int page = 0; page < pages; page++) {
            view.arrange(area, shop(64, 200).entries(), "", page).cells().forEach(cell -> found.add(cell.slot()));
        }
        assertTrue(found.containsAll(List.of(18, 16, 1000, 1001, 1002, 1003, 1004, 1005, 1006, 25, 34, 27, 4)), found.toString());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void saysEverythingOfTheSketchInFull(boolean owner) {
        ViewCanvas canvas = draw(owner ? OWNER : LARGE, shop(64, 0), -1);
        for (String text : List.of("Manage Steak", "Steak", "What buyers see", "x16", "1.25 coins each", "For sale", "0 sold",
                "500 coins", "The deal", "Click a box to change it", "A buyer gets", "and pays", "16", "20", "coins",
                "In your shop", "With you", "None left", "Amount", "1", "64", "All", "Type...", "Take out", "Add", "You have none")) {
            assertTrue(canvas.shows(text), "Missing: " + text + " in " + canvas.joined());
        }
        if (!owner) {
            for (String text : List.of("Stock", "64 items = 4 purchases", "Buyers can buy 4 more times", "What you take out goes to your inbox",
                    "Put on top for a day")) {
                assertTrue(canvas.shows(text), "Missing: " + text + " in " + canvas.joined());
            }
        }
        assertTrue(canvas.texts.stream().noneMatch(text -> text.value().endsWith("...") && !text.value().equals("Type...")), canvas.joined());
        for (Icon icon : List.of(Icon.EYE, Icon.STAR, Icon.MAIL, Icon.BACK, Icon.BIN)) {
            assertEquals(1, canvas.icons(icon).size(), icon.name());
        }
        assertEquals(2, canvas.icons(Icon.PEN).size());
    }

    @Test
    void sizesDifferSoThatTheMainThingsStandOut() {
        ViewCanvas canvas = draw(LARGE, shop(64, 0), -1);
        assertEquals(3, largest(canvas, "16"));
        assertEquals(3, largest(canvas, "20"));
        assertEquals(3, largest(canvas, "x16"));
        assertEquals(2, largest(canvas, "Steak"));
        assertEquals(1, largest(canvas, "Amount"));
        assertEquals(80, canvas.stacks.stream().mapToInt(stack -> stack.area().width()).max().orElseThrow());
        assertEquals(64, draw(OWNER, shop(64, 0), -1).stacks.stream().mapToInt(stack -> stack.area().width()).max().orElseThrow());
        assertFalse(canvas.quads().isEmpty(), "the glow behind the item");
    }

    @Test
    void thePileAndItsNumberBelongTogetherLikeTheCoinsAndThePrice() {
        ViewCanvas canvas = draw(LARGE, shop(64, 0), -1);
        int pile = canvas.stacks.stream().filter(stack -> stack.area().width() == 32).mapToInt(stack -> stack.area().right()).max().orElseThrow();
        Rect prices = cell(LARGE, shop(64, 0), PRICE);
        int coins = canvas.icons(Icon.COIN).stream().filter(coin -> prices.contains(coin.x(), coin.y())).mapToInt(Rect::right).max().orElseThrow();
        int number = large(canvas, "16").x() - pile;
        int price = large(canvas, "20").x() - coins;
        assertTrue(number >= 8 && Math.abs(number - price) <= 3, number + " and " + price);
    }

    private static ViewCanvas.Text inside(ViewCanvas canvas, Rect box, String value) {
        return canvas.texts.stream().filter(text -> text.value().equals(value) && text.area().equals(text.area().intersect(box)))
                .findFirst().orElseThrow(() -> new AssertionError("Missing: " + value + " in: " + canvas.joined()));
    }

    private static Rect large(ViewCanvas canvas, String value) {
        return canvas.texts.stream().filter(text -> text.value().equals(value) && text.scale() == 3).findFirst().orElseThrow().area();
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "660, 320", "660, 306"})
    void theLetterLineKeepsItsPlaceBelowEveryReason(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        ManageLayout.Stock stock = ManageLayout.of(area, 0).stock();
        assertEquals(ManageLayout.LARGE_SLOT, stock.slotSize());
        List<Integer> places = new ArrayList<>();
        for (Menu menu : List.of(shop(64, 0), shop(5, 3), shop(0, 0), old(5, 3))) {
            for (Amount amount : Amount.values()) {
                press(area, menu, 1000 + amount.ordinal());
                places.add(draw(area, menu, -1).text("What you take out goes to your inbox").area().y());
            }
        }
        int top = places.getFirst();
        assertEquals(List.of(top), places.stream().distinct().toList());
        assertTrue(top >= Math.max(stock.takeReason().bottom(), stock.add().bottom()) + 4, "below the reason and the buttons");
        assertTrue(top + 8 + 4 <= stock.panel().bottom());
        if (height == 350) {
            int above = top - stock.left().bottom();
            int below = stock.panel().bottom() - top - 8;
            assertTrue(Math.abs(above - below) <= 1, above + " above, " + below + " below");
        }
    }

    @Test
    void theAmountLiesOverTheItemAndBelowTooltips() {
        for (Rect area : List.of(LARGE, OWNER, SMALL)) {
            ViewCanvas canvas = draw(area, shop(64, 0), -1);
            float z = canvas.text("x16").z();
            assertTrue(z >= 200 && z < 400, "z " + z);
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "660, 300", "551, 271", "524, 238", "524, 172", "364, 172", "325, 150", "244, 150", "228, 130"})
    void drawingStaysInsideTheAreaAndNoTextsMeet(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (Menu menu : List.of(shop(64, 0), shop(70, 200), shop(5, 3), shop(0, 0), shop(16, 64), shop(999_999, 2304), old(64, 200),
                old(0, 0), featured(), shop(64, 200).put(31, "Processing..."), expensive(), shop(64, 200).without(FEATURE).without(BUNDLE))) {
            for (Amount amount : Amount.values()) {
                int pages = arrange(area, menu).pages();
                view.press(1000 + amount.ordinal(), 0, false);
                for (int page = 0; page < pages; page++) {
                    ViewCanvas canvas = draw(area, menu, -1, page);
                    canvas.assertInside(area);
                    canvas.assertTextsApart();
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "364, 172", "244, 150", "228, 130"})
    void numbersAreNeverCutOff(int width, int height) {
        ViewCanvas canvas = draw(new Rect(37, 21, width, height), expensive(), -1);
        assertTrue(canvas.shows("1,234,567.89"), canvas.joined());
        assertTrue(canvas.shows("1024"), canvas.joined());
        assertTrue(canvas.shows("x1024"), canvas.joined());
        assertEquals(width == 660, canvas.shows("123456 sold"), "whole or only in the tooltip");
        assertTrue(canvas.texts.stream().allMatch(text -> text.scale() >= 1), canvas.texts.toString());
        assertTrue(view.describe(4, slot -> ItemStack.EMPTY).contains("123456 sold"));
    }

    @Test
    void aSmallWindowKeepsThePicturesAndTheUnitOfThePrice() {
        ViewCanvas canvas = draw(SMALL, shop(64, 0), -1);
        assertEquals(3, largest(canvas, "16"));
        ManageLayout.Box pays = ManageLayout.of(SMALL, 0).deal().pays();
        ViewCanvas.Text price = inside(canvas, pays.box(), "20");
        Rect unit = inside(canvas, pays.box(), "coins").area();
        assertTrue(price.scale() >= 1 && unit.right() <= pays.value().right(), price + " and " + unit);
        int larger = Math.round(price.area().width() * (price.scale() + 1) / price.scale());
        assertTrue(price.scale() == 3 || unit.right() - price.area().width() + larger > pays.value().right(), "room for a larger price");
        assertEquals(3, canvas.stacks.stream().filter(stack -> stack.area().width() == 16).count(), "a pile of three");
        assertTrue(canvas.icons(Icon.COIN).size() >= 3);
    }

    @Test
    void thePricePerItemAlwaysSaysSo() {
        for (Rect area : List.of(LARGE, OWNER, SMALL)) {
            List<String> each = draw(area, expensive(), -1).texts.stream().map(ViewCanvas.Text::value)
                    .filter(text -> text.contains("1,205.63")).toList();
            assertTrue(each.stream().allMatch(text -> text.endsWith(" each")), each.toString());
        }
        assertTrue(draw(OWNER, expensive(), -1).shows("about 1,205.63 each"));
    }

    @Test
    void anOlderServerSellsOneAtATimeAndOnlyThePriceHasAPencil() {
        ViewCanvas canvas = draw(LARGE, old(64, 200), BUNDLE);
        assertTrue(canvas.shows("1"));
        assertFalse(canvas.shows("x1"));
        assertEquals(1, canvas.icons(Icon.PEN).size());
        assertTrue(canvas.shows("Click the price to change it"));
        assertTrue(canvas.shows("64 items = 64 purchases"));
        assertEquals(List.of(1), canvas.stacks.stream().filter(stack -> stack.stack().is(Items.COOKED_BEEF) && stack.area().width() == 32)
                .map(stack -> stack.stack().getCount()).toList(), "a pile of one");
    }

    @Test
    void theShopIsAContainerWithRealStacks() {
        assertEquals(List.of(64, 64, 22), shopStacks(shop(150, 0)));
        assertEquals(List.of(64), shopStacks(shop(64, 0)));
        assertEquals(List.of(), shopStacks(shop(0, 0)));
        assertEquals(27, shopStacks(shop(27 * 64, 0)).size());

        ViewCanvas more = draw(LARGE, shop(30 * 64 + 1, 0), -1);
        assertTrue(more.shows("+5"), more.joined());
        assertTrue(more.text("+5").z() > 200);
        assertTrue(draw(LARGE, shop(999_999, 0), -1).texts.stream().anyMatch(text -> text.value().equals("+")));
    }

    @Test
    void theBarCountsPurchasesInTheirColor() {
        assertPieces(shop(64, 0), 4, 5, UiPalette.GREEN);
        assertPieces(shop(47, 0), 2, 5, UiPalette.ORANGE);
        assertPieces(shop(5, 0), 0, 5, UiPalette.RED);
        assertPieces(shop(7 * 16, 0), 7, 7, UiPalette.GREEN);
        assertPieces(shop(900, 0), 10, 10, UiPalette.GREEN);
        assertEquals(UiPalette.RED, draw(LARGE, shop(5, 0), -1).color("5 items, too few"));
        assertEquals(UiPalette.RED, draw(LARGE, shop(5, 0), -1).color("Add 11 to sell again"));
        assertEquals(UiPalette.RED, draw(LARGE, shop(0, 0), -1).color("Sold out"));
        assertTrue(draw(LARGE, shop(16, 0), -1).shows("Buyers can buy 1 more time"));
    }

    @Test
    void otherItemsOfThePlayerAreDimAndTheListedOnesAreNot() {
        Menu menu = shop(64, 40);
        menu.stacks.put(50, new ItemStack(Items.DIRT, 12));
        ViewCanvas canvas = draw(LARGE, menu, -1);
        assertEquals(List.of(cell(LARGE, menu, 50)), dimmed(canvas));
        assertTrue(canvas.shows("40 items"));

        // The server knows of items that this client cannot match.
        Menu unknown = shop(64, 40);
        unknown.stacks.remove(36);
        unknown.stacks.put(50, new ItemStack(Items.DIRT, 12));
        ViewCanvas unclear = draw(LARGE, unknown, -1);
        assertEquals(List.of(), dimmed(unclear));
        assertTrue(unclear.shows("40 items"));
        assertFalse(unclear.shows("None left"));
    }

    @Test
    void whatIsNotPossibleIsDimWithAReadableReason() {
        press(LARGE, shop(5, 3), 1001);
        ViewCanvas canvas = draw(LARGE, shop(5, 3), ManageListingView.ADD);
        assertEquals(UiPalette.DISABLED, canvas.color("Take out"));
        assertEquals(UiPalette.DISABLED, canvas.color("Add"));
        assertEquals(UiPalette.MUTED, canvas.color("Only 5 in stock"));
        assertEquals(UiPalette.MUTED, canvas.color("You have only 3"));
        assertEquals(UiPalette.DISABLED, canvas.color("64"));
        assertEquals(List.of(UiPalette.CYAN), canvas.texts.stream().filter(text -> text.value().equals("16") && text.scale() == 1)
                .map(ViewCanvas.Text::color).toList());

        press(LARGE, shop(5, 3), 1000);
        canvas = draw(LARGE, shop(5, 3), -1);
        assertEquals(UiPalette.TEXT, canvas.color("Take out"));
        assertFalse(canvas.joined().contains("Only 5"));
    }

    @Test
    void aStockThatChangedMeanwhileAsksToOpenItAgain() {
        Menu menu = shop(64, 0);
        menu.stacks.put(40, new ItemStack(Items.COOKED_BEEF, 20));
        ViewCanvas canvas = draw(LARGE, menu, -1);
        assertTrue(canvas.joined().contains("Go back and open"), canvas.joined());
        assertEquals(-1, view.press(ManageListingView.ADD, 0, false));
    }

    @Test
    void onlyWhatCanBeClickedLightsUp() {
        Menu menu = shop(64, 0);
        for (int id : new int[] {BUNDLE, PRICE, FEATURE}) {
            Rect box = cell(LARGE, menu, id);
            Rect edge = new Rect(box.x() + 1, box.y(), box.width() - 2, 1);
            assertTrue(draw(LARGE, menu, id).fills(edge, UiPalette.CYAN), "hovered " + id);
            assertFalse(draw(LARGE, menu, -1).fills(edge, UiPalette.CYAN), "at rest " + id);
        }
        Rect box = cell(LARGE, featured(), FEATURE);
        assertFalse(draw(LARGE, featured(), FEATURE).fills(new Rect(box.x() + 1, box.y(), box.width() - 2, 1), UiPalette.CYAN));
        assertTrue(draw(LARGE, featured(), -1).shows("On top until"));
    }

    @Test
    void anItemSlidesToTheLetterOnceTheServerMovedIt() {
        slidesToTheLetter(LARGE);
        slidesToTheLetter(OWNER);
    }

    private void slidesToTheLetter(Rect area) {
        Menu before = shop(64, 0);
        draw(area, before, -1);
        int still = steaks(draw(area, before, -1));
        assertEquals(20, view.press(ManageListingView.TAKE, 0, false));
        assertEquals(still, steaks(draw(area, before, -1)), "nothing moves on the click itself");

        now += 100;
        draw(area, before.with(31, "Processing..."), -1);
        now += 400;
        Menu after = shop(48, 0);
        ViewCanvas start = draw(area, after, -1);
        assertEquals(still + 1, steaks(start));
        Rect from = slider(start);
        now += 90;
        Rect half = slider(draw(area, after, -1));
        now += 80;
        ViewCanvas last = draw(area, after, -1);
        Rect to = slider(last);
        assertTrue(from.y() < half.y() && half.y() < to.y(), from + " " + half + " " + to);
        Rect letter = last.icons(Icon.MAIL).getFirst();
        assertTrue(Math.abs(to.x() + 8 - letter.x() - 4) < 4 && Math.abs(to.y() + 8 - letter.y() - 4) < 4, to + " at " + letter);
        now += 10;
        assertEquals(still, steaks(draw(area, after, -1)));
    }

    @Test
    void anAddedItemSlidesFromTheInventoryIntoTheShop() {
        Menu before = shop(64, 40);
        draw(LARGE, before, -1);
        assertEquals(11, view.press(ManageListingView.ADD, 0, false));
        now += 50;
        Menu after = shop(80, 24);
        Rect from = slider(draw(LARGE, after, -1));
        Rect own = cell(LARGE, after, 36);
        assertEquals(own.x() + 1, from.x());
        assertEquals(own.y() + 1, from.y());
        now += 170;
        Rect to = slider(draw(LARGE, after, -1));
        assertTrue(to.x() < from.x() - 200, from + " " + to);
    }

    @Test
    void nothingSlidesForAnotherChange() {
        Menu before = shop(64, 40);
        int still = steaks(draw(LARGE, before, -1));
        // A buyer took 16 while the player only looked.
        assertEquals(still, steaks(draw(LARGE, shop(48, 40), -1)));

        view.press(ManageListingView.ADD, 0, false);
        assertEquals(still, steaks(draw(LARGE, shop(32, 40), -1)), "sold instead of added");
        draw(LARGE, before, -1);
        view.press(ManageListingView.TAKE, 0, false);
        now += ManageListingView.ANSWER_MILLIS + 1;
        assertEquals(still, steaks(draw(LARGE, shop(48, 40), -1)), "too late");

        draw(LARGE, before, -1);
        animated = false;
        view.press(ManageListingView.TAKE, 0, false);
        assertEquals(still, steaks(draw(LARGE, shop(48, 40), -1)), "animations are off");
        animated = true;
        draw(LARGE, before, -1);
        view.press(1004, 0, false);
        assertEquals(23, view.press(ManageListingView.TAKE, 0, false));
        assertEquals(still, steaks(draw(LARGE, shop(48, 40), -1)), "a typed amount has its own screen");
    }

    @Test
    void theNarratorHearsWhatEachPartDoes() {
        Menu menu = shop(64, 0);
        draw(LARGE, menu, -1);
        assertEquals(List.of("A buyer gets 16 items", "Press to change it"), view.describe(BUNDLE, menu::stack));
        assertEquals(List.of("A buyer pays 20 coins", "Press to change it"), view.describe(PRICE, menu::stack));
        assertEquals(List.of("16 items at once", "Chosen", "Add: You have none"), view.describe(1001, menu::stack));
        assertEquals(List.of("Take out 16 items", "Goes to your inbox"), view.describe(ManageListingView.TAKE, menu::stack));
        assertEquals(List.of("Add 16 items", "You have none"), view.describe(ManageListingView.ADD, menu::stack));
        assertEquals(List.of("Put on top for a day", "500 coins"), view.describe(FEATURE, menu::stack));
        assertEquals(List.of("Steak", "16 items for 20 coins", "64 items = 4 purchases", "Buyers can buy 4 more times", "0 sold"),
                view.describe(4, menu::stack));
        assertEquals(List.of(), view.describe(BACK, menu::stack));
        assertEquals(List.of(), view.describe(40, menu::stack));
        view.press(1004, 0, false);
        assertEquals(List.of("Take out: type how many", "Goes to your inbox"), view.describe(ManageListingView.TAKE, menu::stack));

        arrange(LARGE, old(64, 0));
        assertEquals(List.of("A buyer gets 1 item"), view.describe(BUNDLE, menu::stack));
    }

    private void assertPieces(Menu menu, int filled, int places, int color) {
        arrange(LARGE, menu);
        Rect bar = ManageLayout.of(LARGE, 0).stock().pieces();
        List<ViewCanvas.Fill> pieces = draw(LARGE, menu, -1).fills.stream()
                .filter(fill -> fill.area().y() == bar.y() && fill.area().height() == bar.height()
                        && bar.contains(fill.area().x(), fill.area().y())).toList();
        assertEquals(places, pieces.size());
        assertEquals(filled, pieces.stream().filter(piece -> piece.color() == color).count());
    }

    private List<Integer> shopStacks(Menu menu) {
        Rect grid = ManageLayout.of(LARGE, 0).stock().shop().grid();
        return draw(LARGE, menu, -1).stacks.stream().filter(stack -> grid.contains(stack.area().x(), stack.area().y()))
                .map(stack -> stack.stack().getCount()).toList();
    }

    private static int steaks(ViewCanvas canvas) {
        return (int) canvas.stacks.stream().filter(stack -> stack.stack().is(Items.COOKED_BEEF)).count();
    }

    // The moving item is the only one lifted above the others.
    private static Rect slider(ViewCanvas canvas) {
        List<ViewCanvas.Stack> lifted = canvas.stacks.stream().filter(stack -> stack.z() > 220).toList();
        assertEquals(1, lifted.size());
        assertTrue(lifted.getFirst().z() < 400);
        return lifted.getFirst().area();
    }

    private static List<Rect> dimmed(ViewCanvas canvas) {
        return canvas.fills.stream().filter(fill -> fill.z() >= 200)
                .map(fill -> new Rect(fill.area().x() - 1, fill.area().y() - 1, fill.area().width() + 2, fill.area().height() + 2)).toList();
    }

    private static float largest(ViewCanvas canvas, String value) {
        return (float) canvas.texts.stream().filter(text -> text.value().equals(value)).mapToDouble(ViewCanvas.Text::scale).max().orElseThrow();
    }

    private Rect cell(Rect area, Menu menu, int id) {
        return arrange(area, menu).cells().stream().filter(cell -> cell.slot() == id).findFirst()
                .map(cell -> new Rect(cell.x(), cell.y(), cell.width(), cell.height())).orElseThrow();
    }

    private void press(Rect area, Menu menu, int id) {
        arrange(area, menu);
        view.press(id, 0, false);
    }

    private MenuLayout arrange(Rect area, Menu menu) {
        return view.arrange(area, menu.entries(), "", 0);
    }

    private ViewCanvas draw(Rect area, Menu menu, int pointed) {
        return draw(area, menu, pointed, 0);
    }

    private ViewCanvas draw(Rect area, Menu menu, int pointed, int page) {
        view.arrange(area, menu.entries(), "", page);
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, menu::stack, pointed);
        return canvas;
    }

    private static String items(long amount) {
        return amount + (amount == 1 ? " item" : " items");
    }

    // The same rules as ShopListingScreen of SimpleEconomy 2.2.0.
    private static Menu shop(long stock, int held) {
        return terms(new Menu(), stock, held, "Steak", 16, "20 coins", "1.25 coins", 0);
    }

    private static Menu expensive() {
        return terms(new Menu(), 9_000_000, 2304, "Netherite Sword of the Very Long Forgotten Kingdom", 1024, "1,234,567.89 coins",
                "about 1,205.63 coins", 123456).put(FEATURE, "Feature listing", "Price: 1,000,000 coins", "Lasts 36h 30m");
    }

    private static Menu featured() {
        return shop(64, 0).put(FEATURE, "Already featured", "Until 2026-12-28 18:00 UTC");
    }

    private static Menu terms(Menu menu, long stock, int held, String name, long size, String price, String each, long sold) {
        List<String> lore = new ArrayList<>(List.of("Price: " + price + " for " + size + " items, " + each + " each",
                "Per purchase: " + items(size), "Stock: " + stock));
        if (stock > 0 && stock < size) {
            lore.add("Sold out: " + stock + " left, a purchase needs " + size);
        }
        lore.add("Sold: " + sold);
        menu.icon(name, (int) Math.min(size, 64), held, lore);
        for (int i = 0; i < PRESETS.length; i++) {
            menu.amount(10 + i, "Restock " + items(PRESETS[i]), held >= PRESETS[i], "you have " + (held == 0 ? "none" : "only " + held));
            menu.amount(19 + i, "Withdraw " + items(PRESETS[i]), stock >= PRESETS[i], (stock == 0 ? "none" : "only " + stock) + " in stock");
        }
        menu.amount(13, held == 0 ? "Restock all" : "Restock all (" + held + ")", held > 0, "you have none");
        menu.amount(22, stock == 0 ? "Withdraw all" : "Withdraw all (" + stock + ")", stock > 0, "none in stock");
        if (held > 0) {
            menu.put(14, "Restock custom amount", "Up to " + items(held));
        }
        if (stock > 0) {
            menu.put(23, "Withdraw custom amount", "Up to " + items(stock));
        }
        return menu.put(BUNDLE, "Items per purchase: " + size, "Now: " + price + " for " + items(size)).buttons();
    }

    // Servers up to 2.1.0 have no items per purchase, no reasons, and send the stock as the count of the icon.
    private static Menu old(long stock, int held) {
        Menu menu = new Menu();
        menu.icon("Steak", Math.clamp(stock, 1, 64), held, List.of("Price: 3 coins each", "Stock: " + stock, "Sold: 0"));
        for (int i = 0; i < PRESETS.length; i++) {
            menu.put(10 + i, "Restock " + PRESETS[i] + (held >= PRESETS[i] ? "" : " unavailable"));
            menu.put(19 + i, "Withdraw " + PRESETS[i] + (stock >= PRESETS[i] ? "" : " unavailable"));
        }
        menu.put(13, "Restock all (" + held + ")" + (held > 0 ? "" : " unavailable"));
        menu.put(22, "Withdraw all (" + stock + ")" + (stock > 0 ? "" : " unavailable"));
        if (held > 0) {
            menu.put(14, "Restock custom amount");
        }
        if (stock > 0) {
            menu.put(23, "Withdraw custom amount");
        }
        return menu.buttons();
    }

    private static final class Menu {
        private final Map<Integer, MenuEntry> entries = new TreeMap<>();
        private final Map<Integer, ItemStack> stacks = new HashMap<>();

        List<MenuEntry> entries() {
            return List.copyOf(entries.values());
        }

        ItemStack stack(int slot) {
            return stacks.getOrDefault(slot, ItemStack.EMPTY);
        }

        Menu put(int slot, String name, String... lore) {
            entries.put(slot, new MenuEntry(slot, name, String.join("\n", lore), MenuKind.Role.CARD));
            return this;
        }

        Menu with(int slot, String name) {
            Menu copy = new Menu();
            copy.entries.putAll(entries);
            copy.stacks.putAll(stacks);
            return copy.put(slot, name);
        }

        Menu without(int slot) {
            entries.remove(slot);
            return this;
        }

        void amount(int slot, String name, boolean possible, String refusal) {
            if (possible) {
                put(slot, name);
            } else {
                put(slot, name, "Unavailable: " + refusal);
            }
        }

        void icon(String name, int count, int held, List<String> lore) {
            put(4, name, lore.toArray(String[]::new));
            ItemStack icon = new ItemStack(Items.COOKED_BEEF, count);
            icon.set(DataComponents.LORE, new ItemLore(lore.stream().<Component>map(Component::literal).toList()));
            stacks.put(4, icon);
            for (int slot = 36, left = held; left > 0; slot++, left -= 64) {
                stacks.put(slot, new ItemStack(Items.COOKED_BEEF, Math.min(left, 64)));
            }
        }

        Menu buttons() {
            return put(PRICE, "Change price", "Now").put(FEATURE, "Feature listing", "Price: 500 coins", "Lasts 24h 0m")
                    .put(BACK, "Back").put(REMOVE, "Remove listing", "Remaining stock goes to /inbox");
        }
    }
}
