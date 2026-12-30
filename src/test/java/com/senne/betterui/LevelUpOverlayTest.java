package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LevelUpOverlayTest {
    private static final LevelUpMotion.Pace MILESTONE = pace(false);
    private static final LevelUpMotion.Pace MAJOR = pace(true);

    private static LevelUpMotion.Pace pace(boolean major) {
        return LevelUpMotion.Pace.of(new LevelUpQueue.Notice(49, 50, List.of(), List.of(),
                new LevelUpQueue.Rewards(1, 0, 0, 0, major, true, 0, 0)));
    }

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

    @Test
    void theColorsOfTheEffectAreUsedAndNoEffectStaysGold() {
        assertSame(LevelPalette.GOLD, LevelPalette.of(List.of()));

        LevelPalette thunder = LevelPalette.of(List.of(0xFF40C4FF, 0x8FE0FF, 0xFFFFFF));
        assertEquals(0x40C4FF, thunder.primary());
        assertEquals(0x8FE0FF, thunder.secondary());
        assertEquals(0xFFFFFF, thunder.color(2));
        assertEquals(thunder.primary(), thunder.color(3));
        assertTrue(LevelPalette.luminance(thunder.light()) > LevelPalette.luminance(thunder.primary()));
        assertTrue(LevelPalette.luminance(thunder.dark()) < 0.05);

        LevelPalette single = LevelPalette.of(List.of(0xFF5555));
        assertEquals(single.primary(), single.secondary());
    }

    @Test
    void darkColorsAreLightenedUntilTheyRead() {
        LevelPalette palette = LevelPalette.of(List.of(0x000000, 0x253192, 0x6A1BB0));
        for (int color : palette.colors()) {
            assertTrue(LevelPalette.luminance(color) >= LevelPalette.READABLE, Integer.toHexString(color));
        }
        assertTrue((palette.secondary() & 255) > (palette.secondary() >> 16 & 255), "still blue");
    }

    @Test
    void aMilestoneStaysLongerAndIsGoneWhenItsTimeIsOver() {
        assertEquals(1, LevelUpMotion.leaving(LevelUpQueue.END_MILLIS / 1000F, LevelUpMotion.Pace.NORMAL));
        assertEquals(0, LevelUpMotion.leaving(6, MILESTONE));
        assertEquals(1, LevelUpMotion.word(4, 0, 0, 6, MILESTONE).alpha());

        float end = LevelUpQueue.MILESTONE_END_MILLIS / 1000F;
        assertEquals(1, LevelUpMotion.leaving(end, MILESTONE));
        assertEquals(0, LevelUpMotion.word(4, 0, 0, end, MILESTONE).alpha());
        assertEquals(0, LevelUpMotion.newDigit(2, 8, 0, 0, end, MILESTONE).alpha());
        assertTrue(LevelUpMotion.sparks(0, end, MILESTONE, LevelPalette.GOLD).isEmpty());
    }

    @Test
    void onlyAMajorMilestoneSlamsHarder() {
        float slam = LevelUpMotion.SLAM;
        assertEquals(2.6F, LevelUpMotion.newDigit(0, 6, 0, 0, slam, MILESTONE).scale(), 0.001F);
        assertEquals(3.4F, LevelUpMotion.newDigit(0, 6, 0, 0, slam, MAJOR).scale(), 0.001F);
        assertEquals(1.12F, LevelUpMotion.newDigit(0, 6, 0, 0, slam + 0.4F, MAJOR).scale(), 0.001F);
        assertEquals(40, LevelUpMotion.ring(0, slam + 0.3F, MILESTONE).size());
        assertEquals(80, LevelUpMotion.ring(0, slam + 0.3F, MAJOR).size());
        assertTrue(LevelUpMotion.ring(0, slam + 0.6F, MILESTONE).isEmpty());
        assertFalse(LevelUpMotion.ring(0, slam + 0.6F, MAJOR).isEmpty());
        float late = slam - 0.2F;
        assertNotEquals(LevelUpMotion.orbs(0, late, MILESTONE).size(), LevelUpMotion.orbs(0, late, MAJOR).size());
    }

    @Test
    void theSparksTakeTheColorsOfTheEffect() {
        LevelPalette palette = LevelPalette.of(List.of(0x40C4FF, 0x8FE0FF));
        var sparks = LevelUpMotion.sparks(0, LevelUpMotion.SLAM + 0.1F, MILESTONE, palette);
        assertEquals(54, sparks.size());
        assertTrue(sparks.stream().allMatch(spark -> palette.sparks().contains(spark.rgb())));
        assertEquals(3, sparks.stream().map(LevelUpMotion.Spark::rgb).distinct().count());
    }
}
