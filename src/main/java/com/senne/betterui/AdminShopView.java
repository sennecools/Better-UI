package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopFacts.Level;
import com.senne.betterui.ShopFacts.Money;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** "Admin shop": the stall of the server with a card for every listing, after one bright tile that adds a new one. */
final class AdminShopView implements MenuView {
    static final String TITLE = "Admin shop";

    private static final int NONE = -1;
    private static final int PLACES = 45;
    private static final int PREVIOUS_PAGE = 45;
    private static final int ADD = 47;
    private static final int BACK = 49;
    private static final int AS_BUYER = 51;
    private static final int NEXT_PAGE = 53;
    private static final Map<Integer, String> CONTROLS = Map.of(PREVIOUS_PAGE, "Previous page", ADD, "Add listing", BACK, "Back",
            AS_BUYER, "View as customer", NEXT_PAGE, "Next page");
    private static final List<Integer> ALWAYS = List.of(ADD, BACK, AS_BUYER);

    private static final int WIDE_FROM = 500;
    private static final int LARGE_FROM = 320;
    private static final int MEDIUM_FROM = 200;
    private static final int GAP = 4;
    private static final int WIDE_GAP = 7;
    private static final int PADDING = 6;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int OVER_ITEM_Z = 200;

    private static final int MAX_COLUMNS = 6;
    private static final int FULL_WIDTH = 96;
    private static final int FULL_HEIGHT = 98;
    private static final int MAX_FULL_HEIGHT = 140;
    private static final int COMPACT_WIDTH = 116;
    private static final int COMPACT_HEIGHT = 56;
    private static final int MAX_COMPACT_HEIGHT = 80;
    private static final int FULL_TEXT = 63;
    private static final int PILL = 14;
    private static final int LINE = 13;

    private static final int BACK_WIDTH = 70;
    private static final int SMALL_BACK = 40;
    private static final int PAGE_BUTTON = 62;
    private static final int SMALL_PAGE_BUTTON = 20;
    private static final int PAGER = 90;
    private static final int STRIPE = 20;
    private static final int BOARD = 8;
    private static final int SEAM = 32;
    private static final float SMALL = 0.75F;
    private static final float SOLD_OUT_SHADE = 0.65F;
    private static final String ELLIPSIS = "...";

    private static final int WALL = 0xFF211912;
    private static final int WALL_LINE = 0xFF17110C;
    private static final int CLOTH = 0xFF792AAC;
    private static final int WHITE_CLOTH = 0xFFE9ECEC;
    private static final int CLOTH_LIGHT = 0x3CFFFFFF;
    private static final int CLOTH_SHADE = 0x2D000000;
    private static final int ADD_FILL = 0xFF16303F;
    private static final int ADD_HOVER = 0xFF1D4155;
    private static final int COUNT_BACKING = 0xD0;
    private static final List<Rect> LOCK = List.of(new Rect(1, 0, 3, 1), new Rect(0, 1, 1, 2), new Rect(4, 1, 1, 2), new Rect(0, 3, 5, 1),
            new Rect(0, 4, 2, 2), new Rect(3, 4, 2, 2), new Rect(0, 6, 5, 1));
    private static final int LOCK_WIDTH = 5;
    private static final int LOCK_HEIGHT = 7;

    /** One listing with its texts ready to draw, the longest form first. */
    record Listing(int slot, ShopFacts facts, String price, List<String> stock, List<String> buyback) {
        private static final String EDIT = "Click to edit";
        private static final String BUYS_AT = "Buys at: ";
        private static final String PER_ITEM = " per item";

        @Nullable
        static Listing of(MenuEntry entry) {
            ShopFacts facts = ShopFacts.of(entry);
            if (facts == null || !facts.terms().marked() || !facts.terms().facts().getLast().equals(EDIT)) {
                return null;
            }
            String buysAt = buysAt(facts);
            return new Listing(entry.slot(), facts, Money.of(facts.terms().price()).amount(), stock(facts),
                    buysAt.isEmpty() ? List.of() : List.of("Buys at " + Money.of(buysAt).amount() + " each"));
        }

        private static String buysAt(ShopFacts facts) {
            String value = facts.terms().fact(BUYS_AT);
            return value.endsWith(PER_ITEM) ? value.substring(0, value.length() - PER_ITEM.length()) : value;
        }

