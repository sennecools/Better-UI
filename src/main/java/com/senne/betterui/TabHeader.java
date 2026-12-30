package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** The top of the tab list: the network name in block letters, the numbers of the server and its other lines. */
record TabHeader(String title, int titleScale, List<Line> lines) {
    private static final int LINE = 10;
    private static final int ROWS = 7;
    private static final int STAT_GAP = 16;
    private static final int STAT_GAP_MIN = 4;
    private static final int COIN_WIDTH = 11;
    private static final long WAVE_PERIOD = 3500;

    private static final int CREAM = 0xFFFFF4E0;
    private static final int CREAM_LOW = FastColor.ARGB32.lerp(0.28F, CREAM, 0xFF7A4A2A);
    private static final int SHADOW = 0xFF1C0F0A;

    private static final String[] COIN = {
        "..ooooo..", ".oyyyyyo.", "oywyyyyao", "oyyyayyao", "oyyaayyao", "oyyyayyao", "oyyyyyaao", ".oaaaaao.", "..ooooo..",
    };

    private static final Map<Character, String[]> GLYPHS = Map.ofEntries(
            glyph('A', "###### ###### ##..## ##..## ###### ##..## ##..##"),
            glyph('B', "#####. ##..## ##..## #####. ##..## ##..## #####."),
            glyph('C', "###### ###### ##..## ##.... ##..## ###### ######"),
            glyph('D', "#####. ###### ##..## ##..## ##..## ###### #####."),
            glyph('E', "###### ###### ##.... #####. ##.... ###### ######"),
            glyph('F', "###### ###### ##.... #####. ##.... ##.... ##...."),
            glyph('G', "###### ###### ##.... ##.### ##..## ###### ######"),
            glyph('H', "##..## ##..## ##..## ###### ###### ##..## ##..##"),
            glyph('I', "## ## ## ## ## ## ##"),
            glyph('J', "....## ....## ....## ....## ##..## ###### ######"),
            glyph('K', "##..## ##..## ##.##. ####.. ##.##. ##..## ##..##"),
            glyph('L', "##.... ##.... ##.... ##.... ##.... ###### ######"),
            glyph('M', "##...## ###.### ####### ##.#.## ##...## ##...## ##...##"),
            glyph('N', "##..## ###.## ###### ##.### ##..## ##..## ##..##"),
            glyph('O', "###### ###### ##..## ##..## ##..## ###### ######"),
            glyph('P', "###### ###### ##..## ###### ###### ##.... ##...."),
            glyph('Q', "###### ###### ##..## ##..## ##.### ###### ....##"),
            glyph('R', "###### ###### ##..## #####. ##.##. ##..## ##..##"),
            glyph('S', "###### ###### ##.... ###### ....## ###### ######"),
            glyph('T', "###### ###### ..##.. ..##.. ..##.. ..##.. ..##.."),
            glyph('U', "##..## ##..## ##..## ##..## ##..## ###### ######"),
            glyph('V', "##..## ##..## ##..## ##..## ##..## .####. ..##.."),
            glyph('W', "##...## ##...## ##...## ##.#.## ####### ###.### ##...##"),
            glyph('X', "##..## ##..## .####. ..##.. .####. ##..## ##..##"),
            glyph('Y', "##..## ##..## ###### .####. ..##.. ..##.. ..##.."),
            glyph('Z', "###### ###### ...##. ..##.. .##... ###### ######"),
            glyph('\'', "## ## #. .. .. .. .."),
            glyph(' ', "... ... ... ... ... ... ..."));

    private static final Pattern SERVER = Pattern.compile(
            "\\s*\u00B7\\s*(?:ATM10|All The Mods 10|ATMons|Mons|All The Mons)\\s*$", Pattern.CASE_INSENSITIVE);

    /** A number of the server that the header knows how to show. */
    enum Kind {
        COINS("Coins\\s+(.+?)(?:\\s+coins?)?"), LEVEL("Lv\\.\\s*(\\d+)"), TPS("\\*?(\\d+(?:\\.\\d+)?)\\s+TPS"), ONLINE("([\\d,.]+)\\s+Online");

