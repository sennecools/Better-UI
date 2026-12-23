package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads a player's live Better-Limits usage; caps are passed through, so -1 means unlimited. Server thread only. */
final class LimitsData {
    // All groups share these rows, because Network drops a snapshot that grows too long.
    static final int MAX_PLACED = 512;
    private static final Pattern POSITION =
            Pattern.compile("([a-z0-9_.-]+:[a-z0-9_./-]+) (-?\\d{1,8}) (-?\\d{1,8}) (-?\\d{1,8})");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private LimitsData() {
    }

    static JsonObject read(ServerPlayer p) throws ReflectiveOperationException {
        Object controller = controller();
        return read(controller, p.getUUID(), p.serverLevel().dimension().location().toString(), p.blockPosition());
    }

    static JsonObject read(Object controller, UUID player, String dimension, BlockPos at)
            throws ReflectiveOperationException {
        Object engine = call(controller, "engine");
        Collection<?> groups = groups(controller);
        JsonArray entries = new JsonArray();
        int waiting = 0;
        for (Object group : groups) {
            JsonObject entry = usage(engine, player, group);
            entries.add(entry);
            waiting += hasPlaced(entry) ? 1 : 0;
        }

        int rows = MAX_PLACED;
        int index = 0;
        for (Object group : groups) {
            JsonObject entry = entries.get(index++).getAsJsonObject();
            addPart(entry, "icon", () -> new JsonPrimitive(icon(group)));
            // Rows that a group leaves unused go to the groups after it.
            int share = hasPlaced(entry) ? rows / waiting-- : 0;
            addPart(entry, "placed", () -> placed(controller, player, group, dimension, at, share));
            rows -= HubData.objects(entry, "placed").size();
        }
        JsonObject limits = new JsonObject();
        limits.add("groups", entries);
        return limits;
    }

    /** Highlights the block at {@code "<dimension> <x> <y> <z>"} if Better-Limits lets the player see it. */
    static void highlight(ServerPlayer player, String arg) throws ReflectiveOperationException {
        highlight(controller(), player, arg);
    }

    static void highlight(Object controller, ServerPlayer player, String arg) throws ReflectiveOperationException {
        Matcher position = POSITION.matcher(arg);
        if (!position.matches()) {
            throw new IllegalArgumentException("A block to highlight needs a dimension, x, y and z");
        }
        String dimension = position.group(1);
        BlockPos pos = new BlockPos(Integer.parseInt(position.group(2)), Integer.parseInt(position.group(3)),
                Integer.parseInt(position.group(4)));
        // Better-Limits' own highlight trusts its caller to check that the player may see the block.
        for (Object group : groups(controller)) {
            for (Placed placed : visible(controller, player.getUUID(), group)) {
                if (placed.pos().equals(pos) && placed.dimension().equals(dimension)) {
                    controller.getClass().getMethod("highlight", ServerPlayer.class, placed.key().getClass())
                            .invoke(controller, player, placed.key());
                    return;
                }
            }
        }
        player.sendSystemMessage(Component.literal("That block is no longer in your block limits.")
                .withStyle(ChatFormatting.YELLOW));
    }

    private static Object controller() throws ReflectiveOperationException {
        Class<?> guardType = Class.forName("com.betterlimits.mc.PlacementGuard");
        // Better-Limits has no public API; its active guard is the only static route to the running controller.
        Object guard = field(guardType, "active").get(null);
        if (guard == null) {
            throw new ReflectiveOperationException("Better-Limits is not running");
        }
        return field(guardType, "controller").get(guard);
    }

    private static Collection<?> groups(Object controller) throws ReflectiveOperationException {
        return (Collection<?>) call(call(controller, "settings"), "groups");
    }

    private static JsonObject usage(Object engine, UUID player, Object group) throws ReflectiveOperationException {
        Object usage = engine.getClass().getMethod("usage", UUID.class, group.getClass()).invoke(engine, player, group);
        JsonObject entry = new JsonObject();
        entry.addProperty("name", (String) call(group, "name"));
        entry.addProperty("count", (int) call(usage, "player"));
        entry.addProperty("limit", (int) call(group, "perPlayer"));
        entry.addProperty("teamCount", (int) call(usage, "team"));
        entry.addProperty("teamLimit", (int) call(group, "perTeam"));
        return entry;
    }

