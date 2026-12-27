package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopBoard.Grid;
import com.senne.betterui.ShopBoard.Kind;
import com.senne.betterui.ShopBoard.Tile;
import com.senne.betterui.ShopFacts.Level;
import com.senne.betterui.ShopFacts.Money;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** "My shop": a card with a picture for every listing, one bright tile to sell something, and the places that are left. */
final class MyShopView implements MenuView {
    static final String TITLE = "My shop";
    static final int BACK = FIRST_VIRTUAL;

    private static final int NONE = -1;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int GAP = 4;
    private static final int PADDING = 6;
    private static final int OVER_ITEMS = 200;

    private static final int LARGE_FROM = 220;
    private static final int TWO_LINES_FROM = 160;
    private static final int LABELLED_FROM = 480;
    private static final int BUTTON = 18;
    private static final int LOW_BUTTON = 16;
    private static final int ICON_BUTTON = 20;
    private static final int BACK_WIDTH = 90;
    private static final int NARROW_BACK = 50;
    private static final int PAGE_BUTTON = 104;
    private static final int PAGER = 96;
    private static final float SMALL = 0.75F;
    private static final int SMALL_LINE = 7;
    private static final int COMPACT_TEXT = 34;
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
    private static final int SELL_FILL = 0xFF16303F;
    private static final int SELL_HOVER = 0xFF1D4155;
    private static final String ELLIPSIS = "...";

    private record Button(Icon icon, String label, int width) {
    }

    private static final Map<Integer, Button> HEAD = new LinkedHashMap<>();

    static {
        HEAD.put(ShopBoard.AS_BUYER, new Button(Icon.EYE, "See as buyer", 96));
        HEAD.put(ShopBoard.INBOX, new Button(Icon.MAIL, "Inbox", 64));
        HEAD.put(ShopBoard.ALL_SHOPS, new Button(Icon.SHOPS, "All shops", 85));
    }

    @Nullable
    private ShopBoard board;
    private final Map<Integer, Tile> tiles = new LinkedHashMap<>();
    private final Map<Integer, Rect> buttons = new LinkedHashMap<>();
    private List<Cell> cells = List.of();
    private Grid grid = Grid.of(new Rect(0, 0, 0, 0), 0);
    private Rect head = new Rect(0, 0, 0, 0);
    private Rect placesLine = head;
    private float nameScale = 1;
    private int nameRoom;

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
        boolean large = area.height() >= LARGE_FROM;
        boolean twoLines = area.height() >= TWO_LINES_FROM;
        int buttonHeight = large ? BUTTON : LOW_BUTTON;
        int footTop = area.bottom() - buttonHeight;
        head = new Rect(area.x(), area.y(), area.width(), large ? ICON * 3 / 2 : ICON);
        int top = head.bottom() + (!twoLines ? 2 : !board.started() ? GAP : large ? 20 : 14);
        int bottom = footTop - (large ? PADDING : twoLines ? GAP : 2);
        Rect room = new Rect(area.x(), top, area.width(), bottom - top);

        List<Cell> placed = new ArrayList<>();
        grid = Grid.of(room, board.tiles().size());
        int pages = Math.max(1, Math.ceilDiv(board.tiles().size(), grid.perPage()));
        int current = Math.clamp(page, 0, pages - 1);
        for (int i = 0; i < grid.perPage() && current * grid.perPage() + i < board.tiles().size(); i++) {
            Tile tile = board.tiles().get(current * grid.perPage() + i);
            tiles.put(tile.slot(), tile);
            placed.add(cell(tile.slot(), board.started() ? grid.tile(i) : centered(room)));
        }
        placeHead(area.width() >= LABELLED_FROM, buttonHeight);
        Rect pager = placeFoot(new Rect(area.x(), footTop, area.width(), buttonHeight), pages > 1);
        // A low window has no room for this line below the name, so it goes beside Back.
        Rect back = buttons.get(BACK);
        int end = Stream.concat(Stream.ofNullable(pager), buttons.entrySet().stream()
                .filter(button -> button.getKey() == ShopBoard.PREVIOUS || button.getKey() == ShopBoard.NEXT).map(Map.Entry::getValue))
                .mapToInt(Rect::x).min().orElse(area.right() + PADDING) - PADDING;
        placesLine = twoLines ? new Rect(area.x(), head.bottom() + (large ? PADDING : 2), area.width(), GLYPH)
                : new Rect(back.right() + PADDING, footTop + (buttonHeight - GLYPH) / 2, end - back.right() - PADDING, GLYPH);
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
    public void reset() {
    }

