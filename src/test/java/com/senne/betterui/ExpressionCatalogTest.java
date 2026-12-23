package com.senne.betterui;

import com.senne.betterui.ExpressionCatalog.Gif;
import com.senne.betterui.ExpressionCatalog.Result;
import com.senne.betterui.ExpressionCatalog.Sticker;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ExpressionCatalogTest {
    private static final String API_BASE = "https://bot.example.org";
    private static final String STICKERS_URL = API_BASE + "/clanker/api/v1/stickers";
    private static final String GIFS_URL = API_BASE + "/clanker/api/v1/gifs?limit=24&q=";
    private static final String WAVE_URL = "https://media.discordapp.net/stickers/749054660769218631.png?size=160";
    private static final Sticker WAVE = new Sticker("749054660769218631", "Wave", "png", WAVE_URL);
    private static final String CAT_URL = "https://media.giphy.com/media/cat/giphy.gif";
    private static final String CAT_PREVIEW = "https://media.giphy.com/media/cat/200w.webp";
    private static final Gif CAT = new Gif("cat", "Cat", CAT_PREVIEW, CAT_URL);
    private static final Gif DOG = new Gif("dog", "Dog", CAT_PREVIEW, "https://media.giphy.com/media/dog/giphy.gif");

    private final Map<String, Object> answers = new HashMap<>();
    private final List<String> requests = new ArrayList<>();
    private final Queue<Runnable> background = new ArrayDeque<>();
    // Close to the overflow, because System.nanoTime() may wrap around.
    private long now = Long.MAX_VALUE - 1;
    // Created before the base is configured, like the shared catalog in the game.
    private final ExpressionCatalog catalog = new ExpressionCatalog(this::answer, background::add, () -> now);
    @TempDir
    Path directory;
    private ChatConfig.Values originalConfig;

    @BeforeEach
    void configureServer() {
        originalConfig = ChatConfig.current();
        configure("{\"apiBaseUrl\":\"" + API_BASE + "\"}");
    }

    @AfterEach
    void restoreConfig() {
        ChatConfig.set(directory.resolve("restore.json"), originalConfig);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"apiBaseUrl\":\"\"}", "{\"emotesUrl\":\"https://example.com/emotes\"}"})
    void nothingIsRequestedWithoutAnApiBase(String config) {
        configure(config);
        for (int i = 0; i < 2; i++) {
            assertItems(List.of(), catalog.pollStickers());
            assertItems(List.of(), catalog.pollGifs(""));
            search("cat");
            runBackground();
            advance(ExpressionCatalog.REJECTED_RETRY);
        }
        assertEquals(List.of(), requests);
    }

    @Test
    void theApiBaseMayHaveAPathAndATrailingSlash() {
        configure("{\"apiBaseUrl\":\"https://example.org/prefix/\",\"emotesUrl\":\"https://example.com/emotes\"}");
        catalog.pollStickers();
        runBackground();
        catalog.pollGifs("");
        runBackground();
        search("cat");
        runBackground();
        assertEquals(List.of("https://example.org/prefix/clanker/api/v1/stickers",
                "https://example.org/prefix/clanker/api/v1/gifs?limit=24&q=",
                "https://example.org/prefix/clanker/api/v1/gifs?limit=24&q=cat"), requests);
    }

    @Test
    void stickersLoadInTheBackgroundOnce() {
        answers.put(STICKERS_URL, "[" + json(WAVE) + "]");
        assertLoading(catalog.pollStickers());
        assertLoading(catalog.pollStickers());
        assertEquals(1, background.size());
        assertEquals(List.of(), requests);
        runBackground();
        assertItems(List.of(WAVE), catalog.pollStickers());
        advance(Duration.ofDays(1));
        assertItems(List.of(WAVE), catalog.pollStickers());
        assertEquals(List.of(STICKERS_URL), requests);
        assertEquals(0, background.size());
    }

    @Test
    void anEmptyListIsCompleteAndNotFailed() {
        answers.put(STICKERS_URL, "[]");
        catalog.pollStickers();
        runBackground();
        assertItems(List.of(), catalog.pollStickers());
        catalog.pollStickers();
        assertEquals(0, background.size());
    }

    @Test
    void aBusyServerIsRetriedWithBackoffUntilItAnswers() {
        answers.put(STICKERS_URL, new IOException("HTTP 503"));
        catalog.pollStickers();
        runBackground();
        assertLoading(catalog.pollStickers());
        assertEquals(0, background.size());

        advance(ExpressionCatalog.FIRST_RETRY.minusNanos(1));
        catalog.pollStickers();
        assertEquals(0, background.size());
        advance(Duration.ofNanos(1));
        catalog.pollStickers();
        runBackground();
        assertLoading(catalog.pollStickers());

        advance(ExpressionCatalog.FIRST_RETRY.multipliedBy(2));
        catalog.pollStickers();
        runBackground();
        assertFailed(catalog.pollStickers());
        assertEquals(ExpressionCatalog.MAX_ATTEMPTS, requests.size());

        answers.put(STICKERS_URL, "[" + json(WAVE) + "]");
        advance(ExpressionCatalog.FIRST_RETRY.multipliedBy(4));
        assertFailed(catalog.pollStickers());
        runBackground();
        assertItems(List.of(WAVE), catalog.pollStickers());
    }

    @Test
    void aRejectedRequestFailsAtOnceAndIsRetriedSlowly() {
        answers.put(STICKERS_URL, new EmoteCatalog.RejectedException("HTTP 404"));
        catalog.pollStickers();
        runBackground();
        assertFailed(catalog.pollStickers());
        advance(ExpressionCatalog.REJECTED_RETRY.minusNanos(1));
        assertFailed(catalog.pollStickers());
        assertEquals(0, background.size());

        answers.put(STICKERS_URL, new IOException("HTTP 503"));
        advance(Duration.ofNanos(1));
        assertFailed(catalog.pollStickers());
        runBackground();
        assertFailed(catalog.pollStickers());
        assertEquals(2, requests.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "{\"stickers\":[]}", "\"text\"", "["})
    void otherDocumentsFail(String document) {
        answers.put(STICKERS_URL, document);
        catalog.pollStickers();
        runBackground();
        assertFailed(catalog.pollStickers());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://evil.example/sticker.png",
        "http://media.discordapp.net/stickers/1.png",
        "https://media.discordapp.net/stickers/1.json",
        "https://media.discordapp.net/stickers/1.png /op me",
        "https://media.discordapp.net/stickers/1.png\\n/op me"
    })
    void stickersThatCannotBeSentAsAnImageAreSkipped(String url) {
        answers.put(STICKERS_URL,
                "[" + json(new Sticker("1", "Bad", "png", url)) + "," + json(WAVE) + "]");
        catalog.pollStickers();
        runBackground();
        assertItems(List.of(WAVE), catalog.pollStickers());
    }

    @Test
    void incompleteEntriesAreSkipped() {
        answers.put(STICKERS_URL, "[null,5,[],{},{\"id\":1,\"name\":\"a\",\"format\":\"png\",\"url\":\""
                + WAVE_URL + "\"},{\"id\":\"1\",\"name\":\"a\",\"url\":\"" + WAVE_URL + "\"}," + json(WAVE) + "]");
        catalog.pollStickers();
        runBackground();
        assertItems(List.of(WAVE), catalog.pollStickers());
    }

    @Test
    void aLinkMustFitInOneChatMessage() {
        String longest = urlOfLength(SharedConstants.MAX_CHAT_LENGTH);
        Sticker fits = new Sticker("1", "Fits", "gif", longest);
        Sticker tooLong = new Sticker("2", "Too long", "gif", urlOfLength(SharedConstants.MAX_CHAT_LENGTH + 1));
        answers.put(STICKERS_URL, "[" + json(tooLong) + "," + json(fits) + "]");
        catalog.pollStickers();
        runBackground();
        assertItems(List.of(fits), catalog.pollStickers());
    }

    @Test
    void gifsNeedASafePreviewWhichMayBeLongOrAVideo() {
        Gif unsafePreview = new Gif("1", "Bad", "https://evil.example/cat.gif", CAT_URL);
        Gif videoLink = new Gif("2", "Bad", CAT_PREVIEW, "https://media.giphy.com/media/cat/giphy.mp4");
        Gif videoPreview = new Gif("3", "", "https://media.giphy.com/media/cat/giphy.mp4", CAT_URL);
        Gif longPreview = new Gif("4", "Long", urlOfLength(SharedConstants.MAX_CHAT_LENGTH + 1), CAT_URL);
        answer("", unsafePreview, videoLink, videoPreview, longPreview);
        catalog.pollGifs("");
        runBackground();
        assertItems(List.of(videoPreview, longPreview), catalog.pollGifs(""));
    }

    @Test
    void aBlankSearchLoadsTheTrendingGifsAtOnce() {
        answer("", CAT);
        assertLoading(catalog.pollGifs("  "));
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs(""));
        assertEquals(List.of(GIFS_URL), requests);
    }

    @Test
    void typingOnlySearchesForTheLastText() {
        answer("cat", CAT);
        for (String typed : List.of("c", "ca", "cat")) {
            assertLoading(catalog.pollGifs(typed));
            advance(ExpressionCatalog.DEBOUNCE.minusNanos(1));
            assertLoading(catalog.pollGifs(typed));
        }
        assertEquals(0, background.size());
        advance(Duration.ofNanos(1));
        assertLoading(catalog.pollGifs("cat "));
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs("cat"));
        assertEquals(List.of(GIFS_URL + "cat"), requests);
    }

    @Test
    void searchesAreEncodedAndLimitedToWhatTheServerAccepts() {
        search("a&limit=1 #\u00e9");
        runBackground();
        search("\uD83D\uDE00".repeat(ExpressionCatalog.MAX_QUERY + 1));
        runBackground();
        assertEquals(List.of(GIFS_URL + "a%26limit%3D1+%23%C3%A9",
                GIFS_URL + "%F0%9F%98%80".repeat(ExpressionCatalog.MAX_QUERY)), requests);
    }

    @Test
    void anotherSearchNeverShowsTheEarlierResults() {
        answer("cat", CAT);
        answer("dog", DOG);
        search("cat");
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs("cat"));
        assertLoading(catalog.pollGifs("dog"));
        advance(ExpressionCatalog.DEBOUNCE);
        assertLoading(catalog.pollGifs("dog"));
        runBackground();
        assertItems(List.of(DOG), catalog.pollGifs("dog"));
        assertItems(List.of(CAT), catalog.pollGifs("cat"));
        assertEquals(2, requests.size());
    }

    @Test
    void anAbandonedSearchIsCancelledAndSearchedAgainAfterTheDebounce() {
        answer("cat", CAT);
        search("cat");
        catalog.pollGifs("dog");
        runBackground();
        assertEquals(List.of(), requests);

        assertLoading(catalog.pollGifs("cat"));
        assertEquals(0, background.size());
        advance(ExpressionCatalog.DEBOUNCE);
        assertLoading(catalog.pollGifs("cat"));
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs("cat"));
    }

    @Test
    void anAnswerThatArrivedBeforeTheSearchChangedIsKept() {
        answer("cat", CAT);
        search("cat");
        runBackground();
        assertLoading(catalog.pollGifs("dog"));
        assertItems(List.of(CAT), catalog.pollGifs("cat"));
        assertEquals(1, requests.size());
    }

    @Test
    void onlyTheMostRecentSearchesAreKept() {
        answer("", CAT);
        catalog.pollGifs("");
        for (int i = 0; i < ExpressionCatalog.MAX_SEARCHES; i++) {
            answer("q" + i, DOG);
            search("q" + i);
            runBackground();
        }
        requests.clear();
        assertItems(List.of(DOG), catalog.pollGifs("q0"));
        assertLoading(catalog.pollGifs(""));
        runBackground();
        assertEquals(List.of(GIFS_URL), requests);
    }

    @Test
    void theItemsCannotBeChanged() {
        List<Gif> items = new ArrayList<>(List.of(CAT));
        Result<Gif> result = new Result<>(items, false, false);
        items.clear();
        assertEquals(List.of(CAT), result.items());
        assertThrows(UnsupportedOperationException.class, () -> result.items().clear());
    }

    private void configure(String json) {
        ChatConfig.set(directory.resolve("betterui-client.json"), ChatConfig.parse(json));
    }

    private void search(String query) {
        catalog.pollGifs(query);
        advance(ExpressionCatalog.DEBOUNCE);
        catalog.pollGifs(query);
    }

    private void advance(Duration duration) {
        now += duration.toNanos();
    }

    private void runBackground() {
        for (Runnable task = background.poll(); task != null; task = background.poll()) {
            task.run();
        }
    }

    private String answer(URI uri) throws IOException {
        requests.add(uri.toString());
        Object answer = answers.getOrDefault(uri.toString(), "[]");
        if (answer instanceof IOException failure) {
            throw failure;
        }
        return (String) answer;
    }

    private void answer(String encodedQuery, Gif... gifs) {
        List<String> entries = new ArrayList<>();
        for (Gif gif : gifs) {
            entries.add("{\"id\":\"" + gif.id() + "\",\"title\":\"" + gif.title() + "\",\"previewUrl\":\""
                    + gif.previewUrl() + "\",\"url\":\"" + gif.url() + "\"}");
        }
        answers.put(GIFS_URL + encodedQuery, "[" + String.join(",", entries) + "]");
    }

    private static String json(Sticker sticker) {
        return "{\"id\":\"" + sticker.id() + "\",\"name\":\"" + sticker.name() + "\",\"format\":\"" + sticker.format()
                + "\",\"url\":\"" + sticker.url() + "\"}";
    }

    private static String urlOfLength(int length) {
        String start = "https://media.giphy.com/media/";
        String end = "/giphy.gif";
        return start + "a".repeat(length - start.length() - end.length()) + end;
    }

    private static void assertLoading(Result<?> result) {
        assertEquals(new Result<>(List.of(), true, false), result);
    }

    private static void assertFailed(Result<?> result) {
        assertEquals(new Result<>(List.of(), false, true), result);
    }

    private static <T> void assertItems(List<T> items, Result<T> result) {
        assertEquals(new Result<>(items, false, false), result);
    }
}
