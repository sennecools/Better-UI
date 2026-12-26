package com.senne.betterui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HeaderStatsTest {

    @Test
    void readsTheTrailNextToTheOtherStats() {
        assertEquals(new HeaderStats("$5.00", "Lv. 12", "&d[Patreon] ", 19.5, "minecraft:end_rod", true), HeaderStats.parse("""
                {"economy":{"balance":"$5.00"},"leveling":{"level":12,"trailsEnabled":true,"trailParticle":"minecraft:end_rod"},
                "rank":{"prefix":"&d[Patreon] "},"lagwatch":{"tps":19.5}}"""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"leveling\":{\"trailsEnabled\":false}}", "{\"leveling\":{\"trailParticle\":null}}",
            "{\"leveling\":{\"trailParticle\":{}}}", "{\"leveling\":[]}"})
    void hasNoTrailWithoutAParticle(String json) {
        assertEquals("", HeaderStats.parse(json).trailParticle());
    }

    @Test
    void readsWhetherTheServerHasTrailsOn() {
        assertEquals(true, HeaderStats.parse("{\"leveling\":{\"trailsEnabled\":true}}").trailsEnabled());
        assertEquals(false, HeaderStats.parse("{\"leveling\":{\"trailsEnabled\":false}}").trailsEnabled());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"leveling\":{\"level\":12}}", "{\"leveling\":{\"trailsEnabled\":null}}",
            "{\"leveling\":{\"trailsEnabled\":\"true\"}}", "{\"leveling\":[]}"})
    void anOlderServerDoesNotSayWhetherTrailsAreOn(String json) {
        assertNull(HeaderStats.parse(json).trailsEnabled());
    }

    @Test
    void shorterConstructorsHaveNoTrail() {
        assertEquals("", new HeaderStats("", "", "").trailParticle());
        assertEquals("", new HeaderStats("", "", "", 20.0).trailParticle());
        assertNull(new HeaderStats("", "", "").trailsEnabled());
    }
}
