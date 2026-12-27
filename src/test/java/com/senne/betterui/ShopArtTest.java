package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopArtTest {
    private static final String DEAL = "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\n";

    private final ViewCanvas canvas = new ViewCanvas();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @ParameterizedTest
    @EnumSource(ShopArt.Icon.class)
    void iconIsOneFillPerRunAtEveryScale(ShopArt.Icon icon) {
        ShopArt.icon(canvas, icon, 10, 20, 1, UiPalette.MUTED);
        ShopArt.icon(canvas, icon, 100, 20, 4, UiPalette.CYAN);

        assertEquals(2 * icon.runs().size(), canvas.fills.size());
        assertEquals(List.of(new Rect(10, 20, icon.width(), icon.height()), new Rect(100, 20, 4 * icon.width(), 4 * icon.height())),
                canvas.icons(icon));
    }

    @Test
    void panelHasCutCornersAndAnOutlineOnTop() {
        Rect r = new Rect(10, 20, 30, 12);
        ShopArt.panel(canvas, r, UiPalette.RAISED, UiPalette.RED);

        canvas.assertInside(r);
        assertEquals(0, colorAt(10, 20));
        assertEquals(0, colorAt(39, 20));
        assertEquals(0, colorAt(10, 31));
        assertEquals(0, colorAt(39, 31));
        assertEquals(UiPalette.RED, colorAt(11, 20));
        assertEquals(UiPalette.RED, colorAt(39, 30));
        assertEquals(UiPalette.RAISED, colorAt(11, 21));
        assertEquals(UiPalette.RAISED, colorAt(38, 30));
    }

    @Test
    void panelLeavesOutWhatHasNoColor() {
        Rect r = new Rect(0, 0, 30, 12);
        ShopArt.panel(canvas, r, 0, UiPalette.BORDER);
        assertEquals(0, colorAt(15, 6));
        assertEquals(UiPalette.BORDER, colorAt(15, 0));

        canvas.fills.clear();
        ShopArt.panel(canvas, r, UiPalette.RAISED, 0);
        assertEquals(UiPalette.RAISED, colorAt(15, 0));
        assertTrue(canvas.fills.stream().allMatch(fill -> fill.color() == UiPalette.RAISED));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void nothingLeavesATinyPlace(int size) {
        Rect r = new Rect(50, 50, size, size);
        ShopArt.panel(canvas, r, UiPalette.RAISED, UiPalette.BORDER);
        ShopArt.dashed(canvas, r, UiPalette.GOLD);
        ShopArt.pieces(canvas, r, 1, 5, UiPalette.GREEN);
        ShopArt.bar(canvas, r, 0.01, UiPalette.GREEN);
        ShopArt.coins(canvas, r);
        ShopArt.pile(canvas, ViewCanvas.FONT, steak(16), r);

        canvas.assertInside(r);
        assertTrue(canvas.stacks.isEmpty());
    }

    @Test
    void dashesAreThreeOnAndThreeOff() {
        Rect r = new Rect(5, 5, 124, 128);
        ShopArt.dashed(canvas, r, UiPalette.GOLD);

        canvas.assertInside(r);
        for (int i = 0; i < 12; i++) {
            int expected = i % 6 < 3 ? UiPalette.GOLD : 0;
            assertEquals(expected, colorAt(11 + i, 5), "top " + i);
            assertEquals(expected, colorAt(11 + i, 132), "bottom " + i);
            assertEquals(expected, colorAt(5, 11 + i), "left " + i);
            assertEquals(expected, colorAt(128, 11 + i), "right " + i);
        }
        assertEquals(0, colorAt(60, 60));
    }

    @Test
    void glowFadesFromTheMiddleToNothingAtTheRadius() {
        ShopArt.glow(canvas, 100, 80, 40, UiPalette.GOLD);

        List<ViewCanvas.Quad> quads = canvas.quads();
        assertEquals(new ViewCanvas.Vertex(100, 80, 0, 46 << 24 | UiPalette.GOLD & 0xFFFFFF), quads.getFirst().corners().getFirst());
        for (ViewCanvas.Quad quad : quads) {
            assertEquals(RenderType.gui(), quad.type());
            for (ViewCanvas.Vertex corner : quad.corners()) {
                int ring = (int) Math.round(Math.hypot(corner.x() - 100, corner.y() - 80) / 10);
                assertEquals(new int[] {46, 31, 17, 7, 0}[ring], corner.color() >>> 24);
                assertEquals(UiPalette.GOLD & 0xFFFFFF, corner.color() & 0xFFFFFF);
            }
        }
        canvas.assertInside(new Rect(60, 40, 80, 80));
        assertTrue(canvas.fills.isEmpty());
    }

    @Test
    void everyTriangleOfTheGlowFacesTheViewer() {
        ShopArt.glow(canvas, 0, 0, 58, UiPalette.CYAN);

        for (ViewCanvas.Quad quad : canvas.quads()) {
            List<ViewCanvas.Vertex> c = quad.corners();
            assertTrue(turn(c.get(0), c.get(1), c.get(2)) < 0, quad.toString());
            assertTrue(turn(c.get(2), c.get(3), c.get(0)) < 0, quad.toString());
        }
    }

    @ParameterizedTest
    @CsvSource({"0.75, 12", "1, 16", "1.5, 24", "3, 48", "5, 80"})
    void itemKeepsItsDepthAtEveryScaleAndHasNoCount(float scale, int size) {
        ShopArt.item(canvas, ViewCanvas.FONT, steak(64), 30, 40, scale, 0, 0);

        assertEquals(1, canvas.stacks.size());
        assertEquals(new Rect(30, 40, size, size), canvas.stacks.getFirst().area());
        assertEquals(150, canvas.stacks.getFirst().z(), 0.001F);
        assertTrue(canvas.texts.isEmpty());
        assertTrue(canvas.fills.isEmpty());
    }

    @Test
    void shadeCoversTheItemInTheColorBehindIt() {
        ShopArt.item(canvas, ViewCanvas.FONT, steak(1), 30, 40, 3, 0.65F, UiPalette.RAISED);

        assertEquals(List.of(new ViewCanvas.Fill(new Rect(30, 40, 48, 48), 0xA6000000 | UiPalette.RAISED & 0xFFFFFF, 200)), canvas.fills);
    }

    @Test
    void noItemHasNoShadeEither() {
        ShopArt.item(canvas, ViewCanvas.FONT, ItemStack.EMPTY, 0, 0, 3, 0.65F, UiPalette.RAISED);
        ShopArt.pile(canvas, ViewCanvas.FONT, ItemStack.EMPTY, new Rect(0, 0, 100, 60));

        assertTrue(canvas.all().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"18, 16", "14, 12"})
    void slotShowsTheStackWithItsCountOverIt(int size, int item) {
        Rect r = new Rect(100, 50, size, size);
        ShopArt.slot(canvas, ViewCanvas.FONT, r, steak(64), false);

        canvas.assertInside(r);
        assertEquals(UiPalette.BORDER, colorAt(100, 50));
        assertEquals(UiPalette.BACKDROP, colorAt(101, 51));
        assertEquals(new Rect(101, 51, item, item), canvas.stacks.getFirst().area());
        assertEquals(new ViewCanvas.Text("64", new Rect(r.right() - 12, r.bottom() - 8, 12, 8), UiPalette.TEXT, 1, 200), canvas.text("64"));
    }

    @Test
    void dimSlotIsShadedAndKeepsAReadableCount() {
        ShopArt.slot(canvas, ViewCanvas.FONT, new Rect(0, 0, 18, 18), steak(7), true);

        assertEquals(new ViewCanvas.Fill(new Rect(1, 1, 16, 16), 0xA6000000 | UiPalette.BACKDROP & 0xFFFFFF, 200), canvas.fills.getLast());
        assertEquals(UiPalette.DISABLED, canvas.color("7"));
    }

    @Test
    void slotWithOneItemOrNoneHasNoCount() {
        ShopArt.slot(canvas, ViewCanvas.FONT, new Rect(0, 0, 18, 18), steak(1), false);
        ShopArt.slot(canvas, ViewCanvas.FONT, new Rect(18, 0, 18, 18), ItemStack.EMPTY, true);

        assertEquals(1, canvas.stacks.size());
        assertTrue(canvas.texts.isEmpty());
        assertEquals(4, canvas.fills.size());
    }

    @ParameterizedTest
    @CsvSource({"1, 1", "3, 3", "5, 5", "16, 5", "64, 5"})
    void pileHasAtMostFiveItems(int count, int drawn) {
        Rect r = new Rect(12, 38, 100, 54);
        ShopArt.pile(canvas, ViewCanvas.FONT, steak(count), r);

        assertEquals(drawn, canvas.stacks.size());
        canvas.assertInside(r);
        assertTrue(canvas.texts.isEmpty());
        assertTrue(canvas.stacks.stream().allMatch(stack -> stack.area().width() == 32));
    }

    @Test
    void pileLeansAsInTheSketchAndComesForwardBelowTheOverlays() {
        ShopArt.pile(canvas, ViewCanvas.FONT, steak(16), new Rect(0, 0, 60, 35));

        assertEquals(List.of(new Rect(0, 3, 32, 32), new Rect(7, 0, 32, 32), new Rect(14, 3, 32, 32), new Rect(21, 0, 32, 32),
                new Rect(28, 3, 32, 32)), canvas.stacks.stream().map(ViewCanvas.Stack::area).toList());
        assertEquals(List.of(130F, 140F, 150F, 160F, 170F), canvas.stacks.stream().map(ViewCanvas.Stack::z).toList());
    }

    @ParameterizedTest
    @CsvSource({"60, 35, 32", "59, 35, 24", "60, 34, 24", "32, 18, 16", "31, 18, 0", "32, 17, 0"})
    void pileShrinksToItsPlace(int width, int height, int size) {
        Rect r = new Rect(7, 9, width, height);
        ShopArt.pile(canvas, ViewCanvas.FONT, steak(16), r);

        canvas.assertInside(r);
        assertEquals(size == 0 ? 0 : 5, canvas.stacks.size());
        assertTrue(canvas.stacks.stream().allMatch(stack -> stack.area().width() == size));
    }

    @Test
    void coinsStandInAPyramid() {
        ShopArt.coins(canvas, new Rect(0, 0, 32, 28));

        assertEquals(List.of(new Rect(12, 0, 8, 8), new Rect(6, 10, 8, 8), new Rect(18, 10, 8, 8), new Rect(0, 20, 8, 8),
                new Rect(12, 20, 8, 8), new Rect(24, 20, 8, 8)), canvas.icons(ShopArt.Icon.COIN));
        assertTrue(canvas.fills.stream().allMatch(fill -> fill.color() == UiPalette.GOLD));
    }

    @ParameterizedTest
    @CsvSource({"100, 54, 6", "31, 28, 3", "32, 27, 3", "20, 18, 3", "19, 18, 1", "8, 8, 1", "7, 8, 0"})
    void coinsLoseRowsInASmallPlace(int width, int height, int coins) {
        Rect r = new Rect(3, 4, width, height);
        ShopArt.coins(canvas, r);

        canvas.assertInside(r);
        assertEquals(coins, canvas.icons(ShopArt.Icon.COIN).size());
    }

    @Test
    void piecesFillTheWholeWidth() {
        ShopArt.pieces(canvas, new Rect(13, 118, 162, 5), 4, 4, UiPalette.GREEN);
        assertEquals(List.of(new Rect(13, 118, 39, 5), new Rect(54, 118, 39, 5), new Rect(95, 118, 39, 5), new Rect(136, 118, 39, 5)),
                canvas.fills.stream().map(ViewCanvas.Fill::area).toList());

        canvas.fills.clear();
        ShopArt.pieces(canvas, new Rect(112, 67, 115, 5), 5, 9, UiPalette.CYAN);
        assertEquals(List.of(11), canvas.fills.stream().map(fill -> fill.area().width()).distinct().toList());
        assertEquals(5, canvas.fills.stream().filter(fill -> fill.color() == UiPalette.CYAN).count());
        assertEquals(4, canvas.fills.stream().filter(fill -> fill.color() == UiPalette.BORDER).count());
        assertEquals(UiPalette.BORDER, canvas.fills.getLast().color());
    }

    @ParameterizedTest
    @CsvSource({"162, 7", "162, 10", "115, 27", "53, 18", "40, 18"})
    void piecesStayApartInAnyWidth(int width, int places) {
        Rect r = new Rect(5, 0, width, 5);
        ShopArt.pieces(canvas, r, places, places, UiPalette.CYAN);

        assertEquals(places, canvas.fills.size());
        assertEquals(r.x(), canvas.fills.getFirst().area().x());
        assertEquals(r.right(), canvas.fills.getLast().area().right());
        for (int i = 1; i < places; i++) {
            assertTrue(canvas.fills.get(i - 1).area().right() < canvas.fills.get(i).area().x());
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "-1, 0", "0.001, 1", "0.2, 20", "0.6, 62", "1, 104", "3, 104"})
    void barShowsAFractionAndNeverHidesALittle(double fraction, int length) {
        Rect r = new Rect(10, 103, 104, 4);
        ShopArt.bar(canvas, r, fraction, UiPalette.ORANGE);

        canvas.assertInside(r);
        assertTrue(canvas.fills(r, UiPalette.BACKDROP));
        assertEquals(length, canvas.fills.stream().filter(fill -> fill.color() == UiPalette.ORANGE).mapToInt(fill -> fill.area().width()).sum());
    }

    @Test
    void textScalesFromItsTopLeftCorner() {
        ShopArt.text(canvas, ViewCanvas.FONT, "x16", 40, 98, 2, UiPalette.TEXT);
        ShopArt.text(canvas, ViewCanvas.FONT, "20", 100, 54, 3, UiPalette.GOLD);

        assertEquals(new ViewCanvas.Text("x16", new Rect(40, 98, 36, 16), UiPalette.TEXT, 2, 0), canvas.text("x16"));
        assertEquals(new ViewCanvas.Text("20", new Rect(100, 54, 36, 24), UiPalette.GOLD, 3, 0), canvas.text("20"));
    }

    @Test
    void everythingFollowsThePoseOfTheScreen() {
        canvas.pose().pushPose();
        canvas.pose().translate(100, 50, 0);
        canvas.pose().scale(2, 2, 1);
        ShopArt.slot(canvas, ViewCanvas.FONT, new Rect(10, 10, 18, 18), steak(64), true);
        ShopArt.icon(canvas, ShopArt.Icon.PEN, 40, 10, 1, UiPalette.CYAN);
        ShopArt.text(canvas, ViewCanvas.FONT, "16", 60, 10, 3, UiPalette.TEXT);
        ShopArt.glow(canvas, 20, 20, 10, UiPalette.GOLD);
        canvas.pose().popPose();

        assertEquals(new Rect(122, 72, 32, 32), canvas.stacks.getFirst().area());
        assertTrue(canvas.fills(new Rect(122, 72, 32, 32), 0xA6000000 | UiPalette.BACKDROP & 0xFFFFFF));
        assertEquals(new Rect(132, 90, 24, 16), canvas.text("64").area());
        assertEquals(List.of(new Rect(180, 70, 18, 16)), canvas.icons(ShopArt.Icon.PEN));
        assertEquals(new Rect(220, 70, 72, 48), canvas.text("16").area());
        assertEquals(6, canvas.text("16").scale());
        assertEquals(140, canvas.quads().getFirst().corners().getFirst().x());
        assertTrue(canvas.pose().clear());
    }

    @Test
    void scaleIsTheFirstThatFits() {
        assertEquals(3, ShopArt.scaleFor(ViewCanvas.FONT, "16", 36, 3, 2, 1));
        assertEquals(2, ShopArt.scaleFor(ViewCanvas.FONT, "16", 35, 3, 2, 1));
        assertEquals(1.5F, ShopArt.scaleFor(ViewCanvas.FONT, "16", 18, 3, 2, 1.5F, 1));
        assertEquals(0, ShopArt.scaleFor(ViewCanvas.FONT, "16", 11, 3, 2, 1));
    }

    @Test
    void fittingNeverCutsAText() {
        List<String> labels = List.of("64 items = 4 purchases", "64 items", "64");

        assertEquals("64 items = 4 purchases", ShopArt.fitting(ViewCanvas.FONT, labels, 132));
        assertEquals("64 items", ShopArt.fitting(ViewCanvas.FONT, labels, 131));
        assertEquals("64", ShopArt.fitting(ViewCanvas.FONT, labels, 12));
        assertEquals("", ShopArt.fitting(ViewCanvas.FONT, labels, 11));
    }

    @ParameterizedTest
    @CsvSource({"0, OUT", "15, OUT", "16, LOW", "47, LOW", "48, GOOD", "64, GOOD", "Unlimited, GOOD"})
    void stockHasTheColorOfThePurchasesLeft(String stock, ShopFacts.Level level) {
        assertEquals(level, facts(DEAL + "Stock: " + stock).level());
        int color = switch (level) {
            case OUT -> UiPalette.RED;
            case LOW -> 0xFFF28C4B;
            case GOOD -> UiPalette.GREEN;
        };
        assertEquals(color, ShopArt.color(level));
    }

    @Test
    void factsOfAListing() {
        ShopFacts facts = facts(DEAL + "Stock: 70\nSold: 3\nFeatured until 2026-12-28 18:00 UTC");

        assertEquals("Steak", facts.name());
        assertEquals("20 coins", facts.terms().price());
        assertEquals(16, facts.terms().bundleSize());
        assertEquals(List.of(70L, 4L, 6L), List.of(facts.stock(), facts.purchases(), facts.rest()));
        assertEquals("3", facts.sold());
        assertTrue(facts.featured());
    }

    @Test
    void soldOutKeepsTheItemsThatAreTooFewForAPurchase() {
        ShopFacts facts = facts(DEAL + "Stock: 5\nSold out: 5 left, a purchase needs 16\nSold: 0");

        assertEquals(ShopFacts.Level.OUT, facts.level());
        assertEquals(List.of(5L, 0L, 5L), List.of(facts.stock(), facts.purchases(), facts.rest()));
        assertEquals("0", facts.sold());
    }

    @Test
    void olderServerSellsOneAtATimeAndItemLoreIsNotTheListing() {
        ShopFacts facts = facts("Featured\nStock: 900\nPrice: 3 coins each\nStock: 1\nSold: 9\nClick to manage");

        assertEquals(1, facts.terms().bundleSize());
        assertEquals(List.of(1L, 1L, 0L), List.of(facts.stock(), facts.purchases(), facts.rest()));
        assertEquals("9", facts.sold());
        assertFalse(facts.featured());
        assertTrue(facts("Price: 3 coins each\nStock: 1\nSold: 9\nFeatured").featured());
    }

    @Test
    void stockWithoutANumberIsUnknown() {
        ShopFacts facts = facts("Price: 3 coins each\nStock: Unlimited");

        assertEquals(List.of(-1L, -1L, 0L), List.of(facts.stock(), facts.purchases(), facts.rest()));
        assertEquals("", facts.sold());
        assertNull(facts("Click to view"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"20 coins|20|coins", "1,234,567.89 coins|1,234,567.89|coins", "3 gold bars|3|gold bars", "5 €|5|€",
            "$20.00|$20.00|''"})
    void priceIsSplitIntoANumberAndItsUnit(String price, String amount, String unit) {
        assertEquals(new ShopFacts.Money(amount, unit), ShopFacts.Money.of(price));
    }

    private int colorAt(int x, int y) {
        return canvas.fills.reversed().stream().filter(fill -> fill.area().contains(x, y)).mapToInt(ViewCanvas.Fill::color).findFirst().orElse(0);
    }

    private static float turn(ViewCanvas.Vertex a, ViewCanvas.Vertex b, ViewCanvas.Vertex c) {
        return (b.x() - a.x()) * (c.y() - a.y()) - (b.y() - a.y()) * (c.x() - a.x());
    }

    private static ItemStack steak(int count) {
        return new ItemStack(Items.COOKED_BEEF, count);
    }

    private static ShopFacts facts(String lore) {
        return ShopFacts.of(new MenuEntry(4, "§eSteak ", lore, MenuKind.Role.CARD));
    }
}
