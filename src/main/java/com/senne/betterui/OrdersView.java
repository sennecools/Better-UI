package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.State;
import com.senne.betterui.Ui.Type;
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
    private static final int PRICE_GAP = 3;
    private static final int GRAIN = 8;
    private static final int WIDE_LINE = 12;
    private static final float[] PICTURES = {3, 2.5F, 2, 1.5F, 1};
    private static final float[] NUMBERS = {3, 2, 1.5F, 1};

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

    /** The measures of the board for one size of the window, and the widths of the two buttons above it. */
    private record Sizes(int frame, int pad, int between, int leastColumn, int create, int mine) {
        private static final Sizes LARGE = new Sizes(4, 4, 8, 124, 112, 138);
        private static final Sizes MEDIUM = new Sizes(4, 4, 4, 124, 112, 138);
        private static final Sizes SMALL = new Sizes(2, 2, 4, 100, 74, 88);
        private static final Sizes NARROW = new Sizes(2, 2, 4, 100, 62, 58);

        static Sizes of(Rect area) {
            return area.width() >= 600 && area.height() >= 320 ? LARGE : area.width() >= 480 && area.height() >= 200 ? MEDIUM
                    : area.width() >= 300 ? SMALL : NARROW;
        }
    }

    /** The parts of a note from top to bottom; what is left between them is for the picture and the number. */
    private record Note(Order order, Rect box) {
        private static final int LARGE_FROM = 120;
        private static final int ROOMY_FROM = 80;
        private static final int LARGE_PLATE = 16;
        private static final int PLATE_INSET = 3;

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

        // Only a large note has the height for a price over its whole width.
        private Rect plate() {
            return new Rect(box.x() + pad(), name() - 2 - LARGE_PLATE, box.width() - 2 * pad(), LARGE_PLATE);
        }

        private Rect between(int left, int right) {
            int top = box.y() + pad() + face() + 2;
            return new Rect(left, top, right - left, (large() ? plate().y() : name()) - 2 - top);
        }

        private int split() {
            return box.x() + box.width() * 2 / 5;
        }

        Rect picture() {
            return between(box.x() + pad(), split() - 2);
        }

        Rect terms() {
            return between(split(), box.right() - pad());
        }

        int priceRoom() {
            return (large() ? plate() : terms()).width() - (roomy() ? 2 * PLATE_INSET : 0);
        }
    }

    /** How the notes write their price, the best first. It always says "each": a bare amount would read as the total. */
    private enum Pricing {
        COIN_AND_UNIT, COIN, AMOUNT;

        String amount(Money price) {
            return this == COIN_AND_UNIT ? FormFrame.words(price).getFirst() : price.amount();
        }

        int lead() {
            return this == AMOUNT ? 0 : Icon.COIN.width() + PRICE_GAP;
        }

        int width(Font font, Money price) {
            return lead() + font.width(amount(price) + " each");
        }

        boolean fits(Font font, Note note) {
            return width(font, Money.of(note.order().price())) <= note.priceRoom();
        }

        /** The same for all notes; a price that fits in no way is only in the tooltip and does not count. */
        static Pricing of(Font font, List<Note> notes) {
            List<Note> priced = notes.stream().filter(note -> AMOUNT.fits(font, note)).toList();
            return Stream.of(values()).filter(pricing -> priced.stream().allMatch(note -> pricing.fits(font, note))).findFirst().orElse(AMOUNT);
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
    private int previousPage = NONE;
    private int nextPage = NONE;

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
        previousPage = entry(entries, PREVIOUS_PAGE) == null ? NONE : PREVIOUS_PAGE;
        nextPage = entry(entries, NEXT_PAGE) == null ? NONE : NEXT_PAGE;
        sizes = Sizes.of(area);
        PageFrame frame = PageFrame.of(area);
        int gap = frame.size().gap;

        List<Cell> placed = new ArrayList<>();
        title = frame.title();
        Rect create = new Rect(area.right() - sizes.create(), area.y(), sizes.create(), title.height());
        Rect mine = new Rect(create.x() - gap - sizes.mine(), area.y(), sizes.mine(), title.height());
        placed.add(cell(MINE, mine));
        placed.add(cell(CREATE, create));
        title = new Rect(area.x(), area.y(), mine.x() - gap - area.x(), title.height());
        board = new Rect(area.x(), title.bottom() + gap, area.width(), frame.body().bottom() - gap - title.bottom());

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
        Rect back = frame.back();
        placed.add(cell(BACK, back));
        // The server turns 45 orders at once; the menu asks for that at the ends of the local pages.
        Rect pager = pages > 1 || previousPage != NONE || nextPage != NONE ? frame.pager() : null;
        int left = back.right() + gap;
        hint = new Rect(left, back.y(), (pager == null ? area.right() : pager.x() - gap) - left, back.height());
        cells = List.copyOf(placed);
        return new MenuLayout(cells, current, pages, pager);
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
    public int serverPage(boolean next) {
        return next ? nextPage : previousPage;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        boolean off = slot == CREATE && !enabled;
        boolean here = slot == previousPage || slot == nextPage || cells.stream().anyMatch(cell -> cell.slot() == slot);
        return !shift && !off && here ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    @Override
    @Nullable
    public OfferTooltip.Card offerCard(int id, IntFunction<ItemStack> stacks) {
        Order order = orders.stream().filter(candidate -> candidate.slot() == id).findFirst().orElse(null);
        return order == null ? null : OfferTooltip.order(id, order.name(), order.price(), order.left(), order.got(),
                owned(order, stacks), order.own() ? "" : order.buyer(), order.own() ? "to cancel your order" : "to sell to this order");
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
        private final Pricing pricing;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
            this.pricing = Pricing.of(font, notes);
        }

        void draw() {
            List<String> titles = mineOnly ? List.of("Your buy orders", "Your orders") : List.of("Players want these", TITLE);
            Ui.text(g, font, wording(titles, title.width()), title, Type.TITLE, Align.LEFT, UiPalette.TEXT);
            board();
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                boolean hovered = cell.slot() == pointed;
                switch (cell.slot()) {
                    case MINE -> mine(box, hovered);
                    case CREATE -> create(box, hovered);
                    case BACK -> Ui.back(g, font, box, hovered);
                    default -> {
                    }
                }
            }
            for (int i = 0; i < notes.size(); i++) {
                Note note = notes.get(i);
                try (Motion.Scope moving = Motion.card(g, note.box(), i, pointed == note.order().slot())) {
                    note(note);
                }
            }
            if (orders.isEmpty()) {
                nothing();
            } else {
                hint();
            }
        }

        private void mine(Rect box, boolean hovered) {
            Ui.card(g, box, State.PLAIN, hovered);
            Rect toggle = new Rect(box.right() - Ui.SMALL - Ui.SWITCH_WIDTH, box.y() + (box.height() - Ui.SWITCH_HEIGHT) / 2,
                    Ui.SWITCH_WIDTH, Ui.SWITCH_HEIGHT);
            Ui.toggle(g, toggle, mineOnly, true, hovered);
            int left = box.x() + Ui.SMALL;
            if (box.height() >= Ui.Button.NORMAL.height) {
                ShopArt.item(g, font, stacks.apply(MINE), left, box.y() + (box.height() - SPRITE) / 2, 1, 0, 0);
                left += SPRITE + Ui.TIGHT;
            }
            Rect label = new Rect(left, box.y(), toggle.x() - Ui.TIGHT - left, box.height());
            Ui.text(g, font, wording(List.of("My orders only", "My orders", "Mine"), label.width()), label, Type.BODY, Align.LEFT, UiPalette.TEXT);
        }

        private void create(Rect box, boolean hovered) {
            if (enabled) {
                Ui.button(g, font, box, Icon.PLUS, List.of(NEW_ORDER, "New order", "New"), Look.PRIMARY, hovered);
            } else {
                Ui.button(g, font, box, null, List.of(DISABLED, "New orders off", "Disabled"), Look.OFF, false);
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
            Ui.card(g, box, have > 0 ? State.DONE : State.PLAIN, hovered);

            int pad = note.pad();
            int face = note.face();
            ShopArt.head(g, font, order.buyer(), box.x() + pad, box.y() + pad, face);
            int left = box.x() + pad + face + Ui.SMALL;
            Rect buyer = new Rect(left, box.y() + pad, box.right() - pad - left, face);
            Ui.text(g, font, wording(order.own() ? List.of("You want") : List.of(order.buyer() + " wants", order.buyer()), buyer.width()), buyer,
                    Type.BODY, Align.LEFT, order.own() ? UiPalette.CYAN : UiPalette.MUTED);

            picture(note.picture(), stacks.apply(order.slot()), have > 0 ? UiPalette.GREEN : UiPalette.GOLD);
            terms(note);
            Ui.text(g, font, order.name(), new Rect(box.x() + pad, note.name(), box.width() - 2 * pad, GLYPH), Type.BODY, Align.LEFT, UiPalette.TEXT);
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
            int plate = note.large() ? 0 : note.roomy() ? 14 : GLYPH;
            int gap = note.large() ? 0 : note.roomy() ? 3 : 2;
            String left = number(note.order().left());
            float scale = 0;
            for (float larger : NUMBERS) {
                if (font.width(left) * larger <= room.width() && GLYPH * larger + gap + plate <= room.height()) {
                    scale = larger;
                    break;
                }
            }
            int number = Math.round(GLYPH * Math.max(1, scale));
            int top = room.y() + (room.height() - number - gap - plate) / 2;
            if (scale > 0) {
                int width = Math.round(font.width(left) * scale);
                ShopArt.text(g, font, left, room.x() + (room.width() - width) / 2, top, scale, UiPalette.TEXT);
            }
            price(note, note.large() ? note.plate() : new Rect(room.x(), top + number + gap, room.width(), plate));
        }

        private void price(Note note, Rect plate) {
            if (!pricing.fits(font, note)) {
                return;
            }
            if (note.roomy()) {
                ShopArt.panel(g, plate, UiPalette.BACKDROP, 0);
            }
            Money price = Money.of(note.order().price());
            String amount = pricing.amount(price);
            int left = plate.x() + (plate.width() - pricing.width(font, price)) / 2;
            int top = plate.y() + (plate.height() - GLYPH) / 2;
            if (pricing.lead() > 0) {
                ShopArt.icon(g, Icon.COIN, left, top, 1, UiPalette.GOLD);
                left += pricing.lead();
            }
            ShopArt.text(g, font, amount, left, top, 1, UiPalette.GOLD);
            ShopArt.text(g, font, "each", left + font.width(amount + " "), top, 1, UiPalette.MUTED);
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
            int scale = board.height() >= 160 ? 3 : board.height() >= 80 ? 2 : 0;
            int size = scale * SPRITE;
            int cx = board.x() + board.width() / 2;
            int top = board.y() + (board.height() - size - 2 * GLYPH - 3 * Ui.SMALL) / 2;
            if (scale > 0) {
                ShopArt.glow(g, cx, top + size / 2, size / 2 + Ui.SMALL, UiPalette.CYAN);
                ShopArt.item(g, font, stacks.apply(CREATE), cx - size / 2, top, scale, 0, 0);
            }
            Rect line = new Rect(board.x() + SPRITE, top + size + Ui.SMALL, board.width() - 2 * SPRITE, WIDE_LINE);
            Ui.text(g, font, mineOnly ? "You have no open orders" : NO_ORDERS, line, Type.HEADING, Align.CENTER, UiPalette.TEXT);
            if (enabled) {
                String help = wording(List.of("Need something? Place a new buy order", "Place one with the button above"), line.width());
                Ui.text(g, font, help, new Rect(line.x(), line.bottom(), line.width(), WIDE_LINE), Type.BODY, Align.CENTER, UiPalette.MUTED);
            }
        }

        private void hint() {
            boolean explained = notes.isEmpty() || notes.getFirst().roomy();
            boolean green = !explained && notes.stream().anyMatch(note -> owned(note.order(), stacks) > 0);
            List<String> texts = mineOnly ? List.of("Click an order to cancel it", "Click to cancel")
                    : green ? List.of("Green: you have this item", "Green: you have it") : List.of("Click an order to sell to it", "Click to sell");
            Ui.text(g, font, Ui.fitting(font, texts, hint.width()), hint, Type.BODY, Align.LEFT, UiPalette.MUTED);
        }

        private String wording(List<String> longestFirst, int room) {
            String fitting = Ui.fitting(font, longestFirst, room);
            return fitting.isEmpty() ? longestFirst.getLast() : fitting;
        }
    }
}
