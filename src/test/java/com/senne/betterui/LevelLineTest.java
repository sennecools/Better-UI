package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelLineTest {
    private static final StringSplitter SPLITTER = new StringSplitter((codePoint, style) -> 6);

    @ParameterizedTest
    @ValueSource(strings = {"Alex reached Level 25", "Alex reached Level 25!"})
    void theServerLineGetsItsColours(String message) {
        List<LevelLine> lines = LevelLine.lines(Component.literal(message), 320, SPLITTER, true);

        assertEquals(1, lines.size());
        assertEquals("Alex reached Level 25", text(lines.getFirst()));
        List<Integer> colors = colors(lines.getFirst());
        assertEquals(0xFFFFFF, colors.getFirst());
        assertEquals(0xAAAAAA, colors.get("Alex ".length()));
        assertEquals(0xFFC23D, colors.getLast());
    }

    @ParameterizedTest
    @ValueSource(strings = {"<Alex> I reached Level 5", "Alex: reached Level 5", "Alex reached Level", "Alex reached Level 5 today"})
    void otherMessagesStayAsTheyAre(String message) {
        assertEquals(List.of(), LevelLine.lines(Component.literal(message), 320, SPLITTER, true));
    }

    @Test
    void aNarrowChatWrapsBehindTheIcon() {
        List<LevelLine> lines = LevelLine.lines(Component.literal("Alex reached Level 25!"), 100, SPLITTER, true);

        assertEquals(List.of(true, false), lines.stream().map(LevelLine::first).toList());
        assertTrue(lines.stream().allMatch(line -> line.width(SPLITTER) <= 100));
    }

    @Test
    void theChatUsesTheLine() {
        List<FormattedCharSequence> lines =
                ChatLayout.wrap(Component.literal("Alex reached Level 25!"), 320, 9, SPLITTER, true, text -> List.of());

        assertEquals(1, lines.stream().filter(LevelLine.class::isInstance).count());
    }

    private static String text(LevelLine line) {
        StringBuilder text = new StringBuilder();
        line.accept((index, style, codePoint) -> text.appendCodePoint(codePoint) != null);
        return text.toString();
    }

    private static List<Integer> colors(LevelLine line) {
        List<Integer> colors = new ArrayList<>();
        line.accept((index, style, codePoint) -> colors.add(color(style.getColor())));
        return colors;
    }

    private static int color(TextColor color) {
        return color.getValue();
    }
}
