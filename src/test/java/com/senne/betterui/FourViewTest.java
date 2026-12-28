package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class FourViewTest {
    static final Rect LARGE = new Rect(150, 108, 660, 350);
    private static final Rect SMALL = ModalShell.of(480, 270).content();
    private static final String[] PLAYING = {".......", ".......", "...r...", "..rg...", "..ggr..", ".rgrgr."};
    private static final String[] WON = {".......", ".......", "...r.G.", "..rgGgr", "..gGrrr", ".rGrgrg"};
    private static final String LONG_NAME = "WWWWWWWWWWWWWWWW";
    private static final int COLUMN = MenuView.FIRST_VIRTUAL;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void yourTurnShowsTheSketch() {
        Menu menu = paid();
        MenuLayout layout = menu.arrange(LARGE);
        ViewCanvas canvas = menu.draw(-1);
        for (String text : List.of("Your turn", "Jade", "Plays", "Red", "You", "You play", "Gold", "Stake", "100 coins", "Waiting", "Last move", "22 s",
                "30 seconds per turn", "Winner gets 200 coins", "Give up", "You can close this, but your turn clock keeps running.")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(3, canvas.text("Your turn").scale());
        assertEquals(UiPalette.GOLD, canvas.color("Your turn"));
        assertEquals(UiPalette.GOLD, canvas.color("22 s"));
        assertEquals(UiPalette.GOLD, canvas.color("100 coins"));
        assertTrue(canvas.text("Jade").area().x() < canvas.text("You").area().x());
        assertEquals(1, rings(canvas, FourView.LAST));
        assertTrue(menu.view.ownHeading());
        assertNull(menu.view.searchFrame());
        assertNull(layout.pager());
    }

    @Test
    void theLastTenSecondsOfAFreeGameAreRedAndNameNoCoins() {
        Menu menu = free().clock(26, 140, true);
        menu.arrange(LARGE);
        ViewCanvas canvas = menu.draw(-1);
        assertEquals(UiPalette.RED, canvas.color("Hurry! 7 seconds left"));
        assertEquals(UiPalette.RED, canvas.color("Drop a piece now!"));
        assertEquals(3, canvas.text("7 s").scale());
        assertTrue(canvas.shows("Free game"));
        assertFalse(canvas.joined().contains("coins") || canvas.shows("Stake"), canvas.joined());
        menu.clock(26, 20, true).arrange(LARGE);
        assertTrue(menu.draw(-1).shows("Hurry! 1 second left"));
    }

    @Test
    void aWinShowsTheLineTheCoinsAndBothButtons() {
        Menu menu = won();
        MenuLayout layout = menu.arrange(LARGE);
        ViewCanvas canvas = menu.draw(-1);
        for (String text : List.of("Four in a row! You won 200 coins", "You connected four", "Won 200 coins", "Lost 100 coins", "Back to lobby",
                "Rematch", "Same stake: 100 coins. Jade must accept in chat")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(UiPalette.GREEN, canvas.color("Four in a row! You won 200 coins"));
        assertEquals(UiPalette.GREEN, canvas.color("Won 200 coins"));
        assertEquals(UiPalette.MUTED, canvas.color("Lost 100 coins"));
        assertEquals(List.of(45, 53), layout.cells().stream().map(Cell::slot).toList());
        PageFrame.Answers answers = PageFrame.of(LARGE).answers();
        assertEquals(List.of(answers.yes(), answers.no()), layout.cells().stream().map(FourViewTest::rect).toList());
        assertEquals(List.of(45, 53), Stream.of(45, 53).map(slot -> menu.view.press(slot, 0, false)).toList());
        assertEquals(4, rings(canvas, UiPalette.GREEN));
        assertEquals(0, rings(canvas, FourView.LAST));

        menu.set(53, Items.GRAY_CONCRETE, "Waiting for Jade", List.of(), new CompoundTag()).arrange(LARGE);
        assertTrue(menu.draw(-1).shows("Waiting for Jade"));
        assertEquals(-1, menu.view.press(53, 0, false));
    }

    @Test
    void aColumnShowsWhereThePieceLandsAndClicksASlotOfThatColumn() {
        Menu menu = paid();
        MenuLayout layout = menu.arrange(LARGE);
        List<ViewCanvas.Fill> rest = menu.draw(-1).fills;
        assertTrue(menu.draw(COLUMN + 4).fills.size() > rest.size());
        for (int column = 0; column < FourView.COLUMNS; column++) {
            Cell cell = layout.cells().get(column);
            assertEquals(COLUMN + column, cell.slot());
            int slot = menu.view.press(cell.slot(), 0, false);
            assertEquals(column, slot % 9 - 1);
            assertEquals("drop:" + column, GameData.string(GameData.read(menu.stacks[slot]), "act"));
            assertEquals(-1, menu.view.press(cell.slot(), 0, true));
            assertEquals(List.of("Drop in column " + (column + 1)), menu.view.describe(cell.slot(), menu::stack));
        }
        assertEquals(-1, menu.view.press(COLUMN + 7, 0, false));
        assertEquals(List.of(), menu.view.describe(COLUMN + 7, menu::stack));
        assertEquals(List.of(), menu.view.describe(45, menu::stack));
    }

    @Test
    void aFullColumnAndTheOtherTurnDropNothing() {
        Menu full = new Menu("PLAYING", "gold", true, 100).board(true, "r......", "g......", "r......", "g......", "r......", "g......").clock(26, 440, false);
        full.arrange(LARGE);
        assertEquals(-1, full.view.press(COLUMN, 0, false));
        assertEquals(List.of("Column 1 is full"), full.view.describe(COLUMN, full::stack));
        assertEquals(full.draw(-1).fills, full.draw(COLUMN).fills);

        Menu waiting = theirTurn();
        MenuLayout layout = waiting.arrange(LARGE);
        assertEquals(-1, waiting.view.press(COLUMN + 4, 0, false));
        assertEquals(List.of("Column 5"), waiting.view.describe(COLUMN + 4, waiting::stack));
        assertEquals(waiting.draw(-1).fills, waiting.draw(COLUMN + 4).fills);
        assertTrue(layout.cells().stream().anyMatch(cell -> cell.slot() == COLUMN + 4), "The keyboard keeps its column between turns");
        assertTrue(waiting.draw(-1).shows("Jade's turn"));
        assertTrue(waiting.draw(-1).text("18 s").area().right() < waiting.draw(-1).text("Winner gets 200 coins").area().x());
    }

    @Test
    void giveUpAsksOnTheSameButtonAndTheRulesOnlyExplain() {
        Menu menu = paid();
        Rect before = button(menu.arrange(LARGE), 45);
        assertFalse(before.x() < PageFrame.of(LARGE).back().right(), "Not where the way back is on every other page");
        assertEquals(45, menu.view.press(45, 0, false));
        assertEquals(-1, menu.view.press(53, 0, false));
        menu.set(45, Items.BARRIER, "Click again to give up", List.of(), act("giveup"));
        Rect after = button(menu.arrange(LARGE), 45);
        assertTrue(menu.draw(-1).shows("Click again to give up"));
        assertEquals(before, before.intersect(after), "The pointer stays on the button");
        menu.arrange(SMALL);
        assertTrue(menu.draw(-1).shows("Click again"));
    }

    @Test
    void savingAndClosedGamesClaimNoResult() {
        Menu saving = new Menu("SETTLING", "gold", false, 100).board(false, WON);
        saving.set(53, Items.BOOK, "Rules", List.of(), new CompoundTag());
        assertEquals(List.of(), saving.arrange(LARGE).cells());
        assertTrue(saving.draw(-1).shows("Four in a row!") && saving.draw(-1).shows("You connected four"));
        assertFalse(saving.draw(-1).joined().contains("won"), saving.draw(-1).joined());

        Menu halted = new Menu("HALTED", "gold", false, 100).board(false, PLAYING)
                .set(17, Items.GRAY_DYE, "Closed until the next restart", List.of("Your coins are safe.", "You get them back when the server restarts."), new CompoundTag())
                .set(45, Items.ARROW, "Back to lobby", List.of(), act("back"));
        assertEquals(List.of(45), halted.arrange(LARGE).cells().stream().map(Cell::slot).toList());
        assertTrue(halted.draw(-1).shows("Closed until the next restart"));
        assertTrue(halted.draw(-1).joined().contains("You get them back when the server restarts."), halted.draw(-1).joined());
        assertFalse(halted.draw(-1).joined().contains("Winner gets"));
        assertEquals(UiPalette.TEXT, halted.draw(-1).texts.stream().filter(text -> text.value().startsWith("Your coins are safe.")).findFirst()
                .orElseThrow().color());
        halted.arrange(SMALL);
        assertTrue(halted.draw(-1).joined().contains("Your coins are safe."), halted.draw(-1).joined());
        assertFalse(halted.draw(-1).joined().contains("You get"), "No half sentence");
    }

    @Test
    void aLossAndADrawSayWhatHappened() {
        Menu lost = new Menu("DONE", "gold", false, 100).info(tag -> tag.putString("result", "lost")).board(false, PLAYING)
                .set(17, Items.GRAY_DYE, "You lost 100 coins", List.of("You ran out of time."), new CompoundTag())
                .set(45, Items.ARROW, "Back to lobby", List.of(), act("back"));
        lost.arrange(LARGE);
        assertEquals(UiPalette.RED, lost.draw(-1).color("You lost 100 coins"));
        assertTrue(lost.draw(-1).shows("You ran out of time.") && lost.draw(-1).shows("Won 200 coins"), lost.draw(-1).joined());
        assertEquals("You lost 100 coins. You ran out of time.", lost.view.announcement());

        Menu draw = new Menu("DONE", "gold", false, 100).info(tag -> tag.putString("result", "draw")).board(false, PLAYING)
                .set(17, Items.GRAY_DYE, "Draw", List.of("You get your 100 coins back."), new CompoundTag());
        draw.arrange(LARGE);
        assertTrue(draw.draw(-1).shows("The board is full") && draw.draw(-1).shows("100 coins back"), draw.draw(-1).joined());
        assertEquals(UiPalette.TEXT, draw.draw(-1).color("100 coins back"));
        assertEquals("Draw. You get your 100 coins back.", draw.view.announcement());
    }

    @Test
    void aLostConnectionShowsTheTimeToComeBack() {
        Menu menu = theirTurn();
        menu.set(9, Items.ORANGE_DYE, "Jade lost connection. 22 s to come back.", List.of(), new CompoundTag());
        CompoundTag clock = ticks(360);
        clock.putInt("grace", 440);
        menu.set(18, Items.ORANGE_CONCRETE, "18 seconds left", List.of(), clock).arrange(LARGE);
        assertEquals(UiPalette.ORANGE, menu.draw(-1).color("Jade lost connection"));
        assertTrue(menu.draw(-1).shows("22 s to come back"));
        assertEquals("Jade lost connection.", menu.view.announcement());
    }

    @Test
    void theNarratorSaysTurnMoveHurryAndResultButNotEverySecond() {
        Menu menu = paid();
        assertEquals("", menu.view.announcement());
        menu.arrange(LARGE);
        String turn = "Jade played column 4. Your turn.";
        assertEquals(turn, menu.view.announcement());
        menu.clock(26, 420, false).arrange(LARGE);
        assertEquals(turn, menu.view.announcement());
        menu.clock(26, 200, true).arrange(LARGE);
        String hurry = menu.view.announcement();
        assertEquals("Hurry! Your time is almost up.", hurry);
        menu.clock(26, 180, true).arrange(LARGE);
        assertEquals(hurry, menu.view.announcement());
        Menu theirs = theirTurn();
        theirs.arrange(LARGE);
        assertEquals("Jade played column 4. Jade's turn.", theirs.view.announcement());
        Menu won = won();
        won.arrange(LARGE);
        assertEquals("Four in a row! You won 200 coins.", won.view.announcement());
    }

    @Test
    void onlyThisMenuWithReadableTagsIsSupported() {
        Menu menu = paid();
        assertTrue(menu.view.supports("Connect four", 6, menu.entries()));
        assertFalse(menu.view.supports("Connect Four", 6, menu.entries()));
        assertFalse(menu.view.supports("Connect four", 5, menu.entries()));
        assertFalse(menu.view.supports("Connect four", 6, List.of()));
        List<Consumer<CompoundTag>> broken = List.of(tag -> tag.putInt("v", 2), tag -> tag.remove("v"), tag -> tag.putString("game", "race"),
                tag -> tag.putString("you", "blue"), tag -> tag.remove("you"), tag -> tag.putString("phase", "NEW"), tag -> tag.putInt("phase", 3));
        for (Consumer<CompoundTag> change : broken) {
            Menu other = paid().info(change);
            assertFalse(other.view.supports("Connect four", 6, other.entries()));
            assertEquals(List.of(), other.arrange(LARGE).cells());
            assertEquals(List.of(), other.draw(-1).all());
            assertEquals("", other.view.announcement());
            assertEquals(-1, other.view.press(45, 0, false));
        }
    }

    @Test
    void brokenOrMissingFieldsOfOtherItemsDoNotStopTheGame() {
        Menu menu = paid();
        CompoundTag outside = new CompoundTag();
        outside.putInt("col", 70);
        outside.putInt("row", -3);
        outside.putString("piece", "red");
        menu.set(1, Items.REDSTONE_BLOCK, "Broken", List.of(), outside);
        CompoundTag text = new CompoundTag();
        text.putString("col", "1");
        text.putString("ticks", "soon");
        menu.set(2, Items.GOLD_BLOCK, "Broken", List.of(), text);
        for (int slot : List.of(0, 9, 17, 26, 36, 44, 53)) {
            menu.stacks[slot] = ItemStack.EMPTY;
        }
        assertTrue(menu.view.supports("Connect four", 6, menu.entries()));
        menu.arrange(LARGE);
        ViewCanvas canvas = menu.draw(COLUMN + 1);
        assertTrue(canvas.shows("Your turn") && canvas.shows("Other player"), canvas.joined());
        canvas.assertInside(LARGE);
    }

    @Test
    void nothingIsCutOffOrCovered() {
        for (ModalShell shell : List.of(ModalShell.of(480, 270), ModalShell.of(667, 393), ModalShell.of(960, 540))) {
            Rect area = shell.content();
            Menu paid = paid();
            paid.arrange(area);
            String shown = paid.draw(COLUMN + 4).joined();
            assertFalse(shown.contains("..."), shown);
            Menu offline = theirTurn().name(LONG_NAME).set(9, Items.ORANGE_DYE, LONG_NAME + " lost connection.", List.of(), new CompoundTag());
            for (Menu menu : List.of(paid, won().name(LONG_NAME), offline)) {
                menu.arrange(area);
                ViewCanvas canvas = menu.draw(COLUMN + 4);
                canvas.assertInside(area);
                canvas.assertTextsApart();
            }
        }
    }

    @Test
    void theMarksAreInTheMiddleOfEveryPiece() {
        for (int size = 6; size <= 40; size++) {
            for (List<Rect> runs : List.of(FourView.star(size), FourView.cross(size))) {
                int left = runs.stream().mapToInt(Rect::x).min().orElseThrow();
                int right = runs.stream().mapToInt(Rect::right).max().orElseThrow();
                assertEquals(size, left + right, "Sideways at " + size);
                assertTrue(left > 0, "Room at the edge at " + size);
                double pixels = runs.stream().mapToInt(run -> run.width() * run.height()).sum();
                double middle = runs.stream().mapToDouble(run -> run.width() * run.height() * (run.y() + run.height() / 2.0)).sum() / pixels;
                assertEquals(size / 2.0, middle, 0.51, "In height at " + size);
            }
        }
    }

    @Test
    void theCardShowsTheBoardAndStaysInsideIt() {
        for (Rect box : List.of(new Rect(10, 20, 213, 128), new Rect(10, 20, 80, 60), new Rect(10, 20, 40, 90), new Rect(10, 20, 54, 32),
                new Rect(10, 20, 400, 300), new Rect(10, 20, 9, 5), new Rect(10, 20, 3, 1))) {
            ViewCanvas canvas = new ViewCanvas();
            FourView.preview(canvas, box);
            canvas.assertInside(box);
            assertTrue(canvas.texts.isEmpty());
            assertEquals(box.width() >= 40, canvas.fills.stream().anyMatch(fill -> fill.color() == FourView.HOLE), "The board in " + box);
        }
    }

    @Test
    void theBoardOfTheCardHasOneMarginAndStandsOnTheTable() {
        for (Rect box : List.of(new Rect(10, 20, 213, 221), new Rect(10, 20, 212, 221), new Rect(10, 20, 120, 130))) {
            ViewCanvas canvas = new ViewCanvas();
            FourView.preview(canvas, box);
            Rect board = canvas.fills.stream().filter(fill -> fill.color() == FourView.FRAME).findFirst().orElseThrow().area();
            int margin = board.x() - box.x();
            assertTrue(margin >= 4, "Room beside the board in " + box);
            assertEquals(margin, box.right() - board.right(), "Right in " + box);
            assertEquals(margin, board.y() - box.y(), "Above in " + box);
            assertTrue(box.bottom() - board.bottom() >= box.height() / 9, "A table in " + box);
        }
    }

    @Test
    void amountsUseTheDecimalsOfTheServer() {
        Menu menu = paid().info(tag -> tag.putLong("stake", 123456750));
        menu.arrange(LARGE);
        assertTrue(menu.draw(-1).shows("1,234,567.50"), menu.draw(-1).joined());
        assertTrue(menu.draw(-1).shows("Stake"), "The label comes before the unit");
        menu.info(tag -> tag.putInt("decimals", 0)).arrange(LARGE);
        assertTrue(menu.draw(-1).shows("123,456,750"), menu.draw(-1).joined());
        menu.info(tag -> tag.putInt("decimals", -1)).arrange(LARGE);
        assertFalse(menu.draw(-1).joined().contains("123"), "No amount at a guessed scale");
    }

    @Test
    void aStakeWithoutRoomForItsUnitKeepsItsLabelAndWholeNumber() {
        Menu menu = paid();
        menu.arrange(SMALL);
        ViewCanvas canvas = menu.draw(-1);
        assertTrue(canvas.shows("Stake") && canvas.shows("100"), canvas.joined());
        assertFalse(canvas.shows("100 coins"), canvas.joined());
        assertEquals(UiPalette.GOLD, canvas.color("100"));
    }

    @Test
    void oneCoinIsNotCalledCoins() {
        Menu menu = new Menu("PLAYING", "gold", true, 1).board(true, PLAYING).clock(26, 440, false)
                .set(44, Items.GOLD_INGOT, "Your stake: 1 coin", List.of("Winner gets 2 coins"), new CompoundTag());
        menu.arrange(LARGE);
        ViewCanvas canvas = menu.draw(-1);
        assertTrue(canvas.shows("1 coin") && canvas.shows("Winner gets 2 coins"), canvas.joined());
        assertFalse(canvas.shows("1 coins"), canvas.joined());
    }

    @Test
    void anotherCurrencyIsNeverCalledCoins() {
        for (String format : List.of("%s gems", "$%s")) {
            String stake = format.formatted("100");
            String prize = format.formatted("200");
            Menu playing = paid();
            Menu won = won().set(17, Items.LIME_DYE, "You won " + prize, List.of(), new CompoundTag())
                    .set(53, Items.LIME_CONCRETE, "Ask for a rematch", List.of("Same stake: " + stake), act("rematch"));
            for (Menu menu : List.of(playing, won)) {
                menu.set(44, Items.GOLD_INGOT, "Your stake: " + stake, List.of("Winner gets " + prize), new CompoundTag());
                for (Rect area : List.of(LARGE, SMALL)) {
                    menu.arrange(area);
                    assertFalse(menu.draw(-1).joined().contains("coin"), menu.draw(-1).joined());
                }
                menu.arrange(LARGE);
                assertTrue(menu.draw(-1).shows(stake), menu.draw(-1).joined());
            }
            assertTrue(playing.draw(-1).shows("Winner gets " + prize), playing.draw(-1).joined());
            assertTrue(won.draw(-1).shows("Won " + prize) && won.draw(-1).shows("Lost " + stake), won.draw(-1).joined());
        }
    }

    static Menu paid() {
        return new Menu("PLAYING", "gold", true, 100).board(true, PLAYING).clock(26, 440, false)
                .set(45, Items.BARRIER, "Give up", List.of("Jade wins 200 coins.", "Click twice to give up."), act("giveup"))
                .set(53, Items.BOOK, "Rules", List.of("Get four in a row: across, up or diagonal."), new CompoundTag());
    }

    static Menu free() {
        return new Menu("PLAYING", "gold", true, 0).board(true, PLAYING).clock(26, 440, false)
                .set(45, Items.BARRIER, "Give up", List.of("Jade wins.", "Click twice to give up."), act("giveup"))
                .set(53, Items.BOOK, "Rules", List.of("Get four in a row: across, up or diagonal."), new CompoundTag());
    }

    static Menu theirTurn() {
        return new Menu("PLAYING", "gold", false, 100).board(false, PLAYING).clock(18, 360, false)
                .set(45, Items.BARRIER, "Give up", List.of(), act("giveup")).set(53, Items.BOOK, "Rules", List.of(), new CompoundTag());
    }

    static Menu won() {
        return new Menu("DONE", "gold", false, 100).info(tag -> {
            tag.putString("result", "won");
            tag.putLong("won", 20000);
        }).board(false, WON)
                .set(9, Items.GRAY_DYE, "Jade lost", List.of(), new CompoundTag())
                .set(17, Items.LIME_DYE, "You won 200 coins", List.of(), new CompoundTag())
                .set(45, Items.ARROW, "Back to lobby", List.of(), act("back"))
                .set(53, Items.LIME_CONCRETE, "Ask for a rematch", List.of("Same stake: 100 coins", "Jade must accept in chat"), act("rematch"));
    }

    private static CompoundTag act(String act) {
        CompoundTag tag = new CompoundTag();
        tag.putString("act", act);
        return tag;
    }

    private static CompoundTag ticks(int ticks) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("ticks", ticks);
        tag.putInt("of", 600);
        return tag;
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static Rect button(MenuLayout layout, int slot) {
        return rect(layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow());
    }

    // The widest run of a ring is as wide as the ring, and only the holes of the board are this large.
    private static long rings(ViewCanvas canvas, int color) {
        return canvas.fills.stream().filter(fill -> fill.color() == color && fill.area().width() == 29 && fill.area().height() > 1).count();
    }

    /** The items the server puts in the chest, as in chest-layout.md. */
    static final class Menu {
        final ItemStack[] stacks = new ItemStack[54];
        final FourView view = new FourView(this::stack);
        private final String you;

        Menu(String phase, String you, boolean yourTurn, int stake) {
            this.you = you;
            Arrays.fill(stacks, ItemStack.EMPTY);
            CompoundTag info = head("Alex", you, phase.equals("PLAYING") && yourTurn);
            info.putInt("v", 1);
            info.putInt("decimals", 2);
            info.putString("game", "connect4");
            info.putString("phase", phase);
            info.putString("round", "00000000-0000-0000-0000-000000000001");
            info.putString("you", you);
            if (stake > 0) {
                info.putLong("stake", stake * 100L);
                info.putLong("pot", stake * 200L);
                set(36, Items.GOLD_INGOT, "Jade's stake: " + stake + " coins", List.of("Winner gets " + 2 * stake + " coins"), new CompoundTag());
                set(44, Items.GOLD_INGOT, "Your stake: " + stake + " coins", List.of("Winner gets " + 2 * stake + " coins"), new CompoundTag());
            }
            set(8, Items.PLAYER_HEAD, "Alex", List.of(), info);
            set(0, Items.PLAYER_HEAD, "Jade", List.of(), head("Jade", you.equals("red") ? "gold" : "red", phase.equals("PLAYING") && !yourTurn));
        }

        private static CompoundTag head(String name, String piece, boolean turn) {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", "00000000-0000-0000-0000-000000000002");
            tag.putString("name", name);
            tag.putString("piece", piece);
            if (turn) {
                tag.putBoolean("turn", true);
            }
            return tag;
        }

        Menu name(String name) {
            CompoundTag tag = GameData.read(stacks[0]);
            tag.putString("name", name);
            return set(0, Items.PLAYER_HEAD, name, List.of(), tag);
        }

        Menu info(Consumer<CompoundTag> change) {
            CompoundTag tag = GameData.read(stacks[8]);
            change.accept(tag);
            return set(8, Items.PLAYER_HEAD, "Alex", List.of(), tag);
        }

        /** Capitals are in a winning line; the last move is the red piece on top of column 4. */
        Menu board(boolean open, String... rows) {
            for (int row = 0; row < 6; row++) {
                for (int column = 0; column < 7; column++) {
                    char piece = rows.length == 0 ? '.' : rows[row].charAt(column);
                    CompoundTag tag = open && (rows.length == 0 || rows[0].charAt(column) == '.') ? act("drop:" + column) : new CompoundTag();
                    tag.putInt("col", column);
                    tag.putInt("row", row);
                    if (piece != '.') {
                        tag.putString("piece", Character.toLowerCase(piece) == 'r' ? "red" : "gold");
                        if (column == 3 && row == 2) {
                            tag.putBoolean("last", true);
                        }
                        if (Character.isUpperCase(piece)) {
                            tag.putBoolean("win", true);
                        }
                    }
                    set(row * 9 + column + 1, piece == '.' ? Items.BLUE_STAINED_GLASS_PANE : Items.GOLD_BLOCK, "Column " + (column + 1), List.of(), tag);
                }
            }
            return this;
        }

        Menu clock(int slot, int ticks, boolean warning) {
            return set(slot, warning ? Items.RED_CONCRETE : Items.ORANGE_CONCRETE, "Time", List.of(), ticks(ticks));
        }

        Menu set(int slot, Item item, String name, List<String> lore, CompoundTag tag) {
            ItemStack stack = new ItemStack(item);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
            stack.set(DataComponents.LORE, new ItemLore(lore.stream().<Component>map(Component::literal).toList()));
            if (!tag.isEmpty()) {
                CompoundTag root = new CompoundTag();
                root.put("simpleeconomy_game", tag);
                stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
            }
            stacks[slot] = stack;
            return this;
        }

        ItemStack stack(int slot) {
            return stacks[slot];
        }

        List<MenuEntry> entries() {
            return IntStream.range(0, stacks.length).filter(slot -> !stacks[slot].isEmpty())
                    .mapToObj(slot -> new MenuEntry(slot, stacks[slot].getHoverName().getString(), "", MenuKind.Role.CARD)).toList();
        }

        MenuLayout arrange(Rect area) {
            return view.arrange(area, entries(), "", 0);
        }

        ViewCanvas draw(int pointed) {
            ViewCanvas canvas = new ViewCanvas();
            view.draw(canvas, ViewCanvas.FONT, this::stack, pointed);
            return canvas;
        }
    }
}
