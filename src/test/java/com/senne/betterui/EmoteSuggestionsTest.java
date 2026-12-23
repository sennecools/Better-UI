package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmoteSuggestionsTest {
    private static final int WIDTH = 427;
    private static final int HEIGHT = 240;
    private static final int ROW_X = 20;
    // The popup ends right above the input row.
    private static final int BOTTOM = HEIGHT - 14 - 2 - 3;
    private static Object originalMinecraft;
    private static Object originalEmotes;

    private ChatScreen screen;
    private EditBox input;

    @BeforeAll
    static void startClient() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Field unsafe = field(Unsafe.class, "theUnsafe");
        Unsafe allocator = (Unsafe) unsafe.get(null);
        Minecraft minecraft = (Minecraft) allocator.allocateInstance(Minecraft.class);
        field(Minecraft.class, "soundManager").set(minecraft, allocator.allocateInstance(SilentSounds.class));
        originalMinecraft = field(Minecraft.class, "instance").get(null);
        field(Minecraft.class, "instance").set(null, minecraft);
        originalEmotes = field(EmoteCatalog.class, "emotes").get(null);
        Map<String, String> emotes = new LinkedHashMap<>();
        List.of("heatwave", "party", "wave", "Wag", "a1", "a2", "a3", "a4", "a5", "a6", "a7", "a8").forEach(name -> emotes.put(name, "https://example.com/" + name));
        field(EmoteCatalog.class, "emotes").set(null, emotes);
    }

    @AfterAll
    static void stopClient() throws Exception {
        field(EmoteCatalog.class, "emotes").set(null, originalEmotes);
        field(Minecraft.class, "instance").set(null, originalMinecraft);
    }

    @BeforeEach
    void openChat() {
        screen = new ChatScreen("");
        screen.width = WIDTH;
        screen.height = HEIGHT;
        input = input("");
        input.setX(4);
        input.setY(HEIGHT - 12);
        input.setWidth(WIDTH - 4);
        input.setCanLoseFocus(false);
        screen.setFocused(input);
        ScreenEvent.Init.Post opened = new ScreenEvent.Init.Post(screen, List.of(input), added -> { }, removed -> { });
        EmotePicker.onScreenInit(opened);
        EmoteSuggestions.onScreenInit(opened);
    }

    @AfterEach
    void closeChat() {
        ScreenEvent.Closing closing = new ScreenEvent.Closing(screen);
        EmotePicker.onScreenClosing(closing);
        EmoteSuggestions.onScreenClosing(closing);
        assertFalse(isOpen());
    }

    @ParameterizedTest
    @ValueSource(ints = {InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_TAB})
    void choosesTheBestMatchWithoutSendingTheMessage(int key) {
        input.setValue("hi :wav");
        assertTrue(isOpen());
        assertTrue(press(key));
        assertEquals("hi :wave: ", input.getValue());
        assertEquals(10, input.getCursorPosition());
        assertEquals("", input.getHighlighted());
        assertFalse(isOpen());

        assertTrue(press(key), "A held key must not send the message");
        release(key);
        assertFalse(press(key));
    }

    @Test
    void namesThatStartWithTheQueryComeFirst() {
        for (String expected : List.of("wave", "Wag", "heatwave")) {
            input.setValue(":wa");
            for (int step = List.of("wave", "Wag", "heatwave").indexOf(expected); step > 0; step--) {
                assertTrue(press(InputConstants.KEY_DOWN));
            }
            press(InputConstants.KEY_TAB);
            release(InputConstants.KEY_TAB);
            assertEquals(":" + expected + ": ", input.getValue());
        }
    }

    @Test
    void replacesOnlyTheTextUpToTheCursor() {
        input.setValue("hi :pa there");
        input.moveCursorTo(6, false);
        press(InputConstants.KEY_TAB);
        assertEquals("hi :party: there", input.getValue());
        assertEquals(10, input.getCursorPosition());
    }

    @Test
    void arrowsStopAtTheEndsAndKeepTheirChoiceWhileTheTextIsTheSame() {
        input.setValue(":wa");
        assertTrue(press(InputConstants.KEY_UP));
        press(InputConstants.KEY_DOWN);
        press(InputConstants.KEY_DOWN);
        press(InputConstants.KEY_UP);
        press(InputConstants.KEY_RETURN);
        assertEquals(":Wag: ", input.getValue());
    }

    @Test
    void typingFurtherStartsAtTheBestMatchAgain() {
        input.setValue(":wa");
        press(InputConstants.KEY_DOWN);
        input.setValue(":wav");
        press(InputConstants.KEY_RETURN);
        assertEquals(":wave: ", input.getValue());
    }

    @Test
    void escapeOnlyClosesThePopupUntilAnotherEmoteIsTyped() {
        input.setValue(":wa");
        assertTrue(press(InputConstants.KEY_ESCAPE));
        assertFalse(isOpen());
        assertTrue(press(InputConstants.KEY_ESCAPE), "A held Escape must not leave the chat");
        release(InputConstants.KEY_ESCAPE);
        input.setValue(":wav");
        assertFalse(isOpen());
        assertFalse(press(InputConstants.KEY_RETURN));
        assertFalse(press(InputConstants.KEY_ESCAPE));

        input.setValue(":wav :pa");
        assertTrue(isOpen());
    }

    @Test
    void leavingTheEmoteClosesThePopup() {
        input.setValue("hi :wa");
        input.moveCursorTo(2, false);
        assertFalse(isOpen());
        input.moveCursorTo(6, false);
        assertTrue(isOpen());
        input.setHighlightPos(3);
        assertFalse(isOpen());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "hi", ":", ":missing", "/msg Steve :wa", ":wave:"})
    void otherTextLeavesTheChatAlone(String text) {
        input.setValue(text);
        assertFalse(isOpen());
        for (int key : new int[] {InputConstants.KEY_RETURN, InputConstants.KEY_TAB, InputConstants.KEY_ESCAPE, InputConstants.KEY_UP}) {
            assertFalse(press(key));
        }
        assertFalse(click(ROW_X, BOTTOM - 5));
        assertFalse(scroll(ROW_X, BOTTOM - 5));
        assertEquals(text, input.getValue());
    }

    @Test
    void recalledMessagesDoNotTrapTheArrowKeys() {
        assertFalse(press(InputConstants.KEY_UP));
        input.setValue("hello :wa");
        assertFalse(isOpen());
        assertFalse(press(InputConstants.KEY_UP));
        assertFalse(press(InputConstants.KEY_V));
        input.setValue("hello :wav");
        assertTrue(isOpen());
    }

    @Test
    void clickingARowChoosesIt() {
        input.setValue(":wa");
        assertTrue(EmoteSuggestions.covers(ROW_X, BOTTOM - 1));
        assertTrue(click(ROW_X, BOTTOM - 3 * 14 - 2), "The header is part of the popup");
        assertEquals(":wa", input.getValue());
        assertTrue(click(ROW_X, BOTTOM - 1));
        assertEquals(":heatwave: ", input.getValue());
        assertFalse(isOpen());
    }

    @Test
    void clicksOutsideThePopupReachTheChat() {
        input.setValue(":wa");
        assertFalse(click(ROW_X, BOTTOM - 3 * 14 - 30));
        assertFalse(click(300, BOTTOM - 1));
        assertFalse(click(ROW_X, HEIGHT - 6));
        assertTrue(isOpen());
    }

    @Test
    void scrollingShowsMoreThanSixMatches() {
        input.setValue(":a");
        assertTrue(EmoteSuggestions.covers(ROW_X, BOTTOM - 6 * 14 + 1));
        assertFalse(EmoteSuggestions.covers(ROW_X, BOTTOM - 7 * 14 - 2));
        assertTrue(scroll(ROW_X, BOTTOM - 5));
        assertTrue(click(ROW_X, BOTTOM - 1));
        assertEquals(":a7: ", input.getValue());
    }

    @Test
    void anEmoteThatDoesNotFitChangesNothing() {
        String text = "x".repeat(249) + " :wa";
        input.setValue(text);
        assertTrue(press(InputConstants.KEY_RETURN), "The unfinished message must not be sent");
        assertEquals(text, input.getValue());
        assertEquals(text.length(), input.getCursorPosition());
        assertEquals("", input.getHighlighted());
        assertTrue(isOpen());
    }

    @Test
    void thePickerHidesTheSuggestions() {
        input.setValue(":wa");
        EmotePicker.onMousePressed(new ScreenEvent.MouseButtonPressed.Pre(screen, WIDTH - 8, HEIGHT - 8, 0));
        assertTrue(EmotePicker.isOpen());
        assertFalse(isOpen());
    }

    private static boolean isOpen() {
        return EmoteSuggestions.covers(ROW_X, BOTTOM);
    }

    private boolean press(int key) {
        ScreenEvent.KeyPressed.Pre event = new ScreenEvent.KeyPressed.Pre(screen, key, 0, 0);
        EmoteSuggestions.onKeyPressed(event);
        return event.isCanceled();
    }

    private void release(int key) {
        ScreenEvent.KeyReleased.Pre event = new ScreenEvent.KeyReleased.Pre(screen, key, 0, 0);
        EmoteSuggestions.onKeyReleased(event);
        assertFalse(event.isCanceled());
    }

    private boolean click(double x, double y) {
        ScreenEvent.MouseButtonPressed.Pre event = new ScreenEvent.MouseButtonPressed.Pre(screen, x, y, 0);
        EmoteSuggestions.onMousePressed(event);
        return event.isCanceled();
    }

    private boolean scroll(double x, double y) {
        ScreenEvent.MouseScrolled.Pre event = new ScreenEvent.MouseScrolled.Pre(screen, x, y, 0, -1);
        EmoteSuggestions.onMouseScrolled(event);
        return event.isCanceled();
    }

    private static EditBox input(String value) {
        EditBox box = new EditBox(null, 0, 0, 100, 12, Component.empty());
        box.setMaxLength(SharedConstants.MAX_CHAT_LENGTH);
        box.setValue(value);
        return box;
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class SilentSounds extends SoundManager {
        private SilentSounds() {
            super(null);
        }

        @Override
        public void play(SoundInstance sound) {
        }
    }
}
