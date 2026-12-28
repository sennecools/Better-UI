package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/**
 * The places that are the same on every page: the way back at the bottom left, the pages at the bottom right, the main
 * button right above or beside them, and the two answers of a question in the middle.
 */
record PageFrame(Rect area, Size size) {
    enum Size {
        LARGE(20, 70, 8, 28, 36, 20),
        MEDIUM(18, 60, 6, 22, 28, 16),
        SMALL(FlatButton.HEIGHT, 44, 4, 18, FlatButton.HEIGHT, 10);

        final int foot;
        final int back;
        final int gap;
        final int main;
        final int answer;
        final int title;

        Size(int foot, int back, int gap, int main, int answer, int title) {
            this.foot = foot;
            this.back = back;
            this.gap = gap;
            this.main = main;
            this.answer = answer;
            this.title = title;
        }
    }

    record Answers(Rect yes, Rect no, Rect note) {
    }

    static final int PAGER = 90;
    static final int SWITCH_WIDTH = 22;
    static final int SWITCH_HEIGHT = 12;
    private static final int LARGE_HEIGHT = 230;
    private static final int LARGE_WIDTH = 400;
    private static final int MEDIUM_HEIGHT = 160;
    private static final int MEDIUM_WIDTH = 300;
    private static final int NOTE = 8;

    static PageFrame of(Rect area) {
        return new PageFrame(area, area.height() >= LARGE_HEIGHT && area.width() >= LARGE_WIDTH ? Size.LARGE
                : area.height() >= MEDIUM_HEIGHT && area.width() >= MEDIUM_WIDTH ? Size.MEDIUM : Size.SMALL);
    }

    /** The row at the bottom, as wide as the page. */
    Rect foot() {
        return new Rect(area.x(), area.bottom() - size.foot, area.width(), size.foot);
    }

    /** Everything above the bottom row. */
    Rect body() {
        return new Rect(area.x(), area.y(), area.width(), foot().y() - size.gap - area.y());
    }

    /** The title of a page, at the top left. */
    Rect title() {
        return new Rect(area.x(), area.y(), area.width(), size.title);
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

    /** The strip for the page number and its arrows, always at the bottom right. */
    Rect pager() {
        Rect foot = foot();
        int width = Math.min(PAGER, foot.width());
        return new Rect(foot.right() - width, foot.y() + (foot.height() - FlatButton.HEIGHT) / 2, width, FlatButton.HEIGHT);
    }

    /** The one main button of a form: at the bottom right, on the line of the way back but higher. */
    Rect main(int width) {
        int fitting = Math.min(width, area.width());
        return new Rect(area.right() - fitting, area.bottom() - size.main, fitting, size.main);
    }

    /** The two answers of a question, in the middle at the bottom, with one line above them. */
    Answers answers() {
        int width = size == Size.SMALL ? area.width() : area.width() * 63 / 100;
        int left = area.x() + (area.width() - width) / 2;
        int yes = (width - size.gap) * 65 / 100;
        Rect first = new Rect(left, area.bottom() - size.answer, yes, size.answer);
        Rect second = new Rect(first.right() + size.gap, first.y(), width - yes - size.gap, size.answer);
        return new Answers(first, second, new Rect(area.x(), first.y() - size.gap - NOTE, area.width(), NOTE));
    }

    static void drawBack(GuiGraphics g, Font font, Rect box, boolean hovered) {
        ShopArt.button(g, font, box, ShopArt.Icon.BACK, List.of("Back"), ShopArt.Look.QUIET, hovered);
    }

    /** The one switch of the mod: green with the knob at the right is on, grey with the knob at the left is off. */
    static void drawSwitch(GuiGraphics g, Rect box, boolean on, boolean active, boolean hovered) {
        int color = !active ? UiPalette.DISABLED : on ? UiPalette.GREEN : UiPalette.MUTED;
        ShopArt.panel(g, box, on && active ? 0xFF1A302A : UiPalette.BACKDROP, hovered && active ? UiPalette.CYAN : on && active ? UiPalette.GREEN : UiPalette.BORDER);
        int knob = box.height() - 4;
        ShopArt.panel(g, new Rect(on ? box.right() - 2 - knob : box.x() + 2, box.y() + 2, knob, knob), color, 0);
    }
}
