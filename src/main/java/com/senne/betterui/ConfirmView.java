package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The last step of a purchase or sale: how many items, for how much, what changed and why it is not possible. */
final class ConfirmView implements MenuView {
    private static final int NONE = -1;
    private static final int ITEM = 13;
    private static final String CONFIRM = "Confirm";
    private static final String PROCESSING = "Processing...";

    private static final int MAX_WIDTH = 320;
    private static final int LARGE_FROM = 190;
    private static final int ROOMY_FROM = 230;
    private static final int LARGE_BUTTON = 20;
    private static final int LARGE_GAP = 6;
    private static final int GAP = 4;
    private static final int LINE = 10;
    private static final int ROOMY_LINE = 14;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int STRIP = ICON + 2 * GAP;
    private static final int MAX_LINES = 2;
    private static final String ELLIPSIS = "...";

    // A minor fact is left out first when a low window has no room for all of them.
    record Fact(String label, String value, int color, boolean minor) {
    }

    /** What the player agrees to. The last amount line is the server's; the item's own lore above it can look the same. */
    record Deal(String name, List<String> notices, List<Fact> facts, String reason) {
        private static final Pattern AMOUNT = Pattern.compile("(Buying|Selling): (\\d+)(?: items?)?( \\(\\d+ purchases?\\))?");
        private static final String UNAVAILABLE = "Unavailable: ";
        private static final String TOO_LARGE = "Total is too large";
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
            List<Fact> facts = new ArrayList<>();
            facts.add(new Fact(buying ? "You buy" : "You sell", items(amount.group(2)) + purchases, UiPalette.TEXT, false));
            if (listing != null && terms.stream().noneMatch(line -> line.startsWith("Unit price: "))) {
                String per = listing.bundleSize() == 1 ? " each" : " for " + items(Long.toString(listing.bundleSize()));
                facts.add(new Fact("Price", listing.price() + per, UiPalette.GOLD, true));
            }
            boolean total = false;
            String reason = "";
            for (String line : terms) {
                int split = line.indexOf(": ");
                if (line.startsWith(UNAVAILABLE)) {
                    reason = sentence(line.substring(split + 2));
                } else if (line.equals(TOO_LARGE)) {
                    reason = line;
                    total = true;
                } else if (split < 0) {
                    notices.add(line);
                } else {
                    String label = line.substring(0, split);
                    total |= label.equals("Total") || label.equals("You receive");
                    facts.add(fact(label, line.substring(split + 2), buying));
                }
            }
            if (listing != null && !listing.fact("Shop: ").isEmpty()) {
                facts.add(new Fact("Shop", listing.fact("Shop: "), UiPalette.TEXT, true));
            }
            return total ? new Deal(name, List.copyOf(notices), List.copyOf(facts), reason) : null;
        }

