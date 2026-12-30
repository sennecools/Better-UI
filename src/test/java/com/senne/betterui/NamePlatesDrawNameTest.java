package com.senne.betterui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NamePlatesDrawNameTest {
    // How far in front of its drop shadow the vanilla font draws the letters.
    private static final float FONT_SHADOW_OFFSET = 0.03F;
    private static final int X = 20;
    private static final int Y = 30;
    private static final float BASE_DEPTH = 100;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void theNameIsDrawnWithItsShadowAndNeverBehindIt() {
        NamePlates.Plate plate = new NamePlates.Plate(0x5A2FB0, 0xB48CFF, "Alex");
        FormattedCharSequence name = FormattedCharSequence.forward("Alex", Style.EMPTY.withColor(0xFFD700));
        Canvas canvas = new Canvas();
        canvas.pose().translate(3, 4, BASE_DEPTH);
        Matrix4f before = new Matrix4f(canvas.pose().last().pose());

        NamePlates.drawName(canvas, Minecraft.getInstance().font, name, plate, X, Y, 255);

        assertEquals(before, canvas.pose().last().pose());
        assertTrue(canvas.pose().clear(), "a pose was left pushed");
        assertEquals(2, canvas.draws.size(), canvas.draws.toString());
        Draw shadow = at(canvas, X + 1, Y + 1);
        Draw letters = at(canvas, X, Y);
        assertEquals("Alex", shadow.text());
        assertEquals("Alex", letters.text());
        assertEquals(PlateArt.of(plate).dark(), shadow.ink());
        assertEquals(0xFFD700, letters.ink());
        assertTrue(shadow.depth() >= BASE_DEPTH, "the shadow is behind the plate: " + shadow);
        // An equal depth passes the depth test, so then the later draw wins.
        boolean inFront = letters.depth() > shadow.depth()
                || letters.depth() == shadow.depth() && canvas.draws.indexOf(letters) > canvas.draws.indexOf(shadow);
        assertTrue(inFront, "the shadow covers the name: " + canvas.draws);
    }

    private static Draw at(Canvas canvas, float x, float y) {
        return canvas.draws.stream().filter(draw -> draw.x() == x && draw.y() == y).findFirst()
                .orElseThrow(() -> new AssertionError("Nothing at " + x + ", " + y + " in " + canvas.draws));
    }

    /** {@code depth} and {@code ink} are those of the letters, not of the drop shadow the font adds to them. */
    private record Draw(String text, int ink, float x, float y, float depth) {
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Draw> draws = new ArrayList<>();

        private Canvas() {
            super(Minecraft.getInstance(), null);
        }

        // Every other drawString of a FormattedCharSequence ends here.
        @Override
        public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean dropShadow) {
            StringBuilder value = new StringBuilder();
            int[] ink = {color & 0xFFFFFF};
            text.accept((index, style, codePoint) -> {
                value.appendCodePoint(codePoint);
                if (style.getColor() != null) {
                    ink[0] = style.getColor().getValue();
                }
                return true;
            });
            float depth = pose().last().pose().m32() + (dropShadow ? FONT_SHADOW_OFFSET : 0);
            draws.add(new Draw(value.toString(), ink[0], x, y, depth));
            return 0;
        }

        @Override
        public void flush() {
        }
    }
}
