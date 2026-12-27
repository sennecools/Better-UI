package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.glfw.GLFW;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmotePickerTest {
    private static final int WIDTH = 427;
    private static final int HEIGHT = 240;
    private static final int TOGGLE_X = WIDTH - 8;
    private static final int TOGGLE_Y = HEIGHT - 8;
    private static final int LEFT = WIDTH - 2 - 212 + 6;
    private static final int TOP = HEIGHT - 14 - 2 - 212;
    private static final int TABS_Y = TOP + 12;
    // The middle of the top left emoji, below the tabs, the search and a heading.
    private static final int CELL_X = LEFT + 10;
    private static final int CELL_Y = TOP + 44 + 13 + 10;
    private static final String STICKER = "https://cdn.discordapp.com/stickers/%s.png";
    private static final String GIF = "https://media.tenor.com/%s.gif";
    private static final String API_BASE = "https://bot.example.org";
    private static final String STICKERS_URL = API_BASE + "/clanker/api/v1/stickers";
    private static final String GIFS_URL = API_BASE + "/clanker/api/v1/gifs?limit=24&q=";
    private static final String SOURCE_URL = API_BASE + "/clanker/api/v1/gifs/source";
    private static final String KLIPY_HOST = "api.klipy.com";
    private static Object originalConfig;
    private static Object originalMinecraft;
    private static Object originalEmotes;
    private static Object originalFavorites;
    private static Map<Field, Object> originalCatalog;

    private final List<String> sent = new ArrayList<>();
    private final List<URI> requests = new ArrayList<>();
    private long now;
    private boolean klipy;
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
        List.of("heatwave", "party", "wave").forEach(name -> emotes.put(name, "https://example.com/" + name));
        field(EmoteCatalog.class, "emotes").set(null, emotes);
        originalFavorites = field(ExpressionFavorites.class, "store").get(null);
        originalCatalog = catalogState(catalog());
        originalConfig = field(ChatConfig.class, "values").get(null);
        field(ChatConfig.class, "values").set(null, ChatConfig.parse("{\"apiBaseUrl\":\"" + API_BASE + "\"}"));
    }

    @AfterAll
    static void stopClient() throws Exception {
        field(ChatConfig.class, "values").set(null, originalConfig);
        restoreCatalog(originalCatalog);
        field(ExpressionFavorites.class, "store").set(null, originalFavorites);
        field(EmoteCatalog.class, "emotes").set(null, originalEmotes);
        field(Minecraft.class, "instance").set(null, originalMinecraft);
    }

    @BeforeEach
    void openChat() throws Exception {
        field(ExpressionFavorites.class, "store").set(null, ExpressionFavorites.Store.inMemory());
        loadCatalog();
        openChat(WIDTH, HEIGHT);
    }

    // Every poll starts a request or sees the answer to the previous one: the source, then the lists.
    private void loadCatalog() throws Exception {
        restoreCatalog(catalogState(new ExpressionCatalog(this::answer, Runnable::run, () -> now)));
        for (int poll = 0; poll < 4; poll++) {
            ExpressionCatalog.stickers();
            ExpressionCatalog.gifs("");
        }
    }

    private void useKlipy() throws Exception {
        klipy = true;
        requests.clear();
        loadCatalog();
    }

    private void openChat(int width, int height) {
        screen = new RecordingScreen();
        screen.width = width;
        screen.height = height;
        input = input("");
        input.setX(4);
        input.setY(height - 12);
        input.setWidth(width - 4);
        input.setCanLoseFocus(false);
        screen.setFocused(input);
        EmotePicker.onScreenInit(new ScreenEvent.Init.Post(screen, List.of(input), added -> { }, removed -> { }));
    }

    @AfterEach
    void closeChat() {
        EmotePicker.onScreenClosing(new ScreenEvent.Closing(screen));
        assertFalse(EmotePicker.isOpen());
    }

    @ParameterizedTest
    @CsvSource({
            "'', heatwave party wave",
            "wave, wave heatwave",
            "WAVE, wave heatwave",
            ":wav, wave heatwave",
            "' :party: ', party",
            "missing, ''"
    })
    void searchPutsNamesThatStartWithTheQueryFirst(String query, String expected) {
        EmoteGrid grid = grid(8, 4, "heatwave", "party", "wave");
        grid.search(query);
        assertEquals(expected, String.join(" ", grid.matches()));
    }

    @Test
    void searchWithoutMatchesSelectsNothing() {
        EmoteGrid grid = grid(8, 4, "wave");
        grid.search("missing");
        grid.move(1);
        grid.scroll(1);
        assertNull(grid.selectedName());
        assertEquals(-1, grid.indexAt(0, 0));
    }

    @Test
    void searchKeepsFilteringWhenTheCatalogArrivesLater() {
        EmoteGrid grid = new EmoteGrid(8, 4);
        grid.search("wa");
        grid.setNames(List.of("party", "wave"));
        assertEquals(List.of("wave"), grid.matches());
    }

    // Ten emotes in rows of three leave one emote in the last row.
    @ParameterizedTest
    @CsvSource({
            "0, -1, 0",
            "0, 1, 1",
            "1, -3, 1",
            "4, 3, 7",
            "7, 3, 9",
            "9, 1, 9",
            "5, 6, 9",
            "5, -6, 2"
    })
    void arrowsStayInsideTheGrid(int from, int step, int expected) {
        EmoteGrid grid = numbered(10);
        grid.select(from);
        grid.move(step);
        assertEquals(expected, grid.selected());
    }

    @Test
    void movingScrollsTheSelectionIntoView() {
        EmoteGrid grid = numbered(10);
        grid.move(3);
        assertEquals(0, grid.firstRow());
        grid.move(3);
        assertEquals(1, grid.firstRow());
        assertEquals(3, grid.indexAt(0, 0));
        grid.move(-6);
        assertEquals(0, grid.firstRow());
    }

    @Test
    void scrollingStopsAtTheEndsAndKeepsTheSelectionVisible() {
        EmoteGrid grid = numbered(10);
        grid.scroll(-1);
        assertEquals(0, grid.firstRow());
        grid.scroll(9);
        assertEquals(2, grid.firstRow());
        assertEquals(6, grid.selected());
        assertEquals(9, grid.indexAt(0, 1));
        assertEquals(-1, grid.indexAt(1, 1));
    }

    @Test
    void insertsAtTheCursor() {
        EditBox box = input("hi there");
        box.moveCursorTo(3, false);
        assertTrue(EmotePicker.insert(box, "wave"));
        assertEquals("hi :wave: there", box.getValue());
        assertEquals(10, box.getCursorPosition());
    }

    @ParameterizedTest
    @CsvSource({
            "'', '', '', ':wave: '",
            "'hi', '', '', 'hi :wave: '",
            "'hi ', '', '', 'hi :wave: '",
            "'', '', 'there', ':wave: there'",
            "'hi ', '', ' there', 'hi :wave: there'",
            "'hel', '', 'lo', 'hel :wave: lo'",
            "'note:', '', ':D', 'note: :wave: :D'",
            "':party:', '', ':party:', ':party::wave: :party:'",
            "'https://example.com/', '', '', 'https://example.com/ :wave: '",
            "'hi ', 'old', ' there', 'hi :wave: there'",
            "'a', 'b', 'c', 'a :wave: c'",
            "'', 'ab', 'ab', ':wave: ab'",
            "'ab', 'ab', '', 'ab :wave: '"
    })
    void insertedEmotesAreFoundInTheMessage(String before, String selected, String after, String expected) {
        int start = before.length();
        int end = start + selected.length();
        for (boolean backwards : new boolean[] {false, true}) {
            EditBox box = input(before + selected + after);
            box.setCursorPosition(backwards ? start : end);
            box.setHighlightPos(backwards ? end : start);
            assertTrue(EmotePicker.insert(box, "wave"));
            assertEquals(expected, box.getValue());
            assertEquals(expected.length() - after.length(), box.getCursorPosition());
            assertEquals("", box.getHighlighted());
            int emote = expected.indexOf(":wave:");
            assertTrue(ChatTokens.emotes(box.getValue()).contains(new ChatTokens.Token(emote, emote + 6, "wave")));
        }
    }

    @Test
    void insertReplacesTheSelection() {
        EditBox box = input("hi there");
        box.setCursorPosition(3);
        box.setHighlightPos(8);
        assertTrue(EmotePicker.insert(box, "wave"));
        assertEquals("hi :wave: ", box.getValue());
        assertEquals("", box.getHighlighted());
    }

    @Test
    void insertNeverCutsAnEmoteOff() {
        String longest = "x".repeat(248);
        EditBox full = input(longest + "x");
        assertFalse(EmotePicker.insert(full, "wave"));
        assertEquals(longest + "x", full.getValue());

        EditBox fitting = input(longest);
        assertTrue(EmotePicker.insert(fitting, "wave"));
        assertEquals(longest + " :wave: ", fitting.getValue());

        EditBox spaced = input(longest + "  ");
        spaced.moveCursorTo(249, false);
        assertTrue(EmotePicker.insert(spaced, "wave"));
        assertEquals(longest + " :wave: ", spaced.getValue());

        full.setHighlightPos(248);
        assertTrue(EmotePicker.insert(full, "wave"));
        assertEquals(longest + " :wave: ", full.getValue());
    }

    @Test
    void chatIsUntouchedWhileThePopupIsClosed() {
        assertFalse(EmotePicker.isOpen());
        assertFalse(press(InputConstants.KEY_RETURN));
        assertFalse(press(InputConstants.KEY_UP));
        assertFalse(type('a'));
        assertFalse(click(CELL_X, CELL_Y));
        assertTrue(input.getX() + input.getWidth() < WIDTH - 14);
    }

    @ParameterizedTest
    @ValueSource(ints = {InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER})
    void enterInsertsWithoutSendingTheMessage(int enter) {
        input.setValue("hi ");
        assertTrue(click(TOGGLE_X, TOGGLE_Y));
        assertTrue(EmotePicker.isOpen());
        assertFalse(input.isFocused());
        assertTrue(type('w'));
        assertTrue(type('a'));
        assertEquals("hi ", input.getValue());

        assertTrue(press(enter));
        assertEquals("hi :wave: ", input.getValue());
        assertFalse(EmotePicker.isOpen());
        assertSame(input, screen.getFocused());
        assertTrue(input.isFocused());

        assertTrue(press(enter), "A held Enter must not send the message");
        release(enter);
        assertFalse(press(enter));
    }

    @Test
    void enterWithoutAMatchDoesNothing() {
        click(TOGGLE_X, TOGGLE_Y);
        type('?');
        assertTrue(press(InputConstants.KEY_RETURN));
        assertTrue(EmotePicker.isOpen());
        assertEquals("", input.getValue());
    }

    @Test
    void escapeOnlyClosesThePopup() {
        click(TOGGLE_X, TOGGLE_Y);
        assertTrue(press(InputConstants.KEY_ESCAPE));
        assertFalse(EmotePicker.isOpen());
        assertTrue(press(InputConstants.KEY_ESCAPE), "A held Escape must not leave the chat");
        release(InputConstants.KEY_ESCAPE);
        assertFalse(press(InputConstants.KEY_ESCAPE));
    }

    @Test
    void clickingAnEmoteInsertsIt() {
        click(TOGGLE_X, TOGGLE_Y);
        assertTrue(click(CELL_X + 20, CELL_Y));
        assertEquals(":party: ", input.getValue());
        assertFalse(EmotePicker.isOpen());
        assertTrue(input.isFocused());
    }

    @Test
    void arrowsChooseTheEmote() {
        click(TOGGLE_X, TOGGLE_Y);
        press(InputConstants.KEY_RIGHT);
        press(InputConstants.KEY_RIGHT);
        press(InputConstants.KEY_RETURN);
        assertEquals(":wave: ", input.getValue());
    }

    @Test
    void clicksOutsideDismissAndOnlyReachTheInput() {
        click(TOGGLE_X, TOGGLE_Y);
        assertTrue(click(10, 100), "Dismissing must not open a chat link");
        assertFalse(EmotePicker.isOpen());

        click(TOGGLE_X, TOGGLE_Y);
        assertFalse(click(10, HEIGHT - 6));
        assertFalse(EmotePicker.isOpen());
    }

    @Test
    void theButtonAlsoClosesThePopup() {
        click(TOGGLE_X, TOGGLE_Y);
        assertTrue(click(TOGGLE_X, TOGGLE_Y));
        assertFalse(EmotePicker.isOpen());
    }

    @Test
    void scrollingOverThePopupDoesNotScrollTheChat() {
        assertFalse(scroll(CELL_X, CELL_Y));
        click(TOGGLE_X, TOGGLE_Y);
        assertTrue(scroll(CELL_X, CELL_Y));
        assertFalse(scroll(10, 100));
    }

    @Test
    void frequentEmojiComeFirstOnceOneWasPicked() {
        click(TOGGLE_X, TOGGLE_Y);
        press(InputConstants.KEY_RIGHT);
        assertTrue(scroll(CELL_X + 40, CELL_Y));
        press(InputConstants.KEY_ESCAPE);
        assertEquals(List.of(), ExpressionFavorites.frequentEmoji(), "Only picking counts as using");

        release(InputConstants.KEY_ESCAPE);
        click(TOGGLE_X, TOGGLE_Y);
        click(CELL_X + 40, CELL_Y);
        assertEquals(List.of("wave"), ExpressionFavorites.frequentEmoji());

        click(TOGGLE_X, TOGGLE_Y);
        click(CELL_X, CELL_Y);
        assertEquals(":wave: :wave: ", input.getValue());

        click(TOGGLE_X, TOGGLE_Y);
        click(CELL_X, CELL_Y + 20 + 5 + 13);
        assertEquals(":wave: :wave: :heatwave: ", input.getValue());
    }

    @Test
    void anEmojiThatDoesNotFitKeepsThePopupOpen() {
        String draft = "x".repeat(SharedConstants.MAX_CHAT_LENGTH);
        input.setValue(draft);
        click(TOGGLE_X, TOGGLE_Y);
        assertTrue(click(CELL_X, CELL_Y));
        assertTrue(EmotePicker.isOpen());
        assertEquals(draft, input.getValue());
        assertEquals(List.of(), ExpressionFavorites.frequentEmoji());
    }

    @Test
    void clickingAStickerSendsItAndKeepsTheDraft() {
        input.setValue("half a mess");
        click(TOGGLE_X, TOGGLE_Y);
        clickTab(ExpressionTab.STICKERS);
        assertTrue(click(LEFT + 50 + 25, CELL_Y));
        assertEquals(List.of(STICKER.formatted("nope") + " false"), sent);
        assertEquals("half a mess", input.getValue());
        assertFalse(EmotePicker.isOpen());
        assertSame(input, screen.getFocused());
        assertEquals(List.of("2"), ExpressionFavorites.frequentStickers());
        assertEquals(List.of(), ExpressionFavorites.frequentEmoji());
    }

    @Test
    void aFullDraftDoesNotStopASticker() {
        input.setValue("x".repeat(SharedConstants.MAX_CHAT_LENGTH));
        click(TOGGLE_X, TOGGLE_Y);
        clickTab(ExpressionTab.STICKERS);
        press(InputConstants.KEY_RETURN);
        assertEquals(List.of(STICKER.formatted("yes") + " false"), sent);
        assertEquals(SharedConstants.MAX_CHAT_LENGTH, input.getValue().length());
    }

    @Test
    void tabSwitchesTabsAndKeepsTheSearch() {
        click(TOGGLE_X, TOGGLE_Y);
        type('n');
        type('o');
        assertTrue(press(InputConstants.KEY_TAB, GLFW.GLFW_MOD_SHIFT));
        assertTrue(press(InputConstants.KEY_RETURN));
        assertEquals(List.of(STICKER.formatted("nope") + " false"), sent);

        release(InputConstants.KEY_RETURN);
        click(TOGGLE_X, TOGGLE_Y);
        press(InputConstants.KEY_TAB);
        press(InputConstants.KEY_RETURN);
        assertEquals(GIF.formatted("cat") + " false", sent.getLast(), "Emoji is first again, and GIFs come after it");
    }

    @Test
    void searchingGifsWaitsUntilTypingStops() {
        click(TOGGLE_X, TOGGLE_Y);
        clickTab(ExpressionTab.GIFS);
        requests.clear();
        "fox".chars().forEach(character -> type((char) character));
        press(InputConstants.KEY_RETURN);
        assertEquals(List.of(), requests);
        assertEquals(List.of(), sent);

        now += ExpressionCatalog.DEBOUNCE.toNanos();
        ExpressionCatalog.gifs("fox");
        assertEquals(List.of(URI.create(GIFS_URL + "fox")), requests);
        press(InputConstants.KEY_TAB);
        press(InputConstants.KEY_TAB, GLFW.GLFW_MOD_SHIFT);
        press(InputConstants.KEY_RETURN);
        assertEquals(List.of(GIF.formatted("fox") + " false"), sent);
    }

    @Test
    void scrollingNearTheEndLoadsMoreGifsAndStaysPut() throws Exception {
        useKlipy();
        search("many");
        frames(4);
        assertEquals(24, shown().cells().size());
        assertEquals(List.of("1"), pages("many"), "Nothing more is needed at the top");

        for (int step = 0; step < 100 && pages("many").size() < 2; step++) {
            scroll(CELL_X, CELL_Y);
        }
        int scroll = shown().scroll();
        ExpressionTab.Item selected = shown().selectedItem();
        assertTrue(scroll > 0);
        assertEquals(24, shown().cells().size());
        frames(4);
        assertEquals(48, shown().cells().size());
        assertEquals(scroll, shown().scroll());
        assertEquals(selected, shown().selectedItem());
        assertEquals(List.of("1", "2"), pages("many"));

        scrollToTheEnd();
        frames(8);
        assertEquals(48, shown().cells().size());
        assertNull(shown().headings().getLast().note());
        assertEquals(List.of("1", "2"), pages("many"), "The second page was the last one");
    }

    @Test
    void aShortPageLoadsNoMoreUntilThePlayerMovesDown() throws Exception {
        useKlipy();
        search("short");
        frames(8);
        assertEquals(2, shown().cells().size());
        assertTrue(shown().nearEnd());
        clickTab(ExpressionTab.EMOJI);
        clickTab(ExpressionTab.GIFS);
        click(CELL_X, CELL_Y, 1);
        press(InputConstants.KEY_UP);
        scroll(CELL_X, CELL_Y, 1);
        frames(8);
        assertEquals(List.of("1"), pages("short"));

        scroll(CELL_X, CELL_Y);
        frames(8);
        assertEquals(List.of("1", "2"), pages("short"), "One page for one step down");
        press(InputConstants.KEY_DOWN);
        frames(8);
        assertEquals(List.of("1", "2", "3"), pages("short"));
    }

    @Test
    void theBuiltInListHasNoPages() throws Exception {
        search("fox");
        frames(4);
        scrollToTheEnd();
        frames(4);
        assertEquals(1, requests.stream().filter(uri -> uri.toString().startsWith(GIFS_URL + "fox")).count());
        assertEquals(1, shown().cells().size());
        assertNull(shown().headings().getLast().note());
    }

    @Test
    void tooManySearchesKeepTheLoadedGifsAndSaySo() throws Exception {
        useKlipy();
        search("busy");
        frames(4);
        assertEquals(24, shown().cells().size());
        scrollToTheEnd();
        int scroll = shown().scroll();
        frames(8);
        assertEquals(24, shown().cells().size());
        assertEquals("Too many searches, try again soon", shown().headings().getLast().note());
        assertEquals(scroll, shown().scroll());
        assertEquals(List.of("1", "2"), pages("busy"), "Not asked again in every frame");
    }

    @Test
    void tooManySearchesShowTheBuiltInGifsWhenThereIsNothingElse() throws Exception {
        useKlipy();
        search("full");
        frames(6);
        assertEquals(List.of("cat", "dog"), labels());
        assertEquals(List.of("Built-in GIFs (search limit reached)"), shownTitles());
        assertNull(shown().headings().getLast().note());
        assertEquals("Find the perfect GIF", prompt());

        scrollToTheEnd();
        clickTab(ExpressionTab.EMOJI);
        clickTab(ExpressionTab.GIFS);
        frames(6);
        assertEquals(List.of("1"), pages("full"), "Not asked again while Klipy is busy");

        type('x');
        now += ExpressionCatalog.DEBOUNCE.toNanos();
        frames(6);
        assertEquals(List.of("cat", "dog"), labels());
        assertEquals(List.of("Built-in GIFs (search limit reached)"), shownTitles());
        assertEquals(List.of(), pages("fullx"), "Other searches wait too");
    }

    @Test
    void favoritesDoNotChangeTheResults() throws Exception {
        useKlipy();
        search("many");
        frames(4);
        List<String> results = labels();
        assertTrue(click(CELL_X, CELL_Y, 1));
        frames(1);
        assertEquals(List.of("Favorites", "Search Results"), shownTitles());
        assertEquals("many-1-0", labels().getFirst());
        assertEquals(results, labels().subList(1, labels().size()));
    }

    @Test
    void aGifThatCannotBeSentIsShownButDoesNothing() throws Exception {
        useKlipy();
        search("gone");
        frames(4);
        assertEquals(List.of("gone"), labels());
        assertTrue(click(CELL_X, CELL_Y));
        assertTrue(press(InputConstants.KEY_RETURN));
        assertTrue(click(CELL_X, CELL_Y, 1));
        assertTrue(EmotePicker.isOpen());
        assertEquals(List.of(), sent);
        assertEquals(List.of(), ExpressionFavorites.gifs());
    }

    @Test
    void theSearchNamesKlipyOnlyWhileItSuppliesTheGifs() throws Exception {
        click(TOGGLE_X, TOGGLE_Y);
        clickTab(ExpressionTab.GIFS);
        frames(4);
        assertEquals("Find the perfect GIF", prompt());

        useKlipy();
        frames(4);
        assertEquals("Search KLIPY", prompt());
        clickTab(ExpressionTab.STICKERS);
        assertEquals("Find the perfect sticker", prompt());
        clickTab(ExpressionTab.EMOJI);
        assertEquals("Find the perfect emoji", prompt());
    }

    @Test
    void rightClickKeepsAGifAsFavorite() {
        click(TOGGLE_X, TOGGLE_Y);
        clickTab(ExpressionTab.GIFS);
        assertTrue(click(LEFT + 150, CELL_Y, 1));
        assertTrue(ExpressionFavorites.isFavorite("dog"));
        assertTrue(EmotePicker.isOpen());
        assertEquals(List.of(), sent);

        clickTab(ExpressionTab.EMOJI);
        clickTab(ExpressionTab.GIFS);
        click(CELL_X, CELL_Y);
        assertEquals(List.of(GIF.formatted("dog") + " false"), sent);

        click(TOGGLE_X, TOGGLE_Y);
        clickTab(ExpressionTab.GIFS);
        click(CELL_X, CELL_Y, 1);
        assertFalse(ExpressionFavorites.isFavorite("dog"));
    }

    @Test
    void rightClickingAnEmojiOrStickerDoesNothing() {
        click(TOGGLE_X, TOGGLE_Y);
        assertTrue(click(CELL_X, CELL_Y, 1));
        clickTab(ExpressionTab.STICKERS);
        assertTrue(click(CELL_X, CELL_Y, 1));
        assertTrue(EmotePicker.isOpen());
        assertEquals("", input.getValue());
        assertEquals(List.of(), sent);
    }

    @Test
    void aGifThatSlidUnderTheMouseIsNotSentByTheSameClick() throws Exception {
        ExpressionFavorites.toggle(gif("cat"));
        ExpressionFavorites.toggle(gif("dog"));
        click(TOGGLE_X, TOGGLE_Y);
        clickTab(ExpressionTab.GIFS);
        Object picker = field(EmotePicker.class, "current").get(null);
        field(EmotePicker.class, "lastMouseX").set(picker, CELL_X);
        field(EmotePicker.class, "lastMouseY").set(picker, CELL_Y);
        click(CELL_X, CELL_Y, 1);
        assertFalse(ExpressionFavorites.isFavorite("dog"));

        click(CELL_X, CELL_Y);
        assertEquals(List.of(), sent);
        click(CELL_X, CELL_Y);
        assertEquals(List.of(GIF.formatted("cat") + " false"), sent);
    }

    @Test
    void linksThatDoNotFitInAMessageAreNotOffered() {
        click(TOGGLE_X, TOGGLE_Y);
        clickTab(ExpressionTab.STICKERS);
        "long".chars().forEach(character -> type((char) character));
        press(InputConstants.KEY_RETURN);
        assertTrue(EmotePicker.isOpen());
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest
    @CsvSource({"320, 240", "150, 120", "60, 60", "20, 20"})
    void thePickerWorksOnSmallScreens(int width, int height) {
        openChat(width, height);
        click(width - 8, height - 8);
        assertTrue(EmotePicker.isOpen());
        for (int tab = 0; tab < 3; tab++) {
            press(InputConstants.KEY_DOWN);
            press(InputConstants.KEY_PAGEDOWN);
            press(InputConstants.KEY_UP);
            press(InputConstants.KEY_TAB);
        }
        press(InputConstants.KEY_PAGEUP);
        press(InputConstants.KEY_RETURN);
        assertEquals(":heatwave: ", input.getValue());
    }

    @Test
    void clickingWorksInANarrowPopup() {
        openChat(150, 120);
        click(142, 112);
        assertTrue(click(8 + 20 + 10, 2 + 44 + 13 + 10));
        assertEquals(":party: ", input.getValue());
    }

    @Test
    void emptySectionsSayWhy() {
        assertEquals("No emoji loaded yet", note(ExpressionTab.emoji("", List.of(), List.of(), 8)));
        assertEquals("No emoji match your search", note(ExpressionTab.emoji("x", List.of("wave"), List.of(), 8)));
        assertEquals("Loading stickers...", note(ExpressionTab.stickers("", result(true, false), List.of(), 4)));
        assertEquals("Could not load stickers", note(ExpressionTab.stickers("", result(false, true), List.of(), 4)));
        assertEquals("No stickers yet", note(ExpressionTab.stickers("", result(false, false), List.of(), 4)));
        assertEquals("Loading GIFs...", note(ExpressionTab.gifs("", result(true, false), List.of())));
        assertEquals("Could not load GIFs", note(ExpressionTab.gifs("", result(false, true), List.of(gif("cat")))));
        assertEquals("No GIFs found", note(ExpressionTab.gifs("x", result(false, false), List.of())));
        assertEquals("No GIFs found", note(ExpressionTab.gifs("cat", result(false, false), List.of(gif("cat")))));
    }

    @Test
    void laterPagesSayWhatTheyAreDoing() {
        assertEquals("Loading more GIFs...", note(ExpressionTab.gifs("", result(true, false, gif("cat")), List.of())));
        assertEquals("Could not load more GIFs", note(ExpressionTab.gifs("x", result(false, true, gif("cat")), List.of())));
        assertNull(note(ExpressionTab.gifs("x", result(false, false, gif("cat")), List.of())));
    }

    @Test
    void aRateLimitIsNotCalledAFailure() {
        String limited = "Too many searches, try again soon";
        assertEquals(limited, note(ExpressionTab.gifs("", new ExpressionCatalog.Result<>(List.of(), false, false, true, true), List.of())));
        assertEquals(limited, note(ExpressionTab.gifs("x", new ExpressionCatalog.Result<>(List.of(gif("cat")), true, false, true, true), List.of())));
        assertEquals(limited, note(ExpressionTab.gifs("x", new ExpressionCatalog.Result<>(List.of(gif("cat")), false, true, true, true), List.of())));
    }

    @Test
    void theBuiltInGifsSayWhyTheyReplaceTheSearch() {
        List<ExpressionGrid.Section> shown = ExpressionTab.gifs("cat",
                new ExpressionCatalog.Result<>(List.of(gif("dog")), false, false, true, false), List.of(gif("cat")));
        assertEquals(List.of("Favorites", "Built-in GIFs (search limit reached)"), titles(shown));
        assertEquals(gifs("dog"), shown.getLast().items());
        assertNull(note(shown));
        assertEquals("Loading built-in GIFs...",
                note(ExpressionTab.gifs("", new ExpressionCatalog.Result<>(List.of(), true, false, true, false), List.of())));
        assertEquals("Too many searches, try again soon",
                note(ExpressionTab.gifs("", new ExpressionCatalog.Result<>(List.of(), false, false, true, false), List.of())));
        assertEquals("Too many searches, try again soon",
                note(ExpressionTab.gifs("", new ExpressionCatalog.Result<>(List.of(), false, true, true, false), List.of())));
    }

    @Test
    void onlyGifsWithAPreviewAndALinkCanBeKept() {
        ExpressionTab.Gif complete = new ExpressionTab.Gif(gif("cat"));
        ExpressionTab.Gif unseen = new ExpressionTab.Gif(new ExpressionCatalog.Gif("a", "a", "", GIF.formatted("a")));
        ExpressionTab.Gif unsendable = new ExpressionTab.Gif(new ExpressionCatalog.Gif("b", "b", GIF.formatted("b"), ""));
        assertTrue(complete.sendable() && complete.keepable());
        assertTrue(unseen.sendable());
        assertFalse(unseen.keepable());
        assertFalse(unsendable.sendable() || unsendable.keepable());
    }

    @Test
    void sectionsFollowTheSearch() {
        List<String> names = List.of("heatwave", "party", "wave");
        assertEquals(List.of("Frequently Used", "Server"), titles(ExpressionTab.emoji("", names, List.of("wave"), 8)));
        assertEquals(List.of("Server"), titles(ExpressionTab.emoji("wa", names, List.of("wave"), 8)));
        assertEquals(List.of("Server"), titles(ExpressionTab.emoji("", names, List.of("removed"), 8)));
        assertEquals(2, ExpressionTab.emoji("", names, names, 2).getFirst().items().size());
        assertEquals(List.of("Favorites", "Trending"), titles(ExpressionTab.gifs("", result(true, false), List.of(gif("cat")))));
        assertEquals(List.of("Search Results"), titles(ExpressionTab.gifs("fox", result(true, false), List.of(gif("cat")))));
    }

    @Test
    void gifsStackInTwoColumnsAndStayPutWhenOneGrows() {
        Map<String, Integer> heights = new LinkedHashMap<>(Map.of("a", 30, "b", 60, "c", 40, "d", 30, "e", 30));
        ExpressionGrid grid = new ExpressionGrid(104, 60);
        ExpressionGrid.Shape shape = new ExpressionGrid.Shape(2, 4, item -> heights.get(item.label()));
        List<ExpressionGrid.Section> sections = List.of(new ExpressionGrid.Section("Trending", gifs("a", "b", "c", "d", "e"), null));
        grid.show(sections, shape);
        assertEquals(new HubLayout.Rect(0, 13, 50, 30), grid.cells().get(0).bounds());
        assertEquals(new HubLayout.Rect(54, 13, 50, 60), grid.cells().get(1).bounds());
        assertEquals(new HubLayout.Rect(0, 47, 50, 40), grid.cells().get(2).bounds());
        assertEquals(new HubLayout.Rect(54, 77, 50, 30), grid.cells().get(3).bounds());

        grid.moveRows(2);
        assertEquals("e", grid.selectedItem().label());
        int onScreen = grid.cells().get(4).bounds().y() - grid.scroll();
        heights.put("a", 80);
        grid.show(sections, shape);
        assertEquals("e", grid.selectedItem().label());
        assertEquals(onScreen, grid.cells().get(4).bounds().y() - grid.scroll());
    }

    @Test
    void theGridScrollsByPixelsAndKeepsTheSelectionInView() {
        ExpressionGrid grid = new ExpressionGrid(100, 60);
        assertEquals(-1, grid.indexAt(5, 5));
        String[] names = IntStream.range(0, 50).mapToObj(index -> "g" + index).toArray(String[]::new);
        grid.show(List.of(new ExpressionGrid.Section("Trending", gifs(names), null)), new ExpressionGrid.Shape(5, 0, item -> 20));
        assertEquals(0, grid.indexAt(5, 13));
        assertEquals(-1, grid.indexAt(5, 60), "Below the visible part");

        grid.scroll(45);
        assertEquals(45, grid.scroll());
        assertEquals(10, grid.selected());
        grid.scroll(1000);
        assertEquals(213 - 60, grid.scroll());
        assertEquals(60, grid.thumb(0, 2).bottom());
        grid.move(-1000);
        assertEquals(0, grid.scroll(), "The heading of the first row shows too");
        grid.movePage(1);
        assertEquals(10, grid.selected());
        grid.movePage(-1);
        assertEquals(0, grid.selected());
    }

    @Test
    void theGridKnowsWhenItsEndIsNear() {
        ExpressionGrid grid = new ExpressionGrid(100, 60);
        ExpressionGrid.Shape shape = new ExpressionGrid.Shape(5, 0, item -> 20);
        String[] names = IntStream.range(0, 100).mapToObj(index -> "g" + index).toArray(String[]::new);
        grid.show(List.of(new ExpressionGrid.Section("Trending", gifs("a"), null)), shape);
        assertTrue(grid.nearEnd(), "Everything fits");

        grid.show(List.of(new ExpressionGrid.Section("Trending", gifs(Arrays.copyOf(names, 50)), null)), shape);
        assertFalse(grid.nearEnd());
        grid.scroll(213 - 60 - 61);
        assertFalse(grid.nearEnd());
        grid.scroll(1);
        assertTrue(grid.nearEnd());

        grid.scroll(1000);
        grid.show(List.of(new ExpressionGrid.Section("Trending", gifs(names), null)), shape);
        assertEquals(213 - 60, grid.scroll(), "More items do not move the ones in view");
        assertFalse(grid.nearEnd());
    }

    @Test
    void aNoteGoesBelowTheItems() {
        ExpressionGrid grid = new ExpressionGrid(100, 60);
        grid.show(List.of(
                new ExpressionGrid.Section("Favorites", gifs("a", "b", "c"), null),
                new ExpressionGrid.Section("Trending", gifs("d", "e", "f"), "Loading more GIFs...")),
                new ExpressionGrid.Shape(2, 4, item -> 30));
        ExpressionGrid.Heading trending = grid.headings().getLast();
        assertEquals(13 + 30 + 4 + 30 + 5, trending.y());
        assertEquals(grid.cells().getLast().bounds().bottom(), trending.noteY());
        grid.scroll(1000);
        assertEquals(trending.noteY() + ExpressionGrid.HEADING - 60, grid.scroll(), "The note can be scrolled into view");

        grid.show(List.of(new ExpressionGrid.Section("Trending", List.of(), "No GIFs found")), new ExpressionGrid.Shape(2, 4, item -> 30));
        assertEquals(ExpressionGrid.HEADING, grid.headings().getFirst().noteY());
    }

    private void search(String query) {
        click(TOGGLE_X, TOGGLE_Y);
        clickTab(ExpressionTab.GIFS);
        query.chars().forEach(character -> type((char) character));
        now += ExpressionCatalog.DEBOUNCE.toNanos();
    }

    private void scrollToTheEnd() {
        for (int step = 0; step < 100; step++) {
            scroll(CELL_X, CELL_Y);
        }
    }

    // What the picker does in every frame before it draws.
    private static void frames(int count) throws Exception {
        Method refresh = EmotePicker.class.getDeclaredMethod("refresh");
        refresh.setAccessible(true);
        for (int frame = 0; frame < count; frame++) {
            refresh.invoke(field(EmotePicker.class, "current").get(null));
        }
    }

    private static ExpressionGrid shown() throws Exception {
        return (ExpressionGrid) field(EmotePicker.class, "grid").get(field(EmotePicker.class, "current").get(null));
    }

    private static List<String> labels() throws Exception {
        return shown().cells().stream().map(cell -> cell.item().label()).toList();
    }

    private static List<String> shownTitles() throws Exception {
        return shown().headings().stream().map(ExpressionGrid.Heading::title).toList();
    }

    private static String prompt() throws Exception {
        return (String) field(EmotePicker.class, "prompt").get(field(EmotePicker.class, "current").get(null));
    }

    private List<String> pages(String query) {
        return requests.stream()
                .filter(uri -> KLIPY_HOST.equals(uri.getHost()) && parameter(uri, "q", "").equals(query))
                .map(uri -> parameter(uri, "page", ""))
                .toList();
    }

    private static String parameter(URI uri, String name, String missing) {
        return Arrays.stream(uri.getQuery().split("&"))
                .filter(parameter -> parameter.startsWith(name + "="))
                .map(parameter -> parameter.substring(name.length() + 1))
                .findFirst()
                .orElse(missing);
    }

    private String answer(URI uri) throws IOException {
        requests.add(uri);
        if (uri.toString().equals(STICKERS_URL)) {
            return "[" + sticker("1", "yes") + "," + sticker("2", "nope") + "," + sticker("3", "long" + "x".repeat(250)) + "]";
        }
        if (uri.toString().equals(SOURCE_URL)) {
            return klipy ? "{\"provider\":\"klipy\",\"appKey\":\"test-key\"}" : "{\"provider\":null}";
        }
        if (KLIPY_HOST.equals(uri.getHost())) {
            return klipyAnswer(parameter(uri, "q", ""), Integer.parseInt(parameter(uri, "page", "1")));
        }
        return parameter(uri, "q", "").equals("fox") ? "[" + json(gif("fox")) + "]"
                : "[" + json(gif("cat")) + "," + json(gif("dog")) + "]";
    }

    private static String klipyAnswer(String query, int page) throws IOException {
        if (query.equals("full") || query.equals("busy") && page > 1) {
            throw new EmoteCatalog.RateLimitedException();
        }
        String name = query.isEmpty() ? "trending" : query;
        String items = query.equals("gone") ? klipyGif(1, "gone", "https://example.com/gone")
                : IntStream.range(0, query.equals("short") ? 2 : 24)
                        .mapToObj(index -> klipyGif(page * 100 + index, name + "-" + page + "-" + index,
                                "https://static.klipy.com/ii/" + name + "-" + page + "-" + index))
                        .collect(Collectors.joining(","));
        return "{\"result\":true,\"data\":{\"data\":[%s],\"current_page\":%d,\"per_page\":24,\"has_next\":%b}}"
                .formatted(items, page, query.equals("short") || page == 1 && !query.equals("gone"));
    }

    private static String klipyGif(int id, String title, String url) {
        String file = "{\"url\":\"%s\",\"width\":200,\"height\":120,\"size\":1000}";
        return "{\"id\":%d,\"slug\":\"%s\",\"title\":\"%s\",\"file\":{\"sm\":{\"webp\":%s},\"md\":{\"gif\":%s}}}"
                .formatted(id, title, title, file.formatted(url + ".webp"), file.formatted(url + ".gif"));
    }

    private static String sticker(String id, String name) {
        return "{\"id\":\"%s\",\"name\":\"%s\",\"format\":\"png\",\"url\":\"%s\"}".formatted(id, name, STICKER.formatted(name));
    }

    private static String json(ExpressionCatalog.Gif gif) {
        return "{\"id\":\"%s\",\"title\":\"%s\",\"previewUrl\":\"%s\",\"url\":\"%s\"}"
                .formatted(gif.id(), gif.title(), gif.previewUrl(), gif.url());
    }

    private static ExpressionCatalog.Gif gif(String name) {
        return new ExpressionCatalog.Gif(name, name, GIF.formatted(name + "-small"), GIF.formatted(name));
    }

    private static List<ExpressionTab.Item> gifs(String... names) {
        return Arrays.stream(names).<ExpressionTab.Item>map(name -> new ExpressionTab.Gif(gif(name))).toList();
    }

    @SafeVarargs
    private static <T> ExpressionCatalog.Result<T> result(boolean loading, boolean failed, T... items) {
        return new ExpressionCatalog.Result<>(List.of(items), loading, failed);
    }

    private static String note(List<ExpressionGrid.Section> sections) {
        return sections.getLast().note();
    }

    private static List<String> titles(List<ExpressionGrid.Section> sections) {
        return sections.stream().map(ExpressionGrid.Section::title).toList();
    }

    private static ExpressionCatalog catalog() throws Exception {
        return (ExpressionCatalog) field(ExpressionCatalog.class, "INSTANCE").get(null);
    }

    private static Map<Field, Object> catalogState(ExpressionCatalog catalog) throws Exception {
        Map<Field, Object> state = new LinkedHashMap<>();
        for (Field field : ExpressionCatalog.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                state.put(field, field.get(catalog));
            }
        }
        return state;
    }

    private static void restoreCatalog(Map<Field, Object> state) throws Exception {
        for (Map.Entry<Field, Object> entry : state.entrySet()) {
            entry.getKey().set(catalog(), entry.getValue());
        }
    }

    private void clickTab(ExpressionTab tab) {
        assertTrue(click(LEFT + 33 + 67 * tab.ordinal(), TABS_Y));
    }

    private boolean press(int key) {
        return press(key, 0);
    }

    private boolean press(int key, int modifiers) {
        ScreenEvent.KeyPressed.Pre event = new ScreenEvent.KeyPressed.Pre(screen, key, 0, modifiers);
        EmotePicker.onKeyPressed(event);
        return event.isCanceled();
    }

    private void release(int key) {
        ScreenEvent.KeyReleased.Pre event = new ScreenEvent.KeyReleased.Pre(screen, key, 0, 0);
        EmotePicker.onKeyReleased(event);
        assertFalse(event.isCanceled());
    }

    private boolean type(char character) {
        ScreenEvent.CharacterTyped.Pre event = new ScreenEvent.CharacterTyped.Pre(screen, character, 0);
        EmotePicker.onCharacterTyped(event);
        return event.isCanceled();
    }

    private boolean click(double x, double y) {
        return click(x, y, 0);
    }

    private boolean click(double x, double y, int button) {
        ScreenEvent.MouseButtonPressed.Pre event = new ScreenEvent.MouseButtonPressed.Pre(screen, x, y, button);
        EmotePicker.onMousePressed(event);
        return event.isCanceled();
    }

    private boolean scroll(double x, double y) {
        return scroll(x, y, -1);
    }

    private boolean scroll(double x, double y, double delta) {
        ScreenEvent.MouseScrolled.Pre event = new ScreenEvent.MouseScrolled.Pre(screen, x, y, 0, delta);
        EmotePicker.onMouseScrolled(event);
        return event.isCanceled();
    }

    private static EmoteGrid numbered(int count) {
        return grid(3, 2, IntStream.range(0, count).mapToObj(index -> "emote" + index).toArray(String[]::new));
    }

    private static EmoteGrid grid(int columns, int rows, String... names) {
        EmoteGrid grid = new EmoteGrid(columns, rows);
        grid.setNames(List.of(names));
        return grid;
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

    private final class RecordingScreen extends ChatScreen {
        private RecordingScreen() {
            super("");
        }

        @Override
        public void handleChatInput(String message, boolean addToRecentChat) {
            sent.add(message + " " + addToRecentChat);
        }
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
