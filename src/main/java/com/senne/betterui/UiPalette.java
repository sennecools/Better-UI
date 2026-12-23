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
    static final int MUTED = 0xFF919CB4;
    static final int DISABLED = 0xFF576179;
    static final int GOLD = 0xFFF2B84B;
    static final int VIOLET = 0xFF9B7BFF;
    static final int CYAN = 0xFF4CC9F0;
    static final int GREEN = 0xFF5BD48A;
    static final int ORANGE = 0xFFFF8A3D;
    static final int RED = 0xFFFF5C5C;
    private static final int BEVEL_LIGHT = 0x1AFFFFFF;
    private static final int BEVEL_SHADE = 0x40000000;

    private UiPalette() {
    }

    static void tile(GuiGraphics g, int x, int y, int w, int h, boolean hovered) {
        g.fill(x, y, x + w, y + h, hovered ? HOVER : RAISED);
        g.renderOutline(x, y, w, h, BORDER);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, BEVEL_LIGHT);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, BEVEL_SHADE);
    }
}
