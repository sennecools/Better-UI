package com.senne.betterui;

import com.senne.betterui.DecisionView.Purse;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.State;
import com.senne.betterui.Ui.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** The last step of a purchase or sale: who gives what to whom, what changed and why it is not possible. */
final class ConfirmView implements MenuView {
    private static final int NONE = -1;
    private static final int ITEM = 13;
    private static final int NO = 15;
    private static final String CONFIRM = "Confirm";
    private static final String PROCESSING = "Processing...";
    private static final Pattern SHOP = Pattern.compile("(.*) \\((.*)\\)");

    private static final int GLYPH = 8;
    private static final int ICON = 16;

    private static final int LIST_WIDTH = 320;
    private static final int STRIP = ICON + Ui.NORMAL;
    private static final int MAX_LINES = 2;

    private static final int SCENE_FROM = 320;
    private static final int MIN_PANEL = 80;
    private static final int MAX_PANEL = 200;
    private static final int TALL = 150;
    private static final int ROOMY = 210;
    private static final int FULL_WIDTH = 647;
    private static final int SIDE = 170;
    private static final int COUNT_ROOM = 48;
    private static final int PAY_LIFT = 6;
    private static final int GLOW = 58;
    private static final float[] SCALES = {4, 3, 2, 1.5F, 1};

    private static final int DASH = 6;
    private static final int DASH_STEP = 9;
    private static final int DASH_HEIGHT = 4;
    private static final int ARROW = 14;
    private static final int MIN_LANE = 22;
    private static final int CHIP = 14;
    private static final int RULE = 5;
    private static final String TIP = "If the price changes, you are asked again";
    private static final int SHIELD_SPACE = 11;

    // A minor fact is left out first when a low window has no room for all of them.
    record Fact(String label, String value, int color, boolean minor) {
    }

