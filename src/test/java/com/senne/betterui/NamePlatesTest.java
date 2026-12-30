package com.senne.betterui;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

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

    @Test
    void thePlatesOfTheDefaultCatalogHaveTheirOwnShapeAndOthersKeepTheirColors() {
        assertEquals(PlateArt.Kind.AMETHYST, art(0x5A2FB0, 0xB48CFF).kind());
        assertEquals(PlateArt.Kind.OCEAN, art(0x1F5F8B, 0x6DD5ED).kind());
        assertEquals(PlateArt.Kind.EMBER, art(0x8A3B14, 0xFFA64D).kind());
        assertEquals(PlateArt.Kind.EMERALD, art(0x1E6B45, 0x5CF2A5).kind());
        assertEquals(PlateArt.Kind.ROYAL, art(0x2A2438, 0xFFD700).kind());

        PlateArt custom = art(0x808080, 0xFF0000);
        assertEquals(PlateArt.Kind.NEUTRAL, custom.kind());
        assertEquals(0x808080, custom.body());
        assertEquals(0xFF0000, custom.rim());
        assertEquals(painted(custom, 40, 0), painted(custom, 40, 3.7));
    }

    @Test
    void everyShapeFillsTheWidthOfItsNameAndOnlyTheDefaultOnesMove() {
        for (PlateArt art : List.of(art(0x5A2FB0, 0xB48CFF), art(0x1F5F8B, 0x6DD5ED), art(0x8A3B14, 0xFFA64D),
                art(0x1E6B45, 0x5CF2A5), art(0x2A2438, 0xFFD700), art(1, 2))) {
            int width = 30 + NamePlates.EXTRA_WIDTH;
            int left = width;
            int right = 0;
            for (List<Integer> run : painted(art, width, 0.4)) {
                left = Math.min(left, run.get(0));
                right = Math.max(right, run.get(1));
                assertEquals(true, run.get(2) >= 0 && run.get(2) < PlateArt.HEIGHT, art.kind().name());
            }
            assertEquals(0, left, art.kind().name());
            assertEquals(width, right, art.kind().name());
            if (art.kind() != PlateArt.Kind.NEUTRAL) {
                assertNotEquals(painted(art, width, 0.4), painted(art, width, 0.9), art.kind().name());
            }
        }
    }

    private static PlateArt art(int fill, int border) {
        return PlateArt.of(new NamePlates.Plate(fill, border, "Alex"));
    }

    private static List<List<Integer>> painted(PlateArt art, int width, double seconds) {
        List<List<Integer>> runs = new ArrayList<>();
        art.paint(width, seconds, (from, to, row, rgb) -> runs.add(List.of(from, to, row, rgb)));
        return runs;
    }
}
