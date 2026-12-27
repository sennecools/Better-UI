package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ManageLayoutTest {
    private static final int LETTER = 6;
    private static final int LINE = 9;
    private static final int DOT = 10;
    private static final int ICON = 12;

    @Test
    void theLargestMenuFollowsTheSketch() {
        ManageLayout layout = ManageLayout.of(new Rect(0, 0, 660, 350), 0);
        assertEquals(new Rect(0, 16, 176, 306), layout.buyer().panel());
        assertEquals(80, layout.buyer().item().width());
        assertEquals(new Rect(186, 16, 474, 104), layout.deal().panel());
        assertEquals(new Rect(198, 54, 200, 54), layout.deal().gets().box());
        assertEquals(new Rect(448, 54, 200, 54), layout.deal().pays().box());
        assertEquals(new Rect(186, 128, 474, 194), layout.stock().panel());
        assertEquals(new Rect(199, 178, 162, 54), layout.stock().shop().grid());
        assertEquals(new Rect(485, 178, 162, 76), layout.stock().own().grid());
        assertEquals(new Rect(0, 332, 90, 18), layout.back());
        assertEquals(new Rect(550, 332, 110, 18), layout.remove());
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 1, 18", "551, 271, 1, 14", "524, 238, 1, 14", "524, 172, 2, 14", "364, 172, 2, 14", "325, 150, 2, 0",
            "244, 150, 2, 0", "228, 130, 2, 0", "244, 120, 2, 0"})
    void everySizeShowsTheLargestSlotsThatFit(int width, int height, int pages, int slotSize) {
        ManageLayout layout = ManageLayout.of(new Rect(0, 0, width, height), pages - 1);
        assertEquals(pages, layout.pages());
        assertEquals(slotSize, layout.stock().slotSize());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "484, 234", "524, 172", "440, 350", "364, 172", "325, 150", "244, 150", "228, 130",
            "244, 120"})
    void everyActionIsReachableAndEveryLabelHasRoom(int width, int height) {
        List<ManageLayout> pages = pages(new Rect(37, 21, width, height));
        assertEquals(1, pages.stream().filter(page -> page.deal() != null && page.buyer() != null && page.feature() != null).count());
        assertEquals(1, pages.stream().filter(page -> page.stock() != null).count());
        for (ManageLayout page : pages) {
            holds("Back", ICON, page.back());
            holds("Remove", ICON, page.remove());
            if (page.deal() != null) {
                for (ManageLayout.Box box : List.of(page.deal().gets(), page.deal().pays())) {
                    holds("A buyer gets", 0, box.caption());
                    holds("20 coins", 0, box.value());
                }
                holds("Put on top for a day", 0, page.feature().title());
                holds("500 coins", ICON, page.feature().price());
                holds("Sold out", DOT, page.buyer().status());
                holds("0 sold", 0, page.buyer().sold());
            }
            if (page.stock() != null) {
                assertEquals(5, page.stock().amounts().size());
                page.stock().amounts().forEach(amount -> holds("Type", 0, amount));
                holds("Take out", ICON, page.stock().take());
                holds("Add...", ICON, page.stock().add());
                holds("In your shop", 0, page.stock().shop().title());
                holds("64 items", 0, page.stock().shop().count());
                holds("Only 5 in stock", 0, page.stock().takeReason());
                holds(height >= 130 ? "Go back and open this again" : "You have none", 0, page.stock().addReason());
                holds("Goes to your inbox", ICON, page.stock().letter());
            }
        }
    }

    @Test
    void everySizeInBetweenStaysInsideWithoutOverlap() {
        for (int width = 228; width <= 700; width += 4) {
            for (int height = 120; height <= 380; height += 3) {
                Rect area = new Rect(37, 21, width, height);
                for (ManageLayout page : pages(area)) {
                    check(area, page);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 0", "524, 238, 0", "364, 172, 1"})
    void theSlotsFillTheirGridsAndTheHotbarSitsLower(int width, int height, int page) {
        ManageLayout.Stock stock = ManageLayout.of(new Rect(37, 21, width, height), page).stock();
        List<Rect> shop = IntStream.range(0, ManageLayout.Stock.SHOP_SLOTS).mapToObj(stock::shopSlot).toList();
        List<Rect> own = IntStream.range(0, ManageLayout.Stock.OWN_SLOTS).mapToObj(stock::ownSlot).toList();
        assertApart(stock.shop().grid(), shop);
        assertApart(stock.own().grid(), own);
        assertEquals(stock.shop().grid().bottom(), shop.getLast().bottom());
        assertEquals(stock.own().grid().bottom(), own.getLast().bottom());
        assertEquals(stock.own().grid().right(), own.getLast().right());
        assertTrue(own.get(27).y() > own.get(18).bottom());
    }

    @Test
    void thePagerFitsBetweenTheButtonsAndThePageStaysInRange() {
        Rect area = new Rect(37, 21, 228, 130);
        assertEquals(ManageLayout.of(area, 0), ManageLayout.of(area, -3));
        assertEquals(ManageLayout.of(area, 1), ManageLayout.of(area, 9));
        assertEquals(1, ManageLayout.of(area, 9).page());
        for (ManageLayout page : pages(area)) {
            assertNotNull(page.pager());
            assertTrue(page.pager().width() >= 90);
            assertEquals(FlatButton.HEIGHT, page.pager().height());
        }
        ManageLayout whole = ManageLayout.of(new Rect(37, 21, 524, 238), 4);
        assertEquals(0, whole.page());
        assertNull(whole.pager());
    }

    private static List<ManageLayout> pages(Rect area) {
        return IntStream.range(0, ManageLayout.of(area, 0).pages()).mapToObj(page -> ManageLayout.of(area, page)).toList();
    }

    private static void check(Rect area, ManageLayout page) {
        List<Rect> parts = new ArrayList<>(List.of(page.title(), page.back(), page.remove()));
        List<Rect> buttons = new ArrayList<>(List.of(page.back(), page.remove()));
        if (page.pager() != null) {
            parts.add(page.pager());
        }
        if (page.deal() != null) {
            ManageLayout.Buyer buyer = page.buyer();
            ManageLayout.Deal deal = page.deal();
            ManageLayout.Feature feature = page.feature();
            List<Rect> seen = List.of(buyer.head(), buyer.picture(), buyer.name(), buyer.price(), buyer.each(), buyer.divider(),
                    buyer.status(), buyer.sold());
            assertApart(buyer.panel(), seen);
            assertApart(buyer.picture(), List.of(buyer.item()));
            assertApart(buyer.picture(), List.of(buyer.count()));
            assertApart(deal.panel(), List.of(deal.title(), deal.hint(), deal.gets().caption(), deal.pays().caption(), deal.gets().box(),
                    deal.pays().box(), deal.arrow()));
            for (ManageLayout.Box box : List.of(deal.gets(), deal.pays())) {
                assertApart(box.box(), List.of(box.pile(), box.value(), box.pen()));
                buttons.add(box.box());
            }
            assertApart(feature.box(), List.of(feature.star(), feature.title(), feature.price()));
            buttons.add(feature.box());
            parts.addAll(seen);
            parts.addAll(List.of(deal.panel(), feature.box()));
        }
        if (page.stock() != null) {
            ManageLayout.Stock stock = page.stock();
            List<Rect> controls = Stream.concat(stock.amounts().stream(), Stream.of(stock.take(), stock.add())).toList();
            List<Rect> inside = new ArrayList<>(controls);
            for (ManageLayout.Side side : List.of(stock.shop(), stock.own())) {
                inside.addAll(List.of(side.icon(), side.title(), side.count(), side.grid()));
            }
            inside.addAll(List.of(stock.title(), stock.amountLabel(), stock.pieces(), stock.left(), stock.takeReason(), stock.addReason(),
                    stock.letter()));
            assertApart(stock.panel(), inside);
            buttons.addAll(controls);
            parts.add(stock.panel());
        }
        assertApart(area, parts);
        for (Rect button : buttons) {
            assertTrue(button.width() >= 16 && button.height() >= 16, () -> area + ": too small " + button);
        }
    }

    private static void assertApart(Rect area, List<Rect> parts) {
        List<Rect> shown = parts.stream().filter(part -> part.width() > 0 && part.height() > 0).toList();
        for (int i = 0; i < shown.size(); i++) {
            Rect part = shown.get(i);
            assertEquals(part, part.intersect(area), () -> "Outside " + area);
            for (Rect other : shown.subList(i + 1, shown.size())) {
                Rect both = part.intersect(other);
                assertTrue(both.width() == 0 || both.height() == 0, () -> area + ": " + part + " overlaps " + other);
            }
        }
    }

    private static void holds(String text, int before, Rect room) {
        int lines = 1;
        int x = before;
        for (String word : text.split(" ")) {
            int width = word.length() * LETTER;
            assertTrue(before + width <= room.width(), () -> word + " is wider than " + room);
            if (x > before && x + LETTER + width > room.width()) {
                lines++;
                x = before;
            }
            x += (x > before ? LETTER : 0) + width;
        }
        int needed = (lines - 1) * LINE + ManageLayout.GLYPH;
        assertTrue(needed <= room.height(), () -> text + " needs " + needed + " px of height in " + room);
    }
}
