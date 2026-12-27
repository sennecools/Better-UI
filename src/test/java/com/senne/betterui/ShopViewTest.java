package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ShopViewTest {
    private static final Rect LARGE = new Rect(150, 95, 660, 350);
    private static final Font FONT = new Font(id -> new Glyphs(), false);
    private static final int SEARCH = 39;
    private static final Map<Integer, String> CONTROLS = Map.ofEntries(
            Map.entry(36, "Browse shops"), Map.entry(37, "Categories"), Map.entry(38, "Sort: Newest"), Map.entry(SEARCH, "Search"),
            Map.entry(40, "Favorites only: off"), Map.entry(41, "Featured only: on"), Map.entry(42, "Buy orders"),
            Map.entry(43, "Admin shops"), Map.entry(44, "Add to favorites"), Map.entry(45, "Previous page"), Map.entry(46, "Back"),
            Map.entry(47, "Inbox"), Map.entry(49, "Balance: $12,345,678.90"), Map.entry(51, "My shop"), Map.entry(53, "Next page"));

    private final ShopView view = new ShopView();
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
    void clearHeader() {
        ClientUi.snapshot("{}");
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "660, 330", "524, 238", "524, 218", "364, 172", "364, 152", "360, 150", "359, 150", "300, 150",
            "244, 150", "244, 130"})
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
            if (layout.pager() != null) {
                assertTrue(layout.pager().width() >= 84, "Previous, next and the page label need room");
                rects.add(layout.pager());
            }
            assertApart(area, rects);
            List<Integer> slots = layout.cells().stream().map(Cell::slot).toList();
            assertTrue(slots.contains(ShopView.ACTION));
            CONTROLS.keySet().stream().filter(slot -> slot != SEARCH).forEach(slot -> assertTrue(slots.contains(slot), "Missing " + slot));
            slots.stream().filter(slot -> slot < 36).forEach(reached::add);
        }
        assertEquals(IntStream.range(0, 36).boxed().toList(), reached);
        assertEquals(FlatButton.HEIGHT, view.searchFrame().height());
        assertTrue(view.searchFrame().width() >= 100, "Search field is only " + view.searchFrame().width());
    }

    @Test
    void smallestWindowKeepsSearchAndSortAboveTheGridAndDetail() {
        Rect area = new Rect(38, 75, 244, 130);
        MenuLayout layout = view.arrange(area, List.of(listing(0, "Diamond", "$5.00", "3"), control(36), control(38), control(SEARCH)), "", 0);
        Rect search = view.searchFrame();
        Rect sort = rect(cell(layout, 38));
        assertEquals(new Rect(114, 75, 100, FlatButton.HEIGHT), search);
        assertEquals(new Rect(218, 75, 64, FlatButton.HEIGHT), sort);
        assertEquals(area.right(), sort.right());
        assertTrue(cell(layout, 0).y() > search.bottom() && cell(layout, ShopView.ACTION).y() > sort.bottom());
        assertEquals(38, view.press(38, 0, false));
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
    void largeColumnsFollowTheStorefrontDesign() {
        MenuLayout layout = view.arrange(LARGE, market(36), "", 0);
        assertEquals(1, layout.pages());
        assertNull(layout.pager());
        assertEquals(120, cell(layout, 37).width());
        assertEquals(LARGE.x() + 130, view.searchFrame().x());
        assertEquals(LARGE.x() + 460, cell(layout, 38).x() + cell(layout, 38).width());
        assertEquals(6, layout.cells().stream().filter(cell -> cell.slot() < 36).map(Cell::x).distinct().count());
        assertEquals(6, layout.cells().stream().filter(cell -> cell.slot() < 36).map(Cell::y).distinct().count());
        assertEquals(LARGE.x() + 460, cell(layout, 5).x() + cell(layout, 5).width());
        assertTrue(cell(layout, ShopView.ACTION).x() >= LARGE.right() - 190);
    }

    @Test
    void gridTakesTheStripWhenNothingNeedsPaging() {
        List<MenuEntry> single = market(36).stream().filter(entry -> entry.slot() != 45 && entry.slot() != 53).toList();
        MenuLayout layout = view.arrange(LARGE, single, "", 0);
        assertEquals(1, layout.pages());
        assertEquals(LARGE.bottom(), cell(layout, 35).y() + cell(layout, 35).height());
    }

    @Test
    void pageStaysWithinTheListings() {
        Rect area = new Rect(0, 0, 364, 152);
        int pages = view.arrange(area, market(36), "", 0).pages();
        assertTrue(pages > 1);
        assertEquals(pages - 1, view.arrange(area, market(36), "", 99).page());
        assertEquals(0, view.arrange(area, market(3), "", 99).page());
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
    void missingControlsLeaveNoGap() {
        List<MenuEntry> bare = List.of(listing(0, "Diamond", "$5.00", "3"));
        MenuLayout layout = view.arrange(LARGE, bare, "", 0);
        assertNull(view.searchFrame());
        assertEquals(LARGE.y(), cell(layout, 0).y());
        assertEquals(List.of(0, ShopView.ACTION), layout.cells().stream().map(Cell::slot).toList());
    }

    @Test
    void buyNeedsASecondPress() {
        List<MenuEntry> entries = market(4);
        view.arrange(LARGE, entries, "", 0);
        assertEquals(-1, view.press(2, 0, false));
        view.arrange(LARGE, entries, "", 0);
        assertEquals(2, view.selected().slot());
        assertTrue(draw(-1).shows("Buy"));

        assertEquals(-1, view.press(ShopView.ACTION, 0, false));
        view.arrange(LARGE, entries, "", 0);
        assertTrue(view.confirming());
        assertTrue(draw(-1).shows("Confirm"));
        assertFalse(draw(-1).shows("Buy"));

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

        arm(List.of(bundle("20 coins", 16, "1.25 coins", "64")));
        view.arrange(LARGE, List.of(bundle("20 coins", 8, "2.50 coins", "64")), "", 0);
        assertFalse(view.confirming(), "The same price now buys fewer items");
        assertEquals(-1, view.press(ShopView.ACTION, 0, false));
    }

    @Test
    void soldOutListingOpensWithoutConfirmation() {
        view.arrange(LARGE, List.of(listing(0, "Diamond", "$5.00", "0")), "", 0);
        Canvas canvas = draw(-1);
        assertTrue(canvas.shows("View"));
        assertTrue(canvas.shows("Out of stock"));
        assertFalse(canvas.shows("Buy"));
        assertEquals(0, view.press(ShopView.ACTION, 0, false));
        assertFalse(view.confirming());
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 12, '12 left, needs 16'", "364, 152, 12, Only 12 left", "244, 150, 12, Sold out",
            "660, 350, 0, Out of stock", "364, 152, 0, Out of stock", "244, 150, 0, Sold out"})
    void stockBelowOnePurchaseIsSoldOut(int width, int height, String stock, String shown) {
        MenuLayout layout = view.arrange(new Rect(0, 0, width, height), List.of(bundle("20 coins", 16, "1.25 coins", stock)), "", 0);
        Canvas canvas = draw(-1);
        assertEquals(UiPalette.RED, canvas.color(shown));
        assertTrue(canvas.shows("View"));
        assertFalse(canvas.shows("Buy"));
        List<Text> card = canvas.on(rect(cell(layout, 0)));
        assertEquals(List.of(UiPalette.DISABLED, UiPalette.DISABLED),
                card.stream().filter(text -> !text.value().equals("✓")).map(Text::color).toList(), card.toString());
        assertEquals(0, view.press(ShopView.ACTION, 0, false));
        assertFalse(view.confirming());
    }

    @Test
    void stockForExactlyOnePurchaseCanBeBought() {
        arm(List.of(bundle("20 coins", 16, "1.25 coins", "16")));
        assertTrue(draw(-1).shows("Confirm"));
        assertEquals(0, view.press(ShopView.ACTION, 0, false));
    }

    @Test
    void controlsForwardTheirOwnSlot() {
        view.arrange(LARGE, market(4), "", 0);
        CONTROLS.keySet().forEach(slot -> assertEquals(slot == 49 ? -1 : slot, view.press(slot, 1, false)));
        assertEquals(-1, view.press(48, 0, false));
        assertEquals(-1, view.press(ShopView.ACTION + 1, 0, false));
        assertEquals(-1, view.press(-1, 0, false));
    }

    @Test
    void emptyMarketHasNoBuyFlow() {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.add(new MenuEntry(13, "No listings found", "", role(13)));
        MenuLayout layout = view.arrange(LARGE, entries, "", 0);
        assertNull(view.selected());
        assertTrue(layout.cells().stream().noneMatch(cell -> cell.slot() == ShopView.ACTION));
        assertEquals(-1, view.press(13, 0, false));
        assertEquals(-1, view.press(ShopView.ACTION, 0, false));
        assertTrue(draw(-1).shows("No listings found"));
    }

    @Test
    void searchMatchesEveryTermInNameAndLore() {
        List<MenuEntry> entries = List.of(listing(0, "Diamond", "$5.00", "3"), listing(1, "Emerald", "$5.00", "3"), control(SEARCH));
        assertEquals(List.of(1, ShopView.ACTION), slots(view.arrange(LARGE, entries, " EMERALD ally ", 0)));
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
        assertEquals("Unlimited", offer.terms().stock());
        assertEquals("Ally's (best)", offer.shop());
        assertEquals("Ally", offer.seller());
        assertTrue(offer.featured());
        assertEquals(List.of("Price: 1 soul each", "Stock: 9"), offer.terms().itemLore());
        assertNull(ShopView.Offer.of(new MenuEntry(13, "No listings found", "", MenuKind.Role.CARD)));
        assertNull(ShopView.Offer.of(new MenuEntry(0, "Diamond", "Price: 20 coins each\nPer purchase: 16 items\nStock: 28", MenuKind.Role.CARD)));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 218", "364, 172", "364, 152", "300, 150", "244, 150", "244, 130"})
    void drawingStaysInsideTheArea(int width, int height) {
        drawsInside(new Rect(37, 21, width, height), market(36));
        drawsInside(new Rect(37, 21, width, height), bundles());
    }

    private void drawsInside(Rect area, List<MenuEntry> entries) {
        int width = area.width();
        view.arrange(area, entries, "", 0);
        view.press(ShopView.ACTION, 0, false);
        view.arrange(area, entries, "", 0);
        Canvas canvas = draw(3);
        assertTrue(canvas.shows("Confirm"));
        assertEquals(width > 364, canvas.shows("Price"), "A long price takes the room of its label");
        assertTrue(canvas.shows("Stock"));
        assertEquals(width >= 364, canvas.icons.stream().anyMatch(icon -> icon.width() == 48));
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

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 152"})
    void ordinaryPricesAreNotCutOff(int width, int height) {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.add(listing(0, "Diamond", "$138.50", "3"));
        view.arrange(new Rect(0, 0, width, height), entries, "", 0);
        assertEquals(2, draw(-1).texts.stream().filter(text -> text.value().equals("$138.50")).count(), "On the card and in the detail");
    }

    @Test
    void smallestWindowStillShowsTheWholePriceBeforeConfirming() {
        view.arrange(new Rect(0, 0, 244, 130), List.of(listing(0, "Diamond", "$12,345.50", "3")), "", 0);
        view.press(ShopView.ACTION, 0, false);
        Canvas canvas = draw(-1);
        assertTrue(canvas.shows("Confirm"));
        assertTrue(canvas.shows("$12,345.50"));

        view.arrange(new Rect(0, 0, 244, 130), List.of(bundle("12,345.50 coins", 1000, "about 12.35 coins", "5000")), "", 0);
        view.press(ShopView.ACTION, 0, false);
        canvas = draw(-1);
        assertTrue(canvas.shows("Confirm"));
        assertTrue(canvas.shows("12,345.50"), "The currency goes before a digit does");
        assertTrue(canvas.shows("Get 1000x"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "660; 350; 20 coins; 16; 1.25 coins; You get/16x/Price/20 coins/Per item/1.25 coins/Stock/28/Seller/Ally",
            "642; 342; 20 coins; 16; 1.25 coins; You get/16x/Price/20 coins/Per item/1.25 coins/Stock/28/Seller/Ally",
            "524; 218; 20 coins; 16; 1.25 coins; You get/16x/Price/20 coins/Per item/1.25 coins/Stock/28/Seller/Ally",
            "364; 152; 20 coins; 16; 1.25 coins; You get/16x/Price/20 coins/1.25 coins each/Stock/28/Seller/Ally",
            "300; 150; 20 coins; 16; 1.25 coins; You get/16x/20 coins/1.25 each/Stock/28",
            "244; 130; 20 coins; 16; 1.25 coins; You get/16x/20 coins/Stock/28",
            "660; 350; $10.00; 3; about $3.33; You get/3x/Price/$10.00/Per item/about $3.33/Stock/28",
            "364; 152; 10 coins; 3; about 3.33 coins; You get/3x/Price/10 coins/about 3.33 each/Stock/28",
            "300; 150; 10 coins; 3; about 3.33 coins; You get/3x/10 coins/~3.33 each/Stock/28",
            "300; 150; 0.01 coins; 28; under 0.01 coins; You get/28x/0.01 coins/<0.01 each/Stock/28",
            "300; 150; 90,000 coins; 3; 30,000.55 coins; You get/3x/90,000/Stock/28"})
    void sidePanelNamesTheAmountThePriceAndTheStock(int width, int height, String price, long size, String perItem, String expected) {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.add(bundle(price, size, perItem, "28"));
        view.arrange(new Rect(0, 0, width, height), entries, "", 0);
        Canvas canvas = draw(-1);
        List<String> values = List.of(expected.split("/"));
        assertEquals("Oak Log", canvas.texts.getFirst().value());
        assertEquals(values, canvas.texts.subList(1, 1 + values.size()).stream().map(Text::value).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Price: $20.00 each\nPer purchase: 1 item\nStock: 28", "Price: $20.00 each\nStock: 28"})
    void aSingleItemHasNoCountOnItsCardAndNoSeparatePricePerItem(String lore) {
        count = 28;
        MenuLayout layout = view.arrange(LARGE, List.of(new MenuEntry(0, "Oak Log", lore, role(0))), "", 0);
        Canvas canvas = draw(-1);
        assertEquals(List.of("Oak Log", "You get", "1x", "Price", "$20.00", "Stock", "28"),
                canvas.texts.subList(0, 7).stream().map(Text::value).toList());
        assertFalse(canvas.shows("Per item"));
        assertEquals(List.of("$20.00", "✓"), canvas.on(rect(cell(layout, 0))).stream().map(Text::value).toList());
    }

    @Test
    void buybackOfABundleStaysPerItem() {
        MenuEntry entry = bundle("20 coins", 16, "1.25 coins", "28");
        view.arrange(LARGE, List.of(new MenuEntry(0, entry.name(), entry.lore() + "\nBuys at: 1 coin per item", role(0))), "", 0);
        assertTrue(draw(-1).shows("1 coin each"));
    }

    @Test
    void searchFieldGetsItsBackground() {
        view.arrange(LARGE, market(4), "", 0);
        assertTrue(draw(-1).fills.contains(new Fill(view.searchFrame(), UiPalette.RAISED)));
    }

    @Test
    void featuredAndSelectedListingsAreMarkedWithIcons() {
        List<MenuEntry> entries = List.of(listing(0, "Diamond", "$5.00", "3"),
                new MenuEntry(1, "Emerald", "Price: $5.00 each\nStock: 3\nClick to view", role(1)));
        MenuLayout layout = view.arrange(LARGE, entries, "", 0);
        Canvas featured = draw(-1);
        assertTrue(featured.showsOnlyOn("★", rect(cell(layout, 0))));
        assertTrue(featured.showsOnlyOn("✓", rect(cell(layout, 0))));
        assertTrue(featured.shows("★ Featured"));

        view.press(1, 0, false);
        view.arrange(LARGE, entries, "", 0);
        Canvas plain = draw(-1);
        assertTrue(plain.showsOnlyOn("★", rect(cell(layout, 0))));
        assertTrue(plain.showsOnlyOn("✓", rect(cell(layout, 1))));
        assertFalse(plain.shows("★ Featured"));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 218", "364, 152", "244, 130"})
    void amountsStayClearOfThePriceAndTheMarks(int width, int height) {
        count = 28;
        MenuLayout layout = view.arrange(new Rect(37, 21, width, height), bundles(), "", 0);
        Canvas canvas = draw(-1);
        assertTrue(canvas.decorations.stream().allMatch(""::equals), "The vanilla count covers the price");
        for (Cell cell : layout.cells().stream().filter(placed -> placed.slot() < 36).toList()) {
            Rect card = rect(cell);
            List<Text> texts = canvas.on(card);
            assertEquals(1, texts.stream().filter(text -> text.value().equals("x64")).count(), "One amount on " + cell);
            assertTrue(texts.stream().noneMatch(text -> text.value().contains("28")), "The icon count is never drawn");
            assertEquals(1, texts.stream().filter(text -> text.color() == UiPalette.GOLD).count(), "One price on " + cell);
            assertApart(card, texts.stream().map(Text::area).toList());
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 128, x128", "244, 130, 10000, x10000", "660, 350, 100000, x100000", "244, 130, 100000, x..."})
    void anAmountIsNeverCutToASmallerNumber(int width, int height, long size, String shown) {
        List<MenuEntry> entries = new ArrayList<>(market(0));
        entries.add(bundle("20 coins", size, "under 0.01 coins", "Unlimited"));
        MenuLayout layout = view.arrange(new Rect(0, 0, width, height), entries, "", 0);
        Canvas canvas = draw(-1);
        assertEquals(1, canvas.on(rect(cell(layout, 0))).stream().filter(text -> text.value().equals(shown)).count());
        assertTrue(canvas.joined().contains(size + "x"), "The panel has the whole amount");
        assertTrue(canvas.shows("Unlimited"));
    }

    @Test
    void buyAndConfirmAreSolidCyanAndViewIsNeutral() {
        List<MenuEntry> entries = market(4);
        Rect button = rect(cell(view.arrange(LARGE, entries, "", 0), ShopView.ACTION));
        Fill face = new Fill(new Rect(button.x() + 2, button.y() + 2, button.width() - 4, button.height() - 4), UiPalette.CYAN);
        Fill ring = new Fill(new Rect(button.x(), button.y(), button.width(), 1), UiPalette.CYAN);
        for (String label : List.of("Buy", "Confirm")) {
            Canvas resting = draw(-1);
            assertTrue(resting.fills.contains(face), label);
            assertEquals(UiPalette.BACKDROP, resting.color(label));
            assertFalse(resting.fills.contains(ring), label);
            assertTrue(draw(ShopView.ACTION).fills.contains(ring), label);
            view.press(ShopView.ACTION, 0, false);
            view.arrange(LARGE, entries, "", 0);
        }

        view.arrange(LARGE, List.of(listing(0, "Diamond", "$5.00", "0")), "", 0);
        Canvas soldOut = draw(-1);
        assertFalse(soldOut.fills.contains(face));
        assertEquals(UiPalette.TEXT, soldOut.color("View"));
        assertTrue(draw(ShopView.ACTION).fills.contains(ring));
    }

    @Test
    void goldIsKeptForCoinAmounts() {
        arm(market(4));
        List<Text> gold = draw(-1).texts.stream().filter(text -> text.color() == UiPalette.GOLD).toList();
        assertTrue(gold.stream().anyMatch(text -> text.value().equals("$1.00")), "What the shop pays is an amount too");
        assertTrue(gold.stream().allMatch(text -> text.value().startsWith("$")), gold.toString());
    }

    @Test
    void balanceIsLeftOutOnlyWhileTheHeaderShowsTheSameAmount() {
        String balance = "$12,345,678.90";
        view.arrange(LARGE, market(4), "", 0);
        ClientUi.snapshot("{}");
        assertTrue(draw(-1).shows(balance), "The header has no coins");
        ClientUi.snapshot("{\"economy\":{\"balance\":\"$12,345,000.00\"}}");
        assertTrue(draw(-1).shows(balance), "The header is out of date");

        ClientUi.snapshot("{\"economy\":{\"balance\":\"" + balance + "\"}}");
        assertFalse(draw(-1).shows(balance));
        assertTrue(draw(49).shows(balance), "A pointed cell is never blank");
        assertTrue(draw(-1, 214, 120).shows(balance), "A narrow window has no coins in its header");
    }

    private void arm(List<MenuEntry> entries) {
        view.arrange(LARGE, entries, "", 0);
        view.press(ShopView.ACTION, 0, false);
        view.arrange(LARGE, entries, "", 0);
        assertTrue(view.confirming());
    }

    private Canvas draw(int pointed) {
        return draw(pointed, 960, 540);
    }

    private Canvas draw(int pointed, int screenWidth, int screenHeight) {
        Canvas canvas = new Canvas(screenWidth, screenHeight);
        view.draw(canvas, FONT, slot -> new ItemStack(Items.DIAMOND, count), pointed);
        return canvas;
    }

    private static List<MenuEntry> market(int listings) {
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < listings; slot++) {
            entries.add(listing(slot, "Enchanted Netherite Chestplate " + slot, "$1,234,567.89", "64"));
        }
        new TreeMap<>(CONTROLS).keySet().forEach(slot -> entries.add(control(slot)));
        return entries;
    }

    private static MenuEntry listing(int slot, String name, String price, String stock) {
        return new MenuEntry(slot, name, "Price: " + price + " each\nStock: " + stock
                + "\nBuys at: $1.00\nShop: Ally's Wares (Ally)\nFeatured\nClick to view", role(slot));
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

    private static MenuEntry bundle(String price, long size, String perItem, String stock) {
        return new MenuEntry(0, "Oak Log", "Price: " + price + " for " + size + " items, " + perItem + " each\nPer purchase: " + size
                + " items\nStock: " + stock + "\nShop: Ally's Wares (Ally)\nClick to view", role(0));
    }

    private static MenuEntry control(int slot) {
        return new MenuEntry(slot, CONTROLS.get(slot), slot == 37 ? "Current: Building Blocks" : "", role(slot));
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
        private final List<Rect> gradients = new ArrayList<>();
        private final List<Rect> icons = new ArrayList<>();
        private final List<String> decorations = new ArrayList<>();
        private final int screenWidth;
        private final int screenHeight;

        private Canvas(int screenWidth, int screenHeight) {
            super(Minecraft.getInstance(), null);
            this.screenWidth = screenWidth;
            this.screenHeight = screenHeight;
        }

        @Override
        public int guiWidth() {
            return screenWidth;
        }

        @Override
        public int guiHeight() {
            return screenHeight;
        }

        private boolean shows(String value) {
            return texts.stream().anyMatch(text -> text.value().equals(value));
        }

        private int color(String value) {
            return texts.stream().filter(text -> text.value().equals(value)).findFirst().orElseThrow().color();
        }

        private boolean showsOnlyOn(String value, Rect card) {
            List<Rect> areas = texts.stream().filter(text -> text.value().equals(value)).map(Text::area).toList();
            return areas.size() == 1 && areas.getFirst().equals(areas.getFirst().intersect(card));
        }

        private List<Text> on(Rect card) {
            return texts.stream().filter(text -> card.contains(text.area().x(), text.area().y())).toList();
        }

        private String joined() {
            return String.join(" ", texts.stream().map(Text::value).toList());
        }

        private List<Rect> all() {
            List<Rect> all = new ArrayList<>(texts.stream().map(Text::area).toList());
            all.addAll(fills.stream().map(Fill::area).toList());
            all.addAll(gradients);
            all.addAll(icons);
            return all;
        }

        @Override
        public void fill(int left, int top, int right, int bottom, int color) {
            fills.add(new Fill(new Rect(left, top, right - left, bottom - top), color));
        }

        @Override
        public void fillGradient(int left, int top, int right, int bottom, int from, int to) {
            gradients.add(new Rect(left, top, right - left, bottom - top));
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
