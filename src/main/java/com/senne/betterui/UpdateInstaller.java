package com.senne.betterui;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** Puts a new version next to the running jar in the mods folder; the loader starts the newest of the two. */
final class UpdateInstaller {
    static final String MOD = "betterui";
    // The loader only reads files that end in .jar. Every download has its own name, because two games can share the folder.
    private static final Pattern PARTIAL = Pattern.compile("betterui-update-[0-9a-f-]{36}\\.part");
    // Spares the other mods from being opened, and leaves a jar alone that the player gave another name.
    private static final Pattern RELEASED = Pattern.compile("betterui-neoforge-1\\.21\\.1-[0-9.]+\\.jar");
    private static final Duration ABANDONED = Duration.ofDays(1);
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Path mods;
    private final Path running;
    private final ModVersion version;
    private final Function<String, @Nullable ArtifactVersion> installed;

    /** The release needs another version of NeoForge or Minecraft, so the game would not start with it. */
    static final class UnsupportedGameException extends IOException {
        /** The release also needs a mod that is not known here. */
        final boolean missing;

        UnsupportedGameException(boolean missing) {
            super(missing ? "The release needs another mod" : "The release does not run with this version of the game");
            this.missing = missing;
        }
    }

    private UpdateInstaller(Path mods, Path running, ModVersion version, Function<String, @Nullable ArtifactVersion> installed) {
        this.mods = mods;
        this.running = running;
        this.version = version;
        this.installed = installed;
    }

    /** Null when the running mod is not a jar in a mods folder that the game can write to. */
    @Nullable
    static UpdateInstaller of(Path mods, Path running, ModVersion version, Function<String, @Nullable ArtifactVersion> installed) {
        try {
            boolean ownJar = running.getFileSystem() == FileSystems.getDefault() && Files.isRegularFile(running)
                    && running.getParent() != null && Files.isSameFile(running.getParent(), mods);
            return ownJar && Files.isWritable(mods) ? new UpdateInstaller(mods, running, version, installed) : null;
        } catch (IOException unreadable) {
            LOGGER.debug("Could not look at the mods folder {}", mods, unreadable);
            return null;
        }
    }

    void install(Release release, byte[] file) throws IOException {
        Path partial = mods.resolve("betterui-update-" + UUID.randomUUID() + ".part");
        Path target = mods.resolve(release.fileName());
        try {
            write(partial, file);
            check(partial, release);
            if (Files.exists(target) && Files.isSameFile(target, running)) {
                throw new IOException("The running jar already has the name " + release.fileName());
            }
            // Before the jar itself, so that no start with it goes unnoticed.
            UpdateTrial.load(mods).installed(release.version(), running.getFileName().toString()).save(mods);
            Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (UnsupportedGameException unsupported) {
            if (!unsupported.missing) {
                UpdateTrial.load(mods).refuse(release.version(), neoForge()).save(mods);
            }
            throw unsupported;
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    /** Puts the whole file on the disk before it gets its name. One flush, because SYNC does that for every 8 KB. */
    static void write(Path file, byte[] bytes) throws IOException {
        try (FileChannel out = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            ByteBuffer left = ByteBuffer.wrap(bytes);
            while (left.hasRemaining()) {
                out.write(left);
            }
            out.force(true);
        }
    }

    private void check(Path jar, Release release) throws IOException {
        if (!release.version().isNewerThan(version)) {
            throw new IOException("Version " + release.version() + " is not newer than " + version);
        }
        if (!sha256(Files.readAllBytes(jar)).equals(release.sha256())) {
            throw new IOException("The checksum of the download is wrong");
        }
        ModJar mod = ModJar.read(jar);
        if (!mod.id().equals(MOD) || !mod.version().equals(release.version().toString())) {
            throw new IOException("The download holds " + mod.id() + " " + mod.version() + " instead of " + release.version());
        }
        if (!mod.runsWith(installed)) {
            throw new UnsupportedGameException(mod.requirements().stream().anyMatch(needed -> installed.apply(needed.id()) == null));
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** The game reached the title screen or a world with this version, so the previous one is no longer needed. */
    void pass() throws IOException {
        UpdateTrial trial = UpdateTrial.load(mods);
        UpdateTrial passed = trial.passed(version);
        if (!passed.equals(trial)) {
            passed.save(mods);
        }
        // Only after the verdict is safe, and a file that cannot go never changes that verdict.
        if (passed.version() == null) {
            UpdateTrial.deleteKept(mods);
        }
        deleteOlder();
    }

    /** False for a version that did not start here, or that needs another NeoForge. */
    boolean mayOffer(ModVersion release) throws IOException {
        return UpdateTrial.load(mods).mayOffer(release, neoForge());
    }

    String neoForge() {
        ArtifactVersion found = installed.apply("neoforge");
        return found == null ? "" : found.toString();
    }

    /** Deletes older jars of this mod and downloads that never finished, but never the running jar; what stays does no harm. */
    void deleteOlder() {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(mods, "betterui-*")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (RELEASED.matcher(name).matches()) {
                    deleteIfOlder(file);
                } else if (PARTIAL.matcher(name).matches()) {
                    deleteIfAbandoned(file);
                }
            }
        } catch (IOException | DirectoryIteratorException unreadable) {
            LOGGER.debug("Could not look for older jars in {}", mods, unreadable);
        }
    }

    private static void deleteIfAbandoned(Path partial) {
        try {
            if (Files.isRegularFile(partial)
                    && Files.getLastModifiedTime(partial).toInstant().isBefore(Instant.now().minus(ABANDONED))) {
                Files.delete(partial);
            }
        } catch (IOException kept) {
            LOGGER.debug("Kept {}", partial, kept);
        }
    }

    private void deleteIfOlder(Path jar) {
        try {
            if (!Files.isRegularFile(jar) || Files.isSameFile(jar, running)) {
                return;
            }
            ModJar mod = ModJar.read(jar);
            ModVersion found = ModVersion.parse(mod.version());
            if (mod.id().equals(MOD) && found != null && version.isNewerThan(found)) {
                Files.delete(jar);
                LOGGER.info("Deleted the older {}", jar.getFileName());
            }
        } catch (IOException kept) {
            LOGGER.debug("Kept {}", jar, kept);
        }
    }
}
