package com.senne.betterui;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NamePlatesTest {
    @Test
    void thePlateIsFoundInsideADecoratedChatLine() {
        Component mark = Component.literal("").withStyle(style -> style.withInsertion("betterleveling:plate:5a2fb0:b48cff:Alex"));
        Component sender = Component.empty().append(mark).append("Alex");

        assertEquals(Optional.of(new NamePlates.Plate(0x5A2FB0, 0xB48CFF, "Alex")),
                NamePlates.find(Component.translatable("chat.type.text", sender, "hello")));
        assertEquals(Optional.empty(), NamePlates.find(Component.translatable("chat.type.text", "Alex", "hello")));
    }

    @Test
    void onlyNameColorsThatWouldVanishOnThePlateChange() {
        Style dark = Style.EMPTY.withColor(0x1A1A6E);
        Style gold = Style.EMPTY.withColor(0xFFD700);

        assertEquals(TextColor.fromRgb(0xFFFFFF), NamePlates.readable(dark, 0x2A2438).getColor());
        assertEquals(gold, NamePlates.readable(gold, 0x2A2438));
        assertEquals(TextColor.fromRgb(0), NamePlates.readable(Style.EMPTY, 0xF0F0F0).getColor());
    }
}
