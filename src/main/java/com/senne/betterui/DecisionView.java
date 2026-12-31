package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.State;
import com.senne.betterui.Ui.Type;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** The questions that are not a purchase or a sale: what goes away, what it costs and what comes back. */
final class DecisionView implements MenuView {
    static final String REMOVE = "Remove listing?";
    static final String FEATURE = "Feature listing?";
    static final String SLOT = "Buy a slot?";
    static final String CANCEL_ORDER = "Cancel buy order?";
    static final String REQUEST = "Accept request?";

    private static final int NONE = -1;
    private static final int YES = 11;
    private static final int ITEM = 13;
    private static final int NO = 15;
    private static final String CONFIRM = "Confirm";
    private static final String PROCESSING = "Processing...";
    private static final String CANCEL = "Cancel";
    static final String HIDDEN = "The price does not fit here, make the window larger";
    private static final String UNCHANGED = "If the listing changes first, nothing is removed";

    private static final int ROOMY_LINE = 14;
    private static final int GLYPH = 8;
    private static final int CAPTION = GLYPH + Ui.SMALL;
    private static final int SPRITE = 16;
    private static final int ROOMY = 150;
    private static final int MAX_LINES = 2;
    private static final int DASH = 5;
    private static final int DASH_STEP = 8;
    private static final int TIP = 7;
    private static final int OVER_ITEM_Z = 200;
    private static final float FADED = 0.55F;
    private static final int COIN_PILE = 6;
    private static final int[] SIZES = {80, 64, 48, 32, 16};
    private static final float[] PRICES = {3, 2, 1.5F, 1};

    private static final int WALL = 0xFF1A130E;
    private static final int SHELF = 0xFF6B4A2B;
    private static final int SHELF_LIGHT = 0xFF8A6540;
    private static final int AWNING = 0xFFF7BF2B;
    private static final List<Rect> SHIELD = List.of(new Rect(0, 0, 7, 1), new Rect(0, 1, 1, 3), new Rect(6, 1, 1, 3),
            new Rect(1, 4, 1, 1), new Rect(5, 4, 1, 1), new Rect(2, 5, 1, 1), new Rect(4, 5, 1, 1), new Rect(3, 6, 1, 1));
    private static final List<Rect> CROSS = List.of(new Rect(0, 0, 1, 1), new Rect(4, 0, 1, 1), new Rect(1, 1, 1, 1),
            new Rect(3, 1, 1, 1), new Rect(2, 2, 1, 1), new Rect(1, 3, 1, 1), new Rect(3, 3, 1, 1), new Rect(0, 4, 1, 1),
            new Rect(4, 4, 1, 1));

    enum Kind {
        /** The server says that the stock goes to the inbox. */
        OWN_LISTING,
        /** The server names only the item, which it does for the listings of an admin shop. */
        ADMIN_LISTING,
        /** Nothing tells whose listing it is, so nothing is said about where the stock goes. */
        LISTING,
        FEATURE,
        PLACE,
        ORDER,
        /** Another player asks for a game with a stake. */
        GAME
    }

    record Line(String text, int color) {
    }

    /** The balance before and after paying or being paid. After is empty when the two amounts cannot be compared. */
    record Purse(String now, String after, boolean enough) {
        private static final Purse NONE = new Purse("", "", true);
        private static final Pattern AMOUNT = Pattern.compile("(\\D*)(\\d[\\d,]*(?:\\.\\d+)?)(\\D*)");

        static Purse of(String balance, String cost) {
            return of(balance, cost, true);
        }

        static Purse of(String balance, String amount, boolean pays) {
            String now = Money.of(balance).amount();
            Matcher have = AMOUNT.matcher(balance);
            Matcher pay = AMOUNT.matcher(amount);
            if (!have.matches() || !pay.matches() || !have.group(1).equals(pay.group(1))) {
                return new Purse(now, "", true);
            }
            BigDecimal owned = number(have.group(2));
            BigDecimal price = number(pay.group(2));
            if (!have.group(3).equals(pay.group(3)) && !singular(owned, have.group(3), pay.group(3))
                    && !singular(price, pay.group(3), have.group(3))) {
                return new Purse(now, "", true);
            }
            BigDecimal left = pays ? owned.subtract(price) : owned.add(price);
            if (left.signum() < 0) {
                return new Purse(now, "", false);
            }
            String format = (have.group(2).contains(",") ? "%,." : "%.") + left.scale() + "f";
            String after = String.format(Locale.ROOT, format, left);
            return new Purse(now, Money.of(balance).unit().isEmpty() ? have.group(1) + after + have.group(3) : after, true);
        }

        /** What is left with its currency, in the form that the balance or the cost has; without it when neither has that form. */
        private String afterNamed(String balance, String cost) {
            Money owned = Money.of(balance);
            if (after.isEmpty() || owned.unit().isEmpty()) {
                return after;
            }
            boolean one = one(after);
            for (Money known : List.of(owned, Money.of(cost))) {
                if (!known.unit().isEmpty() && one(known.amount()) == one) {
                    return after + " " + known.unit();
                }
            }
            return owned.unit().matches("coins?") ? after + (one ? " coin" : " coins") : after;
        }

        private static boolean one(String value) {
            return number(value).compareTo(BigDecimal.ONE) == 0;
        }

        // Only an amount of one has another word, such as "1 coin" beside "500 coins".
        private static boolean singular(BigDecimal amount, String unit, String plural) {
            return amount.compareTo(BigDecimal.ONE) == 0 && !unit.isBlank() && plural.startsWith(unit);
        }

        private static BigDecimal number(String value) {
            return new BigDecimal(value.replace(",", ""));
        }
    }

