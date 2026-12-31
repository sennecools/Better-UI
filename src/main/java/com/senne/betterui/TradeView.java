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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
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
    private static final String ADD_COINS = "Add coins";
    private static final String ROW_CHANGED = "This row changed";
    private static final String TAKE_BACK = "Click to take it back";
    private static final String CHANGED_OFFER = " changed the offer";
    private static final String READY_OFF = "Ready is off";
    private static final String NOTHING_BACK = "You get nothing back";
    private static final String CHECK_AGAIN = "If anything changes, you both check it again";
    private static final Pattern COINS = Pattern.compile("(?:You add|You give|You get|\\S+ adds) (.+)");
    private static final Pattern CHANGE = Pattern.compile("(.+): (\\d+) -> (\\d+)");
    private static final Pattern ANY_CHANGE = Pattern.compile("(.+): (.+) -> (.+)");
    private static final Pattern BALANCE = Pattern.compile("(.+) -> (.+)");
    private static final Pattern WITH_UNIT = Pattern.compile("([^ ]*\\d) (\\D+)");
    private static final Pattern COUNTDOWN = Pattern.compile("Ready in (\\d+)");
    private static final int READY_SECONDS = 3;

    private static final int GAP = Ui.SMALL;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int PLACE = 18;
    private static final int OVER_ITEM_Z = 200;
    private static final int TALL_FROM = 150;
    private static final int ROOMY_FROM = 230;
    private static final int LOW_BELOW = 80;
    private static final int STRIP = 14;
    private static final int LETTER = 6;
    private static final int LONGEST_STATE = "Not ready".length();
    private static final int MAX_LOW_PLACE = 28;
    private static final int MAX_PLACE = 48;
    private static final int WIDE_PANEL = 200;
    private static final int WIDE_CONFIRM = 480;
    private static final int MAX_HEAD = 96;
    private static final int WIDE_NOTE = 120;
    private static final int NAMED_FROM = 48;
    private static final int BOARD_WIDTH = 660;
    private static final int LEAST_BOARD_WIDTH = 500;
    private static final int LEAST_BOARD_HEIGHT = 230;
    private static final int FULL_BOARD_HEIGHT = 340;
    private static final int POCKETS_WIDTH = 162;
    private static final int POCKETS_HEIGHT = 76;
    private static final int PLACE_GAP = 3;
    private static final int TAGGED_FROM = 30;
    private static final int TAG_HEIGHT = 13;
    private static final int CHIP_WIDTH = 104;
    private static final int ENTRY_WIDTH = 104;
    private static final int HALF_CAPTION = 30;
    private static final int ONE_ROW = 5;
    private static final int TWO_LINES_FROM = 48;
    private static final int BIG_ICON = 64;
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
            return places.stream().anyMatch(Place::changed) || coinFacts.contains(CHANGED);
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
            return !place.changed() || before.size() != 1 ? "" : before.getFirst().equals("0") ? "new" : "was " + before.getFirst();
        }
    }

    /** Where one side stands; the panel is empty when the person and the offer have no frame around them. */
    private record Spot(Rect panel, Rect person, boolean column, Rect caption, Rect coins) {
    }

    /** The board has each side's goods in a panel of their own; the other layouts are for small windows. */
    private record Plan(PageFrame page, boolean board, Spot you, Spot them, Map<Integer, Rect> places, Rect middle, Rect arrows,
                        Map<Integer, Rect> buttons, @Nullable Rect inventory) {
        static final Plan EMPTY = new Plan(PageFrame.of(NOWHERE), false, new Spot(NOWHERE, NOWHERE, false, NOWHERE, NOWHERE),
                new Spot(NOWHERE, NOWHERE, false, NOWHERE, NOWHERE), Map.of(), NOWHERE, NOWHERE, Map.of(), null);

        Spot spot(boolean own) {
            return own ? you : them;
        }
    }

    @Nullable
    private Deal deal;
    private Plan plan = Plan.EMPTY;
    /** Whether the last picture had no room for a whole amount; then nobody can agree to it. */
    private boolean amountHidden;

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
        boolean confirming = deal.confirming();
        PageFrame frame = PageFrame.of(area);
        plan = fitsBoard(area) ? confirming ? confirmBoard(frame) : offerBoard(frame)
                : confirming ? confirmation(frame) : area.height() < TALL_FROM ? low(frame) : tall(frame);
        amountHidden = false;
        // The arrow keys start at the first card, so the offers come first.
        for (boolean own : new boolean[]{true, false}) {
            deal.side(own).places().forEach(place -> add(cells, place.slot(), plan.places().get(place.slot())));
            add(cells, own ? YOUR_COINS : THEIR_COINS, plan.spot(own).coins());
        }
        add(cells, BELL, plan.middle());
        add(cells, YOU, head(plan));
        add(cells, THEM, plan.them().person());
        plan.buttons().forEach((slot, box) -> add(cells, slot, box));
        return new MenuLayout(cells, 0, 1, null);
    }

    // The inventory slots stand in the same panel, so only the part above them is the head.
    private static Rect head(Plan plan) {
        Rect person = plan.you().person();
        return plan.inventory() == null ? person
                : new Rect(person.x(), person.y(), person.width(), plan.inventory().y() - Ui.WIDE - person.y());
    }

    private static boolean fitsBoard(Rect area) {
        return area.width() >= LEAST_BOARD_WIDTH && area.height() >= LEAST_BOARD_HEIGHT;
    }

    private static boolean full(Rect area) {
        return area.height() >= FULL_BOARD_HEIGHT;
    }

    @Override
    public boolean holdsInventory(Rect content) {
        return fitsBoard(content);
    }

    @Override
    @Nullable
    public Rect inventory() {
        return plan.inventory();
    }

    private static Plan offerBoard(PageFrame page) {
        Rect area = page.area();
        boolean full = full(area);
        int gap = full ? Ui.NORMAL : Ui.SMALL;
        int top = page.title().bottom() + (full ? gap : 0);
        int barHeight = full ? 42 : 24;
        int barBottom = (full ? page.answers().note() : page.answers().yes()).y() - gap;
        Rect bar = new Rect(area.x(), barBottom - barHeight, area.width(), barHeight);
        int height = bar.y() - gap - top;

        int missing = BOARD_WIDTH - area.width();
        int yours = missing == 0 ? 184 : 178;
        int theirs = Math.max(72, 139 - missing * 45 / 100);
        int width = (area.width() - yours - theirs - 36) / 2;
        Rect you = new Rect(area.x(), top, yours, height);
        Rect them = new Rect(area.right() - theirs, top, theirs, height);
        Rect give = new Rect(you.right() + Ui.NORMAL, top, width, height);
        Rect get = new Rect(them.x() - Ui.NORMAL - width, top, width, height);
        Rect inventory = new Rect(you.x() + (yours - POCKETS_WIDTH) / 2, you.bottom() - (full ? 115 : 94), POCKETS_WIDTH, POCKETS_HEIGHT);
        Map<Integer, Rect> places = new HashMap<>();
        return new Plan(page, true, goods(places, give, you, full, true), goods(places, get, them, full, false), places, bar,
                new Rect(give.right(), top, get.x() - give.right(), height), offerButtons(page, page.size().main), inventory);
    }

    private static Spot goods(Map<Integer, Rect> places, Rect panel, Rect person, boolean full, boolean own) {
        int head = full ? 25 : 16;
        int coins = full ? 27 : 18;
        int gaps = (SIDE_COLUMNS - 1) * PLACE_GAP;
        int room = panel.height() - head - coins - 7;
        int size = Math.min((panel.width() - 12 - gaps) / SIDE_COLUMNS, (room - gaps - GAP) / SIDE_ROWS);
        int block = SIDE_COLUMNS * size + gaps;
        int left = panel.x() + (panel.width() - block) / 2;
        grid(places, own, left, panel.y() + head + (room - block) / 2, size, PLACE_GAP, SIDE_COLUMNS);
        return new Spot(panel, person, true, new Rect(panel.x(), panel.y(), panel.width(), head),
                new Rect(left, panel.bottom() - 7 - coins, block, coins));
    }

    private static Map<Integer, Rect> offerButtons(PageFrame page, int height) {
        Rect ready = page.answers().yes();
        Rect cancel = page.answers().no();
        int y = ready.bottom() - height;
        int help = Math.min(height, Ui.Button.NORMAL.height);
        int helpX = cancel.right() + page.size().gap;
        Map<Integer, Rect> buttons = new LinkedHashMap<>();
        buttons.put(READY, new Rect(ready.x(), y, ready.width(), height));
        buttons.put(CANCEL, new Rect(cancel.x(), y, cancel.width(), height));
        buttons.put(MIDDLE_BUTTON, new Rect(helpX, y + (height - help) / 2, Math.min(help, page.area().right() - helpX), help));
        return buttons;
    }

    // The answers stand above the row of Ready, so the second half of a double click never lands on Confirm.
    private static Map<Integer, Rect> confirmButtons(PageFrame page) {
        Rect area = page.area();
        Rect above = new Rect(area.x(), area.y(), area.width(), area.height() - page.size().main - Ui.TIGHT);
        PageFrame.Answers answers = new PageFrame(above, page.size()).answers();
        Map<Integer, Rect> buttons = new LinkedHashMap<>();
        buttons.put(MIDDLE_BUTTON, answers.yes());
        buttons.put(CANCEL, answers.no());
        buttons.put(BACK, page.back());
        return buttons;
    }

    private Plan confirmBoard(PageFrame page) {
        Rect area = page.area();
        boolean full = full(area);
        Map<Integer, Rect> buttons = confirmButtons(page);
        int top = area.y() + (full ? 32 : 20);
        int height = buttons.get(MIDDLE_BUTTON).y() - (full ? Ui.NORMAL : Ui.SMALL) - top;
        int person = Math.max(100, 150 - (BOARD_WIDTH - area.width()) * 35 / 100);
        Rect you = new Rect(area.x(), top, person, height);
        Rect them = new Rect(area.right() - person, top, person, height);
        int band = (height - GAP) / 2;
        Rect give = new Rect(you.right() + Ui.NORMAL, top, them.x() - you.right() - 2 * Ui.NORMAL, band);
        Rect get = new Rect(give.x(), top + height - band, give.width(), band);
        Map<Integer, Rect> places = new HashMap<>();
        return new Plan(page, true, entries(places, give, you, full, true), entries(places, get, them, full, false), places,
                NOWHERE, NOWHERE, buttons, null);
    }

    // Coins are an entry like the items while there is room for the whole amount, else they stand beside the caption.
    private Spot entries(Map<Integer, Rect> places, Rect band, Rect person, boolean full, boolean own) {
        int head = full ? 19 : STRIP;
        List<Integer> shown = new ArrayList<>(deal.side(own).places().stream().map(Place::slot).toList());
        boolean pays = !deal.side(own).paysNothing();
        boolean entry = (shown.size() + 1) * ENTRY_WIDTH <= band.width() - 2 * GAP && amountWidth(number(deal.side(own).coins())) <= ENTRY_WIDTH;
        if (pays && entry) {
            shown.add(own ? YOUR_COINS : THEIR_COINS);
        }
        int rows = shown.size() > ONE_ROW ? 2 : 1;
        int perRow = Math.max(1, Math.ceilDiv(shown.size(), rows));
        int width = Math.min(ENTRY_WIDTH, (band.width() - 2 * GAP) / perRow);
        int height = (band.height() - head) / rows;
        int beside = band.width() / 2 - HALF_CAPTION;
        Rect coins = pays ? new Rect(band.right() - beside, band.y(), beside - GAP, head) : NOWHERE;
        for (int i = 0; i < shown.size(); i++) {
            int row = i / perRow;
            int inRow = Math.min(perRow, shown.size() - row * perRow);
            Rect box = new Rect(band.x() + (band.width() - inRow * width) / 2 + i % perRow * width, band.y() + head + row * height, width, height);
            if (shown.get(i) == YOUR_COINS || shown.get(i) == THEIR_COINS) {
                coins = box;
            } else {
                places.put(shown.get(i), box);
            }
        }
        return new Spot(band, person, true, new Rect(band.x(), band.y(), band.width(), head), coins);
    }

    private void add(List<Cell> cells, int slot, @Nullable Rect box) {
        if (box != null && box.width() > 0 && box.height() > 0 && deal.entries().containsKey(slot)) {
            cells.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private Plan low(PageFrame page) {
        Rect area = page.area();
        Map<Integer, Rect> buttons = offerButtons(page, area.height() < LOW_BELOW ? Ui.Button.SMALL.height : page.size().main);
        int half = (area.width() - GAP) / 2;
        Spot you = strip(area.x(), area.y(), half, true);
        Spot them = strip(area.right() - half, area.y(), half, false);
        int top = area.y() + STRIP + Ui.TIGHT;
        int room = buttons.get(READY).y() - Ui.TIGHT - top;
        boolean threeRows = room >= SIDE_ROWS * PLACE;
        int rows = threeRows ? SIDE_ROWS : 2;
        int columns = threeRows ? SIDE_COLUMNS : 5;
        int size = Math.clamp(Math.min(room / rows, (half - 26) / columns), 0, MAX_LOW_PLACE);
        Map<Integer, Rect> places = new HashMap<>();
        int width = columns * size;
        grid(places, true, area.x(), top, size, 0, columns);
        grid(places, false, area.right() - width, top, size, 0, columns);
        Rect middle = new Rect(area.x() + width + GAP, top, area.width() - 2 * (width + GAP), rows * size);
        return new Plan(page, false, you, them, places, middle, NOWHERE, buttons, null);
    }

    // The font is not known while arranging; six pixels is the widest ordinary character.
    private static int amountWidth(String amount) {
        return ShopArt.Icon.COIN.width() + GAP + LETTER * amount.length();
    }

    private Spot strip(int x, int y, int width, boolean own) {
        int longest = Math.max(0, width - 2 * STRIP - GAP);
        Side side = deal.side(own);
        int coins = Math.min(longest, Math.max(62, amountWidth(number(side.coins())) + 2 * GAP));
        // The currency only takes room that the name and the state never need, so nothing moves when the state changes.
        int free = width - Ui.TIGHT - STRIP - 2 * GAP - LETTER * (side.name().length() + LONGEST_STATE);
        int named = amountWidth(side.coins()) + 2 * GAP;
        coins = named <= free ? Math.max(coins, named) : coins;
        int person = width - coins - Ui.TIGHT;
        return own ? new Spot(NOWHERE, new Rect(x, y, person, STRIP), false, NOWHERE, new Rect(x + person + Ui.TIGHT, y, coins, STRIP))
                : new Spot(NOWHERE, new Rect(x + coins + Ui.TIGHT, y, person, STRIP), false, NOWHERE, new Rect(x, y, coins, STRIP));
    }

    private static Plan tall(PageFrame page) {
        Rect area = page.area();
        Map<Integer, Rect> buttons = offerButtons(page, page.size().main);
        int note = area.height() >= ROOMY_FROM ? 34 : 26;
        Rect middle = new Rect(area.x(), buttons.get(READY).y() - GAP - note, area.width(), note);
        int height = middle.y() - GAP - area.y();
        int between = area.width() >= 320 ? 14 : GAP;
        int width = (area.width() - between) / 2;
        Map<Integer, Rect> places = new HashMap<>();
        Spot you = panel(places, new Rect(area.x(), area.y(), width, height), true);
        Spot them = panel(places, new Rect(area.right() - width, area.y(), width, height), false);
        Rect arrows = between > GAP ? new Rect(area.x() + width, area.y(), area.width() - 2 * width, height) : NOWHERE;
        return new Plan(page, false, you, them, places, middle, arrows, buttons, null);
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
        grid(places, own, left, grid, size, 0, SIDE_COLUMNS);
        int below = grid + SIDE_ROWS * size + GAP;
        if (!beside) {
            Rect row = new Rect(panel.x() + GAP, top, panel.width() - 2 * GAP, head);
            return new Spot(panel, row, false, NOWHERE, new Rect(row.x(), below, row.width(), coins));
        }
        int room = panel.width() - width - 3 * GAP;
        Rect person = new Rect(own ? panel.x() + GAP : panel.right() - GAP - room, panel.y() + GAP, room, panel.height() - 2 * GAP);
        return new Spot(panel, person, true, new Rect(left, top, width, head), new Rect(left, below, width, coins));
    }

    private static void grid(Map<Integer, Rect> places, boolean own, int left, int top, int size, int gap, int columns) {
        List<Integer> slots = Deal.slots(own);
        for (int i = 0; i < slots.size(); i++) {
            places.put(slots.get(i), new Rect(left + i % columns * (size + gap), top + i / columns * (size + gap), size, size));
        }
    }

    private Plan confirmation(PageFrame page) {
        Rect area = page.area();
        Map<Integer, Rect> buttons = confirmButtons(page);
        boolean column = area.width() >= WIDE_CONFIRM;
        int bottom = buttons.get(MIDDLE_BUTTON).y() - Ui.TIGHT;
        int person = column ? Math.clamp(area.width() / 5, 90, 140) : (area.width() - GAP) / 2;
        int personHeight = column ? bottom - area.y() : ICON;
        Rect left = new Rect(area.x(), area.y(), person, personHeight);
        Rect right = new Rect(area.right() - person, area.y(), person, personHeight);
        int x = column ? left.right() + GAP : area.x();
        int top = column ? area.y() : left.bottom() + Ui.TIGHT;
        int width = column ? right.x() - GAP - x : area.width();
        int band = (bottom - top - Ui.TIGHT) / 2;
        Map<Integer, Rect> places = new HashMap<>();
        return new Plan(page, false, band(places, new Rect(x, top, width, band), left, column, true),
                band(places, new Rect(x, bottom - band, width, band), right, column, false),
                places, NOWHERE, NOWHERE, buttons, null);
    }

    private Spot band(Map<Integer, Rect> places, Rect band, Rect person, boolean column, boolean own) {
        int head = band.height() >= 70 ? 18 : band.height() >= 50 ? 16 : 12;
        int half = band.width() / 2 - GAP;
        List<Place> offered = deal.side(own).places();
        Rect row = new Rect(band.x() + GAP, band.y() + head + 1, band.width() - 2 * GAP, band.height() - head - 2);
        for (int i = 0; i < offered.size(); i++) {
            int from = i * row.width() / offered.size();
            int to = (i + 1) * row.width() / offered.size();
            places.put(offered.get(i).slot(), new Rect(row.x() + from, row.y(), to - from, row.height()));
        }
        return new Spot(band, person, column, new Rect(band.x() + Ui.NORMAL, band.y(), half - GAP, head),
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
                case MIDDLE_BUTTON -> name.equals(CONFIRM_NAME) && !amountHidden;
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

    /** The amount without the name of the currency, such as "250" for "250 coins". */
    private static String number(String amount) {
        Matcher parts = WITH_UNIT.matcher(amount);
        return parts.matches() ? parts.group(1) : amount;
    }

    private static String unit(String amount) {
        Matcher parts = WITH_UNIT.matcher(amount);
        return parts.matches() ? parts.group(2) : "coins";
    }

    private static String enchantments(ItemStack stack) {
        ItemEnchantments own = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        ItemEnchantments all = own.isEmpty() ? stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY) : own;
        return all.entrySet().stream().map(entry -> Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString())
                .sorted().collect(Collectors.joining(", "));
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

    private record Line(String text, int color) {
    }

    /** A part of one line; an arrow stands for "becomes". */
    private record Piece(String text, int color, boolean arrow) {
        static final Piece BECOMES = new Piece("", UiPalette.ORANGE, true);

        static Piece plain(String text) {
            return new Piece(text, UiPalette.TEXT, false);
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
            amountHidden = false;
            boolean confirming = deal.confirming();
            Rect area = plan.page().area();
            if (plan.board()) {
                Ui.Type type = confirming && full(area) ? Ui.Type.HERO : Ui.Type.TITLE;
                line(confirming ? "Make this trade?" : "Trade with " + deal.them().name(), area, area.y(), type, UiPalette.TEXT);
            }
            side(deal.you());
            side(deal.them());
            if (confirming) {
                confirmNote();
            } else {
                arrows();
                try (Motion.Scope ignored = Motion.enter(g, plan.middle(), 3)) {
                    if (plan.board()) {
                        bar(plan.middle());
                    } else {
                        bell();
                    }
                }
                if (plan.board() && full(area)) {
                    marked(ShopArt.Icon.SHIELD, "Nothing moves until you both confirm", plan.page().answers().note(), UiPalette.TEXT);
                }
            }
            plan.buttons().forEach(this::button);
        }

        private void side(Side side) {
            Spot spot = plan.spot(side.own());
            boolean confirming = deal.confirming();
            boolean framed = spot.panel().width() > 0;
            boolean apart = plan.board() || confirming || !framed;
            boolean own = side.own();
            if (!apart) {
                int index = own ? 0 : 1;
                try (Motion.Scope ignored = Motion.enter(g, spot.panel(), index)) {
                    Ui.card(g, spot.panel(), state(side), false);
                    offered(side, spot, index);
                    who(side, spot);
                }
                return;
            }
            // The host draws the inventory afterwards, so the panel under it must not fade over it.
            try (Motion.Scope ignored = own && plan.inventory() != null ? Motion.Scope.NONE : Motion.enter(g, spot.person(), own ? 0 : 3)) {
                Ui.card(g, spot.person(), state(side), false);
                who(side, spot);
            }
            int index = own ? 1 : 2;
            try (Motion.Scope ignored = framed ? Motion.enter(g, spot.panel(), index) : Motion.Scope.NONE) {
                if (framed) {
                    Ui.card(g, spot.panel(), Ui.State.PLAIN, false);
                }
                offered(side, spot, index);
            }
        }

        private void offered(Side side, Spot spot, int index) {
            boolean confirming = deal.confirming();
            if (plan.board() && confirming) {
                goods(side, spot);
                return;
            }
            if (spot.caption().width() > 0) {
                Ui.text(g, font, caption(side), spot.caption(), Ui.Type.HEADING, confirming ? Ui.Align.LEFT : Ui.Align.CENTER, color(side));
            }
            coins(side, spot.coins(), index);
            if (!confirming) {
                offer(side, index);
            } else if (side.places().isEmpty()) {
                nothing(side, spot);
            } else {
                side.places().forEach(place -> shown(place, plan.places().get(place.slot())));
            }
        }

        private void who(Side side, Spot spot) {
            if (side.own() && plan.inventory() != null) {
                you(spot.person(), plan.inventory());
            } else if (spot.column()) {
                person(side, spot.person());
            } else {
                row(side, spot.person());
            }
        }

        private static String caption(Side side) {
            return side.own() ? "You give" : "You get";
        }

        private static int color(Side side) {
            return side.own() ? UiPalette.CYAN : UiPalette.GREEN;
        }

        private static Ui.State state(Side side) {
            return side.done() ? Ui.State.DONE : side.changed() ? Ui.State.CHANGED : Ui.State.PLAIN;
        }

        private static int stateColor(Side side) {
            return side.done() ? UiPalette.GREEN : side.state().equals("your turn") ? UiPalette.CYAN : UiPalette.MUTED;
        }

        private void you(Rect panel, Rect inventory) {
            Side side = deal.you();
            int label = inventory.y() - Ui.WIDE;
            int room = label - panel.y();
            if (room >= 60) {
                cube(side, panel.x() + 14, panel.y() + 10, 42);
                Rect right = new Rect(panel.x() + 68, panel.y() + 12, panel.width() - 80, Ui.Type.TITLE.height());
                Ui.text(g, font, side.name(), right, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.TEXT);
                chip(side, right, right.bottom() + Ui.NORMAL);
            } else {
                int size = Math.clamp((room - 2 * GAP) * 7 / 8, 0, 42);
                cube(side, inventory.x(), panel.y() + GAP, size);
                int left = inventory.x() + size + Ui.NORMAL;
                beside(side, new Rect(left, panel.y(), inventory.right() - left, room), true);
            }
            Ui.text(g, font, "Your inventory", new Rect(inventory.x(), label, inventory.width(), GLYPH), Ui.Type.BODY, Ui.Align.LEFT, UiPalette.TEXT);
            line("Click an item to offer it", panel, inventory.bottom() + (full(plan.page().area()) ? 11 : 5), Ui.Type.BODY, UiPalette.MUTED);
            if (full(plan.page().area())) {
                marked(ShopArt.Icon.SHIELD, "Still in your bag", new Rect(panel.x(), panel.bottom() - 15, panel.width(), GLYPH), UiPalette.GREEN);
            }
        }

        private void person(Side side, Rect box) {
            int words = Ui.Type.TITLE.height() + GAP + Ui.Button.SMALL.height + GAP + 2 * Ui.LINE;
            int size = Math.clamp(Math.min(box.width() - 4 * GAP, (box.height() - words - 3 * GAP) * 7 / 8), 0, MAX_HEAD);
            int height = ShopArt.cubeHeight(size);
            int y = box.y() + Math.max(GAP, (box.height() - height - GAP - words) / 2);
            cube(side, box.x() + (box.width() - size) / 2, y, size);
            Rect name = new Rect(box.x() + GAP, y + height + GAP, box.width() - 2 * GAP, Ui.Type.TITLE.height());
            Ui.text(g, font, side.name(), name, Ui.Type.TITLE, Ui.Align.CENTER, UiPalette.TEXT);
            chip(side, name, name.bottom() + GAP);
            Rect below = new Rect(name.x(), name.bottom() + 2 * GAP + Ui.Button.SMALL.height, name.width(), 2 * Ui.LINE);
            if (deal.confirming() && side.own() && balance(side, below)) {
                return;
            }
            List<Line> notes = new ArrayList<>();
            if (!deal.confirming() && !side.own() && side.changed()) {
                notes.add(new Line("Changed the offer", UiPalette.ORANGE));
            }
            side.facts().forEach(fact -> notes.add(new Line(fact, UiPalette.MUTED)));
            lines(notes, below);
        }

        private boolean balance(Side side, Rect box) {
            Matcher coins = side.facts().stream().map(BALANCE::matcher).filter(Matcher::matches).findFirst().orElse(null);
            if (coins == null) {
                return false;
            }
            line("Your coins", box, box.y(), Ui.Type.BODY, UiPalette.MUTED);
            Rect row = new Rect(box.x(), box.y() + Ui.WIDE, box.width(), GLYPH);
            int coin = ShopArt.Icon.COIN.width() + GAP;
            String now = coins.group(1);
            String after = coins.group(2);
            for (List<Piece> pieces : List.of(becomes(now, after), becomes(number(now), after), becomes(number(now), number(after)))) {
                int free = row.width() - width(pieces, 1) - coin;
                if (free >= 0) {
                    ShopArt.icon(g, ShopArt.Icon.COIN, row.x() + free / 2, row.y(), 1, UiPalette.GOLD);
                    pieces(pieces, row.x() + free / 2 + coin, row.y(), 1);
                    return true;
                }
            }
            DecisionView.price(g, font, after, row, Ui.Type.BODY, Ui.Align.CENTER, UiPalette.GOLD);
            return true;
        }

        private static List<Piece> becomes(String now, String after) {
            return List.of(new Piece(now, UiPalette.MUTED, false), new Piece("", UiPalette.MUTED, true), new Piece(after, UiPalette.GOLD, false));
        }

        private int width(List<Piece> pieces, float scale) {
            return pieces.stream().mapToInt(piece -> piece.arrow() ? ShopArt.Icon.RIGHT.width() + 2 * GAP
                    : (int) Math.ceil(font.width(piece.text()) * scale)).sum();
        }

        private void pieces(List<Piece> pieces, int left, int y, float scale) {
            int x = left;
            for (Piece piece : pieces) {
                if (piece.arrow()) {
                    ShopArt.Icon arrow = ShopArt.Icon.RIGHT;
                    ShopArt.icon(g, arrow, x + GAP, y + Math.round((GLYPH * scale - arrow.height()) / 2), 1, piece.color());
                } else {
                    ShopArt.text(g, font, piece.text(), x, y, scale, piece.color());
                }
                x += width(List.of(piece), scale);
            }
        }

        private void cube(Side side, int x, int y, int size) {
            LocalPlayer player = side.own() ? Minecraft.getInstance().player : null;
            ShopArt.cube(g, font, player == null ? side.name() : player.getGameProfile().getName(), x, y, size, side.own());
        }

        private void chip(Side side, Rect room, int y) {
            int width = Math.min(CHIP_WIDTH, room.width());
            Rect chip = new Rect(room.x() + (room.width() - width) / 2, y, width, Ui.Button.SMALL.height);
            Ui.card(g, chip, side.done() ? Ui.State.DONE : Ui.State.FIELD, false);
            if (side.done() && font.width(side.status()) + ShopArt.Icon.CHECK.width() + GAP <= width) {
                marked(ShopArt.Icon.CHECK, side.status(), chip, UiPalette.GREEN);
            } else {
                Ui.text(g, font, side.status(), chip, Ui.Type.BODY, Ui.Align.CENTER, stateColor(side));
            }
        }

        // The other player is mirrored, with the head on the outside.
        private void row(Side side, Rect box) {
            int size = Math.min(box.height() - 2, box.width());
            boolean own = side.own();
            LocalPlayer player = own ? Minecraft.getInstance().player : null;
            ShopArt.head(g, font, player == null ? side.name() : player.getGameProfile().getName(),
                    own ? box.x() + 1 : box.right() - 1 - size, box.y() + 1, size);
            beside(side, new Rect(box.x() + (own ? size + GAP : 2), box.y(), box.width() - size - GAP - 2, box.height()), own);
        }

        /** The name and the state on one line, or only a check when there is no room for the state. */
        private void beside(Side side, Rect room, boolean fromLeft) {
            Ui.Align align = fromLeft ? Ui.Align.LEFT : Ui.Align.RIGHT;
            Ui.text(g, font, side.name(), room, Ui.Type.BODY, align, UiPalette.TEXT);
            int used = Math.min(room.width(), font.width(side.name())) + GAP;
            Rect rest = new Rect(fromLeft ? room.x() + used : room.x(), room.y(), room.width() - used, room.height());
            ShopArt.Icon check = ShopArt.Icon.CHECK;
            if (font.width(side.status()) <= rest.width()) {
                Ui.text(g, font, side.status(), rest, Ui.Type.BODY, align, stateColor(side));
            } else if (side.done() && rest.width() >= check.width()) {
                ShopArt.icon(g, check, fromLeft ? rest.x() : rest.right() - check.width(),
                        rest.y() + (rest.height() - check.height()) / 2, 1, UiPalette.GREEN);
            }
        }

        private void coins(Side side, Rect box, int index) {
            boolean editable = side.own() && !deal.confirming();
            boolean hovered = editable && pointed == YOUR_COINS;
            try (Motion.Scope ignored = deal.confirming() ? Motion.Scope.NONE : Motion.card(g, box, index, hovered)) {
                amount(side, box, editable, hovered);
            }
        }

        private void amount(Side side, Rect box, boolean editable, boolean hovered) {
            if (!deal.confirming()) {
                Ui.card(g, box, side.coinFacts().contains(CHANGED) ? Ui.State.CHANGED : editable ? Ui.State.GOLD : Ui.State.FIELD, hovered);
            }
            Ui.Align align = deal.confirming() ? Ui.Align.RIGHT : Ui.Align.CENTER;
            Rect inner = new Rect(box.x() + GAP, box.y(), box.width() - 2 * GAP, box.height());
            int coin = ShopArt.Icon.COIN.width() + GAP;
            // The pen goes before the currency does.
            String amount = coin + font.width(side.coins()) <= inner.width() ? side.coins() : number(side.coins());
            ShopArt.Icon pen = ShopArt.Icon.PEN;
            int beside = inner.width() - pen.width() - GAP;
            if (editable && beside >= coin + font.width(side.paysNothing() ? ADD_COINS : amount)) {
                ShopArt.icon(g, pen, inner.right() - pen.width(), box.y() + (box.height() - pen.height()) / 2, 1, UiPalette.GOLD);
                inner = new Rect(inner.x(), inner.y(), beside, inner.height());
            }
            if (side.paysNothing()) {
                Ui.text(g, font, editable ? ADD_COINS : "No coins", inner, Ui.Type.BODY, align, hovered ? UiPalette.CYAN : UiPalette.MUTED);
            } else {
                money(side.coins(), inner, align);
            }
        }

        // The tooltip has an amount that does not fit, and Confirm waits for a window that shows it.
        private String money(String amount, Rect box, Ui.Align align) {
            Ui.Type type = box.height() <= Ui.Type.TITLE.height() ? Ui.Type.HEADING : Ui.Type.TITLE;
            boolean fits = ShopArt.Icon.COIN.width() + GAP + font.width(number(amount)) <= box.width();
            String shown = fits ? DecisionView.price(g, font, amount, box, type, align, UiPalette.GOLD) : "";
            if (shown.isEmpty()) {
                amountHidden = true;
                Ui.text(g, font, "Coins", box, Ui.Type.BODY, align, UiPalette.GOLD);
            }
            return shown;
        }

        private void bar(Rect box) {
            boolean alert = deal.alert();
            Ui.card(g, box, alert ? Ui.State.CHANGED : Ui.State.PLAIN, false);
            boolean large = box.height() >= 40;
            if (!alert) {
                String news = deal.name(BELL);
                boolean start = deal.you().empty() && deal.them().empty();
                Ui.text(g, font, !news.isEmpty() ? news : start ? "Click an item or add coins to start" : "Check both sides, then press Ready",
                        box, large ? Ui.Type.HEADING : Ui.Type.BODY, Ui.Align.CENTER, UiPalette.TEXT);
                return;
            }
            Side changer = deal.name(BELL).equals("You" + CHANGED_OFFER) ? deal.you() : deal.them();
            Place first = changer.places().stream().filter(Place::changed).findFirst().orElse(null);
            int size = large ? 32 : ICON;
            int x = box.x() + (large ? Ui.WIDE : Ui.NORMAL);
            int y = box.y() + (box.height() - size) / 2;
            if (first != null) {
                ShopArt.item(g, font, stacks.apply(first.slot()), x, y, size / (float) ICON, 0, 0);
            } else {
                ShopArt.icon(g, ShopArt.Icon.COIN, x + size / 4, y + size / 4, size / ICON, UiPalette.GOLD);
            }
            int left = x + size + Ui.NORMAL;
            int room = box.right() - Ui.NORMAL - left;
            headline(changer.name(), left, box.y() + (large ? 8 : GAP), room, large ? 1.5F : 1);
            Ui.text(g, font, "Ready is off for both of you. Look at the offer again.", new Rect(left, box.y() + (large ? 26 : 14), room, GLYPH),
                    Ui.Type.BODY, Ui.Align.LEFT, UiPalette.TEXT);
        }

        private void headline(String who, int x, int y, int room, float largest) {
            List<String> changes = deal.changes();
            List<List<Piece>> choices = new ArrayList<>();
            if (changes.size() == 1) {
                choices.add(sentence(who, changes.getFirst()));
            } else {
                List<Piece> all = new ArrayList<>(List.of(Piece.plain(who + " changed ")));
                for (int i = 0; i < changes.size(); i++) {
                    if (i > 0) {
                        all.add(Piece.plain(", "));
                    }
                    all.addAll(change(changes.get(i)));
                }
                choices.add(all);
            }
            if (!changes.isEmpty()) {
                List<Piece> one = new ArrayList<>(change(changes.getFirst()));
                if (changes.size() > 1) {
                    one.add(Piece.plain(" and " + (changes.size() - 1) + " more"));
                }
                choices.add(one);
            }
            for (List<Piece> choice : choices) {
                for (float scale = largest; scale >= 1; scale -= 0.5F) {
                    if (width(choice, scale) <= room) {
                        pieces(choice, x, y, scale);
                        return;
                    }
                }
            }
            Ui.text(g, font, who + CHANGED_OFFER, new Rect(x, y, room, GLYPH), Ui.Type.BODY, Ui.Align.LEFT, UiPalette.TEXT);
        }

        private List<Piece> sentence(String who, String change) {
            Matcher items = CHANGE.matcher(change);
            if (items.matches() && items.group(2).equals("0")) {
                return List.of(Piece.plain(who + " added "), new Piece(items.group(3) + " " + items.group(1), UiPalette.ORANGE, false));
            }
            if (items.matches() && items.group(3).equals("0")) {
                return List.of(Piece.plain(who + " took back "), new Piece(items.group(2) + " " + items.group(1), UiPalette.ORANGE, false));
            }
            List<Piece> pieces = new ArrayList<>(List.of(Piece.plain(who + " changed the ")));
            pieces.addAll(change(change));
            return pieces;
        }

        private List<Piece> change(String change) {
            Matcher items = CHANGE.matcher(change);
            Matcher parts = ANY_CHANGE.matcher(change);
            boolean known = items.matches();
            if (!known && !parts.matches()) {
                return List.of(Piece.plain(change));
            }
            Matcher found = known ? items : parts;
            String name = found.group(1).equals("Coins") ? "coins" : found.group(1);
            return List.of(Piece.plain(name + ": "), new Piece(number(found.group(2)), UiPalette.MUTED, false), Piece.BECOMES,
                    new Piece(number(found.group(3)), UiPalette.ORANGE, false));
        }

        private void goods(Side side, Spot spot) {
            Rect head = spot.caption();
            ShopArt.panel(g, head, UiPalette.BACKDROP, 0);
            Ui.text(g, font, caption(side), head, Ui.Type.BODY, Ui.Align.CENTER, color(side));
            trail(head.x() + 10, head, side.own(), color(side));
            Rect coins = spot.coins();
            boolean inHead = coins.width() > 0 && coins.y() == head.y();
            if (inHead) {
                money(side.coins(), coins, Ui.Align.RIGHT);
            } else {
                trail(head.right() - 63, head, side.own(), color(side));
            }
            if (side.empty()) {
                nothing(side, spot);
            }
            side.places().forEach(place -> entry(place, plan.places().get(place.slot())));
            if (coins.width() > 0 && !inHead) {
                int icon = icon(coins);
                int top = coins.y() + above(coins, icon);
                String shown = money(side.coins(), new Rect(coins.x(), top, coins.width(), icon), Ui.Align.CENTER);
                if (!shown.equals(side.coins())) {
                    line(unit(side.coins()), coins, top + icon + gap(coins), Ui.Type.BODY, UiPalette.GOLD);
                }
            }
        }

        // Five dashes and an arrow in the direction the goods go.
        private void trail(int x, Rect head, boolean right, int color) {
            int y = head.y() + (head.height() - 3) / 2;
            for (int i = 0; i < 5; i++) {
                int dash = x + i * 9 + (right ? 0 : 10);
                g.fill(dash, y, dash + 6, y + 3, color);
            }
            ShopArt.icon(g, right ? ShopArt.Icon.RIGHT : ShopArt.Icon.LEFT, right ? x + 46 : x, y - 2, 1, color);
        }

        // Room for two lines of text only when the row is high; half steps keep the pixels of an item even.
        private static int icon(Rect box) {
            return Math.clamp(Math.min(box.width() - 4, box.height() - words(box) - gap(box) - 2) / 8 * 8, ICON, BIG_ICON);
        }

        private static boolean twoLines(Rect box) {
            return box.height() >= TWO_LINES_FROM;
        }

        private static int words(Rect box) {
            return twoLines(box) ? Ui.LINE + GLYPH : GLYPH;
        }

        private static int gap(Rect box) {
            return twoLines(box) ? Ui.SMALL : Ui.TIGHT;
        }

        private static int above(Rect box, int icon) {
            return Math.max(0, (box.height() - icon - gap(box) - words(box)) / 2);
        }

        private void entry(Place place, Rect box) {
            ItemStack stack = stacks.apply(place.slot());
            int size = icon(box);
            int x = box.x() + (box.width() - size) / 2;
            int y = box.y() + above(box, size);
            ShopArt.item(g, font, stack, x, y, size / (float) ICON, 0, 0);
            if (stack.getCount() > 1) {
                float scale = size >= 48 ? 2 : size >= 32 ? 1.5F : 1;
                String count = "x" + stack.getCount();
                int right = Math.min(box.right() - 1, x + size + 6);
                over(count, right - Math.round(font.width(count) * scale), y + size - Math.round(GLYPH * scale), scale, UiPalette.TEXT);
            }
            Rect inner = new Rect(box.x() + 2, box.y(), box.width() - 4, box.height());
            int line = y + size + gap(box);
            boolean renamed = !realItem(stack).isEmpty();
            String real = stack.getItem().getDescription().getString();
            if (!twoLines(box)) {
                // With room for one line, what the item really is matters more than what a player called it.
                line(renamed ? real : place.name(), inner, line, Ui.Type.BODY, renamed ? UiPalette.ORANGE : UiPalette.TEXT);
                return;
            }
            String more = renamed ? real : enchantments(stack);
            List<String> name = Ui.wrap(font, place.name(), inner.width(), 2);
            boolean split = more.isEmpty() && name.size() > 1;
            line(split ? name.getFirst() : place.name(), inner, line, Ui.Type.BODY, UiPalette.TEXT);
            line(split ? name.getLast() : more, inner, line + Ui.LINE, Ui.Type.BODY,
                    split ? UiPalette.TEXT : renamed ? UiPalette.ORANGE : UiPalette.MUTED);
        }

        private void offer(Side side, int index) {
            Map<Integer, Place> filled = side.places().stream().collect(Collectors.toMap(Place::slot, place -> place));
            boolean next = side.own();
            for (int slot : Deal.slots(side.own())) {
                Rect box = plan.places().get(slot);
                Place place = filled.get(slot);
                if (place != null) {
                    boolean hovered = side.own() && slot == pointed;
                    try (Motion.Scope ignored = Motion.card(g, box, index, hovered)) {
                        offered(side, place, box, hovered);
                    }
                } else if (stacks.apply(slot).isEmpty()) {
                    // The server fills the places that its settings close.
                    try (Motion.Scope ignored = Motion.card(g, box, index, false)) {
                        Ui.card(g, box, Ui.State.FIELD, false);
                        if (next && box.width() >= PLACE) {
                            ShopArt.Icon plus = ShopArt.Icon.PLUS;
                            ShopArt.icon(g, plus, box.x() + (box.width() - plus.width()) / 2, box.y() + (box.height() - plus.height()) / 2, 1,
                                    UiPalette.DISABLED);
                        }
                    }
                    next = false;
                }
            }
        }

        private void offered(Side side, Place place, Rect box, boolean hovered) {
            boolean changed = place.changed();
            Ui.card(g, box, changed ? Ui.State.CHANGED : Ui.State.FIELD, hovered);
            ItemStack stack = stacks.apply(place.slot());
            try (Motion.Scope ignored = Motion.lively(g, box.x() + box.width() / 2F, box.y() + box.height() / 2F, Motion.hover(box, hovered))) {
                item(stack, box, "");
            }
            if (changed && plan.board() && box.width() >= TAGGED_FROM) {
                tag(deal.was(place, stack.getCount()), box, plan.spot(side.own()));
            } else if (changed) {
                String mark = Ui.fitting(font, List.of(deal.was(place, stack.getCount()), "changed", "!").stream()
                        .filter(value -> !value.isEmpty()).toList(), box.width() - 2);
                over(mark, box.x() + 2, box.y() + 1, 1, UiPalette.ORANGE);
            }
        }

        // Hangs over the lower edge of its place, but never over the coins or outside the panel.
        private void tag(String was, Rect box, Spot spot) {
            String label = was.isEmpty() ? "changed" : was;
            int width = Math.max(box.width(), font.width(label) + 6);
            int x = Math.clamp(box.x() + (box.width() - width) / 2, spot.panel().x() + 1, spot.panel().right() - 1 - width);
            Rect tag = new Rect(x, Math.min(box.bottom() - 1, spot.coins().y() - TAG_HEIGHT), width, TAG_HEIGHT);
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            ShopArt.panel(g, tag, UiPalette.ORANGE, 0);
            Ui.text(g, font, label, tag, Ui.Type.BODY, Ui.Align.CENTER, UiPalette.BACKDROP);
            g.pose().popPose();
        }

        private void shown(Place place, Rect box) {
            ItemStack stack = stacks.apply(place.slot());
            boolean named = box.width() >= NAMED_FROM && box.height() >= ICON + Ui.LINE;
            String real = realItem(stack).isEmpty() ? "" : stack.getItem().getDescription().getString();
            boolean both = named && !real.isEmpty() && box.height() >= ICON + 2 * Ui.LINE;
            Rect picture = new Rect(box.x(), box.y(), box.width(), box.height() - (both ? 2 : named ? 1 : 0) * Ui.LINE);
            item(stack, picture, "x");
            if (named) {
                Rect words = new Rect(box.x() + 1, box.y(), box.width() - 2, box.height());
                // With room for one line, what the item really is matters more than what a player called it.
                boolean own = both || real.isEmpty();
                line(own ? place.name() : real, words, picture.bottom() + 1, Ui.Type.BODY, own ? UiPalette.TEXT : UiPalette.ORANGE);
                if (both) {
                    line(real, words, picture.bottom() + 1 + Ui.LINE, Ui.Type.BODY, UiPalette.ORANGE);
                }
            } else if (!real.isEmpty()) {
                over("!", box.x() + 1, box.y(), 1, UiPalette.ORANGE);
            }
        }

        private void nothing(Side side, Spot spot) {
            Rect band = spot.panel();
            Rect room = new Rect(band.x() + GAP, spot.caption().bottom(), band.width() - 2 * GAP, band.bottom() - spot.caption().bottom());
            boolean warning = !side.own() && side.empty();
            Ui.text(g, font, warning ? NOTHING_BACK : "No items", room, Ui.Type.HEADING, Ui.Align.CENTER, warning ? UiPalette.RED : UiPalette.MUTED);
        }

        private void arrows() {
            Rect box = plan.arrows();
            ShopArt.Icon right = ShopArt.Icon.RIGHT;
            int scale = plan.board() ? 2 : 1;
            if (box.width() > right.width()) {
                int x = box.x() + (box.width() - scale * right.width()) / 2;
                int y = box.y() + box.height() / 2;
                ShopArt.icon(g, right, x, y - scale * right.height() - GAP, scale, UiPalette.CYAN);
                ShopArt.icon(g, ShopArt.Icon.LEFT, x, y + GAP, scale, UiPalette.GREEN);
            }
        }

        private void bell() {
            Rect box = plan.middle();
            boolean alert = deal.alert();
            Ui.card(g, box, alert ? Ui.State.CHANGED : Ui.State.PLAIN, false);
            Rect inner = new Rect(box.x() + GAP, box.y() + 2, box.width() - 2 * GAP, box.height() - 4);
            if (!alert) {
                String news = deal.name(BELL);
                notes(news.isEmpty() ? deal.you().empty() ? List.of("Click an item in your inventory to offer it", "Click items to offer", "Offer")
                        : List.of("Nothing moves until you both confirm", "Not final yet", "Open") : List.of(news), inner, UiPalette.TEXT);
                return;
            }
            List<Line> lines = new ArrayList<>();
            String title = deal.name(BELL);
            lines.add(new Line(font.width(title) <= inner.width() ? title : "Changed:", UiPalette.TEXT));
            boolean flat = box.height() < 4 * Ui.LINE && box.width() >= WIDE_NOTE;
            List<String> changes = flat && !deal.changes().isEmpty() ? List.of(String.join(", ", deal.changes())) : deal.changes();
            changes.forEach(change -> lines.add(new Line(change, UiPalette.ORANGE)));
            if (box.width() >= WIDE_NOTE) {
                deal.lore(BELL).stream().filter(line -> line.startsWith(READY_OFF)).forEach(line -> lines.add(new Line(line, UiPalette.TEXT)));
            }
            lines(lines, inner);
        }

        // Beside Back, so it never needs a row of its own.
        private void confirmNote() {
            Rect back = plan.buttons().get(BACK);
            boolean warning = deal.them().empty();
            String tax = String.join(", ", deal.them().coinFacts());
            Rect box = plan.page().after(back, plan.page().area().right() - back.right() - plan.page().size().gap);
            String note = Ui.fitting(font, amountHidden ? List.of("Make the window larger to see the amount", "Window too small")
                    : warning ? List.of(NOTHING_BACK)
                    : tax.isEmpty() ? List.of(CHECK_AGAIN, "Check it well") : List.of(tax + ". " + CHECK_AGAIN, tax), box.width());
            Ui.text(g, font, note, box, Ui.Type.BODY, Ui.Align.LEFT, warning || amountHidden ? UiPalette.RED : UiPalette.TEXT);
        }

        private void button(int slot, Rect box) {
            String name = deal.name(slot);
            if (name.isEmpty()) {
                return;
            }
            boolean on = enabled(slot, InputConstants.MOUSE_BUTTON_LEFT);
            boolean hovered = on && slot == pointed;
            if (slot == BACK) {
                Ui.back(g, font, box, hovered);
            } else if (slot == CANCEL) {
                Ui.button(g, font, box, null, List.of("Cancel"), on ? ShopArt.Look.QUIET : ShopArt.Look.OFF, hovered);
            } else if (slot == MIDDLE_BUTTON && !deal.confirming()) {
                Ui.button(g, font, box, null, List.of("?"), ShopArt.Look.QUIET, slot == pointed);
            } else if (!on) {
                waiting(name, box);
            } else if (name.equals(NOT_READY_NAME)) {
                Ui.button(g, font, box, null, List.of("Take back ready", NOT_READY_NAME), ShopArt.Look.QUIET, hovered);
            } else {
                Ui.button(g, font, box, null, slot == READY ? List.of(READY_NAME) : List.of(CONFIRM_TITLE, CONFIRM_NAME), ShopArt.Look.PRIMARY, hovered);
            }
        }

        private void waiting(String name, Rect box) {
            Matcher countdown = COUNTDOWN.matcher(name);
            boolean counting = countdown.matches();
            Ui.button(g, font, box, null, List.of(counting ? name + ELLIPSIS : name), ShopArt.Look.OFF, false);
            if (counting) {
                double left = Math.min(1, Double.parseDouble(countdown.group(1)) / READY_SECONDS);
                ShopArt.bar(g, new Rect(box.x() + 1, box.bottom() - 3, box.width() - 2, 2), 1 - left, UiPalette.CYAN);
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
                float large = size >= 32 ? 1.5F : 1;
                int right = Math.min(box.right() - 1, x + size + 2);
                over(count, Math.max(box.x(), right - Math.round(font.width(count) * large)),
                        Math.min(box.bottom() - 1, y + size + 1) - Math.round(GLYPH * large), large, UiPalette.TEXT);
            }
        }

        private void over(String value, int x, int y, float scale, int color) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            ShopArt.text(g, font, value, x, y, scale, color);
            g.pose().popPose();
        }

        private void line(String value, Rect box, int y, Ui.Type type, int color) {
            Ui.text(g, font, value, new Rect(box.x(), y, box.width(), type.height()), type, Ui.Align.CENTER, color);
        }

        /** In the middle with a green icon in front. */
        private void marked(ShopArt.Icon icon, String value, Rect box, int color) {
            int front = icon.width() + GAP;
            int left = box.x() + Math.max(0, (box.width() - font.width(value) - front) / 2);
            ShopArt.icon(g, icon, left, box.y() + (box.height() - icon.height()) / 2, 1, UiPalette.GREEN);
            Ui.text(g, font, value, new Rect(left + front, box.y(), box.right() - left - front, box.height()), Ui.Type.BODY, Ui.Align.LEFT, color);
        }

        /** The first text that fits completely, in the middle. */
        private void notes(List<String> longestFirst, Rect box, int color) {
            for (String note : longestFirst) {
                List<String> wrapped = wrap(note, box.width());
                if (wrapped.size() * Ui.LINE - 2 <= box.height() && wrapped.stream().allMatch(line -> font.width(line) <= box.width())) {
                    lines(List.of(new Line(note, color)), box);
                    return;
                }
            }
        }

        // What does not fit is in the tooltip, and the last line shows that there is more.
        private void lines(List<Line> lines, Rect box) {
            int most = (box.height() + Ui.LINE - GLYPH) / Ui.LINE;
            if (most <= 0 || box.width() <= 0) {
                return;
            }
            List<Line> all = lines.stream().flatMap(line -> wrap(line.text(), box.width()).stream().map(part -> new Line(part, line.color()))).toList();
            int count = Math.min(most, all.size());
            int y = box.y() + (box.height() - count * Ui.LINE + Ui.LINE - GLYPH) / 2;
            for (int i = 0; i < count; i++) {
                Line line = all.get(i);
                boolean more = i == count - 1 && all.size() > count;
                line(more ? Ui.fit(font, line.text() + " " + ELLIPSIS, box.width()) : line.text(), box, y + i * Ui.LINE, Ui.Type.BODY, line.color());
            }
        }

        private List<String> wrap(String value, int width) {
            return Ui.wrap(font, value, width, Integer.MAX_VALUE);
        }
    }
}
