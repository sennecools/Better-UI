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
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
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

class ConfirmViewTest {
    private static final Rect LARGE = new Rect(150, 95, 660, 330);
    private static final Rect SMALL = new Rect(38, 75, 244, 130);
    private static final Font FONT = new Font(id -> new Glyphs(), false);
    private static final String SHOP = "\nShop: Ally's Wares (Ally)\nSold: 120\n";
    private static final String BUNDLE = "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\nStock: 40" + SHOP;
    private static final String SINGLE = "Price: 20 coins each\nPer purchase: 1 item\nStock: 40\nBuys at: 3 coins" + SHOP;
    private static final String OLD = "Price: 20 coins each\nStock: 640\nBuys at: 3 coins" + SHOP;

    private static final String BUY = BUNDLE + "Buying: 32 items (2 purchases)\nTotal: 40 coins\nBalance: 915 coins";
    private static final String BUY_CHANGED = BUNDLE + "Price changed. Now: 20 coins for 16 items\nBuying: 32 items (2 purchases)\nTotal: 40 coins\n"
            + "Balance: 15 coins\nUnavailable: you need 25 coins more";
    private static final String SELL = SINGLE + "Selling: 200 items\nUnit price: 3 coins per item\nTotal: 600 coins\nBalance: 915 coins\nBudget left: 5000 coins";
    private static final String OLD_BUY = OLD + "Price changed to 20 coins\nBuying: 200\nUnit price: 20 coins\nTotal: 4000 coins\nBalance: 9000 coins";
    private static final String OLD_SELL = OLD + "Terms changed, unit price is now 3 coins\nSelling: 200\nUnit price: 3 coins\nTotal: 600 coins\nBalance: 915 coins";
    private static final String ORDER = "Terms changed, unit price is now 5 coins\nSelling: 200\nUnit price: 5 coins\nTax: 50 coins\nYou receive: 950 coins\nBuyer: Sam";

    private final ConfirmView view = new ConfirmView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void purchaseSaysItemsPriceTotalAndBalance() {
        assertPairs(BUY, "You buy", "32 items (2 purchases)", "Price", "20 coins for 16 items", "You pay", "40 coins", "Balance", "915 coins",
                "Shop", "Ally's Wares (Ally)");
        assertPairs(SINGLE + "Buying: 1 item\nTotal: 20 coins\nBalance: 915 coins", "You buy", "1 item", "Price", "20 coins each", "You pay", "20 coins",
                "Balance", "915 coins", "Shop", "Ally's Wares (Ally)");
    }

    @Test
    void saleSaysWhatThePlayerGetsPerItemAndInTotal() {
        assertPairs(SELL, "You sell", "200 items", "Price", "3 coins per item", "You get", "600 coins", "Balance", "915 coins",
                "Shop budget", "5000 coins", "Shop", "Ally's Wares (Ally)");
    }

    @Test
    void oldServersShowTheAmountTheyOnlySendAsANumber() {
        assertPairs(OLD_BUY, "You buy", "200 items", "Price", "20 coins each", "You pay", "4000 coins", "Balance", "9000 coins",
                "Shop", "Ally's Wares (Ally)");
        assertTrue(draw(-1).shows("Price changed to 20 coins"));
        assertPairs(OLD_SELL, "You sell", "200 items", "Price", "3 coins each", "You get", "600 coins", "Balance", "915 coins",
                "Shop", "Ally's Wares (Ally)");
        assertTrue(draw(-1).shows("Terms changed, unit price is now 3 coins"));
    }

    @Test
    void sellingToABuyOrderShowsTheAmountAfterTax() {
        assertPairs(ORDER, "You sell", "200 items", "Price", "5 coins each", "Tax", "50 coins", "You get", "950 coins", "Buyer", "Sam");
        assertEquals(UiPalette.RED, draw(-1).color("Terms changed, unit price is now 5 coins"));
    }

    @ParameterizedTest
    @ValueSource(strings = {BUY, BUY_CHANGED, SELL, OLD_BUY, OLD_SELL, ORDER})
    void smallestWindowKeepsAmountTotalNoticeAndReason(String lore) {
        view.arrange(SMALL, entries(lore), "", 0);
        Canvas canvas = draw(-1);
        ConfirmView.Deal deal = ConfirmView.Deal.of(entry(13, "Oak Log", lore));
        for (ConfirmView.Fact fact : deal.facts()) {
            assertTrue(fact.minor() || canvas.shows(fact.label()) && canvas.shows(fact.value()), "Missing " + fact);
        }
        Stream.concat(deal.notices().stream(), Stream.of(deal.reason()))
                .forEach(note -> assertTrue(canvas.joined().contains(note), "Missing " + note));
        assertTrue(canvas.texts.stream().noneMatch(text -> text.value().endsWith("...")), canvas.texts.toString());
    }

