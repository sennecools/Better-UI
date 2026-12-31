package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.OfferArt.Band;
import com.senne.betterui.OfferArt.Card;
import com.senne.betterui.OfferArt.Page;
import com.senne.betterui.OfferArt.Words;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Level;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.State;
import com.senne.betterui.Ui.Type;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** One listing: what it is and who sells it, beside a card with the real items and the total for every amount. */
final class ListingView implements MenuView {
    static final String TITLE = "Listing";
    static final int BUY_TAB = FIRST_VIRTUAL;
    static final int SELL_TAB = FIRST_VIRTUAL + 1;

    private static final int NONE = -1;
    private static final int ITEM = 4;
    private static final int TYPED_BUY = 13;
    private static final int FIRST_SELL = 18;
    private static final int SELL_ALL = 22;
    private static final int TYPED_SELL = 23;
    private static final String CONFIRM_SALE = "Confirm sale";
    private static final int MENU_IDS = 100;
    private static final int BACK = 27;
    private static final int VISIT = 30;
    private static final int FAVORITE = 31;

    private static final Rect NOWHERE = OfferArt.NOWHERE;
    private static final int TALL = OfferArt.TALL;
    private static final int MEDIUM = OfferArt.MEDIUM;
    private static final int TIGHT_LINE = OfferArt.TIGHT_LINE;
    private static final int GLYPH = OfferArt.GLYPH;
    private static final int ICON = OfferArt.ICON;
    private static final int LINK = 88;
    private static final int PICTURES = 4;
    private static final int MIN_PIECES = 5;
    private static final int MAX_PIECES = 10;
    private static final int ONLY_CARD = 240;
    private static final float[] PICTURE_SCALES = {3, 2.5F, 2, 1.5F, 1};
    private static final Pattern SHOP = Pattern.compile("(.*) \\((.*)\\)");

    /** One amount to buy or sell, 0 when the server names none. Servers up to 2.1.0 leave out "items" and most reasons. */
    record Option(int slot, String name, String verb, long amount, @Nullable Money total, String note, List<String> reasons) {
        private static final String UNAVAILABLE = "Unavailable: ";
        private static final Pattern AMOUNT = Pattern.compile("(Buy|Sell|Cannot sell|Not enough stock for) (\\d{1,18})(?: items?)?");

        static Option of(MenuEntry entry, ShopTerms terms) {
            String total = "";
            String note = "";
            String reason = "";
            for (String line : entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList()) {
                if (line.startsWith("Total: ") || line.startsWith("You get: ")) {
                    total = line.substring(line.indexOf(": ") + 2);
                } else if (line.startsWith(UNAVAILABLE)) {
                    reason = sentence(line.substring(UNAVAILABLE.length()));
                } else if (note.isEmpty()) {
                    note = line;
                }
            }
            String name = MenuPainter.clean(entry.name());
            Matcher amount = AMOUNT.matcher(name);
            long count = amount.matches() ? Long.parseLong(amount.group(2)) : 0;
            List<String> reasons = !reason.isEmpty() ? shorter(reason)
                    : name.startsWith("Not enough stock for ") ? shorter(stockReason(terms.stock()))
                    : name.startsWith("Cannot sell ") ? List.of("You have too few, or the shop cannot pay", "Not possible now", "Not now")
                    : List.of();
            return new Option(entry.slot(), name, entry.slot() >= FIRST_SELL ? "Sell" : "Buy", count,
                    total.isEmpty() ? null : Money.of(sentence(total)), note, reasons);
        }

        boolean available() {
            return reasons.isEmpty();
        }

        boolean selling() {
            return slot >= FIRST_SELL;
        }

        boolean typed() {
            return slot == TYPED_BUY || slot == TYPED_SELL;
        }

        /** The owner finds the way to the listing's own menu where others type an amount. */
        boolean manages() {
            return slot == TYPED_BUY && !name.startsWith("Buy ");
        }

        private static String stockReason(String stock) {
            return stock.isEmpty() ? "Not enough in stock" : stock.equals("0") ? "None in stock" : "Only " + stock + " in stock";
        }

