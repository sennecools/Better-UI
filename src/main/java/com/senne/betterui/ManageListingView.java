package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ManageLayout.Box;
import com.senne.betterui.ManageLayout.Buyer;
import com.senne.betterui.ManageLayout.Deal;
import com.senne.betterui.ManageLayout.Side;
import com.senne.betterui.ManageLayout.Stock;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Level;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.StockDesk.Amount;
import com.senne.betterui.StockDesk.Pockets;
import com.senne.betterui.StockDesk.Way;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.State;
import com.senne.betterui.Ui.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** One of the player's own listings: what buyers see, the deal, and the stock as a container beside the inventory. */
final class ManageListingView implements MenuView {
    static final String TITLE = "Manage listing";
    // The five amounts come first.
    static final int TAKE = FIRST_VIRTUAL + 5;
    static final int ADD = FIRST_VIRTUAL + 6;
    static final int SLIDE_MILLIS = 180;
    static final int ANSWER_MILLIS = 2000;

    private static final int NONE = -1;
    private static final Rect NOWHERE = OfferArt.NOWHERE;
    private static final int MIN_PIECES = 5;
    private static final int MAX_PIECES = 10;
    private static final int GAP = Ui.SMALL;
    private static final int TIGHT_LINE = OfferArt.TIGHT_LINE;
    private static final int GLYPH = OfferArt.GLYPH;
    private static final int CAPITAL = 7;
    private static final int ICON = 16;
    private static final int DOT_SPACE = 10;
    private static final int UNIT_GAP = 6;
    private static final int COINS = 38;
    // From this width on the number stays beside the pile instead of in the middle of what is left.
    private static final int WIDE_BOX = 190;
    private static final int PILE = 5;
    private static final int PILE_STEP = 4;
    private static final int SINGLE_WIDTH = 280;
    private static final int SINGLE_ACTION = 74;
    private static final int LARGE_SINGLE = 90;
    private static final int SLIDE_Z = 100;
    private static final String ON_TOP = "Put on top";
    // Servers up to 2.1.0 do not say which of the two it is.
    private static final String OLD_REFUSAL = "Not enough with you, or your shop is full";
    private static final String SHORT_REFUSAL = "Too few with you, or shop full";

    /** A click on Take out or Add that the server has not answered yet. */
    private record Asked(Way way, String item, long stock, long count, int from, long at) {
    }

    private record Slide(Way way, int from, long at) {
    }

    /** The stock as full stacks with one smaller stack behind them, made once per change. */
    private record Shelf(ItemStack item, long stock, ItemStack full, ItemStack rest, long stacks) {
        static Shelf of(ItemStack item, long stock) {
            int size = Math.max(1, item.getMaxStackSize());
            int rest = (int) (Math.max(0, stock) % size);
            return new Shelf(item, stock, item.copyWithCount(size), item.copyWithCount(rest), Math.max(0, stock) / size + (rest > 0 ? 1 : 0));
        }

        ItemStack at(int slot) {
            return slot >= stacks ? ItemStack.EMPTY : slot == stacks - 1 && !rest.isEmpty() ? rest : full;
        }
    }

    private final LongSupplier clock;
    private final BooleanSupplier animated;
    private final Pockets pockets = new Pockets();
    private final ItemStack barrel = new ItemStack(Items.BARREL);
    private final ItemStack bundle = new ItemStack(Items.BUNDLE);
    private ManageLayout places = ManageLayout.of(NOWHERE, 0);
    @Nullable
    private StockDesk desk;
    // Only the player picks another amount, so a change of the menu keeps it.
    @Nullable
    private Amount amount;
    @Nullable
    private Asked asked;
    @Nullable
    private Slide slide;
    @Nullable
    private Shelf shelf;
    private int firstHeld = NONE;

    ManageListingView() {
        this(Util::getMillis, ChatConfig::chatAnimations);
    }

    ManageListingView(LongSupplier clock, BooleanSupplier animated) {
        this.clock = clock;
        this.animated = animated;
    }

