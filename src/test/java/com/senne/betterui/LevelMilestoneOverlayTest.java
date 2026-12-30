package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LevelMilestoneOverlayTest {
    private static final LevelUpQueue.Unlock TITLE = new LevelUpQueue.Unlock("Title", "Unbroken", List.of());

    @Test
    void onlyRealRewardsGetACardInAFixedOrder() {
        var rewards = new LevelUpQueue.Rewards(50_000, 2, 0, 1, true, true, 1, 0);

        assertEquals(List.of(
                new LevelMilestoneOverlay.Card(LevelMilestoneOverlay.Kind.COINS, "50,000", "coins"),
                new LevelMilestoneOverlay.Card(LevelMilestoneOverlay.Kind.CLAIM, "+2 chunks", "to claim"),
                new LevelMilestoneOverlay.Card(LevelMilestoneOverlay.Kind.HOMES, "+1 home", "for /home"),
                new LevelMilestoneOverlay.Card(LevelMilestoneOverlay.Kind.COSMETIC, "Unbroken", "new title")),
                LevelMilestoneOverlay.cards(rewards, List.of(TITLE)));
    }

    @Test
    void coinsAreSentInTheSmallestUnit() {
        var rewards = new LevelUpQueue.Rewards(5_000_000, 0, 0, 0, false, true, 0, 2);

        assertEquals(List.of(new LevelMilestoneOverlay.Card(LevelMilestoneOverlay.Kind.COINS, "50,000", "coins")),
                LevelMilestoneOverlay.cards(rewards, List.of()));
    }

    @Test
    void cosmeticsTheServerOnlyCountedAreAddedToTheMoreCard() {
        var rewards = new LevelUpQueue.Rewards(0, 0, 1, 0, false, true, 11, 0);

        assertEquals(10, LevelMilestoneOverlay.unnamed(rewards, List.of(TITLE)));
        assertEquals(new LevelMilestoneOverlay.Row(2, 10), LevelMilestoneOverlay.row(2, 10, 86, 632));
    }

    @Test
    void theRowNeverGetsWiderThanTheWindow() {
        assertEquals(new LevelMilestoneOverlay.Row(3, 0), LevelMilestoneOverlay.row(3, 0, 86, 312));
        assertEquals(new LevelMilestoneOverlay.Row(3, 2), LevelMilestoneOverlay.row(5, 0, 86, 312));
        for (int width = LevelMilestoneOverlay.CARD_MIN; width <= LevelMilestoneOverlay.CARD_MAX; width++) {
            for (int cards = 1; cards <= 12; cards++) {
                for (int room = 312; room <= 952; room += 64) {
                    var row = LevelMilestoneOverlay.row(cards, 0, width, room);
                    assertEquals(cards, row.shown() + row.more());
                    assertTrue(row.width(width) <= room, cards + " cards of " + width + " in " + room);
                }
            }
        }
    }

    @Test
    void cardsGrowWithTheirTextUpToALimit() {
        assertEquals(LevelMilestoneOverlay.CARD_MIN, LevelMilestoneOverlay.cardWidth(40));
        assertEquals(104, LevelMilestoneOverlay.cardWidth(70));
        assertEquals(LevelMilestoneOverlay.CARD_MAX, LevelMilestoneOverlay.cardWidth(400));
    }

    @Test
    void fireworksFollowTheLevelAndThePlayersSetting() {
        assertEquals(6, LevelMilestoneOverlay.bursts(notice(true, true)).size());
        assertEquals(1, LevelMilestoneOverlay.bursts(notice(false, true)).size());
        assertEquals(List.of(), LevelMilestoneOverlay.bursts(notice(true, false)));
        assertEquals(List.of(), LevelMilestoneOverlay.bursts(
                new LevelUpQueue.Notice(1, 2, List.of(), List.of(), null)));
    }

    private static LevelUpQueue.Notice notice(boolean major, boolean fireworks) {
        return new LevelUpQueue.Notice(49, 50, List.of(), List.of(),
                new LevelUpQueue.Rewards(100, 0, 0, 0, major, fireworks, 0, 0));
    }
}
