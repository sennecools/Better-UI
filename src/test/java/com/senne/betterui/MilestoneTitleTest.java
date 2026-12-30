package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MilestoneTitleTest {
    private static final float START = MilestoneTitle.START;
    private static final int ADVANCE = 63;

    @Test
    void theLettersDropInOneAfterAnotherAfterTheNumberLands() {
        assertEquals(LevelUpMotion.SLAM + 0.2F, START, 0.001F);
        for (int i = 0; i < MilestoneTitle.WORD.length(); i++) {
            float first = START + i * 0.045F;
            assertNull(MilestoneTitle.letter(i, 0, first - 0.001F, 0, true));
            var dropping = MilestoneTitle.letter(i, 0, first + 0.003F, 0, true);
            assertTrue(dropping.y() < -40 && dropping.scale() > 1.8F && dropping.flash() > 0.7F, "letter " + i);
            var landed = MilestoneTitle.letter(i, 0, first + 0.301F, 0, true);
            assertEquals(1, landed.scale(), 0.001F);
            assertEquals(1, landed.alpha(), 0.001F);
            assertEquals(0, landed.angle(), 0.001F);
            assertTrue(Math.abs(landed.y()) <= 1.5F, "only the wave is left");
        }
        assertTrue(MilestoneTitle.letter(0, 0, START + 0.21F, 0, true).scale() < 0.95F, "small overshoot");
    }

    @Test
    void theLightSweepsAcrossTwice() {
        for (float fromFirst : new float[] {40, 300}) {
            float crossing = (fromFirst + 20) / 900;
            assertEquals(0.8F, flash(fromFirst, 0.75F + crossing), 0.01F);
            assertEquals(0, flash(fromFirst, 1.8F), 0.001F);
            assertEquals(0.8F, flash(fromFirst, 2.6F + crossing), 0.01F);
            assertEquals(0, flash(fromFirst, 3.5F), 0.001F);
        }
    }

    private static float flash(float fromFirst, float since) {
        return MilestoneTitle.letter(0, fromFirst, START + since, 0, true).flash();
    }

    @Test
    void theDiamondsPopAndTheLinesGrowAfterTheFirstLetters() {
        assertEquals(new MilestoneTitle.Side(0, 0, 0), MilestoneTitle.side(START + 0.29F, 0, true));
        var growing = MilestoneTitle.side(START + 0.4F, 0, true);
        assertTrue(growing.line() > 0 && growing.line() < 1);
        assertTrue(MilestoneTitle.side(START + 0.545F, 0, true).diamond() > 4, "the diamond overshoots");
        var open = MilestoneTitle.side(START + 1, 0, true);
        assertEquals(1, open.line(), 0.001F);
        assertEquals(4, open.diamond(), 0.001F);
        assertEquals(1, open.alpha(), 0.001F);
    }

    @Test
    void theTitleIsGoneWhenTheLevelHasLeft() {
        assertEquals(0, MilestoneTitle.letter(4, 0, START + 3, 1, true).alpha(), 0.001F);
        assertEquals(0, MilestoneTitle.letter(4, 0, START + 3, 1, false).alpha(), 0.001F);
        var moving = MilestoneTitle.side(START + 3, 1, true);
        assertEquals(0, moving.line(), 0.001F);
        assertEquals(0, moving.diamond(), 0.001F);
        assertEquals(0, MilestoneTitle.side(START + 3, 1, false).alpha(), 0.001F);
    }

    @Test
    void withoutAnimationsEverythingIsInPlaceAtOnceAndNeverMoves() {
        assertNull(MilestoneTitle.letter(0, 0, START, 0, false));
        assertEquals(new MilestoneTitle.Side(0, 0, 0), MilestoneTitle.side(START, 0, false));
        for (float since : new float[] {0.001F, 0.3F, 0.8F, 2.65F}) {
            for (int i = 0; i < MilestoneTitle.WORD.length(); i++) {
                assertEquals(new LevelUpMotion.Letter(0, 0, 1, 0, 1, 0),
                        MilestoneTitle.letter(i, i * 40, START + since, 0, false));
            }
            assertEquals(new MilestoneTitle.Side(1, 4, 1), MilestoneTitle.side(START + since, 0, false));
        }
    }

    @Test
    void theLinesGetShorterBeforeTheLettersGetSmaller() {
        int bare = MilestoneTitle.wide(ADVANCE, 6, 4, 0);
        assertEquals(new MilestoneTitle.Fit(6, 40), MilestoneTitle.fit(ADVANCE, 2000, 6, 4));
        assertEquals(new MilestoneTitle.Fit(6, 25), MilestoneTitle.fit(ADVANCE, bare + 8 * 25, 6, 4));
        assertEquals(new MilestoneTitle.Fit(6, 0), MilestoneTitle.fit(ADVANCE, bare + 8 * 9, 6, 4));
        assertEquals(new MilestoneTitle.Fit(6, 0), MilestoneTitle.fit(ADVANCE, bare, 6, 4));
        assertEquals(5, MilestoneTitle.fit(ADVANCE, bare - 1, 6, 4).size());
    }

    @Test
    void theTitleFitsNarrowWindowsOnGuiScalesTwoToFour() {
        // GUI scale, then the letter and line pixels in screen pixels on that scale.
        for (int[] scale : new int[][] {{2, 4, 3}, {3, 6, 4}, {4, 8, 5}}) {
            for (int width = 160; width <= 960; width++) {
                int room = (width - 8) * scale[0];
                var fit = MilestoneTitle.fit(ADVANCE, room, scale[1], scale[2]);
                String at = "scale " + scale[0] + " width " + width + " " + fit;
                assertTrue(MilestoneTitle.wide(ADVANCE, fit.size(), scale[2], fit.line()) <= room, at);
                assertTrue(fit.line() == 0 || fit.line() >= 10 && fit.line() <= 40, at);
                if (fit.size() < scale[1]) {
                    assertTrue(MilestoneTitle.wide(ADVANCE, fit.size() + 1, scale[2], 0) > room, at);
                }
            }
        }
    }

    @Test
    void theTitleStaysOnTheScreenAndBelowTheEventWhileThereIsRoom() {
        for (float unit : new float[] {0.35F, 1 / 3F, 0.325F}) {
            int reach = (int) Math.ceil(MilestoneTitle.REACH * unit);
            for (int height = 240; height <= 720; height += 8) {
                int without = LevelUpOverlay.milestoneMiddle(height, 0, unit);
                assertTrue(without - reach >= 4, "off the screen at " + height);
                for (int event = 0; event <= 100; event += 10) {
                    int middle = LevelUpOverlay.milestoneMiddle(height, event, unit);
                    assertTrue(middle >= without, "an event never moves it up");
                    int lowest = height - 42 - (int) Math.ceil(180 * unit);
                    if (event + 4 + reach <= lowest) {
                        assertTrue(middle - reach >= event + 4, "under the event at " + height);
                    } else {
                        assertEquals(Math.max(without, lowest), middle);
                    }
                }
            }
        }
    }

    @Test
    void withoutAnimationsTheLevelStandsStillInOneLine() {
        var pace = LevelUpMotion.Pace.of(notice(true));
        float still = LevelUpOverlay.STILL_LETTERS;
        for (int i = 0; i < 5; i++) {
            assertEquals(new LevelUpMotion.Letter(40, 0, 1, 0, 1, 0),
                    settled(LevelUpMotion.word(i, 40, i * 60, still, pace)));
        }
        for (int i = 0; i < 3; i++) {
            assertEquals(new LevelUpMotion.Letter(40, 0, 1.12F, 0, 1, 0),
                    settled(LevelUpMotion.newDigit(i, 6 + i, 40, 360 + i * 60, still, pace)));
        }
        assertEquals(List.of(), LevelUpMotion.ring(0, LevelUpOverlay.STILL, pace));
        assertEquals(List.of(), LevelUpMotion.orbs(0, LevelUpOverlay.STILL, pace));
        assertEquals(0, LevelUpMotion.leaving(LevelUpOverlay.STILL, pace));
    }

    // Without rounding noise and negative zeros.
    private static LevelUpMotion.Letter settled(LevelUpMotion.Letter at) {
        return new LevelUpMotion.Letter(tidy(at.x()), tidy(at.y()), tidy(at.scale()), tidy(at.angle()), tidy(at.alpha()),
                tidy(at.flash()));
    }

    private static float tidy(float value) {
        return Math.round(value * 1000) / 1000F;
    }

    @Test
    void theEventFoldsToItsBarOnlyWhereItWouldReachTheLevelUp() {
        for (boolean milestone : new boolean[] {true, false}) {
            var notice = notice(milestone);
            float end = notice.endMillis() / 1000F;
            for (int height = 240; height <= 720; height += 8) {
                assertEquals(0, folds(notice, 3, height, EventOverlay.BAR_BOTTOM), "the bar always fits at " + height);
            }
            assertEquals(0, folds(notice, 0, 240, 110));
            assertEquals(1, folds(notice, 0.25F, 240, 110));
            assertEquals(1, folds(notice, end - 0.3F, 240, 110));
            assertEquals(0, folds(notice, end, 240, 110));
            assertEquals(0, folds(notice, 3, 720, 110));
        }
    }

    private static float folds(LevelUpQueue.Notice notice, float seconds, int height, int bottom) {
        return LevelUpOverlay.foldsEvent(new LevelUpQueue.Frame(notice, seconds), height, 1 / 3F, bottom);
    }

    @Test
    void lookingAtTheLevelUpDoesNotStartOrEndIt() {
        var queue = new LevelUpQueue();
        queue.add(notice(true), 1000);
        assertNull(queue.showing(1000));
        queue.frame(false, 2000);
        assertEquals(3, queue.showing(5000).seconds());
        assertNull(queue.showing(2000 + LevelUpQueue.MILESTONE_END_MILLIS));
        assertEquals(3, queue.frame(false, 5000).seconds());
        queue.clear();
        assertNull(queue.showing(5000));
    }

    private static LevelUpQueue.Notice notice(boolean milestone) {
        return new LevelUpQueue.Notice(49, 50, List.of(), List.of(),
                milestone ? new LevelUpQueue.Rewards(1, 0, 0, 0, true, true, 0, 0) : null);
    }

    @Test
    void mAndNHaveTheirOwnWideShapes() {
        boolean[][] m = MilestoneTitle.shape('M');
        boolean[][] n = MilestoneTitle.shape('N');
        int differ = 0;
        for (int x = 0; x < 7; x++) {
            assertEquals(7, m[x].length);
            assertEquals(7, n[x].length);
            for (int y = 0; y < 7; y++) {
                assertEquals(m[x][y], m[6 - x][y], "M mirrors");
                differ += m[x][y] != n[x][y] ? 1 : 0;
            }
        }
        for (int x = 0; x < 7; x++) {
            for (int y = 1; y <= 4; y++) {
                assertEquals(n[x][y], n[6 - x][5 - y], "the slope of the N");
            }
        }
        assertEquals(7, m.length);
        assertEquals(7, n.length);
        assertTrue(differ >= 4, "M and N look alike");
        for (char c : "ILESTO".toCharArray()) {
            assertNull(MilestoneTitle.shape(c));
        }
    }

    @Test
    void theLineEndsInLoosePixels() {
        assertFalse(MilestoneTitle.lit(-1, 40));
        for (int place = 0; place <= 34; place++) {
            assertTrue(MilestoneTitle.lit(place, 40));
        }
        assertFalse(MilestoneTitle.lit(35, 40));
        assertTrue(MilestoneTitle.lit(36, 40));
        assertFalse(MilestoneTitle.lit(39, 40));
        assertFalse(MilestoneTitle.lit(40, 40));
    }
}
