package com.senne.betterui;

import com.google.gson.JsonObject;
import net.minecraft.server.level.ServerPlayer;

/** Reads a player's raw rank prefix from LuckPerms' cached metadata; never loads from its storage. */
final class RankData {
    private RankData() {
    }

    static JsonObject read(ServerPlayer p) throws ReflectiveOperationException {
        Object api = Class.forName("net.luckperms.api.LuckPermsProvider").getMethod("get").invoke(null);
        Object adapter = Class.forName("net.luckperms.api.LuckPerms").getMethod("getPlayerAdapter", Class.class)
                .invoke(api, ServerPlayer.class);
        Object metaData = Class.forName("net.luckperms.api.platform.PlayerAdapter")
                .getMethod("getMetaData", Object.class).invoke(adapter, p);
        String prefix = (String) Class.forName("net.luckperms.api.cacheddata.CachedMetaData").getMethod("getPrefix")
                .invoke(metaData);
        if (prefix == null) {
            return null;
        }
        JsonObject rank = new JsonObject();
        rank.addProperty("prefix", prefix);
        return rank;
    }
}
