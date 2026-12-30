package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringDecomposer;
import org.jetbrains.annotations.Nullable;

/** A tab list line split into the name and the playtime behind it. */
record TabPlaytime(Component name, Component hours) {
    // Only whole hours, so the "2h" of "1d 2h" is not torn off.
    private static final Pattern HOURS = Pattern.compile("(?<=\\S)(?<!(?:^|\\s)\\d{1,9}[dwmy])\\s+(?<hours>\\d+h)\\s*$");

    record Cell(int codePoint, Style style, int offset) {
    }

    static @Nullable TabPlaytime of(Component line) {
        List<Cell> cells = cells(line);
        StringBuilder text = new StringBuilder();
        // Every character counts as one here, so that the offsets of the matcher are indexes of the cells.
        cells.forEach(cell -> text.append(Character.isBmpCodePoint(cell.codePoint) ? (char) cell.codePoint : '\uFFFD'));
        Matcher matcher = HOURS.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        return new TabPlaytime(start(line, cells.get(matcher.start()).offset),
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
}
