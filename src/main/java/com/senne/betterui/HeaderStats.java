package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.OptionalDouble;
import org.jetbrains.annotations.Nullable;

// A value the server does not provide is empty, or null for the TPS: it gets no pill, rank or health color.
record HeaderStats(String coins, String level, String rankPrefix, @Nullable Double tps) {
    static final HeaderStats EMPTY = new HeaderStats("", "", "");

    HeaderStats(String coins, String level, String rankPrefix) {
        this(coins, level, rankPrefix, null);
    }

    static HeaderStats parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        OptionalDouble level = HubData.number(HubData.section(root, "leveling"), "level");
        OptionalDouble tps = HubData.number(HubData.section(root, "lagwatch"), "tps");
        return new HeaderStats(HubData.string(HubData.section(root, "economy"), "balance"),
                level.isPresent() ? "Lv. " + HubData.amount(level.getAsDouble()) : "",
                rankPrefix(HubData.section(root, "rank")),
                tps.isPresent() ? tps.getAsDouble() : null);
    }

    // HubData.string() would strip the space that separates the rank from the name.
    private static String rankPrefix(JsonObject rank) {
        JsonElement prefix = rank == null ? null : rank.get("prefix");
        return prefix != null && prefix.isJsonPrimitive() ? prefix.getAsString() : "";
    }
}
