package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EconomyDataTest {
    private static final long RESET = 1_798_498_800_000L;

    @BeforeEach
    void reset() {
        DailyBridge.status = Map.of();
        DailyBridge.failure = null;
    }

    @Test
    void reportsAMissingModAsAbsent() {
        assertThrows(ClassNotFoundException.class, () -> EconomyData.read(null));
    }

    @Test
    void mirrorsEveryValueWithItsOwnKeyAndType() {
        DailyBridge.status = with("payoutMayBeBlocked", true);

        JsonObject economy = read(DailyBridge.class.getName());

        assertEquals(JsonParser.parseString("""
                {"claimed":false,"currentStreak":6,"day":7,"cycleDay":7,"cycleLength":7,"reward":"570 coins",
                "bonus":"500 coins","zone":"Europe/Brussels","nextResetAt":1798498800000,"nextClaimAt":1798498800000,
                "resetOnMissedDay":true,"effectiveGrace":1,"usesGrace":false,"payoutMayBeBlocked":true}"""),
                JsonParser.parseString(economy.get("daily").toString()));
        assertRestIsIntact(economy);
    }

    @ParameterizedTest
    @ValueSource(strings = {"bonus", "payoutMayBeBlocked"})
    void leavesOutAnOptionalValueThatWasNotSent(String key) {
        Map<String, Object> status = with("payoutMayBeBlocked", false);
        status.remove(key);
        DailyBridge.status = status;

        JsonObject daily = HubData.section(read(DailyBridge.class.getName()), "daily");

        assertEquals(status.keySet(), daily.keySet());
    }

    @Test
    void keepsAnUnblockedPayoutApartFromAnUnknownOne() {
        DailyBridge.status = with("payoutMayBeBlocked", false);

        assertFalse(HubData.section(read(DailyBridge.class.getName()), "daily").get("payoutMayBeBlocked").getAsBoolean());
    }

    @Test
    void ignoresValuesOfANewerServer() {
        DailyBridge.status = with("somethingNew", new Object());

        JsonObject daily = HubData.section(read(DailyBridge.class.getName()), "daily");

        assertEquals(status().keySet(), daily.keySet());
    }

    @Test
    void hasNoDailyRewardWhileTheStatusIsEmpty() {
        assertUnavailable(DailyBridge.class.getName());
    }

    @Test
    void survivesAnAbsentStatus() {
        DailyBridge.status = null;

        assertUnavailable(DailyBridge.class.getName());
    }

    @Test
    void survivesAServerWithoutTheBridge() {
        assertUnavailable("com.simpleeconomy.command.DailyRewardBridge");
    }

    @Test
    void survivesABridgeWithoutTheMethod() {
        assertUnavailable(EmptyBridge.class.getName());
    }

    @Test
    void survivesABridgeWithAnotherAnswer() {
        assertUnavailable(TextBridge.class.getName());
    }

    @Test
    void survivesAFailingBridge() {
        DailyBridge.failure = new IllegalStateException("broken");

        assertUnavailable(DailyBridge.class.getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"claimed", "currentStreak", "day", "cycleDay", "cycleLength", "reward", "zone", "nextResetAt",
        "nextClaimAt", "resetOnMissedDay", "effectiveGrace", "usesGrace"})
    void leavesOutAnIncompleteStatus(String missing) {
        Map<String, Object> status = status();
        status.remove(missing);
        DailyBridge.status = status;

        assertUnavailable(DailyBridge.class.getName());
    }

    @ParameterizedTest
    @MethodSource("invalidValues")
    void leavesOutAStatusWithAnInvalidValue(String key, Object value) {
        DailyBridge.status = with(key, value);

        assertUnavailable(DailyBridge.class.getName());
    }

    static Stream<Arguments> invalidValues() {
        return Stream.of(
                Arguments.of("claimed", "false"),
                Arguments.of("currentStreak", -1),
                Arguments.of("currentStreak", 6L),
                Arguments.of("day", 0),
                Arguments.of("cycleDay", 0),
                Arguments.of("cycleDay", 8),
                Arguments.of("cycleLength", 0),
                Arguments.of("reward", 570L),
                Arguments.of("reward", " "),
                Arguments.of("bonus", 500L),
                Arguments.of("bonus", ""),
                Arguments.of("zone", ""),
                Arguments.of("nextResetAt", 1),
                Arguments.of("nextResetAt", 0L),
                Arguments.of("nextClaimAt", -1L),
                Arguments.of("resetOnMissedDay", 1),
                Arguments.of("effectiveGrace", -1),
                Arguments.of("usesGrace", "no"),
                Arguments.of("payoutMayBeBlocked", "maybe"),
                Arguments.of("payoutMayBeBlocked", null));
    }

    private static void assertUnavailable(String bridge) {
        JsonObject economy = read(bridge);

        assertFalse(economy.has("daily"));
        assertRestIsIntact(economy);
    }

    private static void assertRestIsIntact(JsonObject economy) {
        assertEquals("1,250 coins", HubData.string(economy, "balance"));
        assertTrue(economy.get("top").isJsonArray());
        assertEquals("Player 1", HubData.string(HubData.objects(economy, "top").getFirst(), "name"));
    }

    private static JsonObject read(String bridge) {
        JsonObject economy = JsonParser.parseString("""
                {"balance":"1,250 coins","top":[{"name":"Player 1","value":"9,000 coins"}]}""").getAsJsonObject();
        EconomyData.addDaily(economy, bridge, null);
        return economy;
    }

    private static Map<String, Object> with(String key, Object value) {
        Map<String, Object> status = status();
        status.put(key, value);
        return status;
    }

    private static Map<String, Object> status() {
        return new HashMap<>(Map.ofEntries(
                Map.entry("claimed", false),
                Map.entry("currentStreak", 6),
                Map.entry("day", 7),
                Map.entry("cycleDay", 7),
                Map.entry("cycleLength", 7),
                Map.entry("reward", "570 coins"),
                Map.entry("bonus", "500 coins"),
                Map.entry("zone", "Europe/Brussels"),
                Map.entry("nextResetAt", RESET),
                Map.entry("nextClaimAt", RESET),
                Map.entry("resetOnMissedDay", true),
                Map.entry("effectiveGrace", 1),
                Map.entry("usesGrace", false)));
    }

    // The stubs mirror the public method of SimpleEconomy that the bridge reflects.
    public static final class DailyBridge {
        private static Map<String, Object> status;
        private static RuntimeException failure;

        public static Map<String, Object> status(ServerPlayer player) {
            if (failure != null) {
                throw failure;
            }
            return status;
        }
    }

    public static final class EmptyBridge {
    }

    public static final class TextBridge {
        public static String status(ServerPlayer player) {
            return "ready";
        }
    }
}