    private static boolean hasPlaced(JsonObject entry) {
        return entry.get("teamCount").getAsInt() > 0;
    }

    /** The first block of the group that has an item, or a barrier like in Better-Limits' own menu. */
    private static String icon(Object group) throws ReflectiveOperationException {
        Item icon = ((Collection<?>) call(group, "blocks")).stream()
                .map(id -> BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse((String) id)))
                .flatMap(Optional::stream)
                .map(Block::asItem)
                .filter(item -> item != Items.AIR)
                .findFirst()
                .orElse(Items.BARRIER);
        return BuiltInRegistries.ITEM.getKey(icon).toString();
    }

    /** Nearest first; other dimensions last, grouped by dimension and without a distance. */
    private static JsonArray placed(Object controller, UUID player, Object group, String dimension, BlockPos at,
                                    int rows) throws ReflectiveOperationException {
        JsonArray result = new JsonArray();
        if (rows == 0) {
            return result;
        }
        List<Placed> nearest = visible(controller, player, group).stream()
                .sorted(Comparator.comparing((Placed placed) -> !placed.dimension().equals(dimension))
                        .thenComparing(Placed::dimension)
                        .thenComparingDouble(placed -> placed.dimension().equals(dimension) ? placed.pos().distSqr(at) : 0))
                .limit(rows)
                .toList();
        Method playerName = controller.getClass().getMethod("playerName", UUID.class);
        Map<UUID, String> names = new HashMap<>();
        for (Placed placed : nearest) {
            if (!names.containsKey(placed.owner())) {
                names.put(placed.owner(), (String) playerName.invoke(controller, placed.owner()));
            }
            JsonObject row = new JsonObject();
            row.addProperty("x", placed.pos().getX());
            row.addProperty("y", placed.pos().getY());
            row.addProperty("z", placed.pos().getZ());
            row.addProperty("dimension", placed.dimension());
            if (placed.dimension().equals(dimension)) {
                row.addProperty("distance", Math.round(Math.sqrt(placed.pos().distSqr(at))));
            }
            row.addProperty("owner", names.get(placed.owner()));
            result.add(row);
        }
        return result;
    }

    /** Every recorded block of the player's current team, which is what Better-Limits lets the player see. */
    private static List<Placed> visible(Object controller, UUID player, Object group)
            throws ReflectiveOperationException {
        Object engine = call(controller, "engine");
        List<?> placements = (List<?>) engine.getClass()
                .getMethod("list", UUID.class, group.getClass(), boolean.class).invoke(engine, player, group, true);
        List<Placed> result = new ArrayList<>(placements.size());
        if (placements.isEmpty()) {
            return result;
        }
        Method key = placements.getFirst().getClass().getMethod("pos");
        Method owner = placements.getFirst().getClass().getMethod("owner");
        Method dimension = key.getReturnType().getMethod("dimension");
        Method x = key.getReturnType().getMethod("x");
        Method y = key.getReturnType().getMethod("y");
        Method z = key.getReturnType().getMethod("z");
        for (Object placement : placements) {
            Object at = key.invoke(placement);
            result.add(new Placed(at, (UUID) owner.invoke(placement), (String) dimension.invoke(at),
                    new BlockPos((int) x.invoke(at), (int) y.invoke(at), (int) z.invoke(at))));
        }
        return result;
    }

    // An older or newer Better-Limits without one part still shows its usage.
    private static void addPart(JsonObject entry, String name, Part part) {
        try {
            entry.add(name, part.read());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            if (REPORTED.add(name + ' ' + unavailable)) {
                LOGGER.warn("Better-UI could not read the {} of a Better-Limits group", name, unavailable);
            }
        }
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        return target.getClass().getMethod(name).invoke(target);
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** A recorded block; {@code key} is Better-Limits' own position object. */
    private record Placed(Object key, UUID owner, String dimension, BlockPos pos) {
    }

    @FunctionalInterface
    private interface Part {
        JsonElement read() throws ReflectiveOperationException;
    }
}
