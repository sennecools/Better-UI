package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NoticeQueueTest {
    private final NoticeQueue queue = new NoticeQueue();

    private static NoticeQueue.Card card(String text) {
        return new NoticeQueue.Card(NoticeKind.SHOP_SALES, text, null, null, null, null);
    }

    private static NoticeQueue.Card invitation(long sentAt, long expiresAt) {
        JsonObject data = new JsonObject();
        data.addProperty("text", "Efe wants to trade");
        data.addProperty("requestId", "00000000-0000-0000-0000-000000000001");
        data.addProperty("sentAt", sentAt);
        data.addProperty("expiresAt", expiresAt);
        return NoticeQueue.Card.read(NoticeKind.TRADE_REQUEST, data);
    }

    private void add(String text) {
        queue.add(card(text), 0);
    }

    private void advance(long millis) {
        queue.advance(millis, Integer.MAX_VALUE, 0, card -> 0);
    }

    private List<String> shown() {
        return queue.shown().stream().map(entry -> entry.card.text()).toList();
    }

    @Test
    void threeShowAtOnceAndTheNextComesWhenOneHasHadItsTurn() {
        List.of("a", "b").forEach(this::add);
        advance(0);
        advance(NoticeQueue.LIFE_MILLIS / 2);
        List.of("c", "d", "e").forEach(this::add);
        advance(0);
        assertEquals(List.of("a", "b", "c"), shown());

        advance(NoticeQueue.LIFE_MILLIS / 2);

        assertEquals(List.of("c", "d", "e"), shown());
    }

    @Test
    void theSameNewsAgainKeepsOneNoticeAndGivesItMoreTime() {
        add("a");
        add("a");
        advance(0);
        advance(NoticeQueue.LIFE_MILLIS - 1);

        add("a");
        advance(NoticeQueue.LIFE_MILLIS - NoticeQueue.SLIDE_IN_MILLIS - 1);

        assertEquals(List.of("a"), shown());
    }

    @Test
    void onlyTheNewestWaitingNoticesAreKept() {
        for (int i = 0; i < NoticeQueue.MAX_WAITING + 2; i++) {
            add("n" + i);
        }
        advance(0);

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
    void anInvitationKeepsTheRequestItCanBeAnsweredWith() {
        UUID request = UUID.randomUUID();
        JsonObject data = new JsonObject();
        data.addProperty("text", "Efe wants to trade");
        assertNull(NoticeQueue.Card.read(NoticeKind.TRADE_REQUEST, data).requestId());

        data.addProperty("requestId", request.toString());

        assertEquals(request, NoticeQueue.Card.read(NoticeKind.TRADE_REQUEST, data).requestId());
    }

    @Test
    void aDismissedNoticeLeavesOnceAndTheSameNewsComesAsANewOne() {
        add("a");
        add("b");
        advance(0);
        advance(1000);

        queue.dismiss(card("a"));
        queue.dismiss(card("a"));
        add("a");
        advance(0);
        assertEquals(List.of("a", "b", "a"), shown());
        advance(NoticeQueue.SLIDE_OUT_MILLIS);

        assertEquals(List.of("b", "a"), shown());
    }

    @Test
    void aNoticeThatDoesNotFitKeepsItsWholeTurnUntilItDoes() {
        List.of("a", "b", "c").forEach(this::add);
        for (int frame = 0; frame < 2; frame++) {
            assertEquals(1, queue.advance(NoticeQueue.LIFE_MILLIS / 4, 100, 2, card -> 60).size());
        }
        assertEquals(List.of(250L * 6, 0L, 0L), queue.shown().stream().map(NoticeQueue.Entry::seen).toList());

        List<NoticeQueue.Entry> fitting = queue.advance(NoticeQueue.LIFE_MILLIS, 122, 2, card -> 60);

        assertEquals(List.of("b", "c"), fitting.stream().map(entry -> entry.card.text()).toList());
        assertEquals(0, fitting.get(0).seen());
    }

    @Test
    void aDismissedNoticeThatNoLongerFitsDoesNotKeepItsPlace() {
        add("a");
        advance(0);
        queue.advance(0, 0, 0, card -> 60);

        queue.dismiss(card("a"));
        queue.advance(0, 0, 0, card -> 60);

        assertEquals(List.of(), shown());
    }

    @Test
    void theSameNewsAgainDoesNotStartTheAnimationOver() {
        add("a");
        advance(0);
        advance(2000);

        add("a");

        assertEquals(2000, queue.shown().get(0).seen());
    }

    @Test
    void anInvitationStopsBeingAnswerableWhenItsTimeSinceReceiptIsOver() {
        queue.add(invitation(50_000, 80_000), 1000);
        NoticeQueue.Entry entry = queue.advance(0, 100, 0, card -> 60).get(0);

        assertEquals(29_999, entry.elapsed(30_999));
        assertTrue(entry.answerable(30_999));
        assertFalse(entry.answerable(31_000));
        assertEquals(0, entry.seen());
    }

    @Test
    void anInvitationSentAgainLaterIsStillTheSameNews() {
        queue.add(invitation(50_000, 80_000), 0);
        advance(0);

        queue.add(invitation(55_000, 80_000), 5000);
        advance(0);

        assertEquals(1, queue.shown().size());
    }

    @Test
    void readsTheOptionalValuesAndLeavesOutWhatIsMissingOrWrong() {
        JsonObject data = new JsonObject();
        data.addProperty("text", "Kai bought 16 Ender Pearls");
        assertEquals(NoticeDetails.NONE, NoticeQueue.Card.read(NoticeKind.SHOP_SALES, data).details());
        assertEquals(new NoticeDetails(-1, -1, null, false, null, -1, -1, -1, -1, List.of(), -1, -1, -1, -1, null, null),
                NoticeDetails.NONE);
        assertFalse(NoticeQueue.Card.read(NoticeKind.TRADE_REQUEST, data).expired(Long.MAX_VALUE));
        JsonArray items = new JsonArray();
        for (int i = 0; i < 9; i++) {
            items.add("item" + i);
        }
        data.add("items", items);
        data.addProperty("buyer", "Kai");
        data.addProperty("quantity", 16);
        data.addProperty("stock", 0);
        data.addProperty("day", "six");
        data.addProperty("total", -4);

        NoticeDetails details = NoticeQueue.Card.read(NoticeKind.SHOP_SALES, data).details();

        assertEquals("Kai", details.buyer());
        assertEquals(16, details.quantity());
        assertEquals(0, details.stock());
        assertEquals(-1, details.day());
        assertEquals(-1, details.total());
        assertEquals(7, details.items().size());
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