    /** What the player agrees to. The last amount line is the server's; the item's own lore above it can look the same. */
    record Deal(String name, boolean buying, String count, String purchases, String total, String stock, boolean soldOut,
                List<String> notices, List<Fact> facts, String reason) {
        private static final Pattern AMOUNT = Pattern.compile("(Buying|Selling): (\\d+)(?: items?)?(?: \\((\\d+ purchases?)\\))?");
        private static final String UNAVAILABLE = "Unavailable: ";
        private static final String TOO_LARGE = "Total is too large";
        private static final String NO_TOTAL = "too large";
        private static final String ORDER_CHANGED = "Terms changed, ";
        private static final List<String> LISTING_FACTS = List.of("Per purchase: ", "Stock: ", "Sold out: ", "Buys at: ", "Shop: ", "Sold: ");

        @Nullable
        static Deal of(MenuEntry entry) {
            List<String> lines = entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
            int at = lines.size() - 1;
            while (at >= 0 && !AMOUNT.matcher(lines.get(at)).matches()) {
                at--;
            }
            if (at < 0) {
                return null;
            }
            List<String> terms = lines.subList(at + 1, lines.size());
            boolean order = terms.stream().anyMatch(line -> line.startsWith("Buyer: "));
            ShopTerms listing = order ? null : ShopTerms.of(entry.lore());
            int listed = listing == null ? at : lines.size() - listing.facts().size();
            if (!order && (listing == null || listed > at)) {
                return null;
            }
            List<String> notices = new ArrayList<>(lines.subList(listed, at).stream()
                    .filter(line -> LISTING_FACTS.stream().noneMatch(line::startsWith)).toList());
            // A buy order has no price line that marks where the item's own lore ends.
            if (order && at > 0 && lines.get(at - 1).startsWith(ORDER_CHANGED)) {
                notices.add(lines.get(at - 1));
            }
            return read(MenuPainter.clean(entry.name()), lines.get(at), terms, listing, notices);
        }

        @Nullable
        private static Deal read(String name, String amountLine, List<String> terms, @Nullable ShopTerms listing, List<String> notices) {
            Matcher amount = AMOUNT.matcher(amountLine);
            if (!amount.matches()) {
                return null;
            }
            boolean buying = amount.group(1).equals("Buying");
            String purchases = amount.group(3) == null ? "" : amount.group(3);
            String quantity = items(amount.group(2)) + (purchases.isEmpty() ? "" : " (" + purchases + ")");
            List<Fact> facts = new ArrayList<>();
            facts.add(new Fact(buying ? "You buy" : "You sell", quantity, UiPalette.TEXT, false));
            if (listing != null && terms.stream().noneMatch(line -> line.startsWith("Unit price: "))) {
                String per = listing.bundleSize() == 1 ? " each" : " for " + items(Long.toString(listing.bundleSize()));
                facts.add(new Fact("Price", listing.price() + per, UiPalette.GOLD, true));
            }
            String total = "";
            String reason = "";
            for (String line : terms) {
                int split = line.indexOf(": ");
                if (line.startsWith(UNAVAILABLE)) {
                    reason = sentence(line.substring(split + 2));
                } else if (line.equals(TOO_LARGE)) {
                    reason = line;
                    total = line;
                } else if (split < 0) {
                    notices.add(line);
                } else {
                    String label = line.substring(0, split);
                    String value = line.substring(split + 2);
                    if (label.equals("Total") || label.equals("You receive")) {
                        total = value;
                    }
                    facts.add(fact(label, value, buying));
                }
            }
            if (total.equals(NO_TOTAL) && reason.isEmpty()) {
                reason = TOO_LARGE;
            }
            if (listing != null && !listing.fact("Shop: ").isEmpty()) {
                facts.add(new Fact("Shop", listing.fact("Shop: "), UiPalette.TEXT, true));
            }
            return total.isEmpty() ? null : new Deal(name, buying, amount.group(2), purchases, total, listing == null ? "" : listing.stock(),
                    listing != null && listing.soldOut(), List.copyOf(notices), List.copyOf(facts), reason);
        }

        /** Empty when the server did not send it. */
        String value(String label) {
            return facts.stream().filter(fact -> fact.label().equals(label)).findFirst().map(Fact::value).orElse("");
        }

        boolean payable() {
            return !total.equals(NO_TOTAL) && !total.equals(TOO_LARGE);
        }

        private static Fact fact(String label, String value, boolean buying) {
            return switch (label) {
                case "Total", "You receive" -> new Fact(buying ? "You pay" : "You get", value,
                        value.equals(NO_TOTAL) ? UiPalette.RED : UiPalette.GOLD, false);
                case "Unit price" -> new Fact("Price", value.endsWith(" per item") ? value : value + " each", UiPalette.GOLD, true);
                case "Balance" -> new Fact(label, value, UiPalette.GOLD, false);
                case "Budget left" -> new Fact("Shop budget", value, UiPalette.GOLD, true);
                case "Tax" -> new Fact(label, value, UiPalette.GOLD, true);
                default -> new Fact(label, value, UiPalette.TEXT, true);
            };
        }

        private static String items(String amount) {
            return amount + (amount.equals("1") ? " item" : " items");
        }

        private static String sentence(String value) {
            return value.isEmpty() ? value : value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
        }
    }

    private enum Kind {
        NOTE(Ui.LINE), AMOUNT(Ui.LINE), COINS(Ui.LINE), PAIR(Ui.LINE), LINE_BETWEEN(RULE), PRICE(CHIP + 2);

        private final int height;

        Kind(int height) {
            this.height = height;
        }
    }

    // The texts go from long to short; the value stands on the right of a pair. Only a note may be cut off.
    private record Row(Kind kind, List<String> texts, String value, String unit, int color, boolean minor) {
        Row(Kind kind, List<String> texts, String value, int color, boolean minor) {
            this(kind, texts, value, "", color, minor);
        }
    }

    /** One of the two who trade; a shop shows a barrel and a player shows a head. */
    private record Side(Who who, String name, List<Row> rows) {
        private enum Who {
            YOU, SHOP, BUYER
        }
    }

    private record Note(String text, int color) {
    }

    private record Panel(Side side, Rect area, int padding, float picture, Type name, List<Row> rows) {
    }

    // Everything that does not depend on the font.
    private record Scene(Rect title, Panel left, Panel right, Rect centre, Rect item, int giveY, int payLabelY, int payTop, int payHeight,
                         Rect notes) {
    }

