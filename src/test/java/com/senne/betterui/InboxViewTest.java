package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.InboxView.Inbox;
import com.senne.betterui.InboxView.Parcel;
import com.senne.betterui.InboxView.Source;
import com.senne.betterui.InboxView.State;
import com.senne.betterui.MenuLayout.Cell;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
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
import org.junit.jupiter.params.provider.ValueSource;

class InboxViewTest {
    private static final Rect LARGE = new Rect(13, 48, 660, 350);
    private static final Instant NOW = Instant.parse("2026-12-28T12:00:30Z");
    private static final Font MODERN = ViewCanvas.font(new Glyphs());
    private static final String ENCHANTED = "Unbreaking III\nClick to claim\nQuantity: 9\n";

    private boolean full;
    private final InboxView view = new InboxView(Clock.fixed(NOW, ZoneOffset.UTC), () -> full);

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theInboxShowsTheSketch() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);

        for (String text : List.of("Inbox", "8 waiting", "Claim all", "Bought", "From buy orders", "Back from your shop", "Diamond", "x16", "5 min ago",
                "Redstone Lamp", "2 hours ago", "Name Tag", "Yesterday", "Oak Log", "x64", "20 min ago", "Blaze Rod", "x8", "3 hours ago", "Steak", "x32",
                "1 hour ago", "Ender Pearl", "Golden Carrot", "2 days ago", "Market", "Refresh")) {
            assertTrue(canvas.shows(text), () -> "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.joined().contains("..."), canvas.joined());
        assertFalse(canvas.shows("x1"));
        assertEquals(8, canvas.texts.stream().filter(text -> text.value().equals("Claim")).count());
        assertEquals(2, canvas.text("Inbox").scale());
        PageFrame frame = PageFrame.of(LARGE);
        assertEquals(frame.back(), rect(layout, InboxView.MARKET));
        assertEquals(frame.after(frame.back(), 72), rect(layout, InboxView.REFRESH));
        assertEquals(LARGE.right(), rect(layout, InboxView.CLAIM_ALL).right());
        assertEquals(20, rect(layout, InboxView.CLAIM_ALL).height());
        assertEquals(1, layout.pages());
        assertNull(layout.pager());
        assertEquals(List.of(0, 5, 6, 1, 2, 3, 4, 7, 49, 46, 51), layout.cells().stream().map(Cell::slot).toList());
        assertTrue(view.ownHeading());
    }

    @Test
    void theFirstOfThreeCardsIsTheWideOne() {
        List<Rect> places = InboxView.places(new Rect(0, 0, 196, 229), 3);

        assertEquals(196, places.getFirst().width());
        assertEquals(places.get(1).y(), places.get(2).y());
        assertEquals(4, InboxView.places(new Rect(0, 0, 196, 229), 4).size());
        assertEquals(7, InboxView.places(new Rect(0, 0, 196, 229), 40).size());
        assertEquals(1, InboxView.places(new Rect(0, 0, 10, 10), 40).size());
    }

    @Test
    void theServersLinesAreReadFromTheEnd() {
        Parcel parcel = Parcel.of(item(3, "Pickaxe", 1, "Listing withdraw", "2026-12-28 11:00 UTC", ENCHANTED));

        assertNotNull(parcel);
        assertEquals(1, parcel.quantity());
        assertEquals(Source.SHOP, parcel.source());
        assertEquals(Instant.parse("2026-12-28T11:00:00Z"), parcel.received());
        assertNull(Parcel.of(ShopBoardTest.entry(3, "Pickaxe", ENCHANTED)));
    }

    @ParameterizedTest
    @CsvSource({"Market purchase, BOUGHT", "Buy order fill, ORDERS", "Listing removed, SHOP", "Listing withdraw, SHOP", "Handoff return, OTHER",
            "Legacy import, OTHER", "Admin, OTHER", "Something new, OTHER"})
    void everySourceHasAColumn(String sent, Source source) {
        view.arrange(LARGE, inbox(item(0, "Steak", 2, sent, "2026-12-28 11:00 UTC", "")), "", 0);

        assertTrue(draw(-1).shows(switch (source) {
            case BOUGHT -> "Bought";
            case ORDERS -> "From buy orders";
            case SHOP -> "Back from your shop";
            case OTHER -> "Other items";
        }));
        String said = source == Source.OTHER ? "From: " + sent : source == Source.BOUGHT ? "Bought" : source == Source.ORDERS ? "From buy orders" : "Back from your shop";
        assertEquals(List.of("Steak", "2 items", said, "1 hour ago", "Claim"), describe(0));
    }

    @ParameterizedTest
    @CsvSource({"2026-12-28T12:00:00Z, Just now", "2026-12-28T12:04:00Z, Just now", "2026-12-28T11:59:00Z, 1 min ago", "2026-12-28T11:01:00Z, 59 min ago",
            "2026-12-28T11:00:00Z, 1 hour ago", "2026-12-27T12:01:00Z, 23 hours ago", "2026-12-27T12:00:00Z, Yesterday", "2026-12-26T23:59:00Z, 2 days ago",
            "2026-11-28T12:00:00Z, 30 days ago"})
    void theDateIsReadAsAnAge(String received, String text) {
        assertEquals(text, InboxView.age(Instant.parse(received), NOW, ZoneOffset.UTC).getFirst());
    }

    @Test
    void anAgeThatCannotBeTrueIsLeftOut() {
        ZoneId brussels = ZoneId.of("Europe/Brussels");
        assertEquals(List.of(), InboxView.age(null, NOW, brussels));
        assertEquals(List.of(), InboxView.age(NOW.plusSeconds(3600), NOW, brussels));

        view.arrange(LARGE, inbox(item(0, "Steak", 2, "Market purchase", "yesterday", "")), "", 0);
        assertFalse(draw(-1).joined().contains("ago"));
        assertEquals(List.of("Steak", "2 items", "Bought", "Claim"), describe(0));
        assertEquals(0, view.press(0, 0, false));
    }

    @Test
    void everyControlGoesToItsOwnSlot() {
        view.arrange(LARGE, sketch(), "", 0);
        for (int slot : new int[] {0, 1, 2, 3, 4, 5, 6, 7, 46, 49, 51}) {
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(slot, view.press(slot, 1, false));
            assertEquals(-1, view.press(slot, 0, true));
        }
        for (int slot : new int[] {-1, 8, 22, 45, 47, 53, 60, InboxView.STATE}) {
            assertEquals(-1, view.press(slot, 0, false), "Slot " + slot);
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "480, 219", "364, 172", "325, 150", "244, 150", "228, 130", "204, 90", "320, 350", "244, 350", "660, 130"})
    void everythingFitsAtEverySizeAndEveryItemIsOnOnePage(int width, int height) {
        Rect area = new Rect(13, 48, width, height);
        for (Font font : List.of(ViewCanvas.FONT, MODERN)) {
            for (boolean crowded : new boolean[] {false, true}) {
                full = crowded;
                for (List<MenuEntry> entries : List.of(sketch(), working(sketch()), hard(), many(45, 1), many(45, 4), many(17, 3),
                        paged(many(45, 2), true, true), paged(sketch(), true, false), paged(many(45, 4), false, true),
                        state("Your inbox is empty"), state("Could not load your inbox"), working(links()))) {
                    assertFits(area, entries, font);
                }
            }
        }
    }

    @Test
    void theServersPagesAreTurnedWithTheStripAndNotWithOwnButtons() {
        List<MenuEntry> entries = paged(many(45, 3), true, true);
        int pages = view.arrange(LARGE, entries, "", 0).pages();

        assertTrue(pages > 1);
        for (int page = 0; page < pages; page++) {
            MenuLayout layout = view.arrange(LARGE, entries, "", page);
            assertEquals(PageFrame.of(LARGE).pager(), layout.pager());
            assertTrue(layout.cells().stream().noneMatch(cell -> cell.slot() == InboxView.PREVIOUS || cell.slot() == InboxView.NEXT));
        }
        assertEquals(45, view.press(view.serverPage(false), 0, false));
        assertEquals(53, view.press(view.serverPage(true), 0, false));
        assertEquals(pages - 1, view.arrange(LARGE, entries, "", 99).page());

        assertNotNull(view.arrange(LARGE, paged(sketch(), false, true), "", 0).pager());
        assertEquals(-1, view.serverPage(false));
        view.arrange(LARGE, working(paged(sketch(), false, true)), "", 0);
        assertEquals(-1, view.press(53, 0, false));
    }

    @Test
    void anAmountIsShownWholeOrOnlyInTheTooltip() {
        view.arrange(new Rect(0, 0, 320, 130), hard(), "", 0);
        ViewCanvas canvas = draw(-1);

        assertFalse(canvas.joined().contains("x1234"), canvas.joined());
        assertTrue(canvas.texts.stream().allMatch(text -> text.scale() >= 1));
        assertEquals("123456789012 items", describe(0).get(1));
    }

    @Test
    void theNumberIsOnlyTheWholeInboxWithoutOtherServerPages() {
        assertEquals("45 waiting", Inbox.of(many(45, 3)).waiting().getFirst());
        assertEquals("More than 45 waiting", Inbox.of(paged(many(45, 3), false, true)).waiting().getFirst());
        assertEquals(List.of(), Inbox.of(paged(sketch(), true, false)).waiting());

        view.arrange(LARGE, sketch(), "", 0);
        assertEquals(2, draw(-1).texts.stream().filter(text -> text.value().equals("3")).count());
        view.arrange(LARGE, paged(sketch(), true, false), "", 0);
        assertFalse(draw(-1).shows("3"));
    }

    @Test
    void nothingCanBePressedWhileTheServerWorks() {
        MenuLayout before = view.arrange(LARGE, sketch(), "", 0);
        MenuLayout layout = view.arrange(LARGE, working(sketch()), "", 0);
        ViewCanvas canvas = draw(0);

        assertEquals(before.cells().stream().filter(cell -> cell.slot() != 49).toList(), layout.cells());
        assertTrue(canvas.shows("Working..."));
        assertFalse(canvas.shows("Claim all"));
        assertEquals(UiPalette.DISABLED, canvas.color("Claim"));
        assertEquals(UiPalette.DISABLED, canvas.color("Refresh"));
        for (int slot : new int[] {0, 7, 46, 49, 51}) {
            assertEquals(-1, view.press(slot, 0, false));
        }
        assertEquals("Working...", describe(0).getLast());
        assertEquals(List.of("Refresh", "Working..."), describe(51));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Your inbox is empty", "Could not load your inbox"})
    void aStateIsShownAndCanBeRefreshed(String name) {
        MenuLayout layout = view.arrange(LARGE, state(name), "", 0);
        ViewCanvas canvas = draw(-1);

        assertTrue(canvas.shows(name));
        assertEquals(name.startsWith("Could") ? UiPalette.RED : UiPalette.TEXT, canvas.color(name));
        assertEquals(name.startsWith("Could"), canvas.shows("Press Refresh to try again"));
        assertFalse(canvas.shows("Claim all") || canvas.joined().contains("waiting"));
        assertEquals(List.of(InboxView.STATE, 46, 51), layout.cells().stream().map(Cell::slot).toList());
        assertEquals(name, describe(InboxView.STATE).getFirst());
        assertEquals(-1, view.press(InboxView.STATE, 0, false));
        assertEquals(51, view.press(51, 0, false));
    }

    @Test
    void theFirstReadSaysThatItIsLoading() {
        assertEquals(State.LOADING, Inbox.of(working(links())).state());
        view.arrange(LARGE, working(links()), "", 0);
        ViewCanvas canvas = draw(-1);

        assertTrue(canvas.shows("Loading your inbox...") && canvas.shows("Working..."));
        assertEquals(-1, view.press(51, 0, false));
    }

    @Test
    void aFullInventoryIsSaidBeforeClaiming() {
        view.arrange(LARGE, sketch(), "", 0);
        assertFalse(draw(-1).joined().contains("No empty slot"));
        assertEquals(List.of("Claim all", "Takes what fits in your inventory"), describe(49));

        full = true;
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.ORANGE, canvas.color("No empty slot in your inventory"));
        assertTrue(canvas.shows("8 waiting"));
        assertEquals("You have no empty slot", describe(49).getLast());
        assertEquals(49, view.press(49, 0, false));
    }

    @Test
    void theAmountComesFromTheServersLineAndNotFromTheIcon() {
        view.arrange(LARGE, inbox(item(0, "Steak", 2304, "Market purchase", "2026-12-28 11:00 UTC", "")), "", 0);
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.COOKED_BEEF, 64), -1);

        assertTrue(canvas.shows("x2304"));
        assertFalse(canvas.joined().contains("64"));
    }

    @Test
    void thePointerLightsUpWhatItCanPress() {
        Rect card = rect(view.arrange(LARGE, sketch(), "", 0).cells().getFirst());

        assertFalse(outlined(draw(-1), card));
        assertTrue(outlined(draw(0), card));
        view.arrange(LARGE, working(sketch()), "", 0);
        assertFalse(outlined(draw(0), card));
    }

    @Test
    void anotherMenuWithThisTitleIsLeftAlone() {
        List<MenuEntry> unknown = new ArrayList<>(sketch());
        unknown.add(entry(8, "Special offer", "Click to buy"));
        List<MenuEntry> extra = new ArrayList<>(sketch());
        extra.add(entry(47, "Sell all", ""));
        List<MenuEntry> odd = new ArrayList<>(sketch());
        odd.add(entry(22, "Your inbox is empty", ""));
        List<MenuEntry> unavailable = List.of(entry(27, "Economy unavailable", ""));

        assertTrue(InboxView.supports(sketch()));
        for (List<MenuEntry> other : List.of(List.<MenuEntry>of(), links(), unknown, extra, odd, unavailable,
                List.of(sketch().getFirst(), entry(49, "Claim all", "")))) {
            assertFalse(InboxView.supports(other), other.toString());
        }
        assertTrue(view.arrange(LARGE, unavailable, "", 0).cells().isEmpty());
        assertTrue(draw(-1).all().isEmpty());
        assertEquals(-1, view.press(27, 0, false));
        assertEquals(List.of(), describe(27));
    }

    private void assertFits(Rect area, List<MenuEntry> entries, Font font) {
        Inbox inbox = Inbox.of(entries);
        assertNotNull(inbox);
        List<Integer> reached = new ArrayList<>();
        TreeSet<Integer> controls = new TreeSet<>();
        int pages = view.arrange(area, entries, "", 0).pages();
        for (int page = 0; page < pages; page++) {
            MenuLayout layout = view.arrange(area, entries, "", page);
            assertEquals(page, layout.page());
            assertEquals(pages > 1 || inbox.offers(InboxView.PREVIOUS) || inbox.offers(InboxView.NEXT), layout.pager() != null);
            List<Rect> boxes = new ArrayList<>(layout.cells().stream().map(InboxViewTest::rect).toList());
            assertTrue(boxes.stream().allMatch(box -> box.width() >= 16 && box.height() >= 16), boxes.toString());
            if (layout.pager() != null) {
                boxes.add(layout.pager());
            }
            assertApart(area, boxes);
            layout.cells().stream().map(Cell::slot).forEach(slot -> {
                if (slot < 45) {
                    reached.add(slot);
                } else {
                    controls.add(slot);
                }
            });
            ViewCanvas canvas = new ViewCanvas();
            view.draw(canvas, font, slot -> new ItemStack(Items.COOKED_BEEF), layout.cells().getFirst().slot());
            canvas.assertInside(area);
            canvas.assertTextsApart();
            for (ViewCanvas.Text text : canvas.texts) {
                Rect shared = layout.pager() == null ? new Rect(0, 0, 0, 0) : text.area().intersect(layout.pager());
                assertTrue(shared.width() == 0 || shared.height() == 0, text + " under the pager");
            }
            for (Cell cell : layout.cells()) {
                if (cell.slot() < 45) {
                    assertCard(canvas, rect(cell), inbox.parcels().stream().filter(parcel -> parcel.slot() == cell.slot()).findFirst().orElseThrow());
                }
            }
        }
        assertEquals(inbox.parcels().stream().map(Parcel::slot).toList(), reached.stream().sorted().toList());
        TreeSet<Integer> expected = new TreeSet<>(inbox.controls());
        expected.removeAll(List.of(InboxView.PREVIOUS, InboxView.NEXT));
        if (inbox.state() != State.ITEMS) {
            expected.add(InboxView.STATE);
        }
        assertEquals(expected, controls);
    }

    /** A card keeps its own texts inside and always says what it is and that it can be claimed. */
    private static void assertCard(ViewCanvas canvas, Rect card, Parcel parcel) {
        List<ViewCanvas.Text> inside = canvas.texts.stream().filter(text -> {
            Rect shared = text.area().intersect(card);
            return shared.width() > 0 && shared.height() > 0;
        }).toList();
        inside.forEach(text -> assertEquals(text.area(), text.area().intersect(card), () -> text + " leaves " + card));
        List<String> values = inside.stream().map(ViewCanvas.Text::value).toList();
        assertTrue(values.contains("Claim"), () -> values + " in " + card);
        assertTrue(parcel.quantity() == 1 || parcel.quantity() > 9_999 || values.contains(parcel.count()), () -> values + " in " + card);
        assertEquals(1, canvas.stacks.stream().filter(stack -> stack.area().equals(stack.area().intersect(card))).count(), () -> "pictures in " + card);
    }

    private static List<MenuEntry> sketch() {
        return inbox(item(0, "Diamond", 16, "Market purchase", "2026-12-28 11:55 UTC", ""),
                item(1, "Oak Log", 64, "Buy order fill", "2026-12-28 11:40 UTC", ""),
                item(2, "Blaze Rod", 8, "Buy order fill", "2026-12-28 08:50 UTC", ""),
                item(3, "Steak", 32, "Listing withdraw", "2026-12-28 10:50 UTC", ""),
                item(4, "Ender Pearl", 16, "Listing removed", "2026-12-27 11:00 UTC", ""),
                item(5, "Redstone Lamp", 16, "Market purchase", "2026-12-28 09:50 UTC", ""),
                item(6, "Name Tag", 1, "Market purchase", "2026-12-27 10:00 UTC", ""),
                item(7, "Golden Carrot", 32, "Listing removed", "2026-12-26 10:00 UTC", ""));
    }

    private static List<MenuEntry> hard() {
        return inbox(item(0, "Reinforced Deepslate Brick Staircase of the Ancients", 123_456_789_012L, "Market purchase", "2020-01-01 00:00 UTC", ENCHANTED),
                item(1, "Supercalifragilisticexpialidociousness", 2304, "Handoff return", "2026-12-28 11:59 UTC", ""),
                item(2, "", 1, "Admin", "never", ""),
                item(3, "Unknown item: Netherite Upgrade Smithing Template", 64, "Listing removed", "2026-12-28 13:59 UTC", ""));
    }

    /** This many items, in turn from the first few sources. */
    private static List<MenuEntry> many(int count, int sources) {
        List<String> from = List.of("Market purchase", "Buy order fill", "Listing removed", "Handoff return");
        return inbox(IntStream.range(0, count).mapToObj(slot -> item(slot, "Golden Carrot", slot + 1, from.get(slot % sources), "2026-12-28 09:00 UTC", ""))
                .toArray(MenuEntry[]::new));
    }

    private static List<MenuEntry> inbox(MenuEntry... items) {
        List<MenuEntry> entries = new ArrayList<>(List.of(items));
        entries.addAll(links());
        entries.add(entry(49, "Claim all", ""));
        return entries;
    }

    private static List<MenuEntry> links() {
        return List.of(entry(46, "Marketplace", ""), entry(51, "Refresh", ""));
    }

    private static List<MenuEntry> state(String name) {
        List<MenuEntry> entries = new ArrayList<>(links());
        entries.add(entry(22, name, name.startsWith("Could") ? "Click Refresh to retry" : ""));
        return entries;
    }

    private static List<MenuEntry> working(List<MenuEntry> before) {
        List<MenuEntry> entries = new ArrayList<>(before);
        entries.removeIf(entry -> entry.slot() == 49);
        entries.add(entry(49, "Working...", ""));
        return entries;
    }

    private static List<MenuEntry> paged(List<MenuEntry> before, boolean previous, boolean next) {
        List<MenuEntry> entries = new ArrayList<>(before);
        if (previous) {
            entries.add(entry(45, "Previous page", ""));
        }
        if (next) {
            entries.add(entry(53, "Next page", ""));
        }
        return entries;
    }

    private static MenuEntry item(int slot, String name, long quantity, String source, String received, String own) {
        return entry(slot, name, own + "Quantity: " + quantity + "\nFrom: " + source + "\nReceived: " + received + "\nClick to claim");
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.ECONOMY.role(InboxView.TITLE, 6, slot));
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.COOKED_BEEF), pointed);
        return canvas;
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> ItemStack.EMPTY);
    }

    private static boolean outlined(ViewCanvas canvas, Rect box) {
        return canvas.fills(new Rect(box.x() + 1, box.y(), box.width() - 2, 1), UiPalette.CYAN);
    }

    private static Rect rect(MenuLayout layout, int slot) {
        return rect(layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow());
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static void assertApart(Rect area, List<Rect> boxes) {
        for (int i = 0; i < boxes.size(); i++) {
            assertEquals(boxes.get(i), boxes.get(i).intersect(area), "Outside the area");
            for (Rect other : boxes.subList(i + 1, boxes.size())) {
                Rect shared = boxes.get(i).intersect(other);
                assertTrue(shared.width() == 0 || shared.height() == 0, boxes.get(i) + " overlaps " + other);
            }
        }
    }

    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(5);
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
