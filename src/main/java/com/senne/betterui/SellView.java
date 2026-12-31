package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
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

/** "Sell an item" with six rows: what a buyer gets and pays, the stock, the purchases that makes, the payout and the list button. */
final class SellView implements MenuView {
    private static final int NONE = -1;
    private static final int ITEM = 4;
    private static final int ALL = 35;
    private static final int CATEGORY = 40;
    private static final int BACK = 45;
    private static final int SUBMIT = 49;

    private static final String NO_ITEM = "Click one in your inventory";
    private static final String OFFER = "Buyers pay ";
    private static final String TOO_LARGE = "Total is too large";
    private static final String UNAVAILABLE = "Unavailable: ";
    private static final String NOT_SET = "not set";
    private static final String ONE_AT_A_TIME = "sold one at a time";
    private static final String GROSS = "Gross: ";
    private static final String TAX = "Tax: ";
    private static final String NET = "Net payout: ";
    private static final List<String> TOTALS = List.of(GROSS, TAX, NET);
    // The unit of an amount or the number behind "All", which the tooltip still shows.
    private static final Pattern EXTRA = Pattern.compile(" (?:\\D+|\\(.*)$");
    private static final Pattern COUNT = Pattern.compile("(\\d{1,18})(?: items?)?");
    private static final Pattern EVERYTHING = Pattern.compile("All \\((\\d{1,18})\\)");
    private static final Pattern SPLIT = Pattern.compile("You put in \\d+ items? = \\d+ purchases?.*");
    private static final Pattern TAXED = Pattern.compile("(.+) \\((\\d+(?:\\.\\d+)?)%\\)");

    // Lower than this there is only room to pick an item, which happens with the inventory below a small window.
    private static final int STEPS_FROM = 110;
    private static final int ROOMY_ROWS = 140;
    private static final int LARGE_ROWS = 210;
    private static final int WIDE_FROM = 300;
    private static final int TWO_STEP_ROWS = 92;
    private static final int PICTURED_SHOP = 100;

    private static final int STEP = Ui.Button.SMALL.height;
    private static final int ITEM_ROW = 18;
    private static final int ARROW = 14;
    private static final int EARNINGS = 28;
    private static final int INLINE_CONTROLS = 230;
    private static final int MIN_LABEL = 56;
    private static final int MAX_LABEL = 132;
    private static final int PICTURED_LABEL = 90;
    private static final int LEAST_PRICE = 84;
    private static final int ALL_WITH_NUMBER_FROM = 225;
    private static final int MIN_TILE = 40;
    private static final int MAX_TILE_WIDTH = 52;
    private static final int MAX_TILE_HEIGHT = 62;
    private static final int PRICED_TILE = 40;
    private static final int ONLY_FIELD = 240;
    // Above items at z 150, below tooltips at z 400.
    private static final int OVER_ITEM_Z = 200;

    private enum Step {
        SIZE(List.of("A buyer gets", "Buyer gets", "Gets"), UiPalette.CYAN, List.of(10, 11), 13, List.of(15, 16)),
        PRICE(List.of("and pays"), UiPalette.GOLD, List.of(20), 22, List.of(24)),
        STOCK(List.of("Put in your shop", "In your shop", "In shop"), UiPalette.CYAN, List.of(28, 29), 31, List.of(33, 34, ALL));

        private final List<String> labels;
        private final int edge;
        private final List<Integer> before;
        private final int value;
        private final List<Integer> after;

        Step(List<String> labels, int edge, List<Integer> before, int value, List<Integer> after) {
            this.labels = labels;
            this.edge = edge;
            this.before = before;
            this.value = value;
            this.after = after;
        }

        @Nullable
        static Step of(int slot) {
            return switch (slot) {
                case 13 -> SIZE;
                case 22 -> PRICE;
                case 31 -> STOCK;
                default -> null;
            };
        }
    }