    private final ItemStack barrel = new ItemStack(Items.BARREL);
    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);
    @Nullable
    private Deal deal;
    private String title = "";
    private Money total = new Money("", "");
    private Purse purse = Purse.of("", "");
    // Nobody pays a price that the window has no room for; only drawing knows the font.
    private boolean priced = true;
    private List<Note> notes = List.of();
    private List<String> confirmLabels = List.of();
    private List<MenuEntry> actions = List.of();
    private Rect panel = new Rect(0, 0, 0, 0);
    // Null in a window that only has room for a list.
    @Nullable
    private Scene scene;

    /** Whether slot 13 holds an amount and a total; "Shop not found" keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return deal(entries) != null;
    }

    @Nullable
    private static Deal deal(List<MenuEntry> entries) {
        return entries.stream().filter(entry -> entry.slot() == ITEM).findFirst().map(Deal::of).orElse(null);
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        deal = deal(entries);
        actions = deal == null ? List.of() : entries.stream().filter(entry -> entry.role() == MenuKind.Role.CONTROL).toList();
        scene = null;
        priced = true;
        List<Cell> cells = new ArrayList<>();
        if (deal != null) {
            read();
            PageFrame frame = PageFrame.of(area);
            PageFrame.Answers answers = frame.answers();
            Rect above = new Rect(area.x(), area.y(), area.width(), answers.note().bottom() - area.y());
            scene = area.width() < SCENE_FROM ? null : scene(above);
            int width = scene == null ? Math.min(area.width(), LIST_WIDTH) : area.width();
            panel = new Rect(area.x() + (area.width() - width) / 2, above.y(), width, above.height());
            cells.add(cell(ITEM, scene == null ? new Rect(panel.x(), panel.y(), panel.width(), STRIP) : scene.item()));
            actions.forEach(action -> cells.add(cell(action.slot(), action.slot() == NO ? answers.no() : answers.yes())));
        }
        layout = new MenuLayout(cells, 0, 1, null);
        return layout;
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        return !shift && actions.stream().anyMatch(action -> action.slot() == slot && enabled(action)) ? slot : NONE;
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
        MenuEntry action = actions.stream().filter(entry -> entry.slot() == id).findFirst().orElse(null);
        if (action == null || !MenuPainter.clean(action.name()).equals(CONFIRM)) {
            return List.of();
        }
        if (enabled(action)) {
            return List.of(confirmLabels.getFirst(), title);
        }
        return List.of(CONFIRM, deal.reason().isEmpty() ? DecisionView.HIDDEN : deal.reason());
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (deal != null) {
            new Painter(g, UiFonts.select(font), stacks, pointed).draw();
        }
    }

    private boolean enabled(MenuEntry action) {
        String name = MenuPainter.clean(action.name());
        return !name.equals(PROCESSING) && (!name.equals(CONFIRM) || deal.reason().isEmpty() && priced);
    }

    private void read() {
        title = (deal.buying() ? "Buy " : "Sell ") + deal.count() + "x " + deal.name() + "?";
        total = deal.payable() ? Money.of(deal.total()) : new Money("Too large", "");
        purse = Purse.of(deal.value("Balance"), deal.total(), deal.buying());
        String verb = deal.buying() ? CONFIRM : "Sell";
        confirmLabels = deal.payable() ? List.of(verb + " for " + deal.total(), verb + " for " + total.amount(), verb) : List.of(verb);

        List<Note> read = new ArrayList<>();
        Stream.concat(deal.notices().stream(), Stream.of(deal.reason())).filter(text -> !text.isEmpty())
                .forEach(text -> read.add(new Note(text, UiPalette.RED)));
        boolean settled = read.isEmpty();
        deal.facts().stream().filter(fact -> !pictured(fact.label()))
                .forEach(fact -> read.add(new Note(fact.label() + ": " + fact.value(), UiPalette.MUTED)));
        if (deal.buying() && settled) {
            read.add(new Note(TIP, UiPalette.TEXT));
        }
        notes = List.copyOf(read);
    }

    // The other facts of a server have no place in the picture and become notes.
    private boolean pictured(String label) {
        return switch (label) {
            case "You buy", "You sell", "You pay", "You get", "Price", "Balance", "Shop", "Buyer", "Shop budget" -> true;
            case "Tax" -> !deal.buying();
            default -> false;
        };
    }

    // Null when the notes leave the panels too low.
    @Nullable
    private Scene scene(Rect area) {
        boolean roomy = area.height() >= ROOMY;
        Rect heading = new Rect(area.x(), area.y(), area.width(), (roomy ? Type.HERO : Type.TITLE).height());
        int top = heading.bottom() + (roomy ? Ui.WIDE : Ui.SMALL + 2);
        int noteRoom = notes.isEmpty() ? 0 : notes.size() * Ui.LINE + Ui.SMALL;
        int room = area.bottom() - top - noteRoom;
        if (room < MIN_PANEL) {
            return null;
        }
        int height = Math.min(room, MAX_PANEL);
        top += (room - height) / 2;
        int width = Math.min(SIDE, area.width() * SIDE / FULL_WIDTH);
        Panel left = panel(deal.buying() ? otherSide() : yourSide(), new Rect(area.x(), top, width, height));
        Panel right = panel(deal.buying() ? yourSide() : otherSide(), new Rect(area.right() - width, top, width, height));
        Rect centre = new Rect(area.x() + width + Ui.SMALL, top, area.width() - 2 * (width + Ui.SMALL), height);
        int noteTop = top + height + Ui.SMALL;
        Rect noteArea = new Rect(area.x(), noteTop, area.width(), area.bottom() - noteTop);

        int purchases = deal.purchases().isEmpty() ? 0 : Ui.LINE;
        int payHeight = GLYPH * (height >= TALL ? 3 : 2);
        int fixed = Ui.LINE + purchases + Ui.SMALL + Ui.LINE + payHeight + 2 + GLYPH;
        int size = Math.round(ICON * largest(height - fixed));
        int spare = Math.max(0, height - fixed - size);
        int giveY = top + spare / 4;
        int block = size + Math.max(size, COUNT_ROOM);
        Rect item = new Rect(centre.x() + (centre.width() - block) / 2, giveY + Ui.LINE, block, size);
        int between = Ui.SMALL + spare / 2;
        int payY = item.bottom() + purchases + between;
        return new Scene(heading, left, right, centre, item, giveY, payY - Math.min(PAY_LIFT, between / 2), payY + Ui.LINE, payHeight, noteArea);
    }

    private static float largest(int room) {
        for (float scale : SCALES) {
            if (ICON * scale <= room) {
                return scale;
            }
        }
        return 1;
    }

    private static Panel panel(Side side, Rect area) {
        boolean tall = area.height() >= TALL;
        int padding = tall ? Ui.NORMAL : Ui.SMALL;
        Type name = tall ? Type.TITLE : Type.HEADING;
        int room = area.height() - 2 * padding - name.height() - Ui.NORMAL;
        List<Row> rows = new ArrayList<>(side.rows());
        for (int i = rows.size() - 1; i >= 0 && height(rows) + ICON > room; i--) {
            if (rows.get(i).minor()) {
                rows.remove(i);
            }
        }
        return new Panel(side, area, padding, largest(room - height(rows)), name, List.copyOf(rows));
    }

    private static int height(List<Row> rows) {
        return rows.stream().mapToInt(row -> row.kind().height).sum();
    }

    private Side yourSide() {
        List<Row> rows = new ArrayList<>();
        String tax = deal.value("Tax");
        if (!deal.buying() && !tax.isEmpty()) {
            String each = deal.value("Price").replaceFirst(" (each|per item)$", "");
            if (!each.isEmpty()) {
                List<String> gross = List.of(deal.count() + " x " + each, deal.count() + " x " + Money.of(each).amount());
                rows.add(new Row(Kind.PAIR, gross, "", UiPalette.MUTED, true));
            }
            Money taxed = Money.of(tax);
            String taken = taxed.amount();
            boolean free = taken.chars().noneMatch(digit -> digit >= '1' && digit <= '9');
            rows.add(new Row(Kind.PAIR, List.of("Tax"), free ? taken : "-" + taken, taxed.unit(), free ? UiPalette.MUTED : UiPalette.ORANGE, false));
            rows.add(new Row(Kind.LINE_BETWEEN, List.of(), "", UiPalette.BORDER, true));
            rows.add(new Row(Kind.PAIR, List.of("You receive", "You get"), total.amount(), total.unit(),
                    deal.payable() ? UiPalette.GOLD : UiPalette.RED, true));
        }
        String balance = deal.value("Balance");
        if (!balance.isEmpty()) {
            rows.add(new Row(Kind.NOTE, List.of("Your coins", "Coins"), "", UiPalette.MUTED, false));
            rows.add(new Row(Kind.COINS, List.of(), "", UiPalette.GOLD, false));
        }
        return new Side(Side.Who.YOU, "You", rows);
    }

    private Side otherSide() {
        List<Row> rows = new ArrayList<>();
        Side.Who who = Side.Who.SHOP;
        String name = deal.value("Shop");
        String buyer = deal.value("Buyer");
        Matcher owned = SHOP.matcher(name);
        if (!buyer.isEmpty()) {
            who = Side.Who.BUYER;
            name = buyer;
            rows.add(new Row(Kind.NOTE, List.of("Buyer"), "", UiPalette.MUTED, true));
        } else if (owned.matches()) {
            name = owned.group(1);
            rows.add(new Row(Kind.NOTE, List.of("by " + owned.group(2)), "", UiPalette.MUTED, true));
        }
        if (deal.buying() && !deal.stock().isEmpty()) {
            String stock = deal.stock().equals("Unlimited") ? "Unlimited stock" : deal.stock() + " in stock";
            rows.add(new Row(Kind.AMOUNT, List.of(stock), "", deal.soldOut() ? UiPalette.RED : UiPalette.GREEN, true));
        }
        String budget = deal.value("Shop budget");
        if (!budget.isEmpty()) {
            rows.add(new Row(Kind.AMOUNT, List.of("Budget " + budget, "Budget " + Money.of(budget).amount()), "", UiPalette.MUTED, true));
        }
        String price = deal.value("Price");
        if (!price.isEmpty()) {
            rows.add(new Row(Kind.PRICE, prices(price), "", UiPalette.GOLD, true));
        }
        return new Side(who, name.isEmpty() ? "Shop" : name, rows);
    }

    // "20 coins for 16 items" can also be read as "20 for 16".
    private static List<String> prices(String price) {
        Money money = Money.of(price);
        int bundle = price.lastIndexOf(" for ");
        if (bundle < 0) {
            return money.unit().isEmpty() ? List.of(price) : List.of(price, money.amount() + " each");
        }
        String size = price.substring(bundle).replace(" items", "");
        String cost = price.substring(0, bundle);
        return List.of(price, cost + size, (money.unit().isEmpty() ? cost : money.amount()) + size);
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final IntFunction<ItemStack> stacks;
        private final int pointed;
        private final int left = panel.x() + Ui.SMALL;
        private final int room = panel.width() - Ui.NORMAL;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
        }

        void draw() {
            if (scene == null) {
                list();
            } else {
                scene(scene);
            }
            for (Cell cell : layout.cells()) {
                actions.stream().filter(action -> action.slot() == cell.slot()).findFirst().ifPresent(action -> action(action, cell));
            }
        }

        private void scene(Scene shown) {
            Rect centre = shown.centre();
            Rect item = shown.item();
            int middle = centre.x() + centre.width() / 2;
            int itemY = item.y() + item.height() / 2;
            int payTop = shown.payTop();
            int payY = payTop + shown.payHeight() / 2;
            glow(middle, itemY, UiPalette.CYAN);
            glow(middle, payY, deal.payable() ? UiPalette.GOLD : UiPalette.RED);
            try (Motion.Scope in = Motion.enter(g, shown.left().area(), 0)) {
                panel(shown.left());
            }
            try (Motion.Scope in = Motion.enter(g, shown.right().area(), 2)) {
                panel(shown.right());
            }

            Type heading = shown.title().height() == Type.HERO.height() ? Type.HERO : Type.TITLE;
            Ui.text(g, font, title, shown.title(), heading, Align.CENTER, UiPalette.TEXT);
            try (Motion.Scope in = Motion.enter(g, centre, 1)) {
                between(shown, middle, itemY, payTop, payY);
            }
            notes(shown.notes());
        }

        private void between(Scene shown, int middle, int itemY, int payTop, int payY) {
            Rect centre = shown.centre();
            Rect item = shown.item();
            centered(deal.buying() ? "You get" : "You sell", centre, shown.giveY(), UiPalette.MUTED);
            ShopArt.item(g, font, stacks.apply(ITEM), item.x(), item.y(), (float) item.height() / ICON, 0, 0);
            count(new Rect(item.x() + item.height() + 2, item.y(), item.width() - item.height() - 2, item.height()));
            centered(deal.purchases(), centre, item.bottom() + 2, UiPalette.MUTED);
            lane(centre.x() + Ui.SMALL, item.x() - Ui.SMALL, itemY, UiPalette.CYAN, false);
            lane(item.right() + Ui.SMALL, centre.right() - Ui.SMALL, itemY, UiPalette.CYAN, false);

            centered(deal.buying() ? "You pay" : "You receive", centre, shown.payLabelY(), UiPalette.MUTED);
            int half = total(centre, payTop, shown.payHeight());
            int from = centre.x() + Ui.SMALL;
            int to = middle - half - Ui.SMALL;
            // In an odd width the right side is one pixel wider, so the left side decides for both arrows.
            if (to - from >= MIN_LANE) {
                lane(from, to, payY, UiPalette.GOLD, true);
                lane(middle + half + Ui.SMALL, centre.right() - Ui.SMALL, payY, UiPalette.GOLD, true);
            }
        }

        private void glow(int x, int y, int color) {
            Rect area = scene.centre();
            int radius = Math.min(Math.min(GLOW, area.width() / 2), Math.min(y - scene.title().y(), panel.bottom() - y));
            if (radius > 0) {
                ShopArt.glow(g, x, y, radius, color);
            }
        }

        private void count(Rect area) {
            String value = "x" + deal.count();
            float scale = (area.height() >= 3 * ICON ? Type.HERO : Type.TITLE).in(font, value, area.width());
            if (scale > 0) {
                ShopArt.text(g, font, value, area.x(), area.bottom() - (int) Math.ceil(GLYPH * scale), scale, UiPalette.TEXT);
            }
        }

        // Returns half the width it took, for the arrows on both sides. The currency goes below the number when they would lose their room.
        private int total(Rect centre, int top, int height) {
            int middle = centre.x() + centre.width() / 2;
            int width = centre.width();
            int most = height / GLYPH;
            int free = 2 * (width / 2 - MIN_LANE - Ui.NORMAL);
            boolean coin = deal.payable();
            float scale = 0;
            for (int space : new int[]{free, width}) {
                for (float size = most; size >= 1 && scale == 0; size = size == 2 ? 1.5F : size == 1.5F ? 1 : size - 1) {
                    scale = coinWidth(coin, size) + font.width(total.amount()) * size <= space ? size : 0;
                }
            }
            String full = coin ? Ui.units(Icon.COIN, deal.total()) : total.amount();
            boolean named = scale > 0 && coinWidth(coin, scale) + font.width(full) * scale <= free;
            String amount = named ? full : total.amount();
            if (!named) {
                centered(total.unit(), centre, top + height + 2, UiPalette.GOLD);
            }
            if (scale == 0) {
                coin = false;
                scale = Type.BODY.in(font, total.amount(), width);
                priced = scale > 0;
                if (!priced) {
                    return width / 2;
                }
            }
            int taken = (int) Math.ceil(coinWidth(coin, scale) + font.width(amount) * scale);
            int from = middle - taken / 2;
            if (coin) {
                ShopArt.icon(g, Icon.COIN, from, top + (height - Icon.COIN.height() * (int) scale) / 2, (int) scale, UiPalette.GOLD);
            }
            ShopArt.text(g, font, amount, from + coinWidth(coin, scale), top + (int) ((height - GLYPH * scale) / 2), scale,
                    deal.payable() ? UiPalette.GOLD : UiPalette.RED);
            return (taken + 1) / 2;
        }

        private static int coinWidth(boolean coin, float scale) {
            return coin ? (Icon.COIN.width() + 3) * (int) scale : 0;
        }

        // On its own every dash is a draw call.
        @SuppressWarnings("deprecation")
        private void lane(int from, int to, int y, int color, boolean back) {
            if (to - from < MIN_LANE) {
                return;
            }
            int start = back ? from + ARROW + 2 : from;
            int end = back ? to : to - ARROW - 2;
            g.drawManaged(() -> {
                for (int x = start; x + DASH <= end; x += DASH_STEP) {
                    g.fill(x, y - DASH_HEIGHT / 2, x + DASH, y + DASH_HEIGHT / 2, color);
                }
            });
            CounterArt.arrow(g, new Rect(back ? from : to - ARROW, y - ARROW / 2, ARROW, ARROW), color, back);
        }

        private void panel(Panel shown) {
            Rect area = shown.area();
            Ui.card(g, area, State.PLAIN, false);
            int width = area.width() - 2 * shown.padding();
            int middle = area.x() + area.width() / 2;
            int size = Math.round(ICON * shown.picture());
            int nameHeight = shown.name().height();
            int used = size + Ui.SMALL + nameHeight + Ui.SMALL + height(shown.rows());
            int y = area.y() + shown.padding() + Math.max(0, area.height() - 2 * shown.padding() - used) / 2;
            Rect picture = new Rect(middle - size / 2, y, size, size);
            switch (shown.side().who()) {
                case SHOP -> ShopArt.item(g, font, barrel, picture.x(), y, shown.picture(), 0, 0);
                case BUYER -> DecisionView.cube(g, font, shown.side().name(), picture, shown == scene.left());
                case YOU -> DecisionView.cube(g, font, "", picture, shown == scene.left());
            }
            y += size + Ui.SMALL;
            Rect name = new Rect(area.x() + shown.padding(), y, width, nameHeight);
            Ui.text(g, font, shown.side().name(), name, shown.name(), Align.CENTER, UiPalette.TEXT);
            y += nameHeight + Ui.SMALL;
            int units = units(shown.rows(), width);
            for (Row row : shown.rows()) {
                row(row, units, new Rect(area.x() + shown.padding(), y, width, row.kind().height));
                y += row.kind().height;
            }
        }

        // The room for the currencies behind the numbers of a sum: on every line or on none, so the digits stay below each other.
        private int units(List<Row> rows, int width) {
            List<Row> sum = rows.stream().filter(row -> !row.value().isEmpty()).toList();
            if (sum.stream().anyMatch(row -> row.unit().isEmpty())) {
                return 0;
            }
            int widest = sum.stream().mapToInt(row -> font.width(" " + row.unit())).max().orElse(0);
            boolean fits = sum.stream().allMatch(row ->
                    font.width(row.texts().getLast()) + Ui.SMALL + font.width(row.value()) + widest <= width);
            return fits ? widest : 0;
        }

        private void row(Row row, int units, Rect area) {
            switch (row.kind()) {
                case NOTE -> {
                    String text = Ui.fitting(font, row.texts(), area.width());
                    centered(text.isEmpty() ? row.texts().getLast() : text, area, area.y(), row.color());
                }
                case AMOUNT -> Ui.number(g, font, row.texts(), area, Type.BODY, Align.CENTER, row.color());
                case COINS -> DecisionView.purse(g, font, purse, deal.value("Balance"), deal.total(), area);
                case PAIR -> pair(row, units, area);
                case LINE_BETWEEN -> g.fill(area.x(), area.y(), area.right(), area.y() + 1, row.color());
                case PRICE -> {
                    Rect chip = new Rect(area.x(), area.y(), area.width(), CHIP);
                    ShopArt.panel(g, chip, UiPalette.BACKDROP, 0);
                    DecisionView.coins(g, font, row.texts(), new Rect(chip.x() + 2, chip.y(), chip.width() - 4, CHIP), Type.BODY, row.color());
                }
            }
        }

        private void pair(Row row, int units, Rect area) {
            if (row.value().isEmpty()) {
                Ui.number(g, font, row.texts(), area, Type.BODY, Align.LEFT, row.color());
                return;
            }
            Rect numbers = new Rect(area.x(), area.y(), area.width() - units, area.height());
            String label = Ui.fitting(font, row.texts(), numbers.width() - font.width(row.value()) - Ui.SMALL);
            ShopArt.text(g, font, label.isEmpty() ? row.texts().getLast() : label, area.x(), area.y(), 1, UiPalette.MUTED);
            if (!label.isEmpty()) {
                Ui.number(g, font, List.of(row.value()), numbers, Type.BODY, Align.RIGHT, row.color());
                if (units > 0) {
                    Rect unit = new Rect(numbers.right() + font.width(" "), area.y(), units - font.width(" "), area.height());
                    Ui.text(g, font, row.unit(), unit, Type.BODY, Align.LEFT, row.color());
                }
            }
        }

        // The last line stands right above the answers, as on every question.
        private void notes(Rect area) {
            int spare = (area.height() + Ui.LINE - GLYPH) / Ui.LINE - notes.size();
            List<Note> lines = new ArrayList<>();
            for (Note note : notes) {
                List<String> parts = Ui.wrap(font, note.text(), area.width() - 2 * SHIELD_SPACE, Math.clamp(spare + 1, 1, MAX_LINES));
                parts.forEach(part -> lines.add(new Note(part, note.color())));
                spare -= parts.size() - 1;
            }
            int y = area.bottom() - lines.size() * Ui.LINE + Ui.LINE - GLYPH;
            for (Note line : lines) {
                centered(line.text(), area, y, line.color());
                if (line.text().equals(TIP)) {
                    DecisionView.shield(g, area.x() + (area.width() - font.width(TIP)) / 2 - SHIELD_SPACE, y);
                }
                y += Ui.LINE;
            }
        }

        private void list() {
            try (Motion.Scope in = Motion.enter(g, panel, 0)) {
                facts();
            }
        }

        private void facts() {
            Ui.card(g, panel, State.PLAIN, false);
            ShopArt.item(g, font, stacks.apply(ITEM), panel.x() + Ui.SMALL, panel.y() + Ui.SMALL, 1, 0, 0);
            int nameLeft = panel.x() + ICON + Ui.NORMAL;
            Rect name = new Rect(nameLeft, panel.y() + Ui.SMALL, panel.right() - Ui.SMALL - nameLeft, ICON);
            Ui.text(g, font, title, name, Type.BODY, Align.LEFT, UiPalette.TEXT);
            int y = warnings(deal.notices(), panel.y() + STRIP);
            int reason = deal.reason().isEmpty() ? 0 : Ui.wrap(font, deal.reason(), room, MAX_LINES).size();
            int lines = Math.max(0, panel.bottom() - Ui.SMALL - y - reason * Ui.LINE + Ui.LINE - GLYPH) / Ui.LINE;
            priced = false;
            for (Fact fact : fitting(lines)) {
                // An amount gives up its label before it is cut off.
                if (font.width(fact.label()) + Ui.SMALL + font.width(fact.value()) <= room) {
                    ShopArt.text(g, font, fact.label(), left, y, 1, UiPalette.MUTED);
                }
                Rect row = new Rect(left, y, room, GLYPH);
                if (fact.label().equals(deal.buying() ? "You pay" : "You get")) {
                    priced = Ui.number(g, font, List.of(fact.value(), total.amount()), row, Type.BODY, Align.RIGHT, fact.color());
                } else if (fact.color() == UiPalette.GOLD) {
                    Ui.number(g, font, List.of(fact.value()), row, Type.BODY, Align.RIGHT, fact.color());
                } else {
                    Ui.text(g, font, fact.value(), row, Type.BODY, Align.RIGHT, fact.color());
                }
                y += Ui.LINE;
            }
            warnings(deal.reason().isEmpty() ? List.of() : List.of(deal.reason()), y);
        }

        // Returns where the next line can start.
        private int warnings(List<String> warnings, int top) {
            int y = top;
            for (String warning : warnings) {
                for (String line : Ui.wrap(font, warning, room, MAX_LINES)) {
                    centered(line, new Rect(left, y, room, GLYPH), y, UiPalette.RED);
                    y += Ui.LINE;
                }
            }
            return y;
        }

        private List<Fact> fitting(int lines) {
            List<Fact> shown = new ArrayList<>(deal.facts());
            for (int i = shown.size() - 1; i >= 0 && shown.size() > lines; i--) {
                if (shown.get(i).minor()) {
                    shown.remove(i);
                }
            }
            return shown.subList(0, Math.min(shown.size(), lines));
        }

        private void action(MenuEntry action, Cell cell) {
            String name = MenuPainter.clean(action.name());
            boolean enabled = enabled(action);
            boolean primary = enabled && name.equals(CONFIRM);
            Ui.button(g, font, new Rect(cell.x(), cell.y(), cell.width(), cell.height()), null, primary ? confirmLabels : List.of(name),
                    primary ? Look.PRIMARY : enabled ? Look.QUIET : Look.OFF, enabled && cell.slot() == pointed);
        }

        private void centered(String value, Rect box, int y, int color) {
            Ui.text(g, font, value, new Rect(box.x(), y, box.width(), GLYPH), Type.BODY, Align.CENTER, color);
        }
    }
}
