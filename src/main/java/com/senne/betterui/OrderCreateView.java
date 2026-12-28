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
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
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

    private static final int SCENE_WIDTH = 340;
    private static final int SCENE_HEIGHT = 210;
    private static final int SPACED_FROM = 240;
    private static final int TALL_PANEL = 100;
    // Lower than this there is only room to pick an item, which happens with the inventory below a small window.
    private static final int FORM_FROM = 92;
    private static final int ROOMY_ROWS = 140;

    private static final int GAP = 4;
    private static final int TIGHT_GAP = 2;
    private static final int WIDE_GAP = 6;
    private static final int STEP_GAP = 3;
    private static final int LEAD = 8;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int CAPITAL = 7;
    private static final int ICON = 16;
    private static final int TITLE = 12;
    private static final int ROW = FlatButton.HEIGHT;
    private static final int LARGE_ROW = 20;
    private static final int ITEM_ROW = 18;
    private static final int ARROW = 14;
    private static final int FOOT = 28;
    private static final int CAPTIONS = 18;
    private static final int MAX_PICTURE = 48;
    private static final int MAX_GLOW = 34;
    private static final int HEADS = 3;
    private static final int HEAD_STEP = 20;
    private static final float HEAD_SCALE = 1.5F;
    private static final int HEADS_WIDTH = 2 * HEAD_STEP + 24;
    private static final int BADGE_WIDTH = 17;
    private static final int BADGE_HEIGHT = 13;
    private static final int PENNED_FIELD = 90;
    // Above items at z 150, below tooltips at z 400.
    private static final int OVER_ITEM_Z = 200;
    private static final float[] LARGE = {3, 2, 1.5F, 1};
    private static final float[] PLAIN = {1};
    private static final float[] SMALL = {0.75F, 0.5F};
    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);

    private enum State {
        READY, WAITING, BUSY
    }

    private enum Picture {
        NONE, COIN, ITEM
    }

    private record Button(String label, boolean enabled) {
    }

    /** The form as the server sent it, read once per change. Amounts the server does not send are empty. */
    private record Form(Map<Integer, Button> buttons, String item, boolean missing, Money count, @Nullable Money price, State state,
                        String cost, Money total, String before, String after, String lack, List<String> problems, List<String> order) {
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
                    cost, Money.of(cost), balance.isEmpty() ? "" : Money.of(balance).amount(), enough ? like(rest, balance, cost) : "",
                    rest != null && !enough ? "You need " + like(rest.negate(), cost, balance) + " more" : "", List.copyOf(problems),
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
        private static String like(BigDecimal value, String larger, String other) {
            Matcher money = MONEY.matcher(larger);
            boolean whole = value.stripTrailingZeros().scale() <= 0 && !zeroFraction(larger) && !zeroFraction(other);
            String format = (larger.contains(",") ? "%,." : "%.") + (whole ? 0 : value.scale()) + "f";
            return (money.matches() ? money.group(1) : "") + String.format(Locale.ROOT, format, value);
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
    private boolean scene;
    private boolean complete;
    private Rect terms = NOWHERE;
    private Rect many = NOWHERE;
    private Rect each = NOWHERE;
    private Rect total = NOWHERE;
    private Rect flow = NOWHERE;
    private Rect summary = NOWHERE;
    private int labelWidth;

    /** Whether this view knows every amount and the order button; anything else keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return Form.of(entries) != null;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        form = Form.of(entries);
        List<Cell> placed = new ArrayList<>();
        if (form != null) {
            scene = area.width() >= SCENE_WIDTH && area.height() >= SCENE_HEIGHT;
            complete = scene || area.height() >= FORM_FROM;
            if (scene) {
                arrangeScene(placed, area);
            } else {
                arrangeRows(placed, area);
            }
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
    public int press(int slot, int button, boolean shift) {
        if (form == null || shift || cells.stream().noneMatch(cell -> cell.slot() == slot) || !form.buttons().get(slot).enabled()) {
            return NONE;
        }
        // Only a left click pays, also on a server that takes any click.
        return slot == SUBMIT && button != 0 ? NONE : slot;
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

    private static int padding(Rect panel) {
        return panel.height() >= TALL_PANEL ? 8 : 5;
    }

    private static int stepHeight(Rect panel) {
        return panel.height() >= TALL_PANEL ? LARGE_ROW : ROW;
    }

    private void arrangeScene(List<Cell> placed, Rect area) {
        boolean spaced = area.height() >= SPACED_FROM;
        int gap = spaced ? WIDE_GAP : GAP;
        int headHeight = spaced ? LARGE_ROW : ROW;
        placeHead(placed, area, headHeight, gap);

        int footHeight = Math.clamp(area.height() / 8, FOOT, 42);
        int footTop = area.bottom() - footHeight;
        int top = area.y() + headHeight + gap;
        terms = new Rect(area.x(), top, area.width(), (footTop - 2 * gap - top) * 11 / 20);
        flow = new Rect(area.x(), terms.bottom() + gap, area.width(), footTop - 2 * gap - terms.bottom());

        int pad = padding(terms);
        int step = stepHeight(terms);
        int sign = signWidth(area.width());
        int room = terms.width() - 2 * pad - 2 * sign;
        int fieldTop = terms.y() + pad + TITLE;
        int fieldHeight = terms.bottom() - pad - step - GAP - fieldTop;
        many = new Rect(terms.x() + pad, fieldTop, room * 43 / 100, fieldHeight);
        each = new Rect(many.right() + sign, fieldTop, room * 32 / 100, fieldHeight);
        int totalLeft = each.right() + sign;
        total = new Rect(totalLeft, fieldTop, terms.right() - pad - totalLeft, fieldHeight);
        place(placed, COUNT, many);
        placePresets(placed, new Rect(many.x(), many.bottom() + GAP, many.width(), step));
        place(placed, PRICE, each);

        int backWidth = Math.clamp(area.width() / 7, 50, 90);
        int backHeight = Math.min(LARGE_ROW, footHeight);
        int submitWidth = Math.clamp(area.width() * 48 / 100, 120, 290);
        place(placed, BACK, new Rect(area.x(), area.bottom() - backHeight, backWidth, backHeight));
        place(placed, SUBMIT, new Rect(area.right() - submitWidth, footTop, submitWidth, footHeight));
        int left = area.x() + backWidth + LEAD;
        summary = new Rect(left, footTop, area.right() - submitWidth - LEAD - left, footHeight);
    }

    private static int signWidth(int width) {
        return width >= 450 ? 24 : 16;
    }

    private void arrangeRows(List<Cell> placed, Rect area) {
        int height = area.height();
        int gap = height < ROOMY_ROWS ? TIGHT_GAP : GAP;
        int rowHeight = height < SCENE_HEIGHT ? ROW : LARGE_ROW;
        labelWidth = Math.clamp(area.width() * 28 / 100, 0, 110);
        placeHead(placed, area, ITEM_ROW, gap);

        int y = area.y() + ITEM_ROW + gap;
        if (complete) {
            Rect line = new Rect(area.x() + labelWidth + GAP, y, area.width() - labelWidth - GAP, rowHeight);
            int presets = Math.min(line.width() / 2, 3 * 40);
            placePresets(placed, new Rect(line.x(), y, presets, rowHeight));
            many = new Rect(line.x() + presets + STEP_GAP, y, line.width() - presets - STEP_GAP, rowHeight);
            place(placed, COUNT, many);
            y += rowHeight + gap;
            each = new Rect(line.x(), y, line.width(), rowHeight);
            place(placed, PRICE, each);
            y += rowHeight + gap;
        }

        int footTop = area.bottom() - rowHeight;
        int backWidth = Math.clamp(area.width() / 5, 0, 96);
        int submitWidth = Math.clamp(area.width() - backWidth - gap, 0, 220);
        place(placed, BACK, new Rect(area.x(), footTop, backWidth, rowHeight));
        // Nobody should place an order for a price that is not on the screen.
        if (complete) {
            place(placed, SUBMIT, new Rect(area.right() - submitWidth, footTop, submitWidth, rowHeight));
        }
        summary = new Rect(area.x(), y, area.width(), footTop - gap - y);
    }

    private void placeHead(List<Cell> placed, Rect area, int height, int gap) {
        int categoryWidth = Math.clamp(area.width() * 36 / 100, 0, 150);
        place(placed, ITEM, new Rect(area.x(), area.y(), area.width() - categoryWidth - gap, height));
        place(placed, CATEGORY, new Rect(area.right() - categoryWidth, area.y(), categoryWidth, height));
    }

    private void placePresets(List<Cell> placed, Rect line) {
        for (int i = 0; i < PRESETS.size(); i++) {
            int left = i * (line.width() + STEP_GAP) / PRESETS.size();
            int right = (i + 1) * (line.width() + STEP_GAP) / PRESETS.size() - STEP_GAP;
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

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed, Form shown) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
            this.shown = shown;
        }

        void draw() {
            if (scene) {
                terms();
                flow();
            } else if (complete) {
                label(List.of("How many"), many);
                label(List.of("You pay for each", "Price for each", "Price each", "For each"), each);
            }
            for (Cell cell : cells) {
                int slot = cell.slot();
                Button button = shown.buttons().get(slot);
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                switch (slot) {
                    case ITEM -> item(box);
                    case COUNT -> field(slot, button, box, shown.count(), UiPalette.CYAN, UiPalette.TEXT, Picture.ITEM);
                    case PRICE -> field(slot, button, box, shown.price(), UiPalette.GOLD, UiPalette.GOLD, Picture.COIN);
                    case CATEGORY -> category(button, box);
                    case BACK -> back(button, box);
                    case SUBMIT -> ShopArt.button(g, font, box, null, shown.order(), button.enabled() ? Look.PRIMARY : Look.OFF, slot == pointed);
                    default -> preset(slot, button, box);
                }
            }
            if (!complete) {
                sentences(List.of(shown.missing() ? NO_ITEM : "Close the inventory to set your price"), summary, UiPalette.MUTED);
            } else if (shown.state() == State.WAITING) {
                sentences(shown.problems(), summary, UiPalette.RED);
            } else if (scene) {
                coins();
            } else {
                facts();
            }
        }

        private void terms() {
            ShopArt.panel(g, terms, UiPalette.RAISED, 0);
            int y = terms.y() + padding(terms);
            centered(List.of("How many"), many, y, UiPalette.MUTED);
            centered(List.of("You pay for each", "For each"), each, y, UiPalette.MUTED);
            centered(List.of("Total"), total, y, UiPalette.MUTED);
            sign("x", many.right(), each.x());
            sign("=", each.right(), total.x());
            if (shown.cost().isEmpty()) {
                amount(new Money("-", ""), total, UiPalette.MUTED, Picture.NONE);
            } else {
                amount(shown.total(), total, UiPalette.GOLD, Picture.COIN);
            }
            if (shown.price() != null && shown.buttons().get(PRICE).enabled()) {
                centered(List.of("Click to type a price", "Click to type"), each, each.bottom() + GAP + (stepHeight(terms) - GLYPH) / 2,
                        UiPalette.MUTED);
            }
        }

        private void sign(String value, int left, int right) {
            int width = font.width(value) * 2;
            ShopArt.text(g, font, value, left + (right - left - width) / 2, many.y() + (many.height() - 2 * GLYPH) / 2, 2, UiPalette.MUTED);
        }

        private void flow() {
            ShopArt.panel(g, flow, UiPalette.RAISED, 0);
            int pad = padding(flow) - 1;
            int captions = flow.bottom() - pad - CAPTIONS;
            int room = captions - GAP - flow.y() - pad;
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
                int size = Math.round(ICON * HEAD_SCALE);
                ShopArt.item(g, font, head, second - HEADS_WIDTH / 2 + i * HEAD_STEP, middle - size / 2, HEAD_SCALE, 0, 0);
            }
            inbox(third, middle, height);
            CounterArt.arrow(g, arrow((first + second) / 2, middle), UiPalette.MUTED, false);
            CounterArt.arrow(g, arrow((second + third) / 2, middle), UiPalette.MUTED, false);

            caption(List.of("Coins set aside", "Set aside"), first, column, captions);
            caption(List.of("Players bring items", "Players bring it"), second, column, captions);
            caption(List.of("Items in your inbox", "In your inbox"), third, column, captions);
            int left = Math.max(flow.x() + pad, first - font.width(CANCEL) / 2);
            text(fit(CANCEL, flow.right() - pad - left), left, captions + LINE, UiPalette.MUTED);
        }

        private Rect arrow(int x, int y) {
            return new Rect(x - ARROW / 2, y - ARROW / 2, ARROW, ARROW);
        }

        private void inbox(int x, int middle, int height) {
            float scale = pictureScale(height, 2);
            int size = Math.round(ICON * scale);
            ShopArt.item(g, font, barrel, x - size / 2, middle - size / 2, scale, 0, 0);
            Rect badge = new Rect(x + size / 2 - GAP, middle + size / 2 - BADGE_HEIGHT, BADGE_WIDTH, BADGE_HEIGHT);
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            ShopArt.panel(g, badge, UiPalette.BACKDROP, UiPalette.CYAN);
            ShopArt.icon(g, Icon.MAIL, badge.x() + (BADGE_WIDTH - Icon.MAIL.width()) / 2, badge.y() + (BADGE_HEIGHT - Icon.MAIL.height()) / 2, 1,
                    UiPalette.CYAN);
            g.pose().popPose();
        }

        private void caption(List<String> labels, int x, int column, int y) {
            centered(labels, new Rect(x - column / 2 + TIGHT_GAP, y, column - 2 * TIGHT_GAP, GLYPH), y, UiPalette.TEXT);
        }

        private void label(List<String> labels, Rect row) {
            int left = cells.getFirst().x();
            text(fitting(labels, labelWidth), left, row.y() + (row.height() - GLYPH) / 2, UiPalette.TEXT);
        }

        private void item(Rect box) {
            int left = box.x();
            if (shown.missing()) {
                ShopArt.panel(g, box, MenuPainter.alpha(UiPalette.CYAN, 0x30), UiPalette.CYAN);
                left += WIDE_GAP;
            } else {
                ShopArt.item(g, font, stacks.apply(ITEM), left, box.y() + (box.height() - ICON) / 2, 1, 0, 0);
                left += ICON + WIDE_GAP;
            }
            int room = box.right() - GAP - left;
            if (!shown.missing() && box.height() >= LARGE_ROW && font.width(shown.item()) * 1.5F <= room) {
                ShopArt.text(g, font, shown.item(), left, box.y() + GAP, 1.5F, UiPalette.TEXT);
                return;
            }
            text(fitting(shown.missing() ? List.of("Choose an item in your inventory", shown.item()) : List.of(shown.item()), room),
                    left, box.y() + (box.height() - GLYPH) / 2, UiPalette.TEXT);
        }

        private void category(Button button, Rect box) {
            panel(CATEGORY, button, box, UiPalette.RAISED);
            int left = box.x() + TIGHT_GAP;
            ShopArt.item(g, font, stacks.apply(CATEGORY), left, box.y() + (box.height() - ICON) / 2, 1, 0, 0);
            left += ICON + GAP;
            String name = button.label();
            text(fitting(List.of(name, name.substring(name.indexOf(": ") < 0 ? 0 : name.indexOf(": ") + 2)), box.right() - TIGHT_GAP - left),
                    left, box.y() + (box.height() - GLYPH) / 2, button.enabled() ? UiPalette.TEXT : UiPalette.DISABLED);
        }

        private void preset(int slot, Button button, Rect box) {
            boolean chosen = button.label().equals(shown.count().amount());
            panel(slot, button, box, chosen ? UiPalette.CYAN : UiPalette.HOVER);
            int color = !button.enabled() ? UiPalette.DISABLED : chosen ? UiPalette.BACKDROP : UiPalette.TEXT;
            centered(List.of(button.label()), box, box.y() + (box.height() - GLYPH) / 2, color);
        }

        private void back(Button button, Rect box) {
            panel(BACK, button, box, UiPalette.RAISED);
            int icon = Icon.BACK.width() + GAP;
            String name = fit(button.label(), box.width() - icon - TIGHT_GAP);
            int left = box.x() + (box.width() - icon - font.width(name)) / 2;
            int y = box.y() + (box.height() - GLYPH) / 2;
            ShopArt.icon(g, Icon.BACK, left, y, 1, UiPalette.MUTED);
            text(name, left + icon, y, UiPalette.TEXT);
        }

        private void panel(int slot, Button button, Rect box, int fill) {
            ShopArt.panel(g, box, button.enabled() ? fill : UiPalette.BACKDROP, button.enabled() && slot == pointed ? UiPalette.CYAN : 0);
        }

        // Dark and outlined with a pen, because a press lets the player type here.
        private void field(int slot, Button button, Rect box, @Nullable Money value, int edge, int color, Picture picture) {
            boolean enabled = button.enabled();
            ShopArt.panel(g, box, enabled && slot == pointed ? UiPalette.HOVER : UiPalette.BACKDROP, enabled ? edge : UiPalette.BORDER);
            int pen = 0;
            if (enabled && (scene || box.width() >= PENNED_FIELD)) {
                pen = Icon.PEN.width() + GAP;
                ShopArt.icon(g, Icon.PEN, box.right() - pen, scene ? box.y() + GAP : box.y() + (box.height() - Icon.PEN.height()) / 2, 1, edge);
            }
            Rect inside = new Rect(box.x() + GAP, box.y(), box.width() - 2 * GAP - pen, box.height());
            if (value == null) {
                String ask = fitting(List.of("Type a price", "Price?"), inside.width());
                centered(List.of(ask), inside, box.y() + (box.height() - GLYPH) / 2, enabled ? UiPalette.CYAN : UiPalette.DISABLED);
                return;
            }
            amount(value, inside, enabled ? color : UiPalette.DISABLED, scene ? picture : Picture.NONE);
        }

        // Leaves out the unit and the picture before the number gets small, because a number is never cut.
        private void amount(Money value, Rect room, int color, Picture picture) {
            float[] scales = scene ? LARGE : PLAIN;
            // The coin already says what the number is.
            boolean unit = !value.unit().isEmpty() && picture != Picture.COIN;
            boolean drawn = unit && amount(value, room, color, picture, scales)
                    || amount(new Money(value.amount(), ""), room, color, picture, scales)
                    || unit && amount(value, room, color, Picture.NONE, scales)
                    || amount(new Money(value.amount(), ""), room, color, Picture.NONE, scales)
                    || amount(new Money(value.amount(), ""), room, color, Picture.NONE, SMALL);
            if (!drawn) {
                text(fit(value.amount(), room.width()), room.x(), room.y() + (room.height() - GLYPH) / 2, color);
            }
        }

        private boolean amount(Money value, Rect room, int color, Picture picture, float[] scales) {
            int coin = Math.clamp((room.height() - LINE) / TITLE, 1, 2);
            float itemScale = pictureScale(room.height() - GAP, 3);
            int size = switch (picture) {
                case NONE -> 0;
                case COIN -> Icon.COIN.width() * coin;
                case ITEM -> Math.round(ICON * itemScale);
            };
            int lead = picture == Picture.NONE ? 0 : size + (picture == Picture.COIN ? WIDE_GAP : LEAD);
            int extra = value.unit().isEmpty() ? 0 : GAP + font.width(value.unit());
            float scale = largest(value.amount(), room.width() - lead - extra, scene ? room.height() - GAP : GLYPH, scales);
            if (scale == 0) {
                return false;
            }
            int width = (int) Math.ceil(font.width(value.amount()) * scale);
            int left = room.x() + (room.width() - lead - width - extra) / 2;
            int pictureTop = room.y() + (room.height() - size) / 2;
            switch (picture) {
                case NONE -> {
                }
                case COIN -> ShopArt.icon(g, Icon.COIN, left, pictureTop, coin, color);
                case ITEM -> picture(left, pictureTop, itemScale);
            }
            int y = room.y() + (int) ((room.height() - GLYPH * scale) / 2);
            ShopArt.text(g, font, value.amount(), left + lead, y, scale, color);
            if (extra > 0) {
                int unitColor = color == UiPalette.TEXT ? UiPalette.MUTED : color;
                text(value.unit(), left + lead + width + GAP, y + Math.round(CAPITAL * (scale - 1)), unitColor);
            }
            return true;
        }

        // The menu shows a glass pane while nothing is chosen, which is not something to order.
        private void picture(int left, int top, float scale) {
            int size = Math.round(ICON * scale);
            if (shown.missing()) {
                ShopArt.dashed(g, new Rect(left, top, size, size), UiPalette.BORDER);
            } else {
                ShopArt.item(g, font, stacks.apply(ITEM), left, top, scale, 0, 0);
            }
        }

        // Half steps keep the pixels of an item even.
        private static float pictureScale(int room, float most) {
            return Math.clamp(room * 2 / ICON / 2F, 1, most);
        }

        private float largest(String value, int room, int height, float[] scales) {
            for (float scale : scales) {
                if (GLYPH * scale <= height && font.width(value) * scale <= room) {
                    return scale;
                }
            }
            return 0;
        }

        private void coins() {
            if (shown.before().isEmpty()) {
                return;
            }
            int y = summary.y() + (summary.height() - FOOT) / 2;
            text(fit("Your coins", summary.width()), summary.x(), y, UiPalette.MUTED);
            if (!shown.lack().isEmpty()) {
                chip(shown.before(), y + LINE, UiPalette.MUTED);
                text(fitting(List.of(shown.lack(), "Not enough coins", "Not enough"), summary.width()), summary.x(), y + 2 * LINE, UiPalette.RED);
                return;
            }
            int arrow = summary.x() + ShopArt.chipWidth(font, Icon.COIN, shown.before()) + GAP;
            int after = arrow + Icon.RIGHT.width() + GAP;
            if (shown.after().isEmpty() || after + font.width(shown.after()) <= summary.right()) {
                int line = y + TITLE + GAP;
                chip(shown.before(), line, shown.after().isEmpty() ? UiPalette.GOLD : UiPalette.MUTED);
                if (!shown.after().isEmpty()) {
                    ShopArt.icon(g, Icon.RIGHT, arrow, line, 1, UiPalette.MUTED);
                    text(shown.after(), after, line, UiPalette.GOLD);
                }
                return;
            }
            chip(shown.before(), y + LINE, UiPalette.MUTED);
            if (Icon.RIGHT.width() + GAP + font.width(shown.after()) <= summary.width()) {
                ShopArt.icon(g, Icon.RIGHT, summary.x(), y + 2 * LINE, 1, UiPalette.MUTED);
                text(shown.after(), summary.x() + Icon.RIGHT.width() + GAP, y + 2 * LINE, UiPalette.GOLD);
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
            int y = pair("Total, set aside", shown.cost(), summary.y(), UiPalette.GOLD);
            if (!shown.lack().isEmpty()) {
                y = pair(shown.lack(), shown.before(), y, UiPalette.RED);
            } else if (!shown.before().isEmpty()) {
                y = pair("Your coins", shown.before(), y, UiPalette.MUTED);
                y = shown.after().isEmpty() ? y : pair("After this order", shown.after(), y, UiPalette.GOLD);
            }
            sentences(List.of("Items go to your inbox", CANCEL),
                    new Rect(summary.x(), y, summary.width(), summary.bottom() - y), UiPalette.MUTED);
        }

        // The amount on the right stays whole, so the words on the left give way.
        private int pair(String label, String value, int y, int color) {
            if (y + GLYPH > summary.bottom()) {
                return y;
            }
            int width = font.width(value);
            text(fit(label, summary.width() - width - GAP), summary.x(), y, color == UiPalette.RED ? color : UiPalette.MUTED);
            text(fit(value, summary.width()), Math.max(summary.x(), summary.right() - width), y, color);
            return y + LINE;
        }

        private void sentences(List<String> said, Rect area, int color) {
            int capacity = (area.height() + LINE - GLYPH) / LINE;
            int y = area.y();
            for (int i = 0; i < said.size() && capacity > 0; i++) {
                List<String> wrapped = wrap(said.get(i), area.width(), Math.max(1, capacity - (said.size() - 1 - i)));
                for (String line : wrapped) {
                    text(line, area.x(), y, color);
                    y += LINE;
                }
                capacity -= wrapped.size();
            }
        }

        private void centered(List<String> labels, Rect room, int y, int color) {
            String label = fitting(labels, room.width());
            text(label, room.x() + (room.width() - font.width(label)) / 2, y, color);
        }

        private void text(String value, int left, int top, int color) {
            ShopArt.text(g, font, value, left, top, 1, color);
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
            List<String> lines = new ArrayList<>(all.subList(0, maxLines - 1));
            lines.add(fit(String.join(" ", all.subList(maxLines - 1, all.size())), room));
            return lines;
        }
    }
}
