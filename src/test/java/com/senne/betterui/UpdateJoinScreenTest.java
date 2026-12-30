package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateJoinScreenTest {
    @ParameterizedTest
    @CsvSource({"320, 240", "427, 240", "853, 480"})
    void everythingFitsBelowEachOther(int width, int height) {
        UpdateJoinScreen.Layout layout = UpdateJoinScreen.Layout.of(width, height);
        assertEquals(layout.box(), layout.box().intersect(new Rect(0, 0, width, height)));
        assertTrue(layout.picture().bottom() <= layout.title().y());
        assertTrue(layout.title().bottom() <= layout.text().y());
        assertTrue(layout.text().height() >= 4 * Ui.LINE, "three sentences, and one of them on two lines");
        assertTrue(layout.text().bottom() <= layout.answers().yes().y());
        assertTrue(layout.answers().no().bottom() <= layout.box().bottom());
    }
}
