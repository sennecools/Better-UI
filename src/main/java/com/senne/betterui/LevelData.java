package com.senne.betterui;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.item.Item;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.reflect.MethodUtils;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** Reads the committed Better-Leveling cache; never blocks or touches its database. */
final class LevelData {
    static final int MAX_CHALLENGES = 16;
    static final int MAX_TEXT_LENGTH = 256;
    static final int MAX_SUBJECTS = 4;
    static final int MAX_ID_LENGTH = 128;
    static final int MAX_MILESTONES = 4;
    static final int MAX_REWARDS = 8;
    static final int MAX_BADGE_LENGTH = 4;
    private static final int MAX_COLOR = 0xFFFFFF;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new Gson();
    // Snapshots repeat while the screen is open, so each distinct failure is logged only once.
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    private static final int TOP_SIZE = 5;
    private static final Comparator<Entry> HIGHEST_FIRST = Comparator.comparingInt(Entry::level)
            .thenComparingLong(Entry::xp).reversed().thenComparing(Entry::name);

    private record Entry(String name, int level, long xp) {
    }

    private record Reward(String text, Source icon) {
    }

    private LevelData() {
    }

    static JsonObject read(ServerPlayer p) throws ReflectiveOperationException {
        Object view = ((Optional<?>) Class.forName("com.betterleveling.api.BetterLevelingAPI")
                .getMethod("getProgressionView", UUID.class).invoke(null, p.getUUID()))
                .orElseThrow(() -> new ReflectiveOperationException("Better-Leveling has no progression for this player"));
        JsonObject json = new JsonObject();
        json.addProperty("level", (int) call(view, "level"));
        json.addProperty("xp", (long) call(view, "xp"));
        long needed = (long) call(view, "xpForNextLevel");
        // Better-Leveling reports 0 at the maximum level.
        if (needed > 0) {
            json.addProperty("needed", needed);
        }
        json.add("top", top());
        attempt("daily overview", () -> {
            Optional<?> context = (Optional<?>) Class.forName("com.betterleveling.bridge.ServerContextHolder")
                    .getMethod("current").invoke(null);
            if (context.isPresent()) {
                addDaily(json, context.get(), p.getUUID(), LevelData::menuIcon,
                        () -> Class.forName("com.betterleveling.bridge.ProgressGate")
                                .getMethod("pausedNotice", ServerPlayer.class).invoke(null, p));
            }
        });
        return json;
    }

    /** Adds each field that the installed version provides and has loaded; the others stay absent. Server thread only. */
    static void addDaily(JsonObject json, Object context, UUID player, Icons icons, Source pausedNotice)
            throws ReflectiveOperationException {
        Object snapshot = ((Optional<?>) call(call(context, "leveling"), "snapshot", player)).orElse(null);
        if (snapshot == null) {
            return;
        }
        add(json, "paused", () -> plainNotice((Optional<?>) pausedNotice.read()));
        add(json, "nextUnlock", () -> nextUnlock(context, snapshot));
        add(json, "milestones", () -> milestones(context, snapshot));
        attempt("trailsEnabled", () -> addTrail(json, context, snapshot));
        Object xpToday = ((Optional<?>) call(snapshot, "xpToday")).orElse(null);
        // The snapshot reports a streak of 0 until the XP of today is loaded.
        if (xpToday != null) {
            add(json, "claimed", () -> loginGranted(xpToday));
            add(json, "streak", () -> call(snapshot, "loginStreak"));
            add(json, "dailyXp", () -> call(xpToday, "cappedTotal"));
            add(json, "dailyCap", () -> call(call(config(context), "xp"), "globalDailyCap"));
        }
        Object day = ((Optional<?>) call(snapshot, "today")).orElse(null);
        if (day != null) {
            add(json, "challenges", () -> challenges(context, player, day, icons));
            add(json, "resetIn", () -> resetIn(context, day));
            attempt("swapsLeft", () -> {
                Integer left = swapsLeft(context, day);
                if (left != null) {
                    json.addProperty("swapsLeft", left);
                    add(json, "freeSwapsLeft", () -> freeSwapsLeft(context, day, left));
                }
            });
            add(json, "bonusPaid", () -> {
                Object bonus = bonus(day);
                return bonus != null && (boolean) call(bonus, "paid");
            });
            add(json, "bonusXp", () -> {
                Object bonus = bonus(day);
                return bonus == null ? null : call(bonus, "xpReward");
            });
        }
    }

