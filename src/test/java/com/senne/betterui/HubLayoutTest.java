package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class HubLayoutTest {
    private static final int LONG_CONTENT = 2000;

    static Stream<Arguments> screens() {
        int[][] windows = {{854, 480}, {1280, 960}, {1920, 1080}, {2560, 1440}, {3840, 2160}};
        Stream<Arguments> scaled = Stream.of(windows).flatMap(window -> IntStream.rangeClosed(1, 4)
                .mapToObj(scale -> arguments(Math.ceilDiv(window[0], scale), Math.ceilDiv(window[1], scale))));
        return Stream.concat(scaled, Stream.of(arguments(320, 240), arguments(160, 120)));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void regionsStayInsideThePanelWithoutOverlap(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);

        assertInside(new Rect(0, 0, width, height), layout.panel());
        List<Rect> regions = List.of(layout.viewport(), layout.track());
        regions.forEach(region -> assertInside(layout.panel(), region));
        assertDisjoint(regions);
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void panelAndViewportFollowTheSharedModal(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);
        ModalShell shell = ModalShell.of(width, height);

        assertEquals(new Rect(shell.x(), shell.y(), shell.width(), shell.height()), layout.panel());
        assertEquals(new Rect(shell.x() + 10, shell.y() + 40, shell.width() - 20, shell.height() - 50), layout.viewport());
        assertTrue(layout.viewport().y() >= shell.y() + ModalShell.NAV_HEIGHT, "content covers the navigation");
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void scrollbarSitsInTheMarginBesideTheContent(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);

        assertTrue(layout.track().x() > layout.viewport().right());
        assertTrue(layout.track().right() < layout.panel().right());
        assertEquals(layout.viewport().y(), layout.track().y());
        assertEquals(layout.viewport().bottom(), layout.track().bottom());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"1280, 960", "1920, 1080", "3840, 2160"})
    void largestModalGivesTheContentItsFullSize(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);

        assertEquals(new Rect((width - 680) / 2, (height - 400) / 2, 680, 400), layout.panel());
        assertEquals(new Rect((width - 660) / 2, (height - 400) / 2 + 40, 660, 350), layout.viewport());
        assertEquals(660, layout.contentWidth());
        assertEquals(0, layout.maxScroll(350));
        assertEquals(1, layout.maxScroll(351));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({
        "480, 270, 58, 64, 364, 172",
        "640, 360, 58, 76, 524, 238",
        "768, 432, 54, 56, 660, 350",
        "960, 540, 150, 110, 660, 350",
        "1920, 1080, 630, 380, 660, 350"
    })
    void contentHasTheAgreedSizeOnCommonScreens(int width, int height, int x, int y, int contentWidth, int contentHeight) {
        HubLayout layout = HubLayout.of(width, height);

        assertEquals(new Rect(x, y, contentWidth, contentHeight), layout.viewport());
        assertEquals(contentWidth, layout.contentWidth());
        assertEquals(new Rect(x + contentWidth + 3, y, 4, contentHeight), layout.track());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void contentKeepsItsMinimumWidthAndFitsFromTheCompactMinimumUp(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);

        assertTrue(layout.contentWidth() >= HubLayout.MIN_CONTENT_WIDTH);
        if (width >= 240) {
            assertEquals(layout.viewport().width(), layout.contentWidth());
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void shortContentDoesNotScroll(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);
        int fits = layout.viewport().height();

        assertEquals(0, layout.maxScroll(0));
        assertEquals(0, layout.maxScroll(fits));
        assertEquals(1, layout.maxScroll(fits + 1));
        assertEquals(0, layout.clampScroll(50, fits));
        assertEquals(0, layout.thumb(0, fits).height());
        assertEquals(0, layout.scrollForThumbTop(layout.track().bottom(), fits));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void scrollIsClampedAndReachesBothContentEnds(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);
        Rect viewport = layout.viewport();
        int max = layout.maxScroll(LONG_CONTENT);

        assertEquals(0, layout.clampScroll(-10, LONG_CONTENT));
        assertEquals(12.5, layout.clampScroll(12.5, LONG_CONTENT));
        assertEquals(max, layout.clampScroll(max + 10, LONG_CONTENT));
        assertEquals(viewport.y(), layout.originY(0));
        assertEquals(viewport.y() - 13, layout.originY(12.5));
        assertEquals(viewport.bottom(), layout.originY(max) + LONG_CONTENT);
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void thumbCoversTheTrackFromEndToEnd(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);
        Rect track = layout.track();
        int max = layout.maxScroll(LONG_CONTENT);
        int size = layout.thumb(0, LONG_CONTENT).height();

        assertTrue(size > 0 && size < track.height());
        assertEquals(track.y(), layout.thumb(0, LONG_CONTENT).y());
        assertEquals(track.bottom(), layout.thumb(max, LONG_CONTENT).bottom());
        int previous = track.y();
        for (int scroll = 0; scroll <= max; scroll++) {
            Rect thumb = layout.thumb(scroll, LONG_CONTENT);
            assertInside(track, thumb);
            assertEquals(size, thumb.height());
            assertTrue(thumb.y() >= previous);
            previous = thumb.y();
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void draggingPutsTheThumbUnderThePointer(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);
        Rect track = layout.track();
        int lastTop = track.bottom() - layout.thumb(0, LONG_CONTENT).height();

        for (int top = track.y(); top <= lastTop; top++) {
            assertEquals(top, layout.thumb(layout.scrollForThumbTop(top, LONG_CONTENT), LONG_CONTENT).y());
        }
        assertEquals(0, layout.scrollForThumbTop(track.y() - 100, LONG_CONTENT));
        assertEquals(layout.maxScroll(LONG_CONTENT), layout.scrollForThumbTop(track.bottom() + 100, LONG_CONTENT));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void scrolledContentHitAreasAreClippedAndDisjoint(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);
        List<Rect> buttons = IntStream.range(0, LONG_CONTENT / 20)
                .mapToObj(i -> new Rect(0, i * 20, layout.contentWidth(), 20)).toList();
        int max = layout.maxScroll(LONG_CONTENT);

        for (double scroll : new double[]{0, 7.5, 33, max / 2.0, max}) {
            List<Rect> visible = buttons.stream().map(button -> layout.toScreen(button, scroll))
                    .filter(area -> area.height() > 0).toList();
            assertFalse(visible.isEmpty());
            visible.forEach(area -> assertInside(layout.viewport(), area));
            assertDisjoint(visible);
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void contentHitAreaFollowsScrollAndDisappearsOffscreen(int width, int height) {
        HubLayout layout = HubLayout.of(width, height);
        Rect viewport = layout.viewport();
        Rect button = new Rect(10, 0, 40, 14);
        double x = viewport.x() + 20;

        assertEquals(new Rect(viewport.x() + 10, viewport.y(), 40, 14), layout.toScreen(button, 0));
        Rect clipped = layout.toScreen(button, 4);
        assertEquals(viewport.y(), clipped.y());
        assertEquals(10, clipped.height());
        assertFalse(clipped.contains(x, viewport.y() - 1), "clipped part must not be clickable through the navigation");
        Rect gone = layout.toScreen(button, 20);
        assertFalse(gone.contains(x, viewport.y()));
        assertFalse(gone.contains(x, layout.originY(20) + 5));
        Rect below = layout.toScreen(new Rect(10, viewport.height(), 40, 14), 0);
        assertFalse(below.contains(x, viewport.bottom() + 7));
    }

    @Test
    void rectEdgesAreHalfOpen() {
        Rect rect = new Rect(10, 20, 30, 40);

        assertTrue(rect.contains(10, 20));
        assertTrue(rect.contains(39.99, 59.99));
        assertFalse(rect.contains(9.99, 20));
        assertFalse(rect.contains(10, 19.99));
        assertFalse(rect.contains(40, 20));
        assertFalse(rect.contains(10, 60));
        assertFalse(new Rect(10, 20, 0, 40).contains(10, 20));
    }

    private static void assertInside(Rect outer, Rect inner) {
        assertTrue(inner.width() > 0 && inner.height() > 0, () -> inner + " is empty");
        assertEquals(inner, inner.intersect(outer), () -> inner + " leaves " + outer);
    }

    private static void assertDisjoint(List<Rect> rects) {
        for (int i = 0; i < rects.size(); i++) {
            for (int j = i + 1; j < rects.size(); j++) {
                Rect a = rects.get(i);
                Rect b = rects.get(j);
                Rect overlap = a.intersect(b);
                assertTrue(overlap.width() == 0 || overlap.height() == 0, () -> a + " overlaps " + b);
            }
        }
    }
}
