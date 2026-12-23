package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.GameProfileCache;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads a player's live SimpleEconomy balance and the richest accounts. */
final class EconomyData {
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
        return economy;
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