        // The tooltip of the item always has the whole reason.
        private static List<String> shorter(String reason) {
            String less = reason.endsWith(" in stock") ? "Too few left"
                    : reason.startsWith("You need ") ? "Not enough money"
                    : reason.startsWith("You have ") ? "You have too few"
                    : reason.startsWith("The buyback budget ") ? "Shop budget too low"
                    : reason.startsWith("The shop ") ? "No room in shop"
                    : reason.startsWith("At most ") ? "Too many at once" : "";
            return less.isEmpty() ? List.of(reason, "Not possible now") : List.of(reason, less);
        }

        private static String sentence(String value) {
            return value.isEmpty() ? value : value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
        }
    }

    /** The panel with the item, its price, its stock and its shop, from top to bottom. */
    private record Side(Rect panel, Rect icon, Rect name, Rect price, Rect each, Rect bar, Rect stock, Rect divider, Rect barrel, Rect shop,
            Rect owner, Rect buttons) {
        static Side of(Rect panel, boolean links) {
            boolean tall = panel.height() >= TALL;
            boolean medium = panel.height() >= MEDIUM;
            int pad = tall ? 14 : medium ? 8 : 5;
            int x = panel.x() + pad;
            int width = panel.width() - 2 * pad;
            int y = panel.bottom() - (tall ? Ui.LINE : medium ? 7 : Ui.SMALL);
            Rect buttons = NOWHERE;
            if (links) {
                int high = medium ? Ui.Button.NORMAL.height : Ui.Button.SMALL.height;
                buttons = new Rect(x, y - high, width, high);
                y = buttons.y() - (tall ? 15 : medium ? 6 : 3);
            }
            int block = tall ? 24 : 18;
            int size = tall ? 24 : ICON;
            Rect barrel = new Rect(x, y - block + (block - size) / 2, size, size);
            int words = barrel.right() + (tall ? Ui.NORMAL : Ui.SMALL);
            Rect shop = new Rect(words, y - block + (tall ? 2 : 0), x + width - words, GLYPH);
            Rect owner = new Rect(words, shop.y() + (tall ? 12 : Ui.LINE), shop.width(), GLYPH);
            Rect divider = new Rect(x, y - block - (tall ? 9 : medium ? 6 : 3), width, 1);
            Rect stock = new Rect(x, divider.y() - (tall ? Ui.LINE : medium ? 6 : 3) - GLYPH, width, GLYPH);
            int thick = tall ? 6 : medium ? 5 : 4;
            Rect bar = new Rect(x, stock.y() - (tall ? 6 : medium ? 4 : 2) - thick, width, thick);
            Rect each = new Rect(x, bar.y() - (tall ? 12 : medium ? 6 : 3) - GLYPH, width, GLYPH);
            int plate = tall ? 24 : medium ? 18 : 14;
            Rect price = new Rect(x, each.y() - (tall ? 6 : medium ? 4 : 2) - plate, width, plate);
            int lines = tall ? ICON + 2 : medium ? 2 * TIGHT_LINE - 1 : GLYPH;
            Rect name = new Rect(x, price.y() - (tall ? 7 : medium ? 4 : 2) - lines, width, lines);
            int top = panel.y() + (tall ? Ui.NORMAL : medium ? 4 : 2);
            int room = name.y() - (tall ? Ui.NORMAL : 2) - top;
            int scale = Math.clamp(Math.min(room, width) / ICON, 1, 6);
            Rect icon = new Rect(panel.x() + (panel.width() - scale * ICON) / 2, top + Math.max(0, room - scale * ICON) / 2,
                    scale * ICON, scale * ICON);
            return new Side(panel, icon, name, price, each, bar, stock, divider, barrel, shop, owner, buttons);
        }
    }

    /** A button for another menu. */
    private record Link(int slot, Rect box, List<String> labels, @Nullable Icon icon) {
    }

    /** The words for the price and the shop, read once per change of the menu. */
    private record Offer(Money price, String each, @Nullable Money buyback, String shop, String owner) {
        private static final String PER_ITEM = " per item";

        static Offer of(ShopTerms terms) {
            String shop = terms.fact("Shop: ");
            Matcher owned = SHOP.matcher(shop);
            boolean named = owned.matches();
            Money price = Money.of(terms.price());
            String each = terms.perItem().isEmpty() ? "each" : terms.perItem() + " each";
            String buys = terms.fact("Buys at: ");
            Money buyback = buys.isEmpty() ? null : Money.of(buys.endsWith(PER_ITEM) ? buys.substring(0, buys.length() - PER_ITEM.length()) : buys);
            return new Offer(price, each, buyback, named ? owned.group(1) : shop, named ? "by " + owned.group(2) : "");
        }
    }

