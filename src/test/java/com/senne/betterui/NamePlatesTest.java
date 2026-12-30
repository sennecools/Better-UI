package com.senne.betterui;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void aWhiteNameKeepsTheBrightPlate() {
        for (NamePlates.Plate plate : catalog()) {
            FormattedCharSequence name = NamePlates.readable(name(-1), plate);
            assertEquals(List.of(-1), colors(name));
            assertEquals(PlateArt.of(plate), NamePlates.art(plate, name));
            FormattedCharSequence white = NamePlates.readable(name(0xFFFFFF), plate);
            assertEquals(List.of(0xFFFFFF), colors(white));
            assertEquals(PlateArt.of(plate), NamePlates.art(plate, white));
        }
    }

    @Test
    void aColoredNameStandsOnADeepInsideWithTheSameShape() {
        NamePlates.Plate amethyst = new NamePlates.Plate(0x5A2FB0, 0xB48CFF, "Alex");
        PlateArt bright = PlateArt.of(amethyst);
        PlateArt deep = NamePlates.art(amethyst, NamePlates.readable(name(0xFFD700), amethyst));

        assertEquals(new PlateArt(PlateArt.Kind.AMETHYST, 0xC5A1FA, 0x5B33A6, 0x441F8F, 0x2C1460, bright.ends()), deep);
        assertEquals(List.of(0xFFD700), colors(NamePlates.readable(name(0xFFD700), amethyst)));
        NamePlates.Plate royal = new NamePlates.Plate(0x2A2438, 0xFFD700, "Alex");
        assertEquals(PlateArt.of(royal), NamePlates.art(royal, name(0xFFD700)));
    }

    @Test
    void aColorThatIsHardToReadIsMixedWithWhiteLetterByLetter() {
        for (NamePlates.Plate plate : catalog()) {
            FormattedCharSequence name = NamePlates.readable(name(0, 0x1A1A6E, 0xFF4A4A, 0xFFFFFF), plate);
            List<Integer> colors = colors(name);
            int body = PlateArt.of(plate).deep().top();
            for (int color : colors) {
                assertTrue(contrast(color, body) >= 4, plate + " " + Integer.toHexString(color));
            }
            assertNotEquals(0xFFFFFF, colors.get(0));
            assertNotEquals(0xFFFFFF, colors.get(1));
            assertEquals(0xFFFFFF, colors.get(3));
            // A second pass changes nothing, and the frame still sees a colored name.
            assertEquals(colors, colors(NamePlates.readable(name, plate)));
            assertEquals(PlateArt.of(plate).deep(), NamePlates.art(plate, name));
        }
    }

    @Test
    void aLightPlateOfItsOwnColorsStaysReadable() {
        NamePlates.Plate light = new NamePlates.Plate(0xF0F0F0, 0xFFFFFF, "Alex");
        FormattedCharSequence plain = NamePlates.readable(name(-1), light);
        assertEquals(List.of(0), colors(plain));
        assertEquals(PlateArt.of(light), NamePlates.art(light, plain));

        FormattedCharSequence colored = NamePlates.readable(name(0xFF4A4A), light);
        PlateArt art = NamePlates.art(light, colored);
        assertEquals(PlateArt.of(light).deep(), art);
        assertTrue(contrast(colors(colored).getFirst(), art.top()) >= 4);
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

    private static List<NamePlates.Plate> catalog() {
        return Stream.of(new int[] {0x5A2FB0, 0xB48CFF}, new int[] {0x1F5F8B, 0x6DD5ED}, new int[] {0x8A3B14, 0xFFA64D},
                new int[] {0x1E6B45, 0x5CF2A5}, new int[] {0x2A2438, 0xFFD700})
                .map(colors -> new NamePlates.Plate(colors[0], colors[1], "Alex")).toList();
    }

    // One letter per color; a negative color is a letter without one.
    private static FormattedCharSequence name(int... colors) {
        return FormattedCharSequence.composite(IntStream.of(colors)
                .mapToObj(color -> FormattedCharSequence.forward("a",
                        color < 0 ? Style.EMPTY : Style.EMPTY.withColor(color)))
                .toList());
    }

    private static List<Integer> colors(FormattedCharSequence name) {
        List<Integer> colors = new ArrayList<>();
        name.accept((index, style, codePoint) -> {
            colors.add(style.getColor() == null ? -1 : style.getColor().getValue());
            return true;
        });
        return colors;
    }

    private static float contrast(int first, int second) {
        float a = BadgeRenderer.Look.luminance(first) + 0.05F;
        float b = BadgeRenderer.Look.luminance(second) + 0.05F;
        return Math.max(a, b) / Math.min(a, b);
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
