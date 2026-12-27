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
import java.util.TreeSet;
import java.util.function.Function;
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

class ListingViewTest {
    private static final Rect LARGE = new Rect(150, 95, 660, 330);
    private static final Font FONT = new Font(id -> new Glyphs(), false);
    private static final String SHOP = "\nShop: Ally's Wares (Ally)\nSold: 120";
    private static final String BUNDLE = "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\nStock: 40" + SHOP;

    private final ListingView view = new ListingView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void everyAmountSaysItemsTotalAndReason() {
        view.arrange(LARGE, bundle(), "", 0);
        Canvas canvas = draw(-1);
        for (String text : List.of("How many do you want to buy?", "Buy 16 items", "20 coins", "Buy 32 items", "40 coins", "Buy 64 items",
                "80 coins", "Only 40 in stock", "Buy another amount", "Up to 32 items")) {
            assertTrue(canvas.shows(text), "Missing " + text);
        }
        assertEquals(UiPalette.RED, canvas.color("Only 40 in stock"));
        assertEquals(UiPalette.GOLD, canvas.color("40 coins"));
        assertEquals(UiPalette.MUTED, canvas.color("80 coins"));
    }

    @Test
    void panelSaysWhatOnePurchaseGives() {
        view.arrange(LARGE, bundle(), "", 0);
        Canvas canvas = draw(-1);
        for (String text : List.of("Oak Log", "You get", "16 items", "Price", "20 coins", "Per item", "1.25 coins", "Stock", "40", "Seller", "Ally",
                "Shop", "Ally's Wares")) {
            assertTrue(canvas.shows(text), "Missing " + text);
        }
    }