    /** Null when progress counts. */
    @Nullable
    private static String plainNotice(Optional<?> notice) {
        if (!(notice.orElse(null) instanceof String message)) {
            return null;
        }
        String plain = ChatFormatting.stripFormatting(message);
        String text = StringUtil.filterText(StringUtils.normalizeSpace(plain));
        return text.isBlank() ? null : shorten(text);
    }

    private static void addTrail(JsonObject json, Object context, Object snapshot) throws ReflectiveOperationException {
        boolean enabled = (boolean) call(call(config(context), "presentation"), "trails");
        json.addProperty("trailsEnabled", enabled);
        if (enabled) {
            add(json, "trailParticle", () -> trailParticle(context, snapshot));
        }
    }

    /** Null when no known trail is equipped. */
    @Nullable
    private static String trailParticle(Object context, Object snapshot) throws ReflectiveOperationException {
        for (Map.Entry<?, ?> equipped : ((Map<?, ?>) call(call(snapshot, "loadout"), "equipped")).entrySet()) {
            if (((Enum<?>) equipped.getKey()).name().equals("TRAIL")) {
                Object cosmetic = cosmetic(context, equipped.getValue());
                return cosmetic == null || call(cosmetic, "category") != equipped.getKey() ? null
                        : (String) call(cosmetic, "resourceId");
            }
        }
        return null;
    }

    @Nullable
    private static Object cosmetic(Object context, Object id) throws ReflectiveOperationException {
        return ((Optional<?>) call(call(call(context, "rules"), "cosmetics"), "find", id)).orElse(null);
    }

    private static boolean loginGranted(Object xpToday) throws ReflectiveOperationException {
        for (Map.Entry<?, ?> source : ((Map<?, ?>) call(xpToday, "bySource")).entrySet()) {
            if (((Enum<?>) source.getKey()).name().equals("LOGIN")) {
                return (int) call(source.getValue(), "events") > 0;
            }
        }
        return false;
    }

    /** Seconds until the shown challenges end, which can be those of yesterday just after midnight. */
    private static long resetIn(Object context, Object day) throws ReflectiveOperationException {
        ZoneId zone = (ZoneId) call(call(config(context), "daily"), "zone");
        Instant end = ((LocalDate) call(day, "day")).plusDays(1).atStartOfDay(zone).toInstant();
        return Math.max(0, Duration.between(((Clock) call(context, "clock")).instant(), end).toSeconds());
    }

    private static List<?> milestonesAhead(Object context, Object snapshot) throws ReflectiveOperationException {
        Object progression = call(call(context, "rules"), "progression");
        return (List<?>) call(progression, "milestonesBetween", call(call(snapshot, "view"), "level"),
                call(progression, "maxLevel"));
    }

    @Nullable
    private static String nextUnlock(Object context, Object snapshot) throws ReflectiveOperationException {
        List<?> ahead = milestonesAhead(context, snapshot);
        if (ahead.isEmpty()) {
            return null;
        }
        List<Reward> rewards = rewards(context, ahead.getFirst());
        String title = "Level " + call(ahead.getFirst(), "level");
        return shorten(rewards.isEmpty() ? title
                : title + ": " + rewards.stream().map(Reward::text).collect(Collectors.joining(", ")));
    }

    /** Null after the last milestone; a milestone without a reward on this server keeps an empty list. */
    @Nullable
    private static JsonArray milestones(Object context, Object snapshot) throws ReflectiveOperationException {
        JsonArray milestones = new JsonArray();
        for (Object ahead : milestonesAhead(context, snapshot)) {
            if (milestones.size() == MAX_MILESTONES) {
                break;
            }
            List<Reward> rewards = rewards(context, ahead);
            JsonArray texts = new JsonArray();
            rewards.stream().limit(MAX_REWARDS).map(reward -> shorten(reward.text())).forEach(texts::add);
            JsonObject milestone = new JsonObject();
            milestone.addProperty("level", (int) call(ahead, "level"));
            milestone.add("rewards", texts);
            if (!rewards.isEmpty()) {
                add(milestone, "icon", rewards.getFirst().icon());
            }
            milestones.add(milestone);
        }
        return milestones.isEmpty() ? null : milestones;
    }