    /** Which offer this is, whatever its price and stock are now. */
    private record Subject(String name, List<String> lore, String shop) {
        static Subject of(ShopFacts facts) {
            return new Subject(facts.name(), facts.terms().itemLore(), facts.terms().fact("Shop: "));
        }
    }

    /** A sale that left its listing. Only the menu with the next number can take it over, back at the listing or to confirm it. */
    private record Sale(WeakReference<Object> player, Subject subject, int nextMenu, boolean mayReturn) {
    }

    // At most one, and every menu that opens takes it away.
    @Nullable
    private static Sale sale;

    private final Supplier<?> player;
    private final ItemStack barrel = new ItemStack(Items.BARREL);
    private int containerId = NONE;
    // The offer that was being sold right before this menu, until the terms here show whether it is the same one.
    @Nullable
    private Subject returning;
    @Nullable
    private Subject subject;
    @Nullable
    private MenuEntry item;
    @Nullable
    private ShopFacts facts;
    @Nullable
    private Offer offer;
    private List<Option> options = List.of();
    private List<MenuEntry> actions = List.of();
    // Kept while the server refreshes the menu, also when the shop buys nothing for a moment.
    private boolean wantsToSell;
    private boolean selling;
    // An item that is sold one at a time has no amounts, only one card to buy it.
    private boolean single;
    private boolean onlyCard;
    // The amounts of the chosen side, and what else that side offers: a typed amount or the way to the owner's own menu.
    private List<Option> amounts = List.of();
    @Nullable
    private Option other;
    private Page page = Page.of(NOWHERE);
    private List<Card> cards = List.of();
    private List<Link> links = List.of();
    @Nullable
    private Band typed;
    @Nullable
    private Rect manage;
    @Nullable
    private Side side;
    private Rect heading = NOWHERE;
    private Rect buyTab = NOWHERE;
    private Rect sellTab = NOWHERE;
    private Rect promise = NOWHERE;

    ListingView() {
        this(() -> Minecraft.getInstance().player);
    }

    ListingView(Supplier<?> player) {
        this.player = player;
    }

    /** Every new menu reports itself here, also one that is not a listing. */
    void opened(int containerId, String title) {
        this.containerId = containerId;
        returning = null;
        Sale last = sale;
        sale = null;
        Object seller = last == null ? null : last.player().get();
        if (seller == null || seller != player.get() || last.nextMenu() != containerId) {
            return;
        }
        if (title.equals(CONFIRM_SALE)) {
            sale = new Sale(last.player(), last.subject(), menuAfter(containerId, 1), true);
        } else if (title.equals(TITLE) && last.mayReturn()) {
            returning = last.subject();
        }
    }

