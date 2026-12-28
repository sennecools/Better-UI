package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Both menus of a trade: the offers while they can still change, and the last look before the exchange. */
final class TradeView implements MenuView {
    static final String TITLE = "Trade";
    static final String CONFIRM_TITLE = "Confirm trade";

    static final int YOU = 0;
    static final int YOUR_COINS = 1;
    static final int THEIR_COINS = 7;
    static final int THEM = 8;
    static final int BELL = 22;
    static final int BACK = 45;
    static final int READY = 48;
    static final int MIDDLE_BUTTON = 49;
    static final int CANCEL = 50;
    private static final int FIRST_POCKET = 54;
    private static final int POCKETS = 36;
    private static final int COLUMNS = 9;
    private static final int YOUR_FIRST = 9;
    private static final int THEIR_FIRST = 15;
    private static final int YOUR_MARK = 12;
    private static final int THEIR_MARK = 14;
    private static final int SIDE_COLUMNS = 3;
    private static final int SIDE_ROWS = 3;
    private static final int NONE = -1;

    private static final String YOU_PREFIX = "You: ";
    private static final String CANCEL_NAME = "Cancel trade";
    private static final String READY_NAME = "Ready";
    private static final String NOT_READY_NAME = "Not ready";
    private static final String CONFIRM_NAME = "Confirm";
    private static final String CHANGED = "Changed";
    private static final String ROW_CHANGED = "This row changed";
    private static final String TAKE_BACK = "Click to take it back";
    private static final String CHANGED_OFFER = " changed the offer";
    private static final String READY_OFF = "Ready is off";
    private static final String NOTHING_BACK = "You get nothing back";
    private static final String CHECK_AGAIN = "If anything changes, you both check it again";
    private static final Pattern COINS = Pattern.compile("(?:You add|You give|You get|\\S+ adds) (.+)");
    private static final Pattern CHANGE = Pattern.compile("(.+): (\\d+) -> (\\d+)");
    private static final Pattern COUNTDOWN = Pattern.compile("Ready in (\\d+)");
    private static final int READY_SECONDS = 3;

