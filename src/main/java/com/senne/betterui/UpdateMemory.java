package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** What the update check keeps between two starts: the last answer, and which version may wait. */
record UpdateMemory(long checkedAt, @Nullable ModVersion latest, long postponedAt, @Nullable ModVersion postponed) {
    static final Duration CHECK_EVERY = Duration.ofMinutes(10);
    static final Duration POSTPONE = Duration.ofDays(1);
    static final UpdateMemory EMPTY = new UpdateMemory(0, null, 0, null);
    private static final Logger LOGGER = LogUtils.getLogger();

    boolean mayCheck(long now) {
        return !within(checkedAt, CHECK_EVERY, now);
    }

    boolean isPostponed(ModVersion version, long now) {
        return version.equals(postponed) && within(postponedAt, POSTPONE, now);
    }

    // A moment in the future comes from a clock that was set back, so it does not count.
    private static boolean within(long since, Duration time, long now) {
        return now >= since && now - since < time.toMillis();
    }

    UpdateMemory checked(long now) {
        return new UpdateMemory(now, latest, postponedAt, postponed);
    }

    UpdateMemory found(ModVersion version) {
        return new UpdateMemory(checkedAt, version, postponedAt, postponed);
    }

    UpdateMemory postpone(ModVersion version, long now) {
        return new UpdateMemory(checkedAt, latest, now, version);
    }

    static UpdateMemory load(Path file) {
        try {
            JsonObject root = UpdateFile.read(file);
            return new UpdateMemory(UpdateFile.number(root, "checkedAt"), UpdateFile.version(root, "latest"),
                    UpdateFile.number(root, "postponedAt"), UpdateFile.version(root, "postponed"));
        } catch (IOException | JsonParseException unreadable) {
            LOGGER.debug("Could not read {}", file, unreadable);
            return EMPTY;
        }
    }

    void save(Path file) {
        JsonObject root = new JsonObject();
        root.addProperty("checkedAt", checkedAt);
        root.addProperty("latest", UpdateFile.text(latest));
        root.addProperty("postponedAt", postponedAt);
        root.addProperty("postponed", UpdateFile.text(postponed));
        try {
            UpdateFile.write(file, root);
        } catch (IOException failed) {
            LOGGER.debug("Could not write {}", file, failed);
        }
    }
}
