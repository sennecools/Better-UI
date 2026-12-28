package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Selling to the buy order of another player: who wants what, and a pile with its value for every amount. */
final class OrderFillView implements MenuView {
    private static final int NONE = -1;
    private static final int ITEM = 4;
    private static final int FIRST_AMOUNT = 10;
    private static final int ALL = 13;
    private static final int TYPED = 14;
    private static final int BACK = 22;

    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);
    private static final int TALL = 280;
    private static final int MEDIUM = 190;
    private static final int BESIDE_FROM = 340;
    private static final int BESIDE_HEIGHT = 140;
    private static final int STRIP = 24;
    private static final int GAP = 4;
    private static final int SPACE = 8;
    private static final int LINE = 10;
    private static final int TIGHT_LINE = 9;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final int COIN_SPACE = 11;
    private static final int PIECES = 16;
    private static final int MAX_LINES = 3;
    private static final float DIM = 0.65F;
    private static final float[] PILE_SCALES = {2.5F, 2, 1.5F, 1, 0.75F};
    private static final float[] TEXT_SCALES = {3, 2, 1.5F, 1};
    private static final float[] SMALL_SCALES = {0.75F, 0.5F};
    // Above items at z 150, below tooltips at z 400.
    private static final int OVERLAY_Z = 210;
    private static final String ELLIPSIS = "...";

    /** The price of one item. The server only sends this one, so every larger value is this price times the amount, before tax. */
    record Price(String text, String amount, String prefix, @Nullable BigDecimal value, boolean grouped) {
        private static final Pattern NUMBER = Pattern.compile("([^\\d.,-]*)(\\d{1,3}(?:,\\d{3})+|\\d{1,18})(?:\\.(\\d{1,9}))?(\\D*)");

        static Price of(String text) {
            Matcher number = NUMBER.matcher(text);
            if (!number.matches()) {
                return new Price(text, Money.of(text).amount(), "", null, false);
            }
            String fraction = number.group(3) == null ? "" : "." + number.group(3);
            String whole = number.group(2).replace(",", "");
            return new Price(text, number.group(1) + number.group(2) + fraction, number.group(1), new BigDecimal(whole + fraction),
                    whole.length() <= 3 || number.group(2).contains(","));
        }

        /** Null when this price cannot be read, or when the server would call the total too large. */
        @Nullable
        String times(long count) {
            if (value == null || count <= 0) {
                return null;
            }
            BigDecimal total = value.multiply(BigDecimal.valueOf(count));
            if (total.unscaledValue().bitLength() >= Long.SIZE) {
                return null;
            }
            boolean hidesZeros = value.scale() > 0 && !whole(value) && whole(total);
            String[] parts = (hidesZeros ? total.setScale(0, RoundingMode.UNNECESSARY) : total).toPlainString().split("\\.");
            String shown = grouped ? parts[0].replaceAll("(?<=\\d)(?=(\\d{3})+$)", ",") : parts[0];
            return prefix + shown + (parts.length > 1 ? "." + parts[1] : "");
        }

        private static boolean whole(BigDecimal value) {
            return value.stripTrailingZeros().scale() <= 0;
        }
    }

    /** One amount, 0 when the server says "any". Only the server decides whether it can be sold; the reason explains its answer. */
    record Option(int slot, String name, long amount, boolean available, @Nullable String value, List<String> reasons) {
        private static final Pattern NAME = Pattern.compile("(Sell|Cannot sell) (\\d{1,18}|any)");

        @Nullable
        static Option of(MenuEntry entry, Price price, long wanted, long held) {
            String name = MenuPainter.clean(entry.name());
            Matcher parts = NAME.matcher(name);
            if (!parts.matches()) {
                return null;
            }
            boolean available = parts.group(1).equals("Sell");
            long amount = parts.group(2).equals("any") ? 0 : Long.parseLong(parts.group(2));
            if (available && amount == 0) {
                return null;
            }
            return new Option(entry.slot(), name, amount, available, price.times(amount), available ? List.of() : reasons(amount, wanted, held));
        }

        private static List<String> reasons(long amount, long wanted, long held) {
            if (held == 0) {
                return List.of("You have none", "None");
            }
            if (amount > wanted) {
                return List.of("Only " + wanted + " wanted", "Too many");
            }
            return amount > held ? List.of("You have only " + held, "Too few") : List.of("Not possible now", "Not now");
        }
    }

    /** The whole menu. The item's own lore comes first, so the terms are always the last four lines. */
    record Order(String name, String buyer, Price price, long wanted, long held, List<Option> options, boolean typed, boolean back) {
        private static final Pattern PAYS = Pattern.compile("Pays: (.+) each");
        private static final Pattern WANTED = Pattern.compile("Wanted: (\\d{1,18})");
        private static final Pattern HELD = Pattern.compile("You have: (\\d{1,18})");
        private static final Pattern BUYER = Pattern.compile("Buyer: (.+)");
        private static final int TERMS = 4;

        @Nullable
        static Order of(List<MenuEntry> entries) {
            MenuEntry item = at(entries, ITEM);
            if (item == null) {
                return null;
            }
            List<String> lines = item.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList();
            if (lines.size() < TERMS) {
                return null;
            }
            List<String> terms = lines.subList(lines.size() - TERMS, lines.size());
            Matcher pays = PAYS.matcher(terms.get(0));
            Matcher wanted = WANTED.matcher(terms.get(1));
            Matcher held = HELD.matcher(terms.get(2));
            Matcher buyer = BUYER.matcher(terms.get(3));
            if (!pays.matches() || !wanted.matches() || !held.matches() || !buyer.matches()) {
                return null;
            }
            Price price = Price.of(pays.group(1));
            long left = Long.parseLong(wanted.group(1));
            long mine = Long.parseLong(held.group(1));
            List<Option> options = new ArrayList<>();
            for (int slot = FIRST_AMOUNT; slot <= ALL; slot++) {
                MenuEntry entry = at(entries, slot);
                Option option = entry == null ? null : Option.of(entry, price, left, mine);
                if (option == null) {
                    return null;
                }
                options.add(option);
            }
            MenuEntry typed = at(entries, TYPED);
            if (typed != null && !MenuPainter.clean(typed.name()).equals("Sell custom amount")) {
                return null;
            }
            return new Order(MenuPainter.clean(item.name()), buyer.group(1), price, left, mine, List.copyOf(options), typed != null,
                    at(entries, BACK) != null);
        }

        @Nullable
        private static MenuEntry at(List<MenuEntry> entries, int slot) {
            return entries.stream().filter(entry -> entry.slot() == slot).findFirst().orElse(null);
        }

        long most() {
            return Math.min(wanted, held);
        }

        String wants() {
            return buyer.equals("Unknown player") ? "A player wants" : buyer + " wants";
        }

        String mine() {
            return held == 0 ? "You have none" : "You have " + held;
        }

        List<String> enough() {
            return held == 0 ? List.of("Nothing to sell here yet", "Nothing to sell")
                    : held >= wanted ? List.of("Enough for all " + wanted, "Enough for all")
                    : List.of("Enough for " + held + " of the " + wanted, "Enough for " + held, held + " of " + wanted);
        }
    }

    /** Where every item of a pile stands at scale 1; only a picture, the number below it counts. */
    private record Pile(List<Spot> spots, float width, float height) {
        private record Spot(float x, float y, float z) {
        }

        // Blocks are drawn from the same corner, so these steps make them touch without cutting through each other.
        static Pile blocks(int wide, int deep, int high) {
            List<Spot> spots = new ArrayList<>();
            for (int layer = 0; layer < high; layer++) {
                for (int a = 0; a < wide; a++) {
                    for (int b = 0; b < deep; b++) {
                        spots.add(new Spot((a - b) * 7.2F, (a + b) * 3.6F - layer * 8.8F, (a + b) * 6.2F + layer * 5.1F));
                    }
                }
            }
            return of(spots);
        }

        static Pile flat(int count) {
            return of(IntStream.range(0, count).mapToObj(i -> new Spot(i * 3.5F, i % 2 == 0 ? 1.5F : 0, i * 5F)).toList());
        }

        private static Pile of(List<Spot> spots) {
            float left = least(spots.stream().map(Spot::x));
            float top = least(spots.stream().map(Spot::y));
            float right = -least(spots.stream().map(spot -> -spot.x()));
            float bottom = -least(spots.stream().map(spot -> -spot.y()));
            float middle = -least(spots.stream().map(spot -> -spot.z())) / 2;
            return new Pile(spots.stream().map(spot -> new Spot(spot.x() - left, spot.y() - top, spot.z() - middle)).toList(),
                    right - left + ICON, bottom - top + ICON);
        }

        private static float least(Stream<Float> values) {
            return values.min(Float::compare).orElse(0F);
        }

        // One more for the pixel that rounding can add.
        boolean fits(Rect room, float scale) {
            return width * scale + 1 <= room.width() && height * scale + 1 <= room.height();
        }

        static int level(long amount) {
            return amount <= 1 ? 0 : amount <= 16 ? 1 : amount <= 32 ? 2 : amount <= 64 ? 3 : 4;
        }
    }

    private static final List<Pile> BLOCKS = List.of(Pile.blocks(1, 1, 1), Pile.blocks(2, 1, 1), Pile.blocks(2, 2, 1), Pile.blocks(2, 2, 2),
            Pile.blocks(2, 2, 3));
    private static final List<Pile> FLAT = List.of(Pile.flat(1), Pile.flat(2), Pile.flat(3), Pile.flat(4), Pile.flat(5));

    /** One amount as a card; a part without room or without a value has no size. */
    private record Card(Option option, Rect box, Rect art, Rect number, Rect unit, Rect price, Rect button, Rect reason) {
        static Card of(Option option, Rect box) {
            int h = box.height();
            boolean roomy = h >= 150;
            boolean titled = h >= 100;
            int pad = h >= MEDIUM ? 8 : roomy ? 6 : titled ? 4 : 3;
            int gap = h >= MEDIUM ? 6 : roomy ? 4 : titled ? 3 : 2;
            int side = roomy ? Math.min(LINE, box.width() / 12) : 3;
            int x = box.x() + side;
            int width = box.width() - 2 * side;
            int y = box.bottom() - pad;
            Rect button = NOWHERE;
            Rect unit = NOWHERE;
            Rect price = NOWHERE;
            Rect reason = NOWHERE;
            int digits = GLYPH;
            if (option.available() || titled) {
                int plate = h >= MEDIUM ? 22 : roomy ? 18 : titled ? 14 : h >= 80 ? 12 : LINE;
                if (h >= 80) {
                    int high = h >= MEDIUM ? 22 : roomy ? 18 : 14;
                    button = new Rect(x, y - high, width, high);
                    y = button.y() - gap;
                }
                price = new Rect(x, y - plate, width, plate);
                y = price.y() - gap;
                if (titled) {
                    unit = new Rect(x, y - GLYPH, width, GLYPH);
                    y = unit.y() - (roomy ? 4 : 2);
                }
                digits = GLYPH * (roomy ? 3 : h >= 56 ? 2 : 1);
                if (!option.available()) {
                    boolean both = roomy && option.value() != null;
                    reason = both ? button : new Rect(x, price.y(), width, button.bottom() - price.y());
                    price = both ? price : NOWHERE;
                    button = NOWHERE;
                }
            } else {
                // In a low card the reason matters more than the value of what cannot be sold.
                int lines = Math.min(MAX_LINES * TIGHT_LINE - 1, h - 2 * pad - GLYPH - gap);
                reason = new Rect(x, y - lines, width, lines);
                y = reason.y() - gap;
            }
            Rect number = new Rect(x, y - digits, width, digits);
            Rect art = new Rect(box.x() + 3, box.y() + 3, box.width() - 6, number.y() - gap - box.y() - 3);
            return new Card(option, box, art, number, unit, price, button, reason);
        }
    }

    /** The band for a typed amount. Only its button can be clicked, so nothing here lies under the next question. */
    private record Band(Rect box, Rect icon, Rect words, Rect button) {
        static Band of(Rect box, boolean offered) {
            int h = box.height();
            boolean tall = h >= 48;
            boolean medium = h >= 30;
            int size = tall ? 2 * ICON : ICON;
            int high = tall ? 28 : medium ? 22 : h - 4;
            int wide = tall ? 112 : medium ? 98 : Math.clamp(box.width() * 2 / 5, 1, 88);
            int inset = tall ? 12 : medium ? 7 : 2;
            Rect button = offered ? new Rect(box.right() - inset - wide, box.y() + (h - high) / 2, wide, high) : NOWHERE;
            Rect icon = new Rect(box.x() + (medium ? LINE : 3), box.y() + (h - size) / 2, size, size);
            int left = icon.right() + (medium ? LINE : GAP);
            int right = offered ? button.x() - SPACE : box.right() - GAP;
            return new Band(box, icon, new Rect(left, box.y(), right - left, h), button);
        }
    }

    /** The panel with the buyer, the item, its price and what the player has of it, from top to bottom. */
    private record Side(Rect panel, Rect head, Rect title, Rect icon, Rect name, Rect price, Rect divider, Rect mine, Rect bar, Rect enough) {
        static Side of(Rect panel) {
            boolean tall = panel.height() >= TALL;
            boolean medium = panel.height() >= MEDIUM;
            int pad = tall ? 14 : medium ? 8 : 5;
            int x = panel.x() + pad;
            int width = panel.width() - 2 * pad;
            int face = tall ? 24 : medium ? ICON : 12;
            Rect head = new Rect(x, panel.y() + (tall ? 12 : medium ? 7 : GAP), face, face);
            int words = head.right() + (tall ? SPACE : 5);
            Rect title = new Rect(words, head.y(), x + width - words, face);

            Rect enough = new Rect(x, panel.bottom() - (tall ? 14 : medium ? 7 : GAP) - GLYPH, width, GLYPH);
            int thick = tall ? 8 : medium ? 5 : 4;
            Rect bar = new Rect(x, enough.y() - (tall ? 7 : medium ? 4 : 2) - thick, width, thick);
            int row = tall ? 28 : ICON;
            Rect mine = new Rect(x, bar.y() - (tall ? 7 : medium ? 4 : 2) - row, width, row);
            Rect divider = new Rect(x, mine.y() - (tall ? 9 : medium ? 5 : 2) - 1, width, 1);
            int plate = tall ? 24 : medium ? 18 : 14;
            Rect price = new Rect(x, divider.y() - (tall ? 12 : medium ? 6 : 3) - plate, width, plate);
            int lines = tall ? ICON + 2 : medium ? 2 * TIGHT_LINE - 1 : GLYPH;
            Rect name = new Rect(x, price.y() - (tall ? 6 : medium ? 4 : 2) - lines, width, lines);
            int top = head.bottom() + 2;
            int room = name.y() - (tall ? 5 : 2) - top;
            int size = ICON * Math.clamp(Math.min(room, width) / ICON, 1, 5);
            // A little to the left, because the wanted number stands at its right corner.
            Rect icon = new Rect(panel.x() + (panel.width() - size) * 2 / 5, top + Math.max(0, room - size) / 2, size, size);
            return new Side(panel, head, title, icon, name, price, divider, mine, bar, enough);
        }
    }

    private final Predicate<ItemStack> isBlock;
    @Nullable
    private Order order;
    private List<Card> cards = List.of();
    private Band band = new Band(NOWHERE, NOWHERE, NOWHERE, NOWHERE);
    @Nullable
    private Side side;
    private Rect strip = NOWHERE;
    private Rect heading = NOWHERE;
    private Rect back = NOWHERE;
    private Rect notes = NOWHERE;

    OrderFillView() {
        this(OrderFillView::hasDepth);
    }

    OrderFillView(Predicate<ItemStack> isBlock) {
        this.isBlock = isBlock;
    }

    /** Whether these are the terms and amounts of an open order; "This order is no longer open" keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return Order.of(entries) != null;
    }

    private static boolean hasDepth(ItemStack stack) {
        ItemRenderer renderer = Minecraft.getInstance().getItemRenderer();
        return renderer != null && !stack.isEmpty() && renderer.getModel(stack, null, null, 0).isGui3d();
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        order = Order.of(entries);
        List<Cell> cells = new ArrayList<>();
        if (order != null) {
            place(area, order);
            // Without a selection the arrow keys start at the first cell, which should be an amount.
            cards.forEach(card -> add(cells, card.option().slot(), card.box()));
            add(cells, TYPED, band.button());
            add(cells, ITEM, side == null ? strip : side.icon());
            add(cells, BACK, back);
        }
        return new MenuLayout(cells, 0, 1, null);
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
    public int press(int slot, int button, boolean shift) {
        if (order == null || shift) {
            return NONE;
        }
        boolean open = slot == TYPED && order.typed() || slot == BACK && order.back()
                || order.options().stream().anyMatch(option -> option.slot() == slot && option.available());
        return open ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    // The server names an amount without its value or the reason why it is not possible.
    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (order == null) {
            return List.of();
        }
        for (Option option : order.options()) {
            if (option.slot() == id) {
                return !option.available() ? List.of(option.name(), option.reasons().getFirst())
                        : option.value() == null ? List.of(option.name()) : List.of(option.name(), option.value() + " before tax");
            }
        }
        return List.of();
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (order != null) {
            new Painter(g, UiFonts.select(font), stacks.apply(ITEM), pointed, order).draw();
        }
    }

    private void place(Rect area, Order order) {
        boolean large = area.height() >= 300;
        int gap = large ? LINE : area.height() >= 200 ? SPACE : GAP;
        int foot = large ? 28 : ICON;
        back = order.back() ? new Rect(area.x(), area.bottom() - foot, Math.min(area.width(), large ? 90 : 76), foot) : NOWHERE;
        int left = area.x() + (order.back() ? back.width() + SPACE : 0);
        notes = new Rect(left, area.bottom() - foot, area.right() - left, foot);
        Rect main = new Rect(area.x(), area.y(), area.width(), area.height() - foot - gap);
        Rect right;
        if (area.width() >= BESIDE_FROM && area.height() >= BESIDE_HEIGHT) {
            Rect panel = new Rect(main.x(), main.y(), Math.clamp(area.width() * 236 / 647, 118, 240), main.height());
            side = Side.of(panel);
            strip = NOWHERE;
            int between = large ? 12 : gap;
            right = new Rect(panel.right() + between, main.y(), main.right() - panel.right() - between, main.height());
        } else {
            side = null;
            strip = new Rect(main.x(), main.y(), main.width(), STRIP);
            right = new Rect(main.x(), strip.bottom() + GAP, main.width(), main.bottom() - strip.bottom() - GAP);
        }
        placeAmounts(right, order);
    }

    // No amount ever comes near the bottom, where the next question has its Confirm button.
    private void placeAmounts(Rect area, Order order) {
        boolean tall = area.height() >= TALL;
        boolean medium = area.height() >= MEDIUM;
        int head = tall ? 30 : medium ? 24 : ICON;
        int low = tall ? 53 : medium ? 36 : 18;
        int gap = tall ? 9 : medium ? 7 : GAP;
        int between = tall ? 9 : medium ? 6 : GAP;
        Rect body = new Rect(area.x(), area.y() + head, area.width(), area.height() - head - gap - low);
        int count = order.options().size();
        cards = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int left = i * (body.width() + between) / count;
            int right = (i + 1) * (body.width() + between) / count - between;
            cards.add(Card.of(order.options().get(i), new Rect(body.x() + left, body.y(), right - left, body.height())));
        }
        band = Band.of(new Rect(area.x(), body.bottom() + gap, area.width(), low), order.typed());
        heading = new Rect(area.x(), area.y(), area.width(), medium ? 24 : 13);
    }

    private static void add(List<Cell> cells, int slot, Rect box) {
        if (shown(box)) {
            cells.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private static boolean shown(Rect box) {
        return box.width() > 0 && box.height() > 0;
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final ItemStack stack;
        private final int pointed;
        private final Order order;

        Painter(GuiGraphics g, Font font, ItemStack stack, int pointed, Order order) {
            this.g = g;
            this.font = font;
            this.stack = stack;
            this.pointed = pointed;
            this.order = order;
        }

        void draw() {
            if (side == null) {
                strip();
            } else {
                panel(side);
            }
            title("How many do you sell?", heading, heading.height() >= 2 * GLYPH ? 2 : 1);
            List<Pile> piles = isBlock.test(stack) ? BLOCKS : FLAT;
            float scale = pileScale(piles);
            int lit = lit();
            for (Card card : cards) {
                card(card, card.option().slot() == lit, piles, scale);
            }
            band();
            footer();
        }

        // At rest everything the player can sell stands out; the pointer moves that light, so there is never more than one.
        private int lit() {
            int last = NONE;
            for (Card card : cards) {
                if (card.option().available() && (pointed < 0 || pointed == card.option().slot())) {
                    last = card.option().slot();
                }
            }
            return last;
        }

        private void panel(Side at) {
            Rect big = at.icon();
            boolean tall = at.panel().height() >= TALL;
            ShopArt.panel(g, at.panel(), UiPalette.RAISED, 0);
            ShopArt.head(g, font, order.buyer(), at.head().x(), at.head().y(), at.head().width());
            title(font.width(order.wants()) <= at.title().width() ? order.wants() : order.buyer(), at.title(), tall ? 2 : 1);
            glow(big, at.panel(), big.width() * 4 / 5, UiPalette.GOLD);
            ShopArt.item(g, font, stack, big.x(), big.y(), big.width() / (float) ICON, 0, UiPalette.RAISED);
            String times = "x" + order.wanted();
            int edge = at.panel().right() - GAP;
            float scale = whole(times, edge - big.x(), big.width() >= 5 * ICON ? 3 : big.width() >= 3 * ICON ? 2 : 1);
            int left = Math.min(big.right() - big.width() / 5, edge - Math.round(font.width(times) * scale));
            above(() -> ShopArt.text(g, font, times, left, big.bottom() - Math.round(GLYPH * scale), scale, UiPalette.TEXT));
            name(at.name());
            price(at.price());

            g.fill(at.divider().x(), at.divider().y(), at.divider().right(), at.divider().bottom(), UiPalette.BORDER);
            boolean none = order.held() == 0;
            int size = tall ? 24 : ICON;
            Rect mine = at.mine();
            ShopArt.item(g, font, stack, mine.x(), mine.y() + (mine.height() - size) / 2, size / (float) ICON, none ? DIM : 0, UiPalette.RAISED);
            int words = mine.x() + size + (tall ? LINE : 5);
            float large = whole(order.mine(), mine.right() - words, tall ? 1.5F : 1);
            ShopArt.text(g, font, order.mine(), words, mine.y() + middle(mine.height(), large), large, none ? UiPalette.RED : UiPalette.GREEN);
            int places = Math.clamp(order.wanted(), 1, PIECES);
            long most = order.most();
            int filled = most == 0 ? 0 : Math.max(1, (int) ((double) most / order.wanted() * places));
            ShopArt.pieces(g, at.bar(), filled, places, UiPalette.GREEN);
            text(ShopArt.fitting(font, order.enough(), at.enough().width()), at.enough().x(), at.enough().y(), UiPalette.MUTED);
        }

        private void name(Rect box) {
            float scale = box.height() >= 2 * GLYPH ? ShopArt.scaleFor(font, order.name(), box.width(), 2, 1.5F) : 0;
            if (scale > 0) {
                scaled(order.name(), box, scale, UiPalette.TEXT);
            } else {
                paragraph(wrap(order.name(), box.width(), lines(box)), box, UiPalette.TEXT);
            }
        }

        private void price(Rect box) {
            String each = "each";
            String value = order.price().amount();
            float largest = box.height() >= 24 ? 2 : 1;
            int room = box.width() - 2 * SPACE - font.width(each) - GAP;
            float scale = ShopArt.scaleFor(font, value, room - COIN_SPACE * (int) largest, largest, Math.min(largest, 1.5F), 1);
            boolean coin = scale > 0 && hasNumber(value);
            float shown = scale > 0 ? scale : whole(value, room, 1);
            int step = coin ? COIN_SPACE * Math.max(1, (int) shown) : 0;
            int amount = Math.round(font.width(value) * shown);
            int wide = step + amount + GAP + font.width(each);
            Rect plate = new Rect(box.x() + (box.width() - wide - 2 * SPACE) / 2, box.y(), wide + 2 * SPACE, box.height());
            ShopArt.panel(g, plate, UiPalette.BACKDROP, UiPalette.GOLD);
            int left = plate.x() + SPACE;
            int top = plate.y() + middle(plate.height(), shown);
            if (coin) {
                int size = Math.max(1, (int) shown);
                ShopArt.icon(g, Icon.COIN, left, plate.y() + (plate.height() - GLYPH * size) / 2, size, UiPalette.GOLD);
            }
            ShopArt.text(g, font, value, left + step, top, shown, UiPalette.GOLD);
            text(each, left + step + amount + GAP, plate.y() + middle(plate.height(), 1), UiPalette.GOLD);
        }

        private void strip() {
            ShopArt.panel(g, strip, UiPalette.RAISED, 0);
            ShopArt.item(g, font, stack, strip.x() + GAP, strip.y() + GAP, 1, 0, UiPalette.RAISED);
            int left = strip.x() + ICON + 2 * GAP;
            int room = strip.right() - GAP - left;
            int y = strip.y() + (STRIP - LINE - GLYPH) / 2;
            String mine = ShopArt.fitting(font, List.of(order.mine(), Long.toString(order.held())), room / 2);
            text(clipped(order.name(), room - font.width(mine) - SPACE), left, y, UiPalette.TEXT);
            text(mine, left + room - font.width(mine), y, order.held() == 0 ? UiPalette.RED : UiPalette.GREEN);

            String price = ShopArt.fitting(font, List.of(order.price().text() + " each", order.price().amount() + " each"), room * 3 / 5);
            String shown = price.isEmpty() ? order.price().amount() : price;
            float scale = whole(shown, room * 3 / 5, 1);
            int width = Math.round(font.width(shown) * scale);
            ShopArt.text(g, font, shown, left + room - width, y + LINE, scale, UiPalette.GOLD);
            text(ShopArt.fitting(font, List.of(order.wants() + " " + order.wanted(), "Wants " + order.wanted(), "x" + order.wanted()),
                    room - width - GAP), left, y + LINE, UiPalette.MUTED);
        }

        // The same size for every amount that can be sold, so the piles can be compared.
        private float pileScale(List<Pile> piles) {
            for (float scale : PILE_SCALES) {
                if (cards.stream().allMatch(card -> !card.option().available()
                        || piles.get(Pile.level(card.option().amount())).fits(card.art(), scale))) {
                    return scale;
                }
            }
            return PILE_SCALES[PILE_SCALES.length - 1];
        }

        private void card(Card card, boolean lit, List<Pile> piles, float scale) {
            Option option = card.option();
            boolean open = option.available();
            ShopArt.panel(g, card.box(), lit ? UiPalette.HOVER : UiPalette.RAISED, lit ? UiPalette.CYAN : 0);
            pile(card, piles, scale);
            String number = option.amount() > 0 ? Long.toString(option.amount()) : "All";
            float largest = Math.max(1, card.number().height() / (float) GLYPH);
            scaled(number, card.number(), whole(number, card.number().width(), largest), open ? UiPalette.TEXT : UiPalette.MUTED);
            if (shown(card.unit()) && option.amount() > 0) {
                centered(option.amount() == 1 ? "item" : "items", card.unit(), UiPalette.MUTED);
            }
            if (shown(card.price()) && option.value() != null) {
                ShopArt.panel(g, card.price(), UiPalette.BACKDROP, 0);
                money(card.price(), option.value(), card.price().height() >= 18 ? 2 : 1, open ? UiPalette.GOLD : UiPalette.MUTED);
            }
            if (shown(card.button())) {
                String sell = "Sell " + option.amount();
                List<String> labels = option.slot() == ALL ? List.of("Sell all " + option.amount(), "Sell all", "Sell") : List.of(sell, "Sell");
                ShopArt.button(g, font, card.button(), null, labels, lit ? Look.PRIMARY : Look.QUIET, false);
            }
            if (!open) {
                paragraph(reason(option, card.reason().width(), lines(card.reason())), card.reason(), UiPalette.RED);
            }
        }

        // A pile that does not fit is drawn smaller, then with fewer items.
        private void pile(Card card, List<Pile> piles, float largest) {
            for (int level = Pile.level(card.option().amount()); level >= 0; level--) {
                for (float scale : PILE_SCALES) {
                    if (scale <= largest && piles.get(level).fits(card.art(), scale)) {
                        pile(card, piles.get(level), scale);
                        return;
                    }
                }
            }
        }

        private void pile(Card card, Pile pile, float scale) {
            Rect room = card.art();
            float left = room.x() + (room.width() - pile.width() * scale) / 2;
            // Piles stand on the same ground, like on a counter.
            float top = room.bottom() - Math.max(0, room.height() - pile.height() * scale) / 4 - pile.height() * scale;
            Rect box = new Rect(Math.round(left), Math.round(top), Math.round(pile.width() * scale), Math.round(pile.height() * scale));
            if (card.option().available()) {
                glow(box, card.box(), Math.max(box.width(), box.height()) * 3 / 4, UiPalette.CYAN);
            }
            for (Pile.Spot spot : pile.spots()) {
                g.pose().pushPose();
                g.pose().translate(0, 0, spot.z() * scale);
                ShopArt.item(g, font, stack, Math.round(left + spot.x() * scale), Math.round(top + spot.y() * scale), scale, 0, 0);
                g.pose().popPose();
            }
            if (!card.option().available()) {
                g.fill(room.x(), room.y(), room.right(), room.bottom(), OVERLAY_Z, MenuPainter.alpha(UiPalette.RAISED, Math.round(255 * DIM)));
            }
        }

        private void band() {
            boolean offered = order.typed();
            ShopArt.panel(g, band.box(), UiPalette.RAISED, 0);
            ShopArt.item(g, font, stack, band.icon().x(), band.icon().y(), band.icon().width() / (float) ICON, offered ? 0 : DIM, UiPalette.RAISED);
            Rect words = band.words();
            String title = ShopArt.fitting(font, List.of("Another amount", "Other amount", "Other"), words.width());
            String most = order.most() + (order.most() == 1 ? " item" : " items");
            List<String> notes = offered ? List.of("Up to " + most, most)
                    : List.of(order.held() == 0 ? "You have none" : "Not possible now");
            int color = offered ? UiPalette.TEXT : UiPalette.MUTED;
            if (words.height() >= 30) {
                int step = words.height() >= 48 ? 14 : 11;
                int y = words.y() + (words.height() - step - GLYPH) / 2;
                text(title, words.x(), y, color);
                text(ShopArt.fitting(font, notes, words.width()), words.x(), y + step, UiPalette.MUTED);
            } else {
                int y = words.y() + (words.height() - GLYPH) / 2;
                text(title, words.x(), y, color);
                int next = words.x() + font.width(title) + SPACE;
                text(ShopArt.fitting(font, notes, words.right() - next), next, y, UiPalette.MUTED);
            }
            if (shown(band.button())) {
                ShopArt.button(g, font, band.button(), Icon.PEN, List.of("Type amount", "Type"), Look.QUIET, pointed == TYPED);
            }
        }

        private void footer() {
            if (shown(back)) {
                boolean hovered = pointed == BACK;
                ShopArt.panel(g, back, UiPalette.RAISED, hovered ? UiPalette.CYAN : 0);
                int space = Icon.BACK.width() + 5;
                int left = back.x() + (back.width() - space - font.width("Back")) / 2;
                if (left >= back.x()) {
                    ShopArt.icon(g, Icon.BACK, left, back.y() + (back.height() - Icon.BACK.height()) / 2, 1,
                            hovered ? UiPalette.CYAN : UiPalette.MUTED);
                    text("Back", left + space, back.y() + middle(back.height(), 1), UiPalette.TEXT);
                }
            }
            String tax = "Prices are before tax";
            String promise = "You see what you receive before you confirm";
            if (notes.height() >= 2 * LINE && font.width(promise) <= notes.width()) {
                int y = notes.y() + (notes.height() - LINE - GLYPH) / 2;
                right(tax, y);
                right(promise, y + LINE);
            } else {
                List<String> words = List.of(tax + ". " + promise, tax + ". You confirm first", tax, "Before tax");
                right(ShopArt.fitting(font, words, notes.width()), notes.y() + middle(notes.height(), 1));
            }
        }

        private void right(String value, int y) {
            text(value, notes.right() - font.width(value), y, UiPalette.MUTED);
        }

        private void glow(Rect item, Rect inside, int wanted, int color) {
            int x = item.x() + item.width() / 2;
            int y = item.y() + item.height() / 2;
            int edge = Math.min(Math.min(x - inside.x(), inside.right() - x), Math.min(y - inside.y(), inside.bottom() - y)) - 1;
            if (edge > 0) {
                ShopArt.glow(g, x, y, Math.min(wanted, edge), color);
            }
        }

        /** The amount is made smaller and then loses its coin, but it is never cut off. */
        private void money(Rect box, String value, float largest, int color) {
            int room = box.width() - 2 * GAP;
            for (float scale : TEXT_SCALES) {
                int coin = Math.max(1, (int) scale);
                int width = COIN_SPACE * coin + Math.round(font.width(value) * scale);
                if (scale <= largest && width <= room) {
                    int left = box.x() + (box.width() - width) / 2;
                    ShopArt.icon(g, Icon.COIN, left, box.y() + (box.height() - GLYPH * coin) / 2, coin, color);
                    ShopArt.text(g, font, value, left + COIN_SPACE * coin, box.y() + middle(box.height(), scale), scale, color);
                    return;
                }
            }
            scaled(value, box, whole(value, room, 1), color);
        }

        private boolean hasNumber(String value) {
            return value.chars().anyMatch(Character::isDigit);
        }

        private void above(Runnable drawing) {
            g.pose().pushPose();
            g.pose().translate(0, 0, OVERLAY_Z);
            drawing.run();
            g.pose().popPose();
        }

        private void text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, top, 1, color);
            }
        }

        private void title(String value, Rect box, float largest) {
            float fitting = ShopArt.scaleFor(font, value, box.width(), largest, Math.min(largest, 1.5F), 1);
            float scale = fitting > 0 ? fitting : 1;
            ShopArt.text(g, font, clipped(value, (int) (box.width() / scale)), box.x(), box.y() + middle(box.height(), scale), scale, UiPalette.TEXT);
        }

        private void centered(String value, Rect box, int color) {
            text(value, box.x() + (box.width() - font.width(value)) / 2, box.y(), color);
        }

        private void scaled(String value, Rect box, float scale, int color) {
            ShopArt.text(g, font, value, box.x() + (int) (box.width() - font.width(value) * scale) / 2, box.y() + middle(box.height(), scale),
                    scale, color);
        }

        private int middle(int height, float scale) {
            return Math.max(0, (int) (height - GLYPH * scale + 1) / 2);
        }

        private int lines(Rect box) {
            return Math.max(1, (box.height() + 1) / TIGHT_LINE);
        }

        private void paragraph(List<String> lines, Rect box, int color) {
            int y = box.y() + Math.max(0, box.height() - lines.size() * TIGHT_LINE + 1) / 2;
            for (String line : lines) {
                centered(line, new Rect(box.x(), y, box.width(), GLYPH), color);
                y += TIGHT_LINE;
            }
        }

        // The first reason that fits without a cut word or number.
        private List<String> reason(Option option, int room, int maxLines) {
            for (String reason : option.reasons()) {
                List<String> lines = split(reason, room);
                if (lines.size() <= maxLines && Stream.of(reason.split(" ")).allMatch(word -> font.width(word) <= room)) {
                    return lines;
                }
            }
            return wrap(option.reasons().getLast(), room, maxLines);
        }

        // For a number, which is made smaller but never cut off.
        private float whole(String value, int room, float largest) {
            for (float scale : TEXT_SCALES) {
                if (scale <= largest && font.width(value) * scale <= room) {
                    return scale;
                }
            }
            float small = ShopArt.scaleFor(font, value, room, SMALL_SCALES);
            return small > 0 ? small : Math.max(1, room) / (float) Math.max(1, font.width(value));
        }

        private String clipped(String value, int room) {
            if (font.width(value) <= room) {
                return value;
            }
            int head = room - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + ELLIPSIS;
        }

        private List<String> split(String value, int room) {
            return font.getSplitter().splitLines(value, Math.max(1, room), Style.EMPTY).stream().map(FormattedText::getString).toList();
        }

        private List<String> wrap(String value, int room, int maxLines) {
            List<String> lines = split(value, room);
            if (lines.size() <= maxLines) {
                return lines;
            }
            List<String> shown = new ArrayList<>(lines.subList(0, maxLines - 1));
            shown.add(clipped(String.join(" ", lines.subList(maxLines - 1, lines.size())), room));
            return shown;
        }
    }
}
