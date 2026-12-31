package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;

public final class NativeMenuScreen extends AbstractContainerScreen<ChestMenu> {
    private static final int GAP = 4;
    private static final int SEARCH_INSET = 5;
    private static final int SLOT = 18;
    private static final int COUNT_COLOR = 0xFFFFFFFF;
    private static final int ROW_SLOTS = 9;
    private static final int INVENTORY_SLOTS = 36;
    private static final int HOTBAR_GAP = 4;
    private static final int DOCK_WIDTH = ROW_SLOTS * SLOT;
    private static final int DOCK_HEIGHT = 4 * SLOT + HOTBAR_GAP;
    private static final int SIDE_DOCK_FROM = 420;
    private static final int PICKED_SCALE = 4;
    // For the name below the picked item, and as much again around both.
    private static final int PICKED_SPACE = 16;
    private static final int PENDING_TIMEOUT_TICKS = 40;
    private static final int BACK_SLOT = 45;
    private static final int HEADING_SLOT = 49;
    private static final String SHOP_LAYOUT_TITLE = "Marketplace";
    private static final String VARIANTS_TITLE = "Choose a variant";
    private static final String SELL_TITLE = "Sell an item";
    private static final int SELL_ROWS = 6;
    private static final String CONFIRM_BUY_TITLE = "Confirm purchase";
    private static final String CONFIRM_SELL_TITLE = "Confirm sale";
    private static final String CREATE_ORDER_TITLE = "New buy order";
    private static final String FILL_ORDER_TITLE = "Sell to buy order";
    private static final String INBOX_TITLE = "Inbox";
    private static final String LOBBY_TITLE = "Coinflip Lobby";
    private static final String CREATE_FLIP_TITLE = "New Coinflip";
    private static final String ACCEPT_FLIP_TITLE = "Accept Coinflip?";
    private static final String FLIP_TITLE = "Coinflip";
    private static final int ACCEPT_SLOT = 11;
    private static final int ACCEPT_TERMS_SLOT = 13;
    private static final String LEVEL_TITLE = "Level";
    private static final int CHALLENGES_SLOT = 20;
    private static final String NEW_ADMIN_TITLE = "New admin listing";
    private static final String EDIT_ADMIN_TITLE = "Edit admin listing";
    // Every form keeps its item here, or asks for one.
    private static final int FORM_ITEM_SLOT = 4;
    private static final String FORM_NEEDS_ITEM = "Click one in your inventory";
    private static final String TODAY_TITLE = "Today";
    private static final String WARDROBE_TITLE = "Wardrobe";
    private static final String TRADE_TITLE = "Trade";
    private static final Set<String> TRADE_TITLES = Set.of(TRADE_TITLE, "Confirm trade");
    private static final String CLASSIC = "Classic view";
    private static final String CONFIG = "Better UI settings";
    private static final int POPUP_PADDING = 4;
    // Above item icons and the carried stack.
    private static final int POPUP_Z = 400;
    // Above item icons and their counts.
    private static final int SELECTION_Z = 200;
    // What a tooltip draws around its text.
    private static final int TIP_FRAME = 4;
    private static final int TIP_OFFSET = TIP_FRAME + 2;
    private static final int LEAST_TIP_WIDTH = 80;
    private static final int NOWHERE = -1;
    static final int DOUBLE_CLICK_MILLIS = 250;
    private static final int DOUBLE_CLICK_REACH = 4;
    private static final String DAILY_TITLE = "Daily Rewards";
    private static final Set<String> DECISIONS = Set.of("Remove listing?", "Feature listing?", "Buy a slot?", "Cancel buy order?",
            "Accept request?");
    // The server asks again under the same title when the price changed.
    private static final Set<String> CONFIRMATIONS = Set.of(CONFIRM_BUY_TITLE, CONFIRM_SELL_TITLE);
    // A double-click may neither open nor answer these by accident.
    private static final Set<String> SETTLING = Stream.of(DECISIONS, CONFIRMATIONS, Set.of(ManageListingView.TITLE, MyShopView.TITLE,
            SELL_TITLE, ListingView.TITLE, DAILY_TITLE, CREATE_ORDER_TITLE, FILL_ORDER_TITLE, INBOX_TITLE,
            LOBBY_TITLE, CREATE_FLIP_TITLE, ACCEPT_FLIP_TITLE, NEW_ADMIN_TITLE, EDIT_ADMIN_TITLE))
            .flatMap(Set::stream).collect(Collectors.toUnmodifiableSet());
    private static final int LISTING_ITEM = 4;
    private static final int DEAL_ITEM = 13;
    private static final Set<Integer> TYPED_STOCK_SLOTS = Set.of(14, 23);
    // These open straight from the navigation, so their Back item leads somewhere the player never was.
    private static final Set<String> TOP_TABS = Set.of(TODAY_TITLE, WARDROBE_TITLE);
    // The highlighted tab already names these.
    private static final Set<String> TAB_TITLES = Set.of(SHOP_LAYOUT_TITLE, TODAY_TITLE, WARDROBE_TITLE, "RTP Hub", "Block limits");

    private static final MenuLayout EMPTY = new MenuLayout(List.of(), 0, 1, null);

    // The last click sent to the server, if the mouse did it. The next menu takes it over.
    @Nullable
    private static MousePress sentPress;
    // The open question for an amount of stock. The next menu takes it over.
    @Nullable
    private static StockPrompt stockPrompt;

    private final MenuKind titleKind;
    private MenuKind kind;
    private String roleTitle;
    private final int topSlots;
    private final Map<Integer, MenuEntry> entries = new HashMap<>();
    // Recognized menus never give items away, so a clicked icon stays in place until the server answers.
    private int pendingSlot = -1;
    private ItemStack pendingStack = ItemStack.EMPTY;
    private int pendingState;
    private boolean pendingPickup;
    private int pendingTicks;
    private ItemStack[] drawn;
    private ModalShell shell;
    private MenuLayout layout = EMPTY;
    private List<MenuLayout.Cell> dock = List.of();
    private boolean received;
    private boolean verified;
    private Boolean inventoryChoice;
    private boolean asksForInventory;
    // The server settles a coinflip before it shows the result, so a new balance here or on Home would give it away.
    private boolean hidesCoins;
    // Until the server answers, the question can still be on screen while the coins already moved.
    private boolean acceptSent;
    // Servers redraw one container into another view, so the title alone does not identify what is shown.
    @Nullable
    private String view;
    private String query = "";
    private int page;
    // The way to the server's page that was asked for, 1 or -1; its cards open at the end where the player comes in.
    private int landing;
    // Server pages that arrived; their cards come in like a new page.
    private int turns;
    private boolean turning;
    private int selected = -1;
    private boolean activateHeld;
    private boolean escapeHeld;
    private final DressRoom dressRoom = new DressRoom();
    private final MenuView tradeView = new TradeView();
    private final MenuView shopView = new ShopView();
    private final MenuView rtpView = new RtpView();
    private final ListingView listingView = new ListingView();
    private final SellView sellView = new SellView();
    private final MenuView confirmView = new ConfirmView();
    private final ManageListingView manageView = new ManageListingView();
    private final MenuView myShopView = new MyShopView();
    private final RaceView raceView = new RaceView(this::stack);
    private final FourView fourView = new FourView(this::stack);
    private final GamesView gamesView = new GamesView(this::stack);
    // What the narrator last said about a game; its frames keep coming with the same line.
    private String announced = "";
    private final MenuView dailyView = new DailyView();
    private final DecisionView decisionView = new DecisionView();
    private final MenuView economyView = new EconomyView();
    private final MenuView inboxView = new InboxView();
    private final MenuView categoriesView = new CategoriesView();
    private final MenuView shopsView = new ShopsView();
    private final MenuView ordersView = new OrdersView();
    private final MenuView createOrderView = new OrderCreateView();
    private final MenuView fillOrderView = new OrderFillView();
    private final MenuView lobbyView = new CoinLobbyView();
    private final MenuView createFlipView = new CoinCreateView();
    private final MenuView acceptFlipView = new CoinAcceptView();
    private final MenuView flipView = new CoinGameView();
    private final MenuView levelView = new LevelView();
    private final MenuView adminShopsView = new AdminShopsView();
    private final MenuView adminShopView = new AdminShopView();
    private final AdminListingView adminListingView = new AdminListingView();
    // Chosen again on every rebuild, because the items decide it as well as the title.
    @Nullable
    private MenuView custom;
    // Which listing this menu shows, or null in every other menu.
    @Nullable
    private Motion.Offer listing;
    private EditBox search;
    @Nullable
    private HubLayout.Rect searchFrame;
    private HubLayout.Rect headingArea;
    @Nullable
    private ServerSearch serverSearch;
    private FlatButton inventoryButton;
    private PageArrow previous;
    private PageArrow next;
    private FlatButton settingsButton;
    // Empty while the settings popup is closed.
    private List<FlatButton> popup = List.of();
    private final long openedAt = Util.getMillis();
    @Nullable
    private final MousePress openedBy;
    @Nullable
    private MousePress mousePress;
    // The last click that picked an item from the inventory.
    @Nullable
    private MousePress pickedBy;
    private long dockClosedAt;
    private int lastSent = -1;
    @Nullable
    private StockPrompt answered;

