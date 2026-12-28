package com.senne.betterui;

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
import java.util.function.Function;
import java.util.stream.IntStream;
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

class AdminShopsViewTest {
    private static final Rect LARGE = ModalShell.of(960, 540).content();
    private static final int CRATE_WOOD = 0xFF86643B;
    private static final int PREVIOUS = 45;
    private static final int BACK = 49;
    private static final int CREATE = 51;
    private static final int NEXT = 53;
    private static final List<Font> FONTS = List.of(ViewCanvas.FONT, font(5), font(7));

    private final AdminShopsView view = new AdminShopsView();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theDirectoryShowsTheSketch() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Admin shops", "Admins only", "Create admin shop",
                "You type a name first", "Building Supplies", "26 listings", "Event Shop", "Empty, nothing for sale", "Nether Market",
                "Server Shop", "Starter Shop", "1 listing", "Back", "One crate is one listing")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(5, canvas.texts.stream().filter(text -> text.value().equals("Manage")).count());
        assertEquals(UiPalette.ORANGE, canvas.color("Empty, nothing for sale"));
        assertEquals(6, canvas.stacks.size());
        assertEquals(1, layout.pages());
        assertNull(layout.pager());
        assertEquals(2, canvas.text("Admin shops").scale());
        assertEquals(PageFrame.of(LARGE).back(), box(layout, BACK));
        assertEquals(CREATE, layout.cells().getFirst().slot(), "The new shop stands first");
        assertEquals(box(layout, CREATE).y(), box(layout, 1).y());
        assertTrue(box(layout, CREATE).bottom() < box(layout, 2).y());
    }

    @Test
    void everyListingIsACrateAndTheRestIsANumber() {
        for (int listings : new int[]{0, 1, 26, 45}) {
            assertEquals(listings, crates(listings));
        }
        assertEquals(43, crates(60));
        assertTrue(draw(-1).shows("+17"));
        assertTrue(draw(-1).shows("60 listings"));
    }

    @Test
    void aClickSendsTheSlotThatThePlayerSees() {
        view.arrange(LARGE, sketch(), "", 0);
        for (int slot : new int[]{0, 1, 2, 3, 4, BACK, CREATE}) {
            for (int button : new int[]{0, 1}) {
                assertEquals(slot, view.press(slot, button, false));
                assertEquals(button, view.sentButton(slot, button));
                assertEquals(-1, view.press(slot, button, true));
            }
        }
        for (int slot : new int[]{-1, 5, 44, PREVIOUS, NEXT, MenuView.FIRST_VIRTUAL}) {
            assertEquals(-1, view.press(slot, 0, false));
        }
    }

    @Test
    void nothingIsSentWhileANewShopIsMade() {
        List<MenuEntry> entries = processing();
        entries.add(control(NEXT));
        assertTrue(AdminShopsView.supports(entries));
        assertNotNull(view.arrange(LARGE, entries, "", 0).pager());
        for (int slot : new int[]{0, 4, BACK, CREATE, NEXT}) {
            assertEquals(-1, view.press(slot, 0, false));
        }
        assertEquals(-1, view.serverPage(true));
        ViewCanvas canvas = draw(CREATE);
        assertTrue(canvas.shows("Processing..."));
        assertFalse(canvas.shows("Create admin shop"));
        assertEquals(UiPalette.DISABLED, canvas.color("Manage"));
        assertEquals(UiPalette.DISABLED, canvas.color("Back"));
        assertEquals(List.of("Processing..."), describe(CREATE));
        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(CREATE, view.press(CREATE, 0, false));
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270", "320, 240"})
    void everyShopIsReachedInOrderBeforeTheNextServerPage(int width, int height) {
        Rect area = ModalShell.of(width, height).content();
        List<MenuEntry> entries = full();
        List<Integer> reached = new ArrayList<>();
        int pages = view.arrange(area, entries, "", 0).pages();
        for (int page = 0; page < pages; page++) {
            MenuLayout layout = view.arrange(area, entries, "", page);
            List<Integer> slots = layout.cells().stream().map(Cell::slot).toList();
            assertFalse(slots.contains(PREVIOUS) || slots.contains(NEXT), "The menu draws the arrows");
            assertEquals(PageFrame.of(area).pager(), layout.pager());
            assertEquals(page == 0, slots.contains(CREATE));
            assertTrue(slots.contains(BACK));
            List<Rect> places = new ArrayList<>(slots.stream().map(slot -> box(layout, slot)).toList());
            places.add(layout.pager());
            assertApart(area, places);
            slots.stream().filter(slot -> slot < 45).forEach(reached::add);
        }
        assertEquals(IntStream.range(0, 45).boxed().toList(), reached);
        assertEquals(pages - 1, view.arrange(area, entries, "", 99).page());
        assertEquals(NEXT, view.press(view.serverPage(true), 0, false));
        assertEquals(PREVIOUS, view.press(view.serverPage(false), 0, false));
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270", "320, 240"})
    void nothingIsCutOffInAnyFont(int width, int height) {
        Rect area = ModalShell.of(width, height).content();
        for (List<MenuEntry> entries : List.of(sketch(), full(), processing(), List.of(control(BACK), control(CREATE)))) {
            for (Font font : FONTS) {
                for (int page = 0; page < Math.min(2, view.arrange(area, entries, "", 0).pages()); page++) {
                    view.arrange(area, entries, "", page);
                    for (int pointed : new int[]{-1, 0, CREATE}) {
                        ViewCanvas canvas = draw(pointed, font);
                        canvas.assertInside(area);
                        canvas.assertTextsApart();
                        assertTrue(canvas.shows("Admin shops"), canvas.joined());
                    }
                }
            }
        }
    }

    @Test
    void onlyTheShopUnderThePointerIsLitUp() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        for (int slot : new int[]{2, 3}) {
            Rect box = box(layout, slot);
            Rect edge = new Rect(box.x() + 1, box.y(), box.width() - 2, 1);
            assertEquals(slot == 3, draw(3).fills(edge, UiPalette.CYAN));
            assertFalse(draw(-1).fills(edge, UiPalette.CYAN));
        }
    }

    @Test
    void theNarratorSaysWhatAShopSells() {
        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(List.of("Building Supplies", "26 listings", "Manage this shop"), describe(0));
        assertEquals(List.of("Event Shop", "Empty, nothing for sale", "Manage this shop"), describe(1));
        assertEquals(List.of("Create admin shop", "You type a name first"), describe(CREATE));
        assertEquals(List.of(), describe(BACK));
    }

    @Test
    void withoutShopsThereIsStillTheButtonForANewOne() {
        List<MenuEntry> entries = List.of(control(BACK), control(CREATE));
        assertTrue(AdminShopsView.supports(entries));
        view.arrange(LARGE, entries, "", 0);
        assertTrue(draw(-1).shows("No admin shops yet"));
        assertFalse(draw(-1).shows("One crate is one listing"));
        assertEquals(CREATE, view.press(CREATE, 0, false));
    }

    @Test
    void onlyTheMenuOfTheServerIsSupported() {
        assertTrue(AdminShopsView.supports(sketch()));
        assertTrue(AdminShopsView.supports(full()));
        assertFalse(AdminShopsView.supports(List.of()));
        assertFalse(AdminShopsView.supports(List.of(entry(27, "Economy unavailable", ""))));
        assertFalse(AdminShopsView.supports(List.of(shop(0, "Spawn", 3), control(BACK))), "Without its button a new shop is lost");
        for (String lore : List.of("", "Listings: 3", "Click to manage", "Listings: many\nClick to manage", "Listings: 3\nClick to edit",
                "Listings: 3\nClosed\nClick to manage")) {
            List<MenuEntry> entries = sketch();
            entries.set(1, entry(1, "Event Shop", lore));
            assertFalse(AdminShopsView.supports(entries), lore);
        }
        for (MenuEntry unknown : List.of(entry(47, "Add listing", ""), entry(NEXT, "Close", ""))) {
            List<MenuEntry> entries = sketch();
            entries.add(unknown);
            assertFalse(AdminShopsView.supports(entries), unknown.name());
        }
    }

    private long crates(int listings) {
        MenuLayout layout = view.arrange(LARGE, List.of(shop(0, "Spawn", listings), control(BACK), control(CREATE)), "", 0);
        Rect stall = box(layout, 0);
        return draw(-1).fills.stream().filter(fill -> fill.color() == CRATE_WOOD && fill.area().height() == 8
                && fill.area().intersect(stall).equals(fill.area())).count();
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> ItemStack.EMPTY);
    }

    private ViewCanvas draw(int pointed) {
        return draw(pointed, ViewCanvas.FONT);
    }

    private ViewCanvas draw(int pointed, Font font) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(Items.NETHER_STAR), pointed);
        return canvas;
    }

    private static List<MenuEntry> sketch() {
        return new ArrayList<>(List.of(shop(0, "Building Supplies", 26), shop(1, "Event Shop", 0), shop(2, "Nether Market", 12),
                shop(3, "Server Shop", 34), shop(4, "Starter Shop", 1), control(BACK), control(CREATE)));
    }

    private static List<MenuEntry> processing() {
        List<MenuEntry> entries = sketch();
        entries.set(entries.size() - 1, entry(CREATE, "Processing...", ""));
        return entries;
    }

    private static List<MenuEntry> full() {
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < 45; slot++) {
            entries.add(shop(slot, "The Grand Emporium of Everything " + slot, 37L * slot));
        }
        entries.addAll(List.of(control(PREVIOUS), control(BACK), control(CREATE), control(NEXT)));
        return entries;
    }

    private static MenuEntry shop(int slot, String name, long listings) {
        return entry(slot, name, "Listings: " + listings + "\nClick to manage");
    }

    private static MenuEntry control(int slot) {
        return entry(slot, switch (slot) {
            case PREVIOUS -> "Previous page";
            case BACK -> "Back";
            case CREATE -> "Create admin shop";
            default -> "Next page";
        }, "");
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role(AdminShopsView.TITLE, 6, slot));
    }

    private static Rect box(MenuLayout layout, int slot) {
        Cell cell = layout.cells().stream().filter(placed -> placed.slot() == slot).findFirst().orElseThrow();
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static void assertApart(Rect area, List<Rect> rects) {
        for (int i = 0; i < rects.size(); i++) {
            Rect rect = rects.get(i);
            assertTrue(rect.width() >= 16 && rect.height() >= 16, rect + " is too small");
            assertEquals(rect, rect.intersect(area), "Outside the area");
            for (Rect other : rects.subList(i + 1, rects.size())) {
                Rect overlap = rect.intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, rect + " covers " + other);
            }
        }
    }

    private static Font font(float advance) {
        return ViewCanvas.font(new Glyphs(advance));
    }

    private static final class Glyphs extends FontSet {
        private final float advance;

        private Glyphs(float advance) {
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
