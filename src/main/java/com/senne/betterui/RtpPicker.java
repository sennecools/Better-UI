package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuPainter.Details;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The biomes or structures of Random Teleport: a page of at most twelve pictures beside a large preview of the chosen one. */
final class RtpPicker {
    private static final int LIST_SLOTS = 45;
    private static final int BACK = 45;
    private static final int SEARCH = 46;
    private static final int PREVIOUS = 48;
    private static final int PAGE = 49;
    private static final int NEXT = 50;
    private static final int MOD = 52;
    private static final int CLOSE = 53;

    private static final int WIDE = 500;
    private static final int WIDE_GAP = 10;
    private static final int NARROW_GAP = 6;
    private static final int LEFT_SHARE = 400;
    private static final int SHARE_SUM = 650;
    private static final int TALL = 300;
    private static final int ROOMY = 200;
    private static final int NOTE_FROM = 160;

    private static final int GAP = 4;
    private static final int GLYPH = 8;
    private static final int LINE = 10;
    private static final int ICON = 16;
    private static final int FIND_WIDTH = 18;
    private static final int FILTER_WIDTH = 150;
    private static final int FILTER_HEIGHT = 15;
    private static final int MOD_WIDTH = 94;
    private static final int MOST_COLUMNS = 4;
    private static final int LEAST_CARD_WIDTH = 62;
    private static final int CARD_HEIGHT = 54;
    private static final int LOW_CARD_HEIGHT = 38;
    private static final int LARGE_CARD = 80;
    private static final int TWO_LINES_FROM = 52;
    private static final int NAME_HEIGHT = 2 * LINE - 2;
    private static final int STACKED_BELOW = 120;
    private static final int CANCEL_WIDTH = 44;
    private static final int NARROW_CANCEL = 18;
    private static final int LEAST_SCENE = 16;
    // The sky and the shares of the flat scenes on Home and Events.
    private static final int SKY = 0xFF142F3F;
    private static final int FLOOR_EDGE = 3;
    private static final int FLOOR_SHARE = 5;
    private static final int LOW_FLOOR_SHARE = 8;

