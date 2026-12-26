package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelDataTest {

    private static final UUID PLAYER = new UUID(1, 2);
    private static final Assignment MINE = new Assignment(0, "mine", Type.MINE_BLOCK, "Mine 64 stone", 64, 12, false, 35, 500, false);
    private static final Assignment DONE = new Assignment(1, "done", Type.MINE_BLOCK, "Mine 8 dirt", 8, 8, false, 30, 0, true);
    private static final Assignment BONUS = new Assignment(2, "quest", Type.COMPLETE_QUEST, "Finish Smelting", 1, 0, true, 60, 0, false);
    private static final Assignment OTHER_BONUS = new Assignment(3, "quest", Type.COMPLETE_QUEST, "Finish Farming", 1, 0, true, 80, 0, false);
    private static final Assignment PAID_BONUS = new Assignment(3, "quest", Type.COMPLETE_QUEST, "Finish Farming", 1, 1, true, 80, 0, true);
    private static final Map<String, Reward> TIERS = Map.of("expert", new Reward(160, 30_000));
    private static final Integrations ALL = new Integrations(true, true, true);

    @Test
    void failsAsBeforeWithoutBetterLeveling() {
        assertThrows(ClassNotFoundException.class, () -> LevelData.read(null));
    }

    @Test
    void readsTheDayOfThePlayer() throws ReflectiveOperationException {
        Day day = day(0, MINE, DONE, BONUS);

        JsonObject json = read(context(snapshot(day), ALL));

        assertEquals(JsonParser.parseString("""
                {"nextUnlock":"Level 10: Sparkle trail, $5.00, +2 claim chunks, +1 homes",
                "trailsEnabled":true,"trailParticle":"minecraft:end_rod",
                "claimed":true,"streak":4,"dailyXp":150,"dailyCap":600,"challenges":[
                {"id":"%s","title":"Mine 64 stone","bonus":false,"icon":"test:mine_block","difficulty":"Expert","progress":12,"target":64,"xp":35,"coins":"$5.00","tracked":true,"rerollPrice":0},
                {"id":"%s","title":"Mine 8 dirt","bonus":false,"icon":"test:mine_block","difficulty":"Medium","progress":8,"target":8,"xp":30,"tracked":false},
                {"id":"%s","title":"Finish Smelting","bonus":true,"icon":"test:complete_quest","progress":0,"target":1,"xp":60,"tracked":false,"rerollPrice":0}],
                "bonusPaid":false,"bonusXp":60}""".formatted(DailyActions.challengeId(day, MINE),
                DailyActions.challengeId(day, DONE), DailyActions.challengeId(day, BONUS))), JsonParser.parseString(json.toString()));
    }

    @ParameterizedTest
    @CsvSource({"0, true, 0, ", "1, true, 5000, $50.00", "2, true, , ", "1, false, 0, ", "2, false, , "})
    void offersRerollsUntilTheDailyLimit(int used, boolean economy, Long price, String label) throws ReflectiveOperationException {
        Context context = context(snapshot(day(used, MINE)), new Integrations(economy, true, true));
        JsonObject challenge = challenge(read(context), 0);

        assertEquals(price, LevelData.rerollPrice(context, day(used, MINE)));
        assertEquals(price, challenge.has("rerollPrice") ? challenge.get("rerollPrice").getAsLong() : null);
        assertEquals(label, challenge.has("rerollLabel") ? challenge.get("rerollLabel").getAsString() : null);
    }

    @Test
    void neverShowsUnformattedMinorUnits() throws ReflectiveOperationException {
        JsonObject json = read(new Context(new Leveling(snapshot(day(1, MINE))), rules(), new Tracker(), new BareCoins(), ALL));

        assertEquals(5000, challenge(json, 0).get("rerollPrice").getAsLong());
        assertFalse(challenge(json, 0).has("rerollLabel"));
        assertFalse(challenge(json, 0).has("coins"));
        assertEquals("Level 10: Sparkle trail, +2 claim chunks, +1 homes", json.get("nextUnlock").getAsString());
    }

    @Test
    void keepsClosedBonusPicksWithoutARerollOffer() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0, MINE, BONUS, PAID_BONUS)), ALL));

        assertEquals(3, json.getAsJsonArray("challenges").size());
        assertTrue(challenge(json, 0).has("rerollPrice"));
        assertTrue(challenge(json, 1).get("bonus").getAsBoolean());
        assertFalse(challenge(json, 1).has("rerollPrice"));
        assertFalse(challenge(json, 2).has("rerollPrice"));
        assertTrue(json.get("bonusPaid").getAsBoolean());
        assertEquals(80, json.get("bonusXp").getAsLong());
    }

    @Test
    void namesTheFirstBonusBeforeOneIsPaid() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0, BONUS, OTHER_BONUS)), ALL));

        assertFalse(json.get("bonusPaid").getAsBoolean());
        assertEquals(60, json.get("bonusXp").getAsLong());
    }

    @Test
    void reportsAPendingLogin() throws ReflectiveOperationException {
        XpToday xp = new XpToday(Map.of(XpSource.MINING, new SourceTotal(20, 3)), 20);

        assertFalse(read(context(new Snapshot(new View(9), new Loadout(Map.of()), Optional.empty(), Optional.of(xp), 0), ALL)).get("claimed").getAsBoolean());
    }

    @Test
    void omitsWhatIsStillLoading() throws ReflectiveOperationException {
        JsonObject json = read(context(new Snapshot(new View(9), new Loadout(Map.of()), Optional.empty(), Optional.empty(), 0), ALL));

        assertEquals(List.of("nextUnlock", "trailsEnabled"), List.copyOf(json.keySet()));
    }

    @Test
    void addsNothingForAnUnknownPlayer() throws ReflectiveOperationException {
        assertTrue(read(context(null, ALL)).isEmpty());
    }

    @Test
    void omitsTheNextUnlockAfterTheLastMilestone() throws ReflectiveOperationException {
        assertFalse(read(context(new Snapshot(new View(10), new Loadout(Map.of()), Optional.empty(), Optional.empty(), 0), ALL)).has("nextUnlock"));
    }

    @Test
    void namesOnlyRewardsOfActiveIntegrations() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0)), new Integrations(false, false, false)));

        assertEquals("Level 10: Sparkle trail", json.get("nextUnlock").getAsString());
        assertFalse(challenge(read(context(snapshot(day(0, MINE)), new Integrations(false, true, true))), 0).has("coins"));
    }

    @Test
    void olderVersionsLoseOnlyTheMissingFields() throws ReflectiveOperationException {
        OldSnapshot old = new OldSnapshot(new View(9), Optional.of(day(0, MINE)), Optional.of(xpToday()));

        JsonObject json = read(new Context(new Leveling(old), rules(), new BrokenTracker(), new Coins(), ALL));

        assertFalse(json.has("streak"));
        assertTrue(json.get("trailsEnabled").getAsBoolean());
        assertFalse(json.has("trailParticle"));
        assertEquals(150, json.get("dailyXp").getAsLong());
        assertFalse(challenge(json, 0).has("tracked"));
        assertEquals(12, challenge(json, 0).get("progress").getAsInt());
    }

    @Test
    void aMissingIconKeepsTheChallenge() throws ReflectiveOperationException {
        JsonObject json = new JsonObject();
        LevelData.addDaily(json, context(snapshot(day(0, MINE)), ALL), PLAYER, type -> {
            throw new ClassNotFoundException("menu");
        });

        assertFalse(challenge(json, 0).has("icon"));
        assertEquals("Mine 64 stone", challenge(json, 0).get("title").getAsString());
    }

    @Test
    void omitsTheTrailWhenTheServerTurnedTrailsOff() throws ReflectiveOperationException {
        JsonObject json = read(new Context(new Leveling(snapshot(day(0, MINE))), rules(new Daily(2, 5000), new Presentation(false)),
                new Tracker(), new Coins(), ALL));

        assertFalse(json.get("trailsEnabled").getAsBoolean());
        assertFalse(json.has("trailParticle"));
    }

    @ParameterizedTest
    @CsvSource({"TITLE, sparkle", "TRAIL, removed", "TRAIL, veteran"})
    void namesOnlyAKnownEquippedTrail(Category category, String id) throws ReflectiveOperationException {
        JsonObject json = read(context(wearing(Map.of(category, id)), ALL));

        assertTrue(json.get("trailsEnabled").getAsBoolean());
        assertFalse(json.has("trailParticle"));
    }

    @Test
    void unknownTrailSettingsLoseOnlyTheTrail() throws ReflectiveOperationException {
        JsonObject json = read(new Context(new Leveling(snapshot(day(0, MINE))), rules(new Daily(2, 5000), "older"),
                new Tracker(), new Coins(), ALL));

        assertFalse(json.has("trailsEnabled"));
        assertFalse(json.has("trailParticle"));
        assertEquals(4, json.get("streak").getAsInt());
        assertEquals(1, json.getAsJsonArray("challenges").size());
    }

    @Test
    void namesTheTierOfRegularChallengesOnly() throws ReflectiveOperationException {
        Assignment bonus = new Assignment(2, "mine", Type.MINE_BLOCK, "Mine 9 stone", 9, 0, true, 60, 0, false);
        Assignment quest = new Assignment(3, "quest", Type.COMPLETE_QUEST, "Finish Farming", 1, 0, false, 80, 0, false);

        JsonObject json = read(context(snapshot(day(0, MINE, DONE, bonus, quest)), ALL));

        assertEquals("Expert", challenge(json, 0).get("difficulty").getAsString());
        assertEquals("Medium", challenge(json, 1).get("difficulty").getAsString());
        assertFalse(challenge(json, 2).has("difficulty"));
        assertFalse(challenge(json, 3).has("difficulty"));
    }

    @Test
    void prefersTheDifficultyOfTheAssignment() throws ReflectiveOperationException {
        Day day = day(0, rated(0, false, "hard"), rated(1, false, Tier.EASY), rated(2, false, null), rated(3, true, "hard"));

        JsonObject json = read(context(snapshot(day), ALL));

        assertEquals("Hard", challenge(json, 0).get("difficulty").getAsString());
        assertEquals("Easy", challenge(json, 1).get("difficulty").getAsString());
        assertFalse(challenge(json, 2).has("difficulty"));
        assertFalse(challenge(json, 3).has("difficulty"));
        assertFalse(challenge(read(context(snapshot(day), new Daily(2, 5000, Map.of()))), 0).has("difficulty"));
    }

    @Test
    void serversWithoutTiersLoseOnlyTheDifficulty() throws ReflectiveOperationException {
        Snapshot snapshot = snapshot(day(0, MINE));
        JsonObject expected = read(context(snapshot, ALL));
        challenge(expected, 0).remove("difficulty");

        for (Object daily : List.of(new Daily(2, 5000, Map.of()), new OldDaily(2, 5000), new UnnamedTiers(2, 5000, TIERS))) {
            assertEquals(expected, read(context(snapshot, daily)), daily.toString());
        }
    }

    @Test
    void takesRewardsFromTheAssignmentAndHidesItsTarget() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0, MINE)), ALL));

        assertEquals(35, challenge(json, 0).get("xp").getAsLong());
        assertEquals("$5.00", challenge(json, 0).get("coins").getAsString());
        assertFalse(json.toString().contains(MINE.target()));
    }

    @Test
    void keepsLongTitlesWhole() throws ReflectiveOperationException {
        String title = "Finish " + "a long quest name ".repeat(12).strip();
        Assignment quest = new Assignment(0, "quest", Type.COMPLETE_QUEST, title, 1, 0, true, 60, 0, false);

        assertEquals(title, challenge(read(context(snapshot(day(0, quest)), ALL)), 0).get("title").getAsString());
    }

    @Test
    void boundsTheSizeOfTheSection() throws ReflectiveOperationException {
        Object[] many = IntStream.range(0, 100).mapToObj(slot -> new Assignment(slot, "mine", Type.MINE_BLOCK,
                "x".repeat(10_000), 64, 0, false, 35, 0, false)).toArray();

        JsonObject json = read(context(snapshot(day(0, many)), ALL));

        assertEquals(LevelData.MAX_CHALLENGES, json.getAsJsonArray("challenges").size());
        assertEquals(LevelData.MAX_TEXT_LENGTH, challenge(json, 0).get("title").getAsString().length());
    }

    private static JsonObject read(Object context) throws ReflectiveOperationException {
        JsonObject json = new JsonObject();
        LevelData.addDaily(json, context, PLAYER, type -> "test:" + type.toString().toLowerCase(Locale.ROOT));
        return json;
    }

    private static JsonObject challenge(JsonObject json, int index) {
        return json.getAsJsonArray("challenges").get(index).getAsJsonObject();
    }

    private static Day day(int rerollsUsed, Object... assignments) {
        return new Day(LocalDate.of(2026, 12, 23), rerollsUsed, List.of(assignments));
    }

    private static RatedAssignment rated(int slot, boolean bonus, Object difficulty) {
        return new RatedAssignment(slot, "mine", Type.MINE_BLOCK, "Mine 9 stone", 9, 0, bonus, 35, 0, false, difficulty);
    }

    private static Snapshot snapshot(Day day) {
        return new Snapshot(new View(9), new Loadout(Map.of(Category.TITLE, "veteran", Category.TRAIL, "sparkle")),
                Optional.of(day), Optional.of(xpToday()), 4);
    }

    private static Snapshot wearing(Map<Category, String> equipped) {
        return new Snapshot(new View(9), new Loadout(equipped), Optional.empty(), Optional.empty(), 0);
    }

    private static XpToday xpToday() {
        return new XpToday(Map.of(XpSource.LOGIN, new SourceTotal(50, 1), XpSource.MINING, new SourceTotal(100, 9)), 150);
    }

    private static Rules rules() {
        return rules(new Daily(2, 5000), new Presentation(true));
    }

    private static Rules rules(Object daily, Object presentation) {
        return new Rules(new Config(new Xp(600), daily, presentation), new Progression(20), new Cosmetics());
    }

    private static Context context(Object snapshot, Integrations integrations) {
        return new Context(new Leveling(snapshot), rules(), new Tracker(), new Coins(), integrations);
    }

    private static Context context(Object snapshot, Object daily) {
        return new Context(new Leveling(snapshot), rules(daily, new Presentation(true)), new Tracker(), new Coins(), ALL);
    }

    public enum Type { MINE_BLOCK, COMPLETE_QUEST }

    public enum Tier { EASY }

    public enum XpSource { LOGIN, MINING }

    public record Assignment(int slot, String templateId, Type type, String description, int required, int progress,
                             boolean bonus, long xpReward, long coinReward, boolean paid) {

        public String target() {
            return "hidden:" + templateId;
        }

        public boolean completed() {
            return progress >= required;
        }
    }

    public record RatedAssignment(int slot, String templateId, Type type, String description, int required, int progress,
                                  boolean bonus, long xpReward, long coinReward, boolean paid, Object difficulty) {

        public boolean completed() {
            return progress >= required;
        }
    }

    public record Day(LocalDate day, int rerollsUsed, List<Object> assignments) { }

    public record SourceTotal(long xp, int events) { }

    public record XpToday(Map<XpSource, SourceTotal> bySource, long cappedTotal) { }

    public record View(int level) { }

    public record Snapshot(View view, Loadout loadout, Optional<Day> today, Optional<XpToday> xpToday, int loginStreak) { }

    public enum Category { TITLE, TRAIL }

    public record Loadout(Map<Category, String> equipped) {

        public Optional<String> equipped(Category category) {
            return Optional.ofNullable(equipped.get(category));
        }
    }

    public record OldSnapshot(View view, Optional<Day> today, Optional<XpToday> xpToday) { }

    public record Context(Leveling leveling, Rules rules, Object challengeTracker, Object coins, Integrations integrations) { }

    public record Leveling(Object known) {

        public Optional<Object> snapshot(UUID player) {
            return PLAYER.equals(player) ? Optional.ofNullable(known) : Optional.empty();
        }
    }

    public record Rules(Config config, Progression progression, Cosmetics cosmetics) { }

    public record Config(Xp xp, Object daily, Object presentation) { }

    public record Presentation(boolean trails) { }

    public record Xp(long globalDailyCap) { }

    public record Reward(long xp, long coins) { }

    public record Daily(int totalRerollsPerDay, long rerollPrice, Map<String, Reward> tierRewards) {

        public Daily(int totalRerollsPerDay, long rerollPrice) {
            this(totalRerollsPerDay, rerollPrice, TIERS);
        }

        public boolean isFreeReroll(int used) {
            return used < 1;
        }

        public String tierFor(String templateId) {
            return templateId.equals("mine") ? "expert" : "medium";
        }
    }

    public record OldDaily(int totalRerollsPerDay, long rerollPrice) {

        public boolean isFreeReroll(int used) {
            return used < 1;
        }
    }

    public record UnnamedTiers(int totalRerollsPerDay, long rerollPrice, Map<String, Reward> tierRewards) {

        public boolean isFreeReroll(int used) {
            return used < 1;
        }
    }

    public record Progression(int maxLevel) {

        public List<Milestone> milestonesBetween(int fromExclusive, int toInclusive) {
            return fromExclusive < 10 && toInclusive >= 10
                    ? List.of(new Milestone(10, 500, List.of("sparkle"), 2, 0, 1)) : List.of();
        }
    }

    public record Milestone(int level, long coins, List<String> cosmeticIds, int claimChunks, int forceLoadChunks, int homes) { }

    public record Cosmetics() {

        public Optional<Cosmetic> find(String id) {
            return switch (id) {
                case "sparkle" -> Optional.of(new Cosmetic(Category.TRAIL, "Sparkle trail", "minecraft:end_rod"));
                case "veteran" -> Optional.of(new Cosmetic(Category.TITLE, "Veteran", ""));
                default -> Optional.empty();
            };
        }
    }

    public record Cosmetic(Category category, String displayName, String resourceId) { }

    public record Coins() {

        public String format(long amount) {
            return "$" + amount / 100 + ".00";
        }
    }

    public record BareCoins() {

        public String format(long amount) {
            return Long.toString(amount);
        }
    }

    public record Integrations(boolean simpleEconomy, boolean ftbChunks, boolean ftbEssentialsHomes) { }

    public record Tracker() {

        public OptionalInt tracked(UUID player) {
            return PLAYER.equals(player) ? OptionalInt.of(0) : OptionalInt.empty();
        }
    }

    public record BrokenTracker() {

        public OptionalInt tracked(UUID player) {
            throw new NoSuchMethodError("tracked");
        }
    }
}
