package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopBoard.Grid;
import com.senne.betterui.ShopBoard.Kind;
import com.senne.betterui.ShopBoard.Tile;
import com.senne.betterui.ShopFacts.Level;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** "My shop": a card with a picture for every listing, one bright tile to sell something, and the places that are left. */
final class MyShopView implements MenuView {
    static final String TITLE = "My shop";
    static final int BACK = FIRST_VIRTUAL;

    private static final int NONE = -1;
    private static final int GLYPH = Type.BODY.height();
    private static final int ICON = 16;
    private static final int PADDING = 6;
    private static final int OVER_ITEMS = 200;

    private static final int TWO_LINES_FROM = 160;
    private static final int LABELLED_FROM = 480;
    private static final int ICON_BUTTON = 20;
    private static final int LOOSE_FROM = 67;
    private static final int COMPACT_BAR = 11;
    private static final int START_WIDTH = 280;
    private static final int START_HEIGHT = 170;

    private static final int PIECE = 13;
    private static final int PIECE_GAP = 2;
    private static final int MOST_PIECES = 18;
    private static final int MIN_BAR = 40;
    private static final int FULL_BAR = 5;
    private static final float SOLD_OUT_SHADE = 0.65F;
    private static final int COUNT_BACKING = 0xD0;

    private record Button(Icon icon, String label) {
    }

    private static final Map<Integer, Button> HEAD = new LinkedHashMap<>();

    static {
        HEAD.put(ShopBoard.AS_BUYER, new Button(Icon.EYE, "See as buyer"));
        HEAD.put(ShopBoard.INBOX, new Button(Icon.MAIL, "Inbox"));
        HEAD.put(ShopBoard.ALL_SHOPS, new Button(Icon.SHOPS, "All shops"));
    }

    @Nullable
    private ShopBoard board;
    private final Map<Integer, Tile> tiles = new LinkedHashMap<>();
    private final Map<Integer, Rect> buttons = new LinkedHashMap<>();
    private List<Cell> cells = List.of();
    private Grid grid = Grid.of(new Rect(0, 0, 0, 0), 0);
    private PageFrame frame = PageFrame.of(new Rect(0, 0, 0, 0));
    private Rect name = frame.title();
    private Rect placesLine = name;

    static boolean supports(List<MenuEntry> entries) {
        return ShopBoard.of(entries) != null;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        board = ShopBoard.of(entries);
        tiles.clear();
        buttons.clear();
        cells = List.of();
        if (board == null) {
            return new MenuLayout(cells, 0, 1, null);
        }
        frame = PageFrame.of(area);
        // In a low window the line below the name goes beside Back, and two rows of tiles need every pixel.
        boolean twoLines = area.height() >= TWO_LINES_FROM;
        int gap = twoLines ? frame.size().gap : Ui.TIGHT;
        int line = frame.title().bottom() + gap;
        int top = twoLines && board.started() ? line + GLYPH + gap : line;
        Rect room = new Rect(area.x(), top, area.width(), frame.foot().y() - gap - top);

        List<Cell> placed = new ArrayList<>();
        grid = Grid.of(room, board.tiles().size());
        int pages = Math.max(1, Math.ceilDiv(board.tiles().size(), grid.perPage()));
        int current = Math.clamp(page, 0, pages - 1);
        for (int i = 0; i < grid.perPage() && current * grid.perPage() + i < board.tiles().size(); i++) {
            Tile tile = board.tiles().get(current * grid.perPage() + i);
            tiles.put(tile.slot(), tile);
            placed.add(cell(tile.slot(), board.started() ? grid.tile(i) : centered(room)));
        }
        placeHead(area.width() >= LABELLED_FROM);
        buttons.put(BACK, frame.back());
        Rect pager = pages > 1 || serverPage(false) != NONE || serverPage(true) != NONE ? frame.pager() : null;
        int left = frame.back().right() + Ui.NORMAL;
        int right = pager == null ? area.right() : pager.x() - Ui.NORMAL;
        placesLine = twoLines ? new Rect(area.x(), line, area.width(), GLYPH)
                : new Rect(left, frame.foot().y() + (frame.foot().height() - GLYPH) / 2, right - left, GLYPH);
        buttons.forEach((slot, box) -> placed.add(cell(slot, box)));
        cells = List.copyOf(placed);
        return new MenuLayout(cells, current, pages, pager);
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        if (slot == BACK) {
            return LEAVE;
        }
        return !shift && board != null && board.offers(slot) ? slot : NONE;
    }

