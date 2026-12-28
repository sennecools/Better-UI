package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.List;
import java.util.stream.IntStream;

/** Places the stage, tab rail, card grid and options popup of the wardrobe in absolute coordinates. */
record DressLayout(Rect stage, Rect action, List<Rect> tabs, Rect options, Rect search, Rect owned, List<Rect> messages, Rect cards,
        Rect previous, Rect page, Rect next, Rect drawer, Rect close, List<Rect> toggles, int columns, int cardCount) {
    static final int TABS = 6;
    static final int MESSAGES = 3;
    static final int CARD_HEIGHT = 62;
    static final int GAP = 6;
    private static final int COLUMN_GAP = 10;
    private static final int NARROW_COLUMN_GAP = 4;
    private static final int NARROW = 500;
    private static final int STAGE = 230;
    private static final int RAIL = 40;
    private static final int GRID = 370;
    private static final int TAB_HEIGHT = 40;
    private static final int MIN_CARD_WIDTH = 100;
    private static final int MIN_MESSAGE_WIDTH = 150;
    private static final int MAX_COLUMNS = 3;
    private static final int SEARCH_HEIGHT = Ui.Button.NORMAL.height;
    private static final int BUTTON_HEIGHT = Ui.Button.SMALL.height;
    private static final int PAGE_BUTTON = 56;
    private static final int GUTTER = 8;
    private static final int TRACK_WIDTH = 4;
    private static final int MIN_THUMB = 12;
    private static final int ACTION_MARGIN = 12;
    private static final int ACTION_HEIGHT = Ui.Button.NORMAL.height;
    private static final int DRAWER_WIDTH = 230;
    private static final int DRAWER_HEADER = 24;
    private static final int TOGGLE_HEIGHT = 22;
    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);

    static DressLayout of(Rect content, boolean messages, boolean paged, int cardCount, int toggleCount) {
        int gap = content.width() < NARROW ? NARROW_COLUMN_GAP : COLUMN_GAP;
        int room = Math.max(0, content.width() - RAIL - 2 * gap);
        Rect stage = new Rect(content.x(), content.y(), Math.min(STAGE, room * STAGE / (STAGE + GRID)), content.height());
        Rect action = new Rect(stage.x() + ACTION_MARGIN, stage.bottom() - ACTION_MARGIN - ACTION_HEIGHT,
                stage.width() - 2 * ACTION_MARGIN, ACTION_HEIGHT);

        int railX = stage.right() + gap;
        int tabHeight = Math.min(TAB_HEIGHT, (content.height() - TABS * GAP) / (TABS + 1));
        List<Rect> tabs = IntStream.range(0, TABS)
                .mapToObj(tab -> new Rect(railX, content.y() + tab * (tabHeight + GAP), RAIL, tabHeight))
                .toList();
        Rect options = new Rect(railX, content.bottom() - tabHeight, RAIL, tabHeight);

        int gridX = railX + RAIL + gap;
        int gridWidth = Math.max(0, content.right() - gridX);
        int ownedWidth = Math.min(gridWidth, Math.clamp(gridWidth * 28 / 100, 48, 104));
        Rect search = new Rect(gridX, content.y(), gridWidth - ownedWidth - GAP, SEARCH_HEIGHT);
        Rect owned = new Rect(gridX + gridWidth - ownedWidth, content.y(), ownedWidth, SEARCH_HEIGHT);
        int top = search.bottom() + GAP;
        List<Rect> chips = messages ? row(gridX, top, gridWidth, BUTTON_HEIGHT, MESSAGES) : List.of();
        int cardsTop = messages ? top + BUTTON_HEIGHT + GAP : top;
        int pagerTop = content.bottom() - BUTTON_HEIGHT;
        int cardsBottom = paged ? pagerTop - GAP : content.bottom();
        Rect cards = new Rect(gridX, cardsTop, gridWidth, cardsBottom - cardsTop);
        int pageButton = Math.min(PAGE_BUTTON, gridWidth / 3);
        Rect previous = paged ? new Rect(gridX, pagerTop, pageButton, BUTTON_HEIGHT) : NOWHERE;
        Rect next = paged ? new Rect(gridX + gridWidth - pageButton, pagerTop, pageButton, BUTTON_HEIGHT) : NOWHERE;
        Rect page = paged ? new Rect(previous.right(), pagerTop, next.x() - previous.right(), BUTTON_HEIGHT) : NOWHERE;

        // On a narrow screen the popup may cover the rail, but never the stage, whose nameplate is drawn above it.
        int drawerWidth = Math.min(DRAWER_WIDTH, Math.max(0, content.right() - railX));
        int drawerHeight = Math.min(content.height(), DRAWER_HEADER + toggleCount * (TOGGLE_HEIGHT + GAP) + GAP);
        Rect drawer = new Rect(Math.min(gridX, content.right() - drawerWidth), content.bottom() - drawerHeight, drawerWidth, drawerHeight);
        Rect close = new Rect(drawer.right() - GAP - BUTTON_HEIGHT, drawer.y() + 4, BUTTON_HEIGHT, BUTTON_HEIGHT);
        List<Rect> toggles = IntStream.range(0, toggleCount)
                .mapToObj(row -> new Rect(drawer.x() + GAP, drawer.y() + DRAWER_HEADER + row * (TOGGLE_HEIGHT + GAP),
                        drawer.width() - 2 * GAP, TOGGLE_HEIGHT))
                .toList();

        int minCardWidth = messages ? MIN_MESSAGE_WIDTH : MIN_CARD_WIDTH;
        int columns = Math.clamp((gridWidth + GAP) / (minCardWidth + GAP), 1, MAX_COLUMNS);
        return new DressLayout(stage, action, tabs, options, search, owned, chips, cards, previous, page, next, drawer, close, toggles,
                columns, cardCount);
    }

    Rect card(int index, double scroll) {
        int width = cards.width() - (maxScroll() > 0 ? GUTTER : 0);
        int y = cards.y() + rowTop(index) - (int) Math.round(scroll);
        return row(cards.x(), y, width, CARD_HEIGHT, columns).get(index % columns);
    }

    int maxScroll() {
        return Math.max(0, contentHeight() - cards.height());
    }

    /** The scroll nearest to the given one that shows the whole card. */
    double reveal(int index, double scroll) {
        int top = rowTop(index);
        return limit(Math.min(top, Math.max(scroll, top + CARD_HEIGHT - cards.height())));
    }

    double limit(double scroll) {
        return Math.max(0, Math.min(scroll, maxScroll()));
    }

    Rect track() {
        return maxScroll() > 0 ? new Rect(cards.right() - TRACK_WIDTH, cards.y(), TRACK_WIDTH, cards.height()) : NOWHERE;
    }

    Rect thumb(double scroll) {
        Rect track = track();
        if (track.height() == 0) {
            return NOWHERE;
        }
        int height = Math.min(track.height(), Math.max(MIN_THUMB, track.height() * track.height() / contentHeight()));
        int offset = (int) Math.round((track.height() - height) * scroll / maxScroll());
        return new Rect(track.x(), track.y() + offset, track.width(), height);
    }

    /** The scroll that centres the thumb on a point of the track. */
    double scrollAt(double y) {
        int thumb = thumb(0).height();
        int travel = track().height() - thumb;
        return travel == 0 ? 0 : limit((y - track().y() - thumb / 2.0) * maxScroll() / travel);
    }

    private int contentHeight() {
        int rows = (cardCount + columns - 1) / columns;
        return Math.max(0, rows * (CARD_HEIGHT + GAP) - GAP);
    }

    private int rowTop(int index) {
        return index / columns * (CARD_HEIGHT + GAP);
    }

    // Spreads the rounding, so the last one always ends at the right edge.
    private static List<Rect> row(int x, int y, int width, int height, int count) {
        int span = width + GAP;
        return IntStream.range(0, count)
                .mapToObj(i -> new Rect(x + i * span / count, y, (i + 1) * span / count - GAP - i * span / count, height))
                .toList();
    }
}