    /** What the server asks. Its own lines are always the last ones; the lore of the item above them can look the same. */
    record Question(Kind kind, String name, @Nullable ShopFacts listing, List<String> terms, String cost, Money price, String balance,
            Purse purse, String time, long left, long total) {
        private static final String TO_INBOX = "Remaining stock goes to /inbox";
        private static final String ADMIN_NAME = "Remove ";
        private static final String CANCELS = "Click to cancel your order";
        private static final Pattern WANTED = Pattern.compile("(\\d{1,18}) of (\\d{1,18})");
        private static final Pattern INVITATION = Pattern.compile("wants to play (.+) for (.+)\\.");
        private static final Pattern DURATION = Pattern.compile("(\\d{1,9})([hm]) (\\d{1,2})([ms])");

        @Nullable
        static Question of(String title, MenuEntry entry) {
            String name = MenuPainter.clean(entry.name());
            List<String> lines = entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
            if (name.isEmpty()) {
                return null;
            }
            return switch (title) {
                case REMOVE -> removal(name, lines, ShopFacts.of(entry));
                case FEATURE -> feature(name, lines, ShopFacts.of(entry));
                case SLOT -> place(name, lines);
                case CANCEL_ORDER -> order(name, lines);
                case REQUEST -> game(name, lines);
                default -> null;
            };
        }

        private static Question removal(String name, List<String> lines, @Nullable ShopFacts listing) {
            if (listing != null && lines.getLast().equals(TO_INBOX)) {
                return listing(Kind.OWN_LISTING, name, listing);
            }
            if (lines.isEmpty() && name.startsWith(ADMIN_NAME)) {
                return listing(Kind.ADMIN_LISTING, name.substring(ADMIN_NAME.length()), null);
            }
            return listing(Kind.LISTING, name, listing);
        }

        private static Question listing(Kind kind, String name, @Nullable ShopFacts listing) {
            return new Question(kind, name, listing, terms(name, listing), "", Money.of(""), "", Purse.NONE, "", 0, 0);
        }

        private static Question paid(Kind kind, String name, @Nullable ShopFacts listing, String cost, String balance, String time) {
            return new Question(kind, name, listing, terms(name, listing), cost, Money.of(cost), balance, Purse.of(balance, cost), time, 0, 0);
        }

        /** The price of the listing, longest first; the price of a bundle never goes without its size. */
        private static List<String> terms(String name, @Nullable ShopFacts listing) {
            if (listing == null) {
                return List.of();
            }
            String price = listing.terms().price();
            String amount = Money.of(price).amount();
            long size = listing.terms().bundleSize();
            String deal = "x" + size + " for " + price;
            return size == 1 ? List.of(name + " " + deal, deal, price, amount) : List.of(name + " " + deal, deal, size + " for " + amount);
        }

        @Nullable
        private static Question feature(String name, List<String> lines, @Nullable ShopFacts listing) {
            String time = fromEnd(lines, 3, "Feature for ");
            String cost = fromEnd(lines, 2, "Cost: ");
            String balance = fromEnd(lines, 1, "Balance: ");
            return listing == null || time.isEmpty() || cost.isEmpty() || balance.isEmpty() ? null
                    : paid(Kind.FEATURE, name, listing, cost, balance, spelledOut(time));
        }

        @Nullable
        private static Question place(String name, List<String> lines) {
            String cost = fromEnd(lines, 2, "Price: ");
            String balance = fromEnd(lines, 1, "Balance: ");
            return cost.isEmpty() || balance.isEmpty() ? null : paid(Kind.PLACE, name, null, cost, balance, "");
        }

        @Nullable
        private static Question game(String name, List<String> lines) {
            Matcher invitation = INVITATION.matcher(fromEnd(lines, 2, ""));
            String balance = fromEnd(lines, 1, "Balance: ");
            if (!invitation.matches() || balance.isEmpty()) {
                return null;
            }
            String cost = invitation.group(2);
            return new Question(Kind.GAME, name, null, List.of(invitation.group(1)), cost, Money.of(cost), balance,
                    Purse.of(balance, cost), "", 0, 0);
        }

        @Nullable
        private static Question order(String name, List<String> lines) {
            String each = fromEnd(lines, 4, "Pays: ");
            Matcher wanted = WANTED.matcher(fromEnd(lines, 3, "Wanted: "));
            if (each.isEmpty() || !wanted.matches() || !lines.getLast().equals(CANCELS)) {
                return null;
            }
            long left = Long.parseLong(wanted.group(1));
            long total = Long.parseLong(wanted.group(2));
            return total == 0 || left > total ? null
                    : new Question(Kind.ORDER, name, null, List.of(each, Money.of(each.replace(" each", "")).amount() + " each"), "",
                            Money.of(""), "", Purse.NONE, "", left, total);
        }

        private static String fromEnd(List<String> lines, int place, String prefix) {
            String line = lines.size() < place ? "" : lines.get(lines.size() - place);
            return line.startsWith(prefix) ? line.substring(prefix.length()) : "";
        }

        private static String spelledOut(String duration) {
            Matcher parts = DURATION.matcher(duration);
            if (!parts.matches() || parts.group(2).equals("h") != parts.group(4).equals("m")) {
                return duration;
            }
            long first = Long.parseLong(parts.group(1));
            long second = Long.parseLong(parts.group(3));
            boolean hours = parts.group(2).equals("h");
            if (second == 0) {
                return units(first, hours ? "hour" : "minute");
            }
            return first == 0 ? units(second, hours ? "minute" : "second") : duration;
        }

        private static String units(long amount, String unit) {
            return amount + " " + unit + (amount == 1 ? "" : "s");
        }

        /** The items still in the listing, or -1 when the server does not count them. */
        long stock() {
            return listing == null ? NONE : listing.stock();
        }

        List<String> heading() {
            return switch (kind) {
                case OWN_LISTING, ADMIN_LISTING, LISTING -> List.of("Remove listing?");
                case FEATURE -> List.of("Feature listing?");
                case PLACE -> List.of("Buy one more place?", "Buy one place?");
                case ORDER -> List.of("Cancel your buy order?", "Cancel buy order?");
                case GAME -> List.of("Play " + terms.getFirst() + " for coins?", "Play for coins?");
            };
        }

        List<String> yes() {
            return switch (kind) {
                case OWN_LISTING, ADMIN_LISTING, LISTING -> List.of("Remove listing", "Remove");
                case FEATURE -> List.of("Feature for " + cost, "Feature listing", "Feature");
                case PLACE -> List.of("Buy for " + cost, "Buy place", "Buy");
                case ORDER -> List.of("Cancel order");
                case GAME -> List.of("Play for " + cost, "Play");
            };
        }

        List<String> no() {
            return kind == Kind.ORDER ? List.of("Keep order", "Keep") : List.of(CANCEL);
        }

        boolean removes() {
            return kind != Kind.FEATURE && kind != Kind.PLACE && kind != Kind.GAME;
        }

        /** The line above the buttons, longest first; empty when there is nothing to add. */
        List<String> note() {
            return switch (kind) {
                case OWN_LISTING -> stock() == 0 ? List.of(UNCHANGED) : List.of("You keep everything that is not sold");
                case ADMIN_LISTING -> List.of(UNCHANGED);
                case LISTING -> List.of("Check the stock before you remove it");
                case FEATURE -> purse().enough() ? List.of("Featured items come first under Newest") : List.of("You do not have enough coins");
                case PLACE -> purse().enough() ? List.of("You pay once and keep the place") : List.of("You do not have enough coins");
                case ORDER -> List.of();
                case GAME -> purse().enough() ? List.of("You pay when the game starts") : List.of("You do not have enough coins");
            };
        }

        /** The same facts in words, the most important first: for a small window and the narrator. */
        List<Line> summary() {
            List<Line> lines = new ArrayList<>();
            switch (kind) {
                case OWN_LISTING -> {
                    if (stock() == 0) {
                        lines.add(new Line("No stock left to return", UiPalette.MUTED));
                    } else {
                        lines.add(new Line("Unsold items go to your inbox", UiPalette.GREEN));
                        if (stock() > 0) {
                            lines.add(new Line(units(stock(), "item") + " in stock now", UiPalette.TEXT));
                        }
                    }
                    lines.add(new Line("No longer for sale", UiPalette.RED));
                }
                case ADMIN_LISTING -> {
                    lines.add(new Line("Remaining stock is cleared", UiPalette.ORANGE));
                    lines.add(new Line("You do not get it back", UiPalette.TEXT));
                    lines.add(new Line("Nothing goes to an inbox", UiPalette.MUTED));
                    lines.add(new Line("Players can no longer trade it here", UiPalette.MUTED));
                }
                case LISTING -> {
                    lines.add(new Line("The server does not say where the stock goes", UiPalette.ORANGE));
                    if (stock() >= 0) {
                        lines.add(new Line(units(stock(), "item") + " in stock", UiPalette.TEXT));
                    }
                    lines.add(new Line("No longer for sale", UiPalette.RED));
                }
                case FEATURE -> {
                    lines.add(new Line("You pay " + cost, UiPalette.GOLD));
                    lines.add(new Line("On top for " + time, UiPalette.TEXT));
                    lines.add(balanceLine());
                }
                case PLACE -> {
                    lines.add(new Line("You pay " + cost, UiPalette.GOLD));
                    lines.add(new Line("Room for 1 more listing", UiPalette.GREEN));
                    lines.add(balanceLine());
                }
                case ORDER -> {
                    lines.add(new Line("Unused coins go back to you", UiPalette.GOLD));
                    lines.add(new Line(left + " no longer wanted", UiPalette.TEXT));
                    lines.add(new Line("Got " + (total - left) + " of " + total, UiPalette.MUTED));
                    lines.add(new Line(terms.getFirst(), UiPalette.GOLD));
                }
                case GAME -> {
                    lines.add(new Line("You pay " + cost, UiPalette.GOLD));
                    lines.add(new Line(terms.getFirst() + " against " + name, UiPalette.TEXT));
                    lines.add(balanceLine());
                }
            }
            return List.copyOf(lines);
        }

        private Line balanceLine() {
            if (!purse.enough()) {
                return new Line("Not enough, you have " + balance, UiPalette.RED);
            }
            return new Line(purse.after().isEmpty() ? "You have " + balance : "You keep " + purse.after() + " of " + balance, UiPalette.MUTED);
        }
    }