    public NativeMenuScreen(ChestMenu menu, Component title, MenuKind kind) {
        super(menu, Minecraft.getInstance().player.getInventory(), title);
        this.titleKind = kind;
        this.kind = kind;
        this.roleTitle = title.getString();
        this.topSlots = menu.getRowCount() * ROW_SLOTS;
        this.received = menu.getStateId() != 0;
        this.verified = received;
        this.openedBy = sentPress;
        // The server numbers its menus in a row, so only the menu right after the question has the next number.
        this.answered = stockPrompt != null && menu.containerId == stockPrompt.containerId() % 100 + 1 ? stockPrompt : null;
        sentPress = null;
        stockPrompt = null;
        listingView.opened(menu.containerId, roleTitle);
    }

    record MousePress(String title, double x, double y, long time) {
        boolean near(double otherX, double otherY) {
            return Math.abs(otherX - x) <= DOUBLE_CLICK_REACH && Math.abs(otherY - y) <= DOUBLE_CLICK_REACH;
        }
    }

    private record StockPrompt(int containerId, int page) {
    }

    /** One arrow of {@link Ui#pager}, which draws it; this makes it work with the mouse, Tab and the narrator. */
    private static final class PageArrow extends AbstractButton {
        private final Runnable action;

        private PageArrow(String narration, Runnable action) {
            super(0, 0, 0, 0, Component.literal(narration));
            this.action = action;
        }

        private void place(HubLayout.Rect area) {
            setRectangle(area.width(), area.height(), area.x(), area.y());
        }

