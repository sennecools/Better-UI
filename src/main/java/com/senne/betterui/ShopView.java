package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The marketplace and player shops: a rail of controls, a grid of listings and the selected listing with its Buy button. */
final class ShopView implements MenuView {
    static final int ACTION = FIRST_VIRTUAL;
    static final int MAX_COLUMNS = 6;
    static final int MAX_ROWS = 6;

    private static final int NONE = -1;
    private static final int CATEGORIES = 37;
    private static final int SORT = 38;
    private static final int SEARCH = 39;
    private static final int PREVIOUS_PAGE = 45;
    private static final int BALANCE = 49;
    private static final int NEXT_PAGE = 53;
    private static final List<Integer> BROWSE = List.of(CATEGORIES, 36, 40, 41, 44, 43);
    private static final List<Integer> TRADE = List.of(42, 47, 51);
    private static final List<Integer> FOOT = List.of(BALANCE, 46);

    private static final int FULL_WIDTH = 660;
    private static final int RAIL = 120;
    private static final int MIN_RAIL = 80;
    private static final int DETAIL = 190;
    private static final int MIN_DETAIL = 100;
    private static final int NARROW = 500;
    // Below this the grid column alone is too narrow for the search field, the sort button or the pager.
    private static final int TIGHT = 360;
    private static final int TIGHT_RAIL = 72;
    private static final int TIGHT_DETAIL = 76;
    private static final int SHORT = 200;
    private static final int GAP = 4;
    private static final int COLUMN_GAP = 10;
    private static final int RAIL_PITCH = 22;
    private static final int RAIL_SPACING = 2;
    private static final int MIN_SORT = 64;
    private static final int MAX_SORT = 118;
    private static final int PAGE_BUTTON = 56;
    private static final int PAGER_ROOM = 92;
    private static final int MIN_CARD_WIDTH = 42;
    private static final int MIN_CARD_HEIGHT = 26;
    private static final int LARGE_CARD = 42;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int DETAIL_SCALE = 3;
    private static final int DETAIL_LINES = 6;
    // The name, the amount, both prices and the stock.
    private static final int BUNDLE_LINES = 5;
    private static final int MAX_NAME_LINES = 3;
    private static final String ELLIPSIS = "...";
    private static final List<String> NEXT_STEP = List.of("Next: choose how many", "Next: how many", "How many?");
    private static final String FEATURED = "★";
    private static final String SELECTED = "✓";
    // Above the item icons and below the tooltips.
    private static final int MARK_Z = 200;
    private static final Pattern UNIT = Pattern.compile(" \\D+$");

    record Offer(MenuEntry entry, ShopTerms terms, String shop, String seller) {
        private static final Pattern SHOP = Pattern.compile("(.*) \\((.*)\\)");

        @Nullable
        static Offer of(MenuEntry entry) {
            ShopTerms terms = ShopTerms.of(entry.lore());
            if (terms == null) {
                return null;
            }
            String line = terms.fact("Shop: ");
            Matcher shop = SHOP.matcher(line);
            return shop.matches() ? new Offer(entry, terms, shop.group(1), shop.group(2)) : new Offer(entry, terms, line, "");
        }

        int slot() {
            return entry.slot();
        }

        String name() {
            return MenuPainter.clean(entry.name());
        }

        boolean featured() {
            return terms.facts().contains("Featured");
        }
    }

    // The shorter forms go without the label, longest first, so a number keeps all its digits as long as one of them fits.
    private record Fact(String label, String value, int color, List<String> shorter) {
        Fact(String label, String value, int color, String... shorter) {
            this(label, value, color, List.of(shorter));
        }
    }

