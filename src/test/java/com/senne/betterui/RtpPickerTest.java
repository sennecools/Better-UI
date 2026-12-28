package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.IntStream;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RtpPickerTest {
    private static final Rect LARGE = new Rect(30, 40, 660, 350);
    private static final Rect SMALL = new Rect(13, 48, 244, 150);
    private static final String PAID = "Price: 25 coins\nCooldown: 3m 26s (level 63, normally 5m)\nClick to teleport";
    private static final String FREE = "Price: free\nCooldown: none\nClick to teleport";
    private static final String NETHER = "minecraft:the_nether";
    private static final List<String> NAMES = List.of("Ancient City", "Desert Pyramid", "Igloo", "Jungle Pyramid", "Mansion", "Mineshaft",
            "Monument", "Pillager Outpost", "Ruined Portal", "Stronghold", "Trial Chambers", "Village Plains", "Village Taiga");
    private static final int NONE = -1;
    private static final int SKY = 0xFF142F3F;

    private final RtpPicker picker = new RtpPicker();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theOwnersWindowShowsTheSketch() {
        MenuLayout layout = arrange(LARGE, menu(45, PAID, 1, 2, 61), 0);
        List<Cell> cards = cards(layout);
        assertEquals(IntStream.range(0, 12).boxed().toList(), cards.stream().map(Cell::slot).toList());
        assertEquals(4, cards.stream().map(Cell::x).distinct().count());
        assertEquals(3, cards.stream().map(Cell::y).distinct().count());
        assertTrue(cards.stream().allMatch(card -> card.width() == 97 && card.height() >= 85), cards.toString());
        assertNull(layout.pager());
        assertEquals(4, layout.pages());

        ViewCanvas canvas = draw(NONE);
        for (String text : List.of("Desert Pyramid", "Igloo", "Structure from Minecraft", "25", "3m 26s", "You keep 858 coins", "Teleport",
                "You confirm before you pay", "Back", "Next", "Close", "1-12 of 61", "Mod: All")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.joined().contains("..."), canvas.joined());
        assertEquals(List.of(1F, 2F), canvas.texts.stream().filter(text -> text.value().equals("Ancient City"))
                .map(ViewCanvas.Text::scale).toList());
        assertEquals(2, canvas.text("Teleport").scale());
        assertEquals(UiPalette.CYAN, canvas.color("Ancient City"));
        assertEquals(UiPalette.TEXT, canvas.color("Igloo"));
        for (Icon icon : List.of(Icon.FIND, Icon.BACK, Icon.RIGHT, Icon.COIN, Icon.CLOCK)) {
            assertEquals(1, canvas.icons(icon).size(), icon.toString());
        }
        assertTrue(canvas.icons(Icon.LEFT).isEmpty(), "there is nothing before the first page");
        assertEquals(13, canvas.stacks.size());
        assertEquals(80, canvas.stacks.getLast().area().width(), "the preview is the large picture");
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "480, 219", "364, 172", "325, 150", "300, 160", "244, 150", "228, 130", "244, 350", "660, 130"})
    void everyDestinationIsReachableAndNothingOverlaps(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        for (List<MenuEntry> menu : List.of(menu(45, PAID, 2, 3, 100), menu(13, FREE, 1, 1, 13), menu(1, PAID, 1, 1, 1), hard(), empty())) {
            TreeSet<Integer> reached = new TreeSet<>();
            int pages = arrange(area, menu, 0).pages();
            for (int page = 0; page < pages; page++) {
                MenuLayout layout = arrange(area, menu, page);
                assertEquals(page, layout.page());
                assertTrue(cards(layout).size() <= 12, "a page is never more than twelve pictures");
                cards(layout).forEach(card -> reached.add(card.slot()));
                check(area, layout);
                MenuLayout armed = picker.arrange(area, menu, "", page, picker.selected(), true);
                assertEquals(picker.selected() != null, cell(armed, RtpView.CONFIRM) != null);
                check(area, armed);
            }
            assertEquals(new TreeSet<>(menu.stream().map(MenuEntry::slot).filter(slot -> slot < 45).toList()), reached);
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "325, 150", "244, 150", "228, 130"})
    void everyButtonAndPriceCanBeReadAtEverySize(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        assertTrue(cards(arrange(area, menu, 0)).stream().map(Cell::x).distinct().count() >= 2);
        ViewCanvas canvas = draw(NONE);
        for (String text : List.of("25", "3m 26s", "Teleport", "Back")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertTrue(canvas.texts.stream().anyMatch(text -> text.value().contains("858")), canvas.joined());
        assertTrue(canvas.texts.stream().anyMatch(text -> text.value().startsWith("46-")), canvas.joined());
        assertTrue(canvas.stacks.size() > cards(arrange(area, menu, 0)).size(), "the preview has a picture too");

        picker.arrange(area, menu, "", 0, picker.selected(), true);
        canvas = draw(NONE);
        assertTrue(canvas.joined().contains("Confirm: ") || canvas.joined().contains("Pay 25"), canvas.joined());
        assertTrue(canvas.shows("Cancel") || canvas.shows("✕"), canvas.joined());
        assertTrue(canvas.shows("25"), "the price stays while confirming");
    }

    @ParameterizedTest
    @CsvSource({"660, 350, true", "524, 238, false", "364, 172, false", "244, 150, false", "228, 130, false"})
    void aSmallPanelLeavesOutTheGreyButtonButNotItsPlace(int width, int height, boolean shown) {
        Rect area = new Rect(17, 23, width, height);
        List<MenuEntry> menu = menu(45, FREE, 2, 3, 100);
        MenuLayout asking = picker.arrange(area, menu, "", 0, menu.getFirst(), false);
        MenuLayout armed = picker.arrange(area, menu, "", 0, menu.getFirst(), true);
        Rect teleport = box(cell(armed, RtpView.TELEPORT));
        assertEquals(box(cell(asking, RtpView.TELEPORT)), teleport);
        assertFalse(overlap(teleport, box(cell(armed, RtpView.CONFIRM))) || overlap(teleport, box(cell(armed, RtpView.CANCEL))));
        for (int pointed : new int[]{NONE, RtpView.TELEPORT}) {
            ViewCanvas canvas = draw(pointed);
            assertEquals(shown, canvas.shows("Confirm below"), canvas.joined());
            assertEquals(shown, !inside(canvas, teleport).isEmpty());
            assertFalse(canvas.shows("Teleport"), canvas.joined());
            assertFalse(inside(canvas, box(cell(armed, RtpView.CONFIRM))).isEmpty());
            assertFalse(inside(canvas, box(cell(armed, RtpView.CANCEL))).isEmpty());
        }
        assertEquals(List.of("Confirm below", "Confirm: free teleport"), picker.describe(RtpView.TELEPORT));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "244, 150", "228, 130"})
    void theBlockStandsOnAFlatFloorUnderOneSky(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        arrange(area, menu(45, PAID, 2, 3, 100), 0);
        ViewCanvas canvas = draw(NONE);
        Rect sky = scene(canvas);
        Rect block = canvas.stacks.getLast().area();
        List<Rect> floors = inside(canvas, sky).stream().map(ViewCanvas.Fill::area).filter(floor -> !floor.equals(sky)).toList();
        assertEquals(2, floors.size(), "a floor and its edge, nothing else: " + floors);
        for (Rect floor : floors) {
            assertEquals(sky.x(), floor.x());
            assertEquals(sky.width(), floor.width());
            assertEquals(block.bottom() - 1, floor.y());
        }
        assertEquals(block, block.intersect(sky));
        assertTrue(canvas.quads().isEmpty(), "no light around the block");
    }

    @ParameterizedTest
    @CsvSource({"minecraft:overworld, 503B2D", "minecraft:the_nether, 472121", "minecraft:the_end, 383929", "allthemodium:mining, 33373E"})
    void theFloorIsThatOfTheDimensionForEveryDestination(String dimension, String floor) {
        List<MenuEntry> menu = menu(45, PAID, 1, 2, 61);
        for (MenuEntry chosen : List.of(menu.getFirst(), menu.get(2))) {
            picker.arrange(LARGE, menu, "", 0, chosen, false);
            ViewCanvas canvas = new ViewCanvas();
            picker.draw(canvas, ViewCanvas.FONT, RtpPickerTest::stack, NONE, dimension);
            int color = 0xFF000000 | Integer.parseInt(floor, 16);
            assertTrue(inside(canvas, scene(canvas)).stream().anyMatch(fill -> fill.color() == color));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Structure from Minecraft", "Biome from Minecraft"})
    void aNoteThatDoesNotFitOnlyNamesItsSource(String note) {
        List<MenuEntry> menu = List.of(entry(0, "Beach", note + "\n" + PAID), entry(45, "Back", ""));
        arrange(LARGE, menu, 0);
        assertTrue(draw(NONE).shows(note));
        arrange(new Rect(17, 23, 330, 172), menu, 0);
        ViewCanvas canvas = draw(NONE);
        assertTrue(canvas.shows("Minecraft"), canvas.joined());
        assertFalse(canvas.joined().contains(" from ") || canvas.joined().contains("..."), canvas.joined());
        assertEquals(note, picker.describe(0).get(2), "the narrator still says all of it");
    }

    @ParameterizedTest
    @CsvSource({"3m, 3 min", "10m, 10 min", "'3m (level 63, normally 5m)', 3 min", "1m 30s, 1m 30s", "45s, 45s", "1h, 1h"})
    void wholeMinutesAreWrittenOut(String cooldown, String shown) {
        List<MenuEntry> menu = menu(3, "Price: free\nCooldown: " + cooldown + "\nClick to teleport", 1, 1, 3);
        for (Rect area : List.of(LARGE, new Rect(17, 23, 364, 172), SMALL)) {
            arrange(area, menu, 0);
            assertTrue(draw(NONE).shows(shown), draw(NONE).joined());
        }
        assertTrue(picker.describe(0).contains("Cooldown: " + shown), picker.describe(0).toString());
        assertTrue(picker.describe(RtpView.TELEPORT).contains("Cooldown: " + shown));
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 1", "60, 30", "5, 350", "660, 4", "660, 40", "120, 90"})
    void aCollapsedWindowKeepsEverythingInside(int width, int height) {
        Rect area = new Rect(9, 11, width, height);
        for (List<MenuEntry> menu : List.of(menu(45, PAID, 2, 3, 100), empty())) {
            arrange(area, menu, 0);
            check(area, picker.arrange(area, menu, "", 0, picker.selected(), true));
        }
    }

    @Test
    void theArrowsWalkThroughThisPageBeforeTheyAskTheServer() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        assertArrows(arrange(LARGE, menu, 0), 48, RtpView.LOCAL_NEXT);
        Cell next = cell(arrange(LARGE, menu, 0), RtpView.LOCAL_NEXT);
        assertArrows(arrange(LARGE, menu, 1), RtpView.LOCAL_PREVIOUS, RtpView.LOCAL_NEXT);
        MenuLayout last = arrange(LARGE, menu, 3);
        assertArrows(last, RtpView.LOCAL_PREVIOUS, 50);
        assertEquals(box(next), box(cell(last, 50)), "the arrow stays under the pointer");
        assertEquals(List.of(36, 37, 38, 39, 40, 41, 42, 43, 44), cards(last).stream().map(Cell::slot).toList());

        assertArrows(arrange(LARGE, menu(45, PAID, 1, 2, 61), 0), NONE, RtpView.LOCAL_NEXT);
        assertArrows(arrange(LARGE, menu(16, PAID, 2, 2, 61), 1), RtpView.LOCAL_PREVIOUS, NONE);
        assertArrows(arrange(LARGE, menu(3, PAID, 1, 1, 3), 0), NONE, NONE);
    }

    @Test
    void anyPageNumberIsBroughtBackToOneThatExists() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        assertEquals(3, arrange(LARGE, menu, Integer.MAX_VALUE).page());
        assertEquals(0, arrange(LARGE, menu, Integer.MIN_VALUE).page());
        assertEquals(0, arrange(LARGE, empty(), Integer.MAX_VALUE).page());
    }

    @Test
    void theNumbersAreThoseOfTheWholeList() {
        assertCounted("46-57 of 1,312", menu(45, PAID, 2, 30, "1,312 destinations"), 0);
        assertCounted("82-90 of 1,312", menu(45, PAID, 2, 30, "1,312 destinations"), 3);
        assertCounted("46-57 of 1,312", menu(45, PAID, 2, 30, "1312 destinations"), 0);
        assertCounted("58-61 of 61", menu(16, PAID, 2, 2, 61), 1);
        assertCounted("1 of 1", menu(1, PAID, 1, 1, "1 destination"), 0);
    }

    @Test
    void aCountThatDoesNotAddUpIsLeftToTheServersWords() {
        assertCounted("Page 2 of 3", menu(45, PAID, 2, 3, 60), 0);
        assertCounted("Page 2 of 3", menu(44, PAID, 2, 3, 100), 0);
        assertCounted("Page 2 of 3", menu(45, PAID, 2, 3, "many destinations"), 0);
        assertCounted("Page 5 of 3", menu(45, PAID, 5, 3, 300), 0);
        assertCounted("1-12 of 20", menu(20, PAID, 1, 1, "unreadable"), 0);
        List<MenuEntry> bare = new ArrayList<>(menu(45, PAID, 2, 3, 100));
        bare.removeIf(entry -> entry.slot() == 49);
        assertNull(cell(arrange(LARGE, bare, 0), 49));
        assertFalse(draw(NONE).joined().contains(" of "), "no page, no claim about the rest");
        assertEquals(List.of("Next page"), picker.describe(RtpView.LOCAL_NEXT));
    }

    @Test
    void theSearchFiltersThisPageAndSaysSo() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuLayout found = picker.arrange(LARGE, menu, "  MINECRAFT village ", 0, null, false);
        assertTrue(cards(found).stream().map(Cell::slot).allMatch(slot -> menu.get(slot).name().startsWith("Village")));
        int count = cards(found).size();
        assertTrue(count > 1);
        assertTrue(draw(NONE).shows("1-" + count + " of " + count + " on this page"), draw(NONE).joined());

        assertTrue(cards(picker.arrange(LARGE, menu, "nowhere", 0, null, false)).isEmpty());
        assertNull(picker.selected());
        ViewCanvas canvas = draw(NONE);
        assertTrue(canvas.shows("Not on this page, Enter searches all"), canvas.joined());
        assertTrue(canvas.stacks.isEmpty());
        assertFalse(canvas.shows("Teleport"));
        picker.arrange(LARGE, menu.stream().filter(entry -> entry.slot() != 46).toList(), "nowhere", 0, null, false);
        assertTrue(draw(NONE).shows("Nothing matches your search"));
    }

    @Test
    void theFieldForTheSearchLeavesItsIconFree() {
        for (Rect area : List.of(LARGE, SMALL)) {
            MenuLayout layout = arrange(area, menu(45, PAID, 1, 2, 61), 0);
            Rect frame = picker.searchFrame();
            assertTrue(frame.width() >= 40 && frame.height() >= 16, frame.toString());
            ViewCanvas resting = draw(NONE);
            Rect icon = resting.icons(Icon.FIND).getFirst();
            assertTrue(icon.x() >= area.x() && icon.right() <= frame.x() && icon.y() >= frame.y() && icon.bottom() <= frame.bottom());
            assertNull(cell(layout, 46), "the icon is no button, Enter in the field searches everything");
            assertTrue(layout.cells().stream().noneMatch(cell -> overlap(box(cell), icon)));
            assertEquals(resting.fills, draw(46).fills);
        }
    }

    @Test
    void theFirstThatCanBeChosenIsChosen() {
        List<MenuEntry> menu = new ArrayList<>(menu(45, PAID, 2, 3, 100));
        menu.set(0, entry(0, "Closed Place", "Structure from Minecraft\nPrice: 25 coins"));
        arrange(LARGE, menu, 0);
        assertEquals(menu.get(1), picker.selected());
        arrange(LARGE, menu, 1);
        assertEquals(menu.get(12), picker.selected());
        assertEquals(UiPalette.DISABLED, colorOnCard(arrange(LARGE, menu, 0), 0, "Closed Place"));
    }

    @Test
    void aChoiceStaysWhileItIsOfferedAndNoLonger() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuEntry chosen = menu.get(7);
        for (int page : new int[]{0, 2}) {
            picker.arrange(LARGE, menu, "", page, chosen, false);
            assertEquals(chosen, picker.selected());
        }
        List<MenuEntry> dearer = new ArrayList<>(menu);
        dearer.set(7, entry(7, chosen.name(), chosen.lore().replace("25", "90")));
        picker.arrange(LARGE, dearer, "", 0, chosen, false);
        assertEquals(dearer.getFirst(), picker.selected());
        picker.arrange(LARGE, menu, "igloo", 0, chosen, false);
        assertEquals("Igloo", picker.selected().name());
    }

    @Test
    void aConfirmationIsOnlyAboutTheChoiceItWasAskedFor() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuEntry chosen = menu.get(7);
        assertNotNull(cell(picker.arrange(LARGE, menu, "", 0, chosen, true), RtpView.CONFIRM));
        assertNull(cell(picker.arrange(LARGE, menu, "igloo", 0, chosen, true), RtpView.CONFIRM));
        assertNull(cell(picker.arrange(LARGE, menu, "", 0, null, true), RtpView.CONFIRM));
        assertNull(cell(picker.arrange(LARGE, empty(), "", 0, chosen, true), RtpView.TELEPORT));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "244, 150", "228, 130"})
    void confirmingIsNeverAtTheSpotOfTeleport(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        for (String terms : List.of(PAID, FREE, "Click to teleport")) {
            List<MenuEntry> menu = menu(45, terms, 2, 3, 100);
            Rect teleport = box(cell(picker.arrange(area, menu, "", 0, menu.get(7), false), RtpView.TELEPORT));
            MenuLayout armed = picker.arrange(area, menu, "", 0, menu.get(7), true);
            assertEquals(teleport, box(cell(armed, RtpView.TELEPORT)), "a second click hits the same button");
            for (int id : new int[]{RtpView.CONFIRM, RtpView.CANCEL}) {
                assertTrue(box(cell(armed, id)).y() >= teleport.bottom() + 3);
            }
            for (MenuEntry other : List.of(menu.get(3), menu.get(11))) {
                assertEquals(teleport, box(cell(picker.arrange(area, menu, "", 0, other, false), RtpView.TELEPORT)));
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "25 coins | 883 coins | You keep 858 coins",
            "25 coins | 25 coins | You keep 0 coins",
            "25 coins | 10 coins | You need 15 more coins",
            "1 coin | 883 coins | You keep 882 coins",
            "25 coins | 1 coin | You need 24 more coins",
            "24 coins | 25 coins | You keep 1",
            "2,500 coins | 1,234,567 coins | You keep 1,232,067 coins",
            "$250 | $500 | You keep $250",
            "$1.50 | $2 | You keep $0.50",
            "$500 | $250.25 | You need $249.75 more",
            "25€ | 100€ | You keep 75€",
    })
    void whatIsLeftIsOnlyWorkedOutFromTwoWholeAmounts(String price, String balance, String expected) {
        arrange(LARGE, priced(price, balance), 0);
        ViewCanvas canvas = draw(NONE);
        assertEquals(expected.startsWith("You need") ? UiPalette.RED : UiPalette.MUTED, canvas.color(expected));
        assertNotNull(cell(arrange(LARGE, priced(price, balance), 0), RtpView.TELEPORT), "the server decides, not this sum");
        assertTrue(picker.describe(RtpView.TELEPORT).contains(expected));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "25 coins | loading", "25 coins | unavailable", "25 coins | 883 gems", "25 coins | $883", "25 coins | 1.2k coins",
            "1.1k coins | 1.2k coins",
            "25 coins | 1.234 coins", "25 coins | -5 coins", "25 coins | 1,23 coins", "from 25 coins | 883 coins", "free | 883 coins",
            "free trial | 883 coins", "25 coins or 2 gems | 883 coins or 2 gems"})
    void anythingElseIsLeftOut(String price, String balance) {
        arrange(LARGE, priced(price, balance), 0);
        String shown = draw(NONE).joined();
        assertFalse(shown.contains("You keep") || shown.contains("You need"), shown);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1,234,567,890.50 coins", "$1,234,567,890.50", "999,999,999,999 gold bars"})
    void aPriceIsMadeSmallerAndNeverCutOff(String price) {
        for (Rect area : List.of(LARGE, SMALL)) {
            arrange(area, priced(price, "5 coins"), 0);
            ViewCanvas canvas = draw(NONE);
            assertTrue(canvas.shows(ShopFacts.Money.of(price).amount()), canvas.joined());
            canvas.assertInside(area);
        }
    }

    @Test
    void aFreeTeleportHasNoCoinAndNoTalkOfPaying() {
        arrange(LARGE, menu(3, FREE, 1, 1, 3), 0);
        ViewCanvas canvas = draw(NONE);
        assertTrue(canvas.shows("Free") && canvas.shows("No cooldown") && canvas.shows("Don't move during warmup"), canvas.joined());
        assertTrue(canvas.icons(Icon.COIN).isEmpty());
        assertFalse(canvas.shows("You confirm before you pay"));
        assertTrue(canvas.texts.stream().noneMatch(text -> text.color() == UiPalette.GOLD));
    }

    @Test
    void confirmingAFreeTeleportSaysThatItIsFree() {
        List<MenuEntry> menu = menu(3, FREE, 1, 1, 3);
        arrange(LARGE, menu, 0);
        MenuLayout layout = picker.arrange(LARGE, menu, "", 0, picker.selected(), true);
        assertNotNull(cell(layout, RtpView.CONFIRM));
        assertNotNull(cell(layout, RtpView.CANCEL));
        ViewCanvas canvas = draw(NONE);
        for (String text : List.of("Free", "Confirm below", "Confirm: free", "Cancel")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.joined().toLowerCase().contains("pay"), canvas.joined());
        assertEquals(List.of("Confirm below", "Confirm: free teleport"), picker.describe(RtpView.TELEPORT));
        assertEquals(List.of("Confirm: free teleport", "Teleport to Ancient City"), picker.describe(RtpView.CONFIRM));
    }

    @Test
    void theArrowKeyLeavesTheLastColumnForTheTeleport() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuLayout layout = arrange(LARGE, menu, 0);
        for (int slot : new int[]{3, 7, 11}) {
            assertEquals(RtpView.TELEPORT, rightOf(layout, slot, 49, 53), "Card " + slot);
        }
        for (int slot : new int[]{2, 6, 10}) {
            assertEquals(slot + 1, rightOf(layout, slot, 49, 53));
        }
        MenuLayout armed = picker.arrange(LARGE, menu, "", 0, menu.getFirst(), true);
        for (int slot : new int[]{3, 7, 11}) {
            assertEquals(RtpView.CONFIRM, rightOf(armed, slot, 49, 53, RtpView.TELEPORT), "Card " + slot);
        }
    }

    @Test
    void whatAnOlderOrBrokenServerLeavesOutIsNotMadeUp() {
        List<MenuEntry> menu = List.of(entry(0, "Beach", "Click to teleport"), entry(45, "Back", ""));
        MenuLayout layout = arrange(LARGE, menu, 0);
        assertEquals(List.of(0, 45, RtpView.TELEPORT), layout.cells().stream().map(Cell::slot).toList());
        ViewCanvas canvas = draw(NONE);
        assertTrue(canvas.shows("Price unknown") && canvas.shows("You confirm before you pay"), canvas.joined());
        assertTrue(canvas.icons(Icon.CLOCK).isEmpty() && canvas.icons(Icon.COIN).isEmpty());
        assertEquals(List.of("Teleport to Beach", "Price: unknown", "You confirm before you pay", "Don't move during warmup"),
                picker.describe(RtpView.TELEPORT));
        picker.arrange(LARGE, menu, "", 0, menu.getFirst(), true);
        assertEquals(List.of("Confirm below", "Confirm: price unknown"), picker.describe(RtpView.TELEPORT));
        assertEquals(List.of("Confirm: price unknown", "Teleport to Beach"), picker.describe(RtpView.CONFIRM));
        assertTrue(cards(arrange(LARGE, List.of(entry(45, "Back", "")), 0)).isEmpty());
        assertTrue(draw(NONE).shows("Nothing to show"));
    }

    @Test
    void anEmptyListShowsTheNoticeOfTheServer() {
        MenuLayout layout = arrange(LARGE, empty(), 0);
        assertEquals(List.of(22), cards(layout).stream().map(Cell::slot).toList());
        assertNull(picker.selected());
        assertNull(cell(layout, RtpView.TELEPORT));
        assertTrue(cell(layout, 22).width() == 400, "one message instead of one small card");
        ViewCanvas canvas = draw(22);
        assertTrue(canvas.shows("Nothing to show") && canvas.shows("No destination to choose here"), canvas.joined());
        assertFalse(canvas.shows("1 of 1"));
        assertEquals(List.of("Nothing to show"), picker.describe(22));
    }

    @Test
    void aLongNameIsWrappedBeforeItIsMadeSmallerOrCut() {
        List<MenuEntry> menu = new ArrayList<>(menu(3, PAID, 1, 1, 3));
        menu.set(1, entry(1, "Warped Forest Bastion", "Structure from Minecraft\n" + PAID));
        menu.set(2, entry(2, "Overgrown Reinforced Deepslate Watchtower Ruins", "Structure from Minecraft\n" + PAID));
        MenuLayout layout = arrange(LARGE, menu, 0);
        ViewCanvas canvas = draw(NONE);
        assertEquals(List.of("Warped Forest", "Bastion"), onCard(canvas, layout, 1).stream().map(ViewCanvas.Text::value).toList());
        List<ViewCanvas.Text> cut = onCard(canvas, layout, 2);
        assertEquals(2, cut.size());
        assertTrue(cut.stream().allMatch(text -> text.scale() == 0.75F) && cut.getLast().value().endsWith("..."), cut.toString());
        assertEquals("Overgrown Reinforced Deepslate Watchtower Ruins", picker.describe(2).getFirst());
    }

    @Test
    void theFilterShowsWhichModIsChosen() {
        List<MenuEntry> menu = new ArrayList<>(menu(3, PAID, 1, 1, 3));
        arrange(LARGE, menu, 0);
        assertEquals(UiPalette.TEXT, draw(NONE).color("Mod: All"));
        menu.replaceAll(entry -> entry.slot() == 52 ? entry(52, "Mod: Example Structures", entry.lore()) : entry);
        arrange(LARGE, menu, 0);
        assertEquals(UiPalette.CYAN, draw(NONE).color("Mod: Example Structures"));
        menu.removeIf(entry -> entry.slot() == 52);
        assertNull(cell(arrange(LARGE, menu, 0), 52));
        assertFalse(draw(NONE).joined().contains("Mod"));
    }

    @Test
    void thePointerLightsUpWhatItCanPress() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuLayout layout = arrange(LARGE, menu, 0);
        ViewCanvas resting = draw(NONE);
        for (int id : new int[]{3, 45, 48, 52, 53, RtpView.LOCAL_NEXT, RtpView.TELEPORT}) {
            assertTrue(changed(resting, draw(id), box(cell(layout, id))), "Cell " + id);
        }
        layout = picker.arrange(LARGE, menu, "", 0, menu.getFirst(), true);
        resting = draw(NONE);
        assertTrue(changed(resting, draw(RtpView.CONFIRM), box(cell(layout, RtpView.CONFIRM))));
        assertTrue(changed(resting, draw(RtpView.CANCEL), box(cell(layout, RtpView.CANCEL))));
        assertFalse(changed(resting, draw(RtpView.TELEPORT), box(cell(layout, RtpView.TELEPORT))), "it is off while confirming");
    }

    @Test
    void theNarratorSaysWhatThePictureShows() {
        List<MenuEntry> menu = menu(45, PAID, 1, 3, 100);
        arrange(LARGE, menu, 0);
        assertEquals(List.of("Ancient City", "Chosen", "Structure from Minecraft", "Price: 25 coins", "Cooldown: 3m 26s"),
                picker.describe(0));
        assertEquals(List.of("Igloo", "Structure from Minecraft", "Price: 25 coins", "Cooldown: 3m 26s"), picker.describe(2));
        assertEquals(List.of("Teleport to Ancient City", "Price: 25 coins", "Cooldown: 3m 26s", "You keep 858 coins",
                "You confirm before you pay", "Don't move during warmup"), picker.describe(RtpView.TELEPORT));
        assertEquals(List.of("Next page", "1-12 of 100"), picker.describe(RtpView.LOCAL_NEXT));
        assertEquals(List.of("Destinations", "1-12 of 100", "100 destinations", "Balance: 883 coins"), picker.describe(49));
        for (int usual : new int[]{44, 45, 46, 48, 50, 52, 53, 999}) {
            assertEquals(List.of(), picker.describe(usual), "Slot " + usual);
        }
        arrange(LARGE, menu, 1);
        assertEquals(List.of("Next page", "13-24 of 100"), picker.describe(RtpView.LOCAL_NEXT));
        assertEquals(List.of("Previous page", "13-24 of 100"), picker.describe(RtpView.LOCAL_PREVIOUS));

        picker.arrange(LARGE, menu, "", 0, menu.getFirst(), true);
        assertEquals(List.of("Confirm below", "Confirm: pay 25 coins"), picker.describe(RtpView.TELEPORT));
        assertEquals(List.of("Confirm: pay 25 coins", "Teleport to Ancient City"), picker.describe(RtpView.CONFIRM));
        assertEquals(List.of("Cancel"), picker.describe(RtpView.CANCEL));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "minecraft:overworld", "minecraft:the_end", "allthemodium:mining", "Not An Id!"})
    void anyDimensionCanBeDrawn(String dimension) {
        arrange(LARGE, menu(3, PAID, 1, 1, 3), 0);
        ViewCanvas canvas = new ViewCanvas();
        picker.draw(canvas, ViewCanvas.FONT, RtpPickerTest::stack, NONE, dimension);
        canvas.assertInside(LARGE);
        assertFalse(canvas.joined().contains(dimension) && !dimension.isEmpty(), "the floor is not the name of a place");
    }

    private void check(Rect area, MenuLayout layout) {
        assertNull(layout.pager());
        List<Rect> boxes = new ArrayList<>(layout.cells().stream().map(RtpPickerTest::box).toList());
        assertEquals(layout.cells().size(), layout.cells().stream().map(Cell::slot).distinct().count());
        assertTrue(boxes.stream().allMatch(box -> box.width() > 0 && box.height() > 0), boxes.toString());
        if (picker.searchFrame() != null && picker.searchFrame().width() > 0 && picker.searchFrame().height() > 0) {
            boxes.add(picker.searchFrame());
        }
        for (int i = 0; i < boxes.size(); i++) {
            assertEquals(boxes.get(i), boxes.get(i).intersect(area));
            for (Rect other : boxes.subList(i + 1, boxes.size())) {
                assertFalse(overlap(boxes.get(i), other), boxes.get(i) + " overlaps " + other + " in " + area);
            }
        }
        for (int pointed : new int[]{NONE, layout.cells().isEmpty() ? NONE : layout.cells().getFirst().slot(), RtpView.TELEPORT}) {
            ViewCanvas canvas = draw(pointed);
            canvas.assertInside(area);
            canvas.assertTextsApart();
        }
    }

    private void assertCounted(String expected, List<MenuEntry> menu, int page) {
        arrange(LARGE, menu, page);
        ViewCanvas canvas = draw(NONE);
        assertTrue(canvas.shows(expected), "Missing " + expected + " in " + canvas.joined());
    }

    private static void assertArrows(MenuLayout layout, int previous, int next) {
        List<Integer> arrows = layout.cells().stream().map(Cell::slot)
                .filter(slot -> List.of(48, 50, RtpView.LOCAL_PREVIOUS, RtpView.LOCAL_NEXT).contains(slot)).toList();
        assertEquals(IntStream.of(previous, next).filter(slot -> slot != NONE).boxed().toList(), arrows);
    }

    private static int colorOnCard(ViewCanvas canvas, MenuLayout layout, int slot, String value) {
        return onCard(canvas, layout, slot).stream().filter(text -> text.value().equals(value)).findFirst().orElseThrow().color();
    }

    private int colorOnCard(MenuLayout layout, int slot, String value) {
        return colorOnCard(draw(NONE), layout, slot, value);
    }

    private static List<ViewCanvas.Text> onCard(ViewCanvas canvas, MenuLayout layout, int slot) {
        Rect card = box(cell(layout, slot));
        return canvas.texts.stream().filter(text -> text.area().equals(text.area().intersect(card))).toList();
    }

    /** The rule of the menu for the arrow keys: the nearest middle to the right, where a step aside counts three times. */
    private static int rightOf(MenuLayout layout, int slot, Integer... skipped) {
        Rect from = box(cell(layout, slot));
        return layout.cells().stream().filter(cell -> !List.of(skipped).contains(cell.slot()) && middleX(box(cell)) > middleX(from))
                .min(Comparator.comparingInt(cell -> middleX(box(cell)) - middleX(from) + 3 * Math.abs(middleY(box(cell)) - middleY(from))))
                .orElseThrow().slot();
    }

    private static int middleX(Rect box) {
        return box.x() + box.width() / 2;
    }

    private static int middleY(Rect box) {
        return box.y() + box.height() / 2;
    }

    private static boolean changed(ViewCanvas resting, ViewCanvas pointed, Rect box) {
        return !inside(resting, box).equals(inside(pointed, box));
    }

    private static List<ViewCanvas.Fill> inside(ViewCanvas canvas, Rect box) {
        return canvas.fills.stream().filter(fill -> fill.area().equals(fill.area().intersect(box))).toList();
    }

    private static Rect scene(ViewCanvas canvas) {
        return canvas.fills.stream().filter(fill -> fill.color() == SKY).findFirst().orElseThrow().area();
    }

    private static boolean overlap(Rect one, Rect other) {
        Rect shared = one.intersect(other);
        return shared.width() > 0 && shared.height() > 0;
    }

    private MenuLayout arrange(Rect area, List<MenuEntry> entries, int page) {
        return picker.arrange(area, entries, "", page, null, false);
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        picker.draw(canvas, ViewCanvas.FONT, RtpPickerTest::stack, pointed, NETHER);
        return canvas;
    }

    private static ItemStack stack(int slot) {
        return new ItemStack(slot == 22 ? Items.BARRIER : Items.SCULK);
    }

    private static List<Cell> cards(MenuLayout layout) {
        return layout.cells().stream().filter(cell -> cell.slot() < 45).toList();
    }

    @Nullable
    private static Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElse(null);
    }

    private static Rect box(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, slot < 45 ? MenuKind.Role.CARD : MenuKind.Role.CONTROL);
    }

    private static List<MenuEntry> menu(int count, String terms, int page, int pages, int total) {
        return menu(count, terms, page, pages, total + " destinations");
    }

    /** The first page starts with the names of the sketch, after that they get their slot. */
    private static List<MenuEntry> menu(int count, String terms, int page, int pages, String total) {
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < count; slot++) {
            String name = NAMES.get(slot % NAMES.size());
            entries.add(entry(slot, slot < NAMES.size() ? name : name + " " + slot, "Structure from Minecraft\n" + terms));
        }
        entries.add(entry(45, "Back", ""));
        entries.add(entry(46, "Search", "Find a biome or structure by name"));
        if (page > 1) {
            entries.add(entry(48, "Previous page", ""));
        }
        entries.add(entry(49, "Page " + page + " of " + pages, total + "\nBalance: 883 coins"));
        if (page < pages) {
            entries.add(entry(50, "Next page", ""));
        }
        entries.add(entry(52, "Mod: All", "Left click: next mod\nRight click: previous mod"));
        entries.add(entry(53, "Close", ""));
        return List.copyOf(entries);
    }

    private static List<MenuEntry> priced(String price, String balance) {
        return menu(3, PAID.replace("25 coins", price), 1, 1, 3).stream()
                .map(entry -> entry.slot() == 49 ? entry(49, entry.name(), "3 destinations\nBalance: " + balance) : entry).toList();
    }

    private static List<MenuEntry> hard() {
        String name = "A Remarkably Long Destination Name That Never Fits Anywhere";
        String terms = "Price: 9,999,999,999,999.99 coins\nCooldown: 364d 23h 59m 59s\nClick to teleport";
        List<MenuEntry> entries = new ArrayList<>(menu(45, terms, 9999, 99999, "4,499,955 destinations"));
        entries.replaceAll(entry -> switch (entry.slot()) {
            case 49 -> entry(49, entry.name(), "4,499,955 destinations\nBalance: 9,999,999,999,998.98 coins");
            case 52 -> entry(52, "Mod: " + name, entry.lore());
            default -> entry.slot() < 45 && entry.slot() % 2 == 0
                    ? entry(entry.slot(), name, "Structure from " + name + "\n" + entry.lore()) : entry;
        });
        return entries;
    }

    private static List<MenuEntry> empty() {
        List<MenuEntry> entries = new ArrayList<>(menu(0, PAID, 1, 1, 0));
        entries.addFirst(entry(22, "Nothing to show", ""));
        return List.copyOf(entries);
    }
}
