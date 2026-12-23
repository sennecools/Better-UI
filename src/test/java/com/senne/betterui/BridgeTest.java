package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class BridgeTest {

    @ParameterizedTest
    @ValueSource(strings = {"events", "leveling", "economy", "limits", "rtp", "lagwatch"})
    void omitsSectionsOfMissingMods(String section) {
        JsonObject snapshot = Bridge.snapshot(null);

        assertNotNull(snapshot);
        assertFalse(snapshot.has(section));
    }

    @Test
    void fallbackSnapshotSurvivesJsonSerialization() {
        JsonObject snapshot = Bridge.snapshot(null);

        assertEquals(snapshot, JsonParser.parseString(snapshot.toString()));
    }

    @Test
    void snapshotsDoNotShareMutableState() {
        Bridge.snapshot(null).addProperty("probe", true);

        JsonObject next = Bridge.snapshot(null);
        assertNotNull(next);
        assertFalse(next.has("probe"));
    }
}
