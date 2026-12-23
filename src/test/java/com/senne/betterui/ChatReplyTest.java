package com.senne.betterui;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatReplyTest {
    private static final int MUTED = MenuPainter.Tone.IDLE.color;
    private static final int ACCENT = MenuPainter.VIOLET;

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            ''         | '  ┌─ Reply: '
            ''         | '┌─ Reply: '
            ''         | '┌── Reply: '
            ''         | '┌─ '
            ''         | '↳ '
            ''         | '  ↳ '
            ''         | '↳ Reply: '
            ''         | '┌─ ↳ '
            ''         | '  ┌─ ↳ Reply: '
            ''         | 'Reply: '
            ''         | '  Reply:   '
            '[12:34] ' | '  ┌─ Reply: '
            '[12:34] ' | 'Reply: '
            '[12:34:56] ' | '↳ '
            '[1:23 PM] ' | '  ┌─ Reply: '
            """)
    void findsTheMarker(String clock, String marker) {
        String header = clock + marker + "is this fixed?";
        int start = clock.length();
        int end = start + marker.length();
        assertEquals(new ChatReply.Match(start, end, header.length()), ChatReply.parse(header));
        String message = header + "\n[Discord] SenNerd: yes";
        ChatReply.Match match = ChatReply.parse(message);
        assertEquals(new ChatReply.Match(start, end, header.length() + 1), match);
        assertEquals("is this fixed?\n", message.substring(match.end(), match.bodyStart()));
        assertEquals("[Discord] SenNerd: yes", message.substring(match.bodyStart()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "[Owner] senne1009: is this fixed?",
        "Reply: again",
        "↳ again",
        "┌─ Reply: again",
        "(attachment)",
        "👨‍🦼 :pepe: 🎉"
    })
    void keepsTheWholeQuote(String quote) {
        String text = "  ┌─ Reply: " + quote + "\n[Discord] SenNerd: yes";
        ChatReply.Match match = ChatReply.parse(text);
        assertEquals(quote + "\n", text.substring(match.end(), match.bodyStart()));
    }

    @Test
    void countsUtf16Units() {
        String text = "↳ 👨‍🦼 hi 🎉\n[Discord] 👑: yes";
        ChatReply.Match match = ChatReply.parse(text);
        assertEquals(new ChatReply.Match(0, 2, text.indexOf('\n') + 1), match);
        assertEquals("[Discord] 👑: yes", text.substring(match.bodyStart()));
    }

    @Test
    void theBodyStartsAfterTheFirstNewline() {
        String text = "Reply: hey\n[Discord] SenNerd: one\n↳ two";
        assertEquals("[Discord] SenNerd: one\n↳ two", text.substring(ChatReply.parse(text).bodyStart()));
        assertEquals(new ChatReply.Match(0, 7, 11), ChatReply.parse("Reply: hey\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        " ",
        "hey",
        "hey Reply: you",
        "hey ↳ you",
        "hey\nReply: you",
        "hey\n  ┌─ Reply: you\n[Discord] SenNerd: yes",
        "<senne1009> Reply: hey",
        "<senne1009> ↳ hey",
        "[Owner] senne1009: Reply: hey",
        "[Owner] senne1009:   ┌─ Reply: hey",
        "[Discord] SenNerd: ↳ hey",
        "[12:34] <senne1009> Reply: hey",
        "[12:34] [Discord] SenNerd: Reply: hey",
        "[Discord] SenNerd (replying to senne1009): hey",
        "Reply to hey",
        "Replying: hey",
        "reply: hey",
        "Reply:hey",
        "↳hey",
        "┌─hey",
        "┌ hey"
    })
    void ignoresTextWithoutALeadingMarker(String text) {
        assertNull(ChatReply.parse(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Reply:", "Reply: ", "↳", "↳  ", "┌─", "  ┌─ ", "┌─ Reply:", "  ┌─ Reply: ", "↳ Reply:", "┌─ ↳ ", "[12:34] Reply: "})
    void ignoresAMarkerWithoutAQuote(String header) {
        assertNull(ChatReply.parse(header));
        assertNull(ChatReply.parse(header + "\n[Discord] SenNerd: yes"));
    }

    @Test
    void theConnectorTurnsFromTheLineBelowToTheBar() {
        assertEquals(List.of(
                new ChatReply.Box(103, 53, 114, 54, MUTED),
                new ChatReply.Box(103, 54, 104, 58, MUTED),
                new ChatReply.Box(116, 50, 118, 58, ACCENT)), ChatReply.connector(100, 50, 20, 0));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, 0.25, 0.5, 1})
    void theConnectorReachesTheLineBelow(double spacing) {
        int bottom = InlineImageLine.top(50, spacing) + InlineImageLine.lineHeight(spacing);
        List<ChatReply.Box> boxes = ChatReply.connector(100, 50, 20, spacing);
        assertEquals(bottom, boxes.get(1).bottom());
        assertTrue(boxes.stream().allMatch(box -> box.top() >= InlineImageLine.top(50, spacing) && box.bottom() <= bottom));
    }

    @Test
    void theConnectorStaysInItsWidthWithoutOverlap() {
        for (int width = 0; width <= 80; width++) {
            List<ChatReply.Box> boxes = ChatReply.connector(100, 50, width, 0);
            for (ChatReply.Box box : boxes) {
                assertTrue(box.left() >= 100 && box.right() <= 100 + width, "width " + width);
                assertTrue(box.left() < box.right() && box.top() < box.bottom(), "width " + width);
                assertFalse(boxes.stream().anyMatch(other -> other != box && overlap(box, other)), "width " + width);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "3, 0", "4, 1", "10, 1", "11, 3", "40, 3"})
    void aNarrowConnectorKeepsOnlyTheBar(int width, int boxes) {
        List<ChatReply.Box> connector = ChatReply.connector(100, 50, width, 0);
        assertEquals(boxes, connector.size());
        assertTrue(connector.isEmpty() || connector.getLast().color() == ACCENT);
    }

    private static boolean overlap(ChatReply.Box a, ChatReply.Box b) {
        return a.left() < b.right() && b.left() < a.right() && a.top() < b.bottom() && b.top() < a.bottom();
    }
}