        private static List<String> stock(ShopFacts facts) {
            if (facts.purchases() < 0) {
                return facts.terms().stock().isEmpty() ? List.of() : List.of(facts.terms().stock());
            }
            if (facts.level() == Level.OUT) {
                return facts.rest() > 0 ? List.of("Sold out: " + number(facts.rest()) + " left", "Sold out") : List.of("Sold out");
            }
            return List.of(number(facts.stock()) + " in stock");
        }

        private static String number(long value) {
            return String.format(Locale.ROOT, "%,d", value);
        }

        boolean out() {
            return facts.level() == Level.OUT;
        }

        long bundle() {
            return facts.terms().bundleSize();
        }

        int stockColor() {
            return facts.purchases() < 0 ? UiPalette.MUTED : ShopArt.color(facts.level());
        }

        List<String> spoken() {
            ShopTerms terms = facts.terms();
            String price = terms.price() + (bundle() == 1 ? "" : " for " + bundle() + " items, " + terms.perItem()) + " each";
            String left = stock.isEmpty() ? "" : facts.purchases() < 0 ? stock.getFirst() + " stock"
                    : out() && facts.rest() > 0 ? stock.getFirst() + ", a purchase needs " + bundle() : stock.getFirst();
            String buysAt = buysAt(facts);
            return Stream.of(facts.name(), price, left, buysAt.isEmpty() ? "" : "Buys at " + buysAt + " each", "Edit this listing")
                    .filter(line -> !line.isEmpty()).toList();
        }
    }

    /** Equal cards, page by page. Full ones have the picture above the text, compact ones beside it. */
    private record Grid(Rect room, int gap, int columns, int rows, int height, boolean full) {
        static Grid of(Rect room, int gap) {
            int fullRows = (room.height() + gap) / (FULL_HEIGHT + gap);
            boolean full = room.width() >= FULL_WIDTH && fullRows >= 2;
            int columns = Math.clamp((room.width() + gap) / ((full ? FULL_WIDTH : COMPACT_WIDTH) + gap), 1, MAX_COLUMNS);
            int rows = full ? fullRows : Math.max(1, (room.height() + gap) / (COMPACT_HEIGHT + gap));
            int height = Math.min(full ? MAX_FULL_HEIGHT : MAX_COMPACT_HEIGHT, (room.height() + gap) / rows - gap);
            return new Grid(room, gap, columns, rows, height, full);
        }

        int perPage() {
            return columns * rows;
        }

        Rect card(int index) {
            int column = index % columns;
            int left = column * (room.width() + gap) / columns;
            int right = (column + 1) * (room.width() + gap) / columns - gap;
            return new Rect(room.x() + left, room.y() + index / columns * (height + gap), right - left, height);
        }
    }

    private final ItemStack star = new ItemStack(Items.NETHER_STAR);
    private List<Listing> listings = List.of();
    private List<Cell> cells = List.of();
    private Grid grid = Grid.of(new Rect(0, 0, 0, 0), GAP);
    private Rect head = new Rect(0, 0, 0, 0);
    private Rect buyer = head;
    private Rect hint = head;
    private int awning;
    private boolean wide;
    private String count = "";

