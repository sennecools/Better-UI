package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiTest {
    @Test
    void givesEveryButtonOneHeightAndAWidthThatFitsItsText() {
        for (Ui.Button button : Ui.Button.values()) {
            int width = button.width(ViewCanvas.FONT, ShopArt.Icon.BACK, "Back");
            assertTrue(width >= ViewCanvas.FONT.width("Back") * button.text + 2 * button.padding);
            assertTrue(button.height >= 8 * button.text);
            assertTrue(button.smaller().height <= button.height);
        }
    }

    @Test
    void goesDownInSizeBeforeATextIsCut() {
        int room = ViewCanvas.FONT.width("Players want these");
        assertEquals(1, Ui.Type.TITLE.in(ViewCanvas.FONT, "Players want these", room));
        assertEquals(2, Ui.Type.TITLE.in(ViewCanvas.FONT, "Players want these", 2 * room));
        assertEquals(0, Ui.Type.TITLE.in(ViewCanvas.FONT, "Players want these", room - 1));
    }

    @Test
    void cutsAndWrapsWithoutLosingTheEndSilently() {
        int room = ViewCanvas.FONT.width("Nothing moves");
        assertEquals("Nothing moves", Ui.fit(ViewCanvas.FONT, "Nothing moves", room));
        assertTrue(Ui.fit(ViewCanvas.FONT, "Nothing moves until", room).endsWith("..."));
        assertEquals("", Ui.fit(ViewCanvas.FONT, "Nothing", 2));
        List<String> lines = Ui.wrap(ViewCanvas.FONT, "Nothing moves until you both confirm the trade", room, 2);
        assertEquals(2, lines.size());
        assertTrue(lines.getLast().endsWith("..."));
        assertTrue(lines.stream().allMatch(line -> ViewCanvas.FONT.width(line) <= room));
        assertEquals(List.of(), Ui.wrap(ViewCanvas.FONT, "Nothing moves until", room, 0));
    }

    @Test
    void usesTheSmallerButtonsInASmallWindow() {
        PageFrame large = PageFrame.of(new Rect(0, 0, 660, 270));
        PageFrame small = PageFrame.of(new Rect(0, 0, 300, 150));
        assertEquals(Ui.Button.NORMAL.height, large.back().height());
        assertEquals(Ui.Button.LARGE.height, large.answers().yes().height());
        assertEquals(Ui.Button.SMALL.height, small.back().height());
        assertEquals(Ui.Button.NORMAL.height, small.answers().yes().height());
    }
}
