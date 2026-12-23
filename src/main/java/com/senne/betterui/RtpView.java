package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuPainter.Details;
import com.senne.betterui.MenuPainter.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The Random Teleport hub and its pickers; a paid teleport is only forwarded after its own confirm button. */
final class RtpView implements MenuView {
    static final int CONFIRM = FIRST_VIRTUAL;
    static final int CANCEL = FIRST_VIRTUAL + 1;
    static final int TELEPORT = FIRST_VIRTUAL + 2;

    private static final int NOTHING = -1;
    private static final int STATUS = 4;
    private static final int RANDOM = 20;
    private static final int BIOMES = 22;
    private static final int STRUCTURES = 24;
    private static final int HUB_SEARCH = 40;
    private static final int LIST_SLOTS = 45;
    private static final int BACK = 45;
    private static final int SEARCH = 46;
    private static final int PREVIOUS = 48;
    private static final int PAGE = 49;
    private static final int NEXT = 50;
    private static final int MOD = 52;
    private static final int CLOSE = 53;
    private static final Set<Integer> HUB_LINKS = Set.of(BIOMES, STRUCTURES, HUB_SEARCH);
    private static final Set<Integer> PICKER_LINKS = Set.of(BACK, SEARCH, PREVIOUS, NEXT, MOD, CLOSE);
    private static final int[] CONTROLS = {BACK, PREVIOUS, PAGE, NEXT, CLOSE};
    private static final int[] CONTROL_SHARES = {32, 36, 72, 36, 36};
    private static final int CONTROL_SHARE_SUM = 212;

    private static final int WIDE = 500;
    private static final int WIDE_GAP = 10;
    private static final int COMPACT_GAP = 6;
    private static final int LEFT_SHARE = 400;
    private static final int SHARE_SUM = 650;
    private static final int GAP = 4;
    private static final int PAD = 8;
    private static final int LINE = 11;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int MOD_WIDTH = 94;
    private static final int HUB_SEARCH_WIDTH = 64;
    private static final int ROW = 18;
    private static final int ROW_GAP = 2;
    private static final int MIN_ROW_WIDTH = 100;
    private static final int PRICED_ROW_WIDTH = 200;
    private static final int MAX_COLUMNS = 3;
    private static final int ROOMY = 200;
    private static final int ROOMY_FACTS = 120;
    private static final int FACT_TILE = 34;
    private static final int HINT_WIDTH = 160;
    private static final String ELLIPSIS = "...";
    private static final String FREE = "Free";
    private static final MenuLayout EMPTY = new MenuLayout(List.of(), 0, 1, null);

    private enum Mode {
        NONE, HUB, PICKER
    }

    /** The parts of a panel that offers a teleport, from top to bottom. */
    private record Offer(Rect info, Rect button, Rect confirmRow, Rect hint) {
        static Offer of(Rect panel, int buttonHeight) {
            Rect inner = inset(panel);
            Rect hint = band(inner, inner.bottom() - (inner.width() < HINT_WIDTH ? 2 * LINE : LINE), inner.bottom());
            Rect confirmRow = band(inner, hint.y() - GAP - FlatButton.HEIGHT, hint.y() - GAP);
            Rect button = band(inner, confirmRow.y() - GAP - buttonHeight, confirmRow.y() - GAP);
            return new Offer(band(inner, inner.y(), button.y() - COMPACT_GAP), button, confirmRow, hint);
        }

        Rect confirm() {
            return new Rect(confirmRow.x(), confirmRow.y(), Math.max(0, confirmRow.width() - GAP) * 2 / 3, confirmRow.height());
        }

        Rect cancel() {
            int x = confirm().right() + GAP;
            return new Rect(x, confirmRow.y(), confirmRow.right() - x, confirmRow.height());
        }
    }

    private final Supplier<String> dimension;
    private List<MenuEntry> entries = List.of();
    private String query = "";
    private Mode mode = Mode.NONE;
    private MenuLayout layout = EMPTY;
    private Rect left = new Rect(0, 0, 0, 0);
    private Rect right = left;
    private Rect list = left;
    private Offer offer = Offer.of(left, 0);
    @Nullable
    private Rect searchFrame;
    @Nullable
    private MenuEntry selected;
    @Nullable
    private MenuEntry armed;

    RtpView() {
        this(RtpView::currentDimension);
    }

