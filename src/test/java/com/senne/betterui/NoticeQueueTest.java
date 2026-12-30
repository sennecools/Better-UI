package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonObject;
import java.util.List;
import org.junit.jupiter.api.Test;

class NoticeQueueTest {
    private final NoticeQueue queue = new NoticeQueue();

    private static NoticeQueue.Card card(String text) {
        return new NoticeQueue.Card(NoticeKind.SHOP_SALES, text, null, null, null, null);
    }

    private List<String> shown() {
        return queue.shown().stream().map(entry -> entry.card.text()).toList();
    }

    @Test
    void threeShowAtOnceAndTheNextComesWhenOneHasHadItsTurn() {
        List.of("a", "b").forEach(text -> queue.add(card(text)));
        queue.advance(0);
        queue.advance(NoticeQueue.LIFE_MILLIS / 2);
        List.of("c", "d", "e").forEach(text -> queue.add(card(text)));
        queue.advance(0);
        assertEquals(List.of("a", "b", "c"), shown());

        queue.advance(NoticeQueue.LIFE_MILLIS / 2);

        assertEquals(List.of("c", "d", "e"), shown());
    }

    @Test
    void theSameNewsAgainKeepsOneNoticeAndGivesItMoreTime() {
        queue.add(card("a"));
        queue.add(card("a"));
        queue.advance(0);
        queue.advance(NoticeQueue.LIFE_MILLIS - 1);

        queue.add(card("a"));
        queue.advance(NoticeQueue.LIFE_MILLIS - NoticeQueue.SLIDE_MILLIS - 1);

        assertEquals(List.of("a"), shown());
    }

    @Test
    void onlyTheNewestWaitingNoticesAreKept() {
        for (int i = 0; i < NoticeQueue.MAX_WAITING + 2; i++) {
            queue.add(card("n" + i));
        }
        queue.advance(0);

        assertEquals(List.of("n2", "n3", "n4"), shown());
    }

    @Test
    void readsWhatTheServerSendsAndRefusesANoticeWithoutText() {
        JsonObject data = new JsonObject();
        data.addProperty("money", "500 coins");
        data.addProperty("head", "not a uuid");
        assertNull(NoticeQueue.Card.read(NoticeKind.DAILY_REWARD_REMINDER, data));

        data.addProperty("text", "Day 6 of your streak");

        assertEquals(new NoticeQueue.Card(NoticeKind.DAILY_REWARD_REMINDER, "Day 6 of your streak", "500 coins", null,
                null, null), NoticeQueue.Card.read(NoticeKind.DAILY_REWARD_REMINDER, data));
    }

    @Test
    void noticesStartBelowToastsEffectsAndBossBarsThatReachThem() {
        assertEquals(12, NoticeOverlay.top(0, 0, 0, 960, 0));
        assertEquals(68, NoticeOverlay.top(2, 0, 0, 960, 25));
        assertEquals(54, NoticeOverlay.top(0, 0, 0, 960, 51));
        // A wide window has room beside the bar, a narrow one does not.
        assertEquals(12, NoticeOverlay.top(0, 36, 571, 960, 0));
        assertEquals(40, NoticeOverlay.top(0, 36, 331, 480, 0));
    }
}
