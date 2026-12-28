package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Optional fields of newer servers. Absent, malformed or out of range is empty: never a guess, never an exception. */
final class HubExtras {
    private static final int MAX_SUBJECTS = 4;
    private static final int MAX_MILESTONES = 4;
    private static final int MAX_REWARDS = 8;
    private static final int MAX_ITEMS = 8;
    private static final int MAX_CHUNKS = 64;
    private static final int MAX_ID_LENGTH = 128;
    private static final int MAX_TEXT_LENGTH = 256;
    private static final int MAX_NUMBER_LENGTH = 64;
    private static final int MAX_BADGE_CODE_POINTS = 4;
    private static final int MAX_RGB = 0xFFFFFF;
    private static final int WORLD_CHUNKS = Level.MAX_LEVEL_SIZE >> 4;

    private HubExtras() {
    }

    enum Kind {
        ITEM, BLOCK, ENTITY, POTION
    }

    record Subject(Kind kind, ResourceLocation id) {
    }

    record Milestone(int level, List<String> rewards, Optional<UnlockIcon> icon) {
        Milestone(int level, List<String> rewards) {
            this(level, rewards, Optional.empty());
        }
    }

    /** The kind is a cosmetic category of Better-Leveling or COINS; a detail that is not sent is "" or 0. */
    record UnlockIcon(String kind, String text, int color, String resourceId) {
    }

    record Community(int points, int goal) {
    }

    record Stack(ResourceLocation id, int count) {
    }

    record Parts(long coins, long xp, List<Stack> items) {
    }

    /** The x and z are chunk coordinates. */
    record ChunkCost(String dimension, int x, int z, double ms) {
    }

    /** At most 4. */
    static List<Subject> subjects(@Nullable JsonObject challenge) {
        return rows(challenge, "subjects", MAX_SUBJECTS, HubExtras::step);
    }

    /** The one inside the "subject" field of a finding. */
    static Optional<Subject> subject(@Nullable JsonObject finding) {
        return step(HubData.section(finding, "subject"));
    }

    /** The kind and id are in the step itself. */
    static Optional<Subject> step(@Nullable JsonObject step) {
        if (step == null) {
            return Optional.empty();
        }
        Kind kind = switch (text(step.get("kind"))) {
            case "item" -> Kind.ITEM;
            case "block" -> Kind.BLOCK;
            case "entity" -> Kind.ENTITY;
            case "potion" -> Kind.POTION;
            default -> null;
        };
        return kind == null ? Optional.empty() : id(step, "id").map(id -> new Subject(kind, id));
    }

    /** At most 4. */
    static List<Milestone> milestones(@Nullable JsonObject leveling) {
        return rows(leveling, "milestones", MAX_MILESTONES, HubExtras::milestone);
    }

    static Optional<Community> community(@Nullable JsonObject events) {
        JsonObject community = HubData.section(events, "community");
        OptionalInt points = integer(community, "points", 0, Integer.MAX_VALUE);
        OptionalInt goal = integer(community, "goal", 1, Integer.MAX_VALUE);
        return points.isEmpty() || goal.isEmpty() ? Optional.empty()
                : Optional.of(new Community(points.getAsInt(), goal.getAsInt()));
    }

    /** One bad item drops all parts, so the view shows the text of the reward; the same goes for parts without content. */
    static Optional<Parts> parts(@Nullable JsonObject reward) {
        JsonObject parts = HubData.section(reward, "parts");
        if (parts == null) {
            return Optional.empty();
        }
        OptionalLong coins = amount(parts, "coins");
        OptionalLong xp = amount(parts, "xp");
        Optional<List<Stack>> items = parts.has("items") ? items(parts) : Optional.of(List.of());
        if (coins.isEmpty() || xp.isEmpty() || items.isEmpty()) {
            return Optional.empty();
        }
        Parts read = new Parts(coins.getAsLong(), xp.getAsLong(), items.get());
        return read.coins() == 0 && read.xp() == 0 && read.items().isEmpty() ? Optional.empty() : Optional.of(read);
    }

    /** At most 64; empty is not sent or not readable, an empty list is scanned with nothing found. */
    static Optional<List<ChunkCost>> chunks(@Nullable JsonObject lagwatch) {
        JsonArray sent = array(lagwatch, "chunks");
        List<ChunkCost> chunks = rows(lagwatch, "chunks", MAX_CHUNKS, HubExtras::chunk);
        return sent == null || chunks.isEmpty() && !sent.isEmpty() ? Optional.empty() : Optional.of(chunks);
    }

