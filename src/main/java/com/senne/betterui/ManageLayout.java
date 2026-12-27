package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Where Manage listing draws. A part on the other page is null, a region without room at this size is an empty Rect. */
record ManageLayout(int page, int pages, Rect title, @Nullable Buyer buyer, @Nullable Deal deal, @Nullable Feature feature,
                    @Nullable Stock stock, Rect back, Rect remove, @Nullable Rect pager) {
    static final int LARGE_SLOT = 18;
    static final int SMALL_SLOT = 14;
    static final int GLYPH = 8;
    static final int TWO_LINES = 17;

    private static final Rect NONE = new Rect(0, 0, 0, 0);
    private static final int GAP = 4;
    private static final int COLUMN_GAP = 10;
    private static final int TITLE = 10;

    private static final int MIN_BUYER = 124;
    private static final int MAX_BUYER = 176;
    private static final int MIN_DEAL = 72;
    private static final int MAX_DEAL = 104;
    private static final int LARGE_STOCK_WIDTH = 440;
    private static final int LARGE_STOCK_HEIGHT = 170;
    private static final int SMALL_STOCK_WIDTH = 350;
    private static final int SMALL_STOCK_HEIGHT = 118;
    private static final int EASY_SMALL_STOCK = 128;

    private static final int TOP = 16;
    private static final int FOOT = 18;
    private static final int ONE_PAGE_WIDTH = MIN_BUYER + COLUMN_GAP + SMALL_STOCK_WIDTH;
    private static final int ONE_PAGE_HEIGHT = TOP + MIN_DEAL + 6 + SMALL_STOCK_HEIGHT + GAP + FOOT;

    private static final int PAGED_TOP = 12;
    private static final int PAGER = 90;
    private static final int MIN_BACK = 46;
    private static final int BACK = 90;
    private static final int REMOVE = 110;

    /** What buyers see: a column beside the deal, or a strip above it without a divider. The count overlaps the item. */
    record Buyer(Rect panel, Rect head, Rect picture, Rect item, Rect count, Rect name, Rect price, Rect each, Rect divider,
                 Rect status, Rect sold) {
        private static final int ROOMY = 270;
        private static final int STATUS = 62;

        private static Buyer column(Rect panel) {
            boolean roomy = panel.height() >= ROOMY;
            int pad = padding(panel);
            int gap = roomy ? 8 : 4;
            Rect inside = new Rect(panel.x() + pad, panel.y(), panel.width() - 2 * pad, panel.height());
            Rect status = line(inside, featureBox(panel).y() - gap - GLYPH, GLYPH);
            Rect divider = line(inside, status.y() - gap - 1, 1);
            Rect each = line(inside, divider.y() - gap - GLYPH, GLYPH);
            int pill = roomy ? 24 : 18;
            Rect price = line(inside, each.y() - 4 - pill, pill);
            Rect name = line(inside, price.y() - 3 - TWO_LINES, TWO_LINES);
            Rect head = line(inside, panel.y() + Math.min(pad, 8), GLYPH);
            Rect picture = line(inside, head.bottom() + 3, name.y() - 3 - head.bottom() - 3);
            Rect item = item(picture, Math.clamp(Math.min(picture.width(), picture.height()) / 16, 1, 5));
            int right = Math.min(picture.right(), item.right() + item.width() / 3);
            Rect count = new Rect(picture.x(), item.bottom() - 18, right - picture.x(), 16);
            return new Buyer(panel, head, picture, item, count, name, price, each, divider,
                    new Rect(status.x(), status.y(), STATUS - 4, GLYPH),
                    new Rect(status.x() + STATUS, status.y(), status.width() - STATUS, GLYPH));
        }

        private static Buyer strip(Rect panel) {
            int lines = panel.height() >= 40 ? 3 : 2;
            int pitch = panel.height() / lines;
            int first = panel.y() + (panel.height() - (lines - 1) * pitch - GLYPH) / 2;
            Rect picture = new Rect(panel.x(), panel.y(), panel.height() + 8, panel.height());
            Rect item = item(picture, panel.height() >= 50 ? 3 : 2);
            Rect count = new Rect(picture.x(), item.bottom() - GLYPH, picture.width(), GLYPH);
            int x = picture.right() + 6;
            int right = panel.right() - 6;
            int side = right - STATUS;
            Rect name = new Rect(x, first, side - GAP - x, GLYPH);
            Rect price = new Rect(x, first + pitch, name.width(), GLYPH);
            Rect each = lines < 3 ? NONE : new Rect(x, first + 2 * pitch, 96, GLYPH);
            int head = Math.min(110, right - x - 100);
            return new Buyer(panel, lines < 3 ? NONE : new Rect(right - head, each.y(), head, GLYPH), picture, item, count, name, price,
                    each, NONE, new Rect(side, first, STATUS, GLYPH), new Rect(side, first + pitch, STATUS, GLYPH));
        }

        private static int padding(Rect column) {
            return column.width() >= 160 ? 10 : 6;
        }

        private static Rect featureBox(Rect column) {
            int pad = padding(column);
            int height = column.height() >= ROOMY ? 48 : 44;
            return new Rect(column.x() + pad, column.bottom() - pad - height, column.width() - 2 * pad, height);
        }

        private static Rect line(Rect inside, int y, int height) {
            return new Rect(inside.x(), y, inside.width(), height);
        }

        private static Rect item(Rect picture, int scale) {
            int size = 16 * scale;
            return new Rect(picture.x() + (picture.width() - size) / 2, picture.y() + (picture.height() - size) / 2, size, size);
        }
    }

    /** The two boxes to click. Without a title there is no panel behind them either. */
    record Deal(Rect panel, Rect title, Rect hint, Box gets, Box pays, Rect arrow) {
        private static Deal of(Rect panel) {
            boolean titled = panel.height() >= MIN_DEAL;
            int room = Math.clamp(panel.height() - MIN_DEAL, 0, MAX_DEAL - MIN_DEAL);
            int pad = titled ? 12 : 0;
            int caption = panel.y() + (titled ? 15 + room * 11 / 32 : 0);
            int top = panel.y() + (titled ? 26 + room * 12 / 32 : 10);
            int bottom = panel.bottom() - (titled ? 6 + room * 6 / 32 : 0);
            int gap = Math.clamp(panel.width() / 9, 20, 50);
            int width = (panel.width() - 2 * pad - gap) / 2;
            Box gets = Box.of(new Rect(panel.x() + pad, top, width, bottom - top), caption);
            Box pays = Box.of(new Rect(panel.right() - pad - width, top, width, bottom - top), caption);
            int middle = (gets.box().right() + pays.box().x()) / 2;
            Rect arrow = new Rect(middle - 6, top + (bottom - top - 14) / 2, 12, 14);
            int y = panel.y() + 5 + room * 3 / 32;
            return new Deal(panel, titled ? new Rect(panel.x() + 10, y, 60, GLYPH) : NONE,
                    titled ? new Rect(panel.x() + 80, y, panel.width() - 90, GLYPH) : NONE, gets, pays, arrow);
        }
    }

    /** One box of the deal. A number that is too wide may also use the place of the pile. */
    record Box(Rect box, Rect caption, Rect pile, Rect value, Rect pen) {
        private static Box of(Rect box, int caption) {
            boolean large = box.width() >= 160;
            int side = large ? 10 : 5;
            int edge = box.height() >= 50 ? 8 : 4;
            int height = box.height() - 2 * edge;
            Rect pen = new Rect(box.right() - side - 9, box.y() + edge, 9, 8);
            Rect pile = new Rect(box.x() + side, box.y() + edge, large ? Math.min(60, box.width() * 3 / 10) : box.width() / 4, height);
            int value = pile.right() + (large ? 8 : 5);
            return new Box(box, new Rect(box.x(), caption, box.width(), GLYPH), pile,
                    new Rect(value, pile.y(), pen.x() - 4 - value, height), pen);
        }
    }

    /** Put on top for a day. Once it is on top the text may run through to the right edge of the price. */
    record Feature(Rect box, Rect star, Rect title, Rect price) {
        private static Feature of(Rect box) {
            if (box.height() < 40) {
                int text = box.y() + (box.height() - GLYPH) / 2;
                Rect price = new Rect(box.right() - 4 - 76, box.y() + 1, 76, box.height() - 2);
                return new Feature(box, new Rect(box.x() + 5, box.y() + (box.height() - 9) / 2, 9, 9),
                        new Rect(box.x() + 18, text, price.x() - 4 - box.x() - 18, GLYPH), price);
            }
            int inset = box.width() >= 150 ? 8 : 5;
            int x = box.x() + inset + 9 + (box.width() >= 150 ? 7 : 4);
            int width = box.right() - 4 - x;
            Rect title = new Rect(x, box.y() + 5, width, TWO_LINES);
            return new Feature(box, new Rect(box.x() + inset, title.y() + 4, 9, 9), title,
                    new Rect(x, box.bottom() - 5 - 15, width, 15));
        }
    }

    /** One side of the stock. Without slots the icon is the listed item itself, and the grid is empty. */
    record Side(Rect icon, Rect title, Rect count, Rect grid) {
    }

    /** The amounts are in the order 1, 16, 64, All, Type. The slot size is 18, 14 or 0. */
    record Stock(Rect panel, int slotSize, Rect title, Side shop, Side own, Rect amountLabel, List<Rect> amounts, Rect take, Rect add,
                 Rect pieces, Rect left, Rect takeReason, Rect addReason, Rect letter) {
        static final int SHOP_SLOTS = 27;
        static final int OWN_SLOTS = 36;
        private static final int COLUMNS = 9;
        private static final int ROWS = 3;
        private static final int CENTRE = 74;
        private static final int CHIP = 16;
        private static final int CHIP_GAP = 2;
        private static final int INLINE_LABEL_FROM = 300;

        Stock {
            amounts = List.copyOf(amounts);
        }

        Rect shopSlot(int index) {
            return slot(shop.grid(), index, 0);
        }

        /** The own inventory from container slot 36: three rows, then the hotbar a little lower. */
        Rect ownSlot(int index) {
            return slot(own.grid(), index, index / COLUMNS < ROWS ? 0 : hotbarGap(slotSize));
        }

        private Rect slot(Rect grid, int index, int lower) {
            return new Rect(grid.x() + index % COLUMNS * slotSize, grid.y() + index / COLUMNS * slotSize + lower, slotSize, slotSize);
        }

        private static int hotbarGap(int slotSize) {
            return slotSize == LARGE_SLOT ? 4 : 2;
        }

        private static Stock of(Rect panel) {
            if (panel.width() >= LARGE_STOCK_WIDTH && panel.height() >= LARGE_STOCK_HEIGHT) {
                return grids(panel, LARGE_SLOT);
            }
            boolean slots = panel.width() >= SMALL_STOCK_WIDTH && panel.height() >= SMALL_STOCK_HEIGHT;
            return slots ? grids(panel, SMALL_SLOT) : plain(panel);
        }

        private static Stock grids(Rect panel, int slot) {
            boolean large = slot == LARGE_SLOT;
            int wide = COLUMNS * slot;
            int pad = Math.clamp((panel.width() - 2 * wide - CENTRE) / 4, 6, 13);
            int shopX = panel.x() + pad;
            int ownX = panel.right() - pad - wide;
            int centreX = shopX + wide + (ownX - shopX - wide - CENTRE) / 2;
            int spare = panel.height() - (large ? LARGE_STOCK_HEIGHT : SMALL_STOCK_HEIGHT);
            int head = panel.y() + (large ? 20 : 6 + Math.min(4, spare / 4));
            int gridY = head + (large ? 30 : 21);
            Rect shopGrid = new Rect(shopX, gridY, wide, ROWS * slot);
            Rect ownGrid = new Rect(ownX, gridY, wide, (ROWS + 1) * slot + hotbarGap(slot));

            Rect label = new Rect(centreX, panel.y() + (large ? 38 : Math.min(20, (panel.height() - 100) / 2)), CENTRE, GLYPH);
            List<Rect> amounts = new ArrayList<>();
            int chip = (CENTRE - CHIP_GAP) / 2;
            for (int i = 0; i < 4; i++) {
                amounts.add(new Rect(centreX + i % 2 * (chip + CHIP_GAP), label.bottom() + 2 + i / 2 * (CHIP + CHIP_GAP), chip, CHIP));
            }
            amounts.add(new Rect(centreX, amounts.getLast().bottom() + CHIP_GAP, CENTRE, CHIP));
            int action = large ? 18 : 16;
            Rect take = new Rect(centreX, amounts.getLast().bottom() + (large ? 5 : 4), CENTRE, action);
            Rect add = new Rect(centreX, take.bottom() + 2, CENTRE, action);

            Rect pieces = new Rect(shopX, shopGrid.bottom() + (large ? 7 : 2), wide, large ? 5 : 4);
            Rect left = new Rect(shopX, pieces.bottom() + (large ? 4 : 3), wide, GLYPH);
            Rect takeReason = new Rect(shopX, left.bottom() + (large ? 3 : 2), wide, TWO_LINES);
            Rect addReason = new Rect(ownX, ownGrid.bottom() + (large ? 7 : 3), wide, TWO_LINES);
            int letterY = takeReason.bottom() + (large ? Math.clamp(spare - 4, 4, 20) : 2 + Math.clamp(spare / 4, 0, 4));
            int letterRight = letterY >= add.bottom() + 2 ? ownX - 8 : shopX + wide;
            return new Stock(panel, slot, large ? new Rect(panel.x() + 10, panel.y() + 8, 60, GLYPH) : NONE,
                    side(shopX, head, large ? 24 : 16, centreX - 4, shopGrid), side(ownX, head, large ? 24 : 16, ownX + wide, ownGrid),
                    label, amounts, take, add, pieces, left, takeReason, addReason,
                    new Rect(shopX, letterY, letterRight - shopX, GLYPH));
        }

        private static Side side(int x, int y, int icon, int right, Rect grid) {
            int text = x + icon + (icon > 16 ? 6 : 4);
            int first = y + (icon > 16 ? 2 : 0);
            return new Side(new Rect(x, y, icon, icon), new Rect(text, first, right - text, GLYPH),
                    new Rect(text, first + (icon > 16 ? 11 : 9), right - text, GLYPH), grid);
        }

        // Lower panels give up, in this order: the large item, the second line of a reason, the letter, the pieces, the reasons.
        private static Stock plain(Rect panel) {
            int room = panel.height() - 60;
            boolean reasons = room >= 10;
            boolean piecesFit = room >= 16;
            boolean letterFits = room >= 26;
            boolean twoLines = room >= 35;
            boolean large = room >= 51;
            int spread = Math.clamp((room - 51) / 5, 0, 4);
            int x = panel.x() + 6;
            int width = panel.width() - 12;
            int half = (width - 8) / 2;
            int ownX = x + width - half;
            int icon = large ? 32 : 16;
            int y = panel.y() + 3 + spread;
            Rect shopIcon = new Rect(x, y, icon, icon);
            Rect ownIcon = new Rect(ownX, y, icon, icon);
            int text = icon + 4;
            int pitch = large ? 12 : 9;
            Side shop = new Side(shopIcon, new Rect(x + text, y, half - text, GLYPH), new Rect(x + text, y + pitch, half - text, GLYPH), NONE);
            Side own = new Side(ownIcon, new Rect(ownX + text, y, half - text, GLYPH), new Rect(ownX + text, y + pitch, half - text, GLYPH), NONE);
            Rect left = large ? new Rect(x + text, y + 2 * pitch, half - text, GLYPH) : NONE;
            y += icon + 2;
            Rect pieces = piecesFit ? new Rect(x, y, half, 4) : NONE;
            y += (piecesFit ? 6 : 0) + spread;

            boolean labelled = panel.width() >= INLINE_LABEL_FROM;
            Rect label = labelled ? new Rect(x, y + (CHIP - GLYPH) / 2, 40, GLYPH) : NONE;
            int from = labelled ? label.right() + 4 : x;
            int chips = x + width - from;
            List<Rect> amounts = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                int start = i * (chips + GAP) / 5;
                amounts.add(new Rect(from + start, y, (i + 1) * (chips + GAP) / 5 - GAP - start, CHIP));
            }
            y += CHIP + 2 + spread;
            Rect take = new Rect(x, y, half, 16);
            Rect add = new Rect(ownX, y, half, 16);
            y += 16 + 2;
            int reason = twoLines ? TWO_LINES : reasons ? GLYPH : 0;
            Rect takeReason = reasons ? new Rect(x, y, half, reason) : NONE;
            Rect addReason = reasons ? new Rect(ownX, y, half, reason) : NONE;
            y += reason + 2 + spread;
            Rect letter = letterFits ? new Rect(x, y, width, GLYPH) : NONE;
            return new Stock(panel, 0, NONE, shop, own, label, amounts, take, add, pieces, left, takeReason, addReason, letter);
        }
    }

    static ManageLayout of(Rect area, int page) {
        return area.width() >= ONE_PAGE_WIDTH && area.height() >= ONE_PAGE_HEIGHT ? whole(area) : paged(area, Math.clamp(page, 0, 1));
    }

    private static ManageLayout whole(Rect area) {
        int footGap = Math.clamp(GAP + (area.height() - ONE_PAGE_HEIGHT) / 10, 4, 10);
        int rowGap = Math.clamp(footGap, 6, 8);
        int top = area.y() + TOP;
        int foot = area.bottom() - FOOT;
        int height = foot - footGap - top;
        int buyerWidth = Math.clamp(MIN_BUYER + (area.width() - 524) * (MAX_BUYER - MIN_BUYER) / 136, MIN_BUYER, MAX_BUYER);
        Rect buyer = new Rect(area.x(), top, buyerWidth, height);
        int x = buyer.right() + COLUMN_GAP;
        int width = area.right() - x;
        boolean large = width >= LARGE_STOCK_WIDTH && height - rowGap >= MIN_DEAL + LARGE_STOCK_HEIGHT;
        int deal = Math.clamp(height - rowGap - (large ? LARGE_STOCK_HEIGHT : EASY_SMALL_STOCK), MIN_DEAL, MAX_DEAL);
        int stock = top + deal + rowGap;
        return new ManageLayout(0, 1, new Rect(area.x(), area.y(), area.width(), TITLE), Buyer.column(buyer),
                Deal.of(new Rect(x, top, width, deal)), Feature.of(Buyer.featureBox(buyer)),
                Stock.of(new Rect(x, stock, width, foot - footGap - stock)),
                new Rect(area.x(), foot, BACK, FOOT), new Rect(area.right() - REMOVE, foot, REMOVE, FOOT), null);
    }

    private static ManageLayout paged(Rect area, int page) {
        int foot = area.bottom() - FlatButton.HEIGHT;
        Rect content = new Rect(area.x(), area.y() + PAGED_TOP, area.width(), foot - GAP - area.y() - PAGED_TOP);
        int buttons = area.width() - PAGER - 2 * GAP;
        int backWidth = Math.clamp(buttons - REMOVE, MIN_BACK, BACK);
        int removeWidth = Math.min(REMOVE, buttons - backWidth);
        Rect back = new Rect(area.x(), foot, backWidth, FlatButton.HEIGHT);
        Rect remove = new Rect(area.right() - removeWidth, foot, removeWidth, FlatButton.HEIGHT);
        Rect pager = new Rect(back.right() + GAP, foot, remove.x() - back.right() - 2 * GAP, FlatButton.HEIGHT);
        Rect title = new Rect(area.x(), area.y(), area.width(), TITLE);
        if (page == 1) {
            return new ManageLayout(1, 2, title, null, null, null, Stock.of(content), back, remove, pager);
        }
        int gap = content.height() >= 130 ? 6 : GAP;
        int strip = Math.clamp(32 + (content.height() - 98) * 3 / 7, 32, 50);
        int feature = content.height() >= 212 ? 44 : content.height() >= 130 ? 20 : 18;
        int deal = Math.min(MAX_DEAL, content.height() - strip - feature - 2 * gap);
        Rect buyer = new Rect(content.x(), content.y(), content.width(), strip);
        Rect boxes = new Rect(content.x(), buyer.bottom() + gap, content.width(), deal);
        return new ManageLayout(0, 2, title, Buyer.strip(buyer), Deal.of(boxes),
                Feature.of(new Rect(content.x(), boxes.bottom() + gap, content.width(), feature)), null, back, remove, pager);
    }
}
