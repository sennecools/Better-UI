package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RaceViewTest {
    private static final Rect LARGE = new Rect(13, 48, 660, 350);
    private static final String ME = "00000000-0000-0000-0000-000000000001";
    private static final List<String> NAMES = List.of("Truffle", "Biscuit", "Hamlet", "Turbo");
    private static final String LONG = "WWWWWWWWWWWWWWWW";
    private static final int LANE = MenuView.FIRST_VIRTUAL;

    private final Map<Integer, ItemStack> menu = new TreeMap<>();
    private final List<Pig> pigs = new ArrayList<>();
    private final List<Rect> tracks = new ArrayList<>();
    private final RaceView view = new RaceView(this::stack, () -> ME, new Recorder());
    private long millis = 10_000;

    private record Pig(float left, float bottom, float size, int color, float position) {
    }

    private final class Recorder implements RaceView.Scene {
        @Override
        public void track(GuiGraphics g, Rect area, int grass) {
            tracks.add(area);
        }

        @Override
        public void pig(GuiGraphics g, float left, float bottom, float size, int color, float position) {
            pigs.add(new Pig(left, bottom, size, color, position));
        }
    }

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void clock() {
        Util.timeSource = () -> millis * 1_000_000;
    }

    @Test
    void theJoinScreenShowsTheSketch() {
        joining(2, false);
        arrange(LARGE);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Pick your pig", "Players in", "11", "Race starts in", "24 s", "Truffle", "Biscuit", "Hamlet", "Turbo",
                "Your pick", "+5 more", "Total", "700 coins", "Kai", "Mila", "Finn", "Nobody yet", "In the pot", "1,100 coins", "Your stake in coins",
                "10", "50", "100", "250", "Other", "Put 100 coins on Biscuit", "Back", "150 coins", "600 coins", "300 coins",
                "1,200 coins")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(3, canvas.text("Pick your pig").scale());
        assertEquals(UiPalette.MUTED, canvas.color("Nobody yet"));
        assertEquals(3, count(canvas, "Pick"));
        assertEquals(4, count(canvas, "You would get"));
        assertFalse(canvas.joined().contains("..."), canvas.joined());
        assertTrue(canvas.fills(new Rect(LARGE.x(), LARGE.y() + 33, 396, 3), UiPalette.GOLD), "24 of 40 seconds are left");
        assertEquals(1, canvas.icons(Icon.CHECK).size());
        assertEquals(4, pigs.size());
        assertTrue(pigs.stream().allMatch(pig -> pig.position() == 0));
    }

    @Test
    void theRaceShowsTheSketch() {
        running(500, 640, 390, 560);
        arrange(LARGE);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("And they're off!", "7 s", "Your pig", "Lane 1", "Lane 3", "Lane 4", "Jade", "You", "Kai", "Noor", "Efe", "600 coins",
                "If Biscuit wins, you get 400 coins", "You put in 100 coins of the 150 coins on Biscuit.", "Back")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(UiPalette.CYAN, canvas.color("You"));
        assertFalse(canvas.shows("You would get"));
        assertFalse(canvas.shows("Pick"));
        assertEquals(List.of(500F, 640F, 390F, 560F), positions());
        assertEquals("And they're off!", view.announcement());
    }

    @Test
    void theFinishShowsTheSketchAndKeepsAllFourPigs() {
        finish("won", 2);
        arrange(LARGE);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Biscuit wins!", "1st, yours", "2nd", "3rd", "4th", "Lost 150 coins", "Lost 200 coins", "Lost 100 coins", "get",
                "400 coins", "gets", "200 coins", "You got 400 coins", "New race", "Back to lobby")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(UiPalette.GREEN, canvas.color("Biscuit wins!"));
        assertEquals(UiPalette.GREEN, canvas.color("You got 400 coins"));
        assertEquals(List.of(940F, 1000F, 900F, 980F), positions());
        Rect track = tracks.get(1);
        for (Pig pig : pigs) {
            assertTrue(pig.left() >= track.x() && pig.left() + 1.65F * pig.size() <= track.right(), pig + " left " + track);
        }
        assertTrue(pigs.get(1).left() > pigs.get(3).left(), "The winner is ahead of the second");
        assertEquals(1, canvas.icons(Icon.CROWN).size());
        assertEquals("Biscuit wins! You got 400 coins", view.announcement());
    }

    @Test
    void aWinnerWithoutBackersMakesNobodyLose() {
        done("Nobody backed Turbo.\nEverybody gets their coins back.", "back", 2, new int[] {940, 900, 920, 1000}, new int[] {2, 4, 3, 1}, 0);
        pig(3, 35, 1000, "4th place", false, "pig:4,rank:1,total:0L,count:0,top:[]");
        arrange(LARGE);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("1st"));
        assertFalse(canvas.joined().contains("Lost") || canvas.joined().contains("yet"), canvas.joined());
        assertEquals(UiPalette.MUTED, canvas.color("Nobody"));
        assertEquals(UiPalette.GOLD, canvas.color("Nobody backed Turbo."));
    }

    @Test
    void pigsRunBetweenTheLastTwoFramesAndNeverPastTheLast() {
        running(100, 200, 300, 400);
        arrange(LARGE);
        draw(-1);
        assertEquals(List.of(100F, 200F, 300F, 400F), positions(), "The first frame has no start to run from");
        running(200, 300, 400, 500);
        arrange(LARGE);
        draw(-1);
        assertEquals(List.of(100F, 200F, 300F, 400F), positions());
        millis += RaceView.FRAME_MILLIS / 2;
        draw(-1);
        assertEquals(List.of(150F, 250F, 350F, 450F), positions());
        for (int wait : new int[] {RaceView.FRAME_MILLIS / 2, 1, 5_000, 600_000}) {
            millis += wait;
            draw(-1);
            assertEquals(List.of(200F, 300F, 400F, 500F), positions(), "Without a frame the pigs stand still");
        }
    }

    @Test
    void onlyTheFinishBringsAPigOverTheLine() {
        running(985, 990, 1000, 5000);
        arrange(LARGE);
        draw(-1);
        assertTrue(positions().stream().allMatch(position -> position < RaceView.TRACK), positions().toString());
        running(940, 960, 900, 980);
        arrange(LARGE);
        millis += RaceView.FRAME_MILLIS;
        finish("won", 2);
        arrange(LARGE);
        millis += RaceView.RUN_OUT_MILLIS / 2;
        draw(-1);
        assertEquals(List.of(940F, 980F, 900F, 980F), positions());
        millis += RaceView.RUN_OUT_MILLIS;
        draw(-1);
        assertEquals(List.of(940F, 1000F, 900F, 980F), positions());
    }

    @ParameterizedTest
    @CsvSource({"213, 222", "213, 129", "100, 110", "60, 60", "90, 400"})
    void theCardKeepsFourPigsBetweenStartAndFinish(int width, int height) {
        Rect box = new Rect(30, 40, width, height);
        List<Pig> before = preview(box, true, 0);
        assertEquals(box.y(), tracks.getFirst().y());
        assertEquals(box.bottom(), tracks.getLast().bottom());
        for (int now = 50; now <= 24_000; now += 50) {
            List<Pig> after = preview(box, true, now);
            assertBetween(box, after);
            for (int lane = 0; lane < 4; lane++) {
                assertTrue(Math.abs(after.get(lane).left() - before.get(lane).left()) < 1, "Lane " + lane + " jumps at " + now);
                assertTrue(after.get(lane).position() > 0, "Lane " + lane + " does not trot at " + now);
            }
            before = after;
        }
    }

    @Test
    void aLowCardShowsTwoWholePigs() {
        Rect box = new Rect(30, 40, 107, 32);
        assertEquals(2, preview(box, true, 0).size());
        assertEquals(box.bottom(), tracks.getLast().bottom());
    }

    @Test
    void theCardStandsStillWithoutAnimations() {
        Rect box = new Rect(30, 40, 213, 222);
        List<Pig> still = preview(box, false, 0);
        assertEquals(still, preview(box, false, 7_000));
        assertTrue(still.stream().allMatch(pig -> pig.position() == 0));
        assertBetween(box, still);
        assertEquals(4, still.stream().map(pig -> Math.round(pig.left() / 10)).distinct().count(), "The pigs are staggered");
        assertEquals(0, dust(box, false, 0));
    }

    @Test
    void onlyAPigThatGetsAheadRaisesDust() {
        Rect box = new Rect(30, 40, 213, 222);
        for (int now = 0; now < 12_000; now += 250) {
            List<Pig> before = preview(box, true, now);
            List<Pig> after = preview(box, true, now + 1);
            long ahead = IntStream.range(0, 4).filter(lane -> after.get(lane).left() > before.get(lane).left()).count();
            assertTrue(dust(box, true, now) <= 4 * ahead, "Dust without a pig that gets ahead at " + now);
        }
        assertTrue(dust(box, true, 0) > 0);
    }

    @Test
    void onlyMovingPigsRaiseDustInTheRace() {
        running(500, 640, 390, 560);
        arrange(LARGE);
        assertEquals(0, dust(draw(-1)), "Nothing moved yet");
        running(500, 700, 450, 600);
        arrange(LARGE);
        assertEquals(3 * 4, dust(draw(-1)), "The first pig stands still");
        millis += RaceView.FRAME_MILLIS + RaceView.FRAME_MILLIS / 2;
        assertEquals(3 * 4, dust(draw(-1)), "A late frame does not make the dust flicker");
        millis += RaceView.FRAME_MILLIS;
        assertEquals(0, dust(draw(-1)), "Without a frame the pigs stand still");
        finish("won", 2);
        arrange(LARGE);
        millis += RaceView.RUN_OUT_MILLIS / 2;
        assertEquals(4 * 4, dust(draw(-1)), "All pigs run out");
        millis += RaceView.RUN_OUT_MILLIS / 2;
        assertEquals(0, dust(draw(-1)), "After the finish all pigs stand still");
    }

    @Test
    void theCardHasTheSaddlesOfTheRace() {
        running(500, 640, 390, 560);
        arrange(LARGE);
        draw(-1);
        List<Integer> race = pigs.stream().map(Pig::color).toList();
        assertEquals(4, race.stream().distinct().count());
        assertEquals(race, preview(new Rect(30, 40, 213, 222), true, 0).stream().map(Pig::color).toList());
    }

    private static void assertBetween(Rect box, List<Pig> pigs) {
        assertEquals(4, pigs.size());
        int finish = box.right() - (box.height() / 4 >= 38 ? 30 : 14);
        for (Pig pig : pigs) {
            assertTrue(pig.left() > box.x() + 4 && pig.left() + 1.65F * pig.size() < finish, pig + " is not between start and finish of " + box);
        }
    }

    private long dust(Rect box, boolean animated, long now) {
        ViewCanvas canvas = new ViewCanvas(box);
        RaceView.preview(canvas, box, new Recorder(), animated, now);
        return dust(canvas);
    }

    private static long dust(ViewCanvas canvas) {
        return canvas.fills.stream().filter(fill -> fill.color() >>> 24 > 0 && (fill.color() & 0xFFFFFF) == 0xD8C7A8).count();
    }

    private List<Pig> preview(Rect box, boolean animated, long now) {
        pigs.clear();
        tracks.clear();
        RaceView.preview(new ViewCanvas(box), box, new Recorder(), animated, now);
        return List.copyOf(pigs);
    }

    @Test
    void aPigBetweenTwoSlotPacketsStaysOnTheTrack() {
        running(500, 640, 390, 560);
        arrange(LARGE);
        menu.entrySet().removeIf(slot -> slot.getKey() < 36 && GameData.number(GameData.read(slot.getValue()), "pig") == 2);
        arrange(LARGE);
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("Biscuit") && canvas.shows("Kai"), canvas.joined());
        assertEquals(4, pigs.size());
    }

    @ParameterizedTest
    @CsvSource({"480, 270", "667, 393", "960, 540"})
    void everythingFitsInEveryWindow(int width, int height) {
        Rect area = ModalShell.of(width, height).content();
        for (Runnable state : states()) {
            menu.clear();
            state.run();
            MenuLayout layout = arrange(area);
            assertFalse(layout.cells().isEmpty());
            assertApart(area, layout.cells());
            ViewCanvas canvas = draw(layout.cells().getFirst().slot());
            canvas.assertInside(area);
            canvas.assertTextsApart();
            for (int lane = 0; lane < pigs.size(); lane++) {
                Pig pig = pigs.get(lane);
                Rect track = tracks.get(lane);
                assertTrue(pig.left() >= track.x() && pig.left() + 1.65F * pig.size() <= track.right() && pig.bottom() <= track.bottom()
                        && pig.bottom() - 1.3F * pig.size() >= track.y() - 1, pig + " is outside " + track);
            }
        }
    }

    @Test
    void aClickOnATrackPicksThatPig() {
        joining(0, false);
        arrange(LARGE);
        assertEquals(List.of(0, 9, 18, 27), IntStream.range(0, 4).mapToObj(lane -> view.press(LANE + lane, 0, false)).toList());
        assertEquals(-1, view.press(LANE, 0, true), "A shift click does nothing");
        assertEquals(-1, view.press(LANE + 4, 0, false));
        joining(2, true);
        arrange(LARGE);
        assertEquals(-1, view.press(LANE, 0, false), "Your pig is fixed once you are in");
    }

    @Test
    void buttonsClickTheSlotWithTheirAct() {
        joining(2, true);
        arrange(LARGE);
        for (int slot : List.of(45, 47, 48, 49, 50, 51, 52, 53)) {
            assertEquals(slot, view.press(slot, 0, false));
        }
        for (int slot : List.of(-1, 0, 36, 40, 44, 46)) {
            assertEquals(-1, view.press(slot, 0, false), "Slot " + slot + " has no act");
        }
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("Take back your 100 coins") && canvas.shows("Add 100 coins to Biscuit") && canvas.shows("Add to your stake in coins"), canvas.joined());
        assertEquals(UiPalette.RED, canvas.color("Take back your 100 coins"));
    }

    @Test
    void theAnswersAndTheWayBackHaveTheirFixedPlaces() {
        PageFrame page = PageFrame.of(LARGE);
        joining(2, true);
        assertEquals(page.back(), place(arrange(LARGE), 45));
        finish("won", 2);
        MenuLayout done = arrange(LARGE);
        assertEquals(page.answers().no(), place(done, 53));
        assertEquals(page.answers().yes(), place(done, 45));
    }

    @Test
    void aStakeIsNotPaidWhileItsPriceHasNoRoom() {
        crowded();
        arrange(LARGE);
        assertTrue(draw(-1).joined().contains("Put 92233720368547.75"), draw(-1).joined());
        assertEquals(53, view.press(53, 0, false));
        arrange(new Rect(0, 0, 230, 150));
        draw(-1);
        assertEquals(-1, view.press(53, 0, false));
    }

    @Test
    void nothingCanBePressedWhileAStakeIsBeingSaved() {
        joining(2, true);
        for (int slot : List.of(47, 48, 49, 50, 51)) {
            tag(slot, null);
        }
        for (int slot : List.of(52, 53)) {
            set(slot, Items.GRAY_CONCRETE, "One moment...", "", null);
        }
        arrange(LARGE);
        for (int slot : List.of(47, 48, 49, 50, 51, 52, 53)) {
            assertEquals(-1, view.press(slot, 0, false));
        }
        ViewCanvas canvas = draw(53);
        assertEquals(UiPalette.DISABLED, canvas.color("One moment..."));
        assertEquals(canvas.fills, draw(-1).fills, "A button that does nothing does not light up");
        assertTrue(canvas.shows("250"), "The stakes stay visible");
    }

    @Test
    void amountsFollowTheDecimalsOfTheServer() {
        joining(2, false);
        String info = "v:1,game:'race',phase:'JOINING',round:'r',pot:123456L";
        tag(36, info + ",decimals:2");
        arrange(LARGE);
        ViewCanvas cents = draw(-1);
        assertEquals(UiPalette.GOLD, cents.color("1,234.56"), "Whole, without the unit that has no room");
        assertFalse(cents.shows("1,234.56 coins"), cents.joined());
        tag(36, info + ",decimals:0");
        arrange(LARGE);
        assertTrue(draw(-1).shows("123,456 coins"));
        tag(36, info + ",decimals:-1");
        arrange(LARGE);
        String shown = draw(-1).joined();
        assertFalse(shown.contains("456"), "A wrong amount is worse than none: " + shown);
    }

    @ParameterizedTest
    @CsvSource({"480, 270", "667, 393", "960, 540"})
    void allLanesNameTheUnitOrNoneDoes(int width, int height) {
        joining(2, false);
        arrange(ModalShell.of(width, height).content());
        ViewCanvas canvas = draw(-1);
        List<String> amounts = List.of("150", "600", "300", "1,200");
        long named = amounts.stream().filter(amount -> canvas.shows(amount + " coins")).count();
        long bare = amounts.stream().filter(canvas::shows).count();
        assertEquals(4, named + bare, "Every amount is there once and whole: " + canvas.joined());
        assertTrue(named == 0 || bare == 0, canvas.joined());
    }

    @Test
    void aUnitNeverCostsAPartOfANameAndBothBackersAreAlike() {
        joining(2, false);
        backers(backer("Mila", 213) + "," + backer("Finn", 1));
        arrange(LARGE);
        ViewCanvas roomy = draw(-1);
        assertTrue(roomy.shows("213 coins") && roomy.shows("1 coin"), roomy.joined());

        String name = "Bartholomew1";
        backers(backer(name, 213) + "," + backer("Finn", 107));
        arrange(LARGE);
        ViewCanvas full = draw(-1);
        assertTrue(full.shows(name) && full.shows("213") && full.shows("107"), full.joined());
        assertFalse(full.shows("213 coins") || full.shows("107 coins"), full.joined());
    }

    @ParameterizedTest
    @CsvSource({"660, false, Your stake in coins", "660, true, Add to your stake in coins", "400, true, Add to your stake in coins",
            "240, false, Your stake in coins"})
    void theTitleNamesTheUnitOfTheBareStakes(int width, boolean in, String title) {
        joining(2, in);
        MenuLayout layout = arrange(new Rect(13, 48, width, 350));
        ViewCanvas canvas = draw(-1);
        assertTrue(canvas.shows("10") && canvas.shows("250"), canvas.joined());
        assertTrue(canvas.text(title).area().right() <= place(layout, 53).x(), "The title stays off the main button");
        assertTrue(canvas.text(title).area().bottom() <= place(layout, 47).y(), "The title stands above the stakes");
    }

    @Test
    void anOwnAmountNamesItsUnitOnlyWhenItFits() {
        joining(2, false);
        set(51, Items.NAME_TAG, "Other amount", "Now: 75 coins", "act:'other'");
        arrange(LARGE);
        assertTrue(draw(-1).shows("75 coins"), draw(-1).joined());
        set(51, Items.NAME_TAG, "Other amount", "Now: 4,999 coins", "act:'other'");
        arrange(LARGE);
        assertTrue(draw(-1).shows("4,999"), draw(-1).joined());
    }

    @Test
    void anotherCurrencyIsNeverCalledCoins() {
        for (String format : List.of("%s gems", "$%s")) {
            joining(2, false);
            set(36, Items.GOLD_INGOT, format.formatted("1,100") + " in the pot", "", "v:1,decimals:2,game:'race',phase:'JOINING',round:'r',pot:110000L");
            for (Rect area : List.of(ModalShell.of(480, 270).content(), LARGE)) {
                arrange(area);
                ViewCanvas canvas = draw(-1);
                assertTrue(canvas.texts.stream().noneMatch(text -> text.value().matches(".*\\d coins?\\b.*")), canvas.joined());
                assertFalse(canvas.joined().contains("in coins"), canvas.joined());
            }
            ViewCanvas canvas = draw(-1);
            assertTrue(canvas.shows("Your stake"), canvas.joined());
            for (String amount : List.of("1,100", "700", "1,200", "200")) {
                assertTrue(canvas.shows(format.formatted(amount)), "Missing " + format.formatted(amount) + " in " + canvas.joined());
            }
            assertTrue(canvas.shows("Put " + format.formatted("100") + " on Biscuit"), canvas.joined());
        }
    }

    @Test
    void onlyThisMenuInThisVersionIsSupported() {
        joining(0, false);
        assertTrue(supports());
        assertFalse(view.supports("Connect four", 6, entries()));
        assertFalse(view.supports("Pig race", 5, entries()));
        assertFalse(view.supports("Pig race", 6, List.of()));
        for (String broken : new String[] {null, "", "v:2,game:'race',phase:'JOINING'", "v:1,game:'connect4',phase:'JOINING'", "v:1,game:'race'",
                "v:1,game:'race',phase:'SOMETHING'", "v:'1',game:'race',phase:'JOINING'", "v:1,game:1,phase:2"}) {
            tag(36, broken);
            assertFalse(supports(), String.valueOf(broken));
        }
    }

    // --- menus as SimpleEconomy sends them

    private List<Runnable> states() {
        return List.of(() -> joining(0, false), () -> joining(2, false), () -> joining(2, true), this::idle, () -> running(0, 985, 400, 700),
                () -> finish("won", 2), () -> finish("lost", 1),
                () -> done("Only one pig was backed.\nEverybody gets their coins back.", "back", 2, new int[4], new int[4], 0),
                this::halted, this::crowded);
    }

    private void idle() {
        joining(0, false);
        for (int lane = 0; lane < 4; lane++) {
            pig(lane, lane * 9, 0, "Click to pick\nYou would get 10 coins\nNobody backs this pig", false,
                    "act:'pick:" + (lane + 1) + "',pig:" + (lane + 1) + ",total:0L,count:0,top:[],would:1000L");
        }
        set(36, Items.GOLD_INGOT, "0 coins in the pot", "", "v:1,decimals:2,game:'race',phase:'IDLE',pot:0L");
        set(44, Items.ORANGE_CONCRETE, "Back a pig to start a race", "It starts 40 seconds after the first stake.", "ticks:0,of:800");
    }

    private void joining(int picked, boolean in) {
        menu.clear();
        String own = in ? ",you:2,stake:10000L,would:55000L" : "";
        set(36, Items.GOLD_INGOT, "1,100 coins in the pot", "Backers of the winner share it.", "v:1,decimals:2,game:'race',phase:'JOINING',round:'r',pot:110000L" + own);
        set(44, Items.ORANGE_CONCRETE, "Race starts in 24 seconds", "11 players are in", "ticks:480,of:800");
        List<String> tops = List.of(backer("Jade", 150) + "," + backer("Noor", 100) + "," + backer("Efe", 100), backer("Kai", 100),
                backer("Mila", 200) + "," + backer("Finn", 100), "");
        int[] totals = {700, 100, 300, 0};
        int[] counts = {8, 1, 2, 0};
        int[] would = {150, 600, 300, 1_200};
        for (int lane = 0; lane < 4; lane++) {
            String act = in ? "" : "act:'pick:" + (lane + 1) + "',";
            String lore = lane == 0 ? "Click to pick\nYou would get 150 coins\nJade: 150 coins\n+5 more\nTotal: 700 coins" : "Total: " + totals[lane] + " coins";
            for (int slot = lane * 9 + 1; slot < lane * 9 + 9; slot++) {
                set(slot, Items.RED_STAINED_GLASS_PANE, NAMES.get(lane), lore, in ? null : "act:'pick:" + (lane + 1) + "'");
            }
            pig(lane, lane * 9, 0, lore, picked == lane + 1, act + "pig:" + (lane + 1) + ",total:" + totals[lane] + "00L,count:" + counts[lane]
                    + ",top:[" + tops.get(lane) + "]" + (in && lane != 1 ? "" : ",would:" + would[lane] + "00L"));
        }
        set(40, Items.PLAYER_HEAD, in ? "Biscuit" : "Pick your pig", "Stake: 100 coins", null);
        common();
        int[] presets = {10, 50, 100, 250};
        for (int i = 0; i < 4; i++) {
            set(47 + i, i == 2 ? Items.GOLD_BLOCK : Items.GOLD_NUGGET, presets[i] + " coins", "", "act:'stake:" + presets[i] + "00'");
        }
        set(51, Items.NAME_TAG, "Other amount", "Min: 10 coins\nMax: 5,000 coins", "act:'other'");
        if (in) {
            set(52, Items.RED_CONCRETE, "Take back your 100 coins", "You can do this until the race starts.", "act:'leave'");
        }
        if (picked == 0) {
            set(53, Items.GRAY_CONCRETE, "Pick a pig first", "", null);
        } else {
            set(53, Items.LIME_CONCRETE, in ? "Add 100 to Biscuit" : "Put 100 on Biscuit", "What you get can still change.", "act:'enter'");
        }
    }

    private void backers(String top) {
        pig(2, 18, 0, "Total", false, "act:'pick:3',pig:3,total:30000L,count:2,top:[" + top + "],would:30000L");
    }

    private void running(int... positions) {
        menu.clear();
        set(36, Items.GOLD_INGOT, "600 coins in the pot", "", "v:1,decimals:2,game:'race',phase:'RUNNING',round:'r',pot:60000L,you:2,stake:10000L,would:40000L");
        set(44, Items.ORANGE_CONCRETE, "7 seconds to go", "You can close this.\nThe result also comes in chat.",
                "ticks:140,of:240,pos:[I;" + positions[0] + "," + positions[1] + "," + positions[2] + "," + positions[3] + "]");
        set(40, Items.PLAYER_HEAD, "If Biscuit wins, you get 400 coins", "You put in 100 coins of the 150 coins on Biscuit.", null);
        runners(positions, new int[4], 0);
        common();
    }

    private void finish(String result, int you) {
        done("Biscuit wins!", result, you, new int[] {940, 1000, 900, 980}, new int[] {3, 1, 4, 2}, 400);
    }

    private void done(String ending, String result, int you, int[] positions, int[] ranks, int payout) {
        menu.clear();
        set(36, Items.GOLD_INGOT, "600 coins in the pot", "", "v:1,decimals:2,game:'race',phase:'DONE',round:'r',pot:60000L,you:" + you + ",stake:10000L,won:"
                + payout + "00L,result:'" + result + "'");
        set(44, Items.ORANGE_CONCRETE, "The race is over", ending,
                "ticks:0,of:240,pos:[I;" + positions[0] + "," + positions[1] + "," + positions[2] + "," + positions[3] + "]");
        String said = switch (result) {
            case "won" -> "You got 400 coins";
            case "lost" -> "You lost 150 coins";
            default -> "You get your 100 coins back";
        };
        set(40, Items.PLAYER_HEAD, said, "You put in 100 coins of the 150 coins on Biscuit.", null);
        runners(positions, ranks, payout);
        common();
        set(53, Items.LIME_CONCRETE, "New race", "Go to the next race. This takes no coins.", "act:'new'");
    }

    private void runners(int[] positions, int[] ranks, int payout) {
        List<String> tops = List.of(backer("Jade", 150), "{id:'" + ME + "',name:'Me',stake:10000L,payout:" + payout + "00L},{id:'k',name:'Kai',stake:5000L,payout:"
                + payout / 2 + "00L}", backer("Noor", 200), backer("Efe", 100));
        int[] totals = {150, 150, 200, 100};
        for (int lane = 0; lane < 4; lane++) {
            int position = Math.clamp(positions[lane], 0, 1000);
            pig(lane, lane * 9 + position * 8 / 1000, position, "Total: " + totals[lane] + " coins", false, "pig:" + (lane + 1) + ",total:" + totals[lane]
                    + "00L,count:" + (lane == 1 ? 2 : 1) + ",top:[" + tops.get(lane) + "]" + (ranks[lane] > 0 ? ",rank:" + ranks[lane] : ""));
        }
    }

    private void crowded() {
        joining(1, false);
        String huge = "9223372036854775L";
        String top = Stream.of("a", "b").map(id -> "{id:'" + id + "',name:'" + LONG + "',stake:" + huge + "}").reduce((a, b) -> a + "," + b).orElseThrow();
        for (int lane = 0; lane < 4; lane++) {
            pig(lane, lane * 9, 0, "Total: 92,233,720,368,547.75 coins", lane == 0, "act:'pick:" + (lane + 1) + "',pig:" + (lane + 1) + ",total:" + huge
                    + ",count:" + (lane < 2 ? 2 : 1_002) + ",top:[" + top + (lane < 2 ? "" : "," + backer(LONG, 1)) + "],would:" + huge);
        }
        set(36, Items.GOLD_INGOT, "92,233,720,368,547.75 coins in the pot", "", "v:1,decimals:2,game:'race',phase:'JOINING',round:'r',pot:" + huge);
        set(51, Items.NAME_TAG, "Other amount", "Now: 92,233,720,368,547.75 coins", "act:'other'");
        set(53, Items.LIME_CONCRETE, "Put 92233720368547.75 on Truffle", "", "act:'enter'");
    }

    private void halted() {
        menu.clear();
        set(36, Items.BARRIER, "Race unavailable", "Closed until the next restart\nPending stakes are held for recovery\nYour coins are safe.\n"
                + "You get them back when the server restarts.", "v:1,decimals:2,game:'race',phase:'HALTED',round:'r',pot:110000L");
        set(45, Items.ARROW, "Back", "", "act:'back'");
    }

    private void common() {
        set(45, Items.ARROW, "Back", "", "act:'back'");
        set(46, Items.BOOK, "Rules", "Every pig has the same chance.\nBackers of the winner share the pot by stake.\n"
                + "Only one pig backed, or nobody backed the winner?\nEverybody gets their coins back.", null);
    }

    private static String backer(String name, int coins) {
        return "{id:'" + name + "',name:'" + name + "',stake:" + coins + "00L}";
    }

    private void pig(int lane, int slot, int position, String lore, boolean glint, String tag) {
        set(slot, Items.PLAYER_HEAD, NAMES.get(lane), lore, tag);
        if (glint) {
            menu.get(slot).set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
    }

    private void set(int slot, Item item, String name, String lore, String tag) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(lore.lines().<Component>map(Component::literal).toList()));
        menu.put(slot, stack);
        tag(slot, tag);
    }

    private void tag(int slot, String tag) {
        ItemStack stack = menu.get(slot).copy();
        stack.remove(DataComponents.CUSTOM_DATA);
        if (tag != null) {
            try {
                stack.set(DataComponents.CUSTOM_DATA, CustomData.of(TagParser.parseTag("{simpleeconomy_game:{" + tag + "}}")));
            } catch (CommandSyntaxException broken) {
                throw new IllegalArgumentException(tag, broken);
            }
        }
        menu.put(slot, stack);
    }

    private ItemStack stack(int slot) {
        return menu.getOrDefault(slot, ItemStack.EMPTY);
    }

    private List<MenuEntry> entries() {
        return menu.entrySet().stream().map(slot -> new MenuEntry(slot.getKey(), slot.getValue().getHoverName().getString(),
                String.join("\n", slot.getValue().getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream().map(Component::getString).toList()),
                MenuKind.Role.CARD)).toList();
    }

    private boolean supports() {
        return view.supports("Pig race", 6, entries());
    }

    private MenuLayout arrange(Rect area) {
        return view.arrange(area, entries(), "", 0);
    }

    private ViewCanvas draw(int pointed) {
        pigs.clear();
        tracks.clear();
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, this::stack, pointed);
        return canvas;
    }

    private List<Float> positions() {
        return pigs.stream().map(Pig::position).toList();
    }

    private static long count(ViewCanvas canvas, String value) {
        return canvas.texts.stream().filter(text -> text.value().equals(value)).count();
    }

    private static Rect place(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).map(cell -> new Rect(cell.x(), cell.y(), cell.width(), cell.height()))
                .findFirst().orElseThrow();
    }

    private static void assertApart(Rect area, List<Cell> cells) {
        List<Rect> places = cells.stream().map(cell -> new Rect(cell.x(), cell.y(), cell.width(), cell.height())).toList();
        for (int i = 0; i < places.size(); i++) {
            Rect place = places.get(i);
            assertTrue(place.width() >= 14 && place.height() >= 12, place + " is too small");
            assertEquals(place, place.intersect(area), "Outside the area");
            for (Rect other : places.subList(i + 1, places.size())) {
                Rect overlap = place.intersect(other);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, place + " covers " + other);
            }
        }
    }
}
