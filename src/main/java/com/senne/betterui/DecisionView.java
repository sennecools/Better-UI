package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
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
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jetbrains.annotations.Nullable;

/** The questions of a shop that are not a purchase or a sale: what goes away, what it costs and what comes back. */
final class DecisionView implements MenuView {
    static final String REMOVE = "Remove listing?";
    static final String FEATURE = "Feature listing?";
    static final String SLOT = "Buy a slot?";
    static final String CANCEL_ORDER = "Cancel buy order?";

    private static final int NONE = -1;
    private static final int YES = 11;
    private static final int ITEM = 13;
    private static final int NO = 15;
    private static final String CONFIRM = "Confirm";
    private static final String PROCESSING = "Processing...";
    private static final String CANCEL = "Cancel";
    private static final String UNCHANGED = "If the listing changes first, nothing is removed";

    private static final int GAP = 4;
    private static final int LINE = 10;
    private static final int ROOMY_LINE = 14;
    private static final int GLYPH = 8;
    private static final int CAPTION = GLYPH + GAP;
    private static final int SPRITE = 16;
    private static final int ROOMY = 150;
    private static final int MAX_LINES = 2;
    private static final int DASH = 5;
    private static final int DASH_STEP = 8;
    private static final int TIP = 7;
    private static final int OVER_ITEM_Z = 200;
    private static final float FADED = 0.55F;
    private static final int COIN_PILE = 6;
    private static final String ELLIPSIS = "...";
    private static final int[] SIZES = {80, 64, 48, 32, 16};
    private static final float[] LARGE_NAME = {2, 1.5F, 1};
    private static final float[] SMALL_NAME = {1.5F, 1};
    private static final float[] SQUEEZED = {1, 0.75F, 0.5F};

