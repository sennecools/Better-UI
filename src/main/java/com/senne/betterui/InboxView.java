package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** The inbox: everything that waits for the player, in a column for each place it came from. */
final class InboxView implements MenuView {
    static final String TITLE = "Inbox";
    static final int STATE = FIRST_VIRTUAL;
    static final int PREVIOUS = 45;
    static final int MARKET = 46;
    static final int CLAIM_ALL = 49;
    static final int REFRESH = 51;
    static final int NEXT = 53;

    private static final int NONE = -1;
    private static final int PAGE_SIZE = 45;
    private static final int STATE_SLOT = 22;
    private static final String WORKING = "Working...";
    private static final List<String> CLAIM = List.of("Claim");

    private static final int GLYPH = 8;
    private static final int SPRITE = 16;
    private static final int OVER_ITEMS = 200;
    private static final int LABELLED_FROM = 320;
    private static final int WIDE_FROM = 540;
    private static final int LABELLED = 64;
    private static final int ICON_BUTTON = 20;
    private static final int CLAIM_ALL_WIDTH = 96;
    private static final int SMALL_CLAIM_ALL_WIDTH = 72;

    private static final int MIN_COLUMN = 150;
    private static final int MIN_CARD = 150;
    private static final int WIDEST_CARD = 260;
    private static final int MIN_ROW = 27;
    private static final int BIG_CARD = 84;
    private static final int ROOMY_CARD = 104;
    private static final int HIGHEST_CARD = 116;
    private static final int SMALL_CARD_WIDTH = 78;
    private static final int SMALL_CARD_HEIGHT = 82;
    private static final int WIDEST_SMALL_CARD = 130;
    private static final int CLAIM_FROM = 136;
    private static final int CLAIM_WIDTH = 40;
    private static final int COUNT_BACKING = 0xD0;

    /** Where something came from, with its label from long to short. */
    enum Source {
        BOUGHT("Bought"),
        ORDERS("From buy orders", "Buy orders", "Orders"),
        SHOP("Back from your shop", "From your shop", "Your shop"),
        OTHER("Other items", "Other");

        private final List<String> labels;

        Source(String... labels) {
            this.labels = List.of(labels);
        }

        static Source of(String sent) {
            return switch (sent) {
                case "Market purchase" -> BOUGHT;
                case "Buy order fill" -> ORDERS;
                case "Listing removed", "Listing withdraw" -> SHOP;
                default -> OTHER;
            };
        }
    }

    enum State {
        ITEMS("", ""),
        EMPTY("Your inbox is empty", "Items from the shop wait here for you", "Shop items wait here"),
        FAILED("Could not load your inbox", "Press Refresh to try again", "Press Refresh"),
        LOADING("Loading your inbox...", "");

        private final String title;
        private final List<String> hints;

        State(String title, String... hints) {
            this.title = title;
            this.hints = List.of(hints);
        }
    }

    /** One thing that waits; received is null when the server's date cannot be read. */
    record Parcel(int slot, String name, long quantity, Source source, String from, @Nullable Instant received) {
        private static final Pattern QUANTITY = Pattern.compile("\\d{1,18}");
        private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT);

        /** Reads the server's own lines, which are always the last four; the lore of the item itself stands above them. */
        @Nullable
        static Parcel of(MenuEntry entry) {
            List<String> lines = entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
            String quantity = fromEnd(lines, 4, "Quantity: ");
            String from = fromEnd(lines, 3, "From: ");
            String received = fromEnd(lines, 2, "Received: ");
            if (!QUANTITY.matcher(quantity).matches() || from.isEmpty() || received.isEmpty() || !lines.getLast().equals("Click to claim")) {
                return null;
            }
            String name = MenuPainter.clean(entry.name());
            return new Parcel(entry.slot(), name.isEmpty() ? "Item" : name, Long.parseLong(quantity), Source.of(from), from, date(received));
        }

        private static String fromEnd(List<String> lines, int place, String prefix) {
            String line = lines.size() < place ? "" : lines.get(lines.size() - place);
            return line.startsWith(prefix) ? line.substring(prefix.length()) : "";
        }

