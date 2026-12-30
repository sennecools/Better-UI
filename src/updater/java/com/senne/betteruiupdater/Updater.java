package com.senne.betteruiupdater;

import com.mojang.logging.LogUtils;
import java.nio.channels.FileChannel;
import java.util.Map;
import java.util.function.Function;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.ImmediateWindowHandler;
import net.neoforged.fml.loading.VersionInfo;
import net.neoforged.fml.loading.progress.ProgressMeter;
import net.neoforged.fml.loading.progress.StartupNotificationManager;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** Runs before the loader looks in the mods folder, so that a new version is used by this very start. It finds no mods itself. */
public final class Updater implements IModFileCandidateLocator {
    private static final Logger LOGGER = LogUtils.getLogger();
    // Open until the game ends, which also ends the lock when the game crashes.
    @Nullable
    private static FileChannel lock;

    @Override
    public int getPriority() {
        return HIGHEST_SYSTEM_PRIORITY + 1;
    }

    @Override
    public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        if (FMLLoader.getDist() != Dist.CLIENT) {
            return;
        }
        LoadingScreen screen = new LoadingScreen();
        try {
            VersionInfo game = FMLLoader.versionInfo();
            Map<String, ArtifactVersion> versions = Map.of("neoforge", new DefaultArtifactVersion(game.neoForgeVersion()),
                    "minecraft", new DefaultArtifactVersion(game.mcVersion()));
            Function<String, @Nullable ArtifactVersion> installed = versions::get;
            lock = new UpdateStart(FMLPaths.MODSDIR.get(), FMLPaths.CONFIGDIR.get().resolve("betterui-client.json"), installed,
                    new GitHubReleases(), System::currentTimeMillis, screen).run();
        } catch (RuntimeException | LinkageError failed) {
            LOGGER.warn("The updater of Better-UI does not work with this version of NeoForge", failed);
        } finally {
            screen.close();
        }
    }

    @Override
    public String toString() {
        return "{Better-UI updater}";
    }

    private static final class LoadingScreen implements UpdateStart.Screen {
        @Nullable
        private volatile ProgressMeter bar;

        @Override
        public void tick() {
            ImmediateWindowHandler.renderTick();
        }

        @Override
        public void progress(Release release, int received) {
            ProgressMeter shown = bar;
            if (shown == null) {
                shown = StartupNotificationManager.addProgressBar("Updating Better-UI to " + release.version(), release.size());
                bar = shown;
            }
            shown.setAbsolute(Math.min(received, release.size()));
        }

        void close() {
            ProgressMeter shown = bar;
            if (shown != null) {
                shown.complete();
            }
        }
    }
}
