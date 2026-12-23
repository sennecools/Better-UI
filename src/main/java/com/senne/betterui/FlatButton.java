package com.senne.betterui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

final class FlatButton extends AbstractButton {
    static final int HEIGHT = 16;

    private final String label;
    private final Runnable action;
    boolean current;

    FlatButton(int x, int y, int width, String label, String narration, Runnable action) {
        super(x, y, width, HEIGHT, Component.literal(narration));
        this.label = label;
        this.action = action;
    }

    @Override
    public void onPress() {
        action.run();
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font font = UiFonts.select(Minecraft.getInstance().font);
        boolean highlighted = active && isHoveredOrFocused();
        UiPalette.tile(g, getX(), getY(), getWidth(), getHeight(), highlighted);
        if (highlighted || current) {
            g.renderOutline(getX(), getY(), getWidth(), getHeight(), UiPalette.CYAN);
        }
        int color = !active ? UiPalette.DISABLED : highlighted || current ? UiPalette.CYAN : UiPalette.TEXT;
        g.drawString(font, label, getX() + (getWidth() - font.width(label)) / 2, getY() + 4, color, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
