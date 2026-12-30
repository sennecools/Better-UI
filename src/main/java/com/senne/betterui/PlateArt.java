package com.senne.betterui;

import java.util.List;
import java.util.Map;

/** The shape of a name plate, 9 pixels high: two mirrored ends of 7 pixels around a middle that moves a little. */
record PlateArt(Kind kind, int rim, int top, int bottom, int dark, String[] ends) {
    static final int HEIGHT = 9;
    private static final int END = 7;
    private static final int NONE = -1;
    private static final int WHITE = 0xFFFFFF;
    private static final int[] WAVE = {0, 0, 1, 1, 2, 1, 1, 0};
    private static final int[] FLAME = {0, 0, 1, 1, 0, 0, 1, 0, 1, 0};

    private static final PlateArt AMETHYST = new PlateArt(Kind.AMETHYST, 0xDCC2FF, 0x9A63F0, 0x6A35C9, 0x3B1A80, new String[] {
            ".....44", "..4.411", "..41411", "4.41111", "1411222", ".122222", "..12222", "...2222", ".....33"});
    private static final PlateArt OCEAN = new PlateArt(Kind.OCEAN, 0xC8F6FF, 0x3FB4E6, 0x1F78B8, 0x10426E, new String[] {
            "....444", "..44111", ".411111", "4114111", "4111112", ".212222", "..22222", "...2222", "....333"});
    private static final PlateArt EMBER = new PlateArt(Kind.EMBER, 0xFFC25A, 0xE0621C, 0xAD3413, 0x4F1408, new String[] {
            "..4....", "..44..4", ".4144.4", ".411441", "4111111", "4112222", ".122222", "..22222", "...3333"});
    private static final PlateArt EMERALD = new PlateArt(Kind.EMERALD, 0xB8FFD8, 0x2FCF86, 0x148A58, 0x0A4A32, new String[] {
            "...4444", "..41111", ".414111", "4141111", "1112222", "1212222", ".122222", "..12222", "...3333"});
    private static final PlateArt ROYAL = new PlateArt(Kind.ROYAL, 0xFFD23A, 0x54448A, 0x30264F, 0x120D22, new String[] {
            "4..4444", "44.4111", ".444111", "4441111", "4442222", ".444222", "44.4222", "4..4222", "...4444"});
    private static final String[] NEUTRAL_ENDS = {
            ".....44", "...4411", "..41111", ".411111", "4111111", ".422222", "..42222", "...4422", ".....44"};

    private static final Map<List<Integer>, PlateArt> DEFAULTS = Map.of(
            List.of(0x5A2FB0, 0xB48CFF), AMETHYST,
            List.of(0x1F5F8B, 0x6DD5ED), OCEAN,
            List.of(0x8A3B14, 0xFFA64D), EMBER,
            List.of(0x1E6B45, 0x5CF2A5), EMERALD,
            List.of(0x2A2438, 0xFFD700), ROYAL);

    enum Kind {
        AMETHYST, OCEAN, EMBER, EMERALD, ROYAL, NEUTRAL
    }

    /** One row of equally coloured pixels, from {@code from} up to {@code to}. */
    interface Runs {
        void run(int from, int to, int row, int rgb);
    }

    /** The shape of a plate of the default catalog, told apart by its colours; any other plate keeps its own two. */
    static PlateArt of(NamePlates.Plate plate) {
        PlateArt own = DEFAULTS.get(List.of(plate.fill(), plate.border()));
        return own != null ? own : new PlateArt(Kind.NEUTRAL, plate.border(), plate.fill(), mix(plate.fill(), 0, 0.2),
                mix(plate.fill(), 0, 0.6), NEUTRAL_ENDS);
    }

    /** The same shape and rim with a deep inside, for a coloured name; royal is deep already. */
    PlateArt deep() {
        if (kind == Kind.ROYAL) {
            return this;
        }
        int inside = mix(top, dark, 0.66);
        // A light plate of its own colours goes deeper, until white reaches a contrast of 4 on it.
        while (BadgeRenderer.Look.luminance(inside) > 0.2125F) {
            inside = mix(inside, 0, 0.1);
        }
        return new PlateArt(kind, mix(rim, top, 0.35), inside, mix(bottom, dark, 0.8), mix(dark, 0, 0.25), ends);
    }

    /** The colour a plain name has to stand out against. */
    int body() {
        return kind == Kind.NEUTRAL ? top : bottom;
    }

    /** The plate of the given width at a moment in seconds; at 0 it is the still picture. */
    void paint(int width, double seconds, Runs out) {
        for (int row = 0; row < HEIGHT; row++) {
            int from = 0;
            int color = pixel(0, row, width, seconds);
            for (int x = 1; x <= width; x++) {
                int next = x < width ? pixel(x, row, width, seconds) : NONE;
                if (next != color || x == width) {
                    if (color != NONE) {
                        out.run(from, x, row, color);
                    }
                    from = x;
                    color = next;
                }
            }
        }
    }

    private int pixel(int x, int row, int width, double seconds) {
        int end = Math.min(x, width - 1 - x);
        if (end >= END) {
            return middle(x - END, row, width - 2 * END, seconds);
        }
        return switch (ends[row].charAt(end)) {
            case '4' -> rim;
            case '1' -> top;
            case '2' -> bottom;
            case '3' -> dark;
            default -> NONE;
        };
    }

    private int middle(int u, int row, int length, double seconds) {
        boolean upper = row < 4;
        int color = row == 0 ? rim : upper ? top : row < 8 ? bottom : kind == Kind.ROYAL || kind == Kind.NEUTRAL ? rim : dark;
        switch (kind) {
            case OCEAN -> {
                int crest = WAVE[(int) (u + seconds * 6) % WAVE.length];
                if (row < crest) {
                    return NONE;
                }
                boolean foam = (int) (u * 7 + seconds * 5) % 23 == 0 && row == 7 - (int) (seconds * 3 + u) % 4;
                return row == crest || foam ? rim : color;
            }
            case EMBER -> {
                int flame = FLAME[(int) (u * 3 + seconds * 9) % FLAME.length];
                if (row < flame) {
                    return NONE;
                }
                return row == flame ? rim : row < 5 - (int) (u * 5 + seconds * 7) % 3 ? top : bottom;
            }
            case AMETHYST -> {
                if (row > 0 && row < 8 && (u + row) % 11 == 0) {
                    color = upper ? mix(top, rim, 0.45) : mix(bottom, top, 0.55);
                }
                return sheen(color, u, row, length, seconds, WHITE);
            }
            case EMERALD -> {
                if (row > 0 && row < 8 && Math.floorMod(u - row, 13) < 2) {
                    color = upper ? mix(top, rim, 0.4) : mix(bottom, top, 0.5);
                }
                return sheen(color, u, row, length, seconds, WHITE);
            }
            case ROYAL -> {
                return sheen(color, u, row, length, seconds, rim);
            }
            default -> {
                return color;
            }
        }
    }

    // A slanted band of light that crosses the plate and then waits for a while.
    private static int sheen(int color, int u, int row, int length, double seconds, int light) {
        boolean lit = row < 8 && Math.abs(u + row - seconds * 38 % (length + 60) + 4) < 3;
        return lit ? mix(color, light, 0.3) : color;
    }

    static int mix(int from, int to, double share) {
        int mixed = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int a = from >> shift & 0xFF;
            int b = to >> shift & 0xFF;
            mixed |= (int) Math.rint(a + (b - a) * share) << shift;
        }
        return mixed;
    }
}
