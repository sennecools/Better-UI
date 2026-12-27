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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SellViewTest {
    // The 680 by 400 menu of the owner's screenshots, below the heading and beside the inventory.
    private static final Rect OWNER = new Rect(150, 95, 488, 330);
    private static final Font FONT = new Font(id -> new Glyphs(), false);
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
    @CsvSource({"660, 330", "488, 330", "400, 330", "228, 330", "524, 218", "352, 218", "228, 210", "364, 209", "364, 152", "244, 130",
            "228, 130", "228, 110"})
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
    @CsvSource({"364, 72", "244, 50"})
    void aLowAreaOnlyOffersTheItemAndNeverListsUnseenTerms(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        MenuLayout layout = view.arrange(area, empty(), "", 0);
        assertEquals(List.of(4, 40, 45), layout.cells().stream().map(Cell::slot).toList());
        assertApart(area, layout.cells().stream().map(SellViewTest::rect).toList());
        assertTrue(draw(-1).shows("Click one in your inventory"));

        view.arrange(area, ready(), "", 0);
        assertTrue(draw(-1).shows("Close the inventory for steps 2 to 4"));
        assertFalse(draw(-1).shows("List for sale"));
    }

    @Test
    void ownerScaleShowsEveryStepInFull() {
        view.arrange(OWNER, ready(), "", 0);
        Canvas canvas = draw(-1);
        for (String text : List.of("1", "Oak Log", "Click another inventory item to change", "Category: Building",
                "2", "Items per purchase", "What a buyer gets each time", "-16", "-1", "16 items", "+1", "+16",
                "3", "Price per purchase", "What a buyer pays each time", "-1 coin", "20 coins", "+1 coin",
                "4", "Put in stock", "Taken from your inventory", "-10", "70 items", "+10", "All (128)",
                OFFER, "You put in 70 items = 4 purchases, 6 items left over.",
                "Gross", "80 coins", "Tax", "4 coins (5.00%)", "Net payout", "76 coins", "← Back", "List for sale")) {
            assertTrue(canvas.shows(text), "Missing: " + text);
        }
        assertTrue(canvas.texts.stream().noneMatch(text -> text.value().contains("...")), canvas.joined());
        assertEquals(List.of(32), canvas.icons.stream().map(Rect::width).toList());
    }

    @Test
    void quickStepsLineUpAtOwnerScale() {
        MenuLayout layout = view.arrange(OWNER, ready(), "", 0);
        assertEquals(rect(cell(layout, 10)).x(), rect(cell(layout, 28)).x());
        assertEquals(rect(cell(layout, 13)).x(), rect(cell(layout, 22)).x());
        assertEquals(rect(cell(layout, 13)).x(), rect(cell(layout, 31)).x());
        assertEquals(rect(cell(layout, 13)).right(), rect(cell(layout, 22)).right());
        assertEquals(rect(cell(layout, 16)).right(), rect(cell(layout, 35)).right());
    }

    @ParameterizedTest
    @CsvSource({"660, 330", "488, 330", "352, 218", "228, 210", "364, 152", "244, 130", "228, 130", "364, 72", "244, 50"})
    void drawingStaysInsideTheAreaAndNoTextsMeet(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (List<MenuEntry> entries : List.of(ready(), empty(), expensive())) {
            view.arrange(area, entries, "", 0);
            Canvas canvas = draw(13);
            for (Rect drawn : canvas.all()) {
                assertEquals(drawn, drawn.intersect(area), "Outside the area");
            }
            for (int i = 0; i < canvas.texts.size(); i++) {
                for (Text other : canvas.texts.subList(i + 1, canvas.texts.size())) {
                    Rect overlap = canvas.texts.get(i).area().intersect(other.area());
                    assertTrue(overlap.width() == 0 || overlap.height() == 0, canvas.texts.get(i) + " covers " + other);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"352, 218", "364, 152", "244, 130", "228, 130"})
    void smallWindowsKeepTheAmountsAndTheWholeOffer(int width, int height) {
        view.arrange(new Rect(0, 0, width, height), ready(), "", 0);
        Canvas canvas = draw(-1);
        for (String text : List.of("2", "16 items", "3", "20 coins", "4", "-16", "+16", "-10", "+10")) {
            assertTrue(canvas.shows(text), "Missing: " + text);
        }
        assertTrue(canvas.shows("70 items") || canvas.shows("70"));
        assertTrue(canvas.joined().contains(OFFER), canvas.joined());
        assertTrue(canvas.joined().contains("You put in 70 items = 4 purchases, 6 items left over."), canvas.joined());
    }

    @ParameterizedTest
    @CsvSource({"488, 330", "352, 218", "364, 152"})
    void thePayoutStaysVisibleWhereThereIsRoom(int width, int height) {
        view.arrange(new Rect(0, 0, width, height), ready(), "", 0);
        Canvas canvas = draw(-1);
        assertTrue(canvas.shows("Net payout"));
        assertTrue(canvas.shows("76 coins"));
    }

    @ParameterizedTest
    @CsvSource({"488, 330", "352, 218", "228, 210", "364, 152", "244, 130", "228, 130"})
    void aLongPriceLosesItsUnitButNoDigits(int width, int height) {
        view.arrange(new Rect(0, 0, width, height), expensive(), "", 0);
        Canvas canvas = draw(-1);
        assertTrue(canvas.shows("1,234,567.89 coins") || canvas.shows("1,234,567.89"), canvas.joined());
        assertTrue(canvas.shows("10000 items") || canvas.shows("10000"), canvas.joined());
    }

    @Test
    void withoutAnItemTheFirstStepStandsOutAndTheRestSaysWhatIsMissing() {
        MenuLayout layout = view.arrange(OWNER, empty(), "", 0);
        assertTrue(view.needsItem());
        Canvas canvas = draw(-1);
        assertTrue(canvas.fills.contains(new Fill(rect(cell(layout, 4)), MenuPainter.alpha(UiPalette.CYAN, 0x30))));
        assertTrue(canvas.shows("Choose an item"));
        assertTrue(canvas.shows("Click one in your inventory"));
        assertTrue(canvas.shows("Choose an item first"), "The stock row gives its reason");
        assertEquals(UiPalette.CYAN, canvas.color("Type a price"));
        assertEquals(UiPalette.RED, canvas.color("Choose an item in your inventory"));
        assertEquals(UiPalette.RED, canvas.color("Set a price per purchase"));
        assertEquals(UiPalette.DISABLED, canvas.color("List for sale"));
        assertEquals(List.of(), canvas.icons, "The placeholder pane is not an item");
    }

    @Test
    void anItemCannotPretendToBeTheEmptyStep() {
        List<MenuEntry> entries = with(ready(), entry(4, "Choose an item", "Click one in your inventory\nClick another inventory item to change"));
        view.arrange(OWNER, entries, "", 0);
        assertFalse(view.needsItem());
        assertEquals(1, draw(-1).icons.size());
        view.arrange(OWNER, List.of(), "", 0);
        assertTrue(view.needsItem());
    }

    @Test
    void possibleActionsForwardTheirSlotForBothMouseButtons() {
        view.arrange(OWNER, ready(), "", 0);
        for (int slot : SLOTS) {
            int expected = slot == 4 ? -1 : slot;
            assertEquals(expected, view.press(slot, 0, false));
            assertEquals(expected, view.press(slot, 1, false), "Right click takes ten coins at once");
            assertEquals(-1, view.press(slot, 0, true));
        }
        assertEquals(-1, view.press(12, 0, false));
        assertEquals(-1, view.press(-1, 0, false));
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
    }

    @Test
    void theListButtonIsTheOnlyPrimaryOneAndWaitsForTheServer() {
        Rect submit = rect(cell(view.arrange(OWNER, ready(), "", 0), 49));
        Fill face = new Fill(new Rect(submit.x() + 2, submit.y() + 2, submit.width() - 4, submit.height() - 4), UiPalette.CYAN);
        assertTrue(draw(-1).fills.contains(face));
        assertEquals(1, draw(-1).fills.stream().filter(fill -> fill.color() == UiPalette.CYAN).count());

        view.arrange(OWNER, with(ready(), entry(49, "Processing...", "")), "", 0);
        assertFalse(draw(-1).fills.contains(face));
        assertTrue(draw(-1).shows("Processing..."));
        assertEquals(-1, view.press(49, 0, false));
    }

    @Test
    void tooLittleStockIsShownAsAProblem() {
        view.arrange(OWNER, with(ready(), entry(49, "List for sale", "You put in 12 items, a purchase needs 16.")), "", 0);
        assertEquals(UiPalette.RED, draw(-1).color("You put in 12 items, a purchase needs 16."));
        assertEquals(-1, view.press(49, 0, false));

        view.arrange(OWNER, with(ready(), entry(49, "List for sale", OFFER + "\nYou put in 70 items = 4 purchases.\nTotal is too large")), "", 0);
        assertEquals(UiPalette.RED, draw(-1).color("Total is too large"));
    }

    @Test
    void goldIsKeptForCoinAmounts() {
        view.arrange(OWNER, ready(), "", 0);
        List<Text> gold = draw(-1).texts.stream().filter(text -> text.color() == UiPalette.GOLD).toList();
        assertEquals(4, gold.size());
        assertTrue(gold.stream().allMatch(text -> text.value().contains(" coins")), gold.toString());
    }

    @Test
    void theIconNeverCarriesACount() {
        view.arrange(OWNER, ready(), "", 0);
        assertEquals(List.of(""), draw(-1).decorations);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 109})
    void tinyAreasAndMissingEntriesAreHarmless(int size) {
        assertDoesNotThrow(() -> {
            for (List<MenuEntry> entries : List.of(ready(), empty(), List.<MenuEntry>of(), List.of(entry(13, "Items per purchase: 1", "")))) {
                view.arrange(new Rect(0, 0, size, size), entries, "", 0);
                draw(-1);
                view.arrange(OWNER, entries, "", 0);
                draw(-1);
            }
        });
    }

    private Canvas draw(int pointed) {
        Canvas canvas = new Canvas();
        view.draw(canvas, FONT, slot -> new ItemStack(slot == 4 ? Items.OAK_LOG : Items.LIME_DYE, 16), pointed);
        return canvas;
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

    private record Text(String value, Rect area, int color) {
    }

    private record Fill(Rect area, int color) {
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Text> texts = new ArrayList<>();
        private final List<Fill> fills = new ArrayList<>();
        private final List<Rect> icons = new ArrayList<>();
        private final List<String> decorations = new ArrayList<>();

        private Canvas() {
            super(Minecraft.getInstance(), null);
        }

        private boolean shows(String value) {
            return texts.stream().anyMatch(text -> text.value().equals(value));
        }

        private int color(String value) {
            return texts.stream().filter(text -> text.value().equals(value)).findFirst().orElseThrow().color();
        }

        private String joined() {
            return String.join(" ", texts.stream().map(Text::value).toList());
        }

        private List<Rect> all() {
            List<Rect> all = new ArrayList<>(texts.stream().map(Text::area).toList());
            all.addAll(fills.stream().map(Fill::area).toList());
            all.addAll(icons);
            return all;
        }

        @Override
        public void fill(int left, int top, int right, int bottom, int color) {
            fills.add(new Fill(new Rect(left, top, right - left, bottom - top), color));
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            texts.add(new Text(text, new Rect(x, y, font.width(text), 8), color));
            return x + font.width(text);
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
            Matrix4f pose = pose().last().pose();
            int size = Math.round(16 * pose.m00());
            icons.add(new Rect(Math.round(pose.m30()) + x, Math.round(pose.m31()) + y, size, size));
        }

        @Override
        public void renderItemDecorations(Font font, ItemStack stack, int x, int y, String text) {
            decorations.add(text);
        }
    }

    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(6);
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