    /** What a milestone gives with the mods that are installed on this server. */
    private static List<Reward> rewards(Object context, Object milestone) throws ReflectiveOperationException {
        Object integrations = call(context, "integrations");
        List<Reward> rewards = new ArrayList<>();
        for (Object id : (List<?>) call(milestone, "cosmeticIds")) {
            Object cosmetic = cosmetic(context, id);
            rewards.add(cosmetic == null ? new Reward((String) id, () -> null)
                    : new Reward((String) call(cosmetic, "displayName"), () -> cosmeticIcon(cosmetic)));
        }
        long coins = (long) call(milestone, "coins");
        if (coins > 0 && (boolean) call(integrations, "simpleEconomy")) {
            String amount = money(context, coins);
            if (amount != null) {
                rewards.add(new Reward(amount, () -> icon("COINS")));
            }
        }
        if ((boolean) call(integrations, "ftbChunks")) {
            addPerk(rewards, (int) call(milestone, "claimChunks"), "claim chunks");
            addPerk(rewards, (int) call(milestone, "forceLoadChunks"), "force-load chunks");
        }
        if ((boolean) call(integrations, "ftbEssentialsHomes")) {
            addPerk(rewards, (int) call(milestone, "homes"), "homes");
        }
        return rewards;
    }

    private static void addPerk(List<Reward> rewards, int amount, String name) {
        if (amount > 0) {
            rewards.add(new Reward("+" + amount + " " + name, () -> null));
        }
    }

    private static JsonObject icon(String kind) {
        JsonObject icon = new JsonObject();
        icon.addProperty("kind", kind);
        return icon;
    }

    /** Null for an unknown category; titles and messages never send their text. */
    @Nullable
    private static JsonObject cosmeticIcon(Object cosmetic) throws ReflectiveOperationException {
        String kind = ((Enum<?>) call(cosmetic, "category")).name();
        JsonObject icon = icon(kind);
        return switch (kind) {
            case "TITLE", "NAME_GRADIENT", "JOIN_MESSAGE", "LEAVE_MESSAGE", "DEATH_MESSAGE" -> icon;
            case "BADGE" -> {
                add(icon, "text", () -> badgeText((String) call(cosmetic, "text")));
                add(icon, "color", () -> badgeColor((List<?>) call(cosmetic, "colors")));
                yield icon;
            }
            case "TRAIL", "LEVEL_UP_EFFECT" -> {
                add(icon, "resourceId", () -> fullId((String) call(cosmetic, "resourceId")));
                yield icon;
            }
            default -> null;
        };
    }

    /** Null when it is blank, too long or holds formatting or control characters. */
    @Nullable
    private static String badgeText(String text) {
        return text.isBlank() || text.codePointCount(0, text.length()) > MAX_BADGE_LENGTH
                || !StringUtil.filterText(text).equals(text) ? null : text;
    }

    @Nullable
    private static Integer badgeColor(List<?> colors) {
        return !colors.isEmpty() && colors.getFirst() instanceof Integer color && color >= 0 && color <= MAX_COLOR ? color : null;
    }

    /** The id with its namespace; null when it is invalid or too long. */
    @Nullable
    private static String fullId(String text) {
        ResourceLocation id = ResourceLocation.tryParse(text);
        return id == null || id.getPath().isEmpty() || id.toString().length() > MAX_ID_LENGTH ? null : id.toString();
    }

    private static JsonArray challenges(Object context, UUID player, Object day, Icons icons)
            throws ReflectiveOperationException {
        List<?> assignments = (List<?>) call(day, "assignments");
        boolean bonusCompleted = false;
        for (Object assignment : assignments) {
            bonusCompleted |= (boolean) call(assignment, "bonus") && (boolean) call(assignment, "completed");
        }
        JsonArray challenges = new JsonArray();
        for (Object assignment : assignments) {
            boolean bonus = (boolean) call(assignment, "bonus");
            boolean completed = (boolean) call(assignment, "completed");
            // The first completed bonus closes the other choices, which can then no longer be rerolled.
            boolean open = !completed && !(bonus && bonusCompleted);
            if (challenges.size() == MAX_CHALLENGES) {
                break;
            }
            JsonObject challenge = new JsonObject();
            challenge.addProperty("id", DailyActions.challengeId(day, assignment));
            challenge.addProperty("title", shorten((String) call(assignment, "description")));
            challenge.addProperty("bonus", bonus);
            add(challenge, "icon", () -> icons.id(call(assignment, "type")));
            add(challenge, "subjects", () -> subjects(assignment));
            challenge.addProperty("progress", (int) call(assignment, "progress"));
            challenge.addProperty("target", (int) call(assignment, "required"));
            challenge.addProperty("xp", (long) call(assignment, "xpReward"));
            add(challenge, "coins", () -> coinReward(context, assignment));
            add(challenge, "difficulty", () -> difficulty(context, assignment));
            add(challenge, "tracked", () -> call(call(context, "challengeTracker"), "tracked", player)
                    .equals(OptionalInt.of((int) call(assignment, "slot"))));
            if (open) {
                attempt("rerollPrice", () -> addReroll(challenge, context, day));
            }
            challenges.add(challenge);
        }
        return challenges;
    }

