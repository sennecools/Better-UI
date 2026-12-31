package com.senne.betterui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerStageTest {
    private static final int DARK_BAR = 0xB00A0D14;
    private static final String PLAYER = "SteveTheExplorer";

    @BeforeAll
    static void startClient() throws Exception {
        HubPage.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        HubPage.stopClient();
    }

    @AfterEach
    void restoreAnimations() {
        Motion.enabled = ChatConfig::menuAnimations;
    }

    @ParameterizedTest
    @CsvSource({"200, 40", "200, 170", "200, 600", "84, 600", "120, 2000"})
    void theWholeLineIsScaledToTheStage(int width, int contentWidth) {
        float scale = PlayerStage.nameScale(width, contentWidth);

        assertTrue(scale > 0 && scale <= 1, "scale " + scale);
        assertTrue(scale * contentWidth <= width, "scale " + scale);
        if (contentWidth <= width / 2) {
            assertEquals(1, scale);
        }
    }

    @Test
    void onlyAPlainNameStandsOnADarkBarWithMenuAnimationsOff() {
        Motion.enabled = () -> false;
        Component name = Component.literal(PLAYER).withColor(0x2193B0);

        ViewCanvas plain = draw(200, new PlayerStage.Tag(name, null));
        ViewCanvas plated = draw(200, new PlayerStage.Tag(name, plate()));

        assertTrue(plain.fills.stream().anyMatch(fill -> fill.color() == DARK_BAR));
        assertFalse(plated.fills.stream().anyMatch(fill -> fill.color() == DARK_BAR));
        assertFalse(plated.fills.isEmpty(), "the plate is gone");
        assertTrue(plated.joined().contains(PLAYER), plated.joined());
    }

    @Test
    void theLettersOnAPlateHaveTheReadableInk() {
        Component name = Component.literal(PLAYER).withColor(0x2193B0);
        Ink canvas = new Ink();

        PlayerStage.nameTag(canvas, ViewCanvas.FONT, new PlayerStage.Tag(name, plate()), 0, 200, 100, 0);

        // The shadow comes first, the letters last and on top of it.
        FormattedCharSequence letters = FormattedCharSequence.forward(PLAYER, name.getStyle());
        assertEquals(inks(NamePlates.readable(letters, plate())), canvas.draws.getLast());
        assertNotEquals(canvas.draws.getFirst(), canvas.draws.getLast());
    }

    private static List<Integer> inks(FormattedCharSequence text) {
        List<Integer> inks = new ArrayList<>();
        text.accept((index, style, codePoint) -> inks.add(style.getColor() == null ? -1 : style.getColor().getValue()));
        return inks;
    }

    /** ViewCanvas keeps only the colour passed to a draw call; the ink of a name is in its styles. */
    private static final class Ink extends GuiGraphics {
        private final List<List<Integer>> draws = new ArrayList<>();

        private Ink() {
            super(Minecraft.getInstance(), null);
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
            draws.add(inks(text));
            return 0;
        }

        @Override
        public void fill(RenderType type, int left, int top, int right, int bottom, int z, int color) {
        }

        @Override
        public void flush() {
        }
    }

    @Test
    void theDarkBarEndsWhereThePlateStarts() {
        ViewCanvas canvas = draw(400, new PlayerStage.Tag(Component.literal("[Owner] " + PLAYER), plate()));

        List<ViewCanvas.Fill> bars = canvas.fills.stream().filter(fill -> fill.color() == DARK_BAR).toList();
        int plateStart = canvas.fills.stream().filter(fill -> fill.color() != DARK_BAR)
                .mapToInt(fill -> fill.area().x()).min().orElseThrow();
        assertEquals(1, bars.size(), bars.toString());
        assertTrue(bars.getFirst().area().right() <= plateStart, bars + " reaches behind the plate at " + plateStart);
    }

    @ParameterizedTest
    @ValueSource(ints = {84, 120, 200})
    void aFullyDecoratedLineStaysWholeInsideTheStage(int width) {
        Component name = Component.literal("[Owner] Professionally Away From Keyboard " + PLAYER);
        ViewCanvas canvas = draw(width, new PlayerStage.Tag(name, plate()));

        String drawn = canvas.joined();
        assertTrue(drawn.contains("Professionally Away From Keyboard") && drawn.contains(PLAYER), drawn);
        assertFalse(drawn.contains("..."), drawn);
        for (ViewCanvas.Text text : canvas.texts) {
            assertTrue(text.area().x() >= 0 && text.area().right() <= width, text.toString());
        }
    }

    private static NamePlates.Plate plate() {
        return new NamePlates.Plate(0x5A2FB0, 0xB48CFF, PLAYER);
    }

    private static ViewCanvas draw(int width, PlayerStage.Tag tag) {
        ViewCanvas canvas = new ViewCanvas();
        PlayerStage.nameTag(canvas, ViewCanvas.FONT, tag, 0, width, 100, 0);
        return canvas;
    }
}
