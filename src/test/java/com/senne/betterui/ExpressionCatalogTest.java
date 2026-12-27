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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpressionCatalogTest {
    private static final String API_BASE = "https://bot.example.org";
    private static final String STICKERS_URL = API_BASE + "/clanker/api/v1/stickers";
    private static final String GIFS_URL = API_BASE + "/clanker/api/v1/gifs?limit=24&q=";
    private static final String SOURCE_URL = API_BASE + "/clanker/api/v1/gifs/source";
    private static final String KEY = "test-key";
    private static final String WAVE_URL = "https://media.discordapp.net/stickers/749054660769218631.png?size=160";
    private static final Sticker WAVE = new Sticker("749054660769218631", "Wave", "png", WAVE_URL);
    private static final String CAT_URL = "https://media.giphy.com/media/cat/giphy.gif";
    private static final String CAT_PREVIEW = "https://media.giphy.com/media/cat/200w.webp";
    private static final Gif CAT = new Gif("cat", "Cat", CAT_PREVIEW, CAT_URL);
    private static final Gif DOG = new Gif("dog", "Dog", CAT_PREVIEW, "https://media.giphy.com/media/dog/giphy.gif");
    private static final Gif FOX = new Gif("fox", "Fox", CAT_PREVIEW, "https://media.giphy.com/media/fox/giphy.gif");

    private final Map<String, Object> answers = new HashMap<>();
    private final List<String> requests = new ArrayList<>();
    private final List<String> sources = new ArrayList<>();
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
        connect();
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
        assertEquals(List.of(SOURCE_URL), sources);
    }

    @Test
    void theApiBaseMayHaveAPathAndATrailingSlash() {
        configure("{\"apiBaseUrl\":\"https://example.org/prefix/\",\"emotesUrl\":\"https://example.com/emotes\"}");
        catalog.pollStickers();
        runBackground();
        connect();
        assertEquals("https://example.org/prefix/clanker/api/v1/gifs/source", sources.getLast());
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
    void theServersOwnListHasNoMorePages() {
        answer("cat", CAT);
        search("cat");
        runBackground();
        for (int i = 0; i < 3; i++) {
            assertItems(List.of(CAT), more("cat"));
        }
        assertEquals(0, background.size());
        assertEquals(List.of(GIFS_URL + "cat"), requests);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "cat"})
    void withAKeyTheGifsComeFromKlipyOnly(String query) {
        useKlipy();
        List<Gif> gifs = klipy(query, 1, false, "one", "two");
        search(query);
        assertKlipyLoading(List.of(), catalog.pollGifs(query));
        runBackground();
        assertKlipy(gifs, catalog.pollGifs(query));
        advance(Duration.ofDays(1));
        assertKlipy(gifs, catalog.pollGifs(query));
        assertEquals(0, background.size());
        assertEquals(List.of(address(query, 1)), requests);
        assertEquals(List.of(SOURCE_URL, SOURCE_URL), sources, "Once for every time that the player joined");
    }

    @Test
    void searchesWaitForTheFirstAnswerAboutTheKey() {
        answers.put(SOURCE_URL, source(KEY));
        catalog.renewKey();
        search("cat");
        assertLoading(catalog.pollGifs("cat"));
        assertEquals(1, background.size());
        runBackground();
        assertEquals(List.of(), requests);
        assertKlipyLoading(List.of(), catalog.pollGifs("cat"));
        runBackground();
        assertEquals(List.of(address("cat", 1)), requests);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"provider\":null}", "{\"provider\":\"other\",\"appKey\":\"key\"}", "{}", "[]", "", "["})
    void aServerWithoutAKeyIsNotAskedAgain(String document) {
        usesItsOwnGifsAfter(document);
    }

    @Test
    void anOldServerWithoutTheSourceIsNotAskedAgain() {
        usesItsOwnGifsAfter(new EmoteCatalog.RejectedException(404));
    }

    private void usesItsOwnGifsAfter(Object source) {
        answers.put(SOURCE_URL, source);
        answer("", CAT);
        catalog.renewKey();
        sources.clear();
        connect();
        catalog.pollGifs("");
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs(""));
        advance(Duration.ofDays(1));
        assertItems(List.of(CAT), catalog.pollGifs(""));
        assertEquals(0, background.size());
        assertEquals(List.of(SOURCE_URL), sources);
        assertEquals(List.of(GIFS_URL), requests);
    }

    @Test
    void aBusyServerIsAskedForTheKeyAgainWithoutReplacingWhatIsShown() {
        answers.put(SOURCE_URL, new IOException("HTTP 503"));
        answer("", CAT);
        catalog.renewKey();
        connect();
        assertLoading(catalog.pollGifs(""));
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs(""));

        answers.put(SOURCE_URL, source(KEY));
        List<Gif> gifs = klipy("", 1, false, "one");
        watch(ExpressionCatalog.FIRST_RETRY);
        assertEquals(1, background.size());
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs(""));
        assertEquals(0, background.size());

        lookAway();
        assertKlipyLoading(List.of(), catalog.pollGifs(""));
        runBackground();
        assertKlipy(gifs, catalog.pollGifs(""));
    }

    @Test
    void askingForMoreEveryFrameLoadsEveryPageOnceAndComplete() {
        useKlipy();
        List<Gif> first = klipy("cat", 1, true, "a", "b");
        List<Gif> second = klipy("cat", 2, true, "b", "c");
        List<Gif> third = klipy("cat", 3, false, "a", "d");
        catalog.pollMoreGifs("cat");
        assertEquals(0, background.size());
        search("cat");
        runBackground();
        assertKlipy(first, catalog.pollGifs("cat"));
        assertEquals(0, background.size());

        for (int i = 0; i < 3; i++) {
            assertKlipyLoading(first, more("cat"));
        }
        assertEquals(1, background.size());
        runBackground();
        assertKlipy(join(first, second), catalog.pollGifs("cat"));
        more("cat");
        runBackground();
        for (int i = 0; i < 3; i++) {
            assertKlipy(join(first, second, third), more("cat"));
        }
        assertEquals(0, background.size());
        assertEquals(List.of(address("cat", 1), address("cat", 2), address("cat", 3)), requests);
    }

    @Test
    void theGifsGoOnForAsLongAsKlipyHasMore() {
        firstPage();
        int pages = 100;
        for (int page = 2; page <= pages; page++) {
            klipy("", page, true, "gif" + page);
            more("");
            runBackground();
            catalog.pollGifs("");
        }
        assertEquals(pages + 1, catalog.pollGifs("").items().size());
        assertEquals(pages, requests.size());
        assertEquals(address("", pages), requests.getLast());
    }

    @Test
    void anEmptyPageIsTheEnd() {
        useKlipy();
        klipy("nothing", 1, true);
        search("nothing");
        runBackground();
        for (int i = 0; i < 3; i++) {
            assertKlipy(List.of(), more("nothing"));
        }
        assertEquals(0, background.size());
        assertEquals(List.of(address("nothing", 1)), requests);
    }

    @Test
    void tooManySearchesPauseAllOfThemAndKeepThePages() {
        List<Gif> first = firstPage();
        answers.put(address("", 2), new EmoteCatalog.RateLimitedException());
        more("");
        runBackground();
        assertLimited(first, catalog.pollGifs(""));
        assertLimited(first, more(""));

        List<Gif> cats = klipy("cat", 1, false, "cat");
        answer("cat", CAT);
        assertLimitedLoading(catalog.pollGifs("cat"));
        assertEquals(0, background.size());
        advance(ExpressionCatalog.DEBOUNCE);
        assertLimitedLoading(catalog.pollGifs("cat"));
        runBackground();
        assertLimitedFallback(List.of(CAT), catalog.pollGifs("cat"));
        assertLimited(first, catalog.pollGifs(""));
        advance(ExpressionCatalog.LIMITED_RETRY.minus(ExpressionCatalog.DEBOUNCE).minusNanos(1));
        assertLimitedFallback(List.of(CAT), catalog.pollGifs("cat"));
        assertEquals(0, background.size());
        advance(Duration.ofNanos(1));
        assertItems(List.of(CAT), catalog.pollGifs("cat"));
        assertEquals(0, background.size());
        lookAway();
        assertKlipyLoading(List.of(), catalog.pollGifs("cat"));
        runBackground();
        assertKlipy(cats, catalog.pollGifs("cat"));

        List<Gif> second = klipy("", 2, false, "three");
        assertKlipyLoading(first, catalog.pollGifs(""));
        runBackground();
        assertKlipy(join(first, second), catalog.pollGifs(""));
        assertEquals(List.of(address("", 1), address("", 2), GIFS_URL + "cat", address("cat", 1), address("", 2)), requests);
    }

    @Test
    void aLimitedFirstPageShowsTheServersOwnGifsAndIsRetriedSlowly() {
        useKlipy();
        answers.put(address("", 1), new EmoteCatalog.RateLimitedException());
        answer("", CAT);
        for (int attempt = 1; attempt <= ExpressionCatalog.MAX_ATTEMPTS + 1; attempt++) {
            assertKlipyLoading(List.of(), catalog.pollGifs(""));
            runBackground();
            catalog.pollGifs("");
            runBackground();
            assertLimitedFallback(List.of(CAT), more(""));
            advance(ExpressionCatalog.LIMITED_RETRY.minusNanos(1));
            assertLimitedFallback(List.of(CAT), more(""));
            assertEquals(0, background.size());
            advance(Duration.ofNanos(1));
            assertItems(List.of(CAT), catalog.pollGifs(""));
            assertEquals(0, background.size());
            lookAway();
        }
        assertEquals(ExpressionCatalog.MAX_ATTEMPTS + 1, Collections.frequency(requests, address("", 1)));
        assertEquals(1, Collections.frequency(requests, GIFS_URL));
        assertEquals(ExpressionCatalog.MAX_ATTEMPTS + 2, requests.size());
    }

    @Test
    void aLimitWithoutAnyGifsLastsAsLong() {
        useKlipy();
        answers.put(address("", 1), new EmoteCatalog.RateLimitedException());
        answers.put(GIFS_URL, new EmoteCatalog.RejectedException(404));
        catalog.pollGifs("");
        runBackground();
        assertLimitedLoading(catalog.pollGifs(""));
        runBackground();
        Result<Gif> nothing = new Result<>(List.of(), false, true, true, false);
        assertEquals(nothing, catalog.pollGifs(""));
        advance(ExpressionCatalog.LIMITED_RETRY.minusNanos(1));
        assertEquals(nothing, catalog.pollGifs(""));
        assertEquals(0, background.size());
        advance(Duration.ofNanos(1));
        assertKlipyLoading(List.of(), catalog.pollGifs(""));
        assertEquals(1, background.size());
    }

    @Test
    void anyOtherAnswerEndsTheLimit() {
        useKlipy();
        answer("", CAT);
        answers.put(address("", 1), new EmoteCatalog.RateLimitedException());
        catalog.pollGifs("");
        runBackground();
        catalog.pollGifs("");
        runBackground();
        assertLimitedFallback(List.of(CAT), catalog.pollGifs(""));
        answers.put(address("", 1), "{\"result\":false}");
        advance(ExpressionCatalog.LIMITED_RETRY);
        assertKlipyLoading(List.of(), catalog.pollGifs(""));
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs(""));
        assertEquals(0, background.size());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aLimitOnASearchThatWasLeftCountsForTheNext(boolean answeredBefore) {
        useKlipy();
        answers.put(address("cat", 1), new EmoteCatalog.RateLimitedException());
        answer("dog", DOG);
        search("cat");
        if (answeredBefore) {
            runBackground();
        }
        catalog.pollGifs("dog");
        runBackground();
        advance(ExpressionCatalog.DEBOUNCE);
        assertLimitedLoading(catalog.pollGifs("dog"));
        runBackground();
        assertLimitedFallback(List.of(DOG), catalog.pollGifs("dog"));
        assertEquals(0, background.size());
        assertEquals(List.of(address("cat", 1), GIFS_URL + "dog"), requests);
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 400, 503})
    void anAnswerToAnOlderSearchDoesNotEndTheLimit(int status) {
        useKlipy();
        if (status == 200) {
            klipy("cat", 1, false, "cat");
        } else {
            answers.put(address("cat", 1), status == 503 ? new IOException("HTTP 503") : new EmoteCatalog.RejectedException(status));
        }
        answers.put(address("dog", 1), new EmoteCatalog.RateLimitedException());
        answer("dog", DOG);
        answer("fox", FOX);
        search("cat");
        Runnable older = background.remove();
        search("dog");
        runBackground();
        assertLimitedLoading(catalog.pollGifs("dog"));
        older.run();
        runBackground();
        assertLimitedFallback(List.of(DOG), catalog.pollGifs("dog"));

        search("fox");
        runBackground();
        advance(Duration.ofMinutes(5).minus(ExpressionCatalog.DEBOUNCE).minusNanos(1));
        assertLimitedFallback(List.of(FOX), catalog.pollGifs("fox"));
        assertEquals(0, background.size());
        assertEquals(List.of(address("dog", 1), address("cat", 1), GIFS_URL + "dog", GIFS_URL + "fox"), requests);
        advance(ExpressionCatalog.LIMITED_RETRY);
        assertKlipyLoading(List.of(), catalog.pollGifs("fox"));
        assertEquals(1, background.size());
    }

    @Test
    void joiningAgainKeepsTheGifsAndOnlyAsksForTheKey() {
        List<Gif> first = firstPage();
        requests.clear();
        sources.clear();
        answers.put(SOURCE_URL, source("next-key"));
        catalog.renewKey();
        assertKlipy(first, catalog.pollGifs(""));
        runBackground();
        assertKlipy(first, catalog.pollGifs(""));
        assertEquals(0, background.size());
        assertEquals(List.of(), requests);
        assertEquals(List.of(SOURCE_URL), sources);

        more("");
        runBackground();
        assertEquals(List.of(Klipy.uri("next-key", "", 2).toString()), requests);
    }

    @Test
    void joiningAgainDoesNotEndTheLimit() {
        useKlipy();
        answers.put(address("", 1), new EmoteCatalog.RateLimitedException());
        catalog.pollGifs("");
        runBackground();
        catalog.pollGifs("");
        catalog.renewKey();
        answer("cat", CAT);
        search("cat");
        runBackground();
        assertLimitedLoading(catalog.pollGifs("cat"));
        runBackground();
        assertLimitedFallback(List.of(CAT), catalog.pollGifs("cat"));
        assertEquals(0, background.size());
        assertEquals(List.of(address("", 1), GIFS_URL + "cat"), requests);
    }

    @Test
    void aServerThatLostItsKeyShowsItsOwnGifs() {
        firstPage();
        answers.put(SOURCE_URL, "{\"provider\":null}");
        answer("", CAT);
        catalog.renewKey();
        catalog.pollGifs("");
        runBackground();
        assertLoading(catalog.pollGifs(""));
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs(""));
    }

    @Test
    void anOutageShowsTheServersOwnGifsUntilThePlayerReturns() {
        useKlipy();
        answers.put(address("", 1), new IOException("HTTP 503"));
        answer("", CAT);
        answer("dog", DOG);
        catalog.pollGifs("");
        runBackground();
        assertLoading(catalog.pollGifs(""));
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs(""));

        search("dog");
        runBackground();
        assertItems(List.of(DOG), catalog.pollGifs("dog"));
        assertItems(List.of(CAT), catalog.pollGifs(""));
        assertEquals(List.of(address("", 1), GIFS_URL, GIFS_URL + "dog"), requests);

        List<Gif> gifs = klipy("", 1, false, "one");
        watch(ExpressionCatalog.FIRST_RETRY);
        assertItems(List.of(CAT), more(""));
        assertEquals(0, background.size());
        lookAway();
        assertKlipyLoading(List.of(), catalog.pollGifs(""));
        runBackground();
        assertKlipy(gifs, catalog.pollGifs(""));
    }

    @Test
    void klipyIsTriedAgainAtOnceWhileThereIsNothingToShow() {
        useKlipy();
        answers.put(address("", 1), new IOException("HTTP 503"));
        answers.put(GIFS_URL, new EmoteCatalog.RejectedException(404));
        catalog.pollGifs("");
        runBackground();
        catalog.pollGifs("");
        runBackground();
        assertFailed(catalog.pollGifs(""));

        List<Gif> gifs = klipy("", 1, false, "one");
        watch(ExpressionCatalog.FIRST_RETRY);
        runBackground();
        assertKlipy(gifs, catalog.pollGifs(""));
    }

    @Test
    void anOutageOfALaterPageKeepsThePagesAndIsRetried() {
        List<Gif> first = firstPage();
        answers.put(address("", 2), new IOException("HTTP 503"));
        Duration delay = ExpressionCatalog.FIRST_RETRY;
        for (int attempt = 1; attempt <= ExpressionCatalog.MAX_ATTEMPTS; attempt++) {
            more("");
            runBackground();
            boolean failed = attempt == ExpressionCatalog.MAX_ATTEMPTS;
            Result<Gif> expected = new Result<>(first, !failed, failed, false, true);
            assertEquals(expected, more(""));
            advance(delay.minusNanos(1));
            assertEquals(expected, more(""));
            assertEquals(0, background.size());
            advance(Duration.ofNanos(1));
            delay = delay.multipliedBy(2);
        }

        List<Gif> second = klipy("", 2, true, "three");
        assertKlipyFailed(first, catalog.pollGifs(""));
        runBackground();
        assertKlipy(join(first, second), catalog.pollGifs(""));

        answers.put(address("", 3), new IOException("HTTP 503"));
        more("");
        runBackground();
        assertKlipyLoading(join(first, second), catalog.pollGifs(""));
        advance(ExpressionCatalog.FIRST_RETRY);
        catalog.pollGifs("");
        assertEquals(1, background.size());
        assertTrue(requests.stream().noneMatch(request -> request.startsWith(GIFS_URL)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "{\"result\":false}", "["})
    void aLaterPageThatCannotBeReadKeepsThePagesAndIsRetriedSlowly(String document) {
        List<Gif> first = firstPage();
        answers.put(address("", 2), document);
        more("");
        runBackground();
        assertKlipyFailed(first, catalog.pollGifs(""));
        advance(ExpressionCatalog.REJECTED_RETRY.minusNanos(1));
        assertKlipyFailed(first, more(""));
        assertEquals(0, background.size());

        List<Gif> second = klipy("", 2, false, "three");
        advance(Duration.ofNanos(1));
        catalog.pollGifs("");
        runBackground();
        assertKlipy(join(first, second), catalog.pollGifs(""));
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 404})
    void aRejectedKeyIsAskedForAgain(int status) {
        useKlipy();
        sources.clear();
        answers.put(address("", 1), new EmoteCatalog.RejectedException(status));
        answer("", CAT);
        catalog.pollGifs("");
        runBackground();
        catalog.pollGifs("");
        runBackground();
        assertItems(List.of(CAT), catalog.pollGifs(""));

        answers.put(SOURCE_URL, source("next-key"));
        advance(ExpressionCatalog.REJECTED_RETRY.minusNanos(1));
        assertItems(List.of(CAT), catalog.pollGifs(""));
        assertEquals(0, background.size());
        advance(Duration.ofNanos(1));
        assertItems(List.of(CAT), catalog.pollGifs(""));
        runBackground();
        assertEquals(List.of(SOURCE_URL), sources);
        lookAway();
        catalog.pollGifs("");
        runBackground();
        assertEquals(Klipy.uri("next-key", "", 1).toString(), requests.getLast());
    }

    @Test
    void aRefusedSearchDoesNotStopTheOthers() {
        useKlipy();
        sources.clear();
        answers.put(address("bad", 1), new EmoteCatalog.RejectedException(400));
        answers.put(address("odd", 1), "{\"result\":false}");
        List<Gif> cats = klipy("cat", 1, false, "cat");
        for (String refused : List.of("bad", "odd")) {
            answer(refused, DOG);
            search(refused);
            runBackground();
            catalog.pollGifs(refused);
            runBackground();
            assertItems(List.of(DOG), catalog.pollGifs(refused));
        }
        search("cat");
        runBackground();
        assertKlipy(cats, catalog.pollGifs("cat"));
        assertEquals(List.of(), sources);
    }

    @Test
    void moreOfAnotherSearchIsIgnored() {
        List<Gif> first = firstPage();
        catalog.pollMoreGifs("dog");
        assertEquals(0, background.size());
        assertKlipy(first, catalog.pollGifs(""));

        assertKlipyLoading(List.of(), catalog.pollGifs("dog"));
        catalog.pollMoreGifs("dog");
        catalog.pollMoreGifs("");
        assertEquals(0, background.size());
        assertEquals(List.of(address("", 1)), requests);
    }

    @Test
    void morePagesOfAnEarlierSearchWaitUntilTypingStops() {
        useKlipy();
        List<Gif> first = klipy("cat", 1, true, "a");
        List<Gif> second = klipy("cat", 2, false, "b");
        search("cat");
        runBackground();
        catalog.pollGifs("cat");
        catalog.pollGifs("cats");
        assertKlipy(first, catalog.pollGifs("cat"));
        advance(ExpressionCatalog.DEBOUNCE.minusNanos(1));
        assertKlipyLoading(first, more("cat"));
        assertEquals(0, background.size());
        advance(Duration.ofNanos(1));
        catalog.pollGifs("cat");
        runBackground();
        assertKlipy(join(first, second), catalog.pollGifs("cat"));
    }

    @Test
    void aPageThatArrivesAfterTheSearchWasLeftIsKept() {
        useKlipy();
        List<Gif> first = klipy("cat", 1, true, "a");
        List<Gif> second = klipy("cat", 2, false, "b");
        List<Gif> dogs = klipy("dog", 1, false, "dog");
        search("cat");
        runBackground();
        catalog.pollGifs("cat");
        more("cat");
        search("dog");
        runBackground();
        assertKlipy(dogs, catalog.pollGifs("dog"));
        assertKlipy(join(first, second), catalog.pollGifs("cat"));
        assertEquals(0, background.size());
        assertEquals(List.of(address("cat", 1), address("cat", 2), address("dog", 1)), requests);
    }

    @Test
    void theOldestSearchesMakeRoomForLongOnes() {
        useKlipy();
        String[] many = IntStream.range(0, ExpressionCatalog.MAX_CACHED_GIFS / 2 + 1).mapToObj(i -> "gif" + i).toArray(String[]::new);
        List<Gif> gifs = klipy("cat", 1, true, many);
        klipy("dog", 1, false, many);
        klipy("cat", 2, true, many);
        search("cat");
        runBackground();
        catalog.pollGifs("cat");
        more("cat");
        runBackground();
        assertKlipy(join(gifs, gifs), catalog.pollGifs("cat"));
        assertKlipy(join(gifs, gifs), catalog.pollGifs("cat"));

        search("dog");
        runBackground();
        assertKlipy(gifs, catalog.pollGifs("dog"));
        requests.clear();
        search("cat");
        runBackground();
        assertEquals(List.of(address("cat", 1)), requests);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anotherServerNeverShowsTheGifsOrUsesTheKeyOfTheFormer(boolean answeredBefore) {
        firstPage();
        klipy("", 2, false, "three");
        more("");
        if (answeredBefore) {
            runBackground();
        }
        String other = "https://other.example.org/clanker/api/v1/gifs";
        answers.put(other + "/source", "{\"provider\":null}");
        answers.put(other + "?limit=24&q=", "[" + json(FOX) + "]");
        configure("{\"apiBaseUrl\":\"https://other.example.org\"}");
        requests.clear();
        catalog.pollMoreGifs("");
        runBackground();
        assertEquals(List.of(), requests);
        assertLoading(catalog.pollGifs(""));
        runBackground();
        assertEquals(other + "/source", sources.getLast());
        assertLoading(catalog.pollGifs(""));
        runBackground();
        assertItems(List.of(FOX), catalog.pollGifs(""));
        assertEquals(List.of(other + "?limit=24&q="), requests);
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

    // Leaves the source answered, so that the next poll goes on to the GIFs.
    private void connect() {
        catalog.pollGifs("");
        runBackground();
    }

    private void useKlipy() {
        answers.put(SOURCE_URL, source(KEY));
        catalog.renewKey();
        connect();
    }

    private List<Gif> firstPage() {
        useKlipy();
        List<Gif> first = klipy("", 1, true, "one", "two");
        catalog.pollGifs("");
        runBackground();
        assertKlipy(first, catalog.pollGifs(""));
        return first;
    }

    private void watch(Duration duration) {
        for (Duration left = duration; left.isPositive(); left = left.minus(ExpressionCatalog.AWAY)) {
            advance(ExpressionCatalog.AWAY);
            catalog.pollGifs("");
        }
    }

    private void lookAway() {
        advance(ExpressionCatalog.AWAY.plusNanos(1));
    }

    private Result<Gif> more(String query) {
        catalog.pollMoreGifs(query);
        return catalog.pollGifs(query);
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
        (uri.getPath().endsWith("/gifs/source") ? sources : requests).add(uri.toString());
        Object answer = answers.getOrDefault(uri.toString(), "[]");
        if (answer instanceof IOException failure) {
            throw failure;
        }
        return (String) answer;
    }

    private void answer(String encodedQuery, Gif... gifs) {
        List<String> entries = new ArrayList<>();
        for (Gif gif : gifs) {
            entries.add(json(gif));
        }
        answers.put(GIFS_URL + encodedQuery, "[" + String.join(",", entries) + "]");
    }

    private List<Gif> klipy(String query, int page, boolean hasNext, String... names) {
        String items = Arrays.stream(names).map(ExpressionCatalogTest::klipyGif).collect(Collectors.joining(","));
        String document = "{\"result\":true,\"data\":{\"data\":[" + items + "],\"current_page\":" + page
                + ",\"per_page\":24,\"has_next\":" + hasNext + "}}";
        answers.put(address(query, page), document);
        List<Gif> gifs = Klipy.page(document).gifs();
        assertEquals(List.of(names), gifs.stream().map(Gif::title).toList());
        return gifs;
    }

    private static String klipyGif(String name) {
        String media = "{\"url\":\"https://static.klipy.com/ii/" + name + ".gif\",\"width\":200,\"height\":120,\"size\":1000}";
        return "{\"id\":" + (name.hashCode() & Integer.MAX_VALUE) + ",\"slug\":\"" + name + "\",\"title\":\"" + name
                + "\",\"file\":{\"sm\":{\"gif\":" + media + "},\"md\":{\"gif\":" + media + "}}}";
    }

    private static String address(String query, int page) {
        return Klipy.uri(KEY, query, page).toString();
    }

    private static String source(String key) {
        return "{\"provider\":\"klipy\",\"appKey\":\"" + key + "\"}";
    }

    @SafeVarargs
    private static <T> List<T> join(List<T>... parts) {
        return Arrays.stream(parts).flatMap(List::stream).toList();
    }

    private static String json(Gif gif) {
        return "{\"id\":\"" + gif.id() + "\",\"title\":\"" + gif.title() + "\",\"previewUrl\":\"" + gif.previewUrl()
                + "\",\"url\":\"" + gif.url() + "\"}";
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
        assertResult(List.of(), true, false, result);
    }

    private static void assertFailed(Result<?> result) {
        assertResult(List.of(), false, true, result);
    }

    private static <T> void assertItems(List<T> items, Result<T> result) {
        assertResult(items, false, false, result);
    }

    private static void assertKlipy(List<Gif> items, Result<Gif> result) {
        assertEquals(new Result<>(items, false, false, false, true), result);
    }

    private static void assertKlipyLoading(List<Gif> items, Result<Gif> result) {
        assertEquals(new Result<>(items, true, false, false, true), result);
    }

    private static void assertKlipyFailed(List<Gif> items, Result<Gif> result) {
        assertEquals(new Result<>(items, false, true, false, true), result);
    }

    private static void assertLimited(List<Gif> items, Result<Gif> result) {
        assertEquals(new Result<>(items, false, false, true, true), result);
    }

    private static void assertLimitedFallback(List<Gif> items, Result<Gif> result) {
        assertEquals(new Result<>(items, false, false, true, false), result);
    }

    private static void assertLimitedLoading(Result<Gif> result) {
        assertEquals(new Result<>(List.of(), true, false, true, false), result);
    }

    private static void assertResult(List<?> items, boolean loading, boolean failed, Result<?> result) {
        assertEquals(new Result<>(items, loading, failed), result);
    }
}
