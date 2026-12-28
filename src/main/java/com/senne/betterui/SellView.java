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
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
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

    private static final int SCENE_WIDTH = 340;
    private static final int SCENE_HEIGHT = 210;
    private static final int SPACED_FROM = 240;
    private static final int TALL_PANEL = 100;
    private static final int TWO_STEP_ROWS = 120;
    // Lower than this there is only room to pick an item, which happens with the inventory below a small window.
    private static final int STEPS_FROM = 110;
    private static final int ROOMY_ROWS = 140;
    private static final int WIDE_FROM = 300;

    private static final int GAP = 4;
    private static final int TIGHT_GAP = 2;
    private static final int WIDE_GAP = 6;
    private static final int STEP_GAP = 3;
    private static final int FOOT_GAP = 8;
    private static final int PADDING = 6;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int CAPITAL = 7;
    private static final int ICON = 16;
    private static final int TITLE = 12;
    private static final int ROW = FlatButton.HEIGHT;
    private static final int LARGE_ROW = 20;
    private static final int ITEM_ROW = 18;
    private static final int ARROW = 14;
    private static final int STOCK_ARROW = 18;
    private static final int EARNINGS = 28;
    private static final int INLINE_CONTROLS = 230;
    private static final int MIN_LABEL = 56;
    private static final int MAX_LABEL = 132;
    private static final int PICTURED_LABEL = 90;
    private static final int PENNED_FIELD = 100;
    private static final int ALL_WITH_NUMBER_FROM = 225;
    private static final int TILE_GAP = 3;
    private static final int MIN_TILE = 40;
    private static final int MAX_TILE_WIDTH = 52;
    private static final int MAX_TILE_HEIGHT = 62;
    private static final int PRICED_TILE = 40;
    // Above items at z 150, below tooltips at z 400.
    private static final int OVER_ITEM_Z = 200;
    private static final float[] AMOUNT_SCALES = {3, 2, 1.5F, 1};
    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);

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
                        String net, List<String> breakdown, List<String> taxed) {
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
            String taken = tax.matches() ? Money.of(tax.group(1)).amount() : "";
            boolean charged = taken.chars().anyMatch(digit -> digit >= '1' && digit <= '9');
            String percent = charged ? new BigDecimal(tax.group(2)).stripTrailingZeros().toPlainString() + "%" : "";
            List<String> breakdown = charged
                    ? List.of(total(totals, GROSS), "-" + taken + " tax (" + percent + ")") : List.of();
            return new Deal(sized(bundle, value(parts, Step.SIZE.value)), Money.of(value(parts, Step.PRICE.value)),
                    sized(stock, value(parts, Step.STOCK.value)), bundle > 1 ? Long.toString(bundle) : "", purchases,
                    purchases > 0 ? List.of(purchased + " of " + bundle, purchased) : List.of(purchased),
                    rest > 0 ? rest + (rest == 1 ? " item" : " items") + " left over" : "",
                    all != null && stock > 0 && count(EVERYTHING, all.name()) == stock,
                    submit != null && !submit.enabled() && !problems.isEmpty(),
                    List.copyOf(said), List.copyOf(problems), List.copyOf(totals), net.isEmpty() ? "" : Money.of(net).amount(), breakdown,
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
    private List<Cell> cells = List.of();
    private boolean scene;
    private int labelWidth;
    private Rect terms = NOWHERE;
    private Rect stock = NOWHERE;
    private Rect shop = NOWHERE;
    private Rect summary = NOWHERE;

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> current, String query, int page) {
        parts.clear();
        current.forEach(entry -> parts.put(entry.slot(), Part.of(entry)));
        deal = Deal.of(parts);
        steps.clear();
        scene = area.width() >= SCENE_WIDTH && area.height() >= SCENE_HEIGHT;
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
    public int press(int slot, int button, boolean shift) {
        Part part = parts.get(slot);
        return shift || part == null || !part.enabled() ? NONE : slot;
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

    private static int padding(Rect panel) {
        return panel.height() >= TALL_PANEL ? 8 : 5;
    }

    private void arrangeScene(List<Cell> placed, Rect area) {
        boolean spaced = area.height() >= SPACED_FROM;
        int gap = spaced ? WIDE_GAP : GAP;
        int head = spaced ? ITEM_ROW : ROW;
        placeHead(placed, area, head, gap);

        int footHeight = Math.clamp(area.height() / 8, EARNINGS, 42);
        int footTop = area.bottom() - footHeight;
        int top = area.y() + head + gap;
        terms = new Rect(area.x(), top, area.width(), (footTop - 2 * gap - top) / 2);
        int below = terms.bottom() + gap;
        stock = new Rect(area.x(), below, Math.clamp(area.width() * 38 / 100, 150, 200), footTop - gap - below);
        int shopLeft = stock.right() + STOCK_ARROW;
        shop = new Rect(shopLeft, below, area.right() - shopLeft, stock.height());

        int pad = padding(terms);
        int side = (terms.width() - 2 * pad - (area.width() >= 450 ? 30 : 22)) / 2;
        placeColumn(placed, Step.SIZE, new Rect(terms.x() + pad, terms.y(), side, terms.height()));
        placeColumn(placed, Step.PRICE, new Rect(terms.right() - pad - side, terms.y(), side, terms.height()));
        int stockPad = padding(stock);
        placeColumn(placed, Step.STOCK, new Rect(stock.x() + stockPad, stock.y(), stock.width() - 2 * stockPad, stock.height()));

        int backWidth = Math.clamp(area.width() / 7, 50, 90);
        int backHeight = Math.min(LARGE_ROW, footHeight);
        int submitWidth = Math.clamp(area.width() * 2 / 5, 120, 220);
        place(placed, BACK, new Rect(area.x(), area.bottom() - backHeight, backWidth, backHeight));
        place(placed, SUBMIT, new Rect(area.right() - submitWidth, footTop, submitWidth, footHeight));
        int left = area.x() + backWidth + FOOT_GAP;
        summary = new Rect(left, footTop, area.right() - submitWidth - FOOT_GAP - left, footHeight);
    }

    private void arrangeRows(List<Cell> placed, Rect area) {
        int height = area.height();
        int gap = height < ROOMY_ROWS ? TIGHT_GAP : GAP;
        int rowHeight = height < SCENE_HEIGHT ? ROW : LARGE_ROW;
        labelWidth = Math.clamp(area.width() - GAP - INLINE_CONTROLS, MIN_LABEL, MAX_LABEL);
        placeHead(placed, area, ITEM_ROW, gap);

        int y = area.y() + ITEM_ROW + gap;
        if (height >= STEPS_FROM) {
            for (Step step : Step.values()) {
                Rect row = new Rect(area.x(), y, area.width(), rowHeight);
                steps.put(step, row);
                placeRow(placed, step, new Rect(row.x() + labelWidth + GAP, y, row.width() - labelWidth - GAP, rowHeight));
                y = row.bottom() + gap;
            }
        }

        int footTop = area.bottom() - rowHeight;
        int backWidth = Math.clamp(area.width() / 5, 0, 96);
        int submitWidth = Math.clamp(area.width() - backWidth - gap, 0, 220);
        place(placed, BACK, new Rect(area.x(), footTop, backWidth, rowHeight));
        // Nobody should list an item on terms that are not on the screen.
        if (!steps.isEmpty()) {
            place(placed, SUBMIT, new Rect(area.right() - submitWidth, footTop, submitWidth, rowHeight));
        }
        summary = new Rect(area.x(), y, area.width(), footTop - gap - y);
    }

    private void placeHead(List<Cell> placed, Rect area, int height, int gap) {
        int categoryWidth = Math.clamp(area.width() * 32 / 100, 0, 150);
        place(placed, ITEM, new Rect(area.x(), area.y(), area.width() - categoryWidth - gap, height));
        place(placed, CATEGORY, new Rect(area.right() - categoryWidth, area.y(), categoryWidth, height));
    }

    private void placeColumn(List<Cell> placed, Step step, Rect column) {
        steps.put(step, column);
        int pad = padding(column);
        int height = column.height() >= TALL_PANEL ? LARGE_ROW : ROW;
        List<Integer> slots = Stream.concat(step.before.stream(), step.after.stream()).toList();
        List<List<Integer>> rows = step == Step.STOCK && column.height() >= TWO_STEP_ROWS
                ? List.of(slots.subList(0, slots.size() - 1), List.of(ALL)) : List.of(slots);
        int y = column.bottom() - pad - rows.size() * (height + GAP);
        int top = column.y() + pad + TITLE;
        place(placed, step.value, new Rect(column.x(), top, column.width(), y - top));
        for (List<Integer> row : rows) {
            spread(placed, row, new Rect(column.x(), y + GAP, column.width(), height));
            y += GAP + height;
        }
    }

    // "All" shares its row only in a low panel, where its number needs more room than the steps.
    private void spread(List<Cell> placed, List<Integer> slots, Rect line) {
        boolean shared = slots.size() > 1 && slots.getLast() == ALL;
        int room = line.width() - (slots.size() - 1) * STEP_GAP - (shared ? line.width() / 3 : 0);
        int width = room / (shared ? slots.size() - 1 : slots.size());
        int left = line.x();
        for (int slot : slots.subList(0, slots.size() - 1)) {
            place(placed, slot, new Rect(left, line.y(), width, line.height()));
            left += width + STEP_GAP;
        }
        place(placed, slots.getLast(), new Rect(left, line.y(), line.right() - left, line.height()));
    }

    private void placeRow(List<Cell> placed, Step step, Rect line) {
        int gap = line.width() < WIDE_FROM ? TIGHT_GAP : GAP;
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

    // The single price step is as wide as the two steps of the other rows, so the columns line up.
    private static int controlWidth(int slot, int room, int gap) {
        int big = Math.clamp(room / 9, 22, 44);
        int small = Math.clamp(room / 11, 16, 44);
        return switch (slot) {
            case 10, 16, 28, 34 -> big;
            case 20, 24 -> big + gap + small;
            case ALL -> room >= ALL_WITH_NUMBER_FROM ? 68 : 26;
            default -> small;
        };
    }

    private void place(List<Cell> placed, int slot, Rect box) {
        if (parts.containsKey(slot)) {
            placed.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final IntFunction<ItemStack> stacks;
        private final int pointed;
        private final boolean missing = needsItem();

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
        }

        void draw() {
            if (scene) {
                panels();
            } else {
                steps.forEach(this::label);
            }
            for (Cell cell : cells) {
                Part part = parts.get(cell.slot());
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                Step step = Step.of(cell.slot());
                if (step != null) {
                    field(step, part, box);
                    continue;
                }
                switch (cell.slot()) {
                    case ITEM -> item(part, box);
                    case CATEGORY -> button(part, part.labels(), box, UiPalette.RAISED, UiPalette.MUTED, false);
                    case BACK -> back(part, box);
                    case SUBMIT -> ShopArt.button(g, font, box, null, part.labels(), part.enabled() ? Look.PRIMARY : Look.OFF,
                            part.slot() == pointed);
                    case ALL -> button(part, part.labels(), box, UiPalette.HOVER, UiPalette.TEXT, deal.everything());
                    default -> button(part, part.labels(), box, UiPalette.HOVER, UiPalette.TEXT, false);
                }
            }
            if (steps.isEmpty()) {
                sentences(List.of(missing ? NO_ITEM : "Close the inventory to set your price"), summary, UiPalette.MUTED);
            } else if (scene) {
                earnings();
            } else {
                totals();
            }
        }

        private void panels() {
            ShopArt.panel(g, terms, UiPalette.RAISED, 0);
            ShopArt.panel(g, stock, UiPalette.RAISED, 0);
            ShopArt.panel(g, shop, UiPalette.RAISED, 0);
            Rect size = steps.get(Step.SIZE);
            Rect price = steps.get(Step.PRICE);
            int fieldMiddle = terms.y() + padding(terms) + TITLE
                    + (terms.height() - 2 * padding(terms) - TITLE - GAP - (terms.height() >= TALL_PANEL ? LARGE_ROW : ROW)) / 2;
            arrow((size.right() + price.x()) / 2, fieldMiddle, UiPalette.MUTED);
            arrow((stock.right() + shop.x()) / 2, stock.y() + stock.height() / 2, UiPalette.CYAN);
            steps.forEach((step, column) -> {
                if (parts.containsKey(step.value)) {
                    String label = fitting(step.labels, column.width());
                    boolean aside = step == Step.STOCK;
                    text(label, aside ? column.x() : column.x() + (column.width() - font.width(label)) / 2, column.y() + padding(column),
                            aside ? UiPalette.TEXT : UiPalette.MUTED);
                }
            });
            purchases();
        }

        private void arrow(int centerX, int centerY, int color) {
            CounterArt.arrow(g, new Rect(centerX - ARROW / 2, centerY - ARROW / 2, ARROW, ARROW), color, false);
        }

        private void purchases() {
            int pad = padding(shop);
            int left = shop.x() + pad;
            int right = shop.right() - pad;
            int y = shop.y() + pad;
            int title = left;
            int tilesTop = y + TITLE;
            if (shop.height() >= TALL_PANEL) {
                ShopArt.item(g, font, barrel, left, y - GAP, 1, 0, 0);
                title += ICON + GAP;
                tilesTop += GAP;
            }
            text("Your shop", title, y, UiPalette.TEXT);
            if (!missing) {
                String count = ShopArt.fitting(font, deal.purchased(), right - title - font.width("Your shop") - GAP);
                text(count, right - font.width(count), y,
                        deal.purchases() == 0 ? UiPalette.RED : deal.blocked() ? UiPalette.MUTED : UiPalette.GREEN);
            }
            int bottom = shop.bottom() - pad;
            if (!missing && !deal.left().isEmpty()) {
                text(fit(deal.left(), right - left), left, bottom - GLYPH, UiPalette.ORANGE);
                bottom -= LINE + TIGHT_GAP;
            }
            tiles(new Rect(left, tilesTop, right - left, bottom - tilesTop));
        }

        private void tiles(Rect room) {
            int height = Math.min(MAX_TILE_HEIGHT, room.height());
            int top = room.y() + (room.height() - height) / 2;
            int fitting = Math.max(1, (room.width() + TILE_GAP) / (MIN_TILE + TILE_GAP));
            boolean empty = missing || deal.purchases() == 0;
            int places = empty ? fitting : (int) Math.min(deal.purchases(), fitting);
            int width = Math.min(MAX_TILE_WIDTH, (room.width() + TILE_GAP) / places - TILE_GAP);
            for (int i = 0; i < places; i++) {
                Rect tile = new Rect(room.x() + i * (width + TILE_GAP), top, width, height);
                if (empty) {
                    ShopArt.dashed(g, tile, UiPalette.BORDER);
                } else if (i == places - 1 && deal.purchases() > places) {
                    more(deal.purchases() - i, tile);
                } else {
                    purchase(tile);
                }
            }
        }

        private void more(long count, Rect tile) {
            ShopArt.panel(g, tile, UiPalette.BACKDROP, UiPalette.BORDER);
            String label = ShopArt.fitting(font, List.of("+" + count, "more"), tile.width() - GAP);
            text(label, tile.x() + (tile.width() - font.width(label)) / 2, tile.y() + (tile.height() - GLYPH) / 2, UiPalette.MUTED);
        }

        private void purchase(Rect tile) {
            ShopArt.panel(g, tile, UiPalette.BACKDROP, deal.blocked() ? UiPalette.BORDER : UiPalette.GREEN);
            Part price = parts.get(Step.PRICE.value);
            String amount = deal.price().amount();
            int chip = ShopArt.chipWidth(font, Icon.COIN, amount);
            boolean priced = price != null && !price.unset() && tile.height() >= PRICED_TILE && chip <= tile.width() - GAP;
            int bottom = tile.bottom() - TIGHT_GAP;
            if (priced) {
                bottom -= LINE;
                ShopArt.chip(g, font, Icon.COIN, amount, tile.x() + (tile.width() - chip) / 2, bottom, UiPalette.GOLD);
            }
            int top = tile.y() + TIGHT_GAP;
            float scale = pictureScale(Math.min(tile.width() - GAP, bottom - top), 2);
            int size = Math.round(ICON * scale);
            int y = top + (bottom - top - size) / 2;
            ShopArt.item(g, font, stacks.apply(ITEM), tile.x() + (tile.width() - size) / 2, y, scale, 0, 0);
            String count = deal.pack();
            if (!count.isEmpty() && font.width(count) <= tile.width() - GAP) {
                g.pose().pushPose();
                g.pose().translate(0, 0, OVER_ITEM_Z);
                text(count, tile.right() - TIGHT_GAP - font.width(count), Math.min(y + size, bottom) - GLYPH, UiPalette.TEXT);
                g.pose().popPose();
            }
        }

        // Half steps keep the pixels of an item even.
        private static float pictureScale(int room, float largest) {
            return Math.clamp(room * 2 / ICON / 2F, 1, largest);
        }

        private void label(Step step, Rect row) {
            if (!parts.containsKey(step.value)) {
                return;
            }
            int left = row.x();
            int room = labelWidth;
            if (labelWidth >= PICTURED_LABEL) {
                int top = row.y() + (row.height() - ICON) / 2;
                switch (step) {
                    case SIZE -> picture(left, top, 1);
                    case PRICE -> ShopArt.icon(g, Icon.COIN, left + (ICON - Icon.COIN.width()) / 2,
                            row.y() + (row.height() - Icon.COIN.height()) / 2, 1, UiPalette.GOLD);
                    case STOCK -> ShopArt.item(g, font, barrel, left, top, 1, 0, 0);
                }
                left += ICON + GAP;
                room -= ICON + GAP;
            }
            text(fitting(step.labels, room), left, row.y() + (row.height() - GLYPH) / 2, UiPalette.TEXT);
        }

        private void item(Part part, Rect box) {
            int left = box.x();
            if (missing) {
                ShopArt.panel(g, box, MenuPainter.alpha(UiPalette.CYAN, 0x30), UiPalette.CYAN);
                left += PADDING;
            } else {
                picture(left, box.y() + (box.height() - ICON) / 2, 1);
                left += ICON + PADDING;
            }
            text(fitting(missing ? List.of("Choose an item in your inventory", part.name()) : List.of(part.name()), box.right() - GAP - left),
                    left, box.y() + (box.height() - GLYPH) / 2, UiPalette.TEXT);
        }

        // The menu shows a glass pane while nothing is chosen, which is not something to sell.
        private void picture(int left, int top, float scale) {
            int size = Math.round(ICON * scale);
            if (missing) {
                ShopArt.dashed(g, new Rect(left, top, size, size), UiPalette.BORDER);
            } else {
                ShopArt.item(g, font, stacks.apply(ITEM), left, top, scale, 0, 0);
            }
        }

        // Dark and outlined with a pen, because a press lets the player type here.
        private void field(Step step, Part part, Rect box) {
            boolean enabled = part.enabled();
            ShopArt.panel(g, box, enabled && part.slot() == pointed ? UiPalette.HOVER : UiPalette.BACKDROP, enabled ? step.edge : UiPalette.BORDER);
            if (scene && !part.reason().isEmpty()) {
                refusal(part.reason(), box);
                return;
            }
            int pen = 0;
            if (enabled && (scene || box.width() >= PENNED_FIELD)) {
                pen = Icon.PEN.width() + GAP;
                ShopArt.icon(g, Icon.PEN, box.right() - pen, scene ? box.y() + GAP : box.y() + (box.height() - Icon.PEN.height()) / 2, 1, step.edge);
            }
            Rect inside = new Rect(box.x() + GAP, box.y(), box.width() - 2 * GAP - pen, box.height());
            Money amount = part.unset() ? new Money("Type a price", "") : deal.amount(step);
            int color = !enabled ? UiPalette.DISABLED : part.unset() ? UiPalette.CYAN : step == Step.PRICE ? UiPalette.GOLD : UiPalette.TEXT;
            boolean shown = scene && amount(step, amount, inside, color, true) || amount(step, amount, inside, color, false);
            if (!shown) {
                text(fit(part.unset() ? NOT_SET : amount.amount(), inside.width()), inside.x(), box.y() + (box.height() - GLYPH) / 2, color);
            }
        }

        private void refusal(String reason, Rect box) {
            List<String> lines = wrap(Character.toUpperCase(reason.charAt(0)) + reason.substring(1), box.width() - 2 * PADDING,
                    Math.max(1, (box.height() - GAP) / LINE));
            int y = box.y() + (box.height() - lines.size() * LINE + LINE - GLYPH) / 2;
            for (String line : lines) {
                text(line, box.x() + (box.width() - font.width(line)) / 2, y, UiPalette.MUTED);
                y += LINE;
            }
        }

        // Draws nothing and answers false when even the bare number does not fit.
        private boolean amount(Step step, Money amount, Rect room, int color, boolean pictured) {
            int coin = Math.clamp((room.height() - LINE) / TITLE, 1, 3);
            float scale = pictureScale(room.height() - GAP, 3);
            int size = !pictured ? 0 : step == Step.PRICE ? Icon.COIN.width() * coin : Math.round(ICON * scale);
            int lead = pictured ? size + FOOT_GAP : 0;
            for (String unit : amount.unit().isEmpty() ? List.of("") : List.of(amount.unit(), "")) {
                int extra = unit.isEmpty() ? 0 : GAP + font.width(unit);
                float large = largest(amount.amount(), room.width() - lead - extra, scene ? room.height() - GAP : GLYPH);
                if (large == 0) {
                    continue;
                }
                int width = (int) Math.ceil(font.width(amount.amount()) * large);
                int left = room.x() + (room.width() - lead - width - extra) / 2;
                if (pictured && step == Step.PRICE) {
                    ShopArt.icon(g, Icon.COIN, left, room.y() + (room.height() - size) / 2, coin, UiPalette.GOLD);
                } else if (pictured) {
                    picture(left, room.y() + (room.height() - size) / 2, scale);
                }
                int y = room.y() + (int) ((room.height() - GLYPH * large) / 2);
                ShopArt.text(g, font, amount.amount(), left + lead, y, large, color);
                if (!unit.isEmpty()) {
                    text(unit, left + lead + width + GAP, y + Math.round(CAPITAL * (large - 1)), step == Step.PRICE ? color : UiPalette.MUTED);
                }
                return true;
            }
            return false;
        }

        private float largest(String value, int room, int height) {
            for (float scale : AMOUNT_SCALES) {
                if (GLYPH * scale <= height && font.width(value) * scale <= room) {
                    return scale;
                }
            }
            return 0;
        }

        private void back(Part part, Rect box) {
            if (!part.name().equals("Back")) {
                button(part, part.labels(), box, UiPalette.RAISED, UiPalette.TEXT, false);
                return;
            }
            panel(part, box, UiPalette.RAISED, false);
            int icon = Icon.BACK.width() + GAP;
            int left = box.x() + (box.width() - icon - font.width(part.name())) / 2;
            int y = box.y() + (box.height() - GLYPH) / 2;
            ShopArt.icon(g, Icon.BACK, left, y, 1, UiPalette.MUTED);
            text(part.name(), left + icon, y, UiPalette.TEXT);
        }

        private void button(Part part, List<String> labels, Rect box, int fill, int color, boolean chosen) {
            panel(part, box, fill, chosen);
            String label = fitting(labels, box.width() - TIGHT_GAP);
            text(label, box.x() + (box.width() - font.width(label)) / 2, box.y() + (box.height() - GLYPH) / 2,
                    part.enabled() ? color : UiPalette.DISABLED);
        }

        private void panel(Part part, Rect box, int fill, boolean chosen) {
            boolean lit = part.enabled() && (chosen || part.slot() == pointed);
            ShopArt.panel(g, box, part.enabled() ? fill : UiPalette.BACKDROP, lit ? UiPalette.CYAN : 0);
        }

        private void earnings() {
            Part submit = parts.get(SUBMIT);
            if (submit == null || !submit.enabled() || deal.net().isEmpty()) {
                sentences(deal.problems(), summary, UiPalette.RED);
                return;
            }
            int y = summary.y() + (summary.height() - EARNINGS) / 2;
            float scale = largest(deal.net(), summary.width() - Icon.COIN.width() * 2 - GAP, ICON);
            if (scale == 0) {
                return;
            }
            int coin = scale >= 2 ? 2 : 1;
            int left = summary.x() + Icon.COIN.width() * coin + GAP;
            int top = y + TITLE;
            ShopArt.icon(g, Icon.COIN, summary.x(), top + (ICON - Icon.COIN.height() * coin) / 2, coin, UiPalette.GOLD);
            ShopArt.text(g, font, deal.net(), left, top + (int) ((ICON - GLYPH * scale) / 2), scale, UiPalette.GOLD);
            left += (int) Math.ceil(font.width(deal.net()) * scale) + LINE;
            int room = summary.right() - left;
            boolean broken = !deal.breakdown().isEmpty() && deal.breakdown().stream().allMatch(line -> font.width(line) <= room);
            for (int i = 0; broken && i < deal.breakdown().size(); i++) {
                text(deal.breakdown().get(i), left, y + LINE + i * LINE, UiPalette.MUTED);
            }
            text(ShopArt.fitting(font, broken ? List.of("You earn if all sells", "You earn") : deal.taxed(), summary.width()),
                    summary.x(), y, UiPalette.MUTED);
        }

        private void totals() {
            Part submit = parts.get(SUBMIT);
            if (submit == null) {
                return;
            }
            boolean fine = submit.enabled() && !deal.said().contains(TOO_LARGE);
            int y = sentences(deal.said(), summary, fine ? UiPalette.TEXT : UiPalette.RED);
            int free = (summary.bottom() - y + LINE - GLYPH) / LINE;
            // The payout after tax is the one total worth showing when they do not all fit.
            List<String> shown = free >= deal.totals().size() ? deal.totals() : free > 0 ? List.of(deal.totals().getLast()) : List.of();
            if (summary.bottom() - y >= shown.size() * LINE + PADDING) {
                y += PADDING;
            }
            for (String total : shown) {
                String amount = value(total);
                int room = summary.width() - font.width(amount) - GAP;
                text(fitting(List.of(total.substring(0, total.indexOf(": "))), room), summary.x(), y, UiPalette.MUTED);
                text(amount, summary.right() - font.width(amount), y, UiPalette.GOLD);
                y += LINE;
            }
        }

        private int sentences(List<String> said, Rect area, int color) {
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
            return y;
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
            List<String> shown = new ArrayList<>(all.subList(0, maxLines - 1));
            shown.add(fit(String.join(" ", all.subList(maxLines - 1, all.size())), room));
            return shown;
        }
    }
}
