package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

class ChatIconsTest {
    private static Component marked(String text, String mark) {
        return Component.literal(text).withStyle(style -> style.withInsertion(mark));
    }

    @Test
    void findsWhereEachIconGoesInTheTextOfTheLine() {
        Component line = Component.empty()
                .append(marked("+ ", "betterui:icon-instead:emerald"))
                .append("Sold 16x ")
                .append(marked("Ender ", "betterui:icon:pearl"))
                .append(marked("Pearl", "betterui:icon:pearl"))
                .append(" for ")
                .append(marked("180 coins", "betterui:icon:coin"))
                .append(marked(" x", "another mod"));

        assertEquals(List.of(new ChatIcons.Spot(0, 2, "emerald"), new ChatIcons.Spot(11, 11, "pearl"),
                new ChatIcons.Spot(27, 27, "coin")), ChatIcons.find(line));
    }

    @Test
    void boundsWhatAServerCanMakeTheChatDraw() {
        MutableComponent line = Component.empty()
                .append(marked("big", "betterui:icon:" + "x".repeat(ChatIcons.MAX_ICON_LENGTH + 1)));
        for (int i = 0; i < ChatIcons.MAX_SPOTS + 5; i++) {
            line.append(marked("a", "betterui:icon:" + i));
        }

        assertEquals(ChatIcons.MAX_SPOTS, ChatIcons.find(line).size());
        assertEquals("0", ChatIcons.find(line).getFirst().icon());
    }

    @Test
    void takesOnlyItsOwnMarksOutOfAStyle() {
        assertNull(ChatIcons.withoutMarker(Style.EMPTY.withInsertion("betterui:icon:coin")).getInsertion());
        assertEquals("Steve", ChatIcons.withoutMarker(Style.EMPTY.withInsertion("Steve")).getInsertion());
    }
}
