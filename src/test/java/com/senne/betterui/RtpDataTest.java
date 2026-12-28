package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RtpDataTest {
    private static final ResourceLocation DIMENSION = ResourceLocation.parse("minecraft:the_nether");
    private static final Economy INSTALLED = new Economy(() -> true);
    private static final Economy ABSENT = new Economy(() -> false);

    @Test
    void absentModHasNoSection() {
        assertThrows(ClassNotFoundException.class, () -> RtpData.read(null));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 2500, Long.MAX_VALUE})
    void sendsTheConfiguredPriceWithAnEconomy(long price) throws ReflectiveOperationException {
        assertSection(price(price), new Controller(new Settings(() -> price), () -> INSTALLED));
    }

    @Test
    void everyTeleportIsFreeWithoutAnEconomy() throws ReflectiveOperationException {
        assertSection(price(0), new Controller(new Settings(() -> 2500L), () -> ABSENT));
    }

    @Test
    void negativePriceIsUnknown() throws ReflectiveOperationException {
        assertUnknown(new Controller(new Settings(() -> -1L), () -> INSTALLED));
    }

    @Test
    void failingPriceIsUnknown() throws ReflectiveOperationException {
        assertUnknown(new Controller(new Settings(RtpDataTest::fail), () -> INSTALLED));
    }

    @Test
    void failingEconomyIsUnknown() throws ReflectiveOperationException {
        assertUnknown(new Controller(new Settings(() -> 0L), () -> new Economy(RtpDataTest::fail)));
        assertUnknown(new Controller(new Settings(() -> 0L), RtpDataTest::fail));
    }

    @Test
    void missingValuesAreUnknown() throws ReflectiveOperationException {
        assertUnknown(new Controller(new Settings(() -> 0L), () -> null));
        assertUnknown(new Controller(new Settings(() -> 0L), () -> new MalformedEconomy(null)));
        assertUnknown(new Controller(new MalformedSettings(null), () -> INSTALLED));
    }

    @Test
    void valuesOfAnotherTypeAreUnknown() throws ReflectiveOperationException {
        assertUnknown(new Controller(new Settings(() -> 0L), () -> new MalformedEconomy("false")));
        assertUnknown(new Controller(new MalformedSettings("0"), () -> INSTALLED));
        assertUnknown(new Controller(new MalformedSettings(0.5), () -> INSTALLED));
    }

    @Test
    void missingMethodsAreUnknown() throws ReflectiveOperationException {
        assertUnknown(new ControllerWithoutLinks());
        assertUnknown(new Controller(new Settings(() -> 0L), Object::new));
        assertUnknown(new Controller(new SettingsWithoutPrice(), () -> INSTALLED));
    }

    @Test
    void blockedRandomTeleportKeepsItsPriceAndCooldown() throws ReflectiveOperationException {
        JsonObject json = section(new Controller(new BlockedSettings(), () -> INSTALLED));

        assertEquals(JsonParser.parseString("{\"dimensions\":[],\"cooldown\":37,\"randomPrice\":{\"amount\":10}}"), json);
    }

    @Test
    void failuresOutsideThePriceStillDropTheSection() {
        assertThrows(NoSuchMethodException.class, () -> section(new ControllerWithoutCooldown()));
    }

    private static void assertUnknown(Object controller) throws ReflectiveOperationException {
        assertFalse(section(controller).getAsJsonObject("randomPrice").has("amount"));
        assertSection(new JsonObject(), controller);
    }

    private static void assertSection(JsonObject randomPrice, Object controller) throws ReflectiveOperationException {
        JsonObject expected = JsonParser.parseString(
                "{\"dimensions\":[{\"name\":\"The Nether\",\"id\":\"minecraft:the_nether\"}],\"cooldown\":37}").getAsJsonObject();
        expected.add("randomPrice", randomPrice);
        assertEquals(expected.toString(), section(controller).toString());
    }

    private static JsonObject section(Object controller) throws ReflectiveOperationException {
        return RtpData.section(controller, Destination.class, null, DIMENSION);
    }

    private static JsonObject price(long amount) {
        JsonObject json = new JsonObject();
        json.addProperty("amount", amount);
        return json;
    }

    private static <T> T fail() {
        throw new IllegalStateException("not available");
    }

    public record Destination(String id) {
        public static Destination random() {
            return new Destination("betterrtp:random");
        }
    }

    public record Controller(Object settings, Supplier<Object> source) {
        public Object links() {
            return source.get();
        }

        public int remaining(ServerPlayer p) {
            return 37;
        }
    }

    public static final class ControllerWithoutLinks {
        public Object settings() {
            return new Settings(() -> 0L);
        }

        public int remaining(ServerPlayer p) {
            return 37;
        }
    }

    public static final class ControllerWithoutCooldown {
        public Object settings() {
            return new Settings(() -> 0L);
        }

        public Object links() {
            return INSTALLED;
        }
    }

    public record Economy(Supplier<Boolean> installed) {
        public boolean economy() {
            return installed.get();
        }
    }

    public record MalformedEconomy(Object economy) {
    }

    public record Settings(Supplier<Long> configured) {
        public boolean blocked(Destination destination) {
            return false;
        }

        public long price(Destination destination) {
            assertEquals(Destination.random(), destination);
            return configured.get();
        }
    }

    public record MalformedSettings(Object configured) {
        public boolean blocked(Destination destination) {
            return false;
        }

        public Object price(Destination destination) {
            return configured;
        }
    }

    public static final class SettingsWithoutPrice {
        public boolean blocked(Destination destination) {
            return false;
        }
    }

    public static final class BlockedSettings {
        public boolean blocked(Destination destination) {
            return true;
        }

        public long price(Destination destination) {
            return 10;
        }
    }
}