    /** Three parts beside each other, or one list of lines when that is too narrow or too low. */
    record Places(boolean wide, Rect title, Rect left, Rect middle, Rect right, int note, Rect yes, Rect no, Type type) {
        private static final int WIDE_FROM = 300;
        private static final int WIDE_HEIGHT = 140;
        private static final int LARGE_FROM = 600;
        private static final int LARGE_HEIGHT = 300;
        private static final int MAX_BODY = 200;
        private static final int MAX_SIDE = 186;
        private static final int MAX_WARNING = 520;

        static Places of(Rect area, Kind kind) {
            boolean wide = area.width() >= WIDE_FROM && area.height() >= WIDE_HEIGHT;
            boolean large = area.width() >= LARGE_FROM && area.height() >= LARGE_HEIGHT;
            PageFrame frame = PageFrame.of(area);
            PageFrame.Answers answers = frame.answers();
            Type type = large ? Type.HERO : frame.size() == PageFrame.Size.LARGE ? Type.TITLE : wide ? Type.HEADING : Type.BODY;
            int gap = large ? Ui.WIDE : frame.size().gap;
            int title = type.height();
            int note = answers.note().y();
            int top = area.y() + title + gap;
            int room = (wide ? note : answers.yes().y()) - gap - top;
            int height = wide ? Math.min(room, MAX_BODY) : room;
            Rect body = new Rect(area.x(), top + Math.max(0, room - height) / 2, area.width(), height);
            boolean warning = kind == Kind.ADMIN_LISTING;
            int width = warning ? Math.min(body.width(), MAX_WARNING) : body.width();
            int side = warning ? width / 3 : Math.min(MAX_SIDE, width * 285 / 1000);
            int middle = warning ? 2 * gap + 2 * TIP : width - 2 * side;
            int x = body.x() + (body.width() - width) / 2;
            Rect left = new Rect(x, body.y(), wide ? side : width, height);
            Rect between = new Rect(left.right(), body.y(), wide ? middle : 0, height);
            Rect right = new Rect(between.right(), body.y(), wide ? width - side - middle : 0, height);
            return new Places(wide, new Rect(area.x(), area.y(), area.width(), title), left, between, right, note,
                    answers.yes(), answers.no(), type);
        }

        /** Where the item of the question is. */
        Rect subject(Kind kind) {
            return !wide ? left : switch (kind) {
                case OWN_LISTING, LISTING -> middle;
                case FEATURE, PLACE, GAME -> right;
                case ADMIN_LISTING, ORDER -> left;
            };
        }
    }

    private final ItemStack barrel = new ItemStack(Items.BARREL);
    private final ItemStack inbox = new ItemStack(Items.ENDER_CHEST);
    private String title = "";
    @Nullable
    private Question question;
    @Nullable
    private Places places;
    private List<Line> summary = List.of();
    private boolean ready;
    // Nobody pays a price that the window has no room for; only drawing knows the font.
    private boolean priced = true;

    /** Whether the menu asks one of these questions with everything this view tells; else the ordinary layout shows its lines. */
    boolean supports(String title, List<MenuEntry> entries) {
        this.title = title;
        return question(entries) != null;
    }

