package com.senne.betterui;

import java.util.Locale;
import java.util.function.ToIntBiFunction;
import org.jetbrains.annotations.Nullable;

/** When each part of the event HUD shows: announcement, bar, the box below it and the end. All times are milliseconds. */
final class EventHudState {
    static final long INTRO = 3950;
    /** How long real boss bars get to move away before the bar comes, with and without an announcement. */
    static final long INTRO_LEAD = 450;
    static final long LEAD = 250;
    static final long ROLL = 350;
    static final long OPEN_DELAY = 450;
    static final long OPEN = 4000;
    /** How long someone without the bar gets to read what to do. */
    static final long CARD = 6000;
    static final long FOLD = 300;
    static final long FLASH = 900;
    static final long HOP = 300;
    static final long LAST = 10_000;
    static final long FINISH_FOLD = 350;
    static final long FINISH_CLOSE = 4300;
    static final long CLOSE_ICON = 200;
    static final long CLOSED = 2 * FOLD + CLOSE_ICON;
    static final long COUNTDOWN = 3000;
    // Smaller differences with the server are network delay and would make the clock jump.
    private static final long DRIFT = 500;
    // The last seconds of a long round would be too thin to see, so the red part starts at least this wide.
    private static final float LAST_FILL = 0.27F;
    private static final float BODY_FOLD = 0.97F;
    private static final long NONE = -1;

    /** One moment of the bar: every float runs from 0 to 1, but {@code finish} is the seconds since the end or -1. */
    record Bar(float roll, float icon, float fill, boolean last, float hop, float pulse, String time, boolean body,
            boolean briefing, float flash, float finish) {
    }

    /** A second of the countdown in the middle of the screen, {@code since} seconds after it came. */
    record Count(int second, float since) {
    }

    @Nullable
    private EventHudData data;
    @Nullable
    private EventHudData beforeFinish;
    private float foldBeforeFinish;
    private boolean briefingBeforeFinish;
    private long deadline;
    private long introFrom = NONE;
    private long barFrom = NONE;
    private long lead;
    private long openFrom;
    private long openUntil;
    private long briefUntil = NONE;
    private long closeFrom = NONE;
    private long flashFrom = NONE;
    private long hopFrom = NONE;
    private long finishedAt = NONE;

    void receive(EventHudData next, long now) {
        switch (next.phase()) {
            case "clear" -> clear();
            case "finish" -> finish(next, now);
            default -> {
                if (data == null || !data.id().equals(next.id())) {
                    begin(next, now);
                } else if (finishedAt == NONE) {
                    refresh(next, now);
                }
            }
        }
    }

    void clear() {
        data = null;
        beforeFinish = null;
        introFrom = NONE;
        barFrom = NONE;
        briefUntil = NONE;
        closeFrom = NONE;
        flashFrom = NONE;
        hopFrom = NONE;
        finishedAt = NONE;
    }

    @Nullable
    EventHudData data() {
        return data;
    }

    /** Seconds since the announcement started, or -1 when there is none now. */
    float intro(long now) {
        return introducing(now) ? (now - introFrom) / 1000F : -1;
    }

    /** Whether the announcement has a bar to fly to. */
    boolean hasBar() {
        return barFrom != NONE;
    }

    @Nullable
    Bar bar(long now) {
        if (!barVisible(now)) {
            return null;
        }
        float roll = finishedAt == barFrom ? 1 : out(now - barFrom, ROLL);
        float icon = lead == INTRO_LEAD ? 1 : NoticeArt.pop((now - barFrom) / 1000.0, 0);
        if (closeFrom != NONE) {
            roll *= 1 - out(now - closeFrom - FOLD, FOLD);
            icon *= 1 - out(now - closeFrom - 2 * FOLD, CLOSE_ICON);
        }
        if (finishedAt != NONE) {
            long since = now - finishedAt;
            return new Bar(roll, icon, 1, false, 0, 0, "Finished",
                    out(since, FINISH_FOLD) > BODY_FOLD && since < FINISH_CLOSE, false, 0, since / 1000F);
        }
        long left = Math.max(0, deadline - now);
        boolean last = left <= LAST;
        float fill = data.durationMs() <= 0 ? 0 : Math.min(1, left / (float) data.durationMs());
        if (last) {
            fill = Math.max(fill, LAST_FILL * left / LAST);
        }
        float pulse = last && left > 0 ? Math.max(0, 1 - (secondsLeft(left) * 1000 - left) / 1000F * 2.2F) : 0;
        long hopping = now - hopFrom;
        float hop = hopFrom != NONE && hopping >= 0 && hopping < HOP
                ? (float) Math.sin(Math.PI * hopping / HOP) : 0;
        float flash = flashFrom != NONE && now >= flashFrom ? Math.max(0, 1 - (now - flashFrom) / (float) FLASH) : 0;
        return new Bar(roll, icon, fill, last, Math.max(hop, pulse), pulse, countdown(left), fold(now) > BODY_FOLD,
                briefing(now), flash, -1);
    }

    /** The last three seconds for someone with the pop-up but without the bar; null at any other time. */
    @Nullable
    Count count(long now) {
        long left = deadline - now;
        if (data == null || finishedAt != NONE || !data.popup() || data.bar() || left <= 0 || left > COUNTDOWN) {
            return null;
        }
        long second = secondsLeft(left);
        return new Count((int) second, (second * 1000 - left) / 1000F);
    }

