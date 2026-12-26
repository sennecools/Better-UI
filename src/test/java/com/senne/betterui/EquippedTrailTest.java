package com.senne.betterui;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EquippedTrailTest {
    private static final String FLAME = "minecraft:flame";
    private static final String HEART = "minecraft:heart";
    private static final String LEGACY = "{\"leveling\":{\"level\":12}}";
    private static final String WITHOUT_TRAIL = "{\"leveling\":{\"level\":12,\"trailsEnabled\":true}}";
    private static final String WITH_FLAME = "{\"leveling\":{\"trailsEnabled\":true,\"trailParticle\":\"minecraft:flame\"}}";
    private static final String TRAILS_OFF = "{\"leveling\":{\"trailsEnabled\":false}}";

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterEach
    void leaveServer() {
        ClientUi.onLoggingOut(null);
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void nothingIsEquippedAtTheStartOfASession() {
        assertEquals("", EquippedTrail.current(""));
        assertEquals("", EquippedTrail.current(null));
        assertEquals(FLAME, EquippedTrail.current(FLAME));
    }

    @ParameterizedTest
    @ValueSource(strings = {LEGACY, "{}", "{\"leveling\":[]}", "{\"leveling\":{\"trailsEnabled\":\"yes\"}}", "[]", "{"})
    void snapshotsWithoutTrailSupportKeepWhatTheWardrobeShowed(String json) {
        EquippedTrail.observe(FLAME);
        ClientUi.snapshot(json);
        assertEquals(FLAME, EquippedTrail.current(""));
        assertEquals(FLAME, EquippedTrail.current(null));
    }

    @Test
    void theWardrobeCanUnequipOnALegacyServer() {
        EquippedTrail.observe(FLAME);
        EquippedTrail.observe(HEART);
        assertEquals(HEART, EquippedTrail.current(""));
        EquippedTrail.observe("");
        ClientUi.snapshot(LEGACY);
        assertEquals("", EquippedTrail.current(""));
    }

    @Test
    void anAuthoritativeSnapshotWithoutATrailClearsTheObservedOne() {
        EquippedTrail.observe(FLAME);
        ClientUi.snapshot(WITHOUT_TRAIL);
        assertEquals("", EquippedTrail.current(""));
        ClientUi.snapshot(LEGACY);
        assertEquals("", EquippedTrail.current(""));
    }

    @Test
    void anAuthoritativeTrailReplacesTheObservedOne() {
        EquippedTrail.observe(HEART);
        ClientUi.snapshot(WITH_FLAME);
        assertEquals(FLAME, EquippedTrail.current(FLAME));
        assertEquals(FLAME, EquippedTrail.current(""));
    }

    @Test
    void aChangeInTheWardrobeShowsBeforeTheNextSnapshot() {
        ClientUi.snapshot(WITH_FLAME);
        EquippedTrail.observe(HEART);
        assertEquals(HEART, EquippedTrail.current(FLAME));
        EquippedTrail.observe("");
        assertEquals("", EquippedTrail.current(FLAME));
        ClientUi.snapshot(WITH_FLAME);
        assertEquals(FLAME, EquippedTrail.current(FLAME));
    }

    @Test
    void noTrailShowsWhileTheServerHasTrailsOff() {
        EquippedTrail.observe(FLAME);
        ClientUi.snapshot(TRAILS_OFF);
        assertEquals("", EquippedTrail.current(FLAME));
        EquippedTrail.observe(HEART);
        assertEquals("", EquippedTrail.current(""));
        ClientUi.snapshot(LEGACY);
        assertEquals("", EquippedTrail.current(HEART));
        ClientUi.snapshot(WITH_FLAME);
        assertEquals(FLAME, EquippedTrail.current(""));
    }

    @Test
    void loggingOutForgetsTheTrailAndTheServerSetting() {
        ClientUi.snapshot(TRAILS_OFF);
        EquippedTrail.observe(FLAME);
        ClientUi.onLoggingOut(null);
        assertEquals("", EquippedTrail.current(""));
        assertEquals(HEART, EquippedTrail.current(HEART));
        EquippedTrail.observe(FLAME);
        assertEquals(FLAME, EquippedTrail.current(""));
    }
}
