package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;

/** "Buy orders": a wooden board with a note for everything that players want to buy. */
final class OrdersView implements MenuView {
    static final String TITLE = "Buy orders";

    private static final int NONE = -1;
    private static final int PLACES = 45;
    private static final int EMPTY = 22;
    private static final int PREVIOUS_PAGE = 45;
    private static final int MINE = 47;
    private static final int BACK = 49;
    private static final int CREATE = 51;
    private static final int NEXT_PAGE = 53;
    private static final int INVENTORY = 54;
    private static final int INVENTORY_SLOTS = 36;
    private static final String NO_ORDERS = "No open buy orders";
    private static final String MINE_ON = "My orders only: on";
    private static final String MINE_OFF = "My orders only: off";
    private static final String NEW_ORDER = "New buy order";
    private static final String DISABLED = "Buy orders are disabled";
    private static final Map<Integer, List<String>> CONTROLS = Map.of(PREVIOUS_PAGE, List.of("Previous page"), MINE, List.of(MINE_ON, MINE_OFF),
            BACK, List.of("Back"), CREATE, List.of(NEW_ORDER, DISABLED), NEXT_PAGE, List.of("Next page"));

    private static final int MAX_COLUMNS = 4;
    private static final int MAX_ROWS = 2;
    private static final int LEAST_ROW = 49;
    private static final int GLYPH = 8;
    private static final int SPRITE = 16;
    private static final int PAGER = 90;
    private static final int PRICE_GAP = 3;
    private static final int GRAIN = 8;
    private static final float[] PICTURES = {3, 2.5F, 2, 1.5F, 1};
    private static final float[] NUMBERS = {3, 2, 1.5F, 1, 0.75F, 0.5F};
    private static final float[] TITLES = {2, 1.5F, 1};
    private static final float[] TEXTS = {1, 0.75F};
    private static final float[] PRICES = {1, 0.75F, 0.5F};
    private static final String ELLIPSIS = "...";

    private static final int WALL = 0xFF1C140D;
    private static final int WALL_LINE = 0xFF140E09;
    private static final int PLANK = 0xFF6B4A2B;
    private static final int PLANK_LIGHT = 0xFF8A6540;
    private static final int PLANK_DARK = 0xFF35240F;
    private static final int SHADOW = 0x5A000000;

    /** One order as the server describes it. */
    record Order(int slot, String name, String buyer, String price, long left, long total, boolean own) {
        // The server puts these four lines below the item's own lore, which can say anything.
        private static final int FACTS = 4;
        private static final String BUYER = "Buyer: ";
        private static final String CANCEL = "Click to cancel your order";
        private static final String SELL = "Click to sell to this order";
        private static final Pattern PAYS = Pattern.compile("Pays: (.+) each");
        private static final Pattern WANTED = Pattern.compile("Wanted: ([1-9]\\d{0,17}) of (\\d{1,18})");

        @Nullable
        static Order of(MenuEntry entry) {
            List<String> lines = entry.lore().lines().map(MenuPainter::clean).toList();
            if (lines.size() < FACTS) {
                return null;
            }
            List<String> facts = lines.subList(lines.size() - FACTS, lines.size());
            Matcher pays = PAYS.matcher(facts.get(0));
            Matcher wanted = WANTED.matcher(facts.get(1));
            boolean own = facts.get(3).equals(CANCEL);
            if (!pays.matches() || !wanted.matches() || !facts.get(2).startsWith(BUYER) || !own && !facts.get(3).equals(SELL)) {
                return null;
            }
            long left = Long.parseLong(wanted.group(1));
            long total = Long.parseLong(wanted.group(2));
            return left > total ? null : new Order(entry.slot(), MenuPainter.clean(entry.name()), facts.get(2).substring(BUYER.length()),
                    pays.group(1), left, total, own);
        }

        long got() {
            return total - left;
        }

        String progress() {
            return got() == 0 ? "Nothing yet" : "Got " + number(got()) + " of " + number(total);
        }
    }