    /** How far the box below reaches out of the bar, from the full height of its contents with or without the task. */
    float panel(long now, ToIntBiFunction<EventHudData, Boolean> height) {
        if (!barVisible(now)) {
            return 0;
        }
        if (finishedAt == NONE) {
            float fold = fold(now);
            return fold <= 0 ? 0 : fold * height.applyAsInt(data, briefing(now));
        }
        long since = now - finishedAt;
        float from = beforeFinish == null ? 0 : foldBeforeFinish * height.applyAsInt(beforeFinish, briefingBeforeFinish);
        float open = from + (height.applyAsInt(data, false) - from) * out(since, FINISH_FOLD);
        return open * (1 - out(now - closeFrom, FOLD));
    }

    /** How much of its room at the top the bar takes from real boss bars, from 0 to 1. */
    float reserve(long now) {
        if (data == null || barFrom == NONE) {
            return 0;
        }
        float in = out(now - (barFrom - lead), lead);
        return closeFrom == NONE ? in : in * (1 - out(now - closeFrom - CLOSED, LEAD));
    }

    private void begin(EventHudData next, long now) {
        clear();
        data = next;
        deadline = now + next.remainingMs();
        if (next.phase().equals("start") && next.popup()) {
            introFrom = now;
        }
        if (next.bar() || next.popup()) {
            showBar(now);
        }
    }

    private void refresh(EventHudData next, long now) {
        EventHudData old = data;
        data = next;
        long end = now + next.remainingMs();
        if (Math.abs(end - deadline) > DRIFT) {
            deadline = end;
        }
        if (!next.popup() && introducing(now)) {
            introFrom = NONE;
            barFrom = NONE;
        }
        if (!next.bar()) {
            if (old.bar() || !next.popup()) {
                barFrom = NONE;
            }
        } else if (barFrom == NONE || closeFrom != NONE && now >= closeFrom) {
            showBar(now);
        } else if (closeFrom != NONE) {
            closeFrom = NONE;
        } else {
            // Only a ranking shows the place, so elsewhere a change of it is nothing to look at.
            boolean moved = next.kind().equals("ranking") && old.place() != next.place();
            boolean advanced = old.progress() != next.progress() || done(old) != done(next);
            if (moved || advanced || old.score() != next.score()) {
                open(now);
                briefUntil = NONE;
                flashFrom = Math.max(now, openFrom + FOLD);
                if (moved || advanced) {
                    hopFrom = now;
                }
            }
        }
    }

    private void finish(EventHudData next, long now) {
        if (finishedAt != NONE && data.id().equals(next.id())) {
            return;
        }
        if (!next.bar()) {
            clear();
            data = next;
            finishedAt = now;
            return;
        }
        if (finishedAt == NONE && barVisible(now)) {
            foldBeforeFinish = fold(now);
            briefingBeforeFinish = briefing(now);
            beforeFinish = data;
            finishedAt = now;
        } else {
            clear();
            lead = LEAD;
            barFrom = now + LEAD;
            finishedAt = barFrom;
        }
        introFrom = NONE;
        closeFrom = finishedAt + FINISH_CLOSE;
        data = next;
    }

    // Without the setting for the bar it only comes to tell the task and then closes.
    private void showBar(long now) {
        boolean flying = introducing(now) && now <= introFrom + INTRO - INTRO_LEAD;
        lead = flying ? INTRO_LEAD : LEAD;
        barFrom = flying ? introFrom + INTRO : now + LEAD;
        openFrom = barFrom + OPEN_DELAY;
        openUntil = openFrom + (data.bar() ? OPEN : CARD);
        closeFrom = data.bar() ? NONE : openUntil;
        briefUntil = data.popup() && !(data.bar() && introducing(now)) ? openUntil + FOLD : NONE;
    }

    private void open(long now) {
        if (now >= openUntil) {
            // Folds out again from where it is, also halfway through folding in.
            float left = 1 - window(now);
            openFrom = now - Math.round(FOLD * (1 - Math.cbrt(left)));
        }
        openUntil = Math.max(openUntil, now + OPEN);
    }

    private boolean introducing(long now) {
        return introFrom != NONE && now - introFrom < INTRO;
    }

    private boolean barVisible(long now) {
        return data != null && barFrom != NONE && now >= barFrom
                && (closeFrom == NONE || now - closeFrom < CLOSED);
    }

    private boolean briefing(long now) {
        return briefUntil != NONE && now < briefUntil;
    }

    private float fold(long now) {
        return closeFrom != NONE ? window(now) : Math.max(window(now), out(LAST - (deadline - now), FOLD));
    }

    private float window(long now) {
        return out(now - openFrom, FOLD) * (1 - out(now - openUntil, FOLD));
    }

    private static long done(EventHudData data) {
        return data.targets().stream().filter(EventHudData.Target::done).count();
    }

    private static long secondsLeft(long left) {
        return Math.ceilDiv(left, 1000L);
    }

    static String countdown(long left) {
        long seconds = secondsLeft(left);
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private static float out(long since, long length) {
        return (float) NoticeArt.outc(since / (double) length);
    }
}
