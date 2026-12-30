package com.senne.betterui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateMemoryTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final ModVersion NEW = new ModVersion(3, 3, 1);

    @TempDir
    Path directory;

    @Test
    void asksAgainAfterTenMinutes() {
        long tenMinutes = 10 * 60_000L;
        assertTrue(UpdateMemory.EMPTY.mayCheck(NOW));
        UpdateMemory memory = UpdateMemory.EMPTY.checked(NOW);
        assertFalse(memory.mayCheck(NOW));
        assertFalse(memory.found(NEW).mayCheck(NOW + tenMinutes - 1));
        assertTrue(memory.mayCheck(NOW + tenMinutes));
        assertTrue(memory.mayCheck(NOW - 1), "the clock was set back");
    }

    @Test
    void laterHidesOnlyThatVersionForOneDay() {
        long day = 24 * 3_600_000L;
        UpdateMemory memory = UpdateMemory.EMPTY.found(NEW).postpone(NEW, NOW);
        assertTrue(memory.isPostponed(NEW, NOW + day - 1));
        assertFalse(memory.isPostponed(NEW, NOW + day));
        assertFalse(memory.isPostponed(new ModVersion(3, 3, 2), NOW));
        assertFalse(UpdateMemory.EMPTY.isPostponed(NEW, NOW));
    }

    @Test
    void survivesARestart() {
        Path file = directory.resolve("betterui").resolve("update-check.json");
        assertEquals(UpdateMemory.EMPTY, UpdateMemory.load(file));
        UpdateMemory.EMPTY.save(file);
        assertEquals(UpdateMemory.EMPTY, UpdateMemory.load(file));
        UpdateMemory memory = UpdateMemory.EMPTY.checked(NOW).found(NEW).postpone(NEW, NOW + 5);
        memory.save(file);
        assertEquals(memory, UpdateMemory.load(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[]", "{\"checkedAt\":\"x\",\"latest\":\"../../3.3.1\",\"postponedAt\":[],\"postponed\":null}",
            "{\"checkedAt\":1e99999999999}"})
    void aBrokenFileCountsAsNoFile(String json) throws IOException {
        Path file = directory.resolve("update-check.json");
        Files.writeString(file, json);
        assertEquals(UpdateMemory.EMPTY, UpdateMemory.load(file));
    }
}
