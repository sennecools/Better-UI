package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** One listing: its terms, and a full-width row for every amount with the items, the total and why it is not possible. */
final class ListingView implements MenuView {
    static final String TITLE = "Listing";

    private static final int NONE = -1;
    private static final int ITEM = 4;
    private static final int FIRST_BUY = 10;
    private static final int FIRST_SELL = 18;

    private static final int FULL_WIDTH = 660;
    private static final int SIDE = 190;
    private static final int MIN_SIDE = 130;
    private static final int SIDE_FROM = 420;
    private static final int STRIP = 24;
    private static final int SHORT = 200;
    private static final int GAP = 4;
    private static final int COLUMN_GAP = 10;
    private static final int ROW_GAP = 2;
    private static final int GROUP_GAP = 8;
    private static final int HEADING = 12;
    private static final int PADDING = 6;
    private static final int SPACE = 8;
    private static final int MIN_PITCH = 14;
    private static final int MAX_PITCH = 34;
    private static final int TWO_LINES = 18;
    private static final int ROOMY = 22;
    private static final int PAGER = 96;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int ICON_SCALE = 3;
    private static final int MAX_LINES = 3;
    private static final String ELLIPSIS = "...";
    private static final Pattern SHOP = Pattern.compile("(.*) \\((.*)\\)");

    /** One amount to buy or sell. Servers up to 2.1.0 name only a number, which counts items there. */
    record Option(int slot, String label, String total, String note, String reason) {
        private static final String UNAVAILABLE = "Unavailable: ";
        private static final Pattern BARE_AMOUNT = Pattern.compile("(Buy|Sell|Cannot sell) (\\d+)");
        private static final Pattern NO_STOCK = Pattern.compile("Not enough stock for (\\d+)");

        static Option of(MenuEntry entry, ShopTerms terms) {
            String total = "";
            String note = "";
            String reason = "";
            for (String line : entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList()) {
                if (line.startsWith("Total: ") || line.startsWith("You get: ")) {
                    total = line.substring(line.indexOf(' ', line.indexOf(':')) + 1);
                } else if (line.startsWith(UNAVAILABLE)) {
                    reason = sentence(line.substring(UNAVAILABLE.length()));
                } else if (note.isEmpty()) {
                    note = line;
                }
            }
            String name = MenuPainter.clean(entry.name());
            Matcher noStock = NO_STOCK.matcher(name);
            if (noStock.matches()) {
                return new Option(entry.slot(), "Buy " + items(noStock.group(1)), total, note, stockReason(terms.stock()));
            }
            if (reason.isEmpty() && name.startsWith("Cannot sell ")) {
                reason = "You have too few, or the shop cannot pay for them";
            }
            Matcher bare = BARE_AMOUNT.matcher(name);
            String label = bare.matches() ? bare.group(1) + " " + items(bare.group(2)) : name;
            return new Option(entry.slot(), label, total, note, reason);
        }

        boolean available() {
            return reason.isEmpty();
        }

        private static String stockReason(String stock) {
            return stock.isEmpty() ? "Not enough in stock" : stock.equals("0") ? "None in stock" : "Only " + stock + " in stock";
        }

        private static String sentence(String value) {
            return value.isEmpty() ? value : value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
        }
    }

    // An exact amount gives up its label before it is cut off.
    private record Fact(String label, String value, int color, boolean exact) {
    }