    @Nullable
    private Question question(List<MenuEntry> entries) {
        String yes = name(entries, YES);
        MenuEntry item = entry(entries, ITEM);
        boolean asks = (yes.equals(CONFIRM) || yes.equals(PROCESSING)) && name(entries, NO).equals(CANCEL);
        return asks && item != null ? Question.of(title, item) : null;
    }

    @Nullable
    private static MenuEntry entry(List<MenuEntry> entries, int slot) {
        return entries.stream().filter(entry -> entry.slot() == slot).findFirst().orElse(null);
    }

    private static String name(List<MenuEntry> entries, int slot) {
        MenuEntry entry = entry(entries, slot);
        return entry == null ? "" : MenuPainter.clean(entry.name());
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        question = question(entries);
        if (question == null) {
            places = null;
            summary = List.of();
            ready = false;
            return new MenuLayout(List.of(), 0, 1, null);
        }
        ready = name(entries, YES).equals(CONFIRM);
        priced = true;
        places = Places.of(area, question.kind());
        summary = question.summary();
        return new MenuLayout(List.of(cell(ITEM, places.subject(question.kind())), cell(YES, places.yes()), cell(NO, places.no())), 0, 1, null);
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
        return ready && !shift && (slot == YES && priced || slot == NO) ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (question == null) {
            return List.of();
        }
        return switch (id) {
            case ITEM -> {
                List<String> lines = new ArrayList<>(List.of(question.heading().getFirst(),
                        question.listing() == null ? question.name() : question.terms().getFirst()));
                summary.forEach(line -> lines.add(line.text()));
                question.note().stream().findFirst().ifPresent(lines::add);
                yield List.copyOf(lines);
            }
            case YES -> ready ? List.of(question.yes().getFirst(), priced ? summary.getFirst().text() : HIDDEN) : List.of(PROCESSING);
            case NO -> List.of(question.no().getFirst(), ready ? "Nothing changes" : "Not possible while processing");
            default -> List.of();
        };
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (question != null && places != null) {
            new Painter(g, UiFonts.select(font), stacks.apply(ITEM), pointed, question, places).draw();
        }
    }

    /** The head of a player who is a side of the question, as high as the box; without a name it is your own. */
    static void cube(GuiGraphics g, Font font, String name, Rect box, boolean faceRight) {
        if (box.height() <= 0) {
            return;
        }
        LocalPlayer you = name.isEmpty() ? Minecraft.getInstance().player : null;
        String player = you != null ? you.getGameProfile().getName() : name.isEmpty() ? "You" : name;
        int width = box.height() * box.height() / ShopArt.cubeHeight(box.height());
        ShopArt.cube(g, font, player, center(box) - width / 2, box.y(), width, faceRight);
    }

    /** Your coins now and afterwards, or only now when both do not fit. The first amount gives up its currency before the last one. */
    static void purse(GuiGraphics g, Font font, Purse purse, String balance, String cost, Rect row) {
        String named = purse.afterNamed(balance, cost);
        List<Purse> wordings = purse.after().isEmpty() ? List.of()
                : List.of(new Purse(balance, named, true), new Purse(purse.now(), named, true), purse);
        for (Purse shown : wordings) {
            int change = ShopArt.chipWidth(font, Icon.COIN, shown.now()) + Ui.NORMAL + TIP + font.width(shown.after());
            if (change <= row.width()) {
                int arrow = ShopArt.chip(g, font, Icon.COIN, shown.now(), center(row) - change / 2, row.y(), UiPalette.MUTED) + Ui.SMALL;
                ShopArt.icon(g, Icon.RIGHT, arrow, row.y(), 1, UiPalette.MUTED);
                ShopArt.text(g, font, shown.after(), arrow + TIP + Ui.SMALL, row.y(), 1, UiPalette.GOLD);
                return;
            }
        }
        price(g, font, balance, row, Type.BODY, Align.CENTER, purse.enough() ? UiPalette.GOLD : UiPalette.RED);
    }

    /** One amount as the server wrote it, in any currency, or its bare number when that does not fit. Returns what it drew, or nothing. */
    static String price(GuiGraphics g, Font font, String price, Rect box, Type type, Align align, int color) {
        String bare = Money.of(price).amount();
        // Ui.amount calls every bare number coins, so another currency never goes there without its name.
        boolean coins = Ui.units(Icon.COIN, bare).equals(price);
        if (Ui.amount(g, font, List.of(price), box, type, align, color) || !coins && Ui.number(g, font, List.of(price), box, type, align, color)) {
            return price;
        }
        return coins && Ui.amount(g, font, List.of(bare), box, type, align, color) || Ui.number(g, font, List.of(bare), box, type, align, color)
                ? bare : "";
    }

    /** An amount gives up its coin before it is left out; false when it is. */
    static boolean coins(GuiGraphics g, Font font, List<String> longestFirst, Rect box, Type type, int color) {
        return Ui.amount(g, font, longestFirst, box, type, Align.CENTER, color) || Ui.number(g, font, longestFirst, box, type, Align.CENTER, color);
    }

    static void shield(GuiGraphics g, int x, int y) {
        pixels(g, SHIELD, x, y, UiPalette.GREEN);
    }

    private static void pixels(GuiGraphics g, List<Rect> runs, int x, int y, int color) {
        together(g, () -> {
            for (Rect run : runs) {
                g.fill(x + run.x(), y + run.y(), x + run.right(), y + run.bottom(), color);
            }
        });
    }

    // On its own every fill is a draw call; this makes it one for the whole part.
    @SuppressWarnings("deprecation")
    private static void together(GuiGraphics g, Runnable fills) {
        g.drawManaged(fills);
    }

    private static int size(int width, int height) {
        for (int size : SIZES) {
            if (size <= width && size <= height) {
                return size;
            }
        }
        return 0;
    }

