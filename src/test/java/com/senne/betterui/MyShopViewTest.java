package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import net.minecraft.client.gui.Font;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MyShopViewTest {
    private static final Rect LARGE = new Rect(13, 48, 660, 350);
    private static final Rect SMALL = new Rect(13, 48, 244, 150);
    private static final int TOOLTIP_Z = 400;

    private final MyShopView view = new MyShopView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theOwnersWindowShowsTheSketch() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Steve's Shop", "5 of 9 places used", "See as buyer", "Inbox", "All shops", "Steak", "x16", "20 coins",
                "4 purchases left", "Golden Apple", "125 coins", "9 purchases left", "Diamond", "x8", "300 coins", "1 purchase left",
                "Ender Pearl", "75 coins", "Sold out: refill", "Blaze Powder", "x32", "40 coins", "3 purchases left", "Sell an item", "4 places free", "Free",
                "One more place", "1000 coins", "Back")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.joined().contains("..."), canvas.joined());
        assertFalse(canvas.shows("x1"));
        assertEquals(2, canvas.text("Steve's Shop").scale());
        assertEquals(3, canvas.texts.stream().filter(text -> text.value().equals("Free")).count());
        assertEquals(1, layout.pages());
        assertNull(layout.pager());
        assertTrue(layout.cells().contains(new Cell(MyShopView.BACK, LARGE.x(), LARGE.bottom() - 20, 72, 20)), "Back stands at the bottom left");
        assertEquals(List.of(0, 1, 2, 3, 4, 46, 6, 7, 8, 48), layout.cells().stream().map(Cell::slot).limit(10).toList());
        for (Icon icon : List.of(Icon.PEN, Icon.EYE, Icon.MAIL, Icon.SHOPS, Icon.PLUS, Icon.BACK)) {
            assertEquals(1, canvas.icons(icon).size(), icon.toString());
        }
        assertEquals(6, canvas.icons(Icon.COIN).size());
    }

    @Test
    void colorsSayHowMuchIsLeft() {
        view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.MUTED, canvas.color("4 purchases left"));
        assertEquals(UiPalette.ORANGE, canvas.color("1 purchase left"));
        assertEquals(UiPalette.RED, canvas.color("Sold out: refill"));
        assertEquals(UiPalette.GOLD, canvas.color("20 coins"));
        assertEquals(List.of(4 / 5.0, 1.0, 1 / 5.0, 0.0, 3 / 5.0), IntStream.range(0, 5).mapToObj(slot -> filled(canvas, slot)).toList());
        assertTrue(outlined(canvas, 3, UiPalette.RED));
        assertFalse(outlined(canvas, 0, UiPalette.RED));
        assertTrue(outlined(canvas, 46, UiPalette.CYAN));
    }

    @Test
    void aSoldOutItemIsDimAndTheOthersAreNot() {
        view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(shaded(canvas, 3));
        assertFalse(shaded(canvas, 0));
    }

    @Test
    void theRedGlowIsOverTheDimItemAndTheOthersAreBehindTheirs() {
        for (Rect area : List.of(LARGE, SMALL)) {
            view.arrange(area, sketch(), "", 0);
            ViewCanvas canvas = draw(-1);
            assertEquals(List.of(200F), glowDepths(canvas, UiPalette.RED));
            assertEquals(List.of(0F), glowDepths(canvas, UiPalette.CYAN));
        }
    }

    @Test
    void textOverAPictureIsAboveItAndBelowTooltips() {
        view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        ViewCanvas.Text amount = canvas.text("x16");
        for (ViewCanvas.Stack stack : canvas.stacks) {
            Rect overlap = amount.area().intersect(stack.area());
            assertTrue(overlap.width() == 0 || overlap.height() == 0 || amount.z() > stack.z());
            assertTrue(stack.z() < TOOLTIP_Z);
        }
        assertTrue(amount.z() < TOOLTIP_Z);
    }

    @Test
    void theServersCountIsNeverDrawnAsAnAmount() {
        List<MenuEntry> entries = ShopBoardTest.shop(0, 9, true);
        entries.set(0, ShopBoardTest.entry(0, "Steak", "Price: 3 coins each\nStock: 64\nSold: 2\nClick to manage"));
        view.arrange(LARGE, entries, "", 0);
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.COOKED_BEEF, 64), -1);
        assertFalse(canvas.shows("64") || canvas.shows("x64") || canvas.shows("x1"), canvas.joined());
        assertTrue(canvas.shows("64 purchases left") && canvas.shows("3 coins"), canvas.joined());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "480, 219", "364, 172", "325, 150", "244, 150", "228, 130", "244, 350", "660, 130"})
    void everythingFitsAtEverySizeAndEveryButtonIsOnSomePage(int width, int height) {
        Rect area = new Rect(13, 48, width, height);
        List<List<MenuEntry>> shops = List.of(sketch(), hard(), ShopBoardTest.shop(0, 9, true), ShopBoardTest.shop(9, 9, true),
                ShopBoardTest.shop(9, 9, false), ShopBoardTest.shop(10, 27, true), ShopBoardTest.shop(38, 45, true), middle(),
                ShopBoardTest.shop(0, 1, false), ShopBoardTest.noShop("Open your shop"), ShopBoardTest.noShop("Processing..."));
        for (List<MenuEntry> entries : shops) {
            TreeSet<Integer> reached = new TreeSet<>();
            int pages = view.arrange(area, entries, "", 0).pages();
            for (int page = 0; page < pages; page++) {
                MenuLayout layout = view.arrange(area, entries, "", page);
                assertEquals(page, layout.page());
                boolean paged = pages > 1 || view.serverPage(true) != -1 || view.serverPage(false) != -1;
                assertEquals(paged ? PageFrame.of(area).pager() : null, layout.pager());
                List<Rect> boxes = new ArrayList<>(layout.cells().stream().map(MyShopViewTest::rect).toList());
                assertTrue(boxes.stream().allMatch(box -> box.width() >= 16 && box.height() >= 16), boxes.toString());
                if (layout.pager() != null) {
                    boxes.add(layout.pager());
                }
                assertApart(area, boxes);
                layout.cells().stream().map(Cell::slot).forEach(reached::add);
                ViewCanvas canvas = draw(layout.cells().getFirst().slot());
                canvas.assertInside(area);
                canvas.assertTextsApart();
                for (ViewCanvas.Text text : canvas.texts) {
                    assertTrue(text.scale() >= 1, text.toString());
                    assertTrue(layout.pager() == null || text.area().intersect(layout.pager()).width() == 0
                            || text.area().intersect(layout.pager()).height() == 0, text + " under the pager");
                }
            }
            ShopBoard board = ShopBoard.of(entries);
            TreeSet<Integer> expected = new TreeSet<>(board.actions());
            board.tiles().forEach(tile -> expected.add(tile.slot()));
            expected.add(MyShopView.BACK);
            for (int slot : new int[]{ShopBoard.PREVIOUS, ShopBoard.NEXT}) {
                assertEquals(expected.remove(slot) ? slot : -1, view.serverPage(slot == ShopBoard.NEXT));
            }
            assertEquals(expected, reached);
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "325, 150", "244, 150", "228, 130"})
    void ordinaryTextsAreNotCutOff(int width, int height) {
        List<MenuEntry> entries = sketch();
        MenuLayout first = view.arrange(new Rect(0, 0, width, height), entries, "", 0);
        StringBuilder shown = new StringBuilder();
        for (int page = 0; page < first.pages(); page++) {
            view.arrange(new Rect(0, 0, width, height), entries, "", page);
            shown.append(draw(-1).joined()).append(' ');
        }
        for (String text : List.of("Steve's Shop", "Steak", "x16", "20", "4 ", "Sold out", "Sell an item", "4 places free", "One more place",
                "1000", "Back", "Golden", "Apple", "Diamond", "Ender", "Pearl", "Blaze", "Powder")) {
            assertTrue(shown.toString().contains(text), "Missing " + text + " in " + shown);
        }
        assertFalse(shown.toString().contains("..."), shown.toString());
    }

    @ParameterizedTest
    @CsvSource({"364, 172, ' coins', ' left'", "325, 150, '', ''"})
    void compactCardsSayTheWholeNameAndWhatIsLeft(int width, int height, String unit, String left) {
        Rect area = new Rect(13, 48, width, height);
        List<Rect> cards = view.arrange(area, sketch(), "", 0).cells().stream().limit(5).map(MyShopViewTest::rect).toList();
        ViewCanvas canvas = draw(-1);
        List<String> expected = List.of("x16 Steak 20" + unit + " 4 buys" + left, "Golden Apple 125" + unit + " 9 buys" + left,
                "x8 Diamond 300" + unit + " 1 buy" + left, "x16 Ender Pearl 75" + unit + " Sold out",
                "x32 Blaze Powder 40" + unit + " 3 buys" + left);
        for (int i = 0; i < cards.size(); i++) {
            Rect card = cards.get(i);
            List<ViewCanvas.Text> inside = canvas.texts.stream().filter(text -> text.area().equals(text.area().intersect(card))).toList();
            assertEquals(expected.get(i), String.join(" ", inside.stream().map(ViewCanvas.Text::value).toList()));
        }
        canvas.assertTextsApart();
    }

    @ParameterizedTest
    @CsvSource({"364, 172", "325, 150"})
    void anAmountOverAPictureHasADarkBacking(int width, int height) {
        view.arrange(new Rect(13, 48, width, height), sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        List<ViewCanvas.Text> amounts = canvas.texts.stream().filter(text -> text.value().matches("x\\d+")).toList();
        assertEquals(4, amounts.size());
        for (ViewCanvas.Text amount : amounts) {
            ViewCanvas.Fill backing = canvas.fills.stream().filter(fill -> fill.z() == amount.z()
                    && (fill.color() & 0xFFFFFF) == (UiPalette.BACKDROP & 0xFFFFFF) && fill.color() >>> 24 >= 0xC0
                    && amount.area().equals(amount.area().intersect(fill.area()))).findFirst()
                    .orElseThrow(() -> new AssertionError(amount.toString()));
            for (ViewCanvas.Text other : canvas.texts) {
                Rect overlap = backing.area().intersect(other.area());
                assertTrue(other == amount || overlap.width() == 0 || overlap.height() == 0, amount + " backing covers " + other);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1,234,567,890.50 coins", "$1,234,567,890.50", "999,999,999,999 gold bars"})
    void aPriceIsWholeOrLeftToTheTooltip(String price) {
        List<MenuEntry> entries = ShopBoardTest.shop(0, 9, true);
        entries.set(0, ShopBoardTest.entry(0, "Steak", "Price: " + price + " each\nStock: 123456789\nSold: 2"));
        for (Rect area : List.of(LARGE, SMALL)) {
            view.arrange(area, entries, "", 0);
            ViewCanvas canvas = draw(-1);
            String amount = ShopFacts.Money.of(price).amount();
            assertTrue(canvas.shows(amount) || canvas.shows(price) || area == SMALL, canvas.joined());
            assertTrue(canvas.texts.stream().filter(text -> text.color() == UiPalette.GOLD)
                    .allMatch(text -> List.of(amount, price, "1000", "1000 coins").contains(text.value())), canvas.joined());
            assertEquals(List.of("Steak", price + " each", "123456789 purchases left"), describe(0));
            canvas.assertInside(area);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 coin", "5 gems", "$5.00"})
    void aPriceKeepsItsOwnUnit(String price) {
        List<MenuEntry> entries = ShopBoardTest.shop(0, 9, true);
        entries.set(0, ShopBoardTest.entry(0, "Steak", "Price: " + price + " each\nStock: 64\nSold: 2"));
        view.arrange(LARGE, entries, "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(List.of(price), canvas.texts.stream().filter(text -> text.color() == UiPalette.GOLD).map(ViewCanvas.Text::value)
                .filter(text -> !text.equals("1000 coins")).toList(), canvas.joined());
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"5; 9; 100,000 coins", "9; 9; 100,000 coins", "9; 9; 999,999 gems", "12; 12; 100,000 coins",
            "14; 14; 100,000 coins", "19; 19; 100,000 coins", "19; 19; 999,999 gems"})
    void everyCardOfTheLargeWindowHasTheCoinAndTheUnitOfSixDigits(int listings, int places, String price) {
        assertPrices(listings, places, slot -> slot == 0 ? "20 coins" : price, slot -> slot == 0 ? "20 coins" : price);
    }

    @Test
    void cardsDropTheUnitTogether() {
        assertPrices(9, 9, slot -> slot == 0 ? "123,456,789,012.50 coins" : "20 coins", slot -> slot == 0 ? "123,456,789,012.50" : "20");
        assertPrices(24, 27, slot -> slot == 0 ? "100,000 coins" : "20 coins", slot -> slot == 0 ? "100,000" : "20");
    }

    @ParameterizedTest
    @ValueSource(ints = {9, 14, 27})
    void whatACardSaysStaysInsideTheCard(int places) {
        String terms = "Price: 9,999,999,999,999.99 coins for 123456 items, 1 coin each\nPer purchase: 123456 items\n"
                + "Stock: 999999999999999\nSold: 0\nFeatured";
        List<MenuEntry> entries = ShopBoardTest.shop(places, places, true);
        entries.replaceAll(entry -> entry.slot() < 36 ? ShopBoardTest.entry(entry.slot(), "Reinforced Deepslate Brick Staircase", terms) : entry);
        for (Rect area : List.of(LARGE, new Rect(13, 48, 524, 238), new Rect(13, 48, 364, 172), new Rect(13, 48, 325, 150), SMALL,
                new Rect(13, 48, 228, 130))) {
            List<Rect> boxes = view.arrange(area, entries, "", 0).cells().stream().map(MyShopViewTest::rect).toList();
            for (ViewCanvas.Text text : draw(-1).texts) {
                assertTrue(text.area().y() < boxes.getFirst().y() || text.area().y() >= area.bottom() - 18
                        || boxes.stream().anyMatch(box -> text.area().equals(text.area().intersect(box))), text + " in " + area);
            }
        }
    }

    @Test
    void everyTileAndButtonGoesToItsOwnSlot() {
        view.arrange(LARGE, sketch(), "", 0);
        for (int slot : new int[]{0, 1, 2, 3, 4, 46, 6, 7, 8, 48, 47, 50, 51, 52}) {
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(-1, view.press(slot, 0, true));
        }
        assertEquals(MenuView.LEAVE, view.press(MyShopView.BACK, 0, false));
        for (int slot : new int[]{5, 22, 40, 45, 53, 60, 1001}) {
            assertEquals(-1, view.press(slot, 0, false), "Slot " + slot);
        }
    }

    @Test
    void whatTheServerDoesNotOfferIsNotShown() {
        view.arrange(LARGE, ShopBoardTest.shop(9, 9, false), "", 0);
        ViewCanvas canvas = draw(-1);
        assertFalse(canvas.shows("Sell an item") || canvas.shows("One more place") || canvas.shows("Free"), canvas.joined());
        assertTrue(canvas.shows("9 of 9 places used"));
        assertEquals(-1, view.press(46, 0, false));
        assertEquals(-1, view.press(48, 0, false));

        List<MenuEntry> bare = sketch();
        bare.removeIf(entry -> entry.slot() >= 47);
        MenuLayout layout = view.arrange(LARGE, bare, "", 0);
        canvas = draw(-1);
        assertTrue(canvas.icons(Icon.PEN).isEmpty());
        assertFalse(canvas.shows("Inbox") || canvas.shows("See as buyer") || canvas.shows("All shops"));
        assertEquals(List.of(0, 1, 2, 3, 4, 46, 6, 7, 8, 1000), layout.cells().stream().map(Cell::slot).toList());
    }

    @Test
    void openingAShopIsOneBigTile() {
        view.arrange(LARGE, ShopBoardTest.noShop("Open your shop"), "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(2, canvas.text("Open your shop").scale());
        assertFalse(canvas.joined().contains("places"), canvas.joined());
        assertEquals(22, view.press(22, 0, false));
        view.arrange(LARGE, ShopBoardTest.noShop("Processing..."), "", 0);
        assertTrue(draw(-1).shows("Processing..."));
        assertEquals(-1, view.press(22, 0, false));
        assertEquals(MenuView.LEAVE, view.press(MyShopView.BACK, 0, false));
    }

    @Test
    void aFeaturedListingHasAStar() {
        List<MenuEntry> entries = sketch();
        view.arrange(LARGE, entries, "", 0);
        assertTrue(draw(-1).icons(Icon.STAR).isEmpty());
        entries.replaceAll(entry -> entry.slot() != 1 ? entry
                : ShopBoardTest.entry(1, entry.name(), entry.lore().replace("Sold: 0", "Sold: 0\nFeatured")));
        for (Rect area : List.of(LARGE, SMALL)) {
            view.arrange(area, entries, "", 0);
            assertEquals(1, draw(-1).icons(Icon.STAR).size());
        }
    }

    @Test
    void thePointerLightsUpWhatItCanPress() {
        view.arrange(LARGE, sketch(), "", 0);
        for (int slot : new int[]{0, 3, 50, MyShopView.BACK}) {
            assertFalse(outlined(draw(-1), slot, UiPalette.CYAN), "Slot " + slot);
            assertTrue(outlined(draw(slot), slot, UiPalette.CYAN), "Slot " + slot);
        }
        assertNotEquals(penColor(draw(-1)), penColor(draw(47)));
    }

    @Test
    void theNarratorSaysWhatThePictureShows() {
        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(List.of("Steak", "20 coins for 16 items", "4 purchases left"), describe(0));
        assertEquals(List.of("Golden Apple", "125 coins each", "9 purchases left"), describe(1));
        assertEquals(List.of("Ender Pearl", "75 coins for 16 items", "Sold out: refill", "5 left, a purchase needs 16"), describe(3));
        assertEquals(List.of("Sell an item", "4 places free"), describe(46));
        assertEquals(List.of("Free place", "Sell an item"), describe(6));
        assertEquals(List.of("One more place", "1000 coins"), describe(48));
        assertEquals(List.of("Rename your shop", "Steve's Shop"), describe(47));
        assertEquals(List.of("Back"), describe(MyShopView.BACK));
        assertTrue(view.ownHeading());
    }

    @Test
    void anotherMenuWithThisTitleIsLeftAlone() {
        List<MenuEntry> unavailable = List.of(ShopBoardTest.entry(27, "Economy unavailable", ""));
        assertTrue(MyShopView.supports(sketch()));
        assertTrue(MyShopView.supports(ShopBoardTest.noShop("Processing...")));
        assertFalse(MyShopView.supports(List.of()));
        assertFalse(MyShopView.supports(unavailable));
        assertTrue(view.arrange(LARGE, unavailable, "", 0).cells().isEmpty());
        assertTrue(draw(-1).all().isEmpty());
        assertEquals(-1, view.press(27, 0, false));
    }

    static List<MenuEntry> sketch() {
        List<MenuEntry> entries = ShopBoardTest.shop(5, 9, true);
        entries.set(0, listing(0, "Steak", 16, "20", 64));
        entries.set(1, listing(1, "Golden Apple", 1, "125", 9));
        entries.set(2, listing(2, "Diamond", 8, "300", 8));
        entries.set(3, listing(3, "Ender Pearl", 16, "75", 5));
        entries.set(4, listing(4, "Blaze Powder", 32, "40", 96));
        return entries;
    }

    /** Long names, large numbers and terms that cannot be read. */
    static List<MenuEntry> hard() {
        List<MenuEntry> entries = ShopBoardTest.toolbar("The Extraordinary Emporium of Wonders", 6, 14, true);
        entries.add(listing(0, "Reinforced Deepslate Brick Staircase of the Ancients", 2304, "1,234,567.50", 9_999_999));
        entries.add(ShopBoardTest.entry(1, "Netherite Upgrade Smithing Template", "Price: $12,345,678.90 each\nStock: 1\nSold: 1234\nFeatured"));
        entries.add(ShopBoardTest.entry(2, "Supercalifragilisticexpialidociousness", "Written by hand"));
        entries.add(ShopBoardTest.entry(3, "Admin item", "Price: 5 coins each\nStock: Unlimited\nSold: 3"));
        entries.add(ShopBoardTest.entry(4, "Odd", "Price: 5 coins each"));
        entries.add(listing(5, "", 64, "1", 3));
        IntStream.range(6, 14).forEach(slot -> entries.add(ShopBoardTest.empty(slot)));
        return entries;
    }

    private static List<MenuEntry> middle() {
        List<MenuEntry> entries = ShopBoardTest.shop(80, 90, true);
        entries.add(ShopBoardTest.entry(45, "Previous page", ""));
        return entries;
    }

    private static MenuEntry listing(int slot, String name, int size, String price, long stock) {
        String terms = size == 1 ? "Price: " + price + " coins each\nPer purchase: 1 item"
                : "Price: " + price + " coins for " + size + " items, about 1.25 coins each\nPer purchase: " + size + " items";
        return ShopBoardTest.entry(slot, name, terms + "\nStock: " + stock + "\nSold: 0\nClick to manage");
    }

    private void assertPrices(int listings, int places, IntFunction<String> prices, IntFunction<String> expected) {
        List<MenuEntry> entries = ShopBoardTest.shop(listings, places, true);
        entries.replaceAll(entry -> entry.slot() >= listings ? entry
                : ShopBoardTest.entry(entry.slot(), "Steak", "Price: " + prices.apply(entry.slot()) + " each\nStock: 64\nSold: 2"));
        List<Cell> cards = view.arrange(LARGE, entries, "", 0).cells().stream().filter(cell -> cell.slot() < listings).toList();
        assertEquals(listings, cards.size());
        for (Font font : ShopViewTest.REAL_FONTS) {
            ViewCanvas canvas = draw(-1, font);
            List<Rect> coins = canvas.icons(Icon.COIN);
            for (Cell cell : cards) {
                Rect card = rect(cell);
                List<String> shown = canvas.texts.stream().filter(text -> text.area().equals(text.area().intersect(card)))
                        .map(ViewCanvas.Text::value).toList();
                assertTrue(shown.contains(expected.apply(cell.slot())), cell.slot() + ": " + expected.apply(cell.slot()) + " in " + shown);
                assertTrue(coins.stream().anyMatch(coin -> coin.equals(coin.intersect(card))), cell.slot() + " has no coin");
            }
            canvas.assertInside(LARGE);
            canvas.assertTextsApart();
        }
    }

    private ViewCanvas draw(int pointed) {
        return draw(pointed, ViewCanvas.FONT);
    }

    private ViewCanvas draw(int pointed, Font font) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(Items.COOKED_BEEF), pointed);
        return canvas;
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> ItemStack.EMPTY);
    }

    private Rect box(int slot) {
        return view.arrange(LARGE, sketch(), "", 0).cells().stream().filter(cell -> cell.slot() == slot).map(MyShopViewTest::rect)
                .findFirst().orElseThrow();
    }

    private boolean outlined(ViewCanvas canvas, int slot, int color) {
        Rect box = box(slot);
        return canvas.fills(new Rect(box.x() + 1, box.y(), box.width() - 2, 1), color);
    }

    private boolean shaded(ViewCanvas canvas, int slot) {
        Rect box = box(slot);
        Rect item = canvas.stacks.stream().map(ViewCanvas.Stack::area).filter(area -> area.equals(area.intersect(box))).findFirst().orElseThrow();
        return canvas.fills.stream().anyMatch(fill -> fill.area().equals(item) && fill.z() == 200);
    }

    private static List<Float> glowDepths(ViewCanvas canvas, int color) {
        return canvas.quads().stream().flatMap(quad -> quad.corners().stream())
                .filter(corner -> (corner.color() & 0xFFFFFF) == (color & 0xFFFFFF)).map(ViewCanvas.Vertex::z).distinct().toList();
    }

    private double filled(ViewCanvas canvas, int slot) {
        Rect box = box(slot);
        List<Rect> bar = canvas.fills.stream().map(ViewCanvas.Fill::area)
                .filter(area -> area.height() == 4 && area.x() == box.x() + 10 && area.equals(area.intersect(box))).toList();
        return bar.size() == 1 ? 0 : Math.round(5.0 * bar.get(1).width() / bar.get(0).width()) / 5.0;
    }

    private static int penColor(ViewCanvas canvas) {
        Rect pen = canvas.icons(Icon.PEN).getFirst();
        Rect run = Icon.PEN.runs().getFirst();
        return canvas.fills.stream().filter(fill -> fill.area().equals(new Rect(pen.x() + run.x(), pen.y() + run.y(), run.width(), 1)))
                .findFirst().orElseThrow().color();
    }

    private static void assertApart(Rect area, List<Rect> boxes) {
        for (int i = 0; i < boxes.size(); i++) {
            assertEquals(boxes.get(i), boxes.get(i).intersect(area), "Outside the area");
            for (Rect other : boxes.subList(i + 1, boxes.size())) {
                Rect overlap = boxes.get(i).intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, boxes.get(i) + " covers " + other);
            }
        }
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }
}
