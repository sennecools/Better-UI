package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParseException;
import com.senne.betterui.ExpressionCatalog.Gif;
import com.senne.betterui.ExpressionFavorites.State;
import com.senne.betterui.ExpressionFavorites.Store;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ExpressionFavoritesTest {
    private static final String PREVIEW = "https://media.tenor.com/AbC-123_x/cat-tiny.gif";
    private static final String URL = "https://media.tenor.com/AbC-123_x/cat.gif";

    @TempDir
    Path directory;
    private Path file;

    @BeforeEach
    void setUp() {
        file = directory.resolve("betterui-favorites.json");
    }

    @Test
    void staysInMemoryUntilTheClientIsSetUp() {
        Gif gif = gif("static-api");
        ExpressionFavorites.useEmoji("static_api");
        ExpressionFavorites.useSticker("static-api");
        ExpressionFavorites.toggle(gif);
        assertTrue(ExpressionFavorites.frequentEmoji().contains("static_api"));
        assertTrue(ExpressionFavorites.frequentStickers().contains("static-api"));
        assertEquals(gif, ExpressionFavorites.gifs().getFirst());
        assertTrue(ExpressionFavorites.isFavorite("static-api"));
        ExpressionFavorites.toggle(gif);
        assertFalse(ExpressionFavorites.isFavorite("static-api"));
    }

    @Test
    void ranksByFrequencyAndThenByRecency() {
        Store store = open();
        Stream.of("once", "twice", "thrice", "twice", "thrice", "thrice", "recent").forEach(store::useEmoji);
        assertEquals(List.of("thrice", "twice", "recent", "once"), store.state().emoji().frequent());
        assertEquals(List.of(), store.state().stickers().frequent());
    }

    @Test
    void offersAtMostTwelveNames() {
        Store store = open();
        IntStream.range(0, 20).forEach(index -> store.useSticker("sticker" + index));
        List<String> frequent = store.state().stickers().frequent();
        assertEquals(12, frequent.size());
        assertEquals("sticker19", frequent.getFirst());
        assertThrows(UnsupportedOperationException.class, () -> frequent.set(0, "changed"));
    }

    @Test
    void aNewNameReplacesTheLeastUsedOneWhenFull() {
        Store store = open();
        for (int index = 0; index < ExpressionFavorites.MAX_NAMES; index++) {
            store.useEmoji("emoji" + index);
            store.useEmoji("emoji" + index);
        }
        store.useEmoji("newcomer");
        assertEquals(ExpressionFavorites.MAX_NAMES, store.state().emoji().counts().size());
        assertEquals(1, store.state().emoji().counts().get("newcomer"));
        assertFalse(store.state().emoji().counts().containsKey("emoji0"));
    }

    @Test
    void theHighestCountDoesNotOverflow() {
        State state = ExpressionFavorites.parse("{\"emoji\":{\"party\":" + Integer.MAX_VALUE + "}}");
        assertEquals(Integer.MAX_VALUE, state.emoji().used("party").counts().get("party"));
    }

    @Test
    void togglesFavoritesWithTheNewestFirst() {
        Store store = open();
        store.toggle(gif("first"));
        store.toggle(gif("second"));
        store.toggle(gif("third"));
        store.toggle(gif("second"));
        assertEquals(List.of(gif("third"), gif("first")), store.state().gifs());
        assertTrue(store.state().isFavorite("first"));
        assertFalse(store.state().isFavorite("second"));
    }

    @Test
    void theOldestFavoriteMakesRoomWhenFull() {
        Store store = open();
        IntStream.rangeClosed(0, ExpressionFavorites.MAX_GIFS).forEach(index -> store.toggle(gif("gif" + index)));
        assertEquals(ExpressionFavorites.MAX_GIFS, store.state().gifs().size());
        assertTrue(store.state().isFavorite("gif" + ExpressionFavorites.MAX_GIFS));
        assertFalse(store.state().isFavorite("gif0"));
    }

    @Test
    void everythingSurvivesARestart() {
        Store store = open();
        Stream.of("a", "b", "b", "\uD83D\uDE00").forEach(store::useEmoji);
        store.useSticker("80351110224678912");
        store.toggle(new Gif("first", "Caf\u00e9 <cat> \"dance\"", PREVIEW, URL));
        store.toggle(gif("second"));
        assertEquals(store.state(), open().state());
        assertEquals(List.of("b", "\uD83D\uDE00", "a"), open().state().emoji().frequent());
    }

    @Test
    void theLargestPossibleFileCanBeLoadedAgain() throws IOException {
        Store store = open();
        String wide = "\u20ac".repeat(50);
        String title = "\u0001".repeat(256);
        String preview = PREVIEW + "?" + "a".repeat(2048 - PREVIEW.length() - 1);
        for (int index = 0; index < ExpressionFavorites.MAX_GIFS; index++) {
            store.useEmoji(wide + index);
            store.useSticker(wide + index);
            store.toggle(new Gif("\u20ac".repeat(120) + index, title, preview, URL));
        }
        assertEquals(ExpressionFavorites.MAX_GIFS, store.state().gifs().size());
        assertTrue(Files.size(file) < ExpressionFavorites.MAX_FILE_BYTES);
        assertEquals(store.state(), open().state());
    }

    @Test
    void longTitlesAreClippedBetweenCharacters() {
        Store store = open();
        store.toggle(new Gif("long", "x".repeat(255) + "\uD83D\uDE00", PREVIEW, URL));
        store.toggle(new Gif("untitled", null, PREVIEW, URL));
        assertEquals("x".repeat(255), store.state().gifs().getLast().title());
        assertEquals("", store.state().gifs().getFirst().title());
        assertEquals(store.state(), open().state());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://media.tenor.com/AbC/cat.gif",
        "https://evil.example/cat.gif",
        "https://media.tenor.com.evil.example/cat.gif",
        "https://user@media.tenor.com/AbC/cat.gif",
        "file:///etc/passwd",
        "not a url",
        ""
    })
    void untrustedUrlsAreNeitherAddedNorLoaded(String url) {
        Store store = open();
        store.toggle(new Gif("preview", "", url, URL));
        store.toggle(new Gif("sent", "", PREVIEW, url));
        assertEquals(State.EMPTY, store.state());
        assertTrue(Files.notExists(file));

        String json = ExpressionFavorites.toJson(new State(State.EMPTY.emoji(), State.EMPTY.stickers(),
                List.of(new Gif("preview", "", url, URL), gif("kept"), new Gif("sent", "", PREVIEW, url))));
        assertEquals(List.of(gif("kept")), ExpressionFavorites.parse(json).gifs());
    }

    @Test
    void theSentUrlMustBeAnImageThatFitsInChat() {
        Store store = open();
        store.toggle(new Gif("page", "", PREVIEW, "https://media.tenor.com/AbC/cat.mp4"));
        store.toggle(new Gif("long", "", PREVIEW, URL + "?" + "a".repeat(256 - URL.length())));
        assertEquals(List.of(), store.state().gifs());
        store.toggle(new Gif("fits", "", PREVIEW, URL + "?" + "a".repeat(255 - URL.length())));
        assertTrue(store.state().isFavorite("fits"));
    }

    @Test
    void unusableNamesAreNotCounted() {
        Store store = open();
        Stream.of("", " ", "line\nbreak", "x".repeat(65)).forEach(name -> {
            store.useEmoji(name);
            store.useSticker(name);
        });
        store.useEmoji(null);
        store.useSticker(null);
        assertEquals(State.EMPTY, store.state());
    }

    @Test
    void invalidEntriesAreSkippedWhileLoading() {
        State state = ExpressionFavorites.parse("""
                {"emoji":{"good":3,"zero":0,"negative":-1,"huge":1e999,"text":"4","list":[1]," ":2},
                 "gifs":[null,5,{"id":"no-urls"},{"id":7,"previewUrl":"%1$s","url":"%2$s"},
                         {"id":"cat","title":"one","previewUrl":"%1$s","url":"%2$s"},
                         {"id":"cat","title":"duplicate","previewUrl":"%1$s","url":"%2$s"}]}
                """.formatted(PREVIEW, URL));
        assertEquals(List.of("good"), state.emoji().ranked());
        assertEquals(List.of(), state.stickers().ranked());
        assertEquals(List.of(new Gif("cat", "one", PREVIEW, URL)), state.gifs());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "[]", "{", "{\"emoji\":[]}", "{\"stickers\":5}", "{\"gifs\":{}}"})
    void anInvalidFileIsSetAsideInsteadOfOverwritten(String json) throws IOException {
        assertThrows(JsonParseException.class, () -> ExpressionFavorites.parse(json));
        Files.writeString(file, json);
        Store store = open();
        assertEquals(State.EMPTY, store.state());
        store.useEmoji("party");
        assertEquals(json, Files.readString(directory.resolve("betterui-favorites.json.invalid")));
        assertEquals(List.of("party"), open().state().emoji().frequent());
    }

    @Test
    void anOversizedFileIsSetAside() throws IOException {
        Files.writeString(file, "{}" + " ".repeat(ExpressionFavorites.MAX_FILE_BYTES));
        assertEquals(State.EMPTY, open().state());
        assertTrue(Files.notExists(file));
        assertTrue(Files.exists(directory.resolve("betterui-favorites.json.invalid")));
    }

    @Test
    void anUnreadableFileIsNeverReplaced() throws IOException {
        Files.createDirectory(file);
        Store store = open();
        store.useEmoji("party");
        assertEquals(List.of("party"), store.state().emoji().frequent());
        assertTrue(Files.isDirectory(file));
    }

    @Test
    void openingDoesNotCreateAFile() {
        assertEquals(State.EMPTY, open().state());
        assertTrue(Files.notExists(file));
    }

    @Test
    void changesOnlyReachTheDiskThroughTheWriterAndAreCombined() {
        Queue<Runnable> queued = new ArrayDeque<>();
        Store store = Store.open(file, queued::add);
        store.useEmoji("party");
        store.useEmoji("party");
        store.toggle(gif("cat"));
        assertEquals(1, queued.size());
        assertTrue(Files.notExists(file));
        queued.remove().run();
        assertEquals(store.state(), open().state());
        store.useEmoji("later");
        assertEquals(1, queued.size());
        queued.remove().run();
        assertEquals(store.state(), open().state());
    }

    @Test
    void concurrentSavesEndWithTheNewestState() throws IOException {
        Store store;
        try (ExecutorService pool = Executors.newCachedThreadPool()) {
            store = Store.open(file, pool);
            for (int index = 0; index < 500; index++) {
                store.useEmoji("emoji" + index % 40);
            }
        }
        assertEquals(store.state(), open().state());
        try (Stream<Path> files = Files.list(directory)) {
            assertEquals(List.of(file), files.toList());
        }
    }

    private Store open() {
        return Store.open(file, Runnable::run);
    }

    private static Gif gif(String id) {
        return new Gif(id, "Cat " + id, PREVIEW, URL);
    }
}