    @Override
    public boolean ownHeading() {
        return true;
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
                case ShopBoard.PREVIOUS -> List.of("Earlier places");
                case ShopBoard.NEXT -> List.of("More places");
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
                : facts.purchases() == 1 ? List.of("1 purchase left", "1 buy left")
                : List.of(facts.purchases() + " purchases left", facts.purchases() + " buys left");
    }

    private void placeHead(boolean labelled, int height) {
        int y = head.y() + (head.height() - height) / 2;
        int right = head.right();
        List<Integer> shown = HEAD.keySet().stream().filter(board::offers).toList();
        for (int slot : shown.reversed()) {
            int width = labelled ? HEAD.get(slot).width() : ICON_BUTTON;
            buttons.put(slot, new Rect(right - width, y, width, height));
            right -= width + (labelled ? PADDING : GAP);
        }
        Font font = UiFonts.select(Minecraft.getInstance().font);
        int left = head.x() + head.height() + (labelled ? PADDING : GAP);
        boolean renames = board.offers(ShopBoard.RENAME);
        nameRoom = right - PADDING - left - (renames ? Icon.PEN.width() + 2 * GAP : 0);
        nameScale = Math.max(1, ShopArt.scaleFor(font, board.name(), nameRoom, head.height() > ICON ? 2 : 1.5F, 1));
        if (renames) {
            int width = Math.min(nameRoom, Math.round(font.width(board.name()) * nameScale));
            buttons.put(ShopBoard.RENAME, new Rect(left, y, width + Icon.PEN.width() + 2 * GAP, height));
        }
    }

    @Nullable
    private Rect placeFoot(Rect foot, boolean paged) {
        boolean labelled = foot.width() >= LABELLED_FROM;
        Rect back = new Rect(foot.x(), foot.y(), labelled ? BACK_WIDTH : NARROW_BACK, foot.height());
        buttons.put(BACK, back);
        int right = foot.right();
        for (int slot : List.of(ShopBoard.NEXT, ShopBoard.PREVIOUS)) {
            if (board.offers(slot)) {
                int width = labelled ? PAGE_BUTTON : ICON_BUTTON;
                buttons.put(slot, new Rect(right - width, foot.y(), width, foot.height()));
                right -= width + GAP;
            }
        }
        if (!paged) {
            return null;
        }
        int middle = labelled ? foot.x() + (foot.width() - PAGER) / 2 : foot.right();
        return new Rect(Math.min(middle, right - PAGER), foot.y() + (foot.height() - FlatButton.HEIGHT) / 2, PAGER, FlatButton.HEIGHT);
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

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
        }

