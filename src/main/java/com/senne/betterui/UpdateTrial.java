package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * An installed version is on trial until the game got past loading with it. The state stands in the
 * mods folder, because every game that uses the folder starts the same jar.
 *
 * <p>One start that did not get there brings the previous jar back. The version is tried once more after a day, because
 * the player may have closed the game while it loaded; after a second time only a newer version is installed.
 */
record UpdateTrial(@Nullable ModVersion version, String previous, boolean started,
        @Nullable ModVersion failed, int failures, long failedAt,
        @Nullable ModVersion unsupported, String neoForge, long pausedAt) {
    /** A folder of its own; the loader only takes files that stand in the mods folder itself. */
    static final String FOLDER = "betterui-updater";
    static final int MAX_FAILURES = 2;
    static final Duration RETRY = Duration.ofDays(1);
    static final UpdateTrial NONE = new UpdateTrial(null, "", false, null, 0, 0, null, "", 0);
    private static final Pattern JAR = Pattern.compile("[^/\\\\:]+\\.jar", Pattern.CASE_INSENSITIVE);
    private static final String KEPT = ".previous";
    private static final Logger LOGGER = LogUtils.getLogger();

    private UpdateTrial trial(@Nullable ModVersion next, String replaced, boolean begun) {
        return new UpdateTrial(next, replaced, begun, failed, failures, failedAt, unsupported, neoForge, pausedAt);
    }

    private UpdateTrial failure(@Nullable ModVersion broken, int count, long time) {
        return new UpdateTrial(version, previous, started, broken, count, time, unsupported, neoForge, pausedAt);
    }

    UpdateTrial installed(ModVersion next, String replaced) {
        return trial(next, replaced, false);
    }

    UpdateTrial start() {
        return trial(version, previous, true);
    }

    UpdateTrial fail(long now) {
        int count = version != null && version.equals(failed) ? failures + 1 : 1;
        return failure(version, count, now).ended();
    }

    /** Ends the trial without a verdict. */
    UpdateTrial ended() {
        return trial(null, "", false);
    }

    /** This version reached the title screen, which also clears an earlier failure of it. A newer one still has to start. */
    UpdateTrial passed(ModVersion running) {
        if (version != null && version.isNewerThan(running)) {
            return this;
        }
        return failed != null && failed.isNewerThan(running) ? ended() : failure(null, 0, 0).ended();
    }

    /** This release does not run with this version of NeoForge, so there is no use in downloading it again. */
    UpdateTrial refuse(ModVersion release, String installedNeoForge) {
        return new UpdateTrial(version, previous, started, failed, failures, failedAt, release, installedNeoForge, pausedAt);
    }

    /** The start had to wait too long, so the next ones do not try it for a day. */
    UpdateTrial pause(long now) {
        return new UpdateTrial(version, previous, started, failed, failures, failedAt, unsupported, neoForge, now);
    }

    boolean isPaused(long now) {
        return within(pausedAt, now);
    }

    boolean isUnsupported(ModVersion release, String installedNeoForge) {
        return release.equals(unsupported) && installedNeoForge.equals(neoForge);
    }

    /** Whether the updater may install this version now. */
    boolean mayInstall(ModVersion next, String installedNeoForge, long now) {
        return !isUnsupported(next, installedNeoForge) && (!next.equals(failed) || failures < MAX_FAILURES && !within(failedAt, now));
    }

    /** Whether the game may tell the player about this version. */
    boolean mayOffer(ModVersion next, String installedNeoForge) {
        return !isUnsupported(next, installedNeoForge) && !next.equals(failed);
    }

    // A moment in the future comes from a clock that was set back, so it does not count.
    private static boolean within(long since, long now) {
        return now >= since && now - since < RETRY.toMillis();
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
                UpdateFile.number(root, "failedAt"), UpdateFile.version(root, "unsupported"), UpdateFile.text(root, "neoForge"),
                UpdateFile.number(root, "pausedAt"));
    }

    void save(Path mods) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("trial", UpdateFile.text(version));
        root.addProperty("previous", previous);
        root.addProperty("started", started ? 1 : 0);
        root.addProperty("failed", UpdateFile.text(failed));
        root.addProperty("failures", failures);
        root.addProperty("failedAt", failedAt);
        root.addProperty("unsupported", UpdateFile.text(unsupported));
        root.addProperty("neoForge", neoForge);
        root.addProperty("pausedAt", pausedAt);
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

    /** Deletes the jars that no trial needs any more. One that is in use stays until a later start. */
    static void deleteKept(Path mods) {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(mods.resolve(FOLDER), "*" + KEPT)) {
            for (Path file : files) {
                try {
                    Files.delete(file);
                } catch (IOException inUse) {
                    LOGGER.debug("Kept {}", file, inUse);
                }
            }
        } catch (IOException | DirectoryIteratorException unreadable) {
            LOGGER.debug("Could not look for kept jars in {}", mods, unreadable);
        }
    }

    private Path kept(Path mods) {
        return mods.resolve(FOLDER).resolve(previous + KEPT);
    }
}
