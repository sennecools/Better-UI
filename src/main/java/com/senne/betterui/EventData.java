package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Reads the running, last and upcoming Better-Events events. Server thread only. */
final class EventData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PACKAGE = "com.betterevents.";
    private static final String MOD = PACKAGE + "BetterEvents";
    private static final String API = PACKAGE + "EventsApi";
    private static final LagData.ClassSource LIVE = name -> Class.forName(name);
    private static final int TOP_SIZE = 5;
    private static final int MAX_REWARD_ITEMS = 3;
    // Snapshots repeat while the screen is open, so each unreadable field is logged only once.
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private EventData() {
    }

    static JsonObject read(ServerPlayer p) throws ReflectiveOperationException {
        return read(p, LIVE);
    }

    static JsonObject read(ServerPlayer p, LagData.ClassSource classes) throws ReflectiveOperationException {
        Class<?> mod = classes.find(MOD);
        Class<?> api;
        try {
            api = classes.find(API);
        } catch (ClassNotFoundException version100) {
            Object controller = started(mod.getMethod("controller").invoke(null));
            return read(controller, p.getUUID(), id -> ModList.get().isLoaded(id));
        }
        String events = (String) started(api.getMethod("snapshot", ServerPlayer.class).invoke(null, p));
        return JsonParser.parseString(events).getAsJsonObject();
    }

    /** Submits a quiz answer; the snapshot that follows carries the result. */
    static void answer(ServerPlayer p, String text) throws ReflectiveOperationException {
        answer(p, text, LIVE);
    }

    static void answer(ServerPlayer p, String text, LagData.ClassSource classes) throws ReflectiveOperationException {
        classes.find(API).getMethod("answer", ServerPlayer.class, String.class).invoke(null, p, text);
    }

    private static Object started(@Nullable Object state) throws ReflectiveOperationException {
        if (state == null) {
            throw new ReflectiveOperationException("Better-Events is not running");
        }
        return state;
    }

    static JsonObject read(Object controller, UUID player, Predicate<String> installed) throws ReflectiveOperationException {
        Object round = call(controller, "current");
        JsonObject json = round == null ? idle(controller) : running(controller, round, player);
        add(json, "objective", () -> round == null ? null : new JsonPrimitive((String) present("instructions", round)));
        add(json, "canSubmit", () -> new JsonPrimitive(round != null && "scavenger_hunt".equals(call(call(round, "type"), "id"))));
        add(json, "rewards", () -> rewards(call(controller, "config"), installed));
        add(json, "types", () -> types(controller));
        add(json, "lastTitle", () -> {
            Object last = call(controller, "last");
            return last == null ? null : new JsonPrimitive(title(last));
        });
        add(json, "lastTop", () -> {
            Object last = call(controller, "last");
            return last == null ? null : top(last);
        });
        return json;
    }

    private static JsonObject idle(Object controller) throws ReflectiveOperationException {
        JsonObject json = new JsonObject();
        json.addProperty("next", seconds((long) call(controller, "nextStart") - (long) call(controller, "now")));
        return json;
    }

    private static JsonObject running(Object controller, Object round, UUID player) throws ReflectiveOperationException {
        JsonObject json = new JsonObject();
        json.addProperty("title", title(round));
        json.addProperty("remaining", seconds((long) call(round, "endMillis") - (long) call(controller, "now")));
        json.addProperty("score", (int) callFor(round, "score", player));
        int rank = (int) callFor(round, "rank", player);
        if (rank > 0) {
            json.addProperty("rank", rank);
        }
        json.add("top", top(round));
        return json;
    }

    private static void add(JsonObject json, String field, Source source) {
        try {
            JsonElement value = source.read();
            if (value != null) {
                json.add(field, value);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            if (REPORTED.add(field)) {
                LOGGER.warn("Better-UI could not read {} from Better-Events", field, unavailable);
            }
        }
    }

    private static JsonArray top(Object round) throws ReflectiveOperationException {
        List<?> standings = (List<?>) call(round, "standings");
        JsonArray top = new JsonArray();
        for (Object entry : standings.subList(0, Math.min(TOP_SIZE, standings.size()))) {
            top.add(row((String) call(entry, "name"), call(entry, "points").toString()));
        }
        return top;
    }

    private static JsonArray rewards(Object config, Predicate<String> installed) throws ReflectiveOperationException {
        Object table = call(config, "activeRewards");
        JsonArray rewards = new JsonArray();
        addReward(rewards, "1st place", call(table, "first"), installed);
        addReward(rewards, "2nd place", call(table, "second"), installed);
        addReward(rewards, "3rd place", call(table, "third"), installed);
        addReward(rewards, "Everyone who scores", call(table, "participation"), installed);
        int goal = (int) call(config, "communityGoal");
        if (goal > 0) {
            addReward(rewards, "Community goal (" + goal + " points)", call(table, "communityGoal"), installed);
        }
        return rewards;
    }

    private static void addReward(JsonArray rewards, String name, Object reward, Predicate<String> installed)
            throws ReflectiveOperationException {
        List<String> parts = new ArrayList<>();
        long coins = (long) call(reward, "coins");
        long xp = (long) call(reward, "xp");
        // Better-Events only pays coins and XP through these optional mods.
        if (coins > 0 && installed.test("simpleeconomy")) {
            parts.add(String.format(Locale.ROOT, "%,d coins", coins));
        }
        if (xp > 0 && installed.test("betterleveling")) {
            parts.add(String.format(Locale.ROOT, "%,d XP", xp));
        }
        List<String> items = items((Map<?, ?>) call(reward, "items"));
        parts.addAll(items.subList(0, Math.min(MAX_REWARD_ITEMS, items.size())));
        if (items.size() > MAX_REWARD_ITEMS) {
            parts.add("+" + (items.size() - MAX_REWARD_ITEMS) + " more");
        }
        if (!parts.isEmpty()) {
            rewards.add(row(name, String.join(", ", parts)));
        }
    }

    // Better-Events skips reward items that are not registered, so they are not promised here either.
    private static List<String> items(Map<?, ?> counts) {
        List<String> items = new ArrayList<>();
        counts.forEach((id, count) -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse((String) id))
                .ifPresent(item -> items.add(count + "x " + item.getDescription().getString())));
        return items;
    }

    private static JsonArray types(Object controller) throws ReflectiveOperationException {
        JsonArray types = new JsonArray();
        for (Object type : sibling("EventType", controller).getEnumConstants()) {
            if ((boolean) callWith(controller, "allowed", type)
                    && (boolean) sibling("Cobblemon", type).getMethod("available", type.getClass()).invoke(null, type)) {
                JsonObject row = new JsonObject();
                row.addProperty("name", (String) present("displayName", type));
                types.add(row);
            }
        }
        return types;
    }

    private static JsonObject row(String name, String value) {
        JsonObject row = new JsonObject();
        row.addProperty("name", name);
        row.addProperty("value", value);
        return row;
    }

    private static String title(Object round) throws ReflectiveOperationException {
        return (String) present("displayName", call(round, "type"));
    }

    private static Object present(String name, Object subject) throws ReflectiveOperationException {
        Method method = sibling("Presentation", subject).getDeclaredMethod(name, subject.getClass());
        method.setAccessible(true);
        return method.invoke(null, subject);
    }

    private static Class<?> sibling(String name, Object neighbour) throws ClassNotFoundException {
        return Class.forName(PACKAGE + name, true, neighbour.getClass().getClassLoader());
    }

    private static long seconds(long millis) {
        return Math.max(0, Math.ceilDiv(millis, 1000L));
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }

    private static Object callWith(Object target, String name, Object argument) throws ReflectiveOperationException {
        Method method = target.getClass().getDeclaredMethod(name, argument.getClass());
        method.setAccessible(true);
        return method.invoke(target, argument);
    }

    private static Object callFor(Object target, String name, UUID player) throws ReflectiveOperationException {
        return target.getClass().getMethod(name, UUID.class).invoke(target, player);
    }

    @FunctionalInterface
    private interface Source {
        @Nullable
        JsonElement read() throws ReflectiveOperationException;
    }
}
