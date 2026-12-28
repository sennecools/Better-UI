package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class EconomyViewTest {
    private static final Rect LARGE = content(960, 540);
    private static final Font NARROW = ViewCanvas.font(new Narrow());
    private static final List<Rect> AREAS = List.of(LARGE, content(667, 393), content(480, 270), content(427, 240),
            content(320, 240), new Rect(13, 48, 244, 130), new Rect(13, 48, 228, 130));
    private static final List<Integer> LINKS = List.of(10, 11, 12, 14, 16);
    private static final String FORBIDDEN = "You don't have permission";
    private static final String COINS = "2,500 coins";

    private RaceCard race;
    private EconomyView view;
    private MenuLayout layout;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void create() {
        race = new RaceCard();
        view = new EconomyView(race);
    }

    @Test
    void theOwnersWindowShowsTheSketch() {
        arrange(LARGE, menu(COINS));
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, "Steve", "2,500", "coins", "Buy and sell", "Earn and play", "Market", "Player and server shops", "My shop",
                "Manage your listings", "Inbox", "Claim waiting items", "Daily reward", "Claim and see your streak", "Coinflip",
                "Bet against other players");
        assertFalse(canvas.joined().contains("Close"), "The cross of the window does that");
        assertEquals(3, canvas.text("2,500").scale());
        assertEquals(1.5F, canvas.text("coins").scale());
        assertEquals(UiPalette.GOLD, canvas.color("2,500"));
        for (String name : List.of("Market", "My shop", "Inbox", "Daily reward", "Coinflip")) {
            assertEquals(2, canvas.text(name).scale(), name);
        }
        assertEquals(5, canvas.icons(Icon.RIGHT).size());
        assertTrue(view.ownHeading());
        assertNull(view.searchFrame());
        assertNull(layout.pager());
    }

    @Test
    void thePicturesAreRealItemsAndTheStallHasTheHeadThatWasSent() {
        arrange(LARGE, menu(COINS));
        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> slot == 4 ? head : ItemStack.EMPTY, -1);
        Rect stall = box(11);
        assertEquals(1, canvas.stacks.stream().filter(stack -> stack.stack() == head).count());
        assertTrue(canvas.stacks.stream().filter(stack -> stack.stack() == head).allMatch(stack -> inside(stack.area(), stall)));
        assertEquals(8, canvas.stacks.stream().filter(stack -> inside(stack.area(), box(10))).count());
        assertTrue(canvas.stacks.stream().anyMatch(stack -> stack.stack().is(Items.ENDER_CHEST) && inside(stack.area(), box(12))));
        assertEquals(1, canvas.stacks.stream().filter(stack -> stack.stack().is(Items.CHEST) && inside(stack.area(), box(14))).count());
    }

    @Test
    void everyLinkSendsItsOwnSlotAndOnlyForAPlainClick() {
        arrange(LARGE, menu(COINS));
        assertEquals(List.of(10, 11, 12, 14, 16, 4), layout.cells().stream().map(Cell::slot).toList());
        for (int slot : LINKS) {
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(slot, view.press(slot, 1, false));
            assertEquals(-1, view.press(slot, 0, true));
        }
        for (int slot : new int[]{4, 22, 13, 15, 0, 1000}) {
            assertEquals(-1, view.press(slot, 0, false));
        }
    }

    @Test
    void nothingAnswersBeforeAnythingIsShown() {
        assertEquals(-1, view.press(10, 0, false));
        assertEquals(List.of(), view.describe(10, slot -> ItemStack.EMPTY));
        assertTrue(draw(-1).all().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 11, 12, 14, 16})
    void aLinkWithoutPermissionSaysSoAndDoesNothing(int slot) {
        arrange(LARGE, menu(COINS, slot));
        ViewCanvas canvas = draw(slot);
        assertEquals(1, canvas.texts.stream().filter(text -> text.value().equals(FORBIDDEN)).count());
        assertEquals(UiPalette.RED, canvas.color(FORBIDDEN));
        assertEquals(4, canvas.icons(Icon.RIGHT).size());
        assertEquals(-1, view.press(slot, 0, false));
        assertEquals(FORBIDDEN, view.describe(slot, id -> ItemStack.EMPTY).getLast());
        assertFalse(canvas.fills.stream().anyMatch(fill -> fill.color() == UiPalette.HOVER), "A closed door does not light up");
        assertTrue(canvas.fills.stream().anyMatch(fill -> fill.z() == 200 && inside(fill.area(), box(slot))), "Its picture is dim");
        for (int other : LINKS) {
            assertEquals(other == slot ? -1 : other, view.press(other, 0, false));
        }
    }

    @Test
    void aClosedDoorOpensWhenTheServerSendsItAgain() {
        arrange(LARGE, menu(COINS, 16));
        assertEquals(-1, view.press(16, 0, false));
        arrange(LARGE, menu("3,000 coins"));
        assertEquals(16, view.press(16, 0, false));
        assertShows(draw(-1), "3,000");
    }

    @Test
    void onlyThePointedDoorLightsUp() {
        arrange(LARGE, menu(COINS));
        assertFalse(draw(-1).fills.stream().anyMatch(fill -> fill.color() == UiPalette.HOVER));
        for (int slot : LINKS) {
            ViewCanvas canvas = draw(slot);
            List<Rect> lit = canvas.fills.stream().filter(fill -> fill.color() == UiPalette.HOVER).map(ViewCanvas.Fill::area).toList();
            assertFalse(lit.isEmpty());
            assertTrue(lit.stream().allMatch(area -> inside(area, box(slot))));
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"2,500 coins | 2,500 | coins", "1 coin | 1 | coin", "$2,500.75 | $2,500.75 | ", "0 | 0 | ",
            "a lot | a lot | "})
    void theBalanceIsWrittenAsTheServerSentIt(String balance, String amount, String unit) {
        arrange(LARGE, menu(balance));
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, amount);
        assertEquals(unit != null, canvas.shows("coins") || canvas.shows("coin"));
        assertEquals(List.of("Steve", "Balance: " + balance), view.describe(4, slot -> ItemStack.EMPTY));
    }

    @Test
    void anotherTextOfTheServerIsShownAsItIs() {
        List<MenuEntry> entries = menu(COINS);
        entries.replaceAll(entry -> entry.slot() == 12 ? entry(12, "Inbox", "3 items are waiting") : entry);
        arrange(LARGE, entries);
        assertShows(draw(-1), "3 items are waiting");
        assertEquals(List.of("Inbox", "3 items are waiting"), view.describe(12, slot -> ItemStack.EMPTY));
    }

    @Test
    void theNarratorNamesEveryDoor() {
        arrange(AREAS.getLast(), menu(COINS));
        assertEquals(List.of("Market", "Player and server shops"), view.describe(10, slot -> ItemStack.EMPTY));
        assertEquals(List.of("Daily reward", "Claim and see your streak"), view.describe(14, slot -> ItemStack.EMPTY));
        assertEquals(List.of(), view.describe(22, slot -> ItemStack.EMPTY));
    }

    @Test
    void everythingFitsAtEverySizeInBothFonts() {
        for (Rect area : AREAS) {
            for (Font font : List.of(ViewCanvas.FONT, NARROW)) {
                for (String balance : List.of("0 coins", COINS, "$999,999.00", "92,233,720,368,547,758.07 coins")) {
                    for (int[] closed : new int[][]{{}, {10, 11, 12, 14, 16}}) {
                        assertFits(area, font, balance, closed);
                    }
                }
            }
        }
    }

    @Test
    void aServerWithGamesShowsThemInsteadOfCoinflip() {
        List<MenuEntry> entries = games("Play against other players");
        assertTrue(EconomyView.supports(entries));
        arrange(LARGE, entries);
        ViewCanvas canvas = draw(16);
        assertShows(canvas, "Games", "Play against other players");
        assertFalse(canvas.shows("Coinflip"));
        assertTrue(canvas.fills.stream().anyMatch(fill -> fill.color() == FourView.HOLE && inside(fill.area(), box(16))), "The board");
        assertEquals(1, race.boxes.size());
        assertTrue(inside(race.boxes.getFirst(), box(16)), "The race");
        assertEquals(List.of(10, 11, 12, 14, 16, 4), layout.cells().stream().map(Cell::slot).toList());
        assertEquals(16, view.press(16, 0, false));
        assertEquals(List.of("Games", "Play against other players"), view.describe(16, slot -> ItemStack.EMPTY));

        arrange(LARGE, games(FORBIDDEN));
        assertShows(draw(16), "Games", FORBIDDEN);
        assertEquals(-1, view.press(16, 0, false));

        assertFalse(EconomyView.supports(with(entries, entry(15, "Coinflip", "Wager against other players"))));
    }

    @Test
    void gamesFitAtEverySizeInBothFonts() {
        for (Rect area : AREAS) {
            for (Font font : List.of(ViewCanvas.FONT, NARROW)) {
                arrange(area, games("Play against other players"));
                ViewCanvas canvas = draw(font, -1);
                canvas.assertInside(area);
                canvas.assertTextsApart();
                assertShows(canvas, "Games");
            }
        }
    }

    @Test
    void unknownItemsKeepTheOrdinaryCards() {
        List<MenuEntry> known = menu(COINS);
        assertTrue(EconomyView.supports(known));
        for (MenuEntry entry : known) {
            assertFalse(EconomyView.supports(known.stream().filter(other -> other != entry).toList()), "Without " + entry.name());
        }
        assertFalse(EconomyView.supports(with(known, entry(13, "Trade", "Trade with a player"))), "A new link must stay reachable");
        assertFalse(EconomyView.supports(replaced(known, entry(16, "Lottery", "Buy a ticket"))));
        assertFalse(EconomyView.supports(replaced(known, entry(22, "Back", ""))));
        assertFalse(EconomyView.supports(replaced(known, entry(4, "Steve", ""))));
        assertFalse(EconomyView.supports(replaced(known, entry(4, "Steve", "Balance: "))));
        assertFalse(EconomyView.supports(replaced(known, entry(4, "Steve", "Balance: 5 coins\nOn hold: 2 coins"))));
        assertFalse(EconomyView.supports(List.of(entry(13, "Economy unavailable", ""), entry(22, "Close", ""))));
        assertFalse(EconomyView.supports(List.of()));
        assertTrue(arrange(LARGE, List.of()).cells().isEmpty());
    }

    private void assertFits(Rect area, Font font, String balance, int... closed) {
        String what = area + " " + balance + " closed " + closed.length;
        arrange(area, menu(balance, closed));
        ViewCanvas canvas = draw(font, -1);
        canvas.assertInside(area);
        canvas.assertTextsApart();
        DailyCalendar.Money money = DailyCalendar.Money.of(balance);
        assertTrue(canvas.shows(money.before() + money.number()), what);
        for (Set<String> names : List.of(Set.of("Market"), Set.of("My shop"), Set.of("Inbox"), Set.of("Daily reward", "Daily"),
                Set.of("Coinflip"))) {
            assertTrue(names.stream().anyMatch(canvas::shows), what + " misses " + names + " in " + canvas.joined());
        }
        assertEquals(13, canvas.stacks.size(), what);
        List<Cell> cells = layout.cells();
        assertEquals(6, cells.size());
        for (int i = 0; i < cells.size(); i++) {
            Rect cell = rect(cells.get(i));
            assertEquals(cell, cell.intersect(area), what);
            assertTrue(cell.width() >= 16 && cell.height() >= 16, what + " " + cells.get(i));
            for (Cell other : cells.subList(i + 1, cells.size())) {
                Rect overlap = cell.intersect(rect(other));
                assertTrue(overlap.width() == 0 || overlap.height() == 0, what + " " + cells.get(i) + " covers " + other);
            }
        }
    }

    private static List<MenuEntry> menu(String balance, int... closed) {
        List<MenuEntry> entries = new ArrayList<>(List.of(
                entry(4, "Steve", "Balance: " + balance),
                entry(10, "Market", "Browse player and server shops"),
                entry(11, "My Shop", "Manage your listings"),
                entry(12, "Inbox", "Claim waiting items"),
                entry(14, "Daily Reward", "Claim and view your streak"),
                entry(16, "Coinflip", "Wager against other players"),
                entry(22, "Close", "")));
        for (int slot : closed) {
            entries.replaceAll(entry -> entry.slot() == slot ? entry(slot, entry.name(), FORBIDDEN) : entry);
        }
        return entries;
    }

    private static List<MenuEntry> games(String lore) {
        return replaced(menu(COINS), entry(16, "Games", lore));
    }

    private static List<MenuEntry> replaced(List<MenuEntry> entries, MenuEntry replacement) {
        return entries.stream().map(entry -> entry.slot() == replacement.slot() ? replacement : entry).toList();
    }

    private static List<MenuEntry> with(List<MenuEntry> entries, MenuEntry extra) {
        List<MenuEntry> all = new ArrayList<>(entries);
        all.add(extra);
        return all;
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.ECONOMY.role("Economy Menu", 3, slot));
    }

    private MenuLayout arrange(Rect area, List<MenuEntry> entries) {
        layout = view.arrange(area, entries, "", 0);
        return layout;
    }

    private Rect box(int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().map(EconomyViewTest::rect).orElseThrow();
    }

    private ViewCanvas draw(int pointed) {
        return draw(ViewCanvas.FONT, pointed);
    }

    private ViewCanvas draw(Font font, int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> new ItemStack(Items.PLAYER_HEAD), pointed);
        return canvas;
    }

    private static void assertShows(ViewCanvas canvas, String... texts) {
        for (String text : texts) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
    }

    private static boolean inside(Rect part, Rect whole) {
        return part.equals(part.intersect(whole));
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static Rect content(int width, int height) {
        return ModalShell.of(width, height).content();
    }

    /** One pixel narrower than the characters of {@link ViewCanvas#FONT}, as in the modern style. */
    private static final class Narrow extends FontSet {
        private Narrow() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return (GlyphInfo.SpaceGlyphInfo) () -> 5;
        }
    }
}
