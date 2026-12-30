package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

class NameGlintTest {
    private static final int RED = 0xFF5555;
    private static final int BLUE = 0x5555FF;

    @Test
    void sweepsFromNineTenthsToTwoSecondsOfEveryThreeAndAHalf() {
        for (long cycle : new long[] {0, 3500, 35000}) {
            assertEquals(-1, NameGlint.sweep(cycle));
            assertEquals(-1, NameGlint.sweep(cycle + 900));
            assertEquals(0.5F, NameGlint.sweep(cycle + 1450));
            assertEquals(-1, NameGlint.sweep(cycle + 2000));
            assertEquals(-1, NameGlint.sweep(cycle + 3499));
        }
    }

    @Test
    void onlyAGradientGlints() {
        assertTrue(NameGlint.gradient(name(1, 2, 3, 4, 5)));
        assertTrue(NameGlint.gradient(name(1, 1, 2, 2, 3)));
        assertFalse(NameGlint.gradient(name(RED, RED, RED, RED)));
        // A colored label in front of a plain name changes color only once.
        assertFalse(NameGlint.gradient(name(RED, RED, RED, RED, BLUE, BLUE, BLUE, BLUE)));
        assertFalse(NameGlint.gradient(FormattedCharSequence.forward("Steve", Style.EMPTY)));
        assertFalse(NameGlint.gradient(FormattedCharSequence.EMPTY));
    }

    @Test
    void theStripeSlantsAndFollowsThePoseWithoutDrawingOutsideItsSweep() throws Exception {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        Canvas canvas = (Canvas) ((Unsafe) unsafe.get(null)).allocateInstance(Canvas.class);
        canvas.pose = new PoseStack();
        canvas.pose.translate(100, 50, 0);
        canvas.drawn = new ArrayList<>();
        StringSplitter splitter = new StringSplitter((codePoint, style) -> 6);
        Font font = new Font(location -> null, false) {
            @Override
            public StringSplitter getSplitter() {
                return splitter;
            }
        };
        NameGlint.draw(canvas, font, name(1, 2, 3, 4, 5), 10, 20, 255, 0);
        assertEquals(List.of(), canvas.drawn);
        NameGlint.draw(canvas, font, name(1, 2, 3, 4, 5), 10, 20, 255, 1450);
        // Half way the stripe starts 10 before the name plus half of 60, and every lower row lies further left.
        assertEquals(List.of("124 70 130 71", "text ebffffff false", "123 71 129 74", "text ebffffff false",
                "122 74 128 77", "text ebffffff false", "121 77 127 79", "text ebffffff false"), canvas.drawn);
        // The font draws shadowed text 0.03 in front, and the depth test hides anything behind that.
        assertTrue(canvas.depth >= 0.03F);
        assertEquals(0, canvas.pose.last().pose().m32());
    }

    private static final class Canvas extends GuiGraphics {
        private PoseStack pose;
        private List<String> drawn;
        private float depth;

        private Canvas() {
            super(null, null);
        }

        @Override
        public PoseStack pose() {
            return pose;
        }

        @Override
        public void enableScissor(int minX, int minY, int maxX, int maxY) {
            drawn.add(minX + " " + minY + " " + maxX + " " + maxY);
        }

        @Override
        public void disableScissor() {
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
            depth = pose.last().pose().m32();
            drawn.add("text " + Integer.toHexString(color) + " " + shadow);
            return 0;
        }
    }

    private static FormattedCharSequence name(int... colors) {
        List<FormattedCharSequence> letters = new ArrayList<>();
        for (int color : colors) {
            letters.add(FormattedCharSequence.codepoint('a', Style.EMPTY.withColor(color)));
        }
        return FormattedCharSequence.composite(letters);
    }
}