        void draw() {
            title();
            if (board.started()) {
                places();
            }
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                boolean hovered = cell.slot() == pointed;
                if (tiles.get(cell.slot()) instanceof Tile tile) {
                    tile(tile, box, hovered);
                } else {
                    button(cell.slot(), box, hovered);
                }
            }
        }

        private void title() {
            int size = head.height();
            ShopArt.item(g, font, new ItemStack(Items.BARREL), head.x(), head.y(), (float) size / ICON, 0, 0);
            int left = head.x() + size + (head.width() >= LABELLED_FROM ? PADDING : GAP);
            ShopArt.text(g, font, fit(board.name(), (int) (nameRoom / nameScale)), left,
                    head.y() + Math.round((size - (GLYPH - 1) * nameScale) / 2), nameScale, UiPalette.TEXT);
        }

        private void places() {
            String count = board.used() + " of " + board.places() + " places";
            String label = ShopArt.fitting(font, List.of(count + " used", count, board.used() + "/" + board.places() + " places"),
                    placesLine.width());
            text(label, placesLine.x(), placesLine.y(), UiPalette.MUTED);
            int left = placesLine.x() + (label.isEmpty() ? 0 : font.width(label) + GLYPH);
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
            int color = hovered ? UiPalette.CYAN : UiPalette.MUTED;
            if (slot == ShopBoard.RENAME) {
                icon(Icon.PEN, box.right() - GAP - Icon.PEN.width(), box, color);
                return;
            }
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered ? UiPalette.CYAN : 0);
            switch (slot) {
                case BACK -> labelled(Icon.BACK, "Back", box, color, UiPalette.TEXT);
                case ShopBoard.PREVIOUS -> labelled(Icon.LEFT, "Earlier places", box, color, UiPalette.TEXT);
                case ShopBoard.NEXT -> labelled(Icon.RIGHT, "More places", box, color, UiPalette.TEXT);
                default -> labelled(HEAD.get(slot).icon(), HEAD.get(slot).label(), box, color, hovered ? UiPalette.TEXT : UiPalette.MUTED);
            }
        }

        private void labelled(Icon icon, String label, Rect box, int iconColor, int color) {
            String shown = ShopArt.fitting(font, List.of(label), box.width() - icon.width() - 3 * GAP);
            int width = icon.width() + (shown.isEmpty() ? 0 : GAP + font.width(shown));
            int left = box.x() + (box.width() - width) / 2;
            icon(icon, left, box, iconColor);
            text(shown, left + icon.width() + GAP, box.y() + (box.height() - GLYPH + 1) / 2, color);
        }

        private void icon(Icon icon, int left, Rect box, int color) {
            ShopArt.icon(g, icon, left, box.y() + (box.height() - icon.height()) / 2, 1, color);
        }

        private void tile(Tile tile, Rect box, boolean hovered) {
            switch (tile.kind()) {
                case LISTING -> {
                    boolean out = tile.facts() != null && tile.facts().level() == Level.OUT;
                    int fill = hovered ? UiPalette.HOVER : UiPalette.RAISED;
                    ShopArt.panel(g, box, fill, hovered ? UiPalette.CYAN : out ? UiPalette.RED : 0);
                    if (grid.full()) {
                        full(tile, box, out, fill);
                    } else {
                        compact(tile, box, out, fill);
                    }
                    if (tile.facts() != null && tile.facts().featured()) {
                        over(() -> ShopArt.icon(g, Icon.STAR, box.right() - GAP - Icon.STAR.width(), box.y() + GAP, 1, UiPalette.GOLD));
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
            count(tile, box.right() - 14, icon.bottom(), 1.5F, box.width() / 2, false);
            List<String> lines = wrap(tile.name(), box.width() - 2 * GAP, 1 + loose);
            for (int i = 0; i < lines.size(); i++) {
                centered(lines.get(i), box, name - (lines.size() - 1 - i) * LINE, UiPalette.TEXT);
            }
            ShopFacts facts = tile.facts();
            if (facts == null) {
                return;
            }
            pill(facts.terms().price(), box, box.bottom() - 41 - 6 * loose);
            stockBar(facts, new Rect(box.x() + LINE, box.bottom() - 22 - 3 * loose, box.width() - 2 * LINE, 4));
            Fitted status = fitted(status(facts), box.width() - 2 * GAP);
            status.draw(box.x() + (box.width() - status.width()) / 2, box.bottom() - 14 - 2 * loose, statusColor(facts));
        }

        private void compact(Tile tile, Rect box, boolean out, int fill) {
            int size = ICON * (box.width() >= 150 && box.height() >= 72 ? 3 : 2);
            // Every card keeps room for the second line of a name, so the bars of a row line up.
            int most = box.height() >= COMPACT_TEXT + LINE + COMPACT_BAR + 2 * PADDING ? 2 : 1;
            int content = Math.max(size, COMPACT_TEXT + (most - 1) * LINE);
            int top = box.y() + (box.height() - content - COMPACT_BAR) / 2;
            Rect icon = new Rect(box.x() + PADDING, top + (content - size) / 2, size, size);
            picture(tile, icon, box, out, fill);
            // Higher than the text beside it, or the two read as one line.
            count(tile, icon.right() - 1, icon.bottom() - 3, 1, size - GAP, true);

            int left = icon.right() + GLYPH;
            int room = box.right() - GAP - left;
            boolean star = tile.facts() != null && tile.facts().featured() && top < box.y() + GAP + Icon.STAR.height();
            Name name = name(tile.name(), room - (star ? Icon.STAR.width() : 0), most);
            int y = top + (content - COMPACT_TEXT + LINE - name.height()) / 2;
            name.draw(left, y);
            y += name.height();
            ShopFacts facts = tile.facts();
            if (facts == null) {
                return;
            }
            y += 3;
            ShopArt.icon(g, Icon.COIN, left, y, 1, UiPalette.GOLD);
            int amount = left + Icon.COIN.width() + 3;
            fitted(List.of(Money.of(facts.terms().price()).amount()), left + room - amount).draw(amount, y, UiPalette.GOLD);
            fitted(status(facts), room).draw(left, y + 13, statusColor(facts));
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

        /** The lines of a name, all at one size. */
        private record Name(Painter painter, List<String> lines, float scale) {
            int height() {
                return Math.max(LINE, lines.size() * pitch());
            }

            void draw(int left, int top) {
                int y = top + (height() - lines.size() * pitch()) / 2;
                for (String line : lines) {
                    ShopArt.text(painter.g, painter.font, line, left, y, scale, UiPalette.TEXT);
                    y += pitch();
                }
            }

            private int pitch() {
                return scale < 1 ? SMALL_LINE : LINE;
            }
        }

        // A smaller name comes before a broken word or a cut one, and has room for one line more.
        private Name name(String value, int room, int most) {
            boolean whole = Stream.of(value.split(" ")).allMatch(word -> font.width(word) <= room)
                    && font.getSplitter().splitLines(value, Math.max(1, room), Style.EMPTY).size() <= most;
            return whole ? new Name(this, wrap(value, room, most), 1) : new Name(this, wrap(value, (int) (room / SMALL), most + 1), SMALL);
        }

        private void count(Tile tile, int right, int bottom, float scale, int room, boolean backed) {
            if (tile.facts() == null || tile.facts().terms().bundleSize() == 1) {
                return;
            }
            String count = "x" + tile.facts().terms().bundleSize();
            float fitting = scale(count, room, scale, 1, 0.75F, 0.5F);
            int width = Math.round(font.width(count) * fitting);
            int top = bottom - Math.round(GLYPH * fitting);
            over(() -> {
                if (backed) {
                    ShopArt.panel(g, new Rect(right - width - 2, top - 2, width + 3, bottom - top + 3),
                            MenuPainter.alpha(UiPalette.BACKDROP, COUNT_BACKING), 0);
                }
                ShopArt.text(g, font, count, right - width, top, fitting, UiPalette.TEXT);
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
            ShopArt.panel(g, box, hovered ? SELL_HOVER : SELL_FILL, UiPalette.CYAN);
            int scale = box.height() >= 100 ? 4 : box.height() >= 72 ? 3 : 2;
            int size = Icon.PLUS.width() * scale;
            String free = freePlaces();
            int gap = scale == 4 ? 14 : scale == 3 ? 9 : GAP;
            int y = box.y() + (box.height() - size - gap - GLYPH - (free.isEmpty() ? 0 : LINE + scale / 2)) / 2;
            ShopArt.icon(g, Icon.PLUS, box.x() + (box.width() - size) / 2, y, scale, UiPalette.CYAN);
            y += size + gap;
            centered("Sell an item", box, y, UiPalette.TEXT);
            centered(free, box, y + LINE + scale / 2, UiPalette.MUTED);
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
            int fill = !open ? UiPalette.RAISED : hovered ? SELL_HOVER : SELL_FILL;
            ShopArt.panel(g, box, fill, open ? UiPalette.CYAN : 0);
            int size = ICON * (box.height() >= 130 ? 4 : box.height() >= 100 ? 3 : 2);
            int scale = Math.max(1, (int) ShopArt.scaleFor(font, tile.name(), box.width() - 2 * PADDING, 2, 1));
            String hint = open ? ShopArt.fitting(font, List.of("Sell your items to other players", "Sell to other players"),
                    box.width() - 2 * PADDING) : "";
            int y = box.y() + (box.height() - size - PADDING - GLYPH * scale - (hint.isEmpty() ? 0 : PADDING + GLYPH)) / 2;
            int middle = box.x() + box.width() / 2;
            if (open) {
                ShopArt.glow(g, middle, y + size / 2, Math.min(size * 5 / 8, y + size / 2 - box.y() - 1), UiPalette.CYAN);
            }
            ShopArt.item(g, font, new ItemStack(Items.BARREL), middle - size / 2, y, (float) size / ICON, open ? 0 : SOLD_OUT_SHADE, fill);
            y += size + PADDING;
            ShopArt.text(g, font, tile.name(), middle - font.width(tile.name()) * scale / 2, y, scale, open ? UiPalette.TEXT : UiPalette.MUTED);
            centered(hint, box, y + GLYPH * scale + PADDING, UiPalette.MUTED);
        }

        private void pill(String price, Rect box, int top) {
            int extra = Icon.COIN.width() + 3 * GAP + 2;
            Fitted amount = fitted(List.of(Money.of(price).amount()), box.width() - 2 * GAP - extra);
            int width = amount.width() + extra;
            Rect pill = new Rect(box.x() + (box.width() - width) / 2, top, width, 15);
            ShopArt.panel(g, pill, UiPalette.BACKDROP, 0);
            icon(Icon.COIN, pill.x() + GAP, pill, UiPalette.GOLD);
            amount.draw(pill.x() + GAP + Icon.COIN.width() + 3, top + GAP, UiPalette.GOLD);
        }

        /** A text that is made smaller before a number in it is lost. */
        private record Fitted(Painter painter, String text, float scale) {
            int width() {
                return Math.round(painter.font.width(text) * scale);
            }

            void draw(int left, int top, int color) {
                if (!text.isEmpty()) {
                    ShopArt.text(painter.g, painter.font, text, left, top + Math.round(GLYPH * (1 - scale) / 2), scale, color);
                }
            }
        }

        private Fitted fitted(List<String> longestFirst, int room) {
            String whole = ShopArt.fitting(font, longestFirst, room);
            String text = whole.isEmpty() && !longestFirst.isEmpty() ? longestFirst.getLast() : whole;
            return new Fitted(this, text, scale(text, room, 1, 0.75F, 0.5F));
        }

        // Below the last step a text shrinks to exactly its room.
        private float scale(String value, int room, float... largestFirst) {
            float fitting = ShopArt.scaleFor(font, value, room, largestFirst);
            return fitting > 0 ? fitting : (float) Math.max(1, room) / font.width(value);
        }

        private void over(Runnable drawing) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEMS);
            drawing.run();
            g.pose().popPose();
        }

        private void centered(String value, Rect box, int top, int color) {
            String shown = fit(value, box.width() - 2 * GAP);
            text(shown, box.x() + (box.width() - font.width(shown)) / 2, top, color);
        }

        private void text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, top, 1, color);
            }
        }

        private String fit(String value, int room) {
            if (font.width(value) <= room) {
                return value;
            }
            int start = room - font.width(ELLIPSIS);
            return start < 0 ? "" : font.plainSubstrByWidth(value, start).stripTrailing() + ELLIPSIS;
        }

        private List<String> wrap(String value, int room, int most) {
            List<String> lines = font.getSplitter().splitLines(value, Math.max(1, room), Style.EMPTY).stream().map(FormattedText::getString).toList();
            if (lines.size() <= most) {
                return lines;
            }
            List<String> shown = new ArrayList<>(lines.subList(0, most - 1));
            shown.add(fit(String.join(" ", lines.subList(most - 1, lines.size())), room));
            return shown;
        }
    }
}
