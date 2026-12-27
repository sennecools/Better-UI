package com.senne.betterui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import org.jetbrains.annotations.Nullable;

/** Layout, selection and scrolling of the picker's sections, without any drawing. */
final class ExpressionGrid {
    static final int HEADING = 13;
    private static final int SECTION_GAP = 5;
    private static final int MIN_THUMB = 12;

    private final int width;
    private final int height;
    private List<Heading> headings = List.of();
    private List<Cell> cells = List.of();
    private int contentHeight;
    private int selected;
    private double scroll;

    ExpressionGrid(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** The {@code note} explains why a section has no items, or no more of them yet. */
    record Section(String title, List<ExpressionTab.Item> items, @Nullable String note) {
    }

    /** Cells of equal width; items without a common height keep their column and stack below each other. */
    record Shape(int columns, int gap, ToIntFunction<ExpressionTab.Item> height) {
    }

    /** The note goes below the items, at {@code noteY}. */
    record Heading(String title, int y, @Nullable String note, int noteY) {
    }

    /** The bounds are in the content, and {@code reveal} is the top to scroll to, which includes the heading for a first row. */
    record Cell(String section, ExpressionTab.Item item, int row, int column, int reveal, HubLayout.Rect bounds) {
        boolean shows(Cell other) {
            return section.equals(other.section) && item.equals(other.item);
        }
    }

    /** Places the sections and keeps the selected item in the same place on screen. */
    void show(List<Section> sections, Shape shape) {
        Cell before = selectedCell();
        place(sections, shape);
        int found = before == null ? -1 : find(before);
        if (found >= 0) {
            selected = found;
            scroll += cells.get(found).bounds().y() - before.bounds().y();
        } else {
            selected = Math.clamp(selected, 0, Math.max(0, cells.size() - 1));
        }
        scroll = Math.clamp(scroll, 0.0, (double) maxScroll());
    }

    private void place(List<Section> sections, Shape shape) {
        List<Heading> newHeadings = new ArrayList<>();
        List<Cell> newCells = new ArrayList<>();
        int cellWidth = (width - shape.gap() * (shape.columns() - 1)) / shape.columns();
        int y = 0;
        int firstRow = 0;
        for (Section section : sections) {
            int[] bottoms = new int[shape.columns()];
            Arrays.fill(bottoms, y + HEADING);
            for (int index = 0; index < section.items().size(); index++) {
                ExpressionTab.Item item = section.items().get(index);
                int column = index % shape.columns();
                int row = index / shape.columns();
                int top = bottoms[column];
                HubLayout.Rect bounds = new HubLayout.Rect(column * (cellWidth + shape.gap()), top, cellWidth, shape.height().applyAsInt(item));
                newCells.add(new Cell(section.title(), item, firstRow + row, column, row == 0 ? y : top, bounds));
                bottoms[column] = bounds.bottom() + shape.gap();
            }
            int bottom = Arrays.stream(bottoms).max().orElseThrow() - (section.items().isEmpty() ? 0 : shape.gap());
            newHeadings.add(new Heading(section.title(), y, section.note(), bottom));
            y = bottom + (section.note() == null ? 0 : HEADING) + SECTION_GAP;
            firstRow += (section.items().size() + shape.columns() - 1) / shape.columns();
        }
        headings = newHeadings;
        cells = newCells;
        contentHeight = Math.max(0, y - SECTION_GAP);
    }

    // Looks at the same index first, because a list may hold an item twice.
    private int find(Cell cell) {
        if (selected < cells.size() && cells.get(selected).shows(cell)) {
            return selected;
        }
        for (int index = 0; index < cells.size(); index++) {
            if (cells.get(index).shows(cell)) {
                return index;
            }
        }
        return -1;
    }

    void reset() {
        headings = List.of();
        cells = List.of();
        contentHeight = 0;
        selected = 0;
        scroll = 0;
    }

    List<Heading> headings() {
        return headings;
    }

    List<Cell> cells() {
        return cells;
    }

    int selected() {
        return selected;
    }

    int scroll() {
        return (int) Math.round(scroll);
    }

    @Nullable
    private Cell selectedCell() {
        return cells.isEmpty() ? null : cells.get(selected);
    }

    @Nullable
    ExpressionTab.Item selectedItem() {
        Cell cell = selectedCell();
        return cell == null ? null : cell.item();
    }

    /** The cell at a point in the visible part of the grid, or -1. */
    int indexAt(double x, double y) {
        if (y < 0 || y >= height) {
            return -1;
        }
        for (int index = 0; index < cells.size(); index++) {
            if (cells.get(index).bounds().contains(x, y + scroll())) {
                return index;
            }
        }
        return -1;
    }

    void select(int index) {
        selected = index;
    }

    void move(int step) {
        if (!cells.isEmpty()) {
            selected = Math.clamp(selected + step, 0, cells.size() - 1);
            reveal();
        }
    }

    void moveRows(int step) {
        Cell from = selectedCell();
        if (from != null) {
            selected = nearest(Math.clamp(from.row() + step, 0, cells.getLast().row()), from.column());
            reveal();
        }
    }

    void movePage(int direction) {
        Cell from = selectedCell();
        if (from == null) {
            return;
        }
        int row = from.row();
        int last = cells.getLast().row();
        int target = selected;
        while (row + direction >= 0 && row + direction <= last) {
            row += direction;
            int next = nearest(row, from.column());
            HubLayout.Rect bounds = cells.get(next).bounds();
            if (target != selected && Math.abs(bounds.y() - from.bounds().y()) + bounds.height() > height) {
                break;
            }
            target = next;
        }
        selected = target;
        reveal();
    }

    private int nearest(int row, int column) {
        int nearest = -1;
        for (int index = 0; index < cells.size(); index++) {
            Cell cell = cells.get(index);
            if (cell.row() == row && cell.column() <= column) {
                nearest = index;
            }
        }
        return nearest;
    }

    private void reveal() {
        Cell cell = cells.get(selected);
        scroll = Math.min(scroll, cell.reveal());
        scroll = Math.clamp(Math.max(scroll, cell.bounds().bottom() - height), 0.0, (double) maxScroll());
    }

    /** Scrolls by pixels and moves a selection that left the view to the nearest item still in it. */
    void scroll(double pixels) {
        scroll = Math.clamp(scroll + pixels, 0.0, (double) maxScroll());
        Cell from = selectedCell();
        if (from != null && !inView(from)) {
            selected = IntStream.range(0, cells.size()).boxed()
                    .filter(index -> inView(cells.get(index)))
                    .min(Comparator.<Integer>comparingInt(index -> Math.abs(middle(cells.get(index)) - middle(from)))
                            .thenComparingInt(index -> Math.abs(cells.get(index).column() - from.column())))
                    .orElse(selected);
        }
    }

    private boolean inView(Cell cell) {
        return middle(cell) >= scroll() && middle(cell) < scroll() + height;
    }

    private static int middle(Cell cell) {
        return cell.bounds().y() + cell.bounds().height() / 2;
    }

    /** Whether less than one more view of items is left below the visible part. */
    boolean nearEnd() {
        return maxScroll() - scroll <= height;
    }

    private int maxScroll() {
        return Math.max(0, contentHeight - height);
    }

    /** The scrollbar in the visible part of the grid, with a height of 0 when everything fits. */
    HubLayout.Rect thumb(int x, int thickness) {
        if (maxScroll() == 0) {
            return new HubLayout.Rect(x, 0, thickness, 0);
        }
        int length = Math.min(height, Math.max(MIN_THUMB, height * height / contentHeight));
        return new HubLayout.Rect(x, (height - length) * scroll() / maxScroll(), thickness, length);
    }
}