    private final Map<Integer, MenuEntry> entries = new LinkedHashMap<>();
    private final Map<Integer, Offer> offers = new LinkedHashMap<>();
    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);
    private Rect grid = new Rect(0, 0, 0, 0);
    private Rect detail = grid;
    private int columns = 1;
    private int rows = 1;
    @Nullable
    private Rect searchFrame;
    @Nullable
    private MenuEntry notice;
    private boolean unmatched;
    @Nullable
    private Offer selected;
    @Nullable
    private Offer armed;

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        read(entries);
        List<Offer> shown = matching(query);
        unmatched = shown.isEmpty() && !offers.isEmpty();

        int gap = area.width() < NARROW ? GAP : COLUMN_GAP;
        boolean tight = area.width() < TIGHT;
        int railWidth = tight ? TIGHT_RAIL : Math.clamp(area.width() * RAIL / FULL_WIDTH, MIN_RAIL, RAIL);
        int detailWidth = tight ? TIGHT_DETAIL : Math.clamp(area.width() * DETAIL / FULL_WIDTH, MIN_DETAIL, DETAIL);
        Rect centre = new Rect(area.x() + railWidth + gap, area.y(), area.width() - railWidth - detailWidth - 2 * gap, area.height());
        Rect bars = tight ? new Rect(centre.x(), area.y(), area.right() - centre.x(), area.height()) : centre;

        List<Cell> cells = new ArrayList<>();
        placeRail(cells, new Rect(area.x(), area.y(), railWidth, area.height()));
        int top = placeToolbar(cells, bars);
        boolean serverPaged = this.entries.containsKey(PREVIOUS_PAGE) || this.entries.containsKey(NEXT_PAGE);
        placeGrid(centre, top, centre.bottom());
        boolean strip = serverPaged || shown.size() > columns * rows;
        if (strip) {
            placeGrid(centre, top, centre.bottom() - FlatButton.HEIGHT - GAP);
        }
        Rect beside = tight ? grid : area;
        detail = new Rect(area.right() - detailWidth, beside.y(), detailWidth, beside.height());

        int capacity = columns * rows;
        int pages = Math.max(1, (shown.size() + capacity - 1) / capacity);
        int current = Math.clamp(page, 0, pages - 1);
        List<Offer> visible = shown.stream().skip((long) current * capacity).limit(capacity).toList();
        for (int i = 0; i < visible.size(); i++) {
            cells.add(cell(visible.get(i).slot(), card(i)));
        }
        if (notice != null) {
            cells.add(cell(notice.slot(), grid));
        }
        Rect pager = strip ? placePages(cells, bars) : null;

        select(shown, visible);
        if (selected != null) {
            int padding = padding();
            int height = actionHeight();
            cells.add(cell(ACTION, new Rect(detail.x() + padding, detail.bottom() - padding - height, detail.width() - 2 * padding, height)));
        }
        layout = new MenuLayout(cells, current, pages, pages > 1 ? pager : null);
        return layout;
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return searchFrame;
    }

    @Nullable
    Offer selected() {
        return selected;
    }

    boolean confirming() {
        return armed != null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        if (shift) {
            return NONE;
        }
        if (slot == ACTION) {
            return button == 0 ? act() : NONE;
        }
        Offer offer = offers.get(slot);
        if (offer != null) {
            selected = offer;
            armed = null;
            return NONE;
        }
        boolean passive = slot == BALANCE || notice != null && notice.slot() == slot;
        return passive || !entries.containsKey(slot) ? NONE : slot;
    }

    @Override
    public void reset() {
        armed = null;
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        new Painter(g, UiFonts.select(font), stacks, pointed).draw();
    }

    // A sold out listing has nothing to buy, but its page still offers selling, favorites and the shop.
    private int act() {
        if (selected == null) {
            return NONE;
        }
        if (armed == null && !selected.terms().soldOut()) {
            armed = selected;
            return NONE;
        }
        armed = null;
        return selected.slot();
    }

    private void read(List<MenuEntry> current) {
        entries.clear();
        offers.clear();
        notice = null;
        for (MenuEntry entry : current) {
            entries.put(entry.slot(), entry);
            if (entry.role() != MenuKind.Role.CARD) {
                continue;
            }
            Offer offer = Offer.of(entry);
            if (offer != null) {
                offers.put(entry.slot(), offer);
            } else if (notice == null) {
                notice = entry;
            }
        }
        if (!offers.isEmpty()) {
            notice = null;
        }
    }

    private List<Offer> matching(String query) {
        List<String> terms = List.of(query.toLowerCase(Locale.ROOT).strip().split("\\s+"));
        return offers.values().stream().filter(offer -> {
            String text = (offer.entry().name() + "\n" + offer.entry().lore()).toLowerCase(Locale.ROOT);
            return terms.stream().allMatch(text::contains);
        }).toList();
    }

    private void select(List<Offer> shown, List<Offer> visible) {
        Offer before = selected;
        selected = shown.stream().filter(offer -> before != null && offer.slot() == before.slot() && offer.name().equals(before.name()))
                .findFirst().orElse(visible.isEmpty() ? null : visible.getFirst());
        if (!Objects.equals(armed, selected)) {
            armed = null;
        }
    }

    private void placeRail(List<Cell> cells, Rect rail) {
        List<Integer> browse = present(BROWSE);
        List<Integer> trade = present(TRADE);
        List<Integer> foot = present(FOOT);
        int gap = rail.height() < SHORT ? GAP : COLUMN_GAP;
        int count = Math.max(1, browse.size() + trade.size() + foot.size());
        int pitch = Math.min(RAIL_PITCH, (rail.height() - 2 * gap + RAIL_SPACING) / count);
        placeRows(cells, browse, rail, rail.y(), pitch);
        placeRows(cells, trade, rail, rail.y() + browse.size() * pitch + gap, pitch);
        placeRows(cells, foot, rail, rail.bottom() + RAIL_SPACING - foot.size() * pitch, pitch);
    }

    private static void placeRows(List<Cell> cells, List<Integer> slots, Rect rail, int top, int pitch) {
        for (int i = 0; i < slots.size(); i++) {
            cells.add(cell(slots.get(i), new Rect(rail.x(), top + i * pitch, rail.width(), pitch - RAIL_SPACING)));
        }
    }

    private List<Integer> present(List<Integer> slots) {
        return slots.stream().filter(entries::containsKey).toList();
    }

    // Returns where the grid can start.
    private int placeToolbar(List<Cell> cells, Rect bars) {
        boolean search = entries.containsKey(SEARCH);
        boolean sort = entries.containsKey(SORT);
        int sortWidth = !sort ? 0 : search ? Math.clamp(bars.width() * 36 / 100, MIN_SORT, MAX_SORT) : bars.width();
        searchFrame = search
                ? new Rect(bars.x(), bars.y(), bars.width() - (sort ? sortWidth + GAP : 0), FlatButton.HEIGHT) : null;
        if (sort) {
            cells.add(cell(SORT, new Rect(bars.right() - sortWidth, bars.y(), sortWidth, FlatButton.HEIGHT)));
        }
        return search || sort ? bars.y() + FlatButton.HEIGHT + GAP : bars.y();
    }

    private void placeGrid(Rect centre, int top, int bottom) {
        grid = new Rect(centre.x(), top, centre.width(), bottom - top);
        columns = Math.clamp((grid.width() + GAP) / (MIN_CARD_WIDTH + GAP), 1, MAX_COLUMNS);
        rows = Math.clamp((grid.height() + GAP) / (MIN_CARD_HEIGHT + GAP), 1, MAX_ROWS);
    }

    // The server's page buttons sit at the ends; what is left between them is for paging within one server page.
    private Rect placePages(List<Cell> cells, Rect bars) {
        int y = bars.bottom() - FlatButton.HEIGHT;
        int width = Math.clamp((bars.width() - PAGER_ROOM - 2 * GAP) / 2, 0, PAGE_BUTTON);
        if (entries.containsKey(PREVIOUS_PAGE)) {
            cells.add(cell(PREVIOUS_PAGE, new Rect(bars.x(), y, width, FlatButton.HEIGHT)));
        }
        if (entries.containsKey(NEXT_PAGE)) {
            cells.add(cell(NEXT_PAGE, new Rect(bars.right() - width, y, width, FlatButton.HEIGHT)));
        }
        return new Rect(bars.x() + width + GAP, y, bars.width() - 2 * (width + GAP), FlatButton.HEIGHT);
    }

    private Rect card(int index) {
        int left = edge(grid.width(), columns, index % columns);
        int top = edge(grid.height(), rows, index / columns);
        return new Rect(grid.x() + left, grid.y() + top, edge(grid.width(), columns, index % columns + 1) - GAP - left,
                edge(grid.height(), rows, index / columns + 1) - GAP - top);
    }

    // Spreads the rounding, so the last card always ends at the edge of the grid.
    private static int edge(int length, int count, int index) {
        return index * (length + GAP) / count;
    }

    private int padding() {
        return detail.height() < SHORT ? 4 : 8;
    }

    private int actionHeight() {
        return detail.height() < SHORT ? FlatButton.HEIGHT : FlatButton.HEIGHT + 4;
    }

    private int iconScale() {
        int room = detail.height() - 2 * padding() - actionHeight() - DETAIL_LINES * LINE - 3 * GAP;
        return Math.clamp(room / ICON, 1, DETAIL_SCALE);
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    /** A button on a panel; only the player's next step is primary, and its fill leaves a gap for the hover ring. */
    static void button(GuiGraphics g, Rect box, boolean primary, boolean hovered) {
        UiPalette.tile(g, box.x(), box.y(), box.width(), box.height(), true);
        if (primary) {
            g.fill(box.x() + 2, box.y() + 2, box.right() - 2, box.bottom() - 2, UiPalette.CYAN);
        }
        if (primary && hovered) {
            g.fill(box.x() + 2, box.y() + 2, box.right() - 2, box.bottom() - 2, MenuPainter.alpha(UiPalette.TEXT, 0x40));
        }
        if (hovered) {
            g.renderOutline(box.x(), box.y(), box.width(), box.height(), UiPalette.CYAN);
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
            if (searchFrame != null) {
                UiPalette.tile(g, searchFrame.x(), searchFrame.y(), searchFrame.width(), searchFrame.height(), false);
            }
            detail();
            for (Cell cell : layout.cells()) {
                Offer offer = offers.get(cell.slot());
                if (offer != null) {
                    card(offer, cell);
                } else if (cell.slot() == ACTION) {
                    action(cell);
                } else if (notice != null && cell.slot() == notice.slot()) {
                    message(MenuPainter.clean(notice.name()));
                } else {
                    control(entries.get(cell.slot()), cell);
                }
            }
            if (unmatched) {
                message(searchFrame == null ? "Nothing matches your search" : "Nothing on this page matches, press Enter to search all listings");
            }
        }

        private void control(MenuEntry entry, Cell cell) {
            String name = MenuPainter.clean(entry.name());
            MenuEntry drawn = switch (cell.slot()) {
                case SORT, PREVIOUS_PAGE, NEXT_PAGE -> new MenuEntry(entry.slot(), name, entry.lore(), MenuKind.Role.CONTROL);
                case CATEGORIES -> {
                    String category = MenuPainter.Details.parse(entry.lore()).value("Current: ");
                    boolean chosen = !category.isEmpty() && !category.equals("All");
                    yield new MenuEntry(entry.slot(), chosen ? "Category: " + category : name, "", MenuKind.Role.SIDEBAR);
                }
                default -> new MenuEntry(entry.slot(), name, entry.lore(), MenuKind.Role.SIDEBAR);
            };
            if (cell.slot() == BALANCE) {
                balance(name, cell);
            } else {
                MenuPainter.draw(g, font, MenuKind.SHOP, drawn, cell, stacks.apply(cell.slot()), cell.slot() == pointed);
            }
        }

        private void balance(String name, Cell cell) {
            String amount = MenuLabels.button(name, List.of()).getLast();
            // The cell keeps its tooltip and keyboard focus, so it is never blank while pointed at.
            if (cell.slot() != pointed && ModalShell.showsCoins(g.guiWidth(), g.guiHeight(), font, amount)) {
                return;
            }
            int y = cell.y() + (cell.height() - GLYPH) / 2;
            pair(new Fact("Balance", amount, UiPalette.GOLD, amount), cell.x() + 5, y, cell.width() - 10);
        }

        private void card(Offer offer, Cell cell) {
            boolean current = offer.equals(selected);
            UiPalette.tile(g, cell.x(), cell.y(), cell.width(), cell.height(), cell.slot() == pointed);
            if (current) {
                g.fill(cell.x(), cell.y(), cell.x() + cell.width(), cell.y() + cell.height(), MenuPainter.alpha(UiPalette.CYAN, 0x30));
            }
            int scale = cell.height() >= LARGE_CARD ? 2 : 1;
            int size = ICON * scale;
            int top = cell.y() + (cell.height() - size - GLYPH) / 2;
            item(stacks.apply(offer.slot()), cell.x() + (cell.width() - size) / 2, top, scale);
            int room = cell.width() - 4;
            ShopTerms terms = offer.terms();
            String price = longest(List.of(terms.price(), number(terms.price())), room);
            centered(price, cell.x() + 2, top + size, room, terms.soldOut() ? UiPalette.DISABLED : UiPalette.GOLD);
            g.pose().pushPose();
            g.pose().translate(0, 0, MARK_Z);
            if (offer.featured()) {
                text(FEATURED, cell.x() + 3, cell.y() + 1, UiPalette.TEXT);
            }
            if (current) {
                text(SELECTED, cell.x() + cell.width() - 3 - font.width(SELECTED), cell.y() + 1, UiPalette.CYAN);
            }
            if (terms.bundleSize() > 1) {
                String count = longest(List.of("x" + terms.bundleSize(), "x" + ELLIPSIS), cell.width() - 6);
                g.drawString(font, count, cell.x() + cell.width() - 3 - font.width(count), top + size - GLYPH,
                        terms.soldOut() ? UiPalette.DISABLED : UiPalette.TEXT, true);
            }
            g.pose().popPose();
        }

        private void detail() {
            UiPalette.tile(g, detail.x(), detail.y(), detail.width(), detail.height(), false);
            int padding = padding();
            int left = detail.x() + padding;
            int room = detail.width() - 2 * padding;
            if (selected == null) {
                centered("No listing selected", left, detail.y() + (detail.height() - GLYPH) / 2, room, UiPalette.MUTED);
                return;
            }
            int scale = iconScale();
            int size = ICON * scale;
            int icon = detail.x() + (detail.width() - size) / 2;
            int y = detail.y() + padding;
            item(stacks.apply(selected.slot()), icon, y, scale);
            if (selected.featured()) {
                String label = FEATURED + " Featured";
                text(font.width(label) <= icon - left ? label : FEATURED, left, y, UiPalette.TEXT);
            }
            y += size + GAP;

            int bottom = layout.cells().getLast().y() - 4;
            int lines = (bottom - y) / LINE;
            List<Fact> facts = facts(selected, room, lines >= BUNDLE_LINES);
            int nameLines = Math.clamp(lines - facts.size(), 1, MAX_NAME_LINES);
            for (String line : wrap(selected.name(), room, nameLines)) {
                centered(line, left, y, room, UiPalette.TEXT);
                y += LINE;
            }
            y += detail.height() < SHORT ? 0 : padding;
            for (Fact fact : facts) {
                if (y + GLYPH > bottom) {
                    return;
                }
                pair(fact, left, y, room);
                y += LINE;
            }
            if (confirming() && y + GLYPH <= bottom) {
                bottom -= LINE;
                centered(longest(NEXT_STEP, room), left, bottom + LINE - GLYPH, room, UiPalette.MUTED);
            }
            y += detail.height() < SHORT ? 0 : padding;
            for (String line : selected.terms().itemLore()) {
                for (String part : wrap(line, room, MAX_NAME_LINES)) {
                    if (y + GLYPH > bottom) {
                        return;
                    }
                    text(part, left, y, UiPalette.MUTED);
                    y += LINE;
                }
            }
        }

        private List<Fact> facts(Offer offer, int room, boolean roomForPerItem) {
            ShopTerms terms = offer.terms();
            String amount = terms.bundleSize() + "x";
            List<Fact> facts = new ArrayList<>();
            facts.add(new Fact("You get", amount, UiPalette.TEXT, "Get " + amount, amount));
            facts.add(new Fact("Price", terms.price(), UiPalette.GOLD, terms.price(), number(terms.price())));
            String perItem = number(terms.perItem()) + " each";
            String brief = perItem.replace("about ", "~").replace("under ", "<");
            // Half a price per item would look like a second price.
            if (!terms.perItem().isEmpty() && roomForPerItem && font.width(brief) <= room) {
                facts.add(new Fact("Per item", terms.perItem(), UiPalette.TEXT, terms.perItem() + " each", perItem, brief));
            }
            facts.add(stock(terms));
            facts.add(new Fact("Seller", offer.seller(), UiPalette.TEXT));
            facts.add(new Fact("Shop", offer.shop(), UiPalette.TEXT));
            String buysAt = terms.fact("Buys at: ").replace(" per item", " each");
            facts.add(new Fact("Buys at", buysAt, UiPalette.GOLD, "Buys " + buysAt, "Buys " + number(buysAt) + " each"));
            facts.removeIf(fact -> fact.value().isEmpty());
            return facts;
        }

        private static Fact stock(ShopTerms terms) {
            String stock = terms.stock();
            if (!terms.soldOut()) {
                return new Fact("Stock", stock, UiPalette.TEXT, stock.equals("Unlimited") ? stock : stock + " left");
            }
            String none = "Out of stock";
            if (stock.equals("0")) {
                return new Fact("Stock", none, UiPalette.RED, none, "Sold out");
            }
            String rest = stock + " left, needs " + terms.bundleSize();
            return new Fact("Stock", rest, UiPalette.RED, rest, "Only " + stock + " left", "Sold out");
        }

        private static String number(String money) {
            return UNIT.matcher(money).replaceFirst("");
        }

        private void action(Cell cell) {
            boolean primary = !selected.terms().soldOut();
            button(g, new Rect(cell.x(), cell.y(), cell.width(), cell.height()), primary, cell.slot() == pointed);
            String label = !primary ? "View" : confirming() ? "Confirm" : "Buy";
            centered(label, cell.x(), cell.y() + (cell.height() - GLYPH) / 2, cell.width(), primary ? UiPalette.BACKDROP : UiPalette.TEXT);
        }

        private void message(String value) {
            List<String> lines = wrap(value, grid.width() - 2 * GAP, MAX_NAME_LINES);
            int y = grid.y() + (grid.height() - lines.size() * LINE) / 2;
            for (String line : lines) {
                centered(line, grid.x() + GAP, y, grid.width() - 2 * GAP, UiPalette.MUTED);
                y += LINE;
            }
        }

        private void pair(Fact fact, int left, int y, int room) {
            int labelWidth = font.width(fact.label()) + GAP;
            boolean labelled = labelWidth + font.width(fact.value()) <= room || fact.shorter().isEmpty() && room - labelWidth >= room / 2;
            String value = labelled ? fit(fact.value(), room - labelWidth)
                    : longest(fact.shorter().isEmpty() ? List.of(fact.value()) : fact.shorter(), room);
            if (labelled) {
                text(fact.label(), left, y, UiPalette.MUTED);
            }
            text(value, left + room - font.width(value), y, fact.color());
        }

        private void item(ItemStack stack, int left, int top, int scale) {
            g.pose().pushPose();
            // Items sit at z 150, so a scaled icon is pulled back to stay below tooltips at z 400.
            g.pose().translate(left, top, -150F * (scale - 1));
            g.pose().scale(scale, scale, scale);
            g.renderItem(stack, 0, 0);
            // The vanilla count hangs below the icon, over the text there; the empty one keeps the durability bar.
            g.renderItemDecorations(font, stack, 0, 0, "");
            g.pose().popPose();
        }

        private void text(String value, int left, int top, int color) {
            g.drawString(font, value, left, top, color, false);
        }

        private void centered(String value, int left, int top, int room, int color) {
            String fitted = fit(value, room);
            text(fitted, left + (room - font.width(fitted)) / 2, top, color);
        }

        private String longest(List<String> forms, int room) {
            return forms.stream().filter(form -> font.width(form) <= room).findFirst().orElseGet(() -> fit(forms.getLast(), room));
        }

        private String fit(String value, int room) {
            if (font.width(value) <= room) {
                return value;
            }
            int head = room - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + ELLIPSIS;
        }

        private List<String> wrap(String value, int room, int maxLines) {
            List<String> lines = font.getSplitter().splitLines(value, Math.max(1, room), Style.EMPTY).stream().map(FormattedText::getString).toList();
            if (lines.size() <= maxLines) {
                return lines;
            }
            List<String> shown = new ArrayList<>(lines.subList(0, maxLines - 1));
            shown.add(fit(String.join(" ", lines.subList(maxLines - 1, lines.size())), room));
            return shown;
        }
    }
}
