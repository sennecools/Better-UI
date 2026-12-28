package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** "New admin listing" and "Edit admin listing": what players buy, what the server buys back, both limits and the save button. */
final class AdminListingView implements MenuView {
    static final String NEW_TITLE = "New admin listing";
    static final String EDIT_TITLE = "Edit admin listing";
    // The server takes these as a right click on the slot of the value.
    static final int UNLIMITED_STOCK = FIRST_VIRTUAL;
    static final int BUYBACK_OFF = FIRST_VIRTUAL + 1;
    static final int UNLIMITED_BUDGET = FIRST_VIRTUAL + 2;

    private static final int NONE = -1;
    private static final int RIGHT_CLICK = 1;
    private static final int ITEM = 4;
    private static final int PRICE = 19;
    private static final int STOCK = 21;
    private static final int BUNDLE = 22;
    private static final int BUYBACK = 23;
    private static final int BUDGET = 25;
    private static final int CATEGORY = 31;
    private static final int BACK = 36;
    private static final int SAVE = 40;
    private static final int REMOVE = 44;

    private static final String SAVE_NAME = "Save listing";
    private static final String PROCESSING = "Processing...";
    private static final String BUDGET_NAME = "Buyback budget: ";
    private static final String NO_BUDGET = "Set a buyback price to use a budget";
    private static final Map<Integer, List<String>> NAMES = Map.of(
            PRICE, List.of("Price per purchase: "), STOCK, List.of("Stock: "), BUNDLE, List.of("Items per purchase: "),
            BUYBACK, List.of("Buyback price: "), BUDGET, List.of(BUDGET_NAME, NO_BUDGET), CATEGORY, List.of("Category: "),
            BACK, List.of("Back"), SAVE, List.of(SAVE_NAME, PROCESSING));
    private static final Set<Integer> NEW_SLOTS = Stream.concat(Stream.of(ITEM), NAMES.keySet().stream()).collect(Collectors.toUnmodifiableSet());
    private static final Set<Integer> EDIT_SLOTS = Stream.concat(Stream.of(REMOVE), NEW_SLOTS.stream()).collect(Collectors.toUnmodifiableSet());

    private static final String NO_ITEM = "Click one in your inventory";
    private static final String OFFER = "Buyers pay ";
    private static final String TOO_HIGH = "Buyback pays more ";
    private static final String NOT_SET = "not set";
    private static final String OFF = "Off";
    private static final String UNLIMITED = "Unlimited";
    private static final String PER_ITEM = " per item";
    private static final String RULE = "Buyback can never be above the price";
    private static final String UNSAVED = "Nothing changes until you save";
    private static final Pattern COUNT = Pattern.compile("\\d{1,18}");
    private static final Pattern AMOUNT = Pattern.compile("(\\D*)(\\d[\\d,]*(?:\\.\\d+)?)(\\D*)");

    private static final int GOOD_FILL = 0xFF17302A;
    private static final int BAD_FILL = 0xFF2A1A26;

    private static final int SCENE_WIDTH = 340;
    private static final int SCENE_HEIGHT = 210;
    private static final int SPACED_FROM = 240;
    private static final int LARGE_HEAD_FROM = 300;
    private static final int TALL_PANEL = 90;
    // Lower than this there is only room to pick an item, which happens with the inventory below a small window.
    private static final int TERMS_FROM = 110;
    private static final int ROOMY_ROWS = 140;
    private static final int LABELLED_OFFER_FROM = 300;

