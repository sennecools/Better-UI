package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopFacts.Level;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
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

    private static final int PADDING = 6;
    private static final int GLYPH = Type.BODY.height();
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

    private static final float SOLD_OUT_SHADE = 0.65F;
    private static final int COUNT_BACKING = 0xD0;

    /** One listing with its texts ready to draw, the longest form first. */
    record Listing(int slot, ShopFacts facts, List<String> stock, List<String> buyback) {
        private static final String EDIT = "Click to edit";
        private static final String BUYS_AT = "Buys at: ";
        private static final String PER_ITEM = " per item";

        @Nullable
        static Listing of(MenuEntry entry) {
            ShopFacts facts = ShopFacts.of(entry);
            if (facts == null || !facts.terms().marked() || !facts.terms().facts().getLast().equals(EDIT)) {
                return null;
            }
            return new Listing(entry.slot(), facts, stock(facts), buyback(buysAt(facts)));
        }

        private static List<String> buyback(String price) {
            if (price.isEmpty()) {
                return List.of();
            }
            return Stream.concat(ShopView.forms(price).stream().flatMap(value -> Stream.of("Buys at " + value + " each", "Buys " + value + " each")),
                    Stream.of("Buys " + Money.of(price).amount())).toList();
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
            return List.of(number(facts.stock()) + " in stock", number(facts.stock()) + " left");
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
    private List<Integer> controls = List.of();
    private PageFrame frame = PageFrame.of(new Rect(0, 0, 0, 0));
    private Grid grid = Grid.of(frame.body(), 0);
    private Rect buyer = frame.title();
    private Rect hint = buyer;
    private String count = "";

    /** Only the menu as every known server sends it; "Economy unavailable" and unknown items keep the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return entries.stream().map(MenuEntry::slot).toList().containsAll(ALWAYS) && entries.stream().allMatch(entry -> entry.slot() < PLACES
                ? Listing.of(entry) != null : MenuPainter.clean(entry.name()).equals(CONTROLS.get(entry.slot())));
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        listings = entries.stream().filter(entry -> entry.slot() < PLACES).map(Listing::of).filter(Objects::nonNull).toList();
        controls = entries.stream().map(MenuEntry::slot).filter(slot -> slot >= PLACES).toList();
        count = count(serverPage(false) != NONE, serverPage(true) != NONE);
        frame = PageFrame.of(area);
        Rect title = frame.title();
        Ui.Button size = frame.size() == PageFrame.Size.LARGE ? Ui.Button.NORMAL : Ui.Button.SMALL;
        int width = Math.min(title.width() / 2, size.width(UiFonts.select(Minecraft.getInstance().font), Icon.EYE, "See as buyer"));
        buyer = new Rect(title.right() - width, title.y(), width, size.height);
        int gap = frame.size().gap;
        int top = title.bottom() + gap;
        grid = Grid.of(new Rect(area.x(), top, area.width(), frame.body().bottom() - top), gap);

        List<Integer> tiles = new ArrayList<>(List.of(ADD));
        listings.forEach(listing -> tiles.add(listing.slot()));
        int pages = Math.ceilDiv(tiles.size(), grid.perPage());
        int current = Math.clamp(page, 0, pages - 1);
        List<Cell> placed = new ArrayList<>();
        for (int i = 0; i < grid.perPage() && current * grid.perPage() + i < tiles.size(); i++) {
            placed.add(cell(tiles.get(current * grid.perPage() + i), grid.card(i)));
        }
        placed.add(cell(AS_BUYER, buyer));
        placed.add(cell(BACK, frame.back()));
        Rect pager = pages > 1 || serverPage(false) != NONE || serverPage(true) != NONE ? frame.pager() : null;
        Rect foot = frame.foot();
        int left = frame.back().right() + Ui.WIDE;
        hint = new Rect(left, foot.y(), (pager == null ? foot.right() : pager.x() - gap) - left, foot.height());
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

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        boolean offered = slot == serverPage(false) || slot == serverPage(true) || cells.stream().anyMatch(cell -> cell.slot() == slot);
        return !shift && offered ? slot : NONE;
    }

    @Override
    public int serverPage(boolean next) {
        int slot = next ? NEXT_PAGE : PREVIOUS_PAGE;
        return controls.contains(slot) ? slot : NONE;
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
        Listing listing = listing(id);
        return listing == null ? null
                : OfferTooltip.sale(id, listing.facts().name(), listing.facts().terms(), "", "", "to edit this listing");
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
            heading();
            int shown = 0;
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                boolean hovered = cell.slot() == pointed;
                switch (cell.slot()) {
                    case AS_BUYER -> Ui.button(g, font, box, Icon.EYE, List.of("See as buyer", "As buyer"), ShopArt.Look.QUIET, hovered);
                    case BACK -> Ui.back(g, font, box, hovered);
                    default -> {
                        try (Motion.Scope moving = Motion.card(g, box, shown++, hovered)) {
                            if (cell.slot() == ADD) {
                                add(box, hovered);
                            } else {
                                card(Objects.requireNonNull(listing(cell.slot())), box, hovered);
                            }
                        }
                    }
                }
            }
            String text = Ui.fitting(font, listings.isEmpty() ? List.of("Add the first listing")
                    : List.of("Click a listing to edit it", "Click to edit"), hint.width());
            Ui.text(g, font, text, hint, Type.BODY, Align.LEFT, UiPalette.MUTED);
        }

        private void heading() {
            Rect row = frame.title();
            ShopArt.item(g, font, star, row.x(), row.y() + (row.height() - ICON) / 2, 1, 0, 0);
            int left = row.x() + ICON + Ui.SMALL;
            int end = buyer.x() - Ui.NORMAL;
            Ui.text(g, font, TITLE, new Rect(left, row.y(), end - left, row.height()), Type.TITLE, Align.LEFT, UiPalette.TEXT);
            left += Math.round(font.width(TITLE) * Math.max(1, Type.TITLE.in(font, TITLE, end - left))) + Ui.NORMAL;
            String shown = Ui.fitting(font, List.of(count), end - left);
            Ui.text(g, font, shown, new Rect(left, row.y(), end - left, row.height()), Type.BODY, Align.LEFT, UiPalette.MUTED);
            left += font.width(shown) + Ui.NORMAL + Icon.LOCK.width() + Ui.SMALL;
            String only = Ui.fitting(font, List.of("Admins only"), end - left);
            if (!only.isEmpty()) {
                Ui.text(g, font, only, new Rect(left, row.y(), end - left, row.height()), Type.BODY, Align.RIGHT, UiPalette.GOLD);
                ShopArt.icon(g, Icon.LOCK, end - font.width(only) - Ui.SMALL - Icon.LOCK.width(),
                        row.y() + (row.height() - Icon.LOCK.height()) / 2, 1, UiPalette.GOLD);
            }
        }

        private void add(Rect box, boolean hovered) {
            ShopView.adder(g, box, hovered);
            int scale = grid.full() ? 4 : 2;
            int size = Icon.PLUS.width() * scale;
            int gap = grid.full() ? LINE : Ui.SMALL;
            int pitch = grid.full() ? LINE : GLYPH + 2;
            int y = box.y() + (box.height() - size - gap - pitch - GLYPH) / 2;
            ShopArt.icon(g, Icon.PLUS, box.x() + (box.width() - size) / 2, y, scale, UiPalette.CYAN);
            line(List.of("Add listing"), box, y + size + gap, UiPalette.TEXT);
            line(List.of("Sell or buy back"), box, y + size + gap + pitch, UiPalette.MUTED);
        }

        private void card(Listing listing, Rect box, boolean hovered) {
            int fill = hovered && !listing.out() ? UiPalette.HOVER : UiPalette.RAISED;
            Ui.card(g, box, listing.out() ? Ui.State.STOPPED : Ui.State.PLAIN, hovered);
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
            count(listing, box.right() - PADDING, name - GLYPH, box.width() / 2, false);

            line(List.of(Ui.fit(font, listing.facts().name(), box.width() - 2 * Ui.SMALL)), box, name, nameColor(listing));
            ShopView.pill(g, font, listing.facts().terms().price(),
                    new Rect(box.x() + Ui.TIGHT, name + 11, box.width() - 2 * Ui.TIGHT, PILL), UiPalette.GOLD);
            boolean two = !listing.buyback().isEmpty();
            line(listing.stock(), box, name + (two ? 31 : 37), listing.stockColor());
            line(listing.buyback(), box, name + 31 + LINE, UiPalette.MUTED);
        }

        private void compact(Listing listing, Rect box, int fill) {
            int scale = box.height() >= 2 * ICON + 2 * Ui.SMALL ? 2 : 1;
            int size = ICON * scale;
            Rect icon = new Rect(box.x() + PADDING, box.y() + (box.height() - size) / 2, size, size);
            picture(listing, icon, scale, box, fill);
            count(listing, icon.right() + 1, icon.bottom(), size, true);

            int left = icon.right() + PADDING;
            int room = box.right() - Ui.SMALL - left;
            int lines = listing.buyback().isEmpty() ? 3 : 4;
            int pitch = Math.clamp((box.height() - 2 * Ui.SMALL) / lines, GLYPH, LINE);
            int y = box.y() + (box.height() - (lines - 1) * pitch - GLYPH) / 2;
            Rect row = new Rect(left, y, room, GLYPH);
            Ui.text(g, font, listing.facts().name(), row, Type.BODY, Align.LEFT, nameColor(listing));
            ShopView.cost(g, font, listing.facts().terms().price(), below(row, pitch), Type.BODY, Align.LEFT, UiPalette.GOLD);
            Ui.number(g, font, listing.stock(), below(row, 2 * pitch), Type.BODY, Align.LEFT, listing.stockColor());
            Ui.number(g, font, listing.buyback(), below(row, 3 * pitch), Type.BODY, Align.LEFT, UiPalette.MUTED);
        }

        private static Rect below(Rect row, int by) {
            return new Rect(row.x(), row.y() + by, row.width(), row.height());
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
            int width = font.width(value);
            if (width > room) {
                return;
            }
            int top = bottom - GLYPH;
            over(() -> {
                if (backed) {
                    ShopArt.panel(g, new Rect(right - width - 2, top - 1, width + 3, GLYPH + 2),
                            MenuPainter.alpha(UiPalette.BACKDROP, COUNT_BACKING), 0);
                }
                Ui.text(g, font, value, new Rect(right - width, top, width, GLYPH), Type.BODY, Align.LEFT,
                        listing.out() ? UiPalette.DISABLED : UiPalette.TEXT);
            });
        }

        private int nameColor(Listing listing) {
            return listing.out() ? UiPalette.MUTED : UiPalette.TEXT;
        }

        private void line(List<String> longestFirst, Rect box, int top, int color) {
            Ui.number(g, font, longestFirst, new Rect(box.x() + Ui.TIGHT, top, box.width() - 2 * Ui.TIGHT, GLYPH), Type.BODY, Align.CENTER, color);
        }

        private void over(Runnable drawing) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            drawing.run();
            g.pose().popPose();
        }
    }
}
