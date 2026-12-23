package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.GuiMessage;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InlineImagesTest {
    private static final String URL = "https://cdn.discordapp.com/attachments/1/2/cat.gif";

    @ParameterizedTest
    @CsvSource({
            // width, height, chat width, line height, expected width, expected height, expected lines
            "100, 50, 320, 9, 100, 50, 6",
            "498, 280, 320, 9, 92, 52, 6",
            "2000, 100, 320, 9, 180, 9, 2",
            "2000, 100, 40, 9, 40, 2, 1",
            "16, 16, 320, 9, 16, 16, 2",
            "1, 4000, 320, 9, 1, 52, 6",
            "4000, 1, 320, 9, 180, 1, 1",
            "498, 280, 320, 18, 180, 101, 6"
    })
    void imagesFitInSixLinesAndTheChat(int width, int height, int chatWidth, int lineHeight, int shownWidth, int shownHeight, int count) {
        List<InlineImageLine> lines = InlineImageLine.lines(URL, new InlineImages.Size(width, height), chatWidth, lineHeight);
        assertEquals(count, lines.size());
        assertEquals(shownWidth, lines.getFirst().width(null));
        int row = 0;
        for (InlineImageLine line : lines) {
            assertEquals(row, line.from());
            assertTrue(line.to() >= line.from() && line.to() - line.from() <= lineHeight);
            row = line.to();
        }
        assertEquals(shownHeight, row);
    }

    // Vanilla draws the text of a line 8 pixels above its bottom without spacing.
    @ParameterizedTest
    @CsvSource({"0, 9, 99", "0.5, 13, 97", "1, 18, 94"})
    void linesTouchAtEverySpacing(double spacing, int height, int top) {
        assertEquals(height, InlineImageLine.lineHeight(spacing));
        assertEquals(top, InlineImageLine.top(100, spacing));
    }

    @Test
    void growingMessagesKeepTheBottomOfAScrolledChat() {
        List<GuiMessage.Line> before = chat(1, 1, 2, 3);
        assertEquals(2, InlineImages.scrollAfter(before, 2, before));
        assertEquals(3, InlineImages.scrollAfter(before, 3, before));
        assertEquals(8, InlineImages.scrollAfter(before, 2, chat(7, 1, 2, 3)));
        assertEquals(9, InlineImages.scrollAfter(before, 3, chat(7, 1, 2, 3)));
        assertEquals(3, InlineImages.scrollAfter(before, 6, chat(1, 1, 1, 1)));
        assertEquals(7, InlineImages.scrollAfter(before, 6, chat(7)));
    }

    // From new to old, like the chat keeps them.
    private static List<GuiMessage.Line> chat(int... messages) {
        List<GuiMessage.Line> lines = new ArrayList<>();
        for (int count : messages) {
            for (int line = 0; line < count; line++) {
                lines.add(new GuiMessage.Line(0, FormattedCharSequence.EMPTY, null, line == 0));
            }
        }
        return lines;
    }
}
