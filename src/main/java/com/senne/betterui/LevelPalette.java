package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.FastColor;

/** The RGB colors of one level-up: those of the player's level-up effect, or gold without one. */
record LevelPalette(int primary, int secondary, int light, int dark, int wordTop, int numberTop, List<Integer> colors,
        List<Integer> sparks) {
    static final LevelPalette GOLD = new LevelPalette(0xFFB020, 0xFF9D1C, 0xFFE08A, 0x2A1704, 0xFFF2B0, 0xFFF6C8,
            List.of(0xFFB020, 0xFF9D1C, 0xFFD75A), List.of(0xFFD75A, 0xFFF3B8, 0xFF9D1C, 0x9DFF6A));
    /** The least luminance of a color, so that it reads against its own dark outline. */
    static final double READABLE = 0.18;
    private static final int WHITE = 0xFFFFFF;
    private static final int NIGHT = 0x0A0608;

    static LevelPalette of(List<Integer> effect) {
        if (effect.isEmpty()) {
            return GOLD;
        }
        List<Integer> colors = effect.stream().map(LevelPalette::readable).toList();
        int primary = colors.get(0);
        int secondary = colors.get(1 % colors.size());
        int light = mix(primary, WHITE, 0.74F);
        List<Integer> sparks = new ArrayList<>(colors);
        sparks.add(light);
        return new LevelPalette(primary, secondary, light, mix(primary, NIGHT, 0.84F), light,
                mix(secondary, WHITE, 0.78F), colors, List.copyOf(sparks));
    }

    /** Color {@code index} of the effect; past the last one it starts again. */
    int color(int index) {
        return colors.get(Math.floorMod(index, colors.size()));
    }

    private static int readable(int color) {
        int rgb = color & WHITE;
        for (int step = 1; luminance(rgb) < READABLE; step++) {
            rgb = mix(color & WHITE, WHITE, step / 20F);
        }
        return rgb;
    }

    static double luminance(int rgb) {
        return 0.2126 * linear(rgb >> 16 & 255) + 0.7152 * linear(rgb >> 8 & 255) + 0.0722 * linear(rgb & 255);
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static int mix(int from, int to, float part) {
        return FastColor.ARGB32.lerp(part, from, to) & WHITE;
    }
}