    /** Whether slot 4 holds terms this view can show; "No longer available" keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        MenuEntry item = item(entries);
        return item != null && ShopTerms.of(item.lore()) != null;
    }

    @Nullable
    private static MenuEntry item(List<MenuEntry> entries) {
        return entries.stream().filter(entry -> entry.slot() == ITEM).findFirst().orElse(null);
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        read(entries);
        List<Cell> cells = new ArrayList<>();
        if (facts != null) {
            place(area);
            // Without a selection the arrow keys start at the first cell, which should be an amount.
            for (int i = 0; i < cards.size(); i++) {
                add(cells, amounts.get(i).slot(), cards.get(i).box());
            }
            if (other != null) {
                add(cells, other.slot(), manage != null ? manage : typed.button());
            }
            add(cells, BUY_TAB, buyTab);
            add(cells, SELL_TAB, sellTab);
            add(cells, ITEM, side == null ? this.page.strip() : side.icon());
            links.forEach(link -> add(cells, link.slot(), link.box()));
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
        if (shift) {
            return NONE;
        }
        if (slot == BUY_TAB || slot == SELL_TAB) {
            wantsToSell = slot == SELL_TAB;
            return NONE;
        }
        boolean open = options.stream().anyMatch(option -> option.slot() == slot && option.available())
                || actions.stream().anyMatch(action -> action.slot() == slot);
        if (open) {
            remember(slot);
        }
        return open ? slot : NONE;
    }

    // The question for a typed amount is a menu too, and cancelling it leads straight back here.
    private void remember(int slot) {
        Object seller = player.get();
        boolean sells = options.stream().anyMatch(option -> option.slot() == slot && option.selling());
        boolean known = seller != null && containerId >= 0 && subject != null && !subject.shop().isEmpty();
        boolean typing = slot == TYPED_SELL;
        sale = sells && known ? new Sale(new WeakReference<>(seller), subject, menuAfter(containerId, typing ? 2 : 1), typing) : null;
    }

    // The server numbers its menus in a row from 1 to 100.
    private static int menuAfter(int containerId, int steps) {
        return (containerId + steps - 1) % MENU_IDS + 1;
    }

    // The menu resets its view on every change, which must not take back the choice between buying and selling.
    @Override
    public void reset() {
    }

    @Override
    @Nullable
    public OfferTooltip.Card offerCard(int id, IntFunction<ItemStack> stacks) {
        ShopView.Offer listed = id == ITEM && item != null ? ShopView.Offer.of(item) : null;
        return listed == null ? null : OfferTooltip.sale(ITEM, listed.name(), listed.terms(), listed.shop(), listed.seller(), "");
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        return switch (id) {
            case BUY_TAB -> tab("Buy from this shop", !selling);
            case SELL_TAB -> tab("Sell to this shop", selling);
            default -> options.stream().filter(option -> option.slot() == id).findFirst().map(ListingView::spoken).orElse(List.of());
        };
    }

    // The card leaves out a total without room, so the narrator always says it.
    private static List<String> spoken(Option option) {
        Money total = option.total();
        return Stream.of(option.name(), total == null ? "" : "Total: " + (total.amount() + " " + total.unit()).strip(),
                option.available() ? "" : option.reasons().getFirst()).filter(line -> !line.isEmpty()).toList();
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (item != null && facts != null && offer != null) {
            new Painter(g, UiFonts.select(font), stacks.apply(ITEM), pointed, facts, offer).draw();
        }
    }

    private static List<String> tab(String label, boolean chosen) {
        return chosen ? List.of(label, "Chosen") : List.of(label);
    }

    private void read(List<MenuEntry> entries) {
        item = item(entries);
        facts = item == null ? null : ShopFacts.of(item);
        offer = facts == null ? null : Offer.of(facts.terms());
        single = facts != null && ShopView.Offer.of(item).single();
        recognize();
        actions = facts == null ? List.of() : entries.stream()
                .filter(entry -> entry.role() == MenuKind.Role.SIDEBAR || entry.role() == MenuKind.Role.CONTROL).toList();
        options = facts == null ? List.of() : entries.stream().filter(entry -> entry.role() == MenuKind.Role.CARD && entry.slot() != ITEM)
                .map(entry -> Option.of(entry, facts.terms())).toList();
        boolean sells = options.stream().anyMatch(Option::selling);
        selling = sells && (wantsToSell || options.stream().allMatch(Option::selling));
    }

    private void recognize() {
        if (facts == null) {
            return;
        }
        Subject shown = Subject.of(facts);
        if (subject != null && !subject.equals(shown)) {
            wantsToSell = false;
        }
        wantsToSell |= shown.equals(returning);
        returning = null;
        subject = shown;
    }

    private void place(Rect area) {
        page = Page.of(area);
        side = page.beside() ? Side.of(page.panel(), actions.stream().anyMatch(ListingView::besideItem)) : null;
        List<Option> shown = options.stream().filter(option -> option.selling() == selling).toList();
        amounts = shown.stream().filter(option -> !option.typed()).toList();
        other = shown.stream().filter(Option::typed).findFirst().orElse(null);
        onlyCard = single && !selling && other == null && amounts.size() == 1;
        Rect room = page.amounts();
        List<Rect> boxes = onlyCard ? List.of(onlyCard(room)) : page.cards(amounts.size());
        cards = IntStream.range(0, boxes.size()).mapToObj(i -> {
            Card card = Card.of(boxes.get(i), amounts.get(i).available(), amounts.get(i).total() != null);
            return onlyCard ? withoutNumber(card) : card;
        }).toList();
        manage = other != null && other.manages() ? new Rect(room.x(), room.y(), room.width(), page.band().bottom() - room.y()) : null;
        typed = other == null || other.manages() ? null : Band.of(page.band(), true);
        placeTitle(page.title(), page.title().height() >= Ui.Button.NORMAL.height ? 44 : 34, shown.isEmpty());
        placeLinks();
    }

    private Rect onlyCard(Rect room) {
        int width = Math.min(ONLY_CARD, room.width());
        return new Rect(room.x() + (room.width() - width) / 2, room.y(), width, page.band().bottom() - room.y());
    }

    // The picture takes the place of the number.
    private static Card withoutNumber(Card card) {
        Rect art = new Rect(card.art().x(), card.art().y(), card.art().width(), card.number().bottom() - card.art().y());
        return new Card(card.box(), art, card.number(), card.unit(), card.price(), card.button(), card.reason());
    }

    private void placeTitle(Rect title, int wide, boolean empty) {
        boolean both = options.stream().anyMatch(Option::selling) && !options.stream().allMatch(Option::selling);
        sellTab = both ? new Rect(title.right() - wide, title.y(), wide, title.height()) : NOWHERE;
        buyTab = both ? new Rect(sellTab.x() - Ui.TIGHT - wide, title.y(), wide, title.height()) : NOWHERE;
        heading = empty ? NOWHERE
                : new Rect(title.x(), title.y(), title.width() - (both ? 2 * wide + Ui.TIGHT + Ui.NORMAL : 0), title.height());
    }

    private static boolean besideItem(MenuEntry action) {
        return besideItem(action.slot());
    }

    private static boolean besideItem(int slot) {
        return slot == VISIT || slot == FAVORITE;
    }

    private void placeLinks() {
        links = new ArrayList<>();
        promise = NOWHERE;
        PageFrame frame = page.frame();
        int gap = frame.size().gap;
        if (side != null) {
            share(actions.stream().filter(ListingView::besideItem).toList(), side.buttons(), Ui.SMALL);
        }
        int left = frame.area().x();
        for (MenuEntry action : actions.stream().filter(entry -> entry.slot() == BACK).toList()) {
            links.add(link(action, frame.back()));
            left = frame.back().right() + gap;
        }
        Rect row = new Rect(left, frame.foot().y(), frame.area().right() - left, frame.foot().height());
        List<MenuEntry> others = actions.stream().filter(action -> action.slot() != BACK && (side == null || !besideItem(action))).toList();
        if (side == null) {
            share(others, row, gap);
            return;
        }
        for (MenuEntry action : others) {
            links.add(link(action, new Rect(left, row.y(), LINK, row.height())));
            left += LINK + gap;
        }
        if (!cards.isEmpty()) {
            promise = new Rect(left, row.y(), row.right() - left, row.height());
        }
    }

    private void share(List<MenuEntry> shown, Rect row, int gap) {
        for (int i = 0; i < shown.size(); i++) {
            int left = i * (row.width() + gap) / shown.size();
            int right = (i + 1) * (row.width() + gap) / shown.size() - gap;
            links.add(link(shown.get(i), new Rect(row.x() + left, row.y(), right - left, row.height())));
        }
    }

    private static Link link(MenuEntry action, Rect box) {
        String name = MenuPainter.clean(action.name());
        boolean favorite = name.startsWith("Remove");
        List<String> labels = action.slot() == VISIT ? List.of("Visit shop", "Visit")
                : action.slot() == FAVORITE ? List.of(favorite ? "Unfavorite" : "Favorite")
                : name.equals("Edit admin listing") ? List.of("Edit listing", "Edit") : MenuLabels.button(name, List.of());
        Icon icon = action.slot() != FAVORITE ? null : favorite ? Icon.HEART : Icon.HEART_OPEN;
        return new Link(action.slot(), box, labels, icon);
    }

    private static void add(List<Cell> cells, int slot, Rect box) {
        if (OfferArt.shown(box)) {
            cells.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private static String items(long amount) {
        return amount + (amount == 1 ? " item" : " items");
    }

    private static String stock(ShopFacts facts) {
        String stock = facts.terms().stock();
        if (facts.stock() < 0) {
            return stock.equals("Unlimited") ? "Unlimited stock" : stock;
        }
        return facts.stock() == 0 ? "Out of stock" : facts.level() == Level.OUT ? "Sold out, " + stock + " left" : stock + " in stock";
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final OfferArt art;
        private final ItemStack stack;
        private final int pointed;
        private final ShopFacts facts;
        private final Offer offer;

        Painter(GuiGraphics g, Font font, ItemStack stack, int pointed, ShopFacts facts, Offer offer) {
            this.g = g;
            this.font = font;
            this.stack = stack;
            this.pointed = pointed;
            this.facts = facts;
            this.offer = offer;
            art = new OfferArt(g, font);
        }

        void draw() {
            if (side == null) {
                strip(page.strip());
            } else {
                try (Motion.Scope moving = Motion.slideIn(g, side.panel())) {
                    panel(side);
                    for (Link link : links) {
                        if (besideItem(link.slot())) {
                            Ui.button(g, font, link.box(), link.icon(), link.labels(), Look.QUIET, pointed == link.slot());
                        }
                    }
                }
            }
            heading();
            // At rest the first amount has the main button; the pointer moves it, so there is never more than one.
            int main = amounts.stream().filter(option -> option.available() && (pointed < 0 || pointed == option.slot()))
                    .mapToInt(Option::slot).findFirst().orElse(NONE);
            for (int i = 0; i < cards.size(); i++) {
                Card card = cards.get(i);
                Option option = amounts.get(i);
                try (Motion.Scope moving = Motion.card(g, card.box(), i, option.available() && option.slot() == pointed)) {
                    art.card(card, words(option), option.slot() == main, option.slot() == pointed,
                            () -> pictures(card.art(), card.box(), option.amount(), option.available()));
                }
            }
            if (manage != null && other != null) {
                try (Motion.Scope moving = Motion.card(g, manage, 0, pointed == other.slot())) {
                    manage(manage, other);
                }
            }
            if (typed != null && other != null) {
                art.band(typed, stack, other.available(), other.available() ? List.of(other.note()) : other.reasons(), pointed == other.slot());
            }
            for (Link link : links) {
                if (link.slot() == BACK) {
                    Ui.back(g, font, link.box(), pointed == BACK);
                } else if (side == null || !besideItem(link.slot())) {
                    Ui.button(g, font, link.box(), link.icon(), link.labels(), Look.QUIET, pointed == link.slot());
                }
            }
            art.promise(selling ? List.of("You confirm before you sell", "You confirm first")
                    : List.of("You confirm before you pay", "You confirm first"), promise);
        }

        private Words words(Option option) {
            if (onlyCard) {
                return new Words("", List.of("Sold one at a time", "Only one"), option.total(), List.of("Buy"), option.reasons());
            }
            long amount = option.amount();
            boolean all = option.slot() == SELL_ALL;
            String unit = amount == 1 ? "item" : "items";
            return new Words(amount > 0 ? Long.toString(amount) : all ? "All" : option.name(),
                    amount <= 0 ? List.of() : all ? List.of(unit + " at most", "at most") : List.of(unit), option.total(),
                    amount > 0 ? List.of(option.verb() + " " + amount, option.verb()) : List.of(option.verb()), option.reasons());
        }

        // One left is all there ever was of a single item, so that is no warning.
        private Level level() {
            return single && facts.level() == Level.LOW ? Level.GOOD : facts.level();
        }

        private void panel(Side at) {
            Rect big = at.icon();
            boolean out = !selling && facts.level() == Level.OUT;
            ShopArt.panel(g, at.panel(), UiPalette.RAISED, 0);
            art.glow(big, at.panel(), big.width() * 4 / 5, out ? UiPalette.RED : UiPalette.CYAN);
            try (Motion.Scope hopped = Motion.hop(g, big)) {
                ShopArt.item(g, font, stack, big.x(), big.y(), big.width() / (float) ICON, out ? OfferArt.DIM : 0, UiPalette.RAISED);
            }
            if (!selling && facts.terms().bundleSize() > 1) {
                art.times(facts.terms().bundleSize(), big, at.panel().right() - Ui.SMALL);
            }
            art.name(facts.name(), at.name());

            Money price = selling ? offer.buyback() : offer.price();
            if (price != null) {
                int wide = Math.min(art.moneyWidth(price, at.price()), at.price().width());
                art.money(new Rect(at.price().x() + (at.price().width() - wide) / 2, at.price().y(), wide, at.price().height()), price,
                        UiPalette.GOLD, UiPalette.GOLD);
                List<String> each = selling ? List.of("for each item you sell", "per item you sell", "per item")
                        : single ? List.of() : List.of(offer.each(), facts.terms().perItem());
                if (!art.named(price, at.price()) && (selling || facts.terms().perItem().isEmpty())) {
                    each = List.of(price.unit() + (selling ? " per item" : single ? "" : " each"), price.unit());
                }
                line(Ui.fitting(font, each, at.each().width()), at.each(), Align.CENTER, UiPalette.MUTED);
            }
            int color = ShopArt.color(level());
            if (!facts.terms().stock().isEmpty()) {
                if (!single) {
                    long left = facts.purchases() < 0 ? MAX_PIECES : facts.purchases();
                    ShopArt.pieces(g, at.bar(), (int) Math.min(left, MAX_PIECES), Math.clamp(left, MIN_PIECES, MAX_PIECES), color);
                }
                line(Ui.fitting(font, List.of(stock(facts), facts.terms().stock()), at.stock().width()), at.stock(), Align.CENTER, color);
            }
            if (!offer.shop().isEmpty()) {
                g.fill(at.divider().x(), at.divider().y(), at.divider().right(), at.divider().bottom(), UiPalette.BORDER);
                ShopArt.item(g, font, barrel, at.barrel().x(), at.barrel().y(), at.barrel().width() / (float) ICON, 0, 0);
                line(offer.shop(), at.shop(), Align.LEFT, UiPalette.TEXT);
                line(offer.owner(), at.owner(), Align.LEFT, UiPalette.MUTED);
            }
        }

        private void strip(Rect strip) {
            ShopArt.panel(g, strip, UiPalette.RAISED, 0);
            boolean out = facts.level() == Level.OUT;
            ShopArt.item(g, font, stack, strip.x() + Ui.SMALL, strip.y() + Ui.SMALL, 1, out ? OfferArt.DIM : 0, UiPalette.RAISED);
            int left = strip.x() + ICON + 2 * Ui.SMALL;
            int room = strip.right() - Ui.SMALL - left;
            Rect top = new Rect(left, strip.y() + 3, room, GLYPH);
            String stock = Ui.fitting(font, List.of(stock(facts), out ? "Sold out" : facts.terms().stock()), room / 2);
            line(facts.name(), new Rect(left, top.y(), room - font.width(stock) - Ui.NORMAL, GLYPH), Align.LEFT, UiPalette.TEXT);
            line(stock, top, Align.RIGHT, ShopArt.color(level()));

            Money price = selling ? offer.buyback() : null;
            String shown = price == null ? facts.terms().price() : (price.amount() + " " + price.unit()).strip();
            String amount = price == null ? items(facts.terms().bundleSize()) + " for " : "You get ";
            String each = price != null ? " per item" : facts.terms().perItem().isEmpty() ? "" : ", " + offer.each();
            Rect terms = new Rect(left, top.y() + Ui.LINE, room, GLYPH);
            if (font.width(amount + shown) <= room) {
                line(amount, terms, Align.LEFT, UiPalette.MUTED);
                terms = new Rect(left + font.width(amount), terms.y(), room - font.width(amount), GLYPH);
            }
            if (Ui.number(g, font, List.of(shown), terms, Type.BODY, Align.LEFT, UiPalette.GOLD) && font.width(shown + each) <= terms.width()) {
                line(each, new Rect(terms.x() + font.width(shown), terms.y(), font.width(each), GLYPH), Align.LEFT, UiPalette.MUTED);
            }
        }

        private void heading() {
            if (OfferArt.shown(heading)) {
                List<String> titles = manage != null ? List.of("This is your listing", "Your listing")
                        : selling ? List.of("Sell to this shop", "Sell") : onlyCard ? List.of("Buy this item", "Buy")
                        : List.of("How many do you want?", "How many?");
                String fitting = Ui.fitting(font, titles, heading.width());
                Ui.text(g, font, fitting.isEmpty() ? titles.getLast() : fitting, heading, Type.TITLE, Align.LEFT, UiPalette.TEXT);
            }
            tab(buyTab, BUY_TAB, "Buy", !selling);
            tab(sellTab, SELL_TAB, "Sell", selling);
        }

        private void tab(Rect box, int id, String label, boolean chosen) {
            if (OfferArt.shown(box)) {
                Ui.button(g, font, box, null, List.of(label), chosen ? Look.OUTLINED : Look.QUIET, pointed == id);
            }
        }

        /** What the player gets: every purchase as its own stack, or full stacks when items are sold one by one. */
        private void pictures(Rect room, Rect card, long amount, boolean open) {
            long bundle = facts.terms().bundleSize();
            boolean bundles = !selling && bundle > 1 && amount > 0 && amount % bundle == 0;
            long size = bundles ? bundle : Math.clamp(amount, 1, Math.max(1, stack.getMaxStackSize()));
            long stacks = Math.max(1, Math.ceilDiv(amount, size));
            // Fewer stacks than the player gets are only an illustration, so then the number below counts alone.
            for (int count = (int) Math.min(stacks, PICTURES); count > 0; count--) {
                if (pictures(room, card, count, open, count < stacks ? 0 : size, amount - size * (count - 1))) {
                    return;
                }
            }
        }

