package com.senne.betterui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.OptionalDouble;
import org.jetbrains.annotations.Nullable;

// A value the server does not provide is empty, or null for the TPS and the trail setting.
record HeaderStats(String coins, String level, String rankPrefix, @Nullable Double tps, String trailParticle,
                   @Nullable Boolean trailsEnabled) {
    static final HeaderStats EMPTY = new HeaderStats("", "", "");

    HeaderStats(String coins, String level, String rankPrefix) {
        this(coins, level, rankPrefix, null);
    }

    HeaderStats(String coins, String level, String rankPrefix, @Nullable Double tps) {
        this(coins, level, rankPrefix, tps, "", null);
    }

    static HeaderStats parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonObject leveling = HubData.section(root, "leveling");
        OptionalDouble level = HubData.number(leveling, "level");
        OptionalDouble tps = HubData.number(HubData.section(root, "lagwatch"), "tps");
        return new HeaderStats(HubData.string(HubData.section(root, "economy"), "balance"),
                level.isPresent() ? "Lv. " + HubData.amount(level.getAsDouble()) : "",
                rankPrefix(HubData.section(root, "rank")),
                tps.isPresent() ? tps.getAsDouble() : null,
                HubData.string(leveling, "trailParticle"),
                flag(leveling, "trailsEnabled"));
    }

    @Nullable
    private static Boolean flag(@Nullable JsonObject parent, String key) {
        JsonElement value = parent == null ? null : parent.get(key);
        return value instanceof JsonPrimitive primitive && primitive.isBoolean() ? primitive.getAsBoolean() : null;
    }

    // HubData.string() would strip the space that separates the rank from the name.
    private static String rankPrefix(JsonObject rank) {
        JsonElement prefix = rank == null ? null : rank.get("prefix");
        return prefix != null && prefix.isJsonPrimitive() ? prefix.getAsString() : "";
    }
}
