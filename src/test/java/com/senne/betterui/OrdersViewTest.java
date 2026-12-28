package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.OrdersView.Order;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class OrdersViewTest {
    private static final Rect LARGE = new Rect(150, 95, 660, 350);
    private static final Rect SMALL = new Rect(38, 60, 244, 150);
    private static final int MINE = 47;
    private static final int BACK = 49;
    private static final int CREATE = 51;
    private static final int HOTBAR = 81;

    private final OrdersView view = new OrdersView();
    private final Map<Integer, ItemStack> menu = new HashMap<>();
    private final Map<Integer, String> names = new HashMap<>();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void aNoteShowsWhoWantsWhatForHowMuch() {
        order(0, Items.OAK_LOG, "Oak Log", "0.50 coins", 128, 192, "Kai", false);
        order(1, Items.GOLDEN_CARROT, "Golden Carrot", "3 coins", 32, 32, "Noor", false);
        order(2, Items.BLAZE_ROD, "Blaze Rod", "6 coins", 24, 64, "Steve", true);
        ViewCanvas canvas = show(LARGE);
        for (String text : List.of("Players want these", "Kai wants", "128", "0.50 coins", "each", "Oak Log", "Got 64 of 192", "Noor wants",
                "3 coins", "Nothing yet", "You want", "24", "6 coins", "Got 40 of 64", "Cancel", "Back", "New buy order", "My orders only",
                "Click an order to sell to it")) {
            assertTrue(canvas.shows(text), "Missing: " + text + " in: " + canvas.joined());
        }
        assertFalse(canvas.joined().contains("Steve") || canvas.joined().contains("You have"), canvas.joined());
        for (Item item : List.of(Items.OAK_LOG, Items.GOLDEN_CARROT, Items.BLAZE_ROD, Items.SPYGLASS)) {
            assertTrue(canvas.stacks.stream().anyMatch(stack -> stack.stack().is(item)), "Missing: " + item);
        }
        assertEquals(3, canvas.icons(ShopArt.Icon.COIN).size(), "every price has its coin");
        assertTrue(view.describe(0, this::stack).contains("Pays 0.50 coins each"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 coin", "3 coins", "5 gems", "$4.50"})
    void aPriceKeepsTheUnitOfTheServer(String price) {
        order(0, Items.STONE, "Stone", price, 64, 64, "Zuri", false);
        ViewCanvas canvas = show(LARGE);
        assertEquals(UiPalette.GOLD, canvas.color(price));
        assertEquals(UiPalette.MUTED, canvas.color("each"));
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 6})
    void everyLargeNoteShowsACoinAndTheWholePrice(int advance) {
        List<String> prices = List.of("6 coins", "40 coins", "100,000 coins", "1 coin", "999,999 coins", "90 coins");
        controls();
        for (int slot = 0; slot < prices.size(); slot++) {
            order(slot, Items.DIAMOND, "Diamond", prices.get(slot), 960, 2_048, "Kai", false);
        }
        List<Cell> cells = view.arrange(LARGE, entries(), "", 0).cells();
        ViewCanvas canvas = draw(ViewCanvas.font(new Glyphs(advance)), -1);
        canvas.assertInside(LARGE);
        canvas.assertTextsApart();
        assertEquals(prices.size(), canvas.icons(ShopArt.Icon.COIN).size());
        for (int slot = 0; slot < prices.size(); slot++) {
            int id = slot;
            Rect card = rect(cells.stream().filter(cell -> cell.slot() == id).findFirst().orElseThrow());
            Rect coin = canvas.icons(ShopArt.Icon.COIN).stream().filter(icon -> icon.intersect(card).equals(icon)).findFirst().orElseThrow();
            Rect price = canvas.text(prices.get(slot)).area();
            assertEquals(price, price.intersect(card), prices.get(slot) + " leaves its card");
            assertTrue(coin.right() <= price.x() && coin.y() == price.y(), coin + " is not before " + price);
            assertTrue(canvas.texts.stream().anyMatch(text -> text.value().equals("each") && text.area().x() >= price.right()
                    && text.area().y() == price.y() && text.area().intersect(card).equals(text.area())), prices.get(slot) + " without each");
        }
    }

    @ParameterizedTest
    @CsvSource({"551, 271", "364, 172"})
    void smallerNotesDropTheUnitTogetherAndKeepTheirCoin(int width, int height) {
        order(0, Items.DIAMOND, "Diamond", "1 coin", 128, 128, "Kai", false);
        order(1, Items.NAME_TAG, "Name Tag", "40 coins", 128, 128, "Noor", false);
        ViewCanvas canvas = show(new Rect(0, 0, width, height));
        assertEquals(2, canvas.icons(ShopArt.Icon.COIN).size());
        assertTrue(canvas.shows("1") && canvas.shows("40"), canvas.joined());
        assertFalse(canvas.joined().contains("coin"), canvas.joined());
    }

    @Test
    void onlyExactlyTheSameItemsCountAsYours() {
        order(0, Items.ENDER_PEARL, "Ender Pearl", "4.50 coins", 16, 64, "Efe", false);
        menu.put(54, new ItemStack(Items.ENDER_PEARL, 5));
        menu.put(89, new ItemStack(Items.ENDER_PEARL, 2));
        ItemStack renamed = new ItemStack(Items.ENDER_PEARL, 9);
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("Ender Pearl"));
        menu.put(HOTBAR, renamed);
        ViewCanvas canvas = show(LARGE);
        assertEquals(UiPalette.GREEN, canvas.color("You have 7"));
        assertTrue(view.describe(0, this::stack).contains("You have 7"));
    }

    @Test
    void theOwnLoreOfAnItemIsPartOfTheItem() {
        ItemStack plain = new ItemStack(Items.PAPER, 3);
        ItemStack signed = new ItemStack(Items.PAPER, 4);
        signed.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Buyer: nobody"), Component.literal("Signed"))));
        put(0, signed, "Paper", "1 coin", 8, 8, "Zuri", false);
        menu.put(60, plain);
        menu.put(61, signed.copy());
        show(LARGE);
        assertTrue(view.describe(0, this::stack).contains("You have 4"), view.describe(0, this::stack).toString());
        assertTrue(view.describe(0, this::stack).contains("Zuri wants this"));
    }

    @Test
    void ownItemsAreNotOfferedToYourOwnOrder() {
        order(0, Items.STONE, "Stone", "1 coin", 8, 9, "Steve", true);
        menu.put(70, new ItemStack(Items.STONE, 6));
        ViewCanvas canvas = show(LARGE);
        assertFalse(canvas.joined().contains("have"), canvas.joined());
        assertEquals(UiPalette.RED, canvas.color("Cancel"));
        assertEquals(List.of("Stone", "Your order", "Still wanted: 8", "Pays 1 coin each", "Got 1 of 9", "Cancel this order"),
                view.describe(0, this::stack));
    }

    @Test
    void aPlainClickGoesToTheSlotOfTheServer() {
        fill(3);
        for (Rect area : List.of(LARGE, SMALL)) {
            show(area);
            for (int slot : List.of(0, 1, 2, MINE, BACK, CREATE)) {
                assertEquals(slot, view.press(slot, 0, false));
                assertEquals(slot, view.press(slot, 1, false));
                assertEquals(-1, view.press(slot, 0, true), "the server knows no shift click here");
            }
            for (int slot : List.of(-1, 3, 45, 46, 53, 60, MenuView.FIRST_VIRTUAL)) {
                assertEquals(-1, view.press(slot, 0, false));
            }
        }
    }

    @Test
    void disabledOrdersCannotBeCreated() {
        fill(2);
        menu.put(CREATE, named(Items.BARRIER, "Buy orders are disabled"));
        ViewCanvas canvas = show(LARGE);
        assertFalse(canvas.shows("New buy order"), canvas.joined());
        assertTrue(canvas.shows("New orders off"), canvas.joined());
        assertEquals(-1, view.press(CREATE, 0, false));
        assertEquals(1, view.press(1, 0, false), "the open orders still work");
        assertTrue(cells().stream().anyMatch(cell -> cell.slot() == CREATE), "the tooltip says why");
    }

    @Test
    void theFilterShowsItsState() {
        fill(1);
        assertTrue(show(LARGE).fills.stream().noneMatch(fill -> fill.color() == UiPalette.GREEN), "off is grey");
        assertEquals(List.of("My orders only", "Off"), view.describe(MINE, this::stack));
        menu.put(MINE, named(Items.SPYGLASS, "My orders only: on"));
        ViewCanvas canvas = show(LARGE);
        assertTrue(canvas.fills.stream().anyMatch(fill -> fill.color() == UiPalette.GREEN), "on is green");
        assertTrue(canvas.shows("Your buy orders") && canvas.shows("Click an order to cancel it"), canvas.joined());
        assertEquals(List.of("My orders only", "On"), view.describe(MINE, this::stack));
    }

    @Test
    void anEmptyBoardSaysWhy() {
        controls();
        menu.put(22, named(Items.BARRIER, "No open buy orders"));
        for (Rect area : List.of(LARGE, SMALL)) {
            assertTrue(show(area).shows("No open buy orders"));
            assertEquals(-1, view.press(22, 0, false));
        }
        menu.put(MINE, named(Items.SPYGLASS, "My orders only: on"));
        assertTrue(show(LARGE).shows("You have no open orders"));
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 8", "551, 271, 8", "364, 172, 6"})
    void everyOrderComesBeforeTheServerTurnsItsPage(int width, int height, int perPage) {
        fill(45);
        menu.put(45, named(Items.ARROW, "Previous page"));
        menu.put(53, named(Items.ARROW, "Next page"));
        Rect area = new Rect(37, 21, width, height);
        List<Integer> seen = new ArrayList<>();
        int pages = view.arrange(area, entries(), "", 0).pages();
        assertEquals(Math.ceilDiv(45, perPage), pages);
        for (int page = 0; page < pages; page++) {
            MenuLayout layout = view.arrange(area, entries(), "", page);
            assertEquals(PageFrame.of(area).pager(), layout.pager());
            assertEquals(page, layout.page());
            List<Integer> slots = layout.cells().stream().map(Cell::slot).toList();
            assertFalse(slots.contains(45) || slots.contains(53), "the menu has one pager for both");
            assertApart(area, Stream.concat(layout.cells().stream(), Stream.of(new Cell(-1, layout.pager().x(), layout.pager().y(),
                    layout.pager().width(), layout.pager().height()))).toList());
            seen.addAll(slots.stream().filter(slot -> slot < 45).toList());
        }
        assertEquals(IntStream.range(0, 45).boxed().toList(), seen);
        assertEquals(pages - 1, view.arrange(area, entries(), "", 99).page());
        for (boolean next : new boolean[]{false, true}) {
            int slot = next ? 53 : 45;
            assertEquals(slot, view.serverPage(next));
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(-1, view.press(slot, 0, true));
        }
    }

    @Test
    void onlyAPageOfTheServerNeedsAPagerForFewOrders() {
        fill(2);
        assertNull(view.arrange(LARGE, entries(), "", 0).pager());
        assertEquals(-1, view.serverPage(true));
        menu.put(45, named(Items.ARROW, "Previous page"));
        assertEquals(PageFrame.of(LARGE).pager(), view.arrange(LARGE, entries(), "", 0).pager());
        assertEquals(45, view.serverPage(false));
        assertEquals(-1, view.serverPage(true));
    }

    @Test
    void theWayBackHasItsOwnPlace() {
        fill(2);
        for (Rect area : List.of(LARGE, SMALL)) {
            Cell back = view.arrange(area, entries(), "", 0).cells().stream().filter(cell -> cell.slot() == BACK).findFirst().orElseThrow();
            assertEquals(PageFrame.of(area).back(), rect(back));
        }
    }

    @Test
    void aPriceIsShownWholeWithTheWordEachOrOnlyInTheTooltip() {
        for (Rect area : List.of(LARGE, new Rect(0, 0, 551, 271), new Rect(0, 0, 364, 172), SMALL)) {
            for (String price : List.of("$4.50", "1,234,567,890.50 coins")) {
                menu.clear();
                order(0, Items.STONE, "Stone", price, 64, 64, "Zuri", false);
                ViewCanvas canvas = show(area);
                boolean shown = price.equals("$4.50") || area.equals(LARGE);
                assertEquals(shown, canvas.shows(price.replace(" coins", "")) && canvas.shows("each"), canvas.joined());
                assertEquals(shown && !price.equals("$4.50"), canvas.joined().contains("1,234"), canvas.joined());
                assertTrue(canvas.texts.stream().allMatch(text -> text.scale() >= 1), canvas.texts.toString());
                assertTrue(view.describe(0, this::stack).contains("Pays " + price + " each"));
            }
        }
    }

    @Test
    void aSmallNoteExplainsItsGreenEdge() {
        fill(2);
        menu.put(54, new ItemStack(Items.STONE, 1));
        ViewCanvas canvas = show(new Rect(0, 0, 364, 172));
        assertTrue(canvas.joined().contains("Green: you have"), canvas.joined());
    }

    @Test
    void factsAreReadFromTheEndOnly() {
        assertEquals(new Order(4, "Stone", "Kai", "2 coins", 3, 5, false), Order.of(new MenuEntry(4, "Stone",
                "Pays: 9 coins each\nWanted: 1 of 1\n\nPays: 2 coins each\nWanted: 3 of 5\nBuyer: Kai\nClick to sell to this order",
                MenuKind.Role.CARD)));
        for (String lore : List.of("", "Buyer: Kai", facts("2 coins", 0, 5, "Kai", false), facts("2 coins", 6, 5, "Kai", false),
                facts("2 coins", 3, 5, "Kai", false) + "\nSomething new", facts("2 coins", 3, 5, "Kai", false).replace("Pays", "Price"),
                facts("2 coins", 3, 5, "Kai", false).replace("sell to", "see"))) {
            assertNull(Order.of(new MenuEntry(4, "Stone", lore, MenuKind.Role.CARD)), lore);
        }
    }

    @Test
    void otherMenusKeepTheOrdinaryLayout() {
        fill(3);
        assertTrue(OrdersView.supports(entries()));
        for (int slot : List.of(MINE, BACK, CREATE)) {
            assertFalse(OrdersView.supports(without(slot)), "without " + slot);
        }
        for (Map.Entry<Integer, String> other : Map.of(3, "Economy unavailable", 46, "Something new", MINE, "My orders only: maybe",
                BACK, "Close", CREATE, "Soon", 53, "Last page").entrySet()) {
            ItemStack before = menu.put(other.getKey(), named(Items.BARRIER, other.getValue()));
            assertFalse(OrdersView.supports(entries()), other.toString());
            menu.remove(other.getKey());
            if (before != null) {
                menu.put(other.getKey(), before);
            }
        }
        assertFalse(OrdersView.supports(List.of()));
        menu.clear();
        controls();
        assertFalse(OrdersView.supports(entries()), "a board without orders says so");
        menu.put(27, named(Items.BARRIER, "Economy unavailable"));
        assertFalse(OrdersView.supports(entries()));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172"})
    void everythingFitsWithoutOverlapInBothFonts(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (int count : new int[]{0, 5, 45}) {
            menu.clear();
            controls();
            if (count == 0) {
                menu.put(22, named(Items.BARRIER, "No open buy orders"));
            }
            for (int slot = 0; slot < count; slot++) {
                boolean huge = slot % 4 == 2;
                order(slot, slot % 2 == 0 ? Items.STONE : Items.BLAZE_ROD, huge ? "Reinforced Deepslate Tile Stairs of the Deep Dark" : "Stone",
                        huge ? "$12,345,678,901.25" : "0.50 coins", huge ? 123_456_789_012L : 128, huge ? 999_999_999_999L : 192,
                        huge ? "Sixteen_Letters_" : "Kai", slot % 4 == 3);
            }
            if (count == 45) {
                menu.put(45, named(Items.ARROW, "Previous page"));
                menu.put(53, named(Items.ARROW, "Next page"));
            }
            menu.put(54, new ItemStack(Items.STONE, 64));
            for (int page : new int[]{0, 99}) {
                List<Cell> cells = view.arrange(area, entries(), "", page).cells();
                assertApart(area, cells);
                for (int advance : new int[]{5, 6}) {
                    Font font = ViewCanvas.font(new Glyphs(advance));
                    for (int pointed : new int[]{-1, cells.getLast().slot(), MINE, CREATE}) {
                        ViewCanvas canvas = draw(font, pointed);
                        canvas.assertInside(area);
                        canvas.assertTextsApart();
                        for (Cell cell : cells) {
                            assertTrue(cell.slot() >= 45 || canvas.stacks.stream().anyMatch(stack ->
                                    rect(cell).intersect(stack.area()).equals(stack.area())), cell + " has no picture");
                        }
                    }
                }
            }
        }
    }

    private ViewCanvas show(Rect area) {
        controls();
        assertTrue(OrdersView.supports(entries()), entries().toString());
        view.arrange(area, entries(), "", 0);
        return draw(ViewCanvas.FONT, -1);
    }

    private ViewCanvas draw(Font font, int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, this::stack, pointed);
        return canvas;
    }

    private List<Cell> cells() {
        return view.arrange(LARGE, entries(), "", 0).cells();
    }

    private ItemStack stack(int slot) {
        return menu.getOrDefault(slot, ItemStack.EMPTY);
    }

    private void controls() {
        menu.putIfAbsent(MINE, named(Items.SPYGLASS, "My orders only: off"));
        menu.putIfAbsent(BACK, named(Items.ARROW, "Back"));
        menu.putIfAbsent(CREATE, named(Items.WRITABLE_BOOK, "New buy order"));
    }

    private void fill(int count) {
        controls();
        for (int slot = 0; slot < count; slot++) {
            order(slot, Items.STONE, "Stone", "2 coins", 10, 20, "Kai", false);
        }
    }

    private void order(int slot, Item item, String name, String price, long left, long total, String buyer, boolean own) {
        put(slot, new ItemStack(item), name, price, left, total, buyer, own);
    }

    // The real menu names the item by its own hover name; the test gives that name to the entry only.
    private void put(int slot, ItemStack item, String name, String price, long left, long total, String buyer, boolean own) {
        ItemStack icon = item.copy();
        List<Component> lore = new ArrayList<>(icon.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
        facts(price, left, total, buyer, own).lines().forEach(line -> lore.add(Component.literal(line)));
        icon.set(DataComponents.LORE, new ItemLore(lore));
        icon.setCount((int) Math.min(left, icon.getMaxStackSize()));
        menu.put(slot, icon);
        names.put(slot, name);
    }

    private static String facts(String price, long left, long total, String buyer, boolean own) {
        return "Pays: " + price + " each\nWanted: " + left + " of " + total + "\nBuyer: " + buyer + "\n"
                + (own ? "Click to cancel your order" : "Click to sell to this order");
    }

    private static ItemStack named(Item item, String name) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    // Only the slots of the menu itself, in their order, as the host gives them.
    private List<MenuEntry> entries() {
        return menu.entrySet().stream().filter(slot -> slot.getKey() < 54).map(slot -> {
            ItemStack stack = slot.getValue();
            Component custom = stack.get(DataComponents.CUSTOM_NAME);
            String lore = String.join("\n", stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream()
                    .map(Component::getString).toList());
            return new MenuEntry(slot.getKey(), custom == null ? names.getOrDefault(slot.getKey(), "") : custom.getString(), lore,
                    MenuKind.SHOP.role(OrdersView.TITLE, 6, slot.getKey()));
        }).sorted(Comparator.comparingInt(MenuEntry::slot)).toList();
    }

    private List<MenuEntry> without(int slot) {
        return entries().stream().filter(entry -> entry.slot() != slot).toList();
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static void assertApart(Rect area, List<Cell> cells) {
        for (int i = 0; i < cells.size(); i++) {
            Rect box = rect(cells.get(i));
            assertTrue(box.width() > 0 && box.height() >= 16, cells.get(i) + " is too small");
            assertEquals(box, box.intersect(area), "outside the area");
            for (Cell other : cells.subList(i + 1, cells.size())) {
                Rect overlap = box.intersect(rect(other));
                assertTrue(overlap.width() == 0 || overlap.height() == 0, box + " covers " + other);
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