        private final Pattern pattern;

        Kind(String pattern) {
            this.pattern = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE);
        }
    }

    record Stat(Kind kind, String value) {
        String text() {
            return switch (kind) {
                case COINS -> value;
                case LEVEL -> "Lv. " + value;
                case TPS -> value + " TPS";
                case ONLINE -> value + " online";
            };
        }

        int color() {
            return switch (kind) {
                case COINS -> 0xFFFFD45C;
                case LEVEL -> 0xFFB6F07A;
                case TPS -> tps(Double.parseDouble(value));
                case ONLINE -> 0xFFFFFFFF;
            };
        }

        private static int tps(double tps) {
            return tps >= 18 ? 0xFF8EF0A0 : tps >= 15 ? 0xFFFFC93C : 0xFFFF6A5C;
        }

        private int width(Font font) {
            return (kind == Kind.COINS ? COIN_WIDTH : 0) + font.width(text());
        }
    }

    /** One line under the title: the numbers when it has nothing else, or else the text of the server. */
    record Line(List<Stat> stats, FormattedCharSequence text) {
        private int width(Font font, int gap) {
            return stats.isEmpty() ? font.width(text)
                    : stats.stream().mapToInt(stat -> stat.width(font)).sum() + (stats.size() - 1) * gap;
        }
    }

    static TabHeader of(Font font, @Nullable Component header, int room, boolean tight) {
        List<List<TabPlaytime.Cell>> source = header == null ? List.of() : TabList.lines(header);
        String title = "";
        int scale = 0;
        List<Line> lines = new ArrayList<>();
        for (int index = 0; index < source.size(); index++) {
            List<TabPlaytime.Cell> cells = source.get(index);
            if (index == 0) {
                cells = cells.subList(0, cells.size() - suffix(TabList.plain(cells)));
                String name = TabList.plain(cells).strip().toUpperCase(Locale.ROOT);
                if (hasBlockLetters(name)) {
                    scale = Math.min(tight ? 1 : 2, room / blockWidth(name));
                    if (scale > 0) {
                        title = name;
                        continue;
                    }
                }
            }
            Line numbers = new Line(stats(TabList.plain(cells)), FormattedCharSequence.EMPTY);
            if (!numbers.stats().isEmpty() && numbers.width(font, STAT_GAP_MIN) <= room) {
                lines.add(numbers);
            } else if (cells.isEmpty()) {
                lines.add(new Line(List.of(), FormattedCharSequence.EMPTY));
            } else {
                font.split(TabPlaytime.join(cells), room).forEach(text -> lines.add(new Line(List.of(), text)));
            }
        }
        return new TabHeader(title, scale, lines);
    }

    /** How many characters at the end of the first line only name the server, which the groups already do. */
    static int suffix(String title) {
        Matcher matcher = SERVER.matcher(title);
        return matcher.find() ? title.codePointCount(matcher.start(), title.length()) : 0;
    }

    /** The numbers of a line that is made of nothing else, or none. */
    static List<Stat> stats(String line) {
        String[] parts = line.split("\\|");
        if (parts.length < 2) {
            return List.of();
        }
        List<Stat> stats = new ArrayList<>(parts.length);
        for (String part : parts) {
            Stat stat = stat(part.strip());
            if (stat == null) {
                return List.of();
            }
            stats.add(stat);
        }
        return stats;
    }

    private static @Nullable Stat stat(String text) {
        for (Kind kind : Kind.values()) {
            Matcher matcher = kind.pattern.matcher(text);
            if (matcher.matches()) {
                return new Stat(kind, matcher.group(1));
            }
        }
        return null;
    }

    static boolean hasBlockLetters(String capitals) {
        return !capitals.isEmpty() && capitals.chars().allMatch(letter -> GLYPHS.containsKey((char) letter));
    }

    /** The width of a title in block letters at scale one. */
    static int blockWidth(String capitals) {
        return capitals.chars().map(letter -> GLYPHS.get((char) letter)[0].length() + 1).sum() - 1;
    }

    /** How far a letter of the title is up while the wave passes, in GUI pixels. */
    static int lift(long millis, int letter) {
        double phase = (millis % WAVE_PERIOD - 500) / 1300.0;
        double angle = phase * 2 * Math.PI - letter * 0.45;
        return angle > 0 && angle < Math.PI ? (int) Math.round(Math.sin(angle) * 3) : 0;
    }

    private static int top(boolean tight) {
        return tight ? 4 : 12;
    }

    private int titleHeight(boolean tight) {
        return titleScale == 0 ? 0 : ROWS * titleScale + (tight ? 3 : 8);
    }

    /** The room from the top of the panel to the groups. */
    int height(boolean tight) {
        return top(tight) + titleHeight(tight) + lines.size() * LINE + (tight ? 3 : 7);
    }

    int width(Font font) {
        int width = titleScale == 0 ? 0 : blockWidth(title) * titleScale;
        for (Line line : lines) {
            width = Math.max(width, line.width(font, STAT_GAP));
        }
        return width;
    }

    void draw(GuiGraphics g, Font font, int x, int y, int width, int room, boolean tight) {
        int top = y + top(tight);
        if (titleScale > 0) {
            title(g, x + (width - blockWidth(title) * titleScale) / 2, top);
            top += titleHeight(tight);
        }
        for (Line line : lines) {
            if (line.stats().isEmpty()) {
                g.drawString(font, line.text(), x + (width - font.width(line.text())) / 2, top, 0xFFFFFFFF);
            } else {
                numbers(g, font, line, x, top, width, room);
            }
            top += LINE;
        }
    }

    private void title(GuiGraphics g, int x, int y) {
        long millis = Util.getMillis();
        g.drawManaged(() -> {
            for (boolean shadow : new boolean[] {true, false}) {
                int left = x;
                for (int index = 0; index < title.length(); index++) {
                    String[] glyph = GLYPHS.get(title.charAt(index));
                    int top = y - lift(millis, index) + (shadow ? titleScale : 0);
                    for (int row = 0; row < glyph.length; row++) {
                        int color = shadow ? SHADOW : row < ROWS - 1 ? CREAM : CREAM_LOW;
                        for (int column = 0; column < glyph[row].length(); column++) {
                            if (glyph[row].charAt(column) == '#') {
                                int px = left + column * titleScale;
                                int py = top + row * titleScale;
                                g.fill(px, py, px + titleScale, py + titleScale, color);
                            }
                        }
                    }
                    left += (glyph[0].length() + 1) * titleScale;
                }
            }
        });
    }

    private static void numbers(GuiGraphics g, Font font, Line line, int x, int y, int width, int room) {
        int gaps = line.stats().size() - 1;
        int gap = Math.clamp((Math.min(width, room) - line.width(font, 0)) / gaps, STAT_GAP_MIN, STAT_GAP);
        int left = x + (width - line.width(font, gap)) / 2;
        for (Stat stat : line.stats()) {
            if (stat.kind() == Kind.COINS) {
                coin(g, left, y - 1);
            }
            g.drawString(font, stat.text(), left + stat.width(font) - font.width(stat.text()), y, stat.color());
            left += stat.width(font) + gap;
        }
    }

    private static void coin(GuiGraphics g, int x, int y) {
        g.drawManaged(() -> {
            for (int row = 0; row < COIN.length; row++) {
                for (int column = 0; column < COIN[row].length(); column++) {
                    int color = switch (COIN[row].charAt(column)) {
                        case 'o' -> 0xFF7A4A10;
                        case 'y' -> 0xFFF7C440;
                        case 'w' -> 0xFFFFF3B8;
                        case 'a' -> 0xFFD18F1F;
                        default -> 0;
                    };
                    if (color != 0) {
                        g.fill(x + column, y + row, x + column + 1, y + row + 1, color);
                    }
                }
            }
        });
    }

    private static Map.Entry<Character, String[]> glyph(char letter, String rows) {
        return Map.entry(letter, rows.split(" "));
    }
}
