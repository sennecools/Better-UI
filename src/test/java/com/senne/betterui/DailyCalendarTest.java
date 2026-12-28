package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.DailyCalendar.Day;
import com.senne.betterui.DailyCalendar.Opening;
import com.senne.betterui.DailyCalendar.State;
import com.senne.betterui.DailyCalendar.Status;
import com.senne.betterui.DailyCalendar.Streak;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DailyCalendarTest {
    static final String COVERED = "Your grace day covers one missed day";
    static final String IN_USE = "Grace day in use, claim today to keep your streak";
    static final String LOST = "Streak lost, your next claim starts at day 1";
    static final String RESETS = "Missing a day resets your streak";
    static final String KEEPS = "Missed days do not reset your streak";
    /** The rule of a server that does not send one: release 2.3.0. */
    static final String OLD = "";
    private static final Map<Integer, Long> BONUSES = Map.of(7, 500L, 14, 1500L, 28, 5000L);

    /** The items of SimpleEconomy's own DailyScreen on 28 December 2026; the state is ready, capped, claimed or ahead. */
    static List<MenuEntry> menu(String rule, int cycle, int focus, String state) {
        boolean claimed = state.equals("claimed") || state.equals("ahead");
        boolean ahead = state.equals("ahead");
        String opening = ahead ? "Next claim: 2026-12-30 00:00 (UTC+01:00)" : "Next reset: 2026-12-29 00:00 (UTC+01:00)";
        List<String> warning = state.equals("capped")
                ? List.of("Balance limit: this may pay no coins", "Claiming still uses up today's reward") : List.of();
        List<MenuEntry> entries = new ArrayList<>();
        entries.add(entry(cycle, 0, "Back", List.of()));
        entries.add(entry(cycle, 4, ahead ? "Already claimed" : claimed ? "Claimed today" : "Claim day " + focus,
                lines(reward(focus), warning, List.of(ahead ? opening : claimed ? "Come back tomorrow" : "Click to claim"))));
        entries.add(entry(cycle, 8, "Your streak", lines(
                List.of("Current: " + (claimed ? focus : focus - 1), "Best: 21", "Grace days: 1", "Time zone: Europe/Brussels"),
                rule.equals(OLD) ? List.of() : List.of(opening, rule))));
        int first = (focus - 1) / cycle * cycle + 1;
        for (int i = 0; i < cycle; i++) {
            int day = first + i;
            boolean open = day == focus && !claimed;
            String status = day < focus || day == focus && claimed ? "Claimed" : open ? "Click to claim"
                    : day == focus + 1 && claimed && !ahead ? "Tomorrow" : "Upcoming";
            entries.add(entry(cycle, 9 + i / 7 * 9 + 1 + i % 7, "Day " + day,
                    lines(reward(day), open ? warning : List.of(), List.of(status))));
        }
        return List.copyOf(entries);
    }

    static List<MenuEntry> message(String name, String... lore) {
        return List.of(entry(7, 0, "Back", List.of()), entry(7, 4, name, List.of(lore)));
    }

    static MenuEntry entry(int cycle, int slot, String name, List<String> lore) {
        int rows = Math.min(6, (cycle + 6) / 7 + 2);
        return new MenuEntry(slot, name, String.join("\n", lore), MenuKind.DAILY.role("Daily Rewards", rows, slot));
    }

    static List<MenuEntry> without(List<MenuEntry> entries, int slot) {
        return entries.stream().filter(entry -> entry.slot() != slot).toList();
    }

    private static List<String> reward(int day) {
        String reward = "Reward: " + coins(100 + 50L * ((day - 1) % 7));
        return BONUSES.containsKey(day) ? List.of(reward, "Milestone bonus: " + coins(BONUSES.get(day))) : List.of(reward);
    }

    private static String coins(long amount) {
        return String.format(Locale.ROOT, "%,d coins", amount);
    }

    @SafeVarargs
    private static List<String> lines(List<String>... parts) {
        return Stream.of(parts).flatMap(List::stream).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {OLD, COVERED})
    void readsTheDaysOfBothServers(String rule) {
        DailyCalendar calendar = read(menu(rule, 7, 13, "ready"));
        assertEquals(State.READY, calendar.state());
        assertEquals(13, calendar.today());
        assertEquals("350 coins", calendar.reward().text());
        assertFalse(calendar.mayPayNothing());
        assertEquals(new Streak("12", "21", "1", rule), calendar.streak());
        assertEquals(List.of(8, 9, 10, 11, 12, 13, 14), calendar.days().stream().map(Day::number).toList());
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16), calendar.days().stream().map(Day::slot).toList());
        assertEquals(List.of("100", "150", "200", "250", "300", "350", "1,900"),
                calendar.days().stream().map(day -> day.total().number()).toList());
        assertEquals(List.of(2, 3, 4, 5, 6, 7, 8), calendar.days().stream().map(Day::coins).toList());
        assertEquals(List.of(14), calendar.days().stream().filter(Day::milestone).map(Day::number).toList());
        assertEquals(Status.READY, calendar.days().get(5).status());
        assertEquals(Status.UPCOMING, calendar.next().status());
    }

    @ParameterizedTest
    @CsvSource({"7, 7", "14, 14", "30, 30", "30, 1", "30, 31", "14, 20"})
    void theLastClaimedDayIsTodayInEveryCycle(int cycle, int focus) {
        for (String state : List.of("claimed", "ahead")) {
            DailyCalendar calendar = read(menu(COVERED, cycle, focus, state));
            assertEquals(State.DONE, calendar.state());
            assertEquals(focus, calendar.today());
            assertEquals(cycle, calendar.days().size());
            assertEquals(focus % cycle == 0, calendar.next() == null);
        }
    }

    @Test
    void aClaimMayPayNothingOnlyWhenTheServerSaysSo() {
        assertTrue(read(menu(COVERED, 7, 3, "capped")).mayPayNothing());
        assertFalse(read(menu(COVERED, 7, 3, "ready")).mayPayNothing());
    }

    @ParameterizedTest
    @CsvSource({"Loading..., LOADING", "Claiming..., CLAIMING", "Could not load your streak, FAILED", "Economy unavailable, UNAVAILABLE"})
    void knowsTheAnswersWithoutDays(String name, State state) {
        DailyCalendar calendar = read(message(name));
        assertEquals(state, calendar.state());
        assertEquals(List.of(), calendar.days());
        assertEquals(Streak.UNKNOWN, calendar.streak());
    }

    @Test
    void otherItemsAndACalendarWithoutDaysAreNotRead() {
        assertNull(DailyCalendar.of(List.of()));
        assertNull(DailyCalendar.of(message("Something else")));
        assertNull(DailyCalendar.of(message("Claim day 3", "Reward: 200 coins", "Click to claim")));
        assertNull(DailyCalendar.of(message("Claimed today", "Reward: 200 coins")));
        assertNull(DailyCalendar.of(message("Claim day 99999999999")));
    }

    @Test
    void missingFactsStayEmpty() {
        DailyCalendar calendar = read(without(menu(COVERED, 7, 3, "ready"), 8));
        assertEquals(Streak.UNKNOWN, calendar.streak());
        assertEquals(Opening.UNKNOWN, calendar.opening().millis(0));

        List<MenuEntry> odd = new ArrayList<>(without(menu(OLD, 7, 3, "ready"), 8));
        odd.add(entry(7, 8, "Your streak", List.of("Current: many", "Time zone: Nowhere/Atlantis")));
        assertEquals(Streak.UNKNOWN, read(odd).streak());
        assertEquals(Opening.UNKNOWN, read(odd).opening().millis(0));
    }

    @Test
    void usesTheMomentThatWasSent() {
        long now = millis("2026-12-28T13:48:00Z");
        assertEquals(millis("2026-12-28T23:00:00Z"), read(menu(COVERED, 7, 3, "claimed")).opening().millis(now));
        assertEquals(millis("2026-12-29T23:00:00Z"), read(menu(COVERED, 7, 3, "ahead")).opening().millis(now));
    }

    @Test
    void anImpossibleMomentOrAWrongClockGivesNoTime() {
        Opening sent = read(menu(COVERED, 7, 3, "claimed")).opening();
        assertEquals(Opening.UNKNOWN, sent.millis(millis("2026-12-28T23:00:00Z")));
        assertEquals(Opening.UNKNOWN, sent.millis(millis("2026-12-27T13:48:00Z")));

        List<MenuEntry> odd = new ArrayList<>(without(menu(COVERED, 7, 3, "claimed"), 8));
        odd.add(entry(7, 8, "Your streak", List.of("Current: 3", "Next reset: 2026-13-40 00:00 (UTC+01:00)")));
        assertEquals(Opening.UNKNOWN, read(odd).opening().millis(millis("2026-12-28T13:48:00Z")));
    }

    @ParameterizedTest
    @CsvSource({"2026-12-28T13:48:00Z, 2026-12-28T23:00:00Z", "2026-12-28T23:30:00Z, 2026-12-29T23:00:00Z",
            "2026-03-29T10:00:00Z, 2026-03-29T22:00:00Z", "2026-10-25T10:00:00Z, 2026-10-25T23:00:00Z"})
    void anOldServerOpensAtMidnightInItsOwnZone(String now, String midnight) {
        assertEquals(millis(midnight), read(menu(OLD, 7, 3, "claimed")).opening().millis(millis(now)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"$400|$1500|$1900", "1 coin|500 coins|501 coins", "12.50 €|0.50 €|13 €", "1.25 €|1.50 €|2.75 €",
            "400 coins|1,500 coins|1,900 coins", "0 coins|1 coin|1 coin", "5 coins|0 coins|5 coins", "1 coin|1 coin|2 coins",
            "0.50 coins|0.50 coins|1 coin", "1.00 coin|500.00 coins|501.00 coins", "1.50 coins|1.50 coins|3 coins",
            "400.00 $|0.50 $|400.50 $", "1 gem|4 gems|5 gems", "$0.50|$0.50|$1"})
    void addsTheBonusInTheCurrencyOfTheServer(String reward, String bonus, String total) {
        List<MenuEntry> entries = List.of(entry(7, 4, "Claim day 7", List.of("Reward: " + reward, "Milestone bonus: " + bonus)),
                entry(7, 16, "Day 7", List.of("Reward: " + reward, "Milestone bonus: " + bonus, "Click to claim")));
        assertEquals(total, read(entries).reward().text());
        assertEquals(total, read(entries).days().getFirst().total().text());
    }

    @Test
    void learnsTheNamesAndZerosFromTheOtherDays() {
        List<String> half = List.of("Reward: 0.50 gems", "Milestone bonus: 0.50 gems", "Click to claim");
        List<String> single = List.of("Reward: 1.00 gem", "Milestone bonus: 1.00 gem", "Upcoming");
        DailyCalendar calendar = read(List.of(entry(7, 4, "Claim day 7", half), entry(7, 16, "Day 7", half), entry(7, 17, "Day 8", single)));
        assertEquals("1.00 gem", calendar.reward().text());
        assertEquals(List.of("1.00 gem", "2.00 gems"), calendar.days().stream().map(day -> day.total().text()).toList());
    }

    @Test
    void aBonusThatCannotBeReadLeavesTheTotalOut() {
        List<String> lore = List.of("Reward: 400 coins", "Milestone bonus: a surprise", "Click to claim");
        DailyCalendar calendar = read(List.of(entry(7, 4, "Claim day 7", lore), entry(7, 16, "Day 7", lore)));
        assertNull(calendar.reward());
        assertNull(calendar.days().getFirst().total());
        assertTrue(calendar.days().getFirst().milestone());
    }

    @Test
    void aDayWithoutARewardHasNoCoins() {
        DailyCalendar calendar = read(List.of(entry(7, 4, "Claim day 1", List.of("Reward: 0 coins", "Click to claim")),
                entry(7, 10, "Day 1", List.of("Reward: 0 coins", "Click to claim")), entry(7, 11, "Day 2", List.of("Upcoming")),
                entry(7, 12, "Day 3", List.of("Reward: 1 coin", "Upcoming")), entry(7, 13, "Day 4", List.of("Reward: 900 coins", "Upcoming"))));
        assertEquals(List.of(0, 0, 1, 8), calendar.days().stream().map(Day::coins).toList());
    }

    private static DailyCalendar read(List<MenuEntry> entries) {
        DailyCalendar calendar = DailyCalendar.of(entries);
        assertNotNull(calendar);
        return calendar;
    }

    private static long millis(String instant) {
        return Instant.parse(instant).toEpochMilli();
    }
}
