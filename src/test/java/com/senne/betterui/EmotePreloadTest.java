package com.senne.betterui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EmotePreloadTest {
    private final Map<String, ChatMedia.State> states = new HashMap<>();
    private final List<String> loads = new ArrayList<>();
    private final EmotePreload preload = new EmotePreload(url -> states.getOrDefault(url, ChatMedia.State.MISSING), url -> {
        loads.add(url);
        states.put(url, ChatMedia.State.LOADING);
    });

    @Test
    void loadsTwoAtATimeInTheOrderOfTheCatalog() {
        List<String> catalog = catalog(5);
        preload.tick(catalog, true);
        preload.tick(catalog, true);
        assertEquals(List.of("0", "1"), loads);

        states.put("1", ChatMedia.State.READY);
        preload.tick(catalog, true);
        assertEquals(List.of("0", "1", "2"), loads);

        finishAll(catalog, ChatMedia.State.READY);
        assertEquals(catalog, loads);
    }

    @Test
    void waitsForTheCatalog() {
        preload.tick(List.of(), true);
        assertEquals(List.of(), loads);
        preload.tick(catalog(1), true);
        assertEquals(List.of("0"), loads);
    }

    @Test
    void skipsWhatTheChatAlreadyLoaded() {
        states.put("0", ChatMedia.State.READY);
        states.put("1", ChatMedia.State.LOADING);
        states.put("2", ChatMedia.State.FAILED);
        finishAll(catalog(4), ChatMedia.State.READY);
        assertEquals(List.of("3"), loads);
    }

    @Test
    void pausesWhileThereIsNoRoom() {
        List<String> catalog = catalog(3);
        preload.tick(catalog, false);
        assertEquals(List.of(), loads);
        preload.tick(catalog, true);
        assertEquals(List.of("0", "1"), loads);
    }

    @Test
    void continuesWhereItPausedOnceThereIsRoomAgain() {
        List<String> catalog = catalog(4);
        preload.tick(catalog, true);
        states.put("0", ChatMedia.State.READY);
        states.put("1", ChatMedia.State.READY);
        preload.tick(catalog, false);
        assertEquals(List.of("0", "1"), loads);
        preload.tick(catalog, true);
        assertEquals(catalog, loads);
    }

    @Test
    void stopsWhenNothingLoadsUntilTheNextServer() {
        List<String> catalog = catalog(20);
        finishAll(catalog, ChatMedia.State.FAILED);
        assertEquals(4, loads.size());

        preload.restart();
        finishAll(catalog, ChatMedia.State.READY);
        assertEquals(catalog, loads);
    }

    @Test
    void aDeletedEmoteDoesNotStopTheOthers() {
        List<String> catalog = catalog(20);
        for (int tick = 0; tick < 40; tick++) {
            preload.tick(catalog, true);
            states.replaceAll((url, state) -> Integer.parseInt(url) % 2 == 0 ? ChatMedia.State.READY : ChatMedia.State.FAILED);
        }
        assertEquals(catalog, loads);
    }

    @Test
    void aNewCatalogLoadsOnlyWhatIsNew() {
        finishAll(catalog(3), ChatMedia.State.READY);
        finishAll(catalog(5), ChatMedia.State.READY);
        assertEquals(catalog(5), loads);
    }

    private void finishAll(List<String> catalog, ChatMedia.State result) {
        for (int tick = 0; tick < 2 * catalog.size(); tick++) {
            preload.tick(catalog, true);
            states.replaceAll((url, state) -> state == ChatMedia.State.LOADING ? result : state);
        }
    }

    private static List<String> catalog(int count) {
        return IntStream.range(0, count).mapToObj(Integer::toString).toList();
    }
}
