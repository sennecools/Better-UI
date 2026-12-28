package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CoinCreateViewTest {
    private static final Rect LARGE = content(960, 540);
    private static final int CREATE = 22;

    private final CoinCreateView view = new CoinCreateView();
    private MenuLayout layout;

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
        arrange(LARGE, menu("2,500 coins", "Heads", "100 coins", "200 coins"));
        ViewCanvas canvas = draw(-1);

        for (String text : List.of("New coinflip", "Your side", "Heads", "Tails", "Stake",
                "10 to 100,000 coins", "100 coins", "Other", "Winner gets", "200 coins", "You", "Any player",
                "You set aside 100 coins until the flip.", "Nobody joins in 120 seconds? You get it back.", "Create for 100 coins", "Back")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(UiPalette.GOLD, canvas.color("200 coins"));
        for (String help : List.of("10 to 100,000 coins", "Winner gets", "Nobody joins in 120 seconds? You get it back.")) {
            assertEquals(UiPalette.TEXT, canvas.color(help), help);
        }
        assertEquals(List.of("10 coins", "50 coins", "250 coins", "1,000 coins"), presets(canvas));
        PageFrame frame = PageFrame.of(LARGE);
        assertEquals(frame.back(), box(18));
        assertEquals(frame.main(box(CREATE).width()), box(CREATE));
        assertTrue(box(15).right() < box(16).x(), "Any other amount comes last");
        assertTrue(view.ownHeading());
    }

    @Test
    void theWinnerGetsWhatTheServerSaysAndNotTwiceTheStake() {
        arrange(LARGE, menu("2,500 coins", "Heads", "100 coins", "190 coins"));
        ViewCanvas canvas = draw(-1);

        assertTrue(canvas.shows("190 coins"));
        assertFalse(canvas.joined().contains("200"));
        assertTrue(view.describe(CREATE, slot -> ItemStack.EMPTY).contains("Winner gets 190 coins"));
    }

    @Test
    void onlyTheOtherSideSwitches() {
        arrange(LARGE, menu("2,500 coins", "Heads", "100 coins", "200 coins"));
        Rect heads = box(CoinCreateView.CHOSEN_SIDE);
        Rect tails = box(10);
        assertTrue(heads.right() <= tails.x());
        assertEquals(-1, view.press(CoinCreateView.CHOSEN_SIDE, 0, false));
        assertEquals(10, view.press(10, 0, false));
        assertTrue(canvasChecks(heads));

        arrange(LARGE, menu("2,500 coins", "Tails", "100 coins", "200 coins"));
        assertEquals(heads, box(10));
        assertEquals(tails, box(CoinCreateView.CHOSEN_SIDE));
        assertTrue(canvasChecks(tails));
    }

    @Test
    void everyButtonSendsItsOwnSlot() {
        arrange(LARGE, menu("2,500 coins", "Heads", "100 coins", "200 coins"));
        for (int slot : new int[] {10, 12, 13, 14, 15, 16, 18, CREATE}) {
            assertEquals(1, layout.cells().stream().filter(cell -> cell.slot() == slot).count(), "Slot " + slot);
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(-1, view.press(slot, 0, true));
        }
        assertEquals(-1, view.press(CREATE, 1, false), "Only a left click may spend coins");
        assertEquals(-1, view.press(4, 0, false));
    }

    @Test
    void whileCreatingOnlyBackWorksAndTheTermsStay() {
        arrange(LARGE, menu("2,500 coins", "Tails", "75 coins", "150 coins"));
        arrange(LARGE, creating("Tails"));
        ViewCanvas canvas = draw(CREATE);

        assertTrue(canvas.shows("Creating..."));
        assertTrue(canvas.shows("75 coins") && canvas.shows("150 coins"));
        for (int slot : new int[] {10, 12, 16, CREATE}) {
            assertEquals(-1, view.press(slot, 0, false));
        }
        assertEquals(18, view.press(18, 0, false));
        assertEquals(List.of("Creating..."), view.describe(CREATE, slot -> ItemStack.EMPTY));
    }

    @Test
    void unknownTermsAreNotMadeUp() {
        arrange(LARGE, creating("Heads"));
        ViewCanvas canvas = draw(-1);

        assertTrue(canvas.shows("Creating..."));
        assertFalse(canvas.shows("Winner gets"));
        assertFalse(canvas.joined().contains("Create for"));
    }

    @Test
    void tooFewCoinsAreMentionedButTheServerDecides() {
        arrange(LARGE, menu("50 coins", "Heads", "100 coins", "200 coins"));

        assertEquals(UiPalette.ORANGE, draw(-1).color("You only have 50 coins"));
        assertEquals(CREATE, view.press(CREATE, 0, false));
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270", "320, 240"})
    void nothingIsCutOffOrOverlaps(int width, int height) {
        Rect area = content(width, height);
        for (String stake : List.of("100 coins", "$99,999,999.99", "92,233,720,368,547,758.07 coins")) {
            for (String balance : List.of("5 coins", "$1.00")) {
                arrange(area, menu(balance, "Tails", stake, stake));
                ViewCanvas canvas = draw(-1);
                canvas.assertInside(area);
                canvas.assertTextsApart();
                assertTrue(canvas.joined().contains(stake.replace(" coins", "")) || view.press(CREATE, 0, false) == -1,
                        "Nobody pays an amount that is not shown");
                assertCellsApart(area);
            }
        }
        arrange(area, creating("Tails"));
        draw(-1).assertInside(area);
    }

    @Test
    void fewerPresetsFillTheRow() {
        List<MenuEntry> entries = menu("2,500 coins", "Heads", "10 coins", "20 coins");
        entries.removeIf(entry -> entry.slot() > 12 && entry.slot() < 16);
        arrange(LARGE, entries);

        assertEquals(box(16).width(), box(12).width(), 1);
        assertEquals(box(12).right() + Ui.SMALL, box(16).x());
        assertEquals(-1, view.press(13, 0, false));
    }

    @Test
    void everyPresetHasItsUnitWhenTheRowHasRoom() {
        arrange(LARGE, replaced(menu("2,500 coins", "Heads", "100 coins", "200 coins"), entry(15, "500 coins", "")));
        ViewCanvas canvas = draw(-1);

        assertEquals(List.of("10 coins", "50 coins", "250 coins", "500 coins"), presets(canvas));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1,000 coins|10 coins;50 coins;250 coins;1,000 coins",
            "100,000 coins|10;50;250;100,000",
            "1,000 gems|10 coins;50 coins;250 coins;1,000 gems",
            "$1,000.00|10 coins;50 coins;250 coins;$1,000.00"})
    void allPresetsShareOneWording(String largest, String shown) {
        arrange(LARGE, replaced(menu("2,500 coins", "Heads", "100 coins", "200 coins"), entry(15, largest, "")));
        ViewCanvas canvas = draw(-1);

        assertEquals(List.of(shown.split(";")), presets(canvas));
        for (int slot = 12; slot <= 15; slot++) {
            Rect box = box(slot);
            Rect text = label(canvas, slot).area();
            assertTrue(text.x() >= box.x() + Ui.TIGHT && text.right() <= box.right() - Ui.TIGHT, text + " in " + box);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"1 coin|1 coin", "1|1 coin", "250|250 coins", "4 gems|4 gems", "$12.50|$12.50"})
    void everyCurrencyKeepsItsOwnUnit(String sent, String shown) {
        arrange(LARGE, menu("2,500 coins", "Heads", sent, sent));
        ViewCanvas canvas = draw(-1);

        assertTrue(canvas.shows(shown) && canvas.shows("Create for " + shown), canvas.joined());
        assertTrue(view.describe(CREATE, slot -> ItemStack.EMPTY).contains("Winner gets " + shown));
    }

    @Test
    void anUnknownMenuKeepsTheOrdinaryCards() {
        List<MenuEntry> known = menu("2,500 coins", "Heads", "100 coins", "200 coins");
        assertTrue(CoinCreateView.supports(known));
        assertTrue(CoinCreateView.supports(creating("Heads")));
        for (int slot : new int[] {4, 10, 12, 16, 18, CREATE}) {
            assertFalse(CoinCreateView.supports(known.stream().filter(entry -> entry.slot() != slot).toList()), "Without slot " + slot);
        }
        assertFalse(CoinCreateView.supports(replaced(known, entry(CREATE, "Create challenge", "Stake: 100 coins\nSide: Heads"))));
        assertFalse(CoinCreateView.supports(replaced(known, entry(10, "Side: Edge", "Click to switch"))));
        assertFalse(CoinCreateView.supports(replaced(known, entry(10, "Side: Tails", "Click to switch"))), "Two different sides");
        assertFalse(CoinCreateView.supports(replaced(known, entry(16, "Custom amount", "Min: 10 coins"))));
        List<MenuEntry> more = new ArrayList<>(known);
        more.add(entry(20, "Invite a player", ""));
        assertFalse(CoinCreateView.supports(more));
        assertFalse(CoinCreateView.supports(List.of(entry(13, "Economy unavailable", ""), entry(18, "Back", ""))));
        assertTrue(arrange(LARGE, List.of()).cells().isEmpty());
        assertEquals(-1, view.press(CREATE, 0, false));
    }

    private boolean canvasChecks(Rect box) {
        List<Rect> checks = draw(-1).icons(Icon.CHECK);
        return checks.size() == 1 && checks.getFirst().equals(checks.getFirst().intersect(box));
    }

    private void assertCellsApart(Rect area) {
        List<Rect> boxes = layout.cells().stream().map(CoinCreateViewTest::rect).toList();
        for (int i = 0; i < boxes.size(); i++) {
            assertEquals(boxes.get(i), boxes.get(i).intersect(area));
            assertTrue(boxes.get(i).width() >= 14 && boxes.get(i).height() >= 14, boxes.get(i).toString());
            for (Rect other : boxes.subList(i + 1, boxes.size())) {
                Rect overlap = boxes.get(i).intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, boxes.get(i) + " covers " + other);
            }
        }
    }

    private static List<MenuEntry> menu(String balance, String side, String stake, String winner) {
        return new ArrayList<>(List.of(
                entry(4, "Your balance", balance),
                entry(10, "Side: " + side, "Click to switch"),
                entry(12, "10 coins", ""),
                entry(13, "50 coins", ""),
                entry(14, "250 coins", ""),
                entry(15, "1,000 coins", ""),
                entry(16, "Custom amount", "Min: 10 coins\nMax: 100,000 coins"),
                entry(18, "Back", ""),
                entry(CREATE, "Create challenge",
                        "Stake: " + stake + "\nSide: " + side + "\nWinner receives: " + winner + "\nExpires after 120s")));
    }

    private static List<MenuEntry> creating(String side) {
        return replaced(menu("2,500 coins", side, "100 coins", "200 coins"), entry(CREATE, "Creating...", ""));
    }

    private static List<MenuEntry> replaced(List<MenuEntry> entries, MenuEntry replacement) {
        return entries.stream().map(entry -> entry.slot() == replacement.slot() ? replacement : entry).toList();
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.ECONOMY.role("New Coinflip", 3, slot));
    }

    private MenuLayout arrange(Rect area, List<MenuEntry> entries) {
        layout = view.arrange(area, entries, "", 0);
        return layout;
    }

    private Rect box(int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().map(CoinCreateViewTest::rect).orElseThrow();
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.PLAYER_HEAD), pointed);
        return canvas;
    }

    private List<String> presets(ViewCanvas canvas) {
        return IntStream.rangeClosed(12, 15).mapToObj(slot -> label(canvas, slot).value()).toList();
    }

    private ViewCanvas.Text label(ViewCanvas canvas, int slot) {
        Rect box = box(slot);
        List<ViewCanvas.Text> labels = canvas.texts.stream().filter(text -> text.area().equals(text.area().intersect(box))).toList();
        assertEquals(1, labels.size(), "Slot " + slot + ": " + labels);
        return labels.getFirst();
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static Rect content(int width, int height) {
        return ModalShell.of(width, height).content();
    }
}
