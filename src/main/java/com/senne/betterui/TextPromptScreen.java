package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;

// Servers ask for text with an anvil: renaming its item types, and taking the result confirms.
final class TextPromptScreen extends Screen {
    private static final Ask NAME = new Ask(Answer.TEXT, "", "");
    private static final Ask SEARCH = new Ask(Answer.SEARCH, "", "");
    private static final Ask PURCHASE_PRICE = new Ask(Answer.MONEY, "A buyer gets", "and pays");
    private static final Ask ITEM_PRICE = new Ask(Answer.MONEY, "For one item", "the price is");
    private static final Ask PURCHASE_SIZE = count("A buyer gets");
    private static final Ask PURCHASES = new Ask(Answer.COUNT, "You buy", "this many times");
    private static final Map<String, Ask> ASKS = Map.ofEntries(
            Map.entry("Search", SEARCH),
            Map.entry("Search destinations", SEARCH),
            Map.entry("Shop name", NAME),
            Map.entry("Admin shop name", NAME),
            Map.entry("Quantity", count("You order")),
            Map.entry("Unit price", ITEM_PRICE),
            Map.entry("New unit price", ITEM_PRICE),
            Map.entry("Price per item", ITEM_PRICE),
            Map.entry("Price per purchase", PURCHASE_PRICE),
            Map.entry("Items per purchase", PURCHASE_SIZE),
            Map.entry("Buy how many?", count("You buy")),
            Map.entry("Sell how many?", count("You sell")),
            Map.entry("Restock how many?", count("You add")),
            Map.entry("Withdraw how many?", count("You take back")),
            Map.entry("Stock", count("In stock")),
            Map.entry("Put in stock", count("In stock")),
            Map.entry("Buyback price", new Ask(Answer.MONEY, "For one item", "the shop pays")),
            Map.entry("Buyback budget", new Ask(Answer.MONEY, "To buy back", "the shop spends up to")),
            Map.entry("Stake amount", new Ask(Answer.MONEY, "", "")),
            Map.entry("Your coins", new Ask(Answer.MONEY, "", "")));
    private static final Pattern PURCHASES_TITLE = Pattern.compile("How many times (\\d+) items\\?");
    private static final Pattern PRICE_TITLE = Pattern.compile("Price for (\\d+) items?");
    private static final Pattern SIZE_TITLE = Pattern.compile("Items for .*\\d.*");
    private static final String REPAIR_TITLE = "container.repair";
    private static final String HINT = "Enter to confirm, Esc to cancel";

    // The menus of the shop that show the item in question in slot 4.
    private static final Set<String> ITEM_MENUS = Set.of("Sell an item", "New buy order", "Manage listing", "Listing",
            "Sell to buy order", "New admin listing", "Edit admin listing");
    private static final int ITEM_SLOT = 4;
    private static final String NO_ITEM = "Choose an item";
    private static final String MANAGE_LISTING = "Manage listing";
    private static final int PRICE_SLOT = 16;
    private static final Pattern NOW = Pattern.compile("Now: (.+)(?: each| for \\d+ items?)");
    private static final Pattern MONEY = Pattern.compile("(\\D*)(\\d(?:.*\\d)?)(\\D*)");
    private static final Pattern ONE = Pattern.compile("1(?:[.,]0+)?");

    private static final int GLYPH = 8;
    private static final int CAPITAL = 7;
    private static final int GAP = 6;
    private static final int NOTE_LINES = 2;
    private static final int LINE = 9;
    private static final int ROOMY = 300;
    private static final int COMPACT = 220;
    private static final int LEAST_WIDTH_WITH_ITEM = 300;
    private static final int MAX_ALONE = 420;
    private static final int TALL_CARD = 150;
    private static final int ITEM_SIZE = 16;
    private static final float[] INPUT_SCALES = {4, 3, 2, 1.5F, 1};
    private static final float[] NAME_SCALES = {2, 1.5F, 1};
    private static final int DASH = 6;
    private static final int DASH_STEP = 9;
    private static final int ARROW = 14;
    private static final int GLOW_Z = 210;
    private static final int FRONT_Z = 150;
    private static final int COUNT_Z = 400;

    private enum Answer {
        MONEY, COUNT, TEXT, SEARCH
    }

