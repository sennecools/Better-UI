package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;

class LevelUpQueueTest {
    private final LevelUpQueue queue = new LevelUpQueue();

    private static LevelUpQueue.Notice level(int level, String... unlocked) {
        return new LevelUpQueue.Notice(level, java.util.Arrays.stream(unlocked)
                .map(name -> new LevelUpQueue.Unlock("Title", name, List.of()))
                .toList());
    }

    @Test
    void readsTheNoticeOfBetterLeveling() {
        LevelUpQueue.Notice read = LevelUpQueue.read(JsonParser.parseString(
                "{\"level\":65,\"unlocks\":[{\"label\":\"Title\",\"name\":\"Unbroken\",\"colors\":[14740220,8363253]}]}")
                .getAsJsonObject());

        assertEquals(new LevelUpQueue.Notice(65,
                List.of(new LevelUpQueue.Unlock("Title", "Unbroken", List.of(14740220, 8363253)))), read);
        assertNull(LevelUpQueue.read(JsonParser.parseString("{\"unlocks\":[]}").getAsJsonObject()));
    }

    @Test
    void levelUpsCloseTogetherBecomeOneWithTheLastLevel() {
        queue.add(level(4, "First"), 0);
        queue.frame(false, 0);
        queue.add(level(5), 500);
        queue.add(level(6, "Second"), 2600);

        LevelUpQueue.Frame frame = queue.frame(false, 2600);
        assertEquals(level(6, "First", "Second"), frame.notice());
        // Held for another 1.3 seconds before the fade.
        assertEquals(1.5F, frame.seconds());
    }

    @Test
    void aLevelUpDuringTheFadeComesAfterIt() {
        queue.add(level(4), 0);
        queue.frame(false, 0);
        queue.add(level(5), 3000);

        assertEquals(level(4), queue.frame(false, 3100).notice());
        assertEquals(new LevelUpQueue.Frame(level(5), 0), queue.frame(false, 3200));
        assertNull(queue.frame(false, 6400));
    }

    @Test
    void aScreenKeepsItBackUntilItClosesUnlessThatTakesTooLong() {
        queue.add(level(4), 0);
        assertNull(queue.frame(true, 10_000));
        assertEquals(new LevelUpQueue.Frame(level(4), 0), queue.frame(false, 20_000));

        queue.clear();
        queue.add(level(5), 0);
        assertNull(queue.frame(true, 40_000));
        assertNull(queue.frame(false, 40_000));
    }

    @Test
    void aScreenRightAtTheStartReplaysItAndALaterOneDoesNot() {
        queue.add(level(4), 0);
        queue.frame(false, 0);
        assertNull(queue.frame(true, 500));
        assertEquals(0, queue.frame(false, 5000).seconds());

        assertNull(queue.frame(true, 7000));
        assertNull(queue.frame(false, 9000));
    }
}
