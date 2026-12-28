package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** The last step of a purchase or sale: who gives what to whom, what changed and why it is not possible. */
final class ConfirmView implements MenuView {
    private static final int NONE = -1;
    private static final int ITEM = 13;
    private static final String CONFIRM = "Confirm";
    private static final String PROCESSING = "Processing...";
    private static final Pattern SHOP = Pattern.compile("(.*) \\((.*)\\)");

    private static final int GAP = 4;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final String ELLIPSIS = "...";

    private static final int LIST_WIDTH = 320;
    private static final int STRIP = ICON + 2 * GAP;
    private static final int MAX_LINES = 2;

    private static final int SCENE_FROM = 320;
    private static final int MIN_PANEL = 80;
    private static final int MAX_PANEL = 200;
    private static final int TALL = 150;
    private static final int ROOMY = 240;
    private static final int WIDE = 420;
    private static final int FULL_WIDTH = 647;
    private static final int SIDE = 170;
    private static final int COUNT_ROOM = 48;
    private static final int PAY_LIFT = 6;
    private static final int GLOW = 58;
    private static final float[] SCALES = {4, 3, 2, 1.5F, 1};

    // Up to this height the buttons stay below every amount of the listing, so a double click there cannot land on Confirm.
    private static final int WIDE_BUTTON = 26;
    private static final int BUTTON = 20;
    private static final int BUTTONS_WIDTH = 407;
    private static final int CONFIRM_SHARE = 63;
    private static final List<String> NO_LABEL = List.of("");

    private static final int DASH = 6;
    private static final int DASH_STEP = 9;
    private static final int DASH_HEIGHT = 4;
    private static final int ARROW = 14;
    private static final int MIN_LANE = 22;
    private static final int CHIP = 14;
    private static final int RULE = 5;
    private static final String TIP = "If the price changes, you are asked again";
    // Each part is x, y, width and height.
    private static final int[][] SHIELD = {{0, 0, 7, 1}, {0, 1, 1, 4}, {6, 1, 1, 4}, {1, 5, 1, 1}, {5, 5, 1, 1},
            {2, 6, 1, 1}, {4, 6, 1, 1}, {3, 7, 1, 1}};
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
        NOTE(LINE), AMOUNT(LINE), COINS(LINE), PAIR(LINE), LINE_BETWEEN(RULE), PRICE(CHIP + 2);

        private final int height;

