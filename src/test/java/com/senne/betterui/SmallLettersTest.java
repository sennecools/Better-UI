package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SmallLettersTest {
    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @Test
    void aLetterHasItsShadowOnePixelDownAndRightWhereItIsNotItself() {
        ViewCanvas canvas = new ViewCanvas();

        Ui.small(canvas, "i", 10, 20, 0xFFFC8040);

        Set<List<Integer>> ink = pixels(canvas, 0xFFFC8040);
        assertEquals(Set.of(List.of(10, 20), List.of(11, 20), List.of(12, 20), List.of(11, 21), List.of(11, 22), List.of(11, 23),
                List.of(10, 24), List.of(11, 24), List.of(12, 24)), ink);
        Set<List<Integer>> shadow = new HashSet<>();
        ink.forEach(pixel -> shadow.add(List.of(pixel.get(0) + 1, pixel.get(1) + 1)));
        shadow.removeAll(ink);
        assertEquals(shadow, pixels(canvas, 0xFF3F2010));
        assertEquals(3, Ui.smallWidth("i"));
    }

    @Test
    void aGradientGivesEveryLetterOneColorFromTheFirstStopOn() {
        ViewCanvas canvas = new ViewCanvas();

        Ui.small(canvas, "III", 0, 0, 0xFFFF0000, 0xFF0000FF);

        List<Integer> colors = List.of(colorAt(canvas, 1, 2), colorAt(canvas, 5, 2), colorAt(canvas, 9, 2));
        assertEquals(0xFFFF0000, colors.getFirst());
        assertTrue((colors.get(1) >> 16 & 255) > (colors.get(2) >> 16 & 255) && (colors.get(1) & 255) < (colors.get(2) & 255));
        assertEquals(colors.get(1), colorAt(canvas, 4, 0));
        assertEquals(colors.get(1), colorAt(canvas, 6, 4));
    }

    private static int colorAt(ViewCanvas canvas, int x, int y) {
        return canvas.fills.stream().filter(fill -> covers(fill.area(), x, y)).findFirst().orElseThrow().color();
    }

    private static boolean covers(Rect area, int x, int y) {
        return x >= area.x() && x < area.right() && y >= area.y() && y < area.bottom();
    }

    private static Set<List<Integer>> pixels(ViewCanvas canvas, int color) {
        Set<List<Integer>> pixels = new HashSet<>();
        canvas.fills.stream().filter(fill -> fill.color() == color).forEach(fill -> {
            for (int x = fill.area().x(); x < fill.area().right(); x++) {
                pixels.add(List.of(x, fill.area().y()));
            }
        });
        return pixels;
    }
}
