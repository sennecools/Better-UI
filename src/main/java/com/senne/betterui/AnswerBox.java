package com.senne.betterui;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.HubLayout.Rect;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** The answer field of a running quiz; its text and focus outlive the snapshots that arrive while somebody types. */
final class AnswerBox {
    static final int HEIGHT = 20;
    static final int MAX_LENGTH = 64;
    static final String PLACEHOLDER = "Type your answer";
    private static final int PAD = 6;
    private static final int TEXT_HEIGHT = 9;
    private static final String CURSOR = "_";

    private EditBox input;
    private Font font;
    private Rect area = new Rect(0, 0, 0, 0);
    private JsonObject snapshot;
    private String round = "";
    private String sent = "";
    private String refused = "";
    private int tries;
    private boolean open;
    private boolean waiting;

    /** Follows the shown snapshot: opens for a quiz this player can still answer and starts empty in a new round. */
    void sync(BetterUiScreen s, @Nullable JsonObject events) {
        boolean opens = !open;
        open = HubData.string(events, "canAnswer").equals("true");
        if (!open) {
            return;
        }
        useFont(s.font());
        boolean newRound = events != snapshot && read(events);
        if (opens || newRound) {
            focus(s);
        } else if (input.isFocused() && s.getFocused() != null) {
            s.setFocused(null);
        }
    }

    private boolean read(JsonObject events) {
        snapshot = events;
        waiting = false;
        int count = (int) HubData.number(HubData.section(events, "answer"), "count").orElse(0);
        boolean another = count > tries;
        tries = count;
        String current = HubData.string(events, "round");
        if (!current.equals(round)) {
            round = current;
            sent = "";
            refused = "";
            input.setValue("");
            return true;
        }
        if (another && !sent.isEmpty()) {
            refused = sent;
            sent = "";
            // A selected wrong answer is replaced by typing the next one.
            if (text().equals(refused)) {
                input.moveCursorToEnd(false);
                input.setHighlightPos(0);
            }
        }
        return false;
    }

    // The text box keeps the font it was made with, which changes with the UI style.
    private void useFont(Font current) {
        if (input != null && font == current) {
            return;
        }
        EditBox next = new EditBox(current, 0, TEXT_HEIGHT, Component.literal("Your answer"));
        next.setBordered(false);
        next.setTextShadow(false);
        next.setTextColor(UiPalette.TEXT);
        next.setMaxLength(MAX_LENGTH);
        if (input != null) {
            next.setValue(input.getValue());
            next.setFocused(input.isFocused());
        }
        input = next;
        font = current;
    }

    boolean open() {
        return open;
    }

    // Reopen with focus when the player returns. Only a new round clears the draft.
    void close() {
        open = false;
    }

    boolean waiting() {
        return waiting;
    }

    String text() {
        return input == null ? "" : input.getValue().strip();
    }

    void draw(BetterUiScreen s, int x, int y, int width) {
        area = new Rect(x, y, width, HEIGHT);
        int room = width - 2 * PAD;
        int textY = y + (HEIGHT - TEXT_HEIGHT) / 2 + 1;
        s.fill(x, y, width, HEIGHT, input.isFocused() ? UiPalette.CYAN : UiPalette.MUTED);
        s.fill(x + 1, y + 1, width - 2, HEIGHT - 2, UiPalette.BACKDROP);
        if (input.getValue().isEmpty()) {
            int cursor = font.width(CURSOR) + 1;
            s.text(PLACEHOLDER, x + PAD + cursor, textY, room - cursor, UiPalette.MUTED);
        }
        input.setPosition(x + PAD, textY);
        if (input.getWidth() != room) {
            // Only moving the cursor makes the text box work out again which part of the text it shows.
            int cursor = input.getCursorPosition();
            input.setWidth(room);
            input.setCursorPosition(0);
            input.setCursorPosition(cursor);
        }
        s.widget(input);
    }

    /** Sends the text once; an answer the server just refused is not sent again. */
    void send(BetterUiScreen s) {
        if (!open) {
            return;
        }
        focus(s);
        String text = text();
        if (text.isEmpty() || waiting || text.equalsIgnoreCase(refused)) {
            return;
        }
        sent = text;
        waiting = true;
        s.action("event_answer", text);
    }

    boolean keyPressed(BetterUiScreen s, int key, int scanCode, int modifiers) {
        if (!open) {
            return false;
        }
        if (key == InputConstants.KEY_TAB) {
            return tab(s, (modifiers & GLFW.GLFW_MOD_SHIFT) != 0);
        }
        if (!input.isFocused()) {
            return false;
        }
        return switch (key) {
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                send(s);
                yield true;
            }
            // The screen would move its own focus with these while the text box still has the keyboard.
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> true;
            default -> input.keyPressed(key, scanCode, modifiers);
        };
    }

    // The box sits before the first and after the last link of the screen, so Tab goes round through all of them.
    private boolean tab(BetterUiScreen s, boolean back) {
        if (input.isFocused()) {
            input.setFocused(false);
            return false;
        }
        GuiEventListener focused = s.getFocused();
        if (focused != null && focused != (back ? s.children().getFirst() : s.children().getLast())) {
            return false;
        }
        focus(s);
        return true;
    }

    boolean charTyped(char character, int modifiers) {
        return open && input.charTyped(character, modifiers);
    }

    /** Takes a click in content coordinates; one beside the box gives the keyboard back to the page. */
    boolean click(BetterUiScreen s, double x, double y) {
        if (!open) {
            return false;
        }
        if (!area.contains(x, y)) {
            input.setFocused(false);
            return false;
        }
        focus(s);
        input.onClick(x, y);
        return true;
    }

    private void focus(BetterUiScreen s) {
        s.setFocused(null);
        input.setFocused(true);
    }
}
