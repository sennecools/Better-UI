package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** "Sell an item" with six rows: the item, three amounts with quick steps, what buyers will pay and get, and the list button. */
final class SellView implements MenuView {
    private static final int NONE = -1;
    private static final int ITEM = 4;
    private static final int CATEGORY = 40;
    private static final int BACK = 45;
    private static final int SUBMIT = 49;

    private static final String NO_ITEM = "Click one in your inventory";
    private static final String OFFER = "Buyers pay ";
    private static final String TOO_LARGE = "Total is too large";
    private static final String UNAVAILABLE = "Unavailable: ";
    private static final String NOT_SET = "not set";
    private static final List<String> TOTALS = List.of("Gross: ", "Tax: ", "Net payout: ");
    // The unit of an amount or the number behind "All", which the tooltip still shows.
    private static final Pattern EXTRA = Pattern.compile(" (?:\\D+|\\(.*)$");

    private static final int STACKED_FROM = 210;
    private static final int LARGE_FROM = 280;
    private static final int SPACED_FROM = 140;
    // Lower than this there is only room to pick an item, which happens with the inventory below a small window.
    private static final int STEPS_FROM = 110;
    private static final int WIDE_FROM = 300;
    private static final int GAP = 4;
    private static final int TIGHT_GAP = 2;
    private static final int ROW = FlatButton.HEIGHT;
    private static final int LARGE_ROW = 20;
    private static final int ITEM_ROW = 18;
    private static final int MIN_ITEM_CARD = 24;
    private static final int MAX_ITEM_CARD = 40;
    private static final int LARGE_ITEM_CARD = 36;
    private static final int MIN_STEP_CARD = 32;
    private static final int MAX_STEP_CARD = 52;
    private static final int INLINE_CONTROLS = 230;
    private static final int MIN_LABEL = 56;
    private static final int MAX_LABEL = 132;
    private static final int ALL_WITH_NUMBER_FROM = 225;
    private static final int PADDING = 6;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int ICON = 16;

    private enum Step {
        SIZE(2, List.of("Items per purchase", "Per purchase", "Per buy"), "What a buyer gets each time", List.of(10, 11), 13, List.of(15, 16)),
        PRICE(3, List.of("Price per purchase", "Price"), "What a buyer pays each time", List.of(20), 22, List.of(24)),
        STOCK(4, List.of("Put in stock", "Stock"), "Taken from your inventory", List.of(28, 29), 31, List.of(33, 34, 35));

        private final int number;
        private final List<String> labels;
        private final String hint;
        private final List<Integer> before;
        private final int value;
        private final List<Integer> after;

        Step(int number, List<String> labels, String hint, List<Integer> before, int value, List<Integer> after) {
            this.number = number;
            this.labels = labels;
            this.hint = hint;
            this.before = before;
            this.value = value;
            this.after = after;
        }
    }

