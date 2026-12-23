package com.senne.betterui;

import net.minecraft.world.inventory.ClickType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

// The pager is present only when the shown cards need more than one page.
record MenuLayout(List<MenuLayout.Cell> cells, int page, int pages, @Nullable HubLayout.Rect pager) {
    static final int MARGIN = 10;
    static final int TOP = ModalShell.NAV_HEIGHT + MARGIN;
    // A caller that shows a toolbar moves the whole layout down by this much, so the row sits right above TOP.
    static final int TOOLBAR = FlatButton.HEIGHT + 4;
    private static final int MAX_CONTENT_WIDTH = 760;
    private static final int GAP = 4;
    private static final int SECTION_GAP = 8;
    private static final int BUTTON = 20;
    private static final int MIN_LABELLED_CONTROL = 56;
    private static final int MAX_LABELLED_CONTROL = 96;
    private static final int LABELLED_SIDEBAR = 92;
    private static final int LABELLED_SIDEBAR_FROM = 420;
    private static final int MIN_LABELLED_SIDEBAR = 48;
    private static final int MIN_LABELLED_ROW = 18;
    private static final int MIN_CARDS_BESIDE_LABELS = 88;
    private static final int HERO_HEIGHT = 32;
    private static final int HERO_MAX_WIDTH = 160;
    private static final int ROW_SLOTS = 9;
    private static final int WIDE_CARD_LIMIT = 12;

    private static final int[] TODAY_SUMMARIES = {10, 14, 12};
    private static final int TODAY_HEADER = 16;
    private static final int SUMMARY_HEIGHT = 32;
    private static final int COMPACT_SUMMARY_HEIGHT = 24;
    private static final int HEADER_HEIGHT = 16;
    private static final int COMPACT_HEADER_HEIGHT = 12;
    private static final Style CHALLENGES = new Style(100, MAX_CONTENT_WIDTH, 44, 52, 2);

    record Cell(int slot, int x, int y, int width, int height) {
    }

    private record Area(int x, int y, int width, int height) {
    }

    private record Style(int minWidth, int maxWidth, int minHeight, int maxHeight, int maxColumns) {
        static Style of(MenuKind kind, int cards) {
            return switch (kind) {
                case SHOP -> new Style(88, 140, 36, 52, 6);
                case ECONOMY -> new Style(132, 220, 40, 64, 3);
                case LEVELING -> cards > WIDE_CARD_LIMIT ? new Style(108, 180, 36, 52, 4) : new Style(200, 372, 36, 60, 2);
                case RTP -> new Style(88, 150, 40, 76, 5);
                case LIMITS -> new Style(132, 248, 28, 40, 3);
                case DAILY -> new Style(27, 80, 28, 56, 7);
                case GENERIC -> new Style(72, 120, 34, 48, 7);
            };
        }
    }

    MenuLayout {
        cells = List.copyOf(cells);
    }

    static MenuLayout compute(String title, MenuKind kind, int width, int height, List<MenuEntry> entries, String query, int page) {
        if (kind == MenuKind.LEVELING && title.equals("Today")) {
            return today(contentArea(width, height), withoutRerolls(entries), terms(query), page);
        }
        if (kind == MenuKind.LEVELING && title.equals("Daily Challenges")) {
            return dailyChallenges(contentArea(width, height), withoutRerolls(entries), terms(query), page);
        }
        return compute(kind, width, height, entries, query, page);
    }

