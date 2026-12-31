package com.senne.betterui;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.Window;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.Type;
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
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The marketplace, a player shop or the variants of an item: a stall with the chosen listing, a grid and the controls around them. */
final class ShopView implements MenuView {
    static final int ACTION = FIRST_VIRTUAL;
    static final int PICTURE = FIRST_VIRTUAL + 1;
    static final int MAX_COLUMNS = 4;
    static final int MAX_ROWS = 3;
    static final int LARGE_COLUMNS = 5;
    static final int LARGE_ROWS = 4;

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

    // The scale at which the whole panel fits a window of 1440p, also with a title bar and a taskbar beside it.
    private static final int LARGE_WINDOW = 3;
    private static final int FILTER_COLUMNS = 4;
    private static final int WIDE_FROM = 500;
    private static final int MIN_SIDE = 76;
    private static final int MIN_SEARCH = 100;
    private static final int FIND_ROOM = 18;
    private static final int ICON_BUTTON = 17;
    private static final int MAX_SORT = 64;
    private static final int LEAST_BALANCE = 44;
    private static final int MAX_LINK = 98;
    private static final int GLYPH = Type.BODY.height();
    private static final int ICON = 16;

    private static final int MIN_CARD_WIDTH = 42;
    private static final int MIN_CARD_HEIGHT = 26;
    private static final int FULL_CARD = 80;
    private static final int DENSE_CARD = 60;
    private static final int NAMED_CARD = 46;
    private static final int STATE_LINE = 15;
    private static final int DENSE_STATE_LINE = 12;
    private static final int CARD_GLOW = 26;
    /** What a price on a pill needs beside its text: the coin and the room around it. */
    static final int PILL_EXTRA = Icon.COIN.width() + 3 * Ui.SMALL;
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

    private static final String BALANCE_PREFIX = "Balance: ";
    private static final List<String> NEXT_STEP = List.of("Next: choose how many", "Next: how many", "How many?");
    private static final List<String> NEXT_FOR_ONE = List.of("Next: check the price", "Next: the price", "Next: price");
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
        private static final Pattern VARIANTS = Pattern.compile("Variants: 0*([2-9]|[1-9]\\d+)");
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

        /** One card for more listings of the same item; the server counts the stock of all of them. */
        boolean grouped() {
            return terms.facts().stream().anyMatch(fact -> VARIANTS.matcher(fact).matches());
        }