    @Override
    public int serverPage(boolean next) {
        int slot = next ? ShopBoard.NEXT : ShopBoard.PREVIOUS;
        return board != null && board.offers(slot) ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    @Nullable
    public OfferTooltip.Card offerCard(int id, IntFunction<ItemStack> stacks) {
        Tile tile = tiles.get(id);
        if (tile == null || tile.kind() != Kind.LISTING || tile.facts() == null) {
            return null;
        }
        return OfferTooltip.sale(id, tile.facts().name(), tile.facts().terms(), "", "", "to manage this listing");
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        Tile tile = tiles.get(id);
        if (board == null) {
            return List.of();
        }
        if (tile == null) {
            return switch (id) {
                case BACK -> List.of("Back");
                case ShopBoard.RENAME -> List.of("Rename your shop", board.name());
                case ShopBoard.AS_BUYER -> List.of("See your shop as a buyer");
                case ShopBoard.ALL_SHOPS -> List.of("All shops");
                default -> List.of();
            };
        }
        return switch (tile.kind()) {
            case LISTING -> describe(tile);
            case SELL -> said("Sell an item", freePlaces());
            case FREE -> List.of("Free place", "Sell an item");
            case BUY -> said("One more place", tile.price());
            case START, WAIT -> List.of(tile.name());
        };
    }

    private static List<String> describe(Tile tile) {
        ShopFacts facts = tile.facts();
        if (facts == null) {
            return List.of(tile.name());
        }
        ShopTerms terms = facts.terms();
        String amount = terms.bundleSize() == 1 ? " each" : " for " + terms.bundleSize() + " items";
        String rest = facts.level() == Level.OUT && facts.rest() > 0 ? facts.rest() + " left, a purchase needs " + terms.bundleSize() : "";
        return said(facts.name(), terms.price() + amount, status(facts).stream().findFirst().orElse(""), rest,
                facts.featured() ? "Featured" : "");
    }

    private static List<String> said(String... lines) {
        return Stream.of(lines).filter(line -> !line.isEmpty()).toList();
    }

    private String freePlaces() {
        return board.free() == 0 ? "" : board.free() + (board.free() == 1 ? " place free" : " places free");
    }

    // The longest text first. A bare "4 left" beside "x16" would read as items.
    private static List<String> status(ShopFacts facts) {
        if (facts.purchases() < 0) {
            return facts.terms().stock().isEmpty() ? List.of() : List.of(facts.terms().stock() + " stock", facts.terms().stock());
        }
        return facts.level() == Level.OUT ? List.of("Sold out: refill", "Sold out")
                : facts.purchases() == 1 ? List.of("1 purchase left", "1 buy left", "1 buy")
                : List.of(facts.purchases() + " purchases left", facts.purchases() + " buys left", facts.purchases() + " buys");
    }

    private void placeHead(boolean labelled) {
        Font font = UiFonts.select(Minecraft.getInstance().font);
        Rect row = frame.title();
        Ui.Button size = frame.size() == PageFrame.Size.LARGE ? Ui.Button.NORMAL : Ui.Button.SMALL;
        int right = row.right();
        List<Integer> shown = HEAD.keySet().stream().filter(board::offers).toList();
        for (int slot : shown.reversed()) {
            int width = labelled ? size.width(font, HEAD.get(slot).icon(), HEAD.get(slot).label()) : ICON_BUTTON;
            buttons.put(slot, new Rect(right - width, row.y(), width, row.height()));
            right -= width + Ui.SMALL;
        }
        int left = row.x() + ICON + Ui.SMALL;
        int pen = board.offers(ShopBoard.RENAME) ? Icon.PEN.width() + 2 * Ui.SMALL : 0;
        name = new Rect(left, row.y(), right - Ui.SMALL - left - pen, row.height());
        if (pen > 0) {
            float scale = Math.max(1, Type.TITLE.in(font, board.name(), name.width()));
            int width = Math.min(name.width(), Math.round(font.width(board.name()) * scale));
            buttons.put(ShopBoard.RENAME, new Rect(left, row.y(), width + pen, row.height()));
        }
    }

    private static Rect centered(Rect room) {
        int width = Math.min(room.width(), START_WIDTH);
        int height = Math.min(room.height(), START_HEIGHT);
        return new Rect(room.x() + (room.width() - width) / 2, room.y() + (room.height() - height) / 2, width, height);
    }

    private static Cell cell(int slot, Rect box) {
        return new Cell(slot, box.x(), box.y(), box.width(), box.height());
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (board != null) {
            new Painter(g, UiFonts.select(font), stacks, pointed).draw();
        }
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final IntFunction<ItemStack> stacks;
        private final int pointed;
        private final int beside;
        private final boolean words;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
            boolean loose = fitWithUnit(Ui.NORMAL);
            words = loose || fitWithUnit(Ui.SMALL);
            // The text of a compact card moves closer to its picture only when that makes room for the unit.
            beside = words && !loose ? Ui.SMALL : Ui.NORMAL;
        }

        private boolean fitWithUnit(int gap) {
            return cells.stream().filter(cell -> tiles.containsKey(cell.slot())).allMatch(cell -> {
                Tile tile = tiles.get(cell.slot());
                String price = tile.facts() == null ? tile.price() : tile.facts().terms().price();
                int room = grid.full() || tile.kind() == Kind.BUY ? cell.width() - 2 * Ui.TIGHT - ShopView.PILL_EXTRA
                        : cell.width() - PADDING - compactPicture(cell.width(), cell.height()) - gap - Ui.SMALL - Icon.COIN.width() - Ui.SMALL;
                return ShopView.fitsWithUnit(font, price, room);
            });
        }

        private static int compactPicture(int width, int height) {
            return ICON * (width >= 150 && height >= 72 ? 3 : 2);
        }

        void draw() {
            ShopArt.item(g, font, new ItemStack(Items.BARREL), frame.title().x(), name.y() + (name.height() - ICON) / 2, 1, 0, 0);
            Ui.text(g, font, board.name(), name, Type.TITLE, Align.LEFT, UiPalette.TEXT);
            if (board.started()) {
                places();
            }
            int shown = 0;
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                boolean hovered = cell.slot() == pointed;
                if (tiles.get(cell.slot()) instanceof Tile tile) {
                    try (Motion.Scope moving = Motion.card(g, box, shown++, hovered)) {
                        tile(tile, box, hovered);
                    }
                } else {
                    button(cell.slot(), box, hovered);
                }
            }
        }

