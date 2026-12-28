package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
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

class CoinLobbyViewTest {
    private static final Rect LARGE = new Rect(13, 48, 660, 350);
    private static final int BACK = 45;
    private static final int PREVIOUS = 48;
    private static final int CREATE = 49;
    private static final int NEXT = 50;
    private static final int REFRESH = 53;

    private String balance = "2,500 coins";
    private final CoinLobbyView view = new CoinLobbyView(() -> balance, () -> "Steve");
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
    void theLobbyShowsTheSketchWithTheValuesOfTheServer() {
        view.arrange(LARGE, sketch(), "", 0);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Coinflip", "Jade invites you", "200 coins", "total pot", "Jade", "You", "Heads", "Tails", "100 coins",
                "Play for 100 coins", "Open for 96 seconds", "More coinflips", "New coinflip", "10 to 100,000 coins", "Yours", "71 s",
                "You picked tails", "50 coins each", "Cancel, 50 back", "Kai picked heads", "10 coins each", "Play", "5,000 coins each",
                "2,500 coins short",
                "Back", "Refresh")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("100 coins")).count(), "the stake of both players");
        assertEquals(UiPalette.GOLD, canvas.color("200 coins"));
        assertEquals(UiPalette.TEXT, canvas.color("total pot"));
        assertEquals(UiPalette.ORANGE, canvas.color("5,000 coins each"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"1 coin|0 coins|2 coins|1 coin", "100|60|200 coins|40 coins", "4 gems|1 gems|8 gems|3 gems",
            "$1,250.50|$1,000.00|$2,501.00|$250.50"})
    void thePotAndTheShortfallKeepTheCurrencyOfTheStake(String stake, String owned, String pot, String shortfall) {
        balance = owned;
        view.arrange(LARGE, lobby(game(0, "Jade", stake, "Heads", "Steve", 96)), "", 0);
        ViewCanvas canvas = draw(-1);

        assertTrue(canvas.shows(pot), canvas.joined());
        assertTrue(canvas.shows(shortfall + " short"), canvas.joined());
        assertTrue(describe(0).contains("You are " + shortfall + " short"), describe(0).toString());
    }

    // The content of a window of 960x540, 667x393 and 480x270.
    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172"})
    void everythingFitsAndEveryGameIsReachedOnce(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < 45; slot++) {
            entries.add(slot % 5 == 1 ? own(slot, "1,250,000.50 coins", "", 119)
                    : game(slot, "Alexandria_12345", "1,250,000.50 coins", "Tails", slot == 0 ? "Steve" : "", 119));
        }
        entries.addAll(controls());
        entries.addAll(List.of(entry(PREVIOUS, "Previous page", ""), entry(NEXT, "Next page", "")));
        List<Integer> reached = new ArrayList<>();
        view.arrange(area, sketch(), "", 0);
        assertEquals(-1, view.serverPage(true));
        int pages = view.arrange(area, entries, "", 0).pages();
        for (int page = 0; page < pages; page++) {
            MenuLayout layout = view.arrange(area, entries, "", page);
            assertNotNull(layout.pager());
            List<Integer> slots = layout.cells().stream().map(Cell::slot).toList();
            assertTrue(slots.contains(BACK) && slots.contains(REFRESH));
            assertFalse(slots.contains(PREVIOUS) || slots.contains(NEXT), "The host draws the pages");
            reached.addAll(slots.stream().filter(slot -> slot < 45).toList());
            assertApart(area, layout);
            assertFits(area);
        }
        assertEquals(PREVIOUS, view.press(view.serverPage(false), 0, false));
        assertEquals(NEXT, view.press(view.serverPage(true), 0, false));
        assertEquals(IntStream.range(0, 45).boxed().toList(), reached.stream().sorted().toList());
        for (List<MenuEntry> lobby : List.of(sketch(), lobby(), lobby(own(0, "50 coins", "Kai", 60)))) {
            assertApart(area, view.arrange(area, lobby, "", 0));
            assertFits(area);
        }
    }

    @Test
    void clicksGoToTheSlotOfTheServer() {
        view.arrange(LARGE, sketch(), "", 0);
        for (int slot : new int[]{0, 1, 2, 3, 4, BACK, CREATE, REFRESH}) {
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(1, view.sentButton(slot, 1));
            assertEquals(-1, view.press(slot, 0, true), "The server has no shift click here");
        }
        assertEquals(-1, view.press(22, 0, false));
    }

    @Test
    void onlyTheButtonOfAnOwnGameCancelsIt() {
        MenuLayout layout = view.arrange(LARGE, sketch(), "", 0);
        assertEquals(Ui.Button.SMALL.height, box(layout, 1).height());
        assertEquals(PageFrame.of(LARGE).back(), box(layout, BACK));
        assertTrue(box(layout, 2).height() > 100);
        assertEquals("Press to cancel and get 50 coins back", describe(1).getLast());
    }

    @Test
    void aGameThatTakesThePlaceOfAnotherWaitsForASecondClick() {
        view.arrange(LARGE, lobby(own(0, "50 coins", "", 60), own(1, "900 coins", "", 80)), "", 0);
        assertEquals(0, view.press(0, 0, false));
        view.arrange(LARGE, lobby(own(0, "900 coins", "", 79)), "", 0);
        millis += CoinLobbyView.SETTLE_MILLIS - 1;
        assertEquals(-1, view.press(0, 0, false));
        assertEquals(BACK, view.press(BACK, 0, false));
        millis++;
        assertEquals(0, view.press(0, 0, false));
        view.arrange(LARGE, lobby(own(0, "900 coins", "", 70)), "", 0);
        assertEquals(0, view.press(0, 0, false), "Only the time changed");
    }

    @Test
    void theClockRunsOnUntilTheServerSendsAnotherTime() {
        view.arrange(LARGE, sketch(), "", 0);
        millis += 30_000;
        view.arrange(LARGE, sketch(), "", 0);
        assertTrue(draw(-1).shows("Open for 66 seconds"));
        assertTrue(draw(-1).shows("8 s"));
        millis += 8_000;
        assertTrue(draw(-1).shows("Ended"));
        assertEquals(2, view.press(2, 0, false), "The server decides whether it is over");
        view.arrange(LARGE, lobby(game(0, "Jade", "100 coins", "Heads", "Steve", 90)), "", 0);
        assertTrue(draw(-1).shows("Open for 90 seconds"));
    }

    @Test
    void theShortfallFollowsTheBalanceAndNeverBlocksTheServer() {
        view.arrange(LARGE, sketch(), "", 0);
        balance = "60 coins";
        assertEquals(UiPalette.ORANGE, draw(-1).color("40 coins short"));
        assertTrue(describe(0).contains("You are 40 coins short"));
        assertEquals(0, view.press(0, 0, false));
        balance = "";
        assertFalse(draw(-1).joined().contains("short"));
        assertTrue(draw(-1).shows("Play for 100 coins"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"100 coins|10 to 100,000 coins|200", "$1,250.50|$1 to $9|$2,501.00", "600 coins|10 to 5000 coins|1200",
            "600 coins|10 to 5,000 coins|1,200", "a lot|10 to 50 coins|''"})
    void thePotIsWhatBothPutIn(String stake, String limits, String pot) {
        assertEquals(pot, CoinLobbyView.pot(stake, limits));
    }

    @Test
    void theInvitationComesBeforeTheFirstOpenGame() {
        view.arrange(LARGE, lobby(own(0, "50 coins", "", 60), game(1, "Kai", "10 coins", "Tails", "", 60)), "", 0);
        assertTrue(draw(-1).shows("Kai wants to play"));
        assertEquals("Kai wants to play", describe(1).getFirst());
        view.arrange(LARGE, lobby(game(0, "Kai", "10 coins", "Tails", "", 60), game(1, "Jade", "10 coins", "Tails", "Steve", 60)), "", 0);
        assertTrue(draw(-1).shows("Jade invites you"));
    }

    @Test
    void anEmptyLobbyAndADisabledCoinflipSaySo() {
        view.arrange(LARGE, lobby(), "", 0);
        assertTrue(draw(-1).shows("No open coinflips") && draw(-1).shows("Start one below"));
        assertEquals(CREATE, view.press(CREATE, 0, false));
        List<MenuEntry> disabled = lobby();
        disabled.replaceAll(entry -> entry.slot() == CREATE ? entry(CREATE, "Coinflip is disabled", "") : entry);
        assertTrue(CoinLobbyView.supports(disabled));
        view.arrange(LARGE, disabled, "", 0);
        assertTrue(draw(-1).shows("Coinflip is disabled"));
        assertEquals(-1, view.press(CREATE, 0, false));
    }

    @Test
    void onlyTheMenuOfTheServerIsSupported() {
        assertTrue(CoinLobbyView.supports(sketch()));
        assertTrue(CoinLobbyView.supports(lobby()));
        assertFalse(CoinLobbyView.supports(List.of()));
        assertFalse(CoinLobbyView.supports(controls()));
        assertFalse(CoinLobbyView.supports(List.of(entry(22, "Economy unavailable", ""), entry(BACK, "Back", ""))));
        assertFalse(CoinLobbyView.supports(lobby(entry(0, "Kai", "Stake: 10 coins\nExpires in 9s\nClick to accept"))));
        assertFalse(CoinLobbyView.supports(lobby(entry(0, "Kai",
                "Stake: 10 coins\nCreator picked: Heads\nExpires in 9s\nClick to cancel and refund"))));
        assertFalse(CoinLobbyView.supports(lobby(game(0, "Kai", "10 coins", "Heads", "", 9), entry(47, "Search", ""))));
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> ItemStack.EMPTY);
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.PLAYER_HEAD), pointed);
        return canvas;
    }

    private void assertFits(Rect area) {
        for (int pointed : new int[]{-1, 0, 1, CREATE}) {
            ViewCanvas canvas = draw(pointed);
            canvas.assertInside(area);
            canvas.assertTextsApart();
        }
    }

    private static void assertApart(Rect area, MenuLayout layout) {
        List<Rect> rects = new ArrayList<>(layout.cells().stream().map(cell -> box(layout, cell.slot())).toList());
        if (layout.pager() != null) {
            rects.add(layout.pager());
        }
        for (int i = 0; i < rects.size(); i++) {
            Rect rect = rects.get(i);
            assertEquals(rect, rect.intersect(area), "Outside the area");
            for (Rect other : rects.subList(i + 1, rects.size())) {
                Rect overlap = rect.intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, rect + " covers " + other);
            }
        }
    }

    private static Rect box(MenuLayout layout, int slot) {
        Cell cell = layout.cells().stream().filter(placed -> placed.slot() == slot).findFirst().orElseThrow();
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static List<MenuEntry> sketch() {
        return lobby(game(0, "Jade", "100 coins", "Heads", "Steve", 96), own(1, "50 coins", "", 71), game(2, "Kai", "10 coins", "Heads", "", 38),
                game(3, "Noor", "250 coins", "Tails", "", 84), game(4, "Efe", "5,000 coins", "Heads", "", 112));
    }

    private static List<MenuEntry> lobby(MenuEntry... games) {
        List<MenuEntry> entries = new ArrayList<>(List.of(games));
        if (games.length == 0) {
            entries.add(entry(22, "No open challenges", "Create one below"));
        }
        entries.addAll(controls());
        return entries;
    }

    private static List<MenuEntry> controls() {
        return List.of(entry(BACK, "Back", ""), entry(CREATE, "Create challenge", "Stake 10 coins to 100,000 coins"), entry(REFRESH, "Refresh", ""));
    }

    private static MenuEntry game(int slot, String creator, String stake, String side, String target, int seconds) {
        return entry(slot, creator, lore(stake, side, target, seconds) + "Click to accept");
    }

    private static MenuEntry own(int slot, String stake, String target, int seconds) {
        return entry(slot, "Your challenge", lore(stake, "Tails", target, seconds) + "Click to cancel and refund");
    }

    private static String lore(String stake, String side, String target, int seconds) {
        return "Stake: " + stake + "\nCreator picked: " + side + "\n" + (target.isEmpty() ? "" : "For: " + target + "\n")
                + "Expires in " + seconds + "s\n";
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.ECONOMY.role(CoinLobbyView.TITLE, 6, slot));
    }
}