    /** Null when no plain id is left, and for types such as quests, whose target stays private. */
    @Nullable
    private static JsonArray subjects(Object assignment) throws ReflectiveOperationException {
        String kind = switch (((Enum<?>) call(assignment, "type")).name()) {
            case "CRAFT_ITEM", "OBTAIN_ITEM" -> "item";
            case "MINE_BLOCK" -> "block";
            case "KILL_MOB" -> "entity";
            default -> null;
        };
        if (kind == null) {
            return null;
        }
        JsonArray subjects = new JsonArray();
        for (String target : ((String) call(assignment, "target")).split(",")) {
            String id = fullId(target);
            if (id == null) {
                continue;
            }
            JsonObject subject = new JsonObject();
            subject.addProperty("kind", kind);
            subject.addProperty("id", id);
            subjects.add(subject);
            if (subjects.size() == MAX_SUBJECTS) {
                break;
            }
        }
        return subjects.isEmpty() ? null : subjects;
    }

    /** Null when the challenge pays no coins or SimpleEconomy cannot format them. */
    @Nullable
    private static String coinReward(Object context, Object assignment) throws ReflectiveOperationException {
        long coins = (long) call(assignment, "coinReward");
        return coins > 0 && (boolean) call(call(context, "integrations"), "simpleEconomy") ? money(context, coins) : null;
    }

    /** The tier, such as "Hard"; null for bonuses, generated quests and servers without configured tiers. */
    @Nullable
    private static String difficulty(Object context, Object assignment) throws ReflectiveOperationException {
        if ((boolean) call(assignment, "bonus") || ((Enum<?>) call(assignment, "type")).name().equals("COMPLETE_QUEST")) {
            return null;
        }
        Object daily = call(config(context), "daily");
        if (!has(daily, "tierRewards") || ((Map<?, ?>) call(daily, "tierRewards")).isEmpty()) {
            return null;
        }
        Object tier = null;
        if (has(assignment, "difficulty")) {
            tier = call(assignment, "difficulty");
        } else if (has(daily, "tierFor")) {
            tier = call(daily, "tierFor", call(assignment, "templateId"));
        }
        return tier == null ? null : StringUtils.capitalize(tier.toString().toLowerCase(Locale.ROOT));
    }

    private static void addReroll(JsonObject challenge, Object context, Object day) throws ReflectiveOperationException {
        Long price = rerollPrice(context, day);
        if (price == null) {
            return;
        }
        challenge.addProperty("rerollPrice", price);
        if (price > 0) {
            add(challenge, "rerollLabel", () -> money(context, price));
        }
    }

    /** The next reroll of the day in SimpleEconomy minor units, 0 when free; null when none is left. */
    @Nullable
    static Long rerollPrice(Object context, Object day) throws ReflectiveOperationException {
        Object daily = call(config(context), "daily");
        Integer left = swapsLeft(context, day);
        if (left == null || left == 0) {
            return null;
        }
        boolean free = (boolean) call(daily, "isFreeReroll", (int) call(day, "rerollsUsed"))
                || !(boolean) call(call(context, "integrations"), "simpleEconomy");
        return free ? 0 : (long) call(daily, "rerollPrice");
    }

    /** Free and paid rerolls together, or null when the server does not offer swaps. */
    @Nullable
    private static Integer swapsLeft(Object context, Object day) throws ReflectiveOperationException {
        int total = (int) call(call(config(context), "daily"), "totalRerollsPerDay");
        return total <= 0 ? null : Math.max(0, total - (int) call(day, "rerollsUsed"));
    }

