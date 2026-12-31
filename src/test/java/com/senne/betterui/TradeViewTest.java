package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TradeViewTest {
    private static final int DOCK_WIDTH = 172;
    private static final int DOCK_HEIGHT = 80;
    private static final int SIDE_DOCK_FROM = 420;
    private static final List<Integer> YOURS = List.of(9, 10, 11, 18, 19, 20, 27, 28, 29);
    private static final List<Integer> THEIRS = List.of(15, 16, 17, 24, 25, 26, 33, 34, 35);

    private final TradeView view = new TradeView();
    private final Map<Integer, MenuEntry> entries = new TreeMap<>();
    private final Map<Integer, ItemStack> stacks = new TreeMap<>();
    private final IntFunction<ItemStack> source = slot -> stacks.getOrDefault(slot, ItemStack.EMPTY);

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @AfterEach
    void stopMoving() {
        Motion.reset();
        Motion.clock = Util::getMillis;
        Motion.enabled = ChatConfig::menuAnimations;
    }

    @Test
    void theOpeningNeverCoversTheInventoryAndEndsWhereTheStillPageIs() {
        editing();
        offers();
        arrange(960, 540);
        Motion.enabled = () -> false;
        ViewCanvas still = draw(-1);

        long[] now = {1_000};
        Motion.clock = () -> now[0];
        Motion.enabled = () -> true;
        Motion.frame();
        Rect pockets = view.inventory();
        // Only a fade lies this high; the host draws the slots after the page, and they would be lost under it.
        List<Rect> fades = draw(-1).fills.stream().filter(fill -> fill.z() > 200).map(ViewCanvas.Fill::area).toList();
        assertFalse(fades.isEmpty());
        for (Rect fade : fades) {
            Rect covered = fade.intersect(pockets);
            assertTrue(covered.width() == 0 || covered.height() == 0, fade + " covers the inventory");
        }

        now[0] += 1_000;
        assertEquals(still.fills, draw(-1).fills);
    }

    @Test
    void onlyATradeIsRecognized() {
        editing();
        assertTrue(TradeView.supports(shown()));
        put(50, "Cancel", "");
        assertFalse(TradeView.supports(shown()));
        confirming();
        assertTrue(TradeView.supports(shown()));
        put(0, "Jade: ready", "");
        assertFalse(TradeView.supports(shown()));
        assertEquals(List.of(), view.arrange(area(960, 540, true), shown(), "", 0).cells());
        assertDoesNotThrow(() -> draw(-1));
        assertEquals(-1, view.press(50, 0, false));
        assertFalse(TradeView.supports(List.of()));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270", "667, 393", "960, 540"})
    void bothFullMenusFitWithChangesAndLongAmounts(int width, int height) {
        editing();
        offers();
        changed();
        put(1, "You add $123,456,789.00", "");
        ViewCanvas offers = assertFits(width, height);
        assertTrue(offers.joined().contains("32") && offers.shows("16") || offers.joined().contains("Diamond: 32 -> 16"), offers.joined());
        assertTrue(offers.shows("was 32") || offers.shows("!"), offers.joined());
        Rect ready = box(arrange(width, height), 48);

        confirming();
        offers();
        put(1, "You give $123,456,789.00", "");
        assertFits(width, height);
        Rect overlap = ready.intersect(box(arrange(width, height), 49));
        assertTrue(overlap.width() == 0 || overlap.height() == 0, "Confirm is where Ready was");
    }

    @Test
    void largeTradeHasThePlacesOfTheApprovedDrawing() {
        editing();
        MenuLayout layout = arrange(960, 540);
        Rect area = area(960, 540, true);
        assertEquals(new Rect(area.x() + 11, area.y() + 129, 162, 76), view.inventory());
        assertEquals(new Rect(area.x() + 198, area.y() + 62, 44, 44), box(layout, 9));
        assertEquals(new Rect(area.x() + 369, area.y() + 62, 44, 44), box(layout, 15));
        assertEquals(new Rect(area.x() + 521, area.y() + 28, 139, 216), box(layout, 8));
        assertEquals(PageFrame.of(area).answers().yes(), box(layout, 48));
        assertEquals(PageFrame.of(area).answers().no(), box(layout, 50));
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Trade with Jade", "Your inventory", "Click an item to offer it", "Still in your bag", "You give", "You get",
                "Nothing moves until you both confirm")) {
            assertTrue(canvas.shows(text), "Missing " + text);
        }
        assertEquals(UiPalette.TEXT, canvas.color("Nothing moves until you both confirm"));
        confirming();
        assertEquals(PageFrame.of(area).back(), box(arrange(960, 540), 45));
        canvas = draw(-1);
        for (String text : List.of("Make this trade?", "Back", "Oak Log", "x64", "Diamond", "Your coins", "500 coins", "250 coins")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(null, view.inventory());
    }

    @ParameterizedTest
    @CsvSource({"300 coins", "4 gems", "1 coin", "$4.00"})
    void paymentKeepsTheCurrencyOfTheServer(String amount) {
        confirming();
        put(1, "You give " + amount, "");
        arrange(960, 540);
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.GOLD, canvas.color(amount));
        assertFalse(canvas.shows("4 coins") || canvas.shows("1 coins"), canvas.joined());
        assertEquals(49, view.press(49, 0, false));
    }

    @Test
    void changeIsOneSentenceAndANewItemIsNotCalledZero() {
        editing();
        changed();
        arrange(960, 540);
        assertTrue(draw(-1).joined().contains("Jade changed the  Diamond:  32 16"), draw(-1).joined());
        put(22, "Jade changed the offer", "Diamond: 0 -> 16\nReady is off for both");
        arrange(960, 540);
        assertTrue(draw(-1).shows("new") && draw(-1).shows("16 Diamond"), draw(-1).joined());
    }

    @Test
    void whileEditingOnlyYourOwnPartsCanBePressed() {
        editing();
        arrange(480, 270);
        for (int slot : List.of(1, 9)) {
            assertEquals(List.of(slot, slot, -1), List.of(view.press(slot, 0, false), view.press(slot, 1, false), view.press(slot, 0, true)));
        }
        for (int slot : List.of(48, 50)) {
            assertEquals(List.of(slot, -1), List.of(view.press(slot, 0, false), view.press(slot, 1, false)));
        }
        for (int slot : List.of(-1, 0, 7, 8, 10, 12, 14, 15, 22, 49, 54, MenuView.FIRST_VIRTUAL)) {
            assertEquals(-1, view.press(slot, 0, false), "slot " + slot);
        }
    }

    @Test
    void readyWaitsForTheServerAndCanBeTakenBack() {
        editing();
        put(48, "Ready in 2", "");
        arrange(960, 540);
        assertEquals(-1, view.press(48, 0, false));
        assertEquals(UiPalette.DISABLED, draw(48).color("Ready in 2..."));
        put(48, "Not ready", "");
        arrange(960, 540);
        assertEquals(48, view.press(48, 0, false));
        assertTrue(draw(-1).shows("Take back ready"));
    }

    @Test
    void frozenTermsOnlyHaveTheirThreeButtons() {
        confirming();
        arrange(480, 270);
        assertEquals(List.of(45, 49, 50), IntStream.range(-1, 90).filter(slot -> view.press(slot, 0, false) == slot && slot >= 0).boxed().toList());
        assertEquals(-1, view.press(49, 1, false));
        for (String name : List.of("Read it first", "Waiting for Jade", "Trading...", "Shift-click")) {
            put(49, name, "");
            arrange(480, 270);
            assertEquals(-1, view.press(49, 0, false), name);
        }
    }

    @Test
    void loreOfAPlayerCannotMarkAnItemAsChanged() {
        editing();
        put(15, "Diamond", "Changed");
        arrange(480, 270);
        assertEquals(List.of("You get: Diamond, 16"), view.describe(15, source));
        assertFalse(draw(-1).shows("!"));
    }

    @Test
    void narratorNamesSideItemCountAndChange() {
        editing();
        changed();
        arrange(480, 270);
        assertEquals(List.of("You give: Oak Log, 64", "Enter takes it back"), view.describe(9, source));
        assertEquals(List.of("You get: Diamond, 16", "Changed, was 32"), view.describe(15, source));
        assertEquals(List.of("You add $250.00", "Balance: $500.00"), view.describe(1, source));
        assertEquals(List.of("Jade changed the offer", "Diamond: 32 -> 16", "Ready is off for both"), view.describe(22, source));
        assertEquals(List.of("Ready", "You: not ready", "Jade: not ready"), view.describe(48, source));
        stacks.put(54, new ItemStack(Items.DIAMOND, 5));
        assertTrue(view.describe(54, source).getFirst().endsWith(", 5"));

        confirming();
        arrange(480, 270);
        assertEquals(List.of("Confirm trade", "You: your turn", "Jade: confirmed", "You give:", "64x Oak Log"), view.describe(49, source));
    }

    @Test
    void renamedItemSaysWhatItReallyIs() {
        confirming();
        ItemStack paper = new ItemStack(Items.PAPER);
        paper.set(DataComponents.CUSTOM_NAME, Component.literal("Nether Star"));
        put(15, "Nether Star", "");
        stacks.put(15, paper);
        arrange(960, 540);
        assertTrue(view.describe(15, source).contains("Real item: minecraft:paper"));
        assertEquals(UiPalette.ORANGE, draw(-1).color(Items.PAPER.getDescription().getString()));
    }

    @Test
    void nobodyConfirmsAnAmountThatIsNotOnTheScreen() {
        confirming();
        put(1, "You give $" + "123,".repeat(20) + "456.00", "");
        arrange(480, 270);
        ViewCanvas canvas = draw(-1);
        assertFalse(canvas.joined().contains("123,"));
        assertEquals(UiPalette.DISABLED, canvas.color("Confirm"));
        assertEquals(List.of(-1, 45, 50), List.of(view.press(49, 0, false), view.press(45, 0, false), view.press(50, 0, false)));
    }

    @Test
    void gettingNothingBackIsAWarning() {
        confirming();
        entries.remove(15);
        stacks.remove(15);
        put(7, "You get $0.00", "");
        arrange(480, 270);
        assertEquals(UiPalette.RED, draw(-1).color("You get nothing back"));
        assertTrue(view.describe(49, source).contains("You get nothing back"));
    }

    @Test
    void arrowKeysSkipEmptyPlacesAndHeads() {
        editing();
        List<Cell> cells = arrange(480, 270).cells();
        assertEquals(List.of(9, 1, 15, 7, 48, 50, 49), cells.stream().map(Cell::slot).filter(view::focusable).toList());
        assertTrue(IntStream.range(54, 90).allMatch(view::focusable));
    }

    private void editing() {
        start();
        put(0, "You: not ready", "");
        put(1, "You add $250.00", "Balance: $500.00");
        put(7, "Jade adds $0.00", "");
        put(8, "Jade: not ready", "");
        for (int slot : new int[]{12, 14, 21, 23, 30, 32}) {
            put(slot, "Not ready", "");
        }
        item(9, "Oak Log", "Click to take it back", new ItemStack(Items.OAK_LOG, 64));
        item(15, "Diamond", "", new ItemStack(Items.DIAMOND, 16));
        put(48, "Ready", "");
        put(49, "How to trade", "Click an item in your inventory");
        put(50, "Cancel trade", "");
    }

    private void confirming() {
        start();
        put(0, "You: your turn", "500 coins -> 250 coins");
        put(1, "You give $250.00", "");
        put(7, "You get $95.00", "Tax: $5.00");
        put(8, "Jade: confirmed", "");
        item(9, "Oak Log", "", new ItemStack(Items.OAK_LOG, 64));
        item(15, "Diamond", "", new ItemStack(Items.DIAMOND, 16));
        put(45, "Back to the offers", "");
        put(49, "Confirm", "You give:\n64x Oak Log");
        put(50, "Cancel trade", "");
    }

    private void start() {
        entries.clear();
        stacks.clear();
    }

    private void changed() {
        put(14, "This row changed", "");
        item(15, "Diamond", "Changed", new ItemStack(Items.DIAMOND, 16));
        put(22, "Jade changed the offer", "Diamond: 32 -> 16\nReady is off for both");
    }

    private void offers() {
        Stream.concat(YOURS.stream(), THEIRS.stream())
                .forEach(slot -> item(slot, "Enchanted Netherite Chestplate", "", new ItemStack(Items.DIAMOND, 64)));
    }

    private void item(int slot, String name, String lore, ItemStack stack) {
        put(slot, name, lore);
        stacks.put(slot, stack);
    }

    private void put(int slot, String name, String lore) {
        entries.put(slot, new MenuEntry(slot, name, lore, MenuKind.SHOP.role(TradeView.TITLE, 6, slot)));
    }

    private List<MenuEntry> shown() {
        return List.copyOf(entries.values());
    }

    private MenuLayout arrange(int width, int height) {
        boolean editing = !entries.containsKey(45);
        return view.arrange(area(width, height, editing), shown(), "", 0);
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, source, pointed);
        return canvas;
    }

    // The same room as the menu screen leaves: the inventory stands beside the offers, or below them in a small window.
    private static Rect area(int width, int height, boolean editing) {
        ModalShell shell = ModalShell.of(width, height);
        Rect content = shell.content();
        if (new TradeView().holdsInventory(content)) {
            return content;
        }
        boolean beside = shell.width() >= SIDE_DOCK_FROM;
        return new Rect(content.x(), content.y(), content.width() - (editing && beside ? DOCK_WIDTH : 0),
                content.height() - (editing && !beside ? DOCK_HEIGHT : 0));
    }

    private static Rect box(MenuLayout layout, int slot) {
        Cell cell = layout.cells().stream().filter(shown -> shown.slot() == slot).findFirst().orElseThrow();
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private ViewCanvas assertFits(int width, int height) {
        Rect area = area(width, height, !entries.containsKey(45));
        List<Rect> boxes = arrange(width, height).cells().stream().map(cell -> new Rect(cell.x(), cell.y(), cell.width(), cell.height())).toList();
        for (int i = 0; i < boxes.size(); i++) {
            Rect box = boxes.get(i);
            assertEquals(box, box.intersect(area), "Outside the area");
            for (Rect other : boxes.subList(i + 1, boxes.size())) {
                Rect overlap = box.intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, box + " covers " + other);
            }
        }
        ViewCanvas canvas = draw(-1);
        canvas.assertInside(area);
        canvas.assertTextsApart();
        Rect inventory = view.inventory();
        for (Rect box : boxes) {
            assertTrue(inventory == null || box.intersect(inventory).width() == 0 || box.intersect(inventory).height() == 0, box + " covers the inventory");
        }
        assertTrue(canvas.shows("$123,456,789.00") && canvas.shows("You") && canvas.shows("Jade"), canvas.joined());
        // The large change bar repeats the changed item.
        int repeated = inventory == null ? 0 : 1;
        assertEquals(YOURS.size() + THEIRS.size() + repeated, canvas.stacks.size());
        return canvas;
    }
}