        @Nullable
        private static Instant date(String sent) {
            try {
                return LocalDateTime.parse(sent, DATE).toInstant(ZoneOffset.UTC);
            } catch (DateTimeParseException unreadable) {
                return null;
            }
        }

        String count() {
            return "x" + quantity;
        }
    }

    /** What the server shows now. While it works it ignores every click. */
    record Inbox(State state, List<Parcel> parcels, boolean working, List<Integer> controls) {
        /** Null when this is not the inbox as it is known here. */
        @Nullable
        static Inbox of(List<MenuEntry> entries) {
            List<Parcel> parcels = new ArrayList<>();
            List<Integer> controls = new ArrayList<>();
            State state = null;
            boolean working = false;
            for (MenuEntry entry : entries) {
                String name = MenuPainter.clean(entry.name());
                if (entry.slot() < PAGE_SIZE) {
                    Parcel parcel = Parcel.of(entry);
                    if (parcel != null) {
                        parcels.add(parcel);
                    } else if (entry.slot() == STATE_SLOT && name.equals(State.EMPTY.title)) {
                        state = State.EMPTY;
                    } else if (entry.slot() == STATE_SLOT && name.equals(State.FAILED.title)) {
                        state = State.FAILED;
                    } else {
                        return null;
                    }
                } else if (entry.slot() == CLAIM_ALL && name.equals(WORKING)) {
                    working = true;
                } else if (name.equals(control(entry.slot()))) {
                    controls.add(entry.slot());
                } else {
                    return null;
                }
            }
            if (!controls.contains(MARKET) || !controls.contains(REFRESH) || state != null && !parcels.isEmpty()
                    || state == null && parcels.isEmpty() && !working) {
                return null;
            }
            parcels.sort(Comparator.comparingInt(Parcel::slot));
            State shown = state != null ? state : parcels.isEmpty() ? State.LOADING : State.ITEMS;
            return new Inbox(shown, List.copyOf(parcels), working, List.copyOf(controls));
        }

        private static String control(int slot) {
            return switch (slot) {
                case PREVIOUS -> "Previous page";
                case MARKET -> "Marketplace";
                case CLAIM_ALL -> "Claim all";
                case REFRESH -> "Refresh";
                case NEXT -> "Next page";
                default -> "";
            };
        }

        boolean offers(int slot) {
            return controls.contains(slot);
        }

        /** Only a server page without neighbours holds everything, so only then the number is the whole inbox. */
        List<String> waiting() {
            int count = parcels.size();
            return offers(PREVIOUS) ? List.of()
                    : offers(NEXT) ? List.of("More than " + count + " waiting", count + "+ waiting") : List.of(count + " waiting");
        }
    }

    private record Card(Parcel parcel, Rect box) {
    }

    private record Column(Source source, Rect box, Rect header, int total, List<Card> cards) {
    }

    private final Clock clock;
    private final BooleanSupplier full;
    private final ItemStack chest = new ItemStack(Items.ENDER_CHEST);
    private final Map<Source, ItemStack> pictures = new EnumMap<>(Map.of(
            Source.BOUGHT, new ItemStack(Items.EMERALD), Source.ORDERS, new ItemStack(Items.WRITABLE_BOOK),
            Source.SHOP, new ItemStack(Items.BARREL), Source.OTHER, new ItemStack(Items.CHEST)));

    @Nullable
    private Inbox inbox;
    private List<Column> columns = List.of();
    private List<Cell> cells = List.of();
    private final Map<Integer, Rect> buttons = new LinkedHashMap<>();
    private Rect head = new Rect(0, 0, 0, 0);
    private Rect claimAll = head;
    private Rect room = head;
    private final Map<Integer, List<String>> ages = new HashMap<>();
    private long agesAt = Long.MIN_VALUE;

    InboxView() {
        this(Clock.systemDefaultZone(), InboxView::noEmptySlot);
    }

    InboxView(Clock clock, BooleanSupplier full) {
        this.clock = clock;
        this.full = full;
    }

    static boolean supports(List<MenuEntry> entries) {
        return Inbox.of(entries) != null;
    }

    private static boolean noEmptySlot() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.getInventory().getFreeSlot() < 0;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        inbox = Inbox.of(entries);
        columns = List.of();
        cells = List.of();
        buttons.clear();
        ages.clear();
        agesAt = Long.MIN_VALUE;
        if (inbox == null) {
            return new MenuLayout(cells, 0, 1, null);
        }
        PageFrame frame = PageFrame.of(area);
        head = frame.title();
        int width = frame.size() == PageFrame.Size.LARGE ? CLAIM_ALL_WIDTH : SMALL_CLAIM_ALL_WIDTH;
        claimAll = new Rect(head.right() - width, head.y(), width, head.height());
        int top = head.bottom() + frame.size().gap;
        room = new Rect(area.x(), top, area.width(), frame.body().bottom() - top);
        // On a small page the place of the way back has no room for this name and the arrow.
        Rect back = frame.back();
        Rect market = new Rect(back.x(), back.y(), Math.max(back.width(), LABELLED), back.height());
        buttons.put(MARKET, market);
        buttons.put(REFRESH, frame.after(market, area.width() < LABELLED_FROM ? ICON_BUTTON : market.width()));

        List<List<Column>> pages = pages();
        int count = Math.max(1, pages.size());
        int current = Math.clamp(page, 0, count - 1);
        List<Cell> placed = new ArrayList<>();
        if (inbox.state() == State.ITEMS) {
            columns = pages.get(current);
            columns.forEach(column -> column.cards().forEach(card -> placed.add(cell(card.parcel().slot(), card.box()))));
        } else {
            placed.add(cell(STATE, room));
        }
        if (inbox.offers(CLAIM_ALL)) {
            placed.add(cell(CLAIM_ALL, claimAll));
        }
        buttons.forEach((slot, box) -> placed.add(cell(slot, box)));
        cells = List.copyOf(placed);
        boolean turns = count > 1 || serverPage(false) >= 0 || serverPage(true) >= 0;
        return new MenuLayout(cells, current, count, turns ? frame.pager() : null);
    }

    @Override
    public int serverPage(boolean next) {
        int slot = next ? NEXT : PREVIOUS;
        return inbox != null && inbox.offers(slot) ? slot : NONE;
    }

    /** Every page holds the next items of the first sources that are left, so a source that is done gives its room to the others. */
    private List<List<Column>> pages() {
        Map<Source, List<Parcel>> groups = new EnumMap<>(Source.class);
        inbox.parcels().forEach(parcel -> groups.computeIfAbsent(parcel.source(), source -> new ArrayList<>()).add(parcel));
        Map<Source, List<Parcel>> left = new EnumMap<>(groups);
        int gap = room.width() >= WIDE_FROM ? Ui.NORMAL : Ui.SMALL;
        int most = Math.max(1, (room.width() + gap) / (MIN_COLUMN + gap));
        int header = room.height() >= 250 ? 35 : room.height() >= 190 ? 26 : 16;
        int padding = room.height() >= 190 ? Ui.NORMAL : Ui.SMALL;
        List<List<Column>> pages = new ArrayList<>();
        while (!left.isEmpty()) {
            List<Source> shown = left.keySet().stream().limit(most).toList();
            List<Column> page = new ArrayList<>();
            for (int i = 0; i < shown.size(); i++) {
                int start = i * (room.width() + gap) / shown.size();
                int end = (i + 1) * (room.width() + gap) / shown.size() - gap;
                Rect box = new Rect(room.x() + start, room.y(), end - start, room.height());
                List<Parcel> waiting = left.get(shown.get(i));
                List<Rect> places = places(new Rect(box.x() + padding, box.y() + header, box.width() - 2 * padding,
                        box.height() - header - padding), waiting.size());
                List<Card> cards = new ArrayList<>();
                for (int j = 0; j < places.size(); j++) {
                    cards.add(new Card(waiting.get(j), places.get(j)));
                }
                page.add(new Column(shown.get(i), box, new Rect(box.x() + padding, box.y(), box.width() - 2 * padding, header),
                        groups.get(shown.get(i)).size(), List.copyOf(cards)));
                if (places.size() == waiting.size()) {
                    left.remove(shown.get(i));
                } else {
                    left.put(shown.get(i), waiting.subList(places.size(), waiting.size()));
                }
            }
            pages.add(List.copyOf(page));
        }
        return pages;
    }

    /** The places for as many of these cards as fit, at least one. */
    static List<Rect> places(Rect inner, int count) {
        int gap = Ui.SMALL;
        int half = (inner.width() - gap) / 2;
        int halfHeight = Math.min(HIGHEST_CARD, (inner.height() - gap) / 2);
        if ((count == 3 || count == 4) && half < WIDEST_SMALL_CARD && half >= SMALL_CARD_WIDTH && halfHeight >= SMALL_CARD_HEIGHT) {
            int second = inner.x() + inner.width() - half;
            int low = inner.y() + halfHeight + gap;
            List<Rect> places = new ArrayList<>();
            if (count == 3) {
                places.add(new Rect(inner.x(), inner.y(), inner.width(), halfHeight));
            } else {
                places.add(new Rect(inner.x(), inner.y(), half, halfHeight));
                places.add(new Rect(second, inner.y(), half, halfHeight));
            }
            places.add(new Rect(inner.x(), low, half, halfHeight));
            places.add(new Rect(second, low, half, halfHeight));
            return List.copyOf(places);
        }
        int mostAcross = Math.max(1, (inner.width() + gap) / (MIN_CARD + gap));
        int mostRows = Math.max(1, (inner.height() + gap) / (MIN_ROW + gap));
        int shown = Math.min(count, mostAcross * mostRows);
        int across = 1;
        while (across < mostAcross && ((inner.width() + gap) / across - gap > WIDEST_CARD || height(inner, gap, shown, across) < BIG_CARD)) {
            across++;
        }
        int height = height(inner, gap, shown, across);
        List<Rect> places = new ArrayList<>();
        for (int i = 0; i < shown; i++) {
            int start = i % across * (inner.width() + gap) / across;
            int end = (i % across + 1) * (inner.width() + gap) / across - gap;
            places.add(new Rect(inner.x() + start, inner.y() + i / across * (height + gap), end - start, height));
        }
        return List.copyOf(places);
    }

    private static int height(Rect inner, int gap, int count, int across) {
        return Math.min(HIGHEST_CARD, (inner.height() + gap) / Math.ceilDiv(count, across) - gap);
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
    public int press(int slot, int button, boolean shift) {
        boolean open = inbox != null && !inbox.working() && !shift && slot < FIRST_VIRTUAL;
        boolean turns = slot != NONE && (slot == serverPage(false) || slot == serverPage(true));
        return open && (turns || cells.stream().anyMatch(cell -> cell.slot() == slot)) ? slot : NONE;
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
        if (inbox == null) {
            return List.of();
        }
        String wait = inbox.working() ? WORKING : "";
        for (Parcel parcel : inbox.parcels()) {
            if (parcel.slot() == id) {
                List<String> age = age(parcel);
                return said(parcel.name(), parcel.quantity() + (parcel.quantity() == 1 ? " item" : " items"),
                        parcel.source() == Source.OTHER ? "From: " + parcel.from() : parcel.source().labels.getFirst(),
                        age.isEmpty() ? "" : age.getFirst(), inbox.working() ? WORKING : "Claim");
            }
        }
        return switch (id) {
            case STATE -> inbox.state() == State.ITEMS ? List.of() : said(inbox.state().title, inbox.state().hints.getFirst());
            case CLAIM_ALL -> said("Claim all", "Takes what fits in your inventory", full.getAsBoolean() ? "You have no empty slot" : "");
            case MARKET -> said("Market", wait);
            case REFRESH -> said("Refresh", wait);
            default -> List.of();
        };
    }

    private static List<String> said(String... lines) {
        return Stream.of(lines).filter(line -> !line.isEmpty()).toList();
    }

    /** From long to short; read again only when the minute changes. */
    private List<String> age(Parcel parcel) {
        Instant now = clock.instant();
        long minute = Math.floorDiv(now.getEpochSecond(), 60L);
        if (minute != agesAt) {
            agesAt = minute;
            ages.clear();
        }
        return ages.computeIfAbsent(parcel.slot(), slot -> age(parcel.received(), now, clock.getZone()));
    }

    /** Empty when the date is not known, or so far ahead that the clock of this PC must be wrong. */
    static List<String> age(@Nullable Instant received, Instant now, ZoneId zone) {
        long minutes = received == null ? Long.MIN_VALUE : ChronoUnit.MINUTES.between(received, now);
        if (minutes < -5) {
            return List.of();
        }
        if (minutes < 1) {
            return List.of("Just now");
        }
        if (minutes < 60) {
            return List.of(minutes + " min ago", minutes + "m ago");
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return List.of(hours + (hours == 1 ? " hour ago" : " hours ago"), hours + "h ago");
        }
        long days = Math.max(1, ChronoUnit.DAYS.between(received.atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate()));
        return List.of(days == 1 ? "Yesterday" : days + " days ago", days + "d ago");
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (inbox != null) {
            new Painter(g, UiFonts.select(font), stacks, pointed).draw(inbox);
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

        void draw(Inbox inbox) {
            heading(inbox);
            if (inbox.state() == State.ITEMS) {
                columns.forEach(column -> column(column, inbox));
            } else {
                state(inbox.state());
            }
            buttons.forEach((slot, box) -> button(slot, box, inbox));
        }

        private void heading(Inbox inbox) {
            boolean claims = inbox.offers(CLAIM_ALL);
            if (claims || inbox.working()) {
                Ui.button(g, font, claimAll, null, List.of(claims ? "Claim all" : WORKING), claims ? Look.PRIMARY : Look.OFF, pointed == CLAIM_ALL);
            }
            Rect title = new Rect(head.x(), head.y(), claimAll.x() - Ui.NORMAL - head.x(), head.height());
            Ui.text(g, font, TITLE, title, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.TEXT);
            if (inbox.state() != State.ITEMS) {
                return;
            }
            int left = title.x() + Math.round(font.width(TITLE) * Ui.Type.TITLE.in(font, TITLE, title.width())) + Ui.NORMAL;
            int top = head.y() + (head.height() - GLYPH + 1) / 2;
            int space = title.right() - left;
            String waiting = Ui.fitting(font, inbox.waiting(), space);
            boolean crowded = full.getAsBoolean();
            String warning = !crowded ? "" : Ui.fitting(font, List.of("No empty slot in your inventory", "No empty slot"),
                    space - font.width(waiting) - GLYPH);
            if (warning.isEmpty() && crowded) {
                warning = Ui.fitting(font, List.of("No empty slot"), space);
                waiting = warning.isEmpty() ? waiting : "";
            }
            text(waiting, left, top, UiPalette.MUTED);
            text(warning, left + (waiting.isEmpty() ? 0 : font.width(waiting) + GLYPH), top, UiPalette.ORANGE);
        }

        private void column(Column column, Inbox inbox) {
            Ui.card(g, column.box(), Ui.State.PLAIN, false);
            Rect header = column.header();
            int size = header.height() >= 20 ? SPRITE : 3 * SPRITE / 4;
            int top = header.y() + (header.height() - GLYPH + 1) / 2;
            ShopArt.item(g, font, pictures.get(column.source()), header.x(), header.y() + (header.height() - size) / 2, (float) size / SPRITE, 0, 0);
            int left = header.x() + size + (size < SPRITE ? Ui.SMALL : Ui.NORMAL);
            // With more pages on the server this is not all there is.
            String total = inbox.offers(PREVIOUS) || inbox.offers(NEXT) ? "" : Integer.toString(column.total());
            int right = header.right() - font.width(total);
            text(total, right, top, UiPalette.MUTED);
            text(Ui.fitting(font, column.source().labels, right - Ui.SMALL - left), left, top, UiPalette.TEXT);
            column.cards().forEach(card -> card(card, inbox.working()));
        }

        private void card(Card card, boolean working) {
            Rect box = card.box();
            boolean hovered = !working && card.parcel().slot() == pointed;
            ShopArt.panel(g, box, UiPalette.BACKDROP, hovered ? UiPalette.CYAN : 0);
            Look look = working ? Look.OFF : hovered ? Look.PRIMARY : Look.QUIET;
            if (box.width() < WIDEST_SMALL_CARD && box.height() >= SMALL_CARD_HEIGHT) {
                small(card.parcel(), box, look);
            } else if (box.height() >= BIG_CARD) {
                big(card.parcel(), box, look);
            } else {
                row(card.parcel(), box, look);
            }
        }

        private void big(Parcel parcel, Rect box, Look look) {
            boolean roomy = box.height() >= ROOMY_CARD;
            int size = SPRITE * (roomy && box.width() >= 180 ? 4 : 3);
            int side = size > 48 ? Ui.WIDE : Ui.NORMAL;
            picture(parcel, new Rect(box.x() + side, box.y() + (box.height() - size) / 2, size, size), box);
            int left = box.x() + size + 2 * side;
            int width = box.right() - Ui.NORMAL - left;
            int claimHeight = (roomy ? Ui.Button.NORMAL : Ui.Button.SMALL).height;
            Rect claim = new Rect(left, box.bottom() - Ui.NORMAL - claimHeight, width, claimHeight);
            List<String> name = Ui.wrap(font, parcel.name(), width, 2);
            String age = Ui.fitting(font, age(parcel), width);
            int number = Ui.Type.TITLE.height();
            int height = name.size() * Ui.LINE + Ui.TIGHT + number + (age.isEmpty() ? 0 : Ui.SMALL + GLYPH);
            int y = box.y() + (claim.y() - box.y() - height) / 2;
            y = lines(name, left, y, width, Ui.Align.LEFT) + Ui.TIGHT;
            Ui.number(g, font, List.of(parcel.count()), new Rect(left, y, width, number), Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.TEXT);
            text(age, left, y + number + Ui.SMALL, UiPalette.MUTED);
            Ui.button(g, font, claim, null, CLAIM, look, false);
        }

        private void small(Parcel parcel, Rect box, Look look) {
            boolean roomy = box.height() >= ROOMY_CARD;
            int side = roomy ? Ui.NORMAL : Ui.SMALL;
            int claimHeight = (roomy ? Ui.Button.NORMAL : Ui.Button.SMALL).height;
            Rect claim = new Rect(box.x() + side, box.bottom() - side - claimHeight, box.width() - 2 * side, claimHeight);
            int width = box.width() - 2 * Ui.SMALL;
            String age = Ui.fitting(font, age(parcel), width);
            int ageTop = claim.y() - Ui.SMALL - GLYPH;
            text(age, box.x() + (box.width() - font.width(age)) / 2, ageTop, UiPalette.MUTED);
            List<String> name = Ui.wrap(font, parcel.name(), width, 2);
            int nameTop = (age.isEmpty() ? claim.y() - Ui.SMALL : ageTop - 1) - name.size() * Ui.LINE;
            lines(name, box.x() + Ui.SMALL, nameTop, width, Ui.Align.CENTER);
            int size = nameTop - box.y() >= 36 ? 2 * SPRITE : nameTop - box.y() >= 28 ? 3 * SPRITE / 2 : SPRITE;
            Rect icon = new Rect(box.x() + (box.width() - size) / 2, box.y() + (nameTop - box.y() - size) / 2, size, size);
            picture(parcel, icon, box);
            if (parcel.quantity() > 1 && font.width(parcel.count()) <= width - Ui.SMALL) {
                count(parcel.count(), box.right() - Ui.SMALL - 1, nameTop - 3);
            }
            Ui.button(g, font, claim, null, CLAIM, look, false);
        }

        private void row(Parcel parcel, Rect box, Look look) {
            int size = box.width() >= 170 && box.height() >= 40 ? 2 * SPRITE : 3 * SPRITE / 2;
            picture(parcel, new Rect(box.x() + Ui.SMALL, box.y() + (box.height() - size) / 2, size, size), box);
            int left = box.x() + size + 2 * Ui.SMALL;
            int right = box.right() - Ui.SMALL;
            if (box.width() >= CLAIM_FROM) {
                int height = Ui.Button.SMALL.height;
                Ui.button(g, font, new Rect(right - CLAIM_WIDTH, box.y() + (box.height() - height) / 2, CLAIM_WIDTH, height), null, CLAIM, look, false);
                right -= CLAIM_WIDTH + Ui.SMALL;
            }
            List<String> name = Ui.wrap(font, parcel.name(), right - left, box.height() >= 38 ? 2 : 1);
            int y = lines(name, left, box.y() + (box.height() - name.size() * Ui.LINE - GLYPH) / 2, right - left, Ui.Align.LEFT);
            if (Ui.number(g, font, List.of(parcel.count()), new Rect(left, y, right - left, GLYPH), Ui.Type.BODY, Ui.Align.LEFT, UiPalette.TEXT)) {
                left += font.width(parcel.count()) + Ui.NORMAL;
            }
            text(Ui.fitting(font, age(parcel), right - left), left, y, UiPalette.MUTED);
        }

        /** Returns where the next line would start. */
        private int lines(List<String> lines, int left, int top, int width, Ui.Align align) {
            int y = top;
            for (String line : lines) {
                Ui.text(g, font, line, new Rect(left, y, width, GLYPH), Ui.Type.BODY, align, UiPalette.TEXT);
                y += Ui.LINE;
            }
            return y;
        }

        private void picture(Parcel parcel, Rect icon, Rect box) {
            int x = icon.x() + icon.width() / 2;
            int y = icon.y() + icon.height() / 2;
            int edge = Math.min(Math.min(x - box.x(), box.right() - x), Math.min(y - box.y(), box.bottom() - y));
            ShopArt.glow(g, x, y, Math.min(icon.width() * 3 / 4, edge - 1), UiPalette.CYAN);
            ShopArt.item(g, font, stacks.apply(parcel.slot()), icon.x(), icon.y(), (float) icon.width() / SPRITE, 0, 0);
        }

        private void count(String value, int right, int bottom) {
            int left = right - font.width(value);
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEMS);
            ShopArt.panel(g, new Rect(left - 2, bottom - GLYPH - 1, right - left + 3, GLYPH + 2), MenuPainter.alpha(UiPalette.BACKDROP, COUNT_BACKING), 0);
            text(value, left, bottom - GLYPH, UiPalette.TEXT);
            g.pose().popPose();
        }

        private void state(State state) {
            Ui.card(g, room, Ui.State.PLAIN, false);
            int color = state == State.FAILED ? UiPalette.RED : UiPalette.TEXT;
            int size = SPRITE * (room.height() >= 130 ? 4 : room.height() >= 76 ? 2 : 0);
            Rect line = new Rect(room.x() + Ui.NORMAL, room.y(), room.width() - 2 * Ui.NORMAL, Ui.Type.TITLE.height());
            String hint = Ui.fitting(font, state.hints, line.width());
            int picture = size == 0 ? 0 : size + Ui.NORMAL;
            int y = room.y() + (room.height() - picture - line.height() - (hint.isEmpty() ? 0 : Ui.SMALL + GLYPH)) / 2;
            int middle = room.x() + room.width() / 2;
            if (size > 0) {
                ShopArt.glow(g, middle, y + size / 2, Math.min(size * 3 / 4, y + size / 2 - room.y() - 1),
                        state == State.FAILED ? UiPalette.RED : UiPalette.CYAN);
                ShopArt.item(g, font, chest, middle - size / 2, y, (float) size / SPRITE, 0, 0);
            }
            Rect title = new Rect(line.x(), y + picture, line.width(), line.height());
            Ui.text(g, font, state.title, title, Ui.Type.TITLE, Ui.Align.CENTER, color);
            text(hint, middle - font.width(hint) / 2, title.bottom() + Ui.SMALL, UiPalette.MUTED);
        }

        private void button(int slot, Rect box, Inbox inbox) {
            boolean market = slot == MARKET;
            Ui.button(g, font, box, market ? Icon.BACK : Icon.REFRESH, List.of(market ? "Market" : "Refresh"), inbox.working() ? Look.OFF : Look.QUIET,
                    slot == pointed);
        }

        private void text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, top, 1, color);
            }
        }
    }
}
