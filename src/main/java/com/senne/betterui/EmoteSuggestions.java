package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;

/** Suggests emotes above the chat input while a {@code :name} is being typed. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class EmoteSuggestions {
    static final int ROWS = 6;
    static final int ROW = 14;
    static final int HEADER = 15;
    static final int WIDTH = 180;
    private static final int EMOTE = 12;
    private static final int PADDING = 3;

    @Nullable
    private static EmoteSuggestions current;

    private final Screen screen;
    private final EditBox input;
    private final EmoteGrid grid = new EmoteGrid(1, ROWS);
    @Nullable
    private ChatTokens.Token typed;
    // Where the emote starts whose suggestions were closed with Escape.
    private int dismissed = -1;
    // Set while browsing the sent messages, where up and down must not end in the popup.
    private boolean recalling;
    private boolean tooLong;
    private int closingKey = EmotePicker.NO_KEY;
    private int lastMouseX;
    private int lastMouseY;

    private EmoteSuggestions(Screen screen, EditBox input) {
        this.screen = screen;
        this.input = input;
    }

    static boolean covers(double x, double y) {
        return ChatConfig.discordEmotes() && current != null && current.isOpen() && current.popup().contains(x, y);
    }

    @Nullable
    private static EmoteSuggestions on(Screen screen) {
        return current != null && current.screen == screen ? current : null;
    }

    @Nullable
    private static EmoteSuggestions active(Screen screen) {
        return ChatConfig.discordEmotes() ? on(screen) : null;
    }

    @SubscribeEvent
    static void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof ChatScreen screen) {
            current = event.getListenersList().stream()
                    .filter(EditBox.class::isInstance)
                    .map(EditBox.class::cast)
                    .findFirst()
                    .map(input -> new EmoteSuggestions(screen, input))
                    .orElse(null);
        }
    }

    @SubscribeEvent
    static void onScreenClosing(ScreenEvent.Closing event) {
        if (on(event.getScreen()) != null) {
            current = null;
        }
    }

    // Chat links under the popup must not react to a cursor that is over the popup.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onScreenRendering(ScreenEvent.Render.Pre event) {
        if (active(event.getScreen()) != null && covers(event.getMouseX(), event.getMouseY())) {
            event.setCanceled(true);
            event.getScreen().renderWithTooltip(event.getGuiGraphics(), Integer.MAX_VALUE, Integer.MAX_VALUE, event.getPartialTick());
        }
    }

    @SubscribeEvent
    static void onScreenRendered(ScreenEvent.Render.Post event) {
        EmoteSuggestions suggestions = active(event.getScreen());
        if (suggestions != null) {
            suggestions.render(event.getGuiGraphics(), event.getMouseX(), event.getMouseY());
        }
    }

    @SubscribeEvent
    static void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        EmoteSuggestions suggestions = active(event.getScreen());
        if (suggestions != null && covers(event.getMouseX(), event.getMouseY())) {
            int index = suggestions.indexAt(event.getMouseX(), event.getMouseY());
            if (index >= 0 && event.getButton() == InputConstants.MOUSE_BUTTON_LEFT) {
                suggestions.grid.select(index);
                suggestions.pick();
            }
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onMouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        EmoteSuggestions suggestions = active(event.getScreen());
        if (suggestions != null && covers(event.getMouseX(), event.getMouseY())) {
            suggestions.grid.scroll(-(int) Math.signum(event.getScrollDeltaY()));
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        EmoteSuggestions suggestions = active(event.getScreen());
        if (suggestions != null && suggestions.keyPressed(event.getKeyCode())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onKeyReleased(ScreenEvent.KeyReleased.Pre event) {
        EmoteSuggestions suggestions = on(event.getScreen());
        if (suggestions != null && event.getKeyCode() == suggestions.closingKey) {
            suggestions.closingKey = EmotePicker.NO_KEY;
        }
    }

    // Reads the input every time, because its only change listener already belongs to the chat screen.
    private boolean isOpen() {
        ChatTokens.Token token = recalling || EmotePicker.isOpen() || !input.getHighlighted().isEmpty()
                ? null
                : ChatTokens.unfinished(input.getValue(), input.getCursorPosition());
        if (token == null || token.start() != dismissed) {
            dismissed = -1;
        }
        grid.setNames(EmoteCatalog.names());
        if (token != null && !token.equals(typed)) {
            grid.search(token.name());
        }
        if (token == null || !token.equals(typed)) {
            tooLong = false;
        }
        typed = token;
        return token != null && dismissed < 0 && !grid.matches().isEmpty();
    }

    private HubLayout.Rect popup() {
        int height = HEADER + Math.min(ROWS, grid.rowCount()) * ROW + PADDING;
        return new HubLayout.Rect(EmotePicker.MARGIN, screen.height - EmotePicker.INPUT_ROW - EmotePicker.MARGIN - height, WIDTH, height);
    }

    private int indexAt(double x, double y) {
        HubLayout.Rect popup = popup();
        int row = (int) Math.floor((y - popup.y() - HEADER) / ROW);
        return popup.contains(x, y) && row >= 0 && row < ROWS ? grid.indexAt(0, row) : -1;
    }

    private boolean keyPressed(int key) {
        // Holding the key that closed the popup would otherwise send the message or leave the chat.
        if (key == closingKey) {
            return true;
        }
        if (!isOpen()) {
            recalling = key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN;
            return false;
        }
        switch (key) {
            case InputConstants.KEY_UP -> grid.move(-1);
            case InputConstants.KEY_DOWN -> grid.move(1);
            case InputConstants.KEY_ESCAPE -> {
                dismissed = typed.start();
                closingKey = key;
            }
            case InputConstants.KEY_TAB, InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                if (pick()) {
                    closingKey = key;
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean pick() {
        int cursor = input.getCursorPosition();
        input.setHighlightPos(typed.start());
        boolean inserted = EmotePicker.insert(input, grid.selectedName());
        if (!inserted) {
            input.setHighlightPos(cursor);
            tooLong = true;
        }
        return inserted;
    }

    private void render(GuiGraphics g, int mouseX, int mouseY) {
        boolean moved = mouseX != lastMouseX || mouseY != lastMouseY;
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        if (!isOpen()) {
            return;
        }
        // Only a moving mouse selects, so a resting one does not undo the arrow keys.
        int hovered = moved ? indexAt(mouseX, mouseY) : -1;
        if (hovered >= 0) {
            grid.select(hovered);
        }
        HubLayout.Rect popup = popup();
        Font font = UiFonts.select(Minecraft.getInstance().font);
        g.pose().pushPose();
        g.pose().translate(0, 0, EmotePicker.DEPTH);
        g.fill(popup.x(), popup.y(), popup.right(), popup.bottom(), ModalShell.SURFACE);
        g.renderOutline(popup.x(), popup.y(), popup.width(), popup.height(), ModalShell.BORDER);
        String header = tooLong ? "The message is too long" : "Emoji matching :" + typed.name();
        text(g, font, header, popup.x() + PADDING + 1, popup.y() + 4, tooLong ? EmotePicker.RED : EmotePicker.MUTED);
        for (int row = 0; row < ROWS && grid.indexAt(0, row) >= 0; row++) {
            drawRow(g, font, grid.indexAt(0, row), popup.x() + PADDING, popup.y() + HEADER + row * ROW);
        }
        g.pose().popPose();
    }

    private void drawRow(GuiGraphics g, Font font, int index, int x, int y) {
        boolean selected = index == grid.selected();
        if (selected) {
            g.fill(x, y, x + WIDTH - 2 * PADDING, y + ROW, MenuPainter.RAISED);
            g.fill(x, y, x + 1, y + ROW, EmotePicker.GOLD);
        }
        String name = grid.matches().get(index);
        EmotePicker.drawEmote(g, name, x + 2, y, ROW, EMOTE);
        text(g, font, EmotePicker.token(name), x + ROW + 6, y + 3, selected ? MenuPainter.TEXT : EmotePicker.MUTED);
    }

    private static void text(GuiGraphics g, Font font, String text, int x, int y, int color) {
        g.drawString(font, font.plainSubstrByWidth(text, EmotePicker.MARGIN + WIDTH - PADDING - x), x, y, color, false);
    }
}
