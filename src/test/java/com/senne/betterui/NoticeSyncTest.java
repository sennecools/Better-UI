package com.senne.betterui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoticeSyncTest {
    private static final NoticeState KNOWN = new NoticeState(false, Map.of(
            NoticeKind.EVENT_BAR, true, NoticeKind.LEVEL_GAINS, true, NoticeKind.SHOP_SALES, true));

    private final RecordingServer server = new RecordingServer();

    @Test
    void openingAsksOnceAndShowsWhatIsAlreadyKnown() {
        NoticeSync sync = new NoticeSync(server, KNOWN);

        assertEquals(KNOWN, sync.shown());
        assertTrue(sync.answered());
        assertTrue(sync.reachable());
        sync.update(KNOWN);
        tick(sync, 500);
        assertEquals(List.of("request"), server.messages);
        assertFalse(sync.silent());
    }

    @Test
    void aClickShowsAtOnceAndIsSentOnce() {
        NoticeSync sync = open();

        sync.choose(NoticeKind.EVENT_BAR, false);
        assertEquals(KNOWN.with(NoticeKind.EVENT_BAR, false), sync.shown());

        assertEquals(List.of("notice event.bar off"), server.messages);
        sync.update(KNOWN.with(NoticeKind.EVENT_BAR, false));
        tick(sync, 500);
        assertEquals(List.of("notice event.bar off"), server.messages);
        assertEquals(KNOWN.with(NoticeKind.EVENT_BAR, false), sync.shown());
    }

    @Test
    void quickClicksWaitForTheAnswerAndThePace() {
        NoticeSync sync = open();
        sync.choose(NoticeKind.EVENT_BAR, false);
        sync.choose(NoticeKind.LEVEL_GAINS, false);
        sync.choose(NoticeKind.SHOP_SALES, false);
        NoticeState wanted = sync.shown();
        assertEquals(new NoticeState(false, Map.of(
                NoticeKind.EVENT_BAR, false, NoticeKind.LEVEL_GAINS, false, NoticeKind.SHOP_SALES, false)), wanted);

        tick(sync, NoticeSync.ANSWER_TICKS - 1);
        assertEquals(List.of("notice event.bar off"), server.messages, "the next click waits for the answer");

        sync.update(KNOWN.with(NoticeKind.EVENT_BAR, false));
        assertEquals(wanted, sync.shown());
        tick(sync, 1);
        assertEquals(2, server.messages.size());

        sync.update(KNOWN.with(NoticeKind.EVENT_BAR, false).with(NoticeKind.LEVEL_GAINS, false));
        tick(sync, NoticeSync.PACE_TICKS - 1);
        assertEquals(2, server.messages.size(), "a quick answer does not raise the pace");
        tick(sync, 1);
        assertEquals(List.of("notice event.bar off", "notice level.gains off", "notice shop.sales off"), server.messages);
        assertEquals(wanted, sync.shown());
    }

    @Test
    void anOlderAnswerUpdatesOnlyTheOtherSwitches() {
        NoticeSync sync = open();
        sync.choose(NoticeKind.EVENT_BAR, false);

        sync.update(KNOWN.with(NoticeKind.SHOP_SALES, false));

        assertFalse(sync.shown().on(NoticeKind.EVENT_BAR), "the click must not flip back");
        assertFalse(sync.shown().on(NoticeKind.SHOP_SALES));
        tick(sync, NoticeSync.ANSWER_TICKS);
        assertEquals(List.of("notice event.bar off", "notice event.bar off"), server.messages, "it was no answer to the click");
    }

    @Test
    void clickingBackAndForthSendsOnlyTheLastWish() {
        NoticeSync sync = open();
        sync.choose(NoticeKind.EVENT_BAR, false);
        sync.choose(NoticeKind.EVENT_BAR, true);
        sync.choose(NoticeKind.EVENT_BAR, false);
        sync.choose(NoticeKind.EVENT_BAR, true);
        assertTrue(sync.shown().on(NoticeKind.EVENT_BAR));

        sync.update(KNOWN.with(NoticeKind.EVENT_BAR, false));
        assertTrue(sync.shown().on(NoticeKind.EVENT_BAR), "the answer is older than the last click");
        tick(sync, NoticeSync.PACE_TICKS);
        sync.update(KNOWN);
        tick(sync, 500);

        assertEquals(List.of("notice event.bar off", "notice event.bar on"), server.messages);
        assertEquals(KNOWN, sync.shown());
    }

    @Test
    void aLostMessageIsRepeatedAndThenTheServerStateReturns() {
        NoticeSync sync = open();
        sync.choose(NoticeKind.EVENT_BAR, false);
        sync.choose(NoticeKind.SHOP_SALES, false);

        tick(sync, NoticeSync.MAX_ATTEMPTS * NoticeSync.ANSWER_TICKS - 1);
        assertEquals(List.of("notice event.bar off", "notice event.bar off", "notice event.bar off"), server.messages);
        assertFalse(sync.shown().on(NoticeKind.EVENT_BAR));
        assertFalse(sync.silent());

        tick(sync, 1);
        assertEquals("request", server.messages.getLast());
        assertEquals(KNOWN, sync.shown());
        assertTrue(sync.silent());

        sync.update(KNOWN);
        assertFalse(sync.silent());
        server.messages.clear();
        tick(sync, NoticeSync.PACE_TICKS);
        assertEquals(List.of(), server.messages, "the clicks that were dropped stay dropped");
        sync.choose(NoticeKind.SHOP_SALES, false);
        assertEquals(List.of("notice shop.sales off"), server.messages);
    }

    @Test
    void aServerThatStaysSilentIsAskedAgain() {
        NoticeSync sync = new NoticeSync(server, null);
        assertEquals(NoticeState.NONE, sync.shown());

        tick(sync, NoticeSync.ANSWER_TICKS - 1);
        assertFalse(sync.silent());
        tick(sync, 1);
        assertTrue(sync.silent());
        assertFalse(sync.answered());
        assertEquals(List.of("request", "request"), server.messages);

        tick(sync, NoticeSync.ANSWER_TICKS);
        assertEquals(3, server.messages.size());
        sync.update(KNOWN);
        assertTrue(sync.answered());
        assertFalse(sync.silent());
        assertEquals(KNOWN, sync.shown());
    }

    @Test
    void withoutAServerNothingIsAwaited() {
        server.reachable = false;
        NoticeSync sync = new NoticeSync(server, null);

        tick(sync, 500);

        assertFalse(sync.reachable());
        assertFalse(sync.silent());
        assertEquals(List.of("request"), server.messages);
    }

    @Test
    void theTopSwitchTakesTheRowsFromTheServerAndAllowsAnException() {
        NoticeSync sync = open();
        sync.choose(null, true);
        assertEquals(KNOWN.withQuiet(true), sync.shown());

        NoticeState quiet = new NoticeState(true, Map.of(
                NoticeKind.EVENT_BAR, false, NoticeKind.LEVEL_GAINS, false, NoticeKind.SHOP_SALES, false));
        sync.update(quiet);
        assertEquals(quiet, sync.shown());

        sync.choose(NoticeKind.SHOP_SALES, true);
        assertEquals(quiet.with(NoticeKind.SHOP_SALES, true), sync.shown());
        tick(sync, NoticeSync.PACE_TICKS);
        assertEquals(List.of("notices_quiet on", "notice shop.sales on"), server.messages);
    }

    @Test
    void closingSendsWhatStillWaitsAndNothingTwice() {
        NoticeSync sync = open();
        sync.choose(NoticeKind.EVENT_BAR, false);
        sync.choose(NoticeKind.SHOP_SALES, false);
        sync.choose(null, true);

        sync.flush();
        sync.flush();

        assertEquals(List.of("notice event.bar off", "notice shop.sales off", "notices_quiet on"), server.messages);
    }

    @ParameterizedTest(name = "answers after {0} ticks, every {1}th message lost")
    @CsvSource({"0, 0", "1, 0", "7, 0", "45, 0", "70, 0", "1, 2", "7, 3"})
    void manyClicksEndWithTheSameStateOnBothSides(int delay, int lost) {
        SlowServer slow = new SlowServer(delay, lost);
        NoticeSync sync = new NoticeSync(slow, slow.state);
        List<NoticeKind> kinds = List.copyOf(slow.state.kinds().keySet());
        NoticeState wanted = slow.state;
        for (int click = 0; click < 30; click++) {
            NoticeKind kind = kinds.get(click * 7 % kinds.size());
            wanted = wanted.with(kind, !wanted.on(kind));
            sync.choose(kind, wanted.on(kind));
            for (int tick = 0; tick < 3; tick++) {
                slow.tick(sync);
                assertEquals(wanted, sync.shown(), "no switch flips back while clicking");
            }
        }

        for (int tick = 0; tick < 6000; tick++) {
            slow.tick(sync);
        }

        assertEquals(wanted, sync.shown());
        assertEquals(wanted, slow.state);
        assertFalse(sync.silent());
        for (int i = 1; i < slow.sentAt.size(); i++) {
            assertTrue(slow.sentAt.get(i) - slow.sentAt.get(i - 1) >= NoticeSync.PACE_TICKS, "faster than the server allows");
        }
    }

    // Past the first answer, so the next click leaves at once.
    private NoticeSync open() {
        NoticeSync sync = new NoticeSync(server, KNOWN);
        sync.update(KNOWN);
        tick(sync, NoticeSync.PACE_TICKS);
        server.messages.clear();
        return sync;
    }

    private static void tick(NoticeSync sync, int count) {
        for (int i = 0; i < count; i++) {
            sync.tick();
        }
    }

    private static final class RecordingServer implements NoticeSync.Server {
        private final List<String> messages = new ArrayList<>();
        private boolean reachable = true;

        @Override
        public boolean request() {
            messages.add("request");
            return reachable;
        }

        @Override
        public void send(String action, String arg) {
            messages.add(action + ' ' + arg);
        }
    }

    /** Acts at once, but its answers travel for some ticks and some messages never arrive. */
    private static final class SlowServer implements NoticeSync.Server {
        private record Answer(int due, NoticeState state) {
        }

        private final int delay;
        private final int lost;
        private final List<Answer> travelling = new ArrayList<>();
        private final List<Integer> sentAt = new ArrayList<>();
        private NoticeState state;
        private int now;

        private SlowServer(int delay, int lost) {
            this.delay = delay;
            this.lost = lost;
            Map<NoticeKind, Boolean> kinds = new EnumMap<>(NoticeKind.class);
            for (NoticeKind kind : NoticeKind.values()) {
                kinds.put(kind, kind.ordinal() % 3 != 0);
            }
            state = new NoticeState(false, kinds);
        }

        @Override
        public boolean request() {
            if (arrives()) {
                answer();
            }
            return true;
        }

        @Override
        public void send(String action, String arg) {
            if (arrives()) {
                String[] parts = arg.split(" ");
                NoticeKind kind = state.kinds().keySet().stream()
                        .filter(known -> known.id().equals(parts[0])).findFirst().orElseThrow();
                state = state.with(kind, parts[1].equals("on"));
                answer();
            }
        }

        private boolean arrives() {
            sentAt.add(now);
            return lost == 0 || sentAt.size() % lost != 0;
        }

        private void answer() {
            travelling.add(new Answer(now + delay, state));
        }

        private void tick(NoticeSync sync) {
            now++;
            while (!travelling.isEmpty() && travelling.getFirst().due() <= now) {
                sync.update(travelling.removeFirst().state());
            }
            sync.tick();
        }
    }
}
