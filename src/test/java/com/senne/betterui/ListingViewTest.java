package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ListingViewTest {
    // The views of windows of 960 by 540, 667 by 393, 480 by 270 and 320 by 240.
    private static final Rect LARGE = new Rect(150, 75, 660, 350);
    private static final Rect OWNER = new Rect(58, 71, 551, 271);
    private static final Rect LOW = new Rect(58, 54, 364, 172);
    private static final Rect SMALL = new Rect(38, 50, 244, 150);
    private static final List<Rect> WINDOWS = List.of(LARGE, OWNER, LOW, SMALL);
    private static final Font MODERN = ViewCanvas.font(new ModernGlyphs());
    private static final String SHOP = "\nShop: Ally's Wares (Ally)\nSold: 120";
    private static final String BUNDLE = "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\nStock: 40" + SHOP;

    private final ListingView view = new ListingView();
    private Object player = new Object();
    private Item item = Items.OAK_LOG;
    private Font font = ViewCanvas.FONT;
    private ChatConfig.Values original;
    @TempDir
    Path directory;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void rememberStyle() {
        original = ChatConfig.current();
    }

    @AfterEach
    void forgetSale() {
        new ListingView().opened(1, "Marketplace");
    }

    @AfterEach
    void restoreStyle() {
        ChatConfig.set(directory.resolve("restore.json"), original);
    }

    @Test
    void everyAmountIsACardWithItsItemsTotalAndReason() {
        ViewCanvas canvas = draw(LARGE, bundle(), -1);
        for (String text : List.of("How many do you want?", "32", "items", "20 coins", "Buy 16", "40 coins", "Buy 32", "64", "80 coins",
                "Only 40 in stock", "Another amount", "Up to 32 items", "Type amount", "You confirm before you pay")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.shows("Buy 64"), "an impossible amount has no button");
        assertEquals(UiPalette.RED, canvas.color("Only 40 in stock"));
        assertEquals(UiPalette.GOLD, canvas.color("40 coins"));
        assertEquals(UiPalette.MUTED, canvas.color("80 coins"));
        assertEquals(UiPalette.MUTED, canvas.color("items"));
        assertEquals(UiPalette.TEXT, canvas.color("You confirm before you pay"));
        for (int slot : new int[] {10, 11, 12}) {
            assertEquals(1, coins(canvas, LARGE, bundle(), slot), "one coin at the total of slot " + slot);
        }
    }

    @Test
    void anotherCurrencyKeepsItsOwnUnit() {
        List<MenuEntry> bundles = List.of(entry(4, "Oak Log", BUNDLE.replace("coins", "gems")), entry(10, "Buy 16 items", "Total: 20 gems"),
                entry(11, "Buy 32 items", "Total: 40 gems"));
        List<MenuEntry> single = List.of(entry(4, "Oak Log", "Price: 7 gems each\nStock: 90"), entry(11, "Buy 16", "Total: 112 gems"));
        for (UiStyle style : List.of(UiStyle.MINECRAFT_PLUS, UiStyle.MODERN)) {
            use(style);
            ViewCanvas canvas = draw(LARGE, bundles, -1);
            for (String text : List.of("20 gems", "1.25 gems each", "40 gems")) {
                assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
            }
            canvas = draw(LARGE, single, -1);
            for (String text : List.of("7 gems", "each", "112 gems")) {
                assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
            }
            for (Rect area : WINDOWS) {
                for (List<MenuEntry> entries : List.of(bundles, single)) {
                    assertFalse(draw(area, entries, -1).joined().contains("coin"), "another currency is never called coins");
                }
            }
        }
    }

    @Test
    void oneCoinIsSingular() {
        ViewCanvas canvas = draw(LARGE, List.of(entry(4, "Oak Log", "Price: 1 coin each\nStock: 90"), entry(10, "Buy 1", "Total: 1 coin"),
                entry(11, "Buy 16", "Total: 16 coins")), -1);
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("1 coin")).count(), canvas.joined());
        assertTrue(canvas.shows("16 coins"), canvas.joined());
        assertFalse(canvas.shows("1 coins"), canvas.joined());
    }

    @Test
    void panelShowsTheItemItsPriceItsStockAndItsShop() {
        ViewCanvas canvas = draw(LARGE, bundle(), -1);
        for (String text : List.of("Oak Log", "x16", "1.25 coins each", "40 in stock", "Ally's Wares", "by Ally", "Visit shop", "Favorite", "Back")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(UiPalette.ORANGE, canvas.color("40 in stock"), "enough for only two purchases");
        assertTrue(canvas.stacks.stream().anyMatch(stack -> stack.stack().is(Items.BARREL)));
        assertTrue(canvas.text("x16").z() > 200, "over the item");
        assertTrue(view.ownHeading());
        assertNull(view.searchFrame());
    }

    @Test
    void everyPurchaseOfABundleIsItsOwnStack() {
        assertEquals(List.of("16"), counts(bundle(), 10));
        assertEquals(List.of("16", "16"), counts(bundle(), 11));
        assertEquals(List.of("16", "16", "16", "16"), counts(bundle(), 12));
    }

    @Test
    void singleItemsAreShownInTheirOwnFullStacks() {
        assertEquals(List.of(), counts(old(), 10));
        assertEquals(1, pictures(old(), 10));
        assertEquals(List.of("16"), counts(old(), 11));
        assertEquals(List.of("64"), counts(old(), 12));

        item = Items.ENDER_PEARL;
        assertEquals(List.of("16", "16", "16", "16"), counts(old(), 12));

        item = Items.DIAMOND_SWORD;
        assertEquals(4, pictures(old(), 11), "sixteen swords do not fit");
        assertEquals(List.of(), counts(old(), 11), "so only the number below counts");
    }

    @Test
    void stockIsNeverDrawnAsACount() {
        List<MenuEntry> entries = bundle().stream().filter(entry -> entry.slot() != 12).toList();
        for (Rect area : WINDOWS) {
            assertFalse(draw(area, entries, -1).shows("64"), "the stack has 64 items");
        }
    }

    @Test
    void sellingHasItsOwnCardsBehindAButton() {
        List<Integer> buying = slots(view.arrange(LARGE, everything(), "", 0));
        assertEquals(List.of(10, 11, 12, 13, ListingView.BUY_TAB, ListingView.SELL_TAB, 4, 30, 31, 27, 35), buying);
        assertEquals(List.of("Buy from this shop", "Chosen"), describe(ListingView.BUY_TAB));
        assertEquals(List.of("Sell to this shop"), describe(ListingView.SELL_TAB));

        assertEquals(-1, view.press(ListingView.SELL_TAB, 0, false), "nothing goes to the server");
        assertEquals(List.of(19, 20, 21, 22, 23, ListingView.BUY_TAB, ListingView.SELL_TAB, 4, 30, 31, 27, 35),
                slots(view.arrange(LARGE, everything(), "", 0)));
        assertEquals(List.of("Sell to this shop", "Chosen"), describe(ListingView.SELL_TAB));
        ViewCanvas canvas = draw(LARGE, everything(), -1);
        for (String text : List.of("Sell to this shop", "Sell 1", "item", "Sell 16", "Sell 20", "items at most", "Up to 20 items",
                "for each item you sell", "You confirm before you sell")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertTrue(canvas.joined().contains("You have only 20"), canvas.joined());
        assertFalse(canvas.shows("x16"), "the shop buys single items");

        view.press(ListingView.BUY_TAB, 0, false);
        assertEquals(buying, slots(view.arrange(LARGE, everything(), "", 0)));
    }

    @Test
    void aRefreshKeepsTheChoiceToSell() {
        view.arrange(LARGE, everything(), "", 0);
        view.press(ListingView.SELL_TAB, 0, true);
        assertTrue(slots(view.arrange(LARGE, everything(), "", 0)).contains(10), "shift does nothing");
        view.press(ListingView.SELL_TAB, 0, false);
        view.reset();
        assertTrue(slots(view.arrange(LARGE, everything(), "", 0)).contains(19));
        List<MenuEntry> onlyBuying = everything().stream().filter(entry -> entry.slot() < 19 || entry.slot() > 23).toList();
        assertTrue(slots(view.arrange(LARGE, onlyBuying, "", 0)).contains(10), "a shop that buys nothing has nothing else to show");
        assertFalse(slots(view.arrange(LARGE, onlyBuying, "", 0)).contains(ListingView.SELL_TAB));
        assertTrue(slots(view.arrange(LARGE, everything(), "", 0)).contains(19));
        assertFalse(sells(view, old()), "another offer in the same menu starts with buying");
    }

    @ParameterizedTest
    @ValueSource(ints = {19, 20, 22})
    void aConfirmedOrCancelledSaleComesBackToSelling(int slot) {
        leave(7, slot);
        open(8, "Confirm sale");
        assertTrue(sells(open(9, "Listing"), everything()));
    }

    @Test
    void aTypedAmountComesBackToSelling() {
        leave(7, 23);
        assertTrue(sells(open(9, "Listing"), everything()), "the question for the amount was cancelled");

        leave(7, 23);
        open(9, "Confirm sale");
        assertTrue(sells(open(10, "Listing"), everything()));
    }

    @Test
    void theSameSaleCanBeAskedAgainAndTheNumbersOfMenusStartOver() {
        leave(98, 19);
        open(99, "Confirm sale");
        open(100, "Confirm sale");
        assertTrue(sells(open(1, "Listing"), everything()));

        leave(99, 23);
        open(1, "Confirm sale");
        assertTrue(sells(open(2, "Listing"), everything()));
    }

    @Test
    void newTermsOfTheSameOfferStillComeBackToSelling() {
        leave(7, 19);
        open(8, "Confirm sale");
        assertTrue(sells(open(9, "Listing"), changed("20 coins for 16 items, 1.25", "32 coins for 16 items, 2")));
        leave(7, 19);
        open(8, "Confirm sale");
        assertTrue(sells(open(9, "Listing"), changed("Stock: 40", "Stock: 41")));
    }

    @Test
    void aReturnToSellingWorksOnlyOnce() {
        leave(7, 19);
        open(8, "Confirm sale");
        ListingView back = open(9, "Listing");
        assertTrue(sells(back, everything()));
        assertFalse(sells(open(10, "Listing"), everything()));

        leave(7, 19);
        open(8, "Confirm sale");
        open(9, "Listing");
        assertFalse(sells(open(9, "Listing"), everything()), "also when the first one never got its terms");
    }

    @Test
    void anotherOfferNeverStartsWithSelling() {
        for (Map.Entry<String, String> other : Map.of("(Ally)", "(Bo)", "Ally's Wares", "Ally's Other Shop", "Mending", "Thorns").entrySet()) {
            leave(7, 19);
            open(8, "Confirm sale");
            ListingView next = open(9, "Listing");
            assertFalse(sells(next, changed(other.getKey(), other.getValue())), other.getValue());
            assertFalse(sells(next, everything()), "the first terms decide");
        }
        leave(7, 19);
        open(8, "Confirm sale");
        assertFalse(sells(open(9, "Listing"), old()));
    }

    @Test
    void anotherPlayerNeverStartsWithSelling() {
        leave(7, 19);
        open(8, "Confirm sale");
        player = new Object();
        assertFalse(sells(open(9, "Listing"), everything()));

        leave(7, 19);
        player = null;
        open(8, "Confirm sale");
        assertFalse(sells(open(9, "Listing"), everything()));
    }

    @Test
    void onlyTheMenusRightAfterTheSaleCount() {
        leave(7, 19);
        assertFalse(sells(open(8, "Listing"), everything()), "nothing was asked");
        leave(7, 19);
        open(8, "Confirm purchase");
        assertFalse(sells(open(9, "Listing"), everything()));
        leave(7, 19);
        open(8, "Confirm sale");
        open(9, "Marketplace");
        assertFalse(sells(open(10, "Listing"), everything()));
        leave(7, 19);
        open(8, "Confirm sale");
        assertFalse(sells(open(10, "Listing"), everything()), "a menu of another mod came in between");
        leave(7, 23);
        assertFalse(sells(open(8, "Listing"), everything()));
    }

    @Test
    void onlyTheLastClickCounts() {
        for (int slot : new int[] {10, 13, 27, 30, 31}) {
            ListingView left = leave(7, 19);
            assertEquals(slot, left.press(slot, 0, false));
            open(8, "Confirm sale");
            assertFalse(sells(open(9, "Listing"), everything()), "slot " + slot);
        }
        ListingView left = leave(7, 19);
        assertEquals(-1, left.press(21, 0, false), "an impossible amount changes nothing");
        assertEquals(-1, left.press(10, 0, true));
        open(8, "Confirm sale");
        assertTrue(sells(open(9, "Listing"), everything()));
    }

    @Test
    void aSaleWithoutAKnownShopOrMenuIsForgotten() {
        ListingView left = open(7, "Listing");
        left.arrange(LARGE, changed("Shop: ", "Place: "), "", 0);
        assertEquals(19, left.press(19, 0, false));
        open(8, "Confirm sale");
        assertFalse(sells(open(9, "Listing"), changed("Shop: ", "Place: ")));

        ListingView unnumbered = new ListingView(() -> player);
        unnumbered.arrange(LARGE, everything(), "", 0);
        assertEquals(19, unnumbered.press(19, 0, false));
        open(1, "Confirm sale");
        assertFalse(sells(open(2, "Listing"), everything()));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "660, 330", "551, 271", "524, 238", "524, 218", "420, 172", "419, 330", "364, 172", "364, 152", "340, 140", "339, 140",
            "325, 150", "300, 150", "244, 150", "244, 130"})
    void everythingFitsWithoutOverlapInBothFonts(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (UiStyle style : List.of(UiStyle.MINECRAFT_PLUS, UiStyle.MODERN)) {
            use(style);
            for (List<MenuEntry> entries : List.of(everything(), bundle(), old(), soldOut(), owned())) {
                TreeSet<Integer> reached = new TreeSet<>();
                view.arrange(area, entries, "", 0);
                for (int tab : new int[] {ListingView.BUY_TAB, ListingView.SELL_TAB}) {
                    view.press(tab, 0, false);
                    MenuLayout layout = view.arrange(area, entries, "", 0);
                    assertNull(layout.pager());
                    assertApart(area, layout.cells().stream().map(ListingViewTest::rect).toList());
                    slots(layout).stream().filter(slot -> slot < MenuView.FIRST_VIRTUAL).forEach(reached::add);
                    for (int pointed : new int[] {-1, 10, 13, 27}) {
                        ViewCanvas canvas = draw(area, entries, pointed);
                        canvas.assertInside(area);
                        canvas.assertTextsApart();
                    }
                }
                assertEquals(entries.stream().map(MenuEntry::slot).sorted().toList(), List.copyOf(reached));
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "364, 172", "364, 152", "300, 150", "244, 150", "244, 130"})
    void ordinaryTextsAreNotCutOff(int width, int height) {
        for (UiStyle style : List.of(UiStyle.MINECRAFT_PLUS, UiStyle.MODERN)) {
            use(style);
            Rect area = new Rect(0, 0, width, height);
            ViewCanvas canvas = draw(area, bundle(), -1);
            assertFalse(canvas.joined().contains("..."), canvas.joined());
            assertTrue(canvas.joined().contains("Only 40 in stock"), canvas.joined());
            assertTrue(canvas.shows("Favorite"), canvas.joined());
            for (String text : List.of("Oak Log", "16", "32", "64", "Another amount", "Type amount", "Back")) {
                assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
            }
            // At 364 wide a plate has 59 pixels, and "20 coins" with its coin needs 60 in the Minecraft font.
            String unit = width == 364 && style == UiStyle.MINECRAFT_PLUS ? "" : " coins";
            assertTrue(cardTexts(canvas, area, bundle(), 10).contains("20" + unit), canvas.joined());
            assertTrue(cardTexts(canvas, area, bundle(), 11).contains("40" + unit), canvas.joined());
            assertEquals(1, coins(canvas, area, bundle(), 10));
            assertEquals(1, coins(canvas, area, bundle(), 11));
        }
    }

    @Test
    void aLargeAmountIsShownWholeOrOnlyByTheTooltipAndTheNarrator() {
        List<MenuEntry> entries = List.of(entry(4, "Oak Log", BUNDLE), entry(10, "Buy 1000000 items", "Total: 1,234,567,890.12 coins"),
                entry(11, "Buy 2000000 items", "Total: $2,469,135,780.24"), entry(12, "Buy 4000000 items", "Total: 4,938,271,560.48 coins"));
        for (Rect area : WINDOWS) {
            ViewCanvas canvas = draw(area, entries, -1);
            assertTrue(canvas.shows("1000000"), canvas.joined());
            for (ViewCanvas.Text text : canvas.texts) {
                assertTrue(text.scale() >= 1, text + " is too small to read");
                assertFalse(text.value().matches(".*\\d.*\\.\\.\\."), text + " is cut");
            }
            canvas.assertInside(area);
            canvas.assertTextsApart();
        }
        ViewCanvas large = draw(LARGE, entries, -1);
        assertTrue(cardTexts(large, LARGE, entries, 10).contains("1,234,567,890.12"), large.joined());
        assertEquals(List.of("Buy 1000000 items", "Total: 1,234,567,890.12 coins"), describe(10));
    }

    @Test
    void theNarratorHearsTheTotalAndTheReason() {
        view.arrange(LARGE, bundle(), "", 0);
        assertEquals(List.of("Buy 16 items", "Total: 20 coins"), describe(10));
        assertEquals(List.of("Buy 64 items", "Total: 80 coins", "Only 40 in stock"), describe(12));
        assertEquals(List.of(), describe(4), "the item keeps its own tooltip");
    }

    @Test
    void theWayBackHasItsOwnPlace() {
        for (Rect area : WINDOWS) {
            assertEquals(PageFrame.of(area).back(), rect(cell(view.arrange(area, everything(), "", 0), 27)));
        }
    }

    @Test
    void aReasonThatDoesNotFitIsSaidShorterInsteadOfCut() {
        List<MenuEntry> entries = List.of(entry(4, "Oak Log", BUNDLE), entry(10, "Buy 16 items", "Total: 20 coins"),
                entry(11, "Buy 32 items", "Total: 40 coins\nUnavailable: you need 5 coins more"),
                entry(12, "Buy 1000 items", "Total: 1,234,567.89 coins\nUnavailable: you need 1,234,000.89 coins more"));
        ViewCanvas canvas = draw(LOW, entries, -1);
        assertTrue(canvas.joined().contains("You need 5 coins more"), canvas.joined());
        assertTrue(canvas.joined().contains("Not enough money"), canvas.joined());
        assertFalse(canvas.joined().contains("1,234,0"), canvas.joined());
        assertFalse(canvas.joined().contains("..."), canvas.joined());
    }

    @Test
    void onlyPossibleOptionsForwardAPlainClick() {
        view.arrange(LARGE, everything(), "", 0);
        for (int slot : List.of(10, 11, 13, 19, 20, 22, 23, 27, 30, 31, 35)) {
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(-1, view.press(slot, 0, true));
        }
        for (int slot : List.of(4, 12, 21, 14, -1, MenuView.FIRST_VIRTUAL, MenuView.FIRST_VIRTUAL + 2)) {
            assertEquals(-1, view.press(slot, 0, false));
        }
    }

    @Test
    void neverMoreThanOneAmountHasTheMainButton() {
        assertEquals(List.of(10), main(-1));
        assertEquals(List.of(10), main(10));
        assertEquals(List.of(11), main(11));
        assertEquals(List.of(), main(12), "an impossible amount");
        assertEquals(List.of(), main(13));
        assertEquals(List.of(), main(30));
        assertEquals(List.of(), lit(-1), "a border needs a pointer");
        assertEquals(List.of(11), lit(11));
        assertEquals(List.of(), lit(12));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 218", "419, 330", "364, 172", "364, 152", "325, 150", "244, 150", "244, 130"})
    void theSecondHalfOfADoubleClickCannotConfirm(int width, int height) {
        Rect area = new Rect(0, 0, width, height);
        List<MenuEntry> question = List.of(confirm(11, "Confirm", ""),
                confirm(13, "Oak Log", BUNDLE + "\nBuying: 16 items (1 purchase)\nTotal: 20 coins\nBalance: 100 coins"), confirm(15, "Cancel", ""));
        Rect confirm = rect(cell(new ConfirmView().arrange(area, question, "", 0), 11));
        for (int tab : new int[] {ListingView.BUY_TAB, ListingView.SELL_TAB}) {
            view.press(tab, 0, false);
            for (Cell cell : view.arrange(area, everything(), "", 0).cells()) {
                Rect overlap = rect(cell).intersect(confirm);
                assertTrue(cell.slot() == 27 || cell.slot() >= 30 && cell.slot() <= 35 || overlap.width() == 0 || overlap.height() == 0,
                        cell + " is where Confirm appears");
            }
        }
    }

    @Test
    void restBelowOnePurchaseIsSoldOut() {
        for (Rect area : WINDOWS) {
            ViewCanvas canvas = draw(area, soldOut(), -1);
            assertEquals(UiPalette.RED, canvas.color("Sold out, 12 left"));
            assertTrue(canvas.joined().contains("Only 12 in stock"), canvas.joined());
            assertEquals(-1, view.press(10, 0, false));
            assertEquals(-1, view.press(13, 0, false));
        }
    }

    @Test
    void unlimitedStockIsNotANumber() {
        assertEquals(UiPalette.GREEN, draw(LARGE, List.of(entry(4, "Oak Log", BUNDLE.replace("Stock: 40", "Stock: Unlimited"))), -1)
                .color("Unlimited stock"));
        assertFalse(draw(LARGE, List.of(entry(4, "Oak Log", "Price: 5 coins each")), -1).joined().contains("stock"));
    }

    @Test
    void wordsInsteadOfAnAmountHaveNoCoin() {
        ViewCanvas canvas = draw(LARGE, List.of(entry(4, "Oak Log", "Price: Free each\nStock: 5"), entry(10, "Buy 1", "Total: Free"),
                entry(11, "Buy 16", "Total: too large")), -1);
        assertTrue(canvas.shows("Free"));
        assertTrue(canvas.shows("Too large"));
        assertEquals(List.of(), canvas.icons(Icon.COIN));
    }

    @Test
    void aMissingTotalIsNotMadeUp() {
        ViewCanvas canvas = draw(LARGE, List.of(entry(4, "Oak Log", "Price: 7 coins each\nStock: 90"), entry(11, "Buy 16", "")), -1);
        assertTrue(canvas.shows("Buy 16"));
        assertEquals(1, canvas.icons(Icon.COIN).size(), "only the price of one item");
        assertFalse(canvas.shows("112"));
    }

    @Test
    void oldServersGetCardsAndReasonsToo() {
        assertTrue(ListingView.supports(old()));
        ViewCanvas canvas = draw(LARGE, old(), -1);
        for (String text : List.of("Buy 1", "item", "20 coins", "each", "Buy 16", "320 coins", "Only 16 in stock", "Another amount", "Type amount")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.shows("x1"));
        view.press(ListingView.SELL_TAB, 0, false);
        canvas = draw(LARGE, old(), -1);
        for (String text : List.of("Sell 1", "3 coins", "All")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertTrue(canvas.joined().contains("You have too few, or the shop cannot pay"), canvas.joined());
        assertTrue(draw(SMALL, old(), -1).joined().contains("Not possible now"));
        assertFalse(canvas.shows("Another amount"), "the server offers no typed amount");
        assertEquals(List.of(10, 11, -1, 13, 19, -1, -1), Stream.of(10, 11, 12, 13, 19, 20, 22).map(slot -> view.press(slot, 0, false)).toList());
    }

    @Test
    void itemLoreIsOnlyADescription() {
        List<MenuEntry> entries = List.of(entry(4, "Note", "Price: 1 coin for 64 items, 0.01 coins each\nPer purchase: 64 items\n" + BUNDLE),
                entry(10, "Buy 16 items", "Total: 20 coins"));
        ViewCanvas canvas = draw(LARGE, entries, -1);
        assertTrue(canvas.shows("x16"));
        assertFalse(canvas.shows("x64"));
        assertFalse(canvas.shows("0.01 coins each"));
    }

    @Test
    void ownerOnlySeesTheWayToTheListingsOwnMenu() {
        ViewCanvas canvas = draw(LARGE, owned(), 13);
        assertTrue(canvas.shows("This is your listing"));
        assertTrue(canvas.shows("Manage your listing"));
        for (String text : List.of("How many do you want?", "Another amount", "You confirm before you pay")) {
            assertFalse(canvas.shows(text), text);
        }
        assertEquals(List.of(13, 4, 30, 27), slots(view.arrange(LARGE, owned(), "", 0)));
        assertEquals(13, view.press(13, 0, false));
    }

    @Test
    void menusWithoutTermsAreLeftToTheOrdinaryLayout() {
        assertTrue(ListingView.supports(bundle()));
        assertFalse(ListingView.supports(List.of()));
        List<MenuEntry> gone = List.of(entry(4, "No longer available", ""), entry(27, "Back", ""));
        assertFalse(ListingView.supports(gone));
        view.arrange(LARGE, bundle(), "", 0);
        assertEquals(List.of(), draw(LARGE, gone, -1).texts, "nothing stays of the listing before");
        assertEquals(List.of(), view.arrange(LARGE, gone, "", 0).cells());
        assertEquals(-1, view.press(10, 0, false));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 120})
    void tinyAreasAreHarmless(int size) {
        for (List<MenuEntry> entries : List.of(everything(), old(), soldOut(), owned())) {
            assertDoesNotThrow(() -> draw(new Rect(0, 0, size, size), entries, -1));
        }
    }

    @Test
    void theFixtureCoversEverySlotOfTheMenu() {
        List<Integer> slots = everything().stream().map(MenuEntry::slot).toList();
        assertTrue(everything().stream().noneMatch(entry -> entry.role() == MenuKind.Role.HIDDEN));
        // The table also shows 18, which no server version fills.
        assertEquals(List.of(18), Stream.iterate(0, slot -> slot + 1).limit(36)
                .filter(slot -> role(slot) != MenuKind.Role.HIDDEN && !slots.contains(slot)).toList());
    }

    /** Every menu has a view of its own, like on the real screen. */
    private ListingView open(int containerId, String title) {
        ListingView next = new ListingView(() -> player);
        next.opened(containerId, title);
        return next;
    }

    private ListingView leave(int containerId, int slot) {
        if (player == null) {
            player = new Object();
        }
        ListingView left = open(containerId, "Listing");
        left.arrange(LARGE, everything(), "", 0);
        left.press(ListingView.SELL_TAB, 0, false);
        left.arrange(LARGE, everything(), "", 0);
        assertEquals(slot, left.press(slot, 0, false));
        return left;
    }

    private static boolean sells(ListingView shown, List<MenuEntry> entries) {
        return slots(shown.arrange(LARGE, entries, "", 0)).contains(19);
    }

    private static List<MenuEntry> changed(String from, String to) {
        return everything().stream().map(entry -> entry.slot() != 4 ? entry : entry(4, entry.name(), entry.lore().replace(from, to))).toList();
    }

    private void use(UiStyle style) {
        ChatConfig.set(directory.resolve("style.json"), ChatConfig.DEFAULTS.withStyle(style));
        font = style == UiStyle.MODERN ? MODERN : ViewCanvas.FONT;
    }

    private ViewCanvas draw(Rect area, List<MenuEntry> entries, int pointed) {
        view.arrange(area, entries, "", 0);
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(item, 64), pointed);
        return canvas;
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> ItemStack.EMPTY);
    }

    /** The numbers over the pictures of one card, without the large number below them. */
    private List<String> counts(List<MenuEntry> entries, int slot) {
        ViewCanvas canvas = draw(LARGE, entries, -1);
        Rect card = rect(cell(view.arrange(LARGE, entries, "", 0), slot));
        return canvas.texts.stream().filter(text -> text.z() > 200 && inside(text.area(), card)).map(ViewCanvas.Text::value).toList();
    }

    private List<String> cardTexts(ViewCanvas canvas, Rect area, List<MenuEntry> entries, int slot) {
        Rect card = rect(cell(view.arrange(area, entries, "", 0), slot));
        return canvas.texts.stream().filter(text -> inside(text.area(), card)).map(ViewCanvas.Text::value).toList();
    }

    private long coins(ViewCanvas canvas, Rect area, List<MenuEntry> entries, int slot) {
        Rect card = rect(cell(view.arrange(area, entries, "", 0), slot));
        return canvas.icons(Icon.COIN).stream().distinct().filter(coin -> inside(coin, card)).count();
    }

    private long pictures(List<MenuEntry> entries, int slot) {
        ViewCanvas canvas = draw(LARGE, entries, -1);
        Rect card = rect(cell(view.arrange(LARGE, entries, "", 0), slot));
        return canvas.stacks.stream().filter(stack -> inside(stack.area(), card)).count();
    }

    private List<Integer> lit(int pointed) {
        ViewCanvas canvas = draw(LARGE, bundle(), pointed);
        MenuLayout layout = view.arrange(LARGE, bundle(), "", 0);
        return Stream.of(10, 11, 12).filter(slot -> {
            Rect card = rect(cell(layout, slot));
            return canvas.fills(new Rect(card.x() + 1, card.y(), card.width() - 2, 1), UiPalette.CYAN);
        }).toList();
    }

    private List<Integer> main(int pointed) {
        ViewCanvas canvas = draw(LARGE, bundle(), pointed);
        MenuLayout layout = view.arrange(LARGE, bundle(), "", 0);
        return Stream.of(10, 11, 12).filter(slot -> canvas.fills.stream().anyMatch(fill -> fill.color() == UiPalette.CYAN
                && fill.area().width() > 40 && fill.area().height() > 2 && inside(fill.area(), rect(cell(layout, slot))))).toList();
    }

    private static boolean inside(Rect part, Rect whole) {
        return part.equals(part.intersect(whole));
    }

    private static List<MenuEntry> bundle() {
        return List.of(entry(4, "Oak Log", BUNDLE), entry(10, "Buy 16 items", "Total: 20 coins"), entry(11, "Buy 32 items", "Total: 40 coins"),
                entry(12, "Buy 64 items", "Total: 80 coins\nUnavailable: only 40 in stock"), entry(13, "Buy another amount", "Up to 32 items"),
                entry(27, "Back", ""), entry(30, "Visit Ally's Wares", ""), entry(31, "Add to favorites", ""));
    }

    private static List<MenuEntry> soldOut() {
        return List.of(entry(4, "Oak Log", "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\nStock: 12\n"
                        + "Sold out: 12 left, a purchase needs 16" + SHOP),
                entry(10, "Buy 16 items", "Total: 20 coins\nUnavailable: only 12 in stock"),
                entry(13, "Buy another amount", "Unavailable: only 12 in stock"), entry(27, "Back", ""));
    }

    private static List<MenuEntry> owned() {
        return List.of(entry(4, "Oak Log", BUNDLE), entry(13, "Manage your listing", ""), entry(27, "Back", ""), entry(30, "Visit Ally's Wares", ""));
    }

    /** As servers up to 2.1.0 send it. */
    private static List<MenuEntry> old() {
        return List.of(entry(4, "Shulker Shell", "Price: 20 coins each\nStock: 16\nBuys at: 3 coins" + SHOP),
                entry(10, "Buy 1", "Total: 20 coins"), entry(11, "Buy 16", "Total: 320 coins"), entry(12, "Not enough stock for 64", ""),
                entry(13, "Buy custom amount", ""), entry(19, "Sell 1", "You get: 3 coins"), entry(20, "Cannot sell 16", ""),
                entry(22, "Cannot sell any", ""), entry(27, "Back", ""));
    }

    private static List<MenuEntry> everything() {
        return List.of(entry(4, "Enchanted Netherite Chestplate of the Ancient City",
                        "Unbreaking III\nMending\n" + BUNDLE.replace("\nShop", "\nBuys at: 1 coin per item\nShop")),
                entry(10, "Buy 16 items", "Total: 20 coins"), entry(11, "Buy 32 items", "Total: 40 coins"),
                entry(12, "Buy 64 items", "Total: 80 coins\nUnavailable: only 40 in stock"), entry(13, "Buy another amount", "Up to 32 items"),
                entry(19, "Sell 1 item", "You get: 1 coin\n1 coin per item"), entry(20, "Sell 16 items", "You get: 16 coins\n1 coin per item"),
                entry(21, "Cannot sell 64 items", "Unavailable: you have only 20"), entry(22, "Sell 20 items", "You get: 20 coins\n1 coin per item"),
                entry(23, "Sell custom amount", "Up to 20 items"), entry(27, "Back", ""), entry(30, "Visit The Enchanted Emporium of Ally", ""),
                entry(31, "Remove from favorites", ""), entry(35, "Edit admin listing", ""));
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, role(slot));
    }

    private static MenuEntry confirm(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role("Confirm purchase", 3, slot));
    }

    private static MenuKind.Role role(int slot) {
        return MenuKind.SHOP.role(ListingView.TITLE, 4, slot);
    }

    private static Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow();
    }

    private static List<Integer> slots(MenuLayout layout) {
        return layout.cells().stream().map(Cell::slot).toList();
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static void assertApart(Rect area, List<Rect> rects) {
        for (int i = 0; i < rects.size(); i++) {
            Rect rect = rects.get(i);
            assertTrue(rect.width() > 0 && rect.height() >= 8, rect + " is too small");
            assertEquals(rect, rect.intersect(area), "Outside the area");
            for (Rect other : rects.subList(i + 1, rects.size())) {
                Rect overlap = rect.intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, rect + " covers " + other);
            }
        }
    }

    /** The widths of the bundled Noto Sans at size 9. */
    private static final class ModernGlyphs extends FontSet {
        private static final int[] LOWER = {572, 620, 491, 620, 574, 357, 620, 627, 270, 270, 559, 270, 947, 627, 611, 620, 620, 423, 486, 383, 627,
                527, 807, 543, 528, 477};
        private static final int[] UPPER = {655, 654, 635, 731, 557, 528, 727, 748, 354, 290, 632, 534, 918, 776, 784, 610, 784, 632, 550, 562, 738,
                615, 941, 611, 584, 574};

        private ModernGlyphs() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            int width = character >= 'a' && character <= 'z' ? LOWER[character - 'a']
                    : character >= 'A' && character <= 'Z' ? UPPER[character - 'A']
                    : character == ' ' || character == ',' || character == '.' || character == '\'' ? 272 : 572;
            return new Glyph(width * 9 / 1000F);
        }
    }

    private record Glyph(float advance) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return advance;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }
}