    @Test
    void sellingBackStaysPerItemAndSaysWhyItIsNotPossible() {
        view.arrange(LARGE, everything(), "", 0);
        Canvas canvas = draw(-1);
        for (String text : List.of("Sell to this shop", "Sell 1 item", "1 coin", "1 coin per item", "Cannot sell 64 items", "You have only 20",
                "Sell 20 items", "Sell custom amount", "Up to 20 items")) {
            assertTrue(canvas.shows(text), "Missing " + text);
        }
        assertEquals(-1, view.press(21, 0, false));
        assertEquals(22, view.press(22, 0, false));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "660, 330", "524, 218", "420, 172", "419, 172", "364, 152", "300, 150", "244, 150", "244, 130"})
    void everyOptionAndActionFitsWithoutOverlap(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        List<MenuEntry> entries = everything();
        TreeSet<Integer> reached = new TreeSet<>();
        int pages = view.arrange(area, entries, "", 0).pages();
        for (int page = 0; page < pages; page++) {
            MenuLayout layout = view.arrange(area, entries, "", page);
            assertEquals(page, layout.page());
            List<Rect> rects = new ArrayList<>(layout.cells().stream().map(ListingViewTest::rect).toList());
            if (layout.pager() != null) {
                assertTrue(layout.pager().width() >= 90, "Previous, next and the page label need room");
                rects.add(layout.pager());
            }
            assertApart(area, rects);
            layout.cells().stream().map(Cell::slot).forEach(reached::add);
            Canvas canvas = draw(10);
            for (Rect drawn : canvas.all()) {
                assertEquals(drawn, drawn.intersect(area), "Outside the area");
            }
            assertApart(area, Stream.concat(canvas.texts.stream().map(Text::area), Stream.ofNullable(layout.pager())).toList());
        }
        assertEquals(entries.stream().map(MenuEntry::slot).toList(), List.copyOf(reached));
    }

    @ParameterizedTest
    @CsvSource({"660, 330", "524, 218", "420, 172", "364, 152", "300, 150", "244, 130"})
    void ordinaryTextsAreNotCutOff(int width, int height) {
        view.arrange(new Rect(0, 0, width, height), bundle(), "", 0);
        Canvas canvas = draw(-1);
        assertTrue(canvas.texts.stream().noneMatch(text -> text.value().endsWith("...")), canvas.texts.toString());
        for (String text : List.of("Buy 16 items", "20 coins", "Buy 64 items", "80 coins", "Only 40 in stock", "Buy another amount")) {
            assertTrue(canvas.shows(text), "Missing " + text);
        }
    }

    @Test
    void buyingAndSellingGetTheirOwnPageWhenRowsWouldBeTooLow() {
        Rect area = new Rect(0, 0, 244, 130);
        MenuLayout buy = view.arrange(area, everything(), "", 0);
        assertEquals(2, buy.pages());
        assertEquals(List.of(10, 11, 12, 13, 4, 27, 30, 31, 35), buy.cells().stream().map(Cell::slot).toList());
        assertTrue(draw(-1).shows("Page 2: sell items"));
        MenuLayout sell = view.arrange(area, everything(), "", 99);
        assertEquals(1, sell.page());
        assertEquals(List.of(19, 20, 21, 22, 23, 4, 27, 30, 31, 35), sell.cells().stream().map(Cell::slot).toList());
        assertTrue(draw(-1).shows("Page 1: buy items"));
        assertNull(view.arrange(LARGE, everything(), "", 0).pager());
    }

    @Test
    void lowRowsKeepTheReasonBeforeTheTotal() {
        List<MenuEntry> entries = new ArrayList<>(everything());
        entries.set(1, entry(10, "Buy 1000 items", "Total: 1,234,567.89 coins\nUnavailable: you need 1,234,000.89 coins more"));
        view.arrange(new Rect(0, 0, 360, 130), entries, "", 0);
        Canvas canvas = draw(-1);
        assertTrue(canvas.shows("You need 1,234,000.89 coins more"));
        assertFalse(canvas.shows("1,234,567.89 coins"));
    }

    @Test
    void onlyPossibleOptionsForwardAPlainClick() {
        view.arrange(LARGE, everything(), "", 0);
        for (int slot : List.of(10, 11, 13, 19, 20, 22, 23, 27, 30, 31, 35)) {
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(-1, view.press(slot, 0, true));
        }
        for (int slot : List.of(4, 12, 21, 14, -1, MenuView.FIRST_VIRTUAL)) {
            assertEquals(-1, view.press(slot, 0, false));
        }
    }

    @Test
    void onlyPossibleOptionsLightUp() {
        MenuLayout layout = view.arrange(LARGE, bundle(), "", 0);
        Rect open = rect(cell(layout, 10));
        Rect closed = rect(cell(layout, 12));
        assertTrue(draw(10).fills.contains(new Fill(open, UiPalette.HOVER)));
        assertTrue(draw(-1).fills.contains(new Fill(open, UiPalette.RAISED)));
        assertEquals(draw(-1).fills, draw(12).fills);
        assertFalse(draw(12).fills.contains(new Fill(closed, UiPalette.HOVER)));
    }

    @Test
    void restBelowOnePurchaseIsSoldOut() {
        List<MenuEntry> entries = List.of(entry(4, "Oak Log", "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\nStock: 12\n"
                        + "Sold out: 12 left, a purchase needs 16" + SHOP),
                entry(10, "Buy 16 items", "Total: 20 coins\nUnavailable: only 12 in stock"),
                entry(13, "Buy another amount", "Unavailable: only 12 in stock"), entry(27, "Back", ""));
        for (Rect area : List.of(LARGE, new Rect(0, 0, 244, 130))) {
            view.arrange(area, entries, "", 0);
            Canvas canvas = draw(-1);
            assertEquals(UiPalette.RED, canvas.color("Sold out, 12 left"));
            assertTrue(canvas.shows("Only 12 in stock"));
            assertEquals(-1, view.press(10, 0, false));
            assertEquals(-1, view.press(13, 0, false));
        }
    }

    @Test
    void oldServersGetItemCountsAndReasonsToo() {
        List<MenuEntry> entries = List.of(entry(4, "Shulker Shell", "Price: 20 coins each\nStock: 16\nBuys at: 3 coins" + SHOP),
                entry(10, "Buy 1", "Total: 20 coins"), entry(11, "Buy 16", "Total: 320 coins"), entry(12, "Not enough stock for 64", ""),
                entry(13, "Buy custom amount", ""), entry(19, "Sell 1", "You get: 3 coins"), entry(20, "Cannot sell 16", ""),
                entry(22, "Cannot sell any", ""), entry(27, "Back", ""));
        assertTrue(ListingView.supports(entries));
        view.arrange(LARGE, entries, "", 0);
        Canvas canvas = draw(-1);
        for (String text : List.of("You get", "1 item", "Buy 1 item", "20 coins", "Buy 16 items", "320 coins", "Buy 64 items", "Only 16 in stock",
                "Buy custom amount", "Sell 1 item", "3 coins", "Cannot sell 16 items", "Cannot sell any")) {
            assertTrue(canvas.shows(text), "Missing " + text);
        }
        assertFalse(canvas.shows("Per item"));
        assertEquals(List.of(10, 11, -1, 13, 19, -1, -1), Stream.of(10, 11, 12, 13, 19, 20, 22).map(slot -> view.press(slot, 0, false)).toList());
    }

    @Test
    void stockIsNeverDrawnAsACount() {
        for (Rect area : List.of(LARGE, new Rect(0, 0, 244, 130))) {
            view.arrange(area, bundle(), "", 0);
            Canvas canvas = draw(-1);
            assertTrue(canvas.decorations.stream().allMatch(""::equals));
            assertFalse(canvas.shows("64"), "The stack has 64 items");
        }
    }

    @Test
    void itemLoreIsOnlyADescription() {
        List<MenuEntry> entries = List.of(entry(4, "Note", "Price: 1 coin for 64 items, 0.01 coins each\nPer purchase: 64 items\n" + BUNDLE),
                entry(10, "Buy 16 items", "Total: 20 coins"));
        view.arrange(LARGE, entries, "", 0);
        Canvas canvas = draw(-1);
        assertEquals(UiPalette.TEXT, canvas.color("16 items"));
        assertFalse(canvas.shows("64 items"));
        assertEquals(UiPalette.MUTED, canvas.color("Per purchase: 64 items"));
    }

    @Test
    void ownerOnlySeesTheWayToTheListingsOwnMenu() {
        List<MenuEntry> entries = List.of(entry(4, "Oak Log", BUNDLE), entry(13, "Manage your listing", ""), entry(27, "Back", ""),
                entry(30, "Visit Ally's Wares", ""));
        view.arrange(LARGE, entries, "", 0);
        Canvas canvas = draw(-1);
        assertTrue(canvas.shows("Manage your listing"));
        assertFalse(canvas.shows("How many do you want to buy?"));
        assertEquals(13, view.press(13, 0, false));
    }

    @Test
    void menusWithoutTermsAreLeftToTheOrdinaryLayout() {
        assertTrue(ListingView.supports(bundle()));
        assertFalse(ListingView.supports(List.of()));
        List<MenuEntry> gone = List.of(entry(4, "No longer available", ""), entry(27, "Back", ""));
        assertFalse(ListingView.supports(gone));
        assertEquals(List.of(), view.arrange(LARGE, gone, "", 0).cells());
        assertDoesNotThrow(() -> draw(-1));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 120})
    void tinyAreasAreHarmless(int size) {
        assertDoesNotThrow(() -> {
            view.arrange(new Rect(0, 0, size, size), everything(), "", 0);
            draw(-1);
        });
    }

    @Test
    void theFixtureCoversEverySlotOfTheMenu() {
        List<Integer> slots = everything().stream().map(MenuEntry::slot).toList();
        assertTrue(everything().stream().noneMatch(entry -> entry.role() == MenuKind.Role.HIDDEN));
        // The table also shows 18, which no server version fills.
        assertEquals(List.of(18), Stream.iterate(0, slot -> slot + 1).limit(36)
                .filter(slot -> role(slot) != MenuKind.Role.HIDDEN && !slots.contains(slot)).toList());
    }

    private Canvas draw(int pointed) {
        Canvas canvas = new Canvas();
        view.draw(canvas, FONT, slot -> new ItemStack(Items.OAK_LOG, 64), pointed);
        return canvas;
    }

    private static List<MenuEntry> bundle() {
        return List.of(entry(4, "Oak Log", BUNDLE), entry(10, "Buy 16 items", "Total: 20 coins"), entry(11, "Buy 32 items", "Total: 40 coins"),
                entry(12, "Buy 64 items", "Total: 80 coins\nUnavailable: only 40 in stock"), entry(13, "Buy another amount", "Up to 32 items"),
                entry(27, "Back", ""), entry(30, "Visit Ally's Wares", ""), entry(31, "Add to favorites", ""));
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

    private static MenuKind.Role role(int slot) {
        return MenuKind.SHOP.role(ListingView.TITLE, 4, slot);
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
