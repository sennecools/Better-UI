package com.senne.betterui;

import com.senne.betterui.MenuKind.Role;
import com.senne.betterui.MenuLayout.Cell;
import net.minecraft.world.inventory.ClickType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class MenuLayoutTest {
    private static final int MIN_WIDTH = 320;
    private static final int MIN_HEIGHT = 240;
    private static final int CHEST_SLOTS = 54;
    private static final String ANY_TITLE = "Some other chest";

    static Stream<Arguments> kindsAndScreens() {
        int[][] screens = {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {854, 480}, {960, 540}, {1920, 1080}, {3840, 2160}};
        return Stream.of(MenuKind.values()).flatMap(kind -> Stream.of(screens)
                .map(screen -> arguments(kind, screen[0], screen[1])));
    }

    @ParameterizedTest(name = "{0} {1}x{2}")
    @MethodSource("kindsAndScreens")
    void everyRoleSplitStaysOnScreenWithoutOverlap(MenuKind kind, int width, int height) {
        int[] counts = {0, 1, 2, 5, 9, 14, 18, 27, 36, 45, 53, 54};
        for (int sidebar : counts) {
            for (int controls : counts) {
                for (int cards : counts) {
                    int total = sidebar + controls + cards;
                    if (total <= CHEST_SLOTS) {
                        assertUsable(ANY_TITLE, kind, width, height, menu(sidebar, cards, controls));
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(MenuKind.class)
    void sidebarAndControlsStayOnEveryPageAndIgnoreTheSearch(MenuKind kind) {
        List<MenuEntry> entries = menu(9, 36, 9);
        List<Integer> fixed = entries.stream().filter(entry -> entry.role() != Role.CARD).map(MenuEntry::slot).toList();

        int pages = compute(kind, entries, "", 0).pages();
        for (int page = 0; page < pages; page++) {
            assertTrue(slots(compute(kind, entries, "", page)).containsAll(fixed));
        }
        assertEquals(fixed, slots(compute(kind, entries, "matches nothing", 0)).stream().sorted().toList());
    }

    @ParameterizedTest
    @EnumSource(MenuKind.class)
    void hiddenEntriesAreNeverPlaced(MenuKind kind) {
        MenuLayout layout = compute(kind, List.of(entry(3, Role.HIDDEN), entry(12, Role.CARD)), "", 0);

        assertEquals(List.of(12), slots(layout));
    }

    @ParameterizedTest
    @EnumSource(MenuKind.class)
    void anEmptyMenuHasOneEmptyPage(MenuKind kind) {
        assertEquals(new MenuLayout(List.of(), 0, 1, null), compute(kind, List.of(), "", 0));
    }

    @Test
    void aSinglePageLeavesTheWholeContentToTheMenu() {
        List<MenuEntry> entries = menu(0, 4, 3);
        MenuLayout layout = compute(MenuKind.SHOP, entries, "", 0);

        assertNull(layout.pager());
        assertEquals(ModalShell.NAV_HEIGHT + 10, cells(layout, entries, Role.CARD).getFirst().y());
        assertEquals(MIN_HEIGHT - 10, bottom(cells(layout, entries, Role.CONTROL).getFirst()));
    }

    @ParameterizedTest
    @EnumSource(MenuKind.class)
    void thePagerStaysBelowTheCardsOnEveryPage(MenuKind kind) {
        List<MenuEntry> entries = menu(0, 45, 9);
        MenuLayout first = compute(kind, entries, "", 0);

        assertTrue(first.pages() > 1);
        for (int page = 0; page < first.pages(); page++) {
            MenuLayout layout = compute(kind, entries, "", page);
            assertEquals(first.pager(), layout.pager());
            assertTrue(cells(layout, entries, Role.CARD).stream().allMatch(card -> bottom(card) <= layout.pager().y()));
        }
    }

    @ParameterizedTest
    @EnumSource(MenuKind.class)
    void pageIsClampedToTheAvailablePages(MenuKind kind) {
        List<MenuEntry> entries = menu(0, 45, 9);
        MenuLayout first = compute(kind, entries, "", 0);
        MenuLayout last = compute(kind, entries, "", first.pages() - 1);

        assertTrue(first.pages() > 1);
        assertEquals(first, compute(kind, entries, "", Integer.MIN_VALUE));
        assertEquals(last, compute(kind, entries, "", Integer.MAX_VALUE));
        assertEquals(first.pages() - 1, last.page());
        assertEquals(0, compute(kind, entries, "entry 44", last.page()).page());
    }

    @ParameterizedTest
    @ValueSource(strings = {"diamond", "  DIAMOND  ", "sword diamond", "price: 250", "diamond 250", "SHARPNESS"})
    void searchMatchesNamesAndLoreAndKeepsTheChestSlot(String query) {
        assertEquals(List.of(31), slots(compute(MenuKind.SHOP, shop(), query, 0)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t"})
    void aBlankSearchShowsEverything(String query) {
        assertEquals(List.of(4, 31, 40), slots(compute(MenuKind.SHOP, shop(), query, 0)));
    }

    @Test
    void searchTreatsRegexCharactersLiterally() {
        assertEquals(List.of(), slots(compute(MenuKind.SHOP, shop(), ".*", 0)));
        assertEquals(List.of(40), slots(compute(MenuKind.SHOP, shop(), "[rare]", 0)));
    }

    @ParameterizedTest
    @EnumSource(MenuKind.class)
    void cardsKeepTheirSizeWhileSearching(MenuKind kind) {
        List<MenuEntry> entries = menu(0, 45, 9);
        Cell card = cell(compute(kind, entries, "", 0), kind == MenuKind.DAILY ? 9 : 0);
        Cell found = cell(compute(kind, entries, "entry 40", 0), 40);

        assertEquals(card.width(), found.width());
        assertEquals(card.height(), found.height());
    }

    @ParameterizedTest(name = "{0} {1}x{2}")
    @CsvSource({"Marketplace, 320, 240", "Marketplace, 640, 360", "Marketplace, 1920, 1080",
            "RTP Hub, 320, 240", "RTP Hub, 640, 360", "RTP Hub, 1920, 1080"})
    void menusWithTheirOwnViewFallBackToTheGenericLayout(String title, int width, int height) {
        List<MenuEntry> entries = full(title, 6);
        MenuKind kind = MenuKind.detect(title, 6);

        assertEquals(MenuLayout.compute(ANY_TITLE, kind, width, height, entries, "", 0),
                MenuLayout.compute(title, kind, width, height, entries, "", 0));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "427, 240", "640, 360", "1920, 1080"})
    void dailyChallengesHideTheirRerollsAndKeepRoomForTheButton(int width, int height) {
        List<MenuEntry> entries = List.of(entry(0, Role.CONTROL), entry(4, Role.SIDEBAR),
                challenge(12, "Mine stone"), challenge(14, "Catch fish"), reroll(21, "Mine stone"), reroll(23, "Catch fish"),
                challenge(31, "Bonus: Craft bread"), reroll(40, "Bonus: Craft bread"));

        assertEquals(List.of(12, 14, 31), challengesOnAllPages("Daily Challenges", width, height, entries));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "427, 240", "640, 360", "1920, 1080"})
    void todayKeepsBonusChallengesThatSitBelowOthers(int width, int height) {
        List<MenuEntry> entries = new ArrayList<>(real("Today", 5, 0, 4, 10, 12, 14, 16));
        entries.addAll(List.of(challenge(21, "Mine stone"), challenge(22, "Catch fish"), challenge(23, "Craft bread"),
                challenge(30, "Bonus: Kill zombies"), challenge(31, "Bonus: Play"), challenge(32, "Bonus: Catch")));
        entries.addAll(real("Today", 5, 40));

        assertEquals(List.of(21, 22, 23, 30, 31, 32), challengesOnAllPages("Today", width, height, entries));
    }

    @Test
    void sidebarIsOneLabelledColumnWhenThereIsRoom() {
        List<MenuEntry> entries = menu(8, 30, 3);
        List<Cell> sidebar = cells(MenuLayout.compute(ANY_TITLE, MenuKind.SHOP, 640, 360, entries, "", 0), entries, Role.SIDEBAR);

        assertEquals(1, sidebar.stream().map(Cell::x).distinct().count());
        assertTrue(sidebar.getFirst().width() > 80);
    }

    @ParameterizedTest
    @CsvSource({"Marketplace, 6", "Shops, 6", "Categories, 3", "Listing, 4", "My shop, 6", "Confirm purchase, 3",
            "Economy Menu, 3", "Coinflip Lobby, 6", "Daily Rewards, 3", "Daily Rewards, 6", "Level, 3", "Today, 5",
            "Daily Challenges, 5", "RTP Hub, 6", "Block limits, 6", "Some other chest, 6"})
    void fullServerMenusStayUsable(String title, int rows) {
        for (int[] screen : new int[][]{{320, 240}, {427, 240}, {640, 360}, {1920, 1080}}) {
            ModalShell shell = ModalShell.of(screen[0], screen[1]);
            assertUsable(title, MenuKind.detect(title, rows), shell.width(), shell.height(), full(title, rows));
        }
    }

    @Test
    void controlsSitBelowTheCardsInSlotOrder() {
        List<MenuEntry> entries = menu(0, 45, 5);
        MenuLayout layout = compute(MenuKind.SHOP, entries, "", 0);
        List<Cell> controls = cells(layout, entries, Role.CONTROL);
        int cardBottom = cells(layout, entries, Role.CARD).stream().mapToInt(card -> card.y() + card.height()).max().orElseThrow();

        assertEquals(1, controls.stream().map(Cell::y).distinct().count());
        assertTrue(controls.getFirst().y() > cardBottom);
        for (int index = 1; index < controls.size(); index++) {
            assertTrue(controls.get(index).slot() > controls.get(index - 1).slot());
            assertTrue(controls.get(index).x() > controls.get(index - 1).x());
        }
    }

    @Test
    void levelingUsesOneWideColumnOnSmallScreensAndTwoOnLargeOnes() {
        List<MenuEntry> entries = menu(0, 6, 0);

        assertEquals(1, columns(inModal("Level", 3, 320, 240, entries, 0)));
        assertEquals(2, columns(inModal("Level", 3, 640, 360, entries, 0)));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "427, 240", "640, 360", "1920, 1080"})
    void todayShowsSummaryThenChallengeHeaderThenChallenges(int width, int height) {
        List<MenuEntry> entries = real("Today", 5, 0, 4, 10, 12, 14, 16, 21, 22, 23, 30, 31, 32, 40);
        MenuLayout layout = inModal("Today", 5, width, height, entries, 0);
        List<Cell> summary = List.of(cell(layout, 10), cell(layout, 14), cell(layout, 12));
        Cell header = cell(layout, 16);

        for (Cell stat : summary) {
            assertEquals(summary.getFirst().y(), stat.y());
            assertTrue(stat.height() >= 24 && stat.height() <= 32, () -> "summary height " + stat);
            assertTrue(header.y() >= bottom(stat));
        }
        assertTrue(right(summary.get(0)) <= summary.get(1).x() && right(summary.get(1)) <= summary.get(2).x());
        assertTrue(header.height() >= 12 && header.height() <= 16, () -> "header height " + header);
        assertTrue(header.x() <= summary.getFirst().x() && right(header) >= right(summary.getLast()));

        List<Integer> reached = new ArrayList<>();
        for (int page = 0; page < layout.pages(); page++) {
            MenuLayout shown = inModal("Today", 5, width, height, entries, page);
            assertTrue(slots(shown).containsAll(List.of(0, 4, 10, 12, 14, 16, 40)));
            List<Cell> challenges = shown.cells().stream().filter(cell -> cell.slot() >= 18 && cell.slot() <= 35).toList();
            challenges.forEach(cell -> assertTrue(cell.y() >= bottom(header), () -> cell + " is above the challenge header"));
            reached.addAll(challenges.stream().map(Cell::slot).toList());
        }
        assertEquals(List.of(21, 22, 23, 30, 31, 32), reached);
    }

    @Test
    void todayLoadingNoticeSitsBelowTheChallengeHeader() {
        MenuLayout layout = inModal("Today", 5, 640, 360, real("Today", 5, 0, 4, 10, 12, 14, 16, 22, 40), 0);

        assertTrue(cell(layout, 22).y() >= bottom(cell(layout, 16)));
    }

    @ParameterizedTest
    @CsvSource({"320, 240", "640, 360", "1920, 1080"})
    void dailyKeepsSevenDaysPerWeekBelowTheClaimRow(int width, int height) {
        List<MenuEntry> entries = new ArrayList<>(List.of(entry(0, Role.CONTROL), entry(4, Role.CARD), entry(8, Role.SIDEBAR)));
        IntStream.range(0, 14).forEach(day -> entries.add(entry(9 + day / 7 * 9 + 1 + day % 7, Role.CARD)));
        MenuLayout layout = inModal("Daily Rewards", 4, width, height, entries, 0);
        MenuLayout last = inModal("Daily Rewards", 4, width, height, entries, layout.pages() - 1);

        assertTrue(cell(layout, 10).y() >= cell(layout, 4).y() + cell(layout, 4).height());
        for (int day = 0; day < 7; day++) {
            assertEquals(cell(layout, 10).y(), cell(layout, 10 + day).y());
            assertEquals(cell(layout, 10 + day).x(), cell(last, 19 + day).x());
        }
    }

    @Test
    void dailyClaimStaysOnEveryPageButIsSearchable() {
        List<MenuEntry> entries = new ArrayList<>(List.of(entry(4, Role.CARD)));
        IntStream.range(9, 54).forEach(slot -> entries.add(entry(slot, Role.CARD)));
        MenuLayout first = compute(MenuKind.DAILY, entries, "", 0);

        assertTrue(first.pages() > 1);
        assertTrue(slots(compute(MenuKind.DAILY, entries, "", first.pages() - 1)).contains(4));
        assertEquals(List.of(20), slots(compute(MenuKind.DAILY, entries, "entry 20", 0)));
        assertEquals(List.of(4), slots(compute(MenuKind.DAILY, List.of(entry(4, Role.CARD), entry(13, Role.CARD)), "entry 4", 0)));
    }

    @ParameterizedTest
    @CsvSource({"0, false, PICKUP", "1, false, PICKUP", "0, true, QUICK_MOVE", "1, true, QUICK_MOVE"})
    void leftAndRightClicksReachTheServer(int button, boolean shift, ClickType expected) {
        assertEquals(expected, MenuLayout.click(button, shift));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 2, 3, 7})
    void otherMouseButtonsDoNothing(int button) {
        assertNull(MenuLayout.click(button, false));
        assertNull(MenuLayout.click(button, true));
    }

    private static void assertUsable(String title, MenuKind kind, int width, int height, List<MenuEntry> entries) {
        MenuLayout first = MenuLayout.compute(title, kind, width, height, entries, "", 0);
        List<Integer> reached = new ArrayList<>();
        for (int page = 0; page < first.pages(); page++) {
            MenuLayout layout = MenuLayout.compute(title, kind, width, height, entries, "", page);
            assertEquals(page, layout.page());
            assertEquals(first.pages(), layout.pages());
            assertCellsFit(title, layout, width, height, () -> title + " " + kind + " " + width + "x" + height + " " + entries);
            reached.addAll(slots(layout));
        }
        assertEquals(entries.stream().map(MenuEntry::slot).toList(), reached.stream().distinct().sorted().toList());
    }

    private static void assertCellsFit(String title, MenuLayout layout, int width, int height, Supplier<String> menu) {
        List<Cell> cells = layout.cells();
        HubLayout.Rect pager = layout.pager();
        assertEquals(layout.pages() > 1, pager != null, menu);
        if (pager != null) {
            assertTrue(pager.x() >= MenuLayout.MARGIN && pager.right() <= width - MenuLayout.MARGIN && pager.height() >= FlatButton.HEIGHT
                    && pager.y() >= MenuLayout.TOP && pager.bottom() <= height - MenuLayout.MARGIN, () -> pager + " leaves the content in " + menu.get());
        }
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            assertTrue(cell.width() >= 18 && cell.height() >= minHeight(title, cell.slot()), () -> cell + " is too small in " + menu.get());
            assertTrue(cell.x() >= MenuLayout.MARGIN && cell.x() + cell.width() <= width - MenuLayout.MARGIN
                    && cell.y() >= MenuLayout.TOP && cell.y() + cell.height() <= height - MenuLayout.MARGIN, () -> cell + " leaves the content in " + menu.get());
            assertTrue(pager == null || right(cell) <= pager.x() || cell.x() >= pager.right() || bottom(cell) <= pager.y() || cell.y() >= pager.bottom(),
                    () -> cell + " overlaps the pager in " + menu.get());
            for (Cell other : cells.subList(i + 1, cells.size())) {
                assertTrue(cell.x() + cell.width() <= other.x() || other.x() + other.width() <= cell.x()
                        || cell.y() + cell.height() <= other.y() || other.y() + other.height() <= cell.y(),
                        () -> cell + " overlaps " + other + " in " + menu.get());
            }
        }
    }

    private static List<Integer> challengesOnAllPages(String title, int width, int height, List<MenuEntry> entries) {
        List<Integer> reached = new ArrayList<>();
        int pages = inModal(title, 5, width, height, entries, 0).pages();
        for (int page = 0; page < pages; page++) {
            for (Cell cell : cells(inModal(title, 5, width, height, entries, page), entries, Role.CARD)) {
                if (!title.equals("Today") || cell.slot() >= 18) {
                    assertTrue(cell.height() >= 44 && cell.height() <= 52, () -> "challenge height " + cell);
                    reached.add(cell.slot());
                }
            }
        }
        return reached;
    }

    private static MenuLayout compute(MenuKind kind, List<MenuEntry> entries, String query, int page) {
        return MenuLayout.compute(ANY_TITLE, kind, MIN_WIDTH, MIN_HEIGHT, entries, query, page);
    }

    private static MenuLayout inModal(String title, int rows, int screenWidth, int screenHeight, List<MenuEntry> entries, int page) {
        ModalShell shell = ModalShell.of(screenWidth, screenHeight);
        return MenuLayout.compute(title, MenuKind.detect(title, rows), shell.width(), shell.height(), entries, "", page);
    }

    // The text-only challenge header may be lower than a cell that has to fit an item.
    private static int minHeight(String title, int slot) {
        return title.equals("Today") && slot == 16 ? 12 : 18;
    }

    private static List<MenuEntry> real(String title, int rows, int... slots) {
        MenuKind kind = MenuKind.detect(title, rows);
        return IntStream.of(slots).mapToObj(slot -> entry(slot, kind.role(title, rows, slot))).toList();
    }

    private static int right(Cell cell) {
        return cell.x() + cell.width();
    }

    private static int bottom(Cell cell) {
        return cell.y() + cell.height();
    }

    private static List<MenuEntry> menu(int sidebar, int cards, int controls) {
        return IntStream.range(0, sidebar + cards + controls)
                .mapToObj(slot -> entry(slot, slot < sidebar ? Role.SIDEBAR : slot < sidebar + cards ? Role.CARD : Role.CONTROL))
                .toList();
    }

    private static List<MenuEntry> full(String title, int rows) {
        MenuKind kind = MenuKind.detect(title, rows);
        return IntStream.range(0, rows * 9)
                .mapToObj(slot -> entry(slot, kind.role(title, rows, slot)))
                .filter(entry -> entry.role() != Role.HIDDEN)
                .toList();
    }

    private static List<MenuEntry> shop() {
        return List.of(new MenuEntry(4, "Oak Log", "Price: 5", Role.CARD),
                new MenuEntry(31, "Diamond Sword", "Sharpness V\nPrice: 250", Role.CARD),
                new MenuEntry(40, "Elytra [Rare]", "Price: 9000", Role.CARD));
    }

    private static MenuEntry challenge(int slot, String name) {
        return new MenuEntry(slot, name, "0 / 5\n----------\nReward: 50 XP", Role.CARD);
    }

    private static MenuEntry reroll(int slot, String challenge) {
        return new MenuEntry(slot, "Reroll: " + challenge,
                "Cost: free (daily free reroll)\nProgress on this challenge is lost\nClick to reroll", Role.CARD);
    }

    private static MenuEntry entry(int slot, Role role) {
        return new MenuEntry(slot, "Entry " + slot, "", role);
    }

    private static List<Integer> slots(MenuLayout layout) {
        return layout.cells().stream().map(Cell::slot).toList();
    }

    private static List<Cell> cells(MenuLayout layout, List<MenuEntry> entries, Role role) {
        List<Integer> wanted = entries.stream().filter(entry -> entry.role() == role).map(MenuEntry::slot).toList();
        return layout.cells().stream().filter(cell -> wanted.contains(cell.slot())).toList();
    }

    private static Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow();
    }

    private static long columns(MenuLayout layout) {
        return layout.cells().stream().map(Cell::x).distinct().count();
    }
}
