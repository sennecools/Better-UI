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
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class OrderCreateViewTest {
    // Beside the inventory in a window of 960 by 540.
    private static final Rect LARGE = new Rect(322, 120, 488, 330);
    // Beside the inventory in a window of 667 by 393.
    private static final Rect SKETCH = new Rect(230, 96, 379, 251);
    // Without the inventory in a window of 480 by 270.
    private static final Rect ROWS = new Rect(58, 74, 364, 152);
    private static final Font MODERN_WIDTH = ViewCanvas.font(new Glyphs(5));
    private static final List<Font> FONTS = List.of(ViewCanvas.FONT, MODERN_WIDTH);
    private static final List<Integer> SLOTS = List.of(4, 10, 11, 12, 14, 20, 24, 27, 31);
    private static final String MISSING = "Click one in your inventory";

    private final OrderCreateView view = new OrderCreateView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void takesOverTheFormsOfBothServers() {
        for (List<MenuEntry> entries : List.of(ready(), empty(), busy(), old(), oldEmpty())) {
            assertTrue(OrderCreateView.supports(entries), entries.toString());
        }
        assertFalse(view.ownHeading(), "the menu keeps its title beside the inventory button");
        assertNull(view.searchFrame());
    }

    @Test
    void unknownFormsKeepTheOrdinaryLayout() {
        assertFalse(OrderCreateView.supports(List.of()));
        for (int slot : new int[] {4, 14, 20, 31}) {
            assertFalse(OrderCreateView.supports(without(ready(), slot)), "slot " + slot);
        }
        assertFalse(OrderCreateView.supports(with(ready(), entry(14, "Quantity: many", ""))));
        assertFalse(OrderCreateView.supports(with(ready(), entry(20, "Budget: 5 coins", ""))));
        assertFalse(OrderCreateView.supports(with(ready(), entry(31, "Shift-click", "Held in escrow: 32 coins"))));
        assertFalse(OrderCreateView.supports(with(ready(), entry(31, "Place buy order", "64x Spruce Log"))), "no price, no button");
        assertEquals(List.of(), view.arrange(LARGE, List.of(), "", 0).cells());
        assertEquals(-1, view.press(31, 0, false));
        assertEquals(List.of(), draw(-1).all());
    }

    @ParameterizedTest
    @CsvSource({"660, 330", "551, 251", "524, 218", "488, 330", "379, 251", "352, 218", "340, 210", "339, 330", "228, 330", "364, 152",
            "325, 130", "244, 130", "228, 130", "228, 110"})
    void everyControlFitsWithoutOverlap(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (List<MenuEntry> entries : List.of(ready(), empty(), old())) {
            MenuLayout layout = view.arrange(area, entries, "", 0);
            assertEquals(1, layout.pages());
            assertNull(layout.pager());
            assertEquals(SLOTS, layout.cells().stream().map(Cell::slot).sorted().toList());
            assertApart(area, layout.cells().stream().map(OrderCreateViewTest::rect).toList());
        }
    }

    @ParameterizedTest
    @CsvSource({"364, 72", "325, 50", "244, 50"})
    void aLowAreaOnlyOffersTheItemAndNeverAnOrder(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        assertEquals(List.of(4, 24, 27), view.arrange(area, empty(), "", 0).cells().stream().map(Cell::slot).toList());
        assertTrue(draw(-1).shows(MISSING));
        assertEquals(List.of(4, 24, 27), view.arrange(area, ready(), "", 0).cells().stream().map(Cell::slot).toList());
        assertTrue(draw(-1).shows("Close the inventory to set your price"));
        assertEquals(-1, view.press(31, 0, false), "terms that are not on the screen");
    }

    @Test
    void theLargeFormShowsTheWholeApprovedPicture() {
        for (Font font : FONTS) {
            view.arrange(LARGE, ready(), "", 0);
            ViewCanvas canvas = draw(font, -1);
            for (String text : List.of("Spruce Log", "Category: Building", "How many", "64", "items", "1", "16", "x", "You pay for each", "0.50",
                    "Click to type a price", "=", "Total", "32", "Coins set aside", "Players bring items", "Items in your inbox",
                    "Cancel: unused coins back", "Your coins", "2,500", "2,468", "Back", "Place order for 32 coins")) {
                assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
            }
            assertFalse(canvas.joined().contains("..."), canvas.joined());
            assertEquals(2, count(canvas, Items.SPRUCE_LOG), "the heading and the amount");
            assertEquals(3, count(canvas, Items.PLAYER_HEAD));
            assertEquals(1, count(canvas, Items.BARREL));
            assertEquals(1, count(canvas, Items.BRICKS), "the category shows its own item");
            assertEquals(2, canvas.icons(Icon.PEN).size());
            assertEquals(1, canvas.icons(Icon.MAIL).size());
        }
    }

    @ParameterizedTest
    @CsvSource({"379, 251", "352, 218", "340, 210"})
    void smallerWindowsKeepTheSumAndTheCoins(int width, int height) {
        for (Font font : FONTS) {
            view.arrange(new Rect(0, 0, width, height), ready(), "", 0);
            ViewCanvas canvas = draw(font, -1);
            for (String text : List.of("64", "0.50", "32", "Coins set aside", "Cancel: unused coins back", "2,500", "2,468",
                    "Place order for 32 coins")) {
                assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"364, 152", "325, 130", "244, 130", "228, 130"})
    void lowWindowsSayTheSameInRows(int width, int height) {
        for (Font font : FONTS) {
            view.arrange(new Rect(0, 0, width, height), ready(), "", 0);
            ViewCanvas canvas = draw(font, -1);
            for (String text : List.of("How many", "64", "0.50", "Total, set aside", "32 coins", "Your coins", "2,500", "After this order", "2,468",
                    "Items go to your inbox", "Cancel: unused coins back")) {
                assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 330", "551, 251", "488, 330", "379, 251", "352, 218", "340, 210", "228, 330", "364, 152", "325, 130", "244, 130",
            "228, 130", "228, 110", "364, 72", "244, 50"})
    void drawingStaysInsideTheAreaAndNoTextsMeet(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (List<MenuEntry> entries : List.of(ready(), empty(), busy(), old(), oldEmpty(), expensive(), poor())) {
            for (Font font : FONTS) {
                view.arrange(area, entries, "", 0);
                for (int pointed : new int[] {-1, 12, 14, 31}) {
                    ViewCanvas canvas = draw(font, pointed);
                    canvas.assertInside(area);
                    canvas.assertTextsApart();
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 330", "488, 330", "379, 251", "352, 218", "340, 210"})
    void aLargeSumLosesItsCoinButNoDigits(int width, int height) {
        for (Font font : FONTS) {
            view.arrange(new Rect(0, 0, width, height), expensive(), "", 0);
            ViewCanvas canvas = draw(font, -1);
            for (String text : List.of("10000", "1,234,567.89", "12,345,678,900.00")) {
                assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
            }
        }
    }

    @Test
    void whatIsLeftFollowsTheNumbersOfTheServer() {
        assertAfter("2,500 coins", "0.50 coins", "2,499.50");
        assertAfter("2,499.50 coins", "0.50 coins", "2,499");
        assertAfter("1000 coins", "1 coin", "999");
        assertAfter("12500 coins", "1 coin", "12499");
        assertAfter("$500.00", "$80.00", "$420.00");
        assertAfter("32 coins", "32 coins", "0");
    }

    @Test
    void anUnreadableBalanceIsShownWithoutASum() {
        view.arrange(LARGE, with(ready(), order("32 coins", "$5.00")), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("$5.00"));
        assertFalse(canvas.joined().contains("You need"));
        assertEquals(0, canvas.icons(Icon.RIGHT).stream().filter(icon -> icon.width() == Icon.RIGHT.width()).count());

        view.arrange(LARGE, with(ready(), entry(31, "Place buy order", "Held in escrow: 32 coins")), "", 0);
        assertFalse(draw(-1).shows("Your coins"));
        assertTrue(draw(-1).shows("Place order for 32 coins"));
    }

    @Test
    void tooFewCoinsAreNamedWhileTheServerDecides() {
        for (Rect area : List.of(LARGE, SKETCH, ROWS)) {
            view.arrange(area, poor(), "", 0);
            assertEquals(UiPalette.RED, draw(-1).color("You need 12 more"));
            assertEquals(31, view.press(31, 0, false));
        }
    }

    @Test
    void withoutAnItemOrPriceTheFormSaysWhatIsMissing() {
        view.arrange(LARGE, empty(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.TEXT, canvas.color("Choose an item in your inventory"));
        assertEquals("Choose an item in your inventory Type a price", red(canvas));
        assertEquals(UiPalette.CYAN, canvas.color("Type a price"));
        assertEquals(UiPalette.DISABLED, canvas.color("Place order"));
        assertEquals(UiPalette.MUTED, canvas.color("-"), "no sum the server did not send");
        assertEquals(0, count(canvas, Items.SPRUCE_LOG), "the placeholder pane is not an item");
        assertEquals(-1, view.press(31, 0, false));

        view.arrange(LARGE, with(ready(), entry(31, "Choose an item and price", "")), "", 0);
        assertEquals("The total is too large", red(draw(-1)));
        view.arrange(LARGE, with(ready(), entry(20, "Price per item: not set", ""), entry(31, "Choose an item and price", "")), "", 0);
        assertEquals("Type a price", red(draw(-1)));
    }

    @Test
    void anItemCannotPretendThatNothingIsChosen() {
        view.arrange(LARGE, with(ready(), entry(4, "Spruce Log", MISSING + "\nClick another inventory item to change")), "", 0);
        assertEquals(2, count(draw(-1), Items.SPRUCE_LOG));
    }

    @Test
    void theChosenAmountIsMarked() {
        MenuLayout layout = view.arrange(LARGE, ready(), "", 0);
        assertTrue(filled(draw(-1), layout, 12));
        assertFalse(filled(draw(-1), layout, 11));
        view.arrange(LARGE, with(ready(), entry(14, "Quantity: 16", "")), "", 0);
        assertTrue(filled(draw(-1), layout, 11));
        assertFalse(filled(draw(-1), layout, 12));
    }

    @Test
    void possibleActionsForwardTheirSlot() {
        for (Rect area : List.of(LARGE, SKETCH, ROWS)) {
            for (List<MenuEntry> entries : List.of(ready(), old())) {
                view.arrange(area, entries, "", 0);
                for (int slot : SLOTS) {
                    int expected = slot == 4 ? -1 : slot;
                    assertEquals(expected, view.press(slot, 0, false));
                    assertEquals(slot == 31 ? -1 : expected, view.press(slot, 1, false), "only a left click places the order");
                    assertEquals(-1, view.press(slot, 0, true));
                }
                assertEquals(-1, view.press(13, 0, false));
                assertEquals(-1, view.press(-1, 0, false));
            }
        }
    }

    @Test
    void refusedAmountsDoNothingAndLookDisabled() {
        for (MenuEntry refused : List.of(entry(12, "Quantity 64", "Unavailable: at most 32 items"), entry(12, "Quantity 64 unavailable", ""))) {
            view.arrange(LARGE, with(ready(), entry(14, "Quantity: 16", ""), refused), "", 0);
            assertEquals(-1, view.press(12, 0, false));
            assertEquals(UiPalette.DISABLED, draw(12).color("64"));
            assertEquals(11, view.press(11, 0, false));
        }
    }

    @Test
    void whileTheServerIsBusyOnlyBackWorks() {
        view.arrange(LARGE, busy(), "", 0);
        for (int slot : SLOTS) {
            assertEquals(slot == 27 ? 27 : -1, view.press(slot, 0, false), "slot " + slot);
        }
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.DISABLED, canvas.color("Processing..."));
        assertEquals("", red(canvas));
        assertFalse(canvas.shows("Your coins"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 91, 110, 210})
    void tinyAreasAreHarmless(int size) {
        assertDoesNotThrow(() -> {
            for (List<MenuEntry> entries : List.of(ready(), empty(), busy(), expensive(), without(ready(), 24), without(ready(), 27))) {
                view.arrange(new Rect(0, 0, size, size), entries, "", 0);
                draw(-1);
                view.arrange(LARGE, entries, "", 0);
                draw(-1);
            }
        });
    }

    private void assertAfter(String balance, String cost, String after) {
        view.arrange(LARGE, with(ready(), order(cost, balance)), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.texts.stream().anyMatch(text -> text.value().equals(after) && text.color() == UiPalette.GOLD && text.scale() == 1),
                after + " in: " + canvas.joined());
    }

    private ViewCanvas draw(int pointed) {
        return draw(ViewCanvas.FONT, pointed);
    }

    private ViewCanvas draw(Font font, int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(slot == 4 ? Items.SPRUCE_LOG : Items.BRICKS), pointed);
        return canvas;
    }

    private static boolean filled(ViewCanvas canvas, MenuLayout layout, int slot) {
        Rect box = layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().map(OrderCreateViewTest::rect).orElseThrow();
        return canvas.fills(new Rect(box.x() + 1, box.y(), box.width() - 2, box.height()), UiPalette.CYAN);
    }

    private static long count(ViewCanvas canvas, Item item) {
        return canvas.stacks.stream().filter(stack -> stack.stack().is(item)).count();
    }

    private static String red(ViewCanvas canvas) {
        return String.join(" ", canvas.texts.stream().filter(text -> text.color() == UiPalette.RED).map(ViewCanvas.Text::value).toList());
    }

    private static List<MenuEntry> ready() {
        return List.of(entry(4, "Spruce Log", "Click another inventory item to change"),
                entry(10, "Quantity 1", ""), entry(11, "Quantity 16", ""), entry(12, "Quantity 64", ""),
                entry(14, "Quantity: 64", "Click to type an amount"),
                entry(20, "Price per item: 0.50 coins", "Click to type a price"),
                entry(24, "Category: Building", "Click to change"),
                entry(27, "Back", ""),
                order("32 coins", "2,500 coins"));
    }

    // The menu takes the marker off the button before a view sees it.
    private static MenuEntry order(String cost, String balance) {
        return entry(31, "Place buy order", "64x Spruce Log\nHeld in escrow: " + cost + "\nBalance: " + balance);
    }

    private static List<MenuEntry> empty() {
        return with(ready(), entry(4, "Choose an item", MISSING), entry(14, "Quantity: 1", "Click to type an amount"),
                entry(20, "Price per item: not set", "Click to type a price"), entry(31, "Choose an item and price", ""));
    }

    private static List<MenuEntry> busy() {
        return with(ready(), entry(31, "Processing...", ""));
    }

    private static List<MenuEntry> old() {
        return with(ready(), entry(20, "Unit price: $0.50", "Click to type a price"), order("$32.00", "$2,500.00"));
    }

    private static List<MenuEntry> oldEmpty() {
        return with(empty(), entry(20, "Set unit price", "Click to type a price"));
    }

    private static List<MenuEntry> poor() {
        return with(ready(), order("32 coins", "20 coins"));
    }

    private static List<MenuEntry> expensive() {
        return with(ready(), entry(4, "Enchanted Netherite Chestplate of the Ancient Guardians", "Click another inventory item to change"),
                entry(14, "Quantity: 10000", "Click to type an amount"),
                entry(20, "Price per item: 1,234,567.89 coins", "Click to type a price"),
                order("12,345,678,900.00 coins", "99,999,999,999.99 coins"));
    }

    private static List<MenuEntry> with(List<MenuEntry> entries, MenuEntry... changes) {
        Map<Integer, MenuEntry> merged = new TreeMap<>();
        entries.forEach(entry -> merged.put(entry.slot(), entry));
        for (MenuEntry change : changes) {
            merged.put(change.slot(), change);
        }
        return List.copyOf(merged.values());
    }

    private static List<MenuEntry> without(List<MenuEntry> entries, int slot) {
        return entries.stream().filter(entry -> entry.slot() != slot).toList();
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role("New buy order", 4, slot));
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

    private static final class Glyphs extends FontSet {
        private final int advance;

        private Glyphs(int advance) {
            super(null, Style.DEFAULT_FONT);
            this.advance = advance;
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(advance);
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
