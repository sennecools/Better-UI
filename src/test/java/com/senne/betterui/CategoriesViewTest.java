package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CategoriesViewTest {
    private static final Rect LARGE = new Rect(150, 95, 660, 350);
    private static final Rect SMALL = new Rect(38, 60, 244, 150);
    private static final List<String> NAMES = List.of("Building", "Nature", "Redstone", "Tools", "Combat", "Food", "Brewing", "Enchanting",
            "Ingredients", "Misc");

    private final CategoriesView view = new CategoriesView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void everyCategoryStandsOnAShelfWithItsName() {
        ViewCanvas canvas = show(LARGE, NAMES);
        for (String name : NAMES) {
            assertTrue(canvas.shows(name), "Missing: " + name + " in: " + canvas.joined());
        }
        assertTrue(canvas.shows("Choose a category") && canvas.shows("All categories") && canvas.shows("Back"), canvas.joined());
        for (var item : List.of(Items.BARREL, Items.BRICKS, Items.GRASS_BLOCK, Items.PISTON, Items.IRON_PICKAXE, Items.IRON_SWORD,
                Items.GOLDEN_APPLE, Items.BREWING_STAND, Items.EXPERIENCE_BOTTLE, Items.GOLD_INGOT, Items.PAINTING)) {
            assertTrue(canvas.stacks.stream().anyMatch(stack -> stack.stack().is(item)), "Missing: " + item);
        }
    }

    @Test
    void thePictureOfACategoryStaysInItsOwnPlace() {
        List<Cell> cells = view.arrange(LARGE, menu(NAMES), "", 0).cells();
        ViewCanvas canvas = draw(ViewCanvas.FONT, -1);
        for (ViewCanvas.Stack stack : canvas.stacks) {
            assertEquals(1, cells.stream().filter(cell -> rect(cell).intersect(stack.area()).equals(stack.area())).count(), stack.toString());
        }
    }

    @Test
    void theMenuNeverPromisesWhatOnlyTheMarketplaceDoes() {
        ViewCanvas canvas = show(LARGE, NAMES);
        assertFalse(canvas.joined().contains("Browse") || canvas.joined().contains("looking for"), canvas.joined());
        assertTrue(canvas.shows("Market: every item") && canvas.shows("Listing: stays the same"), canvas.joined());
        assertEquals(List.of("All categories", "In the marketplace this shows every item", "In a listing the category stays the same"),
                view.describe(0, slot -> ItemStack.EMPTY));
        for (int slot : List.of(1, 10, 22)) {
            assertEquals(List.of(), view.describe(slot, id -> ItemStack.EMPTY), "the name of the server says it all");
        }
    }

    @Test
    void aPlainClickGoesToTheSlotOfTheServer() {
        for (Rect area : List.of(LARGE, SMALL)) {
            view.arrange(area, menu(NAMES), "", 0);
            for (int slot : IntStream.concat(IntStream.rangeClosed(0, 10), IntStream.of(22)).toArray()) {
                assertEquals(slot, view.press(slot, 0, false));
                assertEquals(slot, view.press(slot, 1, false));
                assertEquals(-1, view.press(slot, 0, true));
            }
            for (int slot : List.of(-1, 11, 13, 21, 26, MenuView.FIRST_VIRTUAL)) {
                assertEquals(-1, view.press(slot, 0, false));
            }
        }
    }

    @Test
    void unknownCategoryShowsTheItemOfTheServer() {
        for (Rect area : List.of(LARGE, SMALL)) {
            ViewCanvas canvas = show(area, List.of("Building", "Magic"));
            assertTrue(canvas.shows("Magic"), canvas.joined());
            assertTrue(canvas.stacks.stream().anyMatch(stack -> stack.stack().is(Items.NETHER_STAR)));
        }
    }

    @Test
    void otherMenusKeepTheOrdinaryLayout() {
        assertTrue(CategoriesView.supports(menu(NAMES)));
        assertTrue(CategoriesView.supports(menu(List.of("Building"))));
        List<MenuEntry> gap = new ArrayList<>(menu(NAMES));
        gap.remove(4);
        List<MenuEntry> extra = new ArrayList<>(menu(NAMES));
        extra.add(entry(26, "Something new"));
        List<MenuEntry> noBack = menu(NAMES).stream().filter(entry -> entry.slot() != 22).toList();
        List<MenuEntry> firstUnknown = Stream.concat(Stream.of(entry(0, "Food")), menu(NAMES).stream().skip(1)).toList();
        List<MenuEntry> tooMany = menu(IntStream.range(0, 11).mapToObj(i -> "Kind " + i).toList());
        for (List<MenuEntry> entries : List.of(List.<MenuEntry>of(), menu(List.of()), gap, extra, noBack, firstUnknown, tooMany,
                List.of(entry(22, "Back")), List.of(entry(0, "Food")))) {
            assertFalse(CategoriesView.supports(entries), entries.toString());
            assertEquals(List.of(), view.arrange(LARGE, entries, "", 0).cells());
            assertEquals(-1, view.press(0, 0, false));
            assertEquals(List.of(), view.describe(0, slot -> ItemStack.EMPTY));
            assertDoesNotThrow(() -> draw(ViewCanvas.FONT, -1));
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "480, 200", "479, 200", "364, 172", "325, 150", "300, 140", "244, 150", "228, 130"})
    void everythingFitsWithoutOverlapInBothFonts(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (int advance : new int[]{5, 6}) {
            Font font = ViewCanvas.font(new Glyphs(advance));
            for (List<String> names : List.of(NAMES, NAMES.subList(0, 1), NAMES.subList(0, 6),
                    List.of("Magic", "Equipment of the Ancient City and the Deep Dark"))) {
                List<Cell> cells = view.arrange(area, menu(names), "", 0).cells();
                assertEquals(names.size() + 2, cells.size());
                assertApart(area, cells);
                for (int pointed : new int[]{-1, 0, 1, 22}) {
                    ViewCanvas canvas = draw(font, pointed);
                    canvas.assertInside(area);
                    canvas.assertTextsApart();
                    assertEquals(names.size() + 1, canvas.stacks.stream().map(stack -> cells.stream()
                            .filter(cell -> rect(cell).intersect(stack.area()).equals(stack.area())).findFirst()
                            .orElseThrow(() -> new AssertionError(stack + " is in no place")).slot()).distinct().count(), "a choice has no picture");
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"551, 271", "480, 200", "364, 172", "325, 150", "244, 150"})
    void noNameIsCutOff(int width, int height) {
        ViewCanvas canvas = show(new Rect(37, 21, width, height), NAMES);
        for (String name : NAMES) {
            assertTrue(canvas.shows(name), "Missing: " + name + " in: " + canvas.joined());
        }
        assertTrue(canvas.texts.stream().allMatch(text -> text.scale() >= 1), canvas.texts.toString());
        List<Cell> cells = view.arrange(new Rect(37, 21, width, height), menu(NAMES), "", 0).cells();
        assertEquals(PageFrame.of(new Rect(37, 21, width, height)).back(), rect(cells.getLast()));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 120})
    void tinyAreasAreHarmless(int size) {
        assertDoesNotThrow(() -> show(new Rect(0, 0, size, size), NAMES));
    }

    private ViewCanvas show(Rect area, List<String> names) {
        assertTrue(CategoriesView.supports(menu(names)));
        view.arrange(area, menu(names), "", 0);
        return draw(ViewCanvas.FONT, -1);
    }

    private ViewCanvas draw(Font font, int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(Items.NETHER_STAR), pointed);
        return canvas;
    }

    // In the order of the slots, as the menu gives them.
    private static List<MenuEntry> menu(List<String> names) {
        List<MenuEntry> entries = new ArrayList<>(List.of(entry(0, "All categories")));
        for (String name : names) {
            entries.add(entry(entries.size(), name));
        }
        entries.add(entry(22, "Back"));
        return entries;
    }

    private static MenuEntry entry(int slot, String name) {
        return new MenuEntry(slot, name, "", MenuKind.SHOP.role(CategoriesView.TITLE, 3, slot));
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