        Kind(int height) {
            this.height = height;
        }
    }

    // The texts go from long to short; the value stands on the right of a pair. Only a note may be cut off.
    private record Row(Kind kind, List<String> texts, String value, int color, boolean minor) {
    }

    /** One of the two who trade; a shop shows a barrel and a player shows a head. */
    private record Side(Who who, String name, List<Row> rows) {
        private enum Who {
            YOU, SHOP, BUYER
        }
    }

    private record Note(String text, int color) {
    }

    private record Panel(Side side, Rect area, int padding, float picture, float nameScale, List<Row> rows) {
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
        List<Cell> cells = new ArrayList<>();
        if (deal != null) {
            read();
            int buttonHeight = area.width() < SCENE_FROM ? FlatButton.HEIGHT
                    : area.width() >= WIDE && area.height() >= ROOMY ? WIDE_BUTTON : BUTTON;
            int buttonTop = area.bottom() - buttonHeight;
            scene = area.width() < SCENE_FROM ? null : scene(new Rect(area.x(), area.y(), area.width(), buttonTop - GAP - area.y()));
            int width = Math.min(area.width(), scene == null ? LIST_WIDTH : BUTTONS_WIDTH);
            int left = area.x() + (area.width() - width) / 2;
            panel = new Rect(left, area.y(), width, buttonTop - GAP - area.y());
            cells.add(cell(ITEM, scene == null ? new Rect(panel.x(), panel.y(), panel.width(), STRIP) : scene.item()));
            placeActions(cells, new Rect(left, buttonTop, width, buttonHeight));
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
        return enabled(action) ? List.of(confirmLabels.getFirst(), title) : List.of(CONFIRM, deal.reason());
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (deal != null) {
            new Painter(g, UiFonts.select(font), stacks, pointed).draw();
        }
    }

    private boolean enabled(MenuEntry action) {
        String name = MenuPainter.clean(action.name());
        return !name.equals(PROCESSING) && (!name.equals(CONFIRM) || deal.reason().isEmpty());
    }

    private void read() {
        title = (deal.buying() ? "Buy " : "Sell ") + deal.count() + "x " + deal.name() + "?";
        total = deal.payable() ? Money.of(deal.total()) : new Money("Too large", "");
        String verb = deal.buying() ? CONFIRM : "Sell";
        confirmLabels = deal.payable() ? List.of(verb + " for " + deal.total(), verb + " for " + total.amount(), verb) : List.of(verb);

        List<Note> read = new ArrayList<>();
        Stream.concat(deal.notices().stream(), Stream.of(deal.reason())).filter(text -> !text.isEmpty())
                .forEach(text -> read.add(new Note(text, UiPalette.RED)));
        boolean settled = read.isEmpty();
        deal.facts().stream().filter(fact -> !pictured(fact.label()))
                .forEach(fact -> read.add(new Note(fact.label() + ": " + fact.value(), UiPalette.MUTED)));
        if (deal.buying() && settled) {
            read.add(new Note(TIP, UiPalette.MUTED));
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

    private void placeActions(List<Cell> cells, Rect row) {
        int left = row.x();
        for (int i = 0; i < actions.size(); i++) {
            int right = actions.size() == 2 && i == 0 ? row.x() + row.width() * CONFIRM_SHARE / 100
                    : row.x() + (i + 1) * (row.width() + GAP) / actions.size() - GAP;
            cells.add(cell(actions.get(i).slot(), new Rect(left, row.y(), right - left, row.height())));
            left = right + GAP;
        }
    }

    // Null when the notes leave the panels too low.
    @Nullable
    private Scene scene(Rect area) {
        boolean roomy = area.height() + WIDE_BUTTON + GAP >= ROOMY;
        Rect heading = new Rect(area.x(), area.y(), area.width(), roomy ? 3 * GLYPH : 2 * GLYPH);
        int top = heading.bottom() + (roomy ? 3 * GAP : GAP + 2);
        int noteRoom = notes.isEmpty() ? 0 : notes.size() * LINE + GAP;
        int room = area.bottom() - top - noteRoom;
        if (room < MIN_PANEL) {
            return null;
        }
        int height = Math.min(room, MAX_PANEL);
        top += (room - height) / 3;
        int width = Math.min(SIDE, area.width() * SIDE / FULL_WIDTH);
        Panel left = panel(deal.buying() ? otherSide() : yourSide(), new Rect(area.x(), top, width, height));
        Panel right = panel(deal.buying() ? yourSide() : otherSide(), new Rect(area.right() - width, top, width, height));
        Rect centre = new Rect(area.x() + width + GAP, top, area.width() - 2 * (width + GAP), height);
        int noteTop = top + height + GAP + (room - height) / 4;
        Rect noteArea = new Rect(area.x(), noteTop, area.width(), area.bottom() - noteTop);

        int purchases = deal.purchases().isEmpty() ? 0 : LINE;
        int payHeight = GLYPH * (height >= TALL ? 3 : 2);
        int fixed = LINE + purchases + GAP + LINE + payHeight + 2 + GLYPH;
        int size = Math.round(ICON * largest(height - fixed));
        int spare = Math.max(0, height - fixed - size);
        int giveY = top + spare / 4;
        int block = size + Math.max(size, COUNT_ROOM);
        Rect item = new Rect(centre.x() + (centre.width() - block) / 2, giveY + LINE, block, size);
        int between = GAP + spare / 2;
        int payY = item.bottom() + purchases + between;
        return new Scene(heading, left, right, centre, item, giveY, payY - Math.min(PAY_LIFT, between / 2), payY + LINE, payHeight, noteArea);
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
        int padding = tall ? 2 * GAP : GAP;
        float nameScale = tall ? 2 : 1.5F;
        int room = area.height() - 2 * padding - Math.round(GLYPH * nameScale) - 2 * GAP;
        List<Row> rows = new ArrayList<>(side.rows());
        for (int i = rows.size() - 1; i >= 0 && height(rows) + ICON > room; i--) {
            if (rows.get(i).minor()) {
                rows.remove(i);
            }
        }
        return new Panel(side, area, padding, largest(room - height(rows)), nameScale, List.copyOf(rows));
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
            String taken = Money.of(tax).amount();
            boolean free = taken.chars().noneMatch(digit -> digit >= '1' && digit <= '9');
            rows.add(new Row(Kind.PAIR, List.of("Tax"), free ? taken : "-" + taken, free ? UiPalette.MUTED : UiPalette.ORANGE, false));
            rows.add(new Row(Kind.LINE_BETWEEN, List.of(), "", UiPalette.BORDER, true));
            rows.add(new Row(Kind.PAIR, List.of("You receive", "You get"), total.amount(), deal.payable() ? UiPalette.GOLD : UiPalette.RED, true));
        }
        String balance = deal.value("Balance");
        if (!balance.isEmpty()) {
            rows.add(new Row(Kind.NOTE, List.of("Your coins", "Coins"), "", UiPalette.MUTED, false));
            rows.add(new Row(Kind.COINS, List.of(balance, Money.of(balance).amount()), "", UiPalette.GOLD, false));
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
        String amount = money.unit().isEmpty() ? price.substring(0, bundle) : money.amount();
        return List.of(price, amount + price.substring(bundle).replace(" items", ""));
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final IntFunction<ItemStack> stacks;
        private final int pointed;
        private final int left = panel.x() + GAP;
        private final int room = panel.width() - 2 * GAP;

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
            panel(shown.left());
            panel(shown.right());

            headline(shown.title());
            centered(deal.buying() ? "You get" : "You sell", middle, shown.giveY(), centre.width(), UiPalette.MUTED);
            ShopArt.item(g, font, stacks.apply(ITEM), item.x(), item.y(), (float) item.height() / ICON, 0, 0);
            count(new Rect(item.x() + item.height() + 2, item.y(), item.width() - item.height() - 2, item.height()));
            centered(deal.purchases(), middle, item.bottom() + 2, centre.width(), UiPalette.MUTED);
            lane(centre.x() + GAP, item.x() - GAP, itemY, UiPalette.CYAN, false);
            lane(item.right() + GAP, centre.right() - GAP, itemY, UiPalette.CYAN, false);

            centered(deal.buying() ? "You pay" : "You receive", middle, shown.payLabelY(), centre.width(), UiPalette.MUTED);
            int half = total(middle, payTop, centre.width(), shown.payHeight());
            lane(centre.x() + GAP, middle - half - GAP, payY, UiPalette.GOLD, true);
            lane(middle + half + GAP, centre.right() - GAP, payY, UiPalette.GOLD, true);
            centered(total.unit(), middle, payTop + shown.payHeight() + 2, centre.width(), UiPalette.GOLD);
            notes(shown.notes());
        }

        private void headline(Rect area) {
            float scale = area.height() >= 3 * GLYPH ? ShopArt.scaleFor(font, title, area.width(), 3, 2, 1.5F, 1)
                    : ShopArt.scaleFor(font, title, area.width(), 2, 1.5F, 1);
            String shown = scale == 0 ? fit(title, area.width()) : title;
            float size = Math.max(1, scale);
            ShopArt.text(g, font, shown, area.x() + (int) ((area.width() - font.width(shown) * size) / 2),
                    area.y() + (int) ((area.height() - GLYPH * size) / 2), size, UiPalette.TEXT);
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
            float scale = area.height() >= 3 * ICON ? scale(value, area.width(), 3, 2, 1.5F, 1) : scale(value, area.width(), 2, 1.5F, 1);
            ShopArt.text(g, font, value, area.x(), area.bottom() - (int) Math.ceil(GLYPH * scale), scale, UiPalette.TEXT);
        }

        // Returns half the width it took, for the arrows on both sides.
        private int total(int middle, int top, int width, int height) {
            int most = height / GLYPH;
            int free = width - 2 * (MIN_LANE + 2 * GAP);
            boolean coin = deal.payable();
            float scale = 0;
            for (int space : new int[]{free, width}) {
                for (float size = most; size >= 1 && scale == 0; size = size == 2 ? 1.5F : size == 1.5F ? 1 : size - 1) {
                    scale = coinWidth(coin, size) + font.width(total.amount()) * size <= space ? size : 0;
                }
            }
            if (scale == 0) {
                coin = false;
                scale = scale(total.amount(), width, 1);
            }
            int full = (int) Math.ceil(coinWidth(coin, scale) + font.width(total.amount()) * scale);
            int from = middle - full / 2;
            if (coin) {
                ShopArt.icon(g, Icon.COIN, from, top + (height - Icon.COIN.height() * (int) scale) / 2, (int) scale, UiPalette.GOLD);
            }
            ShopArt.text(g, font, total.amount(), from + coinWidth(coin, scale), top + (int) ((height - GLYPH * scale) / 2), scale,
                    deal.payable() ? UiPalette.GOLD : UiPalette.RED);
            return (full + 1) / 2;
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
            ShopArt.panel(g, area, UiPalette.RAISED, 0);
            int width = area.width() - 2 * shown.padding();
            int middle = area.x() + area.width() / 2;
            int size = Math.round(ICON * shown.picture());
            int nameHeight = Math.round(GLYPH * shown.nameScale());
            int used = size + GAP + nameHeight + GAP + height(shown.rows());
            int y = area.y() + shown.padding() + Math.max(0, area.height() - 2 * shown.padding() - used) / 2;
            picture(shown.side(), middle - size / 2, y, size);
            y += size + GAP;
            name(shown.side().name(), middle, y, width, shown.nameScale());
            y += nameHeight + GAP;
            for (Row row : shown.rows()) {
                row(row, new Rect(area.x() + shown.padding(), y, width, row.kind().height));
                y += row.kind().height;
            }
        }

        private void picture(Side side, int x, int y, int size) {
            switch (side.who()) {
                case SHOP -> ShopArt.item(g, font, barrel, x, y, (float) size / ICON, 0, 0);
                case BUYER -> ShopArt.head(g, font, side.name(), x, y, size);
                case YOU -> {
                    Minecraft client = Minecraft.getInstance();
                    ShopArt.head(g, font, client.player == null ? side.name() : client.player.getGameProfile().getName(), x, y, size);
                }
            }
        }

        private void name(String value, int middle, int y, int width, float most) {
            float fitting = most == 2 ? ShopArt.scaleFor(font, value, width, 2, 1.5F, 1) : ShopArt.scaleFor(font, value, width, 1.5F, 1);
            float scale = Math.max(1, fitting);
            String shown = fitting == 0 ? fit(value, width) : value;
            ShopArt.text(g, font, shown, middle - (int) (font.width(shown) * scale / 2),
                    y + (int) ((GLYPH * most - GLYPH * scale) / 2), scale, UiPalette.TEXT);
        }

        private void row(Row row, Rect area) {
            switch (row.kind()) {
                case NOTE -> {
                    String text = ShopArt.fitting(font, row.texts(), area.width());
                    centered(text.isEmpty() ? row.texts().getLast() : text, area.x() + area.width() / 2, area.y(), area.width(), row.color());
                }
                case AMOUNT -> {
                    String text = ShopArt.fitting(font, row.texts(), area.width());
                    exact(text.isEmpty() ? row.texts().getLast() : text, area.x(), area.y(), area.width(), 0.5F, row.color());
                }
                case COINS -> coins(row.texts(), area, row.color());
                case PAIR -> pair(row, area);
                case LINE_BETWEEN -> g.fill(area.x(), area.y(), area.right(), area.y() + 1, row.color());
                case PRICE -> {
                    Rect chip = new Rect(area.x(), area.y(), area.width(), CHIP);
                    ShopArt.panel(g, chip, UiPalette.BACKDROP, 0);
                    coins(row.texts(), new Rect(chip.x() + 2, chip.y() + (CHIP - GLYPH) / 2, chip.width() - 4, GLYPH), row.color());
                }
            }
        }

        // An amount gives up its unit, its coin and then its size before a digit is lost.
        private void coins(List<String> texts, Rect area, int color) {
            int coin = coinWidth(true, 1);
            String text = ShopArt.fitting(font, texts, area.width() - coin);
            if (!text.isEmpty()) {
                ShopArt.chip(g, font, Icon.COIN, text, area.x() + (area.width() - coin - font.width(text)) / 2, area.y(), color);
                return;
            }
            exact(texts.getLast(), area.x(), area.y(), area.width(), 0.5F, color);
        }

        private void pair(Row row, Rect area) {
            int gap = row.value().isEmpty() ? 0 : font.width(row.value()) + GAP;
            String label = ShopArt.fitting(font, row.texts(), area.width() - gap);
            if (row.value().isEmpty()) {
                exact(label.isEmpty() ? row.texts().getLast() : label, area.x(), area.y(), area.width(), 0, row.color());
                return;
            }
            if (label.isEmpty()) {
                label = row.texts().getLast();
            }
            int labelWidth = font.width(label) + GAP;
            text(label, area.x(), area.y(), UiPalette.MUTED);
            exact(row.value(), area.x() + labelWidth, area.y(), area.width() - labelWidth, 1, row.color());
        }

        // The share is where the text stands in the room that is left: 0 is left, 1 is right.
        private void exact(String value, int x, int y, int width, float share, int color) {
            float scale = scale(value, width, 1);
            ShopArt.text(g, font, value, x + (int) ((width - font.width(value) * scale) * share), y, scale, color);
        }

        private float scale(String value, int width, float... largestFirst) {
            float scale = ShopArt.scaleFor(font, value, width, largestFirst);
            return scale > 0 ? scale : Math.max(0, (float) width / font.width(value));
        }

        private void notes(Rect area) {
            int y = area.y();
            for (int i = 0; i < notes.size(); i++) {
                Note note = notes.get(i);
                int lines = (area.bottom() - y + LINE - GLYPH) / LINE - (notes.size() - 1 - i);
                boolean tip = note.text().equals(TIP);
                for (String line : wrap(note.text(), area.width() - 2 * SHIELD_SPACE, Math.clamp(lines, 1, MAX_LINES))) {
                    int start = area.x() + (area.width() - font.width(line)) / 2;
                    text(line, start, y, note.color());
                    if (tip) {
                        shield(start - SHIELD_SPACE, y);
                    }
                    y += LINE;
                }
            }
        }

        private void shield(int x, int y) {
            for (int[] part : SHIELD) {
                g.fill(x + part[0], y + part[1], x + part[0] + part[2], y + part[1] + part[3], UiPalette.GREEN);
            }
        }

        private void list() {
            UiPalette.tile(g, panel.x(), panel.y(), panel.width(), panel.height(), false);
            ShopArt.item(g, font, stacks.apply(ITEM), panel.x() + GAP, panel.y() + GAP, 1, 0, 0);
            int nameLeft = panel.x() + ICON + 2 * GAP;
            text(fit(title, panel.right() - GAP - nameLeft), nameLeft, panel.y() + GAP + (ICON - GLYPH) / 2, UiPalette.TEXT);
            int y = warnings(deal.notices(), panel.y() + STRIP);
            int reason = deal.reason().isEmpty() ? 0 : wrap(deal.reason(), room, MAX_LINES).size();
            int lines = Math.max(0, panel.bottom() - GAP - y - reason * LINE + LINE - GLYPH) / LINE;
            for (Fact fact : fitting(lines)) {
                String value = fit(fact.value(), room);
                int width = font.width(value);
                // An amount gives up its label before it is cut off.
                if (font.width(fact.label()) + GAP + width <= room) {
                    text(fact.label(), left, y, UiPalette.MUTED);
                }
                text(value, left + room - width, y, fact.color());
                y += LINE;
            }
            warnings(deal.reason().isEmpty() ? List.of() : List.of(deal.reason()), y);
        }

        // Returns where the next line can start.
        private int warnings(List<String> warnings, int top) {
            int y = top;
            for (String warning : warnings) {
                for (String line : wrap(warning, room, MAX_LINES)) {
                    text(line, left + (room - font.width(line)) / 2, y, UiPalette.RED);
                    y += LINE;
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
            Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
            boolean enabled = enabled(action);
            boolean primary = enabled && name.equals(CONFIRM);
            boolean hovered = enabled && cell.slot() == pointed;
            if (enabled && !primary) {
                ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered ? UiPalette.CYAN : UiPalette.BORDER);
            } else {
                ShopArt.button(g, font, box, null, NO_LABEL, primary ? Look.PRIMARY : Look.OFF, hovered);
            }
            int width = box.width() - 2 * GAP;
            String fitting = primary ? ShopArt.fitting(font, confirmLabels, width) : name;
            String label = fit(fitting.isEmpty() ? name : fitting, width);
            // The shared button only enlarges its label from a height that would reach the amounts of the listing.
            float scale = box.height() >= WIDE_BUTTON && font.width(label) * 1.5F <= width ? 1.5F : 1;
            ShopArt.text(g, font, label, box.x() + (int) ((box.width() - font.width(label) * scale) / 2),
                    box.y() + (int) ((box.height() - (GLYPH - 1) * scale) / 2), scale,
                    primary ? UiPalette.BACKDROP : enabled ? UiPalette.TEXT : UiPalette.DISABLED);
        }

        private void text(String value, int x, int y, int color) {
            if (!value.isEmpty()) {
                g.drawString(font, value, x, y, color, false);
            }
        }

        private void centered(String value, int middle, int y, int width, int color) {
            String shown = fit(value, width);
            text(shown, middle - font.width(shown) / 2, y, color);
        }

        private String fit(String value, int width) {
            if (font.width(value) <= width) {
                return value;
            }
            int head = width - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + ELLIPSIS;
        }

        private List<String> wrap(String value, int width, int most) {
            List<String> lines = font.getSplitter().splitLines(value, Math.max(1, width), Style.EMPTY).stream()
                    .map(FormattedText::getString).toList();
            if (lines.size() <= most) {
                return lines;
            }
            List<String> shown = new ArrayList<>(lines.subList(0, most - 1));
            shown.add(fit(String.join(" ", lines.subList(most - 1, lines.size())), width));
            return shown;
        }
    }
}
