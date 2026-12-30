package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;

class LevelUpQueueTest {
    private final LevelUpQueue queue = new LevelUpQueue();

    private static LevelUpQueue.Notice level(int level, String... unlocked) {
        return new LevelUpQueue.Notice(level - 1, level, java.util.Arrays.stream(unlocked)
                .map(name -> new LevelUpQueue.Unlock("Title", name, List.of()))
                .toList());
    }

    @Test
    void readsTheNoticeOfBetterLeveling() {
        LevelUpQueue.Notice read = LevelUpQueue.read(JsonParser.parseString(
                "{\"level\":65,\"unlocks\":[{\"label\":\"Title\",\"name\":\"Unbroken\",\"colors\":[14740220,8363253]}]}")
                .getAsJsonObject());

        assertEquals(new LevelUpQueue.Notice(64, 65,
                List.of(new LevelUpQueue.Unlock("Title", "Unbroken", List.of(14740220, 8363253)))), read);
        assertNull(LevelUpQueue.read(JsonParser.parseString("{\"unlocks\":[]}").getAsJsonObject()));
        assertEquals(61, LevelUpQueue.read(JsonParser.parseString("{\"level\":65,\"oldLevel\":61}")
                .getAsJsonObject()).oldLevel());
        assertEquals(1, LevelUpQueue.read(JsonParser.parseString("{\"level\":1}").getAsJsonObject()).oldLevel());
    }

    @Test
    void levelUpsCloseTogetherBecomeOneWithTheLastLevel() {
        queue.add(level(4, "First"), 0);
        queue.frame(false, 0);
        queue.add(level(5), 500);
        queue.add(level(6, "Second"), 2600);

        LevelUpQueue.Frame frame = queue.frame(false, 2600);
        // The level before the first one stays.
        assertEquals(new LevelUpQueue.Notice(3, 6, level(6, "First", "Second").unlocks()), frame.notice());
        // Back to where the new level lands.
        assertEquals(LevelUpMotion.SLAM, frame.seconds());
    }

    @Test
    void aLevelUpDuringTheFadeComesAfterIt() {
        queue.add(level(4), 0);
        queue.frame(false, 0);
        queue.add(level(5), 4300);

        assertEquals(level(4), queue.frame(false, 4500).notice());
        assertEquals(new LevelUpQueue.Frame(level(5), 0), queue.frame(false, 4700));
        assertNull(queue.frame(false, 9400));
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
        assertNull(queue.frame(false, 10_000));
    }

    @Test
    void theOldLevelGivesWayToTheNewOneAndEverythingIsGoneAtTheEnd() {
        float slam = LevelUpMotion.SLAM;
        assertNotNull(LevelUpMotion.oldDigit(0, 0, slam - 0.01F));
        assertNull(LevelUpMotion.newDigit(0, 6, 0, 0, slam - 0.01F));
        assertNull(LevelUpMotion.oldDigit(0, 0, slam));
        assertEquals(2.6F, LevelUpMotion.newDigit(0, 6, 0, 0, slam).scale(), 0.001F);
        // A landed letter rests upright at its own size.
        LevelUpMotion.Letter landed = LevelUpMotion.word(2, 40, 100, 1.9F);
        assertEquals(1, landed.scale(), 0.001F);
        assertEquals(0, landed.angle(), 0.001F);
        assertEquals(0, landed.y(), 0.001F);
        assertEquals(0, landed.flash(), 0.001F);
        float end = LevelUpQueue.END_MILLIS / 1000F;
        assertEquals(0, LevelUpMotion.word(4, 0, 0, end).alpha());
        assertEquals(0, LevelUpMotion.newDigit(1, 7, 0, 0, end).alpha());
        assertTrue(LevelUpMotion.sparks(0, end).isEmpty());
    }
}
