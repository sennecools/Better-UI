package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * An installed version is on trial until the game reached the title screen or a world with it. The state stands in the
 * mods folder, because every game that uses the folder starts the same jar.
 *
 * <p>One start that did not get there brings the previous jar back. The version is tried once more after a day, because
 * the player may have closed the game while it loaded; after a second time only a newer version is installed.
 */
record UpdateTrial(@Nullable ModVersion version, String previous, boolean started,
        @Nullable ModVersion failed, int failures, long failedAt) {
    /** A folder of its own; the loader only takes files that stand in the mods folder itself. */
    static final String FOLDER = "betterui-updater";
    private static final Pattern JAR = Pattern.compile("[^/\\\\:]+\\.jar", Pattern.CASE_INSENSITIVE);
    static final int MAX_FAILURES = 2;
    static final Duration RETRY = Duration.ofDays(1);
    static final UpdateTrial NONE = new UpdateTrial(null, "", false, null, 0, 0);
    private static final Logger LOGGER = LogUtils.getLogger();

    UpdateTrial installed(ModVersion next, String replaced) {
        return new UpdateTrial(next, replaced, false, failed, failures, failedAt);
    }

    UpdateTrial start() {
        return new UpdateTrial(version, previous, true, failed, failures, failedAt);
    }

    UpdateTrial fail(long now) {
        int count = version != null && version.equals(failed) ? failures + 1 : 1;
        return new UpdateTrial(null, "", false, version, count, now);
    }

    /** Ends the trial without a verdict. */
    UpdateTrial ended() {
        return new UpdateTrial(null, "", false, failed, failures, failedAt);
    }

    /** This version reached the title screen, which also clears an earlier failure of it. A newer one still has to start. */
    UpdateTrial passed(ModVersion running) {
        if (version != null && version.isNewerThan(running)) {
            return this;
        }
        return failed != null && failed.isNewerThan(running) ? ended() : NONE;
    }

    /** Whether the updater may install this version now. A moment in the future comes from a clock that was set back. */
    boolean mayInstall(ModVersion next, long now) {
        return !next.equals(failed) || failures < MAX_FAILURES && (now < failedAt || now - failedAt >= RETRY.toMillis());
    }

    static UpdateTrial load(Path mods) throws IOException {
        JsonObject root;
        try {
            root = UpdateFile.read(file(mods));
        } catch (JsonParseException invalid) {
            LOGGER.debug("Forgot the invalid {}", file(mods), invalid);
            return NONE;
        }
        String previous = UpdateFile.text(root, "previous");
        // It becomes a path, so it may not lead out of the folder.
        return new UpdateTrial(UpdateFile.version(root, "trial"), JAR.matcher(previous).matches() ? previous : "",
                UpdateFile.number(root, "started") == 1, UpdateFile.version(root, "failed"), (int) UpdateFile.number(root, "failures"),
                UpdateFile.number(root, "failedAt"));
    }

    void save(Path mods) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("trial", UpdateFile.text(version));
        root.addProperty("previous", previous);
        root.addProperty("started", started ? 1 : 0);
        root.addProperty("failed", UpdateFile.text(failed));
        root.addProperty("failures", failures);
        root.addProperty("failedAt", failedAt);
        UpdateFile.write(file(mods), root);
    }

    private static Path file(Path mods) {
        return mods.resolve(FOLDER).resolve("state.json");
    }

    /** Takes the previous jar out of the sight of the loader. */
    void setPreviousAside(Path mods) throws IOException {
        if (!previous.isEmpty()) {
            Files.move(mods.resolve(previous), kept(mods), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
    }

    /** Puts the previous jar back; false when there is none any more. */
    boolean restorePrevious(Path mods) throws IOException {
        if (previous.isEmpty()) {
            return false;
        }
        if (Files.exists(kept(mods))) {
            Files.move(kept(mods), mods.resolve(previous), StandardCopyOption.ATOMIC_MOVE);
        }
        return Files.isRegularFile(mods.resolve(previous));
    }

    void deletePrevious(Path mods) throws IOException {
        if (!previous.isEmpty()) {
            Files.deleteIfExists(kept(mods));
        }
    }

    private Path kept(Path mods) {
        return mods.resolve(FOLDER).resolve(previous + ".previous");
    }
}