    private static final int GAP = 4;
    private static final int TIGHT = 3;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int PLACE = 18;
    private static final int OVER_ITEM_Z = 200;
    private static final int TALL_FROM = 150;
    private static final int LARGE_FROM = 160;
    private static final int ROOMY_FROM = 230;
    private static final int LOW_BELOW = 80;
    private static final int STRIP = 14;
    private static final int MAX_LOW_PLACE = 28;
    private static final int MAX_PLACE = 48;
    private static final int WIDE_PANEL = 200;
    private static final int WIDE_CONFIRM = 480;
    private static final int MAX_HEAD = 64;
    private static final int WIDE_NOTE = 120;
    private static final int PEN_FROM = 112;
    private static final int NAMED_FROM = 48;
    private static final int CHANGED_FILL = 0xFF3A261A;
    private static final int DONE_FILL = 0xFF1A302A;
    private static final String ELLIPSIS = "...";
    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);

    /** One offered item; the mark counts only when the server also marks its row, since a player can write lore. */
    private record Place(int slot, String name, boolean changed) {
    }

    private record Side(boolean own, String name, String state, String coins, List<String> facts, List<String> coinFacts, List<Place> places) {
        boolean done() {
            return state.equals("ready") || state.equals("confirmed");
        }

        boolean changed() {
            return places.stream().anyMatch(Place::changed);
        }

        boolean paysNothing() {
            return coins.chars().noneMatch(digit -> digit >= '1' && digit <= '9');
        }

        boolean empty() {
            return places.isEmpty() && paysNothing();
        }

        String status() {
            return state.isEmpty() ? "" : Character.toUpperCase(state.charAt(0)) + state.substring(1);
        }
    }

    private record Deal(Map<Integer, MenuEntry> entries, boolean confirming, Side you, Side them) {
        @Nullable
        static Deal of(List<MenuEntry> shown) {
            Map<Integer, MenuEntry> entries = shown.stream().collect(Collectors.toMap(MenuEntry::slot, entry -> entry));
            String you = name(entries, YOU);
            String them = name(entries, THEM);
            int split = them.lastIndexOf(": ");
            if (!you.startsWith(YOU_PREFIX) || !name(entries, CANCEL).equals(CANCEL_NAME)) {
                return null;
            }
            String state = you.substring(YOU_PREFIX.length());
            return new Deal(entries, state.equals("your turn") || state.equals("confirmed"),
                    side(entries, true, "You", state),
                    split < 1 ? side(entries, false, "Other player", "") : side(entries, false, them.substring(0, split), them.substring(split + 2)));
        }

        private static Side side(Map<Integer, MenuEntry> entries, boolean own, String name, String state) {
            int coins = own ? YOUR_COINS : THEIR_COINS;
            String label = name(entries, coins);
            Matcher amount = COINS.matcher(label);
            List<Place> places = slots(own).stream().filter(entries::containsKey).map(slot -> place(entries, own, slot)).toList();
            return new Side(own, name, state, amount.matches() ? amount.group(1) : label,
                    lore(entries, own ? YOU : THEM), lore(entries, coins), places);
        }

        private static Place place(Map<Integer, MenuEntry> entries, boolean own, int slot) {
            List<String> lore = lore(entries, slot);
            int last = lore.size() - 1;
            if (own && last >= 0 && lore.get(last).equals(TAKE_BACK)) {
                last--;
            }
            int mark = (own ? YOUR_MARK : THEIR_MARK) + (slot / COLUMNS - 1) * COLUMNS;
            boolean changed = last >= 0 && lore.get(last).equals(CHANGED) && name(entries, mark).equals(ROW_CHANGED);
            return new Place(slot, name(entries, slot), changed);
        }

        static List<Integer> slots(boolean own) {
            int first = own ? YOUR_FIRST : THEIR_FIRST;
            return IntStream.range(0, SIDE_ROWS * SIDE_COLUMNS)
                    .mapToObj(index -> first + index / SIDE_COLUMNS * COLUMNS + index % SIDE_COLUMNS).toList();
        }

        String name(int slot) {
            return name(entries, slot);
        }

        List<String> lore(int slot) {
            return lore(entries, slot);
        }

        private static String name(Map<Integer, MenuEntry> entries, int slot) {
            MenuEntry entry = entries.get(slot);
            return entry == null ? "" : MenuPainter.clean(entry.name());
        }

        private static List<String> lore(Map<Integer, MenuEntry> entries, int slot) {
            MenuEntry entry = entries.get(slot);
            return entry == null ? List.of() : entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
        }

        Side side(boolean own) {
            return own ? you : them;
        }

        @Nullable
        Place place(int slot) {
            return Stream.concat(you.places().stream(), them.places().stream()).filter(place -> place.slot() == slot).findFirst().orElse(null);
        }

        boolean alert() {
            return name(BELL).endsWith(CHANGED_OFFER);
        }

        List<String> changes() {
            return lore(BELL).stream().filter(line -> !line.startsWith(READY_OFF)).toList();
        }

        /** The count before the change, or nothing when more than one line could be about this item. */
        String was(Place place, int count) {
            List<String> before = changes().stream().map(CHANGE::matcher)
                    .filter(change -> change.matches() && change.group(1).equals(place.name()) && change.group(3).equals(Integer.toString(count)))
                    .map(change -> change.group(2)).toList();
            return place.changed() && before.size() == 1 ? "was " + before.getFirst() : "";
        }
    }

    /** Where one side stands; the panel is empty when the person and the offer have no frame around them. */
    private record Spot(Rect panel, Rect person, boolean column, Rect caption, Rect coins) {
    }

    private record Plan(Spot you, Spot them, Map<Integer, Rect> places, Rect middle, Rect arrows, Map<Integer, Rect> buttons, Rect footer) {
        static final Plan EMPTY = new Plan(new Spot(NOWHERE, NOWHERE, false, NOWHERE, NOWHERE),
                new Spot(NOWHERE, NOWHERE, false, NOWHERE, NOWHERE), Map.of(), NOWHERE, NOWHERE, Map.of(), NOWHERE);

        Spot spot(boolean own) {
            return own ? you : them;
        }
    }

    @Nullable
    private Deal deal;
    private Plan plan = Plan.EMPTY;

    /** Whether these are the items of a trade; anything else under the same title keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return Deal.of(entries) != null;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        deal = Deal.of(entries);
        List<Cell> cells = new ArrayList<>();
        if (deal == null) {
            plan = Plan.EMPTY;
            return new MenuLayout(cells, 0, 1, null);
        }
        plan = deal.confirming() ? confirmation(area) : area.height() < TALL_FROM ? low(area) : tall(area);
        // The arrow keys start at the first card, so the offers come first.
        for (boolean own : new boolean[]{true, false}) {
            deal.side(own).places().forEach(place -> add(cells, place.slot(), plan.places().get(place.slot())));
            add(cells, own ? YOUR_COINS : THEIR_COINS, plan.spot(own).coins());
        }
        add(cells, BELL, plan.middle());
        add(cells, YOU, plan.you().person());
        add(cells, THEM, plan.them().person());
        plan.buttons().forEach((slot, box) -> add(cells, slot, box));
        return new MenuLayout(cells, 0, 1, null);
    }

    private void add(List<Cell> cells, int slot, @Nullable Rect box) {
        if (box != null && box.width() > 0 && box.height() > 0 && deal.entries().containsKey(slot)) {
            cells.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    // Both menus use the same height for the same window, so the confirm row can stay clear of Ready.
    private static int buttonHeight(int height) {
        return height < LOW_BELOW ? STRIP : height < LARGE_FROM ? FlatButton.HEIGHT : 20;
    }

    private Plan low(Rect area) {
        int buttons = buttonHeight(area.height());
        int half = (area.width() - GAP) / 2;
        int right = area.right() - half;
        Spot you = strip(area.x(), area.y(), half, true);
        Spot them = strip(right, area.y(), half, false);
        int top = area.y() + STRIP + TIGHT;
        int room = area.bottom() - buttons - TIGHT - top;
        boolean threeRows = room >= SIDE_ROWS * PLACE;
        int rows = threeRows ? SIDE_ROWS : 2;
        int columns = threeRows ? SIDE_COLUMNS : 5;
        int size = Math.clamp(Math.min(room / rows, (half - 26) / columns), 0, MAX_LOW_PLACE);
        Map<Integer, Rect> places = new HashMap<>();
        int width = columns * size;
        grid(places, true, area.x(), top, size, columns);
        grid(places, false, area.right() - width, top, size, columns);
        Rect middle = new Rect(area.x() + width + GAP, top, area.width() - 2 * (width + GAP), rows * size);
        return new Plan(you, them, places, middle, NOWHERE, offerButtons(area, buttons), NOWHERE);
    }

    private Spot strip(int x, int y, int width, boolean own) {
        int longest = Math.max(0, width - 2 * STRIP - GAP);
        // The font is not known here; six pixels is the widest ordinary character.
        int coins = Math.min(longest, Math.max(46, 6 * deal.side(own).coins().length() + 20));
        int person = width - coins - TIGHT;
        return own ? new Spot(NOWHERE, new Rect(x, y, person, STRIP), false, NOWHERE, new Rect(x + person + TIGHT, y, coins, STRIP))
                : new Spot(NOWHERE, new Rect(x + coins + TIGHT, y, person, STRIP), false, NOWHERE, new Rect(x, y, coins, STRIP));
    }

    private Plan tall(Rect area) {
        int buttons = buttonHeight(area.height());
        int note = area.height() >= ROOMY_FROM ? 34 : 26;
        Rect middle = new Rect(area.x(), area.bottom() - buttons - GAP - note, area.width(), note);
        int height = middle.y() - GAP - area.y();
        int between = area.width() >= 320 ? 14 : GAP;
        int width = (area.width() - between) / 2;
        Map<Integer, Rect> places = new HashMap<>();
        Spot you = panel(places, new Rect(area.x(), area.y(), width, height), true);
        Spot them = panel(places, new Rect(area.right() - width, area.y(), width, height), false);
        Rect arrows = between > GAP ? new Rect(area.x() + width, area.y(), area.width() - 2 * width, height) : NOWHERE;
        return new Plan(you, them, places, middle, arrows, offerButtons(area, buttons), NOWHERE);
    }

    private static Spot panel(Map<Integer, Rect> places, Rect panel, boolean own) {
        boolean beside = panel.width() >= WIDE_PANEL;
        int head = beside ? 12 : 18;
        int coins = beside ? 22 : FlatButton.HEIGHT;
        int fixed = head + coins + 2 * GAP;
        int size = Math.clamp(Math.min((panel.height() - 2 * GAP - fixed) / SIDE_ROWS, (panel.width() - 2 * GAP) / SIDE_COLUMNS), 0, MAX_PLACE);
        int width = SIDE_COLUMNS * size;
        int top = panel.y() + Math.max(GAP, (panel.height() - fixed - SIDE_ROWS * size) / 2);
        int inner = own ? panel.right() - GAP - width : panel.x() + GAP;
        int left = beside ? inner : panel.x() + (panel.width() - width) / 2;
        int grid = top + head + GAP;
        grid(places, own, left, grid, size, SIDE_COLUMNS);
        int below = grid + SIDE_ROWS * size + GAP;
        if (!beside) {
            Rect row = new Rect(panel.x() + GAP, top, panel.width() - 2 * GAP, head);
            return new Spot(panel, row, false, NOWHERE, new Rect(row.x(), below, row.width(), coins));
        }
        int room = panel.width() - width - 3 * GAP;
        Rect person = new Rect(own ? panel.x() + GAP : panel.right() - GAP - room, panel.y() + GAP, room, panel.height() - 2 * GAP);
        return new Spot(panel, person, true, new Rect(left, top, width, head), new Rect(left, below, width, coins));
    }

    private static void grid(Map<Integer, Rect> places, boolean own, int left, int top, int size, int columns) {
        List<Integer> slots = Deal.slots(own);
        for (int i = 0; i < slots.size(); i++) {
            places.put(slots.get(i), new Rect(left + i % columns * size, top + i / columns * size, size, size));
        }
    }

    private static Map<Integer, Rect> offerButtons(Rect area, int height) {
        int y = area.bottom() - height;
        int cancel = Math.max(0, area.width() * 3 / 10);
        int ready = area.width() - cancel - height - 2 * GAP;
        Map<Integer, Rect> buttons = new LinkedHashMap<>();
        buttons.put(READY, new Rect(area.x(), y, ready, height));
        buttons.put(MIDDLE_BUTTON, new Rect(area.x() + ready + GAP, y, height, height));
        buttons.put(CANCEL, new Rect(area.right() - cancel, y, cancel, height));
        return buttons;
    }

    // The note below the buttons is as high as Ready, so the second half of a double click never lands on Confirm.
    private Plan confirmation(Rect area) {
        int height = buttonHeight(area.height());
        Rect footer = new Rect(area.x(), area.bottom() - height, area.width(), height);
        int y = footer.y() - TIGHT - height;
        int side = area.width() * 27 / 100;
        Map<Integer, Rect> buttons = new LinkedHashMap<>();
        buttons.put(BACK, new Rect(area.x(), y, side, height));
        buttons.put(MIDDLE_BUTTON, new Rect(area.x() + side + GAP, y, area.width() - 2 * (side + GAP), height));
        buttons.put(CANCEL, new Rect(area.right() - side, y, side, height));

        boolean column = area.width() >= WIDE_CONFIRM;
        int bottom = y - TIGHT;
        int person = column ? Math.clamp(area.width() / 5, 90, 140) : (area.width() - GAP) / 2;
        int personHeight = column ? bottom - area.y() : ICON;
        Rect left = new Rect(area.x(), area.y(), person, personHeight);
        Rect right = new Rect(area.right() - person, area.y(), person, personHeight);
        int x = column ? left.right() + GAP : area.x();
        int top = column ? area.y() : left.bottom() + TIGHT;
        int width = column ? right.x() - GAP - x : area.width();
        int band = (bottom - top - TIGHT) / 2;
        Map<Integer, Rect> places = new HashMap<>();
        return new Plan(band(places, new Rect(x, top, width, band), left, column, true),
                band(places, new Rect(x, bottom - band, width, band), right, column, false),
                places, NOWHERE, NOWHERE, buttons, footer);
    }

    private Spot band(Map<Integer, Rect> places, Rect band, Rect person, boolean column, boolean own) {
        int head = band.height() >= 70 ? 18 : 12;
        int half = band.width() / 2 - GAP;
        List<Place> offered = deal.side(own).places();
        Rect row = new Rect(band.x() + GAP, band.y() + head + 1, band.width() - 2 * GAP, band.height() - head - 2);
        for (int i = 0; i < offered.size(); i++) {
            int from = i * row.width() / offered.size();
            int to = (i + 1) * row.width() / offered.size();
            places.put(offered.get(i).slot(), new Rect(row.x() + from, row.y(), to - from, row.height()));
        }
        return new Spot(band, person, column, new Rect(band.x() + GAP, band.y(), half, head),
                new Rect(band.x() + band.width() / 2, band.y(), half, head));
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public void reset() {
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        return !shift && deal != null && enabled(slot, button) ? slot : NONE;
    }

    private boolean enabled(int slot, int button) {
        boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
        String name = deal.name(slot);
        if (deal.confirming()) {
            return left && switch (slot) {
                case BACK -> !name.isEmpty();
                case MIDDLE_BUTTON -> name.equals(CONFIRM_NAME);
                case CANCEL -> name.equals(CANCEL_NAME);
                default -> false;
            };
        }
        return switch (slot) {
            case READY -> left && (name.equals(READY_NAME) || name.equals(NOT_READY_NAME));
            case CANCEL -> left && name.equals(CANCEL_NAME);
            case YOUR_COINS -> !name.isEmpty() && (left || button == InputConstants.MOUSE_BUTTON_RIGHT);
            default -> (left || button == InputConstants.MOUSE_BUTTON_RIGHT) && deal.you().places().stream().anyMatch(place -> place.slot() == slot);
        };
    }

    // What the heads say is part of the spoken text of Ready and Confirm.
    @Override
    public boolean focusable(int id) {
        return id != YOU && id != THEM;
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (deal == null) {
            return List.of();
        }
        if (id >= FIRST_POCKET && id < FIRST_POCKET + POCKETS) {
            return pocket(stacks.apply(id));
        }
        Place place = deal.place(id);
        if (place != null) {
            return offered(place, stacks.apply(id));
        }
        if (!deal.entries().containsKey(id)) {
            return List.of();
        }
        List<String> said = new ArrayList<>();
        said.add(id == MIDDLE_BUTTON && enabled(id, InputConstants.MOUSE_BUTTON_LEFT) ? CONFIRM_TITLE
                : id == READY && deal.name(id).equals(NOT_READY_NAME) ? "Take back ready" : deal.name(id));
        if (id == READY || id == MIDDLE_BUTTON && deal.confirming()) {
            said.add(YOU_PREFIX + deal.you().state());
            said.add(deal.them().name() + ": " + deal.them().state());
            if (deal.them().empty()) {
                said.add(NOTHING_BACK);
            }
        }
        deal.lore(id).stream().filter(line -> !said.contains(line)).forEach(said::add);
        return List.copyOf(said);
    }

    private static List<String> pocket(ItemStack stack) {
        return stack.isEmpty() ? List.of("Your inventory: empty slot")
                : List.of("Your inventory: " + amount(MenuPainter.clean(stack.getHoverName().getString()), stack), "Enter offers all, Ctrl and Enter offers one");
    }

    private List<String> offered(Place place, ItemStack stack) {
        boolean own = deal.you().places().contains(place);
        List<String> said = new ArrayList<>();
        said.add((own ? "You give: " : "You get: ") + amount(place.name(), stack));
        String real = realItem(stack);
        if (!real.isEmpty()) {
            said.add("Real item: " + real);
        }
        if (place.changed()) {
            String was = deal.was(place, stack.getCount());
            said.add(was.isEmpty() ? CHANGED : CHANGED + ", " + was);
        }
        if (own && !deal.confirming()) {
            said.add("Enter takes it back");
        }
        return List.copyOf(said);
    }

    private static String amount(String name, ItemStack stack) {
        return name + ", " + stack.getCount();
    }

    // Read from the item itself, because a player can write any lore.
    private static String realItem(ItemStack stack) {
        return stack.has(DataComponents.CUSTOM_NAME) ? BuiltInRegistries.ITEM.getKey(stack.getItem()).toString() : "";
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (deal != null) {
            new Painter(g, UiFonts.select(font), stacks, pointed).draw();
        }
    }

    private enum Align {
        LEFT, CENTER, RIGHT
    }

    private record Line(String text, int color) {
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
            side(deal.you());
            side(deal.them());
            if (!deal.confirming()) {
                arrows();
                bell();
            } else {
                footer();
            }
            plan.buttons().forEach(this::button);
        }

        private void side(Side side) {
            Spot spot = plan.spot(side.own());
            boolean confirming = deal.confirming();
            if (spot.panel().width() > 0) {
                ShopArt.panel(g, spot.panel(), !confirming && side.done() ? DONE_FILL : UiPalette.RAISED, confirming ? 0 : outline(side));
            }
            if (confirming || spot.panel().width() == 0) {
                ShopArt.panel(g, spot.person(), side.done() ? DONE_FILL : UiPalette.RAISED, outline(side));
            }
            if (spot.column()) {
                column(side, spot.person());
            } else {
                row(side, spot.person());
            }
            int color = side.own() ? UiPalette.CYAN : UiPalette.GREEN;
            if (spot.caption().width() > 0) {
                text(side.own() ? "You give" : "You get", spot.caption(), color, confirming ? Align.LEFT : Align.CENTER, 1.5F, 1);
            }
            coins(side, spot.coins());
            if (confirming) {
                if (side.places().isEmpty()) {
                    nothing(side, spot);
                }
                side.places().forEach(place -> shown(place, plan.places().get(place.slot())));
            } else {
                offer(side);
            }
        }

        private int outline(Side side) {
            return side.done() ? UiPalette.GREEN : side.changed() ? UiPalette.ORANGE : side.state().equals("your turn") ? UiPalette.CYAN : 0;
        }

        private int stateColor(Side side) {
            return side.done() ? UiPalette.GREEN : side.state().equals("your turn") ? UiPalette.CYAN : UiPalette.MUTED;
        }

        private void head(Side side, int x, int y, int size) {
            LocalPlayer player = side.own() ? Minecraft.getInstance().player : null;
            ShopArt.head(g, font, player == null ? side.name() : player.getGameProfile().getName(), x, y, size);
        }

        // The other player is mirrored, with the head on the outside.
        private void row(Side side, Rect box) {
            int size = Math.min(box.height() - 2, box.width());
            boolean own = side.own();
            head(side, own ? box.x() + 1 : box.right() - 1 - size, box.y() + 1, size);
            int left = box.x() + (own ? size + GAP : 2);
            int room = box.width() - size - GAP - 2;
            String name = fit(side.name(), room);
            Align align = own ? Align.LEFT : Align.RIGHT;
            text(name, new Rect(left, box.y(), room, box.height()), UiPalette.TEXT, align, 1);
            int used = font.width(name) + GAP;
            Rect rest = new Rect(own ? left + used : left, box.y(), room - used, box.height());
            if (font.width(side.status()) <= rest.width()) {
                text(side.status(), rest, stateColor(side), align, 1);
            } else if (side.done() && rest.width() >= ShopArt.Icon.CHECK.width()) {
                int x = own ? rest.x() : rest.right() - ShopArt.Icon.CHECK.width();
                ShopArt.icon(g, ShopArt.Icon.CHECK, x, box.y() + (box.height() - ShopArt.Icon.CHECK.height()) / 2, 1, UiPalette.GREEN);
            }
        }

        private void column(Side side, Rect box) {
            List<Line> notes = new ArrayList<>();
            if (!side.own() && side.changed()) {
                notes.add(new Line("Changed the offer", UiPalette.ORANGE));
            }
            side.facts().forEach(fact -> notes.add(new Line(fact, UiPalette.MUTED)));
            int below = ICON + GAP + STRIP + GAP + 2 * LINE;
            int size = Math.clamp(Math.min(box.width() - 4 * GAP, box.height() - below - 2 * GAP), 0, MAX_HEAD);
            int y = box.y() + Math.max(GAP, (box.height() - size - GAP - below) / 2);
            head(side, box.x() + (box.width() - size) / 2, y, size);
            y += size + GAP;
            Rect inner = new Rect(box.x() + GAP, y, box.width() - 2 * GAP, ICON);
            text(side.name(), inner, UiPalette.TEXT, Align.CENTER, 2, 1.5F, 1);
            Rect chip = new Rect(inner.x(), inner.bottom() + GAP, inner.width(), STRIP);
            ShopArt.panel(g, chip, UiPalette.BACKDROP, stateColor(side));
            text(side.status(), chip, stateColor(side), Align.CENTER, 1);
            lines(notes, new Rect(inner.x(), chip.bottom() + GAP, inner.width(), box.bottom() - GAP - chip.bottom() - GAP));
        }

        private void coins(Side side, Rect box) {
            boolean editable = side.own() && !deal.confirming();
            int slot = side.own() ? YOUR_COINS : THEIR_COINS;
            boolean hovered = editable && slot == pointed;
            if (!deal.confirming()) {
                ShopArt.panel(g, box, UiPalette.BACKDROP, hovered ? UiPalette.CYAN : editable ? UiPalette.GOLD : UiPalette.BORDER);
            }
            Align align = deal.confirming() ? Align.RIGHT : Align.CENTER;
            Rect inner = new Rect(box.x() + TIGHT, box.y(), box.width() - 2 * TIGHT, box.height());
            if (editable && box.width() >= PEN_FROM) {
                ShopArt.Icon pen = ShopArt.Icon.PEN;
                ShopArt.icon(g, pen, inner.right() - pen.width(), box.y() + (box.height() - pen.height()) / 2, 1, UiPalette.GOLD);
                inner = new Rect(inner.x(), inner.y(), inner.width() - pen.width() - TIGHT, inner.height());
            }
            if (side.paysNothing()) {
                text(editable ? "Add coins" : "No coins", inner, hovered ? UiPalette.CYAN : UiPalette.MUTED, align, 1);
                return;
            }
            ShopArt.Icon coin = ShopArt.Icon.COIN;
            int icon = coin.width() + TIGHT;
            Rect room = new Rect(inner.x() + icon, inner.y(), inner.width() - icon, inner.height());
            // A long amount gets smaller, because a cut one would be a different price.
            float scale = scale(side.coins(), room, 1.5F, 1, 0.75F, 0.5F);
            int width = Math.round(font.width(side.coins()) * scale);
            int left = align == Align.RIGHT ? inner.right() - width - icon : inner.x() + Math.max(0, (inner.width() - width - icon) / 2);
            ShopArt.icon(g, coin, left, box.y() + (box.height() - coin.height()) / 2, 1, UiPalette.GOLD);
            ShopArt.text(g, font, side.coins(), left + icon, middle(box, scale), scale, UiPalette.GOLD);
        }

        private void offer(Side side) {
            Map<Integer, Place> filled = side.places().stream().collect(Collectors.toMap(Place::slot, place -> place));
            boolean next = side.own();
            for (int slot : Deal.slots(side.own())) {
                Rect box = plan.places().get(slot);
                Place place = filled.get(slot);
                if (place != null) {
                    boolean changed = place.changed();
                    ShopArt.panel(g, box, changed ? CHANGED_FILL : UiPalette.BACKDROP,
                            side.own() && slot == pointed ? UiPalette.CYAN : changed ? UiPalette.ORANGE : UiPalette.BORDER);
                    ItemStack stack = stacks.apply(slot);
                    item(stack, box, "");
                    if (changed) {
                        String mark = ShopArt.fitting(font, List.of(deal.was(place, stack.getCount()), "changed", "!").stream()
                                .filter(value -> !value.isEmpty()).toList(), box.width() - 2);
                        over(mark, box.x() + 2, box.y() + 1, UiPalette.ORANGE);
                    }
                } else if (stacks.apply(slot).isEmpty()) {
                    // The server fills the places that its settings close.
                    ShopArt.panel(g, box, UiPalette.BACKDROP, UiPalette.BORDER);
                    if (next && box.width() >= PLACE) {
                        ShopArt.Icon plus = ShopArt.Icon.PLUS;
                        ShopArt.icon(g, plus, box.x() + (box.width() - plus.width()) / 2, box.y() + (box.height() - plus.height()) / 2, 1, UiPalette.DISABLED);
                    }
                    next = false;
                }
            }
        }

        private void shown(Place place, Rect box) {
            ItemStack stack = stacks.apply(place.slot());
            boolean named = box.width() >= NAMED_FROM && box.height() >= ICON + LINE;
            String real = realItem(stack).isEmpty() ? "" : stack.getItem().getDescription().getString();
            boolean both = named && !real.isEmpty() && box.height() >= ICON + 2 * LINE;
            int words = both ? 2 * LINE : named ? LINE : 0;
            Rect picture = new Rect(box.x(), box.y(), box.width(), box.height() - words);
            item(stack, picture, "x");
            if (named) {
                Rect line = new Rect(box.x() + 1, picture.bottom(), box.width() - 2, LINE);
                // With room for one line, what the item really is matters more than what a player called it.
                text(both || real.isEmpty() ? place.name() : real, line, both || real.isEmpty() ? UiPalette.TEXT : UiPalette.ORANGE, Align.CENTER, 1);
                if (both) {
                    text(real, new Rect(line.x(), line.bottom(), line.width(), LINE), UiPalette.ORANGE, Align.CENTER, 1);
                }
            } else if (!real.isEmpty()) {
                over("!", box.x() + 1, box.y(), UiPalette.ORANGE);
            }
        }

        private void nothing(Side side, Spot spot) {
            Rect band = spot.panel();
            Rect room = new Rect(band.x() + GAP, spot.caption().bottom(), band.width() - 2 * GAP, band.bottom() - spot.caption().bottom());
            boolean warning = !side.own() && side.empty();
            text(warning ? NOTHING_BACK : "No items", room, warning ? UiPalette.RED : UiPalette.MUTED, Align.CENTER, 1.5F, 1);
        }

        private void arrows() {
            Rect box = plan.arrows();
            ShopArt.Icon right = ShopArt.Icon.RIGHT;
            if (box.width() > right.width()) {
                int x = box.x() + (box.width() - right.width()) / 2;
                int y = box.y() + box.height() / 2;
                ShopArt.icon(g, right, x, y - right.height() - GAP, 1, UiPalette.CYAN);
                ShopArt.icon(g, ShopArt.Icon.LEFT, x, y + GAP, 1, UiPalette.GREEN);
            }
        }

        private void bell() {
            Rect box = plan.middle();
            boolean alert = deal.alert();
            ShopArt.panel(g, box, alert ? CHANGED_FILL : UiPalette.BACKDROP, alert ? UiPalette.ORANGE : 0);
            Rect inner = new Rect(box.x() + TIGHT, box.y() + 2, box.width() - 2 * TIGHT, box.height() - 4);
            if (!alert) {
                String news = deal.name(BELL);
                notes(news.isEmpty() ? deal.you().empty() ? List.of("Click an item in your inventory to offer it", "Click items to offer", "Offer")
                        : List.of("Nothing moves until you both confirm", "Not final yet", "Open") : List.of(news), inner, UiPalette.MUTED);
                return;
            }
            List<Line> lines = new ArrayList<>();
            String title = deal.name(BELL);
            lines.add(new Line(font.width(title) <= inner.width() ? title : "Changed:", UiPalette.TEXT));
            boolean flat = box.height() < 4 * LINE && box.width() >= WIDE_NOTE;
            List<String> changes = flat && !deal.changes().isEmpty() ? List.of(String.join(", ", deal.changes())) : deal.changes();
            changes.forEach(change -> lines.add(new Line(change, UiPalette.ORANGE)));
            if (box.width() >= WIDE_NOTE) {
                deal.lore(BELL).stream().filter(line -> line.startsWith(READY_OFF)).forEach(line -> lines.add(new Line(line, UiPalette.MUTED)));
            }
            lines(lines, inner);
        }

        private void footer() {
            boolean warning = deal.them().empty();
            String tax = String.join(", ", deal.them().coinFacts());
            List<String> texts = warning ? List.of(NOTHING_BACK)
                    : tax.isEmpty() ? List.of("If anything changes, you both check it again. No room? See your inbox.", CHECK_AGAIN, "Check it well")
                    : List.of(tax + ". " + CHECK_AGAIN, tax);
            notes(texts, plan.footer(), warning ? UiPalette.RED : UiPalette.MUTED);
        }

        private void button(int slot, Rect box) {
            String name = deal.name(slot);
            if (name.isEmpty()) {
                return;
            }
            boolean on = enabled(slot, InputConstants.MOUSE_BUTTON_LEFT);
            boolean hovered = on && slot == pointed;
            if (slot == CANCEL) {
                ShopArt.button(g, font, box, null, List.of(CANCEL_NAME, "Cancel"), on ? ShopArt.Look.QUIET : ShopArt.Look.OFF, hovered);
            } else if (slot == BACK) {
                ShopArt.button(g, font, box, ShopArt.Icon.BACK, List.of(name, "Back"), ShopArt.Look.QUIET, hovered);
            } else if (slot == MIDDLE_BUTTON && !deal.confirming()) {
                ShopArt.button(g, font, box, null, List.of("?"), ShopArt.Look.QUIET, slot == pointed);
            } else if (!on) {
                waiting(name, box);
            } else if (name.equals(NOT_READY_NAME)) {
                ShopArt.button(g, font, box, null, List.of("Take back ready", NOT_READY_NAME), ShopArt.Look.OUTLINED, hovered);
            } else {
                ShopArt.button(g, font, box, ShopArt.Icon.CHECK, slot == READY ? List.of(READY_NAME) : List.of(CONFIRM_TITLE, CONFIRM_NAME),
                        ShopArt.Look.PRIMARY, hovered);
            }
        }

        private void waiting(String name, Rect box) {
            Matcher countdown = COUNTDOWN.matcher(name);
            boolean counting = countdown.matches();
            ShopArt.button(g, font, box, null, List.of(counting ? name + ELLIPSIS : name), ShopArt.Look.OFF, false);
            if (counting) {
                double left = Math.min(1, Double.parseDouble(countdown.group(1)) / READY_SECONDS);
                ShopArt.bar(g, new Rect(box.x() + 1, box.bottom() - 2, box.width() - 2, 2), 1 - left, UiPalette.CYAN);
            }
        }

        private void item(ItemStack stack, Rect box, String times) {
            int room = Math.min(box.width(), box.height()) - 2;
            if (room <= 0 || stack.isEmpty()) {
                return;
            }
            // Half steps keep the pixels of an item even.
            float scale = room < ICON ? (float) room / ICON : Math.min(3, room * 2 / ICON / 2F);
            int size = Math.round(ICON * scale);
            int x = box.x() + (box.width() - size) / 2;
            int y = box.y() + (box.height() - size) / 2;
            ShopArt.item(g, font, stack, x, y, scale, 0, 0);
            if (stack.getCount() > 1) {
                String count = times + stack.getCount();
                int right = Math.min(box.right() - 1, x + size + 2);
                over(count, Math.max(box.x(), right - font.width(count)), Math.min(box.bottom() - 1, y + size + 1) - GLYPH, UiPalette.TEXT);
            }
        }

        private void over(String value, int x, int y, int color) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            ShopArt.text(g, font, value, x, y, 1, color);
            g.pose().popPose();
        }

        private float scale(String value, Rect box, float... largestFirst) {
            for (float scale : largestFirst) {
                if (font.width(value) * scale <= box.width() && GLYPH * scale <= box.height()) {
                    return scale;
                }
            }
            return largestFirst[largestFirst.length - 1];
        }

        private void text(String value, Rect box, int color, Align align, float... largestFirst) {
            if (box.height() < GLYPH || box.width() <= 0) {
                return;
            }
            float scale = scale(value, box, largestFirst);
            String shown = fit(value, (int) (box.width() / scale));
            int width = (int) Math.ceil(font.width(shown) * scale);
            int x = switch (align) {
                case LEFT -> box.x();
                case CENTER -> box.x() + (box.width() - width) / 2;
                case RIGHT -> box.right() - width;
            };
            if (!shown.isEmpty()) {
                ShopArt.text(g, font, shown, x, middle(box, scale), scale, color);
            }
        }

        private static int middle(Rect box, float scale) {
            return box.y() + (int) Math.max(0, (box.height() - GLYPH * scale) / 2);
        }

        /** The first text that fits completely, in the middle. */
        private void notes(List<String> longestFirst, Rect box, int color) {
            for (String note : longestFirst) {
                List<String> wrapped = wrap(note, box.width());
                if (wrapped.size() * LINE - 2 <= box.height() && wrapped.stream().allMatch(line -> font.width(line) <= box.width())) {
                    lines(List.of(new Line(note, color)), box);
                    return;
                }
            }
        }

        // What does not fit is in the tooltip, and the last line shows that there is more.
        private void lines(List<Line> lines, Rect box) {
            int most = (box.height() + LINE - GLYPH) / LINE;
            if (most <= 0 || box.width() <= 0) {
                return;
            }
            List<Line> all = lines.stream().flatMap(line -> wrap(line.text(), box.width()).stream().map(part -> new Line(part, line.color()))).toList();
            int count = Math.min(most, all.size());
            int y = box.y() + (box.height() - count * LINE + LINE - GLYPH) / 2;
            for (int i = 0; i < count; i++) {
                Line line = all.get(i);
                String value = i == count - 1 && all.size() > count ? fit(line.text() + " " + ELLIPSIS, box.width()) : line.text();
                text(value, new Rect(box.x(), y + i * LINE, box.width(), GLYPH), line.color(), Align.CENTER, 1);
            }
        }

        private List<String> wrap(String value, int width) {
            return font.getSplitter().splitLines(value, Math.max(1, width), Style.EMPTY).stream().map(FormattedText::getString).toList();
        }

        private String fit(String value, int width) {
            if (font.width(value) <= width) {
                return value;
            }
            int head = width - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + ELLIPSIS;
        }
    }
}
