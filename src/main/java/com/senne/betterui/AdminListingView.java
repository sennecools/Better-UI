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

    // Lower than this there is only room to pick an item, which happens with the inventory below a small window.
    private static final int TERMS_FROM = 110;
    private static final int ROOMY_ROWS = 140;
    private static final int LARGE_ROWS = 210;
    private static final int LABELLED_OFFER_FROM = 300;
    private static final int TALL_PANEL = 90;

    private static final int STEP = Ui.Button.SMALL.height;
    private static final int CAPITAL = 7;
    private static final int ITEM_ROW = 18;
    private static final int ARROW = 14;
    private static final int ARROW_ROOM = 18;
    private static final int OFF_BUTTON = STEP + Ui.TIGHT;
    private static final int HINTED_LIMIT = 62;
    private static final int THREE_LINES = 37;
    private static final int LEAST_BAR = 30;
    private static final int BAR = 6;
    private static final int LEAST_SIDE_BUTTON = 62;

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
        static final Deal NOWHERE = new Deal(FormFrame.NOWHERE, FormFrame.NOWHERE, FormFrame.NOWHERE, FormFrame.NOWHERE);

        static Deal of(Rect panel, int below) {
            int pad = padding(panel);
            int side = Math.clamp(panel.width() * 34 / 100, 120, 160);
            int top = panel.y() + pad + Ui.WIDE;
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
            return new Rect(limit.x(), limit.bottom() - (hinted() ? Ui.WIDE : 0) - STEP, limit.width(), STEP);
        }
    }

    private final ItemStack buyers = new ItemStack(Items.PLAYER_HEAD);
    private final ItemStack server = new ItemStack(Items.NETHER_STAR);
    private final ItemStack barrel = new ItemStack(Items.BARREL);
    private final Map<Integer, Part> parts = new HashMap<>();
    private final Map<String, Rect> labels = new HashMap<>();
    private Draft draft = Draft.NOTHING;
    private List<Cell> cells = List.of();
    // Only while the form holds the inventory; a smaller window has rows.
    @Nullable
    private FormFrame frame;
    private boolean terms;
    // Nobody should save an amount that has no room on the screen.
    private boolean readable = true;
    private Deal sale = Deal.NOWHERE;
    private Deal buyback = Deal.NOWHERE;
    private Rect verdict = FormFrame.NOWHERE;
    private Rect summary = FormFrame.NOWHERE;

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
        frame = FormFrame.fits(area) ? FormFrame.of(area) : null;
        terms = frame != null || area.height() >= TERMS_FROM;
        List<Cell> placed = new ArrayList<>();
        if (frame != null) {
            arrangeForm(placed, frame);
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
    public boolean holdsInventory(Rect content) {
        return FormFrame.fits(content);
    }

    @Override
    @Nullable
    public Rect inventory() {
        return frame == null ? null : frame.inventory();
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
            case SAVE -> !draft.offer().isEmpty() && readable;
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
        return panel.height() >= TALL_PANEL ? Ui.NORMAL : Ui.SMALL;
    }

    private void arrangeForm(List<Cell> placed, FormFrame form) {
        int gap = form.gap();
        place(placed, ITEM, form.below());
        place(placed, CATEGORY, form.category());
        Rect room = form.terms();
        int verdictHeight = Math.clamp(room.height() / 5, 30, 46);
        int deals = room.height() - verdictHeight - 2 * gap;
        // The button below the buyback price is higher than a caption, so equal fields need a higher panel.
        int saleHeight = (deals - (OFF_BUTTON - Ui.LINE)) / 2;
        sale = Deal.of(new Rect(room.x(), room.y(), room.width(), saleHeight), Ui.LINE);
        buyback = Deal.of(new Rect(room.x(), sale.panel().bottom() + gap, room.width(), deals - saleHeight), OFF_BUTTON);
        verdict = new Rect(room.x(), room.bottom() - verdictHeight, room.width(), verdictHeight);

        place(placed, BUNDLE, sale.goods());
        place(placed, PRICE, sale.price());
        placeLimit(placed, STOCK, UNLIMITED_STOCK, sale.buttons());
        Rect pays = buyback.price();
        place(placed, BUYBACK, pays);
        place(placed, BUYBACK_OFF, new Rect(pays.x(), pays.bottom() + Ui.TIGHT, pays.width(), STEP));
        if (budgets()) {
            placeLimit(placed, BUDGET, UNLIMITED_BUDGET, buyback.buttons());
        } else {
            place(placed, BUDGET, buyback.limit());
        }
        place(placed, BACK, form.page().back());
        place(placed, REMOVE, form.second());
        place(placed, SAVE, form.main());
        summary = form.note();
    }

    private void arrangeRows(List<Cell> placed, Rect area) {
        PageFrame page = PageFrame.of(area);
        int gap = area.height() < ROOMY_ROWS ? Ui.TIGHT : Ui.SMALL;
        int rowHeight = area.height() < LARGE_ROWS ? STEP : Ui.Button.NORMAL.height;
        int categoryWidth = Math.clamp(area.width() * 32 / 100, 0, 150);
        place(placed, ITEM, new Rect(area.x(), area.y(), area.width() - categoryWidth - Ui.TIGHT, ITEM_ROW));
        place(placed, CATEGORY, new Rect(area.right() - categoryWidth, area.y(), categoryWidth, ITEM_ROW));
        int y = area.y() + ITEM_ROW + Ui.TIGHT;
        if (terms) {
            int pitch = rowHeight + Ui.TIGHT;
            int label = Math.clamp(area.width() * 30 / 100, 56, 110);
            boolean labelled = area.width() >= LABELLED_OFFER_FROM;
            Rect offer = labelled ? labelled("Players buy", area, y, label, rowHeight) : new Rect(area.x(), y, area.width(), rowHeight);
            int half = (offer.width() - ARROW_ROOM) / 2;
            sale = new Deal(offer, new Rect(offer.x(), y, half, rowHeight), new Rect(offer.right() - half, y, half, rowHeight), FormFrame.NOWHERE);
            place(placed, BUNDLE, sale.goods());
            place(placed, PRICE, sale.price());
            placeRow(placed, STOCK, UNLIMITED_STOCK, labelled("Stock", area, y + pitch, label, rowHeight));
            placeRow(placed, BUYBACK, BUYBACK_OFF, labelled("Buyback", area, y + 2 * pitch, label, rowHeight));
            placeRow(placed, BUDGET, UNLIMITED_BUDGET, labelled("Budget", area, y + 3 * pitch, label, rowHeight));
            y += 4 * pitch - Ui.TIGHT + gap;
        }

        Rect last = page.back();
        place(placed, BACK, last);
        // Nobody should save or remove a listing whose terms are not on the screen.
        if (terms) {
            if (parts.containsKey(REMOVE)) {
                last = page.after(last, Math.clamp(area.width() * 28 / 100, 0, 106));
                place(placed, REMOVE, last);
            }
            place(placed, SAVE, page.main(Math.clamp(area.right() - last.right() - gap, 0, 180)));
        }
        summary = new Rect(area.x(), y, area.width(), page.main(0).y() - gap - y);
    }

    private Rect labelled(String name, Rect area, int y, int width, int height) {
        labels.put(name, new Rect(area.x(), y, width, height));
        return new Rect(area.x() + width + Ui.SMALL, y, area.width() - width - Ui.SMALL, height);
    }

    private void placeRow(List<Cell> placed, int slot, int button, Rect line) {
        if (!offered(button)) {
            place(placed, slot, line);
            return;
        }
        int width = Math.max(LEAST_SIDE_BUTTON, line.width() / 3);
        place(placed, slot, new Rect(line.x(), line.y(), line.width() - width - Ui.SMALL, line.height()));
        place(placed, button, new Rect(line.right() - width, line.y(), width, line.height()));
    }

    // "Unlimited" is the longer word.
    private void placeLimit(List<Cell> placed, int slot, int unlimited, Rect line) {
        int width = (line.width() - Ui.SMALL) * 2 / 5;
        place(placed, slot, new Rect(line.x(), line.y(), width, line.height()));
        place(placed, unlimited, new Rect(line.x() + width + Ui.SMALL, line.y(), line.width() - width - Ui.SMALL, line.height()));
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
        @Nullable
        private final ItemStack item;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
            this.item = draft.missing() ? null : stacks.apply(ITEM);
        }

        void draw() {
            readable = true;
            if (frame != null) {
                frame.draw(g, font, parts.containsKey(REMOVE) ? "Edit listing" : "New listing", "Only a copy: you keep yours");
                salePanel();
                buybackPanel();
                try (Motion.Scope in = Motion.enter(g, verdict, 0)) {
                    verdictPanel();
                }
            } else if (terms) {
                labels.forEach((name, box) -> Ui.text(g, font, name, box, Ui.Type.BODY, Ui.Align.LEFT, UiPalette.TEXT));
                arrow(sale);
            }
            for (Cell cell : cells) {
                cell(cell.slot(), new Rect(cell.x(), cell.y(), cell.width(), cell.height()));
            }
            try (Motion.Scope in = Motion.enter(g, summary, 1)) {
                if (!terms) {
                    FormFrame.sentences(g, font, List.of(draft.missing() ? NO_ITEM : "Close the inventory to set the terms"), summary,
                            UiPalette.MUTED);
                } else {
                    summary();
                }
            }
        }

        private void cell(int id, Rect box) {
            Part part = parts.get(source(id));
            Look quiet = enabled(id) ? Look.QUIET : Look.OFF;
            boolean hovered = id == pointed;
            switch (id) {
                case ITEM -> {
                    if (frame != null) {
                        frame.picked(g, font, item, part.name());
                    } else {
                        FormFrame.item(g, font, box, item, part.name());
                    }
                }
                case CATEGORY -> Ui.itemButton(g, font, box, stacks.apply(CATEGORY), List.of(part.name(), part.value()), quiet, hovered);
                case BUNDLE -> field(id, box, new Money(draft.bundle(), draft.bundle().equals("1") ? "item" : "items"), false);
                case PRICE -> field(id, box, draft.priced() ? Money.of(draft.price().full()) : null, true);
                case BUYBACK -> field(id, box, draft.buysBack() ? Money.of(draft.buyback().full()) : null, true);
                case STOCK -> limit(id, box, draft.limited() ? new Money(draft.stock(), "") : null, false);
                case BUDGET -> {
                    if (budgets()) {
                        limit(id, box, draft.budgeted() ? Money.of(draft.budget().full()) : null, true);
                    } else {
                        noBudget(box);
                    }
                }
                case UNLIMITED_STOCK -> choice(id, box, UNLIMITED, !draft.limited());
                case UNLIMITED_BUDGET -> choice(id, box, UNLIMITED, !draft.budgeted());
                case BUYBACK_OFF -> choice(id, box, "Turn off", false);
                case BACK -> Ui.button(g, font, box, Icon.BACK, List.of(part.name()), quiet, hovered);
                case REMOVE -> Ui.button(g, font, box, Icon.BIN, List.of(part.name(), "Remove"), enabled(id) ? Look.DANGER : Look.OFF, hovered);
                case SAVE -> Ui.button(g, font, box, null, List.of(part.name(), "Save"), enabled(id) ? Look.PRIMARY : Look.OFF, hovered);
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
            Ui.card(g, one, Ui.State.FIELD, false);
            FormFrame.amount(g, font, one, new Money("1", "item"), false, item, UiPalette.TEXT);
            caption("a player sells", one);
            if (!draft.buysBack()) {
                caption("Off now", buyback.price());
            }
            if (budgets()) {
                limits(buyback, draft.budgeted() ? draft.budget().amount() : UNLIMITED, draft.budgeted() ? "budget" : "",
                        draft.budgeted() ? UiPalette.GOLD : UiPalette.TEXT, draft.reach(), draft.budgeted() ? "Then it stops buying" : "");
                CounterArt.coins(g, new Rect(buyback.limit().x(), buyback.limit().y(), FormFrame.ICON, FormFrame.ICON), 5);
            }
        }

        private void deal(Deal deal, ItemStack sign, String title) {
            Rect panel = deal.panel();
            Ui.card(g, panel, Ui.State.PLAIN, false);
            int y = panel.y() + padding(panel);
            ShopArt.item(g, font, sign, deal.goods().x(), y - Ui.SMALL, 1, 0, 0);
            int left = deal.goods().x() + FormFrame.ICON + Ui.SMALL;
            text(Ui.fit(font, title, deal.price().right() - left), left, y, UiPalette.TEXT);
            int divider = deal.limit().x() - padding(panel);
            g.fill(divider, panel.y() + Ui.SMALL, divider + 1, panel.bottom() - Ui.SMALL, UiPalette.BORDER);
            arrow(deal);
        }

        private void arrow(Deal deal) {
            int size = Math.min(ARROW, deal.goods().height());
            CounterArt.arrow(g, new Rect(deal.goods().right() + (deal.price().x() - deal.goods().right() - size) / 2,
                    deal.goods().y() + (deal.goods().height() - size) / 2, size, size), UiPalette.MUTED, false);
        }

        private void caption(String value, Rect field) {
            Ui.text(g, font, value, new Rect(field.x(), field.bottom() + Ui.TIGHT, field.width(), FormFrame.GLYPH), Ui.Type.BODY, Ui.Align.CENTER,
                    UiPalette.MUTED);
        }

        private void limits(Deal deal, String value, String unit, int color, Note note, String hint) {
            Rect room = deal.limit();
            int left = room.x() + FormFrame.ICON + Ui.SMALL;
            int width = room.right() - left;
            Rect number = new Rect(left, room.y(), width, FormFrame.ICON);
            float scale = Ui.Type.TITLE.in(font, value, width);
            readable &= Ui.number(g, font, List.of(value), number, Ui.Type.TITLE, Ui.Align.LEFT, color);
            int beside = left + (int) Math.ceil(font.width(value) * scale) + Ui.SMALL;
            if (scale > 0 && beside + font.width(unit) <= room.right()) {
                text(unit, beside, room.y() + (int) ((FormFrame.ICON - CAPITAL * scale) / 2 + CAPITAL * (scale - 1)), UiPalette.MUTED);
            }
            text(Ui.fitting(font, note.labels(), width), left, number.bottom() + Ui.TIGHT, note.color());
            if (deal.hinted()) {
                text(Ui.fitting(font, List.of(hint), room.width()), room.x(), room.bottom() - FormFrame.GLYPH, UiPalette.MUTED);
            }
        }

        private void noBudget(Rect box) {
            if (frame != null) {
                FormFrame.sentences(g, font, List.of("No budget", NO_BUDGET), box, UiPalette.MUTED);
                return;
            }
            Ui.card(g, box, Ui.State.FIELD, false);
            Ui.text(g, font, Ui.fitting(font, List.of(NO_BUDGET, "Needs a buyback price", "Off"), box.width() - 2 * Ui.SMALL), box, Ui.Type.BODY,
                    Ui.Align.CENTER, UiPalette.DISABLED);
        }

        // The large layout shows the value above its two buttons, the rows show it on the button itself.
        private void limit(int id, Rect box, @Nullable Money value, boolean coins) {
            if (frame != null) {
                choice(id, box, "Limit", value != null);
            } else {
                field(id, box, value, coins);
            }
        }

        private void choice(int id, Rect box, String label, boolean chosen) {
            Ui.button(g, font, box, null, List.of(label), !enabled(id) ? Look.OFF : chosen ? Look.OUTLINED : Look.QUIET, id == pointed);
        }

        private void field(int id, Rect box, @Nullable Money value, boolean coins) {
            boolean enabled = enabled(id);
            Rect room = FormFrame.field(g, font, box, value == null ? "" : value.amount(), enabled, id == pointed,
                    coins ? UiPalette.GOLD : UiPalette.CYAN);
            if (value == null) {
                Ui.text(g, font, id == STOCK || id == BUDGET ? "Set a limit" : "Set a price", room, Ui.Type.BODY, Ui.Align.CENTER,
                        enabled ? UiPalette.CYAN : UiPalette.DISABLED);
                return;
            }
            readable &= FormFrame.amount(g, font, room, value, coins, item, !enabled ? UiPalette.DISABLED : coins ? UiPalette.GOLD : UiPalette.TEXT);
        }

        private void verdictPanel() {
            boolean safe = draft.verdict() == Verdict.SAFE;
            boolean high = draft.verdict() == Verdict.TOO_HIGH;
            int color = safe ? UiPalette.GREEN : high ? UiPalette.RED : UiPalette.TEXT;
            Ui.card(g, verdict, safe ? Ui.State.DONE : high ? Ui.State.STOPPED : Ui.State.PLAIN, false);
            int left = verdict.x() + Ui.NORMAL;
            int right = verdict.right() - Ui.NORMAL;
            boolean threeLines = verdict.height() >= THREE_LINES;
            int y = verdict.y() + (verdict.height() - (threeLines ? 3 : 2) * (Ui.LINE + 1) + Ui.TIGHT) / 2;
            if (safe) {
                ShopArt.icon(g, Icon.CHECK, left, y + 1, 1, color);
                left += Icon.CHECK.width() + Ui.SMALL;
            }
            String title = Ui.fitting(font, verdictTitle(), right - left);
            text(title, left, y, color);
            Margin margin = draft.margin();
            String between = margin == null ? "" : margin.between();
            if (safe) {
                int room = right - left - font.width(title) - Ui.NORMAL;
                String aside = Ui.fitting(font, List.of(threeLines && margin != null ? RULE : between), room);
                text(aside, right - font.width(aside), y, threeLines ? UiPalette.MUTED : UiPalette.GREEN);
            }
            Rect line = new Rect(verdict.x() + Ui.NORMAL, y + Ui.LINE + 1, verdict.width() - 2 * Ui.NORMAL, FormFrame.GLYPH);
            if ((safe || high) && margin != null) {
                margin(margin, line, high, threeLines ? between : "");
            } else {
                String reason = draft.verdict() == Verdict.NO_BUYBACK ? "Players can buy this but not sell it back" : RULE;
                text(Ui.fit(font, reason, line.width()), line.x(), line.y(), UiPalette.MUTED);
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
                int left = line.x() + font.width(ends.getFirst()) + Ui.NORMAL;
                int right = line.right() - font.width(ends.getLast()) - Ui.NORMAL;
                if (right - left < LEAST_BAR) {
                    continue;
                }
                text(ends.getFirst(), line.x(), line.y(), UiPalette.GOLD);
                text(ends.getLast(), right + Ui.NORMAL, line.y(), UiPalette.TEXT);
                int top = line.y() + (FormFrame.GLYPH - BAR) / 2;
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
            boolean ready = !draft.offer().isEmpty();
            if (draft.saving() || ready && frame != null) {
                Ui.text(g, font, draft.saving() ? "Saving..." : Ui.fitting(font, List.of(UNSAVED, "Not saved yet"), summary.width()), summary,
                        Ui.Type.BODY, Ui.Align.LEFT, UiPalette.MUTED);
                return;
            }
            int y = FormFrame.sentences(g, font, ready ? List.of(draft.offer()) : draft.problems(), summary, ready ? UiPalette.TEXT : UiPalette.RED);
            if (draft.verdict() == Verdict.SAFE && draft.margin() != null && y + FormFrame.GLYPH <= summary.bottom()) {
                text(Ui.fitting(font, List.of("Safe price: " + draft.margin().between(), "Safe price"), summary.width()), summary.x(), y,
                        UiPalette.GREEN);
            }
        }

        private void text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, top, 1, color);
            }
        }
    }
}
