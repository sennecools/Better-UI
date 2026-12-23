package com.senne.betterui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatMediaTest {
    @ParameterizedTest
    @CsvSource({
            "64, 64, 1, 512, 1",
            "1024, 256, 1, 512, 0.5",
            "128, 96, 60, 64, 0.5",
            "498, 280, 40, 512, 1"
    })
    void imagesShrinkToTheirLongestSide(int width, int height, int frames, int maxSide, double expected) {
        assertEquals(expected, ChatMedia.scale(width, height, frames, maxSide));
    }

    @Test
    void longAnimationsShrinkUntilTheyFitInMemory() {
        double scale = ChatMedia.scale(498, 498, 300, 512);
        assertTrue(scale < 1);
        long memory = ChatMedia.memory((int) (498 * scale), (int) (498 * scale), 300);
        assertTrue(memory > 31L << 20 && memory <= 32L << 20, "memory " + memory);
    }
}
