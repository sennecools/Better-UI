package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"COIN|1|1 coin", "COIN|+1|+1 coin", "COIN|-1|-1 coin", "COIN|0|0 coins", "COIN|2|2 coins", "COIN|11|11 coins",
            "COIN|500|500 coins", "COIN|1,250|1,250 coins", "COIN|1.5|1.5 coins", "COIN|1k|1k coins", "XP|1|1 XP", "XP|250|250 XP", "XP|+1,250|+1,250 XP"})
    void givesANumberItsUnit(ShopArt.Icon icon, String value, String shown) {
        assertEquals(shown, Ui.units(icon, value));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"COIN|500 coins", "COIN|1 coin", "COIN|$5.00", "COIN|Free", "COIN|''", "XP|250 XP", "XP|Bonus", "STAR|5"})
    void leavesAnyOtherTextAsItIs(ShopArt.Icon icon, String value) {
        assertEquals(value, Ui.units(icon, value));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"COIN|500|500 coins", "COIN|1|1 coin", "XP|250|250 XP"})
    void dropsTheUnitAndNeverCutsTheNumber(ShopArt.Icon icon, String value, String full) {
        int room = ViewCanvas.FONT.width(full);
        assertEquals(full, Ui.units(ViewCanvas.FONT, icon, value, room));
        assertEquals(value, Ui.units(ViewCanvas.FONT, icon, value, room - 1));
        assertEquals(value, Ui.units(ViewCanvas.FONT, icon, value, 0));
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
