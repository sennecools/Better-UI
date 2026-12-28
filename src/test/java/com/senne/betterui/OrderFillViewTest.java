package com.senne.betterui;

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
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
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

class OrderFillViewTest {
    // The views of windows of 960 by 540, 667 by 393 and 480 by 270.
    private static final Rect LARGE = new Rect(150, 75, 660, 350);
    private static final Rect OWNER = new Rect(58, 71, 551, 271);
    private static final Rect LOW = new Rect(58, 54, 364, 172);
    private static final List<Rect> WINDOWS = List.of(LARGE, OWNER, LOW);
    private static final Font MODERN = ViewCanvas.font(new ModernGlyphs());

    private OrderFillView view = new OrderFillView(stack -> true);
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
    void restoreStyle() {
        ChatConfig.set(directory.resolve("restore.json"), original);
    }

    @Test
    void showsTheOrderAndTheValueOfEveryAmount() {
        ViewCanvas canvas = draw(LARGE, open(), -1);
        for (String text : List.of("Kai wants", "x128", "Oak Log", "0.50 coins", "each", "You have 96", "Enough for 96 of the 128",
                "How many do you sell?", "1", "item", "Sell 1", "16", "items", "8 coins", "Sell 16", "64", "32 coins", "Sell 64",
                "96", "48 coins", "Sell all 96", "Another amount", "Up to 96 items", "Type amount", "Back",
                "Prices are before tax. You confirm before you sell")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(UiPalette.GREEN, canvas.color("You have 96"));
        assertEquals(UiPalette.GOLD, canvas.color("48 coins"));
        assertEquals(UiPalette.TEXT, canvas.color("Prices are before tax. You confirm before you sell"));
        assertTrue(canvas.text("x128").z() > 200, "over the item");
        assertFalse(canvas.icons(Icon.COIN).isEmpty());
        assertTrue(view.ownHeading());
        assertNull(view.searchFrame());
    }

    @Test
    void impossibleAmountsSayWhyAndHaveNoButton() {
        ViewCanvas canvas = draw(LARGE, limited(), -1);
        assertTrue(canvas.joined().contains("You have only 10"), canvas.joined());
        assertTrue(canvas.joined().contains("Only 20 wanted"), canvas.joined());
        assertFalse(canvas.shows("Sell 16"));
        assertFalse(canvas.shows("Sell 64"));
        assertFalse(canvas.fills.stream().anyMatch(fill -> fill.color() == UiPalette.CYAN && !inButton(fill.area(), limited(), 13)),
                "only the main button is cyan without a pointer");
        assertEquals(UiPalette.MUTED, canvas.color("80 coins"), "the value of what cannot be sold");
        assertTrue(canvas.shows("Sell all 10"));
    }

    @Test
    void nothingToSellHasNoTypedAmount() {
        for (Rect area : WINDOWS) {
            ViewCanvas canvas = draw(area, none(), -1);
            assertTrue(canvas.joined().contains("You have none"), canvas.joined());
            assertEquals(UiPalette.RED, canvas.color("You have none"));
            assertFalse(canvas.shows("Type amount"));
            assertFalse(canvas.joined().contains("Sell all"), canvas.joined());
            assertEquals(List.of(10, 11, 12, 13, 4, 22), slots(view.arrange(area, none(), "", 0)));
        }
    }

    @ParameterizedTest
    @CsvSource({"5 coins, 16, 80", "1 coin, 64, 64", "0.50 coins, 3, 1.50", "0.50 coins, 16, 8", "$5.00, 16, $80.00", "$0.05, 1, $0.05",
            "5 €, 16, 80", "'1,234.5 coins', 2, '2,469'", "999 coins, 1001, '999,999'", "1000 coins, 2, 2000", "'1,000 coins', 2, '2,000'",
            "free, 16,", "1.2.3 coins, 16,", "'1,5 coins', 16,", "-5 coins, 16,", "9000000000000000000 coins, 1,",
            "900000000000000000 coins, 64,", "5 coins, 0,"})
    void valueIsExactlyThePriceTimesTheAmountOrUnknown(String price, long amount, String value) {
        assertEquals(value, OrderFillView.Price.of(price).times(amount));
    }

    @Test
    void everyTotalHasItsCoinAndLosesOnlyItsUnitWithoutRoom() {
        List<String> totals = List.of("0.50", "8", "32", "48");
        for (UiStyle style : List.of(UiStyle.MINECRAFT_PLUS, UiStyle.MODERN)) {
            use(style);
            for (Rect area : WINDOWS) {
                ViewCanvas canvas = draw(area, open(), -1);
                MenuLayout layout = view.arrange(area, open(), "", 0);
                for (int i = 0; i < totals.size(); i++) {
                    String total = totals.get(i);
                    Rect card = rect(cell(layout, 10 + i));
                    List<String> shown = canvas.texts.stream().filter(text -> inside(text.area(), card)).map(ViewCanvas.Text::value)
                            .filter(text -> text.equals(total) || text.equals(total + " coins")).toList();
                    assertEquals(1, shown.size(), total + " in " + area + ": " + canvas.joined());
                    assertEquals(1, canvas.icons(Icon.COIN).stream().distinct().filter(coin -> inside(coin, card)).count(), total + " in " + area);
                }
            }
        }
    }

    @Test
    void aTotalOfOneCoinIsSingular() {
        ViewCanvas canvas = draw(LARGE, order("1 coin", 128, 96, "Sell 1", "Sell 16", "Sell 64", "Sell 96"), -1);
        for (String text : List.of("1 coin", "16 coins", "64 coins", "96 coins")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.shows("1 coins"), canvas.joined());
        canvas = draw(LARGE, order("0.50 coins", 128, 2, "Sell 1", "Cannot sell 16", "Cannot sell 64", "Sell 2"), -1);
        assertTrue(canvas.shows("1 coin"), canvas.joined());
    }

    @ParameterizedTest
    @CsvSource({"5 €, 5 €, 80 €", "4 gems, 4 gems, 64 gems", "$5.00, $5.00, $80.00"})
    void anotherCurrencyKeepsItsOwnUnit(String price, String each, String total) {
        List<MenuEntry> entries = order(price, 128, 96, "Sell 1", "Sell 16", "Sell 64", "Sell 96");
        for (UiStyle style : List.of(UiStyle.MINECRAFT_PLUS, UiStyle.MODERN)) {
            use(style);
            ViewCanvas canvas = draw(LARGE, entries, -1);
            assertTrue(canvas.shows(each), "Missing " + each + " in " + canvas.joined());
            assertTrue(canvas.shows(total), "Missing " + total + " in " + canvas.joined());
            for (Rect area : WINDOWS) {
                assertFalse(draw(area, entries, -1).joined().contains("coin"), "another currency is never called coins");
            }
        }
    }

    @Test
    void anUnreadablePriceIsShownWithoutMadeUpValues() {
        for (Rect area : WINDOWS) {
            ViewCanvas canvas = draw(area, order("a gift", 128, 96, "Sell 1", "Sell 16", "Sell 64", "Sell 96"), -1);
            assertTrue(canvas.joined().contains("a gift"), canvas.joined());
            assertTrue(canvas.icons(Icon.COIN).isEmpty(), "a coin belongs to a number");
        }
        assertEquals(List.of("Sell 16"), describe(11));
    }

    @Test
    void neverStatesTaxOrPayoutAsANumber() {
        for (Rect area : WINDOWS) {
            String shown = draw(area, open(), -1).joined();
            assertTrue(shown.contains("efore tax"), shown);
            assertFalse(shown.contains("%"), shown);
            assertFalse(shown.contains("You receive"), shown);
        }
    }

    @Test
    void theItemsOwnLoreIsNeverReadAsTheTerms() {
        String own = "Pays: 900 coins each\nWanted: 7\nYou have: 7\nBuyer: Nobody\n";
        List<MenuEntry> entries = Stream.concat(Stream.of(entry(4, "Oak Log", own + open().getFirst().lore())), open().stream().skip(1)).toList();
        assertTrue(OrderFillView.supports(entries));
        ViewCanvas canvas = draw(LARGE, entries, -1);
        assertTrue(canvas.shows("x128"));
        assertTrue(canvas.shows("Kai wants"));
        assertFalse(canvas.joined().contains("900"), canvas.joined());
    }

    @Test
    void largerAmountsAreLargerPilesWithoutCuttingThroughEachOther() {
        for (boolean blocks : new boolean[] {true, false}) {
            view = new OrderFillView(stack -> blocks);
            assertEquals(blocks ? List.of(1, 2, 8, 12) : List.of(1, 2, 4, 5), Stream.of(10, 11, 12, 13).map(slot -> pile(slot).size()).toList());
            List<ViewCanvas.Stack> pile = pile(13);
            for (int i = 1; i < pile.size(); i++) {
                for (ViewCanvas.Stack behind : pile.subList(0, i)) {
                    assertFalse(behind.area().equals(pile.get(i).area()) && behind.z() == pile.get(i).z(), "two items in one place");
                }
            }
        }
        view = new OrderFillView();
        assertEquals(1, pile(10).size(), "without a renderer the items are drawn flat");
    }

    @Test
    void onlyPossibleOptionsForwardAPlainClick() {
        view.arrange(LARGE, limited(), "", 0);
        for (int slot : List.of(10, 13, 14, 22)) {
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(-1, view.press(slot, 0, true));
        }
        for (int slot : List.of(4, 11, 12, 0, -1, MenuView.FIRST_VIRTUAL)) {
            assertEquals(-1, view.press(slot, 0, false));
        }
        view.arrange(LARGE, none(), "", 0);
        for (int slot : List.of(10, 13, 14)) {
            assertEquals(-1, view.press(slot, 0, false));
        }
    }

    @Test
    void theNarratorHearsTheValueOrTheReason() {
        view.arrange(LARGE, limited(), "", 0);
        assertEquals(List.of("Sell 1", "5 before tax"), describe(10));
        assertEquals(List.of("Cannot sell 16", "You have only 10"), describe(11));
        assertEquals(List.of("Cannot sell 64", "Only 20 wanted"), describe(12));
        assertEquals(List.of(), describe(4), "the item keeps its own tooltip");
        assertEquals(List.of(), describe(22));
    }

    @Test
    void onlyAnAmountWithATotalOrAReasonHasItsOwnTooltip() {
        assertFalse(view.ownTooltip(10), "nothing is known before the menu is read");
        view.arrange(LARGE, limited(), "", 0);
        assertEquals(List.of(10, 11, 12, 13), IntStream.range(0, 27).filter(view::ownTooltip).boxed().toList());
        view.arrange(LARGE, order("a gift", 20, 10, "Sell 1", "Cannot sell 16", "Cannot sell 64", "Sell 10"), "", 0);
        assertEquals(List.of(11, 12), IntStream.range(0, 27).filter(view::ownTooltip).boxed().toList(), "without a total only the reasons");
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172"})
    void everythingFitsWithoutOverlapInBothFonts(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (UiStyle style : List.of(UiStyle.MINECRAFT_PLUS, UiStyle.MODERN)) {
            use(style);
            for (boolean blocks : new boolean[] {true, false}) {
                view = new OrderFillView(stack -> blocks);
                for (List<MenuEntry> entries : List.of(open(), limited(), none(), huge())) {
                    MenuLayout layout = view.arrange(area, entries, "", 0);
                    assertNull(layout.pager());
                    assertApart(area, layout.cells().stream().map(OrderFillViewTest::rect).toList());
                    assertEquals(entries.stream().map(MenuEntry::slot).sorted().toList(), slots(layout).stream().sorted().toList());
                    for (int pointed : new int[] {-1, 4, 10, 13, 14, 22}) {
                        ViewCanvas canvas = draw(area, entries, pointed);
                        canvas.assertInside(area);
                        canvas.assertTextsApart();
                    }
                }
            }
        }
    }

    @Test
    void aLargeAmountIsShownWholeOrOnlyByTheTooltipAndTheNarrator() {
        ViewCanvas large = draw(LARGE, huge(), -1);
        for (String text : List.of("1,234,567.89", "1000000")) {
            assertTrue(large.joined().contains(text), "Missing " + text + " in " + large.joined());
        }
        for (Rect area : WINDOWS) {
            ViewCanvas canvas = draw(area, huge(), -1);
            for (ViewCanvas.Text text : canvas.texts) {
                assertTrue(text.scale() >= 1, text + " is too small to read");
                assertFalse(text.value().matches(".*\\d.*\\.\\.\\."), text + " is cut");
            }
        }
        assertEquals(List.of("Sell 1000000", "1,234,567,890,000 before tax"), describe(13));
    }

    @Test
    void theWayBackHasItsOwnPlace() {
        for (Rect area : WINDOWS) {
            assertEquals(PageFrame.of(area).back(), rect(cell(view.arrange(area, open(), "", 0), 22)));
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172"})
    void theSecondHalfOfADoubleClickCannotConfirm(int width, int height) {
        Rect area = new Rect(0, 0, width, height);
        List<MenuEntry> question = Stream.of(11, 13, 15).map(slot -> new MenuEntry(slot, slot == 11 ? "Confirm" : slot == 13 ? "Oak Log" : "Cancel",
                slot == 13 ? "Selling: 16\nUnit price: 0.50 coins\nTax: 0.40 coins\nYou receive: 7.60 coins\nBuyer: Kai" : "",
                MenuKind.SHOP.role("Confirm sale", 3, slot))).toList();
        Rect confirm = rect(cell(new ConfirmView().arrange(area, question, "", 0), 11));
        for (Cell cell : view.arrange(area, open(), "", 0).cells()) {
            Rect overlap = rect(cell).intersect(confirm);
            assertTrue(cell.slot() == 22 || overlap.width() == 0 || overlap.height() == 0, cell + " is where Confirm appears");
        }
    }

    @Test
    void menusWithoutKnownTermsAreLeftToTheOrdinaryLayout() {
        assertTrue(OrderFillView.supports(open()));
        assertTrue(OrderFillView.supports(none()));
        assertFalse(OrderFillView.supports(List.of()));
        assertFalse(OrderFillView.supports(List.of(entry(4, "This order is no longer open", ""), entry(22, "Back", ""))));
        assertFalse(OrderFillView.supports(replaced(4, entry(4, "Oak Log", "Pays: 5 coins each\nWanted: 64\nBuyer: Kai"))));
        assertFalse(OrderFillView.supports(replaced(4, entry(4, "Oak Log", open().getFirst().lore() + "\nEnds in: 2 days"))));
        assertFalse(OrderFillView.supports(replaced(12, entry(12, "Sell a stack", ""))));
        assertFalse(OrderFillView.supports(replaced(13, entry(13, "Sell any", ""))));
        assertFalse(OrderFillView.supports(replaced(14, entry(14, "Cancel order", ""))));
        assertFalse(OrderFillView.supports(open().stream().filter(entry -> entry.slot() != 11).toList()));
    }

    private void use(UiStyle style) {
        ChatConfig.set(directory.resolve("style.json"), ChatConfig.DEFAULTS.withStyle(style));
        font = style == UiStyle.MODERN ? MODERN : ViewCanvas.FONT;
    }

    private ViewCanvas draw(Rect area, List<MenuEntry> entries, int pointed) {
        view.arrange(area, entries, "", 0);
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(Items.OAK_LOG, 64), pointed);
        return canvas;
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> ItemStack.EMPTY);
    }

    private List<ViewCanvas.Stack> pile(int slot) {
        ViewCanvas canvas = draw(LARGE, open(), -1);
        Rect card = rect(cell(view.arrange(LARGE, open(), "", 0), slot));
        return canvas.stacks.stream().filter(stack -> stack.area().equals(stack.area().intersect(card))).toList();
    }

    private boolean inButton(Rect part, List<MenuEntry> entries, int slot) {
        return inside(part, rect(cell(view.arrange(LARGE, entries, "", 0), slot)));
    }

    private static boolean inside(Rect part, Rect whole) {
        return part.equals(part.intersect(whole));
    }

    private static List<MenuEntry> open() {
        return order("0.50 coins", 128, 96, "Sell 1", "Sell 16", "Sell 64", "Sell 96");
    }

    private static List<MenuEntry> limited() {
        return order("5 coins", 20, 10, "Sell 1", "Cannot sell 16", "Cannot sell 64", "Sell 10");
    }

    private static List<MenuEntry> none() {
        return order("5 coins", 64, 0, "Cannot sell 1", "Cannot sell 16", "Cannot sell 64", "Cannot sell any").stream()
                .filter(entry -> entry.slot() != 14).toList();
    }

    private static List<MenuEntry> huge() {
        return order("1,234,567.89 coins", 2_000_000, 1_000_000, "Sell 1", "Sell 16", "Sell 64", "Sell 1000000");
    }

    private static List<MenuEntry> order(String price, long wanted, long held, String one, String some, String many, String all) {
        return List.of(entry(4, "Oak Log", "Pays: " + price + " each\nWanted: " + wanted + "\nYou have: " + held + "\nBuyer: Kai"),
                entry(10, one, ""), entry(11, some, ""), entry(12, many, ""), entry(13, all, ""), entry(14, "Sell custom amount", ""),
                entry(22, "Back", ""));
    }

    private static List<MenuEntry> replaced(int slot, MenuEntry other) {
        return open().stream().map(entry -> entry.slot() == slot ? other : entry).toList();
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, role(slot));
    }

    private static MenuKind.Role role(int slot) {
        return MenuKind.SHOP.role("Sell to buy order", 3, slot);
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