    RtpView(Supplier<String> dimension) {
        this.dimension = dimension;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        List<MenuEntry> visible = entries.stream().filter(entry -> entry.role() != MenuKind.Role.HIDDEN).toList();
        if (!visible.equals(this.entries) || !query.equals(this.query)) {
            armed = null;
        }
        this.entries = visible;
        this.query = query;
        mode = mode();
        searchFrame = null;
        int gap = area.width() >= WIDE ? WIDE_GAP : COMPACT_GAP;
        int leftWidth = Math.max(0, area.width() - gap) * LEFT_SHARE / SHARE_SUM;
        left = new Rect(area.x(), area.y(), leftWidth, area.height());
        int rightX = Math.min(area.right(), left.right() + gap);
        right = new Rect(rightX, area.y(), area.right() - rightX, area.height());
        layout = switch (mode) {
            case HUB -> hub(gap);
            case PICKER -> picker(page);
            case NONE -> {
                selected = null;
                armed = null;
                yield EMPTY;
            }
        };
        return layout;
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return searchFrame;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        if (shift || button != 0 && button != 1) {
            return NOTHING;
        }
        if ((mode == Mode.HUB ? HUB_LINKS : PICKER_LINKS).contains(slot)) {
            return entry(slot) == null ? NOTHING : slot;
        }
        if (button != 0 || !hasCell(slot)) {
            return NOTHING;
        }
        if (slot == CONFIRM) {
            MenuEntry confirmed = armed;
            armed = null;
            return confirmed == null ? NOTHING : confirmed.slot();
        }
        if (slot == CANCEL) {
            armed = null;
            return NOTHING;
        }
        if (slot == TELEPORT) {
            return selected == null ? NOTHING : teleport(selected);
        }
        MenuEntry pressed = entry(slot);
        if (pressed == null || !teleports(pressed)) {
            return NOTHING;
        }
        if (mode == Mode.HUB) {
            return waiting() ? NOTHING : teleport(pressed);
        }
        selected = pressed;
        armed = null;
        return NOTHING;
    }

    @Override
    public void reset() {
        armed = null;
    }

    private int teleport(MenuEntry entry) {
        if (Details.parse(entry.lore()).price().equals(FREE)) {
            return entry.slot();
        }
        armed = entry;
        return NOTHING;
    }

    private Mode mode() {
        if (named(BACK, "Back")) {
            return Mode.PICKER;
        }
        return entry(BACK) == null && named(BIOMES, "Biomes") && named(STRUCTURES, "Structures") ? Mode.HUB : Mode.NONE;
    }

    private boolean named(int slot, String name) {
        MenuEntry entry = entry(slot);
        return entry != null && MenuPainter.clean(entry.name()).equals(name);
    }

    @Nullable
    private MenuEntry entry(int slot) {
        return entries.stream().filter(entry -> entry.slot() == slot).findFirst().orElse(null);
    }

    private boolean hasCell(int slot) {
        return layout.cells().stream().anyMatch(cell -> cell.slot() == slot);
    }

    private static boolean teleports(MenuEntry entry) {
        return Details.parse(entry.lore()).action().equals("Teleport");
    }

    @Nullable
    private Status status() {
        MenuEntry entry = entry(STATUS);
        return entry == null ? null : Details.parse(entry.lore()).status();
    }

    private boolean waiting() {
        Status status = status();
        return status != null && status.text().startsWith("Ready in");
    }

    private MenuLayout hub(int gap) {
        selected = null;
        offer = Offer.of(left, left.height() >= ROOMY ? 56 : 32);
        List<MenuLayout.Cell> cells = new ArrayList<>();
        place(cells, RANDOM, offer.button());
        placeConfirm(cells);
        Rect info = offer.info();
        int searchWidth = Math.min(info.width(), HUB_SEARCH_WIDTH);
        place(cells, HUB_SEARCH, new Rect(info.right() - searchWidth, info.y(), searchWidth, Math.min(info.height(), FlatButton.HEIGHT)));
        int half = Math.max(0, right.height() - gap) / 2;
        place(cells, BIOMES, band(right, right.y(), right.y() + half));
        place(cells, STRUCTURES, band(right, right.y() + half + gap, right.bottom()));
        return new MenuLayout(cells, 0, 1, null);
    }

