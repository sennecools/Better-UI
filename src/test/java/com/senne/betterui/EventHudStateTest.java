package com.senne.betterui;

import java.util.List;
import java.util.function.ToIntBiFunction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventHudStateTest {
    private static final float DELTA = 0.001F;
    private static final ToIntBiFunction<EventHudData, Boolean> HEIGHT =
            (data, briefing) -> data.phase().equals("finish") ? 58 : briefing ? 30 : 20;

    private final EventHudState state = new EventHudState();

    private static EventHudData data(String phase, String id, long remaining, boolean bar, boolean popup, int score,
            int place, boolean done) {
        return data("ranking", phase, id, remaining, bar, popup, score, place, done);
    }

    private static EventHudData data(String kind, String phase, String id, long remaining, boolean bar, boolean popup,
            int score, int place, boolean done) {
        return new EventHudData(phase, id, kind, "Fishing Derby", "minecraft:fishing_rod", "Catch fish",
                "500 coins", 300_000, remaining, bar, popup, true, score, place, "", 0, 0,
                List.of(new EventHudData.Target("minecraft:cod", "Cod", done)), List.of(), "");
    }

    private static EventHudData update(long remaining, int score, int place, boolean done) {
        return data("update", "a", remaining, true, true, score, place, done);
    }

    private static EventHudData end() {
        return data("finish", "a", 0, true, true, 5, 1, false);
    }

    private static EventHudData clearMessage() {
        return EventHudData.parse("{\"phase\":\"clear\"}").orElseThrow();
    }

    /** A late join at time 0 whose box has folded in again well before 20 seconds. */
    private void joined() {
        state.receive(update(100_000, 0, 0, false), 0);
    }

    @Test
    void announcesBeforeTheBar() {
        state.receive(data("start", "a", 300_000, true, true, 0, 0, false), 1000);

        assertEquals(0, state.intro(1000), DELTA);
        assertEquals(3.949F, state.intro(4949), DELTA);
        assertEquals(-1, state.intro(4950), DELTA);
        assertTrue(state.hasBar());
        assertNull(state.bar(4949));
        assertNotNull(state.bar(4950));
        assertEquals(0, state.reserve(4500), DELTA);
        assertEquals(1, state.reserve(4950), DELTA);
    }

    @Test
    void foldsTheBoxOutAfterTheStartAndInAgain() {
        state.receive(data("start", "a", 300_000, true, true, 0, 0, false), 1000);

        assertEquals(0, state.panel(5400, HEIGHT), DELTA);
        assertEquals(20, state.panel(5700, HEIGHT), DELTA);
        assertTrue(state.bar(5700).body());
        assertEquals(20, state.panel(9400, HEIGHT), DELTA);
        assertEquals(0, state.panel(9700, HEIGHT), DELTA);
        assertFalse(state.bar(9700).body());
    }

    @Test
    void tellsTheTaskAfterTheAnnouncementAndLeavesWithoutTheBarSetting() {
        state.receive(data("start", "a", 300_000, false, true, 0, 0, false), 0);

        assertEquals(1, state.intro(1000), DELTA);
        assertNull(state.bar(3949));
        EventHudState.Bar bar = state.bar(4700);
        assertTrue(bar.body());
        assertTrue(bar.briefing());
        assertEquals(30, state.panel(4700, HEIGHT), DELTA);
        assertTrue(state.bar(10_399).body());
        assertEquals(0, state.panel(10_700, HEIGHT), DELTA);
        assertEquals(0, state.bar(11_000).roll(), DELTA);
        assertNull(state.bar(11_200));
        assertEquals(0, state.reserve(11_450), DELTA);
    }

    @Test
    void tellsTheTaskToSomeoneWithoutTheBarWhoJoinsHalfway() {
        state.receive(data("update", "a", 100_000, false, true, 0, 0, false), 0);

        assertEquals(-1, state.intro(0), DELTA);
        assertNull(state.bar(249));
        assertTrue(state.bar(1000).briefing());
        assertEquals(30, state.panel(1000, HEIGHT), DELTA);
        assertNull(state.bar(7500));

        state.receive(data("update", "a", 80_000, false, true, 5, 1, false), 20_000);
        assertNull(state.bar(20_500));
        assertEquals(0, state.reserve(20_500), DELTA);
    }

    @Test
    void tellsTheTaskOnceToSomeoneWithTheBarWhoJoinsHalfway() {
        joined();
        assertTrue(state.bar(1000).briefing());
        assertFalse(state.bar(5000).briefing());

        state.receive(update(80_000, 5, 0, false), 20_000);
        assertFalse(state.bar(20_300).briefing());
    }

    @Test
    void tellsNoTaskTwiceOrWithoutThePopup() {
        state.receive(data("start", "a", 300_000, true, true, 0, 0, false), 0);
        assertFalse(state.bar(4700).briefing());

        state.receive(data("update", "b", 100_000, true, false, 0, 0, false), 10_000);
        assertFalse(state.bar(11_000).briefing());
    }

    @Test
    void showsAScoreInsteadOfTheTaskWhenItChangesEarly() {
        joined();
        state.receive(update(99_000, 5, 1, false), 1000);

        assertTrue(state.bar(1000).body());
        assertFalse(state.bar(1000).briefing());
    }

    @Test
    void countsDownThreeSecondsWithoutTheBar() {
        state.receive(data("update", "a", 100_000, false, true, 0, 0, false), 0);

        assertNull(state.count(96_999));
        assertEquals(new EventHudState.Count(3, 0), state.count(97_000));
        assertEquals(2, state.count(98_000).second());
        assertEquals(0.5F, state.count(99_500).since(), DELTA);
        assertEquals(1, state.count(99_999).second());
        assertNull(state.count(100_000));
        assertNull(state.bar(97_000));

        state.receive(data("finish", "a", 0, false, true, 0, 0, false), 98_000);
        assertNull(state.count(98_000));
    }

    @Test
    void countsDownInTheMiddleOnlyWithThePopupAndWithoutTheBar() {
        joined();
        assertNull(state.count(98_000));

        state.receive(data("update", "b", 100_000, true, false, 0, 0, false), 0);
        assertNull(state.count(98_000));

        state.receive(data("update", "c", 100_000, false, true, 0, 0, false), 0);
        state.clear();
        assertNull(state.count(98_000));
    }

    @Test
    void keepsTheBarWhenItIsSwitchedOnWhileTheTaskShows() {
        state.receive(data("update", "a", 100_000, false, true, 0, 0, false), 0);
        state.receive(update(98_000, 0, 0, false), 2000);

        assertEquals(1, state.bar(2000).roll(), DELTA);
        assertNotNull(state.bar(20_000));
    }

    @Test
    void stopsTheAnnouncementAndTheTaskWhenThePopupIsSwitchedOff() {
        state.receive(data("start", "a", 300_000, true, true, 0, 0, false), 0);
        state.receive(data("update", "a", 299_000, true, false, 0, 0, false), 1000);
        assertEquals(-1, state.intro(1000), DELTA);
        assertNotNull(state.bar(1250));

        state.receive(data("update", "b", 100_000, false, true, 0, 0, false), 10_000);
        state.receive(data("update", "b", 98_000, false, false, 0, 0, false), 12_000);
        assertNull(state.bar(12_000));
    }

    @Test
    void ignoresThePlaceWhereItIsNotShown() {
        for (String kind : List.of("finish", "trivia", "scramble")) {
            state.receive(data(kind, "update", kind, 100_000, true, true, 5, 1, false), 0);
            state.receive(data(kind, "update", kind, 80_000, true, true, 5, 2, false), 20_000);

            assertEquals(0, state.panel(20_300, HEIGHT), DELTA);
            assertEquals(0, state.bar(20_150).hop(), DELTA);
            assertEquals(0, state.bar(20_300).flash(), DELTA);
        }
    }

    @Test
    void startsWithOnlyTheBarWhenThePopupIsOff() {
        state.receive(data("start", "a", 300_000, true, false, 0, 0, false), 0);

        assertEquals(-1, state.intro(0), DELTA);
        assertNull(state.bar(249));
        assertNotNull(state.bar(250));
    }

    @Test
    void joinsHalfwayWithoutAnnouncing() {
        state.receive(update(100_000, 7, 2, false), 0);

        assertEquals(-1, state.intro(0), DELTA);
        assertNull(state.bar(249));
        EventHudState.Bar bar = state.bar(1000);
        assertEquals(99_000F / 300_000, bar.fill(), DELTA);
        assertEquals("1:39", bar.time());
        assertFalse(bar.last());
        assertEquals(0, bar.flash(), DELTA);
        assertEquals(-1, bar.finish(), DELTA);
    }

    @Test
    void opensAndFlashesWhenTheScoreChanges() {
        joined();
        assertEquals(0, state.panel(20_000, HEIGHT), DELTA);
        state.receive(update(80_000, 5, 0, false), 20_000);

        assertEquals(20, state.panel(20_300, HEIGHT), DELTA);
        assertEquals(1, state.bar(20_300).flash(), DELTA);
        assertEquals(0, state.bar(20_150).hop(), DELTA);
        assertEquals(0, state.bar(21_200).flash(), DELTA);
        assertEquals(0, state.panel(24_300, HEIGHT), DELTA);
    }

    @Test
    void hopsWhenThePlaceChanges() {
        joined();
        state.receive(update(80_000, 0, 1, false), 20_000);

        assertEquals(1, state.bar(20_150).hop(), DELTA);
        assertEquals(20, state.panel(20_300, HEIGHT), DELTA);
        assertEquals(1, state.bar(20_300).flash(), DELTA);
    }

    @Test
    void hopsWhenATargetIsDone() {
        joined();
        state.receive(update(80_000, 0, 0, true), 20_000);

        assertEquals(1, state.bar(20_150).hop(), DELTA);
        assertEquals(20, state.panel(20_300, HEIGHT), DELTA);
    }

    @Test
    void staysFoldedWhenNothingPersonalChanged() {
        joined();
        state.receive(update(80_000, 0, 0, false), 20_000);

        assertEquals(0, state.panel(20_300, HEIGHT), DELTA);
        assertEquals(0, state.bar(20_300).flash(), DELTA);
    }

    @Test
    void keepsTheClockThroughNetworkDelayButFollowsARealChange() {
        joined();
        state.receive(update(80_500, 0, 0, false), 20_000);
        assertEquals("1:20", state.bar(20_000).time());

        state.receive(update(40_000, 0, 0, false), 20_000);
        assertEquals("0:40", state.bar(20_000).time());
    }

    @Test
    void countsTheLastSecondsInRed() {
        state.receive(update(20_000, 0, 0, false), 0);

        assertFalse(state.bar(9999).last());
        EventHudState.Bar tenth = state.bar(10_000);
        assertTrue(tenth.last());
        assertEquals(1, tenth.pulse(), DELTA);
        assertEquals(0.27F, tenth.fill(), DELTA);
        assertEquals("0:10", tenth.time());
        assertEquals(20, state.panel(10_300, HEIGHT), DELTA);
        EventHudState.Bar over = state.bar(25_000);
        assertEquals("0:00", over.time());
        assertEquals(0, over.fill(), DELTA);
        assertEquals(0, over.pulse(), DELTA);
    }

    @Test
    void writesTheCountdownRoundedUp() {
        assertEquals("1:01", EventHudState.countdown(60_001));
        assertEquals("1:00", EventHudState.countdown(60_000));
        assertEquals("0:01", EventHudState.countdown(1));
        assertEquals("0:00", EventHudState.countdown(0));
    }

    @Test
    void showsTheResultAndThenLeaves() {
        joined();
        state.receive(end(), 20_000);

        EventHudState.Bar bar = state.bar(21_000);
        assertEquals("Finished", bar.time());
        assertEquals(1, bar.finish(), DELTA);
        assertEquals(1, bar.fill(), DELTA);
        assertEquals(58, state.panel(20_350, HEIGHT), DELTA);
        assertEquals(0, state.panel(24_600, HEIGHT), DELTA);
        assertNull(state.bar(25_100));
        assertEquals(0, state.reserve(25_350), DELTA);
    }

    @Test
    void ignoresRepeatsAndUpdatesAfterTheEnd() {
        joined();
        state.receive(end(), 20_000);
        EventHudData result = state.data();
        state.receive(end(), 21_000);
        state.receive(update(50_000, 9, 3, true), 21_000);

        assertSame(result, state.data());
        assertEquals(2, state.bar(22_000).finish(), DELTA);
    }

    @Test
    void bringsTheBarForSomeoneWhoOnlySeesTheEnd() {
        state.receive(end(), 1000);

        assertEquals(-1, state.intro(1000), DELTA);
        assertNull(state.bar(1249));
        assertEquals(0, state.bar(1250).finish(), DELTA);
        assertEquals(1, state.bar(1250).roll(), DELTA);
        assertEquals(58, state.panel(1600, HEIGHT), DELTA);
    }

    @Test
    void showsNoBarAtTheEndWhenItIsOff() {
        joined();
        state.receive(data("finish", "a", 0, false, true, 5, 1, false), 20_000);

        assertFalse(state.hasBar());
        assertNull(state.bar(20_500));
        assertEquals(0, state.panel(20_500, HEIGHT), DELTA);
    }

    @Test
    void takesTheBarAwayAndBringsItBackWithTheSetting() {
        joined();
        state.receive(data("update", "a", 80_000, false, true, 0, 0, false), 20_000);
        assertNull(state.bar(20_000));
        assertEquals(0, state.reserve(20_000), DELTA);

        state.receive(update(70_000, 0, 0, false), 30_000);
        assertNull(state.bar(30_249));
        assertNotNull(state.bar(30_250));
    }

    @Test
    void startsOverForTheNextRound() {
        joined();
        state.receive(end(), 20_000);
        state.receive(data("start", "b", 300_000, true, true, 0, 0, false), 21_000);

        assertEquals("b", state.data().id());
        assertEquals(0, state.intro(21_000), DELTA);
        assertNull(state.bar(21_000));
        assertEquals(-1, state.bar(24_950).finish(), DELTA);
    }

    @Test
    void forgetsEverythingOnClear() {
        state.receive(data("start", "a", 300_000, true, true, 0, 0, false), 0);
        state.receive(clearMessage(), 1000);
        assertGone(1000);

        state.receive(update(100_000, 0, 0, false), 2000);
        state.clear();
        assertGone(3000);
    }

    private void assertGone(long now) {
        assertNull(state.data());
        assertNull(state.bar(now));
        assertFalse(state.hasBar());
        assertEquals(-1, state.intro(now), DELTA);
        assertEquals(0, state.panel(now, HEIGHT), DELTA);
        assertEquals(0, state.reserve(now), DELTA);
    }
}