    static MenuLayout compute(MenuKind kind, int width, int height, List<MenuEntry> entries, String query, int page) {
        List<MenuEntry> sidebar = withRole(entries, MenuKind.Role.SIDEBAR);
        List<MenuEntry> cards = withRole(entries, MenuKind.Role.CARD);
        List<MenuEntry> controls = withRole(entries, MenuKind.Role.CONTROL);
        List<Cell> cells = new ArrayList<>();

        Area area = placeControls(cells, contentArea(width, height), controls);
        area = switch (kind) {
            case SHOP, ECONOMY, LIMITS, LEVELING -> placeLabelledSidebar(cells, area, sidebar);
            case DAILY, RTP, GENERIC -> placeSidebar(cells, area, sidebar);
        };

        Style style = Style.of(kind, cards.size());
        List<String> terms = terms(query);
        if (kind == MenuKind.DAILY && area.height() >= HERO_HEIGHT + SECTION_GAP + style.minHeight()) {
            List<MenuEntry> heroes = cards.stream().filter(card -> card.slot() < ROW_SLOTS).toList();
            cards = cards.stream().filter(card -> card.slot() >= ROW_SLOTS).toList();
            area = placeHeroes(cells, area, heroes.size(), matching(heroes, terms));
        }
        return placeCards(cells, area, style, cards.size(), matching(cards, terms), page);
    }

    @Nullable
    static ClickType click(int button, boolean shift) {
        if (button != 0 && button != 1) {
            return null;
        }
        return shift ? ClickType.QUICK_MOVE : ClickType.PICKUP;
    }

    private static List<MenuEntry> withoutRerolls(List<MenuEntry> entries) {
        Set<Integer> rerolls = withRole(entries, MenuKind.Role.CARD).stream()
                .map(card -> MenuExtras.rerollSlot(entries, card.slot()))
                .collect(Collectors.toSet());
        return entries.stream().filter(entry -> !rerolls.contains(entry.slot())).toList();
    }

    private static MenuLayout dailyChallenges(Area content, List<MenuEntry> entries, List<String> terms, int page) {
        List<Cell> cells = new ArrayList<>();
        Area area = placeControls(cells, content, withRole(entries, MenuKind.Role.CONTROL));
        area = placeLabelledSidebar(cells, area, withRole(entries, MenuKind.Role.SIDEBAR));
        List<MenuEntry> cards = withRole(entries, MenuKind.Role.CARD);
        return placeCards(cells, area, CHALLENGES, cards.size(), matching(cards, terms), page);
    }

    private static MenuLayout today(Area content, List<MenuEntry> entries, List<String> terms, int page) {
        List<Cell> cells = new ArrayList<>();
        Area area = placeControls(cells, content, withRole(entries, MenuKind.Role.CONTROL));
        List<MenuEntry> cards = withRole(entries, MenuKind.Role.CARD);
        List<MenuEntry> summary = cards.stream().filter(card -> isTodaySummary(card.slot())).toList();

        int compactHeight = COMPACT_SUMMARY_HEIGHT + COMPACT_HEADER_HEIGHT + 2 * GAP;
        if (!summary.isEmpty() && area.height() >= compactHeight + CHALLENGES.minHeight()) {
            boolean roomy = area.height() >= SUMMARY_HEIGHT + HEADER_HEIGHT + 2 * GAP + span(2, CHALLENGES.minHeight());
            area = placeTodaySummary(cells, area, matching(summary, terms), roomy);
            cards = cards.stream().filter(card -> !isTodaySummary(card.slot())).toList();
        }
        return placeCards(cells, area, CHALLENGES, cards.size(), matching(cards, terms), page);
    }

    private static boolean isTodaySummary(int slot) {
        return slot == TODAY_HEADER || Arrays.stream(TODAY_SUMMARIES).anyMatch(summary -> summary == slot);
    }

