package com.senne.betterui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DailyActionsTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    private final UUID player = UUID.randomUUID();
    private final List<String> replies = new ArrayList<>();
    private final Leveling leveling = new Leveling();
    private final Tracker tracker = new Tracker();
    private Daily daily = new Daily(1, 3, 5000);
    private boolean economy = true;

    private record Context(Object leveling, Tracker challengeTracker, Rules rules, Integrations integrations) {
    }

    private record Rules(Config config) {
    }

    private record Config(Object daily) {
    }

    private record Daily(int free, int totalRerollsPerDay, long rerollPrice) {
        boolean isFreeReroll(int used) {
            return used < free;
        }
    }

    /** The configuration of a version without free rerolls. */
    private record OldDaily(int rerollsPerDay, long rerollPrice) {
    }

    private record Integrations(boolean simpleEconomy) {
    }

    private record Snapshot(Optional<Day> today) {
    }

    private record Day(LocalDate day, int rerollsUsed, List<Assignment> assignments) {
    }

    private record Assignment(int slot, boolean bonus, boolean completed) {
    }

    private enum Result { SUCCESS, INSUFFICIENT_FUNDS }

    private static final class Leveling {
        private Day today = new Day(TODAY, 1, List.of(
                new Assignment(0, false, false), new Assignment(1, false, true)));
        private final List<Integer> rerolled = new ArrayList<>();
        private CompletableFuture<Result> result = new CompletableFuture<>();

        Optional<Snapshot> snapshot(UUID player) {
            return Optional.of(new Snapshot(Optional.ofNullable(today)));
        }

        CompletableFuture<Result> rerollDaily(UUID player, int slot) {
            rerolled.add(slot);
            return result;
        }
    }

    private static final class Tracker {
        private final Map<UUID, Integer> slots = new HashMap<>();

        void track(UUID player, int slot) {
            slots.put(player, slot);
        }

        void untrack(UUID player) {
            slots.remove(player);
        }

        OptionalInt tracked(UUID player) {
            Integer slot = slots.get(player);
            return slot == null ? OptionalInt.empty() : OptionalInt.of(slot);
        }
    }

    private Context context(Object daily) {
        return new Context(leveling, tracker, new Rules(new Config(daily)), new Integrations(economy));
    }

    private void track(String id) throws ReflectiveOperationException {
        DailyActions.track(context(daily), player, id, this::reply);
    }

    private void reroll(String offer) throws ReflectiveOperationException {
        DailyActions.reroll(context(daily), player, offer, this::reply);
    }

    private void reply(Component message) {
        replies.add(message.getString());
    }

    @Test
    void idNamesTheDayTheSlotAndTheRerollsUsed() throws ReflectiveOperationException {
        assertEquals("2026-12-23:0:1", DailyActions.challengeId(leveling.today, leveling.today.assignments().getFirst()));
    }

    @Test
    void trackingPinsAndUnpins() throws ReflectiveOperationException {
        track("2026-12-23:0:1");
        assertEquals(Map.of(player, 0), tracker.slots);
        track("2026-12-23:0:1");
        assertTrue(tracker.slots.isEmpty());
        assertTrue(replies.isEmpty());
    }

    @Test
    void finishedChallengeCanOnlyBeUnpinned() throws ReflectiveOperationException {
        track("2026-12-23:1:1");
        assertTrue(tracker.slots.isEmpty());
        assertEquals(List.of(DailyActions.FINISHED), replies);

        tracker.track(player, 1);
        track("2026-12-23:1:1");
        assertTrue(tracker.slots.isEmpty());
        assertEquals(1, replies.size());
    }

    @Test
    void completedBonusClosesTheOtherChoices() throws ReflectiveOperationException {
        leveling.today = new Day(TODAY, 0, List.of(
                new Assignment(0, false, false), new Assignment(3, true, true), new Assignment(4, true, false)));
        track("2026-12-23:4:0");
        assertEquals(List.of(DailyActions.FINISHED), replies);
        track("2026-12-23:0:0");
        assertEquals(Map.of(player, 0), tracker.slots);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "2026-12-23:0:0", "2026-12-22:0:1", "2026-12-23:7:1", "2026-12-23:00:1"})
    void idThatIsNotCurrentDoesNothing(String id) throws ReflectiveOperationException {
        track(id);
        reroll(id + " 5000");
        assertTrue(tracker.slots.isEmpty());
        assertTrue(leveling.rerolled.isEmpty());
        assertEquals(List.of(DailyActions.CHANGED, DailyActions.CHANGED), replies);
    }

    @Test
    void missingDayDoesNothing() throws ReflectiveOperationException {
        leveling.today = null;
        reroll("2026-12-23:0:1 5000");
        assertTrue(leveling.rerolled.isEmpty());
        assertEquals(List.of(DailyActions.CHANGED), replies);
    }

    @Test
    void doubleClickRerollsOnce() throws ReflectiveOperationException {
        reroll("2026-12-23:0:1 5000");
        reroll("2026-12-23:0:1 5000");
        assertEquals(List.of(0), leveling.rerolled);
        assertEquals(List.of(DailyActions.IN_PROGRESS), replies);

        leveling.today = new Day(TODAY, 2, leveling.today.assignments());
        leveling.result.complete(Result.SUCCESS);
        assertEquals(List.of(DailyActions.IN_PROGRESS, DailyActions.REROLLED), replies);
        reroll("2026-12-23:0:1 5000");
        assertEquals(List.of(0), leveling.rerolled);
    }

    @Test
    void refusedRerollIsReportedAndCanBeRetried() throws ReflectiveOperationException {
        leveling.result.complete(Result.INSUFFICIENT_FUNDS);
        reroll("2026-12-23:0:1 5000");
        // The Better-Leveling texts are absent here, so the generic message is used.
        assertEquals(List.of(DailyActions.NOT_REROLLED), replies);
        reroll("2026-12-23:0:1 5000");
        assertEquals(List.of(0, 0), leveling.rerolled);
    }

    @Test
    void failedRerollIsReportedAndCanBeRetried() throws ReflectiveOperationException {
        reroll("2026-12-23:0:1 5000");
        leveling.result.completeExceptionally(new IllegalStateException("storage"));
        assertEquals(List.of(DailyActions.NOT_REROLLED), replies);
        leveling.result = new CompletableFuture<>();
        reroll("2026-12-23:0:1 5000");
        assertEquals(List.of(0, 0), leveling.rerolled);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", " 0", " 4999", " 5000.0", " 05000", "  5000", " 5000 ", " 5000 0"})
    void rerollNeedsTheExactPriceThatItCosts(String price) throws ReflectiveOperationException {
        reroll("2026-12-23:0:1" + price);
        assertTrue(leveling.rerolled.isEmpty());
        assertEquals(List.of(DailyActions.PRICE_CHANGED), replies);
    }

    @Test
    void freeOfferNeverBecomesAPaidReroll() throws ReflectiveOperationException {
        leveling.today = new Day(TODAY, 0, leveling.today.assignments());
        daily = new Daily(0, 2, 5000);
        reroll("2026-12-23:0:0 0");
        assertEquals(List.of(DailyActions.PRICE_CHANGED), replies);

        daily = new Daily(1, 3, 5000);
        leveling.today = new Day(TODAY, 1, leveling.today.assignments());
        reroll("2026-12-23:0:0 0");
        assertEquals(List.of(DailyActions.PRICE_CHANGED, DailyActions.CHANGED), replies);
        assertTrue(leveling.rerolled.isEmpty());

        leveling.today = new Day(TODAY, 0, leveling.today.assignments());
        reroll("2026-12-23:0:0 0");
        assertEquals(List.of(0), leveling.rerolled);
    }

    @Test
    void rerollIsFreeWithoutAnEconomyUntilOneAppears() throws ReflectiveOperationException {
        economy = false;
        reroll("2026-12-23:0:1 0");
        assertEquals(List.of(0), leveling.rerolled);
        leveling.result.complete(Result.SUCCESS);

        economy = true;
        reroll("2026-12-23:0:1 0");
        assertEquals(List.of(0), leveling.rerolled);
        assertEquals(List.of(DailyActions.REROLLED, DailyActions.PRICE_CHANGED), replies);
    }

    @Test
    void nothingIsRerolledAfterTheLastReroll() throws ReflectiveOperationException {
        daily = new Daily(1, 1, 5000);
        reroll("2026-12-23:0:1 5000");
        assertTrue(leveling.rerolled.isEmpty());
        assertEquals(List.of(DailyActions.NONE_LEFT), replies);
    }

    @Test
    void unknownPriceIsNeverCharged() {
        assertThrows(ReflectiveOperationException.class, () -> DailyActions.reroll(
                context(new OldDaily(2, 5000)), player, "2026-12-23:0:1 5000", this::reply));
        assertTrue(leveling.rerolled.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "minecraft:overworld 0 64 0", "minecraft:the_nether -30000000 -64 29999999", "my-mod:a/b.c 1 2 3"
    })
    void spotToHighlightIsAccepted(String arg) {
        assertTrue(Actions.isSpot(arg));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "minecraft:overworld", "minecraft:overworld 1 2", "minecraft:overworld 1 2 3 4", "overworld 1 2 3",
        "Minecraft:overworld 1 2 3", "minecraft: 1 2 3", "minecraft:overworld  1 2 3", "minecraft:overworld 1 2 3\n",
        "minecraft:overworld +1 2 3", "minecraft:overworld 1.5 2 3", "minecraft:overworld ~ ~ ~",
        "minecraft:overworld - 2 3", "minecraft:overworld 2147483648 2 3", "minecraft:overworld \u0661 2 3",
        "minecraft:overworld 1 2 3 run op me"
    })
    void anythingElseNeverReachesTheCommand(String arg) {
        assertFalse(Actions.isSpot(arg));
    }
}
