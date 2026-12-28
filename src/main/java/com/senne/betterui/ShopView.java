package com.senne.betterui;

import com.mojang.authlib.GameProfile;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopFacts.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The marketplace and player shops: the chosen listing on a stall, a grid of listings beside it and the controls around them. */
final class ShopView implements MenuView {
    static final int ACTION = FIRST_VIRTUAL;
    static final int PICTURE = FIRST_VIRTUAL + 1;
    static final int MAX_COLUMNS = 4;
    static final int MAX_ROWS = 3;

    private static final int NONE = -1;
    private static final int SHOPS = 36;
    private static final int CATEGORIES = 37;
    private static final int SORT = 38;
    private static final int SEARCH = 39;
    private static final int FAVORITES = 40;
    private static final int FEATURED = 41;
    private static final int ORDERS = 42;
    private static final int ADMIN = 43;
    private static final int FAVORITE = 44;
    private static final int PREVIOUS_PAGE = 45;
    private static final int BACK = 46;
    private static final int INBOX = 47;
    private static final int BALANCE = 49;
    private static final int MY_SHOP = 51;
    private static final int NEXT_PAGE = 53;
    private static final List<Integer> FILTERS = List.of(CATEGORIES, SORT, FAVORITES, FEATURED, FAVORITE);
    private static final List<Integer> LINKS = List.of(BACK, SHOPS, ORDERS, INBOX, MY_SHOP, ADMIN);

    private static final int WIDE_FROM = 500;
    private static final int LARGE_FROM = 320;
    private static final int MEDIUM_FROM = 200;
    private static final int MIN_SIDE = 76;
    private static final int MIN_SEARCH = 100;
    private static final int FIND_ROOM = 18;
    private static final int ICON_BUTTON = 17;
    private static final int TIGHT_GAP = 2;
    private static final int MAX_SORT = 64;
    private static final int LEAST_BALANCE = 44;
    private static final int BACK_WIDTH = 60;
    private static final int MAX_LINK = 98;
    private static final int PAGE_BUTTON = 62;
    private static final int SMALL_PAGE_BUTTON = 20;
    private static final int PAGER = 90;
    private static final int GAP = 4;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int SMALL_ICON = 12;

    private static final int MIN_CARD_WIDTH = 42;
    private static final int MIN_CARD_HEIGHT = 26;
    private static final int FULL_CARD = 80;
    private static final int NAMED_CARD = 50;
    private static final int STATE_LINE = 15;
    private static final int CARD_GLOW = 26;
    private static final float[] CARD_SCALES = {2.5F, 2, 1.5F, 1};
    private static final float SOLD_OUT_SHADE = 0.65F;

    private static final int STALL_FROM = 160;
    private static final int STALL_WIDTH = 140;
    private static final int LARGE_STALL = 250;
    private static final int STRIPE = 20;
    private static final int BOARD = 8;
    private static final int SEAM = 32;
    private static final int SHELF = 12;
    private static final int MAX_PICTURE = 5;

    private static final int BRIEF_SCALE = 3;
    private static final int BRIEF_LINES = 6;
    // The name, the amount, both prices and the stock.
    private static final int BUNDLE_LINES = 5;
    private static final int MAX_NAME_LINES = 3;

    private static final int ACTIVE_FILL = 0xFF16303F;
    private static final int WALL = 0xFF211912;
    private static final int WALL_LINE = 0xFF17110C;
    private static final int WOOD = 0xFF6B4E2E;
    private static final int WOOD_LIGHT = 0xFF8A6A45;
    private static final int WOOD_DARK = 0xFF3B2A1A;
    private static final int YELLOW_CLOTH = 0xFFF9C629;
    private static final int BLUE_CLOTH = 0xFF3AB3DA;
    private static final int WHITE_CLOTH = 0xFFE9ECEC;
    private static final int CLOTH_LIGHT = 0x3CFFFFFF;
    private static final int CLOTH_SHADE = 0x2D000000;
    private static final int CAST_SHADE = 0x3C000000;

    private static final String ELLIPSIS = "...";
    private static final String BALANCE_PREFIX = "Balance: ";
    private static final List<String> NEXT_STEP = List.of("Next: choose how many", "Next: how many", "How many?");
    private static final Map<String, String> SORTS = Map.of("Newest", "Newest first", "Price low", "Lowest price",
            "Price high", "Highest price", "Name", "Name A to Z");
    // Above the item icons and below the tooltips.
    private static final int MARK_Z = 200;
    private static final int BEHIND_Z = -60;
    private static final Pattern UNIT = Pattern.compile(" \\D+$");

    /** A listing with what its card shows. What is missing to buy it once is empty when that is nothing or unknown. */
    record Offer(MenuEntry entry, ShopTerms terms, String shop, String seller, String name, String amount, String missing,
                 boolean own, boolean soldOut, boolean featured) {
        private static final Pattern SHOP = Pattern.compile("(.*) \\((.*)\\)");
        private static final Pattern MONEY = Pattern.compile("(\\D*)(\\d[\\d,]*(?:\\.\\d+)?)(?: \\D*)?");
        private static final String SERVER = "Server";
        private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

        @Nullable
        static Offer of(MenuEntry entry) {
            return of(entry, "", "");
        }

        @Nullable
        static Offer of(MenuEntry entry, String balance, String player) {
            ShopTerms terms = ShopTerms.of(entry.lore());
            if (terms == null) {
                return null;
            }
            String line = terms.fact("Shop: ");
            Matcher owned = SHOP.matcher(line);
            boolean matches = owned.matches();
            String seller = matches ? owned.group(2) : "";
            boolean own = !seller.isEmpty() && seller.equals(player) && !seller.equals(SERVER);
            return new Offer(entry, terms, matches ? owned.group(1) : line, seller, MenuPainter.clean(entry.name()),
                    Money.of(terms.price()).amount(), own ? "" : missing(terms.price(), balance), own, terms.soldOut(),
                    terms.facts().contains("Featured"));
        }

        /** Empty as well for amounts in a form this version cannot read. */
        static String missing(String price, String balance) {
            Matcher asked = MONEY.matcher(price);
            Matcher owned = MONEY.matcher(balance);
            if (!asked.matches() || !owned.matches() || !asked.group(1).equals(owned.group(1))) {
                return "";
            }
            BigDecimal gap = number(asked).subtract(number(owned));
            if (gap.signum() <= 0) {
                return "";
            }
            boolean grouped = gap.compareTo(THOUSAND) < 0 || price.contains(",");
            return asked.group(1) + String.format(Locale.ROOT, (grouped ? "%,." : "%.") + gap.scale() + "f", gap);
        }

        private static BigDecimal number(Matcher money) {
            return new BigDecimal(money.group(2).replace(",", ""));
        }

        int slot() {
            return entry.slot();
        }
    }