    /** One slot as the server sent it, read once per change. */
    private record Part(int slot, String name, String value, List<String> labels, List<String> lines, String reason, boolean enabled) {
        static Part of(MenuEntry entry) {
            String name = MenuPainter.clean(entry.name());
            List<String> lines = entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
            String reason = lines.stream().filter(line -> line.startsWith(UNAVAILABLE)).findFirst()
                    .map(line -> line.substring(UNAVAILABLE.length())).orElse("");
            boolean enabled = switch (entry.slot()) {
                case ITEM -> false;
                case SUBMIT -> lines.stream().anyMatch(line -> line.startsWith(OFFER));
                default -> reason.isEmpty();
            };
            String value = SellView.value(name);
            List<String> labels = switch (entry.slot()) {
                case CATEGORY -> List.of(name, value);
                case SUBMIT -> List.of(name);
                default -> List.of(name, EXTRA.matcher(name).replaceFirst(""));
            };
            return new Part(entry.slot(), name, value, labels, lines, reason, enabled);
        }

        boolean unset() {
            return value.equals(NOT_SET);
        }
    }

    /** What the terms add up to. The payout is empty when the server sends none. */
    private record Deal(Money size, Money price, Money stock, String pack, long purchases, List<String> purchased, String left,
                        boolean everything, boolean blocked, List<String> said, List<String> problems, List<String> totals,
                        Money net, List<String> breakdown, List<String> shorter, List<String> taxed) {
        static final Deal NOTHING = of(Map.of());

        static Deal of(Map<Integer, Part> parts) {
            long bundle = count(COUNT, value(parts, Step.SIZE.value));
            long stock = count(COUNT, value(parts, Step.STOCK.value));
            boolean counted = bundle > 0 && stock > 0;
            long purchases = counted ? stock / bundle : 0;
            long rest = purchases > 0 ? stock % bundle : 0;
            String purchased = purchases + (purchases == 1 ? " purchase" : " purchases");
            Part all = parts.get(ALL);
            List<String> said = new ArrayList<>();
            List<String> problems = new ArrayList<>();
            List<String> totals = new ArrayList<>();
            Part submit = parts.get(SUBMIT);
            for (String line : submit == null ? List.<String>of() : submit.lines()) {
                if (TOTALS.stream().anyMatch(line::startsWith)) {
                    totals.add(line);
                    continue;
                }
                said.add(line);
                if (!line.startsWith(OFFER) && !SPLIT.matcher(line).matches()) {
                    problems.add(line);
                }
            }
            String net = total(totals, NET);
            Matcher tax = TAXED.matcher(total(totals, TAX));
            Money taken = Money.of(tax.matches() ? tax.group(1) : "");
            boolean charged = taken.amount().chars().anyMatch(digit -> digit >= '1' && digit <= '9');
            String percent = charged ? new BigDecimal(tax.group(2)).stripTrailingZeros().toPlainString() + "%" : "";
            List<List<String>> breakdowns = Stream.of(FormFrame.words(taken).getFirst(), taken.amount())
                    .map(amount -> charged ? List.of(total(totals, GROSS), "-" + amount + " tax (" + percent + ")") : List.<String>of()).toList();
            return new Deal(sized(bundle, value(parts, Step.SIZE.value)), Money.of(value(parts, Step.PRICE.value)),
                    sized(stock, value(parts, Step.STOCK.value)), bundle > 1 ? Long.toString(bundle) : "", purchases,
                    purchases > 0 ? List.of(purchased + " of " + bundle, purchased) : List.of(purchased),
                    rest > 0 ? rest + (rest == 1 ? " item" : " items") + " left over" : "",
                    all != null && stock > 0 && count(EVERYTHING, all.name()) == stock,
                    submit != null && !submit.enabled() && !problems.isEmpty(),
                    List.copyOf(said), List.copyOf(problems), List.copyOf(totals), Money.of(net),
                    breakdowns.getFirst(), breakdowns.getLast(),
                    charged ? List.of("You earn after " + percent + " tax", "You earn") : List.of("You earn"));
        }

        private static String value(Map<Integer, Part> parts, int slot) {
            Part part = parts.get(slot);
            return part == null ? "" : part.value();
        }

        private static String total(List<String> totals, String label) {
            return totals.stream().filter(line -> line.startsWith(label)).findFirst().map(line -> line.substring(label.length())).orElse("");
        }

        private static long count(Pattern pattern, String value) {
            Matcher number = pattern.matcher(value);
            return number.matches() ? Long.parseLong(number.group(1)) : NONE;
        }

        private static Money sized(long count, String value) {
            return count < 0 ? new Money(value, "") : new Money(Long.toString(count), count == 1 ? "item" : "items");
        }

        Money amount(Step step) {
            return switch (step) {
                case SIZE -> size;
                case PRICE -> price;
                case STOCK -> stock;
            };
        }
    }

