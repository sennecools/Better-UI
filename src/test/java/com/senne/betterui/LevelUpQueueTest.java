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
                .toList(), List.of(), null);
    }

    private static LevelUpQueue.Notice milestone(int level, LevelUpQueue.Rewards rewards) {
        return new LevelUpQueue.Notice(level - 1, level, List.of(), List.of(), rewards);
    }

    private static LevelUpQueue.Notice read(String json) {
        return LevelUpQueue.read(JsonParser.parseString(json).getAsJsonObject());
    }

    @Test
    void readsTheNoticeOfBetterLeveling() {
        LevelUpQueue.Notice read = LevelUpQueue.read(JsonParser.parseString(
                "{\"level\":65,\"unlocks\":[{\"label\":\"Title\",\"name\":\"Unbroken\",\"colors\":[14740220,8363253]}]}")
                .getAsJsonObject());

        assertEquals(new LevelUpQueue.Notice(64, 65,
                List.of(new LevelUpQueue.Unlock("Title", "Unbroken", List.of(14740220, 8363253))),
                List.of(), null), read);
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
        assertEquals(new LevelUpQueue.Notice(3, 6, level(6, "First", "Second").unlocks(), List.of(), null), frame.notice());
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
    void readsTheEffectColoursAndTheMilestoneRewards() {
        LevelUpQueue.Notice notice = read("{\"level\":50,\"effectColors\":[16711680,255],\"rewards\":{\"coins\":50000,"
                + "\"claimChunks\":2,\"forceLoadChunks\":1,\"homes\":1,\"major\":true,\"fireworks\":false,\"unlockCount\":11}}");

        assertEquals(List.of(16711680, 255), notice.effectColors());
        assertEquals(new LevelUpQueue.Rewards(50000, 2, 1, 1, true, false, 11, 0), notice.rewards());
        assertTrue(notice.milestone());
        assertTrue(notice.major());
    }

    @Test
    void readsCoinsInMinorUnits() {
        LevelUpQueue.Rewards rewards = read("{\"level\":50,\"rewards\":{\"coins\":5000000,\"coinDecimals\":2,\"claimChunks\":0,"
                + "\"forceLoadChunks\":0,\"homes\":0,\"major\":true,\"fireworks\":true,\"unlockCount\":0}}").rewards();

        assertEquals("50,000", GameData.amount(rewards.coins(), rewards.coinDecimals()));
    }

    @Test
    void optionalFieldsOfTheWrongShapeCountAsNotSent() {
        for (String broken : List.of("\"effectColors\":7,\"rewards\":[]", "\"effectColors\":[\"red\"],\"rewards\":{\"coins\":5}",
                "\"effectColors\":null,\"rewards\":{\"coins\":-1,\"claimChunks\":0,\"forceLoadChunks\":0,\"homes\":0,"
                        + "\"major\":false,\"fireworks\":true,\"unlockCount\":0}")) {
            assertEquals(level(5), read("{\"level\":5," + broken + "}"), broken);
        }
    }

    @Test
    void mergedMilestonesSumTheirRewardsAndKeepTheLastColours() {
        queue.add(milestone(10, new LevelUpQueue.Rewards(100, 1, 0, 0, false, true, 9, 2)), 0);
        queue.add(level(11, "First"), 0);
        queue.add(new LevelUpQueue.Notice(24, 25, List.of(), List.of(255),
                new LevelUpQueue.Rewards(200, 2, 3, 1, true, false, 2, 2)), 0);

        LevelUpQueue.Notice merged = queue.frame(false, 0).notice();
        assertEquals(new LevelUpQueue.Rewards(300, 3, 3, 1, true, false, 12, 2), merged.rewards());
        assertEquals(List.of(255), merged.effectColors());
        assertEquals(level(11, "First").unlocks(), merged.unlocks());
    }

    @Test
    void aMilestoneStaysLongerBeforeTheNextOneStarts() {
        LevelUpQueue.Notice first = milestone(5, new LevelUpQueue.Rewards(1, 0, 0, 0, false, true, 0, 0));
        queue.add(first, 0);
        queue.frame(false, 0);
        assertEquals(first, queue.frame(false, 6000).notice());
        queue.add(level(6), 6100);

        assertEquals(first, queue.frame(false, 6649).notice());
        assertEquals(new LevelUpQueue.Frame(level(6), 0), queue.frame(false, 6650));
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
