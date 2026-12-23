package com.senne.betterui;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;

/** Search, selection and scrolling of the emote picker, without any drawing. */
final class EmoteGrid {
    private final int columns;
    private final int rows;
    private List<String> names = List.of();
    private List<String> matches = List.of();
    private String query = "";
    private int selected;
    private int firstRow;

    EmoteGrid(int columns, int rows) {
        this.columns = columns;
        this.rows = rows;
    }

    void setNames(List<String> names) {
        if (!this.names.equals(names)) {
            this.names = List.copyOf(names);
            filter();
        }
    }

    void search(String text) {
        query = text.replace(":", "").strip().toLowerCase(Locale.ROOT);
        filter();
    }

    private void filter() {
        List<String> found = names.stream().filter(name -> lower(name).contains(query)).toList();
        matches = Stream.concat(
                found.stream().filter(name -> lower(name).startsWith(query)),
                found.stream().filter(name -> !lower(name).startsWith(query))).toList();
        selected = 0;
        firstRow = 0;
    }

    private static String lower(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    List<String> matches() {
        return matches;
    }

    int firstRow() {
        return firstRow;
    }

    int rowCount() {
        return (matches.size() + columns - 1) / columns;
    }

    int selected() {
        return selected;
    }

    @Nullable
    String selectedName() {
        return matches.isEmpty() ? null : matches.get(selected);
    }

    // The match shown in a visible cell, or -1 for an empty cell.
    int indexAt(int column, int row) {
        int index = (firstRow + row) * columns + column;
        return index < matches.size() ? index : -1;
    }

    void select(int index) {
        selected = index;
    }

    void move(int step) {
        if (matches.isEmpty()) {
            return;
        }
        int last = matches.size() - 1;
        int column = selected % columns;
        int target = selected + step;
        if (target < 0) {
            target = column;
        } else if (target > last) {
            target = Math.min(last, last / columns * columns + column);
        }
        selected = target;
        int row = selected / columns;
        firstRow = Math.clamp(firstRow, Math.max(0, row - rows + 1), row);
    }

    void scroll(int step) {
        if (matches.isEmpty()) {
            return;
        }
        firstRow = Math.clamp(firstRow + step, 0, Math.max(0, rowCount() - rows));
        int row = Math.clamp(selected / columns, firstRow, firstRow + rows - 1);
        selected = Math.min(matches.size() - 1, row * columns + selected % columns);
    }
}