    /** Pixels of an icon as horizontal lines. */
    private record Mark(int width, int height, List<Rect> runs) {
        static final Mark HEART = of(".##.##.", "#######", "#######", "#######", ".#####.", "..###..", "...#...");
        static final Mark HEART_LINE = of(".##.##.", "#..#..#", "#.....#", "#.....#", ".#...#.", "..#.#..", "...#...");
        static final Mark ORDER = of("#######", ".......", "#####..", ".......", "###....", ".......", "#......");

        static Mark of(Icon icon) {
            return new Mark(icon.width(), icon.height(), icon.runs());
        }

        private static Mark of(String... rows) {
            List<Rect> runs = new ArrayList<>();
            for (int y = 0; y < rows.length; y++) {
                for (int start = rows[y].indexOf('#'); start >= 0; ) {
                    int gap = rows[y].indexOf('.', start);
                    int end = gap < 0 ? rows[y].length() : gap;
                    runs.add(new Rect(start, y, end - start, 1));
                    start = rows[y].indexOf('#', end);
                }
            }
            return new Mark(rows[0].length(), rows.length, List.copyOf(runs));
        }
    }

    /** A button of the server; without a mark it shows the item in its slot. */
    private record Control(int slot, @Nullable Mark mark, int color, List<String> labels, boolean active) {
        static Control of(MenuEntry entry) {
            String name = MenuPainter.clean(entry.name());
            int slot = entry.slot();
            if (name.startsWith("Sort: ")) {
                String order = name.substring("Sort: ".length());
                return new Control(slot, Mark.ORDER, UiPalette.CYAN, List.of(SORTS.getOrDefault(order, order), order), false);
            }
            return switch (name) {
                case "Categories" -> {
                    String category = MenuPainter.Details.parse(entry.lore()).value("Current: ");
                    boolean chosen = !category.isEmpty() && !category.equals("All");
                    yield new Control(slot, null, 0, chosen ? List.of(category) : List.of("All categories", "Categories"), chosen);
                }
                case "Favorites only: off", "Favorites only: on" -> {
                    boolean on = name.endsWith("on");
                    yield new Control(slot, on ? Mark.HEART : Mark.HEART_LINE, UiPalette.GOLD, List.of("Favorite shops", "Favorites"), on);
                }
                case "Featured only: off", "Featured only: on" ->
                        new Control(slot, Mark.of(Icon.STAR), UiPalette.GOLD, List.of("Featured"), name.endsWith("on"));
                case "Add to favorites" ->
                        new Control(slot, Mark.of(Icon.PLUS), UiPalette.GOLD, List.of(name, "Add favorite", "Favorite"), false);
                case "Remove from favorites" ->
                        new Control(slot, Mark.of(Icon.CHECK), UiPalette.GOLD, List.of("Remove favorite", "Unfavorite"), true);
                case "Main menu", "Back" -> new Control(slot, Mark.of(Icon.BACK), UiPalette.MUTED, List.of("Back"), false);
                case "Previous page" -> new Control(slot, Mark.of(Icon.LEFT), UiPalette.CYAN, List.of("Previous", "Prev"), false);
                case "Next page" -> new Control(slot, Mark.of(Icon.RIGHT), UiPalette.CYAN, List.of("Next"), false);
                case "Inbox" -> new Control(slot, Mark.of(Icon.MAIL), UiPalette.CYAN, List.of(name), false);
                case "Buy orders" -> new Control(slot, null, 0, List.of(name, "Orders"), false);
                case "Admin shops" -> new Control(slot, null, 0, List.of(name, "Admin"), false);
                case "Browse shops" -> new Control(slot, null, 0, List.of("Shops"), false);
                default -> new Control(slot, null, 0, MenuLabels.button(name, List.of()), false);
            };
        }

        boolean centered() {
            return slot == BACK || slot == PREVIOUS_PAGE || slot == NEXT_PAGE;
        }
    }

    // The shorter forms go without the label, longest first, so a number keeps all its digits.
    private record Fact(String label, String value, int color, List<String> shorter) {
        Fact(String label, String value, int color, String... shorter) {
            this(label, value, color, List.of(shorter));
        }
    }

    /** Heights of the rows around the listings, and the space between everything. */
    private record Measures(boolean wide, int top, int foot, int rowGap, int columnGap, int cardGap) {
        static Measures of(Rect area) {
            boolean wide = area.width() >= WIDE_FROM;
            int columnGap = wide ? 8 : GAP;
            int cardGap = wide ? 5 : 3;
            if (area.height() >= LARGE_FROM) {
                return new Measures(wide, 21, 28, 8, columnGap, cardGap);
            }
            return area.height() >= MEDIUM_FROM ? new Measures(wide, 18, 20, 6, columnGap, cardGap)
                    : new Measures(wide, FlatButton.HEIGHT, FlatButton.HEIGHT, GAP, columnGap, cardGap);
        }
    }

