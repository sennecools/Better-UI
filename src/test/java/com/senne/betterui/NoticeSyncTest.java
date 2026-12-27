package com.senne.betterui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoticeSyncTest {
    private static final NoticeState KNOWN = new NoticeState(false, Map.of(
            NoticeKind.EVENT_BAR, true, NoticeKind.LEVEL_GAINS, true, NoticeKind.SHOP_SALES, true));

    private final RecordingServer server = new RecordingServer();

    @Test
    void openingAsksOnceAndShowsWhatIsAlreadyKnown() {
        NoticeSync sync = new NoticeSync(server);
        sync.update(KNOWN);
        assertEquals(List.of(), server.messages, "only a page asks");
        sync.open();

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
        NoticeSync sync = new NoticeSync(server);
        sync.open();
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
        NoticeSync sync = new NoticeSync(server);
        sync.open();

        tick(sync, 500);

        assertFalse(sync.reachable());
        assertFalse(sync.silent());
        assertEquals(List.of("request"), server.messages);
    }

    @Test
    void theTopSwitchTurnsTheRowsOffAtOnceAndAllowsAnException() {
        NoticeState quiet = new NoticeState(true, Map.of(
                NoticeKind.EVENT_BAR, false, NoticeKind.LEVEL_GAINS, false, NoticeKind.SHOP_SALES, false));
        NoticeSync sync = open();
        sync.choose(null, true);
        assertEquals(quiet, sync.shown());

        sync.update(quiet);
        assertEquals(quiet, sync.shown());

        sync.choose(NoticeKind.SHOP_SALES, true);
        assertEquals(quiet.with(NoticeKind.SHOP_SALES, true), sync.shown());
        tick(sync, NoticeSync.PACE_TICKS);
        assertEquals(List.of("notices_quiet on", "notice shop.sales on"), server.messages);
    }

    // Found in the real game: the row still showed on, so this click turned it off.
    @Test
    void aRowClickedRightAfterTheTopSwitchBecomesAnException() {
        BusyServer busy = new BusyServer(0, 10);
        NoticeSync sync = busy.open();
        click(sync, NoticeKind.EVENT_BAR);
        click(sync, NoticeKind.SHOP_SALES);
        click(sync, null);
        click(sync, NoticeKind.EVENT_POPUP);
        assertTrue(sync.shown().on(NoticeKind.EVENT_POPUP));

        for (int tick = 0; tick < 100; tick++) {
            busy.tick(sync, true);
        }

        assertEquals(new NoticeChoice(true, Map.of("event.bar", false, "shop.sales", false), Set.of("event.popup")), busy.choice);
        assertEquals(busy.state(), sync.shown());
    }

    @ParameterizedTest(name = "the server hangs for {0} ticks")
    @ValueSource(ints = {0, 200})
    void clicksInOneTickMeanTheSameAsClicksThatWaitForTheServer(int hang) {
        BusyServer patient = new BusyServer(0, 10);
        NoticeSync slow = patient.open();
        BusyServer hurried = new BusyServer(hang, 10);
        NoticeSync quick = hurried.open();
        List<NoticeKind> clicks = Arrays.asList(
                NoticeKind.EVENT_BAR, NoticeKind.SHOP_SALES, null, NoticeKind.EVENT_POPUP, NoticeKind.SHOP_SALES,
                null, NoticeKind.EVENT_BAR, NoticeKind.LEVEL_GAINS, null, null, NoticeKind.LEVEL_GAINS, null, NoticeKind.EVENT_POPUP,
                null, NoticeKind.EVENT_BAR, NoticeKind.EVENT_BAR, null, NoticeKind.INBOX_ITEMS);
        for (NoticeKind kind : clicks) {
            click(slow, kind);
            for (int tick = 0; tick < 20; tick++) {
                patient.tick(slow, true);
            }
            assertEquals(patient.state(), slow.shown());
            click(quick, kind);
            assertEquals(slow.shown(), quick.shown(), "the page shows something else than the server will say, after " + kind);
        }

        for (int tick = 0; tick < 1000; tick++) {
            hurried.tick(quick, false);
            assertEquals(slow.shown(), quick.shown(), "a switch flips while the clicks go out");
        }

        assertEquals(patient.choice, hurried.choice);
        assertEquals(hurried.state(), quick.shown());
    }

    @Test
    void anEarlierChoiceThatWasNeverSeenComesFromTheServer() {
        NoticeSync sync = open();
        NoticeState quiet = KNOWN.withQuiet(true);
        NoticeSync late = new NoticeSync(server);
        late.update(quiet);
        late.choose(null, false);
        assertEquals(quiet.withQuiet(false), late.shown());
        late.update(KNOWN);
        assertEquals(KNOWN, late.shown());

        sync.update(quiet);
        sync.choose(null, false);
        assertEquals(KNOWN, sync.shown(), "this page saw it before the top switch went on");
    }

    @ParameterizedTest(name = "the server hangs for {0} ticks, and has room for {1} messages")
    @CsvSource({"0, 10", "0, -12", "100, 10", "400, 10", "1000, 10", "1000, -230"})
    void closingWhileManyChoicesWaitLosesNone(int hang, int room) {
        BusyServer busy = new BusyServer(hang, room);
        NoticeSync sync = busy.open();
        NoticeChoice wanted = NoticeChoice.DEFAULT;
        List<NoticeKind> clicks = new ArrayList<>(List.of(NoticeKind.values()));
        clicks.addAll(clicks.subList(0, 3));
        for (NoticeKind kind : clicks) {
            boolean on = !sync.shown().on(kind);
            sync.choose(kind, on);
            wanted = wanted.with(kind.id(), on);
            busy.tick(sync, true);
        }
        NoticeState shown = sync.shown();
        long waiting = clicks.stream().distinct().filter(kind -> shown.on(kind) != busy.state().on(kind)).count();
        assertTrue(waiting > 10, "more than the server takes at once, but only " + waiting);

        for (int tick = 0; tick < 3000; tick++) {
            assertEquals(shown, sync.shown(), "a page that opens again shows every choice");
            busy.tick(sync, false);
        }

        assertEquals(wanted, busy.choice);
        assertEquals(shown, busy.state());
        assertEquals(room < 0 || hang == 1000, busy.refused > 0);
        int messages = busy.messages;
        for (int tick = 0; tick < 500; tick++) {
            busy.tick(sync, false);
        }
        assertEquals(messages, busy.messages, "nothing is left to send");
    }

    @Test
    void onlyTheLastChoiceOfARowCountsButNeverAcrossTheTopSwitch() {
        BusyServer busy = new BusyServer(200, 10);
        NoticeSync sync = busy.open();
        List<String> clicks = List.of(
                "notice event.bar off", "notice level.gains off", "notice event.bar on",
                "notices_quiet on", "notice shop.sales on", "notice event.bar on", "notice shop.sales off",
                "notices_quiet off", "notice event.bar off",
                "notices_quiet on", "notices_quiet off", "notices_quiet on", "notice shop.sales on");
        NoticeChoice wanted = NoticeChoice.DEFAULT;
        for (String click : clicks) {
            String[] parts = click.split(" ");
            sync.choose(parts.length == 2 ? null : NoticeKind.find(parts[1]), click.endsWith(" on"));
            wanted = BusyServer.apply(wanted, click);
        }

        for (int tick = 0; tick < 1000; tick++) {
            busy.tick(sync, false);
        }

        assertEquals(List.of(
                "notice level.gains off", "notice event.bar on",
                "notices_quiet on", "notice event.bar on", "notice shop.sales off",
                "notices_quiet off", "notice event.bar off",
                "notices_quiet on", "notices_quiet off", "notices_quiet on", "notice shop.sales on"), busy.taken);
        assertEquals(new NoticeChoice(true, Map.of("level.gains", false, "event.bar", false), Set.of("shop.sales")), wanted);
        assertEquals(wanted, busy.choice);
        assertEquals(busy.state(), sync.shown());
    }

    @Test
    void openingAgainShowsTheChoicesThatStillWaitAndAsksNothing() {
        NoticeSync sync = open();
        sync.choose(NoticeKind.EVENT_BAR, false);
        sync.choose(NoticeKind.LEVEL_GAINS, false);
        NoticeState wanted = sync.shown();
        tickClosed(sync, 20);

        sync.open();
        assertEquals(wanted, sync.shown());
        assertTrue(sync.reachable());
        assertEquals(List.of("notice event.bar off"), server.messages);

        sync.update(KNOWN.with(NoticeKind.EVENT_BAR, false));
        assertEquals(wanted, sync.shown());
        tick(sync, 1);
        assertEquals(List.of("notice event.bar off", "notice level.gains off"), server.messages);
    }

    @Test
    void onlyAnOpenPageGivesUpOnASilentServer() {
        NoticeSync sync = open();
        sync.choose(NoticeKind.EVENT_BAR, false);
        sync.choose(NoticeKind.SHOP_SALES, false);
        NoticeState wanted = sync.shown();

        tickClosed(sync, 30 * NoticeSync.ANSWER_TICKS);
        assertEquals(wanted, sync.shown());
        assertEquals(Collections.nCopies(31, "notice event.bar off"), server.messages);

        sync.open();
        tick(sync, NoticeSync.MAX_ATTEMPTS * NoticeSync.ANSWER_TICKS - 1);
        assertEquals(wanted, sync.shown(), "the page starts to count when it opens");
        assertFalse(sync.silent());
        tick(sync, 1);
        assertEquals(KNOWN, sync.shown());
        assertTrue(sync.silent());
    }

    @Test
    void aChoiceThatTheServerKeepsRefusingDoesNotBlockTheNextOne() {
        NoticeSync sync = open();
        sync.choose(NoticeKind.EVENT_BAR, false);
        sync.choose(NoticeKind.SHOP_SALES, false);

        for (int attempt = 0; attempt < NoticeSync.MAX_ATTEMPTS; attempt++) {
            sync.update(KNOWN);
            tickClosed(sync, NoticeSync.ANSWER_TICKS);
        }
        assertEquals(KNOWN.with(NoticeKind.SHOP_SALES, false), sync.shown());
        tickClosed(sync, 1);

        assertEquals(List.of("notice event.bar off", "notice event.bar off", "notice event.bar off", "notice shop.sales off"),
                server.messages);
    }

    @Test
    void aClosedPageAsksNothing() {
        NoticeSync sync = new NoticeSync(server);
        sync.open();
        tickClosed(sync, 500);
        assertEquals(List.of("request"), server.messages);

        sync.open();
        assertEquals(List.of("request", "request"), server.messages);
    }

    @Nested
    class InTheClient {
        private static final String UPDATES_ON = "{\"notices\":{\"quiet\":false,\"kinds\":{\"ui.updates\":true}}}";

        @BeforeAll
        static void startClient() throws Exception {
            NativeMenuScreenTest.startClient();
        }

        @AfterEach
        void leaveServer() {
            ClientUi.onLoggingOut(null);
        }

        @AfterAll
        static void stopClient() throws Exception {
            NativeMenuScreenTest.stopClient();
        }

        @Test
        void theUpdateMessageFollowsAWaitingChoiceUntilThePlayerLeaves() {
            ClientUi.snapshot(UPDATES_ON);
            assertTrue(ClientUi.notices().on(NoticeKind.UI_UPDATES));

            ClientUi.noticeSync().choose(NoticeKind.UI_UPDATES, false);
            assertFalse(ClientUi.notices().on(NoticeKind.UI_UPDATES));
            ClientUi.snapshot(UPDATES_ON);
            assertFalse(ClientUi.notices().on(NoticeKind.UI_UPDATES), "an older answer hid the choice");

            ClientUi.onLoggingOut(null);
            assertNull(ClientUi.notices());
            ClientUi.snapshot(UPDATES_ON);
            assertTrue(ClientUi.notices().on(NoticeKind.UI_UPDATES), "the choice reached the next server");
        }
    }

    @ParameterizedTest(name = "answers after {0} ticks, every {1}th message lost")
    @CsvSource({"0, 0", "1, 0", "7, 0", "45, 0", "70, 0", "1, 2", "7, 3"})
    void manyClicksEndWithTheSameStateOnBothSides(int delay, int lost) {
        SlowServer slow = new SlowServer(delay, lost);
        NoticeSync sync = new NoticeSync(slow);
        sync.update(slow.state);
        sync.open();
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

    // As the page does: a click turns around what the switch shows; no kind is the top switch.
    private static void click(NoticeSync sync, NoticeKind kind) {
        sync.choose(kind, !(kind == null ? sync.shown().quiet() : sync.shown().on(kind)));
    }

    // Past the first answer, so the next click leaves at once.
    private NoticeSync open() {
        NoticeSync sync = new NoticeSync(server);
        sync.open();
        sync.update(KNOWN);
        tick(sync, NoticeSync.PACE_TICKS);
        server.messages.clear();
        return sync;
    }

    private static void tick(NoticeSync sync, int count) {
        for (int i = 0; i < count; i++) {
            sync.tick(true);
        }
    }

    private static void tickClosed(NoticeSync sync, int count) {
        for (int i = 0; i < count; i++) {
            sync.tick(false);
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
            sync.tick(true);
        }
    }

    /** Hangs at first, then takes messages in order with the limit and the rules of the real server. */
    private static final class BusyServer implements NoticeSync.Server {
        private static final double BURST = 10;
        private static final double PER_TICK = 4 / 20.0;

        private final List<String> arrived = new ArrayList<>();
        // Without the repeats of the same message.
        private final List<String> taken = new ArrayList<>();
        private NoticeChoice choice = NoticeChoice.DEFAULT;
        private int hang;
        private double room;
        private int messages;
        private int refused;

        private BusyServer(int hang, double room) {
            this.hang = hang;
            this.room = room;
        }

        private NoticeSync open() {
            NoticeSync sync = new NoticeSync(this);
            sync.update(state());
            sync.open();
            return sync;
        }

        @Override
        public boolean request() {
            messages++;
            arrived.add("request");
            return true;
        }

        @Override
        public void send(String action, String arg) {
            messages++;
            arrived.add(action + ' ' + arg);
        }

        private void tick(NoticeSync sync, boolean visible) {
            room = Math.min(BURST, room + PER_TICK);
            if (hang > 0) {
                hang--;
            } else {
                arrived.forEach(message -> take(sync, message));
                arrived.clear();
            }
            sync.tick(visible);
        }

        private void take(NoticeSync sync, String message) {
            if (room < 1) {
                refused++;
                return;
            }
            room--;
            if (!message.equals("request")) {
                choice = apply(choice, message);
                if (taken.isEmpty() || !taken.getLast().equals(message)) {
                    taken.add(message);
                }
            }
            sync.update(state());
        }

        private static NoticeChoice apply(NoticeChoice choice, String message) {
            String[] parts = message.split(" ");
            boolean on = message.endsWith(" on");
            return parts.length == 2 ? choice.withQuiet(on) : choice.with(parts[1], on);
        }

        private NoticeState state() {
            Map<NoticeKind, Boolean> kinds = new EnumMap<>(NoticeKind.class);
            for (NoticeKind kind : NoticeKind.values()) {
                kinds.put(kind, choice.wants(kind.id(), true));
            }
            return new NoticeState(choice.quiet(), kinds);
        }
    }
}
