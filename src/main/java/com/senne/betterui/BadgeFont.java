package com.senne.betterui;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** The wide letters of badges and {@link Ui#small}, in capitals only and drawn pixel by pixel because the game font blurs at this size. */
final class BadgeFont {
    static final int HEIGHT = 5;
    static final int SPACING = 1;
    private static final Map<Integer, String[]> GLYPHS = new HashMap<>();
    private static final String[] MISSING = {"###", "#.#", "#.#", "#.#", "###"};

    static {
        glyph(' ', "...", "...", "...", "...", "...");
        glyph('A', ".###.", "#...#", "#####", "#...#", "#...#");
        glyph('B', "####.", "#...#", "####.", "#...#", "####.");
        glyph('C', ".####", "#....", "#....", "#....", ".####");
        glyph('D', "####.", "#...#", "#...#", "#...#", "####.");
        glyph('E', "#####", "#....", "####.", "#....", "#####");
        glyph('F', "#####", "#....", "####.", "#....", "#....");
        glyph('G', ".####", "#....", "#..##", "#...#", ".####");
        glyph('H', "#...#", "#...#", "#####", "#...#", "#...#");
        glyph('I', "###", ".#.", ".#.", ".#.", "###");
        glyph('J', "....#", "....#", "....#", "#...#", ".###.");
        glyph('K', "#...#", "#..#.", "###..", "#..#.", "#...#");
        glyph('L', "#....", "#....", "#....", "#....", "#####");
        glyph('M', "#...#", "##.##", "#.#.#", "#...#", "#...#");
        glyph('N', "#...#", "##..#", "#.#.#", "#..##", "#...#");
        glyph('O', ".###.", "#...#", "#...#", "#...#", ".###.");
        glyph('P', "####.", "#...#", "####.", "#....", "#....");
        glyph('Q', ".###.", "#...#", "#.#.#", "#..#.", ".##.#");
        glyph('R', "####.", "#...#", "####.", "#..#.", "#...#");
        glyph('S', ".####", "#....", ".###.", "....#", "####.");
        glyph('T', "#####", "..#..", "..#..", "..#..", "..#..");
        glyph('U', "#...#", "#...#", "#...#", "#...#", ".###.");
        glyph('V', "#...#", "#...#", "#...#", ".#.#.", "..#..");
        glyph('W', "#...#", "#...#", "#.#.#", "##.##", "#...#");
        glyph('X', "#...#", ".#.#.", "..#..", ".#.#.", "#...#");
        glyph('Y', "#...#", ".#.#.", "..#..", "..#..", "..#..");
        glyph('Z', "#####", "...#.", "..#..", ".#...", "#####");
        glyph('0', ".###.", "#..##", "#.#.#", "##..#", ".###.");
        glyph('1', ".#.", "##.", ".#.", ".#.", "###");
        glyph('2', "####.", "....#", ".###.", "#....", "#####");
        glyph('3', "####.", "....#", ".###.", "....#", "####.");
        glyph('4', "#...#", "#...#", "#####", "....#", "....#");
        glyph('5', "#####", "#....", "####.", "....#", "####.");
        glyph('6', ".###.", "#....", "####.", "#...#", ".###.");
        glyph('7', "#####", "....#", "...#.", "..#..", "..#..");
        glyph('8', ".###.", "#...#", ".###.", "#...#", ".###.");
        glyph('9', ".###.", "#...#", ".####", "....#", ".###.");
        glyph('!', "#", "#", "#", ".", "#");
        glyph('"', "#.#", "#.#", "...", "...", "...");
        glyph('#', ".#.#.", "#####", ".#.#.", "#####", ".#.#.");
        glyph('$', ".####", "#.#..", ".###.", "..#.#", "####.");
        glyph('%', "#...#", "...#.", "..#..", ".#...", "#...#");
        glyph('&', ".##..", "#..#.", ".##..", "#..#.", ".##.#");
        glyph('\'', "#", "#", ".", ".", ".");
        glyph('(', ".#", "#.", "#.", "#.", ".#");
        glyph(')', "#.", ".#", ".#", ".#", "#.");
        glyph('*', "...", "#.#", ".#.", "#.#", "...");
        glyph('+', "...", ".#.", "###", ".#.", "...");
        glyph(',', "..", "..", "..", ".#", "#.");
        glyph('-', "...", "...", "###", "...", "...");
        glyph('.', ".", ".", ".", ".", "#");
        glyph('/', "...#", "..#.", "..#.", ".#..", "#...");
        glyph(':', ".", "#", ".", "#", ".");
        glyph(';', "..", ".#", "..", ".#", "#.");
        glyph('<', "...#", "..#.", ".#..", "..#.", "...#");
        glyph('=', "...", "###", "...", "###", "...");
        glyph('>', "#...", ".#..", "..#.", ".#..", "#...");
        glyph('?', "###.", "...#", ".##.", "....", ".#..");
        glyph('@', ".###.", "#..##", "#.#.#", "#.###", ".###.");
        glyph('[', "##", "#.", "#.", "#.", "##");
        glyph('\\', "#...", ".#..", ".#..", "..#.", "...#");
        glyph(']', "##", ".#", ".#", ".#", "##");
        glyph('^', ".#.", "#.#", "...", "...", "...");
        glyph('_', "...", "...", "...", "...", "###");
        glyph('`', "#.", ".#", "..", "..", "..");
        glyph('{', ".##", ".#.", "#..", ".#.", ".##");
        glyph('|', "#", "#", "#", "#", "#");
        glyph('}', "##.", ".#.", "..#", ".#.", "##.");
        glyph('~', ".....", ".#...", "#.#.#", "...#.", ".....");
        glyph('\u00B7', ".", ".", "#", ".", ".");
    }

    private BadgeFont() {
    }

    static boolean has(int codePoint) {
        return GLYPHS.containsKey(Character.toUpperCase(codePoint));
    }

    /** The width of the text in whole pixels, without space behind the last glyph. */
    static int width(String text) {
        return Math.max(0, glyphs(text).mapToInt(glyph -> glyph[0].length() + SPACING).sum() - SPACING);
    }

    static boolean covers(String text) {
        return text.toUpperCase(Locale.ROOT).codePoints().allMatch(GLYPHS::containsKey);
    }

    /** The filled pixels of a text that starts at {@code left}, as one set of x positions for each row from top to bottom. */
    static BitSet[] rows(String text, int left) {
        BitSet[] rows = new BitSet[HEIGHT];
        Arrays.setAll(rows, row -> new BitSet());
        int x = left;
        for (String[] glyph : glyphs(text).toList()) {
            for (int row = 0; row < HEIGHT; row++) {
                for (int column = 0; column < glyph[row].length(); column++) {
                    rows[row].set(x + column, glyph[row].charAt(column) == '#');
                }
            }
            x += glyph[0].length() + SPACING;
        }
        return rows;
    }

    private static Stream<String[]> glyphs(String text) {
        return text.toUpperCase(Locale.ROOT).codePoints().mapToObj(codePoint -> GLYPHS.getOrDefault(codePoint, MISSING));
    }

    private static void glyph(int codePoint, String... rows) {
        GLYPHS.put(codePoint, rows);
    }
}
