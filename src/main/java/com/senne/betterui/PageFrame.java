package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;

/**
 * The places that are the same on every page: the way back at the bottom left, the pages at the bottom right, the main
 * button right above or beside them, and the two answers of a question in the middle.
 */
record PageFrame(Rect area, Size size) {
    enum Size {
        LARGE(Ui.Button.NORMAL, Ui.Button.LARGE, 72, Ui.NORMAL),
        SMALL(Ui.Button.SMALL, Ui.Button.NORMAL, 48, Ui.SMALL);

        final int foot;
        final int main;
        final int back;
        final int gap;

        Size(Ui.Button foot, Ui.Button main, int back, int gap) {
            this.foot = foot.height;
            this.main = main.height;
            this.back = back;
            this.gap = gap;
        }
    }

    record Answers(Rect yes, Rect no, Rect note) {
    }

    static final int PAGER = 90;
    private static final int LARGE_HEIGHT = 200;
    private static final int LARGE_WIDTH = 360;
    private static final int NARROW = 240;
    private static final int NOTE = 8;

    static PageFrame of(Rect area) {
        return new PageFrame(area, area.height() >= LARGE_HEIGHT && area.width() >= LARGE_WIDTH ? Size.LARGE : Size.SMALL);
    }

    /** The row at the bottom, as wide as the page. */
    Rect foot() {
        return new Rect(area.x(), area.bottom() - size.foot, area.width(), size.foot);
    }

    /** Everything above the bottom row. */
    Rect body() {
        return new Rect(area.x(), area.y(), area.width(), foot().y() - size.gap - area.y());
    }

    /** The row of the title at the top left, as high as the buttons beside it. */
    Rect title() {
        return new Rect(area.x(), area.y(), area.width(), size.foot);
    }

    /** Always the first thing at the bottom left; other small buttons follow it with {@link #after}. */
    Rect back() {
        Rect foot = foot();
        return new Rect(foot.x(), foot.y(), Math.min(size.back, foot.width()), foot.height());
    }

    /** The next small button of the bottom row. */
    Rect after(Rect button, int width) {
        return new Rect(button.right() + size.gap, button.y(), width, button.height());
    }

    /** A small button away from the way back, at the bottom right, for something that is lost for good. */
    Rect away(int width) {
        Rect foot = foot();
        int fitting = Math.min(width, foot.width());
        return new Rect(foot.right() - fitting, foot.y(), fitting, foot.height());
    }

    /** The strip for the page number and its arrows, always at the bottom right. */
    Rect pager() {
        Rect foot = foot();
        int width = Math.min(PAGER, foot.width());
        return new Rect(foot.right() - width, foot.y() + (foot.height() - FlatButton.HEIGHT) / 2, width, FlatButton.HEIGHT);
    }

    /** The arrow to the previous page, at the left end of the strip for the pages. */
    static Rect previous(Rect pager) {
        return new Rect(pager.x(), pager.y(), Math.min(pager.height(), pager.width() / 2), pager.height());
    }

    /** The arrow to the next page, at the right end of the strip for the pages. */
    static Rect next(Rect pager) {
        int width = previous(pager).width();
        return new Rect(pager.right() - width, pager.y(), width, pager.height());
    }

    /** The one main button of a form: at the bottom right, ending on the line of the way back. */
    Rect main(int width) {
        int fitting = Math.min(width, area.width());
        return new Rect(area.right() - fitting, area.bottom() - size.main, fitting, size.main);
    }

    /** The two answers of a question, in the middle at the bottom, with one line above them. */
    Answers answers() {
        int width = area.width() < NARROW ? area.width() : area.width() * 63 / 100;
        int left = area.x() + (area.width() - width) / 2;
        Answers row = split(new Rect(left, area.bottom() - size.main, width, size.main), size.gap);
        return new Answers(row.yes(), row.no(), new Rect(area.x(), row.yes().y() - size.gap - NOTE, area.width(), NOTE));
    }

    /** The only answer after a result: as large as the main one, in the middle of the same row. */
    Rect answer() {
        Rect yes = answers().yes();
        return new Rect(area.x() + (area.width() - yes.width()) / 2, yes.y(), yes.width(), yes.height());
    }

    /** The two answers in the place of the button that asked the question, without a line above them. */
    static Answers split(Rect button) {
        return split(button, Ui.SMALL);
    }

    private static Answers split(Rect row, int gap) {
        int yes = Math.max(0, row.width() - gap) * 65 / 100;
        Rect first = new Rect(row.x(), row.y(), yes, row.height());
        Rect second = new Rect(first.right() + gap, row.y(), row.width() - yes - gap, row.height());
        return new Answers(first, second, new Rect(row.x(), row.y(), 0, 0));
    }
}