    // What stands above the item and above the answer.
    private record Ask(Answer answer, String item, String amount) {
    }

    // Only what the menu that asked really showed; empty without it.
    private record Context(String tab, ItemStack item, String now) {
        private static final Context NONE = new Context("", ItemStack.EMPTY, "");
    }

    private final AnvilMenu menu;
    private final Ask ask;
    private final Context context;
    private String text;
    private boolean ready;
    private boolean enterHeld;
    private ModalShell shell;
    private HubLayout.Rect box;
    private HubLayout.Rect itemCard;
    private HubLayout.Rect inputCard;
    private HubLayout.Rect inputFrame;
    private float inputScale;
    private EditBox input;
    private FlatButton confirm;
    private FlatButton cancel;
    // Only set while a click runs, so a menu opened by the keyboard does not wait for a second click.
    @Nullable
    private NativeMenuScreen.MousePress clicking;

    TextPromptScreen(AnvilMenu menu, Component title) {
        this(menu, title, "");
        ready = false;
    }

    TextPromptScreen(AnvilMenu menu, Component title, String text) {
        super(title);
        this.menu = menu;
        this.ask = ask(title.getString());
        this.context = context(Minecraft.getInstance().screen, title.getString());
        this.text = text;
        this.ready = true;
        // The key press that opened the prompt must not confirm it as well.
        long window = Minecraft.getInstance().getWindow().getWindow();
        this.enterHeld = InputConstants.isKeyDown(window, InputConstants.KEY_RETURN)
                || InputConstants.isKeyDown(window, InputConstants.KEY_NUMPADENTER);
    }

    static boolean replaces(AnvilScreen anvil, @Nullable Screen from) {
        if (anvil.getClass() != AnvilScreen.class
                || anvil.getTitle().getContents() instanceof TranslatableContents name && name.getKey().equals(REPAIR_TITLE)
                || isRealAnvil(anvil.getMenu())) {
            return false;
        }
        return ClientUi.isOurs(from) || isPromptTitle(anvil.getTitle().getString());
    }

    static boolean isPromptTitle(String title) {
        return ASKS.containsKey(title) || ask(title) != NAME;
    }

    private static Ask count(String item) {
        return new Ask(Answer.COUNT, item, "this many");
    }

    private static Ask ask(String title) {
        return PURCHASES_TITLE.matcher(title).matches() ? PURCHASES
                : PRICE_TITLE.matcher(title).matches() ? PURCHASE_PRICE
                : SIZE_TITLE.matcher(title).matches() ? PURCHASE_SIZE
                : ASKS.getOrDefault(title, NAME);
    }

    // The menu that asked is still the open screen while this one is made.
    private static Context context(@Nullable Screen from, String question) {
        if (!(from instanceof NativeMenuScreen asking)) {
            return Context.NONE;
        }
        ChestMenu menu = asking.getMenu();
        String title = asking.getTitle().getString();
        String tab = NativeMenuScreen.activeTab(MenuKind.detect(title, menu.getRowCount()), title);
        if (!ITEM_MENUS.contains(title) || ask(question).item().isEmpty()) {
            return new Context(tab, ItemStack.EMPTY, "");
        }
        ItemStack item = menu.getSlot(ITEM_SLOT).getItem();
        boolean real = !item.is(Items.BARRIER) && !item.getHoverName().getString().equals(NO_ITEM);
        return new Context(tab, real ? item.copy() : ItemStack.EMPTY,
                title.equals(MANAGE_LISTING) && PRICE_TITLE.matcher(question).matches() ? priceNow(menu) : "");
    }

    private static String priceNow(ChestMenu menu) {
        return menu.getSlot(PRICE_SLOT).getItem().getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream()
                .map(line -> NOW.matcher(MenuPainter.clean(line.getString()))).filter(Matcher::matches)
                .map(line -> line.group(1)).findFirst().orElse("");
    }

    // The name of the money, unless the server wrote it for a single coin.
    private static String unit(String price) {
        Matcher money = MONEY.matcher(price);
        return money.matches() && !ONE.matcher(money.group(2)).matches() ? (money.group(1) + money.group(3)).strip() : "";
    }