    private static final int GAP = 4;
    private static final int TIGHT_GAP = 2;
    private static final int WIDE_GAP = 6;
    private static final int FOOT_GAP = 8;
    private static final int PADDING = 6;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int CAPITAL = 7;
    private static final int ICON = 16;
    private static final int TITLE = 12;
    private static final int ROW = FlatButton.HEIGHT;
    private static final int LARGE_ROW = 20;
    private static final int HEAD = 18;
    private static final int LARGE_HEAD = 28;
    private static final int ARROW = 14;
    private static final int ARROW_ROOM = 18;
    private static final int OFF_BUTTON = ROW + TIGHT_GAP;
    private static final int HINTED_LIMIT = 62;
    private static final int THREE_LINES = 37;
    private static final int LEAST_BAR = 30;
    private static final int BAR = 6;
    private static final int PENNED_FIELD = 60;
    private static final int LEAST_SIDE_BUTTON = 62;
    private static final float[] AMOUNT_SCALES = {3, 2, 1.5F, 1};
    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);

    /** One slot as the server sent it, read once per change. */
    private record Part(int slot, String name, String value, List<String> lines) {
        static Part of(MenuEntry entry) {
            String name = MenuPainter.clean(entry.name());
            int colon = name.indexOf(": ");
            return new Part(entry.slot(), name, colon < 0 ? name : name.substring(colon + 2),
                    entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList());
        }
    }

    /** An amount in the currency of the server; the number is missing when its format is unknown. */
    private record Coins(String full, String amount, @Nullable BigDecimal number) {
        static Coins of(String value) {
            String amount = Money.of(value).amount();
            Matcher parts = AMOUNT.matcher(amount);
            return new Coins(value, amount, parts.matches() ? new BigDecimal(parts.group(2).replace(",", "")) : null);
        }

        String like(BigDecimal other) {
            DecimalFormat format = new DecimalFormat("#,##0.######", DecimalFormatSymbols.getInstance(Locale.ROOT));
            format.setMinimumFractionDigits(other.stripTrailingZeros().scale() > 0 ? 2 : 0);
            Matcher parts = AMOUNT.matcher(amount);
            return parts.matches() ? parts.group(1) + format.format(other) + parts.group(3) : format.format(other);
        }
    }

    /** A line in its color, from the longest wording to the shortest. */
    private record Note(List<String> labels, int color) {
        static final Note NOTHING = new Note(List.of(), 0);
    }

    private enum Verdict {
        SAFE, TOO_HIGH, NO_PRICE, NO_BUYBACK, SAVING
    }

    /** The price per item on both sides. The share is how much of the selling price the server pays back. */
    private record Margin(String pays, String sells, String between, double share) {
        @Nullable
        static Margin of(Coins price, long bundle, Coins buyback) {
            if (price.number() == null || buyback.number() == null || bundle < 1 || price.number().signum() <= 0) {
                return null;
            }
            BigDecimal items = BigDecimal.valueOf(bundle);
            BigDecimal each = price.number().divide(items, Math.max(2, price.number().scale()), RoundingMode.FLOOR);
            boolean exact = each.multiply(items).compareTo(price.number()) == 0;
            String sells = each.signum() == 0 ? "under " + price.like(each.ulp()) : (exact ? "" : "about ") + price.like(each);
            BigDecimal rest = each.subtract(buyback.number());
            String between = rest.signum() < 0 ? "" : rest.signum() == 0 ? exact ? "Same price" : "Nearly the same price"
                    : (exact ? "" : "about ") + price.like(rest) + " between";
            double share = each.signum() == 0 ? 1 : Math.clamp(buyback.number().doubleValue() / each.doubleValue(), 0, 1);
            return new Margin(buyback.amount(), sells, between, share);
        }
    }

    private record Draft(boolean missing, boolean saving, String bundle, Coins price, String stock, boolean limited, Note purchases,
                         Coins buyback, boolean buysBack, Coins budget, boolean budgeted, Note reach, Verdict verdict,
                         @Nullable Margin margin, List<String> problems, String offer) {
        static final Draft NOTHING = of(Map.of());

        static Draft of(Map<Integer, Part> parts) {
            Part item = parts.get(ITEM);
            // The item's own lore comes first, so only the last line is certain to come from the server.
            boolean missing = item == null || !item.lines().isEmpty() && item.lines().getLast().equals(NO_ITEM);
            Part save = parts.get(SAVE);
            boolean saving = save != null && save.name().equals(PROCESSING);
            List<String> said = save == null ? List.of() : save.lines();
            String offer = said.stream().filter(line -> line.startsWith(OFFER)).findFirst().orElse("");
            List<String> problems = offer.isEmpty() ? said : List.of();

            String bundle = value(parts, BUNDLE);
            Coins price = Coins.of(value(parts, PRICE));
            String stock = value(parts, STOCK);
            boolean limited = !stock.equals(UNLIMITED);
            String pays = value(parts, BUYBACK);
            boolean buysBack = !pays.isEmpty() && !pays.equals(OFF);
            Coins buyback = Coins.of(pays.endsWith(PER_ITEM) ? pays.substring(0, pays.length() - PER_ITEM.length()) : pays);
            Part limit = parts.get(BUDGET);
            boolean budgets = limit != null && limit.name().startsWith(BUDGET_NAME);
            Coins budget = Coins.of(budgets ? limit.value() : "");
            boolean budgeted = budgets && !budget.full().equals(UNLIMITED);

            Verdict verdict = saving ? Verdict.SAVING
                    : problems.stream().anyMatch(line -> line.startsWith(TOO_HIGH)) ? Verdict.TOO_HIGH
                    : !buysBack ? Verdict.NO_BUYBACK
                    : price.full().equals(NOT_SET) ? Verdict.NO_PRICE : Verdict.SAFE;
            return new Draft(missing, saving, bundle, price, stock, limited, purchases(count(stock), count(bundle), limited),
                    buyback, buysBack, budget, budgeted, reach(budget, buyback, budgets, budgeted), verdict,
                    buysBack ? Margin.of(price, count(bundle), buyback) : null, problems, offer);
        }

        private static String value(Map<Integer, Part> parts, int slot) {
            Part part = parts.get(slot);
            return part == null ? "" : part.value();
        }

        private static long count(String value) {
            return COUNT.matcher(value).matches() ? Long.parseLong(value) : NONE;
        }

        private static Note purchases(long stock, long bundle, boolean limited) {
            if (!limited) {
                return new Note(List.of("Never runs out"), UiPalette.MUTED);
            }
            if (stock < 0 || bundle < 1) {
                return Note.NOTHING;
            }
            long purchases = stock / bundle;
            if (purchases == 0) {
                return new Note(stock == 0 ? List.of("Sold out") : List.of("Sold out: " + stock + " left", "Sold out"), UiPalette.RED);
            }
            return new Note(List.of(purchases + (purchases == 1 ? " purchase" : " purchases")), UiPalette.GREEN);
        }

        private static Note reach(Coins budget, Coins buyback, boolean budgets, boolean budgeted) {
            if (budgets && !budgeted) {
                return new Note(List.of("No spending limit", "No limit"), UiPalette.MUTED);
            }
            if (budget.number() == null || buyback.number() == null || buyback.number().signum() <= 0) {
                return Note.NOTHING;
            }
            BigDecimal items = budget.number().divideToIntegralValue(buyback.number());
            if (items.signum() == 0) {
                return new Note(List.of("Too low for 1 item", "Too low"), UiPalette.RED);
            }
            String count = items.toBigInteger() + (items.compareTo(BigDecimal.ONE) == 0 ? " item" : " items");
            return new Note(List.of("Up to " + count, count), UiPalette.GREEN);
        }

        boolean priced() {
            return !price.full().equals(NOT_SET);
        }
    }

    /** One of the two deals of the large layout: the goods, the price and beside them the limit. */
    private record Deal(Rect panel, Rect goods, Rect price, Rect limit) {
        static final Deal NOWHERE = new Deal(AdminListingView.NOWHERE, AdminListingView.NOWHERE, AdminListingView.NOWHERE, AdminListingView.NOWHERE);

        static Deal of(Rect panel, int below) {
            int pad = padding(panel);
            int side = Math.clamp(panel.width() * 34 / 100, 120, 160);
            int top = panel.y() + pad + TITLE;
            int height = panel.bottom() - pad - below - top;
            int width = (panel.width() - side - 2 * pad - ARROW_ROOM) / 2;
            Rect goods = new Rect(panel.x() + pad, top, width, height);
            Rect price = new Rect(goods.right() + ARROW_ROOM, top, width, height);
            int left = panel.right() - side + pad;
            return new Deal(panel, goods, price, new Rect(left, panel.y() + pad, side - 2 * pad, panel.height() - 2 * pad));
        }

        boolean hinted() {
            return limit.height() >= HINTED_LIMIT;
        }

        Rect buttons() {
            int height = hinted() ? LARGE_ROW : ROW;
            return new Rect(limit.x(), limit.bottom() - (hinted() ? LINE + TIGHT_GAP : 0) - height, limit.width(), height);
        }
    }

    private final ItemStack buyers = new ItemStack(Items.PLAYER_HEAD);
    private final ItemStack server = new ItemStack(Items.NETHER_STAR);
    private final ItemStack barrel = new ItemStack(Items.BARREL);
    private final Map<Integer, Part> parts = new HashMap<>();
    private final Map<String, Rect> labels = new HashMap<>();
    private Draft draft = Draft.NOTHING;
    private List<Cell> cells = List.of();
    private boolean scene;
    private boolean terms;
    private Deal sale = Deal.NOWHERE;
    private Deal buyback = Deal.NOWHERE;
    private Rect verdict = NOWHERE;
    private Rect summary = NOWHERE;

    /** Any other set of items keeps the plain cards, so nothing the server offers is left out. */
    boolean supports(String title, List<MenuEntry> entries) {
        boolean edits = title.equals(EDIT_TITLE);
        if (!edits && !title.equals(NEW_TITLE)) {
            return false;
        }
        return entries.stream().map(MenuEntry::slot).collect(Collectors.toSet()).equals(edits ? EDIT_SLOTS : NEW_SLOTS)
                && entries.stream().allMatch(entry -> named(entry.slot(), MenuPainter.clean(entry.name())));
    }

    private static boolean named(int slot, String name) {
        return switch (slot) {
            case ITEM -> !name.isEmpty();
            case REMOVE -> name.equals("Remove listing");
            default -> NAMES.getOrDefault(slot, List.of()).stream()
                    .anyMatch(known -> known.endsWith(": ") ? name.startsWith(known) : name.equals(known));
        };
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> current, String query, int page) {
        parts.clear();
        labels.clear();
        current.forEach(entry -> parts.put(entry.slot(), Part.of(entry)));
        draft = Draft.of(parts);
        scene = area.width() >= SCENE_WIDTH && area.height() >= SCENE_HEIGHT;
        terms = scene || area.height() >= TERMS_FROM;
        List<Cell> placed = new ArrayList<>();
        if (scene) {
            arrangeScene(placed, area);
        } else {
            arrangeRows(placed, area);
        }
        cells = List.copyOf(placed);
        return new MenuLayout(cells, 0, 1, null);
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int id, int button, boolean shift) {
        return shift || !enabled(id) ? NONE : source(id);
    }

    @Override
    public int sentButton(int id, int button) {
        return id >= FIRST_VIRTUAL ? RIGHT_CLICK : button;
    }

    @Override
    public void reset() {
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        return switch (id) {
            case UNLIMITED_STOCK -> List.of("Unlimited stock", draft.limited() ? "Players can always buy this" : "Chosen now");
            case BUYBACK_OFF -> List.of("Turn off buyback", "Players can no longer sell this to the server", UNSAVED);
            case UNLIMITED_BUDGET -> List.of("Unlimited budget", draft.budgeted() ? "The server keeps buying without a limit" : "Chosen now");
            default -> List.of();
        };
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        new Painter(g, UiFonts.select(font), stacks, pointed).draw();
    }

    private static int source(int id) {
        return switch (id) {
            case UNLIMITED_STOCK -> STOCK;
            case BUYBACK_OFF -> BUYBACK;
            case UNLIMITED_BUDGET -> BUDGET;
            default -> id;
        };
    }

    // The server ignores every click while it saves.
    private boolean enabled(int id) {
        if (draft.saving() || !parts.containsKey(source(id))) {
            return false;
        }
        return switch (id) {
            case ITEM -> false;
            case SAVE -> !draft.offer().isEmpty();
            case BUDGET -> budgets();
            default -> offered(id);
        };
    }

    /** Whether the server has something behind this button; it has no budget without a buyback price. */
    private boolean offered(int id) {
        return parts.containsKey(source(id)) && (id != BUYBACK_OFF || draft.buysBack()) && (id != UNLIMITED_BUDGET || budgets());
    }

    private boolean budgets() {
        Part budget = parts.get(BUDGET);
        return budget != null && budget.name().startsWith(BUDGET_NAME);
    }

    private static int padding(Rect panel) {
        return panel.height() >= TALL_PANEL ? 8 : 5;
    }

    private void arrangeScene(List<Cell> placed, Rect area) {
        int gap = area.height() >= SPACED_FROM ? WIDE_GAP : GAP;
        int head = area.height() >= LARGE_HEAD_FROM ? LARGE_HEAD : HEAD;
        placeHead(placed, area, head, gap);

        int footHeight = Math.clamp(area.height() / 8, LARGE_HEAD, 42);
        int footTop = area.bottom() - footHeight;
        int top = area.y() + head + gap;
        int body = footTop - gap - top;
        int verdictHeight = Math.clamp(body / 5, 30, 46);
        int deals = body - verdictHeight - 2 * gap;
        // The button below the buyback price is higher than a caption, so equal fields need a higher panel.
        int saleHeight = (deals - (OFF_BUTTON - LINE)) / 2;
        sale = Deal.of(new Rect(area.x(), top, area.width(), saleHeight), LINE);
        buyback = Deal.of(new Rect(area.x(), sale.panel().bottom() + gap, area.width(), deals - saleHeight), OFF_BUTTON);
        verdict = new Rect(area.x(), footTop - gap - verdictHeight, area.width(), verdictHeight);

        place(placed, BUNDLE, sale.goods());
        place(placed, PRICE, sale.price());
        placeLimit(placed, STOCK, UNLIMITED_STOCK, sale.buttons());
        Rect pays = buyback.price();
        place(placed, BUYBACK, pays);
        place(placed, BUYBACK_OFF, new Rect(pays.x(), pays.bottom() + TIGHT_GAP, pays.width(), ROW));
        if (budgets()) {
            placeLimit(placed, BUDGET, UNLIMITED_BUDGET, buyback.buttons());
        } else {
            place(placed, BUDGET, buyback.limit());
        }

        int backWidth = Math.clamp(area.width() / 7, 50, 90);
        int buttonHeight = Math.min(LARGE_HEAD, footHeight);
        int left = area.x() + backWidth + FOOT_GAP;
        place(placed, BACK, new Rect(area.x(), area.bottom() - buttonHeight, backWidth, buttonHeight));
        int saveWidth = Math.clamp(area.width() / 3, 110, 180);
        if (parts.containsKey(REMOVE)) {
            int removeWidth = Math.clamp(area.width() / 4, 84, 118);
            place(placed, REMOVE, new Rect(left, area.bottom() - buttonHeight, removeWidth, buttonHeight));
            left += removeWidth + FOOT_GAP;
        }
        place(placed, SAVE, new Rect(area.right() - saveWidth, footTop, saveWidth, footHeight));
        summary = new Rect(left, footTop, area.right() - saveWidth - FOOT_GAP - left, footHeight);
    }

    private void arrangeRows(List<Cell> placed, Rect area) {
        int gap = area.height() < ROOMY_ROWS ? TIGHT_GAP : GAP;
        int rowHeight = area.height() < SCENE_HEIGHT ? ROW : LARGE_ROW;
        placeHead(placed, area, HEAD, TIGHT_GAP);
        int y = area.y() + HEAD + TIGHT_GAP;
        if (terms) {
            int pitch = rowHeight + TIGHT_GAP;
            int label = Math.clamp(area.width() * 30 / 100, 56, 110);
            boolean labelled = area.width() >= LABELLED_OFFER_FROM;
            Rect offer = labelled ? labelled("Players buy", area, y, label, rowHeight) : new Rect(area.x(), y, area.width(), rowHeight);
            int half = (offer.width() - ARROW_ROOM) / 2;
            sale = new Deal(offer, new Rect(offer.x(), y, half, rowHeight), new Rect(offer.right() - half, y, half, rowHeight), NOWHERE);
            place(placed, BUNDLE, sale.goods());
            place(placed, PRICE, sale.price());
            placeRow(placed, STOCK, UNLIMITED_STOCK, labelled("Stock", area, y + pitch, label, rowHeight));
            placeRow(placed, BUYBACK, BUYBACK_OFF, labelled("Buyback", area, y + 2 * pitch, label, rowHeight));
            placeRow(placed, BUDGET, UNLIMITED_BUDGET, labelled("Budget", area, y + 3 * pitch, label, rowHeight));
            y += 4 * pitch - TIGHT_GAP + gap;
        }

        int footTop = area.bottom() - rowHeight;
        int backWidth = Math.clamp(area.width() / 5, 0, 72);
        int left = area.x() + backWidth + gap;
        place(placed, BACK, new Rect(area.x(), footTop, backWidth, rowHeight));
        // Nobody should save or remove a listing whose terms are not on the screen.
        if (terms) {
            if (parts.containsKey(REMOVE)) {
                int removeWidth = Math.clamp(area.width() * 28 / 100, 0, 106);
                place(placed, REMOVE, new Rect(left, footTop, removeWidth, rowHeight));
                left += removeWidth + gap;
            }
            int saveWidth = Math.clamp(area.right() - left, 0, 180);
            place(placed, SAVE, new Rect(area.right() - saveWidth, footTop, saveWidth, rowHeight));
        }
        summary = new Rect(area.x(), y, area.width(), footTop - gap - y);
    }

    private Rect labelled(String name, Rect area, int y, int width, int height) {
        labels.put(name, new Rect(area.x(), y, width, height));
        return new Rect(area.x() + width + GAP, y, area.width() - width - GAP, height);
    }

    private void placeRow(List<Cell> placed, int slot, int button, Rect line) {
        if (!offered(button)) {
            place(placed, slot, line);
            return;
        }
        int width = Math.max(LEAST_SIDE_BUTTON, line.width() / 3);
        place(placed, slot, new Rect(line.x(), line.y(), line.width() - width - GAP, line.height()));
        place(placed, button, new Rect(line.right() - width, line.y(), width, line.height()));
    }

    // "Unlimited" is the longer word.
    private void placeLimit(List<Cell> placed, int slot, int unlimited, Rect line) {
        int width = (line.width() - GAP) * 2 / 5;
        place(placed, slot, new Rect(line.x(), line.y(), width, line.height()));
        place(placed, unlimited, new Rect(line.x() + width + GAP, line.y(), line.width() - width - GAP, line.height()));
    }

    private void placeHead(List<Cell> placed, Rect area, int height, int gap) {
        int categoryWidth = Math.clamp(area.width() * 32 / 100, 0, 160);
        place(placed, ITEM, new Rect(area.x(), area.y(), area.width() - categoryWidth - gap, height));
        place(placed, CATEGORY, new Rect(area.right() - categoryWidth, area.y(), categoryWidth, height));
    }

    private void place(List<Cell> placed, int id, Rect box) {
        if (offered(id)) {
            placed.add(new Cell(id, box.x(), box.y(), box.width(), box.height()));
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

        void draw() {
            if (scene) {
                salePanel();
                buybackPanel();
                verdictPanel();
            } else if (terms) {
                labels.forEach((name, box) -> middle(fit(name, box.width()), box, UiPalette.TEXT));
                arrow(sale);
            }
            for (Cell cell : cells) {
                cell(cell.slot(), new Rect(cell.x(), cell.y(), cell.width(), cell.height()));
            }
            if (!terms) {
                sentences(List.of(draft.missing() ? NO_ITEM : "Close the inventory to set the terms"), summary, UiPalette.MUTED);
            } else {
                summary();
            }
        }

        private void cell(int id, Rect box) {
            Part part = parts.get(source(id));
            switch (id) {
                case ITEM -> item(part, box);
                case CATEGORY -> category(part, box);
                case BUNDLE -> field(id, box, scene ? draft.bundle() : draft.bundle() + (draft.bundle().equals("1") ? " item" : " items"),
                        UiPalette.TEXT, UiPalette.CYAN, false);
                case PRICE -> field(id, box, !draft.priced() ? "Set a price" : scene ? draft.price().amount() : draft.price().full(),
                        draft.priced() ? UiPalette.GOLD : UiPalette.CYAN, UiPalette.GOLD, draft.priced());
                case BUYBACK -> field(id, box, !draft.buysBack() ? "Set a price" : scene ? draft.buyback().amount() : draft.buyback().full(),
                        draft.buysBack() ? UiPalette.GOLD : UiPalette.CYAN, UiPalette.GOLD, draft.buysBack());
                case STOCK -> limit(id, box, draft.limited(), draft.limited() ? draft.stock() : "Set a limit", UiPalette.TEXT);
                case BUDGET -> {
                    if (!budgets()) {
                        noBudget(box);
                    } else {
                        limit(id, box, draft.budgeted(), draft.budgeted() ? draft.budget().full() : "Set a limit", UiPalette.GOLD);
                    }
                }
                case UNLIMITED_STOCK -> choice(id, box, UNLIMITED, !draft.limited());
                case UNLIMITED_BUDGET -> choice(id, box, UNLIMITED, !draft.budgeted());
                case BUYBACK_OFF -> choice(id, box, "Turn off", false);
                case BACK -> ShopArt.button(g, font, box, Icon.BACK, List.of(part.name()), enabled(id) ? Look.QUIET : Look.OFF, id == pointed);
                case REMOVE -> remove(part, box);
                case SAVE -> ShopArt.button(g, font, box, null, List.of(part.name(), "Save"), enabled(id) ? Look.PRIMARY : Look.OFF, id == pointed);
                default -> {
                }
            }
        }

        private void salePanel() {
            deal(sale, buyers, "Players buy");
            caption("they get", sale.goods());
            caption("they pay", sale.price());
            limits(sale, draft.stock(), draft.limited() ? "in stock" : "", UiPalette.TEXT, draft.purchases(), "Click Limit to change");
            ShopArt.item(g, font, barrel, sale.limit().x(), sale.limit().y(), 1, 0, 0);
        }

        private void buybackPanel() {
            deal(buyback, server, "The server buys back");
            Rect one = buyback.goods();
            ShopArt.panel(g, one, UiPalette.BACKDROP, UiPalette.BORDER);
            amount("1", inside(one, 0), UiPalette.TEXT, false);
            caption("a player sells", one);
            if (!draft.buysBack()) {
                caption("Off now", buyback.price());
            }
            if (budgets()) {
                limits(buyback, draft.budgeted() ? draft.budget().amount() : UNLIMITED, draft.budgeted() ? "budget" : "",
                        draft.budgeted() ? UiPalette.GOLD : UiPalette.TEXT, draft.reach(), draft.budgeted() ? "Then it stops buying" : "");
                CounterArt.coins(g, new Rect(buyback.limit().x(), buyback.limit().y(), ICON, ICON), 5);
            }
        }

        private void deal(Deal deal, ItemStack sign, String title) {
            Rect panel = deal.panel();
            ShopArt.panel(g, panel, UiPalette.RAISED, 0);
            int y = panel.y() + padding(panel);
            ShopArt.item(g, font, sign, deal.goods().x(), y - GAP, 1, 0, 0);
            int left = deal.goods().x() + ICON + GAP;
            text(fit(title, deal.price().right() - left), left, y, UiPalette.TEXT);
            int divider = deal.limit().x() - padding(panel);
            g.fill(divider, panel.y() + GAP, divider + 1, panel.bottom() - GAP, UiPalette.BORDER);
            arrow(deal);
        }

        private void arrow(Deal deal) {
            int size = Math.min(ARROW, deal.goods().height());
            CounterArt.arrow(g, new Rect(deal.goods().right() + (deal.price().x() - deal.goods().right() - size) / 2,
                    deal.goods().y() + (deal.goods().height() - size) / 2, size, size), UiPalette.MUTED, false);
        }

        private void caption(String value, Rect field) {
            String shown = fit(value, field.width());
            text(shown, field.x() + (field.width() - font.width(shown)) / 2, field.bottom() + TIGHT_GAP, UiPalette.MUTED);
        }

        private void limits(Deal deal, String value, String unit, int color, Note note, String hint) {
            Rect room = deal.limit();
            int left = room.x() + ICON + GAP;
            int width = room.right() - left;
            boolean shown = false;
            for (String suffix : unit.isEmpty() ? List.of("") : List.of(unit, "")) {
                int extra = suffix.isEmpty() ? 0 : GAP + font.width(suffix);
                float scale = ShopArt.scaleFor(font, value, width - extra, 2, 1.5F, 1);
                if (scale > 0) {
                    ShopArt.text(g, font, value, left, room.y() + (int) ((ICON - GLYPH * scale) / 2), scale, color);
                    if (!suffix.isEmpty()) {
                        text(suffix, left + (int) Math.ceil(font.width(value) * scale) + GAP,
                                room.y() + (int) ((ICON - GLYPH * scale) / 2 + CAPITAL * (scale - 1)), UiPalette.MUTED);
                    }
                    shown = true;
                    break;
                }
            }
            if (!shown) {
                text(fit(value, width), left, room.y() + GAP, color);
            }
            text(ShopArt.fitting(font, note.labels(), width), left, room.y() + ICON + TIGHT_GAP, note.color());
            if (deal.hinted()) {
                text(ShopArt.fitting(font, List.of(hint), room.width()), room.x(), room.bottom() - GLYPH, UiPalette.MUTED);
            }
        }

        private void noBudget(Rect box) {
            if (scene) {
                sentences(List.of("No budget", NO_BUDGET), box, UiPalette.MUTED);
                return;
            }
            ShopArt.panel(g, box, UiPalette.BACKDROP, UiPalette.BORDER);
            middle(fitting(List.of(NO_BUDGET, "Needs a buyback price", "Off"), box.width() - 2 * GAP), inside(box, 0), UiPalette.DISABLED);
        }

        // The large layout shows the value above its two buttons, the rows show it on the button itself.
        private void limit(int id, Rect box, boolean chosen, String value, int color) {
            if (scene) {
                choice(id, box, "Limit", chosen);
            } else {
                field(id, box, value, chosen ? color : UiPalette.CYAN, chosen ? UiPalette.CYAN : UiPalette.BORDER, false);
            }
        }

        private void choice(int id, Rect box, String label, boolean chosen) {
            ShopArt.button(g, font, box, null, List.of(label), !enabled(id) ? Look.OFF : chosen ? Look.OUTLINED : Look.QUIET, id == pointed);
        }

        private void item(Part part, Rect box) {
            if (draft.missing()) {
                ShopArt.panel(g, box, MenuPainter.alpha(UiPalette.CYAN, 0x30), UiPalette.CYAN);
                middle(fitting(List.of("Choose an item in your inventory", part.name()), box.width() - 2 * PADDING),
                        new Rect(box.x() + PADDING, box.y(), box.width() - 2 * PADDING, box.height()), UiPalette.TEXT);
                return;
            }
            float scale = box.height() >= LARGE_HEAD ? 1.5F : 1;
            int size = Math.round(ICON * scale);
            ShopArt.item(g, font, stacks.apply(ITEM), box.x(), box.y() + (box.height() - size) / 2, scale, 0, 0);
            int left = box.x() + size + PADDING;
            int top = box.y() + (box.height() - LINE - GLYPH) / 2;
            text(fit(part.name(), box.right() - left), left, top, UiPalette.TEXT);
            int copy = left + Icon.CHECK.width() + GAP;
            String kept = ShopArt.fitting(font, List.of("Only a copy: you keep your own items", "Only a copy: you keep yours", "Only a copy"),
                    box.right() - copy);
            if (!kept.isEmpty()) {
                ShopArt.icon(g, Icon.CHECK, left, top + LINE + 1, 1, UiPalette.GREEN);
                text(kept, copy, top + LINE, UiPalette.MUTED);
            }
        }

        private void category(Part part, Rect box) {
            boolean enabled = enabled(CATEGORY);
            ShopArt.panel(g, box, enabled ? UiPalette.RAISED : UiPalette.BACKDROP, enabled && pointed == CATEGORY ? UiPalette.CYAN : 0);
            String label = fitting(List.of(part.name(), part.value()), box.width() - 2 * GAP);
            int picture = ICON + GAP;
            boolean pictured = font.width(label) + picture <= box.width() - 2 * GAP;
            int left = box.x() + (box.width() - font.width(label) - (pictured ? picture : 0)) / 2;
            if (pictured) {
                ShopArt.item(g, font, stacks.apply(CATEGORY), left, box.y() + (box.height() - ICON) / 2, 1, 0, 0);
                left += picture;
            }
            text(label, left, box.y() + (box.height() - GLYPH) / 2, enabled ? UiPalette.TEXT : UiPalette.DISABLED);
        }

        // Dark and outlined with a pen, because a press lets the player type here.
        private void field(int id, Rect box, String value, int color, int edge, boolean coin) {
            boolean enabled = enabled(id);
            ShopArt.panel(g, box, enabled && id == pointed ? UiPalette.HOVER : UiPalette.BACKDROP, enabled ? edge : UiPalette.BORDER);
            int pen = 0;
            if (enabled && box.width() >= PENNED_FIELD && (scene || font.width(value) + Icon.PEN.width() + 3 * GAP <= box.width())) {
                pen = Icon.PEN.width() + GAP;
                ShopArt.icon(g, Icon.PEN, box.right() - pen, scene ? box.y() + GAP : box.y() + (box.height() - Icon.PEN.height()) / 2, 1, edge);
            }
            Rect room = inside(box, pen);
            int shown = enabled ? color : UiPalette.DISABLED;
            if (scene && (coin || id == BUNDLE)) {
                amount(value, room, shown, coin);
            } else {
                middle(fitting(List.of(value, Money.of(value).amount()), room.width()), room, shown);
            }
        }

        private void amount(String value, Rect room, int color, boolean coin) {
            int coinScale = Math.clamp((room.height() - LINE) / TITLE, 1, 2);
            float itemScale = Math.clamp((room.height() - GAP) * 2 / ICON / 2F, 1, 2);
            int size = coin ? Icon.COIN.width() * coinScale : Math.round(ICON * itemScale);
            for (int lead : new int[] {size + PADDING, 0}) {
                float scale = largest(value, room.width() - lead, room.height() - GAP);
                if (scale == 0) {
                    continue;
                }
                int left = room.x() + (room.width() - lead - (int) Math.ceil(font.width(value) * scale)) / 2;
                int top = room.y() + (room.height() - size) / 2;
                if (lead > 0 && coin) {
                    ShopArt.icon(g, Icon.COIN, left, top, coinScale, color);
                } else if (lead > 0) {
                    picture(left, top, size, itemScale);
                }
                ShopArt.text(g, font, value, left + lead, room.y() + (int) ((room.height() - GLYPH * scale) / 2), scale, color);
                return;
            }
            middle(fit(value, room.width()), room, color);
        }

        // The menu shows a glass pane while nothing is chosen, which is not something to sell.
        private void picture(int left, int top, int size, float scale) {
            if (draft.missing()) {
                ShopArt.dashed(g, new Rect(left, top, size, size), UiPalette.BORDER);
            } else {
                ShopArt.item(g, font, stacks.apply(ITEM), left, top, scale, 0, 0);
            }
        }

        private float largest(String value, int room, int height) {
            for (float scale : AMOUNT_SCALES) {
                if (GLYPH * scale <= height && font.width(value) * scale <= room) {
                    return scale;
                }
            }
            return 0;
        }

        private void remove(Part part, Rect box) {
            boolean enabled = enabled(REMOVE);
            int room = box.width() - 2 * GAP;
            String warning = box.height() < LARGE_ROW + GAP ? "" : ShopArt.fitting(font, List.of("Stock goes too", "Stock too"), room);
            if (warning.isEmpty() || !enabled) {
                ShopArt.button(g, font, box, Icon.BIN, List.of(part.name(), "Remove"), enabled ? Look.DANGER : Look.OFF, pointed == REMOVE);
                return;
            }
            ShopArt.button(g, font, box, null, List.of(), Look.DANGER, pointed == REMOVE);
            String label = ShopArt.fitting(font, List.of(part.name(), "Remove"), room);
            int width = Math.max(font.width(label), font.width(warning));
            int icon = Icon.BIN.width() + GAP;
            boolean pictured = width + icon <= room;
            int left = box.x() + (box.width() - width - (pictured ? icon : 0)) / 2;
            if (pictured) {
                ShopArt.icon(g, Icon.BIN, left, box.y() + (box.height() - Icon.BIN.height()) / 2, 1, UiPalette.RED);
                left += icon;
            }
            int top = box.y() + (box.height() - LINE - GLYPH) / 2;
            text(label, left, top, UiPalette.RED);
            text(warning, left, top + LINE, UiPalette.MUTED);
        }

        private void verdictPanel() {
            boolean safe = draft.verdict() == Verdict.SAFE;
            boolean high = draft.verdict() == Verdict.TOO_HIGH;
            int color = safe ? UiPalette.GREEN : high ? UiPalette.RED : UiPalette.TEXT;
            ShopArt.panel(g, verdict, safe ? GOOD_FILL : high ? BAD_FILL : UiPalette.RAISED, safe || high ? color : 0);
            int left = verdict.x() + FOOT_GAP;
            int right = verdict.right() - FOOT_GAP;
            boolean threeLines = verdict.height() >= THREE_LINES;
            int y = verdict.y() + (verdict.height() - (threeLines ? 3 : 2) * (LINE + 1) + TIGHT_GAP) / 2;
            if (safe) {
                ShopArt.icon(g, Icon.CHECK, left, y + 1, 1, color);
                left += Icon.CHECK.width() + GAP;
            }
            String title = fitting(verdictTitle(), right - left);
            text(title, left, y, color);
            Margin margin = draft.margin();
            String between = margin == null ? "" : margin.between();
            if (safe) {
                String aside = ShopArt.fitting(font, List.of(margin == null ? "" : threeLines ? RULE : between), right - left - font.width(title) - FOOT_GAP);
                text(aside, right - font.width(aside), y, threeLines ? UiPalette.MUTED : UiPalette.GREEN);
            }
            Rect line = new Rect(verdict.x() + FOOT_GAP, y + LINE + 1, verdict.width() - 2 * FOOT_GAP, GLYPH);
            if ((safe || high) && margin != null) {
                margin(margin, line, high, threeLines ? between : "");
            } else {
                text(fitting(List.of(draft.verdict() == Verdict.NO_BUYBACK ? "Players can buy this but not sell it back" : RULE), line.width()),
                        line.x(), line.y(), UiPalette.MUTED);
            }
        }

        private List<String> verdictTitle() {
            return switch (draft.verdict()) {
                case SAFE -> List.of("Safe price");
                case TOO_HIGH -> List.of(tooHigh(), "Buyback is too high");
                case NO_PRICE -> List.of("Set a price first");
                case NO_BUYBACK -> List.of("Buyback is off");
                case SAVING -> List.of("Saving...");
            };
        }

        private String tooHigh() {
            return draft.problems().stream().filter(line -> line.startsWith(TOO_HIGH)).findFirst().orElse("Buyback is too high");
        }

        private void margin(Margin margin, Rect line, boolean high, String between) {
            for (List<String> ends : List.of(List.of("Pays " + margin.pays() + " each", "Sells at " + margin.sells() + " each"),
                    List.of(margin.pays(), margin.sells()))) {
                int left = line.x() + font.width(ends.getFirst()) + FOOT_GAP;
                int right = line.right() - font.width(ends.getLast()) - FOOT_GAP;
                if (right - left < LEAST_BAR) {
                    continue;
                }
                text(ends.getFirst(), line.x(), line.y(), UiPalette.GOLD);
                text(ends.getLast(), right + FOOT_GAP, line.y(), UiPalette.TEXT);
                int top = line.y() + (GLYPH - BAR) / 2;
                int at = left + (int) Math.round((right - left) * margin.share());
                g.fill(left, top, at, top + BAR, high ? UiPalette.RED : UiPalette.GOLD);
                g.fill(at, top, right, top + BAR, UiPalette.GREEN);
                g.fill(at - 1, top - 1, at + 1, top + BAR + 1, UiPalette.TEXT);
                if (font.width(between) <= right - left) {
                    int middle = Math.clamp((at + right - font.width(between)) / 2, left, right - font.width(between));
                    text(between, middle, line.bottom() + 3, UiPalette.GREEN);
                }
                return;
            }
        }

        private void summary() {
            if (draft.saving()) {
                sentences(List.of("Saving..."), summary, UiPalette.MUTED);
                return;
            }
            boolean ready = !draft.offer().isEmpty();
            List<List<String>> choices = ready
                    ? List.of(List.of(draft.offer(), UNSAVED), List.of(draft.offer()), List.of("Not saved yet"))
                    : List.of(draft.problems(), List.of("Not ready to save"));
            int capacity = capacity(summary);
            List<String> said = choices.stream()
                    .filter(lines -> lines.stream().mapToInt(line -> wrap(line, summary.width(), Integer.MAX_VALUE).size()).sum() <= capacity)
                    .findFirst().orElse(choices.getLast());
            int y = sentences(said, summary, ready ? UiPalette.TEXT : UiPalette.RED);
            if (!scene && draft.verdict() == Verdict.SAFE && draft.margin() != null && y + GLYPH <= summary.bottom()) {
                text(ShopArt.fitting(font, List.of("Safe price: " + draft.margin().between(), "Safe price"), summary.width()),
                        summary.x(), y, UiPalette.GREEN);
            }
        }

        private int capacity(Rect area) {
            return (area.height() + LINE - GLYPH) / LINE;
        }

        private int sentences(List<String> said, Rect area, int color) {
            int capacity = capacity(area);
            int y = area.y();
            for (int i = 0; i < said.size() && capacity > 0; i++) {
                List<String> wrapped = wrap(said.get(i), area.width(), Math.max(1, capacity - (said.size() - 1 - i)));
                for (String line : wrapped) {
                    text(line, area.x(), y, said.get(i).equals(UNSAVED) ? UiPalette.MUTED : color);
                    y += LINE;
                }
                capacity -= wrapped.size();
            }
            return y;
        }

        private Rect inside(Rect box, int pen) {
            return new Rect(box.x() + GAP, box.y(), box.width() - 2 * GAP - pen, box.height());
        }

        private void middle(String value, Rect box, int color) {
            text(value, box.x(), box.y() + (box.height() - GLYPH) / 2, color);
        }

        private void text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, top, 1, color);
            }
        }

        private String fitting(List<String> labels, int room) {
            return labels.stream().filter(label -> font.width(label) <= room).findFirst().orElseGet(() -> fit(labels.getLast(), room));
        }

        private String fit(String value, int room) {
            if (font.width(value) <= room) {
                return value;
            }
            int head = room - font.width("...");
            return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + "...";
        }

        private List<String> wrap(String value, int room, int maxLines) {
            List<String> all = font.getSplitter().splitLines(value, Math.max(1, room), Style.EMPTY).stream()
                    .map(FormattedText::getString).toList();
            if (all.size() <= maxLines) {
                return all;
            }
            List<String> shown = new ArrayList<>(all.subList(0, maxLines - 1));
            shown.add(fit(String.join(" ", all.subList(maxLines - 1, all.size())), room));
            return shown;
        }
    }
}