    /** The part of swapsLeft that costs nothing, which is all of it without SimpleEconomy or a price. */
    private static int freeSwapsLeft(Object context, Object day, int left) throws ReflectiveOperationException {
        Object daily = call(config(context), "daily");
        if (left == 0 || !(boolean) call(call(context, "integrations"), "simpleEconomy")
                || (long) call(daily, "rerollPrice") == 0) {
            return left;
        }
        return Math.clamp((int) call(daily, "freeRerollsPerDay") - (int) call(day, "rerollsUsed"), 0, left);
    }

    /** Null when SimpleEconomy cannot format it. */
    @Nullable
    private static String money(Object context, long amount) throws ReflectiveOperationException {
        String text = (String) call(call(context, "coins"), "format", amount);
        // Better-Leveling then returns the bare minor units; a formatted amount always names its currency.
        return text.equals(Long.toString(amount)) ? null : text;
    }

    /** The bonus choice that paid, or else the first one of the day. */
    @Nullable
    private static Object bonus(Object day) throws ReflectiveOperationException {
        Object first = null;
        for (Object assignment : (List<?>) call(day, "assignments")) {
            if (!(boolean) call(assignment, "bonus")) {
                continue;
            }
            if ((boolean) call(assignment, "paid")) {
                return assignment;
            }
            first = first == null ? assignment : first;
        }
        return first;
    }

    private static Object config(Object context) throws ReflectiveOperationException {
        return call(call(context, "rules"), "config");
    }

    private static String menuIcon(Object type) throws ReflectiveOperationException {
        Method item = Class.forName("com.betterleveling.ui.DailiesMenu").getDeclaredMethod("item", type.getClass());
        item.setAccessible(true);
        return BuiltInRegistries.ITEM.getKey((Item) item.invoke(null, type)).toString();
    }

    private static String shorten(String text) {
        return StringUtil.truncateStringIfNecessary(text, MAX_TEXT_LENGTH, true);
    }

    // The public API only looks up single players, so the ranking needs the service's private cache.
    private static JsonArray top() throws ReflectiveOperationException {
        Object service = Class.forName("com.betterleveling.api.internal.ApiInstaller").getMethod("current").invoke(null);
        if (service == null) {
            throw new ReflectiveOperationException("Better-Leveling is not running");
        }
        Field state = service.getClass().getDeclaredField("state");
        state.setAccessible(true);
        List<Entry> entries = new ArrayList<>();
        for (Object player : ((Map<?, ?>) call(state.get(service), "players")).values()) {
            Object progression = call(player, "record");
            entries.add(new Entry((String) call(progression, "lastKnownName"), (int) call(progression, "level"),
                    (long) call(progression, "xp")));
        }
        entries.sort(HIGHEST_FIRST);

        JsonArray top = new JsonArray();
        for (Entry entry : entries.subList(0, Math.min(TOP_SIZE, entries.size()))) {
            JsonObject row = new JsonObject();
            row.addProperty("name", entry.name());
            row.addProperty("value", "Level " + entry.level());
            top.add(row);
        }
        return top;
    }

    private static boolean has(Object target, String name) {
        return Arrays.stream(target.getClass().getMethods()).anyMatch(method -> method.getName().equals(name));
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }

    private static Object call(Object target, String name, Object... args) throws ReflectiveOperationException {
        return MethodUtils.invokeMethod(target, true, name, args);
    }

    private static void add(JsonObject json, String field, Source source) {
        attempt(field, () -> {
            Object value = source.read();
            if (value != null) {
                json.add(field, GSON.toJsonTree(value));
            }
        });
    }

    private static void attempt(String what, Step step) {
        try {
            step.run();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            if (REPORTED.add(what + ' ' + unavailable)) {
                LOGGER.warn("Better-UI could not read {} from Better-Leveling", what, unavailable);
            }
        }
    }

    /** Names the item that represents a Better-Leveling challenge type. */
    @FunctionalInterface
    interface Icons {
        String id(Object type) throws ReflectiveOperationException;
    }

    @FunctionalInterface
    interface Source {
        @Nullable
        Object read() throws ReflectiveOperationException;
    }

    @FunctionalInterface
    private interface Step {
        void run() throws ReflectiveOperationException;
    }
}
