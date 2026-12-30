package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;

class NoticeArtTest {
    private static final ToIntFunction<String> WIDTH = text -> 6 * text.length();

    private static NoticeQueue.Card card(NoticeKind kind, String money, String stake) {
        JsonObject data = new JsonObject();
        data.addProperty("text", "something");
        if (money != null) {
            data.addProperty("money", money);
        }
        if (stake != null) {
            data.addProperty("stake", stake);
        }
        return NoticeQueue.Card.read(kind, data);
    }

    @Test
    void theBarRollsOutAndThenTheBoxFoldsOpen() {
        assertEquals(26, NoticeArt.barWidth(0));
        assertEquals(184, NoticeArt.barWidth(1));
        assertEquals(0, NoticeArt.fold(0.45));
        assertEquals(68, NoticeArt.foldHeight(71, NoticeArt.fold(2)));
        assertEquals(24, NoticeArt.foldHeight(71, 0.01));
        assertFalse(NoticeArt.open(0.6));
        assertTrue(NoticeArt.open(0.7));
    }

    @Test
    void thePictureWaitsPopsPastItsSizeAndSettles() {
        assertEquals(0, NoticeArt.pop(0.05, 0.05));
        assertTrue(NoticeArt.pop(0.3, 0.05) > 1);
        assertEquals(1, NoticeArt.pop(3, 0.05), 0.0001);
    }

    @Test
    void theSlicesCoverAnySizeWithoutGaps() {
        for (int size = 0; size <= 260; size++) {
            int at = 0;
            for (NoticeArt.Slice slice : NoticeArt.slices(200, size)) {
                if (slice.size() > 0) {
                    assertEquals(at, slice.at());
                    assertTrue(slice.from() >= 0 && slice.from() + slice.length() <= 200);
                    at += slice.size();
                }
            }
            assertEquals(size, at);
        }
    }

    @Test
    void comingCoinsGetAPlusAndAStakeStandsAsSent() {
        assertEquals("+180 coins", NoticeArt.amount(card(NoticeKind.SHOP_SALES, "180 coins", null)));
        assertEquals("+300 coins", NoticeArt.amount(card(NoticeKind.DAILY_REWARD_REMINDER, "+300 coins", null)));
        assertEquals("Free", NoticeArt.amount(card(NoticeKind.GAMES_INVITE, null, "Free")));
        assertEquals("50 coins", NoticeArt.amount(card(NoticeKind.COINFLIP_INVITE, "50 coins", null)));
        assertEquals("75 coins", NoticeArt.amount(card(NoticeKind.COINFLIP_INVITE, "50 coins", "75 coins")));
        assertNull(NoticeArt.amount(card(NoticeKind.TRADE_REQUEST, null, null)));
    }

    @Test
    void theCoinsCountUpInTheServersOwnWriting() {
        assertEquals("+617 coins", NoticeArt.counted("+1,234 coins", 0.5));
        assertEquals("+617,283 coins", NoticeArt.counted("+1,234,567 coins", 0.5));
        assertEquals("+750 coins", NoticeArt.counted("+1500 coins", 0.5));
        assertEquals("+$6.25", NoticeArt.counted("+$12.50", 0.5));
        assertEquals("+0 coins", NoticeArt.counted("+300 coins", 0));
        assertEquals("+300 coins", NoticeArt.counted("+300 coins", 1));
        assertEquals("Free", NoticeArt.counted("Free", 0.5));
    }

    @Test
    void theTitleGivesWayBeforeTheAmountDoes() {
        List<String> titles = NoticeArt.titles(card(NoticeKind.COINFLIP_INVITE, null, null));
        assertEquals(new NoticeArt.Header("Coinflip invite", "500 coins"),
                NoticeArt.fit(titles, "500 coins", NoticeArt.HEADER_ROOM, WIDTH));
        assertEquals(new NoticeArt.Header("Coinflip", "1,000,000 coins"),
                NoticeArt.fit(titles, "1,000,000 coins", NoticeArt.HEADER_ROOM, WIDTH));
        assertEquals(new NoticeArt.Header("Coinflip", "1,000,000,000"),
                NoticeArt.fit(titles, "1,000,000,000 coins", NoticeArt.HEADER_ROOM, WIDTH));
    }

    @Test
    void titleAndAmountStayInsideTheBarAtEveryLength() {
        for (NoticeKind kind : List.of(NoticeKind.SHOP_SALES, NoticeKind.SHOP_ORDERS, NoticeKind.INBOX_ITEMS,
                NoticeKind.DAILY_REWARD_REMINDER, NoticeKind.TRADE_REQUEST, NoticeKind.COINFLIP_INVITE,
                NoticeKind.GAMES_INVITE)) {
            List<String> titles = NoticeArt.titles(card(kind, "1 coins", null));
            assertTrue(WIDTH.applyAsInt(titles.getFirst()) <= NoticeArt.HEADER_ROOM);
            for (int digits = 1; digits <= 40; digits++) {
                String number = "+" + "9".repeat(digits);
                String amount = number + " coins";
                NoticeArt.Header header = NoticeArt.fit(titles, amount, NoticeArt.HEADER_ROOM, WIDTH);
                int gap = header.title().isEmpty() || header.amount() == null ? 0 : 5;
                int used = WIDTH.applyAsInt(header.title()) + gap
                        + (header.amount() == null ? 0 : WIDTH.applyAsInt(header.amount()));
                assertTrue(used <= NoticeArt.HEADER_ROOM, kind + " " + amount);
                assertTrue(header.amount() == null || header.amount().equals(amount) || header.amount().equals(number));
            }
        }
    }
}
