package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventHudDataTest {
    private static final List<String> KEYS = List.of("phase", "id", "kind", "title", "icon", "task", "prize",
            "durationMs", "remainingMs", "bar", "popup", "fireworks", "score", "place", "prompt", "progress", "goal",
            "targets", "standings", "result");

    private static JsonObject target(String item, String name, boolean done) {
        JsonObject target = new JsonObject();
        target.addProperty("item", item);
        target.addProperty("name", name);
        target.addProperty("done", done);
        return target;
    }

    private static JsonObject standing(String uuid, String name, int score, String prize) {
        JsonObject standing = new JsonObject();
        standing.addProperty("uuid", uuid);
        standing.addProperty("name", name);
        standing.addProperty("score", score);
        standing.addProperty("prize", prize);
        return standing;
    }

    private static JsonArray array(JsonObject... values) {
        JsonArray array = new JsonArray();
        for (JsonObject value : values) array.add(value);
        return array;
    }

    private static JsonObject payload() {
        JsonObject json = new JsonObject();
        json.addProperty("phase", "update");
        json.addProperty("id", "fishing_derby-1798660800000");
        json.addProperty("kind", "ranking");
        json.addProperty("title", "Fishing Derby");
        json.addProperty("icon", "minecraft:fishing_rod");
        json.addProperty("task", "Catch fish");
        json.addProperty("prize", "500 coins");
        json.addProperty("durationMs", 300000L);
        json.addProperty("remainingMs", 123456L);
        json.addProperty("bar", true);
        json.addProperty("popup", false);
        json.addProperty("fireworks", true);
        json.addProperty("score", 15);
        json.addProperty("place", 2);
        json.addProperty("prompt", "");
        json.addProperty("progress", 1);
        json.addProperty("goal", 6);
        json.add("targets", array(target("minecraft:cake", "Cake", true), target("", "Missing", false)));
        json.add("standings", array(standing("00000000-0000-0000-0000-000000000001", "Alex", 20, "500 coins"),
                standing("00000000-0000-0000-0000-000000000002", "Sam", 15, "250 coins")));
        json.addProperty("result", "");
        return json;
    }

    private static boolean accepts(JsonObject json) {
        return EventHudData.parse(json.toString()).isPresent();
    }

    private static List<String> names(Class<?> record) {
        return Arrays.stream(record.getRecordComponents()).map(RecordComponent::getName).toList();
    }

    @Test
    void recordsMatchTheWireKeys() {
        assertEquals(KEYS, names(EventHudData.class));
        assertEquals(List.of("item", "name", "done"), names(EventHudData.Target.class));
        assertEquals(List.of("uuid", "name", "score", "prize"), names(EventHudData.Standing.class));
    }

    @Test
    void readsEveryField() {
        EventHudData data = EventHudData.parse(payload().toString()).orElseThrow();
        assertEquals("update", data.phase());
        assertEquals("fishing_derby-1798660800000", data.id());
        assertEquals("ranking", data.kind());
        assertEquals("Fishing Derby", data.title());
        assertEquals("minecraft:fishing_rod", data.icon());
        assertEquals("Catch fish", data.task());
        assertEquals("500 coins", data.prize());
        assertEquals(300000L, data.durationMs());
        assertEquals(123456L, data.remainingMs());
        assertTrue(data.bar());
        assertFalse(data.popup());
        assertTrue(data.fireworks());
        assertEquals(15, data.score());
        assertEquals(2, data.place());
        assertEquals("", data.prompt());
        assertEquals(1, data.progress());
        assertEquals(6, data.goal());
        assertEquals(List.of(new EventHudData.Target("minecraft:cake", "Cake", true),
                new EventHudData.Target("", "Missing", false)), data.targets());
        assertEquals(new EventHudData.Standing("00000000-0000-0000-0000-000000000001", "Alex", 20, "500 coins"),
                data.standings().get(0));
        assertEquals("Sam", data.standings().get(1).name());
        assertEquals("", data.result());
    }

    @ParameterizedTest
    @ValueSource(strings = {"start", "update", "finish"})
    void acceptsEveryShownPhase(String phase) {
        JsonObject json = payload();
        json.addProperty("phase", phase);
        assertEquals(phase, EventHudData.parse(json.toString()).orElseThrow().phase());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ranking", "finish", "trivia", "scramble"})
    void acceptsEveryKind(String kind) {
        JsonObject json = payload();
        json.addProperty("kind", kind);
        assertEquals(kind, EventHudData.parse(json.toString()).orElseThrow().kind());
    }

    @Test
    void clearNeedsOnlyThePhase() {
        assertEquals("clear", EventHudData.parse("{\"phase\":\"clear\"}").orElseThrow().phase());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "7", "\"clear\"", "{", "{}", "{\"phase\":null}", "{\"phase\":\"pause\"}"})
    void rejectsWhatIsNoPayload(String json) {
        assertTrue(EventHudData.parse(json).isEmpty());
    }

    @Test
    void rejectsUnknownKind() {
        JsonObject json = payload();
        json.addProperty("kind", "race");
        assertFalse(accepts(json));
    }

    @Test
    void requiresEveryFieldOutsideClear() {
        for (String key : KEYS) {
            JsonObject missing = payload();
            missing.remove(key);
            assertFalse(accepts(missing), "missing " + key);
            JsonObject empty = payload();
            empty.add(key, JsonNull.INSTANCE);
            assertFalse(accepts(empty), "null " + key);
        }
    }

    @Test
    void requiresEveryNestedField() {
        for (String list : List.of("targets", "standings")) {
            for (String key : payload().getAsJsonArray(list).get(0).getAsJsonObject().keySet()) {
                JsonObject missing = payload();
                missing.getAsJsonArray(list).get(0).getAsJsonObject().remove(key);
                assertFalse(accepts(missing), "missing " + list + "." + key);
                JsonObject empty = payload();
                empty.getAsJsonArray(list).get(0).getAsJsonObject().add(key, JsonNull.INSTANCE);
                assertFalse(accepts(empty), "null " + list + "." + key);
            }
            JsonObject hole = payload();
            hole.getAsJsonArray(list).add(JsonNull.INSTANCE);
            assertFalse(accepts(hole), "null in " + list);
        }
    }

    @Test
    void limitsStrings() {
        for (String key : List.of("id", "title", "icon", "task", "prize", "prompt", "result")) {
            JsonObject json = payload();
            json.addProperty(key, "x".repeat(256));
            assertTrue(accepts(json), "256 in " + key);
            json.addProperty(key, "x".repeat(257));
            assertFalse(accepts(json), "257 in " + key);
        }
        for (String list : List.of("targets", "standings")) {
            JsonObject json = payload();
            JsonObject first = json.getAsJsonArray(list).get(0).getAsJsonObject();
            first.addProperty("name", "x".repeat(256));
            assertTrue(accepts(json), "256 in " + list);
            first.addProperty("name", "x".repeat(257));
            assertFalse(accepts(json), "257 in " + list);
        }
    }

    @Test
    void limitsArrays() {
        JsonObject json = payload();
        JsonArray targets = new JsonArray();
        for (int i = 0; i < 24; i++) targets.add(target("minecraft:stone", "Stone", false));
        json.add("targets", targets);
        assertTrue(accepts(json));
        targets.add(target("minecraft:stone", "Stone", false));
        assertFalse(accepts(json));

        json = payload();
        JsonArray standings = json.getAsJsonArray("standings");
        standings.add(standing("00000000-0000-0000-0000-000000000003", "Kim", 5, ""));
        assertTrue(accepts(json));
        standings.add(standing("00000000-0000-0000-0000-000000000004", "Lee", 1, ""));
        assertFalse(accepts(json));
    }

    @Test
    void limitsTheWholePayload() {
        String json = payload().toString();
        assertTrue(EventHudData.parse(json + " ".repeat(32768 - json.length())).isPresent());
        assertTrue(EventHudData.parse(json + " ".repeat(32769 - json.length())).isEmpty());
    }
}
