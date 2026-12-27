package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.ClickEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InlineImageLineTest {
    private static final String URL = "https://cdn.discordapp.com/attachments/1/2/cat.png";
    private static final ClickEvent OPEN = new ClickEvent(ClickEvent.Action.OPEN_URL, URL);

    @ParameterizedTest
    @CsvSource({
            // width, height, chat width, line height, expected width, expected height
            "10, 5, 320, 9, 10, 5",
            "100, 50, 320, 9, 100, 50",
            "512, 288, 320, 18, 180, 101",
            "288, 512, 320, 9, 29, 52",
            "512, 1, 40, 9, 40, 1"
    })
    void anImageInReservedLinesKeepsItsOwnSize(int width, int height, int chatWidth, int lineHeight, int shownWidth, int shownHeight) {
        InlineImages.Size size = new InlineImages.Size(width, height);
        List<InlineImageLine> lines = InlineImageLine.reserved(URL, size, chatWidth, lineHeight);
        assertEquals(InlineImageLine.reserved(URL, null, chatWidth, lineHeight).size(), lines.size());
        int rows = 0;
        for (InlineImageLine line : lines) {
            assertEquals(shownWidth, line.width(null));
            assertEquals(rows, line.from());
            assertTrue(line.to() >= line.from() && line.to() - line.from() <= lineHeight);
            if (line.from() < line.to()) {
                assertEquals(OPEN, line.styleAt(null, 0).getClickEvent());
                assertEquals(OPEN, line.styleAt(null, shownWidth - 1).getClickEvent());
            } else {
                assertNull(line.styleAt(null, 0));
            }
            rows = line.to();
        }
        assertEquals(shownHeight, rows);
    }

    @ParameterizedTest
    @CsvSource({"180, 101", "100, 50", "43, 76", "15, 15", "10, 5", "3, 40", "1, 1", "180, 1"})
    void thePlayMarkStaysInTheMiddleOfItsPicture(int width, int height) {
        List<ChatReply.Box> mark = InlineImageLine.playMark(100, 30, width, height, 0, height);
        List<ChatReply.Box> disc = colored(mark, UiPalette.BACKDROP);
        int left = disc.stream().mapToInt(ChatReply.Box::left).min().orElseThrow();
        int right = disc.stream().mapToInt(ChatReply.Box::right).max().orElseThrow();
        int top = disc.getFirst().top();
        int bottom = disc.getLast().bottom();
        assertTrue(left >= 100 && right <= 100 + width, mark.toString());
        assertTrue(top >= 30 && bottom <= 30 + height, mark.toString());
        assertTrue(Math.abs((left - 100) - (100 + width - right)) <= 1, mark.toString());
        assertTrue(Math.abs((top - 30) - (30 + height - bottom)) <= 1, mark.toString());
        for (ChatReply.Box part : colored(mark, UiPalette.TEXT)) {
            assertTrue(disc.stream().anyMatch(row -> row.top() == part.top() && row.bottom() == part.bottom()
                    && row.left() <= part.left() && row.right() >= part.right()), part.toString());
        }
    }

    @Test
    void thePlayMarkIsATriangleThatPointsRight() {
        List<ChatReply.Box> triangle = colored(InlineImageLine.playMark(0, 0, 100, 50, 0, 50), UiPalette.TEXT);
        assertTrue(triangle.size() >= 3);
        List<Integer> lengths = triangle.stream().map(row -> row.right() - row.left()).toList();
        assertEquals(1, triangle.stream().map(ChatReply.Box::left).distinct().count());
        assertEquals(lengths, lengths.reversed());
        assertTrue(lengths.get(lengths.size() / 2) > lengths.getFirst(), lengths.toString());
    }

    @ParameterizedTest
    @CsvSource({"9", "13", "18"})
    void theSlicesOfThePlayMarkMakeOneMark(int lineHeight) {
        List<InlineImageLine> lines = InlineImageLine.reserved(URL, new InlineImages.Size(512, 288), 320, lineHeight);
        int width = lines.getFirst().width(null);
        int height = lines.getLast().to();
        List<ChatReply.Box> slices = new ArrayList<>();
        for (InlineImageLine line : lines) {
            List<ChatReply.Box> slice = InlineImageLine.playMark(7, 20, width, height, line.from(), line.to());
            assertTrue(slice.stream().allMatch(box -> box.top() >= 20 + line.from() && box.bottom() <= 20 + line.to()), slice.toString());
            slices.addAll(slice);
        }
        assertEquals(InlineImageLine.playMark(7, 20, width, height, 0, height), slices);
        assertEquals(List.of(), InlineImageLine.playMark(7, 20, width, height, height, height));
    }

    private static List<ChatReply.Box> colored(List<ChatReply.Box> boxes, int color) {
        return boxes.stream().filter(box -> box.color() == color).toList();
    }
}
