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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** "New buy order": how many, the price for each, the total, what happens with the coins, and the order button. */
final class OrderCreateView implements MenuView {
    private static final int NONE = -1;
    private static final int ITEM = 4;
    private static final List<Integer> PRESETS = List.of(10, 11, 12);
    private static final int COUNT = 14;
    private static final int PRICE = 20;
    private static final int CATEGORY = 24;
    private static final int BACK = 27;
    private static final int SUBMIT = 31;

    private static final String NO_ITEM = "Click one in your inventory";
    private static final String UNAVAILABLE = "Unavailable: ";
    private static final String HELD = "Held in escrow: ";
    private static final String BALANCE = "Balance: ";
    private static final String CANCEL = "Cancel: unused coins back";
    private static final Pattern QUANTITY = Pattern.compile("Quantity: (\\d{1,18})");
    // Servers up to 2.1.0 put "unavailable" in the name instead of a reason below it.
    private static final Pattern PRESET = Pattern.compile("Quantity (\\d{1,18})( unavailable)?");
    private static final Pattern EACH = Pattern.compile("(?:Price per item|Unit price): (.+)");
    private static final List<String> UNPRICED = List.of("Price per item: not set", "Set unit price");
    private static final Pattern MONEY = Pattern.compile("(\\D*)(\\d[\\d,]*(?:\\.\\d+)?)(\\D*)");

    // Lower than this there is only room to pick an item, which happens with the inventory below a small window.
    private static final int FORM_FROM = 92;
    private static final int ROOMY_ROWS = 140;
    private static final int LARGE_ROWS = 210;
    private static final int WIDE_TERMS = 450;

    private static final int STEP = Ui.Button.SMALL.height;
    private static final int ITEM_ROW = 18;
    private static final int ARROW = 14;
    private static final int COINS = 28;
    private static final int CAPTIONS = 18;
    private static final int MAX_PICTURE = 48;
    private static final int MAX_GLOW = 34;
    private static final int HEADS = 3;
    private static final int HEAD_STEP = 20;
    private static final float HEAD_SCALE = 1.5F;
    private static final int HEADS_WIDTH = 2 * HEAD_STEP + 24;
    private static final int BADGE_WIDTH = 17;
    private static final int BADGE_HEIGHT = 13;
    // Above items at z 150, below tooltips at z 400.
    private static final int OVER_ITEM_Z = 200;

    private enum State {
        READY, WAITING, BUSY
    }

    private record Button(String label, boolean enabled) {
    }