    /** The measures for one size of the window. */
    private record Sizes(int head, int foot, int gap, int frame, int pad, int between, int leastColumn, int create, int mine, int back, int turn) {
        private static final Sizes LARGE = new Sizes(24, 26, 7, 5, 4, 7, 124, 125, 138, 90, 62);
        private static final Sizes MEDIUM = new Sizes(20, 22, 6, 4, 3, 5, 124, 112, 138, 70, 62);
        private static final Sizes SMALL = new Sizes(FlatButton.HEIGHT, FlatButton.HEIGHT, 3, 2, 2, 3, 100, 74, 84, 48, 20);
        private static final Sizes NARROW = new Sizes(FlatButton.HEIGHT, FlatButton.HEIGHT, 3, 2, 2, 3, 100, 62, 52, 48, 20);

        static Sizes of(Rect area) {
            return area.width() >= 600 && area.height() >= 320 ? LARGE : area.width() >= 480 && area.height() >= 200 ? MEDIUM
                    : area.width() >= 300 ? SMALL : NARROW;
        }
    }

    /** The parts of a note from top to bottom; what is left between them is for the picture and the number. */
    private record Note(Order order, Rect box) {
        private static final int LARGE_FROM = 120;
        private static final int ROOMY_FROM = 80;

        boolean large() {
            return box.height() >= LARGE_FROM;
        }

        boolean roomy() {
            return box.height() >= ROOMY_FROM;
        }

        int pad() {
            return large() ? 7 : roomy() ? 5 : 3;
        }

        int face() {
            return large() ? 12 : GLYPH;
        }

        int progress() {
            return box.bottom() - (large() ? 17 : 13);
        }

        Rect bar() {
            int height = large() ? 5 : roomy() ? 4 : 3;
            int bottom = large() ? progress() - 7 : roomy() ? progress() - 4 : box.bottom() - 3;
            return new Rect(box.x() + pad(), bottom - height, box.width() - 2 * pad(), height);
        }

        int name() {
            return bar().y() - GLYPH - (large() ? 5 : roomy() ? 3 : 2);
        }

        private Rect between(int left, int right) {
            int top = box.y() + pad() + face() + 2;
            return new Rect(left, top, right - left, name() - 2 - top);
        }

        private int split() {
            return box.x() + box.width() * 71 / 151;
        }

        Rect picture() {
            return between(box.x() + pad(), split() - 2);
        }

        Rect terms() {
            return between(split(), box.right() - pad());
        }
    }

    private final Map<Integer, Long> owned = new HashMap<>();
    private List<Order> orders = List.of();
    private List<Note> notes = List.of();
    private List<Cell> cells = List.of();
    private Sizes sizes = Sizes.NARROW;
    private Rect title = new Rect(0, 0, 0, 0);
    private Rect board = title;
    private Rect hint = title;
    private boolean mineOnly;
    private boolean enabled;

