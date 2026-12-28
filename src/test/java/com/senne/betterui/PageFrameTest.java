package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageFrameTest {
    @ParameterizedTest
    @CsvSource({"760, 330", "456, 268", "407, 200", "300, 160", "300, 110", "140, 80"})
    void keepsEveryPlaceInsideAndApart(int width, int height) {
        Rect area = new Rect(10, 30, width, height);
        PageFrame frame = PageFrame.of(area);
        PageFrame.Answers answers = frame.answers();
        for (Rect box : List.of(frame.foot(), frame.body(), frame.title(), frame.back(), frame.pager(), frame.main(120), answers.yes(), answers.no(),
                answers.note())) {
            assertTrue(box.x() >= area.x() && box.right() <= area.right() && box.y() >= area.y() && box.bottom() <= area.bottom(), box.toString());
        }
        assertEquals(area.x(), frame.back().x());
        assertEquals(area.bottom(), frame.back().bottom());
        assertEquals(area.right(), frame.pager().right());
        assertEquals(frame.pager().x(), PageFrame.previous(frame.pager()).x());
        assertEquals(frame.pager().right(), PageFrame.next(frame.pager()).right());
        assertTrue(PageFrame.previous(frame.pager()).right() <= PageFrame.next(frame.pager()).x());
        assertTrue(frame.back().right() <= frame.pager().x());
        assertTrue(frame.body().bottom() < frame.back().y());
        assertTrue(answers.yes().right() < answers.no().x());
        assertTrue(answers.note().bottom() < answers.yes().y());
        assertTrue(answers.yes().width() > answers.no().width());
    }

    @Test
    void splitsAButtonIntoItsTwoAnswers() {
        Rect button = new Rect(20, 40, 200, 32);
        PageFrame.Answers answers = PageFrame.split(button);
        assertEquals(button.x(), answers.yes().x());
        assertEquals(button.right(), answers.no().right());
        assertEquals(answers.yes().right() + Ui.SMALL, answers.no().x());
        assertEquals(button.height(), answers.no().height());
    }
}