        private boolean pictures(Rect room, Rect card, int count, boolean open, long size, long rest) {
            for (float scale : PICTURE_SCALES) {
                int icon = Math.round(ICON * scale);
                int across = Math.round(1.7F * scale);
                int down = Math.max(1, Math.round(0.7F * scale));
                for (int rows = 1; rows <= Math.min(2, count); rows++) {
                    int columns = Math.ceilDiv(count, rows);
                    int width = columns * (icon + across) - across;
                    int height = rows * (icon + down) - down;
                    if (width + 2 > room.width() || height > room.height()) {
                        continue;
                    }
                    int left = room.x() + (room.width() - width) / 2;
                    int top = room.y() + (room.height() - height) / 2;
                    if (open) {
                        art.glow(new Rect(left, top, width, height), card, Math.max(icon, width / 2), UiPalette.CYAN);
                    }
                    for (int i = 0; i < count; i++) {
                        int x = left + i % columns * (icon + across);
                        int y = top + i / columns * (icon + down);
                        ShopArt.item(g, font, stack, x, y, scale, open ? 0 : OfferArt.DIM, UiPalette.RAISED);
                        count(i < count - 1 ? size : Math.min(size, rest), x + icon, y + icon, icon, scale, open);
                    }
                    return true;
                }
            }
            return false;
        }

