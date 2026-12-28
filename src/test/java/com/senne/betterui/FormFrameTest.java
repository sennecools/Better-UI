package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FormFrameTest {
    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    // The content of windows of 960x540, 667x393 and 640x360, and the smallest that holds the inventory.
    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "500, 230"})
    void everyPartHasItsOwnPlace(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        FormFrame frame = FormFrame.of(area);
        List<Rect> parts = List.of(frame.category(), frame.side(), frame.terms(), frame.note(), frame.main(), frame.page().back(), frame.second());
        for (int i = 0; i < parts.size(); i++) {
            assertEquals(parts.get(i), parts.get(i).intersect(area));
            for (Rect other : parts.subList(i + 1, parts.size())) {
                Rect overlap = parts.get(i).intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, parts.get(i) + " covers " + other);
            }
        }
        for (Rect inside : List.of(frame.inventory(), frame.hint(), frame.below())) {
            assertEquals(inside, inside.intersect(frame.side()));
        }
        assertTrue(frame.hint().y() >= frame.inventory().bottom() && frame.below().y() >= frame.hint().bottom());
        assertEquals(frame.page().back().bottom(), frame.main().bottom());
        assertEquals(frame.side().right(), frame.second().right());
    }

    @Test
    void theThreeFormsShareTheirPlaces() {
        for (Rect area : List.of(new Rect(150, 110, 660, 350), new Rect(58, 76, 551, 271))) {
            FormFrame frame = FormFrame.of(area);
            assertPlaces(frame, new SellView(), area, 40, 45, 49, entries(4, 13, 22, 31, 40, 45, 49));
            assertPlaces(frame, new AdminListingView(), area, 31, 36, 40, entries(4, 19, 21, 22, 23, 25, 31, 36, 40, 44));
            assertPlaces(frame, new OrderCreateView(), area, 24, 27, 31, List.of(entry(4, "Oak Log"), entry(14, "Quantity: 1"),
                    entry(20, "Price per item: not set"), entry(24, "Category: Building"), entry(27, "Back"), entry(31, "Choose an item and price")));
        }
    }

    @Test
    void aSmallWindowLeavesTheInventoryToTheMenu() {
        for (Rect area : List.of(new Rect(0, 0, 499, 350), new Rect(0, 0, 660, 229), new Rect(0, 0, 364, 172))) {
            for (MenuView view : List.of(new SellView(), new OrderCreateView(), new AdminListingView())) {
                assertFalse(view.holdsInventory(area));
                view.arrange(area, List.of(), "", 0);
                assertNull(view.inventory());
            }
        }
    }

    private static void assertPlaces(FormFrame frame, MenuView view, Rect area, int category, int back, int main, List<MenuEntry> entries) {
        assertTrue(view.holdsInventory(area));
        MenuLayout layout = view.arrange(area, entries, "", 0);
        assertEquals(frame.inventory(), view.inventory());
        assertEquals(frame.category(), place(layout, category));
        assertEquals(frame.page().back(), place(layout, back));
        assertEquals(frame.main(), place(layout, main));
    }

    private static Rect place(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst()
                .map(cell -> new Rect(cell.x(), cell.y(), cell.width(), cell.height())).orElseThrow();
    }

    private static List<MenuEntry> entries(int... slots) {
        return IntStream.of(slots).mapToObj(slot -> entry(slot, "Item: 1")).toList();
    }

    private static MenuEntry entry(int slot, String name) {
        return new MenuEntry(slot, name, "", MenuKind.Role.CARD);
    }
}