    private final Supplier<String> player;
    private final Map<Integer, MenuEntry> entries = new LinkedHashMap<>();
    private final Map<Integer, Offer> offers = new LinkedHashMap<>();
    private final Map<Integer, Control> controls = new LinkedHashMap<>();
    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);
    private Measures measures = Measures.of(new Rect(0, 0, 0, 0));
    private Rect grid = new Rect(0, 0, 0, 0);
    private Rect detail = grid;
    private int columns = 1;
    private int rows = 1;
    @Nullable
    private Rect searchBox;
    @Nullable
    private Rect searchFrame;
    @Nullable
    private MenuEntry notice;
    private String balance = "";
    private boolean unmatched;
    @Nullable
    private Offer selected;
    @Nullable
    private Offer armed;

    ShopView() {
        this(ShopView::playerName);
    }

    ShopView(Supplier<String> player) {
        this.player = player;
    }

    private static String playerName() {
        LocalPlayer player = Minecraft.getInstance().player;
        GameProfile profile = player == null ? null : player.getGameProfile();
        return profile == null ? "" : profile.getName();
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        read(entries);
        List<Offer> shown = matching(query);
        unmatched = shown.isEmpty() && !offers.isEmpty();
        measures = Measures.of(area);

        int side = Math.max(MIN_SIDE, area.width() * 31 / 100);
        int left = area.x() + side + measures.columnGap();
        boolean headed = this.entries.containsKey(SEARCH) || !present(FILTERS).isEmpty() || !measures.wide() && this.entries.containsKey(BALANCE);
        int top = headed ? area.y() + measures.top() + measures.rowGap() : area.y();
        boolean serverPaged = this.entries.containsKey(PREVIOUS_PAGE) || this.entries.containsKey(NEXT_PAGE);
        placeGrid(new Rect(left, top, area.right() - left, area.bottom() - top));
        boolean footed = serverPaged || !present(LINKS).isEmpty() || shown.size() > columns * rows;
        if (footed) {
            placeGrid(new Rect(left, top, area.right() - left, area.bottom() - measures.foot() - measures.rowGap() - top));
        }
        detail = new Rect(area.x(), grid.y(), side, grid.height());

        int capacity = columns * rows;
        int pages = Math.max(1, Math.ceilDiv(shown.size(), capacity));
        int current = Math.clamp(page, 0, pages - 1);
        List<Offer> visible = shown.stream().skip((long) current * capacity).limit(capacity).toList();

        // Without a selection the arrow keys start at the first card in this list.
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < visible.size(); i++) {
            cells.add(cell(visible.get(i).slot(), card(i)));
        }
        if (notice != null) {
            cells.add(cell(notice.slot(), grid));
        }
        placeTop(cells, new Rect(area.x(), area.y(), area.width(), measures.top()), side);
        Rect pager = footed
                ? placeFoot(cells, new Rect(area.x(), area.bottom() - measures.foot(), area.width(), measures.foot()), current, pages) : null;
        select(shown, visible);
        placeDetail(cells);
        layout = new MenuLayout(cells, current, pages, pager);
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

    // The arrow keys go straight from a card to its button, which also tells the balance and the terms.
    @Override
    public boolean focusable(int id) {
        return id != PICTURE && id != BALANCE;
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (id == PICTURE && selected != null) {
            return Stream.concat(described(selected).stream(), selected.terms().itemLore().stream()).toList();
        }
        if (id == ACTION && selected != null) {
            String have = balance.isEmpty() || !buyable(selected) ? "" : "You have " + balance;
            return said(actionLabels().getFirst(), confirming() ? NEXT_STEP.getFirst() : "", selected.name(), price(selected), have);
        }
        return offers.get(id) instanceof Offer offer ? described(offer) : List.of();
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        new Painter(g, UiFonts.select(font), stacks, pointed).draw();
    }

    private static List<String> described(Offer offer) {
        String stock = offer.terms().stock();
        String buysAt = offer.terms().fact("Buys at: ");
        return said(offer.name(), price(offer),
                stock.isEmpty() ? "" : offer.soldOut() ? stockForms(offer).getFirst() : stock + " in stock",
                offer.missing().isEmpty() ? "" : offer.missing() + " short", seller(offer).getFirst(),
                buysAt.isEmpty() ? "" : "Shop buys at " + buysAt, offer.own() ? "Yours" : "", offer.featured() ? "Featured" : "");
    }

    private static List<String> said(String... lines) {
        return Stream.of(lines).filter(line -> !line.isEmpty()).toList();
    }

    private static String price(Offer offer) {
        ShopTerms terms = offer.terms();
        return terms.bundleSize() == 1 ? terms.price() + " each"
                : terms.bundleSize() + " items for " + terms.price() + (terms.perItem().isEmpty() ? "" : ", " + terms.perItem() + " each");
    }

    private static List<String> seller(Offer offer) {
        return offer.seller().isEmpty() || offer.shop().contains(offer.seller()) ? List.of(offer.shop())
                : List.of(offer.shop() + ", " + offer.seller(), offer.shop());
    }

    private static List<String> stockForms(Offer offer) {
        String stock = offer.terms().stock();
        if (offer.soldOut()) {
            return stock.equals("0") ? List.of("Out of stock", "Sold out")
                    : List.of(stock + " left, needs " + offer.terms().bundleSize(), "Only " + stock + " left", "Sold out");
        }
        return stock.isEmpty() || stock.equals("Unlimited") ? List.of(stock) : List.of(stock + " in stock", stock + " left", stock);
    }

    private static String number(String money) {
        return UNIT.matcher(money).replaceFirst("");
    }

    private static boolean buyable(Offer offer) {
        return !offer.own() && !offer.soldOut();
    }

    private List<String> actionLabels() {
        if (selected.own()) {
            return List.of("Manage listing", "Manage");
        }
        return selected.soldOut() ? List.of("View listing", "View") : confirming() ? List.of("Confirm") : List.of("Choose amount", "Choose");
    }

    // Nothing can be bought from the player's own or a sold out listing, but their pages still have something to do.
    private int act() {
        if (selected == null) {
            return NONE;
        }
        if (armed == null && buyable(selected)) {
            armed = selected;
            return NONE;
        }
        armed = null;
        return selected.slot();
    }

    private void read(List<MenuEntry> current) {
        entries.clear();
        offers.clear();
        controls.clear();
        notice = null;
        current.forEach(entry -> entries.put(entry.slot(), entry));
        String owned = entries.containsKey(BALANCE) ? MenuPainter.clean(entries.get(BALANCE).name()) : "";
        balance = owned.startsWith(BALANCE_PREFIX) ? owned.substring(BALANCE_PREFIX.length()) : owned;
        String name = player.get();
        for (MenuEntry entry : current) {
            if (entry.role() != MenuKind.Role.CARD) {
                controls.put(entry.slot(), Control.of(entry));
                continue;
            }
            Offer offer = Offer.of(entry, balance, name);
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
                .findFirst().or(() -> visible.stream().filter(Offer::featured).findFirst())
                .orElse(visible.isEmpty() ? null : visible.getFirst());
        if (!Objects.equals(armed, selected)) {
            armed = null;
        }
    }

    private List<Integer> present(List<Integer> slots) {
        return slots.stream().filter(entries::containsKey).toList();
    }

    private void placeTop(List<Cell> cells, Rect row, int side) {
        boolean search = entries.containsKey(SEARCH);
        searchBox = search ? new Rect(row.x(), row.y(), measures.wide() ? side : Math.max(MIN_SEARCH, side), row.height()) : null;
        searchFrame = search && measures.wide()
                ? new Rect(searchBox.x() + FIND_ROOM, row.y(), searchBox.width() - FIND_ROOM, row.height()) : searchBox;
        List<Integer> filters = present(FILTERS);
        if (measures.wide()) {
            Rect room = new Rect(grid.x(), row.y(), grid.width(), row.height());
            int half = edge(room.width(), 2, 1);
            Rect rest = new Rect(room.x() + half, row.y(), room.width() - half, row.height());
            for (int i = 0; i < filters.size(); i++) {
                // The first two always line up with the cards below them.
                boolean shared = filters.size() > MAX_COLUMNS && i >= 2;
                cells.add(cell(filters.get(i), shared ? part(rest, filters.size() - 2, i - 2) : part(room, MAX_COLUMNS, i)));
            }
            return;
        }
        int x = search ? searchBox.right() + GAP : row.x();
        boolean owned = entries.containsKey(BALANCE);
        int icons = (int) filters.stream().filter(slot -> slot != SORT).count() * (ICON_BUTTON + TIGHT_GAP);
        int free = row.right() - x - icons - (owned ? LEAST_BALANCE + TIGHT_GAP : 0);
        for (int slot : filters) {
            int width = slot == SORT ? Math.max(ICON_BUTTON, Math.min(MAX_SORT, free)) : ICON_BUTTON;
            cells.add(cell(slot, new Rect(x, row.y(), width, row.height())));
            x += width + TIGHT_GAP;
        }
        if (owned) {
            cells.add(cell(BALANCE, new Rect(x, row.y(), row.right() - x, row.height())));
        }
    }

    // The server turns 36 listings at once, so its buttons wait at the ends of the local pages. Their room stays free.
    @Nullable
    private Rect placeFoot(List<Cell> cells, Rect row, int page, int pages) {
        int gap = measures.wide() ? 6 : TIGHT_GAP;
        int pageButton = measures.wide() ? PAGE_BUTTON : SMALL_PAGE_BUTTON;
        int right = row.right();
        if (entries.containsKey(NEXT_PAGE)) {
            if (page == pages - 1) {
                cells.add(cell(NEXT_PAGE, new Rect(right - pageButton, row.y(), pageButton, row.height())));
            }
            right -= pageButton + gap;
        }
        Rect pager = null;
        if (pages > 1) {
            pager = new Rect(right - PAGER, row.y() + (row.height() - FlatButton.HEIGHT) / 2, PAGER, FlatButton.HEIGHT);
            right -= PAGER + gap;
        }
        if (entries.containsKey(PREVIOUS_PAGE)) {
            if (page == 0) {
                cells.add(cell(PREVIOUS_PAGE, new Rect(right - pageButton, row.y(), pageButton, row.height())));
            }
            right -= pageButton + gap;
        }
        List<Integer> links = present(LINKS);
        if (links.isEmpty()) {
            return pager;
        }
        boolean back = measures.wide() && links.getFirst() == BACK;
        int equal = links.size() - (back ? 1 : 0);
        int room = right - row.x() - (back ? BACK_WIDTH + gap : 0) - (equal - 1) * gap;
        int width = Math.min(MAX_LINK, Math.max(0, room) / Math.max(1, equal));
        int x = row.x();
        for (int slot : links) {
            int own = back && slot == BACK ? BACK_WIDTH : width;
            cells.add(cell(slot, new Rect(x, row.y(), own, row.height())));
            x += own + gap;
        }
        return pager;
    }

    private void placeDetail(List<Cell> cells) {
        int padding = padding();
        int height = actionHeight();
        Rect action = new Rect(detail.x() + padding, detail.bottom() - padding - height, detail.width() - 2 * padding, height);
        int end = action.y() - GAP;
        if (measures.wide() && entries.containsKey(BALANCE)) {
            cells.add(cell(BALANCE, noteLine(action)));
            end = noteLine(action).y() - 1;
        }
        if (selected != null) {
            cells.add(cell(PICTURE, new Rect(detail.x(), detail.y(), detail.width(), end - detail.y())));
            cells.add(cell(ACTION, action));
        }
    }

    private static Rect noteLine(Rect action) {
        return new Rect(action.x(), action.y() - LINE - 2, action.width(), GLYPH);
    }

    private void placeGrid(Rect room) {
        grid = room;
        columns = Math.clamp((room.width() + measures.cardGap()) / (MIN_CARD_WIDTH + measures.cardGap()), 1, MAX_COLUMNS);
        rows = Math.clamp((room.height() + measures.cardGap()) / (MIN_CARD_HEIGHT + measures.cardGap()), 1, MAX_ROWS);
    }

    private Rect card(int index) {
        Rect across = part(grid, columns, index % columns);
        int top = edge(grid.height(), rows, index / columns);
        return new Rect(across.x(), grid.y() + top, across.width(),
                edge(grid.height(), rows, index / columns + 1) - measures.cardGap() - top);
    }

    private Rect part(Rect row, int count, int index) {
        int left = edge(row.width(), count, index);
        return new Rect(row.x() + left, row.y(), edge(row.width(), count, index + 1) - measures.cardGap() - left, row.height());
    }

    // Spreads the rounding, so the last part always ends at the edge.
    private int edge(int length, int count, int index) {
        return index * (length + measures.cardGap()) / count;
    }

    private boolean stall() {
        return detail.height() >= STALL_FROM && detail.width() >= STALL_WIDTH;
    }

    private boolean largeStall() {
        return stall() && detail.height() >= LARGE_STALL;
    }

    private int padding() {
        return largeStall() ? 12 : stall() ? 8 : GAP;
    }

    private int actionHeight() {
        return largeStall() ? 32 : stall() ? 20 : FlatButton.HEIGHT;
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

    /** A text that is made smaller before a number in it is lost. */
    private record Fitted(String text, int width, float scale) {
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
            if (searchBox != null) {
                ShopArt.panel(g, searchBox, UiPalette.BACKDROP, UiPalette.BORDER);
                if (measures.wide()) {
                    ShopArt.icon(g, Icon.FIND, searchBox.x() + 6, searchBox.y() + (searchBox.height() - Icon.FIND.height()) / 2, 1, UiPalette.CYAN);
                }
            }
            detail();
            for (Cell cell : layout.cells()) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                if (offers.get(cell.slot()) instanceof Offer offer) {
                    card(offer, box);
                } else if (cell.slot() == ACTION) {
                    ShopArt.button(g, font, box, null, actionLabels(), buyable(selected) ? ShopArt.Look.PRIMARY : ShopArt.Look.QUIET,
                            pointed == ACTION);
                } else if (cell.slot() == BALANCE) {
                    balance(box);
                } else if (controls.get(cell.slot()) instanceof Control control) {
                    control(control, box);
                }
            }
            if (notice != null) {
                message(MenuPainter.clean(notice.name()));
            } else if (unmatched) {
                message(searchFrame == null ? "Nothing matches your search" : "Nothing on this page matches, press Enter to search all listings");
            }
        }

        private void control(Control control, Rect box) {
            boolean hovered = control.slot() == pointed;
            ShopArt.panel(g, box, control.active() ? ACTIVE_FILL : hovered ? UiPalette.HOVER : UiPalette.RAISED,
                    hovered || control.active() ? UiPalette.CYAN : 0);
            Mark mark = control.mark();
            int size = mark != null ? mark.width() : Math.min(box.width(), box.height()) >= ICON + 2 ? ICON : SMALL_ICON;
            int room = box.width() - 2 * GAP;
            String beside = ShopArt.fitting(font, control.labels(), room - size - GAP);
            String label = beside.isEmpty() ? ShopArt.fitting(font, control.labels(), room) : beside;
            boolean pictured = !beside.isEmpty() || label.isEmpty();
            int width = (pictured ? size : 0) + (beside.isEmpty() ? 0 : GAP) + font.width(label);
            int spare = (box.width() - width) / 2;
            int left = box.x() + (control.centered() || beside.isEmpty() ? spare : Math.min(2 * GAP, spare));
            if (pictured && mark != null) {
                mark(mark, left, box.y() + (box.height() - mark.height()) / 2, control.color());
            } else if (pictured) {
                ShopArt.item(g, font, stacks.apply(control.slot()), left, box.y() + (box.height() - size) / 2, (float) size / ICON, 0, 0);
            }
            text(label, left + (beside.isEmpty() ? 0 : size + GAP), middle(box), UiPalette.TEXT);
        }

        @SuppressWarnings("deprecation")
        private void mark(Mark mark, int x, int y, int color) {
            // On its own every fill is a draw call.
            g.drawManaged(() -> mark.runs().forEach(run ->
                    g.fill(x + run.x(), y + run.y(), x + run.right(), y + run.bottom(), color)));
        }

        private boolean showsBalance() {
            // The cell keeps its tooltip, so it is never blank while pointed at.
            return entries.containsKey(BALANCE)
                    && (pointed == BALANCE || !ModalShell.showsCoins(g.guiWidth(), g.guiHeight(), font, balance));
        }

        private void balance(Rect box) {
            if (!showsBalance()) {
                return;
            }
            if (measures.wide()) {
                String lack = lackBelow() ? ShopArt.fitting(font, List.of(lack()), box.width() - font.width(balance) - GLYPH) : "";
                text(lack, box.x(), box.y(), UiPalette.ORANGE);
                pair(new Fact(lack.isEmpty() ? "Balance" : "", balance, UiPalette.GOLD, balance), box.x(), box.y(), box.width());
                return;
            }
            Fitted amount = fitted(List.of(balance, number(balance)), box.width() - TIGHT_GAP);
            text(amount, box.right() - amount.width(), middle(box), UiPalette.GOLD);
        }

        private String lack() {
            return selected.missing().isEmpty() || selected.soldOut() ? "" : selected.missing() + " short";
        }

        // What the shop pays keeps its place beside the shop, so what is missing moves to the line above the button.
        private boolean lackBelow() {
            return selected != null && ShopView.this.stall() && !lack().isEmpty() && !selected.terms().fact("Buys at: ").isEmpty();
        }

        private void card(Offer offer, Rect box) {
            boolean current = offer.equals(selected);
            int fill = offer.slot() == pointed ? UiPalette.HOVER : UiPalette.RAISED;
            ShopArt.panel(g, box, fill, current ? UiPalette.CYAN : 0);
            boolean full = box.height() >= FULL_CARD && box.width() >= FULL_CARD;
            boolean named = box.height() >= NAMED_CARD;
            boolean out = offer.soldOut();
            int priceTop = box.bottom() - (full ? 19 : named ? 11 : 9);
            int nameTop = !named ? priceTop : priceTop - (full ? 13 : LINE);
            String state = !full ? "" : offer.own() ? "Yours" : out || offer.missing().isEmpty() ? "" : offer.missing() + " short";
            int top = box.y() + (!state.isEmpty() ? STATE_LINE : named ? 3 : 1);
            int room = nameTop - (named ? 2 : 0) - top;
            int middle = box.x() + box.width() / 2;
            float scale = scale(Math.min(room, box.width() - GAP), CARD_SCALES);
            int size = Math.round(ICON * scale);
            int icon = top + Math.max(0, room - size) / 2;
            if (full && !out) {
                int y = icon + size / 2;
                ShopArt.glow(g, middle, y, Math.min(CARD_GLOW, reach(box, middle, y)), UiPalette.CYAN);
            }
            ShopArt.item(g, font, stacks.apply(offer.slot()), middle - size / 2, icon, scale, out ? SOLD_OUT_SHADE : 0, fill);
            over(() -> marks(offer, box, state, current, icon + size));
            if (named) {
                centered(offer.name(), box.x() + 2, nameTop, box.width() - 4, out ? UiPalette.MUTED : UiPalette.TEXT);
            }
            int color = out ? UiPalette.DISABLED : offer.missing().isEmpty() ? UiPalette.GOLD : UiPalette.ORANGE;
            if (out && named && font.width("Sold out") <= box.width() - 4) {
                centered("Sold out", box.x() + 2, priceTop + (full ? 3 : 0), box.width() - 4, UiPalette.RED);
            } else if (full) {
                pill(offer.amount(), box, priceTop, color);
            } else {
                Fitted amount = fitted(List.of(offer.amount()), box.width() - 4);
                text(amount, middle - amount.width() / 2, priceTop, color);
            }
        }

        private void marks(Offer offer, Rect box, String state, boolean current, int iconBottom) {
            if (!state.isEmpty()) {
                Fitted label = fitted(List.of(state), box.width() - 30);
                text(label, box.x() + 6, box.y() + 5, offer.own() ? UiPalette.CYAN : UiPalette.ORANGE);
            }
            if (current) {
                ShopArt.icon(g, Icon.CHECK, box.right() - 3 - Icon.CHECK.width(), box.y() + 2, 1, UiPalette.CYAN);
            }
            if (offer.featured()) {
                int left = state.isEmpty() ? box.x() + 3 : box.right() - 5 - Icon.CHECK.width() - Icon.STAR.width();
                ShopArt.icon(g, Icon.STAR, left, box.y() + 2, 1, UiPalette.GOLD);
            }
            if (offer.terms().bundleSize() > 1) {
                int margin = box.width() >= FULL_CARD ? 7 : 3;
                Fitted count = fitted(List.of("x" + offer.terms().bundleSize()), box.width() - 2 * margin);
                text(count, box.right() - margin - count.width(), iconBottom - GLYPH, offer.soldOut() ? UiPalette.DISABLED : UiPalette.TEXT);
            }
        }

        private void pill(String value, Rect box, int top, int color) {
            int extra = Icon.COIN.width() + 12;
            Fitted amount = fitted(List.of(value), box.width() - 2 * GAP - extra);
            int width = amount.width() + extra;
            Rect pill = new Rect(box.x() + (box.width() - width) / 2, top, width, 14);
            ShopArt.panel(g, pill, UiPalette.BACKDROP, 0);
            ShopArt.icon(g, Icon.COIN, pill.x() + GAP, top + 3, 1, color);
            text(amount, pill.x() + GAP + Icon.COIN.width() + GAP, top + 3, color);
        }

        private void detail() {
            boolean stall = selected != null && ShopView.this.stall();
            ShopArt.panel(g, detail, UiPalette.RAISED, stall ? selected.featured() ? UiPalette.GOLD : UiPalette.BORDER : 0);
            if (selected == null) {
                int padding = padding();
                centered("No listing selected", detail.x() + padding, middle(detail), detail.width() - 2 * padding, UiPalette.MUTED);
            } else if (stall) {
                stand(largeStall());
            } else {
                brief();
            }
        }

        private void stand(boolean large) {
            Rect stage = new Rect(detail.x() + 1, detail.y() + 1, detail.width() - 2, detail.height() - (large ? 136 : 98) - 1);
            int awning = large ? 24 : 16;
            wall(stage);
            picture(stage, awning + 6);
            awning(new Rect(detail.x(), detail.y(), detail.width(), awning), selected.featured() ? YELLOW_CLOTH : BLUE_CLOTH);
            tag(awning);

            int left = detail.x() + padding();
            int room = detail.width() - 2 * padding();
            int y = stage.bottom();
            title(left, y + (large ? 13 : 6), room);
            shop(left, y + (large ? 35 : 26), room);
            terms(left, y + (large ? 54 : 37), room, large);
            if ((lackBelow() || confirming()) && !(measures.wide() && showsBalance())) {
                int line = detail.bottom() - padding() - actionHeight() - LINE - 2;
                centered(lackBelow() ? lack() : longest(NEXT_STEP, room), left, line, room, lackBelow() ? UiPalette.ORANGE : UiPalette.MUTED);
            }
        }

        @SuppressWarnings("deprecation")
        private void wall(Rect r) {
            g.drawManaged(() -> {
                g.fill(r.x(), r.y(), r.right(), r.bottom(), WALL);
                for (int row = 0; row * BOARD < r.height() - SHELF; row++) {
                    int top = r.y() + row * BOARD;
                    g.fill(r.x(), top + BOARD - 1, r.right(), top + BOARD, WALL_LINE);
                    for (int x = r.x() + (row * 13 + 5) % SEAM; x < r.right(); x += SEAM) {
                        g.fill(x, top, x + 1, top + BOARD - 1, WALL_LINE);
                    }
                }
                int shelf = r.bottom() - SHELF;
                g.fill(r.x(), shelf, r.right(), r.bottom(), WOOD);
                g.fill(r.x(), shelf, r.right(), shelf + 2, WOOD_LIGHT);
                g.fill(r.x(), r.bottom() - 2, r.right(), r.bottom(), WOOD_DARK);
            });
        }

        // More items on the shelf only when one purchase has more of them.
        private void picture(Rect stage, int above) {
            int floor = stage.bottom() - SHELF + 2;
            int room = Math.min(floor - stage.y() - above, stage.width() / 2);
            int scale = Math.clamp(room / ICON, 1, MAX_PICTURE);
            int size = ICON * scale;
            int middle = stage.x() + stage.width() / 2;
            ItemStack stack = stacks.apply(selected.slot());
            int y = floor - size / 2;
            ShopArt.glow(g, middle, y, reach(stage, middle, y), UiPalette.CYAN);
            float half = scale / 2F;
            int small = Math.round(ICON * half);
            int away = size / 2 + small / 3;
            long items = selected.terms().bundleSize();
            g.pose().pushPose();
            g.pose().translate(0, 0, BEHIND_Z);
            if (items > 1) {
                ShopArt.item(g, font, stack, middle + away - small / 2, floor - small, half, 0, 0);
            }
            if (items > 2) {
                ShopArt.item(g, font, stack, middle - away - small / 2, floor - small, half, 0, 0);
            }
            g.pose().popPose();
            ShopArt.item(g, font, stack, middle - size / 2, floor - size, scale, 0, 0);
        }

        @SuppressWarnings("deprecation")
        private void awning(Rect r, int cloth) {
            int stripes = Math.max(2, r.width() / STRIPE);
            over(() -> g.drawManaged(() -> {
                g.fill(r.x() + 1, r.bottom() + 3, r.right() - 1, r.bottom() + 6, CAST_SHADE);
                for (int i = 0; i < stripes; i++) {
                    int left = r.x() + r.width() * i / stripes;
                    int right = r.x() + r.width() * (i + 1) / stripes;
                    int color = i % 2 == 0 ? cloth : WHITE_CLOTH;
                    g.fill(left, r.y(), right, r.bottom(), color);
                    g.fill(left + 1, r.bottom(), right - 1, r.bottom() + 3, color);
                }
                g.fill(r.x(), r.y(), r.right(), r.y() + 2, CLOTH_LIGHT);
                g.fill(r.x(), r.bottom() - 4, r.right(), r.bottom(), CLOTH_SHADE);
            }));
        }

        private void tag(int awning) {
            if (!selected.featured() && !selected.own()) {
                return;
            }
            String label = selected.own() ? "Yours" : "Featured";
            int star = selected.featured() ? Icon.STAR.width() + GAP : 0;
            int width = font.width(label) + star + 2 * GAP + 2;
            int height = Math.min(15, awning - 2);
            Rect box = new Rect(detail.x() + (detail.width() - width) / 2, detail.y() + (awning - height) / 2, width, height);
            over(() -> {
                ShopArt.panel(g, box, UiPalette.BACKDROP, 0);
                if (star > 0) {
                    ShopArt.icon(g, Icon.STAR, box.x() + GAP, box.y() + (box.height() - Icon.STAR.height()) / 2, 1, UiPalette.GOLD);
                }
                text(label, box.x() + GAP + star + 1, middle(box), selected.featured() ? UiPalette.GOLD : UiPalette.CYAN);
            });
        }

        // A long name takes two small lines in the same place.
        private void title(int left, int y, int room) {
            String count = selected.terms().bundleSize() > 1 ? "x" + selected.terms().bundleSize() : "";
            int spaces = count.isEmpty() ? 0 : 1;
            float scale = 1;
            for (float larger : new float[]{2, 1.5F}) {
                if ((font.width(selected.name()) + font.width(count) + spaces * GLYPH) * larger <= room) {
                    scale = larger;
                    break;
                }
            }
            Fitted amount = scale > 1 ? new Fitted(count, Math.round(font.width(count) * scale), scale) : fitted(List.of(count), room / 2);
            ShopArt.text(g, font, count, left + room - amount.width(), y, amount.scale(), UiPalette.TEXT);
            if (scale > 1) {
                ShopArt.text(g, font, selected.name(), left, y, scale, UiPalette.TEXT);
                return;
            }
            for (String line : wrap(selected.name(), room - amount.width() - spaces * GLYPH, 2)) {
                text(line, left, y, UiPalette.TEXT);
                y += LINE;
            }
        }

        private void shop(int left, int y, int room) {
            String buysAt = number(selected.terms().fact("Buys at: ").replace(" per item", ""));
            List<String> forms = buysAt.isEmpty() ? List.of(lack()) : List.of("Buys at " + buysAt + " each", "Buys " + buysAt + " each");
            Fitted right = fitted(forms, room * 2 / 3);
            text(right, left + room - right.width(), y, buysAt.isEmpty() ? UiPalette.ORANGE : UiPalette.GOLD);
            int rest = room - (right.width() == 0 ? 0 : right.width() + GLYPH);
            text(longest(seller(selected), rest), left, y, UiPalette.MUTED);
        }

        private void terms(int left, int y, int room, boolean large) {
            String perItem = selected.terms().perItem();
            String each = number(perItem) + " each";
            String shown = perItem.isEmpty() ? ""
                    : ShopArt.fitting(font, List.of(each, each.replace("about ", "~").replace("under ", "<")), room / 2);
            Fitted stock = fitted(stockForms(selected), room / 2);
            text(shown, left + room - font.width(shown), y, UiPalette.MUTED);
            text(stock, left + room - stock.width(), y + LINE + 1, selected.soldOut() ? UiPalette.RED : UiPalette.GREEN);

            int coin = large ? 2 : 1;
            int start = Icon.COIN.width() * coin + GAP + 1;
            int beside = Math.max(font.width(shown), stock.width());
            Fitted price = fitted(List.of(selected.amount()), room - start - beside - GLYPH, large ? 2 : 1.5F, 1.5F, 1, 0.75F, 0.5F);
            int color = selected.missing().isEmpty() || selected.soldOut() ? UiPalette.GOLD : UiPalette.ORANGE;
            int band = Icon.COIN.height() * 2;
            ShopArt.icon(g, Icon.COIN, left, y + 1 + (band - Icon.COIN.height() * coin) / 2, coin, color);
            ShopArt.text(g, font, price.text(), left + start, y + 1 + Math.round((band - GLYPH * price.scale()) / 2), price.scale(), color);
        }

        private void brief() {
            int left = detail.x() + GAP;
            int room = detail.width() - 2 * GAP;
            int scale = briefScale();
            int size = ICON * scale;
            int y = detail.y() + GAP;
            int icon = detail.x() + (detail.width() - size) / 2;
            ShopArt.item(g, font, stacks.apply(selected.slot()), icon, y, scale, 0, 0);
            if (selected.featured()) {
                ShopArt.icon(g, Icon.STAR, left, y, 1, UiPalette.GOLD);
            }
            if (selected.own() && font.width("Yours") <= detail.right() - GAP - icon - size) {
                text("Yours", detail.right() - GAP - font.width("Yours"), y, UiPalette.CYAN);
            }
            y += size + GAP;

            int bottom = detail.bottom() - 2 * GAP - actionHeight() - (measures.wide() && entries.containsKey(BALANCE) ? LINE : 0);
            int lines = (bottom - y) / LINE;
            List<Fact> facts = facts(room, lines >= BUNDLE_LINES);
            int nameLines = Math.clamp(lines - facts.size(), 1, MAX_NAME_LINES);
            for (String line : wrap(selected.name(), room, nameLines)) {
                centered(line, left, y, room, UiPalette.TEXT);
                y += LINE;
            }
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

        private int briefScale() {
            int room = detail.height() - 2 * GAP - actionHeight() - BRIEF_LINES * LINE - 3 * GAP;
            return Math.clamp(room / ICON, 1, BRIEF_SCALE);
        }

        private List<Fact> facts(int room, boolean roomForPerItem) {
            ShopTerms terms = selected.terms();
            String amount = terms.bundleSize() + "x";
            List<Fact> facts = new ArrayList<>();
            facts.add(new Fact("You get", amount, UiPalette.TEXT, "Get " + amount, amount));
            boolean affordable = selected.missing().isEmpty() || selected.soldOut();
            facts.add(new Fact("Price", terms.price(), affordable ? UiPalette.GOLD : UiPalette.ORANGE, terms.price(), number(terms.price())));
            String perItem = number(terms.perItem()) + " each";
            String brief = perItem.replace("about ", "~").replace("under ", "<");
            // Half a price per item would look like a second price.
            if (!terms.perItem().isEmpty() && roomForPerItem && font.width(brief) <= room) {
                facts.add(new Fact("Per item", terms.perItem(), UiPalette.TEXT, terms.perItem() + " each", perItem, brief));
            }
            facts.add(selected.soldOut() ? new Fact("Stock", stockForms(selected).getFirst(), UiPalette.RED, stockForms(selected))
                    : new Fact("Stock", terms.stock(), UiPalette.TEXT, stockForms(selected)));
            String buysAt = terms.fact("Buys at: ").replace(" per item", " each");
            facts.add(new Fact("Buys at", buysAt, UiPalette.GOLD, "Buys " + buysAt, "Buys " + number(buysAt) + " each"));
            if (!affordable) {
                facts.add(new Fact("Short", selected.missing(), UiPalette.ORANGE, lack()));
            }
            facts.add(new Fact("Seller", selected.seller(), UiPalette.TEXT));
            facts.add(new Fact("Shop", selected.shop(), UiPalette.TEXT));
            facts.removeIf(fact -> fact.value().isEmpty());
            return facts;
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
            if (labelled) {
                text(fact.label(), left, y, UiPalette.MUTED);
            }
            if (fact.shorter().isEmpty()) {
                String value = fit(fact.value(), labelled ? room - labelWidth : room);
                text(value, left + room - font.width(value), y, fact.color());
                return;
            }
            Fitted value = labelled ? fitted(List.of(fact.value()), room - labelWidth) : fitted(fact.shorter(), room);
            text(value, left + room - value.width(), y, fact.color());
        }

        /** The first scale at which a square item fits, else the last one. */
        private static float scale(int room, float... largestFirst) {
            for (float scale : largestFirst) {
                if (ICON * scale <= room) {
                    return scale;
                }
            }
            return largestFirst[largestFirst.length - 1];
        }

        private static int reach(Rect r, int x, int y) {
            return Math.max(0, Math.min(Math.min(x - r.x(), r.right() - x), Math.min(y - r.y(), r.bottom() - y)) - 1);
        }

        private static int middle(Rect box) {
            return box.y() + (box.height() - GLYPH + 1) / 2;
        }

        private void over(Runnable drawing) {
            g.pose().pushPose();
            g.pose().translate(0, 0, MARK_Z);
            drawing.run();
            g.pose().popPose();
        }

        private void text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, top, 1, color);
            }
        }

        private void text(Fitted value, int left, int top, int color) {
            if (!value.text().isEmpty()) {
                ShopArt.text(g, font, value.text(), left, top + Math.round(GLYPH * (1 - value.scale()) / 2), value.scale(), color);
            }
        }

        private Fitted fitted(List<String> longestFirst, int room) {
            return fitted(longestFirst, room, 1, 0.75F, 0.5F);
        }

        // Below the last step a text shrinks to exactly its room.
        private Fitted fitted(List<String> longestFirst, int room, float... scales) {
            String whole = ShopArt.fitting(font, longestFirst, room);
            String text = whole.isEmpty() && !longestFirst.isEmpty() ? longestFirst.getLast() : whole;
            if (text.isEmpty()) {
                return new Fitted("", 0, 1);
            }
            float scale = ShopArt.scaleFor(font, text, room, scales);
            float shown = scale > 0 ? scale : (float) Math.max(1, room) / font.width(text);
            return new Fitted(text, (int) Math.ceil(font.width(text) * shown), shown);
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
