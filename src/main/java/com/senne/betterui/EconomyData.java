package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.GameProfileCache;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Reads a player's live SimpleEconomy balance, the richest accounts and the daily reward. */
final class EconomyData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    private static final String DAILY_BRIDGE = "com.simpleeconomy.command.DailyRewardBridge";
    private static final int TOP_SIZE = 5;
    private static final int SHORT_ID = 8;

    private EconomyData() {
    }

    static JsonObject read(ServerPlayer p) throws ReflectiveOperationException {
        Class<?> apiType = Class.forName("com.simpleeconomy.api.SimpleEconomyAPI");
        Object api = ((Optional<?>) apiType.getMethod("getIfAvailable").invoke(null))
                .orElseThrow(() -> new ReflectiveOperationException("SimpleEconomy is not running"));
        Method format = apiType.getMethod("format", long.class);

        JsonObject economy = new JsonObject();
        Object balance = apiType.getMethod("getBalance", UUID.class).invoke(api, p.getUUID());
        economy.addProperty("balance", (String) format.invoke(api, balance));

        Class<?> snapshotType = Class.forName("com.simpleeconomy.api.AccountSnapshot");
        Method accountId = snapshotType.getMethod("accountId");
        Method lastKnownName = snapshotType.getMethod("lastKnownName");
        Method accountBalance = snapshotType.getMethod("balance");
        // The ranking is not in the frozen API, only on the service behind it.
        Object cache = api.getClass().getMethod("cache").invoke(api);
        JsonArray top = new JsonArray();
        for (Object account : (List<?>) cache.getClass().getMethod("top", int.class).invoke(cache, TOP_SIZE)) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", name(p.getServer(), (UUID) accountId.invoke(account),
                    (Optional<?>) lastKnownName.invoke(account)));
            entry.addProperty("value", (String) format.invoke(api, accountBalance.invoke(account)));
            top.add(entry);
        }
        economy.add("top", top);
        addDaily(economy, DAILY_BRIDGE, p);
        return economy;
    }

    /** Adds the daily reward as a whole or not at all; the other economy fields never depend on it. */
    static void addDaily(JsonObject economy, String bridge, ServerPlayer player) {
        try {
            Map<?, ?> status = (Map<?, ?>) Class.forName(bridge).getMethod("status", ServerPlayer.class).invoke(null, player);
            if (!status.isEmpty()) {
                economy.add("daily", daily(status));
            }
        } catch (ClassNotFoundException older) {
            LOGGER.debug("This SimpleEconomy does not share the daily reward: {}", older.getMessage());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            if (REPORTED.add(unavailable.toString())) {
                LOGGER.warn("Better-UI could not read the daily reward of SimpleEconomy", unavailable);
            }
        }
    }

    private static JsonObject daily(Map<?, ?> status) {
        JsonObject daily = new JsonObject();
        daily.addProperty("claimed", value(status, "claimed", Boolean.class));
        daily.addProperty("currentStreak", atLeast(status, "currentStreak", 0));
        daily.addProperty("day", atLeast(status, "day", 1));
        int cycleLength = atLeast(status, "cycleLength", 1);
        int cycleDay = atLeast(status, "cycleDay", 1);
        if (cycleDay > cycleLength) {
            throw invalid("cycleDay");
        }
        daily.addProperty("cycleDay", cycleDay);
        daily.addProperty("cycleLength", cycleLength);
        daily.addProperty("reward", text(status, "reward"));
        if (status.containsKey("bonus")) {
            daily.addProperty("bonus", text(status, "bonus"));
        }
        daily.addProperty("zone", text(status, "zone"));
        daily.addProperty("nextResetAt", time(status, "nextResetAt"));
        daily.addProperty("nextClaimAt", time(status, "nextClaimAt"));
        daily.addProperty("resetOnMissedDay", value(status, "resetOnMissedDay", Boolean.class));
        daily.addProperty("effectiveGrace", atLeast(status, "effectiveGrace", 0));
        daily.addProperty("usesGrace", value(status, "usesGrace", Boolean.class));
        if (status.containsKey("payoutMayBeBlocked")) {
            daily.addProperty("payoutMayBeBlocked", value(status, "payoutMayBeBlocked", Boolean.class));
        }
        return daily;
    }

    private static int atLeast(Map<?, ?> status, String key, int least) {
        int value = value(status, key, Integer.class);
        if (value < least) {
            throw invalid(key);
        }
        return value;
    }

    private static long time(Map<?, ?> status, String key) {
        long value = value(status, key, Long.class);
        if (value <= 0) {
            throw invalid(key);
        }
        return value;
    }

    private static String text(Map<?, ?> status, String key) {
        String value = value(status, key, String.class);
        if (value.isBlank()) {
            throw invalid(key);
        }
        return value;
    }

    private static <T> T value(Map<?, ?> status, String key, Class<T> type) {
        Object value = status.get(key);
        if (!type.isInstance(value)) {
            throw invalid(key);
        }
        return type.cast(value);
    }

    private static IllegalArgumentException invalid(String key) {
        return new IllegalArgumentException("Missing or invalid daily reward value " + key);
    }

    private static String name(MinecraftServer server, UUID id, Optional<?> lastKnownName) {
        ServerPlayer online = server.getPlayerList().getPlayer(id);
        if (online != null) {
            return online.getScoreboardName();
        }
        if (lastKnownName.isPresent()) {
            return (String) lastKnownName.get();
        }
        GameProfileCache profiles = server.getProfileCache();
        Optional<GameProfile> known = profiles == null ? Optional.empty() : profiles.get(id);
        return known.map(GameProfile::getName).orElseGet(() -> id.toString().substring(0, SHORT_ID));
    }
}