    /** Whether slot 4 holds terms this view can show; "No longer available" keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return StockDesk.of(entries) != null;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        desk = StockDesk.of(entries);
        places = ManageLayout.of(area, page);
        if (desk == null) {
            return new MenuLayout(List.of(), 0, 1, null);
        }
        if (desk.single()) {
            places = single(places);
        }
        if (amount == null || desk.single()) {
            amount = desk.firstChoice();
        }
        receive(desk.item());
        List<Cell> cells = new ArrayList<>();
        Deal deal = places.deal();
        Stock stock = places.stock();
        if (deal != null) {
            offered(cells, entries, StockDesk.BUNDLE, deal.gets().box());
            offered(cells, entries, StockDesk.PRICE, deal.pays().box());
        }
        if (stock != null) {
            for (int i = 0; i < stock.amounts().size(); i++) {
                place(cells, id(Amount.values()[i]), stock.amounts().get(i));
            }
            place(cells, TAKE, stock.take());
            place(cells, ADD, stock.add());
        }
        if (places.feature() != null && desk.feature() != null) {
            place(cells, StockDesk.FEATURE, places.feature().box());
        }
        if (desk.remove()) {
            place(cells, StockDesk.REMOVE, places.remove());
        }
        if (desk.back()) {
            place(cells, StockDesk.BACK, places.back());
        }
        if (places.buyer() != null) {
            place(cells, StockDesk.ITEM, places.buyer().picture());
        } else if (stock != null) {
            place(cells, StockDesk.ITEM, stock.shop().icon());
        }
        for (int i = 0; stock != null && stock.slotSize() > 0 && i < Stock.OWN_SLOTS; i++) {
            place(cells, Pockets.FIRST + i, stock.ownSlot(i));
        }
        return new MenuLayout(cells, places.page(), places.pages(), places.pager());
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

    // The inventory is a picture here: 36 stops of the arrow keys that do nothing would only be in the way.
    @Override
    public boolean focusable(int id) {
        return id < Pockets.FIRST || id >= FIRST_VIRTUAL;
    }

    @Override
    public int press(int id, int button, boolean shift) {
        if (desk == null || shift) {
            return NONE;
        }
        for (Amount choice : Amount.values()) {
            if (id == id(choice)) {
                amount = choice;
                return NONE;
            }
        }
        boolean ready = !desk.processing();
        return switch (id) {
            case TAKE -> ask(desk, Way.TAKE);
            case ADD -> ask(desk, Way.ADD);
            case StockDesk.BUNDLE -> ready && desk.canBundle() ? id : NONE;
            case StockDesk.PRICE -> ready && desk.canPrice() ? id : NONE;
            case StockDesk.FEATURE -> ready && desk.feature() != null ? desk.feature().slot() : NONE;
            case StockDesk.REMOVE -> ready && desk.remove() ? id : NONE;
            case StockDesk.BACK -> desk.back() ? id : NONE;
            default -> NONE;
        };
    }

    /** For a menu that comes back from the question for a typed amount. */
    void restoreTypedAmount() {
        amount = Amount.TYPED;
    }

    // The menu resets its view on every change of the stock, which must not take back the chosen amount.
    @Override
    public void reset() {
    }

    @Override
    @Nullable
    public OfferTooltip.Card offerCard(int id, IntFunction<ItemStack> stacks) {
        return id != StockDesk.ITEM || desk == null ? null
                : OfferTooltip.sale(id, desk.item().name(), desk.item().terms(), "", "", "");
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (desk == null) {
            return List.of();
        }
        for (Amount choice : Amount.values()) {
            if (id == id(choice)) {
                return choice(desk, choice, pockets.held(desk, stacks));
            }
        }
        ShopFacts item = desk.item();
        String gets = items(item.terms().bundleSize());
        return switch (id) {
            case TAKE -> move(desk, Way.TAKE, stacks);
            case ADD -> move(desk, Way.ADD, stacks);
            case StockDesk.BUNDLE -> lines("A buyer gets " + gets, desk.canBundle() ? "Press to change it" : "");
            case StockDesk.PRICE -> lines("A buyer pays " + item.terms().price(), desk.canPrice() ? "Press to change it" : "");
            case StockDesk.FEATURE -> desk.feature() == null ? List.of() : feature(desk.feature());
            case StockDesk.ITEM -> lines(item.name(), gets + " for " + item.terms().price(), stock(item).getFirst(), left(item).getFirst(),
                    item.sold().isEmpty() ? "" : item.sold() + " sold");
            default -> List.of();
        };
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (desk != null && amount != null) {
            new Painter(g, UiFonts.select(font), stacks, pointed, desk, amount).draw();
        }
    }

    /** The same places with only the item and the button to take it out as the stock. */
    private static ManageLayout single(ManageLayout from) {
        return new ManageLayout(from.page(), from.pages(), from.title(), from.buyer(), from.deal(), from.feature(),
                from.stock() == null ? null : single(from.stock()), from.back(), from.remove(), from.pager());
    }

    private static Stock single(Stock from) {
        Rect panel = from.panel();
        boolean large = panel.height() >= LARGE_SINGLE;
        int width = Math.min(panel.width() - 2 * Ui.NORMAL, SINGLE_WIDTH);
        int size = large ? 2 * ICON : ICON;
        int height = size + Ui.NORMAL + GLYPH;
        int x = panel.x() + (panel.width() - width) / 2;
        int y = panel.y() + (panel.height() - height) / 2;
        int high = (large ? Ui.Button.NORMAL : Ui.Button.SMALL).height;
        Rect take = new Rect(x + width - SINGLE_ACTION, y + (size - high) / 2, SINGLE_ACTION, high);
        int left = x + size + Ui.NORMAL;
        int words = take.x() - Ui.NORMAL - left;
        int top = y + (size - GLYPH - Ui.LINE) / 2;
        Side shop = new Side(new Rect(x, y, size, size), new Rect(left, top, words, GLYPH), new Rect(left, top + Ui.LINE, words, GLYPH), NOWHERE);
        return new Stock(panel, 0, from.title(), shop, new Side(NOWHERE, NOWHERE, NOWHERE, NOWHERE), NOWHERE, List.of(), take, NOWHERE,
                NOWHERE, NOWHERE, NOWHERE, NOWHERE, new Rect(x, y + size + Ui.NORMAL, width, GLYPH));
    }

