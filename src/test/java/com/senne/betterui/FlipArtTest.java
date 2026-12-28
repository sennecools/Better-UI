package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class FlipArtTest {
    private static final int ENGRAVED = 0xFF8A4F14;
    private static final int ENGRAVED_DEEP = 0xFF6E3B0F;
    private static final int FACE = 0xFFE9A733;
    private static final int ONLY_IN_A_STAKE = 0xFFD9912B;
    private static final Set<Integer> MOTIF = Set.of(ENGRAVED, ENGRAVED_DEEP);
    private static final Set<Integer> COIN_COLORS = Set.of(0xFFF7BF45, 0xFFFFF0A6, ENGRAVED, ENGRAVED_DEEP, 0xFFC97F22, FACE);

    private final ViewCanvas canvas = new ViewCanvas();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        Minecraft.getInstance().getWindow().setGuiScale(2);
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
    @CsvSource({"24, 24, 100, 200, 24", "40, 40, 102, 202, 36", "100, 50, 126, 201, 48", "12, 30, 100, 209, 12", "7, 30, 100, 211, 7"})
    void coinIsRoundAndInTheMiddle(int width, int height, int x, int y, int size) {
        FlipArt.coin(canvas, new Rect(100, 200, width, height), true);

        assertEquals(new Rect(x, y, size, size), drawn());
        assertEquals(0, colorAt(x, y));
        assertEquals(0, colorAt(x + size - 1, y + size - 1));
    }

    @ParameterizedTest
    @CsvSource({"24, true", "24, false", "48, true", "48, false", "96, true", "96, false"})
    void theMotifIsInTheMiddleOfTheCoin(int size, boolean heads) {
        FlipArt.coin(canvas, new Rect(0, 0, size, size), heads);

        // Inside the ring, which shares a color with the motif.
        Rect face = new Rect(size / 6, size / 6, size * 2 / 3, size * 2 / 3);
        List<Rect> motif = canvas.fills.stream().filter(fill -> MOTIF.contains(fill.color())).map(ViewCanvas.Fill::area)
                .filter(area -> area.equals(area.intersect(face))).toList();
        Rect all = span(motif);
        assertEquals(size, all.x() + all.right());
        // A star of five points has its middle at 55% of its height.
        double middle = heads ? all.y() + all.height() / 2.0 : all.y() + all.height() * 0.553;
        assertEquals(size / 2.0, middle, size / 48.0);
    }

    @Test
    void theStarAndTheCoinAreTheSameOnBothHalves() {
        FlipArt.coin(canvas, new Rect(0, 0, 24, 24), false);

        for (int y = 0; y < 24; y++) {
            for (int x = 0; x < 12; x++) {
                assertEquals(MOTIF.contains(colorAt(x, y)) && inRing(x, y), MOTIF.contains(colorAt(23 - x, y)) && inRing(x, y), x + ", " + y);
                assertEquals(colorAt(x, y) == 0, colorAt(23 - x, y) == 0, x + ", " + y);
                assertEquals(colorAt(x, y) == 0, colorAt(x, 23 - y) == 0, x + ", " + y);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"1, 47, 24", "1, 96, 96", "2, 47, 36", "3, 47, 40", "4, 47, 42", "2, 9, 9", "2, 0, 0",
            "1.5, 47, 32", "1.5, 90, 80", "1.75, 47, 42", "1.75, 90, 83", "2.5, 47, 39", "2.5, 90, 87", "2.5, 9, 9"})
    void pixelsOfACoinAreWholeOnTheScreen(double guiScale, int room, int size) {
        Minecraft.getInstance().getWindow().setGuiScale(guiScale);
        try {
            assertEquals(size, FlipArt.size(room));
            assertEquals(size, FlipArt.size(size));
        } finally {
            Minecraft.getInstance().getWindow().setGuiScale(2);
        }
    }

    @ParameterizedTest
    @CsvSource({"1, 47, 1", "2, 47, 3", "3, 47, 5", "1.5, 47, 2", "1.5, 90, 5", "1.75, 47, 3", "1.75, 90, 6", "2.5, 47, 4", "2.5, 90, 9", "2.5, 87, 9"})
    void everyPixelOfACoinIsDrawnOnWholePixelsOfTheScreen(double guiScale, int room, int cell) {
        // Eight times too large, so that an eighth of a pixel of the screen still shows.
        int zoom = 8;
        Minecraft.getInstance().getWindow().setGuiScale(guiScale);
        canvas.pose().pushPose();
        canvas.pose().scale((float) guiScale * zoom, (float) guiScale * zoom, 1);
        try {
            FlipArt.coin(canvas, new Rect(37, 21, room, room + 5), true);
        } finally {
            canvas.pose().popPose();
            Minecraft.getInstance().getWindow().setGuiScale(2);
        }

        for (ViewCanvas.Fill fill : canvas.fills) {
            Rect run = fill.area();
            assertEquals(0, run.x() % zoom, run.toString());
            assertEquals(0, run.y() % zoom, run.toString());
            assertEquals(0, run.width() % (cell * zoom), run.toString());
            assertEquals(cell * zoom, run.height(), run.toString());
        }
        Rect coin = drawn();
        assertEquals(24 * cell * zoom, coin.width());
        assertEquals(24 * cell * zoom, coin.height());
        assertEquals((37 + room / 2.0) * guiScale * zoom, coin.x() + coin.width() / 2.0, zoom);
        assertEquals((21 + (room + 5) / 2.0) * guiScale * zoom, coin.y() + coin.height() / 2.0, zoom);
    }

    @ParameterizedTest
    @CsvSource({"212, 128", "212, 240", "420, 180", "150, 90", "70, 42", "40, 40", "24, 12", "3, 3"})
    void thePreviewStaysInItsBox(int width, int height) {
        Rect box = new Rect(31, 17, width, height);
        FlipArt.preview(canvas, box);

        canvas.assertInside(box);
        assertTrue(canvas.texts.isEmpty());
        assertTrue(canvas.pose().clear());
    }

    @ParameterizedTest
    @CsvSource({"212, 222, 84", "212, 128, 84", "300, 170, 120", "150, 90, 48"})
    void bothCoinsAreInTheMiddleAndTheStakesBesideThem(int width, int height, int coin) {
        FlipArt.preview(canvas, new Rect(0, 0, width, height));

        Rect faces = span(canvas.fills.stream().filter(fill -> fill.color() == FACE).map(ViewCanvas.Fill::area).toList());
        int wall = height - height / 9;
        assertEquals(width / 2.0, faces.x() + faces.width() / 2.0, 1);
        assertEquals(wall / 2.0, faces.y() + faces.height() / 2.0, 1);
        assertEquals(coin * 18 / 24, faces.height());

        int rim = coin * 3 / 24;
        Rect coins = new Rect(faces.x() - rim, faces.y() - rim, faces.width() + 2 * rim, faces.height() + 2 * rim);
        List<Rect> stakes = canvas.fills.stream().filter(fill -> fill.color() == ONLY_IN_A_STAKE).map(ViewCanvas.Fill::area).toList();
        assertTrue(stakes.stream().anyMatch(area -> area.x() < width / 2) && stakes.stream().anyMatch(area -> area.x() > width / 2));
        assertTrue(stakes.stream().allMatch(area -> area.y() >= coins.bottom() || area.right() <= coins.x() || area.x() >= coins.right()));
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
        return span(canvas.fills.stream().map(ViewCanvas.Fill::area).toList());
    }

    private static Rect span(List<Rect> areas) {
        int left = areas.stream().mapToInt(Rect::x).min().orElseThrow();
        int top = areas.stream().mapToInt(Rect::y).min().orElseThrow();
        int right = areas.stream().mapToInt(Rect::right).max().orElseThrow();
        int bottom = areas.stream().mapToInt(Rect::bottom).max().orElseThrow();
        return new Rect(left, top, right - left, bottom - top);
    }

    private static boolean inRing(int x, int y) {
        return x >= 4 && y >= 4 && y < 20;
    }

    private int colorAt(int x, int y) {
        return canvas.fills.reversed().stream().filter(fill -> fill.area().contains(x, y)).mapToInt(ViewCanvas.Fill::color).findFirst().orElse(0);
    }
}
