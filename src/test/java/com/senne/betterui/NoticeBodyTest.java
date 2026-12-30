package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NoticeBodyTest {
    private static final NoticeBody.Text FONT = new NoticeBody.Text() {
        @Override
        public int width(String value) {
            return value.length() * 6;
        }

        @Override
        public String fit(String value, int room) {
            return width(value) <= room ? value : value.substring(0, Math.max(0, room / 6 - 3)) + "...";
        }

        @Override
        public List<String> wrap(String value, int room, int most) {
            List<String> lines = new ArrayList<>();
            for (int start = 0; start < value.length() && lines.size() < most; start += room / 6) {
                lines.add(value.substring(start, Math.min(value.length(), start + room / 6)));
            }
            return lines;
        }
    };
    private static final UUID HEAD = new UUID(1, 2);
    private static final String ITEM = "{count:1,id:\"minecraft:ender_pearl\"}";

    private static NoticeDetails daily(int day, int cycle, String tomorrow, boolean bonus) {
        return new NoticeDetails(day, cycle, tomorrow, bonus, null, -1, -1, -1, -1, List.of(), -1, -1, -1, -1, null,
                null);
    }

    private static NoticeDetails sale(String buyer, long quantity, long stock) {
        return new NoticeDetails(-1, -1, null, false, buyer, quantity, stock, -1, -1, List.of(), -1, -1, -1, -1, null,
                null);
    }

    private static NoticeDetails order(long delivered, long total) {
        return new NoticeDetails(-1, -1, null, false, null, -1, -1, delivered, total, List.of(), -1, -1, -1, -1, null,
                null);
    }

    private static NoticeDetails inbox(int items, int lines) {
        return new NoticeDetails(-1, -1, null, false, null, -1, -1, -1, -1, Collections.nCopies(items, ITEM), lines, -1,
                -1, -1, null, null);
    }

    private static NoticeBody.Plan plan(NoticeKind kind, NoticeDetails details) {
        return NoticeBody.plan(kind, "text", "hint", ITEM, HEAD, details, FONT);
    }

    private static NoticeDaily.Plan path(int day, int cycle) {
        return NoticeDaily.plan(daily(day, cycle, "+350 coins", true), FONT);
    }

    @Test
    void aLongCycleShowsSevenDaysAroundToday() {
        assertEquals(1, path(2, 30).first());
        assertEquals(12, path(15, 30).first());
        assertEquals(24, path(29, 30).first());
        assertEquals(7, path(15, 30).count());
    }

    @Test
    void theDayOfTheStreakKeepsItsNumberAndTakesItsPlaceInTheCycle() {
        NoticeDaily.Plan plan = path(13, 7);

        assertEquals(6, plan.today());
        assertEquals("Day 13", plan.day());
        assertEquals("Tomorrow +350 coins", plan.tomorrow());
        assertEquals(71, plan.height());
    }

    @Test
    void aShortCycleShowsOnlyItsOwnDaysInTheMiddle() {
        NoticeDaily.Plan plan = path(2, 3);

        assertEquals(3, plan.count());
        assertEquals(64, plan.left());
    }

    @Test
    void aLongRewardGetsItsOwnRowAndAMissingOneNone() {
        assertEquals(81, NoticeDaily.plan(daily(6, 7, "+1,000,000,000 coins", false), FONT).height());
        assertNull(NoticeDaily.plan(daily(6, 7, null, false), FONT).tomorrow());
    }

    @Test
    void withoutADayOrACycleTheDailyNoticeKeepsItsText() {
        assertInstanceOf(NoticeBody.Plain.class, plan(NoticeKind.DAILY_REWARD_REMINDER, daily(-1, 7, null, false)));
        assertInstanceOf(NoticeBody.Plain.class, plan(NoticeKind.DAILY_REWARD_REMINDER, daily(6, -1, null, false)));
    }

    @Test
    void anEmptyShelfIsStillShown() {
        NoticeBody.Sale plan = (NoticeBody.Sale) plan(NoticeKind.SHOP_SALES, sale("Kai", 16, 0));

        assertEquals("0 left in shop", plan.gauge().label());
        assertEquals(66, plan.height());
    }

    @Test
    void unknownStockLeavesTheBarOutAndMakesTheBoxSmaller() {
        NoticeBody.Sale plan = (NoticeBody.Sale) plan(NoticeKind.SHOP_SALES, sale("Kai", 16, -1));

        assertNull(plan.gauge());
        assertEquals(53, plan.height());
    }

    @Test
    void aLongBuyerIsCutAndPushesTheItemToASecondRow() {
        NoticeBody.Sale plan = (NoticeBody.Sale) plan(NoticeKind.SHOP_SALES,
                sale("AVeryLongNameThatNeverEndsAtAll", 16, 48));

        assertTrue(plan.twoRows());
        assertTrue(plan.bought().endsWith("... bought"));
        assertTrue(FONT.width(plan.bought()) <= 184 - plan.textX());
        assertEquals(80, plan.height());
    }

    @Test
    void aHugeStockPutsItsWordsUnderTheBar() {
        NoticeBody.Sale plan = (NoticeBody.Sale) plan(NoticeKind.SHOP_SALES,
                sale("Kai", 16, 1_000_000_000_000L));

        assertTrue(plan.gauge().below());
    }

    @Test
    void severalSalesKeepTheirSummaryWithoutABuyer() {
        NoticeBody.Plain plan = (NoticeBody.Plain) plan(NoticeKind.SHOP_SALES, sale(null, -1, -1));

        assertEquals(List.of("text"), plan.lines());
        assertNull(plan.stock());
        assertEquals(56, plan.height());
    }

    @Test
    void anOrderShowsHowMuchIsDeliveredOnlyWithBothNumbers() {
        NoticeBody.Order plan = (NoticeBody.Order) plan(NoticeKind.SHOP_ORDERS, order(64, 256));

        assertEquals("64 of 256 delivered", plan.gauge().label());
        assertInstanceOf(NoticeBody.Plain.class, plan(NoticeKind.SHOP_ORDERS, order(64, -1)));
    }

    @Test
    void theInboxCountsTheLinesItDoesNotShow() {
        NoticeBody.Inbox all = (NoticeBody.Inbox) plan(NoticeKind.INBOX_ITEMS, inbox(3, 3));
        NoticeBody.Inbox many = (NoticeBody.Inbox) plan(NoticeKind.INBOX_ITEMS, inbox(7, 12));
        NoticeBody.Inbox huge = (NoticeBody.Inbox) plan(NoticeKind.INBOX_ITEMS, inbox(7, 5007));

        assertEquals(0, all.more());
        assertEquals(5, many.more());
        assertTrue(huge.items().size() * 21 + FONT.width("+5,001") <= 170);
        assertEquals(5007, huge.items().size() + huge.more());
    }
}
