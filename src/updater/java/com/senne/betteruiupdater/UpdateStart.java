package com.senne.betteruiupdater;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.LongSupplier;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** Decides, before the loader looks in the mods folder, which version of Better-UI this start uses. */
final class UpdateStart {
    static final Duration ANSWER_LIMIT = Duration.ofSeconds(3);
    static final Duration DOWNLOAD_LIMIT = Duration.ofSeconds(20);
    private static final long TICK_MILLIS = 50;
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Path mods;
    private final Path config;
    private final Function<String, @Nullable ArtifactVersion> versions;
    private final GitHubReleases github;
    private final LongSupplier clock;
    private final Screen screen;

    /** What the player sees while the game waits. */
    interface Screen {
        void tick();

        void progress(Release release, int received);
    }

    private static final class TooSlowException extends IOException {
        TooSlowException(Duration limit) {
            super("GitHub took longer than " + limit.toSeconds() + "s");
        }
    }

    private record Installed(Path jar, ModVersion version) {
    }

    UpdateStart(Path mods, Path config, Function<String, @Nullable ArtifactVersion> versions, GitHubReleases github,
            LongSupplier clock, Screen screen) {
        this.mods = mods;
        this.config = config;
        this.versions = versions;
        this.github = github;
        this.clock = clock;
        this.screen = screen;
    }

    /**
     * Never fails, whatever happens. The result is the lock on the folder: another game leaves the jars alone as long as
     * it is open. Null when nothing could be done here.
     */
    @Nullable
    FileChannel run() {
        FileChannel lock = null;
        try {
            if (!Files.isWritable(mods)) {
                return null;
            }
            lock = lock();
            if (lock != null) {
                choose();
            }
        } catch (IOException | RuntimeException failed) {
            LOGGER.info("Better-UI starts without an update: {}", cause(failed));
        }
        return lock;
    }

    private static String cause(Throwable failed) {
        Throwable cause = failed;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.toString();
    }

    @Nullable
    private FileChannel lock() throws IOException {
        Path folder = Files.createDirectories(mods.resolve(UpdateTrial.FOLDER));
        FileChannel channel = FileChannel.open(folder.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (channel.tryLock() != null) {
                return channel;
            }
        } catch (OverlappingFileLockException sameGame) {
            LOGGER.debug("This game already holds the lock", sameGame);
        } catch (IOException unsupported) {
            channel.close();
            throw unsupported;
        }
        channel.close();
        LOGGER.info("Another game uses this mods folder, so Better-UI is not updated now");
        return null;
    }

    private void choose() throws IOException {
        Installed newest = newest();
        if (newest == null) {
            return;
        }
        UpdateTrial trial = UpdateTrial.load(mods);
        if (trial.version() != null) {
            if (!trial.version().equals(newest.version())) {
                // The player put another jar in the folder, or the install stopped halfway. An older jar means that it did not work.
                boolean downgraded = trial.started() && trial.version().isNewerThan(newest.version());
                trial = downgraded ? trial.fail(clock.getAsLong()) : trial.ended();
                trial.save(mods);
                UpdateTrial.deleteKept(mods);
            } else if (!trial.started()) {
                begin(trial);
                return;
            } else if (goBack(trial, newest.jar())) {
                return;
            } else {
                trial = trial.ended();
                trial.save(mods);
            }
        }
        if (!wanted()) {
            return;
        }
        if (trial.isPaused(clock.getAsLong())) {
            LOGGER.info("Better-UI does not look for an update at the start today, because the last time took too long");
            return;
        }
        try {
            update(newest, trial);
        } catch (TooSlowException slow) {
            pause();
            throw slow;
        } catch (UpdateInstaller.UnsupportedGameException unsupported) {
            // The other mods are not known here, so the game itself has to look at this one.
            if (unsupported.missing) {
                pause();
            }
            throw unsupported;
        }
    }