        private void places() {
            String count = board.used() + " of " + board.places() + " places";
            String label = Ui.fitting(font, List.of(count + " used", count, board.used() + "/" + board.places() + " places"),
                    placesLine.width());
            Ui.text(g, font, label, placesLine, Type.BODY, Align.LEFT, UiPalette.MUTED);
            int left = placesLine.x() + (label.isEmpty() ? 0 : font.width(label) + Ui.NORMAL);
            int full = (int) Math.min(board.places(), MOST_PIECES) * PIECE - PIECE_GAP;
            int width = Math.min(full, placesLine.right() - left);
            if (width < Math.min(MIN_BAR, full) || full <= 0) {
                return;
            }
            Rect line = new Rect(left, placesLine.y() + 1, width, 5);
            if (board.places() > MOST_PIECES) {
                ShopArt.bar(g, line, Math.min(1, (double) board.used() / board.places()), UiPalette.CYAN);
            } else {
                ShopArt.pieces(g, line, (int) Math.min(board.used(), board.places()), (int) board.places(), UiPalette.CYAN);
            }
        }

        private void button(int slot, Rect box, boolean hovered) {
            if (slot == ShopBoard.RENAME) {
                ShopArt.icon(g, Icon.PEN, box.right() - Ui.SMALL - Icon.PEN.width(), box.y() + (box.height() - Icon.PEN.height()) / 2, 1,
                        hovered ? UiPalette.CYAN : UiPalette.MUTED);
            } else if (slot == BACK) {
                Ui.back(g, font, box, hovered);
            } else {
                Ui.button(g, font, box, HEAD.get(slot).icon(), List.of(HEAD.get(slot).label()), ShopArt.Look.QUIET, hovered);
            }
        }

