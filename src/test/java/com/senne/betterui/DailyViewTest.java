package com.senne.betterui;

import static com.senne.betterui.DailyCalendarTest.COVERED;
import static com.senne.betterui.DailyCalendarTest.IN_USE;
import static com.senne.betterui.DailyCalendarTest.KEEPS;
import static com.senne.betterui.DailyCalendarTest.LOST;
import static com.senne.betterui.DailyCalendarTest.OLD;
import static com.senne.betterui.DailyCalendarTest.RESETS;
import static com.senne.betterui.DailyCalendarTest.menu;
import static com.senne.betterui.DailyCalendarTest.message;
import static com.senne.betterui.DailyCalendarTest.without;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.IntStream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DailyViewTest {
    private static final Rect LARGE = new Rect(13, 48, 660, 350);
    private static final Font NARROW = ViewCanvas.font(new Narrow());
    private static final List<Rect> AREAS = List.of(content(960, 540), content(667, 393), content(480, 270), content(427, 240),
            content(320, 240), new Rect(13, 48, 244, 130), new Rect(13, 48, 228, 130));

    private Instant now = Instant.parse("2026-12-28T13:48:00Z");
    private int balanceRequests;
    private final DailyView view = new DailyView(() -> now, () -> balanceRequests++);
    private MenuLayout layout;
    private Rect area;
    private List<MenuEntry> entries;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theOwnersWindowShowsTheSketchOfAReadyDay() {
        arrange(LARGE, menu(COVERED, 7, 13, "ready"));
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, "12", "days in a row", "You can miss one day and keep your streak", "Day 13 is ready", "Collect 350 coins",
                "Day 8", "Day 9", "Day 10", "Day 11", "Day 12", "Day 13", "Day 14", "Today", "Big reward", "100 coins",
                "150 coins", "200 coins", "250 coins", "300 coins", "350 coins", "1,900 coins", "Back");
        assertEquals(4, canvas.text("12").scale());
        assertEquals(2, canvas.text("days in a row").scale());
        assertEquals(1.5F, canvas.text("350 coins").scale());
        assertEquals(1.5F, canvas.text("1,900 coins").scale());
        assertEquals(UiPalette.MUTED, canvas.color("300 coins"));
        assertEquals(UiPalette.GOLD, canvas.color("350 coins"));
        assertEquals(5, canvas.icons(Icon.CHECK).size());
        assertEquals(List.of(46, 46, 46, 46, 46, 62, 84), IntStream.rangeClosed(10, 16).map(slot -> cell(slot).width()).boxed().toList());
        assertTrue(view.ownHeading());
        assertNull(view.searchFrame());
    }

    @ParameterizedTest
    @ValueSource(strings = {OLD, COVERED})
    void aCollectedDayCountsDownToTheNext(String rule) {
        arrange(LARGE, menu(rule, 7, 13, "claimed"));
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, "13", "Day 13 is done", "Big reward in", "9 h 12 min", "Today", "Big reward");
        assertEquals(2, canvas.text("9 h 12 min").scale());
        assertEquals(UiPalette.GREEN, canvas.color("Day 13 is done"));
        assertFalse(canvas.joined().contains("Collect"), canvas.joined());

        now = now.plus(Duration.ofMinutes(552).minusSeconds(1));
        assertShows(draw(-1), "1 min");
    }

    @Test
    void anOrdinaryDayIsNotCalledABigReward() {
        arrange(LARGE, menu(COVERED, 7, 3, "claimed"));
        assertShows(draw(-1), "Next reward in", "9 h 12 min");
        arrange(LARGE, menu(COVERED, 7, 7, "claimed"));
        assertShows(draw(-1), "Next reward in", "9 h 12 min");
    }

    @Test
    void aClaimAheadWaitsForTheMomentThatWasSent() {
        arrange(LARGE, menu(COVERED, 7, 3, "ahead"));
        assertShows(draw(-1), "Day 3 is done", "Next reward in", "1 day 9 h");
        assertEquals(-1, view.press(4, 0, false));
    }

    @ParameterizedTest
    @ValueSource(strings = {OLD, COVERED})
    void afterMidnightAnOldAnswerIsNoLongerCalledToday(String rule) {
        List<MenuEntry> claimed = menu(rule, 7, 13, "claimed");
        arrange(LARGE, claimed);
        now = Instant.parse("2026-12-28T23:00:00Z");
        arrange(LARGE, List.copyOf(claimed));
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, "The next day is here", "Open this menu again");
        assertFalse(canvas.joined().contains(" min") || canvas.shows("Today"), canvas.joined());
        assertEquals(-1, view.press(4, 0, false));
    }

    @Test
    void afterMidnightTheButtonNoLongerPromisesAnAmount() {
        arrange(LARGE, menu(COVERED, 7, 13, "ready"));
        now = Instant.parse("2026-12-28T23:00:00Z");
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, "A new day has started", "Collect today's reward");
        assertFalse(canvas.shows("Collect 350 coins"));
        assertEquals(4, view.press(4, 0, false));
    }

    @Test
    void aWrongClockOrAMissingTimeShowsNoNumber() {
        List<MenuEntry> claimed = menu(COVERED, 7, 13, "claimed");
        now = Instant.parse("2025-12-28T13:48:00Z");
        arrange(LARGE, claimed);
        assertShows(draw(-1), "Come back tomorrow");
        arrange(LARGE, without(claimed, 8));
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, "Come back tomorrow", "Daily Rewards", "Day 13 is done");
        assertFalse(canvas.joined().contains("in a row") || canvas.joined().contains(" min"), canvas.joined());
    }

    @Test
    void missedDaysAreOnlyExplainedByAServerThatSendsTheRule() {
        assertRule(OLD, "Grace days: 1", UiPalette.MUTED, "day streak");
        assertRule(COVERED, "You can miss one day and keep your streak", UiPalette.MUTED, "days in a row");
        assertRule(IN_USE, "Collect today to keep your streak", UiPalette.ORANGE, "days in a row");
        assertRule(LOST, "Streak lost, you start at day 1 again", UiPalette.RED, "days in a row");
        assertRule(RESETS, "Missing a day resets your streak", UiPalette.MUTED, "days in a row");
        assertRule(KEEPS, "Missed days do not reset your streak", UiPalette.MUTED, "day streak");
        assertRule("Some other rule", "Some other rule", UiPalette.MUTED, "day streak");
        arrange(LARGE, menu(OLD, 7, 13, "ready"));
        assertFalse(draw(-1).joined().toLowerCase().contains("miss"));
    }

    @Test
    void onlyALostStreakShowsACampfireWithoutFire() {
        for (String rule : List.of(OLD, COVERED, IN_USE, RESETS, KEEPS)) {
            arrange(LARGE, menu(rule, 7, 13, "ready"));
            assertStreakPicture(fireSpot(), true);
        }
        arrange(LARGE, menu(LOST, 7, 13, "ready"));
        Rect spot = fireSpot();
        assertStreakPicture(spot, false);
        view.reset();
        arrange(LARGE, message("Claiming..."));
        assertStreakPicture(spot, false);
        view.reset();
        arrange(LARGE, menu(COVERED, 7, 1, "claimed"));
        assertStreakPicture(spot, true);
    }

    @Test
    void theBigRewardIsARealChestBelowItsShadeAndCheck() {
        arrange(LARGE, menu(COVERED, 14, 13, "ready"));
        turn(-1);
        ViewCanvas canvas = draw(-1);
        Rect box = rect(cell(16));
        List<ViewCanvas.Stack> chests = canvas.stacks.stream().filter(drawn -> drawn.stack().is(Items.CHEST)).toList();
        assertEquals(1, chests.size());
        Rect chest = chests.getFirst().area();
        assertEquals(chest, chest.intersect(box));
        List<ViewCanvas.Fill> above = canvas.fills.stream().filter(fill -> fill.z() > chests.getFirst().z()).toList();
        assertTrue(above.stream().anyMatch(fill -> chest.equals(chest.intersect(fill.area()))), "The shade covers the whole chest");
        assertTrue(above.stream().anyMatch(fill -> fill.color() == UiPalette.GREEN && fill.area().right() > box.right()));
    }

    @ParameterizedTest
    @CsvSource({"ready, false", "claimed, false", "claimed, true"})
    void aBigRewardThatIsNotCollectedIsFullyLit(String state, boolean late) {
        arrange(LARGE, menu(COVERED, 7, 13, state));
        now = late ? Instant.parse("2026-12-28T23:00:00Z") : now;
        ViewCanvas canvas = draw(-1);
        ViewCanvas.Stack chest = canvas.stacks.stream().filter(drawn -> drawn.stack().is(Items.CHEST)).findFirst().orElseThrow();
        assertFalse(canvas.fills.stream().filter(fill -> fill.z() > chest.z()).map(fill -> fill.area().intersect(chest.area()))
                .anyMatch(shared -> shared.width() > 0 && shared.height() > 0));
    }

    @Test
    void allDaysWriteTheirAmountInTheSameForm() {
        for (Rect area : AREAS) {
            for (Font font : List.of(ViewCanvas.FONT, NARROW)) {
                for (int day : new int[]{3, 7, 13, 14}) {
                    for (String state : List.of("ready", "claimed")) {
                        arrange(area, menu(COVERED, 7, day, state));
                        List<String> amounts = draw(font, -1).texts.stream().map(ViewCanvas.Text::value)
                                .filter(text -> text.matches("(\\d,)?\\d{3}( coins)?")).toList();
                        assertEquals(7, amounts.size(), area + " " + amounts);
                        assertEquals(1, amounts.stream().map(text -> text.endsWith(" coins")).distinct().count(), area + " " + amounts);
                    }
                }
            }
        }
    }

    @Test
    void theCoinGoesBeforeTheUnitAndTheUnitGoesForAllDays() {
        arrange(content(480, 270), menu(COVERED, 7, 13, "ready"));
        ViewCanvas words = draw(NARROW, -1);
        assertShows(words, "100 coins", "350 coins", "1,900 coins");
        assertEquals(0, words.icons(Icon.COIN).size());
        ViewCanvas numbers = draw(-1);
        assertShows(numbers, "100", "350", "1,900");
        assertEquals(7, numbers.icons(Icon.COIN).size());
    }

    @Test
    void aRewardOverTheLimitWarnsInEveryWindowAndPromisesNothing() {
        for (Rect area : AREAS) {
            for (Font font : List.of(ViewCanvas.FONT, NARROW)) {
                arrange(area, menu(COVERED, 7, 13, "capped"));
                ViewCanvas canvas = draw(font, -1);
                assertTrue(canvas.texts.stream().anyMatch(text -> text.value().contains("ay pay no coins") && text.color() == UiPalette.RED),
                        area + " " + canvas.joined());
                assertFalse(canvas.joined().contains("Collect 350"), canvas.joined());
                assertEquals(4, view.press(4, 0, false));
            }
        }
        arrange(LARGE, menu(COVERED, 7, 13, "capped"));
        assertShows(draw(-1), "Collect day 13", "Balance limit: this may pay no coins", "It still uses up today's reward");
    }

    @ParameterizedTest
    @CsvSource({"ready, true", "capped, true", "claimed, false", "ahead, false"})
    void onlyTheButtonsOfTheServerAnswer(String state, boolean open) {
        arrange(LARGE, menu(COVERED, 14, 9, state));
        for (int slot = 0; slot < 54; slot++) {
            boolean answers = slot == 0 || open && (slot == 4 || slot == 20);
            assertEquals(answers ? slot : -1, view.press(slot, 0, false), state + " " + slot);
            assertEquals(-1, view.press(slot, 0, true), "The server ignores shift clicks");
        }
    }

    @ParameterizedTest
    @CsvSource({"Loading..., Loading..., -1", "Claiming..., Collecting..., -1", "Could not load your streak, Try again, 4",
            "Economy unavailable, Try again later, -1"})
    void anAnswerWithoutDaysHasItsOwnText(String name, String shown, int sent) {
        for (Rect area : AREAS) {
            DailyView fresh = new DailyView(() -> now, () -> { });
            MenuLayout layout = fresh.arrange(area, message(name), "", 0);
            assertEquals(List.of(4, 0), layout.cells().stream().map(Cell::slot).toList());
            assertEquals(sent, fresh.press(4, 0, false));
            assertEquals(0, fresh.press(0, 0, false));
            ViewCanvas canvas = new ViewCanvas();
            fresh.draw(canvas, ViewCanvas.FONT, slot -> {
                throw new AssertionError("No item is needed");
            }, -1);
            canvas.assertInside(area);
            canvas.assertTextsApart();
            assertTrue(canvas.joined().contains("Rewards"), canvas.joined());
        }
        arrange(LARGE, message(name));
        assertShows(draw(-1), shown);
    }

    @Test
    void theDaysStayWhileTheServerWorksOnAClaim() {
        arrange(LARGE, menu(COVERED, 7, 13, "ready"));
        for (String name : List.of("Claiming...", "Loading...")) {
            view.reset();
            MenuLayout layout = arrange(LARGE, message(name));
            assertShows(draw(-1), "12", "Day 13", "Day 14");
            assertEquals(List.of(4, 0), layout.cells().stream().map(Cell::slot).toList());
            assertEquals(-1, view.press(4, 0, false));
            assertEquals(-1, view.press(15, 0, false));
        }
        view.reset();
        arrange(LARGE, menu(COVERED, 7, 13, "claimed"));
        assertShows(draw(-1), "13", "Day 13 is done");
        view.reset();
        arrange(LARGE, message("Could not load your streak", "Click to retry"));
        assertFalse(draw(-1).shows("Day 13"), "Old days do not stand beside an error");
    }

    @Test
    void theBalanceIsAskedForAsSoonAsTheServerShowsTheClaimAsCollected() {
        arrange(LARGE, menu(COVERED, 7, 13, "ready"));
        for (String name : List.of("Claiming...", "Loading...")) {
            view.reset();
            arrange(LARGE, message(name));
        }
        assertEquals(0, balanceRequests);
        view.reset();
        arrange(LARGE, menu(COVERED, 7, 13, "claimed"));
        assertEquals(1, balanceRequests);
        view.reset();
        arrange(LARGE, without(menu(COVERED, 7, 13, "claimed"), 8));
        assertEquals(1, balanceRequests);
    }

    @Test
    void theBalanceIsAskedForWhenTheWaitingAnswersAreSkipped() {
        arrange(LARGE, menu(COVERED, 7, 13, "ready"));
        view.reset();
        arrange(LARGE, menu(COVERED, 7, 13, "claimed"));
        assertEquals(1, balanceRequests);
    }

    @Test
    void noBalanceIsAskedForWithoutAConfirmedClaim() {
        arrange(LARGE, menu(COVERED, 7, 13, "claimed"));
        view.reset();
        arrange(LARGE, menu(COVERED, 7, 14, "ready"));
        for (String name : List.of("Claiming...", "Loading...")) {
            view.reset();
            arrange(LARGE, message(name));
        }
        view.reset();
        arrange(LARGE, menu(COVERED, 7, 14, "ready"));
        assertEquals(0, balanceRequests);
    }

    @Test
    void aLongCycleOpensAtTodayAndTurnsPerWeek() {
        arrange(LARGE, menu(COVERED, 30, 9, "ready"));
        assertEquals(8, firstDay());
        List<Integer> seen = new ArrayList<>();
        while (layout.page() < layout.pages() - 1) {
            turn(1);
            seen.add(firstDay());
        }
        assertEquals(List.of(15, 22, 24), seen);
        seen.clear();
        while (layout.page() > 0) {
            turn(-1);
            seen.add(firstDay());
        }
        assertEquals(List.of(22, 15, 8, 1), seen);
        turn(1);
        arrange(LARGE, entries);
        assertEquals(8, firstDay(), "The page stays when the window changes");
        view.reset();
        arrange(LARGE, menu(COVERED, 30, 30, "claimed"));
        assertEquals(24, firstDay());
        arrange(LARGE, menu(COVERED, 7, 3, "ready"));
        assertNull(layout.pager());
    }

    @ParameterizedTest
    @ValueSource(ints = {7, 14, 30})
    void everythingFitsAtEverySizeInBothFontsAndEveryDayCanBeReached(int cycle) {
        for (Rect area : AREAS) {
            for (Font font : List.of(ViewCanvas.FONT, NARROW)) {
                for (String rule : List.of(OLD, COVERED, IN_USE, LOST, "A rule that this version of the menu has never seen before")) {
                    for (String state : List.of("ready", "capped", "claimed", "ahead")) {
                        for (int focus : new int[]{1, cycle, cycle * 40 + 5}) {
                            view.reset();
                            arrange(area, menu(rule, cycle, focus, state));
                            assertEveryDay(area, font, cycle, area + " " + state + " day " + focus);
                        }
                    }
                }
            }
        }
    }

    @Test
    void theNarratorSaysWhatEveryPartDoes() {
        arrange(LARGE, menu(COVERED, 14, 13, "ready"));
        assertEquals(List.of("Day 13 is ready", "Collect 350 coins"), describe(4));
        assertEquals(List.of("Daily reward streak", "12 days in a row", "Best: 21", "You can miss one day and keep your streak"), describe(8));
        assertEquals(List.of("Day 12", "300 coins", "Collected"), describe(23));
        assertEquals(List.of("Day 13, today", "350 coins", "Ready to collect"), describe(24));
        assertEquals(List.of("Day 14", "1,900 coins", "Big reward", "Later"), describe(25));
        assertEquals(List.of(), describe(0));

        arrange(LARGE, menu(COVERED, 14, 13, "claimed"));
        assertEquals(List.of("Day 13 is done", "Big reward in 9 h 12 min"), describe(4));
        arrange(LARGE, menu(COVERED, 14, 13, "capped"));
        assertEquals(List.of("Day 13 is ready", "Collect day 13", "Balance limit: this may pay no coins", "It still uses up today's reward"),
                describe(4));
    }

    @Test
    void theReadyDayWarnsAboutTheLimitLikeTheButton() {
        arrange(LARGE, menu(COVERED, 7, 13, "capped"));
        assertEquals(List.of("Day 13, today", "350 coins", "Ready to collect", "Balance limit: this may pay no coins",
                "It still uses up today's reward"), describe(15));
        assertEquals(List.of("Day 14", "1,900 coins", "Big reward", "Later"), describe(16));
    }

    @ParameterizedTest
    @ValueSource(strings = {OLD, COVERED, IN_USE, RESETS, LOST})
    void afterMidnightNothingOldIsSaidOrDrawn(String rule) {
        for (Rect window : AREAS) {
            for (String state : List.of("ready", "capped", "claimed")) {
                now = Instant.parse("2026-12-28T13:48:00Z");
                DailyView fresh = new DailyView(() -> now, () -> { });
                fresh.arrange(window, menu(rule, 7, 13, state), "", 0);
                int changing = state.equals("claimed") ? 16 : 15;
                assertFalse(fresh.ownTooltip(changing));
                assertFalse(fresh.ownTooltip(4));
                assertFalse(fresh.ownTooltip(8));
                now = Instant.parse("2026-12-28T23:00:00Z");
                assertTrue(fresh.ownTooltip(changing));
                assertTrue(fresh.ownTooltip(4));
                assertTrue(fresh.ownTooltip(8));
                assertFalse(fresh.ownTooltip(14));
                assertFalse(fresh.ownTooltip(0));
                ViewCanvas canvas = new ViewCanvas();
                fresh.draw(canvas, ViewCanvas.FONT, slot -> null, -1);
                canvas.assertInside(window);
                canvas.assertTextsApart();
                String gone = state.equals("claimed") ? "1,900" : "350";
                String streak = state.equals("claimed") ? "13" : "12";
                assertFalse(canvas.texts.stream().anyMatch(drawn -> drawn.value().equals(streak) && drawn.scale() > 1), canvas.joined());
                for (String text : List.of("in a row", "day streak", "Grace", "grace", "miss", "Missing", "lost", "keep", "Today", gone)) {
                    assertFalse(canvas.texts.stream().anyMatch(drawn -> drawn.value().contains(text)), state + " still shows " + text + " in " + canvas.joined());
                }
                assertEquals(List.of("Daily reward streak", "Best: 21", "A new day has started"), fresh.describe(8, slot -> null));
            }
        }
    }

    @Test
    void afterMidnightTheOldDaysSayWhatToDo() {
        arrange(LARGE, menu(COVERED, 7, 13, "ready"));
        now = Instant.parse("2026-12-28T23:00:00Z");
        assertEquals(List.of("Day 13", "A new day has started", "Collect today's reward"), describe(15));
        assertEquals(List.of("Day 12", "300 coins", "Collected"), describe(14));
        for (String state : List.of("claimed", "ahead")) {
            now = Instant.parse("2026-12-28T13:48:00Z");
            arrange(LARGE, menu(COVERED, 7, 13, state));
            now = Instant.parse("2026-12-29T23:00:00Z");
            assertEquals(List.of("Day 14", "A new day has started", "Open this menu again"), describe(16));
            assertEquals(List.of("Day 13", "350 coins", "Collected"), describe(15));
        }
    }

    @Test
    void theSecondClickOfARetryDoesNotCollect() {
        List<MenuEntry> failed = message("Could not load your streak", "Click to retry");
        arrange(LARGE, failed);
        assertEquals(4, view.press(4, 0, false));
        view.reset();
        arrange(LARGE, message("Loading..."));
        now = now.plusMillis(100);
        assertEquals(-1, view.press(4, 0, false));
        view.reset();
        arrange(LARGE, menu(COVERED, 14, 9, "ready"));
        now = now.plusMillis(149);
        assertEquals(-1, view.press(4, 0, false));
        assertEquals(20, view.press(20, 0, false), "Another button is not a second click");
        assertEquals(0, view.press(0, 0, false));
        turn(-1);
        assertEquals(1, firstDay());
        now = now.plusMillis(1);
        assertEquals(4, view.press(4, 0, false));
    }

    @Test
    void aRetryWorksAgainAndAClockThatIsSetBackDoesNotBlock() {
        arrange(LARGE, message("Could not load your streak", "Click to retry"));
        assertEquals(-1, view.press(4, 0, true));
        assertEquals(4, view.press(4, 0, false), "A shift click is no retry");
        assertEquals(-1, view.press(4, 0, false));
        now = now.plusMillis(250);
        assertEquals(4, view.press(4, 0, false));
        now = now.minusSeconds(3600);
        assertEquals(4, view.press(4, 0, false));
    }

    @Test
    void onlyAPressableDayLightsUp() {
        arrange(LARGE, menu(COVERED, 7, 13, "ready"));
        assertEquals(draw(-1).fills, draw(10).fills);
        assertFalse(draw(-1).fills.equals(draw(15).fills));
        assertFalse(draw(-1).fills.equals(draw(4).fills));
        arrange(LARGE, menu(COVERED, 7, 13, "claimed"));
        assertEquals(draw(-1).fills, draw(15).fills);
        assertEquals(draw(-1).fills, draw(4).fills);
    }

    @Test
    void unknownItemsKeepTheOrdinaryLayout() {
        assertFalse(DailyView.supports(message("Something else")));
        assertTrue(DailyView.supports(message("Loading...")));
        assertTrue(DailyView.supports(menu(OLD, 30, 3, "ready")));
        assertEquals(List.of(), arrange(LARGE, message("Something else")).cells());
        assertEquals(List.of(), draw(-1).all());
    }

    private void assertEveryDay(Rect area, Font font, int cycle, String what) {
        TreeSet<Integer> reached = new TreeSet<>();
        while (layout.page() > 0) {
            turn(-1);
        }
        while (true) {
            ViewCanvas canvas = draw(font, -1);
            canvas.assertInside(area);
            canvas.assertTextsApart();
            assertCells(area, what);
            assertTrue(canvas.shows("Back"), what);
            layout.cells().stream().map(Cell::slot).filter(slot -> slot > 8 && slot < 54).forEach(reached::add);
            if (layout.page() == layout.pages() - 1) {
                break;
            }
            assertEquals(PageFrame.of(area).pager(), layout.pager(), what);
            turn(1);
        }
        assertEquals(cycle, reached.size(), what);
    }

    private void assertCells(Rect area, String what) {
        List<Cell> cells = layout.cells();
        assertEquals(4, cells.getFirst().slot(), "The arrow keys start at the reward");
        for (int i = 0; i < cells.size(); i++) {
            Rect cell = rect(cells.get(i));
            assertEquals(cell, cell.intersect(area), what);
            assertTrue(cell.width() >= 10 && cell.height() >= 10, what + " " + cells.get(i));
            for (Cell other : cells.subList(i + 1, cells.size())) {
                Rect overlap = cell.intersect(rect(other));
                assertTrue(overlap.width() == 0 || overlap.height() == 0, what + " " + cells.get(i) + " covers " + other);
            }
        }
    }

    private void assertRule(String rule, String shown, int color, String caption) {
        arrange(LARGE, menu(rule, 7, 13, "ready"));
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, caption);
        assertEquals(color, canvas.color(shown));
    }

    private Rect fireSpot() {
        Rect streak = rect(cell(8));
        return new Rect(streak.x() + 20, streak.y() + (streak.height() - 96) / 4, 96, 96);
    }

    // Without a game the campfire may draw nothing and the fire is a plain square, so only the glow is sure to differ.
    private void assertStreakPicture(Rect spot, boolean burns) {
        ViewCanvas canvas = draw(-1);
        assertTrue(!burns || canvas.fills.stream().anyMatch(fill -> fill.area().equals(spot)), "No fire at " + spot);
        assertEquals(burns, canvas.quads().stream().map(quad -> spot.intersect(quad.area()))
                .anyMatch(shared -> shared.width() > 0 && shared.height() > 0));
    }

    private static void assertShows(ViewCanvas canvas, String... texts) {
        for (String text : texts) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
    }

    private MenuLayout arrange(Rect area, List<MenuEntry> entries) {
        this.area = area;
        this.entries = entries;
        layout = view.arrange(area, entries, "", layout == null ? 0 : layout.page());
        return layout;
    }

    // The host resets a view before it shows another page.
    private void turn(int step) {
        view.reset();
        layout = view.arrange(area, entries, "", layout.page() + step);
    }

    private Cell cell(int id) {
        return layout.cells().stream().filter(cell -> cell.slot() == id).findFirst().orElseThrow();
    }

    /** The slots of the days follow their place in the cycle. */
    private int firstDay() {
        int slot = layout.cells().stream().mapToInt(Cell::slot).filter(id -> id > 8 && id < 54).min().orElseThrow();
        return (slot / 9 - 1) * 7 + slot % 9;
    }

    private List<String> describe(int id) {
        return view.describe(id, slot -> {
            throw new AssertionError("No item is needed");
        });
    }

    private ViewCanvas draw(int pointed) {
        return draw(ViewCanvas.FONT, pointed);
    }

    // A stack count is a place in the cycle, so nothing may read it.
    private ViewCanvas draw(Font font, int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, font, slot -> {
            throw new AssertionError("No item is needed");
        }, pointed);
        return canvas;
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