    private static final float SMALL = 0.75F;
    private static final float[] CARD_SCALES = {2.5F, 2, 1.5F, 1};
    private static final float[] PREVIEW_SCALES = {5, 4, 3, 2.5F, 2, 1.5F, 1};
    private static final float SHADE = 0.65F;
    private static final int CHOSEN_FILL = 0xFF16303F;
    private static final int TITLE = -1;
    private static final String ELLIPSIS = "...";
    private static final String FREE = "Free";
    private static final String EVERY = "Every ";
    private static final Pattern SOURCE = Pattern.compile("(?:Structure|Biome) from (.+)");
    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);

    /** Parsed once per snapshot, because a card is drawn every frame. */
    private record Card(MenuEntry entry, Rect box, boolean open) {
    }

    private record Choice(MenuEntry entry, String name, Details details, @Nullable Balance balance) {
        static Choice of(MenuEntry entry, @Nullable Amount held) {
            Details details = Details.parse(entry.lore());
            return new Choice(entry, MenuPainter.clean(entry.name()), details, Balance.of(held, Amount.of(details.price())));
        }

        boolean free() {
            return details.price().equals(FREE);
        }

        String note() {
            return details.notes().stream().findFirst().orElse("");
        }

        /** What to show in less room than the whole note needs: where it comes from. */
        String source() {
            Matcher source = SOURCE.matcher(note());
            return source.matches() ? source.group(1) : note();
        }

        /** Without "Every", as the clock beside it already says so. */
        String cooldown() {
            return repeats(details) ? pause(details) : details.cooldown();
        }
    }

    /** Dark enough for every color on it; the dimension is all that is known of a place. */
    private record Floor(int edge, int body) {
        static Floor of(Scenery.Kind kind) {
            return switch (kind) {
                case OVERWORLD -> new Floor(0xFF304823, 0xFF503B2D);
                case NETHER -> new Floor(0xFF5A2A2A, 0xFF472121);
                case END -> new Floor(0xFF444532, 0xFF383929);
                case OTHER -> new Floor(0xFF3E434A, 0xFF33373E);
            };
        }
    }

    /** From the bottom up, so a low panel loses its picture before its price and its buttons never move. */
    private record Preview(Rect scene, Rect name, Rect note, Rect facts, Rect rest, Rect button, Rect last) {
        static Preview of(Rect panel, boolean balance) {
            boolean tall = panel.height() >= TALL;
            boolean roomy = panel.height() >= ROOMY;
            int gap = tall ? 8 : roomy ? 5 : 3;
            int side = panel.width() >= 200 ? 20 : panel.width() >= 130 ? 8 : 4;
            Rect inner = new Rect(panel.x() + side, panel.y(), panel.width() - 2 * side, panel.height() - (tall ? 10 : roomy ? 6 : 4))
                    .intersect(panel);
            Rect last = low(inner, tall ? 20 : roomy ? 18 : 16);
            Rect button = low(above(inner, last, gap), tall ? 36 : roomy ? 28 : 20);
            Rect rest = balance ? low(above(inner, button, gap), GLYPH) : new Rect(button.x(), button.y(), button.width(), 0);
            int factHeight = inner.width() < STACKED_BELOW ? 26 : tall ? 36 : roomy ? 22 : 16;
            Rect facts = low(above(inner, rest, gap), factHeight);
            Rect note = low(above(inner, facts, gap), panel.height() >= NOTE_FROM ? GLYPH : 0);
            Rect name = low(above(inner, note, 3), NAME_HEIGHT);
            return new Preview(above(panel, name, gap), name, note, facts, rest, button, last);
        }

        Rect cancel() {
            int width = last.width() >= 110 ? Math.max(CANCEL_WIDTH, (last.width() - GAP) / 3) : NARROW_CANCEL;
            return new Rect(last.right() - width, last.y(), width, last.height()).intersect(last);
        }

        Rect confirm() {
            return new Rect(last.x(), last.y(), cancel().x() - GAP - last.x(), last.height());
        }
    }

    /** A price or balance with everything around its number; null when it is not surely one whole amount. */
    private record Amount(BigDecimal value, String before, String after) {
        // Three decimals can be thousands in another notation, and a letter after the number can shorten it, as in 1.2k.
        private static final Pattern NUMBER = Pattern.compile(
                "([^\\p{L}\\p{N}\\s]{0,3})(\\d{1,3}(?:,\\d{3}){1,5}|\\d{1,18})(\\.\\d{1,2})?( \\D+|[^\\p{L}\\p{N}\\s]{0,3})");

        @Nullable
        static Amount of(String text) {
            Matcher number = NUMBER.matcher(text);
            if (!number.matches()) {
                return null;
            }
            String decimals = number.group(3) == null ? "" : number.group(3);
            return new Amount(new BigDecimal(number.group(2).replace(",", "") + decimals), number.group(1), number.group(4));
        }

        boolean one() {
            return value.compareTo(BigDecimal.ONE) == 0;
        }

        boolean sameUnit(Amount other) {
            return before.equals(other.before) && (after.equals(other.after)
                    || one() && other.after.equals(after + "s") || other.one() && after.equals(other.after + "s"));
        }
    }

    /** What a teleport leaves the player with, or how much there is too little. */
    private record Balance(boolean enough, String before, String number, String after) {
        @Nullable
        static Balance of(@Nullable Amount held, @Nullable Amount price) {
            if (held == null || price == null || !held.sameUnit(price)) {
                return null;
            }
            BigDecimal rest = held.value().subtract(price.value());
            BigDecimal size = rest.abs();
            boolean one = size.compareTo(BigDecimal.ONE) == 0;
            // The server only sent these two forms of its unit, so another form is left out rather than guessed.
            String after = Stream.of(held, price).filter(amount -> amount.one() == one).map(Amount::after).findFirst().orElse("");
            return new Balance(rest.signum() >= 0, held.before(), String.format(Locale.ROOT, "%,." + size.scale() + "f", size), after);
        }

        List<String> labels() {
            String amount = before + number;
            return enough ? List.of("You keep " + amount + after, "You keep " + amount, "Keep " + amount)
                    : List.of("You need " + amount + " more" + after, "Need " + amount + " more", amount + " short");
        }
    }

    /** The server's own count, only when the page number, the total and the entries agree. */
    private record Place(long before, long total) {
        private static final Pattern PAGE_NAME = Pattern.compile("Page (\\d{1,9}) of (\\d{1,9})");
        private static final Pattern TOTAL = Pattern.compile("(\\d{1,3}(?:,\\d{3}){1,3}|\\d{1,9}) destinations?");

        @Nullable
        static Place of(@Nullable MenuEntry entry, int here) {
            if (entry == null) {
                return null;
            }
            Matcher page = PAGE_NAME.matcher(MenuPainter.clean(entry.name()));
            Matcher total = entry.lore().lines().map(MenuPainter::clean).map(TOTAL::matcher).filter(Matcher::matches)
                    .findFirst().orElse(null);
            if (!page.matches() || total == null) {
                return null;
            }
            long current = Long.parseLong(page.group(1));
            long pages = Long.parseLong(page.group(2));
            long all = Long.parseLong(total.group(1).replace(",", ""));
            long before = (current - 1) * LIST_SLOTS;
            boolean agrees = current >= 1 && (current == pages ? before + here == all
                    : current < pages && here == LIST_SLOTS && before + here < all);
            return agrees ? new Place(before, all) : null;
        }
    }

    /** The lines of a name, all at one size. */
    private record Name(List<String> lines, float scale) {
        int pitch() {
            return scale < 1 ? GLYPH : LINE;
        }

        int height() {
            return (lines.size() - 1) * pitch() + Math.round(GLYPH * scale);
        }
    }

    private final Map<Integer, MenuEntry> slots = new HashMap<>();
    private final Map<Integer, Rect> buttons = new LinkedHashMap<>();
    private final Map<Integer, Name> names = new HashMap<>();
    private List<Card> cards = List.of();
    private List<String> range = List.of();
    private Rect panel = NOWHERE;
    private Rect field = NOWHERE;
    private Rect find = NOWHERE;
    private Rect list = NOWHERE;
    private Rect counter = NOWHERE;
    private Preview preview = Preview.of(NOWHERE, false);
    private boolean confirming;
    /** The only entry is a message of the server, such as "Nothing to show". */
    private boolean notice;
    @Nullable
    private Choice choice;
    @Nullable
    private Rect searchFrame;
    @Nullable
    private Font measured;

    MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page, @Nullable MenuEntry selected, boolean armed) {
        slots.clear();
        buttons.clear();
        names.clear();
        entries.forEach(entry -> slots.put(entry.slot(), entry));
        int gap = area.width() >= WIDE ? WIDE_GAP : NARROW_GAP;
        Rect left = new Rect(area.x(), area.y(), Math.max(0, area.width() - gap) * LEFT_SHARE / SHARE_SUM, area.height());
        int panelX = Math.min(area.right(), left.right() + gap);
        panel = new Rect(panelX, area.y(), area.right() - panelX, area.height());
        placeLeft(left);

        List<MenuEntry> all = entries.stream().filter(entry -> entry.slot() < LIST_SLOTS).toList();
        List<MenuEntry> found = matching(all, query);
        notice = all.size() == 1 && !teleports(all.getFirst());
        int columns = Math.clamp((list.width() + GAP) / (LEAST_CARD_WIDTH + GAP), 1, MOST_COLUMNS);
        int rows = list.height() >= 3 * CARD_HEIGHT + 2 * GAP ? 3 : list.height() >= 2 * LOW_CARD_HEIGHT + GAP ? 2 : 1;
        int perPage = columns * rows;
        int pages = Math.max(1, Math.ceilDiv(found.size(), perPage));
        int current = Math.clamp(page, 0, pages - 1);
        int from = current * perPage;
        cards = cards(found.subList(from, Math.min(found.size(), from + perPage)), columns, rows);
        range = range(from, found.size(), all.size(), !query.isBlank());

        MenuEntry chosen = selected != null && found.contains(selected) && teleports(selected) ? selected
                : cards.stream().filter(Card::open).map(Card::entry).findFirst().orElse(null);
        Amount held = balance();
        choice = chosen == null ? null : Choice.of(chosen, held);
        confirming = armed && chosen != null && chosen.equals(selected);
        preview = Preview.of(panel, held != null);

        placeArrow(PREVIOUS, RtpView.LOCAL_PREVIOUS, current > 0);
        placeArrow(NEXT, RtpView.LOCAL_NEXT, current < pages - 1);
        if (choice != null) {
            buttons.put(RtpView.TELEPORT, preview.button());
            if (confirming) {
                buttons.put(RtpView.CONFIRM, preview.confirm());
                buttons.put(RtpView.CANCEL, preview.cancel());
            }
        }
        buttons.values().removeIf(box -> box.width() == 0 || box.height() == 0);
        // The first cell under the pointer wins and the arrow keys start at the first card, so the cards lead.
        List<MenuLayout.Cell> cells = new ArrayList<>();
        cards.forEach(card -> cells.add(cell(card.entry().slot(), card.box())));
        buttons.forEach((slot, box) -> cells.add(cell(slot, box)));
        return new MenuLayout(cells, current, pages, null);
    }

    /** The one that Teleport is about: the given one while it is still offered, else the first that can be chosen on this page. */
    @Nullable
    MenuEntry selected() {
        return choice == null ? null : choice.entry();
    }

    @Nullable
    Rect searchFrame() {
        return searchFrame;
    }

    void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed, String dimension) {
        if (font != measured) {
            names.clear();
            measured = font;
        }
        Painter painter = new Painter(g, font, stacks, pointed);
        painter.left();
        painter.preview(dimension);
    }

    /** What the narrator says; empty keeps the usual label of the item. */
    List<String> describe(int id) {
        return switch (id) {
            case RtpView.LOCAL_PREVIOUS -> paging("Previous page");
            case RtpView.LOCAL_NEXT -> paging("Next page");
            case RtpView.TELEPORT -> choice == null ? List.of() : describeTeleport(choice);
            case RtpView.CONFIRM -> choice == null ? List.of() : List.of(confirmLabels(choice).getFirst(), "Teleport to " + choice.name());
            case RtpView.CANCEL -> List.of("Cancel");
            case PAGE -> range.isEmpty() || !slots.containsKey(PAGE) ? List.of()
                    : Stream.concat(paging("Destinations").stream(), slots.get(PAGE).lore().lines().map(MenuPainter::clean)).toList();
            default -> cards.stream().filter(card -> card.entry().slot() == id).findFirst().map(this::describeCard).orElse(List.of());
        };
    }

    private List<String> paging(String label) {
        return range.isEmpty() ? List.of(label) : List.of(label, range.getFirst());
    }

    private List<String> describeTeleport(Choice about) {
        if (confirming) {
            return List.of("Confirm below", confirmLabels(about).getFirst());
        }
        List<String> lines = new ArrayList<>();
        lines.add("Teleport to " + about.name());
        lines.addAll(terms(about.details()));
        if (about.balance() != null) {
            lines.add(about.balance().labels().getFirst());
        }
        if (!about.free()) {
            lines.add("You confirm before you pay");
        }
        lines.add("Don't move during warmup");
        return lines;
    }

    private List<String> describeCard(Card card) {
        Details details = Details.parse(card.entry().lore());
        List<String> lines = new ArrayList<>();
        lines.add(MenuPainter.clean(card.entry().name()));
        if (card.entry().equals(selected())) {
            lines.add("Chosen");
        }
        lines.addAll(details.notes());
        if (card.open()) {
            lines.addAll(terms(details));
        }
        return lines;
    }

    private static List<String> terms(Details details) {
        List<String> terms = new ArrayList<>();
        terms.add("Price: " + (details.price().isEmpty() ? "unknown" : details.price()));
        if (!details.cooldown().isEmpty()) {
            terms.add(repeats(details) ? "Cooldown: " + pause(details) : details.cooldown());
        }
        return terms;
    }

    private static boolean repeats(Details details) {
        return details.cooldown().startsWith(EVERY);
    }

    private static String pause(Details details) {
        return RtpHub.formatTime(details.cooldown().substring(EVERY.length()));
    }

    private static List<String> confirmLabels(Choice about) {
        String price = about.details().price();
        if (price.isEmpty()) {
            return List.of("Confirm: price unknown", "Confirm");
        }
        return about.free() ? List.of("Confirm: free teleport", "Confirm: free", "Confirm")
                : List.of("Confirm: pay " + price, "Pay " + price, "Pay " + Money.of(price).amount(), "Confirm");
    }

    private void placeLeft(Rect left) {
        boolean tall = left.height() >= TALL;
        boolean roomy = left.height() >= ROOMY;
        int gap = tall ? 6 : roomy ? GAP : 3;
        Rect toolbar = band(left, left.y(), left.y() + (tall ? 20 : roomy ? 18 : 16));
        boolean ownRow = tall && slots.containsKey(MOD);
        int modWidth = ownRow || !slots.containsKey(MOD) ? 0 : Math.min(MOD_WIDTH, toolbar.width() * 2 / 5);
        field = new Rect(toolbar.x(), toolbar.y(), toolbar.width() - (modWidth == 0 ? 0 : modWidth + GAP), toolbar.height());
        find = new Rect(field.x(), field.y(), Math.min(FIND_WIDTH, field.width()), field.height());
        searchFrame = new Rect(find.right(), field.y(), field.right() - find.right(), field.height());

        Rect filter = band(left, toolbar.bottom() + GAP + 1, toolbar.bottom() + GAP + 1 + (ownRow ? FILTER_HEIGHT : 0));
        place(MOD, ownRow ? new Rect(filter.x(), filter.y(), Math.min(FILTER_WIDTH, filter.width()), filter.height())
                : new Rect(toolbar.right() - modWidth, toolbar.y(), modWidth, toolbar.height()));
        Rect body = band(left, (ownRow ? filter : toolbar).bottom() + gap, left.bottom());
        Rect foot = low(body, roomy ? 18 : 16);
        list = above(body, foot, tall ? LINE : gap);
        placeFoot(foot);
    }

    // The arrows keep their space when they are absent, so the others stay under the pointer while paging.
    private void placeFoot(Rect foot) {
        int[] widths = foot.width() >= 340 ? new int[]{64, 56, 56, 56} : foot.width() >= 270 ? new int[]{56, 36, 36, 44}
                : foot.width() >= 190 ? new int[]{44, 22, 22, 22} : new int[]{32, 18, 18, 18};
        int room = Math.max(0, foot.width() - widths.length * GAP);
        int sum = Arrays.stream(widths).sum();
        if (sum > room) {
            for (int i = 0; i < widths.length; i++) {
                widths[i] = room * widths[i] / sum;
            }
        }
        place(BACK, new Rect(foot.x(), foot.y(), widths[0], foot.height()));
        Rect previous = new Rect(foot.x() + widths[0] + GAP, foot.y(), widths[1], foot.height());
        Rect close = new Rect(foot.right() - widths[3], foot.y(), widths[3], foot.height());
        Rect next = new Rect(close.x() - GAP - widths[2], foot.y(), widths[2], foot.height());
        place(CLOSE, close);
        buttons.put(PREVIOUS, previous);
        buttons.put(NEXT, next);
        counter = new Rect(previous.right() + GAP, foot.y(), next.x() - GAP - previous.right() - GAP, foot.height());
        place(PAGE, counter);
    }

    private void place(int slot, Rect box) {
        if (slots.containsKey(slot)) {
            buttons.put(slot, box);
        }
    }

    /** One arrow walks through the entries that are here, and only at their end it is the arrow of the server. */
    private void placeArrow(int slot, int local, boolean here) {
        Rect box = buttons.remove(slot);
        if (here) {
            buttons.put(local, box);
        } else {
            place(slot, box);
        }
    }

    private List<Card> cards(List<MenuEntry> shown, int columns, int rows) {
        if (shown.size() == 1 && notice) {
            return list.width() == 0 || list.height() == 0 ? List.of() : List.of(new Card(shown.getFirst(), list, false));
        }
        int width = (list.width() + GAP) / columns - GAP;
        int height = (list.height() + GAP) / rows - GAP;
        List<Card> placed = new ArrayList<>();
        for (int i = 0; i < shown.size() && width > 0 && height > 0; i++) {
            Rect box = new Rect(list.x() + i % columns * (width + GAP), list.y() + i / columns * (height + GAP), width, height);
            placed.add(new Card(shown.get(i), box, teleports(shown.get(i))));
        }
        return List.copyOf(placed);
    }

    /** From long to short, and nothing about the whole list that the server did not say. */
    private List<String> range(int from, int found, int here, boolean filtered) {
        if (cards.isEmpty() || notice) {
            return List.of();
        }
        if (filtered) {
            String span = span(from);
            return List.of(span + " of " + found + " on this page", span + " of " + found, span + "/" + found, span);
        }
        Place place = Place.of(slots.get(PAGE), here);
        if (place == null && !slots.containsKey(PREVIOUS) && !slots.containsKey(NEXT)) {
            place = new Place(0, here);
        }
        if (place == null) {
            String page = slots.containsKey(PAGE) ? MenuPainter.clean(slots.get(PAGE).name()) : "";
            return page.isEmpty() ? List.of() : List.of(page);
        }
        String span = span(place.before() + from);
        String total = String.format(Locale.ROOT, "%,d", place.total());
        return List.of(span + " of " + total, span + "/" + total, span);
    }

    private String span(long before) {
        String first = String.format(Locale.ROOT, "%,d", before + 1);
        return cards.size() == 1 ? first : first + "-" + String.format(Locale.ROOT, "%,d", before + cards.size());
    }

    @Nullable
    private Amount balance() {
        MenuEntry page = slots.get(PAGE);
        String label = "Balance: ";
        return page == null ? null : page.lore().lines().map(MenuPainter::clean).filter(line -> line.startsWith(label)).findFirst()
                .map(line -> Amount.of(line.substring(label.length()))).orElse(null);
    }

    private static List<MenuEntry> matching(List<MenuEntry> destinations, String query) {
        if (query.isBlank()) {
            return destinations;
        }
        String[] terms = query.toLowerCase(Locale.ROOT).strip().split("\\s+");
        return destinations.stream().filter(entry -> {
            String text = (entry.name() + "\n" + entry.lore()).toLowerCase(Locale.ROOT);
            return Stream.of(terms).allMatch(text::contains);
        }).toList();
    }

    private static boolean teleports(MenuEntry entry) {
        return Details.parse(entry.lore()).action().equals("Teleport");
    }

    private static MenuLayout.Cell cell(int slot, Rect box) {
        return new MenuLayout.Cell(slot, box.x(), box.y(), box.width(), box.height());
    }

    private static Rect band(Rect box, int top, int bottom) {
        return new Rect(box.x(), top, box.width(), bottom - top).intersect(box);
    }

    private static Rect low(Rect box, int height) {
        return band(box, box.bottom() - height, box.bottom());
    }

    private static Rect above(Rect box, Rect part, int gap) {
        return band(box, box.y(), part.y() - gap);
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

        void left() {
            panel(field, UiPalette.BACKDROP, UiPalette.BORDER);
            if (find.width() >= 2 * GLYPH && find.height() >= 2 * GLYPH) {
                centered(Icon.FIND, find, UiPalette.MUTED);
            }
            for (Card card : cards) {
                card(card);
            }
            if (cards.isEmpty()) {
                boolean here = slots.keySet().stream().anyMatch(slot -> slot < LIST_SLOTS);
                message(list, !here ? "Nothing to show" : slots.containsKey(SEARCH) ? "Not on this page, Enter searches all"
                        : "Nothing matches your search");
            }
            control(BACK, Icon.BACK, List.of("Back"));
            control(PREVIOUS, Icon.LEFT, List.of("Prev"));
            control(RtpView.LOCAL_PREVIOUS, Icon.LEFT, List.of("Prev"));
            control(NEXT, Icon.RIGHT, List.of("Next"));
            control(RtpView.LOCAL_NEXT, Icon.RIGHT, List.of("Next"));
            control(CLOSE, null, List.of("Close", "✕"));
            mod();
            String shown = ShopArt.fitting(font, range, counter.width());
            line(shown, counter, UiPalette.MUTED);
        }

        /** A panel without a size would still draw its edges. */
        private void panel(Rect box, int fill, int outline) {
            if (box.width() > 0 && box.height() > 0) {
                ShopArt.panel(g, box, fill, outline);
            }
        }

        private void control(int id, @Nullable Icon icon, List<String> labels) {
            button(id, icon, labels, Look.QUIET);
        }

        private void button(int id, @Nullable Icon icon, List<String> labels, Look look) {
            Rect box = buttons.get(id);
            if (box != null) {
                ShopArt.button(g, font, box, icon, labels, look, pointed == id);
            }
        }

        private void mod() {
            if (!buttons.containsKey(MOD)) {
                return;
            }
            Rect box = buttons.get(MOD);
            String name = MenuPainter.clean(slots.get(MOD).name());
            String value = name.startsWith("Mod: ") ? name.substring("Mod: ".length()) : name;
            Look look = value.equals("All") ? Look.QUIET : Look.OUTLINED;
            button(MOD, null, List.of(name, value, fit(value, box.width() - 2 * GAP)), look);
        }

        private void card(Card card) {
            Rect box = card.box();
            int slot = card.entry().slot();
            boolean current = card.entry().equals(selected());
            boolean hovered = card.open() && pointed == slot;
            int fill = current ? CHOSEN_FILL : hovered ? UiPalette.HOVER : UiPalette.RAISED;
            ShopArt.panel(g, box, fill, current ? UiPalette.CYAN : hovered ? UiPalette.BORDER : 0);

            boolean large = box.height() >= LARGE_CARD;
            boolean twoLines = box.height() >= TWO_LINES_FROM;
            int textHeight = twoLines ? NAME_HEIGHT : GLYPH + LINE - GAP;
            int below = large ? GAP : 2;
            int margin = large ? GLYPH : twoLines ? 3 : 2;
            Rect text = low(band(box, box.y(), box.bottom() - below), textHeight);
            Rect picture = band(box, box.y() + margin, text.y() - margin);
            float scale = largest(CARD_SCALES, box.width() - 2 * GAP, picture.height());
            int size = Math.round(ICON * scale);
            if (scale > 0) {
                ShopArt.item(g, font, stacks.apply(slot), box.x() + (box.width() - size) / 2, picture.y() + (picture.height() - size) / 2,
                        scale, card.open() || notice ? 0 : SHADE, fill);
            }
            Name name = names.computeIfAbsent(slot,
                    id -> name(MenuPainter.clean(card.entry().name()), box.width() - 2 * GAP, twoLines ? 2 : 1, 2));
            name(name, text, current ? UiPalette.CYAN : card.open() ? UiPalette.TEXT : notice ? UiPalette.MUTED : UiPalette.DISABLED);
        }

        void preview(String dimension) {
            panel(panel, UiPalette.RAISED, 0);
            Rect scene = preview.scene();
            if (scene.width() >= LEAST_SCENE && scene.height() >= LEAST_SCENE) {
                ResourceLocation id = ResourceLocation.tryParse(dimension);
                scene(scene, Floor.of(id == null ? Scenery.Kind.OTHER : Scenery.Kind.of(id)));
            }
            if (choice == null) {
                message(new Rect(preview.name().x(), scene.bottom(), preview.name().width(), panel.bottom() - scene.bottom()),
                        "No destination to choose here");
                return;
            }
            title(choice.name(), preview.name());
            int noteRoom = preview.note().width();
            line(font.width(choice.note()) <= noteRoom ? choice.note() : fit(choice.source(), noteRoom), preview.note(), UiPalette.MUTED);
            facts(preview.facts());
            if (choice.balance() != null) {
                line(ShopArt.fitting(font, choice.balance().labels(), preview.rest().width()), preview.rest(),
                        choice.balance().enough() ? UiPalette.MUTED : UiPalette.RED);
            }
            if (!confirming) {
                button(RtpView.TELEPORT, null, List.of("Teleport"), Look.PRIMARY);
            } else if (panel.height() >= TALL) {
                button(RtpView.TELEPORT, null, List.of("Confirm below", "Confirm"), Look.OFF);
            }
            // Where that button is left out its cell stays, so a second click in the same spot never confirms.
            if (confirming) {
                button(RtpView.CONFIRM, null, confirmLabels(choice), Look.PRIMARY);
                button(RtpView.CANCEL, null, List.of("Cancel", "✕"), Look.QUIET);
            } else {
                List<String> hints = choice.free() ? List.of("Don't move during warmup", "Don't move")
                        : List.of("You confirm before you pay", "Asks to confirm", "Asks first");
                line(ShopArt.fitting(font, hints, preview.last().width()), preview.last(), UiPalette.MUTED);
            }
        }

        /** One even sky and a flat floor, with the chosen block standing on it; the floor takes only what the block leaves. */
        @SuppressWarnings("deprecation")
        private void scene(Rect area, Floor floor) {
            int least = Math.max(FLOOR_EDGE, area.height() / LOW_FLOOR_SHARE);
            float scale = choice == null ? 0 : largest(PREVIEW_SCALES, area.width(), area.height() - least - 1);
            int size = Math.round(ICON * scale);
            int depth = Math.clamp(area.height() / FLOOR_SHARE, least, Math.max(least, area.height() - size - GLYPH));
            int top = area.bottom() - depth;
            // On its own every fill is a draw call.
            g.drawManaged(() -> {
                g.fill(area.x(), area.y(), area.right(), area.bottom(), SKY);
                g.fill(area.x(), top, area.right(), area.bottom(), floor.body());
                g.fill(area.x(), top, area.right(), top + FLOOR_EDGE, floor.edge());
            });
            if (scale > 0) {
                int x = area.x() + (area.width() - size) / 2;
                ShopArt.item(g, font, stacks.apply(choice.entry().slot()), x, top + 1 - size, scale, 0, 0);
            }
        }

        /** The first scale at which an item fits, else 0. */
        private static float largest(float[] largestFirst, int width, int height) {
            for (float scale : largestFirst) {
                int size = Math.round(ICON * scale);
                if (size <= width && size <= height) {
                    return scale;
                }
            }
            return 0;
        }

        private void title(String value, Rect box) {
            float scale = ShopArt.scaleFor(font, value, box.width(), 2, 1.5F);
            Name title = scale > 0 ? new Name(List.of(value), scale)
                    : names.computeIfAbsent(TITLE, id -> name(value, box.width(), 2, 2));
            name(title, box, UiPalette.TEXT);
        }

        private void facts(Rect box) {
            String price = choice.details().price();
            boolean unknown = price.isEmpty();
            boolean paid = !unknown && !choice.free();
            String amount = unknown ? "Price unknown" : Money.of(price).amount();
            boolean stacked = box.width() < STACKED_BELOW;
            Rect first = box;
            if (!choice.cooldown().isEmpty()) {
                int width = (box.width() - GAP) / 2;
                int height = (box.height() - 2) / 2;
                first = stacked ? band(box, box.y(), box.y() + height) : new Rect(box.x(), box.y(), width, box.height());
                Rect second = stacked ? low(box, height) : new Rect(box.right() - width, box.y(), width, box.height());
                fact(second, Icon.CLOCK, UiPalette.MUTED, choice.cooldown(), UiPalette.TEXT, 1);
            }
            fact(first, paid ? Icon.COIN : null, UiPalette.GOLD, amount, paid ? UiPalette.GOLD : unknown ? UiPalette.MUTED : UiPalette.TEXT,
                    unknown ? 1 : first.height() >= 30 ? 2 : first.height() >= 20 ? 1.5F : 1);
        }

        private void fact(Rect box, @Nullable Icon icon, int iconColor, String value, int color, float largest) {
            if (box.height() < GLYPH + 2 || box.width() < 2 * ICON) {
                return;
            }
            ShopArt.panel(g, box, UiPalette.BACKDROP, 0);
            int extra = icon == null ? 0 : icon.width() + GAP;
            int room = box.width() - 2 * GAP - extra;
            float scale = scale(value, room, largest);
            int width = extra + Math.round(font.width(value) * scale);
            int x = box.x() + (box.width() - width) / 2;
            if (icon != null) {
                ShopArt.icon(g, icon, x, box.y() + (box.height() - icon.height()) / 2, 1, iconColor);
            }
            ShopArt.text(g, font, value, x + extra, box.y() + Math.round((box.height() - (GLYPH - 1) * scale) / 2), scale, color);
        }

        /** A number is made smaller and never cut, if need be to exactly its room. */
        private float scale(String value, int room, float largest) {
            for (float scale : new float[]{2, 1.5F, 1, SMALL}) {
                if (scale <= largest && font.width(value) * scale <= room) {
                    return scale;
                }
            }
            return (float) Math.max(1, room) / font.width(value);
        }

        private void message(Rect box, String value) {
            Name message = new Name(split(value, box.width() - 2 * GAP), 1);
            if (message.height() <= box.height()) {
                name(message, box, UiPalette.MUTED);
            }
        }

        private void name(Name name, Rect box, int color) {
            if (name.height() > box.height()) {
                return;
            }
            int y = box.y() + (box.height() - name.height()) / 2;
            for (String line : name.lines()) {
                int width = Math.round(font.width(line) * name.scale());
                if (width <= box.width()) {
                    ShopArt.text(g, font, line, box.x() + (box.width() - width) / 2, y, name.scale(), color);
                }
                y += name.pitch();
            }
        }

        private void line(String value, Rect box, int color) {
            if (!value.isEmpty() && box.height() >= GLYPH) {
                int x = box.x() + (box.width() - font.width(value)) / 2;
                ShopArt.text(g, font, value, x, box.y() + (box.height() - GLYPH + 1) / 2, 1, color);
            }
        }

        private void centered(Icon icon, Rect box, int color) {
            ShopArt.icon(g, icon, box.x() + (box.width() - icon.width()) / 2, box.y() + (box.height() - icon.height()) / 2, 1, color);
        }

        // A smaller name comes before a broken word or one that is cut.
        private Name name(String value, int room, int most, int mostSmall) {
            List<String> lines = split(value, room);
            if (lines.size() <= most && Stream.of(value.split(" ")).allMatch(word -> font.width(word) <= room)) {
                return new Name(lines, 1);
            }
            int wider = (int) (room / SMALL);
            List<String> small = split(value, wider);
            if (small.size() > mostSmall) {
                String rest = String.join(" ", small.subList(mostSmall - 1, small.size()));
                small = Stream.concat(small.subList(0, mostSmall - 1).stream(), Stream.of(fit(rest, wider))).toList();
            }
            return new Name(small, SMALL);
        }

        private List<String> split(String value, int room) {
            return font.getSplitter().splitLines(value, Math.max(1, room), Style.EMPTY).stream().map(FormattedText::getString).toList();
        }

        private String fit(String value, int room) {
            if (font.width(value) <= room) {
                return value;
            }
            int start = room - font.width(ELLIPSIS);
            return start < 0 ? "" : font.plainSubstrByWidth(value, start).stripTrailing() + ELLIPSIS;
        }
    }
}
