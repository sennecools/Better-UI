package com.senne.betterui;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** What the update check keeps between two starts: the last answer, and which version may wait. */
record UpdateMemory(long checkedAt, @Nullable ModVersion latest, long postponedAt, @Nullable ModVersion postponed) {
    static final Duration CHECK_EVERY = Duration.ofHours(6);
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
            if (Files.exists(file) && JsonParser.parseString(Files.readString(file)) instanceof JsonObject root) {
                return new UpdateMemory(time(root, "checkedAt"), version(root, "latest"),
                        time(root, "postponedAt"), version(root, "postponed"));
            }
        } catch (IOException | JsonParseException | NumberFormatException unreadable) {
            LOGGER.debug("Could not read {}", file, unreadable);
        }
        return EMPTY;
    }

    void save(Path file) {
        JsonObject root = new JsonObject();
        root.addProperty("checkedAt", checkedAt);
        root.addProperty("latest", latest == null ? "" : latest.toString());
        root.addProperty("postponedAt", postponedAt);
        root.addProperty("postponed", postponed == null ? "" : postponed.toString());
        try {
            Files.createDirectories(file.getParent());
            Path partial = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(partial, new Gson().toJson(root));
            Files.move(partial, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failed) {
            LOGGER.debug("Could not write {}", file, failed);
        }
    }

    private static long time(JsonObject root, String key) {
        return root.get(key) instanceof JsonPrimitive value && value.isNumber() ? value.getAsLong() : 0;
    }

    @Nullable
    private static ModVersion version(JsonObject root, String key) {
        return root.get(key) instanceof JsonPrimitive value ? ModVersion.parse(value.getAsString()) : null;
    }
}
