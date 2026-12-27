package com.senne.betterui;

import java.util.ArrayDeque;
import java.util.Deque;
import org.jetbrains.annotations.Nullable;

/** Shows a click at once and sends the clicks one by one, so late, stale or refused messages never leave a switch wrong. */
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

        NoticeState applyTo(NoticeState state) {
            return kind == null ? state.withQuiet(on) : state.with(kind, on);
        }

        boolean isIn(NoticeState state) {
            return on == (kind == null ? state.quiet() : state.on(kind));
        }
    }

    private final Server server;
    private final Deque<Choice> waiting = new ArrayDeque<>();
    @Nullable
    private NoticeState known;
    private NoticeState shown;
    private boolean reachable;
    private boolean asked;
    // Whether the first waiting choice is on its way.
    private boolean sent;
    private int attempts;
    private int ticksSinceMessage;
    private boolean silent;

    NoticeSync(Server server, @Nullable NoticeState known) {
        this.server = server;
        this.known = known;
        ask();
        refresh();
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
        Choice last = waiting.peekLast();
        // A choice that is already on its way stays, so its answer is still recognized.
        if (last != null && last.kind() == kind && !(sent && waiting.size() == 1)) {
            waiting.removeLast();
        }
        waiting.addLast(new Choice(kind, on));
        refresh();
        sendNext();
    }

    void update(NoticeState answer) {
        known = answer;
        asked = false;
        silent = false;
        // An answer without the change was already under way before the server took it.
        if (sent && waiting.getFirst().isIn(answer)) {
            waiting.removeFirst();
            sent = false;
            attempts = 0;
        }
        refresh();
    }

    void tick() {
        ticksSinceMessage++;
        sendNext();
        if (!(sent || asked) || ticksSinceMessage < ANSWER_TICKS) {
            return;
        }
        if (sent && attempts < MAX_ATTEMPTS) {
            sendFirst();
            return;
        }
        waiting.clear();
        sent = false;
        attempts = 0;
        silent = true;
        refresh();
        ask();
    }

    /** Sends everything that still waits, because nobody will tick this any more. */
    void flush() {
        if (sent) {
            waiting.removeFirst();
        }
        waiting.forEach(choice -> choice.send(server));
        waiting.clear();
        sent = false;
        attempts = 0;
    }

    private void sendNext() {
        if (!sent && !waiting.isEmpty() && ticksSinceMessage >= PACE_TICKS) {
            sendFirst();
        }
    }

    private void sendFirst() {
        waiting.getFirst().send(server);
        sent = true;
        attempts++;
        ticksSinceMessage = 0;
    }

    private void ask() {
        reachable = server.request();
        asked = reachable;
        ticksSinceMessage = 0;
    }

    private void refresh() {
        shown = known == null ? NoticeState.NONE : known;
        waiting.forEach(choice -> shown = choice.applyTo(shown));
    }
}