    private static final int DANGER = 0xFF2A1A26;
    private static final int NEW_PLACE = 0xFF2A2618;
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
        ORDER
    }

    record Line(String text, int color) {
    }

    /** The balance before and after paying. After is empty when the two amounts cannot be compared. */
    record Purse(String now, String after, boolean enough) {
        private static final Purse NONE = new Purse("", "", true);
        private static final Pattern AMOUNT = Pattern.compile("(\\D*)(\\d[\\d,]*(?:\\.\\d+)?)(\\D*)");

        static Purse of(String balance, String cost) {
            String now = Money.of(balance).amount();
            Matcher have = AMOUNT.matcher(balance);
            Matcher pay = AMOUNT.matcher(cost);
            if (!have.matches() || !pay.matches() || !have.group(1).equals(pay.group(1))) {
                return new Purse(now, "", true);
            }
            BigDecimal owned = number(have.group(2));
            BigDecimal price = number(pay.group(2));
            if (!have.group(3).equals(pay.group(3)) && !singular(owned, have.group(3), pay.group(3))
                    && !singular(price, pay.group(3), have.group(3))) {
                return new Purse(now, "", true);
            }
            BigDecimal left = owned.subtract(price);
            if (left.signum() < 0) {
                return new Purse(now, "", false);
            }
            String format = (have.group(2).contains(",") ? "%,." : "%.") + left.scale() + "f";
            String after = String.format(Locale.ROOT, format, left);
            return new Purse(now, Money.of(balance).unit().isEmpty() ? have.group(1) + after + have.group(3) : after, true);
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
            };
        }

        List<String> yes() {
            return switch (kind) {
                case OWN_LISTING, ADMIN_LISTING, LISTING -> List.of("Remove listing", "Remove");
                case FEATURE -> List.of("Feature for " + cost, "Feature listing", "Feature");
                case PLACE -> List.of("Buy for " + cost, "Buy place", "Buy");
                case ORDER -> List.of("Cancel order");
            };
        }

        List<String> no() {
            return kind == Kind.ORDER ? List.of("Keep order", "Keep") : List.of(CANCEL);
        }

        boolean removes() {
            return kind != Kind.FEATURE && kind != Kind.PLACE;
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
    record Places(boolean wide, Rect title, Rect left, Rect middle, Rect right, int note, Rect yes, Rect no, float[] scales) {
        private static final int WIDE_FROM = 300;
        private static final int WIDE_HEIGHT = 140;
        private static final int EASY_FROM = 480;
        private static final int EASY_HEIGHT = 230;
        private static final int LARGE_FROM = 600;
        private static final int LARGE_HEIGHT = 300;
        private static final int MAX_BODY = 200;
        private static final int MAX_SIDE = 186;
        private static final int MAX_WARNING = 520;

        static Places of(Rect area, Kind kind) {
            boolean wide = area.width() >= WIDE_FROM && area.height() >= WIDE_HEIGHT;
            boolean easy = area.width() >= EASY_FROM && area.height() >= EASY_HEIGHT;
            boolean large = area.width() >= LARGE_FROM && area.height() >= LARGE_HEIGHT;
            int gap = large ? 12 : easy ? 8 : GAP;
            int title = large ? 24 : easy ? 16 : wide ? 12 : GLYPH;
            int button = large ? 36 : easy ? 28 : wide ? 20 : FlatButton.HEIGHT;
            float[] scales = large ? new float[]{3, 2, 1.5F, 1} : easy ? LARGE_NAME : wide ? SMALL_NAME : new float[]{1};

            int answers = easy ? area.width() * 63 / 100 : area.width();
            int answersLeft = area.x() + (area.width() - answers) / 2;
            int yesWidth = (answers - gap) * 65 / 100;
            Rect yes = new Rect(answersLeft, area.bottom() - button, yesWidth, button);
            Rect no = new Rect(yes.right() + gap, yes.y(), answers - yesWidth - gap, button);

            int note = yes.y() - gap - GLYPH;
            int top = area.y() + title + gap;
            int room = (wide ? note : yes.y()) - gap - top;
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
            return new Places(wide, new Rect(area.x(), area.y(), area.width(), title), left, between, right, note, yes, no, scales);
        }

        /** Where the item of the question is. */
        Rect subject(Kind kind) {
            return !wide ? left : switch (kind) {
                case OWN_LISTING, LISTING -> middle;
                case FEATURE, PLACE -> right;
                case ADMIN_LISTING, ORDER -> left;
            };
        }
    }

    private final ItemStack barrel = new ItemStack(Items.BARREL);
    private final ItemStack inbox = new ItemStack(Items.ENDER_CHEST);
    private final ItemStack unknownHead = new ItemStack(Items.PLAYER_HEAD);
    @Nullable
    private ItemStack ownHead;
    private String title = "";
    @Nullable
    private Question question;
    @Nullable
    private Places places;
    private List<Line> summary = List.of();
    private boolean ready;

    /** Whether the menu asks one of the four questions with everything this view tells; else the ordinary layout shows its lines. */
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
        return ready && !shift && (slot == YES || slot == NO) ? slot : NONE;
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
                List<String> lines = new ArrayList<>(List.of(question.heading().getFirst(), question.name()));
                summary.forEach(line -> lines.add(line.text()));
                question.note().stream().findFirst().ifPresent(lines::add);
                yield List.copyOf(lines);
            }
            case YES -> ready ? List.of(question.yes().getFirst(), summary.getFirst().text()) : List.of(PROCESSING);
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

    // The tab list has the profile with the skin.
    private ItemStack head() {
        if (ownHead == null) {
            LocalPlayer player = Minecraft.getInstance().player;
            PlayerInfo listed = player == null || player.connection == null ? null : player.connection.getPlayerInfo(player.getUUID());
            if (listed == null) {
                return unknownHead;
            }
            ownHead = new ItemStack(Items.PLAYER_HEAD);
            ownHead.set(DataComponents.PROFILE, new ResolvableProfile(listed.getProfile()));
        }
        return ownHead;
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
                    case FEATURE, PLACE -> payment();
                    case ORDER -> order();
                }
                note();
            } else {
                list();
            }
            yes();
            ShopArt.button(g, font, places.no(), null, question.no(), ready ? Look.QUIET : Look.OFF, ready && pointed == NO);
        }

        private void title() {
            for (String heading : question.heading()) {
                float scale = ShopArt.scaleFor(font, heading, places.title().width(), places.scales());
                if (scale > 0) {
                    centered(heading, center(places.title()), places.title().y(), scale, UiPalette.TEXT);
                    return;
                }
            }
        }

        private void yes() {
            Rect box = places.yes();
            if (!ready) {
                ShopArt.button(g, font, box, null, List.of(PROCESSING), Look.OFF, false);
            } else if (!question.removes()) {
                ShopArt.button(g, font, box, null, question.yes(), Look.PRIMARY, pointed == YES);
            } else {
                ShopArt.panel(g, box, UiPalette.RED, pointed == YES ? UiPalette.TEXT : 0);
                for (String label : question.yes()) {
                    float scale = ShopArt.scaleFor(font, label, box.width() - 2 * GAP, box.height() >= 28 ? LARGE_NAME : new float[]{1});
                    if (scale > 0) {
                        int top = box.y() + Math.round((box.height() - (GLYPH - 1) * scale) / 2);
                        centered(label, center(box), Math.min(top, box.bottom() - Math.round(GLYPH * scale)), scale, UiPalette.BACKDROP);
                        return;
                    }
                }
            }
        }

        private void note() {
            String text = ShopArt.fitting(font, question.note(), places.title().width() - 2 * (TIP + GAP));
            if (text.isEmpty()) {
                return;
            }
            boolean poor = !question.removes() && !question.purse().enough();
            boolean star = question.kind() == Kind.FEATURE;
            boolean unsure = question.kind() == Kind.LISTING;
            int mark = poor || unsure ? 0 : (star ? Icon.STAR.width() : TIP) + GAP;
            int left = center(places.title()) - (mark + font.width(text)) / 2;
            if (mark > 0 && star) {
                ShopArt.icon(g, Icon.STAR, left, places.note(), 1, UiPalette.GOLD);
            } else if (mark > 0) {
                pixels(SHIELD, left, places.note(), UiPalette.GREEN);
            }
            ShopArt.text(g, font, text, left + mark, places.note(), 1, poor ? UiPalette.RED : unsure ? UiPalette.ORANGE : UiPalette.MUTED);
        }

        private void list() {
            Rect box = places.left();
            ShopArt.panel(g, box, question.kind() == Kind.ADMIN_LISTING ? DANGER : UiPalette.RAISED,
                    question.kind() == Kind.ADMIN_LISTING ? UiPalette.RED : 0);
            int size = Math.min(32, size(box.width() / 4, box.height() - 2 * GAP));
            picture(item, new Rect(box.x() + GAP, box.y() + (box.height() - size) / 2, size, size), 0);
            int left = box.x() + size + 2 * GAP;
            int room = box.right() - GAP - left;
            int bottom = box.bottom() - GAP;
            int y = box.y() + GAP;
            if (y + GLYPH > bottom) {
                return;
            }
            ShopArt.text(g, font, clipped(question.name(), room), left, y, 1, UiPalette.TEXT);
            y += LINE + 2;
            for (Line line : summary) {
                for (String part : wrap(line.text(), room)) {
                    if (y + GLYPH > bottom) {
                        return;
                    }
                    ShopArt.text(g, font, part, left, y, 1, line.color());
                    y += LINE;
                }
            }
        }

        private void removal() {
            boolean own = question.kind() == Kind.OWN_LISTING;
            boolean empty = question.stock() == 0;
            Rect shop = places.left();
            Rect goal = places.right();
            ShopArt.panel(g, shop, UiPalette.RAISED, 0);
            ShopArt.panel(g, goal, UiPalette.RAISED, 0);

            Column from = column(shop, own ? "Your shop" : "The shop", 2);
            picture(barrel, from.picture(), 0);
            terms(question.terms(), shop, from.row(0), UiPalette.MUTED);
            line(List.of("No longer for sale", "Not for sale"), shop, from.row(1), UiPalette.RED);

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

            String count = question.stock() > 0 ? "x" + question.stock() : "";
            String caption = empty ? "No stock left" : question.stock() > 0 ? "In stock now" : "This listing";
            goods(places.middle(), caption, count, empty ? UiPalette.MUTED : own ? UiPalette.CYAN : UiPalette.ORANGE);
        }

        private void goods(Rect box, String caption, String count, int color) {
            float scale = count.isEmpty() ? 0 : ShopArt.scaleFor(font, count, box.width() - 2 * GAP, places.scales());
            int below = scale > 0 ? GAP + Math.round(GLYPH * scale) : 0;
            int size = size(box.width() / 2, box.height() - CAPTION - below);
            int top = box.y() + (box.height() - CAPTION - size - below) / 2;
            Rect picture = new Rect(center(box) - size / 2, top + CAPTION, size, size);
            glow(picture, box, color);
            line(List.of(caption), box, top, UiPalette.MUTED);
            picture(item, picture, 0);
            if (scale > 0) {
                centered(count, center(box), picture.bottom() + GAP, scale, UiPalette.TEXT);
            }
            lanes(box, picture.x(), picture.right(), picture.y() + size / 2, color);
        }

        private void cleared() {
            Rect listing = places.left();
            ShopArt.panel(g, listing, DANGER, UiPalette.RED);
            Column column = column(listing, question.name(), 1);
            glow(column.picture(), listing, UiPalette.RED);
            picture(item, column.picture(), 0);
            line(List.of("from the admin shop", "in the admin shop", "Admin shop"), listing, column.row(0), UiPalette.MUTED);
            Rect between = places.middle();
            CounterArt.arrow(g, new Rect(between.x() + GAP, between.y() + between.height() / 2 - TIP, between.width() - 2 * GAP, 2 * TIP),
                    UiPalette.RED, false);

            Rect all = places.right();
            Rect stock = new Rect(all.x(), all.y(), all.width(), all.height() / 2);
            ShopArt.panel(g, stock, UiPalette.RAISED, 0);
            int size = Math.min(48, size(stock.width() / 4, stock.height() - 2 * GAP));
            picture(barrel, new Rect(stock.x() + 2 * GAP, stock.y() + (stock.height() - size) / 2, size, size), 0);
            int left = stock.x() + size + 4 * GAP;
            int room = stock.right() - GAP - left;
            float scale = stock.height() < 80 ? 1 : Math.max(1, ShopArt.scaleFor(font, "Remaining stock", room, SMALL_NAME));
            int step = Math.round(GLYPH * scale) + 3;
            int y = stock.y() + (stock.height() - 2 * step - GLYPH) / 2;
            beside(List.of("Remaining stock", "Stock"), left, y, room, scale, UiPalette.TEXT);
            beside(List.of("is cleared"), left, y + step, room, scale, UiPalette.ORANGE);
            beside(List.of("You do not get it back", "It is gone"), left, y + 2 * step, room, 1, UiPalette.MUTED);

            int half = (all.bottom() - stock.bottom()) / 2;
            int mark = stock.x() + 2 * GAP + (size - Icon.MAIL.width()) / 2;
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
            pixels(CROSS, x + Icon.MAIL.width() + 1, middle, UiPalette.RED);
        }

        private void reason(List<String> what, List<String> why, int x, int top, int height, int room) {
            int y = top + (height - LINE - GLYPH) / 2;
            beside(what, x, y, room, 1, UiPalette.TEXT);
            beside(why, x, y + LINE, room, 1, UiPalette.MUTED);
        }

        private void payment() {
            Rect payer = places.left();
            ShopArt.panel(g, payer, UiPalette.RAISED, 0);
            Column column = column(payer, "You", 2);
            picture(head(), column.picture(), 0);
            line(List.of("Your coins"), payer, column.row(0), UiPalette.MUTED);
            balance(payer, column.row(1));
            price(places.middle());
            if (question.kind() == Kind.FEATURE && question.listing() != null) {
                stall(places.right(), question.listing());
            } else {
                newPlace(places.right());
            }
        }

        private void balance(Rect box, int y) {
            Purse purse = question.purse();
            int room = box.width() - 2 * GAP;
            int coin = Icon.COIN.width() + 3;
            int now = font.width(purse.now());
            int change = coin + now + 2 * GAP + TIP + font.width(purse.after());
            if (!purse.after().isEmpty() && change <= room) {
                int left = center(box) - change / 2;
                int arrow = ShopArt.chip(g, font, Icon.COIN, purse.now(), left, y, UiPalette.MUTED) + GAP;
                ShopArt.icon(g, Icon.RIGHT, arrow, y, 1, UiPalette.MUTED);
                ShopArt.text(g, font, purse.after(), arrow + TIP + GAP, y, 1, UiPalette.GOLD);
                return;
            }
            int color = purse.enough() ? UiPalette.GOLD : UiPalette.RED;
            if (coin + now <= room) {
                ShopArt.chip(g, font, Icon.COIN, purse.now(), center(box) - (coin + now) / 2, y, color);
            } else {
                centered(purse.now(), center(box), y, ShopArt.scaleFor(font, purse.now(), room, SQUEEZED), color);
            }
        }

        private void price(Rect box) {
            Money money = question.price();
            int room = box.width() - 2 * GAP;
            float scale = priceScale(money.amount(), room);
            int coin = coin(scale);
            int width = Icon.COIN.width() * coin + GAP + Math.round(font.width(money.amount()) * scale);
            int amount = Math.max(Icon.COIN.height() * coin, Math.round(GLYPH * scale));
            int unit = money.unit().isEmpty() ? 0 : GAP + GLYPH;
            boolean timed = !question.time().isEmpty();
            float[] timeScales = box.height() >= ROOMY ? LARGE_NAME : SQUEEZED;
            float timeScale = Math.max(0.5F, ShopArt.scaleFor(font, question.time(), room - 2 * SPRITE, timeScales));
            int clock = coin(timeScale);
            int timeHeight = timed ? 2 * GAP + CAPTION + Icon.CLOCK.height() * clock : 0;

            int y = box.y() + (box.height() - CAPTION - amount - unit - timeHeight) / 2;
            line(List.of("You pay"), box, y, UiPalette.MUTED);
            y += CAPTION;
            int left = center(box) - width / 2;
            glow(new Rect(left, y, width, amount), box, UiPalette.GOLD);
            ShopArt.icon(g, Icon.COIN, left, y + (amount - Icon.COIN.height() * coin) / 2, coin, UiPalette.GOLD);
            ShopArt.text(g, font, money.amount(), left + Icon.COIN.width() * coin + GAP, y + (amount - Math.round(GLYPH * scale)) / 2, scale,
                    UiPalette.GOLD);
            lanes(box, left, left + width, y + amount / 2, UiPalette.GOLD);
            y += amount;
            if (unit > 0) {
                line(List.of(money.unit()), box, y + GAP, UiPalette.GOLD);
                y += unit;
            }
            if (timed) {
                y += 2 * GAP;
                line(List.of("On top for"), box, y, UiPalette.MUTED);
                y += CAPTION;
                int timeWidth = Icon.CLOCK.width() * clock + GAP + Math.round(font.width(question.time()) * timeScale);
                int timeLeft = center(box) - timeWidth / 2;
                ShopArt.icon(g, Icon.CLOCK, timeLeft, y, clock, UiPalette.CYAN);
                ShopArt.text(g, font, question.time(), timeLeft + Icon.CLOCK.width() * clock + GAP, y, timeScale, UiPalette.TEXT);
            }
        }

        // The price is never cut off or left out, so a very long one becomes small.
        private float priceScale(String amount, int room) {
            for (float scale : places.scales()) {
                if (Icon.COIN.width() * coin(scale) + GAP + font.width(amount) * scale <= room) {
                    return scale;
                }
            }
            return Math.min(0.75F, (float) (room - Icon.COIN.width() - GAP) / Math.max(1, font.width(amount)));
        }

        private static int coin(float scale) {
            return Math.max(1, (int) scale);
        }

        private void stall(Rect box, ShopFacts listing) {
            boolean roomy = box.height() >= ROOMY;
            int awning = roomy ? 24 : 15;
            int text = roomy ? 52 : 3 * LINE + 2 * GAP;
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
            int tagWidth = ShopArt.chipWidth(font, Icon.STAR, featured) + 2 * GAP;
            if (tagWidth <= wall.width()) {
                Rect tag = new Rect(center(box) - tagWidth / 2, box.y() + (awning - 13) / 2, tagWidth, 13);
                ShopArt.panel(g, tag, UiPalette.BACKDROP, 0);
                ShopArt.chip(g, font, Icon.STAR, featured, tag.x() + GAP, tag.y() + 3, UiPalette.GOLD);
            }
            int size = size(wall.width() - 2 * GAP, wall.height());
            Rect picture = new Rect(center(box) - size / 2, wall.bottom() - size, size, size);
            glow(picture, wall, UiPalette.CYAN);
            picture(item, picture, 0);

            int room = box.width() - 2 * GAP;
            int y = wall.bottom() + shelf + GAP;
            float scale = roomy ? Math.max(1, ShopArt.scaleFor(font, question.name(), room, LARGE_NAME)) : 1;
            centered(clipped(question.name(), (int) (room / scale)), center(box), y, scale, UiPalette.TEXT);
            y += roomy ? 20 : LINE;
            terms(question.terms().subList(1, question.terms().size()), box, y, UiPalette.GOLD);
            y += roomy ? ROOMY_LINE : LINE;
            line(listing.stock() < 0 ? List.of("Unlimited") : listing.stock() == 0 ? List.of("Sold out")
                    : List.of(listing.stock() + " in stock", listing.stock() + " left", Long.toString(listing.stock())), box, y,
                    ShopArt.color(listing.level()));
        }

        private void newPlace(Rect box) {
            ShopArt.panel(g, box, UiPalette.RAISED, 0);
            Column column = column(box, "New place", 2);
            Rect picture = column.picture();
            if (picture.width() > 0) {
                glow(picture, box, UiPalette.GOLD);
                ShopArt.panel(g, picture, NEW_PLACE, 0);
                ShopArt.dashed(g, picture, UiPalette.GOLD);
                int scale = Math.max(1, picture.width() / SPRITE);
                ShopArt.icon(g, Icon.PLUS, center(picture) - Icon.PLUS.width() * scale / 2,
                        picture.y() + (picture.height() - Icon.PLUS.height() * scale) / 2, scale, UiPalette.GOLD);
            }
            line(List.of("in your shop"), box, column.row(0), UiPalette.MUTED);
            line(List.of("Room for 1 more listing", "1 more listing", "1 more"), box, column.row(1), UiPalette.GREEN);
        }

        private void order() {
            Rect wanted = places.left();
            Rect buyer = places.right();
            ShopArt.panel(g, wanted, UiPalette.RAISED, 0);
            ShopArt.panel(g, buyer, UiPalette.RAISED, 0);
            long got = question.total() - question.left();
            Column from = column(wanted, question.name(), 3);
            glow(from.picture(), wanted, UiPalette.CYAN);
            picture(item, from.picture(), 0);
            terms(question.terms(), wanted, from.row(0), UiPalette.GOLD);
            ShopArt.bar(g, new Rect(wanted.x() + 2 * GAP, from.row(1) + 1, wanted.width() - 4 * GAP, GAP + 1),
                    (double) got / question.total(), UiPalette.CYAN);
            line(List.of("Got " + got + " of " + question.total(), got + " of " + question.total(), got + "/" + question.total()),
                    wanted, from.row(2), UiPalette.MUTED);

            Column to = column(buyer, "You", 1);
            picture(head(), to.picture(), 0);
            line(List.of("Buyer"), buyer, to.row(0), UiPalette.MUTED);
            unused(places.middle());
        }

        private void unused(Rect box) {
            boolean roomy = box.height() >= ROOMY;
            int between = roomy ? 3 * GAP : GAP;
            int size = Math.min(48, size(box.width() / 3, (box.height() - 2 * CAPTION - between) / 2));
            int y = box.y() + (box.height() - 2 * CAPTION - 2 * size - between) / 2;
            line(List.of("No longer wanted", "Not wanted"), box, y, UiPalette.MUTED);
            y += CAPTION;
            String count = "x" + question.left();
            int room = box.width() - 2 * GAP;
            float scale = Math.max(0.5F, ShopArt.scaleFor(font, count, room - size - GAP, roomy ? LARGE_NAME : SMALL_NAME));
            int width = size + GAP + Math.round(font.width(count) * scale);
            Rect picture = new Rect(center(box) - Math.min(width, room) / 2, y, size, size);
            glow(picture, box, UiPalette.RED);
            picture(item, picture, FADED);
            struck(picture);
            ShopArt.text(g, font, count, picture.right() + GAP, y + (size - Math.round(GLYPH * scale)) / 2, scale, UiPalette.MUTED);

            y += size + between;
            line(List.of("Unused coins go back", "Unused coins back"), box, y, UiPalette.MUTED);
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
            int room = box.width() - 2 * GAP;
            float fits = ShopArt.scaleFor(font, name, room, roomy ? LARGE_NAME : SMALL_NAME);
            float scale = Math.max(1, fits);
            List<String> lines = fits > 0 ? List.of(name) : wrap(name, room);
            int lineHeight = Math.round(GLYPH * scale) + 2;
            int step = roomy ? ROOMY_LINE : LINE;
            int text = lines.size() * lineHeight + GAP + rows * step;
            int size = size(room, box.height() - text - 3 * GAP);
            int top = box.y() + (box.height() - size - GAP - text) / 2;
            int y = top + size + GAP;
            for (String line : lines) {
                centered(line, center(box), y, scale, UiPalette.TEXT);
                y += lineHeight;
            }
            return new Column(new Rect(center(box) - size / 2, top, size, size), y + GAP, step);
        }

        private void lanes(Rect box, int left, int right, int y, int color) {
            lane(box.x() + GAP, left - 2 * GAP, y, color);
            lane(right + 2 * GAP, box.right() - GAP, y, color);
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

        private void pixels(List<Rect> runs, int x, int y, int color) {
            together(g, () -> {
                for (Rect run : runs) {
                    g.fill(x + run.x(), y + run.y(), x + run.right(), y + run.bottom(), color);
                }
            });
        }

        private void line(List<String> longestFirst, Rect box, int y, int color) {
            centered(ShopArt.fitting(font, longestFirst, box.width() - 2 * GAP), center(box), y, 1, color);
        }

        // A price is never left out, so the shortest form becomes smaller when even that is too wide.
        private void terms(List<String> longestFirst, Rect box, int y, int color) {
            if (longestFirst.isEmpty()) {
                return;
            }
            int room = box.width() - 2 * GAP;
            String fits = ShopArt.fitting(font, longestFirst, room);
            String text = fits.isEmpty() ? longestFirst.getLast() : fits;
            float scale = ShopArt.scaleFor(font, text, room, SQUEEZED);
            centered(text, center(box), y, scale > 0 ? scale : (float) room / font.width(text), color);
        }

        private void beside(List<String> longestFirst, int x, int y, int room, float scale, int color) {
            String text = ShopArt.fitting(font, longestFirst, (int) (room / scale));
            if (!text.isEmpty()) {
                ShopArt.text(g, font, text, x, y, scale, color);
            }
        }

        private void centered(String text, int x, int y, float scale, int color) {
            if (!text.isEmpty() && scale > 0) {
                ShopArt.text(g, font, text, x - Math.round(font.width(text) * scale) / 2, y, scale, color);
            }
        }

        private String clipped(String text, int room) {
            if (font.width(text) <= room) {
                return text;
            }
            int head = room - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(text, head).stripTrailing() + ELLIPSIS;
        }

        private List<String> wrap(String text, int room) {
            List<String> lines = font.getSplitter().splitLines(text, Math.max(1, room), Style.EMPTY).stream().map(FormattedText::getString).toList();
            if (lines.size() <= MAX_LINES) {
                return lines;
            }
            return List.of(lines.getFirst(), clipped(String.join(" ", lines.subList(1, lines.size())), room));
        }
    }
}