    // How many items the title is about, empty when it does not say.
    private static String amount(String title) {
        for (Pattern pattern : List.of(PURCHASES_TITLE, PRICE_TITLE)) {
            Matcher matcher = pattern.matcher(title);
            if (matcher.matches()) {
                return matcher.group(1);
            }
        }
        return "";
    }

    // A prompt always holds an item to rename, while a real anvil opens empty.
    private static boolean isRealAnvil(AnvilMenu menu) {
        return menu.getStateId() != 0 && !menu.getSlot(AnvilMenu.INPUT_SLOT).hasItem();
    }

    static void type(String text) {
        Minecraft.getInstance().player.connection.send(new ServerboundRenameItemPacket(text));
    }

    static void confirm(AnvilMenu menu) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.gameMode.handleInventoryMouseClick(
                menu.containerId, AnvilMenu.RESULT_SLOT, 0, ClickType.PICKUP, minecraft.player);
    }

    static String error(AnvilMenu menu) {
        ItemStack result = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem();
        return result.is(Items.BARRIER) ? result.getHoverName().getString() : "";
    }

    @Override
    protected void init() {
        shell = ModalShell.of(width, height);
        box = new HubLayout.Rect(shell.x(), shell.y(), shell.width(), shell.height());
        HubLayout.Rect content = shell.content();
        int buttonHeight = content.height() >= ROOMY ? 36 : content.height() >= COMPACT ? 28 : 20;
        int buttonY = content.bottom() - buttonHeight - (content.height() >= ROOMY ? 32 : 0);
        placeCards(content, content.y() + Math.round(GLYPH * titleScale()) + (content.height() >= ROOMY ? 16 : GAP), noteY() - GAP);

        input = addWidget(new EditBox(UiFonts.select(font), 0, 0, 1, GLYPH + 1, title));
        input.setBordered(false);
        input.setMaxLength(AnvilMenu.MAX_NAME_LENGTH);
        input.setTextColor(ask.answer() == Answer.MONEY ? UiPalette.GOLD : UiPalette.TEXT);
        input.setValue(text);
        input.setEditable(ready);
        input.setResponder(this::typed);
        placeInput();

        int confirmWidth = Math.min(258, (content.width() - GAP) * 13 / 20);
        int cancelWidth = confirmWidth * 7 / 13;
        int left = content.x() + (content.width() - confirmWidth - GAP - cancelWidth) / 2;
        confirm = addWidget(new FlatButton(left, buttonY, confirmWidth, "Confirm", "Confirm", this::submit));
        confirm.setHeight(buttonHeight);
        confirm.active = ready;
        cancel = addWidget(new FlatButton(left + confirmWidth + GAP, buttonY, cancelWidth, "Cancel", "Cancel", this::onClose));
        cancel.setHeight(buttonHeight);
    }

    private float titleScale() {
        HubLayout.Rect content = shell.content();
        Font font = UiFonts.select(this.font);
        float[] scales = content.height() >= ROOMY ? new float[] {3, 2, 1.5F, 1}
                : content.height() >= COMPACT ? new float[] {2, 1.5F, 1} : new float[] {1.5F, 1};
        return Math.max(1, ShopArt.scaleFor(font, title.getString(), content.width(), scales));
    }

    private int noteY() {
        HubLayout.Rect content = shell.content();
        int below = content.height() >= ROOMY ? 36 + 32 + 16 : content.height() >= COMPACT ? 28 + GAP : 20 + GAP;
        return content.bottom() - below - NOTE_LINES * LINE;
    }

    private void placeCards(HubLayout.Rect content, int top, int bottom) {
        int cardHeight = bottom - top;
        if (context.item().isEmpty() || content.width() < LEAST_WIDTH_WITH_ITEM) {
            int cardWidth = Math.min(MAX_ALONE, content.width());
            itemCard = null;
            inputCard = new HubLayout.Rect(content.x() + (content.width() - cardWidth) / 2, top, cardWidth, cardHeight);
        } else {
            int itemWidth = content.width() * 38 / 100;
            int lane = content.width() >= 500 ? 72 : 32;
            itemCard = new HubLayout.Rect(content.x(), top, itemWidth, cardHeight);
            inputCard = new HubLayout.Rect(itemCard.right() + lane, top, content.width() - itemWidth - lane, cardHeight);
        }
        boolean tall = cardHeight >= TALL_CARD;
        int inset = tall ? 18 : 8;
        int frameHeight = tall ? 56 : cardHeight >= 100 ? 32 : 26;
        inputFrame = new HubLayout.Rect(inputCard.x() + inset, inputCard.y() + (cardHeight - frameHeight) / 2 - (tall ? 8 : 0),
                inputCard.width() - 2 * inset, frameHeight);
    }

    private int iconScale() {
        return inputFrame.height() >= 50 ? 4 : 2;
    }

    // As large as the whole value allows, so no digit of a price is out of sight.
    private void placeInput() {
        Font font = UiFonts.select(this.font);
        int pad = inputFrame.height() >= 50 ? 16 : 8;
        ShopArt.Icon icon = icon();
        int left = inputFrame.x() + pad + (icon == null ? 0 : icon.width() * iconScale() + pad);
        int inputRoom = penX() - pad - left;
        int tallest = inputFrame.height() - 8;
        inputScale = 1;
        for (float scale : INPUT_SCALES) {
            if (GLYPH * scale <= tallest && (font.width(input.getValue()) + font.width("_")) * scale <= inputRoom) {
                inputScale = scale;
                break;
            }
        }
        input.setX(left);
        input.setY(inputFrame.y() + Math.round((inputFrame.height() - CAPITAL * inputScale) / 2));
        int logical = (int) (inputRoom / inputScale);
        if (input.getWidth() != logical) {
            input.setWidth(logical);
            // Scrolls again for the new width; unlike the other cursor methods this sends nothing.
            int cursor = input.getCursorPosition();
            input.setCursorPosition(0);
            input.setCursorPosition(cursor);
        }
    }

    @Nullable
    private ShopArt.Icon icon() {
        return switch (ask.answer()) {
            case MONEY -> ShopArt.Icon.COIN;
            case SEARCH -> ShopArt.Icon.FIND;
            case COUNT, TEXT -> null;
        };
    }

    private int penScale() {
        return inputFrame.height() >= 50 ? 2 : 1;
    }

    private int penX() {
        return inputFrame.right() - GAP - ShopArt.Icon.PEN.width() * penScale();
    }

    @Override
    protected void setInitialFocus() {
        setFocused(input);
    }

    @Override
    public void tick() {
        if (ready || menu.getStateId() == 0) {
            return;
        }
        if (isRealAnvil(menu)) {
            minecraft.setScreen(new AnvilScreen(menu, minecraft.player.getInventory(), title));
            return;
        }
        ready = true;
        text = menu.getSlot(AnvilMenu.INPUT_SLOT).getItem().getHoverName().getString();
        rebuildWidgets();
        input.setHighlightPos(0);
    }

    private void typed(String value) {
        // Moving the cursor calls this too, also before the server's own text is here.
        if (!ready) {
            return;
        }
        text = value;
        placeInput();
        type(value);
    }

    private void submit() {
        if (ready && minecraft.player.containerMenu == menu) {
            NativeMenuScreen.openingBy(clicking);
            type(text);
            confirm(menu);
        }
    }

    @Override
    public void onClose() {
        NativeMenuScreen.openingBy(clicking);
        minecraft.player.closeContainer();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        clicking = new NativeMenuScreen.MousePress(title.getString(), x, y, Util.getMillis());
        try {
            return click(x, y, button);
        } finally {
            clicking = null;
        }
    }

    private boolean click(double x, double y, int button) {
        boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
        if (left && shell.closeArea(UiFonts.select(font)::width).contains(x, y)) {
            cancel.playDownSound(minecraft.getSoundManager());
            onClose();
            return true;
        }
        boolean handled = true;
        if (inputFrame.contains(x, y)) {
            if (left && ready) {
                input.onClick(input.getX() + Math.max(0, x - input.getX()) / inputScale, y, button);
            }
        } else {
            handled = super.mouseClicked(x, y, button);
        }
        setFocused(input);
        return handled;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (isEnter(keyCode)) {
            if (enterHeld) {
                return true;
            }
            enterHeld = true;
            if (getFocused() == input) {
                submit();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (isEnter(keyCode)) {
            enterHeld = false;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    private static boolean isEnter(int keyCode) {
        return keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Font font = UiFonts.select(this.font);
        g.pose().pushPose();
        g.pose().translate(input.getX(), input.getY(), 0);
        g.pose().scale(inputScale, inputScale, 1);
        g.pose().translate(-input.getX(), -input.getY(), 0);
        input.render(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
        button(g, font, confirm, ready ? ShopArt.Look.PRIMARY : ShopArt.Look.OFF, mouseX, mouseY);
        button(g, font, cancel, ShopArt.Look.QUIET, mouseX, mouseY);
    }

    private static void button(GuiGraphics g, Font font, FlatButton button, ShopArt.Look look, int mouseX, int mouseY) {
        HubLayout.Rect area = new HubLayout.Rect(button.getX(), button.getY(), button.getWidth(), button.getHeight());
        ShopArt.button(g, font, area, null, List.of(button.getMessage().getString()), look, button.isMouseOver(mouseX, mouseY));
        if (button.isFocused()) {
            ShopArt.panel(g, area, 0, UiPalette.TEXT);
        }
    }

    // The tabs only show where the player is: the server answers a closed prompt with the menu that asked.
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font font = UiFonts.select(this.font);
        boolean closing = shell.closeArea(font::width).contains(mouseX, mouseY);
        shell.draw(g, this.font, context.tab(), closing ? mouseX : -1, closing ? mouseY : -1);

        HubLayout.Rect content = shell.content();
        float scale = titleScale();
        String shown = font.plainSubstrByWidth(title.getString(), (int) (content.width() / scale));
        centered(g, font, shown, content, content.y(), scale, UiPalette.TEXT);

        String error = error(menu);
        if (itemCard != null) {
            drawItem(g, font);
            drawLane(g);
        }
        drawAnswer(g, font, !error.isEmpty());

        String note = !error.isEmpty() ? error : ready ? HINT : "Loading...";
        List<FormattedCharSequence> lines = font.split(Component.literal(note), content.width());
        for (int line = 0; line < Math.min(NOTE_LINES, lines.size()); line++) {
            FormattedCharSequence value = lines.get(line);
            g.drawString(font, value, content.x() + (content.width() - font.width(value)) / 2, noteY() + line * LINE,
                    error.isEmpty() ? UiPalette.MUTED : UiPalette.RED, false);
        }
    }

    private void drawItem(GuiGraphics g, Font font) {
        ShopArt.panel(g, itemCard, UiPalette.RAISED, 0);
        boolean tall = itemCard.height() >= TALL_CARD;
        int pad = tall ? 14 : GAP;
        centered(g, font, ask.item(), itemCard, itemCard.y() + pad, 1, UiPalette.MUTED);

        String name = MenuPainter.clean(context.item().getHoverName().getString());
        int room = itemCard.width() - 2 * GAP;
        float nameScale = Math.max(1, ShopArt.scaleFor(font, name, room, tall ? NAME_SCALES : new float[] {1}));
        int nameY = itemCard.bottom() - pad - Math.round(GLYPH * nameScale);
        centered(g, font, font.plainSubstrByWidth(name, room), itemCard, nameY, nameScale, UiPalette.TEXT);

        String amount = amount(title.getString());
        boolean several = !amount.isEmpty() && !amount.equals("1");
        int top = itemCard.y() + pad + GLYPH + 2;
        int space = nameY - 2 - top;
        int scale = Math.clamp(Math.min(space / (several ? ITEM_SIZE + 3 : ITEM_SIZE),
                room / (several ? 2 * ITEM_SIZE : ITEM_SIZE)), 1, 5);
        int size = ITEM_SIZE * scale;
        int middle = itemCard.x() + itemCard.width() / 2;
        int itemX = middle - size / 2;
        int itemY = top + (space - size - (several ? 3 * scale : 0)) / 2;
        if (several) {
            for (int side : new int[] {-8, 8}) {
                ShopArt.item(g, font, context.item(), itemX + side * scale, itemY + 3 * scale, scale, 0.5F, UiPalette.RAISED);
            }
        }
        // The light lies over the dimmed items, or their shade would cut squares out of it.
        g.pose().pushPose();
        g.pose().translate(0, 0, several ? GLOW_Z : 0);
        ShopArt.glow(g, middle, itemY + size / 2, Math.min(70, Math.min(itemCard.width(), itemCard.height()) / 2 - 8), UiPalette.CYAN);
        g.pose().popPose();
        g.pose().pushPose();
        g.pose().translate(0, 0, FRONT_Z);
        ShopArt.item(g, font, context.item(), itemX, itemY, scale, 0, 0);
        g.pose().popPose();
        if (several) {
            String count = "x" + amount;
            float countScale = Math.max(1, ShopArt.scaleFor(font, count, room, tall ? 3 : 2, 1.5F, 1));
            g.pose().pushPose();
            g.pose().translate(0, 0, COUNT_Z);
            ShopArt.text(g, font, count, itemCard.right() - GAP - Math.round(font.width(count) * countScale),
                    nameY - 2 - Math.round(GLYPH * countScale), countScale, UiPalette.TEXT);
            g.pose().popPose();
        }
    }

    private void drawLane(GuiGraphics g) {
        int gap = inputCard.x() - itemCard.right();
        int left = itemCard.right() + gap / 6;
        int right = inputCard.x() - gap / 6;
        int y = inputFrame.y() + inputFrame.height() / 2;
        for (int x = left; x + DASH <= right - ARROW; x += DASH_STEP) {
            g.fill(x, y - 2, x + DASH, y + 2, UiPalette.CYAN);
        }
        CounterArt.arrow(g, new HubLayout.Rect(right - ARROW, y - ARROW / 2, ARROW, ARROW), UiPalette.CYAN, false);
    }

    private void drawAnswer(GuiGraphics g, Font font, boolean wrong) {
        ShopArt.panel(g, inputCard, UiPalette.RAISED, 0);
        boolean tall = inputCard.height() >= TALL_CARD;
        boolean money = ask.answer() == Answer.MONEY;
        if (itemCard != null) {
            centered(g, font, ask.amount(), inputCard, inputCard.y() + (tall ? 14 : GAP), 1, UiPalette.MUTED);
        }
        ShopArt.glow(g, inputCard.x() + inputCard.width() / 2, inputFrame.y() + inputFrame.height() / 2,
                Math.min(84, Math.min(inputCard.width(), inputCard.height()) / 2 - 8), money ? UiPalette.GOLD : UiPalette.CYAN);

        int outline = wrong ? UiPalette.RED : input.isFocused() ? UiPalette.CYAN : UiPalette.BORDER;
        ShopArt.panel(g, inputFrame, UiPalette.BACKDROP, outline);
        g.renderOutline(inputFrame.x() + 1, inputFrame.y() + 1, inputFrame.width() - 2, inputFrame.height() - 2, outline);
        ShopArt.Icon icon = icon();
        if (icon != null) {
            ShopArt.icon(g, icon, inputFrame.x() + (tall ? 16 : 8),
                    inputFrame.y() + (inputFrame.height() - icon.height() * iconScale()) / 2, iconScale(),
                    money ? UiPalette.GOLD : UiPalette.CYAN);
        }
        ShopArt.icon(g, ShopArt.Icon.PEN, penX(),
                inputFrame.y() + (inputFrame.height() - ShopArt.Icon.PEN.height() * penScale()) / 2, penScale(), UiPalette.CYAN);

        if (itemCard != null && !context.now().isEmpty()) {
            int room = inputCard.width() - 2 * GAP;
            int y = inputFrame.bottom() + (tall ? 16 : 5);
            float unitScale = tall ? 1.5F : 1;
            String unit = ShopArt.fitting(font, List.of(unit(context.now())), (int) (room / unitScale));
            centered(g, font, unit, inputCard, y, unitScale, UiPalette.GOLD);
            centered(g, font, ShopArt.fitting(font, List.of("Now " + context.now()), room), inputCard,
                    y + (tall ? 24 : 10), 1, UiPalette.MUTED);
        }
    }

    private static void centered(GuiGraphics g, Font font, String value, HubLayout.Rect area, int y, float scale, int color) {
        ShopArt.text(g, font, value, area.x() + Math.round((area.width() - font.width(value) * scale) / 2), y, scale, color);
    }
}
