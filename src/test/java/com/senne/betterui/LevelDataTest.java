package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelDataTest {

    private static final UUID PLAYER = new UUID(1, 2);
    private static final Assignment MINE = new Assignment(0, "mine", Type.MINE_BLOCK, "minecraft:stone", "Mine 64 stone", 64, 12, false, 35, 500, false);
    private static final Assignment DONE = new Assignment(1, "done", Type.MINE_BLOCK, "*", "Mine 8 dirt", 8, 8, false, 30, 0, true);
    private static final Assignment BONUS = new Assignment(2, "quest", Type.COMPLETE_QUEST, "hidden:smelting", "Finish Smelting", 1, 0, true, 60, 0, false);
    private static final Assignment OTHER_BONUS = new Assignment(3, "quest", Type.COMPLETE_QUEST, "hidden:farming", "Finish Farming", 1, 0, true, 80, 0, false);
    private static final Assignment PAID_BONUS = new Assignment(3, "quest", Type.COMPLETE_QUEST, "hidden:farming", "Finish Farming", 1, 1, true, 80, 0, true);
    private static final Map<String, Reward> TIERS = Map.of("expert", new Reward(160, 30_000));
    private static final Integrations ALL = new Integrations(true, true, true);
    private static final Cosmetics CATALOG = new Cosmetics(Map.of(
            "sparkle", new Cosmetic(Category.TRAIL, "Sparkle trail", "", List.of(), "minecraft:end_rod"),
            "veteran", new Cosmetic(Category.TITLE, "Veteran", "Veteran", List.of(0xFFD700), "")));
    private static final Clock EVENING = clock("2026-12-23T19:30:00Z");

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
                "milestones":[{"level":10,"rewards":["Sparkle trail","$5.00","+2 claim chunks","+1 homes"],
                "icon":{"kind":"TRAIL","resourceId":"minecraft:end_rod"}}],
                "trailsEnabled":true,"trailParticle":"minecraft:end_rod",
                "claimed":true,"streak":4,"dailyXp":150,"dailyCap":600,"challenges":[
                {"id":"%s","title":"Mine 64 stone","bonus":false,"icon":"test:mine_block","subjects":[{"kind":"block","id":"minecraft:stone"}],"difficulty":"Expert","progress":12,"target":64,"xp":35,"coins":"$5.00","tracked":true,"rerollPrice":0},
                {"id":"%s","title":"Mine 8 dirt","bonus":false,"icon":"test:mine_block","difficulty":"Medium","progress":8,"target":8,"xp":30,"tracked":false},
                {"id":"%s","title":"Finish Smelting","bonus":true,"icon":"test:complete_quest","progress":0,"target":1,"xp":60,"tracked":false,"rerollPrice":0}],
                "resetIn":16200,"swapsLeft":2,"freeSwapsLeft":1,"bonusPaid":false,"bonusXp":60}""".formatted(DailyActions.challengeId(day, MINE),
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

    @ParameterizedTest
    @CsvSource({
            "0, 2, 3, 5000, true, 5, 2", "1, 2, 3, 5000, true, 4, 1", "2, 2, 3, 5000, true, 3, 0", "5, 2, 3, 5000, true, 0, 0",
            "7, 2, 3, 5000, true, 0, 0", "0, 2, 0, 5000, true, 2, 2", "0, 0, 3, 5000, true, 3, 0",
            "0, 2, 3, 5000, false, 5, 5", "3, 2, 3, 5000, false, 2, 2", "7, 2, 3, 5000, false, 0, 0",
            "0, 2, 3, 0, true, 5, 5", "3, 2, 3, 0, true, 2, 2", "5, 2, 3, 0, true, 0, 0"})
    void countsTheSwapsLeftLikeTheNextPrice(int used, int free, int paid, long price, boolean economy, int left, int freeLeft)
            throws ReflectiveOperationException {
        Context context = new Context(new Leveling(snapshot(day(used, MINE))),
                rules(new Rerolls(free, paid, price), new Presentation(true)), new Tracker(), new Coins(),
                new Integrations(economy, true, true));

        JsonObject json = read(context);
        Long next = LevelData.rerollPrice(context, day(used, MINE));

        assertEquals(left, json.get("swapsLeft").getAsInt());
        assertEquals(freeLeft, json.get("freeSwapsLeft").getAsInt());
        assertEquals(left > 0, next != null);
        assertEquals(freeLeft > 0, next != null && next == 0);
    }

    @Test
    void disabledSwapsDoNotLookLikeAnExhaustedDailyAllowance() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0, MINE)), new Rerolls(0, 0, 5000)));
        assertFalse(json.has("swapsLeft"));
        assertFalse(json.has("freeSwapsLeft"));
        assertFalse(challenge(json, 0).has("rerollPrice"));
    }

    @Test
    void aVersionWithoutAFreeCountKeepsTheTotal() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(1, MINE)), new UncountedRerolls(2, 5000)));

        assertEquals(1, json.get("swapsLeft").getAsInt());
        assertFalse(json.has("freeSwapsLeft"));
        assertEquals(5000, challenge(json, 0).get("rerollPrice").getAsLong());
    }

    @Test
    void unknownSwapLimitsLoseOnlyTheSwaps() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0, MINE)), "older"));

        assertFalse(json.has("swapsLeft"));
        assertFalse(json.has("freeSwapsLeft"));
        assertFalse(challenge(json, 0).has("rerollPrice"));
        assertEquals(12, challenge(json, 0).get("progress").getAsInt());
        assertEquals(4, json.get("streak").getAsInt());
    }

    @ParameterizedTest
    @CsvSource({"Progress paused: Creative mode, Progress paused: Creative mode", "' §cProgress\u00a7r  paused ', Progress paused",
            "'Progress\npaused\u007f', Progress paused", "'', ", "' §c ', ", "§, "})
    void sendsAPlainPausedNotice(String notice, String sent) throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0, MINE)), ALL), () -> Optional.of(notice));

        assertEquals(sent, json.has("paused") ? json.get("paused").getAsString() : null);
    }

    @Test
    void limitsTheLengthOfThePausedNotice() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0)), ALL), () -> Optional.of("x".repeat(LevelData.MAX_TEXT_LENGTH + 1)));

        assertEquals(LevelData.MAX_TEXT_LENGTH, json.get("paused").getAsString().length());
    }

    @Test
    void sendsThePausedNoticeWhileTheDayIsLoading() throws ReflectiveOperationException {
        JsonObject json = read(context(wearing(Map.of()), ALL), () -> Optional.of("Progress paused: Spectator mode"));

        assertEquals("Progress paused: Spectator mode", json.get("paused").getAsString());
        assertFalse(json.has("swapsLeft"));
        assertFalse(json.has("freeSwapsLeft"));
    }

    @Test
    void anUnreadablePausedNoticeLosesOnlyTheNotice() throws ReflectiveOperationException {
        Context context = context(snapshot(day(0, MINE)), ALL);
        JsonObject expected = read(context);
        List<LevelData.Source> unreadable = List.of(() -> null, () -> "older", () -> Optional.of(1), () -> {
            throw new ClassNotFoundException("gate");
        }, () -> {
            throw new NoSuchMethodError("pausedNotice");
        });

        assertFalse(expected.has("paused"));
        for (LevelData.Source source : unreadable) {
            assertEquals(expected, read(context, source));
        }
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

        assertEquals(List.of("nextUnlock", "milestones", "trailsEnabled"), List.copyOf(json.keySet()));
    }

    @Test
    void addsNothingForAnUnknownPlayer() throws ReflectiveOperationException {
        assertTrue(read(context(null, ALL), () -> Optional.of("Progress paused: Creative mode")).isEmpty());
    }

    @Test
    void omitsTheMilestonesAfterTheLastOne() throws ReflectiveOperationException {
        JsonObject json = read(context(new Snapshot(new View(10), new Loadout(Map.of()), Optional.empty(), Optional.empty(), 0), ALL));

        assertFalse(json.has("nextUnlock"));
        assertFalse(json.has("milestones"));
    }

    @Test
    void showsTheNextFourMilestones() throws ReflectiveOperationException {
        List<Milestone> six = IntStream.rangeClosed(10, 15)
                .mapToObj(level -> new Milestone(level, 0, List.of(), level, 0, 0)).toList();

        JsonObject json = read(ahead(six, ALL));

        assertEquals("Level 10: +10 claim chunks", json.get("nextUnlock").getAsString());
        assertEquals(JsonParser.parseString("""
                [{"level":10,"rewards":["+10 claim chunks"]},{"level":11,"rewards":["+11 claim chunks"]},
                {"level":12,"rewards":["+12 claim chunks"]},{"level":13,"rewards":["+13 claim chunks"]}]"""), json.get("milestones"));
    }

    @Test
    void keepsAMilestoneWithoutARewardOnThisServer() throws ReflectiveOperationException {
        List<Milestone> two = List.of(new Milestone(10, 500, List.of(), 2, 3, 1), new Milestone(15, 500, List.of("sparkle"), 2, 3, 1));

        JsonObject json = read(ahead(two, new Integrations(false, false, false)));

        assertEquals("Level 10", json.get("nextUnlock").getAsString());
        assertEquals(JsonParser.parseString("""
                [{"level":10,"rewards":[]},{"level":15,"rewards":["Sparkle trail"],
                "icon":{"kind":"TRAIL","resourceId":"minecraft:end_rod"}}]"""), json.get("milestones"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "TITLE|{'kind':'TITLE'}", "BADGE|{'kind':'BADGE','text':'✦{p}','color':16766720}",
            "NAME_GRADIENT|{'kind':'NAME_GRADIENT'}", "TRAIL|{'kind':'TRAIL','resourceId':'minecraft:end_rod'}",
            "JOIN_MESSAGE|{'kind':'JOIN_MESSAGE'}", "LEAVE_MESSAGE|{'kind':'LEAVE_MESSAGE'}", "DEATH_MESSAGE|{'kind':'DEATH_MESSAGE'}",
            "LEVEL_UP_EFFECT|{'kind':'LEVEL_UP_EFFECT','resourceId':'minecraft:end_rod'}", "LATER_CATEGORY|"}, quoteCharacter = '"')
    void picturesEachCategoryWithoutOtherDetails(Category category, String icon) throws ReflectiveOperationException {
        JsonObject milestone = unlocking(new Cosmetic(category, "Prize", "✦{p}", List.of(0xFFD700, 0xFF0000), "minecraft:end_rod"));

        assertEquals(icon == null ? null : JsonParser.parseString(icon), milestone.get("icon"));
        assertEquals("Prize", milestone.getAsJsonArray("rewards").get(0).getAsString());
    }

    @Test
    void sendsOnlyAShortPlainBadgeText() throws ReflectiveOperationException {
        for (String valid : List.of("✦", "VIP+", "🔱🔱🔱🔱")) {
            assertEquals(valid, badge(valid, List.of(1)).get("text").getAsString());
        }
        for (String invalid : List.of("", "  ", "12345", "🔱🔱🔱🔱🔱", "§c✦", "a\nb", "a\u007f")) {
            assertEquals(JsonParser.parseString("{'kind':'BADGE','color':1}"), badge(invalid, List.of(1)), invalid);
        }
        assertEquals(JsonParser.parseString("{'kind':'BADGE','color':1}"), badge(null, List.of(1)));
    }

    @Test
    void sendsOnlyTheFirstValidBadgeColor() throws ReflectiveOperationException {
        assertEquals(0, badge("✦", List.of(0, 5)).get("color").getAsInt());
        assertEquals(0xFFFFFF, badge("✦", List.of(0xFFFFFF)).get("color").getAsInt());
        for (List<?> invalid : List.of(List.of(), List.of(-1, 5), List.of(0x1000000), List.of("red"))) {
            assertEquals(JsonParser.parseString("{'kind':'BADGE','text':'✦'}"), badge("✦", invalid), invalid.toString());
        }
        assertEquals(JsonParser.parseString("{'kind':'BADGE','text':'✦'}"), badge("✦", null));
    }

    @ParameterizedTest
    @EnumSource(value = Category.class, names = {"TRAIL", "LEVEL_UP_EFFECT"})
    void sendsOnlyAWholeValidResourceId(Category category) throws ReflectiveOperationException {
        String longest = "a:" + "x".repeat(LevelData.MAX_ID_LENGTH - 2);
        for (String valid : List.of("minecraft:end_rod", "mod:sound.part/two", longest)) {
            assertEquals(valid, resource(category, valid).get("resourceId").getAsString());
        }
        assertEquals("minecraft:end_rod", resource(category, "end_rod").get("resourceId").getAsString());
        for (String invalid : List.of("", "mod:", "Not An Id", "a:b:c", "#c:tag", longest + "x")) {
            assertEquals(List.of("kind"), List.copyOf(resource(category, invalid).keySet()), invalid);
        }
        assertEquals(List.of("kind"), List.copyOf(resource(category, null).keySet()));
    }

    @Test
    void versionsWithoutCosmeticDetailsKeepTheOldFields() throws ReflectiveOperationException {
        JsonObject expected = unlocking(new Cosmetic(Category.BADGE, "Prize", "✦", List.of(1), ""));
        expected.remove("icon");

        assertEquals(expected, unlocking(new UncategorizedCosmetic("Prize")));
        assertEquals(expected, unlocking(new Cosmetic(null, "Prize", "✦", List.of(1), "")));
        for (Category category : List.of(Category.BADGE, Category.TRAIL, Category.LEVEL_UP_EFFECT)) {
            assertEquals(JsonParser.parseString("{'kind':'" + category + "'}"), unlocking(new OldCosmetic(category, "Prize")).get("icon"));
        }
    }

    @Test
    void picturesOnlyTheFirstVisibleReward() throws ReflectiveOperationException {
        assertEquals(JsonParser.parseString("{'kind':'TITLE'}"), icon(new Milestone(10, 500, List.of("veteran", "sparkle"), 2, 3, 1), ALL));
        assertEquals(JsonParser.parseString("{'kind':'COINS'}"), icon(new Milestone(10, 500, List.of(), 2, 3, 1), ALL));
        assertNull(icon(new Milestone(10, 500, List.of(), 2, 3, 1), new Integrations(false, true, true)));
        assertNull(icon(new Milestone(10, 0, List.of(), 2, 3, 1), ALL));
        assertNull(icon(new Milestone(10, 0, List.of(), 0, 0, 1), ALL));
        assertNull(icon(new Milestone(10, 500, List.of(), 2, 3, 1), new Integrations(false, false, false)));
    }

    @Test
    void aMissingCosmeticKeepsItsTextWithoutAPicture() throws ReflectiveOperationException {
        JsonObject json = read(ahead(List.of(new Milestone(10, 500, List.of("removed", "sparkle"), 0, 0, 0)), ALL));

        assertEquals("Level 10: removed, Sparkle trail, $5.00", json.get("nextUnlock").getAsString());
        assertEquals(JsonParser.parseString("""
                [{"level":10,"rewards":["removed","Sparkle trail","$5.00"]}]"""), json.get("milestones"));
    }

    @Test
    void coinsWithoutAFormatHaveNoPicture() throws ReflectiveOperationException {
        Rules rules = rules(new Daily(2, 5000), new Presentation(true), List.of(new Milestone(10, 500, List.of(), 2, 0, 0)));

        JsonObject json = read(new Context(new Leveling(snapshot(day(0))), rules, new Tracker(), new BareCoins(), ALL));

        assertEquals(JsonParser.parseString("[{'level':10,'rewards':['+2 claim chunks']}]"), json.get("milestones"));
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
        }, Optional::empty);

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
        Assignment bonus = new Assignment(2, "mine", Type.MINE_BLOCK, "minecraft:stone", "Mine 9 stone", 9, 0, true, 60, 0, false);
        Assignment quest = new Assignment(3, "quest", Type.COMPLETE_QUEST, "hidden:farming", "Finish Farming", 1, 0, false, 80, 0, false);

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
    void takesRewardsFromTheAssignment() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0, MINE)), ALL));

        assertEquals(35, challenge(json, 0).get("xp").getAsLong());
        assertEquals("$5.00", challenge(json, 0).get("coins").getAsString());
    }

    @ParameterizedTest
    @EnumSource(value = Type.class, names = {"CRAFT_ITEM", "OBTAIN_ITEM", "MINE_BLOCK", "KILL_MOB"}, mode = EnumSource.Mode.EXCLUDE)
    void hidesTheTargetOfQuestsAndOtherTypes(Type type) throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0, aimed(type, "hidden:target"))), ALL));

        assertFalse(challenge(json, 0).has("subjects"));
        assertFalse(json.toString().contains("hidden:target"));
    }

    @ParameterizedTest
    @CsvSource({"CRAFT_ITEM, item", "OBTAIN_ITEM, item", "MINE_BLOCK, block", "KILL_MOB, entity"})
    void namesTheSubjectsOfAChallenge(Type type, String kind) throws ReflectiveOperationException {
        assertEquals(List.of(kind + " minecraft:first", kind + " mod:second/part"), subjects(type, "minecraft:first,mod:second/part"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "*|", "#minecraft:logs|", "#minecraft:logs,#c:ores|", "Not An Id|", "''|", "mod:|", "a:b:c|",
            "#minecraft:logs,minecraft:stone|minecraft:stone",
            "minecraft:stone,Not An Id,,mod:,minecraft:dirt|minecraft:stone minecraft:dirt",
            "#c:ores,a:1,#c:logs,a:2,a:3,a:4,a:5|a:1 a:2 a:3 a:4"})
    void sendsOnlyTheFirstPlainIds(String target, String ids) throws ReflectiveOperationException {
        List<String> expected = ids == null ? List.of() : Stream.of(ids.split(" ")).map("block "::concat).toList();

        assertEquals(expected, subjects(Type.MINE_BLOCK, target));
    }

    @Test
    void sendsNoIdAboveTheLengthLimit() throws ReflectiveOperationException {
        String longest = "a:" + "x".repeat(LevelData.MAX_ID_LENGTH - 2);

        assertEquals(List.of("block " + longest), subjects(Type.MINE_BLOCK, longest + "x," + longest));
    }

    @Test
    void anUnknownTargetLosesOnlyTheSubjects() throws ReflectiveOperationException {
        JsonObject json = read(context(snapshot(day(0, rated(0, false, "hard"))), ALL));

        assertFalse(challenge(json, 0).has("subjects"));
        assertEquals("Mine 9 stone", challenge(json, 0).get("title").getAsString());
        assertEquals("Hard", challenge(json, 0).get("difficulty").getAsString());
    }

    @ParameterizedTest
    @CsvSource({
            "a plain day, 2026-12-23, Europe/Brussels, 2026-12-23T18:30:00Z, 16200",
            "the last part of a second, 2026-12-23, UTC, 2026-12-23T23:59:59.500Z, 0",
            "midnight itself, 2026-12-23, UTC, 2026-12-24T00:00:00Z, 0",
            "a day that is already over, 2026-12-23, UTC, 2026-12-24T09:00:00Z, 0",
            "23 hours at the start of summer time, 2026-03-29, Europe/Brussels, 2026-03-28T23:00:00Z, 82800",
            "25 hours at the end of summer time, 2026-10-25, Europe/Brussels, 2026-10-24T22:00:00Z, 90000",
            "a next day without a midnight, 2018-11-03, America/Sao_Paulo, 2018-11-03T15:00:00Z, 43200"})
    void countsDownToTheEndOfTheShownDay(String name, LocalDate shown, String zone, String now, long seconds)
            throws ReflectiveOperationException {
        Object daily = new Daily(2, 5000, TIERS, ZoneId.of(zone));
        Snapshot snapshot = snapshot(new Day(shown, 0, List.of(MINE)));

        JsonObject json = read(new Context(new Leveling(snapshot), rules(daily, new Presentation(true)), new Tracker(),
                new Coins(), ALL, clock(now)));

        assertEquals(seconds, json.get("resetIn").getAsLong(), name);
    }

    @Test
    void versionsWithoutAClockLoseOnlyTheReset() throws ReflectiveOperationException {
        Snapshot snapshot = snapshot(day(0, MINE));
        JsonObject expected = read(context(snapshot, ALL));
        expected.remove("resetIn");

        assertEquals(expected, read(new OldContext(new Leveling(snapshot), rules(), new Tracker(), new Coins(), ALL)));
    }

    @Test
    void keepsLongTitlesWhole() throws ReflectiveOperationException {
        String title = "Finish " + "a long quest name ".repeat(12).strip();
        Assignment quest = new Assignment(0, "quest", Type.COMPLETE_QUEST, "hidden:long", title, 1, 0, true, 60, 0, false);

        assertEquals(title, challenge(read(context(snapshot(day(0, quest)), ALL)), 0).get("title").getAsString());
    }

    @Test
    void boundsTheSizeOfTheSection() throws ReflectiveOperationException {
        String longText = "x".repeat(10_000);
        String ids = IntStream.range(0, 100).mapToObj(id -> "a:" + (100 + id) + "x".repeat(LevelData.MAX_ID_LENGTH - 5))
                .collect(Collectors.joining(","));
        Object[] many = IntStream.range(0, 100).mapToObj(slot -> new Assignment(slot, "mine", Type.KILL_MOB, ids,
                longText, 64, 0, false, 35, 0, false)).toArray();
        List<Milestone> milestones = IntStream.range(0, 100)
                .mapToObj(level -> new Milestone(10 + level, 500, Collections.nCopies(20, longText), 2, 2, 1)).toList();

        String longestId = "a:" + "x".repeat(LevelData.MAX_ID_LENGTH - 2);
        Cosmetics cosmetics = new Cosmetics(Map.of(longText, new Cosmetic(Category.TRAIL, longText, longText, List.of(), longestId)));

        JsonObject json = read(new Context(new Leveling(snapshot(day(0, many))),
                rules(new Daily(2, 5000), new Presentation(true), milestones, cosmetics), new Tracker(), new Coins(), ALL));

        assertEquals(LevelData.MAX_CHALLENGES, json.getAsJsonArray("challenges").size());
        assertEquals(LevelData.MAX_TEXT_LENGTH, challenge(json, 0).get("title").getAsString().length());
        assertEquals(LevelData.MAX_SUBJECTS, challenge(json, 0).getAsJsonArray("subjects").size());
        assertEquals(LevelData.MAX_MILESTONES, json.getAsJsonArray("milestones").size());
        JsonArray rewards = json.getAsJsonArray("milestones").get(0).getAsJsonObject().getAsJsonArray("rewards");
        assertEquals(LevelData.MAX_REWARDS, rewards.size());
        assertEquals(LevelData.MAX_TEXT_LENGTH, rewards.get(0).getAsString().length());
        assertEquals("{\"kind\":\"TRAIL\",\"resourceId\":\"" + longestId + "\"}",
                json.getAsJsonArray("milestones").get(0).getAsJsonObject().get("icon").toString());
        assertTrue(json.toString().length() < 30_000, () -> "characters: " + json.toString().length());
    }

    private static JsonObject read(Object context) throws ReflectiveOperationException {
        return read(context, Optional::empty);
    }

    private static JsonObject read(Object context, LevelData.Source pausedNotice) throws ReflectiveOperationException {
        JsonObject json = new JsonObject();
        LevelData.addDaily(json, context, PLAYER, type -> "test:" + type.toString().toLowerCase(Locale.ROOT), pausedNotice);
        return json;
    }

    private static JsonObject challenge(JsonObject json, int index) {
        return json.getAsJsonArray("challenges").get(index).getAsJsonObject();
    }

    private static List<String> subjects(Type type, String target) throws ReflectiveOperationException {
        JsonObject challenge = challenge(read(context(snapshot(day(0, aimed(type, target))), ALL)), 0);
        return !challenge.has("subjects") ? List.of() : challenge.getAsJsonArray("subjects").asList().stream()
                .map(subject -> subject.getAsJsonObject().get("kind").getAsString() + ' '
                        + subject.getAsJsonObject().get("id").getAsString()).toList();
    }

    private static Assignment aimed(Type type, String target) {
        return new Assignment(0, "mine", type, target, "Do something", 64, 12, false, 35, 0, false);
    }

    /** The milestone that gives this cosmetic first. */
    private static JsonObject unlocking(Object cosmetic) throws ReflectiveOperationException {
        Rules rules = rules(new Daily(2, 5000), new Presentation(true),
                List.of(new Milestone(10, 500, List.of("prize", "sparkle"), 2, 3, 1)), new Cosmetics(Map.of("prize", cosmetic)));
        JsonObject json = read(new Context(new Leveling(snapshot(day(0))), rules, new Tracker(), new Coins(), ALL));
        return json.getAsJsonArray("milestones").get(0).getAsJsonObject();
    }

    private static JsonObject badge(String text, List<?> colors) throws ReflectiveOperationException {
        return unlocking(new Cosmetic(Category.BADGE, "Prize", text, colors, "")).getAsJsonObject("icon");
    }

    private static JsonObject resource(Category category, String resourceId) throws ReflectiveOperationException {
        return unlocking(new Cosmetic(category, "Prize", "", List.of(), resourceId)).getAsJsonObject("icon");
    }

    private static JsonElement icon(Milestone milestone, Integrations integrations) throws ReflectiveOperationException {
        return read(ahead(List.of(milestone), integrations)).getAsJsonArray("milestones").get(0).getAsJsonObject().get("icon");
    }

    private static Clock clock(String now) {
        return Clock.fixed(Instant.parse(now), ZoneOffset.UTC);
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
        return rules(daily, presentation, List.of(new Milestone(10, 500, List.of("sparkle"), 2, 0, 1)));
    }

    private static Rules rules(Object daily, Object presentation, List<Milestone> milestones) {
        return rules(daily, presentation, milestones, CATALOG);
    }

    private static Rules rules(Object daily, Object presentation, List<Milestone> milestones, Cosmetics cosmetics) {
        return new Rules(new Config(new Xp(600), daily, presentation), new Progression(200, milestones), cosmetics);
    }

    private static Context ahead(List<Milestone> milestones, Integrations integrations) {
        return new Context(new Leveling(snapshot(day(0))), rules(new Daily(2, 5000), new Presentation(true), milestones),
                new Tracker(), new Coins(), integrations);
    }

    private static Context context(Object snapshot, Integrations integrations) {
        return new Context(new Leveling(snapshot), rules(), new Tracker(), new Coins(), integrations);
    }

    private static Context context(Object snapshot, Object daily) {
        return new Context(new Leveling(snapshot), rules(daily, new Presentation(true)), new Tracker(), new Coins(), ALL);
    }

    public enum Type { CRAFT_ITEM, OBTAIN_ITEM, MINE_BLOCK, KILL_MOB, ACTIVE_TIME, CATCH_POKEMON, CATCH_TYPE, COMPLETE_QUEST }

    public enum Tier { EASY }

    public enum XpSource { LOGIN, MINING }

    public record Assignment(int slot, String templateId, Type type, String target, String description, int required,
                             int progress, boolean bonus, long xpReward, long coinReward, boolean paid) {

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

    public enum Category { TITLE, BADGE, NAME_GRADIENT, TRAIL, JOIN_MESSAGE, LEAVE_MESSAGE, DEATH_MESSAGE, LEVEL_UP_EFFECT, LATER_CATEGORY }

    public record Loadout(Map<Category, String> equipped) {

        public Optional<String> equipped(Category category) {
            return Optional.ofNullable(equipped.get(category));
        }
    }

    public record OldSnapshot(View view, Optional<Day> today, Optional<XpToday> xpToday) { }

    public record Context(Leveling leveling, Rules rules, Object challengeTracker, Object coins, Integrations integrations, Clock clock) {

        public Context(Leveling leveling, Rules rules, Object challengeTracker, Object coins, Integrations integrations) {
            this(leveling, rules, challengeTracker, coins, integrations, EVENING);
        }
    }

    public record OldContext(Leveling leveling, Rules rules, Object challengeTracker, Object coins, Integrations integrations) { }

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

    public record Daily(int totalRerollsPerDay, long rerollPrice, Map<String, Reward> tierRewards, ZoneId zone) {

        public Daily(int totalRerollsPerDay, long rerollPrice) {
            this(totalRerollsPerDay, rerollPrice, TIERS);
        }

        public Daily(int totalRerollsPerDay, long rerollPrice, Map<String, Reward> tierRewards) {
            this(totalRerollsPerDay, rerollPrice, tierRewards, ZoneOffset.UTC);
        }

        public int freeRerollsPerDay() {
            return 1;
        }

        public boolean isFreeReroll(int used) {
            return used < 1;
        }

        public String tierFor(String templateId) {
            return templateId.equals("mine") ? "expert" : "medium";
        }
    }

    public record Rerolls(int freeRerollsPerDay, int rerollsPerDay, long rerollPrice) {

        public ZoneId zone() {
            return ZoneOffset.UTC;
        }

        public int totalRerollsPerDay() {
            return freeRerollsPerDay + rerollsPerDay;
        }

        public boolean isFreeReroll(int used) {
            return used < freeRerollsPerDay;
        }
    }

    public record UncountedRerolls(int totalRerollsPerDay, long rerollPrice) {

        public ZoneId zone() {
            return ZoneOffset.UTC;
        }

        public boolean isFreeReroll(int used) {
            return used < 1;
        }
    }

    public record OldDaily(int totalRerollsPerDay, long rerollPrice) {

        public int freeRerollsPerDay() {
            return 1;
        }

        public ZoneId zone() {
            return ZoneOffset.UTC;
        }

        public boolean isFreeReroll(int used) {
            return used < 1;
        }
    }

    public record UnnamedTiers(int totalRerollsPerDay, long rerollPrice, Map<String, Reward> tierRewards) {

        public int freeRerollsPerDay() {
            return 1;
        }

        public ZoneId zone() {
            return ZoneOffset.UTC;
        }

        public boolean isFreeReroll(int used) {
            return used < 1;
        }
    }

    public record Progression(int maxLevel, List<Milestone> milestones) {

        public List<Milestone> milestonesBetween(int fromExclusive, int toInclusive) {
            return milestones.stream().filter(m -> m.level() > fromExclusive && m.level() <= toInclusive).toList();
        }
    }

    public record Milestone(int level, long coins, List<String> cosmeticIds, int claimChunks, int forceLoadChunks, int homes) { }

    public record Cosmetics(Map<String, Object> catalog) {

        public Optional<Object> find(String id) {
            return Optional.ofNullable(catalog.get(id));
        }
    }

    public record Cosmetic(Category category, String displayName, String text, List<?> colors, String resourceId) { }

    public record OldCosmetic(Category category, String displayName) { }

    public record UncategorizedCosmetic(String displayName) { }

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
