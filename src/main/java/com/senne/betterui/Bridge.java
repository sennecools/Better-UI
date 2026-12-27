package com.senne.betterui;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/** Collects what every installed sibling mod knows about a player; unavailable integrations have no section. */
final class Bridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    // Snapshots repeat while the screen is open, so each distinct failure is logged only once.
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private Bridge() {
    }

    static JsonObject snapshot(ServerPlayer player) {
        JsonObject snapshot = new JsonObject();
        add(snapshot, "events", EventData::read, player);
        add(snapshot, "leveling", LevelData::read, player);
        add(snapshot, "economy", EconomyData::read, player);
        add(snapshot, "limits", LimitsData::read, player);
        add(snapshot, "rtp", RtpData::read, player);
        add(snapshot, "lagwatch", LagData::read, player);
        add(snapshot, "rank", RankData::read, player);
        add(snapshot, "notices", Notices::read, player);
        addToggle(snapshot, "events", "bossbar", Actions::eventDisplayHidden, player);
        addToggle(snapshot, "lagwatch", "overlay", Actions::overlayOff, player);
        return snapshot;
    }

    private static void add(JsonObject snapshot, String section, Source source, ServerPlayer player) {
        try {
            JsonObject data = source.read(player);
            if (data != null) {
                snapshot.add(section, data);
            }
        } catch (ClassNotFoundException absent) {
            LOGGER.debug("No {} integration: {}", section, absent.getMessage());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            report(section, unavailable);
        }
    }

    static void addToggle(JsonObject snapshot, String section, String key, Actions.State off, ServerPlayer player) {
        JsonObject data = HubData.section(snapshot, section);
        if (data == null) {
            return;
        }
        try {
            data.addProperty(key, !off.test(player));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            report(section + ' ' + key, unavailable);
        }
    }

    private static void report(String integration, Throwable unavailable) {
        if (REPORTED.add(integration + ' ' + unavailable)) {
            LOGGER.warn("Better-UI could not read the {} integration", integration, unavailable);
        }
    }

    @FunctionalInterface
    private interface Source {
        JsonObject read(ServerPlayer player) throws ReflectiveOperationException;
    }
}