    private final ItemStack barrel = new ItemStack(Items.BARREL);
    private final Map<Integer, Part> parts = new HashMap<>();
    private final Map<Step, Rect> steps = new EnumMap<>(Step.class);
    private Deal deal = Deal.NOTHING;
    // An item that is sold one at a time only needs a price.
    private boolean single;
    private List<Cell> cells = List.of();
    // Only while the form holds the inventory; a smaller window has rows.
    @Nullable
    private FormFrame frame;
    private int labelWidth;
    // Nobody should list an item for a price that has no room on the screen.
    private boolean readable = true;
    private Rect terms = FormFrame.NOWHERE;
    private Rect shop = FormFrame.NOWHERE;
    private Rect summary = FormFrame.NOWHERE;

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> current, String query, int page) {
        parts.clear();
        current.forEach(entry -> parts.put(entry.slot(), Part.of(entry)));
        deal = Deal.of(parts);
        single = parts.containsKey(Step.SIZE.value) && parts.get(Step.SIZE.value).reason().equals(ONE_AT_A_TIME);
        steps.clear();
        frame = FormFrame.fits(area) ? FormFrame.of(area) : null;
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
    public int press(int slot, int button, boolean shift) {
        Part part = parts.get(slot);
        return shift || part == null || !part.enabled() || slot == SUBMIT && !readable ? NONE : slot;
    }

    @Override
    public void reset() {
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        new Painter(g, UiFonts.select(font), stacks, pointed).draw();
    }

    // The item's own lore comes first, so only the last line is certain to come from the server.
    boolean needsItem() {
        Part item = parts.get(ITEM);
        return item == null || !item.lines().isEmpty() && item.lines().getLast().equals(NO_ITEM);
    }

    private static String value(String name) {
        int colon = name.indexOf(": ");
        return colon < 0 ? name : name.substring(colon + 2);
    }

    private void arrangeForm(List<Cell> placed, FormFrame form) {
        int gap = form.gap();
        place(placed, ITEM, form.hint());
        place(placed, CATEGORY, form.category());
        Rect room = form.terms();
        int height = (room.height() - gap) / 2;
        terms = new Rect(room.x(), room.y(), room.width(), height);
        shop = new Rect(room.x(), room.bottom() - height, room.width(), height);

        if (single) {
            int width = Math.min(terms.width() - 2 * Ui.NORMAL, ONLY_FIELD);
            placeColumn(placed, Step.PRICE, new Rect(terms.x() + (terms.width() - width) / 2, terms.y() + gap, width, height - 2 * gap));
        } else {
            int side = (terms.width() - 2 * Ui.NORMAL - 2 * Ui.SMALL - ARROW) / 2;
            placeColumn(placed, Step.SIZE, new Rect(terms.x() + Ui.NORMAL, terms.y() + gap, side, height - 2 * gap));
            placeColumn(placed, Step.PRICE, new Rect(terms.right() - Ui.NORMAL - side, terms.y() + gap, side, height - 2 * gap));
            placeColumn(placed, Step.STOCK, form.below());
        }
        place(placed, BACK, form.page().back());
        place(placed, SUBMIT, form.main());
        summary = form.note();
    }

    private void arrangeRows(List<Cell> placed, Rect area) {
        PageFrame page = PageFrame.of(area);
        int gap = area.height() < ROOMY_ROWS ? Ui.TIGHT : Ui.SMALL;
        int rowHeight = area.height() < LARGE_ROWS ? STEP : Ui.Button.NORMAL.height;
        labelWidth = Math.clamp(area.width() - Ui.SMALL - INLINE_CONTROLS, MIN_LABEL, MAX_LABEL);
        int categoryWidth = Math.clamp(area.width() * 32 / 100, 0, 150);
        place(placed, ITEM, new Rect(area.x(), area.y(), area.width() - categoryWidth - gap, ITEM_ROW));
        place(placed, CATEGORY, new Rect(area.right() - categoryWidth, area.y(), categoryWidth, ITEM_ROW));

        int y = area.y() + ITEM_ROW + gap;
        if (area.height() >= STEPS_FROM) {
            for (Step step : single ? List.of(Step.PRICE) : List.of(Step.values())) {
                Rect row = new Rect(area.x(), y, area.width(), rowHeight);
                steps.put(step, row);
                placeRow(placed, step, new Rect(row.x() + labelWidth + Ui.SMALL, y, row.width() - labelWidth - Ui.SMALL, rowHeight));
                y = row.bottom() + gap;
            }
        }

        Rect back = page.back();
        Rect submit = page.main(Math.clamp(area.right() - back.right() - gap, 0, 220));
        place(placed, BACK, back);
        // Nobody should list an item on terms that are not on the screen.
        if (!steps.isEmpty()) {
            place(placed, SUBMIT, submit);
        }
        summary = new Rect(area.x(), y, area.width(), submit.y() - gap - y);
    }

    private void placeColumn(List<Cell> placed, Step step, Rect column) {
        steps.put(step, column);
        List<Integer> slots = Stream.concat(step.before.stream(), step.after.stream()).toList();
        List<List<Integer>> rows = step == Step.STOCK && column.height() >= TWO_STEP_ROWS
                ? List.of(slots.subList(0, slots.size() - 1), List.of(ALL)) : List.of(slots);
        int y = column.bottom() - rows.size() * (STEP + Ui.SMALL);
        int top = column.y() + Ui.WIDE;
        place(placed, step.value, new Rect(column.x(), top, column.width(), y - top));
        for (List<Integer> row : rows) {
            spread(placed, row, new Rect(column.x(), y + Ui.SMALL, column.width(), STEP));
            y += Ui.SMALL + STEP;
        }
    }

    // "All" shares its row only in a low panel, where its number needs more room than the steps.
    private void spread(List<Cell> placed, List<Integer> slots, Rect line) {
        boolean shared = slots.size() > 1 && slots.getLast() == ALL;
        int room = line.width() - (slots.size() - 1) * Ui.TIGHT - (shared ? line.width() * 3 / 10 : 0);
        int width = room / (shared ? slots.size() - 1 : slots.size());
        int left = line.x();
        for (int slot : slots.subList(0, slots.size() - 1)) {
            place(placed, slot, new Rect(left, line.y(), width, line.height()));
            left += width + Ui.TIGHT;
        }
        place(placed, slots.getLast(), new Rect(left, line.y(), line.right() - left, line.height()));
    }

    private void placeRow(List<Cell> placed, Step step, Rect line) {
        int gap = line.width() < WIDE_FROM ? Ui.TIGHT : Ui.SMALL;
        int left = line.x();
        for (int slot : step.before) {
            int width = controlWidth(slot, line.width(), gap);
            place(placed, slot, new Rect(left, line.y(), width, line.height()));
            left += width + gap;
        }
        int right = line.right() - step.after.stream().mapToInt(slot -> controlWidth(slot, line.width(), gap) + gap).sum();
        place(placed, step.value, new Rect(left, line.y(), right - left, line.height()));
        for (int slot : step.after) {
            int width = controlWidth(slot, line.width(), gap);
            place(placed, slot, new Rect(right + gap, line.y(), width, line.height()));
            right += gap + width;
        }
    }

    // The single price step is as wide as the two steps of the other rows, unless a long price needs the room.
    private static int controlWidth(int slot, int room, int gap) {
        int big = Math.clamp(room / 9, 26, 44);
        int small = Math.clamp(room / 11, 20, 44);
        return switch (slot) {
            case 10, 16, 28, 34 -> big;
            case 20, 24 -> Math.min(big + gap + small, Math.max(small, (room - LEAST_PRICE) / 2 - gap));
            case ALL -> room >= ALL_WITH_NUMBER_FROM ? 68 : 26;
            default -> small;
        };
    }

    private List<String> labels(Step step) {
        return single ? List.of("A buyer pays", "Buyer pays", "Price") : step.labels;
    }

    private void place(List<Cell> placed, int slot, Rect box) {
        if (parts.containsKey(slot)) {
            placed.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final int pointed;
        private final boolean missing = needsItem();
        @Nullable
        private final ItemStack item;
        private final ItemStack category;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.pointed = pointed;
            this.item = missing ? null : stacks.apply(ITEM);
            this.category = parts.containsKey(CATEGORY) ? stacks.apply(CATEGORY) : ItemStack.EMPTY;
        }

        void draw() {
            readable = true;
            if (frame != null) {
                frame.draw(g, font, "Sell an item", "");
                panels(frame);
            } else {
                steps.forEach(this::label);
            }
            for (Cell cell : cells) {
                Part part = parts.get(cell.slot());
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                boolean hovered = part.slot() == pointed;
                Step step = Step.of(cell.slot());
                if (step != null) {
                    field(step, part, box, hovered);
                    continue;
                }
                switch (cell.slot()) {
                    case ITEM -> FormFrame.item(g, font, box, item, part.name());
                    case CATEGORY -> Ui.itemButton(g, font, box, category, part.labels(), part.enabled() ? Look.QUIET : Look.OFF, hovered);
                    case BACK -> Ui.back(g, font, box, part.name(), hovered);
                    case SUBMIT -> Ui.button(g, font, box, null, part.labels(), part.enabled() && readable ? Look.PRIMARY : Look.OFF,
                            hovered);
                    default -> Ui.button(g, font, box, null, part.labels(), !part.enabled() ? Look.OFF
                            : cell.slot() == ALL && deal.everything() ? Look.OUTLINED : Look.QUIET, hovered);
                }
            }
            try (Motion.Scope in = Motion.enter(g, summary, 1)) {
                if (steps.isEmpty()) {
                    sentences(List.of(missing ? NO_ITEM : "Close the inventory to set your price"), UiPalette.TEXT);
                } else if (frame != null) {
                    earnings();
                } else {
                    totals();
                }
            }
        }

        private void panels(FormFrame form) {
            Ui.card(g, terms, Ui.State.PLAIN, false);
            if (single) {
                FormFrame.sentences(g, font, List.of("Sold one at a time, so you only set a price."), form.below(), UiPalette.MUTED);
            } else {
                Rect size = steps.get(Step.SIZE);
                arrow(terms.x() + terms.width() / 2, size.y() + (size.height() - Ui.NORMAL) / 2, ARROW, UiPalette.MUTED);
            }
            arrow((form.side().right() + shop.x()) / 2, shop.y() + shop.height() / 2, Ui.WIDE, UiPalette.CYAN);
            steps.forEach((step, column) -> {
                if (parts.containsKey(step.value)) {
                    boolean aside = step == Step.STOCK;
                    Ui.text(g, font, Ui.fitting(font, labels(step), column.width()), new Rect(column.x(), column.y(), column.width(), FormFrame.GLYPH),
                            Ui.Type.BODY, aside ? Ui.Align.LEFT : Ui.Align.CENTER, aside ? UiPalette.TEXT : UiPalette.MUTED);
                }
            });
            try (Motion.Scope in = Motion.enter(g, shop, 0)) {
                Ui.card(g, shop, Ui.State.PLAIN, false);
                purchases(form.gap());
            }
        }

        private void arrow(int centerX, int centerY, int size, int color) {
            CounterArt.arrow(g, new Rect(centerX - size / 2, centerY - size / 2, size, size), color, false);
        }

        private void purchases(int pad) {
            int left = shop.x() + Ui.NORMAL;
            int right = shop.right() - Ui.NORMAL;
            int y = shop.y() + pad;
            int title = left;
            int tilesTop = y + Ui.WIDE;
            if (shop.height() >= PICTURED_SHOP) {
                ShopArt.item(g, font, barrel, left, y - Ui.SMALL, 1, 0, 0);
                title += FormFrame.ICON + Ui.SMALL;
                tilesTop += Ui.SMALL;
            }
            text("Your shop", title, y, UiPalette.TEXT);
            if (!missing) {
                String count = ShopArt.fitting(font, single ? List.of("1 item") : deal.purchased(), right - title - font.width("Your shop") - Ui.SMALL);
                text(count, right - font.width(count), y,
                        deal.purchases() == 0 ? UiPalette.RED : deal.blocked() ? UiPalette.MUTED : UiPalette.GREEN);
            }
            int bottom = shop.bottom() - pad;
            if (!missing && !deal.left().isEmpty()) {
                text(Ui.fit(font, deal.left(), right - left), left, bottom - FormFrame.GLYPH, UiPalette.ORANGE);
                bottom -= Ui.WIDE;
            }
            tiles(new Rect(left, tilesTop, right - left, bottom - tilesTop));
        }

        private void tiles(Rect room) {
            int height = Math.min(MAX_TILE_HEIGHT, room.height());
            int top = room.y() + (room.height() - height) / 2;
            int fitting = Math.max(1, (room.width() + Ui.SMALL) / (MIN_TILE + Ui.SMALL));
            boolean empty = missing || deal.purchases() == 0;
            int places = empty ? fitting : (int) Math.min(deal.purchases(), fitting);
            int width = Math.min(MAX_TILE_WIDTH, (room.width() + Ui.SMALL) / places - Ui.SMALL);
            for (int i = 0; i < places; i++) {
                Rect tile = new Rect(room.x() + i * (width + Ui.SMALL), top, width, height);
                if (empty) {
                    ShopArt.dashed(g, tile, UiPalette.BORDER);
                } else if (i == places - 1 && deal.purchases() > places) {
                    Ui.card(g, tile, Ui.State.FIELD, false);
                    Ui.text(g, font, ShopArt.fitting(font, List.of("+" + (deal.purchases() - i), "more"), tile.width() - Ui.SMALL), tile,
                            Ui.Type.BODY, Ui.Align.CENTER, UiPalette.MUTED);
                } else {
                    purchase(tile);
                }
            }
        }

        private void purchase(Rect tile) {
            ShopArt.panel(g, tile, UiPalette.BACKDROP, deal.blocked() ? UiPalette.BORDER : UiPalette.GREEN);
            Part price = parts.get(Step.PRICE.value);
            int room = tile.width() - Ui.SMALL;
            String amount = FormFrame.wording(font, deal.price(), room - ShopArt.chipWidth(font, Icon.COIN, ""));
            int chip = ShopArt.chipWidth(font, Icon.COIN, amount);
            boolean priced = price != null && !price.unset() && tile.height() >= PRICED_TILE && chip <= room;
            int bottom = tile.bottom() - Ui.TIGHT;
            if (priced) {
                bottom -= Ui.LINE;
                ShopArt.chip(g, font, Icon.COIN, amount, tile.x() + (tile.width() - chip) / 2, bottom, UiPalette.GOLD);
            }
            int top = tile.y() + Ui.TIGHT;
            float scale = FormFrame.pictureScale(Math.min(tile.width() - Ui.SMALL, bottom - top), 2);
            int size = Math.round(FormFrame.ICON * scale);
            int y = top + (bottom - top - size) / 2;
            FormFrame.picture(g, font, item, tile.x() + (tile.width() - size) / 2, y, scale);
            String count = deal.pack();
            if (!count.isEmpty() && font.width(count) <= tile.width() - Ui.SMALL) {
                g.pose().pushPose();
                g.pose().translate(0, 0, OVER_ITEM_Z);
                text(count, tile.right() - Ui.TIGHT - font.width(count), Math.min(y + size, bottom) - FormFrame.GLYPH, UiPalette.TEXT);
                g.pose().popPose();
            }
        }

        private void label(Step step, Rect row) {
            if (!parts.containsKey(step.value)) {
                return;
            }
            int lead = 0;
            if (labelWidth >= PICTURED_LABEL) {
                int top = row.y() + (row.height() - FormFrame.ICON) / 2;
                switch (step) {
                    case SIZE -> FormFrame.picture(g, font, item, row.x(), top, 1);
                    case PRICE -> ShopArt.icon(g, Icon.COIN, row.x() + (FormFrame.ICON - Icon.COIN.width()) / 2,
                            row.y() + (row.height() - Icon.COIN.height()) / 2, 1, UiPalette.GOLD);
                    case STOCK -> ShopArt.item(g, font, barrel, row.x(), top, 1, 0, 0);
                }
                lead = FormFrame.ICON + Ui.SMALL;
            }
            text(Ui.fitting(font, labels(step), labelWidth - lead), row.x() + lead, row.y() + (row.height() - FormFrame.GLYPH) / 2, UiPalette.TEXT);
        }

        private void field(Step step, Part part, Rect box, boolean hovered) {
            boolean enabled = part.enabled();
            Money amount = part.unset() ? new Money("Type a price", "") : deal.amount(step);
            Rect room = FormFrame.field(g, font, box, amount.amount(), enabled, hovered, step.edge);
            if (frame != null && !part.reason().isEmpty()) {
                refusal(part.reason(), room);
            } else if (part.unset()) {
                Ui.text(g, font, Ui.fitting(font, List.of(amount.amount(), NOT_SET), room.width()), room, Ui.Type.BODY, Ui.Align.CENTER,
                        enabled ? UiPalette.CYAN : UiPalette.DISABLED);
            } else {
                boolean coins = step == Step.PRICE;
                readable &= FormFrame.amount(g, font, room, amount, coins, item,
                        !enabled ? UiPalette.DISABLED : coins ? UiPalette.GOLD : UiPalette.TEXT);
            }
        }

        private void refusal(String reason, Rect room) {
            List<String> lines = Ui.wrap(font, Character.toUpperCase(reason.charAt(0)) + reason.substring(1), room.width(),
                    Math.max(1, (room.height() - Ui.SMALL) / Ui.LINE));
            int y = room.y() + (room.height() - lines.size() * Ui.LINE) / 2;
            for (String line : lines) {
                Ui.text(g, font, line, new Rect(room.x(), y, room.width(), Ui.LINE), Ui.Type.BODY, Ui.Align.CENTER, UiPalette.TEXT);
                y += Ui.LINE;
            }
        }

        private void earnings() {
            Part submit = parts.get(SUBMIT);
            if (submit == null || !submit.enabled() || deal.net().amount().isEmpty()) {
                sentences(deal.problems(), UiPalette.RED);
                return;
            }
            int y = summary.y() + (summary.height() - EARNINGS) / 2;
            int largest = payoutWidth(FormFrame.words(deal.net()).getFirst());
            List<String> breakdown = largest <= besides(deal.breakdown()) ? deal.breakdown()
                    : payoutWidth(deal.net().amount()) <= besides(deal.shorter()) ? deal.shorter() : List.of();
            Rect line = new Rect(summary.x(), y + Ui.WIDE, besides(breakdown), Ui.Type.TITLE.height());
            if (!FormFrame.coins(g, font, deal.net(), line, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.GOLD)) {
                return;
            }
            int beside = line.x() + Math.min(largest, line.width()) + Ui.NORMAL;
            for (int i = 0; i < breakdown.size(); i++) {
                text(breakdown.get(i), beside, y + Ui.LINE + i * Ui.LINE, UiPalette.MUTED);
            }
            text(Ui.fitting(font, !breakdown.isEmpty() ? List.of("You earn if all sells", "You earn") : deal.taxed(), summary.width()),
                    summary.x(), y, UiPalette.MUTED);
        }

        private int payoutWidth(String amount) {
            return 2 * (Icon.COIN.width() + Ui.SMALL + font.width(amount));
        }

        /** The room for the payout with these lines beside it. */
        private int besides(List<String> lines) {
            return lines.isEmpty() ? summary.width()
                    : summary.width() - Ui.NORMAL - lines.stream().mapToInt(font::width).max().orElse(0);
        }

        private void totals() {
            Part submit = parts.get(SUBMIT);
            if (submit == null) {
                return;
            }
            boolean fine = submit.enabled() && !deal.said().contains(TOO_LARGE);
            int y = sentences(deal.said(), fine ? UiPalette.TEXT : UiPalette.RED);
            int free = (summary.bottom() - y + Ui.TIGHT) / Ui.LINE;
            // The payout after tax is the one total worth showing when they do not all fit.
            List<String> shown = free >= deal.totals().size() ? deal.totals() : free > 0 ? List.of(deal.totals().getLast()) : List.of();
            if (summary.bottom() - y >= shown.size() * Ui.LINE + Ui.NORMAL) {
                y += Ui.NORMAL;
            }
            for (String total : shown) {
                String amount = value(total);
                int room = summary.width() - font.width(amount) - Ui.SMALL;
                text(Ui.fit(font, total.substring(0, total.indexOf(": ")), room), summary.x(), y, UiPalette.MUTED);
                text(amount, summary.right() - font.width(amount), y, UiPalette.GOLD);
                y += Ui.LINE;
            }
        }

        private int sentences(List<String> said, int color) {
            return FormFrame.sentences(g, font, said, summary, color);
        }

        private void text(String value, int left, int top, int color) {
            ShopArt.text(g, font, value, left, top, 1, color);
        }
    }
}
