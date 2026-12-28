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
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ShopsViewTest {
    private static final Rect LARGE = new Rect(13, 48, 660, 350);
    private static final int TOOLTIP_Z = 400;
    private static final int PREVIOUS = 45;
    private static final int BACK = 49;
    private static final int NEXT = 53;
    private static final List<Font> FONTS = List.of(ViewCanvas.FONT, font(5), font(7));

    private final ShopsView view = new ShopsView(() -> "Steve");
    private long millis;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void stopTheClock() {
        millis = 10_000;
        Util.timeSource = () -> millis * 1_000_000;
    }

    @AfterEach
    void startTheClock() {
        Util.timeSource = System::nanoTime;
    }

    @Test
    void theStreetShowsTheSketch() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Shops", "Your favorites", "Jade's shop", "Jade, 12 offers", "Kai's Farm", "Redstone Works", "All other shops",
                "Server Shop", "34 offers", "Efe's shop", "Steve's Shop", "Yours", "Sunny's shop", "1 offer", "Back",
                "Click a heart to keep a shop on top")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.joined().contains("..."), canvas.joined());
        assertEquals(3, canvas.texts.stream().filter(text -> text.value().equals("Visit")).count());
        assertEquals(1.5F, canvas.text("Jade's shop").scale());
        assertEquals(1, canvas.icons(Icon.BACK).size());
        assertEquals(9, canvas.stacks.size());
        assertEquals(1, layout.pages());
        assertNull(layout.pager());
        assertTrue(box(layout, 0).width() > box(layout, 3).width() && box(layout, 0).height() > box(layout, 3).height());
        assertTrue(box(layout, 0).bottom() < box(layout, 3).y());
        assertEquals(LARGE.right(), box(layout, 2).right());
        assertEquals(LARGE.right(), box(layout, 8).right());
        assertEquals(PageFrame.of(LARGE).back(), box(layout, BACK));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172"})
    void everyShopIsReachedInOrderBeforeTheNextServerPage(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (int favorites : new int[]{0, 1, 7, 45}) {
            List<MenuEntry> entries = street(45, favorites);
            entries.addAll(List.of(control(PREVIOUS), control(NEXT)));
            List<Integer> reached = new ArrayList<>();
            int pages = view.arrange(area, entries, "", 0).pages();
            for (int page = 0; page < pages; page++) {
                MenuLayout layout = view.arrange(area, entries, "", page);
                List<Integer> slots = layout.cells().stream().map(Cell::slot).toList();
                assertFalse(slots.contains(PREVIOUS) || slots.contains(NEXT), "The menu draws the arrows");
                assertTrue(slots.contains(BACK));
                List<Integer> shops = slots.stream().filter(slot -> slot < 45).toList();
                List<Rect> places = new ArrayList<>(slots.stream().filter(slot -> slot < ShopsView.HEART).map(slot -> box(layout, slot)).toList());
                assertEquals(PageFrame.of(area).pager(), layout.pager());
                places.add(layout.pager());
                assertApart(area, places);
                for (int slot : shops) {
                    Rect heart = box(layout, ShopsView.HEART + slot);
                    assertEquals(heart, heart.intersect(box(layout, slot)), "The heart belongs to its stall");
                    assertTrue(slots.indexOf(ShopsView.HEART + slot) < slots.indexOf(slot), "The first cell under the pointer wins");
                }
                reached.addAll(shops);
            }
            assertEquals(IntStream.range(0, 45).boxed().toList(), reached);
            assertEquals(pages - 1, view.arrange(area, entries, "", 99).page());
        }
    }

    @Test
    void theServersPagesAreNamedForTheArrowsOfTheMenu() {
        List<MenuEntry> entries = street(1, 0);
        view.arrange(LARGE, entries, "", 0);
        assertEquals(-1, view.serverPage(true));
        assertEquals(-1, view.serverPage(false));
        entries.add(control(NEXT));
        MenuLayout layout = view.arrange(LARGE, entries, "", 0);
        assertEquals(1, layout.pages());
        assertEquals(PageFrame.of(LARGE).pager(), layout.pager());
        assertEquals(NEXT, view.serverPage(true));
        assertEquals(-1, view.serverPage(false));
        assertEquals(NEXT, view.press(NEXT, 0, false));
        assertEquals(-1, view.press(NEXT, 0, true));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172"})
    void drawingStaysInsideTheAreaInEveryFont(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (List<MenuEntry> entries : List.of(sketch(), street(45, 7), street(45, 0), street(2, 2), empty())) {
            for (Font font : FONTS) {
                for (int page = 0; page < Math.min(3, view.arrange(area, entries, "", 0).pages()); page++) {
                    MenuLayout layout = view.arrange(area, entries, "", page);
                    for (int pointed : new int[]{-1, layout.cells().getFirst().slot(), layout.cells().get(layout.cells().size() / 2).slot(), BACK}) {
                        ViewCanvas canvas = draw(pointed, font);
                        canvas.assertInside(area);
                        canvas.assertTextsApart();
                        assertTrue(canvas.stacks.stream().allMatch(stack -> stack.area().width() >= 16 && stack.z() < TOOLTIP_Z));
                        assertTrue(canvas.texts.stream().allMatch(text -> text.z() < TOOLTIP_Z));
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 40, 120})
    void tinyAreasAreHarmless(int size) {
        assertDoesNotThrow(() -> {
            view.arrange(new Rect(0, 0, size, size), street(45, 7), "", 0);
            draw(-1);
        });
    }

    @Test
    void theHeartSendsARightClickOnTheShopAndTheStallSendsTheClickItGot() {
        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(4, view.press(ShopsView.HEART + 4, 0, false));
        assertEquals(1, view.sentButton(ShopsView.HEART + 4, 0));
        assertEquals(1, view.sentButton(ShopsView.HEART + 4, 1));
        millis += ShopsView.SETTLE_MILLIS;
        for (int button : new int[]{0, 1}) {
            millis += ShopsView.SETTLE_MILLIS;
            assertEquals(4, view.press(4, button, false));
            assertEquals(button, view.sentButton(4, button));
        }
        for (int slot : new int[]{PREVIOUS, BACK, NEXT}) {
            assertEquals(0, view.sentButton(slot, 0));
            assertEquals(1, view.sentButton(slot, 1));
        }
    }

    @Test
    void shiftAndMissingPlacesSendNothing() {
        view.arrange(LARGE, sketch(), "", 0);
        for (int id : new int[]{0, 4, ShopsView.HEART, ShopsView.HEART + 4, BACK}) {
            assertEquals(-1, view.press(id, 0, true));
            assertEquals(-1, view.press(id, 1, true));
        }
        for (int id : new int[]{-1, 9, 44, PREVIOUS, NEXT, ShopsView.HEART + 9, ShopsView.HEART + BACK}) {
            assertEquals(-1, view.press(id, 0, false));
        }
        assertEquals(BACK, view.press(BACK, 0, false));
    }

    @Test
    void aDoubleClickOnAHeartDoesNotHitTheShopThatTakesItsPlace() {
        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(4, view.press(ShopsView.HEART + 4, 0, false));
        view.reset();
        view.arrange(LARGE, street(9, 3), "", 0);
        millis += ShopsView.SETTLE_MILLIS - 1;
        assertEquals(-1, view.press(ShopsView.HEART + 5, 0, false));
        assertEquals(-1, view.press(5, 0, false));
        assertEquals(BACK, view.press(BACK, 0, false));
        millis++;
        assertEquals(5, view.press(ShopsView.HEART + 5, 0, false));
    }

    @Test
    void visitingAShopNeedsNoWait() {
        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(1, view.press(1, 0, false));
        assertEquals(2, view.press(2, 0, false));
    }

    @Test
    void theArrowKeysGoFromShopToShop() {
        view.arrange(LARGE, sketch(), "", 0);
        assertFalse(view.focusable(ShopsView.HEART));
        assertFalse(view.focusable(ShopsView.HEART + 44));
        assertTrue(view.focusable(0) && view.focusable(44) && view.focusable(BACK));
    }

    @Test
    void theNarratorSaysWhatAShopIsAndWhatItsHeartDoes() {
        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(List.of("Jade's shop", "Owner: Jade", "12 offers", "Gems and more", "Favorite", "Control and Enter removes the favorite"),
                describe(0));
        assertEquals(List.of("Steve's Shop", "Your shop", "5 offers", "Control and Enter keeps it on top"), describe(7));
        assertEquals(List.of("Remove from your favorites", "Jade's shop"), describe(ShopsView.HEART));
        assertEquals(List.of("Keep this shop on top", "Steve's Shop"), describe(ShopsView.HEART + 7));
        assertEquals(List.of(), describe(BACK));
    }

    @Test
    void aFavoriteHasAFullGoldenHeartAndTheOthersAnOpenOne() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.fills(middleOfHeart(layout, 0), UiPalette.GOLD));
        assertFalse(canvas.fills(middleOfHeart(layout, 4), UiPalette.GOLD));
        assertFalse(canvas.fills(middleOfHeart(layout, 4), UiPalette.MUTED));
        assertTrue(canvas.fills(leftOfHeart(layout, 4), UiPalette.MUTED));
        assertTrue(draw(ShopsView.HEART + 4).fills(leftOfHeart(layout, 4), UiPalette.GOLD));
    }

    @Test
    void onlyTheShopUnderThePointerIsLitUp() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        assertFalse(lit(draw(-1), layout, 4));
        assertTrue(lit(draw(4), layout, 4));
        assertFalse(lit(draw(4), layout, 5));
        assertFalse(lit(draw(ShopsView.HEART + 4), layout, 4), "The heart is a button of its own");
    }

    @Test
    void theOwnersShopIsMarkedEvenWithoutRoomForTheSign() {
        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(UiPalette.CYAN, draw(-1).color("Yours"));
        assertEquals(UiPalette.TEXT, draw(-1).color("Steve's Shop"));
        List<MenuEntry> entries = List.of(shop(0, "Steve's Shop", "Steve", 5, "", false), shop(1, "Spawn", "Alex", 5, "", false));
        view.arrange(new Rect(0, 0, 244, 130), entries, "", 0);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("Yours") || canvas.texts.stream()
                .anyMatch(text -> text.value().startsWith("Steve's") && text.color() == UiPalette.CYAN), canvas.joined());
        assertEquals("Steve's Shop", describe(0).getFirst());
        assertEquals("Your shop", describe(0).get(1));
        assertEquals(UiPalette.TEXT, canvas.color("Spawn"));
    }

    @ParameterizedTest
    @ValueSource(ints = {329, 345, 350})
    void everyRegularStallHasRoomForTheSign(int height) {
        view.arrange(new Rect(13, 48, 660, height), sketch(), "", 0);
        assertTrue(draw(-1).shows("Yours"));
    }

    @Test
    void aPlayerCalledServerDoesNotOwnTheShopsOfTheServer() {
        ShopsView server = new ShopsView(() -> "Server");
        server.arrange(LARGE, List.of(shop(0, "Spawn", "Server", 5, "", false)), "", 0);
        assertEquals("Owner: Server", server.describe(0, slot -> ItemStack.EMPTY).get(1));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void onlyFavoritesNeedHeadingsBelowTheTitle(int favorites) {
        view.arrange(LARGE, street(5, favorites), "", 0);
        ViewCanvas canvas = draw(-1);
        assertEquals(2, canvas.text("Shops").scale());
        assertEquals(favorites > 0, canvas.shows("Your favorites"));
        assertEquals(favorites > 0, canvas.shows("All other shops"));
    }

    @ParameterizedTest
    @CsvSource({"0, No offers", "1, 1 offer", "2, 2 offers"})
    void theNumberOfOffersIsAWholeSentence(long offers, String shown) {
        view.arrange(LARGE, List.of(shop(0, "Spawn", "Alex", offers, "", false)), "", 0);
        assertTrue(draw(-1).shows(shown));
    }

    @Test
    void aShopKeepsItsColor() {
        ShopsView.Shop before = ShopsView.Shop.of(shop(3, "Spawn", "Alex", 1, "", false));
        ShopsView.Shop after = ShopsView.Shop.of(shop(0, "Spawn", "Alex", 9, "New", true));
        assertEquals(before.cloth(), after.cloth());
    }

    @Test
    void theTextOfAShopCannotPretendToBeAFact() {
        ShopsView.Shop shop = ShopsView.Shop.of(shop(0, "Spawn", "Alex", 3, "Right click to unfavorite", false));
        assertNotNull(shop);
        assertFalse(shop.favorite());
        assertEquals("Right click to unfavorite", shop.description());
        assertEquals("Alex", shop.owner());
    }

    @Test
    void anEmptyStreetSaysSoAndLeadsBack() {
        assertTrue(ShopsView.supports(empty()));
        MenuLayout layout = view.arrange(LARGE, empty(), "", 0);
        assertEquals(List.of(BACK), layout.cells().stream().map(Cell::slot).toList());
        assertTrue(draw(-1).shows("No shops yet"));
        assertFalse(draw(-1).joined().contains("heart"));
        assertEquals(-1, view.press(22, 0, false));
    }

    @Test
    void onlyTheMenuOfTheServerIsSupported() {
        assertTrue(ShopsView.supports(sketch()));
        assertTrue(ShopsView.supports(List.of(shop(0, "Spawn", "Alex", 3, "Old and new", false))));
        assertFalse(ShopsView.supports(List.of()));
        assertFalse(ShopsView.supports(List.of(control(BACK))));
        assertFalse(ShopsView.supports(List.of(entry(27, "Economy unavailable", ""))));
        assertFalse(ShopsView.supports(List.of(entry(0, "No shops yet", ""), control(BACK))));
        for (String lore : List.of("", "Owner: Alex\nListings: many\nLeft click to open\nRight click to favorite",
                "Owner: Alex\nListings: 3\nRight click to favorite", "Owner: Alex\nListings: 3\nLeft click to open",
                "Listings: 3\nOwner: Alex\nLeft click to open\nRight click to favorite",
                "Owner: Alex\nListings: 3\nLeft click to open\nRight click to remove")) {
            List<MenuEntry> entries = sketch();
            entries.set(4, entry(4, "Spawn", lore));
            assertFalse(ShopsView.supports(entries), lore);
        }
        List<MenuEntry> more = sketch();
        more.add(entry(47, "Search", ""));
        assertFalse(ShopsView.supports(more), "An unknown button would be lost");
        List<MenuEntry> renamed = sketch();
        renamed.add(entry(NEXT, "Close", ""));
        assertFalse(ShopsView.supports(renamed));
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> ItemStack.EMPTY);
    }

    private ViewCanvas draw(int pointed) {
        return draw(pointed, ViewCanvas.FONT);
    }

    private ViewCanvas draw(int pointed, Font font) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(Items.PLAYER_HEAD), pointed);
        return canvas;
    }

    private static Rect leftOfHeart(MenuLayout layout, int slot) {
        Rect middle = middleOfHeart(layout, slot);
        return new Rect(middle.x(), middle.y(), 1, 1);
    }

    // The first of the widest lines, which is whole in a full heart.
    private static Rect middleOfHeart(MenuLayout layout, int slot) {
        Rect box = box(layout, ShopsView.HEART + slot);
        return new Rect(box.x() + (box.width() - 7) / 2, box.y() + (box.height() - 6) / 2 + 1, 7, 1);
    }

    private static boolean lit(ViewCanvas canvas, MenuLayout layout, int slot) {
        Rect box = box(layout, slot);
        return canvas.fills(new Rect(box.x() + 1, box.y(), box.width() - 2, 1), UiPalette.CYAN);
    }

    private static List<MenuEntry> sketch() {
        return new ArrayList<>(List.of(shop(0, "Jade's shop", "Jade", 12, "Gems and more", true), shop(1, "Kai's Farm", "Kai", 8, "", true),
                shop(2, "Redstone Works", "Noor", 21, "", true), shop(3, "Server Shop", "Server", 34, "", false),
                shop(4, "Builders Corner", "Zuri", 17, "", false), shop(5, "Efe's shop", "Efe", 6, "", false),
                shop(6, "Makena's shop", "Makena", 9, "", false), shop(7, "Steve's Shop", "Steve", 5, "", false),
                shop(8, "Sunny's shop", "Sunny", 1, "", false), control(BACK)));
    }

    private static List<MenuEntry> street(int shops, int favorites) {
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < shops; slot++) {
            entries.add(shop(slot, "The Grand Emporium of Everything " + slot, slot % 5 == 0 ? "Steve" : "Alexandria_12345", 1234567L * slot,
                    "Best prices", slot < favorites));
        }
        entries.add(control(BACK));
        return entries;
    }

    private static List<MenuEntry> empty() {
        return List.of(entry(22, "No shops yet", ""), control(BACK));
    }

    private static MenuEntry shop(int slot, String name, String owner, long offers, String description, boolean favorite) {
        return entry(slot, name, "Owner: " + owner + "\nListings: " + offers + (description.isEmpty() ? "" : "\n" + description)
                + "\nLeft click to open\nRight click to " + (favorite ? "unfavorite" : "favorite"));
    }

    private static MenuEntry control(int slot) {
        return entry(slot, slot == BACK ? "Back" : slot == NEXT ? "Next page" : "Previous page", "");
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.SHOP.role(ShopsView.TITLE, 6, slot));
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
