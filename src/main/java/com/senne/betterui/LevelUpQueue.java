package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Which level-up is on the screen and how far it is: level-ups close together become one, shown when no screen is open. */
final class LevelUpQueue {
    /** When the animation starts to fade out, and when it is gone. */
    static final long OUT_MILLIS = 2800;
    static final long END_MILLIS = 3200;
    /** A level-up that a screen kept back longer than this is old news. */
    static final long OLD_MILLIS = 30_000;
    // A screen opened this early hid nearly all of it, so it starts again afterwards.
    private static final long REPLAY_MILLIS = 1000;
    private static final long HOLD_AFTER_MERGE_MILLIS = 1300;

    record Unlock(String label, String name, List<Integer> colors) {
    }

    record Notice(int level, List<Unlock> unlocks) {
        private Notice then(Notice later) {
            List<Unlock> all = new ArrayList<>(unlocks);
            all.addAll(later.unlocks);
            return new Notice(later.level, List.copyOf(all));
        }
    }

    record Frame(Notice notice, float seconds) {
    }

    @Nullable
    private Notice current;
    @Nullable
    private Notice next;
    private long arrived;
    private long nextArrived;
    private long started = -1;

    /** Null without a level; a broken list of unlocks throws. */
    @Nullable
    static Notice read(JsonObject data) {
        if (!data.has("level") || data.get("level").getAsInt() <= 0) {
            return null;
        }
        List<Unlock> unlocks = new ArrayList<>();
        if (data.has("unlocks")) {
            for (JsonElement element : data.getAsJsonArray("unlocks")) {
                JsonObject unlock = element.getAsJsonObject();
                List<Integer> colors = unlock.getAsJsonArray("colors").asList().stream()
                        .map(JsonElement::getAsInt)
                        .toList();
                unlocks.add(new Unlock(unlock.get("label").getAsString(), unlock.get("name").getAsString(), colors));
            }
        }
        return new Notice(data.get("level").getAsInt(), List.copyOf(unlocks));
    }

    void add(Notice notice, long now) {
        if (next != null) {
            next = next.then(notice);
            nextArrived = now;
        } else if (current != null && started >= 0 && now - started >= OUT_MILLIS) {
            next = notice;
            nextArrived = now;
        } else {
            current = current == null ? notice : current.then(notice);
            if (started < 0) {
                arrived = now;
            } else {
                started = Math.max(started, now - (OUT_MILLIS - HOLD_AFTER_MERGE_MILLIS));
            }
        }
    }

    /** What to draw now, or null. {@code hidden} is true while a screen is open. */
    @Nullable
    Frame frame(boolean hidden, long now) {
        if (started >= 0 && now - started >= END_MILLIS) {
            current = next;
            arrived = nextArrived;
            next = null;
            started = -1;
        }
        if (current == null) {
            return null;
        }
        if (hidden) {
            if (started >= 0 && now - started < REPLAY_MILLIS) {
                started = -1;
                arrived = now;
            }
            return null;
        }
        if (started < 0) {
            if (now - arrived > OLD_MILLIS) {
                current = null;
                return null;
            }
            started = now;
        }
        return new Frame(current, (now - started) / 1000F);
    }

    void clear() {
        current = null;
        next = null;
        started = -1;
    }
}