    /** Only the menu as every known server sends it; "Economy unavailable" and unknown items keep the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        List<MenuEntry> cards = entries.stream().filter(entry -> entry.slot() < PLACES).toList();
        boolean known = entries.stream().filter(entry -> entry.slot() >= PLACES)
                .allMatch(entry -> CONTROLS.getOrDefault(entry.slot(), List.of()).contains(MenuPainter.clean(entry.name())));
        return known && Stream.of(MINE, BACK, CREATE).allMatch(slot -> entry(entries, slot) != null) && !cards.isEmpty()
                && (none(cards) || cards.stream().allMatch(entry -> Order.of(entry) != null));
    }

    private static boolean none(List<MenuEntry> cards) {
        return cards.size() == 1 && cards.getFirst().slot() == EMPTY && MenuPainter.clean(cards.getFirst().name()).equals(NO_ORDERS)
                && cards.getFirst().lore().isBlank();
    }

    @Nullable
    private static MenuEntry entry(List<MenuEntry> entries, int slot) {
        return entries.stream().filter(entry -> entry.slot() == slot).findFirst().orElse(null);
    }

    private static boolean named(List<MenuEntry> entries, int slot, String name) {
        MenuEntry entry = entry(entries, slot);
        return entry != null && MenuPainter.clean(entry.name()).equals(name);
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        owned.clear();
        orders = entries.stream().filter(entry -> entry.slot() < PLACES).map(Order::of).filter(Objects::nonNull).toList();
        mineOnly = named(entries, MINE, MINE_ON);
        enabled = named(entries, CREATE, NEW_ORDER);
        sizes = Sizes.of(area);

        List<Cell> placed = new ArrayList<>();
        Rect create = new Rect(area.right() - sizes.create(), area.y(), sizes.create(), sizes.head());
        Rect mine = new Rect(create.x() - sizes.gap() - sizes.mine(), area.y(), sizes.mine(), sizes.head());
        placed.add(cell(MINE, mine));
        placed.add(cell(CREATE, create));
        title = new Rect(area.x(), area.y(), mine.x() - sizes.gap() - area.x(), sizes.head());
        Rect foot = new Rect(area.x(), area.bottom() - sizes.foot(), area.width(), sizes.foot());
        board = new Rect(area.x(), title.bottom() + sizes.gap(), area.width(), foot.y() - 2 * sizes.gap() - title.bottom());

        int edge = sizes.frame() + sizes.pad();
        Rect inner = new Rect(board.x() + edge, board.y() + edge, board.width() - 2 * edge, board.height() - 2 * edge);
        int between = sizes.between();
        int columns = Math.clamp((inner.width() + between) / (sizes.leastColumn() + between), 1, MAX_COLUMNS);
        int rows = Math.clamp((inner.height() + between) / (LEAST_ROW + between), 1, MAX_ROWS);
        int pages = Math.max(1, Math.ceilDiv(orders.size(), columns * rows));
        int current = Math.clamp(page, 0, pages - 1);
        List<Note> shown = new ArrayList<>();
        for (int i = 0; i < columns * rows && current * columns * rows + i < orders.size(); i++) {
            int left = inner.x() + i % columns * (inner.width() + between) / columns;
            int right = inner.x() + (i % columns + 1) * (inner.width() + between) / columns - between;
            int top = inner.y() + i / columns * (inner.height() + between) / rows;
            int bottom = inner.y() + (i / columns + 1) * (inner.height() + between) / rows - between;
            Note note = new Note(orders.get(current * columns * rows + i), new Rect(left, top, right - left, bottom - top));
            shown.add(note);
            placed.add(cell(note.order().slot(), note.box()));
        }
        notes = List.copyOf(shown);
        Rect pager = placeFoot(placed, entries, foot, current, pages);
        cells = List.copyOf(placed);
        return new MenuLayout(cells, current, pages, pager);
    }

    // The server turns 45 orders at once, so its buttons wait at the ends of the local pages. Their room stays free.
    @Nullable
    private Rect placeFoot(List<Cell> placed, List<MenuEntry> entries, Rect row, int page, int pages) {
        int gap = sizes.gap();
        int right = row.right();
        placed.add(cell(BACK, new Rect(row.x(), row.y(), sizes.back(), row.height())));
        if (entry(entries, NEXT_PAGE) != null) {
            if (page == pages - 1) {
                placed.add(cell(NEXT_PAGE, new Rect(right - sizes.turn(), row.y(), sizes.turn(), row.height())));
            }
            right -= sizes.turn() + gap;
        }
        Rect pager = null;
        if (pages > 1) {
            pager = new Rect(right - PAGER, row.y() + (row.height() - FlatButton.HEIGHT) / 2, PAGER, FlatButton.HEIGHT);
            right -= PAGER + gap;
        }
        if (entry(entries, PREVIOUS_PAGE) != null) {
            if (page == 0) {
                placed.add(cell(PREVIOUS_PAGE, new Rect(right - sizes.turn(), row.y(), sizes.turn(), row.height())));
            }
            right -= sizes.turn() + gap;
        }
        int left = row.x() + sizes.back() + gap;
        hint = new Rect(left, row.y(), right - left, row.height());
        return pager;
    }

    private static Cell cell(int slot, Rect box) {
        return new Cell(slot, box.x(), box.y(), box.width(), box.height());
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        boolean off = slot == CREATE && !enabled;
        return !shift && !off && cells.stream().anyMatch(cell -> cell.slot() == slot) ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (id == MINE) {
            return List.of("My orders only", mineOnly ? "On" : "Off");
        }
        Order order = notes.stream().map(Note::order).filter(shown -> shown.slot() == id).findFirst().orElse(null);
        if (order == null) {
            return List.of();
        }
        long have = owned(order, stacks);
        return Stream.of(order.name(), order.own() ? "Your order" : order.buyer() + " wants this", "Still wanted: " + number(order.left()),
                "Pays " + order.price() + " each", order.progress(), have > 0 ? "You have " + number(have) : "",
                order.own() ? "Cancel this order" : "Sell to this order").filter(line -> !line.isEmpty()).toList();
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        new Painter(g, UiFonts.select(font), stacks, pointed).draw();
    }

    // Counted once per layout, because the menu is arranged again when anything in the inventory changes.
    private long owned(Order order, IntFunction<ItemStack> stacks) {
        return order.own() ? 0 : owned.computeIfAbsent(order.slot(), slot -> count(stacks.apply(slot), stacks));
    }

    // Like the server: only items without any difference count, in the 36 places it takes them from.
    private static long count(ItemStack icon, IntFunction<ItemStack> stacks) {
        List<Component> lore = icon.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
        if (lore.size() < Order.FACTS) {
            return 0;
        }
        ItemStack wanted = icon.copy();
        wanted.set(DataComponents.LORE, new ItemLore(List.copyOf(lore.subList(0, lore.size() - Order.FACTS))));
        long count = 0;
        for (int slot = INVENTORY; slot < INVENTORY + INVENTORY_SLOTS; slot++) {
            ItemStack stack = stacks.apply(slot);
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, wanted)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    // On its own every fill is a draw call; this makes it one for the whole part.
    @SuppressWarnings("deprecation")
    private static void together(GuiGraphics g, Runnable fills) {
        g.drawManaged(fills);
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
            board();
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                boolean hovered = cell.slot() == pointed;
                switch (cell.slot()) {
                    case MINE -> mine(box, hovered);
                    case CREATE -> create(box, hovered);
                    case BACK -> ShopArt.button(g, font, box, Icon.BACK, List.of("Back"), Look.QUIET, hovered);
                    case PREVIOUS_PAGE -> ShopArt.button(g, font, box, Icon.LEFT, List.of("Previous", "Prev"), Look.QUIET, hovered);
                    case NEXT_PAGE -> ShopArt.button(g, font, box, Icon.RIGHT, List.of("Next"), Look.QUIET, hovered);
                    default -> {
                    }
                }
            }
            notes.forEach(this::note);
            if (orders.isEmpty()) {
                nothing();
            } else {
                hint();
            }
        }

        private void heading() {
            List<String> names = mineOnly ? List.of("Your buy orders", "Your orders") : List.of("Players want these", TITLE);
            for (String name : names) {
                float scale = ShopArt.scaleFor(font, name, title.width(), TITLES);
                if (scale > 0) {
                    ShopArt.text(g, font, name, title.x(), title.y() + (int) (title.height() - GLYPH * scale) / 2, scale, UiPalette.TEXT);
                    return;
                }
            }
        }

        private void mine(Rect box, boolean hovered) {
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered || mineOnly ? UiPalette.CYAN : 0);
            boolean low = box.height() < 20;
            int height = low ? 8 : 10;
            Rect track = new Rect(box.right() - 5 - 2 * height, box.y() + (box.height() - height) / 2, 2 * height, height);
            ShopArt.panel(g, track, UiPalette.BACKDROP, mineOnly ? UiPalette.CYAN : UiPalette.BORDER);
            int knob = height - 4;
            int at = mineOnly ? track.right() - 2 - knob : track.x() + 2;
            ShopArt.panel(g, new Rect(at, track.y() + 2, knob, knob), mineOnly ? UiPalette.CYAN : UiPalette.MUTED, 0);

            int left = box.x() + 4;
            if (!low) {
                ShopArt.item(g, font, stacks.apply(MINE), left, box.y() + (box.height() - SPRITE) / 2, 1, 0, 0);
                left += SPRITE + 3;
            }
            String label = ShopArt.fitting(font, List.of("My orders only", "My orders", "Mine"), track.x() - 3 - left);
            ShopArt.text(g, font, label, left, middle(box), 1, mineOnly ? UiPalette.CYAN : UiPalette.TEXT);
        }

        private void create(Rect box, boolean hovered) {
            if (enabled) {
                ShopArt.button(g, font, box, Icon.PLUS, List.of(NEW_ORDER, "New order", "New"), Look.PRIMARY, hovered);
            } else {
                ShopArt.button(g, font, box, null, List.of(DISABLED, "New orders off", "Disabled"), Look.OFF, false);
            }
        }

        private void board() {
            int frame = sizes.frame();
            Rect wall = new Rect(board.x() + frame, board.y() + frame, board.width() - 2 * frame, board.height() - 2 * frame);
            if (wall.width() == 0 || wall.height() == 0) {
                return;
            }
            together(g, () -> {
                g.fill(board.x(), board.y(), board.right(), board.bottom(), PLANK);
                g.fill(board.x(), board.y(), board.right(), board.y() + 1, PLANK_LIGHT);
                g.fill(board.x(), board.bottom() - 1, board.right(), board.bottom(), PLANK_DARK);
                g.fill(wall.x(), wall.y(), wall.right(), wall.bottom(), WALL);
                for (int y = wall.y() + GRAIN; y < wall.bottom(); y += GRAIN) {
                    g.fill(wall.x(), y, wall.right(), y + 1, WALL_LINE);
                }
                if (sizes.pad() > 2) {
                    for (Note note : notes) {
                        Rect box = note.box();
                        g.fill(box.x() + 2, box.y() + 3, box.right() + 2, box.bottom() + 3, SHADOW);
                    }
                }
            });
        }

        private void note(Note note) {
            Order order = note.order();
            Rect box = note.box();
            boolean hovered = pointed == order.slot();
            long have = owned(order, stacks);
            int edge = order.own() ? UiPalette.CYAN : have > 0 ? UiPalette.GREEN : 0;
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered ? UiPalette.CYAN : edge);

            int pad = note.pad();
            int face = note.face();
            ShopArt.head(g, font, order.buyer(), box.x() + pad, box.y() + pad, face);
            int left = box.x() + pad + face + (note.roomy() ? 4 : 3);
            line(order.own() ? List.of("You want") : List.of(order.buyer() + " wants", order.buyer()), left, box.y() + pad + (face - GLYPH) / 2,
                    box.right() - pad - left, order.own() ? UiPalette.CYAN : UiPalette.MUTED);

            picture(note.picture(), stacks.apply(order.slot()), edge == 0 ? UiPalette.GOLD : edge);
            terms(note);
            line(List.of(order.name()), box.x() + pad, note.name(), box.width() - 2 * pad, UiPalette.TEXT);
            ShopArt.bar(g, note.bar(), (double) order.got() / order.total(), order.own() ? UiPalette.CYAN : UiPalette.GOLD);
            if (note.roomy()) {
                progress(note, have);
            }
        }

        private void picture(Rect room, ItemStack stack, int color) {
            int most = Math.min(room.width(), room.height());
            if (most <= 0) {
                return;
            }
            int cx = room.x() + room.width() / 2;
            int cy = room.y() + room.height() / 2;
            ShopArt.glow(g, cx, cy, most / 2, color);
            for (float scale : PICTURES) {
                int size = Math.round(SPRITE * scale);
                if (size <= most) {
                    ShopArt.item(g, font, stack, cx - size / 2, cy - size / 2, scale, 0, 0);
                    return;
                }
            }
        }

        private void terms(Note note) {
            Rect room = note.terms();
            if (room.width() <= 6 || room.height() == 0) {
                return;
            }
            int plate = note.large() ? 18 : note.roomy() ? 14 : GLYPH;
            int gap = note.large() ? 5 : note.roomy() ? 3 : 2;
            String left = number(note.order().left());
            float scale = Math.min(NUMBERS[NUMBERS.length - 1], (float) room.width() / font.width(left));
            for (float larger : NUMBERS) {
                if (font.width(left) * larger <= room.width() && GLYPH * larger + gap + plate <= room.height()) {
                    scale = larger;
                    break;
                }
            }
            int number = Math.round(GLYPH * scale);
            int top = room.y() + (room.height() - number - gap - plate) / 2;
            int width = Math.round(font.width(left) * scale);
            ShopArt.text(g, font, left, room.x() + (room.width() - width) / 2, top, scale, UiPalette.TEXT);
            Rect price = new Rect(room.x(), top + number + gap, room.width(), plate);
            if (note.roomy()) {
                ShopArt.panel(g, price, UiPalette.BACKDROP, 0);
                price = new Rect(price.x() + 3, price.y(), price.width() - 6, plate);
            }
            price(Money.of(note.order().price()).amount(), price);
        }

        // It always says "each": next to the number of items a bare amount would read as the total.
        private void price(String amount, Rect room) {
            int coin = Icon.COIN.width() + PRICE_GAP;
            int width = font.width(amount + " each");
            for (float scale : PRICES) {
                if (coin + width * scale <= room.width()) {
                    price(amount, room, coin, scale);
                    return;
                }
                if (width * scale <= room.width()) {
                    price(amount, room, 0, scale);
                    return;
                }
            }
            price(amount, room, 0, (float) room.width() / width);
        }

        private void price(String amount, Rect room, int coin, float scale) {
            int left = room.x() + (int) (room.width() - coin - font.width(amount + " each") * scale) / 2;
            int top = room.y() + Math.round((room.height() - GLYPH * scale) / 2);
            if (coin > 0) {
                ShopArt.icon(g, Icon.COIN, left, room.y() + (room.height() - Icon.COIN.height()) / 2, 1, UiPalette.GOLD);
            }
            ShopArt.text(g, font, amount, left + coin, top, scale, UiPalette.GOLD);
            ShopArt.text(g, font, "each", left + coin + (int) (font.width(amount + " ") * scale), top, scale, UiPalette.MUTED);
        }

        private void progress(Note note, long have) {
            Order order = note.order();
            Rect bar = note.bar();
            List<String> lefts = List.of(order.progress(), number(order.got()) + " of " + number(order.total()), "");
            List<String> rights = order.own() ? List.of("Cancel")
                    : have > 0 ? List.of("You have " + number(have), "Have " + number(have), "") : List.of("");
            // First both facts, if need be shorter, and only then one of them alone.
            for (List<String> choice : List.of(lefts.subList(0, 2), lefts.subList(2, 3))) {
                for (String right : rights) {
                    for (String left : choice) {
                        int gap = left.isEmpty() || right.isEmpty() ? 0 : 6;
                        if ((left.isEmpty() && right.isEmpty()) || font.width(left) + gap + font.width(right) > bar.width()) {
                            continue;
                        }
                        ShopArt.text(g, font, left, bar.x(), note.progress(), 1, UiPalette.MUTED);
                        ShopArt.text(g, font, right, bar.right() - font.width(right), note.progress(), 1,
                                order.own() ? UiPalette.RED : UiPalette.GREEN);
                        return;
                    }
                }
            }
        }

        private void nothing() {
            String text = mineOnly ? "You have no open orders" : NO_ORDERS;
            int picture = board.height() >= 160 ? 3 : board.height() >= 80 ? 2 : 0;
            int size = picture * SPRITE;
            int cx = board.x() + board.width() / 2;
            int top = board.y() + (board.height() - size - 2 * GLYPH - 12) / 2;
            if (picture > 0) {
                ShopArt.glow(g, cx, top + size / 2, size / 2 + 4, UiPalette.CYAN);
                ShopArt.item(g, font, stacks.apply(CREATE), cx - size / 2, top, picture, 0, 0);
            }
            centered(text, cx, top + size + 6, UiPalette.TEXT);
            if (enabled) {
                centered(ShopArt.fitting(font, List.of("Need something? Place a new buy order", "Place one with the button above"),
                        board.width() - 2 * SPRITE), cx, top + size + 6 + GLYPH + 6, UiPalette.MUTED);
            }
        }

        private void hint() {
            boolean explained = notes.isEmpty() || notes.getFirst().roomy();
            boolean green = !explained && notes.stream().anyMatch(note -> owned(note.order(), stacks) > 0);
            List<String> texts = mineOnly ? List.of("Click an order to cancel it", "Click to cancel")
                    : green ? List.of("Green: you have this item", "Green: you have it") : List.of("Click an order to sell to it", "Click to sell");
            String text = ShopArt.fitting(font, texts, hint.width());
            ShopArt.text(g, font, text, hint.right() - font.width(text), middle(hint), 1, UiPalette.MUTED);
        }

        /** The first text at full size or a little smaller, then the next one; the last one is cut. */
        private void line(List<String> longestFirst, int left, int top, int room, int color) {
            for (String value : longestFirst) {
                float scale = ShopArt.scaleFor(font, value, room, TEXTS);
                if (scale > 0) {
                    ShopArt.text(g, font, value, left, top + Math.round(GLYPH * (1 - scale) / 2), scale, color);
                    return;
                }
            }
            int head = room - font.width(ELLIPSIS);
            if (head >= 0) {
                ShopArt.text(g, font, font.plainSubstrByWidth(longestFirst.getLast(), head).stripTrailing() + ELLIPSIS, left, top, 1, color);
            }
        }

        private void centered(String value, int cx, int top, int color) {
            ShopArt.text(g, font, value, cx - font.width(value) / 2, top, 1, color);
        }

        private static int middle(Rect box) {
            return box.y() + (box.height() - GLYPH + 1) / 2;
        }
    }
}
