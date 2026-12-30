package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoticesTest {
    private static final String EVENTS = "com.betterevents.NoticePreferences";
    private static final String LEVELING = "com.betterleveling.presentation.NoticePreferences";
    private static final String ECONOMY = "com.simpleeconomy.command.NoticePreferences";
    private static final String LIMITS = "com.betterlimits.mc.NoticePreferences";
    private static final String UPDATES = "ui.updates";
    private static final String BAR = "event.bar";
    private static final String UNKNOWN = "event.not_known_yet";
    private static final String SAVED = "betterui_notices";
    private static final LagData.ClassSource NO_MODS = classes(Map.of());

    private ServerPlayer player;

    /** Stands in for the class of Better-Events, which answers with what the player really gets. */
    public static final class EventNotices {
        private static ServerPlayer asked;

        public static Map<String, Boolean> notices(ServerPlayer player) {
            asked = player;
            return Map.of("event.popup", Notices.wants(player, "event.popup", true), BAR, Notices.wants(player, BAR, true));
        }
    }

    public static final class LimitNotices {
        public static Map<String, Boolean> notices(ServerPlayer player) {
            return Map.of("limits.usage", false);
        }
    }

    /** Answers with anything, or fails. */
    public static final class OddNotices {
        private static Object answer;
        private static RuntimeException failure;

        public static Object notices(ServerPlayer player) {
            if (failure != null) {
                throw failure;
            }
            return answer;
        }
    }

    public static final class OtherSignature {
        public static Map<String, Boolean> notices() {
            return Map.of(BAR, false);
        }
    }

    public static final class NotStatic {
        public Map<String, Boolean> notices(ServerPlayer player) {
            return Map.of(BAR, false);
        }
    }

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        player = player();
        EventNotices.asked = null;
        OddNotices.answer = null;
        OddNotices.failure = null;
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"event.not_known_yet | {}", "shop.sales | [1]", "shop.sales | {", "shop.sales | ''"})
    void aNoticeThatNoModCanDrawIsNotSent(String kind, String json) {
        assertFalse(Notices.show(player, kind, json));
    }

    @Test
    void aNoticeThatIsSwitchedOffIsNotSent() {
        Notices.set(player, "shop.sales", false);

        assertFalse(Notices.show(player, "shop.sales", "{}"));
    }

    static ServerPlayer player() throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return (ServerPlayer) ((Unsafe) unsafe.get(null)).allocateInstance(ServerPlayer.class);
    }

    private static LagData.ClassSource classes(Map<String, Class<?>> found) {
        return name -> {
            Class<?> type = found.get(name);
            if (type == null) {
                throw new ClassNotFoundException(name);
            }
            return type;
        };
    }

    @Test
    void readingNeverSavesAnything() {
        assertTrue(Notices.wants(player, BAR, true));
        assertFalse(Notices.wants(player, BAR, false));
        Notices.kinds(player);
        Notices.read(player);

        assertTrue(player.getPersistentData().isEmpty());
    }

    @Test
    void aChoiceIsKeptNextToOtherDataAndSurvivesARespawn() throws ReflectiveOperationException {
        CompoundTag persisted = new CompoundTag();
        persisted.putLong("betterui_reminder_after", 7);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);

        Notices.set(player, BAR, false);

        CompoundTag saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        assertEquals(7, saved.getLong("betterui_reminder_after"));
        assertFalse(Notices.wants(player, BAR, true));
        // NeoForge copies exactly this part to the new player.
        ServerPlayer respawned = player();
        respawned.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved.copy());
        assertFalse(Notices.wants(respawned, BAR, true));
    }

    @Test
    void quietBringsTheEarlierChoiceBack() {
        Notices.set(player, BAR, false);
        Notices.setQuiet(player, true);
        assertFalse(Notices.wants(player, UPDATES, true));
        assertFalse(Notices.wants(player, BAR, true));

        Notices.setQuiet(player, false);
        assertTrue(Notices.wants(player, UPDATES, true));
        assertFalse(Notices.wants(player, BAR, true));
    }

    @Test
    void theDefaultLeavesNothingBehind() {
        Notices.setQuiet(player, true);
        assertTrue(player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains(SAVED));

        Notices.setQuiet(player, false);
        assertFalse(player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains(SAVED));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "bar", "Event.bar", "event.bar off", "event.a_name_that_is_far_too_long"})
    void anInvalidIdIsNotSaved(String id) {
        Notices.set(player, id, false);

        assertTrue(player.getPersistentData().isEmpty());
        assertTrue(Notices.wants(player, id, true));
    }

    @ParameterizedTest
    @EnumSource(NoticeKind.class)
    void everyKnownKindFollowsTheChoiceAndQuiet(NoticeKind kind) {
        Notices.set(player, kind.id(), false);
        assertFalse(Notices.wants(player, kind.id(), true));
        Notices.set(player, kind.id(), true);
        assertTrue(Notices.wants(player, kind.id(), false));

        Notices.setQuiet(player, true);
        assertFalse(Notices.wants(player, kind.id(), true));
        Notices.set(player, kind.id(), true);
        assertTrue(Notices.wants(player, kind.id(), false));
    }

    @Test
    void aKindOfANewerModFollowsItsFallbackEvenWhenQuiet() {
        Notices.set(player, UNKNOWN, false);
        assertTrue(player.getPersistentData().isEmpty());
        assertFallback();

        Notices.setQuiet(player, true);
        CompoundTag before = player.getPersistentData().copy();
        assertFallback();
        Notices.set(player, UNKNOWN, true);
        assertEquals(before, player.getPersistentData());
        assertFallback();
    }

    @Test
    void aChoiceOfANewerVersionHasNoEffectHereButIsKeptForLater() {
        NoticeChoice newer = NoticeChoice.DEFAULT.with(UNKNOWN, false).with(BAR, false);
        save(newer);
        assertFallback();
        Notices.set(player, BAR, true);
        assertEquals(newer.with(BAR, true), saved());

        NoticeChoice quiet = newer.withQuiet(true).with(UNKNOWN, true);
        save(quiet);
        assertFallback();
        Notices.set(player, BAR, true);
        assertEquals(quiet.with(BAR, true), saved());
        Notices.setQuiet(player, false);
        assertEquals(newer, saved());
    }

    private void assertFallback() {
        assertTrue(Notices.wants(player, UNKNOWN, true));
        assertFalse(Notices.wants(player, UNKNOWN, false));
    }

    private void save(NoticeChoice choice) {
        CompoundTag persisted = new CompoundTag();
        persisted.put(SAVED, choice.save());
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    private NoticeChoice saved() {
        return NoticeChoice.load(player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(SAVED));
    }

    @Test
    void brokenPlayerDataCountsAsNoChoiceAndIsReplaced() {
        CompoundTag persisted = new CompoundTag();
        persisted.putString(SAVED, "broken");
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        assertTrue(Notices.wants(player, BAR, true));
        Notices.set(player, BAR, false);
        assertFalse(Notices.wants(player, BAR, true));

        player.getPersistentData().putInt(Player.PERSISTED_NBT_TAG, 3);
        assertTrue(Notices.wants(player, BAR, true));
        Notices.set(player, BAR, false);
        assertFalse(Notices.wants(player, BAR, true));
    }

    @Test
    void withoutOtherModsOnlyTheUpdateNoticeIsThere() {
        assertEquals(Map.of(UPDATES, true), Notices.kinds(player, NO_MODS));

        Notices.set(player, UPDATES, false);
        assertEquals(Map.of(UPDATES, false), Notices.kinds(player, NO_MODS));
    }

    @Test
    void eachInstalledModAddsItsOwnKinds() {
        Notices.set(player, BAR, false);

        Map<String, Boolean> kinds = Notices.kinds(player, classes(Map.of(EVENTS, EventNotices.class, LIMITS, LimitNotices.class)));

        assertEquals(Map.of(UPDATES, true, "event.popup", true, BAR, false, "limits.usage", false), kinds);
        assertSame(player, EventNotices.asked);
    }

    @Test
    void anOlderModOffersOnlyTheKindsThatItObeys() {
        Notices.set(player, BAR, false);
        OddNotices.answer = Map.of("event.popup", true);

        assertEquals(Map.of(UPDATES, true, "event.popup", true), Notices.kinds(player, classes(Map.of(EVENTS, OddNotices.class))));
        assertFalse(Notices.wants(player, BAR, true), "the choice stays for when the mod is updated");
    }

    @Test
    void aNewerModOffersOnlyTheKindsThatAreKnownHere() {
        OddNotices.answer = Map.of(UNKNOWN, false, "future.unavailable", true, BAR, false);

        assertEquals(Map.of(UPDATES, true, BAR, false), Notices.kinds(player, classes(Map.of(EVENTS, OddNotices.class))));
    }

    @Test
    void malformedEntriesAreSkipped() {
        Map<Object, Object> answer = new HashMap<>();
        answer.put(null, true);
        answer.put(3, true);
        answer.put("shop.sales", null);
        answer.put("shop.orders", "false");
        answer.put("Shop Orders", false);
        answer.put("shop.a_name_that_is_far_far_too_long", false);
        answer.put(UPDATES, false);
        answer.put("inbox.items", false);
        OddNotices.answer = answer;

        assertEquals(Map.of(UPDATES, true, "inbox.items", false),
                Notices.kinds(player, classes(Map.of(ECONOMY, OddNotices.class))));
    }

    @Test
    void oneModCannotSendAnEndlessList() {
        Map<String, Boolean> endless = IntStream.range(0, 500).boxed().collect(Collectors.toMap(NoticesTest::kind, i -> false));
        endless.put("shop.sales", false);
        OddNotices.answer = endless;

        assertEquals(Map.of(UPDATES, true, "shop.sales", false),
                Notices.kinds(player, classes(Map.of(ECONOMY, OddNotices.class))));
    }

    @Test
    void aBrokenModNeverHidesTheOthers() {
        OddNotices.failure = new IllegalStateException("broken");
        assertOnlyLimits(OddNotices.class);
        OddNotices.failure = null;
        assertOnlyLimits(OddNotices.class);
        OddNotices.answer = "all on";
        assertOnlyLimits(OddNotices.class);
        assertOnlyLimits(OtherSignature.class);
        assertOnlyLimits(NotStatic.class);
        assertOnlyLimits(Object.class);
    }

    private void assertOnlyLimits(Class<?> broken) {
        assertEquals(Map.of(UPDATES, true, "limits.usage", false),
                Notices.kinds(player, classes(Map.of(EVENTS, broken, LEVELING, broken, LIMITS, LimitNotices.class))));
    }

    @Test
    void theSnapshotCarriesWhatCountsNow() {
        assertEquals(json("{'quiet':false,'kinds':{'ui.updates':true}}"), section());

        Notices.setQuiet(player, true);
        assertEquals(json("{'quiet':true,'kinds':{'ui.updates':false}}"), section());

        Notices.set(player, UPDATES, true);
        assertEquals(json("{'quiet':true,'kinds':{'ui.updates':true}}"), section());
    }

    private JsonObject section() {
        return Bridge.snapshot(player).getAsJsonObject("notices");
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject();
    }

    private static String kind(int index) {
        return "test." + (char) ('a' + index / 26) + (char) ('a' + index % 26);
    }
}
