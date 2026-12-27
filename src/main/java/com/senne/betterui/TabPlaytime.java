package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringDecomposer;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.jetbrains.annotations.Nullable;

/** A tab list line split into the name and the playtime behind it, which is drawn in front of the ping bars instead. */
public record TabPlaytime(Component name, Component space, Component hours) {
    // Only whole hours, so the "2h" of "1d 2h" is not torn off.
    private static final Pattern HOURS = Pattern.compile("(?<=\\S)(?<!(?:^|\\s)\\d{1,9}[dwmy])\\s+(?<hours>\\d+h)\\s*$");
    private static final int GAP = 3;
    // Vanilla keeps 13 pixels free for the ping bars and starts them 11 before the end of a column.
    private static final int PING_ROOM = 13;
    private static final int PING_WIDTH = 11;
    private static final int MISSING_ROOM = PING_WIDTH + 2 * GAP - PING_ROOM;

    record Cell(int codePoint, Style style, int offset) {
    }

    public static @Nullable TabPlaytime of(Component line) {
        List<Cell> cells = cells(line);
        StringBuilder text = new StringBuilder();
        // Every character counts as one here, so that the offsets of the matcher are indexes of the cells.
        cells.forEach(cell -> text.append(Character.isBmpCodePoint(cell.codePoint) ? (char) cell.codePoint : '\uFFFD'));
        Matcher matcher = HOURS.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        return new TabPlaytime(start(line, cells.get(matcher.start()).offset),
                join(cells.subList(matcher.start(), matcher.start("hours"))),
                join(cells.subList(matcher.start("hours"), matcher.end("hours"))));
    }

    // Resolves legacy color codes like the font does.
    static List<Cell> cells(Component line) {
        List<Cell> cells = new ArrayList<>();
        int[] end = {0};
        line.visit((style, part) -> {
            int start = end[0];
            end[0] += part.length();
            StringDecomposer.iterateFormatted(part, style,
                    (index, resolved, codePoint) -> cells.add(new Cell(codePoint, resolved, start + index)));
            return Optional.empty();
        }, Style.EMPTY);
        return cells;
    }

    private static Component start(Component line, int length) {
        MutableComponent start = Component.empty();
        int[] left = {length};
        line.visit((style, part) -> {
            String kept = part.substring(0, Math.min(part.length(), left[0]));
            start.append(Component.literal(kept).setStyle(style));
            left[0] -= kept.length();
            return left[0] > 0 ? Optional.empty() : FormattedText.STOP_ITERATION;
        }, Style.EMPTY);
        return start;
    }

    static Component join(List<Cell> cells) {
        MutableComponent text = Component.empty();
        StringBuilder run = new StringBuilder();
        for (int index = 0; index < cells.size(); index++) {
            Cell cell = cells.get(index);
            run.appendCodePoint(cell.codePoint);
            if (index + 1 == cells.size() || !cells.get(index + 1).style.equals(cell.style)) {
                text.append(Component.literal(run.toString()).setStyle(cell.style));
                run.setLength(0);
            }
        }
        return text;
    }

    /** Where the parts of a row go; a name that does not end before {@code nameEnd} has to be cut off there. */
    public record Row(int nameEnd, int hoursX, int scoreX, int scoreEnd) {
    }

    /** Measures the lines of the list, and lines up their playtimes and scores. */
    public static final class Columns {
        private static final int HEARTS_WIDTH = 90;
        private final boolean scored;
        private final boolean hearts;
        private int scoreWidth;
        private int names;
        private int hours;

        public Columns(@Nullable ObjectiveCriteria.RenderType scores) {
            scored = scores != null;
            hearts = scores == ObjectiveCriteria.RenderType.HEARTS;
            scoreWidth = hearts ? HEARTS_WIDTH : 0;
        }

        /** Adds a line and returns the width that the column needs for it. */
        public int add(Font original, Component line) {
            Font font = UiFonts.select(original);
            TabPlaytime playtime = of(line);
            int name = NameBadges.width(font, playtime == null ? line : playtime.name);
            int space = playtime == null ? 0 : Math.max(font.width(playtime.space), MISSING_ROOM);
            int width = playtime == null ? 0 : font.width(playtime.hours);
            names = Math.max(names, name + Math.max(space, MISSING_ROOM));
            hours = Math.max(hours, width);
            // The scores are in front of the widest playtime, so the widest name has to fit in front of that one too.
            return scored && hours > 0 ? names + hours : name + space + width;
        }

        public void setScoreWidth(int width) {
            scoreWidth = width;
        }

        /** Places a row between the start of its name and the end of its column, or returns null when vanilla has room for all of it. */
        public @Nullable Row row(Font font, @Nullable TabPlaytime playtime, int nameX, int right) {
            int widest = names - MISSING_ROOM;
            if (hours == 0 && nameX + widest + scoreWidth + PING_ROOM <= right) {
                return null;
            }
            int end = right - PING_WIDTH - GAP;
            int hoursX = playtime == null ? end : end - UiFonts.select(font).width(playtime.hours);
            int scoreEnd = hours == 0 ? right - PING_WIDTH - 1 : end - hours - GAP;
            int scoreX = scoreEnd - scoreWidth;
            if (hearts) {
                // Vanilla shrinks hearts to their space, so in a squeezed column the name can keep up to half of it.
                scoreX = Math.max(scoreX, Math.min(nameX + widest, (nameX + scoreEnd) / 2));
            }
            int nameEnd = playtime == null ? right - PING_ROOM : hoursX - GAP;
            return new Row(scoreWidth > 0 ? scoreX : nameEnd, hoursX, scoreX, scoreEnd);
        }
    }
}