        private void count(long held, int right, int bottom, int room, float picture, boolean open) {
            String value = Long.toString(held);
            float scale = ShopArt.scaleFor(font, value, room, picture >= 3 ? 1.5F : 1, 1);
            if (held > 1 && scale > 0) {
                art.above(() -> ShopArt.text(g, font, value, right + 1 - Math.round(font.width(value) * scale),
                        bottom - Math.round(GLYPH * scale), scale, open ? UiPalette.TEXT : UiPalette.MUTED));
            }
        }

        private void manage(Rect box, Option option) {
            boolean hovered = pointed == option.slot();
            Ui.card(g, box, State.PLAIN, hovered);
            Ui.Button size = box.height() >= 150 ? Ui.Button.LARGE : Ui.Button.NORMAL;
            int wide = Math.min(box.width() - 2 * Ui.NORMAL, 280);
            Rect button = new Rect(box.x() + (box.width() - wide) / 2, box.bottom() - size.height - Math.min(20, box.height() / 8),
                    wide, size.height);
            int scale = Math.min(5, (button.y() - box.y() - 2 * Ui.SMALL) / ICON);
            if (scale > 0) {
                int picture = scale * ICON;
                Rect icon = new Rect(box.x() + (box.width() - picture) / 2, box.y() + (button.y() - box.y() - picture) / 2, picture, picture);
                art.glow(icon, box, picture, UiPalette.CYAN);
                ShopArt.item(g, font, barrel, icon.x(), icon.y(), scale, 0, 0);
            }
            Ui.button(g, font, button, Icon.PEN, List.of(option.name(), "Manage"), Look.PRIMARY, hovered);
        }

        private void line(String value, Rect box, Align align, int color) {
            Ui.text(g, font, value, box, Type.BODY, align, color);
        }
    }
}