    private record Heading(String text, int x, int y) {
    }

    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);
    @Nullable
    private MenuEntry item;
    @Nullable
    private ShopTerms terms;
    private List<List<Option>> groups = List.of();
    private List<MenuEntry> actions = List.of();
    private List<Heading> headings = List.of();
    private Rect info = new Rect(0, 0, 0, 0);
    private boolean beside;

    /** Whether slot 4 holds terms this view can show; "No longer available" keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        MenuEntry item = item(entries);
        return item != null && ShopTerms.of(item.lore()) != null;
    }

    @Nullable
    private static MenuEntry item(List<MenuEntry> entries) {
        return entries.stream().filter(entry -> entry.slot() == ITEM).findFirst().orElse(null);
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        read(entries);
        headings = new ArrayList<>();
        if (terms == null) {
            layout = new MenuLayout(List.of(), 0, 1, null);
            return layout;
        }
        beside = area.width() >= SIDE_FROM;
        int gap = beside ? COLUMN_GAP : GAP;
        int bottom = actions.isEmpty() ? area.bottom() : area.bottom() - FlatButton.HEIGHT - gap;
        Rect list;
        if (beside) {
            info = new Rect(area.x(), area.y(), Math.clamp(area.width() * SIDE / FULL_WIDTH, MIN_SIDE, SIDE), bottom - area.y());
            list = new Rect(info.right() + gap, area.y(), area.right() - info.right() - gap, info.height());
        } else {
            info = new Rect(area.x(), area.y(), area.width(), STRIP);
            list = new Rect(area.x(), info.bottom() + gap, area.width(), bottom - info.bottom() - gap);
        }
        // Without a selection the arrow keys start at the first cell, which should be an amount.
        List<Cell> cells = new ArrayList<>();
        boolean together = groups.size() < 2 || pitch(list.height(), groups, 0) >= MIN_PITCH;
        int pages = together ? 1 : groups.size();
        int current = Math.clamp(page, 0, pages - 1);
        Rect pager = null;
        if (together) {
            placeOptions(cells, list, groups);
        } else {
            pager = new Rect(list.right() - PAGER, list.bottom() - FlatButton.HEIGHT, PAGER, FlatButton.HEIGHT);
            placeOptions(cells, new Rect(list.x(), list.y(), list.width(), pager.y() - GAP - list.y()), List.of(groups.get(current)));
            headings.add(new Heading("Page " + (2 - current) + ": " + (current == 0 ? "sell items" : "buy items"), list.x(), pager.y() + GAP));
        }
        cells.add(cell(ITEM, beside ? icon() : info));
        placeActions(cells, new Rect(area.x(), area.bottom() - FlatButton.HEIGHT, area.width(), FlatButton.HEIGHT));
        layout = new MenuLayout(cells, current, pages, pager);
        return layout;
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        boolean open = options().anyMatch(option -> option.slot() == slot && option.available())
                || actions.stream().anyMatch(action -> action.slot() == slot);
        return open && !shift ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (terms != null) {
            new Painter(g, UiFonts.select(font), stacks, pointed).draw();
        }
    }

    private void read(List<MenuEntry> entries) {
        item = item(entries);
        terms = item == null ? null : ShopTerms.of(item.lore());
        groups = List.of();
        actions = entries.stream()
                .filter(entry -> entry.role() == MenuKind.Role.SIDEBAR || entry.role() == MenuKind.Role.CONTROL).toList();
        if (terms != null) {
            List<Option> options = entries.stream().filter(entry -> entry.role() == MenuKind.Role.CARD && entry.slot() != ITEM)
                    .map(entry -> Option.of(entry, terms)).toList();
            groups = Stream.of(options.stream().filter(option -> option.slot() < FIRST_SELL).toList(),
                    options.stream().filter(option -> option.slot() >= FIRST_SELL).toList()).filter(group -> !group.isEmpty()).toList();
        }
    }

    private Stream<Option> options() {
        return groups.stream().flatMap(List::stream);
    }

    private void placeOptions(List<Cell> cells, Rect list, List<List<Option>> shown) {
        boolean headed = pitch(list.height(), shown, HEADING) >= TWO_LINES + ROW_GAP;
        int pitch = Math.min(MAX_PITCH, pitch(list.height(), shown, headed ? HEADING : 0));
        int y = list.y();
        for (List<Option> group : shown) {
            if (headed && !heading(group).isEmpty()) {
                headings.add(new Heading(heading(group), list.x(), y));
                y += HEADING;
            }
            for (Option option : group) {
                cells.add(cell(option.slot(), new Rect(list.x(), y, list.width(), pitch - ROW_GAP)));
                y += pitch;
            }
            y += GROUP_GAP - ROW_GAP;
        }
    }

    private static int pitch(int height, List<List<Option>> shown, int heading) {
        int rows = shown.stream().mapToInt(List::size).sum();
        int room = height + ROW_GAP - shown.size() * heading - Math.max(0, shown.size() - 1) * (GROUP_GAP - ROW_GAP);
        return room / Math.max(1, rows);
    }

    // The owner sees one button to the listing's own menu here, which needs no question above it.
    private static String heading(List<Option> group) {
        int first = group.getFirst().slot();
        return first >= FIRST_SELL ? "Sell to this shop" : first == FIRST_BUY ? "How many do you want to buy?" : "";
    }

    private void placeActions(List<Cell> cells, Rect row) {
        for (int i = 0; i < actions.size(); i++) {
            int left = i * (row.width() + GAP) / actions.size();
            int right = (i + 1) * (row.width() + GAP) / actions.size() - GAP;
            cells.add(cell(actions.get(i).slot(), new Rect(row.x() + left, row.y(), right - left, row.height())));
        }
    }

    private int padding() {
        return info.height() < SHORT ? 4 : 8;
    }

    private Rect icon() {
        int room = info.height() - 2 * padding() - 3 * GAP - (facts().size() + 1) * LINE;
        int size = ICON * Math.clamp(room / ICON, 1, ICON_SCALE);
        return new Rect(info.x() + (info.width() - size) / 2, info.y() + padding(), size, size);
    }

    private List<Fact> facts() {
        String shop = terms.fact("Shop: ");
        Matcher owned = SHOP.matcher(shop);
        boolean seller = owned.matches();
        return Stream.of(
                new Fact("You get", items(Long.toString(terms.bundleSize())), UiPalette.TEXT, true),
                new Fact("Price", terms.price(), UiPalette.GOLD, true),
                new Fact("Per item", terms.perItem(), UiPalette.GOLD, true),
                new Fact("Stock", stock(), terms.soldOut() ? UiPalette.RED : UiPalette.TEXT, true),
                new Fact("Buys at", terms.fact("Buys at: "), UiPalette.GOLD, true),
                new Fact("Seller", seller ? owned.group(2) : "", UiPalette.TEXT, false),
                new Fact("Shop", seller ? owned.group(1) : shop, UiPalette.TEXT, false),
                new Fact("Sold", terms.fact("Sold: "), UiPalette.TEXT, false)).filter(fact -> !fact.value().isEmpty()).toList();
    }

    private String stock() {
        String stock = terms.stock();
        return !terms.soldOut() ? stock : stock.equals("0") ? "Out of stock" : "Sold out, " + stock + " left";
    }

    private static String items(String amount) {
        return amount + (amount.equals("1") ? " item" : " items");
    }

    private static List<String> labels(MenuEntry action) {
        String name = MenuPainter.clean(action.name());
        if (name.startsWith("Visit ")) {
            return List.of(name, "Visit shop", "Visit");
        }
        return name.equals("Edit admin listing") ? List.of(name, "Edit listing", "Edit") : MenuLabels.button(name, List.of());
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
            UiPalette.tile(g, info.x(), info.y(), info.width(), info.height(), false);
            if (beside) {
                panel();
            } else {
                strip();
            }
            for (Heading heading : headings) {
                text(heading.text(), heading.x(), heading.y(), UiPalette.MUTED);
            }
            for (Cell cell : layout.cells()) {
                options().filter(option -> option.slot() == cell.slot()).findFirst().ifPresent(option -> option(option, cell));
                actions.stream().filter(action -> action.slot() == cell.slot()).findFirst().ifPresent(action -> action(action, cell));
            }
        }

        private void panel() {
            Rect icon = icon();
            item(icon.x(), icon.y(), icon.width() / ICON);
            int left = info.x() + padding();
            int room = info.width() - 2 * padding();
            int bottom = info.bottom() - padding();
            int y = icon.bottom() + GAP;
            List<Fact> facts = facts();
            int nameLines = Math.clamp((bottom - y - GAP) / LINE - facts.size(), 1, MAX_LINES);
            for (String line : wrap(MenuPainter.clean(item.name()), room, nameLines)) {
                centered(line, left, y, room, UiPalette.TEXT);
                y += LINE;
            }
            y += GAP;
            for (Fact fact : facts) {
                if (y + GLYPH > bottom) {
                    return;
                }
                pair(fact, left, y, room);
                y += LINE;
            }
            y += GAP;
            for (String line : terms.itemLore()) {
                for (String part : wrap(line, room, MAX_LINES)) {
                    if (y + GLYPH > bottom) {
                        return;
                    }
                    text(part, left, y, UiPalette.MUTED);
                    y += LINE;
                }
            }
        }

        private void strip() {
            item(info.x() + GAP, info.y() + GAP, 1);
            int left = info.x() + ICON + 2 * GAP;
            int room = info.right() - GAP - left;
            int y = info.y() + (STRIP - LINE - GLYPH) / 2;
            String stock = terms.soldOut() || terms.stock().isEmpty() ? stock() : "Stock " + stock();
            spread(MenuPainter.clean(item.name()), UiPalette.TEXT, stock, terms.soldOut() ? UiPalette.RED : UiPalette.MUTED, left, y, room);

            String amount = items(Long.toString(terms.bundleSize())) + " for ";
            String each = terms.perItem().isEmpty() ? "" : ", " + terms.perItem() + " each";
            int priceWidth = font.width(terms.price());
            int priceLeft = left + (font.width(amount) + priceWidth <= room ? font.width(amount) : 0);
            if (priceLeft > left) {
                text(amount, left, y + LINE, UiPalette.TEXT);
            }
            text(fit(terms.price(), room), priceLeft, y + LINE, UiPalette.GOLD);
            if (priceLeft + priceWidth + font.width(each) <= left + room) {
                text(each, priceLeft + priceWidth, y + LINE, UiPalette.MUTED);
            }
        }

        private void option(Option option, Cell cell) {
            boolean open = option.available();
            button(cell, open);
            int left = cell.x() + PADDING;
            int room = cell.width() - 2 * PADDING;
            String note = open ? option.note() : option.reason();
            int noteColor = open ? UiPalette.MUTED : UiPalette.RED;
            int labelColor = open ? UiPalette.TEXT : UiPalette.MUTED;
            int totalColor = open ? UiPalette.GOLD : UiPalette.MUTED;
            int noteLeft = left + font.width(option.label()) + SPACE;
            boolean both = noteLeft + font.width(note) + SPACE + font.width(option.total()) <= left + room;
            if (!note.isEmpty() && cell.height() >= (both ? ROOMY : TWO_LINES)) {
                int y = cell.y() + (cell.height() - LINE - GLYPH) / 2;
                spread(option.label(), labelColor, option.total(), totalColor, left, y, room);
                text(fit(note, room), left, y + LINE, noteColor);
                return;
            }
            int y = cell.y() + (cell.height() - GLYPH) / 2;
            // The tooltip keeps what a low row has no room for; the reason matters more than a total nobody can pay.
            if (open || both) {
                spread(option.label(), labelColor, option.total(), totalColor, left, y, room);
            } else {
                text(option.label(), left, y, labelColor);
            }
            if (both || !open) {
                text(fit(note, left + room - noteLeft), noteLeft, y, noteColor);
            }
        }

        private void action(MenuEntry action, Cell cell) {
            button(cell, true);
            int room = cell.width() - 4;
            List<String> labels = labels(action);
            String label = labels.stream().filter(value -> font.width(value) <= room).findFirst().orElse(labels.getLast());
            centered(label, cell.x() + 2, cell.y() + (cell.height() - GLYPH) / 2, room, UiPalette.TEXT);
        }

        private void button(Cell cell, boolean open) {
            boolean hovered = open && cell.slot() == pointed;
            if (open) {
                UiPalette.tile(g, cell.x(), cell.y(), cell.width(), cell.height(), hovered);
            } else {
                g.fill(cell.x(), cell.y(), cell.x() + cell.width(), cell.y() + cell.height(), MenuPainter.alpha(UiPalette.RAISED, 0x80));
            }
            if (hovered) {
                g.renderOutline(cell.x(), cell.y(), cell.width(), cell.height(), UiPalette.CYAN);
            }
        }

        // The amount on the right stays whole, so the text on the left gives way.
        private void spread(String value, int color, String amount, int amountColor, int left, int y, int room) {
            String shown = fit(amount, room);
            int width = font.width(shown);
            text(fit(value, shown.isEmpty() ? room : room - width - SPACE), left, y, color);
            text(shown, left + room - width, y, amountColor);
        }

        private void pair(Fact fact, int left, int y, int room) {
            int labelWidth = font.width(fact.label()) + GAP;
            boolean labelled = labelWidth + font.width(fact.value()) <= room || !fact.exact() && room - labelWidth >= room / 2;
            String value = fit(fact.value(), labelled ? room - labelWidth : room);
            if (labelled) {
                text(fact.label(), left, y, UiPalette.MUTED);
            }
            text(value, left + room - font.width(value), y, fact.color());
        }

        private void item(int left, int top, int scale) {
            ItemStack stack = stacks.apply(ITEM);
            g.pose().pushPose();
            // Items sit at z 150, so a scaled icon is pulled back to stay below tooltips at z 400.
            g.pose().translate(left, top, -150F * (scale - 1));
            g.pose().scale(scale, scale, scale);
            g.renderItem(stack, 0, 0);
            // Older servers send stock as the count, so only the durability bar is drawn.
            g.renderItemDecorations(font, stack, 0, 0, "");
            g.pose().popPose();
        }

        private void text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                g.drawString(font, value, left, top, color, false);
            }
        }

        private void centered(String value, int left, int top, int room, int color) {
            String fitted = fit(value, room);
            text(fitted, left + (room - font.width(fitted)) / 2, top, color);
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