        @Override
        public void onPress() {
            action.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** The click on another page that asks the server for a menu, or null when the keyboard did; it replaces any older click. */
    static void openingBy(@Nullable MousePress press) {
        sentPress = press;
    }

    // The second half of a double-click must not act on the menu that the first half opened.
    private boolean finishesDoubleClick(double x, double y) {
        return openedBy != null && (!openedBy.title().equals(roleTitle) || CONFIRMATIONS.contains(roleTitle))
                && (SETTLING.contains(openedBy.title()) || SETTLING.contains(roleTitle))
                && openedAt - openedBy.time() <= PENDING_TIMEOUT_TICKS * 50L
                && Util.getMillis() - openedAt < DOUBLE_CLICK_MILLIS
                && openedBy.near(x, y);
    }

    // In a small window the picked item makes the inventory give its place to the selling steps.
    private boolean finishesPick(double x, double y) {
        return pickedBy != null && dockClosedAt - pickedBy.time() <= PENDING_TIMEOUT_TICKS * 50L
                && Util.getMillis() - dockClosedAt < DOUBLE_CLICK_MILLIS
                && pickedBy.near(x, y);
    }

    @Override
    protected void init() {
        // Covering the whole window keeps item-list overlays from drawing over the cards.
        imageWidth = width;
        imageHeight = height;
        super.init();

        shell = ModalShell.of(width, height);
        Font font = UiFonts.select(this.font);

        popup = List.of();
        HubLayout.Rect content = shell.content();

        search = new EditBox(font, content.x(), content.y(), content.width(), 10, Component.literal("Search this menu"));
        search.setBordered(false);
        search.setMaxLength(50);
        search.setTextColor(UiPalette.TEXT);
        search.setValue(query);
        search.setResponder(this::searchFor);
        addRenderableWidget(search);
        inventoryButton = addRenderableWidget(new FlatButton(content.x(), content.y(), Ui.Button.SMALL.width(font, null, "Inventory"),
                "Inventory", "Inventory", this::toggleInventory));
        previous = addRenderableWidget(new PageArrow("Previous page", () -> turnOrAskServer(-1)));
        next = addRenderableWidget(new PageArrow("Next page", () -> turnOrAskServer(1)));
        // The shell draws and clicks this button; the widget only makes it reachable with Tab.
        HubLayout.Rect settings = shell.settingsArea(font::width);
        settingsButton = addWidget(new FlatButton(settings.x(), settings.y(), settings.width(), "", "Settings", this::openSettings));
        rebuild();
        if (!hidesCoins) {
            ClientUi.requestHeader();
        }
    }

    private boolean docksBeside() {
        return shell.width() >= SIDE_DOCK_FROM;
    }

    private boolean viewHoldsInventory() {
        return custom != null && custom.holdsInventory(shell.content());
    }

    private int contentWidth() {
        return inventoryShown() && docksBeside() && !viewHoldsInventory() ? shell.width() - DOCK_WIDTH - MenuLayout.MARGIN : shell.width();
    }

    private int contentHeight() {
        int below = inventoryShown() && !docksBeside() && !viewHoldsInventory() ? DOCK_HEIGHT + GAP : 0;
        return shell.height() - toolbarHeight() - below;
    }

    /** A view that holds the inventory always shows it, so it has no button to hide it. */
    private boolean inventoryToggled() {
        return inventoryOffered() && custom != tradeView && !viewHoldsInventory();
    }

    private int toolbarHeight() {
        return inventoryToggled() || !heading().isBlank() ? MenuLayout.TOOLBAR : 0;
    }

    // A player shop can carry the title of another menu, so only a menu in its own role is named by its tab.
    private String heading() {
        if (custom != null && custom.ownHeading() || viewHoldsInventory()) {
            return "";
        }
        String form = custom == createOrderView ? "What do you want to buy?"
                : custom != adminListingView ? "" : roleTitle.equals(EDIT_ADMIN_TITLE) ? "Edit listing" : "New listing";
        if (!form.isEmpty() && (headingArea == null || UiFonts.select(font).width(form) <= headingArea.width())) {
            return form;
        }
        String name = title.getString();
        return kind != MenuKind.GENERIC && name.equals(roleTitle) && TAB_TITLES.contains(name) ? "" : name;
    }

    private boolean wardrobe() {
        return kind == MenuKind.LEVELING && roleTitle.equals(WARDROBE_TITLE);
    }

    @Nullable
    private MenuView customView() {
        if (kind == MenuKind.SHOP && TRADE_TITLES.contains(roleTitle) && TradeView.supports(ordered())) {
            return tradeView;
        }
        return switch (kind) {
            case SHOP -> shopCustomView();
            case RTP -> rtpView;
            case DAILY -> DailyView.supports(ordered()) ? dailyView : null;
            case ECONOMY -> economyCustomView();
            case LEVELING -> roleTitle.equals(LEVEL_TITLE) && LevelView.supports(ordered()) ? levelView : null;
            case LIMITS, GENERIC -> null;
        };
    }

    @Nullable
    private MenuView economyCustomView() {
        return switch (roleTitle) {
            case "Economy Menu" -> EconomyView.supports(ordered()) ? economyView : null;
            case INBOX_TITLE -> InboxView.supports(ordered()) ? inboxView : null;
            case LOBBY_TITLE -> CoinLobbyView.supports(ordered()) ? lobbyView : null;
            case CREATE_FLIP_TITLE -> CoinCreateView.supports(ordered()) ? createFlipView : null;
            case ACCEPT_FLIP_TITLE -> CoinAcceptView.supports(ordered()) ? acceptFlipView : null;
            case FLIP_TITLE -> CoinGameView.supports(ordered()) ? flipView : null;
            default -> gameCustomView();
        };
    }

    // Without their marked items, or with a newer version of them, the games keep their cards.
    @Nullable
    private MenuView gameCustomView() {
        int rows = menu.getRowCount();
        List<MenuEntry> shown = ordered();
        return raceView.supports(roleTitle, rows, shown) ? raceView
                : fourView.supports(roleTitle, rows, shown) ? fourView
                : gamesView.supports(roleTitle, rows, shown) ? gamesView : null;
    }

    // Servers up to 2.1.0 sell through a menu of four rows, which keeps its cards.
    @Nullable
    private MenuView shopCustomView() {
        return switch (roleTitle) {
            case SHOP_LAYOUT_TITLE, VARIANTS_TITLE -> shopView;
            case ListingView.TITLE -> ListingView.supports(ordered()) ? listingView : null;
            case SELL_TITLE -> menu.getRowCount() == SELL_ROWS ? sellView : null;
            case CONFIRM_BUY_TITLE, CONFIRM_SELL_TITLE -> ConfirmView.supports(ordered()) ? confirmView : null;
            case ManageListingView.TITLE -> ManageListingView.supports(ordered()) ? manageView : null;
            case MyShopView.TITLE -> MyShopView.supports(ordered()) ? myShopView : null;
            case "Categories" -> CategoriesView.supports(ordered()) ? categoriesView : null;
            case "Shops" -> ShopsView.supports(ordered()) ? shopsView : null;
            case "Buy orders" -> OrdersView.supports(ordered()) ? ordersView : null;
            case CREATE_ORDER_TITLE -> OrderCreateView.supports(ordered()) ? createOrderView : null;
            case FILL_ORDER_TITLE -> OrderFillView.supports(ordered()) ? fillOrderView : null;
            case "Admin shops" -> AdminShopsView.supports(ordered()) ? adminShopsView : null;
            case "Admin shop" -> AdminShopView.supports(ordered()) ? adminShopView : null;
            case NEW_ADMIN_TITLE, EDIT_ADMIN_TITLE -> adminListingView.supports(roleTitle, ordered()) ? adminListingView : null;
            default -> DECISIONS.contains(roleTitle) && decisionView.supports(roleTitle, ordered()) ? decisionView : null;
        };
    }

    private void resetCustomView() {
        if (custom != null) {
            custom.reset();
        }
    }

    @Override
    protected void rebuildWidgets() {
        boolean typing = search != null && search.isFocused();
        super.rebuildWidgets();
        if (typing && search.visible) {
            setFocused(search);
        }
    }

    // Focusing a widget on open would let a held key type into it or press it.
    @Override
    protected void setInitialFocus() {
    }

    private static final int HEADER_REFRESH_TICKS = 100;
    private static final int HEADER_AFTER_CHANGE_TICKS = 40;
    private int headerTicks;

    @Override
    protected void containerTick() {
        if (++headerTicks >= HEADER_REFRESH_TICKS) {
            headerTicks = 0;
            if (!hidesCoins) {
                ClientUi.requestHeader();
            }
        }
        if (pendingSlot >= 0 && ++pendingTicks > PENDING_TIMEOUT_TICKS) {
            pendingSlot = -1;
        }
        refresh();
        if (received && !verified) {
            verified = true;
            if (kind != MenuKind.GENERIC && !ClientUi.isServerMenu(menu)) {
                ClientUi.showClassic(menu, title);
            }
        }
        if (serverSearch != null && !serverSearch.tick(minecraft)) {
            serverSearch = null;
        }
        announceGame();
    }

    private void announceGame() {
        String line = switch (custom) {
            case RaceView race -> race.announcement();
            case FourView four -> four.announcement();
            case GamesView games -> games.announcement();
            case null, default -> "";
        };
        if (!line.equals(announced)) {
            announced = line;
            if (!line.isEmpty()) {
                minecraft.getNarrator().sayNow(line);
            }
        }
    }

    // While the menu is still open this screen is only being swapped or covered, so it must stay usable.
    @Override
    public void removed() {
        if (minecraft.player != null && minecraft.player.containerMenu != menu) {
            super.removed();
        }
    }

    private ItemStack stack(int slot) {
        return slot == pendingSlot ? pendingStack : menu.getSlot(slot).getItem();
    }

    // Custom views also have cells of their own, which have no slot behind them.
    private boolean isSlot(int id) {
        return id >= 0 && id < drawn.length;
    }

    private boolean refresh() {
        if (menu.getStateId() != pendingState || pendingPickup && menu.getCarried().isEmpty()) {
            pendingSlot = -1;
        }
        for (int slot = 0; slot < drawn.length; slot++) {
            if (!ItemStack.matches(drawn[slot], stack(slot))) {
                rebuild();
                return true;
            }
        }
        received |= menu.getStateId() != 0;
        return false;
    }

    private void rebuild() {
        ItemStack[] before = drawn;
        String selectedLabel = before == null || !isSlot(selected) ? null : label(selected);
        drawn = new ItemStack[menu.slots.size()];
        boolean changed = before == null;
        boolean cardsChanged = false;
        boolean filled = !entries.isEmpty();
        entries.clear();
        asksForInventory = false;
        classify();
        for (int slot = 0; slot < drawn.length; slot++) {
            ItemStack stack = stack(slot);
            drawn[slot] = stack.copy();
            if (before != null && slot < topSlots && !ItemStack.matches(before[slot], stack)) {
                changed = true;
                cardsChanged |= kind.role(roleTitle, menu.getRowCount(), slot) == MenuKind.Role.CARD;
            }
            if (slot < topSlots && !stack.isEmpty() && (kind == MenuKind.GENERIC || !isFiller(stack))) {
                MenuEntry entry = entry(slot, shown(slot, stack));
                entries.put(slot, entry);
                asksForInventory |= entry.lore().toLowerCase(Locale.ROOT).contains("inventory");
            }
        }
        custom = customView();
        listing = custom == listingView ? Motion.Offer.of(entries.get(LISTING_ITEM)) : null;
        if (cardsChanged && landing != 0) {
            page = landing > 0 ? 0 : Integer.MAX_VALUE;
        }
        if (cardsChanged && turning) {
            turning = false;
            turns++;
        }
        acceptSent &= asksToAccept();
        if (changed && filled) {
            // A payment often shows in the menu first; a menu that keeps changing still asks no more than every two seconds.
            headerTicks = Math.max(headerTicks, HEADER_REFRESH_TICKS - HEADER_AFTER_CHANGE_TICKS);
        }
        hideCoins(flipIsOpen());
        if (custom == manageView && answered != null) {
            page = answered.page();
            manageView.restoreTypedAmount();
            answered = null;
        }
        received |= menu.getStateId() != 0 || !entries.isEmpty();
        // Enter must never act on an item that took the place of the selected one.
        if (isSlot(selected) && !label(selected).equals(selectedLabel)) {
            selected = -1;
        }
        // Picking up an item must not take back a confirmation, only a change in the menu itself.
        if (changed) {
            resetCustomView();
        }
        if (viewChanged() || !query.isEmpty() && !searchable()) {
            // The responder clears query, page and selection together.
            search.setValue("");
        } else {
            arrange();
        }
    }

    private boolean flipIsOpen() {
        return kind == MenuKind.ECONOMY && (roleTitle.equals(FLIP_TITLE) && !CoinGameView.revealed(ordered())
                || roleTitle.equals(ACCEPT_FLIP_TITLE) && (acceptSent || !asksToAccept()));
    }

    // The slots can change one by one, so anything but the whole question counts as settling.
    private boolean asksToAccept() {
        MenuEntry accept = entries.get(ACCEPT_SLOT);
        MenuEntry terms = entries.get(ACCEPT_TERMS_SLOT);
        return terms != null && (terms.name().equals("That challenge is no longer open")
                || accept != null && accept.name().equals("Accept") && !terms.name().equals("Flipping..."));
    }

    private void hideCoins(boolean hide) {
        boolean revealed = hidesCoins && !hide;
        hidesCoins = hide;
        if (settingsButton != null) {
            settingsButton.active = !hide;
        }
        if (hide) {
            popup = List.of();
        }
        if (revealed) {
            headerTicks = 0;
            ClientUi.requestHeader();
        }
    }

    private boolean viewChanged() {
        if (entries.isEmpty()) {
            return false;
        }
        String before = view;
        view = switch (kind) {
            case RTP -> kind + "\n" + label(BACK_SLOT);
            case LIMITS -> kind + "\n" + label(BACK_SLOT) + "\n" + label(HEADING_SLOT);
            default -> kind.toString();
        };
        return before != null && !before.equals(view);
    }

    private boolean searchable() {
        return searchable(kind, roleTitle, entries.keySet());
    }

    static boolean searchable(MenuKind kind, String title, Set<Integer> slots) {
        return switch (kind) {
            case SHOP -> title.equals(SHOP_LAYOUT_TITLE);
            case LEVELING -> title.equals(WARDROBE_TITLE);
            // The hub and its biome and structure lists share one title; only the lists have a Back button.
            case RTP -> slots.contains(BACK_SLOT);
            case ECONOMY, LIMITS, DAILY, GENERIC -> false;
        };
    }

    // These menus only send one page, so finding the rest takes the server's own search item.
    private record SearchItem(int slot, int statusSlot, String statusPrefix, String scope) {
    }

    private static final SearchItem MARKET_SEARCH = new SearchItem(39, 39, "Searching: ", "listings");
    private static final SearchItem RTP_SEARCH = new SearchItem(46, HEADING_SLOT, "Search: ", "destinations");

    @Nullable
    private SearchItem searchItem() {
        SearchItem item = switch (kind) {
            case SHOP -> MARKET_SEARCH;
            case RTP -> RTP_SEARCH;
            case ECONOMY, LEVELING, LIMITS, DAILY, GENERIC -> null;
        };
        MenuEntry entry = item == null || !searchable() ? null : entries.get(item.slot());
        return entry != null && entry.name().equals("Search") ? item : null;
    }

    private String searchHint(int width) {
        SearchItem item = searchItem();
        if (item == null) {
            return "Search...";
        }
        Font font = UiFonts.select(this.font);
        String full = "Search... (Enter: all " + item.scope() + ")";
        MenuEntry status = entries.get(item.statusSlot());
        return (status == null ? "" : status.lore()).lines()
                .filter(line -> line.startsWith(item.statusPrefix()))
                .map(line -> Ui.fit(font, line, width))
                .findFirst().orElse(font.width(full) <= width ? full : Ui.fit(font, "Enter: search all", width));
    }

    boolean takesPrompt(AnvilScreen prompt) {
        if (custom == manageView && TYPED_STOCK_SLOTS.contains(lastSent)) {
            stockPrompt = new StockPrompt(prompt.getMenu().containerId, page);
        }
        return serverSearch != null && serverSearch.accept(prompt);
    }

    private boolean overSearch(double x, double y) {
        return search.visible && searchFrame != null && searchFrame.contains(x, y);
    }

    private String label(int slot) {
        MenuEntry entry = entries.get(slot);
        return entry != null ? entry.name() : drawn[slot].getHoverName().getString();
    }

    // Shops carry any title, even that of another menu, and one container can be redrawn from one into the other.
    private void classify() {
        if (MenuKind.detectShop(menu.getRowCount(), slot -> stack(slot).getHoverName().getString())) {
            kind = MenuKind.SHOP;
            roleTitle = SHOP_LAYOUT_TITLE;
        } else if (titleKind != MenuKind.GENERIC) {
            kind = titleKind;
            roleTitle = title.getString();
        }
    }

    private MenuEntry entry(int slot, ItemStack stack) {
        String lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream()
                .map(Component::getString)
                .collect(Collectors.joining("\n"));
        String name = stack.getHoverName().getString();
        Component owner = owner(slot);
        return new MenuEntry(slot, owner == null ? name : name + ": " + owner.getString(), lore,
                kind.role(roleTitle, menu.getRowCount(), slot));
    }

    @Nullable
    private SettlementButton settlement(int slot, ItemStack stack) {
        return kind == MenuKind.SHOP ? SettlementButton.find(roleTitle, menu.getRowCount(), slot, stack) : null;
    }

    // What the player reads; the item in the menu keeps its marker, which decides the click that is sent.
    private ItemStack shown(int slot, ItemStack stack) {
        SettlementButton settlement = settlement(slot, stack);
        return settlement == null ? stack : settlement.unmarked(stack);
    }

    // Only their position ties these items to another one, and the card layout does not keep positions.
    @Nullable
    private Component owner(int slot) {
        int linked = linkedSlot(roleTitle, menu.getRowCount(), slot);
        if (linked < 0 || stack(linked).isEmpty() || isFiller(stack(linked))) {
            return null;
        }
        return stack(linked).getHoverName();
    }

    static int linkedSlot(String title, int rows, int slot) {
        if (title.equals("Daily Challenges") && rows == 5) {
            int row = slot / ROW_SLOTS;
            return row == 2 || row == 4 ? slot - ROW_SLOTS : -1;
        }
        if (title.equals("Coinflip") && rows == 3) {
            return switch (slot) {
                case 2, 20 -> 11;
                case 6, 24 -> 15;
                default -> -1;
            };
        }
        return -1;
    }

    private static boolean isFiller(ItemStack stack) {
        return stack.has(DataComponents.HIDE_TOOLTIP) || stack.getHoverName().getString().isBlank();
    }

    private boolean inventoryOffered() {
        if (custom == tradeView) {
            return roleTitle.equals(TRADE_TITLE);
        }
        if (custom != null) {
            return picksItem();
        }
        return !wardrobe() && (kind == MenuKind.GENERIC || asksForInventory);
    }

    private boolean inventoryShown() {
        return inventoryToggled() && inventoryChoice != null ? inventoryChoice : inventoryOffered() && inventoryShownByDefault();
    }

    // Below a small window the inventory leaves no room for the steps of a form, so it makes way once an item is chosen.
    private boolean inventoryShownByDefault() {
        return !picksItem() || docksBeside() || viewHoldsInventory() || needsItem();
    }

    /** Whether the shown view is a form that starts with an item of the player. */
    private boolean picksItem() {
        return custom == sellView || custom == createOrderView || custom == adminListingView;
    }

    private boolean needsItem() {
        if (custom == sellView) {
            return sellView.needsItem();
        }
        MenuEntry item = entries.get(FORM_ITEM_SLOT);
        if (item == null) {
            return true;
        }
        // An item's own lore can contain the prompt. Only the server's last line describes the form.
        String lore = item.lore().stripTrailing();
        return MenuPainter.clean(lore.substring(lore.lastIndexOf('\n') + 1)).equals(FORM_NEEDS_ITEM);
    }

    private void arrange() {
        if (custom != null) {
            boolean shown = inventoryShown();
            layout = custom.arrange(customArea(), ordered(), query, page);
            // Only an arranged view knows whether these items still leave it without something to sell.
            if (inventoryShown() != shown) {
                layout = custom.arrange(customArea(), ordered(), query, page);
            }
        } else if (wardrobe()) {
            layout = EMPTY;
            dressRoom.update(shell.content(), ordered(), this::stack, query);
        } else {
            layout = absolute(MenuLayout.compute(roleTitle, kind, contentWidth(), contentHeight(), ordered(), query, page));
        }
        page = layout.page();
        boolean docked = !dock.isEmpty();
        dock = inventoryShown() ? dock() : List.of();
        if (docked && dock.isEmpty()) {
            dockClosedAt = Util.getMillis();
        }
        if (selected >= 0 && cell(selected) == null) {
            selected = -1;
        }
        placeToolbar();
        placePager();
        placeSearch();
    }

    // The content below the toolbar that the inventory leaves free.
    private HubLayout.Rect customArea() {
        HubLayout.Rect content = shell.content();
        return new HubLayout.Rect(content.x() + leftOfContent(), content.y() + toolbarHeight(),
                content.width() - (shell.width() - contentWidth()), content.height() - (shell.height() - contentHeight()));
    }

    // A form starts at the inventory, so there it comes before the steps.
    private boolean docksLeft() {
        return picksItem() && docksBeside();
    }

    private int leftOfContent() {
        return docksLeft() ? shell.width() - contentWidth() : 0;
    }

    private void placeToolbar() {
        HubLayout.Rect content = shell.content();
        int right = content.right();
        inventoryButton.visible = inventoryToggled();
        inventoryButton.current = inventoryShown();
        if (inventoryButton.visible) {
            inventoryButton.setPosition(right - inventoryButton.getWidth(), content.y());
            right = inventoryButton.getX() - GAP;
        }
        headingArea = new HubLayout.Rect(content.x(), content.y(), right - content.x(), FlatButton.HEIGHT);
    }

    private void placePager() {
        HubLayout.Rect strip = layout.pager();
        previous.visible = strip != null;
        next.visible = strip != null;
        if (strip == null) {
            return;
        }
        HubLayout.Rect pages = pagerStrip(strip);
        previous.place(PageFrame.previous(pages));
        next.place(PageFrame.next(pages));
        previous.active = page > 0 || serverPage(false) >= 0;
        next.active = page < layout.pages() - 1 || serverPage(true) >= 0;
    }

    // Some layouts leave a whole row, but the pages always stand at its right end.
    private static HubLayout.Rect pagerStrip(HubLayout.Rect strip) {
        int width = Math.min(PageFrame.PAGER, strip.width());
        return new HubLayout.Rect(strip.right() - width, strip.y(), width, strip.height());
    }

    private int serverPage(boolean next) {
        int slot = custom == null ? -1 : custom.serverPage(next);
        return entries.containsKey(slot) ? slot : -1;
    }

    /** What stands between the arrows; without a known total it is empty or says that the server has more. */
    static String pageLabel(int page, int pages, boolean serverPrevious, boolean serverNext) {
        if (serverNext && pages > 1) {
            return page + 1 + " / " + pages + "+";
        }
        return serverPrevious || serverNext ? "" : page + 1 + " / " + pages;
    }

    // The dressing room can open or close its drawer on any input, which moves or covers the search field.
    private void placeSearch() {
        searchFrame = custom != null ? custom.searchFrame() : wardrobe() ? dressRoom.searchArea() : null;
        search.visible = searchFrame != null && searchable() && !entries.isEmpty() && !(wardrobe() && dressRoom.drawerOpen());
        if (searchFrame != null) {
            int room = Math.max(1, searchFrame.width() - 2 * SEARCH_INSET);
            search.setPosition(searchFrame.x() + SEARCH_INSET, searchFrame.y() + (searchFrame.height() - 8) / 2);
            search.setWidth(room);
            search.setHint(Component.literal(searchHint(room)).withColor(UiPalette.DISABLED));
        }
        if (getFocused() instanceof AbstractWidget widget && !widget.visible) {
            setFocused(null);
        }
    }

    private List<MenuEntry> ordered() {
        return entries.values().stream()
                .sorted((left, right) -> Integer.compare(left.slot(), right.slot()))
                .toList();
    }

    private MenuLayout absolute(MenuLayout local) {
        int y = shell.y() + toolbarHeight();
        List<MenuLayout.Cell> cells = local.cells().stream()
                .map(cell -> moved(cell, shell.x(), y))
                .toList();
        HubLayout.Rect pager = local.pager();
        return new MenuLayout(cells, local.page(), local.pages(), pager == null ? null
                : new HubLayout.Rect(pager.x() + shell.x(), pager.y() + y, pager.width(), pager.height()));
    }

    private static MenuLayout.Cell moved(MenuLayout.Cell cell, int x, int y) {
        return new MenuLayout.Cell(cell.slot(), cell.x() + x, cell.y() + y, cell.width(), cell.height());
    }

    private List<MenuLayout.Cell> dock() {
        boolean beside = docksBeside();
        HubLayout.Rect content = shell.content();
        HubLayout.Rect inside = custom == null ? null : custom.inventory();
        int left = inside != null ? inside.x()
                : docksLeft() ? content.x() : beside ? content.right() - DOCK_WIDTH : shell.x() + (shell.width() - DOCK_WIDTH) / 2;
        int top = inside != null ? inside.y() : beside ? content.y() + toolbarHeight() : content.bottom() - DOCK_HEIGHT;
        List<MenuLayout.Cell> cells = new ArrayList<>();
        for (int index = 0; index < INVENTORY_SLOTS; index++) {
            int row = index / ROW_SLOTS;
            cells.add(new MenuLayout.Cell(topSlots + index, left + index % ROW_SLOTS * SLOT,
                    top + row * SLOT + (row == 3 ? HOTBAR_GAP : 0), SLOT, SLOT));
        }
        return List.copyOf(cells);
    }

    private List<MenuLayout.Cell> targets() {
        List<MenuLayout.Cell> targets = new ArrayList<>(layout.cells());
        targets.addAll(dock);
        return targets;
    }

    @Nullable
    private MenuLayout.Cell cell(int slot) {
        return targets().stream().filter(cell -> cell.slot() == slot).findFirst().orElse(null);
    }

    @Nullable
    private MenuLayout.Cell cellAt(double x, double y) {
        return targets().stream()
                .filter(cell -> x >= cell.x() && x < cell.x() + cell.width() && y >= cell.y() && y < cell.y() + cell.height())
                .findFirst().orElse(null);
    }

    // A challenge card carries its reroll button, which is an item of its own.
    private int slotAt(MenuLayout.Cell cell, double x, double y) {
        int inline = custom != null || cell.slot() >= topSlots ? -1 : MenuExtras.inlineSlot(ordered(), cell, x, y);
        return inline < 0 ? cell.slot() : inline;
    }

    private void toggleInventory() {
        inventoryChoice = !inventoryShown();
        pickedBy = null;
        arrange();
    }

    private void searchFor(String value) {
        query = value;
        landing = 0;
        selected = -1;
        showPage(0);
    }

    private boolean turn(int step) {
        selected = -1;
        int target = page + step;
        if (target < 0 || target >= layout.pages()) {
            return false;
        }
        landing = 0;
        showPage(target);
        return true;
    }

    // The scroll wheel only turns the pages that are here, so one swipe never asks the server for the next ones.
    private void turnOrAskServer(int step) {
        int slot = turn(step) ? -1 : serverPage(step > 0);
        if (slot >= 0) {
            press(slot, 0, false);
        }
    }

    private void showPage(int target) {
        page = target;
        resetCustomView();
        arrange();
    }

    record Forward(int containerId, int slot, int button, ClickType type) {
        @Nullable
        static Forward of(int containerId, int slot, int button, boolean shift) {
            ClickType type = MenuLayout.click(button, shift);
            return type == null ? null : new Forward(containerId, slot, button, type);
        }

        // The server settles on a left shift click only.
        @Nullable
        static Forward settle(int containerId, int slot, int button) {
            return button == InputConstants.MOUSE_BUTTON_LEFT ? of(containerId, slot, button, true) : null;
        }
    }

    private void press(int id, int button, boolean shift) {
        if (custom == null) {
            activate(id, button, shift);
            return;
        }
        if (isSlot(id) && id >= topSlots && inventoryOffered()) {
            pickFromInventory(id, button, shift);
            return;
        }
        // A packet may have replaced what the player is confirming since the last frame.
        if (refresh() || MenuLayout.click(button, shift) == null) {
            return;
        }
        boolean settles = isSlot(id) && settlement(id, stack(id)) != null;
        int slot = custom.press(id, button, shift && !settles);
        if (slot == MenuView.LEAVE) {
            leave();
            return;
        }
        int sentButton = custom.sentButton(id, button);
        arrange();
        int kept = isSlot(id) ? -1 : selected;
        boolean sent = entries.containsKey(slot) && activate(slot, sentButton, shift);
        // A button of the view does the same after a click, unlike an item that another one can replace.
        if (cell(kept) != null) {
            selected = kept;
        }
        if (!sent && !isSlot(id)) {
            narrateDescription(id);
        }
    }

    private void pickFromInventory(int slot, int button, boolean shift) {
        // The server ignores shift clicks, so those must not close an inventory the player opened.
        if (activate(slot, button, shift) && !shift) {
            pickedBy = mousePress;
            inventoryChoice = null;
            arrange();
        }
    }

    private boolean activate(int slot, int button, boolean shift) {
        ItemStack stack = stack(slot);
        // A packet may have changed the slot since the frame the player reacted to.
        if (pendingSlot >= 0 || minecraft.player.containerMenu != menu || !ItemStack.matches(drawn[slot], stack)
                || stack.isEmpty() && menu.getCarried().isEmpty()) {
            return false;
        }
        Forward forward = settlement(slot, stack) == null
                ? Forward.of(menu.containerId, slot, button, shift)
                : Forward.settle(menu.containerId, slot, button);
        if (forward == null) {
            return false;
        }
        if (opensToday(slot)) {
            return true;
        }
        if (kind != MenuKind.GENERIC && !stack.isEmpty()) {
            pendingSlot = slot;
            pendingStack = stack.copy();
            pendingState = menu.getStateId();
            pendingPickup = forward.type() == ClickType.PICKUP;
            pendingTicks = 0;
        }
        selected = -1;
        landing = slot == serverPage(true) ? 1 : slot == serverPage(false) ? -1 : 0;
        lastSent = slot;
        sentPress = mousePress;
        turning = landing != 0;
        trackSent(slot);
        if (kind == MenuKind.ECONOMY && roleTitle.equals(ACCEPT_FLIP_TITLE) && slot == ACCEPT_SLOT) {
            acceptSent = true;
            hideCoins(true);
        }
        minecraft.gameMode.handleInventoryMouseClick(
                forward.containerId(), forward.slot(), forward.button(), forward.type(), minecraft.player);
        MenuEntry entry = entries.get(slot);
        if (entry != null && entry.role() != MenuKind.Role.CARD) {
            showPage(landing == 0 ? 0 : page);
        }
        refresh();
        return true;
    }

    // Called right before the click goes out, so a press that sends nothing never counts.
    private void trackSent(int slot) {
        MenuEntry chosen = entries.get(slot);
        if (chosen == null) {
            return;
        }
        String name = MenuPainter.clean(chosen.name());
        if (listing != null && isAmount(chosen)) {
            Motion.chose(listing, name);
        } else if (wardrobe()) {
            // The dressing room has no confirmation menu: the armed cosmetic says so in its last line.
            if (MenuPainter.clean(chosen.lore()).endsWith("Click again to confirm")) {
                Motion.asked(Motion.Question.cosmetic(menu.containerId, name));
            }
        } else if (name.equals("Confirm")) {
            Motion.asked(CONFIRMATIONS.contains(roleTitle) ? Motion.Question.deal(menu.containerId, entries.get(DEAL_ITEM))
                    : Motion.Question.other(menu.containerId, roleTitle));
        }
    }

    private static boolean isAmount(MenuEntry entry) {
        return entry.role() == MenuKind.Role.CARD && entry.slot() != LISTING_ITEM;
    }

    @Nullable
    private HubLayout.Rect amountArea(String name) {
        return entries.values().stream().filter(entry -> isAmount(entry) && MenuPainter.clean(entry.name()).equals(name))
                .map(entry -> cell(entry.slot())).filter(Objects::nonNull)
                .map(cell -> new HubLayout.Rect(cell.x(), cell.y(), cell.width(), cell.height())).findFirst().orElse(null);
    }

    // Today shows the same challenges, so the menu with only those is for servers without it.
    private boolean opensToday(int slot) {
        if (kind != MenuKind.LEVELING || !roleTitle.equals(LEVEL_TITLE) || slot != CHALLENGES_SLOT
                || !label(slot).equals("Daily Challenges")) {
            return false;
        }
        if (Network.request(Tab.TODAY)) {
            openHub(Tab.TODAY);
            return true;
        }
        ClientPacketListener connection = minecraft.getConnection();
        if (connection == null || !HubContent.canOpen(connection.getCommands().getRoot(), Actions.Menu.TODAY)) {
            return false;
        }
        ClientUi.openMenu(Actions.Menu.TODAY.command());
        return true;
    }

    // Reached only through the inherited keyboard shortcuts, which make no sense on recognized menus.
    @Override
    protected void slotClicked(@Nullable Slot slot, int slotId, int mouseButton, ClickType type) {
        if (kind == MenuKind.GENERIC && minecraft.player.containerMenu == menu) {
            super.slotClicked(slot, slotId, mouseButton, type);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refresh();
        Motion.frame();
        if (!entries.isEmpty()) {
            Motion.page(List.of(kind, roleTitle, turns));
        }
        if (popup.isEmpty()) {
            renderMenu(g, mouseX, mouseY, partialTick);
        } else {
            // Nothing below the popup may react to the mouse.
            renderMenu(g, NOWHERE, NOWHERE, partialTick);
            renderPopup(g, mouseX, mouseY, partialTick);
        }
    }

    private void renderMenu(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font font = UiFonts.select(this.font);
        MenuLayout.Cell pointed = selected >= 0 ? cell(selected) : cellAt(mouseX, mouseY);
        int target = pointed == null ? -1 : selected >= 0 ? selected : slotAt(pointed, mouseX, mouseY);
        hoveredSlot = isSlot(target) ? menu.getSlot(target) : null;
        renderBackground(g, mouseX, mouseY, partialTick);
        Motion.Scope opening = Motion.content(g, shell);
        if (!hidesCoins && settingsButton.isFocused()) {
            outline(g, shell.settingsArea(font::width));
        }
        if (toolbarHeight() > 0) {
            Ui.text(g, font, heading(), headingArea, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.TEXT);
        }
        Motion.showing(menu.containerId, listing, this::amountArea);
        if (!entries.isEmpty()) {
            if (custom != null) {
                custom.draw(g, font, this::stack, target);
            } else if (wardrobe()) {
                dressRoom.draw(g, font, mouseX, mouseY, ClientUi.header());
            }
        }
        if (search.isFocused() && searchFrame != null) {
            outline(g, searchFrame);
        }
        for (Renderable renderable : renderables) {
            renderable.render(g, mouseX, mouseY, partialTick);
        }
        renderPager(g, font);
        if (custom == null) {
            renderCells(g, font, pointed, mouseX, mouseY);
        }
        renderDock(g, pointed);
        renderPicked(g);
        renderNotice(g);
        boolean byKeyboard = selected >= 0 && pointed != null;
        if (byKeyboard) {
            g.pose().pushPose();
            g.pose().translate(0, 0, SELECTION_Z);
            g.renderOutline(pointed.x() - 1, pointed.y() - 1, pointed.width() + 2, pointed.height() + 2, UiPalette.CYAN);
            g.pose().popPose();
        }
        opening.close();
        if (Motion.panelShown() < 1) {
            return;
        }
        Motion.overlay(g, font);

        int tooltipX = byKeyboard ? pointed.x() + pointed.width() / 2 : mouseX;
        int tooltipY = byKeyboard ? pointed.y() + pointed.height() : mouseY;
        int item = custom == null ? target : custom.tooltipSlot(target);
        boolean itemText = isSlot(item) && (custom == null || !custom.ownTooltip(item));
        List<String> description = pointed == null || itemText ? List.of() : description(target);
        ItemStack carried = pendingSlot < 0 ? menu.getCarried() : ItemStack.EMPTY;
        OfferTooltip.Card offer = pointed == null || custom == null || hasShiftDown() ? null : custom.offerCard(target, this::stack);
        if (!carried.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 232);
            g.renderItem(carried, mouseX - 8, mouseY - 8);
            g.renderItemDecorations(font, carried, mouseX - 8, mouseY - 8);
            g.pose().popPose();
        } else if (offer != null && !stack(offer.slot()).isEmpty()) {
            ItemStack stack = stack(offer.slot());
            OfferTooltip.draw(g, font, offer, stack, OfferTooltip.mod(stack),
                    new HubLayout.Rect(pointed.x(), pointed.y(), pointed.width(), pointed.height()), tooltipX, width, height);
        } else if (pointed != null && itemText && !stack(item).isEmpty()) {
            ItemStack stack = stack(item);
            g.renderTooltip(font, tooltip(item, stack), stack.getTooltipImage(), stack, tooltipX, tooltipY);
        } else if (!description.isEmpty()) {
            renderDescription(g, font, description, pointed, tooltipX, tooltipY);
        } else if (searchItem() instanceof SearchItem finder && overSearch(mouseX, mouseY)) {
            List<Component> lines = new ArrayList<>(getTooltipFromContainerItem(stack(finder.slot())));
            lines.add(Component.literal("Typing filters this page, Enter searches all " + finder.scope()).withColor(UiPalette.CYAN));
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    private void renderDescription(GuiGraphics g, Font font, List<String> description, MenuLayout.Cell pointed, int x, int y) {
        List<Component> lines = description.stream().<Component>map(Component::literal).toList();
        HubLayout.Rect question = teleportQuestion();
        if (question == null) {
            g.renderComponentTooltip(font, lines, x, y);
        } else {
            renderClearOf(question, g, font, lines, pointed);
        }
    }

    private void renderClearOf(HubLayout.Rect question, GuiGraphics g, Font font, List<Component> lines, MenuLayout.Cell pointed) {
        int center = pointed.x() + pointed.width() / 2;
        int below = Math.max(question.bottom(), pointed.y() + pointed.height()) + TIP_OFFSET;
        List<FormattedCharSequence> wide = split(font, lines, width - 2 * TIP_FRAME);
        if (below + tipHeight(wide) + TIP_FRAME <= height) {
            g.renderTooltip(font, wide, (screenWidth, screenHeight, middle, top, tipWidth, tipHeight) ->
                    new Vector2i(tipLeft(middle, tipWidth, screenWidth), top), center, below);
            return;
        }
        // The price is right above the buttons, so the space beside them comes first.
        int beside = question.x() - TIP_OFFSET;
        if (beside - TIP_FRAME >= LEAST_TIP_WIDTH) {
            g.renderTooltip(font, split(font, lines, beside - TIP_FRAME), (screenWidth, screenHeight, right, bottom, tipWidth, tipHeight) ->
                    new Vector2i(right - tipWidth, Math.max(TIP_FRAME, bottom - tipHeight)), beside, question.bottom() - TIP_FRAME);
            return;
        }
        g.renderTooltip(font, wide, (screenWidth, screenHeight, middle, bottom, tipWidth, tipHeight) ->
                new Vector2i(tipLeft(middle, tipWidth, screenWidth), Math.max(TIP_FRAME, bottom - tipHeight)), center, question.y() - TIP_OFFSET);
    }

    /** Around both buttons of an open teleport confirmation. */
    @Nullable
    private HubLayout.Rect teleportQuestion() {
        MenuLayout.Cell confirm = custom == rtpView ? cell(RtpView.CONFIRM) : null;
        MenuLayout.Cell cancel = custom == rtpView ? cell(RtpView.CANCEL) : null;
        if (confirm == null || cancel == null) {
            return null;
        }
        int left = Math.min(confirm.x(), cancel.x());
        int top = Math.min(confirm.y(), cancel.y());
        int right = Math.max(confirm.x() + confirm.width(), cancel.x() + cancel.width());
        int bottom = Math.max(confirm.y() + confirm.height(), cancel.y() + cancel.height());
        return new HubLayout.Rect(left, top, right - left, bottom - top);
    }

    private static List<FormattedCharSequence> split(Font font, List<Component> lines, int room) {
        return lines.stream().flatMap(line -> line.getString().isEmpty() ? Stream.of(FormattedCharSequence.EMPTY)
                : font.split(line, Math.max(1, room)).stream()).toList();
    }

    // The height that the game gives a tooltip of only text.
    private static int tipHeight(List<FormattedCharSequence> lines) {
        return lines.size() == 1 ? 8 : 10 * lines.size();
    }

    private static int tipLeft(int middle, int tipWidth, int screenWidth) {
        return Math.max(TIP_FRAME, Math.min(middle - tipWidth / 2, screenWidth - TIP_FRAME - tipWidth));
    }

    private List<String> description(int id) {
        return custom == null ? List.of() : custom.describe(id, this::stack);
    }

    private boolean narrateDescription(int id) {
        List<String> description = description(id);
        if (!description.isEmpty()) {
            minecraft.getNarrator().sayNow(String.join(". ", description));
        }
        return !description.isEmpty();
    }

    private static void outline(GuiGraphics g, HubLayout.Rect area) {
        g.renderOutline(area.x(), area.y(), area.width(), area.height(), UiPalette.CYAN);
    }

    private void renderCells(GuiGraphics g, Font font, @Nullable MenuLayout.Cell pointed, int mouseX, int mouseY) {
        List<MenuEntry> shown = ordered();
        for (MenuLayout.Cell cell : layout.cells()) {
            MenuPainter.draw(g, font, kind, entries.get(cell.slot()), cell, stack(cell.slot()), cell.equals(pointed), shown);
        }
        if (roleTitle.equals(TODAY_TITLE) && kind == MenuKind.LEVELING) {
            MenuPainter.drawTodayHeader(g, font, shown, layout.cells());
        }
        for (MenuLayout.Cell cell : layout.cells()) {
            MenuExtras.draw(g, font, kind, shown, cell, mouseX, mouseY);
        }
    }

    private void renderPager(GuiGraphics g, Font font) {
        if (layout.pager() != null) {
            Ui.pager(g, font, pagerStrip(layout.pager()), pageLabel(page, layout.pages(), serverPage(false) >= 0, serverPage(true) >= 0),
                    previous.active, next.active, previous.isHoveredOrFocused(), next.isHoveredOrFocused());
        }
    }

    private void renderPopup(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        HubLayout.Rect area = popupArea();
        g.pose().pushPose();
        g.pose().translate(0, 0, POPUP_Z);
        g.fill(area.x(), area.y(), area.right(), area.bottom(), UiPalette.PANEL_BOTTOM);
        g.renderOutline(area.x(), area.y(), area.width(), area.height(), UiPalette.BORDER);
        for (FlatButton choice : popup) {
            choice.render(g, mouseX, mouseY, partialTick);
        }
        g.pose().popPose();
    }

    private HubLayout.Rect popupArea() {
        FlatButton first = popup.getFirst();
        return new HubLayout.Rect(first.getX() - POPUP_PADDING, first.getY() - POPUP_PADDING, first.getWidth() + 2 * POPUP_PADDING,
                popup.getLast().getBottom() - first.getY() + 2 * POPUP_PADDING);
    }

    private void openSettings() {
        selected = -1;
        setFocused(null);
        Font font = UiFonts.select(this.font);
        int width = Math.max(Ui.Button.SMALL.width(font, null, CLASSIC), Ui.Button.SMALL.width(font, null, CONFIG));
        int x = shell.settingsArea(font::width).right() - POPUP_PADDING - width;
        int y = shell.y() + ModalShell.NAV_HEIGHT + POPUP_PADDING;
        popup = List.of(
                new FlatButton(x, y, width, CLASSIC, CLASSIC, () -> ClientUi.showClassic(menu, title)),
                new FlatButton(x, y + FlatButton.HEIGHT + GAP, width, CONFIG, CONFIG, this::openConfig));
    }

    // The server must see the menu close, because the settings screen does not return to it.
    private void openConfig() {
        minecraft.player.closeContainer();
        minecraft.setScreen(new BetterUiConfigScreen(null));
    }

    private void clickPopup(double x, double y, int button) {
        if (!popupArea().contains(x, y)) {
            popup = List.of();
            return;
        }
        for (FlatButton choice : popup) {
            if (choice.mouseClicked(x, y, button)) {
                return;
            }
        }
    }

    private void popupKey(int keyCode) {
        switch (keyCode) {
            case InputConstants.KEY_TAB -> focusChoice(hasShiftDown() ? -1 : 1);
            case InputConstants.KEY_DOWN -> focusChoice(1);
            case InputConstants.KEY_UP -> focusChoice(-1);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE -> {
                if (!activateHeld) {
                    activateHeld = true;
                    popup.stream().filter(FlatButton::isFocused).findFirst().ifPresent(FlatButton::onPress);
                }
            }
            default -> {
            }
        }
    }

    private void focusChoice(int step) {
        int focused = IntStream.range(0, popup.size()).filter(index -> popup.get(index).isFocused()).findFirst().orElse(-1);
        int target = focused < 0 ? 0 : Math.floorMod(focused + step, popup.size());
        for (int index = 0; index < popup.size(); index++) {
            popup.get(index).setFocused(index == target);
        }
        minecraft.getNarrator().sayNow(popup.get(target).getMessage());
    }

    private List<Component> tooltip(int slot, ItemStack stack) {
        List<Component> lines = new ArrayList<>(getTooltipFromContainerItem(shown(slot, stack)));
        Component owner = slot < topSlots ? owner(slot) : null;
        if (owner != null) {
            lines.add(Math.min(1, lines.size()), owner);
        }
        return lines;
    }

    // The shell dims the world itself.
    @Override
    public void renderTransparentBackground(GuiGraphics g) {
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        Font font = UiFonts.select(this.font);
        g.fill(0, 0, width, height, ModalShell.DIM);
        try (Motion.Scope opening = Motion.window(g, shell)) {
            shell.drawWindow(g, font, activeTab(kind, roleTitle), mouseX, mouseY, !hidesCoins);
        }
    }

    private void renderDock(GuiGraphics g, @Nullable MenuLayout.Cell pointed) {
        Font font = UiFonts.select(this.font);
        for (MenuLayout.Cell cell : dock) {
            ItemStack stack = stack(cell.slot());
            boolean hovered = cell.equals(pointed);
            ShopArt.slot(g, font, new HubLayout.Rect(cell.x(), cell.y(), SLOT, SLOT), stack, 0,
                    hovered ? UiPalette.HOVER : UiPalette.BACKDROP, hovered ? UiPalette.CYAN : UiPalette.BORDER, COUNT_COLOR);
        }
    }

    // Only a picture in the space that the inventory leaves free: no cell, so nothing to click or point at.
    private void renderPicked(GuiGraphics g) {
        if (custom != sellView && custom != createOrderView || viewHoldsInventory() || dock.isEmpty() || !docksLeft() || needsItem()) {
            return;
        }
        int top = dock.getLast().y() + SLOT;
        int room = shell.content().bottom() - top;
        int size = 16 * PICKED_SCALE;
        if (room < size + 2 * PICKED_SPACE) {
            return;
        }
        Font font = UiFonts.select(this.font);
        ItemStack picked = stack(FORM_ITEM_SLOT);
        int middle = dock.getFirst().x() + DOCK_WIDTH / 2;
        int y = top + (room - size - PICKED_SPACE) / 2;
        ShopArt.item(g, font, picked, middle - size / 2, y, PICKED_SCALE, 0, 0);
        Ui.text(g, font, picked.getHoverName().getString(), new HubLayout.Rect(middle - DOCK_WIDTH / 2, y + size + GAP, DOCK_WIDTH, Ui.LINE),
                Ui.Type.BODY, Ui.Align.CENTER, UiPalette.TEXT);
    }

    private void renderNotice(GuiGraphics g) {
        String notice;
        if (!received) {
            notice = "Loading...";
        } else if (entries.isEmpty()) {
            notice = "This menu is empty";
        } else if (kind == MenuKind.RTP && layout.cells().isEmpty()) {
            notice = "Unrecognized RTP menu";
        } else {
            return;
        }
        Font font = UiFonts.select(this.font);
        int bottom = contentHeight() - MenuLayout.MARGIN;
        g.drawString(font, notice, shell.x() + leftOfContent() + (contentWidth() - font.width(notice)) / 2,
                shell.y() + toolbarHeight() + (MenuLayout.TOP + bottom - font.lineHeight) / 2, UiPalette.MUTED, false);
    }

    private boolean isCard(MenuLayout.Cell cell) {
        return entries.get(cell.slot()) instanceof MenuEntry entry && entry.role() == MenuKind.Role.CARD;
    }

    private boolean focusable(MenuLayout.Cell cell) {
        return custom == null || custom.focusable(cell.slot());
    }

    // The inherited mouse handling hit-tests vanilla slot positions, so none of it may run here.
    @Override
    public boolean mouseClicked(double x, double y, int button) {
        selected = -1;
        if (finishesDoubleClick(x, y) || finishesPick(x, y)) {
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            Motion.press(x, y);
        }
        if (!popup.isEmpty()) {
            clickPopup(x, y, button);
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && shell.click(x, y, this::onClose, this::openSettings, !hidesCoins)) {
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && searchItem() == MARKET_SEARCH && overSearch(x, y)) {
            activate(MARKET_SEARCH.slot(), button, false);
            return true;
        }
        if (overSearch(x, y)) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                setFocused(search);
                setDragging(true);
                search.onClick(x, y);
            }
            return true;
        }
        setFocused(null);
        MousePress press = new MousePress(roleTitle, x, y, Util.getMillis());
        mousePress = press;
        boolean onWidget = List.copyOf(children()).stream().anyMatch(child -> child.mouseClicked(x, y, button));
        mousePress = null;
        if (onWidget) {
            return true;
        }
        if (wardrobe()) {
            if (!entries.isEmpty()) {
                dress(dressRoom.click(x, y, button));
            }
            return true;
        }
        MenuLayout.Cell cell = cellAt(x, y);
        if (cell != null) {
            mousePress = press;
            press(slotAt(cell, x, y), button, hasShiftDown());
            mousePress = null;
        }
        return true;
    }

    // The dressing room names at most one slot per input, and the server only expects a plain click on it.
    private void dress(int slot) {
        placeSearch();
        if (slot >= 0) {
            activate(slot, 0, false);
        }
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dragX, double dragY) {
        return isDragging() && getFocused() != null && getFocused().mouseDragged(x, y, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        setDragging(false);
        return getFocused() != null && getFocused().mouseReleased(x, y, button);
    }

    @Override
    public void mouseMoved(double x, double y) {
        selected = -1;
        super.mouseMoved(x, y);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (scrollY != 0 && popup.isEmpty()) {
            if (wardrobe()) {
                dressRoom.scroll(scrollY);
            } else {
                turn(scrollY > 0 ? -1 : 1);
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_ESCAPE) {
            escape();
            return true;
        }
        if (!popup.isEmpty()) {
            popupKey(keyCode);
            return true;
        }
        if (search.isFocused()) {
            return typed(keyCode, scanCode, modifiers);
        }
        if (wardrobe() && dressRoomKey(keyCode)) {
            return true;
        }
        switch (keyCode) {
            case InputConstants.KEY_F -> {
                if (hasControlDown()) {
                    if (search.visible) {
                        selected = -1;
                        setFocused(search);
                    }
                    return true;
                }
            }
            case InputConstants.KEY_PAGEUP -> {
                turnOrAskServer(-1);
                return true;
            }
            case InputConstants.KEY_PAGEDOWN -> {
                turnOrAskServer(1);
                return true;
            }
            case InputConstants.KEY_LEFT -> {
                return select(-1, 0);
            }
            case InputConstants.KEY_RIGHT -> {
                return select(1, 0);
            }
            case InputConstants.KEY_UP -> {
                return select(0, -1);
            }
            case InputConstants.KEY_DOWN -> {
                return select(0, 1);
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE -> {
                if (getFocused() == null) {
                    // Key repeat must not confirm a purchase twice.
                    if (selected >= 0 && !activateHeld) {
                        activateHeld = true;
                        MenuLayout.Cell chosen = cell(selected);
                        if (chosen != null) {
                            Motion.press(chosen.x() + chosen.width() / 2.0, chosen.y() + chosen.height() / 2.0);
                        }
                        press(selected, hasControlDown() ? 1 : 0, hasShiftDown());
                    }
                    return true;
                }
            }
            default -> {
            }
        }
        boolean handled = super.keyPressed(keyCode, scanCode, modifiers);
        // The key that opened the popup must not also pick a choice by repeating.
        activateHeld |= !popup.isEmpty();
        return handled;
    }

    private boolean dressRoomKey(int keyCode) {
        switch (keyCode) {
            case InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT, InputConstants.KEY_UP, InputConstants.KEY_DOWN -> moveInRoom(keyCode);
            case InputConstants.KEY_PAGEUP -> dressRoom.scroll(1);
            case InputConstants.KEY_PAGEDOWN -> dressRoom.scroll(-1);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE -> {
                if (getFocused() != null) {
                    return false;
                }
                // Key repeat must not confirm a purchase twice.
                if (!activateHeld && !entries.isEmpty()) {
                    activateHeld = true;
                    dress(dressRoom.enter());
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void moveInRoom(int keyCode) {
        setFocused(null);
        if (!entries.isEmpty()) {
            dressRoom.key(keyCode);
            placeSearch();
        }
    }

    static int backSlot(String title, List<MenuEntry> entries) {
        if (TOP_TABS.contains(title)) {
            return -1;
        }
        return entries.stream()
                .filter(entry -> entry.role() == MenuKind.Role.CONTROL)
                .filter(entry -> entry.name().equals("Back") || entry.name().equals("Back to lobby"))
                .mapToInt(MenuEntry::slot)
                .findFirst().orElse(-1);
    }

    static String activeTab(MenuKind kind, String title) {
        return switch (kind) {
            case SHOP, ECONOMY -> "Shop";
            case LEVELING -> title.equals(WARDROBE_TITLE) ? WARDROBE_TITLE : TODAY_TITLE;
            case RTP -> "RTP";
            case LIMITS -> "Limits";
            case DAILY -> TODAY_TITLE;
            case GENERIC -> "";
        };
    }

    // Key repeat must not close the parent view right after going back to it.
    private void escape() {
        if (escapeHeld) {
            return;
        }
        escapeHeld = true;
        if (!popup.isEmpty()) {
            popup = List.of();
            return;
        }
        if (wardrobe() && leaveDrawerOrSearch()) {
            return;
        }
        leave();
    }

    private void leave() {
        int back = backSlot(roleTitle, ordered());
        if (back >= 0 && minecraft.player.containerMenu == menu) {
            activate(back, 0, false);
        } else if (!hidesCoins && Network.request(Tab.OVERVIEW)) {
            openHub(Tab.OVERVIEW);
        } else {
            onClose();
        }
    }

    private void openHub(Tab tab) {
        ClientUi.open(tab);
        if (mousePress != null && minecraft.screen instanceof BetterUiScreen hub) {
            hub.openedBy(mousePress);
        }
    }

    private boolean leaveDrawerOrSearch() {
        if (dressRoom.escape()) {
            placeSearch();
            return true;
        }
        if (!search.isFocused() && query.isEmpty()) {
            return false;
        }
        setFocused(null);
        search.setValue("");
        return true;
    }

    private void leaveSearch() {
        if (wardrobe()) {
            moveInRoom(InputConstants.KEY_DOWN);
        } else {
            select(0, 1);
        }
    }

    private boolean typed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case InputConstants.KEY_TAB -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
            case InputConstants.KEY_DOWN -> {
                if (wardrobe()) {
                    search.keyPressed(keyCode, scanCode, modifiers);
                } else {
                    select(0, 1);
                }
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                boolean repeated = activateHeld;
                activateHeld = true;
                SearchItem item = searchItem();
                if (item == null || query.isBlank()) {
                    leaveSearch();
                } else if (!repeated && serverSearch == null && activate(item.slot(), 0, false)) {
                    serverSearch = new ServerSearch(query.strip());
                }
            }
            // Always consumed, otherwise typing the inventory key would close the menu.
            default -> search.keyPressed(keyCode, scanCode, modifiers);
        }
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER || keyCode == InputConstants.KEY_SPACE) {
            activateHeld = false;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) {
            escapeHeld = false;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    // Between a card and the stall beside it, a button above or below the card can have its middle a little further that way.
    private boolean inReach(MenuLayout.Cell from, MenuLayout.Cell cell, int stepX) {
        return custom != shopView || stepX == 0
                || (stepX < 0 ? cell.x() + cell.width() <= from.x() : cell.x() >= from.x() + from.width());
    }

    private boolean select(int stepX, int stepY) {
        setFocused(null);
        MenuLayout.Cell from = selected < 0 ? null : cell(selected);
        MenuLayout.Cell best = null;
        if (from == null) {
            List<MenuLayout.Cell> stops = layout.cells().stream().filter(this::focusable).toList();
            best = stops.stream().filter(this::isCard).findFirst().orElse(stops.isEmpty() ? null : stops.getFirst());
        } else {
            int bestCost = Integer.MAX_VALUE;
            for (MenuLayout.Cell cell : targets().stream().filter(this::focusable).filter(target -> inReach(from, target, stepX)).toList()) {
                int dx = cell.x() + cell.width() / 2 - from.x() - from.width() / 2;
                int dy = cell.y() + cell.height() / 2 - from.y() - from.height() / 2;
                int forward = dx * stepX + dy * stepY;
                int sideways = Math.abs(dx * stepY) + Math.abs(dy * stepX);
                int cost = forward + 3 * sideways;
                if (forward > 0 && cost < bestCost) {
                    bestCost = cost;
                    best = cell;
                }
            }
        }
        if (best != null) {
            selected = best.slot();
            if (!narrateDescription(selected) && isSlot(selected)) {
                minecraft.getNarrator().sayNow(Component.literal(stack(selected).isEmpty() ? "Empty slot" : label(selected)));
            }
        }
        return true;
    }
}
