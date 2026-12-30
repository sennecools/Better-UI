package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LevelUpOverlayTest {
    @Test
    void theShadeEndsClearOnEveryBorderAndStaysAsDarkInTheMiddle() {
        for (int x = -LevelUpOverlay.SHADE_WIDTH; x <= LevelUpOverlay.SHADE_WIDTH; x += 8) {
            assertEquals(0, LevelUpOverlay.shadeAt(x, -LevelUpOverlay.SHADE_HEIGHT));
            assertEquals(0, LevelUpOverlay.shadeAt(x, LevelUpOverlay.SHADE_HEIGHT));
        }
        for (int y = -LevelUpOverlay.SHADE_HEIGHT; y <= LevelUpOverlay.SHADE_HEIGHT; y += 8) {
            assertEquals(0, LevelUpOverlay.shadeAt(-LevelUpOverlay.SHADE_WIDTH, y));
            assertEquals(0, LevelUpOverlay.shadeAt(LevelUpOverlay.SHADE_WIDTH, y));
        }
        float middle = LevelUpOverlay.shadeAt(0, 0);
        assertTrue(middle > 0.95F && middle < 0.981F, "middle " + middle);
    }
}