        private void tile(Tile tile, Rect box, boolean hovered) {
            switch (tile.kind()) {
                case LISTING -> {
                    boolean out = tile.facts() != null && tile.facts().level() == Level.OUT;
                    int fill = hovered && !out ? UiPalette.HOVER : UiPalette.RAISED;
                    Ui.card(g, box, out ? Ui.State.STOPPED : Ui.State.PLAIN, hovered);
                    if (grid.full()) {
                        full(tile, box, out, fill);
                    } else {
                        compact(tile, box, out, fill);
                    }
                    if (tile.facts() != null && tile.facts().featured()) {
                        over(() -> ShopArt.icon(g, Icon.STAR, box.right() - Ui.SMALL - Icon.STAR.width(), box.y() + Ui.SMALL, 1, UiPalette.GOLD));
                    }
                }
                case SELL -> sell(box, hovered);
                case FREE -> {
                    ShopArt.dashed(g, box, hovered ? UiPalette.CYAN : UiPalette.BORDER);
                    centered("Free", box, box.y() + (box.height() - GLYPH) / 2, hovered ? UiPalette.TEXT : UiPalette.DISABLED);
                }
                case BUY -> buy(tile, box, hovered);
                case START, WAIT -> start(tile, box, hovered);
            }
        }

        private void full(Tile tile, Rect box, boolean out, int fill) {
            // The measures of the sketch at 128 high, closer together below that.
            int loose = box.height() >= 128 ? 1 : 0;
            int name = box.bottom() - 53 - 7 * loose;
            int size = ICON * 3;
            Rect icon = new Rect(box.x() + (box.width() - size) / 2, box.y() + (name - box.y() - size) / 2, size, size);
            picture(tile, icon, box, out, fill);
            count(tile, box.right() - 14, icon.bottom(), Type.HEADING, box.width() / 2, false);
            List<String> lines = Ui.wrap(font, tile.name(), box.width() - 2 * Ui.SMALL, 1 + loose);
            for (int i = 0; i < lines.size(); i++) {
                centered(lines.get(i), box, name - (lines.size() - 1 - i) * Ui.LINE, UiPalette.TEXT);
            }
            ShopFacts facts = tile.facts();
            if (facts == null) {
                return;
            }
            pill(facts.terms().price(), box, box.bottom() - 41 - 6 * loose);
            stockBar(facts, new Rect(box.x() + Ui.LINE, box.bottom() - 22 - 3 * loose, box.width() - 2 * Ui.LINE, 4));
            Ui.number(g, font, status(facts), new Rect(box.x() + Ui.SMALL, box.bottom() - 14 - 2 * loose, box.width() - 2 * Ui.SMALL, GLYPH),
                    Type.BODY, Align.CENTER, statusColor(facts));
        }