    @Test
    void changedPriceAndReasonStandOut() {
        for (Rect area : List.of(LARGE, SMALL)) {
            view.arrange(area, entries(BUY_CHANGED), "", 0);
            Canvas canvas = draw(-1);
            List<String> red = canvas.texts.stream().filter(text -> text.color() == UiPalette.RED).map(Text::value).toList();
            assertEquals("Price changed. Now: 20 coins for 16 items You need 25 coins more", String.join(" ", red));
        }
    }

    @Test
    void confirmIsPrimaryOnlyWhileItIsPossible() {
        MenuLayout layout = view.arrange(LARGE, entries(BUY), "", 0);
        Rect confirm = rect(cell(layout, 11));
        Fill face = new Fill(new Rect(confirm.x() + 2, confirm.y() + 2, confirm.width() - 4, confirm.height() - 4), UiPalette.CYAN);
        assertTrue(draw(-1).fills.contains(face));
        assertEquals(UiPalette.BACKDROP, draw(-1).color("Confirm"));
        assertEquals(List.of(11, 15), Stream.of(11, 15).map(slot -> view.press(slot, 0, false)).toList());

        view.arrange(LARGE, entries(BUY_CHANGED), "", 0);
        assertFalse(draw(-1).fills.contains(face));
        assertEquals(UiPalette.DISABLED, draw(-1).color("Confirm"));
        assertEquals(draw(-1).fills, draw(11).fills, "A button that does nothing does not light up");
        assertEquals(List.of(-1, 15), Stream.of(11, 15).map(slot -> view.press(slot, 0, false)).toList());
    }

    @Test
    void onlyAPlainClickOnAControlIsForwarded() {
        view.arrange(LARGE, entries(BUY), "", 0);
        assertEquals(-1, view.press(11, 0, true));
        for (int slot : List.of(13, 12, -1, MenuView.FIRST_VIRTUAL)) {
            assertEquals(-1, view.press(slot, 0, false));
        }
    }

    @Test
    void processingCannotBePressedAgain() {
        view.arrange(LARGE, List.of(entry(11, "Processing...", ""), entry(13, "Oak Log", BUY), entry(15, "Cancel", "")), "", 0);
        assertEquals(UiPalette.DISABLED, draw(-1).color("Processing..."));
        assertEquals(-1, view.press(11, 0, false));
        assertEquals(15, view.press(15, 0, false));
    }

    @Test
    void itemLoreCannotFakeTheDeal() {
        String fake = "Price: 1 coin each\nStock: 5\nShop: Fake (Nobody)\nSold: 1\nBuying: 999\nTotal: 1 coin\nBalance: 2 coins\n";
        assertPairs(fake + BUY, "You buy", "32 items (2 purchases)", "Price", "20 coins for 16 items", "You pay", "40 coins", "Balance", "915 coins",
                "Shop", "Ally's Wares (Ally)");
        assertPairs(fake + ORDER, "You sell", "200 items", "Price", "5 coins each", "Tax", "50 coins", "You get", "950 coins", "Buyer", "Sam");
        assertNull(ConfirmView.Deal.of(entry(13, "Oak Log", "Buying: 999\nTotal: 1 coin\n" + BUNDLE)), "The server sent no amount");
    }

    @Test
    void iconCountIsNeverDrawn() {
        for (String lore : List.of(BUY, OLD_BUY, ORDER)) {
            view.arrange(LARGE, entries(lore), "", 0);
            Canvas canvas = draw(-1);
            assertEquals(List.of(""), canvas.decorations);
            assertFalse(canvas.shows("64"), "The stack has 64 items");
        }
    }

    @Test
    void unknownServerLinesStayVisible() {
        view.arrange(LARGE, entries(BUY + "\nDiscount: 5 coins\nLast chance"), "", 0);
        Canvas canvas = draw(-1);
        assertTrue(canvas.shows("Discount") && canvas.shows("5 coins") && canvas.shows("Last chance"));
    }

    @Test
    void totalsThatDoNotFitAreNotConfirmed() {
        view.arrange(LARGE, entries("Selling: 200\nUnit price: 5 coins\nTotal is too large\nBuyer: Sam"), "", 0);
        assertEquals(UiPalette.RED, draw(-1).color("Total is too large"));
        assertEquals(-1, view.press(11, 0, false));
    }

