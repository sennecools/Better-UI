package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class FlipArtTest {
    private static final int ENGRAVED = 0xFF8A4F14;
    private static final int FACE = 0xFFE9A733;
    private static final Set<Integer> COIN_COLORS = Set.of(0xFFF7BF45, 0xFFFFF0A6, ENGRAVED, 0xFFC97F22, FACE);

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
    @CsvSource({"1, 1", "3, 7", "13, 13", "20, 46", "24, 24", "40, 40", "47, 90", "130, 20", "301, 255"})
    void bothSidesStayInTheirPlace(int width, int height) {
        Rect area = new Rect(37, 21, width, height);
        for (boolean heads : new boolean[] {true, false}) {
            canvas.fills.clear();
            FlipArt.coin(canvas, area, heads);

            assertFalse(canvas.fills.isEmpty());
            canvas.assertInside(area);
            assertTrue(canvas.pose().clear());
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "0, 40", "40, 0"})
    void noPlaceMeansNoCoin(int width, int height) {
        FlipArt.coin(canvas, new Rect(5, 5, width, height), true);
        FlipArt.coin(canvas, new Rect(5, 5, width, height), false);

        assertTrue(canvas.all().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"24, 24, 100, 200, 24", "40, 40, 102, 202, 36", "100, 50, 126, 201, 48", "12, 30, 100, 209, 12"})
    void coinIsRoundAndInTheMiddle(int width, int height, int x, int y, int size) {
        FlipArt.coin(canvas, new Rect(100, 200, width, height), true);

        assertEquals(new Rect(x, y, size, size), drawn());
        assertEquals(0, colorAt(x, y));
        assertEquals(0, colorAt(x + size - 1, y + size - 1));
    }

    @Test
    void tailsHasTheStarOfTheSketch() {
        FlipArt.coin(canvas, new Rect(10, 20, 48, 48), false);

        assertEquals(List.of(new Rect(24, 34, 18, 18)), canvas.icons(Icon.STAR));
        assertEquals(ENGRAVED, colorAt(24 + 8, 34));
        assertEquals(FACE, colorAt(24, 34));
    }

    @Test
    void sidesDifferOnlyInTheMiddle() {
        FlipArt.coin(canvas, new Rect(0, 0, 24, 24), true);
        FlipArt.coin(canvas, new Rect(100, 0, 24, 24), false);

        assertTrue(canvas.icons(Icon.STAR).stream().allMatch(star -> star.x() == 107));
        int different = 0;
        for (int y = 0; y < 24; y++) {
            for (int x = 0; x < 24; x++) {
                if (x >= 7 && x < 16 && y >= 7 && y < 16) {
                    different += colorAt(x, y) == colorAt(100 + x, y) ? 0 : 1;
                } else {
                    assertEquals(colorAt(x, y), colorAt(100 + x, y), x + ", " + y);
                }
            }
        }
        assertNotEquals(0, different);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void coinShowsNoPlayerAndNothingButItsOwnColors(boolean heads) {
        FlipArt.coin(canvas, new Rect(0, 0, 24, 24), heads);

        assertEquals(COIN_COLORS, canvas.fills.stream().map(ViewCanvas.Fill::color).collect(Collectors.toSet()));
        assertTrue(canvas.stacks.isEmpty());
        assertTrue(canvas.texts.isEmpty());
        assertTrue(canvas.quads().isEmpty());
    }

    private Rect drawn() {
        List<Rect> areas = canvas.fills.stream().map(ViewCanvas.Fill::area).toList();
        int left = areas.stream().mapToInt(Rect::x).min().orElseThrow();
        int top = areas.stream().mapToInt(Rect::y).min().orElseThrow();
        int right = areas.stream().mapToInt(Rect::right).max().orElseThrow();
        int bottom = areas.stream().mapToInt(Rect::bottom).max().orElseThrow();
        return new Rect(left, top, right - left, bottom - top);
    }

    private int colorAt(int x, int y) {
        return canvas.fills.reversed().stream().filter(fill -> fill.area().contains(x, y)).mapToInt(ViewCanvas.Fill::color).findFirst().orElse(0);
    }
}
