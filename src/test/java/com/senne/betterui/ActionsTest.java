package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionsTest {
    private static final ResourceLocation DIMENSION = ResourceLocation.parse("minecraft:overworld");
    private static final String TELEPORT = "betterrtp random";
    private static final String MENU = "betterrtp";

    @Test
    void aFreeRandomTeleportStartsDirectly() {
        assertEquals(TELEPORT, command(controller(new RtpDataTest.Settings(() -> 0L), true)));
        assertEquals(TELEPORT, command(controller(new RtpDataTest.Settings(() -> 2500L), false)));
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2500, Long.MAX_VALUE, -1})
    void aPaidOrImpossiblePriceOpensTheMenu(long price) {
        assertEquals(MENU, command(controller(new RtpDataTest.Settings(() -> price), true)));
    }

    @Test
    void aReloadAfterTheSnapshotDecidesByTheNewPrice() throws ReflectiveOperationException {
        AtomicLong price = new AtomicLong();
        Object controller = controller(new RtpDataTest.Settings(price::get), true);
        JsonObject shown = section(controller);
        assertEquals(TELEPORT, command(controller));

        price.set(2500);
        assertTrue(Actions.isRandomFree(shown), "the player still sees the old price");
        assertEquals(MENU, command(controller));

        price.set(0);
        assertEquals(TELEPORT, command(controller));
    }

    @Test
    void anEconomyThatAppearsMakesTheConfiguredPriceCount() {
        AtomicBoolean economy = new AtomicBoolean();
        Object controller = new RtpDataTest.Controller(
                new RtpDataTest.Settings(() -> 2500L), () -> new RtpDataTest.Economy(economy::get));
        assertEquals(TELEPORT, command(controller));

        economy.set(true);
        assertEquals(MENU, command(controller));
    }

    @Test
    void anUnreadablePriceOpensTheMenu() {
        assertEquals(MENU, command(new RtpDataTest.ControllerWithoutLinks()));
        assertEquals(MENU, command(controller(new RtpDataTest.SettingsWithoutPrice(), true)));
        assertEquals(MENU, command(controller(new RtpDataTest.MalformedSettings("0"), true)));
        assertEquals(MENU, command(controller(new RtpDataTest.MalformedSettings(null), true)));
    }

    @Test
    void anUnreadableControllerOpensTheMenu() {
        assertEquals(MENU, command(new RtpDataTest.ControllerWithoutCooldown()));
        assertEquals(MENU, Actions.randomCommand(player -> {
            throw new ClassNotFoundException("com.betterrtp.mc.Controller");
        }, null));
        assertEquals(MENU, Actions.randomCommand(player -> {
            throw new IllegalStateException("not running");
        }, null));
        assertEquals(MENU, Actions.randomCommand(player -> {
            throw new NoClassDefFoundError("com/betterrtp/mc/Controller");
        }, null));
    }

    @Test
    void aDisabledRandomTeleportKeepsTheRefusalOfTheCommandOnlyWhenFree() {
        assertEquals(TELEPORT, command(controller(new DisabledFreeSettings(), true)));
        assertEquals(MENU, command(controller(new RtpDataTest.BlockedSettings(), true)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}", "{\"randomPrice\":null}", "{\"randomPrice\":0}", "{\"randomPrice\":[]}", "{\"randomPrice\":{}}",
        "{\"randomPrice\":{\"amount\":null}}", "{\"randomPrice\":{\"amount\":\"0\"}}", "{\"randomPrice\":{\"amount\":false}}",
        "{\"randomPrice\":{\"amount\":[0]}}", "{\"randomPrice\":{\"amount\":-1}}", "{\"randomPrice\":{\"amount\":0.5}}",
        "{\"randomPrice\":{\"amount\":1}}", "{\"randomPrice\":{\"amount\":9223372036854775808}}"
    })
    void onlyANumericZeroIsFree(String rtp) {
        assertFalse(Actions.isRandomFree(JsonParser.parseString(rtp).getAsJsonObject()));
    }

    @Test
    void aMissingSectionIsNotFreeAndAZeroIs() {
        assertFalse(Actions.isRandomFree(null));
        assertTrue(Actions.isRandomFree(JsonParser.parseString("{\"randomPrice\":{\"amount\":0}}").getAsJsonObject()));
    }

    private static String command(Object controller) {
        return Actions.randomCommand(player -> Actions.isRandomFree(section(controller)), null);
    }

    private static JsonObject section(Object controller) throws ReflectiveOperationException {
        return RtpData.section(controller, RtpDataTest.Destination.class, null, DIMENSION);
    }

    private static Object controller(Object settings, boolean economy) {
        return new RtpDataTest.Controller(settings, () -> new RtpDataTest.Economy(() -> economy));
    }

    public static final class DisabledFreeSettings {
        public boolean blocked(RtpDataTest.Destination destination) {
            return true;
        }

        public long price(RtpDataTest.Destination destination) {
            return 0;
        }
    }
}