    /** A whole number of 0 or more. */
    static OptionalLong whole(@Nullable JsonObject parent, String key) {
        BigDecimal value = number(parent, key);
        if (value == null || value.signum() < 0) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of(value.longValueExact());
        } catch (ArithmeticException fractionOrOverflow) {
            return OptionalLong.empty();
        }
    }

    private static Optional<Milestone> milestone(JsonObject row) {
        OptionalInt level = integer(row, "level", 1, Integer.MAX_VALUE);
        JsonArray sent = array(row, "rewards");
        if (level.isEmpty() || sent == null) {
            return Optional.empty();
        }
        List<String> rewards = new ArrayList<>();
        for (JsonElement element : sent) {
            if (rewards.size() == MAX_REWARDS) {
                break;
            }
            String reward = text(element).strip();
            if (reward.isEmpty() || reward.length() > MAX_TEXT_LENGTH) {
                return Optional.empty();
            }
            rewards.add(reward);
        }
        return Optional.of(new Milestone(level.getAsInt(), List.copyOf(rewards), icon(HubData.section(row, "icon"))));
    }

    /** A detail that cannot be read drops the icon, never the milestone. */
    private static Optional<UnlockIcon> icon(@Nullable JsonObject icon) {
        if (icon == null) {
            return Optional.empty();
        }
        String kind = text(icon.get("kind"));
        return switch (kind) {
            case "BADGE" -> badge(icon, kind);
            case "TRAIL", "LEVEL_UP_EFFECT" -> icon.has("resourceId")
                    ? fullId(icon, "resourceId").map(id -> new UnlockIcon(kind, "", 0, id)) : Optional.of(new UnlockIcon(kind, "", 0, ""));
            case "TITLE", "NAME_GRADIENT", "JOIN_MESSAGE", "LEAVE_MESSAGE", "DEATH_MESSAGE", "COINS" ->
                    Optional.of(new UnlockIcon(kind, "", 0, ""));
            default -> Optional.empty();
        };
    }

    private static Optional<UnlockIcon> badge(JsonObject icon, String kind) {
        String text = text(icon.get("text"));
        OptionalInt color = icon.has("color") ? integer(icon, "color", 0, MAX_RGB) : OptionalInt.of(0);
        return color.isEmpty() || icon.has("text") && !isBadgeText(text) ? Optional.empty()
                : Optional.of(new UnlockIcon(kind, text, color.getAsInt(), ""));
    }

    private static boolean isBadgeText(String text) {
        return !text.isBlank() && text.codePointCount(0, text.length()) <= MAX_BADGE_CODE_POINTS
                && text.codePoints().noneMatch(point -> point == ChatFormatting.PREFIX_CODE || Character.isISOControl(point)
                || Character.getType(point) == Character.SURROGATE);
    }

    /** Never a part of the list, because that would show half a reward. */
    private static Optional<List<Stack>> items(JsonObject parts) {
        JsonArray sent = array(parts, "items");
        if (sent == null || sent.size() > MAX_ITEMS) {
            return Optional.empty();
        }
        List<Stack> items = rows(parts, "items", MAX_ITEMS, HubExtras::stack);
        return items.size() == sent.size() ? Optional.of(items) : Optional.empty();
    }

    private static Optional<Stack> stack(JsonObject row) {
        OptionalInt count = integer(row, "count", 1, Integer.MAX_VALUE);
        return count.isEmpty() ? Optional.empty() : id(row, "id").map(id -> new Stack(id, count.getAsInt()));
    }

    private static Optional<ChunkCost> chunk(JsonObject row) {
        OptionalInt x = integer(row, "x", -WORLD_CHUNKS, WORLD_CHUNKS - 1);
        OptionalInt z = integer(row, "z", -WORLD_CHUNKS, WORLD_CHUNKS - 1);
        OptionalDouble ms = HubData.number(row, "ms");
        if (x.isEmpty() || z.isEmpty() || ms.isEmpty() || ms.getAsDouble() < 0) {
            return Optional.empty();
        }
        return id(row, "dimension").map(dimension ->
                new ChunkCost(dimension.toString(), x.getAsInt(), z.getAsInt(), ms.getAsDouble()));
    }

    /** Skips every row that cannot be read. */
    private static <T> List<T> rows(@Nullable JsonObject parent, String key, int limit, Function<JsonObject, Optional<T>> reader) {
        return HubData.objects(parent, key).stream().map(reader).flatMap(Optional::stream).limit(limit).toList();
    }

    @Nullable
    private static JsonArray array(@Nullable JsonObject parent, String key) {
        return parent != null && parent.get(key) instanceof JsonArray array ? array : null;
    }

    private static Optional<ResourceLocation> id(JsonObject parent, String key) {
        String value = text(parent.get(key));
        ResourceLocation id = value.length() > MAX_ID_LENGTH ? null : ResourceLocation.tryParse(value);
        // Minecraft accepts an empty path, but it names nothing.
        return id == null || id.getPath().isEmpty() ? Optional.empty() : Optional.of(id);
    }

    private static Optional<String> fullId(JsonObject parent, String key) {
        String value = text(parent.get(key));
        return id(parent, key).map(ResourceLocation::toString).filter(value::equals);
    }

    private static String text(@Nullable JsonElement value) {
        return value instanceof JsonPrimitive primitive && primitive.isString() ? primitive.getAsString() : "";
    }

    /** Not sent is 0, not readable is empty. */
    private static OptionalLong amount(JsonObject parts, String key) {
        return parts.has(key) ? whole(parts, key) : OptionalLong.of(0);
    }

    private static OptionalInt integer(@Nullable JsonObject parent, String key, int min, int max) {
        BigDecimal value = number(parent, key);
        if (value == null) {
            return OptionalInt.empty();
        }
        try {
            int exact = value.intValueExact();
            return exact < min || exact > max ? OptionalInt.empty() : OptionalInt.of(exact);
        } catch (ArithmeticException fractionOrOverflow) {
            return OptionalInt.empty();
        }
    }

    @Nullable
    private static BigDecimal number(@Nullable JsonObject parent, String key) {
        if (parent == null || !(parent.get(key) instanceof JsonPrimitive value) || !value.isNumber()) {
            return null;
        }
        String digits = value.getAsString();
        try {
            return digits.length() > MAX_NUMBER_LENGTH ? null : new BigDecimal(digits);
        } catch (NumberFormatException notFinite) {
            return null;
        }
    }
}
