package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** What Better-Events tells this player about the running round; a "clear" message has only its phase. */
record EventHudData(String phase, String id, String kind, String title, String icon, String task, String prize,
        long durationMs, long remainingMs, boolean bar, boolean popup, boolean fireworks, int score, int place,
        String prompt, int progress, int goal, List<Target> targets, List<Standing> standings, String result) {
    private static final Set<String> PHASES = Set.of("start", "update", "finish", "clear");
    private static final Set<String> KINDS = Set.of("ranking", "finish", "trivia", "scramble");
    private static final int MAX_TEXT_LENGTH = 256;
    private static final int MAX_TARGETS = 24;
    private static final int MAX_STANDINGS = 3;

    record Target(String item, String name, boolean done) {}

    record Standing(String uuid, String name, int score, String prize) {}

    /** Empty when the message is too large or does not match what this version can draw. */
    static Optional<EventHudData> parse(String json) {
        if (json.length() > Network.MAX_EVENT_HUD_LENGTH) {
            return Optional.empty();
        }
        try {
            JsonObject data = object(JsonParser.parseString(json));
            String phase = oneOf(data, "phase", PHASES);
            if (phase.equals("clear")) {
                return Optional.of(new EventHudData(phase, "", "", "", "", "", "", 0, 0, false, false, false, 0, 0,
                        "", 0, 0, List.of(), List.of(), ""));
            }
            return Optional.of(new EventHudData(phase, text(data, "id"), oneOf(data, "kind", KINDS),
                    text(data, "title"), text(data, "icon"), text(data, "task"), text(data, "prize"),
                    count(data, "durationMs"), count(data, "remainingMs"),
                    flag(data, "bar"), flag(data, "popup"), flag(data, "fireworks"),
                    integer(data, "score"), smallCount(data, "place"), text(data, "prompt"),
                    smallCount(data, "progress"), smallCount(data, "goal"),
                    list(data, "targets", MAX_TARGETS,
                            target -> new Target(text(target, "item"), text(target, "name"), flag(target, "done"))),
                    list(data, "standings", MAX_STANDINGS,
                            standing -> new Standing(text(standing, "uuid"), text(standing, "name"),
                                    integer(standing, "score"), text(standing, "prize"))),
                    text(data, "result")));
        } catch (JsonParseException | IllegalArgumentException | ArithmeticException broken) {
            return Optional.empty();
        }
    }

    private static JsonObject object(JsonElement value) {
        if (value instanceof JsonObject object) {
            return object;
        }
        throw new IllegalArgumentException("Expected a JSON object");
    }

    private static JsonPrimitive primitive(JsonObject data, String key) {
        if (data.get(key) instanceof JsonPrimitive value) {
            return value;
        }
        throw new IllegalArgumentException("Missing value " + key);
    }

    private static String text(JsonObject data, String key) {
        JsonPrimitive value = primitive(data, key);
        if (!value.isString() || value.getAsString().length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("Not a short text: " + key);
        }
        return value.getAsString();
    }

    private static String oneOf(JsonObject data, String key, Set<String> allowed) {
        String value = text(data, key);
        if (!allowed.contains(value)) {
            throw new IllegalArgumentException("Unknown " + key);
        }
        return value;
    }

    private static boolean flag(JsonObject data, String key) {
        JsonPrimitive value = primitive(data, key);
        if (!value.isBoolean()) {
            throw new IllegalArgumentException("Not a flag: " + key);
        }
        return value.getAsBoolean();
    }

    private static JsonPrimitive number(JsonObject data, String key) {
        JsonPrimitive value = primitive(data, key);
        if (!value.isNumber()) {
            throw new IllegalArgumentException("Not a number: " + key);
        }
        return value;
    }

    private static int integer(JsonObject data, String key) {
        return number(data, key).getAsBigDecimal().intValueExact();
    }

    private static int smallCount(JsonObject data, String key) {
        return Math.toIntExact(count(data, key));
    }

    private static long count(JsonObject data, String key) {
        long value = number(data, key).getAsBigDecimal().longValueExact();
        if (value < 0) {
            throw new IllegalArgumentException("Negative value " + key);
        }
        return value;
    }

    private static <T> List<T> list(JsonObject data, String key, int limit, Function<JsonObject, T> entry) {
        if (!(data.get(key) instanceof JsonArray array) || array.size() > limit) {
            throw new IllegalArgumentException("Not a list of at most " + limit + ": " + key);
        }
        List<T> entries = new ArrayList<>(array.size());
        for (JsonElement element : array) {
            entries.add(entry.apply(object(element)));
        }
        return List.copyOf(entries);
    }
}