    private static Area placeTodaySummary(List<Cell> cells, Area area, List<MenuEntry> shown, boolean roomy) {
        int summaryHeight = roomy ? SUMMARY_HEIGHT : COMPACT_SUMMARY_HEIGHT;
        int headerHeight = roomy ? HEADER_HEIGHT : COMPACT_HEADER_HEIGHT;
        int cellWidth = share(area.width(), TODAY_SUMMARIES.length);
        int headerY = area.y() + summaryHeight + GAP;
        for (MenuEntry entry : shown) {
            if (entry.slot() == TODAY_HEADER) {
                cells.add(new Cell(TODAY_HEADER, area.x(), headerY, area.width(), headerHeight));
                continue;
            }
            for (int column = 0; column < TODAY_SUMMARIES.length; column++) {
                if (entry.slot() == TODAY_SUMMARIES[column]) {
                    cells.add(new Cell(entry.slot(), area.x() + column * (cellWidth + GAP), area.y(), cellWidth, summaryHeight));
                }
            }
        }
        int used = summaryHeight + headerHeight + 2 * GAP;
        return new Area(area.x(), area.y() + used, area.width(), area.height() - used);
    }

    private static Area contentArea(int width, int height) {
        int contentWidth = Math.clamp(width - 2 * MARGIN, 1, MAX_CONTENT_WIDTH);
        return new Area((width - contentWidth) / 2, TOP, contentWidth, Math.max(1, height - MARGIN - TOP));
    }

    private static List<String> terms(String query) {
        return List.of(query.toLowerCase(Locale.ROOT).strip().split("\\s+"));
    }

    private static List<MenuEntry> withRole(List<MenuEntry> entries, MenuKind.Role role) {
        return entries.stream().filter(entry -> entry.role() == role).toList();
    }

    private static List<MenuEntry> matching(List<MenuEntry> cards, List<String> terms) {
        return cards.stream().filter(card -> {
            String text = (card.name() + "\n" + card.lore()).toLowerCase(Locale.ROOT);
            return terms.stream().allMatch(text::contains);
        }).toList();
    }

    private static Area placeControls(List<Cell> cells, Area area, List<MenuEntry> controls) {
        if (controls.isEmpty()) {
            return area;
        }
        int count = controls.size();
        int labelledRows = Math.ceilDiv(count, fitting(area.width(), MIN_LABELLED_CONTROL));
        boolean labelled = labelledRows == 1 || labelledRows * (BUTTON + GAP) <= area.height() / 5;
        int rows = labelled ? labelledRows : Math.ceilDiv(count, fitting(area.width(), BUTTON));
        int perRow = Math.ceilDiv(count, rows);
        int cellWidth = labelled ? Math.min(MAX_LABELLED_CONTROL, share(area.width(), perRow)) : BUTTON;
        int stripHeight = span(rows, BUTTON);
        int top = area.y() + area.height() - stripHeight;
        for (int index = 0; index < count; index++) {
            int row = index / perRow;
            int inRow = Math.min(perRow, count - row * perRow);
            int left = area.x() + (area.width() - span(inRow, cellWidth)) / 2;
            cells.add(new Cell(controls.get(index).slot(), left + index % perRow * (cellWidth + GAP),
                    top + row * (BUTTON + GAP), cellWidth, BUTTON));
        }
        return new Area(area.x(), area.y(), area.width(), Math.max(1, area.height() - stripHeight - SECTION_GAP));
    }

    private static Area placeLabelledSidebar(List<Cell> cells, Area area, List<MenuEntry> sidebar) {
        if (sidebar.isEmpty()) {
            return area;
        }
        int columns = Math.ceilDiv(sidebar.size(), Math.max(1, area.height() / MIN_LABELLED_ROW));
        int narrowest = span(columns, MIN_LABELLED_SIDEBAR);
        if (narrowest + SECTION_GAP + MIN_CARDS_BESIDE_LABELS > area.width()) {
            return placeSidebar(cells, area, sidebar);
        }
        int rows = Math.ceilDiv(sidebar.size(), columns);
        int pitch = Math.clamp(area.height() / rows, MIN_LABELLED_ROW, BUTTON + GAP);
        int sidebarWidth = Math.clamp(area.width() * 36L / 100, narrowest, span(columns, LABELLED_SIDEBAR));
        int cellWidth = share(sidebarWidth, columns);
        for (int index = 0; index < sidebar.size(); index++) {
            cells.add(new Cell(sidebar.get(index).slot(), area.x() + index / rows * (cellWidth + GAP),
                    area.y() + index % rows * pitch, cellWidth, Math.min(BUTTON, pitch)));
        }
        int used = span(columns, cellWidth) + SECTION_GAP;
        return new Area(area.x() + used, area.y(), area.width() - used, area.height());
    }