    private final Map<Integer, MenuEntry> entries = new HashMap<>();
    private final Map<Step, Rect> steps = new EnumMap<>(Step.class);
    private List<Cell> cells = List.of();
    private Rect summary = new Rect(0, 0, 0, 0);
    private boolean stacked;
    private int labelWidth;

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> current, String query, int page) {
        entries.clear();
        current.forEach(entry -> entries.put(entry.slot(), entry));
        steps.clear();
        int height = area.height();
        stacked = height >= STACKED_FROM;
        labelWidth = Math.clamp(area.width() - GAP - INLINE_CONTROLS, MIN_LABEL, MAX_LABEL);
        int gap = height < SPACED_FROM ? TIGHT_GAP : GAP;

        List<Cell> placed = new ArrayList<>();
        int itemHeight = stacked ? Math.clamp(height / 8, MIN_ITEM_CARD, MAX_ITEM_CARD) : ITEM_ROW;
        int categoryWidth = Math.clamp(area.width() * 32 / 100, 0, 150);
        place(placed, ITEM, new Rect(area.x(), area.y(), area.width() - categoryWidth - gap, itemHeight));
        place(placed, CATEGORY, new Rect(area.right() - categoryWidth, area.y(), categoryWidth, itemHeight));

        int y = area.y() + itemHeight + gap;
        if (height >= STEPS_FROM) {
            int stepHeight = stacked ? Math.clamp((height - 70) / 5, MIN_STEP_CARD, MAX_STEP_CARD) : ROW;
            for (Step step : Step.values()) {
                Rect row = new Rect(area.x(), y, area.width(), stepHeight);
                steps.put(step, row);
                placeStep(placed, step, controls(row));
                y = row.bottom() + gap;
            }
        }

        int footHeight = height >= LARGE_FROM ? LARGE_ROW : ROW;
        int footTop = area.bottom() - footHeight;
        int backWidth = Math.clamp(area.width() / 5, 0, 96);
        int submitWidth = Math.clamp(area.width() - backWidth - gap, 0, 220);
        place(placed, BACK, new Rect(area.x(), footTop, backWidth, footHeight));
        // Nobody should list an item on terms that are not on the screen.
        if (!steps.isEmpty()) {
            place(placed, SUBMIT, new Rect(area.right() - submitWidth, footTop, submitWidth, footHeight));
        }
        summary = new Rect(area.x(), y, area.width(), footTop - gap - y);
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
        MenuEntry entry = entries.get(slot);
        return shift || entry == null || !enabled(entry) ? NONE : slot;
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
        MenuEntry item = entries.get(ITEM);
        return item == null || lines(item).getLast().equals(NO_ITEM);
    }

    private static boolean enabled(MenuEntry entry) {
        return switch (entry.slot()) {
            case ITEM -> false;
            case SUBMIT -> lines(entry).stream().anyMatch(line -> line.startsWith(OFFER));
            default -> reason(entry).isEmpty();
        };
    }

    private static String reason(MenuEntry entry) {
        return lines(entry).stream().filter(line -> line.startsWith(UNAVAILABLE)).findFirst()
                .map(line -> line.substring(UNAVAILABLE.length())).orElse("");
    }

    // Never empty, so the last line always exists.
    private static List<String> lines(MenuEntry entry) {
        List<String> lines = entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
        return lines.isEmpty() ? List.of("") : lines;
    }

    private static String value(String name) {
        return name.substring(name.indexOf(": ") < 0 ? 0 : name.indexOf(": ") + 2);
    }

    private Rect controls(Rect row) {
        if (!stacked) {
            return new Rect(row.x() + labelWidth + GAP, row.y(), row.width() - labelWidth - GAP, row.height());
        }
        int height = row.height() >= LARGE_ROW + GLYPH + 3 * GAP ? LARGE_ROW : ROW;
        return new Rect(row.x() + PADDING, row.bottom() - cardPadding(row, height) - height, row.width() - 2 * PADDING, height);
    }

    private static int cardPadding(Rect row, int controlHeight) {
        return (row.height() - GLYPH - controlHeight) / 3;
    }

    private void placeStep(List<Cell> placed, Step step, Rect line) {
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
            case 35 -> room >= ALL_WITH_NUMBER_FROM ? 68 : 26;
            default -> small;
        };
    }

    private void place(List<Cell> placed, int slot, Rect box) {
        if (entries.containsKey(slot)) {
            placed.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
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
            steps.forEach((step, row) -> {
                if (entries.get(step.value) instanceof MenuEntry entry) {
                    label(step, entry, row);
                }
            });
            for (Cell cell : cells) {
                MenuEntry entry = entries.get(cell.slot());
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                String name = MenuPainter.clean(entry.name());
                switch (cell.slot()) {
                    case ITEM -> item(name, box);
                    case 13 -> field(entry, value(name) + (value(name).equals("1") ? " item" : " items"), box, UiPalette.TEXT);
                    case 31 -> field(entry, value(name), box, UiPalette.TEXT);
                    case 22 -> field(entry, value(name), box, UiPalette.GOLD);
                    case CATEGORY -> button(entry, List.of(name, value(name)), box, false);
                    case BACK -> button(entry, MenuLabels.button(name, List.of()), box, false);
                    case SUBMIT -> button(entry, List.of(name), box, true);
                    default -> button(entry, List.of(name, EXTRA.matcher(name).replaceFirst("")), box, false);
                }
            }
            if (steps.isEmpty()) {
                sentences(List.of(needsItem() ? NO_ITEM : "Close the inventory for steps 2 to 4"), summary, UiPalette.MUTED);
            } else if (entries.get(SUBMIT) instanceof MenuEntry submit) {
                summary(submit);
            }
        }

        private void label(Step step, MenuEntry entry, Rect row) {
            if (!stacked) {
                numbered(step.number, step.labels, row.x(), row.y() + (row.height() - GLYPH) / 2, labelWidth);
                return;
            }
            UiPalette.tile(g, row.x(), row.y(), row.width(), row.height(), false);
            int left = row.x() + PADDING;
            int y = row.y() + cardPadding(row, controls(row).height());
            int room = row.width() - 2 * PADDING;
            int used = numbered(step.number, step.labels, left, y, room);
            String reason = reason(entry);
            String hint = reason.isEmpty() ? step.hint : Character.toUpperCase(reason.charAt(0)) + reason.substring(1);
            if (used + 2 * GAP + font.width(hint) <= room) {
                text(hint, left + room - font.width(hint), y, UiPalette.MUTED);
            }
        }

        private int numbered(int number, List<String> labels, int left, int y, int room) {
            String digit = Integer.toString(number);
            int indent = font.width(digit) + GAP;
            String label = fitting(labels, room - indent);
            text(digit, left, y, UiPalette.CYAN);
            text(label, left + indent, y, UiPalette.TEXT);
            return indent + font.width(label);
        }

        private void item(String name, Rect box) {
            boolean missing = needsItem();
            UiPalette.tile(g, box.x(), box.y(), box.width(), box.height(), false);
            if (missing) {
                g.fill(box.x(), box.y(), box.right(), box.bottom(), MenuPainter.alpha(UiPalette.CYAN, 0x30));
            }
            int scale = box.height() >= LARGE_ITEM_CARD ? 2 : 1;
            int size = ICON * scale;
            int inset = Math.min(GAP, (box.height() - size) / 2);
            int top = box.y() + (box.height() - size) / 2;
            if (missing) {
                g.fill(box.x() + inset, top, box.x() + inset + size, top + size, UiPalette.BACKDROP);
            } else {
                icon(stacks.apply(ITEM), box.x() + inset, top, scale);
            }
            int left = box.x() + inset + size + PADDING;
            int room = box.right() - GAP - left;
            if (box.height() < MIN_ITEM_CARD) {
                numbered(1, missing ? List.of("Choose an item in your inventory", name) : List.of(name), left,
                        box.y() + (box.height() - GLYPH) / 2, room);
                return;
            }
            int y = box.y() + (box.height() - GLYPH - LINE) / 2;
            numbered(1, List.of(name), left, y, room);
            text(fitting(missing ? List.of(NO_ITEM, "Click one below") : List.of("Click another inventory item to change", "Click another to change"),
                    room), left, y + LINE, UiPalette.MUTED);
        }

        // Dark and outlined, because a press lets the player type here.
        private void field(MenuEntry entry, String value, Rect box, int color) {
            boolean enabled = enabled(entry);
            g.fill(box.x(), box.y(), box.right(), box.bottom(), UiPalette.BACKDROP);
            g.renderOutline(box.x(), box.y(), box.width(), box.height(),
                    enabled && entry.slot() == pointed ? UiPalette.CYAN : UiPalette.BORDER);
            boolean unset = value.equals(NOT_SET);
            int y = box.y() + (box.height() - GLYPH) / 2;
            String shown = fitting(unset ? List.of("Type a price", NOT_SET) : List.of(value, EXTRA.matcher(value).replaceFirst("")),
                    box.width() - GAP);
            int width = font.width(shown);
            text(shown, box.x() + (box.width() - width) / 2, y, !enabled ? UiPalette.DISABLED : unset ? UiPalette.CYAN : color);
            String hint = "Type";
            int hintWidth = font.width(hint);
            if (enabled && !unset && width + 2 * (hintWidth + 2 * PADDING) <= box.width()) {
                text(hint, box.right() - PADDING - hintWidth, y, UiPalette.DISABLED);
            }
        }

        private void button(MenuEntry entry, List<String> labels, Rect box, boolean primary) {
            boolean enabled = enabled(entry);
            if (enabled) {
                ShopView.button(g, box, primary, entry.slot() == pointed);
            } else {
                g.fill(box.x(), box.y(), box.right(), box.bottom(), UiPalette.PANEL_TOP);
            }
            String label = fitting(labels, box.width() - GAP);
            text(label, box.x() + (box.width() - font.width(label)) / 2, box.y() + (box.height() - GLYPH) / 2,
                    !enabled ? UiPalette.DISABLED : primary ? UiPalette.BACKDROP : UiPalette.TEXT);
        }

        private void summary(MenuEntry submit) {
            Rect inside = summary;
            if (stacked) {
                UiPalette.tile(g, summary.x(), summary.y(), summary.width(), summary.height(), false);
                inside = new Rect(summary.x() + PADDING, summary.y() + GAP, summary.width() - 2 * PADDING, summary.height() - 2 * GAP);
            }
            boolean ready = enabled(submit);
            List<String> said = new ArrayList<>();
            List<String> totals = new ArrayList<>();
            for (String line : lines(submit)) {
                (TOTALS.stream().anyMatch(line::startsWith) ? totals : said).add(line);
            }
            int y = sentences(said, inside, ready && !said.contains(TOO_LARGE) ? UiPalette.TEXT : UiPalette.RED);
            int free = (inside.bottom() - y + LINE - GLYPH) / LINE;
            // The payout after tax is the one total worth showing when they do not all fit.
            List<String> shown = free >= totals.size() ? totals : free > 0 ? List.of(totals.getLast()) : List.of();
            if (inside.bottom() - y >= shown.size() * LINE + PADDING) {
                y += PADDING;
            }
            for (String total : shown) {
                String amount = value(total);
                int room = inside.width() - font.width(amount) - GAP;
                text(fitting(List.of(total.substring(0, total.indexOf(": "))), room), inside.x(), y, UiPalette.MUTED);
                text(amount, inside.right() - font.width(amount), y, UiPalette.GOLD);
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

        private void icon(ItemStack stack, int left, int top, int scale) {
            g.pose().pushPose();
            // Items sit at z 150, so a scaled icon is pulled back to stay below tooltips at z 400.
            g.pose().translate(left, top, -150F * (scale - 1));
            g.pose().scale(scale, scale, scale);
            g.renderItem(stack, 0, 0);
            // No count: next to the amounts below it would read as the stock.
            g.renderItemDecorations(font, stack, 0, 0, "");
            g.pose().popPose();
        }

        private void text(String value, int left, int top, int color) {
            g.drawString(font, value, left, top, color, false);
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