    private MenuLayout picker(int page) {
        Rect toolbar = band(left, left.y(), left.y() + FlatButton.HEIGHT);
        int modWidth = entry(MOD) == null ? 0 : Math.min(MOD_WIDTH, toolbar.width() * 2 / 5);
        searchFrame = new Rect(toolbar.x(), toolbar.y(), toolbar.width() - (modWidth == 0 ? 0 : modWidth + GAP), toolbar.height());
        Rect body = band(left, toolbar.bottom() + GAP, left.bottom());
        Rect controls = band(body, body.bottom() - FlatButton.HEIGHT, body.bottom());
        list = band(body, body.y(), controls.y() - GAP);

        List<MenuEntry> all = destinations();
        List<MenuEntry> found = matching(all);
        int maxColumns = Math.clamp((list.width() + GAP) / (MIN_ROW_WIDTH + GAP), 1, MAX_COLUMNS);
        boolean paged = all.size() > maxColumns * rows(list.height());
        int rows = rows(paged ? list.height() - FlatButton.HEIGHT - GAP : list.height());
        int columns = Math.clamp(Math.ceilDiv(all.size(), rows), 1, maxColumns);
        int perPage = rows * columns;
        int pages = Math.max(1, Math.ceilDiv(found.size(), perPage));
        int current = Math.clamp(page, 0, pages - 1);
        if (selected != null && !found.contains(selected)) {
            selected = null;
        }
        if (current != layout.page() || selected == null) {
            armed = null;
        }

        List<MenuLayout.Cell> cells = new ArrayList<>();
        int rowWidth = (list.width() + GAP) / columns - GAP;
        List<MenuEntry> shown = found.subList(current * perPage, Math.min(found.size(), (current + 1) * perPage));
        for (int index = 0; index < shown.size(); index++) {
            place(cells, shown.get(index).slot(), new Rect(list.x() + index / rows * (rowWidth + GAP),
                    list.y() + index % rows * (ROW + ROW_GAP), rowWidth, ROW).intersect(list));
        }
        offer = Offer.of(right, right.height() >= ROOMY ? 32 : 24);
        if (selected != null) {
            add(cells, TELEPORT, offer.button());
            placeConfirm(cells);
        }
        place(cells, MOD, new Rect(toolbar.right() - modWidth, toolbar.y(), modWidth, toolbar.height()));
        placeControls(cells, controls);
        Rect pager = pages == 1 ? null : band(list, list.bottom() - FlatButton.HEIGHT, list.bottom());
        return new MenuLayout(cells, current, pages, pager);
    }

    private List<MenuEntry> destinations() {
        return entries.stream().filter(entry -> entry.slot() < LIST_SLOTS).toList();
    }

    private List<MenuEntry> matching(List<MenuEntry> destinations) {
        String[] terms = query.toLowerCase(Locale.ROOT).strip().split("\\s+");
        return destinations.stream().filter(entry -> {
            String text = (entry.name() + "\n" + entry.lore()).toLowerCase(Locale.ROOT);
            return Stream.of(terms).allMatch(text::contains);
        }).toList();
    }

    // Absent page buttons keep their space, so the others stay under the pointer while paging.
    private void placeControls(List<MenuLayout.Cell> cells, Rect strip) {
        int room = Math.max(0, strip.width() - (CONTROLS.length - 1) * GAP);
        int x = strip.x();
        for (int index = 0; index < CONTROLS.length; index++) {
            int width = room * CONTROL_SHARES[index] / CONTROL_SHARE_SUM;
            place(cells, CONTROLS[index], new Rect(x, strip.y(), width, strip.height()));
            x += width + GAP;
        }
    }

    private void placeConfirm(List<MenuLayout.Cell> cells) {
        if (armed != null) {
            add(cells, CONFIRM, offer.confirm());
            add(cells, CANCEL, offer.cancel());
        }
    }

    private void place(List<MenuLayout.Cell> cells, int slot, Rect box) {
        if (entry(slot) != null) {
            add(cells, slot, box);
        }
    }