        /** An item that never sells more than one at a time, so there is no amount to choose. */
        boolean single() {
            return terms.facts().contains("Sold one at a time");
        }
    }

    /** A button of the server; without an icon it shows the item in its slot. */
    private record Control(@Nullable Icon icon, List<String> labels, boolean active) {
        static Control of(MenuEntry entry) {
            String name = MenuPainter.clean(entry.name());
            if (name.startsWith("Sort: ")) {
                String order = name.substring("Sort: ".length());
                return new Control(Icon.SORT, List.of(SORTS.getOrDefault(order, order), order), false);
            }
            return switch (name) {
                case "Categories" -> {
                    String category = MenuPainter.Details.parse(entry.lore()).value("Current: ");
                    boolean chosen = !category.isEmpty() && !category.equals("All");
                    yield new Control(null, chosen ? List.of(category) : List.of("All categories", "Categories"), chosen);
                }
                case "Favorites only: off" -> new Control(Icon.HEART_OPEN, List.of("Favorite shops", "Favorites"), false);
                case "Favorites only: on" -> new Control(Icon.HEART, List.of("Favorite shops", "Favorites"), true);
                case "Featured only: off", "Featured only: on" -> new Control(Icon.STAR, List.of("Featured"), name.endsWith("on"));
                case "Add to favorites" -> new Control(Icon.PLUS, List.of(name, "Add favorite", "Favorite"), false);
                case "Remove from favorites" -> new Control(Icon.CHECK, List.of("Remove favorite", "Unfavorite"), true);
                case "Main menu", "Back" -> new Control(Icon.BACK, List.of("Back"), false);
                case "Inbox" -> new Control(Icon.MAIL, List.of(name), false);
                case "Buy orders" -> new Control(null, List.of(name, "Orders"), false);
                case "Admin shops" -> new Control(null, List.of(name, "Admin"), false);
                case "Browse shops" -> new Control(null, List.of("Shops"), false);
                default -> new Control(null, MenuLabels.button(name, List.of()), false);
            };
        }
    }

    // The shorter forms go without the label, longest first, so a number keeps all its digits.
    private record Fact(String label, String value, int color, List<String> shorter) {
        Fact(String label, String value, int color, String... shorter) {
            this(label, value, color, List.of(shorter));
        }
    }

    private final Supplier<String> player;
    private final Map<Integer, MenuEntry> entries = new LinkedHashMap<>();
    private final Map<Integer, Offer> offers = new LinkedHashMap<>();
    private final Map<Integer, Control> controls = new LinkedHashMap<>();
    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);
    private PageFrame frame = PageFrame.of(new Rect(0, 0, 0, 0));
    private boolean wide;
    private boolean moreCards;
    private Rect grid = frame.area();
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

    /** Whether the window has room for more cards, in real pixels, so the player's GUI scale makes no difference. */
    static boolean largeWindow(int framebufferWidth, int framebufferHeight) {
        return MenuScale.of(framebufferWidth, framebufferHeight, LARGE_WINDOW) == LARGE_WINDOW;
    }

    private static boolean largeWindow() {
        Window window = Minecraft.getInstance().getWindow();
        return largeWindow(window.getWidth(), window.getHeight());
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        read(entries);
        List<Offer> shown = matching(query);
        unmatched = shown.isEmpty() && !offers.isEmpty();
        frame = PageFrame.of(area);
        wide = area.width() >= WIDE_FROM;
        // Only the shop of one player has a button to make it a favorite.
        moreCards = !this.entries.containsKey(FAVORITE) && largeWindow();

        int side = Math.max(MIN_SIDE, area.width() * 31 / 100);
        int left = area.x() + side + gap();
        boolean headed = this.entries.containsKey(SEARCH) || !present(FILTERS).isEmpty() || !wide && this.entries.containsKey(BALANCE);
        int top = headed ? frame.title().bottom() + gap() : area.y();
        boolean serverPaged = serverPage(false) != NONE || serverPage(true) != NONE;
        placeGrid(new Rect(left, top, area.right() - left, area.bottom() - top));
        if (serverPaged || !present(LINKS).isEmpty() || shown.size() > columns * rows) {
            placeGrid(new Rect(left, top, area.right() - left, frame.body().bottom() - top));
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
        placeTop(cells, frame.title(), side);
        placeLinks(cells);
        select(shown, visible);
        placeDetail(cells);
        layout = new MenuLayout(cells, current, pages, serverPaged || pages > 1 ? frame.pager() : null);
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
    public int serverPage(boolean next) {
        int slot = next ? NEXT_PAGE : PREVIOUS_PAGE;
        return entries.containsKey(slot) ? slot : NONE;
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

    // The item on the stall shows its own tooltip, with its enchantments and other stats.
    @Override
    public int tooltipSlot(int id) {
        return id == PICTURE && selected != null ? selected.slot() : id;
    }

    // A click on a card only puts it on the stall, so the card already there has nothing to click.
    @Override
    @Nullable
    public OfferTooltip.Card offerCard(int id, IntFunction<ItemStack> stacks) {
        Offer offer = id == PICTURE ? selected : offers.get(id);
        if (offer == null) {
            return null;
        }
        boolean chosen = selected != null && selected.slot() == offer.slot();
        return OfferTooltip.sale(offer.slot(), offer.name(), offer.terms(), offer.shop(), offer.seller(), chosen ? "" : "to pick this offer");
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (id == PICTURE && selected != null) {
            return Stream.concat(described(selected).stream(), selected.terms().itemLore().stream()).toList();
        }
        if (id == ACTION && selected != null) {
            String have = balance.isEmpty() || !buyable(selected) ? "" : "You have " + balance;
            return said(actionLabels().getFirst(), confirming() ? nextStep().getFirst() : "", selected.name(), price(selected), have);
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
                stock.isEmpty() ? "" : offer.soldOut() || offer.grouped() ? stockForms(offer).getFirst() : stock + " in stock",
                offer.missing().isEmpty() ? "" : shortForms(offer).getFirst(), seller(offer).getFirst(),
                buysAt.isEmpty() ? "" : "Shop buys at " + buysAt, offer.own() ? "Yours" : "", offer.featured() ? "Featured" : "");
    }

    private static List<String> said(String... lines) {
        return Stream.of(lines).filter(line -> !line.isEmpty()).toList();
    }

    private static String price(Offer offer) {
        ShopTerms terms = offer.terms();
        return terms.bundleSize() == 1 ? terms.price() + (offer.single() && !offer.grouped() ? "" : " each")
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
        return stock.isEmpty() || stock.equals("Unlimited") ? List.of(stock)
                : List.of(stock + (offer.grouped() ? " for sale" : " in stock"), stock + " left", stock);
    }

    /** What the corner of a card says about it, or nothing. */
    private static List<String> stateForms(Offer offer) {
        if (offer.grouped() && !offer.soldOut()) {
            return stockForms(offer);
        }
        if (offer.own()) {
            return List.of("Yours");
        }
        return offer.soldOut() || offer.missing().isEmpty() ? List.of()
                : Stream.concat(shortForms(offer).stream(), Stream.of("Short")).toList();
    }

    /** What is missing, with the unit of the price first. */
    private static List<String> shortForms(Offer offer) {
        String missing = offer.missing();
        String unit = Money.of(offer.terms().price()).unit();
        String whole = List.of("", "coin", "coins").contains(unit) ? Ui.units(Icon.COIN, missing) : missing + " " + unit;
        return Stream.of(whole, missing).distinct().map(value -> value + " short").toList();
    }

    private static String number(String money) {
        return UNIT.matcher(money).replaceFirst("");
    }

    private static boolean buyable(Offer offer) {
        return !offer.soldOut() && (offer.grouped() || !offer.own());
    }

    private List<String> nextStep() {
        return selected.single() ? NEXT_FOR_ONE : NEXT_STEP;
    }

    private List<String> actionLabels() {
        if (selected.grouped() && !selected.soldOut()) {
            return List.of("Choose a variant", "Variants", "Choose");
        }
        if (selected.own()) {
            return List.of("Manage listing", "Manage");
        }
        if (selected.soldOut()) {
            return List.of("View listing", "View");
        }
        return confirming() ? List.of("Confirm") : selected.single() ? List.of("Buy") : List.of("Choose amount", "Choose");
    }

    // Only a listing that can be bought right here asks twice; the variants, an own and a sold out listing just open.
    private int act() {
        if (selected == null) {
            return NONE;
        }
        if (armed == null && buyable(selected) && !selected.grouped()) {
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
        searchBox = search ? new Rect(row.x(), row.y(), wide ? side : Math.max(MIN_SEARCH, side), row.height()) : null;
        searchFrame = search && wide
                ? new Rect(searchBox.x() + FIND_ROOM, row.y(), searchBox.width() - FIND_ROOM, row.height()) : searchBox;
        List<Integer> filters = present(FILTERS);
        if (wide) {
            Rect room = new Rect(grid.x(), row.y(), grid.width(), row.height());
            int half = edge(room.width(), 2, 1);
            Rect rest = new Rect(room.x() + half, row.y(), room.width() - half, row.height());
            for (int i = 0; i < filters.size(); i++) {
                // The first two keep their place when a shop has one more filter.
                boolean shared = filters.size() > FILTER_COLUMNS && i >= 2;
                cells.add(cell(filters.get(i), shared ? part(rest, filters.size() - 2, i - 2) : part(room, FILTER_COLUMNS, i)));
            }
            return;
        }
        int x = search ? searchBox.right() + Ui.SMALL : row.x();
        boolean owned = entries.containsKey(BALANCE);
        int icons = (int) filters.stream().filter(slot -> slot != SORT).count() * (ICON_BUTTON + Ui.TIGHT);
        int free = row.right() - x - icons - (owned ? LEAST_BALANCE + Ui.TIGHT : 0);
        for (int slot : filters) {
            int width = slot == SORT ? Math.max(ICON_BUTTON, Math.min(MAX_SORT, free)) : ICON_BUTTON;
            cells.add(cell(slot, new Rect(x, row.y(), width, row.height())));
            x += width + Ui.TIGHT;
        }
        if (owned) {
            cells.add(cell(BALANCE, new Rect(x, row.y(), row.right() - x, row.height())));
        }
    }

    // The room of the page number stays free, so the links keep their place.
    private void placeLinks(List<Cell> cells) {
        List<Integer> links = present(LINKS);
        int x = frame.foot().x();
        if (links.contains(BACK)) {
            cells.add(cell(BACK, frame.back()));
            links = links.subList(1, links.size());
            x = frame.back().right() + gap();
        }
        int between = wide ? Ui.SMALL : Ui.TIGHT;
        int room = frame.pager().x() - gap() - x + between;
        int width = Math.clamp(room / Math.max(1, links.size()) - between, 0, MAX_LINK);
        for (int slot : links) {
            cells.add(cell(slot, new Rect(x, frame.foot().y(), width, frame.foot().height())));
            x += width + between;
        }
    }

    private int gap() {
        return frame.size().gap;
    }

    private void placeDetail(List<Cell> cells) {
        int padding = padding();
        int height = actionHeight();
        Rect action = new Rect(detail.x() + padding, detail.bottom() - padding - height, detail.width() - 2 * padding, height);
        int end = action.y() - Ui.SMALL;
        if (wide && entries.containsKey(BALANCE)) {
            cells.add(cell(BALANCE, noteLine(action)));
            end = noteLine(action).y() - 1;
        }
        if (selected != null) {
            cells.add(cell(PICTURE, new Rect(detail.x(), detail.y(), detail.width(), end - detail.y())));
            cells.add(cell(ACTION, action));
        }
    }

    private static Rect noteLine(Rect action) {
        return new Rect(action.x(), action.y() - Ui.LINE - Ui.TIGHT, action.width(), GLYPH);
    }

    private void placeGrid(Rect room) {
        grid = room;
        columns = Math.clamp((room.width() + gap()) / (MIN_CARD_WIDTH + gap()), 1, moreCards ? LARGE_COLUMNS : MAX_COLUMNS);
        rows = Math.clamp((room.height() + gap()) / (MIN_CARD_HEIGHT + gap()), 1, moreCards ? LARGE_ROWS : MAX_ROWS);
    }

    private Rect card(int index) {
        Rect across = part(grid, columns, index % columns);
        int top = edge(grid.height(), rows, index / columns);
        return new Rect(across.x(), grid.y() + top, across.width(),
                edge(grid.height(), rows, index / columns + 1) - gap() - top);
    }

    private Rect part(Rect row, int count, int index) {
        int left = edge(row.width(), count, index);
        return new Rect(row.x() + left, row.y(), edge(row.width(), count, index + 1) - gap() - left, row.height());
    }

    // Spreads the rounding, so the last part always ends at the edge.
    private int edge(int length, int count, int index) {
        return index * (length + gap()) / count;
    }

    private boolean stall() {
        return detail.height() >= STALL_FROM && detail.width() >= STALL_WIDTH;
    }

    private boolean largeStall() {
        return stall() && detail.height() >= LARGE_STALL;
    }

    private int padding() {
        return largeStall() ? Ui.WIDE : stall() ? Ui.NORMAL : Ui.SMALL;
    }

    private int actionHeight() {
        return (largeStall() ? Ui.Button.LARGE : stall() ? Ui.Button.NORMAL : Ui.Button.SMALL).height;
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    /** The bright tile that adds something: a new listing or a new shop. */
    static void adder(GuiGraphics g, Rect box, boolean hovered) {
        Ui.card(g, box, Ui.State.CHOSEN, hovered);
        if (hovered) {
            ShopArt.panel(g, box, MenuPainter.alpha(UiPalette.CYAN, 0x20), 0);
        }
    }

    /** The price with its unit, then the number alone. */
    static List<String> forms(String price) {
        return Stream.of(Ui.units(Icon.COIN, price), Money.of(price).amount()).distinct().toList();
    }

    /** Equal cards write their prices all with the unit, or all as the number alone. */
    static List<String> forms(String price, boolean words) {
        return words ? forms(price) : List.of(forms(price).getLast());
    }

    static boolean fitsWithUnit(Font font, String price, int room) {
        return font.width(forms(price).getFirst()) <= room;
    }

    /** A price with a coin before it, and with its own unit when that fits. */
    static boolean cost(GuiGraphics g, Font font, String price, Rect box, Type type, Align align, int color) {
        return Ui.amountExact(g, font, forms(price), box, type, align, color);
    }

    /** The price of a card on a dark plate, or nothing when the whole price does not fit. */
    static void pill(GuiGraphics g, Font font, String price, Rect box, int color) {
        pill(g, font, forms(price), box, color);
    }

    static void pill(GuiGraphics g, Font font, List<String> longestFirst, Rect box, int color) {
        String value = Ui.fitting(font, longestFirst, box.width() - PILL_EXTRA);
        if (!value.isEmpty()) {
            int width = font.width(value) + PILL_EXTRA;
            Rect pill = new Rect(box.x() + (box.width() - width) / 2, box.y(), width, box.height());
            ShopArt.panel(g, pill, UiPalette.BACKDROP, 0);
            Ui.amountExact(g, font, List.of(value), pill, Type.BODY, Align.CENTER, color);
        }
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final IntFunction<ItemStack> stacks;
        private final int pointed;
        private final boolean words;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
            words = layout.cells().stream().allMatch(this::hasRoomForUnit);
        }

        private boolean hasRoomForUnit(Cell cell) {
            if (!(offers.get(cell.slot()) instanceof Offer offer)) {
                return true;
            }
            Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
            int beside = full(box) ? PILL_EXTRA : dense(box) ? Icon.COIN.width() + Ui.SMALL : 0;
            return saysSoldOut(offer, box) || fitsWithUnit(font, offer.terms().price(), box.width() - 2 * Ui.TIGHT - beside);
        }

        private boolean full(Rect box) {
            return box.height() >= FULL_CARD && box.width() >= FULL_CARD;
        }

        // A card of the large grid says as much as a full one, on lines closer together.
        private boolean dense(Rect box) {
            return moreCards && !full(box) && box.height() >= DENSE_CARD && box.width() >= FULL_CARD;
        }

        private boolean saysSoldOut(Offer offer, Rect box) {
            return offer.soldOut() && box.height() >= NAMED_CARD && font.width("Sold out") <= box.width() - 2 * Ui.TIGHT;
        }

        void draw() {
            if (searchBox != null) {
                Ui.card(g, searchBox, Ui.State.FIELD, false);
                if (wide) {
                    ShopArt.icon(g, Icon.FIND, searchBox.x() + 6, searchBox.y() + (searchBox.height() - Icon.FIND.height()) / 2, 1, UiPalette.CYAN);
                }
            }
            Motion.section(layout.page());
            try (Motion.Scope stall = Motion.slideIn(g, detail)) {
                detail();
                for (Cell cell : layout.cells()) {
                    if (cell.slot() == ACTION || wide && cell.slot() == BALANCE) {
                        Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                        if (cell.slot() == ACTION) {
                            Ui.button(g, font, box, null, actionLabels(),
                                    buyable(selected) ? ShopArt.Look.PRIMARY : ShopArt.Look.QUIET, pointed == ACTION);
                        } else {
                            balance(box);
                        }
                    }
                }
            }
            int cards = 0;
            for (Cell cell : layout.cells()) {
                if (cell.slot() == ACTION || wide && cell.slot() == BALANCE) {
                    continue;
                }
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                if (offers.get(cell.slot()) instanceof Offer offer) {
                    try (Motion.Scope moving = Motion.card(g, box, cards++, offer.slot() == pointed)) {
                        card(offer, box);
                    }
                } else if (cell.slot() == BALANCE) {
                    balance(box);
                } else if (controls.get(cell.slot()) instanceof Control control) {
                    control(control, cell.slot(), box);
                }
            }
            if (notice != null) {
                message(MenuPainter.clean(notice.name()));
            } else if (unmatched) {
                message(searchFrame == null ? "Nothing matches your search" : "Nothing on this page matches, press Enter to search all listings");
            }
        }

        private void control(Control control, int slot, Rect box) {
            ShopArt.Look look = control.active() ? ShopArt.Look.OUTLINED : ShopArt.Look.QUIET;
            if (control.icon() == null) {
                Ui.itemButton(g, font, box, stacks.apply(slot), control.labels(), look, slot == pointed);
            } else {
                Ui.button(g, font, box, control.icon(), control.labels(), look, slot == pointed);
            }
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
            // Only one amount per frame may feed the count, and a visible pill already does.
            String owned = ModalShell.showsCoinPill(g.guiWidth(), g.guiHeight(), font) ? balance : Motion.balance(balance);
            if (wide) {
                String lack = lackBelow() ? Ui.fitting(font, lack(), box.width() - font.width(owned) - Ui.NORMAL) : "";
                line(lack, box.x(), box.y(), box.width(), Align.LEFT, UiPalette.ORANGE);
                pair(new Fact(lack.isEmpty() ? "Balance" : "", owned, UiPalette.GOLD, number(owned)), box.x(), box.y(), box.width());
                return;
            }
            Ui.number(g, font, List.of(owned, number(owned)), box, Type.BODY, Align.RIGHT, UiPalette.GOLD);
        }

        private List<String> lack() {
            return selected.missing().isEmpty() || selected.soldOut() ? List.of() : shortForms(selected);
        }

        // What the shop pays keeps its place beside the shop, so what is missing moves to the line above the button.
        private boolean lackBelow() {
            return selected != null && ShopView.this.stall() && !lack().isEmpty() && !selected.terms().fact("Buys at: ").isEmpty();
        }

        private void card(Offer offer, Rect box) {
            boolean current = offer.equals(selected);
            Ui.State look = current ? Ui.State.CHOSEN : Ui.State.PLAIN;
            int fill = offer.slot() == pointed && !current ? UiPalette.HOVER : look.fill;
            Ui.card(g, box, look, offer.slot() == pointed);
            boolean full = full(box);
            boolean dense = dense(box);
            boolean named = box.height() >= NAMED_CARD;
            boolean out = offer.soldOut();
            int priceTop = box.bottom() - (full ? 19 : named ? 11 : 9);
            int nameTop = !named ? priceTop : priceTop - (full ? 13 : Ui.LINE);
            List<String> state = full || dense ? stateForms(offer) : List.of();
            int top = box.y() + (!state.isEmpty() ? dense ? DENSE_STATE_LINE : STATE_LINE : named ? 3 : 1);
            int room = nameTop - (named ? 2 : 0) - top;
            int middle = box.x() + box.width() / 2;
            float scale = scale(Math.min(room, box.width() - Ui.SMALL), CARD_SCALES);
            int size = Math.round(ICON * scale);
            int icon = top + Math.max(0, room - size) / 2;
            if (full && !out) {
                int y = icon + size / 2;
                ShopArt.glow(g, middle, y, Math.min(CARD_GLOW, reach(box, middle, y)), UiPalette.CYAN);
            }
            float lit = out ? 0 : Motion.hover(box, offer.slot() == pointed);
            try (Motion.Scope alive = Motion.lively(g, middle, icon + size / 2F, lit)) {
                ShopArt.item(g, font, stacks.apply(offer.slot()), middle - size / 2, icon, scale, out ? SOLD_OUT_SHADE : 0, fill);
            }
            over(() -> marks(offer, box, state, current, icon + size));
            Rect inside = new Rect(box.x() + Ui.TIGHT, priceTop, box.width() - 2 * Ui.TIGHT, GLYPH);
            if (named) {
                line(offer.name(), inside.x(), nameTop, inside.width(), Align.CENTER, out ? UiPalette.MUTED : UiPalette.TEXT);
            }
            int color = out ? UiPalette.DISABLED : offer.missing().isEmpty() ? UiPalette.GOLD : UiPalette.ORANGE;
            if (saysSoldOut(offer, box)) {
                line("Sold out", inside.x(), priceTop + (full ? 3 : 0), inside.width(), Align.CENTER, UiPalette.RED);
            } else if (full) {
                pill(g, font, forms(offer.terms().price(), words), new Rect(inside.x(), priceTop, inside.width(), 14), color);
            } else if (!dense || !Ui.amountExact(g, font, forms(offer.terms().price(), words), inside, Type.BODY, Align.CENTER, color)) {
                Ui.number(g, font, forms(offer.terms().price(), words), inside, Type.BODY, Align.CENTER, color);
            }
        }

        private void marks(Offer offer, Rect box, List<String> state, boolean current, int iconBottom) {
            if (!state.isEmpty()) {
                boolean dense = dense(box);
                int room = box.width() - (!dense || offer.featured() ? 30 : current ? 19 : 10);
                int color = offer.grouped() && !offer.soldOut() ? UiPalette.GREEN : offer.own() ? UiPalette.CYAN : UiPalette.ORANGE;
                line(Ui.fitting(font, state, room), box.x() + 6, box.y() + (dense ? 3 : 5), room, Align.LEFT, color);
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
                Ui.number(g, font, List.of("x" + offer.terms().bundleSize()),
                        new Rect(box.x() + margin, iconBottom - GLYPH, box.width() - 2 * margin, GLYPH),
                        Type.BODY, Align.RIGHT, offer.soldOut() ? UiPalette.DISABLED : UiPalette.TEXT);
            }
        }

        private void detail() {
            boolean stall = selected != null && ShopView.this.stall();
            ShopArt.panel(g, detail, UiPalette.RAISED, stall ? selected.featured() ? UiPalette.GOLD : UiPalette.BORDER : 0);
            if (selected == null) {
                int padding = padding();
                Ui.text(g, font, "No listing selected", new Rect(detail.x() + padding, detail.y(), detail.width() - 2 * padding, detail.height()),
                        Type.BODY, Align.CENTER, UiPalette.TEXT);
            } else if (stall) {
                stand(largeStall());
            } else {
                brief();
            }
        }

        // The first offer comes with the menu; only a pick drops onto the counter.
        private long picked() {
            return Motion.since("stall", selected.slot() + " " + selected.name());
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
            Rect words = new Rect(detail.x() + 1, y, detail.width() - 2, detail.bottom() - 1 - y);
            try (Motion.Scope told = Motion.from(g, words, picked(), 80, Motion.CARD_RISE, 0, UiPalette.RAISED)) {
                title(left, y + (large ? 13 : 6), room);
                shop(left, y + (large ? 35 : 26), room);
                terms(left, y + (large ? 54 : 37), room, large);
                if ((lackBelow() || confirming()) && !(wide && showsBalance())) {
                    int line = detail.bottom() - padding() - actionHeight() - Ui.LINE - Ui.TIGHT;
                    line(longest(lackBelow() ? lack() : nextStep(), room), left, line, room, Align.CENTER,
                            lackBelow() ? UiPalette.ORANGE : UiPalette.TEXT);
                }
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
            g.pose().translate(0, Math.max(Motion.drop(picked()), Math.min(0, detail.y() - (floor - size))), 0);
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
            g.pose().popPose();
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
            int star = selected.featured() ? Icon.STAR.width() + Ui.SMALL : 0;
            int width = font.width(label) + star + 2 * Ui.SMALL + 2;
            int height = Math.min(15, awning - 2);
            Rect box = new Rect(detail.x() + (detail.width() - width) / 2, detail.y() + (awning - height) / 2, width, height);
            over(() -> {
                ShopArt.panel(g, box, UiPalette.BACKDROP, 0);
                if (star > 0) {
                    ShopArt.icon(g, Icon.STAR, box.x() + Ui.SMALL, box.y() + (box.height() - Icon.STAR.height()) / 2, 1, UiPalette.GOLD);
                }
                line(label, box.x() + Ui.SMALL + star + 1, box.y() + (height - GLYPH + 1) / 2, font.width(label), Align.LEFT,
                        selected.featured() ? UiPalette.GOLD : UiPalette.CYAN);
            });
        }

        // A long name takes two small lines in the same place.
        private void title(int left, int y, int room) {
            String count = selected.terms().bundleSize() > 1 ? "x" + selected.terms().bundleSize() : "";
            float scale = Math.max(1, Type.TITLE.in(font, (selected.name() + "  " + count).strip(), room));
            int beside = Math.round(font.width(count) * scale);
            ShopArt.text(g, font, count, left + room - beside, y, scale, UiPalette.TEXT);
            for (String line : scale > 1 ? List.of(selected.name()) : Ui.wrap(font, selected.name(), room - beside - Ui.NORMAL, 2)) {
                ShopArt.text(g, font, line, left, y, scale, UiPalette.TEXT);
                y += Ui.LINE;
            }
        }

        private void shop(int left, int y, int room) {
            String buysAt = selected.terms().fact("Buys at: ").replace(" per item", "");
            List<String> bare = buysAt.isEmpty() ? lack() : buying(number(buysAt));
            List<String> whole = buysAt.isEmpty() ? bare.stream().limit(1).toList() : buying(Ui.units(Icon.COIN, buysAt));
            int most = room * 2 / 3;
            // The unit never takes the room of the name of the shop.
            String right = Ui.fitting(font, whole, Math.min(most, room - Ui.NORMAL - font.width(seller(selected).getLast())));
            if (right.isEmpty()) {
                right = Ui.fitting(font, bare, most);
            }
            line(right, left, y, room, Align.RIGHT, buysAt.isEmpty() ? UiPalette.ORANGE : UiPalette.GOLD);
            int rest = room - (right.isEmpty() ? 0 : font.width(right) + Ui.NORMAL);
            line(longest(seller(selected), rest), left, y, rest, Align.LEFT, UiPalette.MUTED);
        }

        private static List<String> buying(String price) {
            return List.of("Buys at " + price + " each", "Buys " + price + " each");
        }

        // The unit of the price may shorten what stands beside it, but not push it out.
        private int beside(int room, List<String> each, List<String> stock) {
            int most = room - Icon.COIN.width() - Ui.SMALL - Ui.NORMAL;
            int whole = Math.min(room / 2, most - font.width(forms(selected.terms().price()).getFirst()));
            int bare = Math.min(room / 2, most - font.width(selected.amount()));
            boolean kept = Stream.of(each, stock)
                    .allMatch(forms -> Ui.fitting(font, forms, whole).isEmpty() == Ui.fitting(font, forms, bare).isEmpty());
            return kept ? whole : bare;
        }

        // The price comes first; what stands beside it gets a shorter wording or goes.
        private void terms(int left, int y, int room, boolean large) {
            Type type = large ? Type.TITLE : Type.HEADING;
            String price = selected.terms().price();
            String perItem = selected.terms().perItem();
            String each = number(perItem) + " each";
            List<String> eachForms = perItem.isEmpty() ? List.of() : List.of(each, each.replace("about ", "~").replace("under ", "<"));
            int beside = beside(room, eachForms, stockForms(selected));
            int largest = (Icon.COIN.width() + Ui.SMALL) * (int) type.largest() + Math.round(font.width(forms(price).getFirst()) * type.largest());
            String whole = perItem.isEmpty() ? "" : Ui.fitting(font, List.of(perItem + " each"), room - largest - Ui.NORMAL);
            String shown = whole.isEmpty() ? Ui.fitting(font, eachForms, beside) : whole;
            String stock = Ui.fitting(font, stockForms(selected), beside);
            line(shown, left, y, room, Align.RIGHT, UiPalette.MUTED);
            line(stock, left, y + Ui.LINE + 1, room, Align.RIGHT, selected.soldOut() ? UiPalette.RED : UiPalette.GREEN);
            int free = room - Math.max(font.width(shown), font.width(stock)) - Ui.NORMAL;
            cost(g, font, Motion.counted(price, 0, Motion.out(picked(), 100, 400)), new Rect(left, y + 1, free, Type.TITLE.height()), type, Align.LEFT,
                    selected.missing().isEmpty() || selected.soldOut() ? UiPalette.GOLD : UiPalette.ORANGE);
        }

        private void brief() {
            int left = detail.x() + Ui.SMALL;
            int room = detail.width() - 2 * Ui.SMALL;
            int scale = briefScale();
            int size = ICON * scale;
            int y = detail.y() + Ui.SMALL;
            int icon = detail.x() + (detail.width() - size) / 2;
            try (Motion.Scope popped = Motion.scaled(g, icon + size / 2F, y + size / 2F, Motion.pop(picked()))) {
                ShopArt.item(g, font, stacks.apply(selected.slot()), icon, y, scale, 0, 0);
            }
            if (selected.featured()) {
                ShopArt.icon(g, Icon.STAR, left, y, 1, UiPalette.GOLD);
            }
            if (selected.own() && font.width("Yours") <= detail.right() - Ui.SMALL - icon - size) {
                line("Yours", left, y, room, Align.RIGHT, UiPalette.CYAN);
            }
            y += size + Ui.SMALL;

            int bottom = detail.bottom() - 2 * Ui.SMALL - actionHeight() - (wide && entries.containsKey(BALANCE) ? Ui.LINE : 0);
            int lines = (bottom - y) / Ui.LINE;
            List<Fact> facts = facts(room, lines >= BUNDLE_LINES);
            int nameLines = Math.clamp(lines - facts.size(), 1, MAX_NAME_LINES);
            for (String line : Ui.wrap(font, selected.name(), room, nameLines)) {
                line(line, left, y, room, Align.CENTER, UiPalette.TEXT);
                y += Ui.LINE;
            }
            for (Fact fact : facts) {
                if (y + GLYPH > bottom) {
                    return;
                }
                pair(fact, left, y, room);
                y += Ui.LINE;
            }
            if (confirming() && y + GLYPH <= bottom) {
                bottom -= Ui.LINE;
                line(longest(nextStep(), room), left, bottom + Ui.LINE - GLYPH, room, Align.CENTER, UiPalette.TEXT);
            }
            for (String line : selected.terms().itemLore()) {
                for (String part : Ui.wrap(font, line, room, MAX_NAME_LINES)) {
                    if (y + GLYPH > bottom) {
                        return;
                    }
                    line(part, left, y, room, Align.LEFT, UiPalette.MUTED);
                    y += Ui.LINE;
                }
            }
        }

        private int briefScale() {
            int room = detail.height() - 2 * Ui.SMALL - actionHeight() - BRIEF_LINES * Ui.LINE - 3 * Ui.SMALL;
            return Math.clamp(room / ICON, 1, BRIEF_SCALE);
        }

        private List<Fact> facts(int room, boolean roomForPerItem) {
            ShopTerms terms = selected.terms();
            String amount = terms.bundleSize() + "x";
            List<Fact> facts = new ArrayList<>();
            facts.add(new Fact("You get", amount, UiPalette.TEXT, "Get " + amount, amount));
            boolean affordable = selected.missing().isEmpty() || selected.soldOut();
            facts.add(new Fact("Price", forms(terms.price()).getFirst(), affordable ? UiPalette.GOLD : UiPalette.ORANGE, forms(terms.price())));
            String perItem = number(terms.perItem()) + " each";
            String brief = perItem.replace("about ", "~").replace("under ", "<");
            // Half a price per item would look like a second price.
            if (!terms.perItem().isEmpty() && roomForPerItem && font.width(brief) <= room) {
                facts.add(new Fact("Per item", terms.perItem(), UiPalette.TEXT, terms.perItem() + " each", perItem, brief));
            }
            facts.add(selected.soldOut() ? new Fact("Stock", stockForms(selected).getFirst(), UiPalette.RED, stockForms(selected))
                    : new Fact(selected.grouped() ? "For sale" : "Stock", terms.stock(), UiPalette.TEXT, stockForms(selected)));
            String buysAt = terms.fact("Buys at: ").replace(" per item", " each");
            facts.add(new Fact("Buys at", buysAt, UiPalette.GOLD, "Buys " + buysAt, "Buys " + number(buysAt) + " each"));
            if (!affordable) {
                facts.add(new Fact("Short", lack().getFirst().replace(" short", ""), UiPalette.ORANGE, lack()));
            }
            facts.add(new Fact("Seller", selected.seller(), UiPalette.TEXT));
            facts.add(new Fact("Shop", selected.shop(), UiPalette.TEXT));
            facts.removeIf(fact -> fact.value().isEmpty() || shown(fact, room).isEmpty());
            return facts;
        }

        private void message(String value) {
            List<String> lines = Ui.wrap(font, value, grid.width() - 2 * Ui.SMALL, MAX_NAME_LINES);
            int y = grid.y() + (grid.height() - lines.size() * Ui.LINE) / 2;
            for (String line : lines) {
                line(line, grid.x() + Ui.SMALL, y, grid.width() - 2 * Ui.SMALL, Align.CENTER, UiPalette.TEXT);
                y += Ui.LINE;
            }
        }

        private boolean labelled(Fact fact, int room) {
            int free = room - font.width(fact.label()) - Ui.SMALL;
            return font.width(fact.value()) <= free || fact.shorter().isEmpty() && free >= room / 2;
        }

        private String shown(Fact fact, int room) {
            if (fact.shorter().isEmpty()) {
                return Ui.fit(font, fact.value(), labelled(fact, room) ? room - font.width(fact.label()) - Ui.SMALL : room);
            }
            return labelled(fact, room) ? fact.value() : Ui.fitting(font, fact.shorter(), room);
        }

        private void pair(Fact fact, int left, int y, int room) {
            line(labelled(fact, room) ? fact.label() : "", left, y, room, Align.LEFT, UiPalette.MUTED);
            line(shown(fact, room), left, y, room, Align.RIGHT, fact.color());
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

        private void over(Runnable drawing) {
            g.pose().pushPose();
            g.pose().translate(0, 0, MARK_Z);
            drawing.run();
            g.pose().popPose();
        }

        private void line(String value, int left, int top, int room, Align align, int color) {
            if (!value.isEmpty()) {
                Ui.text(g, font, value, new Rect(left, top, room, GLYPH), Type.BODY, align, color);
            }
        }

        private String longest(List<String> forms, int room) {
            String whole = Ui.fitting(font, forms, room);
            return whole.isEmpty() ? Ui.fit(font, forms.getLast(), room) : whole;
        }
    }
}
