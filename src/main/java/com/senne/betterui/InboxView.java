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
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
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

    private static final int GLYPH = 8;
    private static final int LINE = 10;
    private static final int SPRITE = 16;
    private static final int GAP = 4;
    private static final int WIDE_GAP = 7;
    private static final int OVER_ITEMS = 200;
    private static final int LARGE_FROM = 220;
    private static final int LARGEST_FROM = 300;
    private static final int LABELLED_FROM = 320;
    private static final int ROOMY_FROM = 400;
    private static final int WIDE_FROM = 540;
    private static final int ICON_BUTTON = 20;
    private static final int PAGE_BUTTON = 104;
    private static final int PAGER = 96;
    private static final int WIDEST_CLAIM_ALL = 211;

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
    private static final int CLAIM_HEIGHT = 15;
    private static final float SMALL = 0.75F;
    private static final int SMALL_LINE = 7;
    private static final int COUNT_BACKING = 0xD0;
    private static final String ELLIPSIS = "...";
    private static final List<Rect> RELOAD = List.of(new Rect(2, 0, 4, 1), new Rect(7, 0, 1, 1), new Rect(1, 1, 1, 1), new Rect(6, 1, 2, 1),
            new Rect(0, 2, 1, 1), new Rect(5, 2, 3, 1), new Rect(0, 3, 1, 1), new Rect(0, 4, 1, 1), new Rect(7, 4, 1, 1),
            new Rect(1, 5, 1, 1), new Rect(6, 5, 1, 1), new Rect(2, 6, 4, 1));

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
            return offers(PREVIOUS) ? List.of(count + " on this page")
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
    private final ItemStack compass = new ItemStack(Items.COMPASS);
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
        boolean large = area.height() >= LARGE_FROM;
        boolean largest = area.height() >= LARGEST_FROM;
        int gap = largest ? 8 : large ? 6 : GAP;
        int footHeight = largest ? 26 : large ? 20 : SPRITE;
        head = new Rect(area.x(), area.y(), area.width(), large ? 2 * SPRITE : SPRITE);
        int width = large ? Math.min(WIDEST_CLAIM_ALL, area.width() / 3) : Math.min(120, area.width() * 2 / 5);
        claimAll = new Rect(head.right() - width, head.y(), width, head.height());
        Rect foot = new Rect(area.x(), area.bottom() - footHeight, area.width(), footHeight);
        room = new Rect(area.x(), head.bottom() + gap, area.width(), foot.y() - gap - head.bottom() - gap);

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
        Rect pager = placeFoot(foot, large, current == 0, current == count - 1);
        buttons.forEach((slot, box) -> placed.add(cell(slot, box)));
        cells = List.copyOf(placed);
        return new MenuLayout(cells, current, count, pager);
    }

    // The pages of the server stand beyond the first and last page here, so none of the pages here is skipped.
    @Nullable
    private Rect placeFoot(Rect foot, boolean large, boolean first, boolean last) {
        boolean labelled = foot.width() >= LABELLED_FROM;
        boolean wide = foot.width() >= WIDE_FROM;
        boolean roomy = large && foot.width() >= ROOMY_FROM;
        int space = roomy ? 6 : GAP;
        Rect market = new Rect(foot.x(), foot.y(), !labelled ? ICON_BUTTON : roomy ? 112 : 92, foot.height());
        buttons.put(MARKET, market);
        buttons.put(REFRESH, new Rect(market.right() + space, foot.y(), !labelled ? ICON_BUTTON : roomy ? 90 : 64, foot.height()));
        int right = foot.right();
        for (int slot : new int[] {NEXT, PREVIOUS}) {
            if (inbox.offers(slot) && (slot == NEXT ? last : first)) {
                int width = wide ? PAGE_BUTTON : ICON_BUTTON;
                buttons.put(slot, new Rect(right - width, foot.y(), width, foot.height()));
                right -= width + GAP;
            }
        }
        if (first && last) {
            return null;
        }
        int middle = wide ? foot.x() + (foot.width() - PAGER) / 2 : foot.right();
        return new Rect(Math.min(middle, right - PAGER), foot.y() + (foot.height() - FlatButton.HEIGHT) / 2, PAGER, FlatButton.HEIGHT);
    }

    /** Every page holds the next items of the first sources that are left, so a source that is done gives its room to the others. */
    private List<List<Column>> pages() {
        Map<Source, List<Parcel>> groups = new EnumMap<>(Source.class);
        inbox.parcels().forEach(parcel -> groups.computeIfAbsent(parcel.source(), source -> new ArrayList<>()).add(parcel));
        Map<Source, List<Parcel>> left = new EnumMap<>(groups);
        int gap = room.width() >= WIDE_FROM ? WIDE_GAP : GAP;
        int most = Math.max(1, (room.width() + gap) / (MIN_COLUMN + gap));
        int header = room.height() >= 250 ? 35 : room.height() >= 190 ? 26 : 16;
        int padding = room.height() >= 250 ? 10 : room.height() >= 190 ? 6 : GAP;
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
        int gap = inner.height() >= 160 ? 6 : GAP;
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
        return open && cells.stream().anyMatch(cell -> cell.slot() == slot) ? slot : NONE;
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
            case MARKET -> said("Marketplace", wait);
            case REFRESH -> said("Refresh", wait);
            case PREVIOUS -> said("Earlier items", wait);
            case NEXT -> said("More items", wait);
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
            boolean large = head.height() > SPRITE;
            boolean claims = inbox.offers(CLAIM_ALL);
            if (claims || inbox.working()) {
                ShopArt.button(g, font, claimAll, null, List.of(claims ? "Claim all" : WORKING), claims ? Look.PRIMARY : Look.OFF, pointed == CLAIM_ALL);
            }
            ShopArt.item(g, font, chest, head.x(), head.y(), large ? 2 : 1, 0, 0);
            int left = head.x() + head.height() + (large ? GLYPH : GAP);
            int top = head.y() + (large ? 2 : GAP);
            ShopArt.text(g, font, TITLE, left, top, large ? 2 : 1, UiPalette.TEXT);
            if (inbox.state() != State.ITEMS) {
                return;
            }
            if (large) {
                top += 20;
            } else {
                left += font.width(TITLE) + GLYPH;
            }
            int space = claimAll.x() - GLYPH - left;
            String waiting = ShopArt.fitting(font, inbox.waiting(), space);
            boolean crowded = full.getAsBoolean();
            String warning = !crowded ? "" : ShopArt.fitting(font, List.of("No empty slot in your inventory", "No empty slot"),
                    space - font.width(waiting) - GLYPH);
            if (warning.isEmpty() && crowded) {
                warning = ShopArt.fitting(font, List.of("No empty slot"), space);
                waiting = warning.isEmpty() ? waiting : "";
            }
            text(waiting, left, top, UiPalette.MUTED);
            text(warning, left + (waiting.isEmpty() ? 0 : font.width(waiting) + GLYPH), top, UiPalette.ORANGE);
        }

        private void column(Column column, Inbox inbox) {
            ShopArt.panel(g, column.box(), UiPalette.RAISED, 0);
            Rect header = column.header();
            float scale = header.height() >= 20 ? 1 : SMALL;
            int size = Math.round(SPRITE * scale);
            int top = header.y() + (header.height() - GLYPH + 1) / 2;
            ShopArt.item(g, font, pictures.get(column.source()), header.x(), header.y() + (header.height() - size) / 2, scale, 0, 0);
            int left = header.x() + size + (scale < 1 ? GAP : 7);
            // With more pages on the server this is not all there is.
            String total = inbox.offers(PREVIOUS) || inbox.offers(NEXT) ? "" : Integer.toString(column.total());
            int right = header.right() - font.width(total);
            text(total, right, top, UiPalette.MUTED);
            text(ShopArt.fitting(font, column.source().labels, right - GAP - left), left, top, UiPalette.TEXT);
            column.cards().forEach(card -> card(card, inbox.working()));
        }

        private void card(Card card, boolean working) {
            Rect box = card.box();
            boolean hovered = !working && card.parcel().slot() == pointed;
            ShopArt.panel(g, box, UiPalette.BACKDROP, hovered ? UiPalette.CYAN : 0);
            Look look = working ? Look.OFF : hovered ? Look.PRIMARY : null;
            if (box.width() < WIDEST_SMALL_CARD && box.height() >= SMALL_CARD_HEIGHT) {
                small(card.parcel(), box, look);
            } else if (box.height() >= BIG_CARD) {
                big(card.parcel(), box, look);
            } else {
                row(card.parcel(), box, look);
            }
        }

        private void big(Parcel parcel, Rect box, @Nullable Look look) {
            boolean roomy = box.height() >= ROOMY_CARD;
            int size = SPRITE * (roomy && box.width() >= 180 ? 4 : 3);
            picture(parcel, new Rect(box.x() + (size > 48 ? 14 : 8), box.y() + (box.height() - size) / 2, size, size), box);
            int left = box.x() + size + (size > 48 ? 26 : 16);
            int width = box.right() - GLYPH - left;
            int claimHeight = roomy ? 20 : CLAIM_HEIGHT;
            Rect claim = new Rect(left, box.bottom() - (roomy ? LINE : 6) - claimHeight, width, claimHeight);
            Name name = name(parcel.name(), width, 2);
            String age = ShopArt.fitting(font, age(parcel), width);
            int y = box.y() + (claim.y() - box.y() - name.height() - 18 - (age.isEmpty() ? 0 : GAP + GLYPH)) / 2;
            name.draw(left, y, false, width);
            y += name.height() + 2;
            ShopArt.text(g, font, parcel.count(), left, y, scale(parcel.count(), width, 2, 1.5F, 1), UiPalette.TEXT);
            text(age, left, y + 16 + GAP, UiPalette.MUTED);
            claim(claim, look);
        }

        private void small(Parcel parcel, Rect box, @Nullable Look look) {
            boolean roomy = box.height() >= ROOMY_CARD;
            int claimHeight = roomy ? 20 : CLAIM_HEIGHT;
            Rect claim = new Rect(box.x() + (roomy ? GLYPH : 5), box.bottom() - (roomy ? GLYPH : 5) - claimHeight,
                    box.width() - 2 * (roomy ? GLYPH : 5), claimHeight);
            int width = box.width() - 2 * GAP;
            String age = ShopArt.fitting(font, age(parcel), width);
            int ageTop = claim.y() - GAP - GLYPH;
            text(age, box.x() + (box.width() - font.width(age)) / 2, ageTop, UiPalette.MUTED);
            Name name = name(parcel.name(), width, 1);
            int nameTop = (age.isEmpty() ? claim.y() - GAP : ageTop - 1) - name.height();
            name.draw(box.x() + GAP, nameTop, true, width);
            int size = nameTop - box.y() >= 36 ? 2 * SPRITE : nameTop - box.y() >= 28 ? 3 * SPRITE / 2 : SPRITE;
            Rect icon = new Rect(box.x() + (box.width() - size) / 2, box.y() + (nameTop - box.y() - size) / 2, size, size);
            picture(parcel, icon, box);
            if (parcel.quantity() > 1) {
                count(parcel.count(), box.right() - 5, nameTop - 3, box.width() / 2);
            }
            claim(claim, look);
        }

        private void row(Parcel parcel, Rect box, @Nullable Look look) {
            int size = box.width() >= 170 && box.height() >= 40 ? 2 * SPRITE : 3 * SPRITE / 2;
            picture(parcel, new Rect(box.x() + 5, box.y() + (box.height() - size) / 2, size, size), box);
            int left = box.x() + 5 + size + 6;
            int right = box.right() - 5;
            if (box.width() >= CLAIM_FROM) {
                right -= CLAIM_WIDTH;
                claim(new Rect(right, box.y() + (box.height() - CLAIM_HEIGHT) / 2, CLAIM_WIDTH, CLAIM_HEIGHT), look);
                right -= 5;
            }
            int width = right - left;
            Name name = name(parcel.name(), width, box.height() >= 38 ? 2 : 1);
            int y = box.y() + (box.height() - name.height() - GLYPH) / 2;
            name.draw(left, y, false, width);
            y += name.height();
            float scale = scale(parcel.count(), width, 1, SMALL, 0.5F);
            ShopArt.text(g, font, parcel.count(), left, y, scale, UiPalette.TEXT);
            int after = left + Math.round(font.width(parcel.count()) * scale) + 6;
            text(ShopArt.fitting(font, age(parcel), right - after), after, y, UiPalette.MUTED);
        }

        private void claim(Rect box, @Nullable Look look) {
            if (look != null) {
                ShopArt.button(g, font, box, null, List.of("Claim"), look, false);
                return;
            }
            ShopArt.panel(g, box, UiPalette.HOVER, 0);
            text("Claim", box.x() + (box.width() - font.width("Claim")) / 2, box.y() + (box.height() - GLYPH + 1) / 2, UiPalette.CYAN);
        }

        private void picture(Parcel parcel, Rect icon, Rect box) {
            int x = icon.x() + icon.width() / 2;
            int y = icon.y() + icon.height() / 2;
            int edge = Math.min(Math.min(x - box.x(), box.right() - x), Math.min(y - box.y(), box.bottom() - y));
            ShopArt.glow(g, x, y, Math.min(icon.width() * 3 / 4, edge - 1), UiPalette.CYAN);
            ShopArt.item(g, font, stacks.apply(parcel.slot()), icon.x(), icon.y(), (float) icon.width() / SPRITE, 0, 0);
        }

        private void count(String value, int right, int bottom, int width) {
            float scale = scale(value, width, 1, SMALL, 0.5F);
            int wide = Math.round(font.width(value) * scale);
            int top = bottom - Math.round(GLYPH * scale);
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEMS);
            ShopArt.panel(g, new Rect(right - wide - 2, top - 1, wide + 3, bottom - top + 2), MenuPainter.alpha(UiPalette.BACKDROP, COUNT_BACKING), 0);
            ShopArt.text(g, font, value, right - wide, top, scale, UiPalette.TEXT);
            g.pose().popPose();
        }

        private void state(State state) {
            ShopArt.panel(g, room, UiPalette.RAISED, 0);
            int width = room.width() - 2 * GLYPH;
            int size = SPRITE * (room.height() >= 130 ? 4 : room.height() >= 76 ? 2 : 0);
            float scale = scale(state.title, width, room.height() >= 130 ? 2 : 1, 1, SMALL);
            String hint = ShopArt.fitting(font, state.hints, width);
            int middle = room.x() + room.width() / 2;
            int titleHeight = Math.round(GLYPH * scale);
            int y = room.y() + (room.height() - (size == 0 ? 0 : size + GLYPH) - titleHeight - (hint.isEmpty() ? 0 : 6 + GLYPH)) / 2;
            if (size > 0) {
                ShopArt.glow(g, middle, y + size / 2, Math.min(size * 3 / 4, y + size / 2 - room.y() - 1),
                        state == State.FAILED ? UiPalette.RED : UiPalette.CYAN);
                ShopArt.item(g, font, chest, middle - size / 2, y, (float) size / SPRITE, 0, 0);
                y += size + GLYPH;
            }
            ShopArt.text(g, font, state.title, middle - Math.round(font.width(state.title) * scale / 2), y, scale,
                    state == State.FAILED ? UiPalette.RED : UiPalette.TEXT);
            text(hint, middle - font.width(hint) / 2, y + titleHeight + 6, UiPalette.MUTED);
        }

        private void button(int slot, Rect box, Inbox inbox) {
            boolean hovered = !inbox.working() && slot == pointed;
            boolean retry = slot == REFRESH && inbox.state() == State.FAILED;
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered || retry ? UiPalette.CYAN : 0);
            int color = inbox.working() ? UiPalette.DISABLED : UiPalette.TEXT;
            int iconColor = inbox.working() ? UiPalette.DISABLED : UiPalette.CYAN;
            switch (slot) {
                case MARKET -> {
                    int size = box.height() >= 20 ? SPRITE : 3 * SPRITE / 4;
                    int left = labelled("Marketplace", size, box, color);
                    ShopArt.item(g, font, compass, left, box.y() + (box.height() - size) / 2, (float) size / SPRITE, 0, 0);
                }
                case REFRESH -> {
                    int left = labelled("Refresh", 8, box, color);
                    int top = box.y() + (box.height() - 7) / 2;
                    RELOAD.forEach(run -> g.fill(left + run.x(), top + run.y(), left + run.right(), top + run.bottom(), iconColor));
                }
                default -> {
                    Icon icon = slot == PREVIOUS ? Icon.LEFT : Icon.RIGHT;
                    int left = labelled(slot == PREVIOUS ? "Earlier items" : "More items", icon.width(), box, color);
                    ShopArt.icon(g, icon, left, box.y() + (box.height() - icon.height()) / 2, 1, iconColor);
                }
            }
        }

        /** Writes the label where it fits and returns where the picture before it starts. */
        private int labelled(String label, int size, Rect box, int color) {
            String shown = ShopArt.fitting(font, List.of(label), box.width() - size - 3 * GAP);
            int left = box.x() + (box.width() - size - (shown.isEmpty() ? 0 : GAP + font.width(shown))) / 2;
            text(shown, left + size + GAP, box.y() + (box.height() - GLYPH + 1) / 2, color);
            return left;
        }

        /** The lines of a name, all at one size. */
        private record Name(Painter painter, List<String> lines, float scale) {
            int height() {
                return Math.max(LINE, lines.size() * pitch());
            }

            void draw(int left, int top, boolean centered, int width) {
                int y = top + (height() - lines.size() * pitch()) / 2;
                for (String line : lines) {
                    int shift = centered ? (width - Math.round(painter.font.width(line) * scale)) / 2 : 0;
                    ShopArt.text(painter.g, painter.font, line, left + shift, y, scale, UiPalette.TEXT);
                    y += pitch();
                }
            }

            private int pitch() {
                return scale < 1 ? SMALL_LINE : LINE;
            }
        }

        // A smaller name comes before a broken word or a cut one, and has room for one line more.
        private Name name(String value, int width, int most) {
            boolean whole = Stream.of(value.split(" ")).allMatch(word -> font.width(word) <= width) && split(value, width).size() <= most;
            return whole ? new Name(this, split(value, width), 1) : new Name(this, wrap(value, (int) (width / SMALL), most + 1), SMALL);
        }

        private List<String> split(String value, int width) {
            return font.getSplitter().splitLines(value, Math.max(1, width), Style.EMPTY).stream().map(FormattedText::getString).toList();
        }

        private List<String> wrap(String value, int width, int most) {
            List<String> lines = split(value, width);
            if (lines.size() <= most) {
                return lines;
            }
            List<String> shown = new ArrayList<>(lines.subList(0, most - 1));
            shown.add(fit(String.join(" ", lines.subList(most - 1, lines.size())), width));
            return shown;
        }

        private String fit(String value, int width) {
            if (font.width(value) <= width) {
                return value;
            }
            int start = width - font.width(ELLIPSIS);
            return start < 0 ? "" : font.plainSubstrByWidth(value, start).stripTrailing() + ELLIPSIS;
        }

        // Below the last step a text shrinks to exactly its room, so a number is never cut.
        private float scale(String value, int width, float... largestFirst) {
            float fitting = ShopArt.scaleFor(font, value, width, largestFirst);
            return fitting > 0 ? fitting : (float) Math.max(1, width) / font.width(value);
        }

        private void text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, top, 1, color);
            }
        }
    }
}
