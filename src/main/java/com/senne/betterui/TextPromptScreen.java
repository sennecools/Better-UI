package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

// Servers ask for text with an anvil: renaming its item types, and taking the result confirms.
final class TextPromptScreen extends Screen {
    private static final Set<String> TITLES = Set.of(
            "Search", "Shop name", "Admin shop name", "Quantity", "Unit price", "New unit price",
            "Buy how many?", "Sell how many?", "Restock how many?", "Withdraw how many?",
            "Stock", "Buyback price", "Buyback budget", "Stake amount", "Search destinations",
            "Items per purchase", "Price per purchase", "Price per item", "Put in stock");
    private static final Pattern TERMS_TITLE = Pattern.compile(
            "How many times \\d+ items\\?|Items for .*\\d.*|Price for \\d+ items?");
    private static final String REPAIR_TITLE = "container.repair";
    private static final String HINT = "Enter to confirm, Esc to cancel";
    private static final int RAISED = UiPalette.RAISED;
    private static final int CYAN = UiPalette.CYAN;
    private static final int RED = UiPalette.RED;
    private static final int TEXT = UiPalette.TEXT;
    private static final int MUTED = UiPalette.MUTED;
    private static final int MAX_WIDTH = 260;
    private static final int HEIGHT = 112;
    private static final int MARGIN = 8;
    private static final int PADDING = 12;
    private static final int GAP = 6;
    private static final int INPUT_TOP = 28;
    private static final int INPUT_HEIGHT = 20;
    private static final int NOTE_TOP = INPUT_TOP + INPUT_HEIGHT + GAP;
    private static final int NOTE_LINES = 2;

    private final AnvilMenu menu;
    private String text;
    private boolean ready;
    private boolean enterHeld;
    private HubLayout.Rect box;
    private EditBox input;

    TextPromptScreen(AnvilMenu menu, Component title) {
        this(menu, title, "");
        ready = false;
    }

    TextPromptScreen(AnvilMenu menu, Component title, String text) {
        super(title);
        this.menu = menu;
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
        return TITLES.contains(title) || TERMS_TITLE.matcher(title).matches();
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
        int boxWidth = Math.min(MAX_WIDTH, width - 2 * MARGIN);
        box = new HubLayout.Rect((width - boxWidth) / 2, (height - HEIGHT) / 2, boxWidth, HEIGHT);

        int left = box.x() + PADDING;
        int innerWidth = boxWidth - 2 * PADDING;
        input = new EditBox(UiFonts.select(font), left + 6, box.y() + INPUT_TOP + 6, innerWidth - 12, 10, title);
        input.setBordered(false);
        input.setMaxLength(AnvilMenu.MAX_NAME_LENGTH);
        input.setTextColor(TEXT);
        input.setValue(text);
        input.setEditable(ready);
        input.setResponder(this::typed);
        addRenderableWidget(input);

        int buttonWidth = (innerWidth - GAP) / 2;
        int buttonY = box.bottom() - PADDING - FlatButton.HEIGHT;
        FlatButton confirm = addRenderableWidget(
                new FlatButton(box.right() - PADDING - buttonWidth, buttonY, buttonWidth, "Confirm", "Confirm", this::submit));
        confirm.current = true;
        confirm.active = ready;
        addRenderableWidget(new FlatButton(left, buttonY, buttonWidth, "Cancel", "Cancel", this::onClose));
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
        text = value;
        type(value);
    }

    private void submit() {
        if (ready && minecraft.player.containerMenu == menu) {
            type(text);
            confirm(menu);
        }
    }

    @Override
    public void onClose() {
        minecraft.player.closeContainer();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        boolean handled = super.mouseClicked(x, y, button);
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
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font font = UiFonts.select(this.font);
        g.fill(0, 0, width, height, ModalShell.DIM);
        g.fill(box.x(), box.y(), box.right(), box.bottom(), ModalShell.SURFACE);
        g.renderOutline(box.x(), box.y(), box.width(), box.height(), ModalShell.BORDER);

        int left = box.x() + PADDING;
        int innerWidth = box.width() - 2 * PADDING;
        g.drawString(font, Language.getInstance().getVisualOrder(font.substrByWidth(title, innerWidth)),
                left, box.y() + PADDING, TEXT, false);

        String error = error(menu);
        int inputY = box.y() + INPUT_TOP;
        g.fill(left, inputY, left + innerWidth, inputY + INPUT_HEIGHT, RAISED);
        g.renderOutline(left, inputY, innerWidth, INPUT_HEIGHT,
                !error.isEmpty() ? RED : input.isFocused() ? CYAN : ModalShell.BORDER);

        String note = !error.isEmpty() ? error : ready ? HINT : "Loading...";
        List<FormattedCharSequence> lines = font.split(Component.literal(note), innerWidth);
        for (int line = 0; line < Math.min(NOTE_LINES, lines.size()); line++) {
            g.drawString(font, lines.get(line), left, box.y() + NOTE_TOP + line * font.lineHeight,
                    error.isEmpty() ? MUTED : RED, false);
        }
    }
}