    /** Only the menu as every known server sends it; "Economy unavailable" and unknown items keep the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return ALWAYS.stream().allMatch(slot -> has(entries, slot)) && entries.stream().allMatch(entry -> entry.slot() < PLACES
                ? Listing.of(entry) != null : MenuPainter.clean(entry.name()).equals(CONTROLS.get(entry.slot())));
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        listings = entries.stream().filter(entry -> entry.slot() < PLACES).map(Listing::of).filter(Objects::nonNull).toList();
        count = count(has(entries, PREVIOUS_PAGE), has(entries, NEXT_PAGE));
        wide = area.width() >= WIDE_FROM;
        boolean medium = area.height() >= MEDIUM_FROM;
        boolean large = wide && area.height() >= LARGE_FROM;
        placeHead(area, large, medium);
        int gap = wide ? WIDE_GAP : GAP;
        int foot = large ? 26 : medium ? 20 : FlatButton.HEIGHT;
        int top = head.bottom() + (large ? WIDE_GAP : GAP);
        int bottom = area.bottom() - foot - (large ? 10 : medium ? PADDING : GAP);
        grid = Grid.of(new Rect(area.x(), top, area.width(), bottom - top), gap);

        List<Integer> tiles = new ArrayList<>(List.of(ADD));
        listings.forEach(listing -> tiles.add(listing.slot()));
        int pages = Math.ceilDiv(tiles.size(), grid.perPage());
        int current = Math.clamp(page, 0, pages - 1);
        List<Cell> placed = new ArrayList<>();
        for (int i = 0; i < grid.perPage() && current * grid.perPage() + i < tiles.size(); i++) {
            placed.add(cell(tiles.get(current * grid.perPage() + i), grid.card(i)));
        }
        placed.add(cell(AS_BUYER, buyer));
        Rect pager = placeFoot(placed, entries, new Rect(area.x(), area.bottom() - foot, area.width(), foot), current, pages);
        cells = List.copyOf(placed);
        return new MenuLayout(cells, current, pages, pager);
    }

    // The server sends one page of 45 and no total.
    private String count(boolean earlier, boolean later) {
        if (earlier) {
            return "";
        }
        return later ? "More than " + listings.size() + " listings" : listings.isEmpty() ? "No listings yet"
                : listings.size() == 1 ? "1 listing" : listings.size() + " listings";
    }

    private void placeHead(Rect area, boolean large, boolean medium) {
        int height = large ? 48 : medium ? 34 : 22;
        int button = large ? 24 : medium ? 18 : FlatButton.HEIGHT;
        int width = large ? 138 : medium ? 108 : 92;
        int inset = large ? 10 : medium ? PADDING : 2;
        awning = large ? 12 : medium ? 8 : 5;
        head = new Rect(area.x(), area.y(), area.width(), height);
        buyer = new Rect(head.right() - inset - width, head.y() + awning + (height - awning - button) / 2, width, button);
    }

    // The server turns 45 listings at once, so its buttons wait at the ends of the local pages. Their room stays free.
    @Nullable
    private Rect placeFoot(List<Cell> placed, List<MenuEntry> entries, Rect row, int page, int pages) {
        int gap = wide ? PADDING : 2;
        int button = wide ? PAGE_BUTTON : SMALL_PAGE_BUTTON;
        int right = row.right();
        if (has(entries, NEXT_PAGE)) {
            if (page == pages - 1) {
                placed.add(cell(NEXT_PAGE, new Rect(right - button, row.y(), button, row.height())));
            }
            right -= button + gap;
        }
        Rect pager = null;
        if (pages > 1) {
            pager = new Rect(right - PAGER, row.y() + (row.height() - FlatButton.HEIGHT) / 2, PAGER, FlatButton.HEIGHT);
            right -= PAGER + gap;
        }
        if (has(entries, PREVIOUS_PAGE)) {
            if (page == 0) {
                placed.add(cell(PREVIOUS_PAGE, new Rect(right - button, row.y(), button, row.height())));
            }
            right -= button + gap;
        }
        int width = wide ? BACK_WIDTH : SMALL_BACK;
        placed.add(cell(BACK, new Rect(row.x(), row.y(), width, row.height())));
        int left = row.x() + width + (wide ? 12 : GAP);
        hint = new Rect(left, row.y(), right - left, row.height());
        return pager;
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        return !shift && cells.stream().anyMatch(cell -> cell.slot() == slot) ? slot : NONE;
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
        return switch (id) {
            case ADD -> List.of("Add listing", "Sell or buy back");
            case AS_BUYER -> List.of("See this shop as a buyer");
            default -> {
                Listing listing = listing(id);
                yield listing == null ? List.of() : listing.spoken();
            }
        };
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        new Painter(g, UiFonts.select(font), stacks, pointed).draw();
    }

    @Nullable
    private Listing listing(int slot) {
        return listings.stream().filter(listing -> listing.slot() == slot).findFirst().orElse(null);
    }

    private static boolean has(List<MenuEntry> entries, int slot) {
        return entries.stream().anyMatch(entry -> entry.slot() == slot);
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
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
            stall();
            heading();
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                boolean hovered = cell.slot() == pointed;
                switch (cell.slot()) {
                    case ADD -> add(box, hovered);
                    case AS_BUYER -> button(Icon.EYE, List.of("See as buyer", "As buyer"), box, UiPalette.CYAN, hovered);
                    case BACK -> button(Icon.BACK, List.of("Back"), box, UiPalette.MUTED, hovered);
                    case PREVIOUS_PAGE -> button(Icon.LEFT, List.of("Previous", "Prev"), box, UiPalette.CYAN, hovered);
                    case NEXT_PAGE -> button(Icon.RIGHT, List.of("Next"), box, UiPalette.CYAN, hovered);
                    default -> card(Objects.requireNonNull(listing(cell.slot())), box, hovered);
                }
            }
            String text = ShopArt.fitting(font, listings.isEmpty() ? List.of("Add the first listing")
                    : List.of("Click a listing to edit it", "Click to edit"), hint.width());
            text(text, hint.x(), middle(hint), 1, UiPalette.MUTED);
        }

        @SuppressWarnings("deprecation")
        private void stall() {
            int fringe = awning >= 12 ? 3 : awning >= 8 ? 2 : 1;
            int cloth = head.y() + awning - fringe;
            // An odd number, so both ends have the color of the shop.
            int stripes = Math.max(3, head.width() / STRIPE | 1);
            // On its own every fill is a draw call.
            g.drawManaged(() -> {
                g.fill(head.x(), head.y(), head.right(), head.bottom(), WALL);
                for (int row = 0; cloth + (row + 1) * BOARD <= head.bottom(); row++) {
                    int line = cloth + (row + 1) * BOARD - 1;
                    g.fill(head.x(), line, head.right(), line + 1, WALL_LINE);
                    for (int x = head.x() + (row * 13 + 5) % SEAM; x < head.right(); x += SEAM) {
                        g.fill(x, line - BOARD + 1, x + 1, line, WALL_LINE);
                    }
                }
                for (int i = 0; i < stripes; i++) {
                    int left = head.x() + head.width() * i / stripes;
                    int right = head.x() + head.width() * (i + 1) / stripes;
                    int color = i % 2 == 0 ? CLOTH : WHITE_CLOTH;
                    g.fill(left, head.y(), right, cloth, color);
                    g.fill(left + 1, cloth, right - 1, cloth + fringe, color);
                }
                g.fill(head.x(), head.y(), head.right(), head.y() + 1, CLOTH_LIGHT);
                g.fill(head.x(), cloth - fringe, head.right(), cloth, CLOTH_SHADE);
            });
        }

        private void heading() {
            Rect wall = new Rect(head.x(), head.y() + awning, head.width(), head.height() - awning);
            float scale = wall.height() >= 34 ? 2 : wall.height() >= 24 ? 1.5F : 1;
            int size = Math.round(ICON * scale);
            int left = wall.x() + (wide ? PADDING : 2);
            int y = wall.y() + (wall.height() - size) / 2;
            ShopArt.glow(g, left + size / 2, wall.y() + wall.height() / 2, Math.min(left - wall.x() + size / 2, wall.height() / 2),
                    UiPalette.GOLD);
            ShopArt.item(g, font, star, left, y, scale, 0, 0);
            left += size + (wide ? GLYPH : GAP);

            int room = buyer.x() - GLYPH - left;
            float large = Math.max(1, ShopArt.scaleFor(font, TITLE, room, scale, 1));
            int right = left + Math.round(font.width(TITLE) * large);
            if (scale > 1) {
                int top = wall.y() + 3;
                text(TITLE, left, top, large, UiPalette.TEXT);
                String line = ShopArt.fitting(font, Stream.of("The server sells here. " + count, count).map(String::strip).toList(), room);
                text(line, left, wall.bottom() - GLYPH - (scale >= 2 ? 5 : 1), 1, UiPalette.MUTED);
                right = Math.max(right, left + font.width(line));
            } else {
                text(TITLE, left, middle(wall), 1, UiPalette.TEXT);
                String line = ShopArt.fitting(font, List.of(count), buyer.x() - GLYPH - right - GLYPH);
                text(line, right + GLYPH, middle(wall), 1, UiPalette.MUTED);
                right += line.isEmpty() ? 0 : GLYPH + font.width(line);
            }
            admins(right + 2 * GLYPH, wall);
        }

        @SuppressWarnings("deprecation")
        private void admins(int from, Rect wall) {
            String label = "Admins only";
            int left = buyer.x() - 2 * GLYPH - font.width(label) - LOCK_WIDTH - GAP;
            if (left < from) {
                return;
            }
            int top = wall.y() + (wall.height() - LOCK_HEIGHT) / 2;
            g.drawManaged(() -> LOCK.forEach(part ->
                    g.fill(left + part.x(), top + part.y(), left + part.right(), top + part.bottom(), UiPalette.GOLD)));
            text(label, left + LOCK_WIDTH + GAP, top, 1, UiPalette.GOLD);
        }

        private void add(Rect box, boolean hovered) {
            ShopArt.panel(g, box, hovered ? ADD_HOVER : ADD_FILL, UiPalette.CYAN);
            int scale = grid.full() ? 4 : 2;
            int size = Icon.PLUS.width() * scale;
            int gap = grid.full() ? LINE : GAP;
            int pitch = grid.full() ? LINE : GLYPH + 2;
            int y = box.y() + (box.height() - size - gap - pitch - GLYPH) / 2;
            ShopArt.icon(g, Icon.PLUS, box.x() + (box.width() - size) / 2, y, scale, UiPalette.CYAN);
            centered(List.of("Add listing"), box, y + size + gap, UiPalette.TEXT);
            centered(List.of("Sell or buy back"), box, y + size + gap + pitch, UiPalette.MUTED);
        }

        private void card(Listing listing, Rect box, boolean hovered) {
            int fill = hovered ? UiPalette.HOVER : UiPalette.RAISED;
            ShopArt.panel(g, box, fill, hovered ? UiPalette.CYAN : listing.out() ? UiPalette.RED : 0);
            if (grid.full()) {
                full(listing, box, fill);
                if (hovered) {
                    over(() -> ShopArt.icon(g, Icon.PEN, box.right() - PADDING - Icon.PEN.width(), box.y() + PADDING, 1, UiPalette.CYAN));
                }
            } else {
                compact(listing, box, fill);
            }
        }

        private void full(Listing listing, Rect box, int fill) {
            int name = box.bottom() - FULL_TEXT;
            int stage = name - box.y();
            float scale = stage >= 52 ? 3 : stage >= 36 ? 2 : 1.5F;
            int size = Math.round(ICON * scale);
            picture(listing, new Rect(box.x() + (box.width() - size) / 2, box.y() + (stage - size) / 2, size, size), scale, box, fill);
            count(listing, box.right() - WIDE_GAP, name - GLYPH, box.width() / 2, false);

            String shown = name(listing, box.width() - 2 * GAP);
            float small = nameScale(listing, box.width() - 2 * GAP);
            text(shown, box.x() + (box.width() - Math.round(font.width(shown) * small)) / 2, name, small, nameColor(listing));

            int extra = Icon.COIN.width() + 3 * GAP;
            float amount = fit(listing.price(), box.width() - 2 * GAP - extra);
            int width = Math.round(font.width(listing.price()) * amount) + extra;
            Rect pill = new Rect(box.x() + (box.width() - width) / 2, name + 11, width, PILL);
            ShopArt.panel(g, pill, UiPalette.BACKDROP, 0);
            ShopArt.icon(g, Icon.COIN, pill.x() + GAP, pill.y() + 3, 1, UiPalette.GOLD);
            text(listing.price(), pill.x() + GAP + Icon.COIN.width() + 3, pill.y() + 3, amount, UiPalette.GOLD);

            boolean two = !listing.buyback().isEmpty();
            centered(listing.stock(), box, name + (two ? 31 : 37), listing.stockColor());
            centered(listing.buyback(), box, name + 31 + LINE, UiPalette.MUTED);
        }

        private void compact(Listing listing, Rect box, int fill) {
            int scale = box.height() >= 2 * ICON + 2 * GAP ? 2 : 1;
            int size = ICON * scale;
            Rect icon = new Rect(box.x() + PADDING, box.y() + (box.height() - size) / 2, size, size);
            picture(listing, icon, scale, box, fill);
            count(listing, icon.right() + 1, icon.bottom(), size, true);

            int left = icon.right() + PADDING;
            int room = box.right() - GAP - left;
            int lines = listing.buyback().isEmpty() ? 3 : 4;
            int pitch = Math.clamp((box.height() - 2 * GAP) / lines, GLYPH, LINE);
            int y = box.y() + (box.height() - (lines - 1) * pitch - GLYPH) / 2;
            text(name(listing, room), left, y, nameScale(listing, room), nameColor(listing));
            y += pitch;
            int amount = left + Icon.COIN.width() + 3;
            ShopArt.icon(g, Icon.COIN, left, y, 1, UiPalette.GOLD);
            line(List.of(listing.price()), amount, y, box.right() - GAP - amount, UiPalette.GOLD);
            line(listing.stock(), left, y + pitch, room, listing.stockColor());
            line(listing.buyback(), left, y + 2 * pitch, room, UiPalette.MUTED);
        }

        private void picture(Listing listing, Rect icon, float scale, Rect box, int fill) {
            int x = icon.x() + icon.width() / 2;
            int y = icon.y() + icon.height() / 2;
            int reach = Math.min(Math.min(x - box.x(), box.right() - x), Math.min(y - box.y(), box.bottom() - y)) - 1;
            if (!listing.out()) {
                ShopArt.glow(g, x, y, Math.clamp(reach, 0, icon.width() * 5 / 8), UiPalette.CYAN);
            }
            ShopArt.item(g, font, stacks.apply(listing.slot()), icon.x(), icon.y(), scale, listing.out() ? SOLD_OUT_SHADE : 0, fill);
        }

        private void count(Listing listing, int right, int bottom, int room, boolean backed) {
            if (listing.bundle() == 1) {
                return;
            }
            String value = "x" + listing.bundle();
            float scale = fit(value, room);
            int width = Math.round(font.width(value) * scale);
            int top = bottom - Math.round(GLYPH * scale);
            over(() -> {
                if (backed) {
                    ShopArt.panel(g, new Rect(right - width - 2, top - 1, width + 3, bottom - top + 2),
                            MenuPainter.alpha(UiPalette.BACKDROP, COUNT_BACKING), 0);
                }
                ShopArt.text(g, font, value, right - width, top, scale, listing.out() ? UiPalette.DISABLED : UiPalette.TEXT);
            });
        }

        private void button(Icon icon, List<String> labels, Rect box, int color, boolean hovered) {
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered ? UiPalette.CYAN : 0);
            String label = ShopArt.fitting(font, labels, box.width() - icon.width() - 3 * GAP);
            int width = icon.width() + (label.isEmpty() ? 0 : GAP + font.width(label));
            int left = box.x() + (box.width() - width) / 2;
            ShopArt.icon(g, icon, left, box.y() + (box.height() - icon.height()) / 2, 1, color);
            text(label, left + icon.width() + GAP, middle(box), 1, UiPalette.TEXT);
        }

        private int nameColor(Listing listing) {
            return listing.out() ? UiPalette.MUTED : UiPalette.TEXT;
        }

        private float nameScale(Listing listing, int room) {
            return font.width(listing.facts().name()) <= room ? 1 : SMALL;
        }

        private String name(Listing listing, int room) {
            String value = listing.facts().name();
            int space = (int) (room / nameScale(listing, room));
            if (font.width(value) <= space) {
                return value;
            }
            int start = space - font.width(ELLIPSIS);
            return start < 0 ? "" : font.plainSubstrByWidth(value, start).stripTrailing() + ELLIPSIS;
        }

        // A text with a number gets smaller and is never cut.
        private float fit(String value, int room) {
            float scale = ShopArt.scaleFor(font, value, room, 1, SMALL, 0.5F);
            return scale > 0 ? scale : (float) Math.max(1, room) / font.width(value);
        }

        private String longest(List<String> longestFirst, int room) {
            String whole = ShopArt.fitting(font, longestFirst, room);
            return whole.isEmpty() && !longestFirst.isEmpty() ? longestFirst.getLast() : whole;
        }

        private void line(List<String> longestFirst, int left, int top, int room, int color) {
            String value = longest(longestFirst, room);
            text(value, left, top, fit(value, room), color);
        }

        private void centered(List<String> longestFirst, Rect box, int top, int color) {
            int room = box.width() - 2 * GAP;
            String value = longest(longestFirst, room);
            float scale = fit(value, room);
            text(value, box.x() + (box.width() - Math.round(font.width(value) * scale)) / 2, top, scale, color);
        }

        // A smaller text stays in the middle of its line.
        private void text(String value, int left, int top, float scale, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, scale < 1 ? top + Math.round(GLYPH * (1 - scale) / 2) : top, scale, color);
            }
        }

        private void over(Runnable drawing) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            drawing.run();
            g.pose().popPose();
        }

        private static int middle(Rect box) {
            return box.y() + (box.height() - GLYPH + 1) / 2;
        }
    }
}
