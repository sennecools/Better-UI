package com.senne.betterui;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CosmeticBadgesTest {
    private static final String BADGES = "✦☽♛❂♫☀❤❄⚔⛏⚡☠☯🔱";

    private static int[] canvas(int codePoint, int rgb, int alpha) {
        int[] pixels = new int[CosmeticBadges.SIZE * CosmeticBadges.SIZE];
        CosmeticBadges.paint((x1, y1, x2, y2, argb) -> {
            for (int y = y1; y < y2; y++) {
                for (int x = x1; x < x2; x++) {
                    int at = (y - 20) * CosmeticBadges.SIZE + x - 10;
                    assertTrue(x >= 10 && x < 10 + CosmeticBadges.SIZE && y >= 20 && y < 20 + CosmeticBadges.SIZE);
                    assertEquals(0, pixels[at], "painted twice");
                    pixels[at] = argb;
                }
            }
        }, codePoint, rgb, 10, 20, alpha);
        return pixels;
    }

    @Test
    void knowsEveryBadgeOfTheCatalogAndNothingElse() {
        assertEquals(14, BADGES.codePoints().count());
        BADGES.codePoints().forEach(badge -> assertTrue(CosmeticBadges.known(badge)));
        "★●a ".codePoints().forEach(other -> assertFalse(CosmeticBadges.known(other)));
        BADGES.codePoints().forEach(badge -> canvas(badge, 0x123456, 255));
    }

    @Test
    void paintsTheTintedDiscWithItsGlyphAndShadow() {
        List<String> rows = List.of(
                ".LLLLL..",
                "LLLWLLL.",
                "LLLWLLLs",
                "LWWiWWLs",
                "DiiWiiDs",
                "DDDWDDDs",
                ".DDiDDss",
                "..sssss.");
        int[] expected = rows.stream().flatMapToInt(String::chars).map(pixel -> switch (pixel) {
            case 'L' -> 0xFFF4D84B;
            case 'D' -> 0xFFC2A61D;
            case 'i' -> 0xFF6D5E10;
            case 'W' -> 0xFFFFFFFF;
            case 's' -> 0x96000000;
            default -> 0;
        }).toArray();

        assertArrayEquals(expected, canvas('✦', 0xF2D024, 255));
    }

    @Test
    void fadesWithItsLine() {
        int[] half = canvas('✦', 0xF2D024, 128);

        assertEquals(0x80F4D84B, half[1]);
        assertEquals(0x4B000000, half[23]);
    }
}
