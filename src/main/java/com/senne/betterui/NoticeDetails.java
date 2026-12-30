package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The optional values of a notice; an older server sends none: numbers are then -1, texts null and lists empty. */
record NoticeDetails(int day, int cycle, @Nullable String tomorrow, boolean bonus, @Nullable String buyer, long quantity,
        long stock, long delivered, long total, List<String> items, int itemLines, long expiresAt, long createdAt,
        long sentAt, @Nullable String game, @Nullable String stake) {
    private static final int MAX_ITEMS = 7;

    static final NoticeDetails NONE = read(new JsonObject());

    static NoticeDetails read(JsonObject data) {
        return new NoticeDetails(count(data, "day"), count(data, "cycle"), string(data, "tomorrow"), flag(data, "bonus"),
                string(data, "buyer"), number(data, "quantity"), number(data, "stock"), number(data, "delivered"),
                number(data, "total"), items(data), count(data, "itemLines"), number(data, "expiresAt"),
                number(data, "createdAt"), number(data, "sentAt"), string(data, "game"), string(data, "stake"));
    }

    NoticeDetails withSentAt(long time) {
        return new NoticeDetails(day, cycle, tomorrow, bonus, buyer, quantity, stock, delivered, total, items, itemLines,
                expiresAt, createdAt, time, game, stake);
    }

    @Nullable
    static String string(JsonObject data, String name) {
        JsonElement value = data.get(name);
        if (value == null || !value.isJsonPrimitive()) {
            return null;
        }
        String text = value.getAsString().strip();
        return text.isEmpty() ? null : text;
    }

    private static long number(JsonObject data, String name) {
        return data.get(name) instanceof JsonPrimitive value && value.isNumber() && value.getAsLong() >= 0
                ? value.getAsLong() : -1;
    }

    private static int count(JsonObject data, String name) {
        long value = number(data, name);
        return value > Integer.MAX_VALUE ? -1 : (int) value;
    }

    private static boolean flag(JsonObject data, String name) {
        return data.get(name) instanceof JsonPrimitive value && value.isBoolean() && value.getAsBoolean();
    }

    private static List<String> items(JsonObject data) {
        List<String> items = new ArrayList<>();
        if (data.get("items") instanceof JsonArray array) {
            for (JsonElement value : array) {
                if (items.size() < MAX_ITEMS && value.isJsonPrimitive()) {
                    items.add(value.getAsString());
                }
            }
        }
        return List.copyOf(items);
    }
}