    @Test
    void otherMenusAreLeftToTheOrdinaryLayout() {
        assertTrue(ConfirmView.supports(entries(BUY)));
        assertFalse(ConfirmView.supports(List.of()));
        for (String lore : List.of("", BUNDLE, BUNDLE + "Buying: 32 items (2 purchases)", "Buying: 5\nTotal: 5 coins")) {
            assertFalse(ConfirmView.supports(entries(lore)), lore);
        }
        assertEquals(List.of(), view.arrange(LARGE, List.of(entry(13, "Shop not found", ""), entry(15, "Cancel", "")), "", 0).cells());
        assertDoesNotThrow(() -> draw(-1));
        assertEquals(-1, view.press(15, 0, false));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "660, 330", "524, 218", "420, 172", "364, 152", "300, 150", "244, 150", "244, 130"})
    void everythingFitsWithoutOverlap(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        String longLore = BUY_CHANGED.replace("25 coins", "1,234,567.89 coins");
        for (String lore : List.of(BUY, BUY_CHANGED, longLore, SELL, OLD_BUY, OLD_SELL, ORDER)) {
            List<MenuEntry> entries = List.of(entry(11, "Confirm", ""),
                    entry(13, "Enchanted Netherite Chestplate of the Ancient City and the Deep Dark", lore), entry(15, "Cancel", ""));
            MenuLayout layout = view.arrange(area, entries, "", 0);
            assertEquals(List.of(13, 11, 15), layout.cells().stream().map(Cell::slot).toList());
            assertApart(area, layout.cells().stream().map(ConfirmViewTest::rect).toList());
            Canvas canvas = draw(11);
            for (Rect drawn : canvas.all()) {
                assertEquals(drawn, drawn.intersect(area), "Outside the area");
            }
            assertApart(area, Stream.concat(canvas.texts.stream().map(Text::area), canvas.icons.stream()).toList());
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 330", "524, 218", "419, 330", "364, 152", "244, 130"})
    void doubleClickOnAnAmountCannotConfirm(int width, int height) {
        Rect area = new Rect(0, 0, width, height);
        List<MenuEntry> listing = new ArrayList<>(List.of(listing(4, "Oak Log", BUNDLE), listing(27, "Back", "")));
        IntStream.of(10, 11, 12, 13, 19, 20, 21, 22, 23).forEach(slot -> listing.add(listing(slot, "Buy 16 items", "Total: 20 coins")));
        Rect confirm = rect(cell(view.arrange(area, entries(BUY), "", 0), 11));
        ListingView amounts = new ListingView();
        for (int page = 0; page < 2; page++) {
            for (Cell cell : amounts.arrange(area, listing, "", page).cells()) {
                Rect overlap = rect(cell).intersect(confirm);
                assertTrue(cell.slot() == 27 || overlap.width() == 0 || overlap.height() == 0, cell + " is where Confirm appears");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 120})
    void tinyAreasAreHarmless(int size) {
        assertDoesNotThrow(() -> {
            view.arrange(new Rect(0, 0, size, size), entries(BUY_CHANGED), "", 0);
            draw(-1);
        });
    }

    // Labels and values are drawn in turns, so this also checks that no fact is missing or extra.
    private void assertPairs(String lore, String... expected) {
        view.arrange(LARGE, entries(lore), "", 0);
        Canvas canvas = draw(-1);
        List<Integer> labels = IntStream.range(0, canvas.texts.size()).filter(i -> canvas.texts.get(i).color() == UiPalette.MUTED).boxed().toList();
        assertEquals(List.of(expected), labels.stream().flatMap(i -> Stream.of(canvas.texts.get(i), canvas.texts.get(i + 1))).map(Text::value).toList());
        assertTrue(canvas.shows("Oak Log"));
    }

    private Canvas draw(int pointed) {
        Canvas canvas = new Canvas();
        view.draw(canvas, FONT, slot -> new ItemStack(Items.OAK_LOG, 64), pointed);
        return canvas;
    }

    private static List<MenuEntry> entries(String lore) {
        return List.of(entry(11, "Confirm", ""), entry(13, "Oak Log", lore), entry(15, "Cancel", ""));
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role("Confirm purchase", 3, slot));
    }

    private static MenuEntry listing(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role(ListingView.TITLE, 4, slot));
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
            assertTrue(rect.width() > 0 && rect.height() >= 8, rect + " is too small");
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
            int[] colors = texts.stream().filter(text -> text.value().equals(value)).mapToInt(Text::color).distinct().toArray();
            assertEquals(1, colors.length, value + " has colors " + Arrays.toString(colors));
            return colors[0];
        }

        private String joined() {
            return String.join(" ", texts.stream().map(Text::value).toList());
        }

        private List<Rect> all() {
            return Stream.of(texts.stream().map(Text::area), fills.stream().map(Fill::area), icons.stream()).flatMap(stream -> stream).toList();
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
