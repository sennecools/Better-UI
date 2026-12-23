package com.senne.betterui;

import net.minecraft.client.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatAnimationTest {
    private static final long START = 5_000_000_000L;

    private final ChatAnimation animation = new ChatAnimation();

    @ParameterizedTest
    @CsvSource({"0, 0", "45, 0.578125", "90, 0.875", "135, 0.984375", "180, 1"})
    void fadesInAlongACubicEaseOut(long elapsed, float opacity) {
        GuiMessage.Line line = arrive(message("hi"), START);
        animation.frame(START + elapsed, false);
        assertEquals(opacity, animation.opacity(line), 1e-6F);
    }

    @ParameterizedTest
    @CsvSource({"0, -4", "45, -1.6875", "90, -0.5", "135, -0.0625", "180, 0"})
    void slidesInFromTheLeftMargin(long elapsed, float offset) {
        GuiMessage.Line line = arrive(message("hi"), START);
        animation.frame(START + elapsed, false);
        assertEquals(offset, animation.offset(line), 1e-6F);
    }

    @ParameterizedTest
    @CsvSource({"-1, 0", "0, 0", "45, 0.578125", "90, 0.875", "135, 0.984375", "180, 1", "10000, 1"})
    void focusedTextFadesOnItsClickPosition(long elapsed, float opacity) {
        GuiMessage.Line line = arrive(message("link"), START);
        animation.frame(START + elapsed, true);
        assertEquals(opacity, animation.opacity(line), 1e-6F);
        assertEquals(0, animation.offset(line));
    }

    @Test
    void changingFocusOnlyChangesTheSlide() {
        GuiMessage.Line line = arrive(message("link"), START);
        animation.frame(START + 45, false);
        assertEquals(-1.6875F, animation.offset(line), 1e-6F);
        animation.frame(START + 45, true);
        assertEquals(0, animation.offset(line));
        assertEquals(0.578125F, animation.opacity(line), 1e-6F);
        animation.frame(START + 90, false);
        assertEquals(-0.5F, animation.offset(line), 1e-6F);
        assertEquals(0.875F, animation.opacity(line), 1e-6F);
    }

    @Test
    void everyMillisecondMovesForwardAndSlowsDown() {
        GuiMessage.Line line = arrive(message("hi"), START);
        animation.frame(START, false);
        float opacity = animation.opacity(line);
        float offset = animation.offset(line);
        float step = Float.MAX_VALUE;
        for (int elapsed = 1; elapsed <= ChatAnimation.MILLIS; elapsed++) {
            animation.frame(START + elapsed, false);
            float next = animation.opacity(line);
            assertTrue(next >= opacity && next <= 1, "opacity after " + elapsed);
            assertTrue(next - opacity <= step + 1e-6F, "step after " + elapsed);
            assertTrue(animation.offset(line) >= offset && animation.offset(line) <= 0, "offset after " + elapsed);
            step = next - opacity;
            opacity = next;
            offset = animation.offset(line);
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, -180, -START})
    void aFrameFromBeforeTheMessageIsClampedToTheStart(long elapsed) {
        GuiMessage.Line line = arrive(message("hi"), START);
        animation.frame(START + elapsed, false);
        assertEquals(0, animation.opacity(line));
        assertEquals(-ChatAnimation.SLIDE, animation.offset(line));
    }

    @ParameterizedTest
    @ValueSource(longs = {180, 181, 10_000, Integer.MAX_VALUE + 1L})
    void aFinishedLineStaysExactlyInPlace(long elapsed) {
        GuiMessage.Line line = arrive(message("hi"), START);
        animation.frame(START + elapsed, false);
        assertSettled(line);
    }

    @Test
    void historyNeverAnimates() {
        GuiMessage message = message("restored");
        GuiMessage.Line line = line(message);
        animation.follow(line, message);
        animation.frame(START, false);
        assertSettled(line);
    }

    @Test
    void layingOutAgainContinuesInsteadOfReplaying() {
        GuiMessage message = message("hi");
        arrive(message, START);
        GuiMessage.Line again = line(message);
        animation.follow(again, message);
        animation.frame(START + 90, false);
        assertEquals(0.875F, animation.opacity(again), 1e-6F);
        animation.frame(START + 180, false);
        assertSettled(again);
    }

    @Test
    void layingOutAfterTheAnimationNeverReplays() {
        GuiMessage message = message("hi");
        arrive(message, START);
        animation.frame(START + 500, false);
        GuiMessage.Line again = line(message);
        animation.follow(again, message);
        assertSettled(again);

        arrive(message("next"), START + 600);
        animation.frame(START + 600, false);
        GuiMessage.Line later = line(message);
        animation.follow(later, message);
        assertSettled(again);
        assertSettled(later);
    }

    @Test
    void allLinesOfAMessageMoveTogether() {
        GuiMessage message = message("long");
        GuiMessage.Line first = arrive(message, START);
        GuiMessage.Line second = line(message);
        animation.follow(second, message);
        animation.frame(START + 60, false);
        assertEquals(animation.opacity(first), animation.opacity(second));
        assertEquals(animation.offset(first), animation.offset(second));
    }

    @Test
    void anEqualMessageDoesNotRestartTheFirst() {
        GuiMessage first = message("spam");
        GuiMessage second = new GuiMessage(first.addedTime(), first.content(), null, null);
        assertEquals(first, second);
        GuiMessage.Line older = arrive(first, START);
        GuiMessage.Line newer = arrive(second, START + 90);
        assertEquals(older, newer);
        animation.frame(START + 90, false);
        assertEquals(0.875F, animation.opacity(older), 1e-6F);
        assertEquals(0, animation.opacity(newer));
        animation.frame(START + 180, false);
        assertSettled(older);
        assertEquals(0.875F, animation.opacity(newer), 1e-6F);
    }

    private GuiMessage.Line arrive(GuiMessage message, long now) {
        animation.arrive(message, now);
        GuiMessage.Line line = line(message);
        animation.follow(line, message);
        return line;
    }

    private void assertSettled(GuiMessage.Line line) {
        assertEquals(1, animation.opacity(line));
        assertEquals(0, animation.offset(line));
    }

    private static GuiMessage message(String text) {
        return new GuiMessage(20, Component.literal(text), null, null);
    }

    // Blank lines all share one sequence, so equal lines of different messages do occur.
    private static GuiMessage.Line line(GuiMessage message) {
        return new GuiMessage.Line(message.addedTime(), FormattedCharSequence.EMPTY, null, true);
    }
}
