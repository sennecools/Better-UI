package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Level;
import com.senne.betterui.ShopFacts.Money;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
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
    private static final int PICTURES = 4;
    private static final int MIN_PIECES = 5;
    private static final int MAX_PIECES = 10;
    private static final int MAX_LINES = 3;
    private static final float DIM = 0.65F;
    private static final float[] PICTURE_SCALES = {3, 2.5F, 2, 1.5F, 1};
    private static final float[] TEXT_SCALES = {3, 2, 1.5F, 1};
    private static final float[] SMALL_SCALES = {0.75F, 0.5F};
    // Above items at z 150 and what dims them at z 200, below tooltips at z 400.
    private static final int OVERLAY_Z = 210;
    private static final String ELLIPSIS = "...";
    private static final Pattern SHOP = Pattern.compile("(.*) \\((.*)\\)");
    private static final List<Rect> HEART = runs(".##.##.", "#######", "#######", ".#####.", "..###..", "...#...");
    private static final List<Rect> SHIELD = runs("#######", "#.....#", "#.....#", "#.....#", ".#...#.", "..#.#..", "...#...");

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

    /** One amount as a card; a part without room or without a value has no size. */
    private record Card(Option option, Rect box, Rect art, Rect number, Rect unit, Rect price, Rect button, Rect reason) {
        static Card of(Option option, Rect box) {
            int h = box.height();
            boolean roomy = h >= 150;
            int pad = h >= MEDIUM ? 8 : roomy ? 6 : h >= 100 ? 4 : 3;
            int gap = h >= MEDIUM ? 6 : roomy ? 4 : h >= 100 ? 3 : 2;
            int side = roomy ? Math.min(10, box.width() / 12) : 3;
            int x = box.x() + side;
            int width = box.width() - 2 * side;
            int y = box.bottom() - pad;
            Rect button = NOWHERE;
            Rect unit = NOWHERE;
            Rect price;
            Rect reason = NOWHERE;
            int digits;
            if (option.available() || h >= 100) {
                if (h >= 80) {
                    button = new Rect(x, y - (h >= MEDIUM ? 22 : roomy ? 18 : 14), width, h >= MEDIUM ? 22 : roomy ? 18 : 14);
                    y = button.y() - gap;
                }
                int plate = h >= MEDIUM ? 22 : roomy ? 18 : h >= 100 ? 14 : h >= 80 ? 12 : LINE;
                price = new Rect(x, y - plate, width, plate);
                y = price.y() - gap;
                if (h >= 100) {
                    unit = new Rect(x, y - GLYPH, width, GLYPH);
                    y = unit.y() - (roomy ? 4 : 2);
                }
                digits = GLYPH * (roomy ? 3 : h >= 56 ? 2 : 1);
                if (!option.available()) {
                    boolean both = roomy && option.total() != null;
                    reason = both ? button : new Rect(x, price.y(), width, button.bottom() - price.y());
                    price = both ? price : NOWHERE;
                    button = NOWHERE;
                }
            } else {
                // In a low card the reason matters more than a total nobody can pay.
                price = NOWHERE;
                int lines = Math.min(MAX_LINES * TIGHT_LINE - 1, h - 2 * pad - GLYPH - gap);
                reason = new Rect(x, y - lines, width, lines);
                y = reason.y() - gap;
                digits = GLYPH;
            }
            Rect number = new Rect(x, y - digits, width, digits);
            Rect art = new Rect(box.x() + 3, box.y() + 3, box.width() - 6, number.y() - gap - box.y() - 3);
            return new Card(option, box, art, number, unit, price, button, reason);
        }
    }

    /** The band for a typed amount. Only its button can be clicked, so nothing here lies under the next question. */
    private record Typed(Option option, Rect box, Rect icon, Rect words, Rect button) {
        static Typed of(Option option, Rect box) {
            int h = box.height();
            boolean tall = h >= 48;
            boolean medium = h >= 30;
            int size = tall ? 2 * ICON : ICON;
            int high = tall ? 28 : medium ? 22 : h - 4;
            int wide = tall ? 112 : medium ? 98 : Math.clamp(box.width() * 2 / 5, 1, 88);
            int inset = tall ? 12 : medium ? 7 : 2;
            Rect button = new Rect(box.right() - inset - wide, box.y() + (h - high) / 2, wide, high);
            Rect icon = new Rect(box.x() + (medium ? 10 : 3), box.y() + (h - size) / 2, size, size);
            int left = icon.right() + (medium ? LINE : GAP);
            return new Typed(option, box, icon, new Rect(left, box.y(), button.x() - SPACE - left, h), button);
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
            int y = panel.bottom() - (tall ? LINE : medium ? 7 : GAP);
            Rect buttons = NOWHERE;
            if (links) {
                int high = tall ? 22 : medium ? 18 : 14;
                buttons = new Rect(x, y - high, width, high);
                y = buttons.y() - (tall ? 15 : medium ? 6 : 3);
            }
            int block = tall ? 24 : 18;
            int size = tall ? 24 : ICON;
            Rect barrel = new Rect(x, y - block + (block - size) / 2, size, size);
            int words = barrel.right() + (tall ? SPACE : 5);
            Rect shop = new Rect(words, y - block + (tall ? 2 : 0), x + width - words, GLYPH);
            Rect owner = new Rect(words, shop.y() + (tall ? 12 : LINE), shop.width(), GLYPH);
            Rect divider = new Rect(x, y - block - (tall ? 9 : medium ? 6 : 3), width, 1);
            Rect stock = new Rect(x, divider.y() - (tall ? LINE : medium ? 6 : 3) - GLYPH, width, GLYPH);
            int thick = tall ? 6 : medium ? 5 : 4;
            Rect bar = new Rect(x, stock.y() - (tall ? 6 : medium ? 4 : 2) - thick, width, thick);
            Rect each = new Rect(x, bar.y() - (tall ? 12 : medium ? 6 : 3) - GLYPH, width, GLYPH);
            int plate = tall ? 24 : medium ? 18 : 14;
            Rect price = new Rect(x, each.y() - (tall ? 6 : medium ? 4 : 2) - plate, width, plate);
            int lines = tall ? ICON + 2 : medium ? 2 * TIGHT_LINE - 1 : GLYPH;
            Rect name = new Rect(x, price.y() - (tall ? 7 : medium ? 4 : 2) - lines, width, lines);
            int top = panel.y() + (tall ? SPACE : medium ? 4 : 2);
            int room = name.y() - (tall ? SPACE : 2) - top;
            int scale = Math.clamp(Math.min(room, width) / ICON, 1, 6);
            Rect icon = new Rect(panel.x() + (panel.width() - scale * ICON) / 2, top + Math.max(0, room - scale * ICON) / 2,
                    scale * ICON, scale * ICON);
            return new Side(panel, icon, name, price, each, bar, stock, divider, barrel, shop, owner, buttons);
        }
    }

    /** A button for another menu. */
    private record Link(int slot, Rect box, List<String> labels, boolean favorite) {
    }

    /** The words for the price and the shop, read once per change of the menu. */
    private record Offer(Money price, String each, @Nullable Money buyback, String shop, String owner) {
        private static final String PER_ITEM = " per item";

        static Offer of(ShopTerms terms) {
            String shop = terms.fact("Shop: ");
            Matcher owned = SHOP.matcher(shop);
            boolean named = owned.matches();
            Money price = Money.of(terms.price());
            String each = terms.perItem().isEmpty() ? (price.unit() + " each").strip() : terms.perItem() + " each";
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
    private List<Card> cards = List.of();
    private List<Link> links = List.of();
    @Nullable
    private Typed typed;
    @Nullable
    private Card manage;
    @Nullable
    private Side side;
    private Rect strip = NOWHERE;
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
            cards.forEach(card -> add(cells, card.option().slot(), card.box()));
            if (manage != null) {
                add(cells, manage.option().slot(), manage.box());
            }
            if (typed != null) {
                add(cells, typed.option().slot(), typed.button());
            }
            add(cells, BUY_TAB, buyTab);
            add(cells, SELL_TAB, sellTab);
            add(cells, ITEM, side == null ? strip : side.icon());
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
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        return switch (id) {
            case BUY_TAB -> tab("Buy from this shop", !selling);
            case SELL_TAB -> tab("Sell to this shop", selling);
            default -> List.of();
        };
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
        boolean large = area.height() >= 300;
        int gap = large ? 12 : area.height() >= 200 ? SPACE : GAP;
        int foot = large ? 18 : ICON;
        Rect footer = new Rect(area.x(), area.bottom() - foot, area.width(), foot);
        Rect main = new Rect(area.x(), area.y(), area.width(), footer.y() - gap - area.y());
        Rect right;
        if (area.width() >= BESIDE_FROM && area.height() >= BESIDE_HEIGHT) {
            Rect panel = new Rect(main.x(), main.y(), Math.clamp(area.width() * 236 / 647, 118, 240), main.height());
            side = Side.of(panel, actions.stream().anyMatch(ListingView::besideItem));
            strip = NOWHERE;
            int between = large ? 12 : gap;
            right = new Rect(panel.right() + between, main.y(), main.right() - panel.right() - between, main.height());
        } else {
            side = null;
            strip = new Rect(main.x(), main.y(), main.width(), STRIP);
            right = new Rect(main.x(), strip.bottom() + GAP, main.width(), main.bottom() - strip.bottom() - GAP);
        }
        placeOptions(right);
        placeLinks(footer, large);
    }

    // No amount ever comes near the bottom, where the next question has its Confirm button.
    private void placeOptions(Rect area) {
        boolean tall = area.height() >= TALL;
        boolean medium = area.height() >= MEDIUM;
        int head = tall ? 30 : medium ? 24 : ICON;
        int band = tall ? 53 : medium ? 36 : 18;
        int gap = tall ? 9 : medium ? 7 : GAP;
        Rect body = new Rect(area.x(), area.y() + head, area.width(), area.height() - head - gap - band);
        List<Option> shown = options.stream().filter(option -> option.selling() == selling).toList();
        List<Option> amounts = shown.stream().filter(option -> !option.typed()).toList();
        cards = new ArrayList<>();
        int between = tall ? 9 : medium ? 6 : GAP;
        for (int i = 0; i < amounts.size(); i++) {
            int left = i * (body.width() + between) / amounts.size();
            int right = (i + 1) * (body.width() + between) / amounts.size() - between;
            cards.add(Card.of(amounts.get(i), new Rect(body.x() + left, body.y(), right - left, body.height())));
        }
        Option last = shown.stream().filter(Option::typed).findFirst().orElse(null);
        manage = last != null && last.manages()
                ? Card.of(last, new Rect(body.x(), body.y(), body.width(), area.bottom() - body.y())) : null;
        typed = last == null || last.manages() ? null : Typed.of(last, new Rect(area.x(), body.bottom() + gap, area.width(), band));
        boolean both = options.stream().anyMatch(Option::selling) && !options.stream().allMatch(Option::selling);
        int wide = both ? medium ? 44 : 34 : 0;
        int high = medium ? 18 : 13;
        sellTab = both ? new Rect(area.right() - wide, area.y(), wide, high) : NOWHERE;
        buyTab = both ? new Rect(sellTab.x() - 2 - wide, area.y(), wide, high) : NOWHERE;
        heading = shown.isEmpty() ? NOWHERE
                : new Rect(area.x(), area.y(), area.width() - (both ? 2 * wide + 2 + SPACE : 0), medium ? 24 : 13);
    }

    private static boolean besideItem(MenuEntry action) {
        return action.slot() == VISIT || action.slot() == FAVORITE;
    }

    private void placeLinks(Rect footer, boolean large) {
        links = new ArrayList<>();
        promise = NOWHERE;
        if (side == null) {
            share(actions, footer, GAP);
            return;
        }
        share(actions.stream().filter(ListingView::besideItem).toList(), side.buttons(), side.panel().height() >= TALL ? 6 : GAP);
        int left = footer.x();
        for (MenuEntry action : actions) {
            if (!besideItem(action)) {
                Rect box = new Rect(left, footer.y(), large ? 90 : 76, footer.height());
                links.add(link(action, box));
                left = box.right() + GAP;
            }
        }
        if (!cards.isEmpty()) {
            promise = new Rect(left + SPACE, footer.y(), footer.right() - left - SPACE, footer.height());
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
        List<String> labels = action.slot() == BACK ? List.of(name)
                : action.slot() == VISIT ? List.of("Visit shop", "Visit")
                : name.equals("Edit admin listing") ? List.of("Edit listing", "Edit") : MenuLabels.button(name, List.of());
        return new Link(action.slot(), box, labels, action.slot() == FAVORITE);
    }

    private static void add(List<Cell> cells, int slot, Rect box) {
        if (shown(box)) {
            cells.add(new Cell(slot, box.x(), box.y(), box.width(), box.height()));
        }
    }

    private static boolean shown(Rect box) {
        return box.width() > 0 && box.height() > 0;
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

    private static List<Rect> runs(String... rows) {
        List<Rect> runs = new ArrayList<>();
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                int end = x;
                while (end < rows[y].length() && rows[y].charAt(end) == '#') {
                    end++;
                }
                if (end > x) {
                    runs.add(new Rect(x, y, end - x, 1));
                    x = end;
                }
            }
        }
        return List.copyOf(runs);
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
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
        }

        void draw() {
            if (side == null) {
                strip();
            } else {
                panel(side);
            }
            heading();
            int lit = lit();
            for (Card card : cards) {
                card(card, card.option().slot() == lit);
            }
            if (manage != null) {
                manage(manage);
            }
            if (typed != null) {
                typed(typed);
            }
            for (Link link : links) {
                link(link);
            }
            promise();
        }

        // At rest the first amount stands out like in a shop window; the pointer moves that light, so there is never more than one.
        private int lit() {
            for (Card card : cards) {
                if (card.option().available() && (pointed < 0 || pointed == card.option().slot())) {
                    return card.option().slot();
                }
            }
            return NONE;
        }

        private void panel(Side at) {
            Rect big = at.icon();
            boolean out = !selling && facts.level() == Level.OUT;
            ShopArt.panel(g, at.panel(), UiPalette.RAISED, 0);
            glow(big, at.panel(), big.width() * 4 / 5, out ? UiPalette.RED : UiPalette.CYAN);
            ShopArt.item(g, font, stack, big.x(), big.y(), big.width() / (float) ICON, out ? DIM : 0, UiPalette.RAISED);
            if (!selling && facts.terms().bundleSize() > 1) {
                String times = "x" + facts.terms().bundleSize();
                int right = at.panel().right() - GAP;
                float scale = whole(times, right - big.x(), big.width() >= 5 * ICON ? 3 : big.width() >= 3 * ICON ? 2 : 1);
                int left = Math.min(big.right() - big.width() / 5, right - Math.round(font.width(times) * scale));
                above(() -> ShopArt.text(g, font, times, left, big.bottom() - Math.round(GLYPH * scale), scale, UiPalette.TEXT));
            }
            name(at.name());

            Money price = selling ? offer.buyback() : offer.price();
            if (price != null) {
                float scale = at.price().height() >= 24 ? 2 : 1;
                int wide = Math.clamp(moneyWidth(price, scale) + 2 * LINE, Math.min(at.price().width(), 46 * Math.round(scale)), at.price().width());
                Rect plate = new Rect(at.price().x() + (at.price().width() - wide) / 2, at.price().y(), wide, at.price().height());
                ShopArt.panel(g, plate, UiPalette.BACKDROP, UiPalette.GOLD);
                money(plate, price, scale, UiPalette.GOLD);
                List<String> each = selling ? List.of("for each item you sell", "per item you sell", "per item")
                        : List.of(offer.each(), facts.terms().perItem());
                centered(ShopArt.fitting(font, each, at.each().width()), at.each(), UiPalette.MUTED);
            }
            int color = ShopArt.color(facts.level());
            if (!facts.terms().stock().isEmpty()) {
                long left = facts.purchases() < 0 ? MAX_PIECES : facts.purchases();
                ShopArt.pieces(g, at.bar(), (int) Math.min(left, MAX_PIECES), Math.clamp(left, MIN_PIECES, MAX_PIECES), color);
                centered(clipped(ListingView.stock(facts), at.stock().width()), at.stock(), color);
            }
            if (!offer.shop().isEmpty()) {
                g.fill(at.divider().x(), at.divider().y(), at.divider().right(), at.divider().bottom(), UiPalette.BORDER);
                ShopArt.item(g, font, barrel, at.barrel().x(), at.barrel().y(), at.barrel().width() / (float) ICON, 0, 0);
                text(clipped(offer.shop(), at.shop().width()), at.shop().x(), at.shop().y(), UiPalette.TEXT);
                text(clipped(offer.owner(), at.owner().width()), at.owner().x(), at.owner().y(), UiPalette.MUTED);
            }
        }

        private void name(Rect box) {
            float scale = box.height() >= 2 * GLYPH ? ShopArt.scaleFor(font, facts.name(), box.width(), 2, 1.5F) : 0;
            if (scale > 0) {
                scaled(facts.name(), box, scale, UiPalette.TEXT);
            } else {
                paragraph(wrap(facts.name(), box.width(), lines(box)), box, UiPalette.TEXT);
            }
        }

        private void strip() {
            ShopArt.panel(g, strip, UiPalette.RAISED, 0);
            boolean out = facts.level() == Level.OUT;
            ShopArt.item(g, font, stack, strip.x() + GAP, strip.y() + GAP, 1, out ? DIM : 0, UiPalette.RAISED);
            int left = strip.x() + ICON + 2 * GAP;
            int room = strip.right() - GAP - left;
            int y = strip.y() + (STRIP - LINE - GLYPH) / 2;
            String stock = ShopArt.fitting(font, List.of(ListingView.stock(facts), out ? "Sold out" : facts.terms().stock()), room / 2);
            text(clipped(facts.name(), room - font.width(stock) - SPACE), left, y, UiPalette.TEXT);
            text(stock, left + room - font.width(stock), y, ShopArt.color(facts.level()));

            Money price = selling ? offer.buyback() : null;
            String shown = price == null ? facts.terms().price() : (price.amount() + " " + price.unit()).strip();
            String amount = price == null ? items(facts.terms().bundleSize()) + " for " : "You get ";
            String each = price != null ? " per item" : facts.terms().perItem().isEmpty() ? "" : ", " + offer.each();
            if (font.width(amount) + font.width(shown) <= room) {
                text(amount, left, y + LINE, UiPalette.MUTED);
                left += font.width(amount);
                room -= font.width(amount);
            }
            float scale = whole(shown, room, 1);
            ShopArt.text(g, font, shown, left, y + LINE, scale, UiPalette.GOLD);
            if (font.width(shown) + font.width(each) <= room) {
                text(each, left + font.width(shown), y + LINE, UiPalette.MUTED);
            }
        }

        private void heading() {
            if (shown(heading)) {
                List<String> titles = manage != null ? List.of("This is your listing", "Your listing")
                        : selling ? List.of("Sell to this shop", "Sell") : List.of("How many do you want?", "How many?");
                float largest = heading.height() >= 2 * GLYPH ? 2 : 1;
                float scale = ShopArt.scaleFor(font, titles.getFirst(), heading.width(), largest, Math.min(largest, 1.5F), 1);
                String title = scale > 0 ? titles.getFirst() : ShopArt.fitting(font, titles, heading.width());
                ShopArt.text(g, font, title, heading.x(), heading.y() + (int) (heading.height() - GLYPH * Math.max(1, scale)) / 2,
                        Math.max(1, scale), UiPalette.TEXT);
            }
            tab(buyTab, BUY_TAB, "Buy", !selling);
            tab(sellTab, SELL_TAB, "Sell", selling);
        }

        private void tab(Rect box, int id, String label, boolean chosen) {
            if (shown(box)) {
                ShopArt.button(g, font, box, null, List.of(label), chosen ? Look.OUTLINED : Look.QUIET, pointed == id);
            }
        }

        private void card(Card card, boolean lit) {
            Option option = card.option();
            boolean open = option.available();
            int fill = lit ? UiPalette.HOVER : UiPalette.RAISED;
            ShopArt.panel(g, card.box(), fill, lit ? UiPalette.CYAN : 0);
            pictures(card.art(), card.box(), option.amount(), open, fill);
            String number = option.amount() > 0 ? Long.toString(option.amount()) : option.slot() == SELL_ALL ? "All" : option.name();
            float largest = Math.max(1, card.number().height() / (float) GLYPH);
            scaled(number, card.number(), whole(number, card.number().width(), largest), open ? UiPalette.TEXT : UiPalette.MUTED);
            if (shown(card.unit()) && option.amount() > 0) {
                String unit = option.amount() == 1 ? "item" : "items";
                List<String> units = option.slot() == SELL_ALL ? List.of(unit + " at most", "at most") : List.of(unit);
                centered(ShopArt.fitting(font, units, card.unit().width()), card.unit(), UiPalette.MUTED);
            }
            if (shown(card.price()) && option.total() != null) {
                ShopArt.panel(g, card.price(), UiPalette.BACKDROP, 0);
                money(card.price(), option.total(), card.price().height() >= 18 ? 2 : 1, open ? UiPalette.GOLD : UiPalette.MUTED);
            }
            if (shown(card.button())) {
                List<String> labels = option.amount() > 0 ? List.of(option.verb() + " " + option.amount(), option.verb()) : List.of(option.verb());
                ShopArt.button(g, font, card.button(), null, labels, lit ? Look.PRIMARY : Look.QUIET, false);
            }
            if (!open) {
                paragraph(reason(option, card.reason().width(), lines(card.reason())), card.reason(), UiPalette.RED);
            }
        }

        /** What the player gets: every purchase as its own stack, or full stacks when items are sold one by one. */
        private void pictures(Rect room, Rect card, long amount, boolean open, int behind) {
            long bundle = facts.terms().bundleSize();
            boolean bundles = !selling && bundle > 1 && amount > 0 && amount % bundle == 0;
            long size = bundles ? bundle : Math.clamp(amount, 1, Math.max(1, stack.getMaxStackSize()));
            long stacks = Math.max(1, Math.ceilDiv(amount, size));
            // Fewer stacks than the player gets are only an illustration, so then the number below counts alone.
            for (int count = (int) Math.min(stacks, PICTURES); count > 0; count--) {
                if (pictures(room, card, count, open, behind, count < stacks ? 0 : size, amount - size * (count - 1))) {
                    return;
                }
            }
        }

        private boolean pictures(Rect room, Rect card, int count, boolean open, int behind, long size, long rest) {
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
                        glow(new Rect(left, top, width, height), card, Math.max(icon, width / 2), UiPalette.CYAN);
                    }
                    for (int i = 0; i < count; i++) {
                        int x = left + i % columns * (icon + across);
                        int y = top + i / columns * (icon + down);
                        ShopArt.item(g, font, stack, x, y, scale, open ? 0 : DIM, behind);
                        count(i < count - 1 ? size : Math.min(size, rest), x + icon, y + icon, icon, scale, open);
                    }
                    return true;
                }
            }
            return false;
        }

        private void count(long held, int right, int bottom, int room, float picture, boolean open) {
            String value = Long.toString(held);
            float scale = ShopArt.scaleFor(font, value, room, picture >= 3 ? 1.5F : 1, 1, 0.75F, 0.5F);
            if (held > 1 && scale > 0) {
                above(() -> ShopArt.text(g, font, value, right + 1 - Math.round(font.width(value) * scale),
                        bottom - Math.round(GLYPH * scale), scale, open ? UiPalette.TEXT : UiPalette.MUTED));
            }
        }

        private void manage(Card card) {
            boolean hovered = pointed == card.option().slot();
            Rect box = card.box();
            ShopArt.panel(g, box, hovered ? UiPalette.HOVER : UiPalette.RAISED, hovered ? UiPalette.CYAN : 0);
            int high = box.height() >= 150 ? 28 : ICON;
            int wide = Math.min(box.width() - 2 * SPACE, 190);
            Rect button = new Rect(box.x() + (box.width() - wide) / 2, box.bottom() - high - Math.min(20, box.height() / 8), wide, high);
            int scale = Math.min(5, (button.y() - box.y() - 2 * GAP) / ICON);
            if (scale > 0) {
                int size = scale * ICON;
                Rect icon = new Rect(box.x() + (box.width() - size) / 2, box.y() + (button.y() - box.y() - size) / 2, size, size);
                glow(icon, box, size, UiPalette.CYAN);
                ShopArt.item(g, font, barrel, icon.x(), icon.y(), scale, 0, 0);
            }
            ShopArt.button(g, font, button, Icon.PEN, List.of(card.option().name(), "Manage"), Look.PRIMARY, hovered);
        }

        private void typed(Typed band) {
            Option option = band.option();
            boolean open = option.available();
            ShopArt.panel(g, band.box(), UiPalette.RAISED, 0);
            ShopArt.item(g, font, stack, band.icon().x(), band.icon().y(), band.icon().width() / (float) ICON, open ? 0 : DIM, UiPalette.RAISED);
            Rect words = band.words();
            String note = open ? ShopArt.fitting(font, List.of(option.note()), words.width())
                    : String.join(" ", reason(option, words.width(), 1));
            int color = open ? UiPalette.MUTED : UiPalette.RED;
            String title = ShopArt.fitting(font, List.of("Another amount", "Other amount", "Other"), words.width());
            if (words.height() >= 30 && !note.isEmpty()) {
                int step = words.height() >= 48 ? 14 : 11;
                int y = words.y() + (words.height() - step - GLYPH) / 2;
                text(title, words.x(), y, open ? UiPalette.TEXT : UiPalette.MUTED);
                text(note, words.x(), y + step, color);
            } else {
                int y = words.y() + (words.height() - GLYPH) / 2;
                boolean both = font.width(title) + SPACE + font.width(note) <= words.width();
                if (both || open) {
                    text(title, words.x(), y, open ? UiPalette.TEXT : UiPalette.MUTED);
                }
                if (both || !open) {
                    text(note, both ? words.x() + font.width(title) + SPACE : words.x(), y, color);
                }
            }
            ShopArt.button(g, font, band.button(), Icon.PEN, List.of("Type amount", "Type"), open ? Look.QUIET : Look.OFF,
                    open && pointed == option.slot());
        }

        private void link(Link link) {
            Rect box = link.box();
            boolean hovered = pointed == link.slot();
            ShopArt.panel(g, box, side != null && (link.favorite() || link.slot() == VISIT) ? UiPalette.HOVER : UiPalette.RAISED,
                    hovered ? UiPalette.CYAN : 0);
            Icon icon = link.slot() == BACK ? Icon.BACK : null;
            int space = icon != null ? icon.width() + 5 : link.favorite() ? 12 : 0;
            String label = ShopArt.fitting(font, link.labels(), box.width() - 2 * GAP - space);
            if (label.isEmpty()) {
                // The words say more than a picture, but a heart alone is still clearer than half a word.
                label = ShopArt.fitting(font, link.labels(), box.width() - GAP);
                space = !label.isEmpty() ? 0 : link.favorite() ? 7 : 0;
            }
            int left = box.x() + (box.width() - space - font.width(label)) / 2;
            if (space > 0 && icon != null) {
                ShopArt.icon(g, icon, left, box.y() + (box.height() - icon.height()) / 2, 1, hovered ? UiPalette.CYAN : UiPalette.MUTED);
            } else if (space > 0) {
                bits(HEART, left, box.y() + (box.height() - 6) / 2, UiPalette.GOLD);
            }
            text(label, left + space, box.y() + (box.height() - GLYPH + 1) / 2, UiPalette.TEXT);
        }

        private void promise() {
            if (!shown(promise)) {
                return;
            }
            List<String> words = selling ? List.of("You confirm before you sell", "You confirm first")
                    : List.of("You confirm before you pay", "You confirm first");
            String shown = ShopArt.fitting(font, words, promise.width() - COIN_SPACE);
            if (!shown.isEmpty()) {
                int left = promise.right() - font.width(shown);
                int y = promise.y() + (promise.height() - GLYPH) / 2;
                bits(SHIELD, left - COIN_SPACE, y, UiPalette.MUTED);
                text(shown, left, y, UiPalette.MUTED);
            }
        }

        // One draw call for the whole picture, like the icons of ShopArt.
        @SuppressWarnings("deprecation")
        private void bits(List<Rect> runs, int x, int y, int color) {
            g.drawManaged(() -> {
                for (Rect run : runs) {
                    g.fill(x + run.x(), y + run.y(), x + run.right(), y + run.bottom(), color);
                }
            });
        }

        private void glow(Rect item, Rect inside, int wanted, int color) {
            int x = item.x() + item.width() / 2;
            int y = item.y() + item.height() / 2;
            int edge = Math.min(Math.min(x - inside.x(), inside.right() - x), Math.min(y - inside.y(), inside.bottom() - y)) - 1;
            if (edge > 0) {
                ShopArt.glow(g, x, y, Math.min(wanted, edge), color);
            }
        }

        private int moneyWidth(Money money, float scale) {
            return COIN_SPACE * Math.max(1, (int) scale) + Math.round(font.width(money.amount()) * scale);
        }

        /** The amount is made smaller and then loses its coin, but it is never cut off. Words such as "Free" have no coin. */
        private void money(Rect box, Money money, float largest, int color) {
            int room = box.width() - 2 * GAP;
            String value = money.amount();
            if (value.chars().anyMatch(Character::isDigit)) {
                for (float scale : TEXT_SCALES) {
                    int width = moneyWidth(money, scale);
                    if (scale <= largest && width <= room) {
                        int coin = Math.max(1, (int) scale);
                        int left = box.x() + (box.width() - width) / 2;
                        ShopArt.icon(g, Icon.COIN, left, box.y() + (box.height() - GLYPH * coin) / 2, coin, color);
                        ShopArt.text(g, font, value, left + COIN_SPACE * coin, box.y() + middle(box.height(), scale), scale, color);
                        return;
                    }
                }
            }
            scaled(value, box, whole(value, room, 1), color);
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
            return option.reasons().isEmpty() ? List.of() : wrap(option.reasons().getLast(), room, maxLines);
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