    private static int center(Rect box) {
        return box.x() + box.width() / 2;
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final ItemStack item;
        private final int pointed;
        private final Question question;
        private final Places places;

        Painter(GuiGraphics g, Font font, ItemStack item, int pointed, Question question, Places places) {
            this.g = g;
            this.font = font;
            this.item = item;
            this.pointed = pointed;
            this.question = question;
            this.places = places;
        }

        void draw() {
            title();
            if (places.wide()) {
                switch (question.kind()) {
                    case OWN_LISTING, LISTING -> removal();
                    case ADMIN_LISTING -> cleared();
                    case FEATURE, PLACE, GAME -> payment();
                    case ORDER -> order();
                }
                note();
            } else {
                list();
            }
            Look yes = !ready || !priced ? Look.OFF : question.removes() ? Look.DANGER : Look.PRIMARY;
            Ui.button(g, font, places.yes(), null, ready ? question.yes() : List.of(PROCESSING), yes, ready && pointed == YES);
            Ui.button(g, font, places.no(), null, question.no(), ready ? Look.QUIET : Look.OFF, ready && pointed == NO);
        }

        private void title() {
            List<String> headings = question.heading();
            String shown = headings.stream().filter(heading -> places.type().in(font, heading, places.title().width()) > 0).findFirst()
                    .orElse(headings.getLast());
            Ui.text(g, font, shown, places.title(), places.type(), Align.CENTER, UiPalette.TEXT);
        }

        private void note() {
            String text = Ui.fitting(font, question.note(), places.title().width() - 2 * (TIP + Ui.SMALL));
            if (text.isEmpty()) {
                return;
            }
            boolean poor = !question.removes() && !question.purse().enough();
            boolean star = question.kind() == Kind.FEATURE;
            boolean unsure = question.kind() == Kind.LISTING;
            int mark = poor || unsure ? 0 : (star ? Icon.STAR.width() : TIP) + Ui.SMALL;
            int left = center(places.title()) - (mark + font.width(text)) / 2;
            if (mark > 0 && star) {
                ShopArt.icon(g, Icon.STAR, left, places.note(), 1, UiPalette.GOLD);
            } else if (mark > 0) {
                shield(g, left, places.note());
            }
            ShopArt.text(g, font, text, left + mark, places.note(), 1, poor ? UiPalette.RED : unsure ? UiPalette.ORANGE : UiPalette.TEXT);
        }

        private void list() {
            try (Motion.Scope in = Motion.enter(g, places.left(), 0)) {
                summaryCard();
            }
        }

        private void summaryCard() {
            Rect box = places.left();
            Ui.card(g, box, question.kind() == Kind.ADMIN_LISTING ? State.STOPPED : State.PLAIN, false);
            int size = Math.min(32, size(box.width() / 4, box.height() - Ui.NORMAL));
            picture(item, new Rect(box.x() + Ui.SMALL, box.y() + (box.height() - size) / 2, size, size), 0);
            int left = box.x() + size + Ui.NORMAL;
            int room = box.right() - Ui.SMALL - left;
            int bottom = box.bottom() - Ui.SMALL;
            int y = box.y() + Ui.SMALL;
            if (y + GLYPH > bottom) {
                return;
            }
            beside(question.name(), left, y, room, Type.BODY, UiPalette.TEXT);
            y += Ui.LINE + 2;
            for (Line line : summary) {
                for (String part : Ui.wrap(font, line.text(), room, MAX_LINES)) {
                    if (y + GLYPH > bottom) {
                        return;
                    }
                    beside(part, left, y, room, Type.BODY, line.color());
                    y += Ui.LINE;
                }
            }
        }

        private void removal() {
            boolean own = question.kind() == Kind.OWN_LISTING;
            boolean empty = question.stock() == 0;
            Rect shop = places.left();
            Rect goal = places.right();
            try (Motion.Scope in = Motion.enter(g, shop, 0)) {
                Ui.card(g, shop, State.PLAIN, false);
                Column from = column(shop, own ? "Your shop" : "The shop", 2);
                picture(barrel, from.picture(), 0);
                terms(question.terms(), shop, from.row(0), UiPalette.MUTED);
                line(List.of("No longer for sale", "Not for sale"), shop, from.row(1), UiPalette.RED);
            }

            try (Motion.Scope in = Motion.enter(g, goal, 2)) {
                Ui.card(g, goal, State.PLAIN, false);
                Column to = column(goal, own ? "Your inbox" : "The stock", 2);
                if (own) {
                    glow(to.picture(), goal, UiPalette.CYAN);
                    picture(inbox, to.picture(), 0);
                    String claim = question.stock() == 1 ? "Claim it there" : "Claim them there";
                    line(empty ? List.of("Nothing to claim", "Nothing") : List.of(claim, "Claim there"), goal, to.row(0),
                            empty ? UiPalette.MUTED : UiPalette.GREEN);
                } else {
                    float scale = to.picture().height() / (float) SPRITE;
                    centered("?", center(goal), to.picture().y() + to.picture().height() / 4, scale, UiPalette.ORANGE);
                    line(List.of("Not known where it goes", "Not known"), goal, to.row(0), UiPalette.ORANGE);
                }
            }

            String count = question.stock() > 0 ? "x" + question.stock() : "";
            String caption = empty ? "No stock left" : question.stock() > 0 ? "In stock now" : "This listing";
            try (Motion.Scope in = Motion.enter(g, places.middle(), 1)) {
                goods(places.middle(), caption, count, empty ? UiPalette.MUTED : own ? UiPalette.CYAN : UiPalette.ORANGE);
            }
        }

        private void goods(Rect box, String caption, String count, int color) {
            float scale = count.isEmpty() ? 0 : places.type().in(font, count, box.width() - Ui.NORMAL);
            int below = scale > 0 ? Ui.SMALL + Math.round(GLYPH * scale) : 0;
            int size = size(box.width() / 2, box.height() - CAPTION - below);
            int top = box.y() + (box.height() - CAPTION - size - below) / 2;
            Rect picture = new Rect(center(box) - size / 2, top + CAPTION, size, size);
            glow(picture, box, color);
            line(List.of(caption), box, top, UiPalette.MUTED);
            picture(item, picture, 0);
            if (scale > 0) {
                centered(count, center(box), picture.bottom() + Ui.SMALL, scale, UiPalette.TEXT);
            }
            lanes(box, picture.x(), picture.right(), picture.y() + size / 2, color);
        }

        private void cleared() {
            try (Motion.Scope in = Motion.enter(g, places.left(), 0)) {
                listing();
            }
            Rect between = places.middle();
            try (Motion.Scope in = Motion.enter(g, between, 1)) {
                CounterArt.arrow(g, new Rect(between.x() + Ui.SMALL, between.y() + between.height() / 2 - TIP, between.width() - Ui.NORMAL, 2 * TIP),
                        UiPalette.RED, false);
            }
            try (Motion.Scope in = Motion.enter(g, places.right(), 2)) {
                lost();
            }
        }

        private void listing() {
            Rect listing = places.left();
            Ui.card(g, listing, State.STOPPED, false);
            Column column = column(listing, question.name(), 1);
            glow(column.picture(), listing, UiPalette.RED);
            picture(item, column.picture(), 0);
            line(List.of("from the admin shop", "in the admin shop", "Admin shop"), listing, column.row(0), UiPalette.MUTED);
        }

        private void lost() {
            Rect all = places.right();
            Rect stock = new Rect(all.x(), all.y(), all.width(), all.height() / 2);
            Ui.card(g, stock, State.PLAIN, false);
            int size = Math.min(48, size(stock.width() / 4, stock.height() - Ui.NORMAL));
            picture(barrel, new Rect(stock.x() + Ui.NORMAL, stock.y() + (stock.height() - size) / 2, size, size), 0);
            int left = stock.x() + size + 2 * Ui.NORMAL;
            int room = stock.right() - Ui.SMALL - left;
            float scale = stock.height() < 80 ? 1 : Math.max(1, Type.HEADING.in(font, "Remaining stock", room));
            int step = Math.round(GLYPH * scale) + 3;
            int y = stock.y() + (stock.height() - 2 * step - GLYPH) / 2;
            beside(List.of("Remaining stock", "Stock"), left, y, room, scale, UiPalette.TEXT);
            beside(List.of("is cleared"), left, y + step, room, scale, UiPalette.ORANGE);
            beside(List.of("You do not get it back", "It is gone"), left, y + 2 * step, room, 1, UiPalette.TEXT);

            int half = (all.bottom() - stock.bottom()) / 2;
            int mark = stock.x() + Ui.NORMAL + (size - Icon.MAIL.width()) / 2;
            int first = stock.bottom();
            ShopArt.icon(g, Icon.MAIL, mark, first + (half - Icon.MAIL.height()) / 2, 1, UiPalette.MUTED);
            crossed(mark, first + half / 2);
            reason(List.of("Nothing goes to an inbox", "Nothing to an inbox"),
                    List.of("Unlike a player's own listing", "Unlike your own listing"), left, first, half, room);
            int second = first + half;
            ShopArt.icon(g, Icon.SHOPS, mark, second + (half - Icon.SHOPS.height()) / 2, 1, UiPalette.MUTED);
            crossed(mark, second + half / 2);
            reason(List.of("Players can no longer trade it here", "Nobody can trade it here", "No more trades"),
                    List.of("Buying and selling both stop", "Buying and selling stop"), left, second, half, room);
        }

        private void crossed(int x, int middle) {
            pixels(g, CROSS, x + Icon.MAIL.width() + 1, middle, UiPalette.RED);
        }

        private void reason(List<String> what, List<String> why, int x, int top, int height, int room) {
            int y = top + (height - Ui.LINE - GLYPH) / 2;
            beside(what, x, y, room, 1, UiPalette.TEXT);
            beside(why, x, y + Ui.LINE, room, 1, UiPalette.MUTED);
        }

        private void payment() {
            try (Motion.Scope in = Motion.enter(g, places.left(), 0)) {
                payer();
            }
            try (Motion.Scope in = Motion.enter(g, places.middle(), 1)) {
                price(places.middle());
            }
            try (Motion.Scope in = Motion.enter(g, places.right(), 2)) {
                if (question.kind() == Kind.FEATURE && question.listing() != null) {
                    stall(places.right(), question.listing());
                } else if (question.kind() == Kind.GAME) {
                    opponent(places.right());
                } else {
                    newPlace(places.right());
                }
            }
        }

        private void payer() {
            Rect payer = places.left();
            Ui.card(g, payer, State.PLAIN, false);
            Column column = column(payer, "You", 2);
            cube(g, font, "", column.picture(), true);
            line(List.of("Your coins"), payer, column.row(0), UiPalette.MUTED);
            purse(g, font, question.purse(), question.balance(), question.cost(),
                    new Rect(payer.x() + Ui.SMALL, column.row(1), payer.width() - Ui.NORMAL, GLYPH));
        }

        private void price(Rect box) {
            Money money = question.price();
            int room = box.width() - Ui.NORMAL;
            float scale = priceScale(money.amount(), room);
            priced = scale > 0;
            int coin = coin(scale);
            // The currency stands behind the number while the arrows keep their room, else below it.
            String full = Ui.units(Icon.COIN, question.cost());
            int beside = box.width() - 2 * (Ui.SMALL + TIP + Ui.NORMAL) - Icon.COIN.width() * coin - Ui.SMALL;
            boolean named = priced && Math.round(font.width(full) * scale) <= beside;
            String shown = named ? full : money.amount();
            int width = Icon.COIN.width() * coin + Ui.SMALL + Math.round(font.width(shown) * scale);
            int amount = Math.max(Icon.COIN.height() * coin, Math.round(GLYPH * scale));
            int unit = named || money.unit().isEmpty() ? 0 : Ui.SMALL + GLYPH;
            boolean timed = !question.time().isEmpty();
            float timeScale = Math.max(1, (box.height() >= ROOMY ? Type.TITLE : Type.BODY).in(font, question.time(), room - 2 * SPRITE));
            int clock = coin(timeScale);
            int timeHeight = timed ? Ui.NORMAL + CAPTION + Icon.CLOCK.height() * clock : 0;

            int y = box.y() + (box.height() - CAPTION - amount - unit - timeHeight) / 2;
            line(List.of("You pay"), box, y, UiPalette.MUTED);
            y += CAPTION;
            int left = center(box) - width / 2;
            glow(new Rect(left, y, width, amount), box, UiPalette.GOLD);
            if (priced) {
                ShopArt.icon(g, Icon.COIN, left, y + (amount - Icon.COIN.height() * coin) / 2, coin, UiPalette.GOLD);
                ShopArt.text(g, font, shown, left + Icon.COIN.width() * coin + Ui.SMALL, y + (amount - Math.round(GLYPH * scale)) / 2,
                        scale, UiPalette.GOLD);
            }
            lanes(box, left, left + width, y + amount / 2, UiPalette.GOLD);
            y += amount;
            if (unit > 0) {
                line(List.of(money.unit()), box, y + Ui.SMALL, UiPalette.GOLD);
                y += unit;
            }
            if (timed) {
                y += Ui.NORMAL;
                line(List.of("On top for"), box, y, UiPalette.MUTED);
                y += CAPTION;
                int timeWidth = Icon.CLOCK.width() * clock + Ui.SMALL + Math.round(font.width(question.time()) * timeScale);
                int timeLeft = center(box) - timeWidth / 2;
                ShopArt.icon(g, Icon.CLOCK, timeLeft, y, clock, UiPalette.CYAN);
                ShopArt.text(g, font, question.time(), timeLeft + Icon.CLOCK.width() * clock + Ui.SMALL, y, timeScale, UiPalette.TEXT);
            }
        }

        // Zero when the whole price does not fit.
        private float priceScale(String amount, int room) {
            for (float scale : PRICES) {
                if (scale <= places.type().largest() && Icon.COIN.width() * coin(scale) + Ui.SMALL + font.width(amount) * scale <= room) {
                    return scale;
                }
            }
            return 0;
        }

        private static int coin(float scale) {
            return Math.max(1, (int) scale);
        }

        private void stall(Rect box, ShopFacts listing) {
            boolean roomy = box.height() >= ROOMY;
            int awning = roomy ? 24 : 15;
            int text = roomy ? 52 : 3 * Ui.LINE + Ui.NORMAL;
            int shelf = roomy ? 10 : 6;
            Rect wall = new Rect(box.x() + 1, box.y() + awning, box.width() - 2, box.height() - awning - shelf - text);
            ShopArt.panel(g, box, UiPalette.RAISED, UiPalette.GOLD);
            together(g, () -> {
                g.fill(wall.x(), wall.y(), wall.right(), wall.bottom(), WALL);
                g.fill(wall.x(), wall.bottom(), wall.right(), wall.bottom() + shelf, SHELF);
                g.fill(wall.x(), wall.bottom(), wall.right(), wall.bottom() + 2, SHELF_LIGHT);
                int stripes = Math.max(1, wall.width() / 18);
                for (int i = 0; i < stripes; i++) {
                    int from = wall.x() + i * wall.width() / stripes;
                    int to = wall.x() + (i + 1) * wall.width() / stripes;
                    g.fill(from, box.y() + 1, to, wall.y(), i % 2 == 0 ? AWNING : UiPalette.TEXT);
                    g.fill(from, wall.y() - 2, to, wall.y(), MenuPainter.alpha(UiPalette.BACKDROP, 0x40));
                }
            });
            String featured = "Featured";
            int tagWidth = ShopArt.chipWidth(font, Icon.STAR, featured) + Ui.NORMAL;
            if (tagWidth <= wall.width()) {
                Rect tag = new Rect(center(box) - tagWidth / 2, box.y() + (awning - 13) / 2, tagWidth, 13);
                ShopArt.panel(g, tag, UiPalette.BACKDROP, 0);
                ShopArt.chip(g, font, Icon.STAR, featured, tag.x() + Ui.SMALL, tag.y() + 3, UiPalette.GOLD);
            }
            int size = size(wall.width() - Ui.NORMAL, wall.height());
            Rect picture = new Rect(center(box) - size / 2, wall.bottom() - size, size, size);
            glow(picture, wall, UiPalette.CYAN);
            picture(item, picture, 0);

            int room = box.width() - Ui.NORMAL;
            int y = wall.bottom() + shelf + Ui.SMALL;
            Type type = roomy ? Type.TITLE : Type.BODY;
            Ui.text(g, font, question.name(), new Rect(box.x() + Ui.SMALL, y, room, type.height()), type, Align.CENTER, UiPalette.TEXT);
            y += roomy ? 20 : Ui.LINE;
            terms(question.terms().subList(1, question.terms().size()), box, y, UiPalette.GOLD);
            y += roomy ? ROOMY_LINE : Ui.LINE;
            line(listing.stock() < 0 ? List.of("Unlimited") : listing.stock() == 0 ? List.of("Sold out")
                    : List.of(listing.stock() + " in stock", listing.stock() + " left", Long.toString(listing.stock())), box, y,
                    ShopArt.color(listing.level()));
        }

        private void opponent(Rect box) {
            Ui.card(g, box, State.PLAIN, false);
            Column column = column(box, question.name(), 2);
            cube(g, font, question.name(), column.picture(), false);
            line(List.of("wants to play"), box, column.row(0), UiPalette.MUTED);
            line(question.terms(), box, column.row(1), UiPalette.CYAN);
        }

        private void newPlace(Rect box) {
            Ui.card(g, box, State.PLAIN, false);
            Column column = column(box, "New place", 2);
            Rect picture = column.picture();
            if (picture.width() > 0) {
                glow(picture, box, UiPalette.GOLD);
                ShopArt.panel(g, picture, UiPalette.GOLD_FILL, 0);
                ShopArt.dashed(g, picture, UiPalette.GOLD);
                int scale = Math.max(1, picture.width() / SPRITE);
                ShopArt.icon(g, Icon.PLUS, center(picture) - Icon.PLUS.width() * scale / 2,
                        picture.y() + (picture.height() - Icon.PLUS.height() * scale) / 2, scale, UiPalette.GOLD);
            }
            line(List.of("in your shop"), box, column.row(0), UiPalette.MUTED);
            line(List.of("Room for 1 more listing", "1 more listing", "1 more"), box, column.row(1), UiPalette.GREEN);
        }

        private void order() {
            try (Motion.Scope in = Motion.enter(g, places.left(), 0)) {
                wanted();
            }
            try (Motion.Scope in = Motion.enter(g, places.right(), 2)) {
                buyer();
            }
            try (Motion.Scope in = Motion.enter(g, places.middle(), 1)) {
                unused(places.middle());
            }
        }

        private void wanted() {
            Rect wanted = places.left();
            Ui.card(g, wanted, State.PLAIN, false);
            long got = question.total() - question.left();
            Column from = column(wanted, question.name(), 3);
            glow(from.picture(), wanted, UiPalette.CYAN);
            picture(item, from.picture(), 0);
            terms(question.terms(), wanted, from.row(0), UiPalette.GOLD);
            ShopArt.bar(g, new Rect(wanted.x() + Ui.NORMAL, from.row(1) + 1, wanted.width() - 2 * Ui.NORMAL, Ui.SMALL + 1),
                    (double) got / question.total(), UiPalette.CYAN);
            line(List.of("Got " + got + " of " + question.total(), got + " of " + question.total(), got + "/" + question.total()),
                    wanted, from.row(2), UiPalette.MUTED);
        }

        private void buyer() {
            Rect buyer = places.right();
            Ui.card(g, buyer, State.PLAIN, false);
            Column to = column(buyer, "You", 1);
            cube(g, font, "", to.picture(), false);
            line(List.of("Buyer"), buyer, to.row(0), UiPalette.MUTED);
        }

        private void unused(Rect box) {
            boolean roomy = box.height() >= ROOMY;
            int between = roomy ? Ui.WIDE : Ui.SMALL;
            int size = Math.min(48, size(box.width() / 3, (box.height() - 2 * CAPTION - between) / 2));
            int y = box.y() + (box.height() - 2 * CAPTION - 2 * size - between) / 2;
            line(List.of("No longer wanted", "Not wanted"), box, y, UiPalette.MUTED);
            y += CAPTION;
            String count = "x" + question.left();
            int room = box.width() - Ui.NORMAL;
            float scale = (roomy ? Type.TITLE : Type.HEADING).in(font, count, room - size - Ui.SMALL);
            int width = size + Ui.SMALL + Math.round(font.width(count) * scale);
            Rect picture = new Rect(center(box) - Math.min(width, room) / 2, y, size, size);
            glow(picture, box, UiPalette.RED);
            picture(item, picture, FADED);
            struck(picture);
            if (scale > 0) {
                ShopArt.text(g, font, count, picture.right() + Ui.SMALL, y + (size - Math.round(GLYPH * scale)) / 2, scale, UiPalette.MUTED);
            }

            y += size + between;
            line(List.of("Unused coins go back", "Unused coins back"), box, y, UiPalette.TEXT);
            Rect coins = new Rect(center(box) - size / 2, y + CAPTION, size, size);
            glow(coins, box, UiPalette.GOLD);
            CounterArt.coins(g, coins, COIN_PILE);
            lanes(box, coins.x(), coins.right(), coins.y() + size / 2, UiPalette.GOLD);
        }

        private void struck(Rect box) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z + 1);
            together(g, () -> {
                for (int at = 0; at + 2 <= box.width(); at += 2) {
                    g.fill(box.x() + at, box.y() + at, Math.min(box.right(), box.x() + at + 3), box.y() + at + 2, UiPalette.RED);
                }
            });
            g.pose().popPose();
        }

        /** A picture with a name and lines below it, together in the middle of the card. */
        private record Column(Rect picture, int rows, int step) {
            int row(int index) {
                return rows + index * step;
            }
        }

        private Column column(Rect box, String name, int rows) {
            boolean roomy = box.height() >= ROOMY;
            int room = box.width() - Ui.NORMAL;
            Type large = roomy ? Type.TITLE : Type.HEADING;
            float fits = large.in(font, name, room);
            Type type = fits > 0 ? large : Type.BODY;
            float scale = Math.max(1, fits);
            List<String> lines = fits > 0 ? List.of(name) : Ui.wrap(font, name, room, MAX_LINES);
            int lineHeight = Math.round(GLYPH * scale) + 2;
            int step = roomy ? ROOMY_LINE : Ui.LINE;
            int text = lines.size() * lineHeight + Ui.SMALL + rows * step;
            int size = size(room, box.height() - text - Ui.WIDE);
            int top = box.y() + (box.height() - size - Ui.SMALL - text) / 2;
            int y = top + size + Ui.SMALL;
            for (String line : lines) {
                Ui.text(g, font, line, new Rect(box.x() + Ui.SMALL, y, room, Math.round(GLYPH * scale)), type, Align.CENTER,
                        UiPalette.TEXT);
                y += lineHeight;
            }
            return new Column(new Rect(center(box) - size / 2, top, size, size), y + Ui.SMALL, step);
        }

        private void lanes(Rect box, int left, int right, int y, int color) {
            lane(box.x() + Ui.SMALL, left - Ui.NORMAL, y, color);
            lane(right + Ui.NORMAL, box.right() - Ui.SMALL, y, color);
        }

        private void lane(int from, int to, int y, int color) {
            int tip = to - from >= 6 * TIP ? 2 * TIP : TIP;
            if (to - from < tip) {
                return;
            }
            together(g, () -> {
                for (int x = to - tip - DASH; x >= from; x -= DASH_STEP) {
                    g.fill(x, y - 1, x + DASH, y + 1, color);
                }
            });
            CounterArt.arrow(g, new Rect(to - tip, y - tip / 2, tip, tip), color, false);
        }

        /** Only as large as its card has room for. */
        private void glow(Rect picture, Rect box, int color) {
            int x = center(picture);
            int y = picture.y() + picture.height() / 2;
            int room = Math.min(Math.min(x - box.x(), box.right() - x), Math.min(y - box.y(), box.bottom() - y));
            if (room > 0 && picture.width() > 0) {
                ShopArt.glow(g, x, y, Math.min(room, Math.max(picture.width(), picture.height())), color);
            }
        }

        private void picture(ItemStack stack, Rect box, float shade) {
            if (box.width() > 0) {
                ShopArt.item(g, font, stack, box.x(), box.y(), (float) box.width() / SPRITE, shade, UiPalette.BACKDROP);
            }
        }

        private void line(List<String> longestFirst, Rect box, int y, int color) {
            centered(Ui.fitting(font, longestFirst, box.width() - Ui.NORMAL), center(box), y, 1, color);
        }

        private void terms(List<String> longestFirst, Rect box, int y, int color) {
            Ui.number(g, font, longestFirst, new Rect(box.x() + Ui.SMALL, y, box.width() - Ui.NORMAL, GLYPH), Type.BODY, Align.CENTER, color);
        }

        private void beside(String text, int x, int y, int room, Type type, int color) {
            Ui.text(g, font, text, new Rect(x, y, room, type.height()), type, Align.LEFT, color);
        }

        private void beside(List<String> longestFirst, int x, int y, int room, float scale, int color) {
            String text = Ui.fitting(font, longestFirst, (int) (room / scale));
            if (!text.isEmpty()) {
                ShopArt.text(g, font, text, x, y, scale, color);
            }
        }

        private void centered(String text, int x, int y, float scale, int color) {
            if (!text.isEmpty() && scale > 0) {
                ShopArt.text(g, font, text, x - Math.round(font.width(text) * scale) / 2, y, scale, color);
            }
        }
    }
}