    private void pause() throws IOException {
        UpdateTrial.load(mods).pause(clock.getAsLong()).save(mods);
    }

    private void begin(UpdateTrial trial) throws IOException {
        trial.start().save(mods);
        LOGGER.info("Starting Better-UI {} for the first time", trial.version());
        try {
            trial.setPreviousAside(mods);
        } catch (IOException kept) {
            // The loader starts the newest of the two, so the previous jar may stay where it is.
            LOGGER.debug("Kept {} in the mods folder", trial.previous(), kept);
        }
    }

    // The previous jar returns before the other goes, so the folder is never without one.
    private boolean goBack(UpdateTrial trial, Path jar) throws IOException {
        if (!trial.restorePrevious(mods)) {
            LOGGER.info("Better-UI {} did not reach the title screen, but {} is gone", trial.version(), trial.previous());
            return false;
        }
        Files.delete(jar);
        trial.fail(clock.getAsLong()).save(mods);
        LOGGER.info("Better-UI {} did not reach the title screen, so {} is back", trial.version(), trial.previous());
        return true;
    }

    private void update(Installed current, UpdateTrial trial) throws IOException {
        UpdateInstaller installer = UpdateInstaller.of(mods, current.jar(), current.version(), versions);
        if (installer == null) {
            return;
        }
        Release release = await(github::latest, ANSWER_LIMIT);
        if (!release.version().isNewerThan(current.version()) || !trial.mayInstall(release.version(), installer.neoForge(), clock.getAsLong())) {
            LOGGER.info("Better-UI {} stays, the newest release is {}", current.version(), release.version());
            return;
        }
        byte[] file = await(() -> github.download(release, received -> screen.progress(release, received)), DOWNLOAD_LIMIT);
        installer.install(release, file);
        begin(UpdateTrial.load(mods));
    }

    // Only reads from the network, so work that takes too long can be left alone without any harm.
    private <T> T await(Callable<T> work, Duration limit) throws IOException {
        FutureTask<T> task = new FutureTask<>(work);
        Thread.ofPlatform().daemon().name("betterui-updater").start(task);
        long end = System.nanoTime() + limit.toNanos();
        try {
            while (System.nanoTime() < end) {
                try {
                    return task.get(TICK_MILLIS, TimeUnit.MILLISECONDS);
                } catch (TimeoutException busy) {
                    screen.tick();
                }
            }
            throw new TooSlowException(limit);
        } catch (ExecutionException failed) {
            throw new IOException(failed.getCause().getMessage(), failed.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", interrupted);
        } finally {
            task.cancel(true);
        }
    }

    /** The jar that the loader would start; null when there is none, or when it is not a release. */
    @Nullable
    private Installed newest() throws IOException {
        Installed newest = null;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(mods)) {
            for (Path file : files) {
                if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar") || !Files.isRegularFile(file)) {
                    continue;
                }
                ModJar mod;
                try {
                    mod = ModJar.read(file);
                } catch (IOException | RuntimeException otherMod) {
                    continue;
                }
                if (!mod.id().equals(UpdateInstaller.MOD)) {
                    continue;
                }
                ModVersion version = ModVersion.parse(mod.version());
                if (version == null) {
                    return null;
                }
                if (newest == null || version.isNewerThan(newest.version())) {
                    newest = new Installed(file, version);
                }
            }
        } catch (DirectoryIteratorException unreadable) {
            throw unreadable.getCause();
        }
        return newest;
    }

    // The mod removes this jar when the player turns updates off, but Windows can refuse that while the game runs.
    private boolean wanted() throws IOException {
        JsonObject settings = UpdateFile.read(config);
        return on(settings.get("updateCheck")) && on(settings.get("autoUpdate"));
    }

    private static boolean on(@Nullable JsonElement setting) {
        return setting == null || setting instanceof JsonPrimitive value && value.isBoolean() && value.getAsBoolean();
    }
}