        private void compact(Tile tile, Rect box, boolean out, int fill) {
            int size = compactPicture(box.width(), box.height());
            boolean loose = box.height() >= LOOSE_FROM;
            int step = loose ? 13 : Ui.LINE;
            int below = step + GLYPH + (loose ? 3 : 0);
            // Every card keeps room for the second line of a name, so the bars of a row line up.
            int content = Math.max(size, 2 * Ui.LINE + below);
            int top = box.y() + (box.height() - content - COMPACT_BAR) / 2;
            Rect icon = new Rect(box.x() + PADDING, top + (content - size) / 2, size, size);
            picture(tile, icon, box, out, fill);
            // Higher than the text beside it, or the two read as one line.
            count(tile, icon.right() - 1, icon.bottom() - 3, Type.BODY, size, true);

            int left = icon.right() + beside;
            int room = box.right() - Ui.SMALL - left;
            boolean star = tile.facts() != null && tile.facts().featured() && top < box.y() + Ui.SMALL + Icon.STAR.height();
            List<String> name = Ui.wrap(font, tile.name(), room - (star ? Icon.STAR.width() : 0), 2);
            int y = top + (content - name.size() * Ui.LINE - below) / 2;
            for (String line : name) {
                Ui.text(g, font, line, new Rect(left, y, room, GLYPH), Type.BODY, Align.LEFT, UiPalette.TEXT);
                y += Ui.LINE;
            }
            ShopFacts facts = tile.facts();
            if (facts == null) {
                return;
            }
            Rect price = new Rect(left, y + (loose ? 3 : 0), room, GLYPH);
            Ui.amountExact(g, font, ShopView.forms(facts.terms().price(), words), price, Type.BODY, Align.LEFT, UiPalette.GOLD);
            Ui.number(g, font, status(facts), new Rect(left, price.y() + step, room, GLYPH), Type.BODY, Align.LEFT, statusColor(facts));
            stockBar(facts, new Rect(box.x() + PADDING, top + content + COMPACT_BAR - 4, box.width() - 2 * PADDING, 4));
        }

        private void picture(Tile tile, Rect icon, Rect box, boolean out, int fill) {
            int x = icon.x() + icon.width() / 2;
            int y = icon.y() + icon.height() / 2;
            int edge = Math.min(Math.min(x - box.x(), box.right() - x), Math.min(y - box.y(), box.bottom() - y));
            int radius = Math.min(icon.width() * 5 / 8, edge - 1);
            if (!out) {
                ShopArt.glow(g, x, y, radius, UiPalette.CYAN);
            }
            ShopArt.item(g, font, stacks.apply(tile.slot()), icon.x(), icon.y(), (float) icon.width() / ICON, out ? SOLD_OUT_SHADE : 0, fill);
            if (out) {
                // The shade would cut a square out of a glow behind the item.
                over(() -> ShopArt.glow(g, x, y, radius, UiPalette.RED));
            }
        }

        private void count(Tile tile, int right, int bottom, Type type, int room, boolean backed) {
            if (tile.facts() == null || tile.facts().terms().bundleSize() == 1) {
                return;
            }
            String count = "x" + tile.facts().terms().bundleSize();
            float scale = type.in(font, count, room);
            if (scale == 0) {
                return;
            }
            int width = Math.round(font.width(count) * scale);
            int top = bottom - Math.round(GLYPH * scale);
            over(() -> {
                if (backed) {
                    ShopArt.panel(g, new Rect(right - width - 2, top - 2, width + 3, bottom - top + 3),
                            MenuPainter.alpha(UiPalette.BACKDROP, COUNT_BACKING), 0);
                }
                ShopArt.text(g, font, count, right - width, top, scale, UiPalette.TEXT);
            });
        }

        private void stockBar(ShopFacts facts, Rect line) {
            if (facts.purchases() >= 0 || !facts.terms().stock().isEmpty()) {
                double fraction = facts.purchases() < 0 ? 1 : Math.min(facts.purchases(), FULL_BAR) / (double) FULL_BAR;
                ShopArt.bar(g, line, fraction, ShopArt.color(facts.level()));
            }
        }

