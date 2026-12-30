package com.senne.betterui;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.UUID;
import org.slf4j.Logger;

/** Puts the small jar that updates this mod before the game loads in the mods folder, and takes it away again. */
final class UpdateHelper {
    /** Not a name that an older version would take for a release of this mod. */
    static final String FILE = "betterui-updater.jar";
    private static final Logger LOGGER = LogUtils.getLogger();

    private UpdateHelper() {
    }

    static void set(Path mods, boolean wanted) {
        try {
            if (wanted) {
                write(mods, packed());
            } else if (Files.deleteIfExists(mods.resolve(FILE))) {
                LOGGER.info("Removed {}", FILE);
            }
        } catch (IOException refused) {
            // The jar reads the setting itself, so one that has to stay does nothing.
            LOGGER.info("Could not change {}: {}", FILE, refused.toString());
        }
    }

    private static byte[] packed() throws IOException {
        try (InputStream in = UpdateHelper.class.getResourceAsStream("/" + FILE)) {
            if (in == null) {
                throw new IOException("This jar holds no updater");
            }
            return in.readAllBytes();
        }
    }

    static void write(Path mods, byte[] own) throws IOException {
        Path jar = mods.resolve(FILE);
        Path replaced = mods.resolve(UpdateTrial.FOLDER).resolve("updater.old");
        deleteUnused(replaced);
        boolean present = Files.exists(jar);
        if (present && Arrays.equals(Files.readAllBytes(jar), own)) {
            return;
        }
        Path partial = mods.resolve("betterui-update-" + UUID.randomUUID() + ".part");
        try {
            UpdateInstaller.write(partial, own);
            if (present) {
                // This game runs the old one, and Windows can rename a file in use but not replace it.
                Files.createDirectories(replaced.getParent());
                Files.move(jar, replaced, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            try {
                Files.move(partial, jar, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException failed) {
                if (present) {
                    Files.move(replaced, jar, StandardCopyOption.ATOMIC_MOVE);
                }
                throw failed;
            }
        } finally {
            Files.deleteIfExists(partial);
        }
        deleteUnused(replaced);
        LOGGER.info("Better-UI updates itself from the next start on");
    }

    private static void deleteUnused(Path replaced) {
        try {
            Files.deleteIfExists(replaced);
        } catch (IOException inUse) {
            LOGGER.debug("Kept {} until a later start", replaced, inUse);
        }
    }
}