        private static Fact fact(String label, String value, boolean buying) {
            return switch (label) {
                case "Total", "You receive" -> new Fact(buying ? "You pay" : "You get", value,
                        value.equals("too large") ? UiPalette.RED : UiPalette.GOLD, false);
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

    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);
    @Nullable
    private Deal deal;
    private List<MenuEntry> actions = List.of();
    private Rect panel = new Rect(0, 0, 0, 0);
    private Rect icon = panel;
    private boolean large;
    private int pitch = LINE;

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
        List<Cell> cells = new ArrayList<>();
        if (deal != null) {
            int width = Math.min(area.width(), MAX_WIDTH);
            int left = area.x() + (area.width() - width) / 2;
            large = area.height() - LARGE_BUTTON - LARGE_GAP >= LARGE_FROM;
            int buttonHeight = large ? LARGE_BUTTON : FlatButton.HEIGHT;
            // At the very bottom the second half of a double click on an amount cannot land on Confirm.
            int buttonTop = area.bottom() - buttonHeight;
            panel = new Rect(left, area.y(), width, buttonTop - (large ? LARGE_GAP : GAP) - area.y());
            pitch = panel.height() >= ROOMY_FROM ? ROOMY_LINE : LINE;
            icon = icon();
            cells.add(cell(ITEM, large ? icon : new Rect(panel.x(), panel.y(), panel.width(), STRIP)));
            for (int i = 0; i < actions.size(); i++) {
                int from = i * (width + GAP) / actions.size();
                int to = (i + 1) * (width + GAP) / actions.size() - GAP;
                cells.add(cell(actions.get(i).slot(), new Rect(left + from, buttonTop, to - from, buttonHeight)));
            }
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
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (deal != null) {
            new Painter(g, UiFonts.select(font), stacks, pointed).draw();
        }
    }

    private boolean enabled(MenuEntry action) {
        String name = MenuPainter.clean(action.name());
        return !name.equals(PROCESSING) && (!name.equals(CONFIRM) || deal.reason().isEmpty());
    }

    // The block is centred by its usual height, because wrapped lines are only known while drawing.
    private Rect icon() {
        if (!large) {
            return new Rect(panel.x() + GAP, panel.y() + GAP, ICON, ICON);
        }
        int size = ICON * (panel.height() >= ROOMY_FROM ? 3 : 2);
        int notes = deal.notices().size() + (deal.reason().isEmpty() ? 0 : 1);
        int block = size + GAP + LINE + GAP + deal.facts().size() * pitch + notes * (LINE + GAP);
        return new Rect(panel.x() + (panel.width() - size) / 2, panel.y() + Math.max(2 * GAP, (panel.height() - block) / 2), size, size);
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final IntFunction<ItemStack> stacks;
        private final int pointed;
        private final int left;
        private final int room;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
            this.g = g;
            this.font = font;
            this.stacks = stacks;
            this.pointed = pointed;
            int padding = large ? 3 * GAP : GAP;
            this.left = panel.x() + padding;
            this.room = panel.width() - 2 * padding;
        }

        void draw() {
            UiPalette.tile(g, panel.x(), panel.y(), panel.width(), panel.height(), false);
            item();
            int y = notes(deal.notices(), name());
            int bottom = panel.bottom() - GAP;
            List<String> reason = wrap(deal.reason(), room);
            int lines = Math.max(0, bottom - y - reason.size() * LINE + pitch - GLYPH) / pitch;
            for (Fact fact : fitting(lines)) {
                pair(fact, y);
                y += pitch;
            }
            notes(List.of(deal.reason()), y);
            for (Cell cell : layout.cells()) {
                actions.stream().filter(action -> action.slot() == cell.slot()).findFirst().ifPresent(action -> action(action, cell));
            }
        }

        // Returns where the next line can start.
        private int name() {
            if (!large) {
                int nameLeft = icon.right() + GAP;
                text(fit(deal.name(), panel.right() - GAP - nameLeft), nameLeft, icon.y() + (ICON - GLYPH) / 2, UiPalette.TEXT);
                return panel.y() + STRIP;
            }
            int y = icon.bottom() + GAP;
            for (String line : wrap(deal.name(), room)) {
                centered(line, y, UiPalette.TEXT);
                y += LINE;
            }
            return y + GAP;
        }

        private int notes(List<String> notes, int top) {
            int y = top;
            for (String note : notes) {
                for (String line : wrap(note, room)) {
                    centered(line, y, UiPalette.RED);
                    y += LINE;
                }
                y += large ? GAP : 0;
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

        // An amount gives up its label before it is cut off.
        private void pair(Fact fact, int y) {
            String value = fit(fact.value(), room);
            int width = font.width(value);
            if (font.width(fact.label()) + GAP + width <= room) {
                text(fact.label(), left, y, UiPalette.MUTED);
            }
            text(value, left + room - width, y, fact.color());
        }

        private void action(MenuEntry action, Cell cell) {
            String name = MenuPainter.clean(action.name());
            Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
            boolean enabled = enabled(action);
            boolean primary = enabled && name.equals(CONFIRM);
            boolean hovered = enabled && cell.slot() == pointed;
            if (primary) {
                ShopView.button(g, box, true, hovered);
            } else if (enabled) {
                UiPalette.tile(g, box.x(), box.y(), box.width(), box.height(), hovered);
                if (hovered) {
                    g.renderOutline(box.x(), box.y(), box.width(), box.height(), UiPalette.CYAN);
                }
            } else {
                g.fill(box.x(), box.y(), box.right(), box.bottom(), MenuPainter.alpha(UiPalette.RAISED, 0x80));
            }
            String label = fit(name, box.width() - GAP);
            text(label, box.x() + (box.width() - font.width(label)) / 2, box.y() + (box.height() - GLYPH) / 2,
                    primary ? UiPalette.BACKDROP : enabled ? UiPalette.TEXT : UiPalette.DISABLED);
        }

        private void item() {
            ItemStack stack = stacks.apply(ITEM);
            int scale = icon.width() / ICON;
            g.pose().pushPose();
            // Items sit at z 150, so a scaled icon is pulled back to stay below tooltips at z 400.
            g.pose().translate(icon.x(), icon.y(), -150F * (scale - 1));
            g.pose().scale(scale, scale, scale);
            g.renderItem(stack, 0, 0);
            // The count stops at one stack, so only the durability bar is drawn; the amount is a line of its own.
            g.renderItemDecorations(font, stack, 0, 0, "");
            g.pose().popPose();
        }

        private void text(String value, int x, int y, int color) {
            if (!value.isEmpty()) {
                g.drawString(font, value, x, y, color, false);
            }
        }

        private void centered(String value, int y, int color) {
            text(value, left + (room - font.width(value)) / 2, y, color);
        }

        private String fit(String value, int width) {
            if (font.width(value) <= width) {
                return value;
            }
            int head = width - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + ELLIPSIS;
        }

        private List<String> wrap(String value, int width) {
            List<String> lines = font.getSplitter().splitLines(value, Math.max(1, width), Style.EMPTY).stream().map(FormattedText::getString).toList();
            if (lines.size() <= MAX_LINES) {
                return lines;
            }
            List<String> shown = new ArrayList<>(lines.subList(0, MAX_LINES - 1));
            shown.add(fit(String.join(" ", lines.subList(MAX_LINES - 1, lines.size())), width));
            return shown;
        }
    }
}