        private static int statusColor(ShopFacts facts) {
            return facts.level() == Level.GOOD ? UiPalette.MUTED : ShopArt.color(facts.level());
        }

        private void sell(Rect box, boolean hovered) {
            ShopView.adder(g, box, hovered);
            int scale = box.height() >= 100 ? 4 : box.height() >= 72 ? 3 : 2;
            int size = Icon.PLUS.width() * scale;
            String free = freePlaces();
            int gap = scale == 4 ? 14 : scale == 3 ? 9 : Ui.SMALL;
            int y = box.y() + (box.height() - size - gap - GLYPH - (free.isEmpty() ? 0 : Ui.LINE + scale / 2)) / 2;
            ShopArt.icon(g, Icon.PLUS, box.x() + (box.width() - size) / 2, y, scale, UiPalette.CYAN);
            y += size + gap;
            centered("Sell an item", box, y, UiPalette.TEXT);
            centered(free, box, y + Ui.LINE + scale / 2, UiPalette.MUTED);
        }

        private void buy(Tile tile, Rect box, boolean hovered) {
            if (hovered) {
                ShopArt.panel(g, box, MenuPainter.alpha(UiPalette.GOLD, 0x20), 0);
            }
            ShopArt.dashed(g, box, UiPalette.GOLD);
            int y = box.y() + (box.height() - (tile.price().isEmpty() ? GLYPH : 31)) / 2;
            centered("One more place", box, y, UiPalette.TEXT);
            if (!tile.price().isEmpty()) {
                pill(tile.price(), box, y + 16);
            }
        }

        private void start(Tile tile, Rect box, boolean hovered) {
            boolean open = tile.kind() == Kind.START;
            int fill = open ? Ui.State.CHOSEN.fill : UiPalette.RAISED;
            if (open) {
                ShopView.adder(g, box, hovered);
            } else {
                ShopArt.panel(g, box, fill, 0);
            }
            int size = ICON * (box.height() >= 130 ? 4 : box.height() >= 100 ? 3 : 2);
            int scale = Math.max(1, (int) Type.TITLE.in(font, tile.name(), box.width() - 2 * PADDING));
            String hint = open ? Ui.fitting(font, List.of("Sell your items to other players", "Sell to other players"),
                    box.width() - 2 * PADDING) : "";
            int y = box.y() + (box.height() - size - PADDING - GLYPH * scale - (hint.isEmpty() ? 0 : PADDING + GLYPH)) / 2;
            int middle = box.x() + box.width() / 2;
            if (open) {
                ShopArt.glow(g, middle, y + size / 2, Math.min(size * 5 / 8, y + size / 2 - box.y() - 1), UiPalette.CYAN);
            }
            ShopArt.item(g, font, new ItemStack(Items.BARREL), middle - size / 2, y, (float) size / ICON, open ? 0 : SOLD_OUT_SHADE, fill);
            y += size + PADDING;
            Ui.text(g, font, tile.name(), new Rect(box.x() + PADDING, y, box.width() - 2 * PADDING, GLYPH * scale), Type.TITLE, Align.CENTER,
                    open ? UiPalette.TEXT : UiPalette.MUTED);
            centered(hint, box, y + GLYPH * scale + PADDING, UiPalette.MUTED);
        }

        private void pill(String price, Rect box, int top) {
            ShopView.pill(g, font, ShopView.forms(price, words), new Rect(box.x() + Ui.TIGHT, top, box.width() - 2 * Ui.TIGHT, 15), UiPalette.GOLD);
        }

        private void over(Runnable drawing) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEMS);
            drawing.run();
            g.pose().popPose();
        }

        private void centered(String value, Rect box, int top, int color) {
            Ui.text(g, font, value, new Rect(box.x() + Ui.SMALL, top, box.width() - 2 * Ui.SMALL, GLYPH), Type.BODY, Align.CENTER, color);
        }
    }
}