    private static int id(Amount amount) {
        return FIRST_VIRTUAL + amount.ordinal();
    }

    private static void place(List<Cell> cells, int id, Rect box) {
        if (OfferArt.shown(box)) {
            cells.add(new Cell(id, box.x(), box.y(), box.width(), box.height()));
        }
    }

    // The box stays without its slot, but then there is nothing to press or to read.
    private static void offered(List<Cell> cells, List<MenuEntry> entries, int slot, Rect box) {
        if (entries.stream().anyMatch(entry -> entry.slot() == slot)) {
            place(cells, slot, box);
        }
    }

    private int ask(StockDesk desk, Way way) {
        int slot = desk.slot(way, amount);
        // A typed amount goes through the server's own question, which closes this screen.
        if (slot != NONE && amount != Amount.TYPED) {
            int from = way == Way.TAKE ? lastFilled(desk.item().stock()) : firstHeld;
            asked = new Asked(way, desk.item().name(), desk.item().stock(), desk.count(way, amount), from, clock.getAsLong());
        }
        return slot;
    }

    // An item only slides when the server really moved it, never on the click itself.
    private void receive(ShopFacts item) {
        if (asked == null) {
            return;
        }
        long now = clock.getAsLong();
        long moved = asked.way() == Way.TAKE ? asked.stock() - item.stock() : item.stock() - asked.stock();
        if (now - asked.at() > ANSWER_MILLIS || !item.name().equals(asked.item())) {
            asked = null;
        } else if (moved != 0) {
            slide = moved == asked.count() && animated.getAsBoolean() ? new Slide(asked.way(), asked.from(), now) : null;
            asked = null;
        }
    }

    // Kept, because making new stacks for every frame is a waste.
    private Shelf shelf(ItemStack item, long stock) {
        if (shelf == null || shelf.item() != item || shelf.stock() != stock) {
            shelf = Shelf.of(item, stock);
        }
        return shelf;
    }

    private int lastFilled(long stock) {
        return shelf == null ? 0 : Math.clamp(shelf(shelf.item(), stock).stacks() - 1, 0, Stock.SHOP_SLOTS - 1);
    }

    private static List<String> lines(String... lines) {
        return List.of(lines).stream().filter(line -> !line.isEmpty()).toList();
    }

    private static String items(long count) {
        return count + (count == 1 ? " item" : " items");
    }

    private static String purchases(long count) {
        return count + (count == 1 ? " purchase" : " purchases");
    }

    private static String label(Amount amount) {
        return switch (amount) {
            case ONE -> "1";
            case SIXTEEN -> "16";
            case SIXTY_FOUR -> "64";
            case ALL -> "All";
            case TYPED -> "Type...";
        };
    }

    private List<String> choice(StockDesk desk, Amount choice, long held) {
        String name = switch (choice) {
            case ALL -> "Everything at once";
            case TYPED -> "Type an amount yourself";
            case ONE, SIXTEEN, SIXTY_FOUR -> items(Long.parseLong(label(choice))) + " at once";
        };
        String take = desk.reason(Way.TAKE, choice, held);
        String add = desk.reason(Way.ADD, choice, held);
        return lines(name, choice == amount ? "Chosen" : "", take.isEmpty() ? "" : "Take out: " + take, add.isEmpty() ? "" : "Add: " + add);
    }

    private List<String> move(StockDesk desk, Way way, IntFunction<ItemStack> stacks) {
        long count = desk.count(way, amount);
        String what = amount == Amount.TYPED ? ": type how many" : count > 0 ? " " + items(count) : "";
        String reason = desk.reason(way, amount, pockets.held(desk, stacks));
        return way == Way.TAKE
                ? lines("Take out" + what, reason.isEmpty() ? "Goes to your inbox" : reason)
                : lines("Add" + what, reason.isEmpty() ? "From your inventory to your shop" : reason);
    }

    private static List<String> feature(StockDesk.Feature feature) {
        return feature.active() ? lines(feature.title() + " until " + feature.until()) : lines(feature.title(), feature.price());
    }

