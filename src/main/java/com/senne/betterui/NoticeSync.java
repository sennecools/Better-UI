package com.senne.betterui;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import org.jetbrains.annotations.Nullable;

/** Shows a click at once and sends the clicks one by one, also after the page closed; one of these belongs to one connection. */
final class NoticeSync {
    // The server takes four messages a second, and drops what is more without an answer.
    static final int PACE_TICKS = 5;
    static final int ANSWER_TICKS = 60;
    static final int MAX_ATTEMPTS = 3;

    /** The way to the server, which answers every message that it takes with a snapshot. */
    interface Server {
        /** Asks for a snapshot; false when nothing can answer. */
        boolean request();

        void send(String action, String arg);
    }

    /** What the player wants, where no kind means "only the important ones". */
    private record Choice(@Nullable NoticeKind kind, boolean on) {
        void send(Server server) {
            String state = on ? "on" : "off";
            if (kind == null) {
                server.send("notices_quiet", state);
            } else {
                server.send("notice", kind.id() + ' ' + state);
            }
        }

        NoticeState applyTo(NoticeState state, @Nullable NoticeState earlier) {
            if (kind != null) {
                return state.with(kind, on);
            }
            return !on && earlier != null ? earlier : state.withQuiet(on);
        }

        boolean isIn(NoticeState state) {
            return on == (kind == null ? state.quiet() : state.on(kind));
        }
    }

    private final Server server;
    private final Deque<Choice> waiting = new ArrayDeque<>();
    @Nullable
    private NoticeState known;
    // The last answer without the top switch, which is what comes back when it goes off.
    @Nullable
    private NoticeState earlier;
    private NoticeState shown;
    private boolean reachable;
    private boolean asked;
    // Whether the first waiting choice is on its way.
    private boolean sent;
    // Whether the server answered since then, but without that choice.
    private boolean refused;
    private int failures;
    private int ticksSinceMessage;
    private boolean silent;

    NoticeSync(Server server) {
        this.server = server;
        refresh();
    }

    /** A page opens; it needs no question while choices still wait, because each of those brings an answer. */
    void open() {
        silent = false;
        failures = 0;
        if (waiting.isEmpty()) {
            ask();
        }
    }

    /** The last answer with every waiting click on top of it. */
    NoticeState shown() {
        return shown;
    }

    boolean reachable() {
        return reachable;
    }

    boolean answered() {
        return known != null;
    }

    /** Whether the server left the last message without an answer. */
    boolean silent() {
        return silent;
    }

    void choose(@Nullable NoticeKind kind, boolean on) {
        if (kind != null) {
            dropOlderChoice(kind);
        }
        waiting.addLast(new Choice(kind, on));
        refresh();
        sendNext();
    }

    // Never looks past the top switch, because the same row means something else on each side of it.
    private void dropOlderChoice(NoticeKind kind) {
        Iterator<Choice> newestFirst = waiting.descendingIterator();
        for (int left = waiting.size(); left > 0; left--) {
            Choice older = newestFirst.next();
            // A choice that is already on its way stays, so its answer is still recognized.
            if (older.kind() == null || sent && left == 1) {
                return;
            }
            if (older.kind() == kind) {
                newestFirst.remove();
                return;
            }
        }
    }

    void update(NoticeState answer) {
        known = answer;
        if (!answer.quiet()) {
            earlier = answer;
        }
        asked = false;
        silent = false;
        if (sent && waiting.getFirst().isIn(answer)) {
            finishFirst();
        } else {
            // Often this answer was only under way before the server took the choice.
            refused = sent;
        }
        refresh();
    }

    /** Call this once a tick for as long as the connection lasts; visible while the page is open and can show the silence. */
    void tick(boolean visible) {
        ticksSinceMessage++;
        sendNext();
        if (!(sent || asked) || ticksSinceMessage < ANSWER_TICKS) {
            return;
        }
        if (sent) {
            // Nobody sees a closed page give up, so there only a refusal counts and silence never loses a choice.
            failures = visible || refused ? failures + 1 : 0;
            if (failures < MAX_ATTEMPTS) {
                sendFirst();
                return;
            }
            if (refused) {
                finishFirst();
                refresh();
                return;
            }
        }
        if (visible) {
            waiting.clear();
            sent = false;
            failures = 0;
            silent = true;
            refresh();
            ask();
        } else {
            asked = false;
        }
    }

    private void sendNext() {
        if (!sent && !waiting.isEmpty() && ticksSinceMessage >= PACE_TICKS) {
            sendFirst();
        }
    }

    private void sendFirst() {
        waiting.getFirst().send(server);
        sent = true;
        refused = false;
        ticksSinceMessage = 0;
    }

    private void finishFirst() {
        waiting.removeFirst();
        sent = false;
        refused = false;
        failures = 0;
    }

    private void ask() {
        reachable = server.request();
        asked = reachable;
        ticksSinceMessage = 0;
    }

    private void refresh() {
        NoticeState state = known == null ? NoticeState.NONE : known;
        NoticeState back = earlier;
        for (Choice choice : waiting) {
            if (!state.quiet()) {
                back = state;
            }
            state = choice.applyTo(state, back);
        }
        shown = state;
    }
}
