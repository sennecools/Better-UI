package com.senne.betterui;

import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModVersionTest {
    @ParameterizedTest
    @CsvSource({"3.3.1, 3.3.0", "3.10.0, 3.9.9", "4.0.0, 3.99.99", "3.3.10, 3.3.9"})
    void ordersVersionsByNumberLikeTheLoader(String newer, String older) {
        assertTrue(ModVersion.parse(newer).isNewerThan(ModVersion.parse(older)));
        assertFalse(ModVersion.parse(older).isNewerThan(ModVersion.parse(newer)));
        assertTrue(new DefaultArtifactVersion(newer).compareTo(new DefaultArtifactVersion(older)) > 0);
    }

    @Test
    void aVersionIsNotNewerThanItself() {
        assertFalse(ModVersion.parse("3.3.0").isNewerThan(ModVersion.parse("3.3.0")));
        assertEquals("3.3.0", ModVersion.parse("3.3.0").toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "3.3", "3.3.0.1", "v3.3.0", "3.3.0-beta", "3.3.0+1", "03.3.0", "3.3.x", " 3.3.0", "3.3.0\n",
            "3.3.999999", "-3.3.0", "../3.3.0", "٣.3.0"})
    void refusesEverythingElse(String text) {
        assertNull(ModVersion.parse(text));
    }
}