    private static Area placeSidebar(List<Cell> cells, Area area, List<MenuEntry> sidebar) {
        if (sidebar.isEmpty()) {
            return area;
        }
        int rows = fitting(area.height(), BUTTON);
        int columns = Math.ceilDiv(sidebar.size(), rows);
        int cellWidth = columns == 1 && area.width() >= LABELLED_SIDEBAR_FROM ? LABELLED_SIDEBAR : BUTTON;
        for (int index = 0; index < sidebar.size(); index++) {
            cells.add(new Cell(sidebar.get(index).slot(), area.x() + index / rows * (cellWidth + GAP),
                    area.y() + index % rows * (BUTTON + GAP), cellWidth, BUTTON));
        }
        int used = span(columns, cellWidth) + SECTION_GAP;
        return new Area(area.x() + used, area.y(), Math.max(1, area.width() - used), area.height());
    }

    private static Area placeHeroes(List<Cell> cells, Area area, int total, List<MenuEntry> shown) {
        if (total == 0) {
            return area;
        }
        int cellWidth = Math.min(HERO_MAX_WIDTH, share(area.width(), total));
        int left = area.x() + (area.width() - span(shown.size(), cellWidth)) / 2;
        for (int index = 0; index < shown.size(); index++) {
            cells.add(new Cell(shown.get(index).slot(), left + index * (cellWidth + GAP), area.y(), cellWidth, HERO_HEIGHT));
        }
        int used = HERO_HEIGHT + SECTION_GAP;
        return new Area(area.x(), area.y() + used, area.width(), area.height() - used);
    }

    // Sized by the unfiltered total, so cards keep their size while the player types a search.
    private static MenuLayout placeCards(List<Cell> cells, Area area, Style style, int total, List<MenuEntry> shown, int page) {
        int columns = Math.clamp(fitting(area.width(), style.minWidth()), 1, Math.clamp(total, 1, style.maxColumns()));
        boolean paged = columns * fitting(area.height(), style.minHeight()) < total;
        int height = paged ? Math.max(1, area.height() - FlatButton.HEIGHT - GAP) : area.height();
        int rows = Math.min(fitting(height, style.minHeight()), Math.max(1, Math.ceilDiv(total, columns)));
        int cellWidth = Math.min(style.maxWidth(), share(area.width(), columns));
        int cellHeight = Math.min(style.maxHeight(), share(height, rows));
        int left = area.x() + (area.width() - span(columns, cellWidth)) / 2;

        int perPage = columns * rows;
        int pages = Math.max(1, Math.ceilDiv(shown.size(), perPage));
        int current = Math.clamp(page, 0, pages - 1);
        int from = current * perPage;
        int to = Math.min(shown.size(), from + perPage);
        for (int index = from; index < to; index++) {
            int position = index - from;
            cells.add(new Cell(shown.get(index).slot(), left + position % columns * (cellWidth + GAP),
                    area.y() + position / columns * (cellHeight + GAP), cellWidth, cellHeight));
        }
        HubLayout.Rect pager = pages == 1 ? null
                : new HubLayout.Rect(area.x(), area.y() + height + GAP, area.width(), FlatButton.HEIGHT);
        return new MenuLayout(cells, current, pages, pager);
    }

    private static int fitting(int space, int size) {
        return Math.max(1, (space + GAP) / (size + GAP));
    }

    private static int share(int space, int count) {
        return Math.max(1, (space + GAP) / count - GAP);
    }

    private static int span(int count, int size) {
        return count * (size + GAP) - GAP;
    }
}
