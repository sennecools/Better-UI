package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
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

class CoinGameViewTest {
    private static final Rect LARGE = content(960, 540);
    private static final String STAKE = "100 coins";
    private static final int BACK = 22;

    private CoinGameView view;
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
    void create() {
        millis = 1_000;
        Util.timeSource = () -> millis * 1_000_000;
        view = new CoinGameView(() -> "Alex");
    }

    @AfterEach
    void restoreClock() {
        Util.timeSource = System::nanoTime;
    }

    @Test
    void aFlipNamesBothSidesAndTheStakeThatWasSent() {
        ViewCanvas canvas = shown(LARGE, flipping("Heads", STAKE));

        for (String text : List.of("Flipping...", "Steve", "Wins on", "Heads", "You", "You win on", "Tails", "100 coins each",
                "You can close this. The result also comes in chat.")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals(STAKE)).count());
        assertEquals(UiPalette.GOLD, canvas.color("100 coins each"));
        assertEquals(UiPalette.TEXT, canvas.color("You can close this. The result also comes in chat."));
        assertTrue(canvas.shows("S") && canvas.shows("A"), "the heads of both players");
        assertFalse(canvas.shows("Back to lobby"));
        assertTrue(view.ownHeading());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Heads", "Tails"})
    void nothingTellsTheResultBeforeTheServerDoes(String face) {
        List<MenuEntry> entries = flipping(face, STAKE);
        ViewCanvas canvas = shown(LARGE, entries);

        assertFalse(CoinGameView.revealed(entries));
        String shown = canvas.joined();
        for (String word : List.of("won", "lost", "Lost", "Winner", "payout")) {
            assertFalse(shown.contains(word), word + " in " + shown);
        }
        assertEquals(List.of("Flipping...", "Stake: 100 coins"), view.describe(13, slot -> ItemStack.EMPTY));
        assertEquals("Stake: 100 coins", view.describe(11, slot -> ItemStack.EMPTY).getLast());
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 6, 20, 22, 24})
    void aPartOfTheResultIsNoResult(int missing) {
        for (boolean creator : new boolean[] {true, false}) {
            List<MenuEntry> entries = result(creator, STAKE);
            assertTrue(CoinGameView.revealed(entries));
            if (entries.removeIf(entry -> entry.slot() == missing)) {
                assertFalse(CoinGameView.revealed(entries));
                assertTrue(shown(LARGE, entries).shows("Flipping..."));
            }
        }
    }

    @Test
    void marksThatDisagreeWithTheCoinOrWithEachOtherAreNoResult() {
        List<MenuEntry> wrongSide = result(true, STAKE);
        wrongSide.replaceAll(entry -> entry.slot() == 13 ? entry(13, "Tails", "Stake: " + STAKE) : entry);
        assertFalse(CoinGameView.revealed(wrongSide));

        List<MenuEntry> bothWon = result(true, STAKE);
        bothWon.add(entry(6, "Winner", ""));
        bothWon.add(entry(24, "Winner", ""));
        assertFalse(CoinGameView.revealed(bothWon));
        assertFalse(CoinGameView.revealed(List.of()));
    }

    @ParameterizedTest
    @CsvSource({"Alex, false, Tails! You won", "Alex, true, Heads! You lost", "Steve, true, Heads! You won",
            "Steve, false, Tails! You lost", "Kai, true, Heads! Steve won", "'', false, Tails! Alex won"})
    void theHeadlineFollowsTheMarksOfTheServer(String self, boolean creatorWon, String headline) {
        view = new CoinGameView(() -> self);
        ViewCanvas canvas = shown(LARGE, result(creatorWon, STAKE));

        assertTrue(canvas.shows(headline), canvas.joined());
        assertTrue(canvas.shows("Lost 100 coins"));
        assertEquals(UiPalette.GREEN, canvas.color("Winner"));
        Rect winner = canvas.text("Winner").area();
        assertEquals(creatorWon, winner.x() < LARGE.x() + LARGE.width() / 2);
        assertEquals(1, canvas.icons(creatorWon ? Icon.LEFT : Icon.RIGHT).size(), "the coins go to the winner");
    }

    @Test
    void noAmountIsMadeUpForTheWinner() {
        ViewCanvas canvas = shown(LARGE, result(false, STAKE));

        assertFalse(canvas.joined().contains("200"), canvas.joined());
        assertEquals(List.of("Lost 100 coins"), canvas.texts.stream().map(ViewCanvas.Text::value)
                .filter(text -> text.contains("100")).toList());
        assertEquals(UiPalette.TEXT, canvas.color("The payout is in chat"));
        assertEquals(List.of("You", "You win on Tails", "Winner"), view.describe(15, slot -> ItemStack.EMPTY));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"$1,250.50|$1,250.50", "1 coin|1 coin", "2,500 €|2,500 €", "one hundred|one hundred",
            "4 gems|4 gems", "1|1 coin", "250|250 coins"})
    void everyCurrencyKeepsItsOwnText(String stake, String shown) {
        ViewCanvas canvas = shown(LARGE, flipping("Tails", stake));

        assertTrue(canvas.shows(shown + " each"), canvas.joined());
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals(shown)).count(), canvas.joined());
    }

    @Test
    void onlyAPlainClickOnBackIsSentAndOnlyWhenItIsThere() {
        assertEquals(-1, view.press(BACK, 0, false));
        assertEquals(List.of(11, 13, 15), slots(view.arrange(LARGE, flipping("Heads", STAKE), "", 0)));
        assertEquals(-1, view.press(BACK, 0, false));

        assertEquals(List.of(11, 13, 15, BACK), slots(view.arrange(LARGE, result(true, STAKE), "", 0)));
        Cell back = view.arrange(LARGE, result(true, STAKE), "", 0).cells().getLast();
        assertEquals(PageFrame.of(LARGE).answer(), new Rect(back.x(), back.y(), back.width(), back.height()));
        assertEquals(BACK, view.press(BACK, 0, false));
        assertEquals(-1, view.press(BACK, 0, true));
        for (int slot : new int[] {2, 11, 13, 15, 20}) {
            assertEquals(-1, view.press(slot, 0, false));
        }
    }

    @Test
    void unknownMenusKeepTheOrdinaryCards() {
        assertTrue(CoinGameView.supports(flipping("Heads", STAKE)));
        assertTrue(CoinGameView.supports(result(true, STAKE)));
        assertFalse(CoinGameView.supports(List.of()));
        for (MenuEntry other : List.of(entry(13, "Edge", "Stake: 100 coins"), entry(13, "Heads", "Pot: 200 coins"),
                entry(13, "Heads", "Stake: "), entry(15, "Alex", "Heads"), entry(15, "Alex", ""), entry(8, "Rematch", ""),
                entry(BACK, "Close", ""), entry(2, "Loser", ""))) {
            List<MenuEntry> entries = flipping("Heads", STAKE);
            entries.removeIf(entry -> entry.slot() == other.slot());
            entries.add(other);
            assertFalse(CoinGameView.supports(entries), other.toString());
        }
    }

    @Test
    void theCoinTurnsOnlyWhenTheServerTurnsIt() {
        view.arrange(LARGE, flipping("Heads", STAKE), "", 0);
        millis += 1_000;
        int resting = coinHeight();
        view.reset();
        view.arrange(LARGE, flipping("Heads", STAKE), "", 0);
        assertEquals(resting, coinHeight());

        view.arrange(LARGE, flipping("Tails", STAKE), "", 0);
        assertTrue(coinHeight() < resting);
        millis += 1_000;
        assertEquals(resting, coinHeight());

        view.arrange(LARGE, result(false, STAKE), "", 0);
        millis += 1_000;
        assertTrue(coinHeight() > resting, "the result lies open");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"960|540|$999,999,999.00", "667|393|$999,999,999.00", "480|270|$999,999,999.00",
            "960|540|999,999,999.00 coins", "667|393|999,999,999.00 coins", "480|270|999,999,999.00 coins"})
    void everythingFitsWithLongNamesAndAmounts(int width, int height, String stake) {
        Rect area = content(width, height);
        for (List<MenuEntry> entries : List.of(flipping("Heads", stake), result(true, stake), result(false, stake))) {
            entries.replaceAll(entry -> entry.slot() == 11 ? entry(11, "Sixteen_Letters_", "Heads") : entry);
            for (long wait : new long[] {0, 40, 2_000}) {
                view.arrange(area, entries, "", 0);
                millis += wait;
                ViewCanvas canvas = draw();
                canvas.assertInside(area);
                canvas.assertTextsApart();
                assertTrue(canvas.pose().clear());
                List<String> amounts = canvas.texts.stream().map(ViewCanvas.Text::value).filter(text -> text.contains("999")).toList();
                assertFalse(amounts.isEmpty(), canvas.joined());
                assertTrue(amounts.stream().allMatch(text -> text.contains("999,999,999.00")), canvas.joined());
            }
        }
        MenuLayout layout = view.arrange(area, result(true, STAKE), "", 0);
        for (Cell cell : layout.cells()) {
            Rect place = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
            assertEquals(place, place.intersect(area));
        }
    }

    private ViewCanvas shown(Rect area, List<MenuEntry> entries) {
        view.arrange(area, entries, "", 0);
        millis += 2_000;
        return draw();
    }

    private ViewCanvas draw() {
        ViewCanvas canvas = new ViewCanvas();
        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
        view.draw(canvas, ViewCanvas.FONT, slot -> slot == 11 || slot == 15 ? head : ItemStack.EMPTY, -1);
        return canvas;
    }

    /** Between the first and the last line of the large coin, which has the only light edge in the upper half of the wall. */
    private int coinHeight() {
        Rect wall = new Rect(LARGE.x() + LARGE.width() / 3, LARGE.y() + 60, LARGE.width() / 3, 110);
        List<Rect> lines = draw().fills.stream().filter(fill -> fill.color() == 0xFFE9A733).map(ViewCanvas.Fill::area)
                .filter(line -> line.equals(line.intersect(wall))).toList();
        return lines.stream().mapToInt(Rect::bottom).max().orElseThrow() - lines.stream().mapToInt(Rect::y).min().orElseThrow();
    }

    private static List<Integer> slots(MenuLayout layout) {
        return layout.cells().stream().map(Cell::slot).toList();
    }

    private static List<MenuEntry> flipping(String face, String stake) {
        return new ArrayList<>(List.of(entry(11, "Steve", "Heads"), entry(13, face, "Stake: " + stake), entry(15, "Alex", "Tails")));
    }

    private static List<MenuEntry> result(boolean creatorWon, String stake) {
        String winner = creatorWon ? "Winner: Steve" : "Winner: Alex";
        List<MenuEntry> entries = flipping(creatorWon ? "Heads" : "Tails", stake);
        entries.add(entry(creatorWon ? 2 : 6, winner, ""));
        entries.add(entry(creatorWon ? 20 : 24, winner, ""));
        entries.add(entry(BACK, "Back to lobby", ""));
        return entries;
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.Role.CARD);
    }

    private static Rect content(int width, int height) {
        return ModalShell.of(width, height).content();
    }
}
