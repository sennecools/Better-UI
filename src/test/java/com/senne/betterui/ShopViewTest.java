package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.Window;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ShopViewTest {
    private static final Rect LARGE = new Rect(150, 95, 660, 350);
    private static final int SEARCH = 39;
    private static final int BALANCE = 49;
    private static final int TOOLTIP_Z = 400;
    // Both a narrower and a wider font than the one of the canvas, as the player can choose another.
    private static final List<Font> FONTS = List.of(ViewCanvas.FONT, font(5), font(7));
    /** The letter widths of the two fonts of the mod: Minecraft's own and Noto Sans at size 9. */
    static final List<Font> REAL_FONTS = List.of(font(ShopViewTest::gameWidth), font(ShopViewTest::modernWidth));
    private static final Map<Integer, String> CONTROLS = Map.ofEntries(
            Map.entry(36, "Browse shops"), Map.entry(37, "Categories"), Map.entry(38, "Sort: Newest"), Map.entry(SEARCH, "Search"),
            Map.entry(40, "Favorites only: off"), Map.entry(41, "Featured only: off"), Map.entry(42, "Buy orders"),
            Map.entry(43, "Admin shops"), Map.entry(44, "Add to favorites"), Map.entry(45, "Previous page"), Map.entry(46, "Back"),
            Map.entry(47, "Inbox"), Map.entry(BALANCE, "Balance: 2,500 coins"), Map.entry(51, "My shop"), Map.entry(53, "Next page"));

    private final ShopView view = new ShopView(() -> "Steve");
    private int count = 1;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @AfterEach
    void clearHeader() throws Exception {
        ClientUi.snapshot("{}");
        window(0, 0);
        framebuffer(0, 0);
    }

    @Test
    void theMarketplaceShowsTheSketch() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Diamond", "x16", "Jade's shop", "320 coins", "20 each", "128 in stock", "Choose amount", "1,700 short",
                "Elytra", "4,200 coins", "Yours", "Steak", "Blaze Rod", "Sold out", "Newest first", "Favorite shops", "Back", "Shops",
                "Buy orders", "Inbox", "My shop")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("Featured")).count(), "On the stall and on the filter");
        assertFalse(canvas.joined().contains("..."), canvas.joined());
        assertFalse(canvas.shows("x1"));
        assertEquals(0, view.selected().slot());
        assertTrue(canvas.texts.stream().anyMatch(text -> text.value().equals("Diamond") && text.scale() == 2));
        assertTrue(canvas.texts.stream().anyMatch(text -> text.value().equals("320 coins") && text.scale() > 1), "the price of the stall is large");
        assertEquals(2, canvas.text("Choose amount").scale());
        assertEquals(UiPalette.BACKDROP, canvas.color("Choose amount"));
        assertEquals(UiPalette.ORANGE, canvas.color("4,200 coins"));
        assertEquals(UiPalette.ORANGE, canvas.color("1,700 short"));
        assertEquals(UiPalette.CYAN, canvas.color("Yours"));
        assertEquals(UiPalette.RED, canvas.color("Sold out"));
        assertEquals(UiPalette.GREEN, canvas.color("128 in stock"));
        for (Icon icon : List.of(Icon.FIND, Icon.BACK, Icon.MAIL, Icon.SORT, Icon.CHECK)) {
            assertEquals(1, canvas.icons(icon).size(), icon.toString());
        }
        assertEquals(1, layout.pages());
        assertEquals(PageFrame.of(LARGE).pager(), layout.pager(), "The server has another page");
    }

    @Test
    void theTooltipOfACardSaysWhatItsClickReallyDoes() {
        view.arrange(LARGE, sketch(), "", 0);
        IntFunction<ItemStack> stacks = slot -> new ItemStack(Items.DIAMOND);

        assertEquals("", view.offerCard(0, stacks).click(), "It is on the stall already");
        assertEquals("", view.offerCard(ShopView.PICTURE, stacks).click());
        assertEquals("to pick this offer", view.offerCard(1, stacks).click());
        assertEquals(1, view.offerCard(1, stacks).slot());
        assertNull(view.offerCard(ShopView.ACTION, stacks));
        assertNull(view.offerCard(SEARCH, stacks));
    }

    @Test
    void theStallIsLeftOfTheGridAndTheFiltersStandAboveTheirColumns() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        Rect action = rect(cell(layout, ShopView.ACTION));
        assertTrue(action.right() < cell(layout, 0).x());
        assertEquals(LARGE.x() + LARGE.width(), rect(cell(layout, 3)).right());
        for (int i = 0; i < 4; i++) {
            Rect filter = rect(cell(layout, List.of(37, 38, 40, 41).get(i)));
            assertEquals(List.of(cell(layout, i).x(), cell(layout, i).width()), List.of(filter.x(), filter.width()));
            assertTrue(filter.bottom() < cell(layout, i).y());
        }
        List<Cell> cards = layout.cells().stream().filter(cell -> cell.slot() < 36).toList();
        assertEquals(4, cards.stream().map(Cell::x).distinct().count());
        assertEquals(PageFrame.of(LARGE).back(), rect(cell(layout, 46)));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "660, 330", "551, 271", "551, 251", "524, 238", "524, 218", "524, 150", "364, 172", "364, 152", "360, 150",
            "359, 150", "300, 150", "244, 150", "244, 130"})
    void everyControlAndListingFitsWithoutOverlap(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        List<MenuEntry> entries = market(36);
        List<Integer> reached = new ArrayList<>();
        MenuLayout layout = view.arrange(area, entries, "", 0);
        for (int page = 0; page < layout.pages(); page++) {
            layout = view.arrange(area, entries, "", page);
            assertEquals(page, layout.page());
            List<Rect> rects = new ArrayList<>(layout.cells().stream().map(ShopViewTest::rect).toList());
            rects.add(view.searchFrame());
            assertEquals(PageFrame.of(area).pager(), layout.pager());
            rects.add(layout.pager());
            assertApart(area, rects);
            List<Integer> slots = slots(layout);
            assertTrue(slots.contains(ShopView.ACTION));
            assertFalse(slots.contains(45) || slots.contains(53), "The menu draws the arrows");
            CONTROLS.keySet().stream().filter(slot -> !List.of(SEARCH, 45, 53).contains(slot))
                    .forEach(slot -> assertTrue(slots.contains(slot), "Missing " + slot));
            slots.stream().filter(slot -> slot < 36).forEach(reached::add);
        }
        assertEquals(IntStream.range(0, 36).boxed().toList(), reached);
        assertTrue(view.searchFrame().height() >= FlatButton.HEIGHT);
        assertTrue(view.searchFrame().width() >= 100, "Search field is only " + view.searchFrame().width());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "551, 251", "524, 238", "524, 218", "524, 150", "364, 172", "364, 152", "300, 150", "244, 150",
            "244, 130"})
    void drawingStaysInsideTheAreaInEveryFont(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (List<MenuEntry> entries : List.of(market(36), bundles(), sketch())) {
            for (Font font : FONTS) {
                view.reset();
                view.arrange(area, entries, "", 0);
                view.press(0, 0, false);
                view.arrange(area, entries, "", 0);
                draw(3, font).assertInside(area);
                view.press(ShopView.ACTION, 0, false);
                view.arrange(area, entries, "", 0);
                ViewCanvas canvas = draw(3, font);
                assertTrue(canvas.shows("Confirm"));
                canvas.assertInside(area);
                canvas.assertTextsApart();
                assertTrue(canvas.texts.stream().allMatch(text -> text.z() < TOOLTIP_Z));
                assertTrue(canvas.stacks.stream().allMatch(stack -> stack.z() < TOOLTIP_Z));
            }
        }
    }

    @Test
    void theFixtureCoversEveryControlOfTheMarketplace() {
        List<Integer> slots = IntStream.range(0, 54).filter(slot -> switch (role(slot)) {
            case SIDEBAR, CONTROL -> true;
            case CARD, HIDDEN -> false;
        }).boxed().toList();
        assertEquals(slots, List.copyOf(new TreeMap<>(CONTROLS).keySet()));
    }

    @Test
    void theGridTakesTheRowOfTheButtonsWhenThereAreNone() {
        List<MenuEntry> bare = List.of(listing(0, "Diamond", "$5.00", "3"));
        MenuLayout layout = view.arrange(LARGE, bare, "", 0);
        assertNull(view.searchFrame());
        assertNull(layout.pager());
        assertEquals(LARGE.y(), cell(layout, 0).y());
        assertEquals(List.of(0, ShopView.PICTURE, ShopView.ACTION), slots(layout));
        assertEquals(LARGE.bottom() - 12, rect(cell(layout, ShopView.ACTION)).bottom());
    }

    @Test
    void pageStaysWithinTheListings() {
        int pages = view.arrange(LARGE, market(36), "", 0).pages();
        assertEquals(3, pages);
        assertEquals(pages - 1, view.arrange(LARGE, market(36), "", 99).page());
        assertEquals(0, view.arrange(LARGE, market(3), "", 99).page());
    }

    @ParameterizedTest
    @CsvSource({"1920, 1080, 4, 3, 12 12 12", "2560, 1440, 5, 4, 20 16", "3840, 2160, 5, 4, 20 16"})
    void aLargeWindowShowsMoreOfTheMarketplace(int width, int height, int columns, int rows, String pages) throws Exception {
        framebuffer(width, height);
        Rect first = null;
        List<String> sizes = new ArrayList<>();
        List<Integer> reached = new ArrayList<>();
        int count = view.arrange(LARGE, marketplace(36), "", 0).pages();
        for (int page = 0; page < count; page++) {
            List<Cell> cards = view.arrange(LARGE, marketplace(36), "", page).cells().stream().filter(cell -> cell.slot() < 36).toList();
            assertEquals(columns, cards.stream().map(Cell::x).distinct().count());
            assertEquals(rows, cards.stream().map(Cell::y).distinct().count());
            first = first == null ? rect(cards.getFirst()) : first;
            assertEquals(first, rect(cards.getFirst()), "Cards keep their place and size on every page");
            assertApart(LARGE, cards.stream().map(ShopViewTest::rect).toList());
            cards.forEach(card -> reached.add(card.slot()));
            sizes.add(Integer.toString(cards.size()));
        }
        assertEquals(pages, String.join(" ", sizes));
        assertEquals(IntStream.range(0, 36).boxed().toList(), reached);
    }

    @Test
    void theShopOfOnePlayerKeepsItsGridInALargeWindow() throws Exception {
        List<Cell> before = view.arrange(LARGE, market(36), "", 0).cells();
        framebuffer(3840, 2160);
        assertEquals(before, view.arrange(LARGE, market(36), "", 0).cells());
    }

    @Test
    void theCardsOfTheLargeGridSayAsMuchAsTheOthers() throws Exception {
        framebuffer(2560, 1440);
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (Map.Entry<Integer, List<String>> card : Map.of(1, List.of("Elytra", "1,700 short", "4,200 coins"), 2, List.of("Steak", "Yours", "20 coins"),
                3, List.of("Blaze Rod", "Sold out")).entrySet()) {
            Rect box = rect(cell(layout, card.getKey()));
            List<String> shown = canvas.texts.stream().filter(text -> on(box, text)).map(ViewCanvas.Text::value).toList();
            assertTrue(shown.containsAll(card.getValue()), card + " in " + shown);
            assertEquals(card.getKey() == 3 ? 0 : 1, inside(canvas.icons(Icon.COIN), box), "The coin of card " + card.getKey());
        }
        for (Font font : FONTS) {
            for (List<MenuEntry> entries : List.of(sketch(), marketplace(36))) {
                view.arrange(LARGE, entries, "", 0);
                ViewCanvas drawn = draw(3, font);
                drawn.assertInside(LARGE);
                drawn.assertTextsApart();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 218", "244, 130"})
    void thePagerStaysInPlaceWhileTheServersPageButtonsComeAndGo(int width, int height) {
        Rect area = new Rect(0, 0, width, height);
        MenuLayout first = view.arrange(area, market(36), "", 0);
        for (int page = 1; page < first.pages(); page++) {
            MenuLayout layout = view.arrange(area, market(36), "", page);
            assertEquals(first.pager(), layout.pager());
            assertEquals(cell(first, 36), cell(layout, 36));
        }
    }

    @Test
    void aSearchWithOnePageLeftReachesBothServerPages() {
        MenuLayout layout = view.arrange(LARGE, market(36), "chestplate 35", 0);
        assertTrue(slots(layout).contains(35));
        assertNotNull(layout.pager());
        assertEquals(53, view.press(view.serverPage(true), 0, false));
        assertEquals(45, view.press(view.serverPage(false), 0, false));
        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(-1, view.serverPage(false));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 120})
    void tinyAreasAreHarmless(int size) {
        assertDoesNotThrow(() -> {
            view.arrange(new Rect(0, 0, size, size), market(36), "", 0);
            draw(-1);
        });
    }

    @Test
    void theFirstFeaturedListingOfThePageStandsOnTheStall() {
        List<MenuEntry> entries = List.of(plain(0, "Dirt"), listing(1, "Diamond", "$5.00", "3"), listing(2, "Emerald", "$5.00", "3"));
        view.arrange(LARGE, entries, "", 0);
        assertEquals(1, view.selected().slot());
        view.press(0, 0, false);
        view.arrange(LARGE, entries, "", 0);
        assertEquals(0, view.selected().slot());
        assertFalse(draw(-1).shows("Featured"));
    }

    @Test
    void choosingAnAmountNeedsASecondPress() {
        List<MenuEntry> entries = market(4);
        view.arrange(LARGE, entries, "", 0);
        assertEquals(-1, view.press(2, 0, false));
        view.arrange(LARGE, entries, "", 0);
        assertEquals(2, view.selected().slot());
        assertTrue(draw(-1).shows("Choose amount"));

        assertEquals(-1, view.press(ShopView.ACTION, 0, false));
        view.arrange(LARGE, entries, "", 0);
        assertTrue(view.confirming());
        assertTrue(draw(-1).shows("Confirm"));
        assertFalse(draw(-1).shows("Choose amount"));

        assertEquals(2, view.press(ShopView.ACTION, 0, false));
        assertFalse(view.confirming());
    }

    @Test
    void onlyPlainLeftClickCanConfirm() {
        arm(market(4));
        assertEquals(-1, view.press(ShopView.ACTION, 0, true));
        assertEquals(-1, view.press(ShopView.ACTION, 1, false));
        assertTrue(view.confirming());
        assertEquals(view.selected().slot(), view.press(ShopView.ACTION, 0, false));
    }

    @Test
    void anyChangeCancelsTheConfirmation() {
        List<MenuEntry> entries = market(4);
        arm(entries);
        view.reset();
        assertFalse(view.confirming());

        arm(entries);
        view.press(1, 0, false);
        assertFalse(view.confirming());

        arm(entries);
        List<MenuEntry> repriced = new ArrayList<>(entries);
        MenuEntry before = entries.get(view.selected().slot());
        repriced.set(before.slot(), listing(before.slot(), before.name(), "$999.00", "3"));
        view.arrange(LARGE, repriced, "", 0);
        assertEquals(before.slot(), view.selected().slot());
        assertFalse(view.confirming());
        assertEquals(-1, view.press(ShopView.ACTION, 0, false));

        arm(List.of(bundle(0, "20 coins", 16, "1.25 coins", "64")));
        view.arrange(LARGE, List.of(bundle(0, "20 coins", 8, "2.50 coins", "64")), "", 0);
        assertFalse(view.confirming(), "The same price now buys fewer items");
        assertEquals(-1, view.press(ShopView.ACTION, 0, false));
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 12, Only 12 left", "364, 152, 12, '12 left, needs 16'", "244, 150, 12, Sold out", "660, 350, 0, Out of stock",
            "364, 152, 0, Out of stock", "244, 150, 0, Sold out"})
    void stockBelowOnePurchaseIsSoldOut(int width, int height, String stock, String shown) {
        MenuLayout layout = view.arrange(new Rect(0, 0, width, height), List.of(bundle(0, "20 coins", 16, "1.25 coins", stock)), "", 0);
        ViewCanvas canvas = draw(-1);
        Rect card = rect(cell(layout, 0));
        assertEquals(UiPalette.RED, canvas.texts.stream().filter(text -> !on(card, text) && text.value().equals(shown)).findFirst()
                .orElseThrow(() -> new AssertionError(canvas.joined())).color());
        assertTrue(canvas.joined().contains("View"));
        assertFalse(canvas.joined().contains("Choose"));
        assertTrue(canvas.texts.stream().filter(text -> on(card, text)).noneMatch(text -> text.color() == UiPalette.GOLD));
        assertEquals(0, view.press(ShopView.ACTION, 0, false));
        assertFalse(view.confirming());
    }

    @Test
    void stockForExactlyOnePurchaseCanBeBought() {
        arm(List.of(bundle(0, "20 coins", 16, "1.25 coins", "16")));
        assertTrue(draw(-1).shows("Confirm"));
        assertEquals(0, view.press(ShopView.ACTION, 0, false));
    }

    @Test
    void theOwnersListingOpensAtOnceToManageIt() {
        List<MenuEntry> entries = sketch();
        view.arrange(LARGE, entries, "", 0);
        view.press(2, 0, false);
        view.arrange(LARGE, entries, "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("Manage listing"));
        assertFalse(canvas.shows("Choose amount"));
        assertEquals(2, view.press(ShopView.ACTION, 0, false));
        assertFalse(view.confirming());
    }

    @Test
    void onlyTheSellerInBracketsDecidesWhoseListingItIs() {
        MenuEntry entry = new MenuEntry(0, "Steak", "Price: 5 coins each\nStock: 3\nShop: Steve (Alex)", MenuKind.Role.CARD);
        assertFalse(ShopView.Offer.of(entry, "", "Steve").own());
        assertTrue(ShopView.Offer.of(entry, "", "Alex").own());
        assertFalse(ShopView.Offer.of(entry, "", "").own());
        MenuEntry server = new MenuEntry(0, "Steak", "Price: 5 coins each\nStock: 3\nShop: Spawn (Server)", MenuKind.Role.CARD);
        assertFalse(ShopView.Offer.of(server, "", "Server").own());
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', nullValues = "none", value = {
            "4,200 coins; 2,500 coins; 1,700", "2,500 coins; 2,500 coins; none", "20 coins; 2,500 coins; none", "$5.50; $1.25; $4.25",
            "2 coins; 1 coin; 1", "4200 coins; 100 coins; 4100", "1.50 coins; 1 coins; 0.50", "$5.00; 1 coins; none", "20 coins; none; none",
            "free; 2 coins; none", "5 coins; 1.2M coins; none", "$5.00; -$1.00; none"})
    void whatIsMissingIsOnlyNamedWhenBothAmountsAreClear(String price, String balance, String missing) {
        assertEquals(missing == null ? "" : missing, ShopView.Offer.missing(price, balance == null ? "" : balance));
    }

    @Test
    void aGroupShowsWhatIsForSaleAndOpensItsVariantsAtOnce() throws Exception {
        List<MenuEntry> entries = List.of(marked(0, "7", "Variants: 3", "Sold one at a time"), control(38), control(46), control(BALANCE));
        for (int width : new int[]{0, 2560}) {
            framebuffer(width, width * 9 / 16);
            MenuLayout layout = view.arrange(LARGE, entries, "", 0);
            ViewCanvas canvas = draw(-1);
            Rect card = rect(cell(layout, 0));
            assertTrue(canvas.texts.stream().anyMatch(text -> on(card, text) && text.value().equals("7 for sale")), canvas.joined());
            assertTrue(canvas.shows("Choose a variant"), canvas.joined());
            assertFalse(canvas.joined().contains("in stock"));
            assertTrue(describe(0).contains("7 for sale"));
            assertEquals(0, view.press(ShopView.ACTION, 0, false));
            assertFalse(view.confirming());
        }
    }

    @Test
    void anItemSoldOneAtATimeIsBoughtWithoutAnAmount() {
        List<MenuEntry> entries = List.of(marked(0, "1", "Sold one at a time"));
        view.arrange(LARGE, entries, "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("Buy") && canvas.shows("1 in stock"), canvas.joined());
        assertFalse(canvas.joined().contains("Choose"), canvas.joined());
        assertEquals(-1, view.press(ShopView.ACTION, 0, false));
        view.arrange(LARGE, entries, "", 0);
        assertFalse(draw(-1).joined().contains("how many"));
        assertEquals(0, view.press(ShopView.ACTION, 0, false));
    }

    @Test
    void onlyAGroupOfSeveralListingsHasVariants() {
        view.arrange(LARGE, List.of(marked(0, "4", "Variants: 1")), "", 0);
        assertTrue(draw(-1).shows("Choose amount"));
        view.arrange(LARGE, List.of(new MenuEntry(0, "Bow", "Variants: 9\nSold one at a time\nPrice: 5 coins each\nStock: 4", role(0))), "", 0);
        assertTrue(draw(-1).shows("Choose amount"), "The lore of the item itself comes before the price");
    }

    @Test
    void aVariantThatIsGoneCannotBeChosenOrBought() {
        MenuEntry gone = new MenuEntry(0, "No longer available", "", role(0));
        List<MenuEntry> before = List.of(marked(0, "1", "Sold one at a time"), marked(1, "1", "Sold one at a time"), control(46), control(BALANCE));
        arm(before);
        assertEquals(0, view.selected().slot());
        MenuLayout layout = view.arrange(LARGE, List.of(gone, before.get(1), control(46), control(BALANCE)), "", 0);
        assertFalse(slots(layout).contains(0), "The barrier is no card");
        assertEquals(1, view.selected().slot());
        assertFalse(view.confirming(), "Another item needs a confirmation of its own");
        assertEquals(-1, view.press(ShopView.ACTION, 0, false));

        layout = view.arrange(LARGE, List.of(gone, control(46), control(BALANCE)), "", 0);
        assertFalse(slots(layout).contains(ShopView.ACTION));
        assertEquals(-1, view.press(0, 0, false));
        assertEquals(-1, view.press(ShopView.ACTION, 0, false));
        assertTrue(draw(-1).shows("No longer available"));
    }

    @Test
    void theStallShowsTheTooltipOfTheItemItself() {
        assertEquals(ShopView.PICTURE, view.tooltipSlot(ShopView.PICTURE));
        view.arrange(LARGE, market(4), "", 0);
        view.press(2, 0, false);
        view.arrange(LARGE, market(4), "", 0);
        assertEquals(2, view.tooltipSlot(ShopView.PICTURE));
        assertEquals(ShopView.ACTION, view.tooltipSlot(ShopView.ACTION));
        assertEquals(3, view.tooltipSlot(3));
    }

    @Test
    void controlsForwardTheirOwnSlot() {
        view.arrange(LARGE, market(4), "", 0);
        CONTROLS.keySet().forEach(slot -> assertEquals(slot == BALANCE ? -1 : slot, view.press(slot, 1, false)));
        CONTROLS.keySet().forEach(slot -> assertEquals(-1, view.press(slot, 0, true)));
        assertEquals(-1, view.press(48, 0, false));
        assertEquals(-1, view.press(ShopView.PICTURE, 0, false));
        assertEquals(-1, view.press(-1, 0, false));
    }

    @Test
    void activeFiltersHaveACyanEdgeAndSayWhatIsChosen() {
        List<MenuEntry> entries = new ArrayList<>(sketch());
        entries.removeIf(entry -> List.of(37, 38, 40).contains(entry.slot()));
        entries.add(new MenuEntry(37, "Categories", "Current: Building", role(37)));
        entries.add(new MenuEntry(38, "Sort: Price low", "", role(38)));
        entries.add(new MenuEntry(40, "Favorites only: on", "", role(40)));
        MenuLayout layout = view.arrange(LARGE, entries, "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("Building"));
        assertTrue(canvas.shows("Lowest price"));
        for (int slot : new int[]{37, 40}) {
            assertTrue(edged(canvas, layout, slot), "Filter " + slot);
        }
        for (int slot : new int[]{38, 41, 36}) {
            assertFalse(edged(canvas, layout, slot), "Button " + slot);
        }
    }

    @Test
    void theArrowKeysSkipWhatHasNothingToPress() {
        assertFalse(view.focusable(ShopView.PICTURE));
        assertFalse(view.focusable(BALANCE));
        assertTrue(view.focusable(ShopView.ACTION));
        assertTrue(view.focusable(0));
        assertTrue(view.focusable(37));
    }

    @Test
    void theFirstCellIsAListingForTheArrowKeys() {
        assertEquals(0, view.arrange(LARGE, sketch(), "", 0).cells().getFirst().slot());
    }

    @Test
    void theNarratorGetsTheTermsAndTheState() {
        List<MenuEntry> entries = sketch();
        view.arrange(LARGE, entries, "", 0);
        assertEquals(List.of("Diamond", "16 items for 320 coins, 20 coins each", "128 in stock", "Jade's shop", "Featured"), describe(0));
        assertEquals(List.of("Elytra", "4,200 coins each", "3 in stock", "1,700 coins short", "Wares, Alex"), describe(1));
        assertEquals(List.of("Blaze Rod", "8 items for 56 coins, 7 coins each", "Out of stock", "Wares, Alex"), describe(3));
        assertEquals(List.of("Choose amount", "Diamond", "16 items for 320 coins, 20 coins each", "You have 2,500 coins"),
                describe(ShopView.ACTION));
        assertEquals(List.of(), describe(37));
        view.press(ShopView.ACTION, 0, false);
        assertEquals(List.of("Confirm", "Next: choose how many"), describe(ShopView.ACTION).subList(0, 2));
    }

    @Test
    void theStallNamesTheItemsOwnTextInItsTooltip() {
        MenuEntry entry = new MenuEntry(0, "Old Sword", "Forged long ago\nPrice: 5 coins each\nStock: 1", role(0));
        view.arrange(LARGE, List.of(entry), "", 0);
        assertEquals("Forged long ago", describe(ShopView.PICTURE).getLast());
    }

    @Test
    void emptyMarketHasNothingToChoose() {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.add(new MenuEntry(13, "No listings found", "", role(13)));
        MenuLayout layout = view.arrange(LARGE, entries, "", 0);
        assertNull(view.selected());
        assertFalse(slots(layout).contains(ShopView.ACTION));
        assertEquals(-1, view.press(13, 0, false));
        assertEquals(-1, view.press(ShopView.ACTION, 0, false));
        assertTrue(draw(-1).shows("No listings found"));
    }

    @Test
    void searchMatchesEveryTermInNameAndLore() {
        List<MenuEntry> entries = List.of(listing(0, "Diamond", "$5.00", "3"), listing(1, "Emerald", "$5.00", "3"), control(SEARCH));
        assertEquals(List.of(1, ShopView.PICTURE, ShopView.ACTION), slots(view.arrange(LARGE, entries, " EMERALD ally ", 0)));
        assertEquals(1, view.selected().slot());

        assertEquals(List.of(), slots(view.arrange(LARGE, entries, "emerald nobody", 0)));
        assertNull(view.selected());
        assertTrue(draw(-1).joined().contains("press Enter"));
    }

    @Test
    void selectionFollowsTheListingNotTheSlot() {
        view.arrange(LARGE, market(4), "", 0);
        view.press(2, 0, false);
        view.arrange(LARGE, market(4), "", 0);
        assertEquals(2, view.selected().slot());
        List<MenuEntry> next = List.of(listing(0, "Emerald", "$5.00", "3"), listing(2, "Gold Ingot", "$5.00", "3"));
        view.arrange(LARGE, next, "", 0);
        assertEquals(0, view.selected().slot());
    }

    @Test
    void offerReadsTheMarketFactsAfterTheItemLore() {
        ShopView.Offer offer = ShopView.Offer.of(new MenuEntry(0, "Old Sword",
                "Price: 1 soul each\nStock: 9\nPrice: 1,250.50 coins each\nStock: Unlimited\nBuys at: 3 coins\nShop: Ally's (best) (Ally)\nFeatured\nClick to view",
                MenuKind.Role.CARD));
        assertNotNull(offer);
        assertEquals("1,250.50 coins", offer.terms().price());
        assertEquals("1,250.50", offer.amount());
        assertEquals("Unlimited", offer.terms().stock());
        assertEquals("Ally's (best)", offer.shop());
        assertEquals("Ally", offer.seller());
        assertTrue(offer.featured());
        assertEquals(List.of("Price: 1 soul each", "Stock: 9"), offer.terms().itemLore());
        assertNull(ShopView.Offer.of(new MenuEntry(13, "No listings found", "", MenuKind.Role.CARD)));
        assertNull(ShopView.Offer.of(new MenuEntry(0, "Diamond", "Price: 20 coins each\nPer purchase: 16 items\nStock: 28", MenuKind.Role.CARD)));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 251", "524, 218", "364, 152", "300, 150", "244, 130"})
    void aPriceIsWholeOrLeftToTheTooltip(int width, int height) {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.add(listing(0, "Diamond", "$1,234,567.89", "3"));
        for (Font font : FONTS) {
            view.arrange(new Rect(0, 0, width, height), entries, "", 0);
            ViewCanvas canvas = draw(-1, font);
            assertTrue(canvas.texts.stream().allMatch(text -> text.scale() >= 1), canvas.joined());
            assertTrue(canvas.texts.stream().filter(text -> text.value().startsWith("$1,")).allMatch(text -> text.value().equals("$1,234,567.89")));
            assertTrue(describe(0).contains("$1,234,567.89 each"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"100,000 coins", "999,999 coins", "999,999 gems", "$100,000.00"})
    void everyFullCardHasTheCoinAndTheUnitOfSixDigits(String price) {
        List<MenuEntry> entries = new ArrayList<>();
        IntStream.range(0, 12).forEach(slot -> entries.add(offer(slot, "Oak Log", price, 1, "64", "Wares (Alex)")));
        for (Font font : REAL_FONTS) {
            assertPrices(LARGE, entries, font, slot -> price);
        }
    }

    @Test
    void fullCardsDropTheUnitTogether() {
        List<MenuEntry> entries = new ArrayList<>();
        entries.add(offer(0, "Elytra", "123,456,789.50 coins", 1, "3", "Wares (Alex)"));
        IntStream.range(1, 12).forEach(slot -> entries.add(offer(slot, "Oak Log", "20 coins", 1, "64", "Wares (Alex)")));
        for (Font font : REAL_FONTS) {
            assertPrices(LARGE, entries, font, slot -> slot == 0 ? "123,456,789.50" : "20");
        }
        entries.set(0, offer(0, "Elytra", "123,456,789.50 coins", 1, "0", "Wares (Alex)"));
        for (Font font : REAL_FONTS) {
            assertPrices(LARGE, entries, font, slot -> slot == 0 ? "" : "20 coins");
        }
    }

    @ParameterizedTest
    @CsvSource({"524, 238", "524, 218", "364, 152", "300, 150", "244, 130"})
    void smallCardsNeverMixPricesWithAndWithoutTheUnit(int width, int height) {
        List<MenuEntry> entries = new ArrayList<>();
        IntStream.range(0, 12).forEach(slot -> entries.add(offer(slot, "Oak Log", slot % 2 == 0 ? "20 coins" : "100,000 coins", 1, "64", "Wares (Alex)")));
        MenuLayout layout = view.arrange(new Rect(0, 0, width, height), entries, "", 0);
        List<Rect> cards = layout.cells().stream().filter(cell -> cell.slot() < 36).map(ShopViewTest::rect).toList();
        for (Font font : Stream.concat(FONTS.stream(), REAL_FONTS.stream()).toList()) {
            ViewCanvas canvas = draw(-1, font);
            List<String> prices = canvas.texts.stream().filter(text -> cards.stream().anyMatch(card -> on(card, text)))
                    .map(ViewCanvas.Text::value).filter(text -> text.matches("[\\d,]+( coins)?")).toList();
            assertFalse(prices.isEmpty(), canvas.joined());
            assertEquals(1, prices.stream().map(text -> text.endsWith(" coins")).distinct().count(), prices.toString());
        }
    }

    @Test
    void theSmallestWindowShowsTheAmountAndTheWholePriceBeforeConfirming() {
        view.arrange(new Rect(0, 0, 244, 130), List.of(bundle(0, "12,345.50 coins", 1000, "about 12.35 coins", "5000")), "", 0);
        view.press(ShopView.ACTION, 0, false);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("Confirm"));
        assertTrue(canvas.shows("12,345.50"), "The currency goes before a digit does");
        assertTrue(canvas.shows("Get 1000x"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "524; 150; You get/16x/Price/20 coins/Per item/1.25 coins/Stock/28",
            "364; 152; You get/16x/Price/20 coins/1.25 coins each/Stock/28",
            "244; 130; You get/16x/20 coins/Stock/28"})
    void aLowPanelNamesTheAmountThePriceAndTheStock(int width, int height, String expected) {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.add(bundle(0, "20 coins", 16, "1.25 coins", "28"));
        view.arrange(new Rect(0, 0, width, height), entries, "", 0);
        String shown = String.join("/", draw(-1).texts.stream().map(ViewCanvas.Text::value).toList());
        assertTrue(shown.contains("Oak Log/" + expected), shown);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Price: $20.00 each\nPer purchase: 1 item\nStock: 28", "Price: $20.00 each\nStock: 28"})
    void aSingleItemHasNoCountAndStandsAlone(String lore) {
        count = 28;
        view.arrange(LARGE, List.of(new MenuEntry(0, "Oak Log", lore, role(0))), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("28 in stock"));
        assertTrue(canvas.texts.stream().noneMatch(text -> text.value().startsWith("x") || text.value().endsWith(" each")), canvas.joined());
        assertEquals(2, canvas.stacks.size(), "One on the card and one on the stall");
    }

    @Test
    void buybackOfABundleStaysPerItem() {
        MenuEntry entry = bundle(0, "20 coins", 16, "1.25 coins", "28");
        view.arrange(LARGE, List.of(new MenuEntry(0, entry.name(), entry.lore() + "\nBuys at: 1 coin per item", role(0))), "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.GOLD, canvas.color("Buys 1 coin each"));
        assertTrue(canvas.shows("Ally's Wares"), "The unit leaves room for the shop: " + canvas.joined());
    }

    @ParameterizedTest
    @CsvSource({"2 coins, 1 coin, 1 coin short", "5 gems, 3 gems, 2 gems short", "$5.50, $1.25, $4.25 short"})
    void whatIsMissingHasTheUnitOfThePrice(String price, String balance, String expected) {
        List<MenuEntry> entries = List.of(offer(0, "Elytra", price, 1, "3", "Wares (Alex)"),
                new MenuEntry(BALANCE, "Balance: " + balance, "", role(BALANCE)));
        Rect card = rect(cell(view.arrange(LARGE, entries, "", 0), 0));
        ViewCanvas canvas = draw(-1);
        assertEquals(List.of(expected), canvas.texts.stream().filter(text -> !on(card, text) && text.color() == UiPalette.ORANGE)
                .map(ViewCanvas.Text::value).filter(text -> text.endsWith(" short")).toList(), canvas.joined());
        assertEquals(UiPalette.ORANGE, canvas.color(price));
        assertTrue(describe(0).contains(expected), describe(0).toString());
    }

    @Test
    void theNextStepIsReadableText() {
        arm(List.of(plain(0, "Dirt")));
        assertEquals(UiPalette.TEXT, draw(-1).color("Next: choose how many"));
    }

    @ParameterizedTest
    @CsvSource({"660, 350, true, Buys 10 coins each, '1,700 coins short'", "660, 350, false, Buys 10 coins each, '1,700 coins short'",
            "524, 218, true, Buys at 10 each, '1,700 coins short'", "524, 218, false, Buys at 10 each, '1,700 short'",
            "480, 250, false, Buys 10 each, '1,700 coins short'"})
    void whatTheShopPaysStaysBesideWhatIsMissing(int width, int height, boolean header, String buys, String missing) throws Exception {
        if (header) {
            window(960, 540);
            ClientUi.snapshot("{\"economy\":{\"balance\":\"2,500 coins\"}}");
        }
        MenuLayout layout = view.arrange(new Rect(0, 0, width, height), withBuyback("3"), "", 0);
        view.press(ShopView.ACTION, 0, false);
        ViewCanvas canvas = draw(-1);
        Rect card = rect(cell(layout, 0));
        assertEquals(UiPalette.GOLD, canvas.color(buys));
        assertTrue(canvas.shows("Wares"), "The unit leaves room for the shop: " + canvas.joined());
        assertEquals(List.of(UiPalette.ORANGE), canvas.texts.stream().filter(text -> !on(card, text) && text.value().equals(missing))
                .map(ViewCanvas.Text::color).toList());
        assertEquals(!header, canvas.shows("2,500 coins"));
        canvas.assertTextsApart();
    }

    @Test
    void aLowPanelNamesWhatTheShopPaysBeforeWhatIsMissing() {
        view.arrange(new Rect(0, 0, 364, 152), withBuyback("3"), "", 0);
        ViewCanvas canvas = draw(-1);
        String shown = String.join("/", canvas.texts.stream().map(ViewCanvas.Text::value).toList());
        assertTrue(shown.contains("Stock/3/Buys at/10 coins/Short/1,700 coins"), shown);
        assertEquals(UiPalette.GOLD, canvas.color("10 coins"));
        assertEquals(UiPalette.ORANGE, canvas.color("1,700 coins"));
    }

    @ParameterizedTest
    @CsvSource({"660, 350, Buys 10 coins each", "524, 218, Buys at 10 each", "364, 152, 10 coins"})
    void whatTheShopPaysIsGoldForASoldOutListingToo(int width, int height, String shown) {
        view.arrange(new Rect(0, 0, width, height), withBuyback("0"), "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.GOLD, canvas.color(shown));
        assertFalse(canvas.joined().contains("short"), canvas.joined());
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "364; 152; 10 coins; 3; about 3.33 coins; You get/3x/Price/10 coins/about 3.33 each/Stock/28",
            "300; 150; 10 coins; 3; about 3.33 coins; You get/3x/Price/10 coins/~3.33 each/Stock/28",
            "300; 150; 0.01 coins; 28; under 0.01 coins; You get/28x/0.01 coins/<0.01 each/Stock/28",
            "300; 150; 390,001.65 coins; 3; 130,000.55 coins; You get/3x/390,001.65/Stock/28"})
    void aLowPanelShortensOrLeavesOutThePricePerItem(int width, int height, String price, long size, String perItem, String expected) {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.removeIf(entry -> entry.slot() == BALANCE);
        entries.add(bundle(0, price, size, perItem, "28"));
        view.arrange(new Rect(0, 0, width, height), entries, "", 0);
        String shown = String.join("/", draw(-1).texts.stream().map(ViewCanvas.Text::value).toList());
        assertTrue(shown.contains("Oak Log/" + expected), shown);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"660, 350, about 3.33 coins, about 3.33 each", "524, 218, about 3.33 coins, ~3.33 each",
            "524, 218, under 0.01 coins, <0.01 each", "524, 218, '30,000.55 coins', none"})
    void theStallShortensOrLeavesOutThePricePerItem(int width, int height, String perItem, String expected) {
        view.arrange(new Rect(0, 0, width, height), List.of(bundle(0, "10 coins", 3, perItem, "28")), "", 0);
        List<String> shown = draw(-1).texts.stream().map(ViewCanvas.Text::value).filter(text -> text.endsWith(" each")).toList();
        assertEquals(expected == null ? List.of() : List.of(expected), shown);
    }

    @Test
    void chooseAndConfirmAreSolidCyanAndViewIsNeutral() {
        List<MenuEntry> entries = market(4);
        Rect button = rect(cell(view.arrange(LARGE, entries, "", 0), ShopView.ACTION));
        Rect face = new Rect(button.x() + 1, button.y(), button.width() - 2, button.height());
        Rect edge = new Rect(button.x() + 1, button.y(), button.width() - 2, 1);
        int light = MenuPainter.alpha(UiPalette.TEXT, 0x40);
        for (String label : List.of("Choose amount", "Confirm")) {
            ViewCanvas resting = draw(-1);
            assertTrue(resting.fills(face, UiPalette.CYAN), label);
            assertEquals(UiPalette.BACKDROP, resting.color(label));
            assertFalse(resting.fills(face, light), label);
            ViewCanvas hovered = draw(ShopView.ACTION);
            assertTrue(hovered.fills(face, light) && hovered.fills(edge, UiPalette.TEXT), label);
            view.press(ShopView.ACTION, 0, false);
            view.arrange(LARGE, entries, "", 0);
        }

        List<MenuEntry> empty = new ArrayList<>(market(0));
        empty.add(listing(0, "Diamond", "$5.00", "0"));
        view.arrange(LARGE, empty, "", 0);
        ViewCanvas soldOut = draw(-1);
        assertFalse(soldOut.fills(face, UiPalette.CYAN));
        assertTrue(soldOut.fills(face, UiPalette.BACKDROP));
        assertEquals(UiPalette.TEXT, soldOut.color("View listing"));
        assertFalse(soldOut.fills(edge, UiPalette.CYAN));
        assertTrue(draw(ShopView.ACTION).fills(edge, UiPalette.CYAN));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 218", "244, 130"})
    void theChosenCardHasTheTickAndOnlyFeaturedCardsHaveAStar(int width, int height) {
        List<MenuEntry> entries = List.of(listing(0, "Diamond", "$5.00", "3"), plain(1, "Dirt"), listing(2, "Emerald", "$5.00", "3"));
        for (int chosen = 0; chosen < entries.size(); chosen++) {
            Rect area = new Rect(0, 0, width, height);
            view.arrange(area, entries, "", 0);
            view.press(chosen, 0, false);
            MenuLayout layout = view.arrange(area, entries, "", 0);
            ViewCanvas canvas = draw(-1);
            for (int slot = 0; slot < entries.size(); slot++) {
                Rect card = rect(cell(layout, slot));
                assertEquals(slot == chosen ? 1 : 0, inside(canvas.icons(Icon.CHECK), card), "Tick on " + slot);
                assertEquals(slot == 1 ? 0 : 1, inside(canvas.icons(Icon.STAR), card), "Star on " + slot);
            }
            assertEquals(1, canvas.icons(Icon.CHECK).size());
            assertEquals(chosen == 1 ? 2 : 3, canvas.icons(Icon.STAR).size(), "The panel has a star for a featured listing");
        }
    }

    @Test
    void theStarAndTheTickLeaveRoomForWhatIsMissing() {
        List<MenuEntry> entries = List.of(offer(0, "Elytra", "4,200 coins", 1, "3", "Wares (Alex)\nFeatured"), control(BALANCE));
        Rect card = rect(cell(view.arrange(LARGE, entries, "", 0), 0));
        ViewCanvas canvas = draw(-1);
        List<Rect> marks = new ArrayList<>(canvas.texts.stream().filter(text -> on(card, text) && text.value().equals("1,700 short"))
                .map(ViewCanvas.Text::area).toList());
        for (Icon icon : List.of(Icon.STAR, Icon.CHECK)) {
            canvas.icons(icon).stream().filter(area -> area.equals(area.intersect(card))).forEach(marks::add);
        }
        assertEquals(3, marks.size());
        assertApart(card, marks.stream().map(area -> new Rect(area.x(), area.y(), area.width(), Math.max(8, area.height()))).toList());
    }

    @Test
    void searchFieldGetsItsBackground() {
        view.arrange(LARGE, market(4), "", 0);
        Rect frame = view.searchFrame();
        assertTrue(draw(-1).fills.stream().anyMatch(fill -> fill.color() == UiPalette.BACKDROP && fill.area().x() < frame.x()
                && fill.area().right() >= frame.right() - 1 && fill.area().y() == frame.y() && fill.area().height() == frame.height()));
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 128", "660, 350, 100000", "244, 130, 10000", "244, 130, 100000"})
    void anAmountIsNeverCutToASmallerNumber(int width, int height, long size) {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.add(bundle(0, "20 coins", size, "under 0.01 coins", "Unlimited"));
        MenuLayout layout = view.arrange(new Rect(0, 0, width, height), entries, "", 0);
        ViewCanvas canvas = draw(-1);
        Rect card = rect(cell(layout, 0));
        assertEquals(1, canvas.texts.stream().filter(text -> on(card, text) && text.value().equals("x" + size)).count());
        assertTrue(canvas.texts.stream().filter(text -> !on(card, text)).anyMatch(text -> text.value().contains(Long.toString(size))));
        assertTrue(canvas.shows("Unlimited"));
    }

    @Test
    void theBalanceIsLeftOutOnlyWhileTheHeaderShowsTheSameAmount() throws Exception {
        String balance = "2,500 coins";
        window(960, 540);
        view.arrange(LARGE, market(4), "", 0);
        assertTrue(draw(-1).shows(balance), "The header has no coins");
        ClientUi.snapshot("{\"economy\":{\"balance\":\"2,400 coins\"}}");
        assertTrue(draw(-1).shows(balance), "The header is out of date");

        ClientUi.snapshot("{\"economy\":{\"balance\":\"" + balance + "\"}}");
        assertFalse(draw(-1).shows(balance));
        assertTrue(draw(BALANCE).shows(balance), "A pointed cell is never blank");
        window(214, 120);
        assertTrue(draw(-1).shows(balance), "A narrow window has no coins in its header");
    }

    @Test
    void aMarketBalanceThatDiffersFromTheHeaderDoesNotDisturbTheCount() throws Exception {
        LongSupplier clock = Motion.clock;
        BooleanSupplier enabled = Motion.enabled;
        long[] now = {1_000_000};
        try {
            Motion.clock = () -> now[0];
            Motion.enabled = () -> true;
            Motion.reset();
            window(960, 540);
            view.arrange(LARGE, market(4), "", 0);
            ClientUi.snapshot("{\"economy\":{\"balance\":\"2,400 coins\"}}");
            for (int frame = 0; frame < 3; frame++, now[0] += 50) {
                ViewCanvas canvas = screen();
                assertTrue(canvas.shows("2,500 coins"), "The market text is raw: " + canvas.joined());
                assertTrue(canvas.shows("2,400"), "The pill keeps its own amount: " + canvas.joined());
                assertFalse(canvas.shows("+100") || canvas.shows("-100"), canvas.joined());
                assertEquals(0, Motion.bump());
            }

            ClientUi.snapshot("{\"economy\":{\"balance\":\"2,300 coins\"}}");
            screen();
            now[0] += Motion.COUNT;
            ViewCanvas settled = screen();
            assertTrue(settled.shows("2,300"), settled.joined());
            assertTrue(settled.shows("-100"), "One real change, counted from the pill's own amount: " + settled.joined());
            assertTrue(settled.shows("2,500 coins"), settled.joined());
        } finally {
            Motion.reset();
            Motion.clock = clock;
            Motion.enabled = enabled;
        }
    }

    private ViewCanvas screen() {
        ViewCanvas canvas = new ViewCanvas();
        Motion.frame();
        ModalShell.of(canvas.guiWidth(), canvas.guiHeight()).draw(canvas, ViewCanvas.FONT, "", -1, -1);
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.DIAMOND, count), -1);
        Motion.overlay(canvas, ViewCanvas.FONT);
        return canvas;
    }

    @Test
    void aMenuWithOtherButtonsKeepsTheirNames() {
        List<MenuEntry> entries = new ArrayList<>(List.of(plain(0, "Dirt"), new MenuEntry(36, "Gifts", "", role(36)),
                new MenuEntry(47, "Mail", "", role(47)), new MenuEntry(37, "Kinds", "", role(37))));
        view.arrange(LARGE, entries, "", 0);
        ViewCanvas canvas = draw(-1);
        for (String name : List.of("Gifts", "Mail", "Kinds")) {
            assertTrue(canvas.shows(name), name);
        }
        assertEquals(36, view.press(36, 0, false));
    }

    private void arm(List<MenuEntry> entries) {
        view.arrange(LARGE, entries, "", 0);
        view.press(ShopView.ACTION, 0, false);
        view.arrange(LARGE, entries, "", 0);
        assertTrue(view.confirming());
    }

    private void assertPrices(Rect area, List<MenuEntry> entries, Font font, IntFunction<String> expected) {
        MenuLayout layout = view.arrange(area, entries, "", 0);
        ViewCanvas canvas = draw(-1, font);
        List<Rect> coins = canvas.icons(Icon.COIN);
        for (int slot = 0; slot < entries.size(); slot++) {
            Rect card = rect(cell(layout, slot));
            String price = expected.apply(slot);
            List<String> shown = canvas.texts.stream().filter(text -> on(card, text)).map(ViewCanvas.Text::value).toList();
            assertEquals(!price.isEmpty(), shown.contains(price), slot + ": " + price + " in " + shown);
            assertEquals(!price.isEmpty(), inside(coins, card) > 0, slot + " has a coin beside its price");
        }
        canvas.assertInside(area);
        canvas.assertTextsApart();
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> ItemStack.EMPTY);
    }

    private ViewCanvas draw(int pointed) {
        return draw(pointed, ViewCanvas.FONT);
    }

    private ViewCanvas draw(int pointed, Font font) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(Items.DIAMOND, count), pointed);
        return canvas;
    }

    private static void window(int width, int height) throws ReflectiveOperationException {
        for (Map.Entry<String, Integer> size : Map.of("guiScaledWidth", width, "guiScaledHeight", height).entrySet()) {
            Field field = Window.class.getDeclaredField(size.getKey());
            field.setAccessible(true);
            field.setInt(Minecraft.getInstance().getWindow(), size.getValue());
        }
    }

    private static void framebuffer(int width, int height) throws ReflectiveOperationException {
        for (Map.Entry<String, Integer> size : Map.of("framebufferWidth", width, "framebufferHeight", height).entrySet()) {
            Field field = Window.class.getDeclaredField(size.getKey());
            field.setAccessible(true);
            field.setInt(Minecraft.getInstance().getWindow(), size.getValue());
        }
    }

    // The items, amounts and states of the approved picture; an ordinary player sees no admin button.
    private static List<MenuEntry> sketch() {
        List<MenuEntry> entries = new ArrayList<>(List.of(
                offer(0, "Diamond", "320 coins for 16 items, 20 coins", 16, "128", "Jade's shop (Jade)\nFeatured"),
                offer(1, "Elytra", "4,200 coins", 1, "3", "Wares (Alex)"),
                offer(2, "Steak", "20 coins for 16 items, 1.25 coins", 16, "64", "Grill (Steve)"),
                offer(3, "Blaze Rod", "56 coins for 8 items, 7 coins", 8, "0", "Wares (Alex)")));
        for (int slot = 4; slot < 12; slot++) {
            entries.add(offer(slot, "Oak Log", "40 coins for 64 items, 0.63 coins", 64, "640", "Wares (Alex)"));
        }
        new TreeMap<>(CONTROLS).keySet().stream().filter(slot -> !List.of(43, 44, 45).contains(slot)).forEach(slot -> entries.add(control(slot)));
        return entries;
    }

    private static MenuEntry offer(int slot, String name, String price, int size, String stock, String shop) {
        return new MenuEntry(slot, name, "Price: " + price + " each\nPer purchase: " + size + (size == 1 ? " item" : " items")
                + "\nStock: " + stock + "\nShop: " + shop + "\nClick to view", role(slot));
    }

    private static List<MenuEntry> market(int listings) {
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < listings; slot++) {
            entries.add(listing(slot, "Enchanted Netherite Chestplate " + slot, "$1,234,567.89", "64"));
        }
        new TreeMap<>(CONTROLS).keySet().forEach(slot -> entries.add(control(slot)));
        return entries;
    }

    /** Without the button that only the shop of one player has. */
    private static List<MenuEntry> marketplace(int listings) {
        return market(listings).stream().filter(entry -> entry.slot() != 44).toList();
    }

    private static MenuEntry listing(int slot, String name, String price, String stock) {
        return new MenuEntry(slot, name, "Price: " + price + " each\nStock: " + stock
                + "\nBuys at: $1.00\nShop: Ally's Wares (Ally)\nFeatured\nClick to view", role(slot));
    }

    private static List<MenuEntry> withBuyback(String stock) {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.add(new MenuEntry(0, "Elytra", "Price: 4,200 coins each\nStock: " + stock
                + "\nBuys at: 10 coins\nShop: Wares (Alex)\nClick to view", role(0)));
        return entries;
    }

    private static long inside(List<Rect> icons, Rect card) {
        return icons.stream().filter(icon -> icon.equals(icon.intersect(card))).count();
    }

    private static MenuEntry marked(int slot, String stock, String... facts) {
        return new MenuEntry(slot, "Diamond Sword", "Price: 20 coins each\nStock: " + stock + "\nShop: Wares (Alex)\n"
                + String.join("\n", facts) + "\nClick to view", role(slot));
    }

    private static MenuEntry plain(int slot, String name) {
        return new MenuEntry(slot, name, "Price: 5 coins each\nStock: 3\nClick to view", role(slot));
    }

    private static List<MenuEntry> bundles() {
        List<MenuEntry> entries = new ArrayList<>();
        for (MenuEntry entry : market(36)) {
            entries.add(entry.role() != MenuKind.Role.CARD ? entry : new MenuEntry(entry.slot(), entry.name(),
                    "Price: $1,234,567.89 for 64 items, about $19,290.12 each\nPer purchase: 64 items\nStock: 640"
                            + "\nBuys at: $1.00 per item\nShop: Ally's Wares (Ally)\nFeatured\nClick to view", entry.role()));
        }
        return entries;
    }

    private static MenuEntry bundle(int slot, String price, long size, String perItem, String stock) {
        return new MenuEntry(slot, "Oak Log", "Price: " + price + " for " + size + " items, " + perItem + " each\nPer purchase: " + size
                + " items\nStock: " + stock + "\nShop: Ally's Wares (Ally)\nClick to view", role(slot));
    }

    private static MenuEntry control(int slot) {
        return new MenuEntry(slot, CONTROLS.get(slot), slot == 37 ? "Current: All" : "", role(slot));
    }

    private static MenuKind.Role role(int slot) {
        return MenuKind.SHOP.role("Marketplace", 6, slot);
    }

    private static List<Integer> slots(MenuLayout layout) {
        return layout.cells().stream().map(Cell::slot).toList();
    }

    private static Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow();
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static boolean on(Rect card, ViewCanvas.Text text) {
        return card.contains(text.area().x(), text.area().y());
    }

    private static boolean edged(ViewCanvas canvas, MenuLayout layout, int slot) {
        Rect box = rect(cell(layout, slot));
        return canvas.fills(new Rect(box.x() + 1, box.y(), box.width() - 2, 1), UiPalette.CYAN);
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

    private static Font font(float advance) {
        return font((int character) -> advance);
    }

    private static Font font(IntFunction<Float> advance) {
        return ViewCanvas.font(new Glyphs(advance));
    }

    private static float gameWidth(int character) {
        return "i.,:!'".indexOf(character) >= 0 ? 2 : character == 'l' ? 3 : "tI ".indexOf(character) >= 0 ? 4 : "fk".indexOf(character) >= 0 ? 5 : 6;
    }

    private static float modernWidth(int character) {
        return 9 * ("il.,:' ".indexOf(character) >= 0 ? 0.272F : "cs".indexOf(character) >= 0 ? 0.491F
                : character == 'm' ? 0.947F : character >= '0' && character <= '9' ? 0.572F : 0.627F);
    }

    private static final class Glyphs extends FontSet {
        private final IntFunction<Float> advance;

        private Glyphs(IntFunction<Float> advance) {
            super(null, Style.DEFAULT_FONT);
            this.advance = advance;
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(advance.apply(character));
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