    /** What is in the shop, longest first. The number of purchases is what the player needs to know. */
    private static List<String> stock(ShopFacts item) {
        if (item.stock() < 0) {
            return List.of("Unlimited");
        }
        String items = items(item.stock());
        if (item.stock() == 0) {
            return List.of("Empty");
        }
        if (item.purchases() == 0) {
            return List.of(items + ", a purchase needs " + item.terms().bundleSize(), items + ", too few", items);
        }
        String bought = items + " = " + purchases(item.purchases());
        return item.rest() == 0 ? List.of(bought, items) : List.of(bought + ", " + item.rest() + " left over", bought, items);
    }

    private static List<String> left(ShopFacts item) {
        if (item.purchases() < 0) {
            return List.of("Buyers can always buy this");
        }
        if (item.purchases() == 0) {
            long missing = item.terms().bundleSize() - item.stock();
            return List.of("Add " + missing + " to sell again", "Add " + missing + " more");
        }
        String times = item.purchases() == 1 ? "1 more time" : item.purchases() + " more times";
        return List.of("Buyers can buy " + times, purchases(item.purchases()) + " left", purchases(item.purchases()));
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final OfferArt art;
        private final IntFunction<ItemStack> stacks;
        private final int pointed;
        private final StockDesk desk;
        private final Amount amount;
        private final ShopFacts item;
        private final ItemStack icon;
        private final Shelf shelf;
        private final long held;
        @Nullable
        private Rect envelope;

        Painter(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed, StockDesk desk, Amount amount) {
            this.g = g;
            this.font = font;
            art = new OfferArt(g, font);
            this.stacks = stacks;
            this.pointed = pointed;
            this.desk = desk;
            this.amount = amount;
            item = desk.item();
            icon = pockets.item(stacks);
            held = pockets.held(desk, stacks);
            shelf = shelf(icon, item.stock());
        }

        void draw() {
            title(places.title());
            if (places.buyer() != null) {
                try (Motion.Scope in = Motion.enter(g, places.buyer().panel(), 0)) {
                    buyer(places.buyer());
                }
            }
            if (places.feature() != null && desk.feature() != null) {
                Rect box = places.feature().box();
                boolean hovered = desk.feature().slot() != NONE && !desk.processing() && pointed == StockDesk.FEATURE;
                try (Motion.Scope moving = Motion.card(g, box, 1, hovered)) {
                    feature(places.feature(), desk.feature());
                }
            }
            if (places.deal() != null) {
                try (Motion.Scope in = Motion.enter(g, places.deal().panel(), 2)) {
                    deal(places.deal());
                }
            }
            if (places.stock() != null) {
                try (Motion.Scope in = Motion.enter(g, places.stock().panel(), 3)) {
                    stock(places.stock());
                }
            }
            if (desk.back()) {
                Ui.back(g, font, places.back(), pointed == StockDesk.BACK);
            }
            if (desk.remove()) {
                Ui.button(g, font, places.remove(), Icon.BIN, List.of("Remove listing", "Remove"), desk.processing() ? Look.OFF : Look.DANGER,
                        pointed == StockDesk.REMOVE);
            }
            if (places.stock() != null && slide != null) {
                slide(places.stock(), slide);
            }
        }

        private void title(Rect line) {
            String busy = desk.processing() ? "Saving..." : "";
            Ui.text(g, font, busy, line, Type.BODY, Align.RIGHT, UiPalette.MUTED);
            Type size = line.height() >= Type.TITLE.height() ? Type.TITLE : line.height() >= Type.HEADING.height() ? Type.HEADING : Type.BODY;
            Rect room = new Rect(line.x(), line.y(), line.width() - font.width(busy) - Ui.NORMAL, line.height());
            Ui.text(g, font, "Manage " + item.name(), room, size, Align.LEFT, UiPalette.TEXT);
        }

        private void buyer(Buyer box) {
            boolean soldOut = item.level() == Level.OUT;
            Rect big = box.item();
            ShopArt.panel(g, box.panel(), UiPalette.RAISED, 0);
            art.glow(big, box.panel(), big.width() * 29 / 40, soldOut ? UiPalette.RED : UiPalette.GOLD);
            ShopArt.item(g, font, icon, big.x(), big.y(), big.width() / (float) ICON, soldOut ? OfferArt.DIM : 0, UiPalette.RAISED);
            if (item.terms().bundleSize() > 1) {
                art.times(item.terms().bundleSize(), big, box.count().right());
            }
            // Beside the picture the words start at the left, below it they are in the middle.
            boolean column = OfferArt.shown(box.divider());
            if (OfferArt.shown(box.head())) {
                heading(box.head(), column);
            }
            if (column) {
                art.name(item.name(), box.name());
            } else {
                Ui.text(g, font, item.name(), box.name(), Type.BODY, Align.LEFT, UiPalette.TEXT);
            }
            price(box.price(), column);
            String each = item.terms().perItem();
            if (OfferArt.shown(box.each()) && !each.isEmpty()) {
                String unit = " " + Money.of(item.terms().price()).unit();
                String bare = each.endsWith(unit) ? each.substring(0, each.length() - unit.length()) : each;
                line(Ui.fitting(font, List.of(each + " each", bare + " each"), box.each().width()), box.each(), column, UiPalette.MUTED);
            }
            if (column) {
                fill(box.divider(), UiPalette.BORDER);
            }
            status(box);
        }

        private void heading(Rect head, boolean column) {
            String shown = Ui.fitting(font, List.of("What buyers see", "Buyer's view"), head.width() - Icon.EYE.width() - 5);
            int left = column ? head.x() : head.right() - font.width(shown) - Icon.EYE.width() - 5;
            ShopArt.icon(g, Icon.EYE, left, head.y(), 1, UiPalette.MUTED);
            text(shown, left + Icon.EYE.width() + 5, head.y(), UiPalette.MUTED);
        }

        private void price(Rect box, boolean framed) {
            if (framed) {
                Money price = Money.of(item.terms().price());
                int width = Math.min(box.width(), art.moneyWidth(price, box));
                art.money(new Rect(box.x() + (box.width() - width) / 2, box.y(), width, box.height()), price, UiPalette.GOLD, UiPalette.GOLD);
            } else {
                ShopView.cost(g, font, item.terms().price(), box, Type.BODY, Align.LEFT, UiPalette.GOLD);
            }
        }

        private void status(Buyer box) {
            Rect at = box.status();
            String sold = item.sold().isEmpty() ? "" : item.sold() + " sold";
            boolean counted = Ui.number(g, font, List.of(sold), box.sold(), Type.BODY, Align.RIGHT, UiPalette.MUTED);
            int soldWidth = counted ? font.width(sold) : 0;

            // One left is all there ever was of a single item, so that is no warning.
            Level level = desk.single() && item.level() == Level.LOW ? Level.GOOD : item.level();
            List<String> states = switch (level) {
                case OUT -> List.of("Sold out");
                case LOW -> List.of("Almost sold out", "Last few");
                case GOOD -> List.of("For sale");
            };
            boolean oneLine = box.sold().y() == at.y();
            int right = oneLine ? box.sold().right() - soldWidth - GAP : at.right();
            String state = Ui.fitting(font, states, right - at.x() - DOT_SPACE);
            int left = oneLine ? at.x() : right - DOT_SPACE - font.width(state);
            int color = ShopArt.color(level);
            fill(new Rect(left, at.y() + 2, 5, 5), color);
            text(state, left + DOT_SPACE, at.y(), level == Level.GOOD ? UiPalette.TEXT : color);
        }

        private void feature(ManageLayout.Feature box, StockDesk.Feature feature) {
            boolean hovered = feature.slot() != NONE && !desk.processing() && pointed == StockDesk.FEATURE;
            Rect star = box.star();
            Rect title = box.title();
            Rect price = box.price();
            ShopArt.panel(g, box.box(), UiPalette.HOVER, hovered ? UiPalette.CYAN : 0);
            boolean tall = price.y() > title.y();
            if (feature.active()) {
                int middle = star.x() + star.width() / 2;
                ShopArt.glow(g, middle, star.y() + star.height() / 2, Math.min(middle - box.box().x(), box.box().height() / 2), UiPalette.GOLD);
            }
            ShopArt.icon(g, Icon.STAR, star.x(), star.y(), 1, UiPalette.GOLD);
            if (feature.active() && tall) {
                paragraph(feature.title() + " until", title, UiPalette.TEXT);
                Ui.text(g, font, feature.until(), price, Type.BODY, Align.LEFT, UiPalette.GOLD);
            } else if (feature.active()) {
                String until = feature.title() + " until " + feature.until();
                String shown = Ui.fitting(font, List.of(until, feature.until(), feature.title()), price.right() - title.x());
                text(shown, title.x(), title.y(), UiPalette.TEXT);
            } else {
                Money cost = Money.of(feature.price());
                int width = Math.min(price.width(), art.moneyWidth(cost, price));
                int left = tall ? price.x() : price.right() - width;
                art.money(new Rect(left, price.y(), width, price.height()), cost, 0, UiPalette.GOLD);
                if (tall) {
                    offer(feature.title(), title);
                } else {
                    String shown = Ui.fitting(font, List.of(feature.title(), ON_TOP, "On top"), left - GAP - title.x());
                    text(shown, title.x(), title.y(), UiPalette.TEXT);
                }
            }
        }

        // In two lines the duration stays together, so no word is left alone.
        private void offer(String title, Rect box) {
            String duration = title.startsWith(ON_TOP + " ") ? title.substring(ON_TOP.length() + 1) : "";
            if (font.width(title) <= box.width() || duration.isEmpty() || font.width(duration) > box.width()) {
                paragraph(title, box, UiPalette.TEXT);
                return;
            }
            text(ON_TOP, box.x(), box.y(), UiPalette.TEXT);
            text(duration, box.x(), box.y() + TIGHT_LINE, UiPalette.TEXT);
        }

        private void deal(Deal deal) {
            boolean titled = OfferArt.shown(deal.title());
            boolean gets = desk.canBundle();
            boolean pays = desk.canPrice();
            if (titled) {
                ShopArt.panel(g, deal.panel(), UiPalette.RAISED, 0);
                text("The deal", deal.title().x(), deal.title().y(), UiPalette.TEXT);
                List<String> hints = gets && pays ? List.of("Click a box to change it", "Click to change")
                        : pays ? List.of("Click the price to change it", "Click to change") : List.of();
                right(Ui.fitting(font, hints, deal.hint().width()), deal.hint(), UiPalette.MUTED);
            }
            long size = item.terms().bundleSize();
            Box left = deal.gets();
            int fitting = Math.clamp((left.pile().width() - ICON) / PILE_STEP + 1, 1, PILE);
            ItemStack pile = icon.copyWithCount((int) Math.min(size, fitting));
            line(Ui.fitting(font, List.of("A buyer gets", "Buyer gets"), left.caption().width()), left.caption(), true, UiPalette.MUTED);
            if (desk.single()) {
                picture(left.box());
            } else {
                frame(left, StockDesk.BUNDLE, gets);
                number(left, left.pile().width(), Long.toString(size), "", UiPalette.TEXT, room -> ShopArt.pile(g, font, pile, room));
            }

            Money money = Money.of(item.terms().price());
            Box right = deal.pays();
            line(Ui.fitting(font, List.of("and pays"), right.caption().width()), right.caption(), true, UiPalette.MUTED);
            frame(right, StockDesk.PRICE, pays);
            number(right, Math.min(COINS, right.pile().width()), money.amount(), money.unit(), UiPalette.GOLD, room -> ShopArt.coins(g, room));

            Rect arrow = deal.arrow();
            int scale = arrow.width() >= 2 * Icon.RIGHT.width() - 2 ? 2 : 1;
            ShopArt.icon(g, Icon.RIGHT, arrow.x() + (arrow.width() - Icon.RIGHT.width() * scale) / 2,
                    arrow.y() + (arrow.height() - Icon.RIGHT.height() * scale) / 2, scale, UiPalette.MUTED);
        }

        private void picture(Rect box) {
            int scale = Math.clamp(box.height() / ICON, 1, 3);
            int size = ICON * scale;
            ShopArt.item(g, font, icon, box.x() + (box.width() - size) / 2, box.y() + (box.height() - size) / 2, scale, 0, UiPalette.RAISED);
        }

        private void frame(Box box, int slot, boolean offered) {
            boolean hovered = offered && !desk.processing() && pointed == slot;
            Ui.card(g, box.box(), State.FIELD, hovered);
            if (offered) {
                ShopArt.icon(g, Icon.PEN, box.pen().x(), box.pen().y(), 1, hovered ? UiPalette.CYAN : UiPalette.MUTED);
            }
        }

        // First the size gets smaller, then the unit makes way, and then the picture makes way for the number.
        private void number(Box box, int pictureWidth, String value, String unit, int color, Consumer<Rect> picture) {
            Rect pile = box.pile();
            int right = box.value().right();
            int start = pile.x() + pictureWidth + box.value().x() - pile.right();
            int after = unit.isEmpty() ? 0 : font.width(unit) + UNIT_GAP;
            float tallest = Math.clamp(box.value().height() / GLYPH, 1, 3);
            float[] sizes = {tallest, Math.min(tallest, 2), 1};
            float scale = ShopArt.scaleFor(font, value, right - start - after, sizes);
            if (scale == 0) {
                scale = ShopArt.scaleFor(font, value, right - start, sizes);
                after = scale > 0 ? 0 : after;
            }
            if (scale > 0) {
                picture.accept(new Rect(pile.x(), pile.y(), pictureWidth, pile.height()));
            } else {
                start = pile.x();
                after = font.width(value) <= right - start - after ? after : 0;
                scale = ShopArt.scaleFor(font, value, right - start - after, sizes);
            }
            if (scale == 0) {
                return;
            }
            int width = Math.round(font.width(value) * scale);
            if (unit.isEmpty()) {
                int wanted = box.box().width() >= WIDE_BOX ? start + GAP : start + (right - start) * 3 / 5 - width / 2;
                start = Math.max(start, Math.min(right - width, wanted));
            }
            int top = box.box().y() + (box.box().height() - Math.round(CAPITAL * scale)) / 2;
            ShopArt.text(g, font, value, start, top, scale, color);
            if (after > 0) {
                text(unit, start + width + UNIT_GAP, top + Math.round(CAPITAL * scale) - CAPITAL, color);
            }
        }

        private void stock(Stock box) {
            ShopArt.panel(g, box.panel(), UiPalette.RAISED, 0);
            if (OfferArt.shown(box.title())) {
                text("Stock", box.title().x(), box.title().y(), UiPalette.TEXT);
            }
            if (desk.single()) {
                side(box.shop(), icon, item.stock() == 0, "In your shop", List.of(items(item.stock())), UiPalette.MUTED);
                action(box.take(), TAKE, Way.TAKE, "Take out", Icon.RIGHT);
                letter(box.letter());
                return;
            }
            boolean slots = box.slotSize() > 0;
            int level = ShopArt.color(item.level());
            side(box.shop(), slots ? barrel : icon, item.stock() == 0, "In your shop", ManageListingView.stock(item), level);
            long mine = held >= 0 ? held : desk.count(Way.ADD, Amount.ALL);
            side(box.own(), slots ? bundle : icon, mine == 0, "With you", mine < 0 ? List.of() : List.of(mine == 0 ? "None left" : items(mine)),
                    UiPalette.MUTED);
            firstHeld = NONE;
            if (slots) {
                shelves(box);
                inventory(box);
            }
            if (OfferArt.shown(box.pieces())) {
                long purchases = item.purchases() < 0 ? MAX_PIECES : item.purchases();
                ShopArt.pieces(g, box.pieces(), (int) Math.min(purchases, MAX_PIECES), Math.clamp(purchases, MIN_PIECES, MAX_PIECES), level);
            }
            if (OfferArt.shown(box.left())) {
                text(Ui.fitting(font, left(item), box.left().width()), box.left().x(), box.left().y(),
                        item.purchases() == 0 ? level : UiPalette.MUTED);
            }
            controls(box);
        }

        private void side(Side side, ItemStack picture, boolean empty, String title, List<String> counts, int color) {
            Rect at = side.icon();
            // A container is never empty itself; only the listed item fades.
            float shade = empty && picture == icon ? OfferArt.DIM : 0;
            ShopArt.item(g, font, picture, at.x(), at.y(), at.width() / (float) ICON, shade, UiPalette.RAISED);
            text(Ui.fitting(font, List.of(title), side.title().width()), side.title().x(), side.title().y(), UiPalette.TEXT);
            if (!counts.isEmpty()) {
                Ui.number(g, font, counts, side.count(), Type.BODY, Align.LEFT, color);
            }
        }

        private void shelves(Stock box) {
            long more = shelf.stacks() - Stock.SHOP_SLOTS;
            for (int i = 0; i < Stock.SHOP_SLOTS; i++) {
                boolean last = more > 0 && i == Stock.SHOP_SLOTS - 1;
                ShopArt.slot(g, font, box.shopSlot(i), last ? icon : shelf.at(i), last);
            }
            if (more > 0) {
                Rect slot = box.shopSlot(Stock.SHOP_SLOTS - 1);
                String shown = Ui.fitting(font, List.of("+" + (more + 1), "+"), slot.width() - 2);
                art.above(() -> Ui.text(g, font, shown, slot, Type.BODY, Align.CENTER, UiPalette.TEXT));
            }
        }

        private void inventory(Stock box) {
            for (int i = 0; i < Stock.OWN_SLOTS; i++) {
                ItemStack stack = stacks.apply(Pockets.FIRST + i);
                boolean listed = pockets.listed(stack, stacks);
                if (listed && firstHeld == NONE) {
                    firstHeld = i;
                }
                ShopArt.slot(g, font, box.ownSlot(i), stack, held >= 0 && !listed && !stack.isEmpty());
            }
        }

        private void controls(Stock box) {
            if (OfferArt.shown(box.amountLabel())) {
                line("Amount", box.amountLabel(), true, UiPalette.MUTED);
            }
            for (Amount choice : Amount.values()) {
                chip(box.amounts().get(choice.ordinal()), choice);
            }
            action(box.take(), TAKE, Way.TAKE, "Take out", Icon.RIGHT);
            action(box.add(), ADD, Way.ADD, "Add", Icon.LEFT);
            if (!desk.processing()) {
                reason(box.takeReason(), Way.TAKE);
                reason(box.addReason(), Way.ADD);
            }
            if (OfferArt.shown(box.letter())) {
                letter(box.slotSize() == ManageLayout.LARGE_SLOT ? balanced(box) : box.letter());
            }
        }

        // In one place for every amount, so it also leaves room for a reason of two lines that is not there now.
        private Rect balanced(Stock box) {
            int above = Math.max(box.takeReason().bottom(), box.add().bottom()) + GAP;
            int middle = (box.left().bottom() + box.panel().bottom() - GLYPH) / 2;
            return new Rect(box.letter().x(), Math.max(above, middle), box.letter().width(), box.letter().height());
        }

        // Without room for the sentence, the arrow of the button says what the envelope is about.
        private void letter(Rect box) {
            int space = Icon.MAIL.width() + 5;
            String sentence = Ui.fitting(font, List.of("What you take out goes to your inbox", "Taken out goes to your inbox"),
                    box.width() - space);
            int left = box.x();
            if (sentence.isEmpty()) {
                ShopArt.icon(g, Icon.RIGHT, left, box.y(), 1, UiPalette.MUTED);
                left += Icon.RIGHT.width() + GAP;
                sentence = Ui.fitting(font, List.of("Goes to your inbox", "To your inbox"), box.right() - left - space);
            }
            ShopArt.icon(g, Icon.MAIL, left, box.y(), 1, UiPalette.MUTED);
            envelope = new Rect(left, box.y(), Icon.MAIL.width(), Icon.MAIL.height());
            text(sentence, left + space, box.y(), UiPalette.MUTED);
        }

        private void chip(Rect box, Amount choice) {
            boolean useful = desk.processing() || desk.slot(Way.TAKE, choice) != NONE || desk.slot(Way.ADD, choice) != NONE;
            Look look = choice == amount ? Look.OUTLINED : useful ? Look.QUIET : Look.OFF;
            Ui.button(g, font, box, null, List.of(label(choice), "Type"), look, pointed == id(choice));
        }

        private void action(Rect box, int id, Way way, String label, Icon arrow) {
            boolean open = desk.slot(way, amount) != NONE;
            Ui.button(g, font, box, arrow, List.of(amount == Amount.TYPED ? label + "..." : label),
                    open ? Look.QUIET : Look.OFF, open && pointed == id);
        }

        private void reason(Rect box, Way way) {
            String reason = desk.reason(way, amount, held);
            if (OfferArt.shown(box) && !reason.isEmpty()) {
                Icon arrow = way == Way.TAKE ? Icon.RIGHT : Icon.LEFT;
                ShopArt.icon(g, arrow, box.x(), box.y(), 1, UiPalette.DISABLED);
                int indent = Icon.LEFT.width() + GAP;
                boolean tooLong = reason.equals(OLD_REFUSAL) && Ui.wrap(font, reason, box.width() - indent, 3).size() > 2;
                List<String> lines = Ui.wrap(font, tooLong ? SHORT_REFUSAL : reason, box.width() - indent,
                        box.height() >= ManageLayout.TWO_LINES ? 2 : 1);
                for (int i = 0; i < lines.size(); i++) {
                    text(lines.get(i), box.x() + indent, box.y() + i * TIGHT_LINE, UiPalette.MUTED);
                }
            }
        }

        private void slide(Stock box, Slide moving) {
            float progress = (clock.getAsLong() - moving.at()) / (float) SLIDE_MILLIS;
            if (progress >= 1 || !animated.getAsBoolean()) {
                slide = null;
                return;
            }
            boolean slots = box.slotSize() > 0;
            Rect shop = slots ? box.shopSlot(moving.way() == Way.TAKE ? moving.from() : lastFilled(item.stock())) : box.shop().icon();
            Rect own = slots && moving.from() != NONE ? box.ownSlot(Math.min(moving.from(), Stock.OWN_SLOTS - 1)) : box.own().icon();
            Rect from = moving.way() == Way.TAKE ? shop : own;
            Rect to = moving.way() == Way.TAKE ? envelope == null ? box.take() : envelope : shop;
            float eased = ChatPreview.ease(progress);
            int size = box.slotSize() == ManageLayout.SMALL_SLOT ? 12 : ICON;
            int x = Math.round(Mth.lerp(eased, middleX(from), middleX(to)) - size / 2F);
            int y = Math.round(Mth.lerp(eased, middleY(from), middleY(to)) - size / 2F);
            g.pose().pushPose();
            g.pose().translate(0, 0, SLIDE_Z);
            ShopArt.item(g, font, icon, x, y, size / (float) ICON, 0, 0);
            g.pose().popPose();
        }

        private float middleX(Rect box) {
            return box.x() + box.width() / 2F;
        }

        private float middleY(Rect box) {
            return box.y() + box.height() / 2F;
        }

        private void fill(Rect box, int color) {
            g.fill(box.x(), box.y(), box.right(), box.bottom(), color);
        }

        private int text(String value, int left, int top, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, left, top, 1, color);
            }
            return font.width(value);
        }

        private void right(String value, Rect box, int color) {
            text(value, box.right() - font.width(value), box.y(), color);
        }

        private void line(String value, Rect box, boolean centered, int color) {
            text(value, centered ? box.x() + (box.width() - font.width(value)) / 2 : box.x(), box.y(), color);
        }

        private void paragraph(String value, Rect box, int color) {
            List<String> lines = Ui.wrap(font, value, box.width(), box.height() >= ManageLayout.TWO_LINES ? 2 : 1);
            int top = box.y() + (box.height() - (lines.size() - 1) * TIGHT_LINE - GLYPH) / 2;
            for (String line : lines) {
                text(line, box.x(), top, color);
                top += TIGHT_LINE;
            }
        }
    }
}