    /** The form as the server sent it, read once per change. Amounts the server does not send are empty. */
    private record Form(Map<Integer, Button> buttons, String item, boolean missing, Money count, @Nullable Money price, State state,
                        String cost, Money total, Money before, Money after, List<String> lack, List<String> problems, List<String> order) {
        @Nullable
        static Form of(List<MenuEntry> entries) {
            Map<Integer, MenuEntry> slots = new HashMap<>();
            entries.forEach(entry -> slots.put(entry.slot(), entry));
            MenuEntry item = slots.get(ITEM);
            MenuEntry submit = slots.get(SUBMIT);
            Matcher count = QUANTITY.matcher(name(slots.get(COUNT)));
            String priceName = name(slots.get(PRICE));
            Matcher each = EACH.matcher(priceName);
            boolean unpriced = UNPRICED.contains(priceName);
            State state = switch (name(submit)) {
                case "Place buy order" -> State.READY;
                case "Choose an item and price" -> State.WAITING;
                case "Processing..." -> State.BUSY;
                default -> null;
            };
            if (item == null || state == null || !count.matches() || !unpriced && !each.matches()) {
                return null;
            }
            List<String> terms = lines(submit);
            String cost = state == State.READY ? fact(terms, HELD) : "";
            if (state == State.READY && cost.isEmpty()) {
                return null;
            }
            // The item's own lore comes first, so only the last line is certain to come from the server.
            List<String> lore = lines(item);
            boolean missing = !lore.isEmpty() && lore.getLast().equals(NO_ITEM);
            List<String> problems = new ArrayList<>();
            if (state == State.WAITING) {
                if (missing) {
                    problems.add("Choose an item in your inventory");
                }
                if (unpriced) {
                    problems.add("Type a price");
                }
                if (problems.isEmpty()) {
                    problems.add("The total is too large");
                }
            }
            String balance = state == State.READY ? fact(terms, BALANCE) : "";
            BigDecimal rest = rest(balance, cost);
            boolean enough = rest != null && rest.signum() >= 0;
            return new Form(buttons(slots, state), MenuPainter.clean(item.name()), missing,
                    new Money(count.group(1), count.group(1).equals("1") ? "item" : "items"), unpriced ? null : Money.of(each.group(1)), state,
                    cost, Money.of(cost), Money.of(balance), enough ? like(rest, balance, cost) : Money.of(""),
                    rest != null && !enough ? lack(like(rest.negate(), cost, balance)) : List.of(), List.copyOf(problems),
                    state == State.READY ? List.of("Place order for " + cost, "Order for " + cost, "Place order")
                            : state == State.BUSY ? List.of(name(submit)) : List.of("Place order"));
        }

        private static Map<Integer, Button> buttons(Map<Integer, MenuEntry> slots, State state) {
            Map<Integer, Button> buttons = new HashMap<>();
            slots.forEach((slot, entry) -> {
                String name = name(entry);
                Matcher preset = PRESET.matcher(name);
                boolean refused = lines(entry).stream().anyMatch(line -> line.startsWith(UNAVAILABLE))
                        || preset.matches() && preset.group(2) != null;
                boolean enabled = switch (slot) {
                    case ITEM -> false;
                    case SUBMIT -> state == State.READY;
                    case BACK -> true;
                    default -> !refused && state != State.BUSY;
                };
                buttons.put(slot, new Button(preset.matches() ? preset.group(1) : name, enabled));
            });
            return Map.copyOf(buttons);
        }

        private static String name(@Nullable MenuEntry entry) {
            return entry == null ? "" : MenuPainter.clean(entry.name());
        }

        private static List<String> lines(MenuEntry entry) {
            return entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
        }

        private static String fact(List<String> lines, String label) {
            return lines.stream().filter(line -> line.startsWith(label)).findFirst().map(line -> line.substring(label.length())).orElse("");
        }

        /** Null for amounts in a form this version cannot read. */
        @Nullable
        private static BigDecimal rest(String balance, String cost) {
            Matcher owned = MONEY.matcher(balance);
            Matcher asked = MONEY.matcher(cost);
            return owned.matches() && asked.matches() && owned.group(1).equals(asked.group(1))
                    ? number(owned).subtract(number(asked)) : null;
        }

        private static BigDecimal number(Matcher money) {
            return new BigDecimal(money.group(2).replace(",", ""));
        }

        /** Written like the larger of the two amounts it comes from. */
        private static Money like(BigDecimal value, String larger, String other) {
            Matcher money = MONEY.matcher(larger);
            boolean whole = value.stripTrailingZeros().scale() <= 0 && !zeroFraction(larger) && !zeroFraction(other);
            String format = (larger.contains(",") ? "%,." : "%.") + (whole ? 0 : value.scale()) + "f";
            return new Money((money.matches() ? money.group(1) : "") + String.format(Locale.ROOT, format, value), unit(value, larger, other));
        }

        /** Empty when the server did not send its word for one, or for more than one. */
        private static String unit(BigDecimal value, String... sent) {
            boolean one = value.compareTo(BigDecimal.ONE) == 0;
            for (String amount : sent) {
                String unit = Money.of(amount).unit();
                if (unit.equals("coin") || unit.equals("coins")) {
                    return one ? "coin" : "coins";
                }
                Matcher money = MONEY.matcher(amount);
                if (money.matches() && one == (number(money).compareTo(BigDecimal.ONE) == 0)) {
                    return unit;
                }
            }
            return "";
        }

        private static List<String> lack(Money missing) {
            String need = "You need " + missing.amount() + " more";
            return missing.unit().isEmpty() ? List.of(need) : List.of(need + " " + missing.unit(), need);
        }

        private static boolean zeroFraction(String amount) {
            Matcher money = MONEY.matcher(amount);
            return money.matches() && money.group(2).matches(".*\\.0+");
        }
    }

    private final ItemStack head = new ItemStack(Items.PLAYER_HEAD);
    private final ItemStack barrel = new ItemStack(Items.BARREL);
    @Nullable
    private Form form;
    private List<Cell> cells = List.of();
    // Only while the form holds the inventory; a smaller window has rows.
    @Nullable
    private FormFrame frame;
    private boolean complete;
    // Nobody should place an order for an amount that has no room on the screen.
    private boolean readable = true;
    private Rect terms = FormFrame.NOWHERE;
    private Rect many = FormFrame.NOWHERE;
    private Rect each = FormFrame.NOWHERE;
    private Rect total = FormFrame.NOWHERE;
    private Rect flow = FormFrame.NOWHERE;
    private Rect summary = FormFrame.NOWHERE;
    private int labelWidth;

