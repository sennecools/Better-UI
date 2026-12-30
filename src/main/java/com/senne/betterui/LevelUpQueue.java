package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Which level-up is on the screen and how far it is: level-ups close together become one, shown when no screen is open. */
final class LevelUpQueue {
    /** When the animation starts to fade out, and when it is gone. */
    static final long OUT_MILLIS = 4100;
    static final long END_MILLIS = 4700;
    static final long MILESTONE_OUT_MILLIS = 6100;
    static final long MILESTONE_END_MILLIS = 6650;
    /** When the new level lands; a later level-up goes back to here. */
    static final long SLAM_MILLIS = 1450;
    /** A level-up that a screen kept back longer than this is old news. */
    static final long OLD_MILLIS = 30_000;
    // A screen opened this early hid nearly all of it, so it starts again afterwards.
    private static final long REPLAY_MILLIS = 2000;

    record Unlock(String label, String name, List<Integer> colors) {
    }

    /** What the passed milestones gave: coins in minor units, and {@code unlockCount} from before the server's cap. */
    record Rewards(long coins, long claimChunks, long forceLoadChunks, long homes, boolean major, boolean fireworks,
            int unlockCount, int coinDecimals) {
    }

    record Notice(int oldLevel, int level, List<Unlock> unlocks, List<Integer> effectColors, @Nullable Rewards rewards) {
        boolean milestone() {
            return rewards != null;
        }

        boolean major() {
            return rewards != null && rewards.major();
        }

        private long outMillis() {
            return milestone() ? MILESTONE_OUT_MILLIS : OUT_MILLIS;
        }

        long endMillis() {
            return milestone() ? MILESTONE_END_MILLIS : END_MILLIS;
        }

        private int unlockCount() {
            return rewards != null ? rewards.unlockCount() : unlocks.size();
        }

        private Notice then(Notice later) {
            List<Unlock> all = new ArrayList<>(unlocks);
            all.addAll(later.unlocks);
            return new Notice(oldLevel, later.level, List.copyOf(all), later.effectColors, sum(later));
        }

        @Nullable
        private Rewards sum(Notice later) {
            if (rewards == null && later.rewards == null) {
                return null;
            }
            Rewards none = new Rewards(0, 0, 0, 0, false, true, 0, 0);
            Rewards a = rewards != null ? rewards : none;
            Rewards b = later.rewards != null ? later.rewards : none;
            return new Rewards(a.coins() + b.coins(), a.claimChunks() + b.claimChunks(),
                    a.forceLoadChunks() + b.forceLoadChunks(), a.homes() + b.homes(), a.major() || b.major(),
                    a.fireworks() && b.fireworks(), unlockCount() + later.unlockCount(),
                    later.rewards != null ? b.coinDecimals() : a.coinDecimals());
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
        int level = data.get("level").getAsInt();
        // Servers before this field send only the new level.
        int oldLevel = data.has("oldLevel") ? data.get("oldLevel").getAsInt() : Math.max(1, level - 1);
        return new Notice(oldLevel, level, List.copyOf(unlocks), effectColors(data), rewards(data));
    }

    // The optional fields never cost the level-up itself: one of the wrong shape counts as not sent.
    private static List<Integer> effectColors(JsonObject data) {
        JsonElement sent = data.get("effectColors");
        if (sent == null || !sent.isJsonArray() || !sent.getAsJsonArray().asList().stream().allMatch(LevelUpQueue::isNumber)) {
            return List.of();
        }
        return sent.getAsJsonArray().asList().stream().map(JsonElement::getAsInt).toList();
    }

    @Nullable
    private static Rewards rewards(JsonObject data) {
        JsonElement sent = data.get("rewards");
        if (sent == null || !sent.isJsonObject()) {
            return null;
        }
        JsonObject rewards = sent.getAsJsonObject();
        for (String key : List.of("coins", "claimChunks", "forceLoadChunks", "homes", "unlockCount")) {
            if (!isNumber(rewards.get(key)) || rewards.get(key).getAsLong() < 0) {
                return null;
            }
        }
        for (String key : List.of("major", "fireworks")) {
            if (!(rewards.get(key) instanceof JsonPrimitive flag && flag.isBoolean())) {
                return null;
            }
        }
        // Servers with whole coins leave the decimals out.
        JsonElement decimals = rewards.has("coinDecimals") ? rewards.get("coinDecimals") : new JsonPrimitive(0);
        if (!isNumber(decimals) || decimals.getAsInt() < 0) {
            return null;
        }
        return new Rewards(rewards.get("coins").getAsLong(), rewards.get("claimChunks").getAsLong(),
                rewards.get("forceLoadChunks").getAsLong(), rewards.get("homes").getAsLong(),
                rewards.get("major").getAsBoolean(), rewards.get("fireworks").getAsBoolean(),
                rewards.get("unlockCount").getAsInt(), decimals.getAsInt());
    }

    private static boolean isNumber(@Nullable JsonElement element) {
        return element instanceof JsonPrimitive value && value.isNumber();
    }

    void add(Notice notice, long now) {
        if (next != null) {
            next = next.then(notice);
            nextArrived = now;
        } else if (current != null && started >= 0 && now - started >= current.outMillis()) {
            next = notice;
            nextArrived = now;
        } else {
            current = current == null ? notice : current.then(notice);
            if (started < 0) {
                arrived = now;
            } else {
                started = Math.max(started, now - SLAM_MILLIS);
            }
        }
    }

    /** What to draw now, or null. {@code hidden} is true while a screen is open. */
    @Nullable
    Frame frame(boolean hidden, long now) {
        if (started >= 0 && now - started >= current.endMillis()) {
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

    /** What is on the screen at that moment while no screen is open, or null; it changes nothing. */
    @Nullable
    Frame showing(long now) {
        boolean shown = current != null && started >= 0 && now - started < current.endMillis();
        return shown ? new Frame(current, (now - started) / 1000F) : null;
    }

    void clear() {
        current = null;
        next = null;
        started = -1;
    }
}
