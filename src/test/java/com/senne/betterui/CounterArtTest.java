package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CounterArtTest {
    private static final int EMBER = 0xFF8E2A22;
    private static final int CORE = 0xFFFFF3C0;
    private static final int COIN_TOP = 0xFFF7BF45;
    private static final int COIN_FOOT = 0xFF8A4F14;

    private final ViewCanvas canvas = new ViewCanvas();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @ParameterizedTest
    @CsvSource({"1, 1", "3, 7", "7, 3", "9, 9", "13, 13", "20, 46", "46, 46", "62, 62", "84, 84", "130, 20", "110, 132", "301, 255"})
    void everyPictureStaysInItsPlace(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        assertDrawnInside(area, () -> CounterArt.flame(canvas, area));
        assertDrawnInside(area, () -> CounterArt.chest(canvas, area, true));
        assertDrawnInside(area, () -> CounterArt.chest(canvas, area, false));
        assertDrawnInside(area, () -> CounterArt.arrow(canvas, area, UiPalette.GOLD, true));
        assertDrawnInside(area, () -> CounterArt.arrow(canvas, area, UiPalette.GOLD, false));
        for (int levels = 1; levels <= 8; levels++) {
            int count = levels;
            assertDrawnInside(area, () -> CounterArt.coins(canvas, area, count));
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "0, 40", "40, 0"})
    void noPlaceMeansNoPicture(int width, int height) {
        Rect area = new Rect(5, 5, width, height);
        CounterArt.flame(canvas, area);
        CounterArt.chest(canvas, area, true);
        CounterArt.chest(canvas, area, false);
        CounterArt.coins(canvas, area, 8);
        CounterArt.arrow(canvas, area, UiPalette.GOLD, true);

        assertTrue(canvas.all().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"36, 32, 100, 200, 36, 32", "60, 50, 103, 201, 54, 48", "108, 200, 100, 252, 108, 96", "18, 40, 100, 212, 18, 16"})
    void pictureGrowsInHalfStepsAndShrinksToFit(int width, int height, int x, int y, int drawnWidth, int drawnHeight) {
        CounterArt.chest(canvas, new Rect(100, 200, width, height), true);

        assertEquals(new Rect(x, y, drawnWidth, drawnHeight), drawn());
    }

    @Test
    void flameIsDarkOutsideAndBrightestInItsHeart() {
        CounterArt.flame(canvas, new Rect(10, 20, 68, 86));

        assertEquals(new Rect(10, 20, 68, 86), drawn());
        assertEquals(EMBER, colorAt(10 + 2 * 17, 20));
        assertEquals(CORE, colorAt(10 + 2 * 17, 20 + 2 * 36));
        assertEquals(0, colorAt(10, 20));
        assertEquals(0, colorAt(77, 105));
    }

    @Test
    void onlyTheOpenChestShowsCoins() {
        CounterArt.chest(canvas, new Rect(0, 0, 36, 32), true);
        assertTrue(shows(COIN_TOP));

        canvas.fills.clear();
        CounterArt.chest(canvas, new Rect(0, 0, 36, 32), false);
        assertFalse(shows(COIN_TOP));
        assertEquals(new Rect(2, 5, 32, 26), drawn());
    }

    @Test
    void chestStaysInPlaceWhenItOpens() {
        CounterArt.chest(canvas, new Rect(0, 0, 36, 32), false);
        CounterArt.chest(canvas, new Rect(100, 0, 36, 32), true);

        for (int y = 17; y < 32; y++) {
            for (int x = 3; x < 33; x++) {
                assertEquals(colorAt(x, y), colorAt(100 + x, y), x + ", " + y);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"1, 4, 5, 12, 6", "2, 4, 3, 12, 9", "3, 4, 2, 12, 12", "4, 0, 3, 21, 10", "5, 0, 1, 21, 13", "6, 0, 1, 21, 13", "7, 0, 0, 21, 16",
            "8, 0, 0, 21, 16"})
    void pileHasOneCoinPerLevelInTheMiddle(int levels, int x, int y, int width, int height) {
        CounterArt.coins(canvas, new Rect(0, 0, 21, 16), levels);

        assertEquals(levels, coins(8));
        assertEquals(new Rect(x, y, width, height), drawn());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 4, 8})
    void coinsAreEquallyLargeAtEveryLevel(int levels) {
        CounterArt.coins(canvas, new Rect(0, 0, 46, 46), levels);

        assertEquals(levels, coins(16));
    }

    @ParameterizedTest
    @CsvSource({"-2147483648, 1", "0, 1", "9, 8", "2147483647, 8"})
    void pileHasOneToEightCoins(int levels, int drawn) {
        CounterArt.coins(canvas, new Rect(0, 0, 21, 16), levels);

        assertEquals(drawn, coins(8));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void arrowPointsToItsSideInItsColor(boolean left) {
        CounterArt.arrow(canvas, new Rect(10, 20, 20, 14), UiPalette.CYAN, left);

        assertEquals(List.of(new Rect(13, 20, 14, 14)), canvas.icons(left ? Icon.LEFT : Icon.RIGHT));
        assertTrue(canvas.icons(left ? Icon.RIGHT : Icon.LEFT).isEmpty());
        assertTrue(canvas.fills.stream().allMatch(fill -> fill.color() == UiPalette.CYAN));
    }

    private void assertDrawnInside(Rect area, Runnable picture) {
        canvas.fills.clear();
        picture.run();

        assertFalse(canvas.fills.isEmpty());
        canvas.assertInside(area);
        assertTrue(canvas.pose().clear());
    }

    private Rect drawn() {
        List<Rect> areas = canvas.fills.stream().map(ViewCanvas.Fill::area).toList();
        int left = areas.stream().mapToInt(Rect::x).min().orElseThrow();
        int top = areas.stream().mapToInt(Rect::y).min().orElseThrow();
        int right = areas.stream().mapToInt(Rect::right).max().orElseThrow();
        int bottom = areas.stream().mapToInt(Rect::bottom).max().orElseThrow();
        return new Rect(left, top, right - left, bottom - top);
    }

    /** Counts the dark lines under the coins, which are as wide as this. */
    private long coins(int width) {
        return canvas.fills.stream().filter(fill -> fill.color() == COIN_FOOT && fill.area().width() == width).count();
    }

    private boolean shows(int color) {
        return canvas.fills.stream().anyMatch(fill -> fill.color() == color);
    }

    private int colorAt(int x, int y) {
        return canvas.fills.reversed().stream().filter(fill -> fill.area().contains(x, y)).mapToInt(ViewCanvas.Fill::color).findFirst().orElse(0);
    }
}