    /** Whether this view knows every amount and the order button; anything else keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return Form.of(entries) != null;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        form = Form.of(entries);
        List<Cell> placed = new ArrayList<>();
        frame = form != null && FormFrame.fits(area) ? FormFrame.of(area) : null;
        complete = frame != null || area.height() >= FORM_FROM;
        if (frame != null) {
            arrangeForm(placed, frame);
        } else if (form != null) {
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
    public int press(int slot, int button, boolean shift) {
        if (form == null || shift || cells.stream().noneMatch(cell -> cell.slot() == slot) || !form.buttons().get(slot).enabled()) {
            return NONE;
        }
        // Only a left click pays, also on a server that takes any click.
        return slot == SUBMIT && (button != 0 || !readable) ? NONE : slot;
    }

    @Override
    public void reset() {
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (form != null) {
            new Painter(g, UiFonts.select(font), stacks, pointed, form).draw();
        }
    }

    private void arrangeForm(List<Cell> placed, FormFrame frame) {
        int gap = frame.gap();
        place(placed, ITEM, frame.below());
        place(placed, CATEGORY, frame.category());
        Rect room = frame.terms();
        terms = new Rect(room.x(), room.y(), room.width(), (room.height() - gap) * 11 / 20);
        flow = new Rect(room.x(), terms.bottom() + gap, room.width(), room.bottom() - gap - terms.bottom());

        int sign = terms.width() >= WIDE_TERMS ? 24 : STEP;
        int fields = terms.width() - 2 * Ui.NORMAL - 2 * sign;
        int top = terms.y() + gap + Ui.WIDE;
        int height = terms.bottom() - gap - STEP - Ui.SMALL - top;
        many = new Rect(terms.x() + Ui.NORMAL, top, fields * 32 / 100, height);
        each = new Rect(many.right() + sign, top, many.width(), height);
        total = new Rect(each.right() + sign, top, terms.right() - Ui.NORMAL - each.right() - sign, height);
        place(placed, COUNT, many);
        placePresets(placed, new Rect(many.x(), many.bottom() + Ui.SMALL, many.width(), STEP));
        place(placed, PRICE, each);
        place(placed, BACK, frame.page().back());
        place(placed, SUBMIT, frame.main());
        summary = frame.note();
    }

    private void arrangeRows(List<Cell> placed, Rect area) {
        PageFrame page = PageFrame.of(area);
        int gap = area.height() < ROOMY_ROWS ? Ui.TIGHT : Ui.SMALL;
        int rowHeight = area.height() < LARGE_ROWS ? STEP : Ui.Button.NORMAL.height;
        labelWidth = Math.clamp(area.width() * 28 / 100, 0, 110);
        int categoryWidth = Math.clamp(area.width() * 36 / 100, 0, 150);
        place(placed, ITEM, new Rect(area.x(), area.y(), area.width() - categoryWidth - gap, ITEM_ROW));
        place(placed, CATEGORY, new Rect(area.right() - categoryWidth, area.y(), categoryWidth, ITEM_ROW));

        int y = area.y() + ITEM_ROW + gap;
        if (complete) {
            Rect line = new Rect(area.x() + labelWidth + Ui.SMALL, y, area.width() - labelWidth - Ui.SMALL, rowHeight);
            int presets = Math.min(line.width() / 2, 3 * 40);
            placePresets(placed, new Rect(line.x(), y, presets, rowHeight));
            many = new Rect(line.x() + presets + Ui.TIGHT, y, line.width() - presets - Ui.TIGHT, rowHeight);
            place(placed, COUNT, many);
            y += rowHeight + gap;
            each = new Rect(line.x(), y, line.width(), rowHeight);
            place(placed, PRICE, each);
            y += rowHeight + gap;
        }

        Rect back = page.back();
        Rect submit = page.main(Math.clamp(area.right() - back.right() - gap, 0, 220));
        place(placed, BACK, back);
        // Nobody should place an order for a price that is not on the screen.
        if (complete) {
            place(placed, SUBMIT, submit);
        }
        summary = new Rect(area.x(), y, area.width(), submit.y() - gap - y);
    }

    private void placePresets(List<Cell> placed, Rect line) {
        for (int i = 0; i < PRESETS.size(); i++) {
            int left = i * (line.width() + Ui.TIGHT) / PRESETS.size();
            int right = (i + 1) * (line.width() + Ui.TIGHT) / PRESETS.size() - Ui.TIGHT;
            place(placed, PRESETS.get(i), new Rect(line.x() + left, line.y(), right - left, line.height()));
        }
    }

    private void place(List<Cell> placed, int slot, Rect box) {
        if (form.buttons().containsKey(slot)) {
            placed.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final IntFunction<ItemStack> stacks;
        private final int pointed;
        private final Form shown;
        @Nullable
        private final ItemStack item;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed, Form shown) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
            this.shown = shown;
            this.item = shown.missing() ? null : stacks.apply(ITEM);
        }

        void draw() {
            readable = true;
            if (frame != null) {
                frame.draw(g, font, "What do you want to buy?", "Click what you want more of");
                terms();
                try (Motion.Scope in = Motion.enter(g, flow, 0)) {
                    flow();
                }
            } else if (complete) {
                label(List.of("How many"), many);
                label(List.of("You pay for each", "Price for each", "Price each", "For each"), each);
            }
            try (Motion.Scope in = Motion.enter(g, summary, 1)) {
                if (!complete) {
                    sentences(List.of(shown.missing() ? NO_ITEM : "Close the inventory to set your price"), summary, UiPalette.TEXT);
                } else if (shown.state() == State.WAITING) {
                    sentences(shown.problems(), summary, UiPalette.RED);
                } else if (frame != null) {
                    coins();
                } else {
                    facts();
                }
            }
            // The order button comes last, because every amount before it decides whether it works.
            for (Cell cell : cells) {
                cell(cell.slot(), shown.buttons().get(cell.slot()), new Rect(cell.x(), cell.y(), cell.width(), cell.height()));
            }
        }

        private void cell(int slot, Button button, Rect box) {
            boolean hovered = slot == pointed;
            Look quiet = button.enabled() ? Look.QUIET : Look.OFF;
            switch (slot) {
                case ITEM -> {
                    if (frame != null) {
                        frame.picked(g, font, item, shown.item());
                    } else {
                        FormFrame.item(g, font, box, item, shown.item());
                    }
                }
                case COUNT -> field(button, box, shown.count(), false, hovered);
                case PRICE -> field(button, box, shown.price(), true, hovered);
                case CATEGORY -> Ui.itemButton(g, font, box, stacks.apply(CATEGORY),
                        List.of(button.label(), button.label().substring(button.label().indexOf(":") + 1).strip()), quiet, hovered);
                case BACK -> Ui.back(g, font, box, button.label(), hovered);
                case SUBMIT -> Ui.button(g, font, box, null, shown.order(), button.enabled() && readable ? Look.PRIMARY : Look.OFF, hovered);
                default -> Ui.button(g, font, box, null, List.of(button.label()),
                        button.enabled() && button.label().equals(shown.count().amount()) ? Look.OUTLINED : quiet, hovered);
            }
        }

        private void terms() {
            Ui.card(g, terms, Ui.State.PLAIN, false);
            int y = terms.y() + frame.gap();
            centered(List.of("How many"), many, y, UiPalette.MUTED);
            centered(List.of("You pay for each", "For each"), each, y, UiPalette.MUTED);
            centered(List.of("Total"), total, y, UiPalette.MUTED);
            sign("x", many.right(), each.x());
            sign("=", each.right(), total.x());
            if (shown.cost().isEmpty()) {
                Ui.text(g, font, "-", total, Ui.Type.HERO, Ui.Align.CENTER, UiPalette.MUTED);
            } else {
                readable &= FormFrame.amount(g, font, total, shown.total(), true, null, UiPalette.GOLD);
            }
            if (shown.price() != null && shown.buttons().get(PRICE).enabled()) {
                centered(List.of("Click to type a price", "Click to type"), each, each.bottom() + Ui.SMALL + (STEP - FormFrame.GLYPH) / 2,
                        UiPalette.MUTED);
            }
        }

        private void sign(String value, int left, int right) {
            Ui.text(g, font, value, new Rect(left, many.y(), right - left, many.height()), Ui.Type.TITLE, Ui.Align.CENTER, UiPalette.MUTED);
        }

        private void flow() {
            Ui.card(g, flow, Ui.State.PLAIN, false);
            int pad = Ui.SMALL;
            int captions = flow.bottom() - pad - CAPTIONS;
            int room = captions - Ui.SMALL - flow.y() - pad;
            int height = Math.min(MAX_PICTURE, room);
            int top = flow.y() + pad + (room - height) / 2;
            int middle = top + height / 2;
            int column = flow.width() / 3;
            int first = flow.x() + column / 2;
            int second = flow.x() + flow.width() / 2;
            int third = flow.right() - column / 2;

            int glow = Math.min(MAX_GLOW, height / 2 + pad);
            ShopArt.glow(g, first, middle, glow, UiPalette.GOLD);
            ShopArt.glow(g, second, middle, glow, UiPalette.CYAN);
            ShopArt.glow(g, third, middle, glow, UiPalette.CYAN);
            ShopArt.coins(g, new Rect(first - column / 4, top, column / 2, height));
            for (int i = 0; i < HEADS; i++) {
                int size = Math.round(FormFrame.ICON * HEAD_SCALE);
                ShopArt.item(g, font, head, second - HEADS_WIDTH / 2 + i * HEAD_STEP, middle - size / 2, HEAD_SCALE, 0, 0);
            }
            inbox(third, middle, height);
            CounterArt.arrow(g, arrow((first + second) / 2, middle), UiPalette.MUTED, false);
            CounterArt.arrow(g, arrow((second + third) / 2, middle), UiPalette.MUTED, false);

            caption(List.of("Coins set aside", "Set aside"), first, column, captions);
            caption(List.of("Players bring items", "Players bring it"), second, column, captions);
            caption(List.of("Items in your inbox", "In your inbox"), third, column, captions);
            int left = Math.max(flow.x() + pad, first - font.width(CANCEL) / 2);
            text(Ui.fit(font, CANCEL, flow.right() - pad - left), left, captions + Ui.LINE, UiPalette.MUTED);
        }

        private Rect arrow(int x, int y) {
            return new Rect(x - ARROW / 2, y - ARROW / 2, ARROW, ARROW);
        }

        private void inbox(int x, int middle, int height) {
            float scale = FormFrame.pictureScale(height, 2);
            int size = Math.round(FormFrame.ICON * scale);
            ShopArt.item(g, font, barrel, x - size / 2, middle - size / 2, scale, 0, 0);
            Rect badge = new Rect(x + size / 2 - Ui.SMALL, middle + size / 2 - BADGE_HEIGHT, BADGE_WIDTH, BADGE_HEIGHT);
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            ShopArt.panel(g, badge, UiPalette.BACKDROP, UiPalette.CYAN);
            ShopArt.icon(g, Icon.MAIL, badge.x() + (BADGE_WIDTH - Icon.MAIL.width()) / 2, badge.y() + (BADGE_HEIGHT - Icon.MAIL.height()) / 2, 1,
                    UiPalette.CYAN);
            g.pose().popPose();
        }

        private void caption(List<String> labels, int x, int column, int y) {
            centered(labels, new Rect(x - column / 2 + Ui.TIGHT, y, column - 2 * Ui.TIGHT, FormFrame.GLYPH), y, UiPalette.TEXT);
        }

        private void label(List<String> labels, Rect row) {
            text(Ui.fitting(font, labels, labelWidth), summary.x(), row.y() + (row.height() - FormFrame.GLYPH) / 2, UiPalette.TEXT);
        }

        private void field(Button button, Rect box, @Nullable Money value, boolean coins, boolean hovered) {
            boolean enabled = button.enabled();
            Rect room = FormFrame.field(g, font, box, value == null ? "" : value.amount(), enabled, hovered, coins ? UiPalette.GOLD : UiPalette.CYAN);
            if (value == null) {
                Ui.text(g, font, Ui.fitting(font, List.of("Type a price", "Price?"), room.width()), room, Ui.Type.BODY, Ui.Align.CENTER,
                        enabled ? UiPalette.CYAN : UiPalette.DISABLED);
                return;
            }
            readable &= FormFrame.amount(g, font, room, value, coins, item,
                    !enabled ? UiPalette.DISABLED : coins ? UiPalette.GOLD : UiPalette.TEXT);
        }

        private void coins() {
            if (shown.before().amount().isEmpty()) {
                return;
            }
            int y = summary.y() + (summary.height() - COINS) / 2;
            text(Ui.fit(font, "Your coins", summary.width()), summary.x(), y, UiPalette.MUTED);
            if (!shown.lack().isEmpty()) {
                chip(FormFrame.wording(font, shown.before(), summary.width() - ShopArt.chipWidth(font, Icon.COIN, "")), y + Ui.LINE, UiPalette.MUTED);
                text(lack(summary.width()), summary.x(), y + 2 * Ui.LINE, UiPalette.RED);
                return;
            }
            String before = FormFrame.words(shown.before()).getFirst();
            String rest = FormFrame.words(shown.after()).getFirst();
            // Both amounts have their unit or neither has, so they read as one sum.
            if (Math.max(ShopArt.chipWidth(font, Icon.COIN, before), Icon.RIGHT.width() + Ui.SMALL + font.width(rest)) > summary.width()) {
                before = shown.before().amount();
                rest = shown.after().amount();
            }
            int arrow = summary.x() + ShopArt.chipWidth(font, Icon.COIN, before) + Ui.SMALL;
            boolean beside = arrow + Icon.RIGHT.width() + Ui.SMALL + font.width(rest) <= summary.right();
            int line = beside ? y + Ui.WIDE + Ui.SMALL : y + Ui.LINE;
            chip(before, line, rest.isEmpty() ? UiPalette.GOLD : UiPalette.MUTED);
            int left = beside ? arrow : summary.x();
            int after = left + Icon.RIGHT.width() + Ui.SMALL;
            if (!rest.isEmpty() && after + font.width(rest) <= summary.right()) {
                ShopArt.icon(g, Icon.RIGHT, left, beside ? line : line + Ui.LINE, 1, UiPalette.MUTED);
                text(rest, after, beside ? line : line + Ui.LINE, UiPalette.GOLD);
            }
        }

        private void chip(String value, int y, int color) {
            if (ShopArt.chipWidth(font, Icon.COIN, value) <= summary.width()) {
                ShopArt.chip(g, font, Icon.COIN, value, summary.x(), y, color);
            }
        }

        private void facts() {
            if (shown.cost().isEmpty()) {
                return;
            }
            int y = pair("Total, set aside", new Money(shown.cost(), ""), summary.y(), UiPalette.GOLD);
            readable = y > summary.y();
            if (!shown.lack().isEmpty()) {
                String have = FormFrame.wording(font, shown.before(), summary.width() - font.width(shown.lack().getLast()) - Ui.SMALL);
                y = pair(lack(summary.width() - font.width(have) - Ui.SMALL), new Money(have, ""), y, UiPalette.RED);
            } else if (!shown.before().amount().isEmpty()) {
                y = pair("Your coins", shown.before(), y, UiPalette.MUTED);
                y = shown.after().amount().isEmpty() ? y : pair("After this order", shown.after(), y, UiPalette.GOLD);
            }
            sentences(List.of("Items go to your inbox", CANCEL),
                    new Rect(summary.x(), y, summary.width(), summary.bottom() - y), UiPalette.MUTED);
        }

        private String lack(int room) {
            return Ui.fitting(font, Stream.concat(shown.lack().stream(), Stream.of("Not enough coins", "Not enough")).toList(), room);
        }

        // The amount on the right stays whole, so the words on the left give way. Without room for it the line stays away.
        private int pair(String label, Money amount, int y, int color) {
            String value = FormFrame.wording(font, amount, summary.width() - font.width(label) - Ui.SMALL);
            int width = font.width(value);
            if (y + FormFrame.GLYPH > summary.bottom() || width > summary.width()) {
                return y;
            }
            text(Ui.fit(font, label, summary.width() - width - Ui.SMALL), summary.x(), y, color == UiPalette.RED ? color : UiPalette.MUTED);
            text(value, summary.right() - width, y, color);
            return y + Ui.LINE;
        }

        private void sentences(List<String> said, Rect area, int color) {
            FormFrame.sentences(g, font, said, area, color);
        }

        private void centered(List<String> labels, Rect room, int y, int color) {
            Ui.text(g, font, Ui.fitting(font, labels, room.width()), new Rect(room.x(), y, room.width(), FormFrame.GLYPH), Ui.Type.BODY,
                    Ui.Align.CENTER, color);
        }

        private void text(String value, int left, int top, int color) {
            ShopArt.text(g, font, value, left, top, 1, color);
        }
    }
}