    private static void add(List<MenuLayout.Cell> cells, int slot, Rect box) {
        if (box.width() > 0 && box.height() > 0) {
            cells.add(new MenuLayout.Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private static int rows(int height) {
        return Math.max(1, (height + ROW_GAP) / (ROW + ROW_GAP));
    }

    private static Rect inset(Rect box) {
        return new Rect(box.x() + PAD, box.y() + PAD, box.width() - 2 * PAD, box.height() - 2 * PAD).intersect(box);
    }

    private static Rect band(Rect box, int top, int bottom) {
        return new Rect(box.x(), top, box.width(), bottom - top).intersect(box);
    }

    private static String currentDimension() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? "" : level.dimension().location().toString();
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        Painter painter = new Painter(g, font, stacks, pointed);
        switch (mode) {
            case HUB -> drawHub(painter);
            case PICKER -> drawPicker(painter);
            case NONE -> {
            }
        }
    }

    private void drawHub(Painter painter) {
        painter.panel(left, UiPalette.CYAN);
        MenuEntry random = entry(RANDOM);
        Status status = status();
        int reserved = hasCell(HUB_SEARCH) ? HUB_SEARCH_WIDTH + GAP : 0;
        painter.info(offer.info(), reserved, "You are in", LimitsView.dimensionName(dimension.get()), status, random);
        if (random != null) {
            boolean open = teleports(random) && !waiting();
            String label = waiting() && status != null ? status.text() : MenuPainter.clean(random.name());
            drawOffer(painter, RANDOM, random, label, open);
        }
        for (MenuLayout.Cell cell : layout.cells()) {
            MenuEntry entry = entry(cell.slot());
            switch (cell.slot()) {
                case HUB_SEARCH -> painter.control(cell, entry);
                case BIOMES -> painter.card(cell, entry, UiPalette.GREEN);
                case STRUCTURES -> painter.card(cell, entry, UiPalette.GOLD);
                default -> {
                }
            }
        }
    }

    private void drawPicker(Painter painter) {
        painter.tile(searchFrame, false);
        for (MenuLayout.Cell cell : layout.cells()) {
            MenuEntry entry = entry(cell.slot());
            if (entry == null) {
                continue;
            }
            if (cell.slot() < LIST_SLOTS) {
                painter.row(cell, entry, entry.equals(selected));
            } else {
                painter.control(cell, entry);
            }
        }
        if (!query.isBlank() && matching(destinations()).isEmpty()) {
            painter.message(list, entry(SEARCH) == null ? "Nothing matches your search" : "Not on this page, Enter searches all");
        }
        painter.panel(right, UiPalette.CYAN);
        if (selected == null) {
            painter.message(inset(right), "Pick a destination to see its price");
            return;
        }
        painter.info(offer.info(), 0, Details.parse(selected.lore()).notes().stream().findFirst().orElse(""),
                MenuPainter.clean(selected.name()), null, selected);
        drawOffer(painter, TELEPORT, selected, "Teleport", true);
    }

    private void drawOffer(Painter painter, int slot, MenuEntry entry, String label, boolean open) {
        String price = Details.parse(entry.lore()).price();
        boolean confirming = hasCell(CONFIRM);
        painter.action(offer.button(), slot, confirming ? List.of("Confirm below", "Confirm") : List.of(label), open && !confirming,
                UiPalette.CYAN);
        if (confirming) {
            painter.action(offer.confirm(), CONFIRM,
                    price.isEmpty() ? List.of("Confirm") : List.of("Confirm: pay " + price, "Pay " + price, "Confirm"), true, UiPalette.GOLD);
            painter.action(offer.cancel(), CANCEL, List.of("Cancel", "✕"), true, UiPalette.MUTED);
        } else if (open && !price.equals(FREE)) {
            painter.centered(offer.confirmRow(), List.of("You confirm before you pay", "Asks to confirm"), UiPalette.MUTED);
        }
        painter.message(offer.hint(), "Don't move during warmup");
    }

    private record Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        void tile(@Nullable Rect box, boolean hovered) {
            if (box != null && box.width() > 2 && box.height() > 2) {
                UiPalette.tile(g, box.x(), box.y(), box.width(), box.height(), hovered);
            }
        }

        void panel(Rect box, int accent) {
            tile(box, false);
            accent(box, accent);
        }

        private void accent(Rect box, int color) {
            if (box.width() > 2 && box.height() > 2) {
                g.fill(box.x(), box.y(), box.right(), box.y() + 2, color);
            }
        }

        void card(MenuLayout.Cell cell, MenuEntry entry, int accent) {
            Rect box = box(cell);
            tile(box, pointed == cell.slot());
            accent(box, accent);
            Rect inner = inset(box);
            int scale = inner.height() >= 140 ? 4 : inner.height() >= 90 ? 2 : 1;
            icon(entry, inner, inner.x(), inner.y(), scale);
            boolean beside = scale == 1;
            Rect heading = beside ? new Rect(inner.x() + ICON + GAP, inner.y() + GAP, inner.width() - ICON - GAP, GLYPH).intersect(inner)
                    : band(inner, inner.y() + ICON * scale + PAD, inner.y() + ICON * scale + PAD + GLYPH);
            text(heading, MenuPainter.clean(entry.name()), accent);
            Rect lore = band(inner, heading.bottom() + (beside ? PAD : GAP), inner.bottom());
            int y = lore.y();
            for (String line : wrap(String.join(" ", Details.parse(entry.lore()).notes()), lore)) {
                text(band(lore, y, y + GLYPH), line, UiPalette.MUTED);
                y += LINE;
            }
        }

        void row(MenuLayout.Cell cell, MenuEntry entry, boolean current) {
            Rect box = box(cell);
            boolean open = teleports(entry);
            tile(box, open && (current || pointed == cell.slot()));
            icon(entry, box, box.x() + 1, box.y() + 1, 1);
            int x = box.x() + ICON + GAP;
            Rect label = new Rect(x, box.y() + 5, box.right() - GAP - x, GLYPH).intersect(box);
            String price = Details.parse(entry.lore()).price();
            if (box.width() >= PRICED_ROW_WIDTH && !price.isEmpty()) {
                String shown = fit(price, label.width() / 2);
                int width = font.width(shown);
                text(new Rect(label.right() - width, label.y(), width, label.height()), shown, priceColor(price));
                label = new Rect(label.x(), label.y(), label.width() - width - GAP, label.height());
            }
            text(label, MenuPainter.clean(entry.name()), !open ? UiPalette.DISABLED : current ? UiPalette.CYAN : UiPalette.TEXT);
            if (current) {
                g.renderOutline(box.x(), box.y(), box.width(), box.height(), UiPalette.CYAN);
            }
        }

        void control(MenuLayout.Cell cell, MenuEntry entry) {
            Rect box = box(cell);
            boolean link = cell.slot() != PAGE;
            boolean hovered = link && pointed == cell.slot();
            if (link) {
                tile(box, hovered);
            }
            centered(box, MenuLabels.button(MenuPainter.clean(entry.name()), Details.parse(entry.lore()).notes()),
                    hovered ? UiPalette.CYAN : link ? UiPalette.TEXT : UiPalette.MUTED);
        }

        void action(Rect box, int slot, List<String> labels, boolean open, int accent) {
            boolean hovered = open && pointed == slot;
            tile(box, hovered);
            if (open && box.width() > 2 && box.height() > 2) {
                g.fill(box.x() + 1, box.y() + 1, box.right() - 1, box.bottom() - 1, MenuPainter.alpha(accent, hovered ? 0x50 : 0x28));
                g.renderOutline(box.x(), box.y(), box.width(), box.height(), accent);
            }
            int color = open ? UiPalette.TEXT : UiPalette.DISABLED;
            String label = labels.getFirst();
            int width = 2 * font.width(label);
            if (box.height() >= 2 * ICON && width <= box.width() - 2 * PAD) {
                scaled(label, box.x() + (box.width() - width) / 2, box.y() + (box.height() - 2 * GLYPH) / 2, 2, color);
            } else {
                centered(box, labels, color);
            }
        }

        // The facts are placed first, so a small panel loses its picture before its price.
        void info(Rect box, int reserved, String eyebrow, String title, @Nullable Status status, @Nullable MenuEntry offered) {
            Details details = offered == null ? null : Details.parse(offered.lore());
            Rect head = details == null ? box : band(box, box.y(), facts(box, details, teleports(offered)));
            int width = Math.max(0, head.width() - reserved);
            int y = head.y();
            if (!eyebrow.isEmpty()) {
                text(new Rect(head.x(), y, width, GLYPH).intersect(head), eyebrow, UiPalette.MUTED);
                y += LINE;
            }
            int scale = box.height() >= ROOMY_FACTS && 3 * font.width(title) <= width ? 3 : 2 * font.width(title) <= width ? 2 : 1;
            if (scale > 1) {
                if (y + scale * GLYPH <= head.bottom()) {
                    scaled(title, head.x(), y, scale, UiPalette.TEXT);
                }
                y += scale * GLYPH + GAP;
            } else {
                Rect lines = new Rect(head.x(), y, width, 2 * LINE).intersect(head);
                for (String line : wrap(title, lines)) {
                    text(new Rect(lines.x(), y, width, GLYPH).intersect(head), line, UiPalette.TEXT);
                    y += LINE;
                }
            }
            if (status != null) {
                text(new Rect(head.x(), y, head.width(), GLYPH).intersect(head), status.text(), status.tone().color);
                y += LINE;
            }
            if (offered != null) {
                int size = Math.min(5, Math.min(head.width(), head.bottom() - y - GAP) / ICON);
                icon(offered, head, head.x() + (head.width() - size * ICON) / 2, y + (head.bottom() - y - size * ICON) / 2, size);
            }
        }

        private int facts(Rect box, Details details, boolean priced) {
            String price = details.price().isEmpty() && priced ? "Unknown" : details.price();
            List<List<String>> facts = Stream.of(List.of("Price", price), List.of("Cooldown", details.cooldown()))
                    .filter(fact -> !fact.get(1).isEmpty()).toList();
            if (facts.isEmpty()) {
                return box.bottom();
            }
            boolean tiles = box.height() >= ROOMY_FACTS;
            int top = box.bottom() - (tiles ? FACT_TILE : facts.size() * LINE);
            int width = (box.width() + GAP) / facts.size() - GAP;
            for (int index = 0; index < facts.size(); index++) {
                String label = facts.get(index).getFirst();
                String value = facts.get(index).getLast();
                int color = label.equals("Price") ? priceColor(value) : UiPalette.TEXT;
                if (tiles) {
                    Rect fact = new Rect(box.x() + index * (width + GAP), top, width, FACT_TILE);
                    tile(fact, true);
                    Rect inner = inset(fact);
                    text(band(inner, inner.y(), inner.y() + GLYPH), label, UiPalette.MUTED);
                    text(band(inner, inner.y() + GLYPH + 2, inner.bottom()), value, color);
                } else {
                    Rect line = new Rect(box.x(), top + index * LINE, box.width(), GLYPH).intersect(box);
                    int labelWidth = font.width(label + "  ");
                    text(line, label, UiPalette.MUTED);
                    text(new Rect(line.x() + labelWidth, line.y(), line.width() - labelWidth, line.height()), value, color);
                }
            }
            return top - GAP;
        }

        void message(Rect box, String message) {
            List<String> lines = wrap(message, box);
            int y = box.y() + (box.height() - lines.size() * LINE) / 2;
            for (String line : lines) {
                centered(band(box, y, y + LINE), List.of(line), UiPalette.MUTED);
                y += LINE;
            }
        }

        void centered(Rect box, List<String> labels, int color) {
            int room = box.width() - 2;
            String label = labels.stream().filter(candidate -> font.width(candidate) <= room).findFirst()
                    .orElseGet(() -> fit(labels.getLast(), room));
            int width = font.width(label);
            text(new Rect(box.x() + (box.width() - width) / 2, box.y() + (box.height() - GLYPH + 1) / 2, width, GLYPH).intersect(box), label, color);
        }

        private void text(Rect box, String value, int color) {
            if (box.height() >= GLYPH) {
                g.drawString(font, fit(value, box.width()), box.x(), box.y(), color, false);
            }
        }

        private void scaled(String value, int x, int y, int scale, int color) {
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(scale, scale, 1);
            g.drawString(font, value, 0, 0, color, false);
            g.pose().popPose();
        }

        private void icon(MenuEntry entry, Rect bounds, int x, int y, int scale) {
            int size = scale * ICON;
            if (scale < 1 || x < bounds.x() || y < bounds.y() || x + size > bounds.right() || y + size > bounds.bottom()) {
                return;
            }
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(scale, scale, 1);
            g.renderItem(stacks.apply(entry.slot()), 0, 0);
            g.pose().popPose();
        }

        private List<String> wrap(String value, Rect box) {
            int room = box.height() / LINE;
            if (value.isEmpty() || room == 0 || box.width() == 0) {
                return List.of();
            }
            List<String> lines = font.getSplitter().splitLines(value, box.width(), Style.EMPTY).stream().map(FormattedText::getString).toList();
            if (lines.size() <= room) {
                return lines;
            }
            List<String> shown = new ArrayList<>(lines.subList(0, room - 1));
            shown.add(fit(String.join(" ", lines.subList(room - 1, lines.size())), box.width()));
            return shown;
        }

        private String fit(String value, int width) {
            if (font.width(value) <= width) {
                return value;
            }
            int room = width - font.width(ELLIPSIS);
            return room <= 0 ? "" : font.plainSubstrByWidth(value, room).stripTrailing() + ELLIPSIS;
        }

        private static int priceColor(String price) {
            return price.equals(FREE) ? UiPalette.GREEN : UiPalette.GOLD;
        }

        private static Rect box(MenuLayout.Cell cell) {
            return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
        }
    }
}
