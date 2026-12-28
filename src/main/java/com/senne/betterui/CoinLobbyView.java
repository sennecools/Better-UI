package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** "Coinflip Lobby": the invitation or first open game on a large table, the other games on cards below it. */
final class CoinLobbyView implements MenuView {
    static final String TITLE = "Coinflip Lobby";
    /** The server moves the games after a cancel or refresh, so another one can stand under a double click. */
    static final long SETTLE_MILLIS = 400;

    private static final int NONE = -1;
    private static final int PLACES = 45;
    private static final int EMPTY = 22;
    private static final int BACK = 45;
    private static final int PREVIOUS_PAGE = 48;
    private static final int CREATE = 49;
    private static final int NEXT_PAGE = 50;
    private static final int REFRESH = 53;
    private static final Map<Integer, String> CONTROLS = Map.of(BACK, "Back", PREVIOUS_PAGE, "Previous page", NEXT_PAGE, "Next page",
            REFRESH, "Refresh");
    private static final String NO_GAMES = "No open challenges";
    private static final String START = "Create challenge";
    private static final String DISABLED = "Coinflip is disabled";
    private static final Pattern LIMITS = Pattern.compile("Stake (.+) to (.+)");
    private static final Pattern MONEY = Pattern.compile("(\\D*)(\\d[\\d,]*(?:\\.\\d+)?)(?: \\D*)?");
    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);
    private static final int MINUTES_FROM = 1000;

    private static final int WIDE_FROM = 500;
    private static final int LEAST_TABLE_WIDTH = 320;
    private static final int LEAST_TABLE = 72;
    private static final int MOST_TABLE = 168;
    private static final int LEAST_CARD = 66;
    private static final int MOST_CARD = 120;
    private static final int CARD_SHARE = 38;
    private static final int WIDE_COLUMN = 112;
    private static final int COLUMN = 84;
    private static final int MAX_COLUMNS = 6;
    private static final int CAPTION_FROM = 200;
    private static final int CAPTION = 16;
    private static final int FULL_CARD = 104;
    private static final int REFRESH_WIDTH = 72;

    private static final int GLYPH = 8;
    private static final int FACE = 16;
    private static final int COIN_GRID = 24;
    private static final int PILE_WIDTH = 21;
    private static final int PILE_HEIGHT = 16;
    private static final int BOARD = 8;
    private static final int SEAM = 32;
    private static final int WALL = 0xFF211912;
    private static final int WALL_LINE = 0xFF17110C;
    private static final int WOOD = 0xFF6B4E2E;
    private static final int WOOD_LIGHT = 0xFF8A6A45;
    private static final int WOOD_DARK = 0xFF3B2A1A;

    /** One open coinflip as the server describes it; the target is empty when anyone can play. */
    record Game(int slot, String creator, boolean own, boolean heads, String stake, String target, long seconds) {
        private static final String STAKE = "Stake: ";
        private static final String PICKED = "Creator picked: ";
        private static final String FOR = "For: ";
        private static final Pattern EXPIRES = Pattern.compile("Expires in (\\d{1,9})s");
        private static final String CANCEL = "Click to cancel and refund";
        private static final String ACCEPT = "Click to accept";
        private static final String OWN = "Your challenge";

        @Nullable
        static Game of(MenuEntry entry) {
            List<String> lines = entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
            String name = MenuPainter.clean(entry.name());
            boolean targeted = lines.size() == 5;
            if (!targeted && lines.size() != 4 || name.isEmpty() || !lines.get(0).startsWith(STAKE) || !lines.get(1).startsWith(PICKED)
                    || targeted && !lines.get(2).startsWith(FOR)) {
                return null;
            }
            String side = lines.get(1).substring(PICKED.length());
            Matcher expires = EXPIRES.matcher(lines.get(lines.size() - 2));
            boolean own = lines.getLast().equals(CANCEL);
            if (!side.equals("Heads") && !side.equals("Tails") || !expires.matches() || !own && !lines.getLast().equals(ACCEPT)
                    || own != name.equals(OWN)) {
                return null;
            }
            return new Game(entry.slot(), name, own, side.equals("Heads"), lines.get(0).substring(STAKE.length()),
                    targeted ? lines.get(2).substring(FOR.length()) : "", Long.parseLong(expires.group(1)));
        }

        boolean invites() {
            return !own && !target.isEmpty();
        }

        String side() {
            return heads ? "Heads" : "Tails";
        }

        String amount() {
            return Money.of(stake).amount();
        }

        String title() {
            return own ? "Your coinflip" : creator + (invites() ? " invites you" : " wants to play");
        }

        boolean sameAs(Game other) {
            return slot == other.slot && creator.equals(other.creator) && own == other.own && heads == other.heads
                    && stake.equals(other.stake) && target.equals(other.target);
        }
    }

    /** A game with its clock, which runs from the moment the server sent it; the texts change once a second. */
    private static final class Seat {
        private final Game game;
        private final long endsAt;
        private final String pot;
        private long shown = -1;
        private String left = "";
        private String open = "";
        private String potLine = "";

        private Seat(Game game, String pot, long now) {
            this.game = game;
            this.pot = pot;
            endsAt = now + game.seconds() * 1000;
        }

        private void tick(long now) {
            long seconds = Math.max(0, Math.ceilDiv(endsAt - now, 1000L));
            if (seconds == shown) {
                return;
            }
            shown = seconds;
            boolean minutes = seconds >= MINUTES_FROM;
            long count = minutes ? seconds / 60 : seconds;
            left = seconds == 0 ? "Ended" : count + (minutes ? " min" : " s");
            open = seconds == 0 ? "Ended, press Refresh" : "Open for " + count + (minutes ? " minutes" : count == 1 ? " second" : " seconds");
            potLine = potLabel() + (seconds == 0 ? ", ended" : ", " + left + " left");
        }

        private String potLabel() {
            return pot.isEmpty() ? "each" : "total pot";
        }
    }

    /** The large table; without a game it only says that there is nobody to play against. */
    private record Table(@Nullable Seat seat, Rect box, int strip, int ledge) {
        static Table of(@Nullable Seat seat, Rect box) {
            int height = box.height();
            return height >= 150 ? new Table(seat, box, 50, 8) : height >= 110 ? new Table(seat, box, 34, 6) : new Table(seat, box, 22, 4);
        }

        boolean tall() {
            return strip == 50;
        }

        boolean low() {
            return strip == 22;
        }

        Ui.Button play() {
            return tall() ? Ui.Button.LARGE : low() ? Ui.Button.SMALL : Ui.Button.NORMAL;
        }

        Rect wall() {
            return new Rect(box.x() + 1, box.y() + 1, box.width() - 2, box.height() - strip - ledge - 1);
        }

        int stripTop() {
            return box.bottom() - strip;
        }
    }

    private record Card(Seat seat, Rect box) {
        // Only the button of an own game takes its stake back, so a click beside it does nothing.
        Rect button() {
            int inset = full() ? Ui.NORMAL : Ui.TIGHT;
            int height = Ui.Button.SMALL.height;
            return new Rect(box.x() + inset, box.bottom() - (full() ? Ui.SMALL : Ui.TIGHT) - height, box.width() - 2 * inset, height);
        }

        boolean full() {
            return box.height() >= FULL_CARD;
        }
    }

    private record Caption(String text, int y) {
    }

    private final Supplier<String> balance;
    private final Supplier<String> self;
    private final List<Card> cards = new ArrayList<>();
    private final List<Integer> turns = new ArrayList<>();
    private final Map<Integer, String> missing = new HashMap<>();
    private List<Seat> seats = List.of();
    private List<Cell> cells = List.of();
    @Nullable
    private Table table;
    @Nullable
    private Rect create;
    @Nullable
    private Caption caption;
    @Nullable
    private Rect heading;
    private Rect body = new Rect(0, 0, 0, 0);
    private boolean enabled;
    private String limits = "";
    private boolean wide;
    private int gap;
    private String knownBalance = "";
    private boolean arranged;
    private boolean moved;
    private long movedAt;

    CoinLobbyView() {
        this(() -> ClientUi.header().coins(), CoinGameView::playing);
    }

    CoinLobbyView(Supplier<String> balance, Supplier<String> self) {
        this.balance = balance;
        this.self = self;
    }

    /** Only the menu as every known server sends it; "Economy unavailable" and unknown items keep the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        List<MenuEntry> games = entries.stream().filter(entry -> entry.slot() < PLACES).toList();
        boolean known = entries.stream().filter(entry -> entry.slot() >= PLACES).allMatch(entry -> entry.slot() == CREATE
                ? !limits(entry).isEmpty() || disabled(entry) : MenuPainter.clean(entry.name()).equals(CONTROLS.get(entry.slot())));
        return known && has(entries, CREATE) && !games.isEmpty()
                && (none(games) || games.stream().allMatch(entry -> Game.of(entry) != null));
    }

    private static boolean none(List<MenuEntry> games) {
        return games.size() == 1 && games.getFirst().slot() == EMPTY && MenuPainter.clean(games.getFirst().name()).equals(NO_GAMES);
    }

    private static boolean disabled(MenuEntry entry) {
        return MenuPainter.clean(entry.name()).equals(DISABLED) && entry.lore().isBlank();
    }

    private static String limits(MenuEntry entry) {
        Matcher limits = LIMITS.matcher(MenuPainter.clean(entry.lore()));
        return MenuPainter.clean(entry.name()).equals(START) && limits.matches()
                ? Money.of(limits.group(1)).amount() + " to " + limits.group(2) : "";
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        MenuEntry start = entries.stream().filter(entry -> entry.slot() == CREATE).findFirst().orElse(null);
        limits = start == null ? "" : limits(start);
        enabled = !limits.isEmpty();
        seat(entries.stream().filter(entry -> entry.slot() < PLACES).map(Game::of).filter(game -> game != null).toList());

        wide = area.width() >= WIDE_FROM;
        PageFrame frame = PageFrame.of(area);
        gap = frame.size().gap;
        body = frame.body();
        heading = frame.size() == PageFrame.Size.LARGE ? frame.title() : null;
        if (heading != null) {
            int top = heading.bottom() + gap;
            body = new Rect(body.x(), top, body.width(), body.bottom() - top);
        }

        int captioned = body.height() < CAPTION_FROM ? 0 : CAPTION;
        int low = Math.clamp(body.height() * CARD_SHARE / 100, LEAST_CARD, MOST_CARD);
        int high = Math.min(MOST_TABLE, body.height() - Math.max(captioned, Ui.SMALL) - low);
        boolean tabled = high >= LEAST_TABLE && body.width() >= LEAST_TABLE_WIDTH;
        Seat featured = tabled ? featured() : null;
        List<Seat> others = seats.stream().filter(seat -> seat != featured).toList();

        int columns = Math.clamp((body.width() + gap) / ((wide ? WIDE_COLUMN : COLUMN) + gap), 1, MAX_COLUMNS);
        int rows = body.height() - captioned >= 2 * LEAST_CARD + gap ? 2 : 1;
        int first = Math.min(others.size(), columns * (tabled ? 1 : rows) - (start == null ? 0 : 1));
        int pages = 1 + Math.ceilDiv(others.size() - first, columns * rows);
        int current = Math.clamp(page, 0, pages - 1);

        cards.clear();
        create = null;
        table = null;
        caption = null;
        List<Cell> placed = new ArrayList<>();
        if (current == 0 && tabled) {
            Rect box = new Rect(body.x(), body.y(), body.width(), high);
            table = Table.of(featured, box);
            if (featured != null) {
                placed.add(cell(featured.game.slot(), box));
            }
            String text = !others.isEmpty() ? "More coinflips" : enabled ? "Start your own" : "";
            caption = captioned == 0 || text.isEmpty() ? null : new Caption(text, box.bottom());
            placeCards(placed, others.subList(0, first), start != null, columns, box.bottom() + Math.max(captioned, Ui.SMALL), low);
        } else {
            int from = current == 0 ? 0 : first + (current - 1) * columns * rows;
            int to = current == 0 ? first : Math.min(others.size(), from + columns * rows);
            caption = captioned == 0 ? null : new Caption("Open coinflips", body.y() - Ui.SMALL);
            placeCards(placed, others.subList(from, to), current == 0 && start != null, columns, body.y() + captioned,
                    Math.min(MOST_CARD, (body.height() - captioned - (rows - 1) * gap) / rows));
        }
        if (has(entries, BACK)) {
            placed.add(cell(BACK, frame.back()));
        }
        if (has(entries, REFRESH)) {
            placed.add(cell(REFRESH, frame.after(frame.back(), REFRESH_WIDTH)));
        }
        turns.clear();
        Stream.of(PREVIOUS_PAGE, NEXT_PAGE).filter(slot -> has(entries, slot)).forEach(turns::add);
        cells = List.copyOf(placed);
        return new MenuLayout(cells, current, pages, pages > 1 || !turns.isEmpty() ? frame.pager() : null);
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        if (!shift && turns.contains(slot)) {
            return slot;
        }
        if (shift || cells.stream().noneMatch(cell -> cell.slot() == slot) || slot == CREATE && !enabled) {
            return NONE;
        }
        return slot < PLACES && moved && Util.getMillis() - movedAt < SETTLE_MILLIS ? NONE : slot;
    }

    @Override
    public int serverPage(boolean next) {
        int slot = next ? NEXT_PAGE : PREVIOUS_PAGE;
        return turns.contains(slot) ? slot : NONE;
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
        if (id == CREATE) {
            return enabled ? List.of("New coinflip", "Stake " + limits) : List.of(DISABLED);
        }
        Seat seat = seats.stream().filter(other -> other.game.slot() == id).findFirst().orElse(null);
        if (seat == null) {
            return List.of();
        }
        compare();
        seat.tick(Util.getMillis());
        Game game = seat.game;
        String gap = missing.get(id);
        return Stream.of(game.title(), (game.own() ? "You" : game.creator()) + " picked " + game.side().toLowerCase(Locale.ROOT),
                "Stake: " + game.stake() + " each", game.own() && !game.target().isEmpty() ? "For " + game.target() : "", seat.open,
                gap == null ? "" : "You are " + gap + " short",
                game.own() ? "Press to cancel and get " + game.stake() + " back" : "Press to see the terms")
                .filter(line -> !line.isEmpty()).toList();
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        compare();
        long now = Util.getMillis();
        seats.forEach(seat -> seat.tick(now));
        new Painter(g, UiFonts.select(font), pointed).draw();
    }

    // The same text again is the same answer of the server, so its clock runs on.
    private void seat(List<Game> games) {
        long now = Util.getMillis();
        List<Seat> before = seats;
        boolean same = games.size() == before.size();
        List<Seat> after = new ArrayList<>();
        for (Game game : games) {
            Seat old = before.stream().filter(seat -> seat.game.slot() == game.slot()).findFirst().orElse(null);
            same &= old != null && old.game.sameAs(game);
            String pot = pot(game.stake(), limits);
            after.add(old != null && old.game.equals(game) && old.pot.equals(pot) ? old : new Seat(game, pot, now));
        }
        if (arranged && !same) {
            moved = true;
            movedAt = now;
        }
        arranged = true;
        seats = List.copyOf(after);
        missing.clear();
        knownBalance = "";
    }

    /** What both players put in together, before any fee; empty for an amount in a form this version cannot read. */
    static String pot(String stake, String limits) {
        Matcher money = MONEY.matcher(stake);
        if (!money.matches()) {
            return "";
        }
        BigDecimal one = new BigDecimal(money.group(2).replace(",", ""));
        BigDecimal both = one.add(one);
        boolean grouped = both.compareTo(THOUSAND) < 0 || stake.contains(",") || limits.contains(",");
        return money.group(1) + String.format(Locale.ROOT, (grouped ? "%,." : "%.") + both.scale() + "f", both);
    }

    // The header can answer after the menu, so this follows the balance and not the arrangement.
    private void compare() {
        String current = balance.get();
        if (current.equals(knownBalance)) {
            return;
        }
        knownBalance = current;
        missing.clear();
        for (Seat seat : seats) {
            String gap = seat.game.own() ? "" : ShopView.Offer.missing(seat.game.stake(), current);
            if (!gap.isEmpty()) {
                missing.put(seat.game.slot(), gap);
            }
        }
    }

    @Nullable
    private Seat featured() {
        return seats.stream().filter(seat -> seat.game.invites()).findFirst()
                .or(() -> seats.stream().filter(seat -> !seat.game.own()).findFirst()).orElse(null);
    }

    private static boolean has(List<MenuEntry> entries, int slot) {
        return entries.stream().anyMatch(entry -> entry.slot() == slot);
    }

    private void placeCards(List<Cell> placed, List<Seat> shown, boolean starts, int columns, int top, int height) {
        int before = starts ? 1 : 0;
        for (int i = 0; i < shown.size() + before; i++) {
            int left = i % columns * (body.width() + gap) / columns;
            int right = (i % columns + 1) * (body.width() + gap) / columns - gap;
            Rect box = new Rect(body.x() + left, top + i / columns * (height + gap), right - left, height);
            if (i < before) {
                create = box;
                placed.add(cell(CREATE, box));
                continue;
            }
            Card card = new Card(shown.get(i - before), box);
            cards.add(card);
            placed.add(cell(card.seat().game.slot(), card.seat().game.own() ? card.button() : box));
        }
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final int pointed;

        Painter(GuiGraphics g, Font font, int pointed) {
            this.g = g;
            this.font = font;
            this.pointed = pointed;
        }

        void draw() {
            if (heading != null) {
                Ui.text(g, font, "Coinflip", heading, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.TEXT);
            }
            if (table != null) {
                table(table);
            }
            if (caption != null) {
                caption(caption);
            }
            if (create != null) {
                start(create);
            }
            cards.forEach(this::card);
            for (Cell cell : cells) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                if (cell.slot() == BACK) {
                    Ui.back(g, font, box, pointed == BACK);
                } else if (cell.slot() == REFRESH) {
                    Ui.button(g, font, box, Icon.REFRESH, List.of("Refresh"), Look.QUIET, pointed == REFRESH);
                }
            }
        }

        private void caption(Caption caption) {
            int y = caption.y() + Ui.SMALL;
            ShopArt.text(g, font, caption.text(), body.x(), y, 1, UiPalette.MUTED);
            int left = body.x() + font.width(caption.text()) + Ui.NORMAL;
            g.fill(left, y + 3, body.right(), y + 4, UiPalette.BORDER);
        }

        private void table(Table table) {
            Rect box = table.box();
            Rect wall = table.wall();
            Seat seat = table.seat();
            boolean hovered = seat != null && pointed == seat.game.slot();
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, 0);
            wall(wall, table.ledge());
            int middle = box.x() + box.width() / 2;
            ShopArt.glow(g, middle, wall.y() + wall.height() / 2, wall.height() / 2, UiPalette.GOLD);

            int size = Math.min(headSize(wall.height() - Ui.SMALL), box.width() / 7);
            int coin = coinSize(size * 7 / 10);
            int pad = box.width() >= 600 ? 40 : wide ? 16 : 6;
            int space = wide ? Ui.SMALL : 0;
            int bottom = wall.bottom() + 2;
            int left = box.x() + pad;
            int right = box.right() - pad;
            int inner = left + size + space + coin + 6;
            Rect center = new Rect(inner, box.y(), 2 * (middle - inner), box.height());
            boolean heads = seat == null || seat.game.heads();
            FlipArt.coin(g, new Rect(left + size + space, bottom - coin, coin, coin), heads);
            FlipArt.coin(g, new Rect(right - size - space - coin, bottom - coin, coin, coin), !heads);
            if (seat == null) {
                nobody(table, center);
            } else {
                head(seat.game.creator(), left, bottom, size, true);
                head(self.get(), right - size, bottom, size, false);
                terms(table, seat, center, hovered);
                if (table.low()) {
                    narrowNames(table, seat.game, left, right, size + space + coin);
                } else {
                    names(table, seat.game, left, right, size, space + coin / 2);
                }
            }
            ShopArt.panel(g, box, 0, hovered ? UiPalette.CYAN : UiPalette.GOLD);
        }

        private void nobody(Table table, Rect center) {
            long own = seats.stream().filter(seat -> seat.game.own()).count();
            String title = own == 0 ? "No open coinflips" : own == 1 ? "Your coinflip is open" : "Your coinflips are open";
            Ui.text(g, font, title, new Rect(center.x(), table.wall().y(), center.width(), table.wall().height()), Ui.Type.TITLE,
                    Ui.Align.CENTER, UiPalette.TEXT);
            String hint = own > 0 ? "Waiting for a player" : enabled ? "Start one below" : DISABLED;
            label(List.of(hint), center, table.stripTop() + (table.strip() - GLYPH) / 2, UiPalette.MUTED);
        }

        private void terms(Table table, Seat seat, Rect center, boolean hovered) {
            Rect wall = table.wall();
            boolean tall = table.tall();
            Ui.Type type = tall ? Ui.Type.TITLE : table.low() ? Ui.Type.BODY : Ui.Type.HEADING;
            int y = wall.y() + (tall ? Ui.NORMAL : Ui.SMALL);
            Ui.text(g, font, seat.game.title(), new Rect(center.x(), y, center.width(), type.height()), type, Ui.Align.CENTER, UiPalette.TEXT);
            y += type.height() + Ui.SMALL;
            Ui.Type large = tall ? Ui.Type.HERO : Ui.Type.TITLE;
            Ui.amount(g, font, List.of(seat.pot.isEmpty() ? seat.game.amount() : seat.pot), new Rect(center.x(), y, center.width(), large.height()),
                    large, Ui.Align.CENTER, UiPalette.GOLD);
            y += large.height() + Ui.SMALL;
            label(table.low() ? List.of(seat.potLine, seat.left) : List.of(seat.potLabel()), center, y, UiPalette.MUTED);
            y += GLYPH + Ui.SMALL;
            int bottom = wall.bottom() + 2;
            float pile = Math.min(2, (bottom - y) * 2 / PILE_HEIGHT / 2F);
            if (!table.low() && pile >= 1) {
                int width = Math.round(PILE_WIDTH * pile);
                int height = Math.round(PILE_HEIGHT * pile);
                CounterArt.coins(g, new Rect(center.x() + (center.width() - width) / 2, bottom - height, width, height), 8);
            }

            Ui.Button size = table.play();
            int width = Math.min(center.width(), size.width(font, null, "Play for " + seat.game.amount()));
            Rect play = new Rect(center.x() + (center.width() - width) / 2, table.stripTop() + Ui.TIGHT, width, size.height);
            String gap = missing.get(seat.game.slot());
            if (gap == null) {
                Ui.button(g, font, play, null, List.of("Play for " + seat.game.amount(), "Play"), Look.PRIMARY, hovered);
            } else {
                shortage(play, gap);
            }
            if (!table.low()) {
                label(List.of(seat.open, seat.left), center, play.bottom() + 3, UiPalette.MUTED);
            }
        }

        private void names(Table table, Game game, int left, int right, int size, int toCoin) {
            Ui.Type side = table.tall() ? Ui.Type.HEADING : Ui.Type.BODY;
            Ui.Type large = table.tall() ? Ui.Type.TITLE : Ui.Type.BODY;
            int reach = size / 2 + toCoin;
            int half = (int) (Math.max(font.width("Heads"), font.width("Tails")) * side.largest() / 2) + 1;
            int room = 2 * Math.min(left + size / 2 - table.box().x() - Ui.SMALL, reach - half - Ui.TIGHT);
            int top = table.stripTop() + (table.tall() ? Ui.NORMAL : Ui.SMALL);
            for (boolean creator : new boolean[]{true, false}) {
                int middle = creator ? left + size / 2 : right - size / 2;
                int coin = creator ? middle + reach : middle - reach;
                Rect column = new Rect(middle - room / 2, top, room, large.height());
                Ui.text(g, font, creator ? game.creator() : "You", column, large, Ui.Align.CENTER, UiPalette.TEXT);
                label(List.of("Stake " + game.amount(), game.amount()), column, column.bottom() + Ui.SMALL, UiPalette.GOLD);
                Ui.text(g, font, creator == game.heads() ? "Heads" : "Tails", new Rect(coin - half, top, 2 * half, large.height()), side,
                        Ui.Align.CENTER, UiPalette.TEXT);
            }
        }

        private void narrowNames(Table table, Game game, int left, int right, int width) {
            int top = table.stripTop() + 2;
            Rect creator = new Rect(left, top, width, table.strip());
            Rect you = new Rect(right - width, top, width, table.strip());
            name(game.creator(), creator, top, UiPalette.TEXT);
            name("You", you, top, UiPalette.TEXT);
            label(List.of(game.side()), creator, top + 10, UiPalette.MUTED);
            label(List.of(game.heads() ? "Tails" : "Heads"), you, top + 10, UiPalette.MUTED);
        }

        private void start(Rect box) {
            boolean hovered = enabled && pointed == CREATE;
            Ui.card(g, box, Ui.State.PLAIN, hovered);
            int scale = box.height() >= FULL_CARD ? 4 : box.height() >= 84 ? 3 : 2;
            int size = GLYPH * scale;
            int space = box.height() >= FULL_CARD ? Ui.WIDE : Ui.NORMAL;
            int top = box.y() + (box.height() - size - space - 2 * GLYPH - Ui.SMALL) / 2;
            int color = enabled ? UiPalette.CYAN : UiPalette.DISABLED;
            ShopArt.icon(g, Icon.PLUS, box.x() + (box.width() - size) / 2, top, scale, color);
            int text = top + size + space;
            if (enabled) {
                label(List.of("New coinflip", "New"), box, text, UiPalette.TEXT);
                String amounts = limits.substring(0, limits.indexOf(" to ")) + " to " + Money.of(limits.substring(limits.indexOf(" to ") + 4)).amount();
                label(List.of(limits, amounts), box, text + GLYPH + Ui.SMALL, UiPalette.MUTED);
            } else {
                label(List.of("New coinflip", "New"), box, text, UiPalette.DISABLED);
                label(List.of("Disabled"), box, text + GLYPH + Ui.SMALL, UiPalette.MUTED);
            }
        }

        private void card(Card card) {
            Seat seat = card.seat();
            Game game = seat.game;
            Rect box = card.box();
            boolean hovered = pointed == game.slot();
            boolean full = card.full();
            Ui.card(g, box, Ui.State.PLAIN, hovered && !game.own());

            int inset = full ? Ui.NORMAL : Ui.TIGHT;
            int time = Icon.CLOCK.width() + 3 + font.width(seat.left);
            ShopArt.chip(g, font, Icon.CLOCK, seat.left, box.right() - inset - time, box.y() + inset, UiPalette.MUTED);
            String tag = game.own() ? "Yours" : game.invites() ? "For you" : "";
            if (font.width(tag) <= box.width() - 2 * inset - time - Ui.SMALL) {
                ShopArt.text(g, font, tag, box.x() + inset, box.y() + inset, 1, UiPalette.CYAN);
            }

            Rect button = card.button();
            int price = button.y() - (full ? 17 : 10);
            int name = price - (full ? 16 : 10);
            players(game, box, box.y() + (full ? 17 : 10), name - (full ? 3 : 1));
            String side = (game.own() ? "You" : game.creator()) + " picked " + game.side().toLowerCase(Locale.ROOT);
            String who = game.own() ? game.target().isEmpty() ? side : "For " + game.target() : game.creator();
            name(font.width(side) <= box.width() - Ui.NORMAL && !who.startsWith("For ") ? side : who, box, name, UiPalette.TEXT);

            String gap = missing.get(game.slot());
            price(game.amount(), box, price, full, gap == null ? UiPalette.GOLD : UiPalette.ORANGE);
            if (game.own()) {
                Ui.button(g, font, button, null, List.of("Cancel, " + game.amount() + " back", "Cancel"), Look.DANGER, hovered);
            } else if (gap != null) {
                shortage(button, gap);
            } else {
                Ui.button(g, font, button, null, List.of("Play"), Look.QUIET, hovered);
            }
        }

        private void players(Game game, Rect box, int top, int bottom) {
            String player = game.own() ? self.get() : game.creator();
            boolean flat = bottom - top < ShopArt.cubeHeight(FACE + Ui.NORMAL);
            int size = flat ? FACE : Math.min(headSize(bottom - top), box.width() / 2);
            int coin = coinSize(size * 7 / 10);
            int left = box.x() + (box.width() - size - coin - Ui.SMALL) / 2;
            ShopArt.glow(g, box.x() + box.width() / 2, (top + bottom) / 2, (bottom - top) / 2, UiPalette.GOLD);
            if (flat) {
                ShopArt.head(g, font, player, left, bottom - size, size);
            } else {
                head(player, left, bottom, size, true);
            }
            FlipArt.coin(g, new Rect(left + size + Ui.SMALL, bottom - coin, coin, coin), game.heads());
        }

        private void price(String amount, Rect box, int y, boolean plate, int color) {
            String text = Ui.fitting(font, List.of(amount + " each", amount), box.width() - Ui.NORMAL - Icon.COIN.width() - 3);
            if (text.isEmpty()) {
                label(List.of(amount), box, y, color);
                return;
            }
            int width = ShopArt.chipWidth(font, Icon.COIN, text);
            int left = box.x() + (box.width() - width) / 2;
            if (plate) {
                ShopArt.panel(g, new Rect(left - Ui.SMALL, y - 3, width + Ui.NORMAL, 14), UiPalette.BACKDROP, 0);
            }
            ShopArt.chip(g, font, Icon.COIN, text, left, y, color);
        }

        private void shortage(Rect box, String gap) {
            ShopArt.panel(g, box, UiPalette.BACKDROP, 0);
            label(List.of(gap + " short", "Too much"), box, box.y() + (box.height() - GLYPH + 1) / 2, UiPalette.ORANGE);
        }

        private void head(String player, int left, int bottom, int size, boolean faceRight) {
            ShopArt.cube(g, font, player, left, bottom - ShopArt.cubeHeight(size), size, faceRight);
        }

        /** The widest head that is no higher than the room. */
        private static int headSize(int room) {
            return Math.max(FACE, room * room / ShopArt.cubeHeight(room) / 8 * 8);
        }

        // The coin only grows in half steps, so this keeps it standing on the ledge.
        private static int coinSize(int room) {
            return room < COIN_GRID ? room : room / (COIN_GRID / 2) * (COIN_GRID / 2);
        }

        @SuppressWarnings("deprecation")
        private void wall(Rect wall, int ledge) {
            // On its own every fill is a draw call.
            g.drawManaged(() -> {
                g.fill(wall.x(), wall.y(), wall.right(), wall.bottom(), WALL);
                for (int row = 0; wall.y() + (row + 1) * BOARD <= wall.bottom(); row++) {
                    int line = wall.y() + (row + 1) * BOARD - 1;
                    g.fill(wall.x(), line, wall.right(), line + 1, WALL_LINE);
                    for (int x = wall.x() + (row * 13 + 5) % SEAM; x < wall.right(); x += SEAM) {
                        g.fill(x, line - BOARD + 1, x + 1, line, WALL_LINE);
                    }
                }
                g.fill(wall.x(), wall.bottom(), wall.right(), wall.bottom() + ledge, WOOD);
                g.fill(wall.x(), wall.bottom(), wall.right(), wall.bottom() + 1, WOOD_LIGHT);
                g.fill(wall.x(), wall.bottom() + ledge - 1, wall.right(), wall.bottom() + ledge, WOOD_DARK);
            });
        }

        /** The first wording that fits, else nothing, so a number is never cut. */
        private void label(List<String> longestFirst, Rect box, int top, int color) {
            Rect room = new Rect(box.x() + Ui.SMALL, top, box.width() - Ui.NORMAL, GLYPH);
            Ui.text(g, font, Ui.fitting(font, longestFirst, room.width()), room, Ui.Type.BODY, Ui.Align.CENTER, color);
        }

        private void name(String value, Rect box, int top, int color) {
            Ui.text(g, font, value, new Rect(box.x() + Ui.SMALL, top, box.width() - Ui.NORMAL, GLYPH), Ui.Type.BODY, Ui.Align.CENTER, color);
        }
    }
}
