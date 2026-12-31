package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.OfferArt.Band;
import com.senne.betterui.OfferArt.Card;
import com.senne.betterui.OfferArt.Page;
import com.senne.betterui.OfferArt.Words;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.Type;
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

    private static final int TALL = OfferArt.TALL;
    private static final int MEDIUM = OfferArt.MEDIUM;
    private static final int TIGHT_LINE = OfferArt.TIGHT_LINE;
    private static final int GLYPH = OfferArt.GLYPH;
    private static final int ICON = OfferArt.ICON;
    private static final int PIECES = 16;
    private static final float[] PILE_SCALES = {2.5F, 2, 1.5F, 1, 0.75F};
    // Above the items of a pile at z 150, below tooltips at z 400.
    private static final int OVERLAY_Z = 210;

    /** The price of one item. The server only sends this one, so every larger value is this price times the amount, before tax. */
    record Price(String text, String amount, String unit, String prefix, @Nullable BigDecimal value, boolean grouped) {
        private static final Pattern NUMBER = Pattern.compile("([^\\d.,-]*)(\\d{1,3}(?:,\\d{3})+|\\d{1,18})(?:\\.(\\d{1,9}))?(\\D*)");

        static Price of(String text) {
            Matcher number = NUMBER.matcher(text);
            if (!number.matches()) {
                Money money = Money.of(text);
                return new Price(text, money.amount(), money.unit(), "", null, false);
            }
            String fraction = number.group(3) == null ? "" : "." + number.group(3);
            String whole = number.group(2).replace(",", "");
            return new Price(text, number.group(1) + number.group(2) + fraction, number.group(4).strip(), number.group(1),
                    new BigDecimal(whole + fraction), whole.length() <= 3 || number.group(2).contains(","));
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

        /** The unit of a total. Only that of coins has a known other form, which is written when the unit is empty. */
        String totalUnit() {
            return unit.equals("coin") || unit.equals("coins") ? "" : unit;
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

    /** The panel with the buyer, the item, its price and what the player has of it, from top to bottom. */
    private record Side(Rect panel, Rect head, Rect title, Rect icon, Rect name, Rect price, Rect divider, Rect mine, Rect bar, Rect enough) {
        static Side of(Rect panel) {
            boolean tall = panel.height() >= TALL;
            boolean medium = panel.height() >= MEDIUM;
            int pad = tall ? 14 : medium ? 8 : 5;
            int x = panel.x() + pad;
            int width = panel.width() - 2 * pad;
            int face = medium ? ICON : 12;
            Rect head = new Rect(x, panel.y() + (tall ? Ui.WIDE : medium ? Ui.NORMAL : Ui.SMALL), face, face);
            int words = head.right() + Ui.SMALL;
            Rect title = new Rect(words, head.y(), x + width - words, face);

            Rect enough = new Rect(x, panel.bottom() - (tall ? 14 : medium ? 7 : Ui.SMALL) - GLYPH, width, GLYPH);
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
    private Page page = Page.of(OfferArt.NOWHERE);
    private List<Card> cards = List.of();
    private Band band = Band.of(OfferArt.NOWHERE, false);
    @Nullable
    private Side side;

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
            List<Option> options = order.options();
            this.page = Page.of(area);
            side = this.page.beside() ? Side.of(this.page.panel()) : null;
            List<Rect> boxes = this.page.cards(options.size());
            cards = IntStream.range(0, boxes.size())
                    .mapToObj(i -> Card.of(boxes.get(i), options.get(i).available(), options.get(i).value() != null)).toList();
            band = Band.of(this.page.band(), order.typed());
            // Without a selection the arrow keys start at the first cell, which should be an amount.
            for (int i = 0; i < cards.size(); i++) {
                add(cells, options.get(i).slot(), cards.get(i).box());
            }
            add(cells, TYPED, band.button());
            add(cells, ITEM, side == null ? this.page.strip() : side.icon());
            if (order.back()) {
                add(cells, BACK, this.page.frame().back());
            }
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
    @Nullable
    public OfferTooltip.Card offerCard(int id, IntFunction<ItemStack> stacks) {
        return id != ITEM || order == null ? null : OfferTooltip.order(ITEM, order.name(), order.price().text(), order.wanted(), 0,
                order.held(), order.buyer(), "");
    }

    @Override
    public boolean ownTooltip(int slot) {
        return order != null && order.options().stream()
                .anyMatch(option -> option.slot() == slot && (!option.available() || option.value() != null));
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (order != null) {
            new Painter(g, UiFonts.select(font), stacks.apply(ITEM), pointed, order).draw();
        }
    }

    private static void add(List<Cell> cells, int slot, Rect box) {
        if (OfferArt.shown(box)) {
            cells.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final OfferArt art;
        private final ItemStack stack;
        private final int pointed;
        private final Order order;

        Painter(GuiGraphics g, Font font, ItemStack stack, int pointed, Order order) {
            this.g = g;
            this.font = font;
            this.stack = stack;
            this.pointed = pointed;
            this.order = order;
            art = new OfferArt(g, font);
        }

        void draw() {
            Ui.text(g, font, "How many do you sell?", page.title(), Type.TITLE, Align.LEFT, UiPalette.TEXT);
            if (side == null) {
                strip(page.strip());
            } else {
                panel(side);
            }
            List<Pile> piles = isBlock.test(stack) ? BLOCKS : FLAT;
            float scale = pileScale(piles);
            int main = main();
            for (int i = 0; i < cards.size(); i++) {
                Card card = cards.get(i);
                Option option = order.options().get(i);
                try (Motion.Scope moving = Motion.card(g, card.box(), i, option.available() && option.slot() == pointed)) {
                    art.card(card, words(option), option.slot() == main, option.slot() == pointed, () -> pile(card, option, piles, scale));
                }
            }
            String most = order.most() + (order.most() == 1 ? " item" : " items");
            art.band(band, stack, order.typed(), order.typed() ? List.of("Up to " + most, most)
                    : List.of(order.held() == 0 ? "You have none" : "Not possible now"), pointed == TYPED);
            Rect back = page.frame().back();
            if (order.back()) {
                Ui.back(g, font, back, pointed == BACK);
            }
            int left = back.right() + Ui.NORMAL;
            art.promise(List.of("Prices are before tax. You confirm before you sell", "Prices are before tax", "Before tax"),
                    new Rect(left, back.y(), page.frame().area().right() - left, back.height()));
        }

        private Words words(Option option) {
            long amount = option.amount();
            String sell = "Sell " + amount;
            return new Words(amount > 0 ? Long.toString(amount) : "All", amount == 0 ? List.of() : List.of(amount == 1 ? "item" : "items"),
                    option.value() == null ? null : new Money(option.value(), order.price().totalUnit()),
                    option.slot() == ALL ? List.of("Sell all " + amount, "Sell all", "Sell") : List.of(sell, "Sell"), option.reasons());
        }

        // At rest everything the player can sell has the main button; the pointer moves it, so there is never more than one.
        private int main() {
            return order.options().stream().filter(option -> option.available() && (pointed < 0 || pointed == option.slot()))
                    .mapToInt(Option::slot).max().orElse(NONE);
        }

        private void panel(Side at) {
            Rect big = at.icon();
            boolean tall = at.panel().height() >= TALL;
            ShopArt.panel(g, at.panel(), UiPalette.RAISED, 0);
            ShopArt.head(g, font, order.buyer(), at.head().x(), at.head().y(), at.head().width());
            String title = font.width(order.wants()) <= at.title().width() ? order.wants() : order.buyer();
            Ui.text(g, font, title, at.title(), tall ? Type.HEADING : Type.BODY, Align.LEFT, UiPalette.TEXT);
            art.glow(big, at.panel(), big.width() * 4 / 5, UiPalette.GOLD);
            ShopArt.item(g, font, stack, big.x(), big.y(), big.width() / (float) ICON, 0, UiPalette.RAISED);
            art.times(order.wanted(), big, at.panel().right() - Ui.SMALL);
            art.name(order.name(), at.name());
            price(at.price());

            g.fill(at.divider().x(), at.divider().y(), at.divider().right(), at.divider().bottom(), UiPalette.BORDER);
            boolean none = order.held() == 0;
            int size = tall ? 24 : ICON;
            Rect mine = at.mine();
            ShopArt.item(g, font, stack, mine.x(), mine.y() + (mine.height() - size) / 2, size / (float) ICON, none ? OfferArt.DIM : 0,
                    UiPalette.RAISED);
            int words = mine.x() + size + (tall ? Ui.NORMAL : Ui.SMALL);
            Ui.number(g, font, List.of(order.mine(), Long.toString(order.held())), new Rect(words, mine.y(), mine.right() - words, mine.height()),
                    tall ? Type.HEADING : Type.BODY, Align.LEFT, none ? UiPalette.RED : UiPalette.GREEN);
            int places = Math.clamp(order.wanted(), 1, PIECES);
            long most = order.most();
            int filled = most == 0 ? 0 : Math.max(1, (int) ((double) most / order.wanted() * places));
            ShopArt.pieces(g, at.bar(), filled, places, UiPalette.GREEN);
            Ui.text(g, font, Ui.fitting(font, order.enough(), at.enough().width()), at.enough(), Type.BODY, Align.LEFT, UiPalette.MUTED);
        }

        // Always with "each": beside the wanted number a bare amount would read as the total. Without room the tooltip says it.
        private void price(Rect box) {
            Money price = new Money(order.price().amount(), order.price().unit());
            int each = font.width("each") + Ui.SMALL;
            int amount = Math.min(art.moneyWidth(price, box), box.width() - each - Ui.SMALL);
            if (font.width(price.amount()) + 2 * Ui.SMALL > amount) {
                return;
            }
            int wide = amount + each + Ui.SMALL;
            Rect plate = new Rect(box.x() + (box.width() - wide) / 2, box.y(), wide, box.height());
            ShopArt.panel(g, plate, UiPalette.BACKDROP, 0);
            art.money(new Rect(plate.x(), plate.y(), amount, plate.height()), price, 0, UiPalette.GOLD);
            ShopArt.panel(g, plate, 0, UiPalette.GOLD);
            Ui.text(g, font, "each", new Rect(plate.x() + amount, plate.y(), each, plate.height()), Type.BODY, Align.LEFT, UiPalette.GOLD);
        }

        private void strip(Rect strip) {
            ShopArt.panel(g, strip, UiPalette.RAISED, 0);
            ShopArt.item(g, font, stack, strip.x() + Ui.SMALL, strip.y() + Ui.SMALL, 1, 0, UiPalette.RAISED);
            int left = strip.x() + ICON + 2 * Ui.SMALL;
            int room = strip.right() - Ui.SMALL - left;
            Rect line = new Rect(left, strip.y() + 3, room, GLYPH);
            String mine = Ui.fitting(font, List.of(order.mine(), Long.toString(order.held())), room / 2);
            Ui.text(g, font, order.name(), new Rect(left, line.y(), room - font.width(mine) - Ui.NORMAL, GLYPH), Type.BODY,
                    Align.LEFT, UiPalette.TEXT);
            Ui.text(g, font, mine, line, Type.BODY, Align.RIGHT, order.held() == 0 ? UiPalette.RED : UiPalette.GREEN);

            Rect terms = new Rect(left, line.y() + Ui.LINE, room, GLYPH);
            String price = Ui.fitting(font, List.of(order.price().text() + " each", order.price().amount() + " each"), room * 3 / 5);
            Ui.text(g, font, price, terms, Type.BODY, Align.RIGHT, UiPalette.GOLD);
            String wants = Ui.fitting(font, List.of(order.wants() + " " + order.wanted(), "Wants " + order.wanted(), "x" + order.wanted()),
                    room - font.width(price) - Ui.SMALL);
            Ui.text(g, font, wants, terms, Type.BODY, Align.LEFT, UiPalette.MUTED);
        }

        // The same size for every amount that can be sold, so the piles can be compared.
        private float pileScale(List<Pile> piles) {
            for (float scale : PILE_SCALES) {
                if (IntStream.range(0, cards.size()).allMatch(i -> !order.options().get(i).available()
                        || piles.get(Pile.level(order.options().get(i).amount())).fits(cards.get(i).art(), scale))) {
                    return scale;
                }
            }
            return PILE_SCALES[PILE_SCALES.length - 1];
        }

        // A pile that does not fit is drawn smaller, then with fewer items.
        private void pile(Card card, Option option, List<Pile> piles, float largest) {
            for (int level = Pile.level(option.amount()); level >= 0; level--) {
                for (float scale : PILE_SCALES) {
                    if (scale <= largest && piles.get(level).fits(card.art(), scale)) {
                        pile(card, option.available(), piles.get(level), scale);
                        return;
                    }
                }
            }
        }

        private void pile(Card card, boolean available, Pile pile, float scale) {
            Rect room = card.art();
            float left = room.x() + (room.width() - pile.width() * scale) / 2;
            // Piles stand on the same ground, like on a counter.
            float top = room.bottom() - Math.max(0, room.height() - pile.height() * scale) / 4 - pile.height() * scale;
            Rect box = new Rect(Math.round(left), Math.round(top), Math.round(pile.width() * scale), Math.round(pile.height() * scale));
            if (available) {
                art.glow(box, card.box(), Math.max(box.width(), box.height()) * 3 / 4, UiPalette.CYAN);
            }
            for (Pile.Spot spot : pile.spots()) {
                g.pose().pushPose();
                g.pose().translate(0, 0, spot.z() * scale);
                ShopArt.item(g, font, stack, Math.round(left + spot.x() * scale), Math.round(top + spot.y() * scale), scale, 0, 0);
                g.pose().popPose();
            }
            if (!available) {
                g.fill(room.x(), room.y(), room.right(), room.bottom(), OVERLAY_Z,
                        MenuPainter.alpha(UiPalette.RAISED, Math.round(255 * OfferArt.DIM)));
            }
        }
    }
}
