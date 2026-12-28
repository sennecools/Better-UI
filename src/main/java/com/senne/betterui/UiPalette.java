package com.senne.betterui;

import net.minecraft.client.gui.GuiGraphics;

final class UiPalette {
    static final int BACKDROP = 0xFF0B0E16;
    static final int PANEL_TOP = 0xFF141926;
    static final int PANEL_BOTTOM = 0xFF10141F;
    static final int RAISED = 0xFF1D2436;
    static final int BORDER = 0xFF2C364E;
    static final int HOVER = 0xFF283149;
    static final int TEXT = 0xFFE8ECF5;
    /** Secondary text, at least 7:1 on RAISED. */
    static final int MUTED = 0xFFA6B1C8;
    static final int DISABLED = 0xFF576179;
    static final int GOLD = 0xFFF2B84B;
    static final int CYAN = 0xFF4CC9F0;
    static final int GREEN = 0xFF5BD48A;
    static final int RED = 0xFFFF5C5C;
    /** Under white, for the button that closes a page. */
    static final int CLOSE_FILL = 0xFFC2343C;
    static final int CLOSE_HOVER = 0xFFE04850;
    static final int ORANGE = 0xFFF28C4B;
    /** Fills of a card in a state; the border has the bright colour of the same name. */
    static final int CHOSEN_FILL = 0xFF16303F;
    static final int DONE_FILL = 0xFF17302A;
    static final int GOLD_FILL = 0xFF2A2618;
    static final int CHANGED_FILL = 0xFF3A261A;

    private UiPalette() {
    }

    static void tile(GuiGraphics g, int x, int y, int w, int h, boolean highlighted) {
        g.fill(x, y, x + w, y + h, highlighted ? HOVER : RAISED);
    }
}
