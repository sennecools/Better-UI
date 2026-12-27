package com.senne.betterui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** A row with a switch that shows ON or OFF. */
class SwitchRow extends SettingButton {
    private static final int KNOB = 6;
    private static final int KNOB_GAP = 3;
    private static final int SWITCH_HEIGHT = 12;

    private final BooleanSupplier on;
    private final Runnable press;

    SwitchRow(HubLayout.Rect area, Component name, Component description, BooleanSupplier on, Runnable press) {
        super(area, name, description);
        this.on = on;
        this.press = press;
        explainWhenLow();
    }

    @Override
    public void onPress() {
        press.run();
    }

    @Override
    Component narratedState() {
        return CommonComponents.optionStatus(getMessage(), on.getAsBoolean());
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (active && isHovered()) {
            g.fill(getX(), getY(), getRight(), getBottom(), UiPalette.RAISED);
        }
        g.fill(getX(), getY(), getRight(), getY() + 1, ModalShell.BORDER);
        drawLabels(g, drawSwitch(g));
    }

    /** Draws ON or OFF beside a knob on the matching side, and returns the left edge. */
    private int drawSwitch(GuiGraphics g) {
        Font font = font();
        boolean on = this.on.getAsBoolean();
        Component label = CommonComponents.optionStatus(on);
        int labelWidth = Math.max(font.width(CommonComponents.OPTION_ON), font.width(CommonComponents.OPTION_OFF));
        int width = labelWidth + KNOB + 3 * KNOB_GAP;
        int x = getRight() - PADDING - width;
        int y = getY() + (getHeight() - SWITCH_HEIGHT) / 2;
        int color = !active ? UiPalette.DISABLED : on ? UiPalette.GREEN : UiPalette.MUTED;
        g.fill(x, y, x + width, y + SWITCH_HEIGHT, UiPalette.RAISED);
        g.renderOutline(x, y, width, SWITCH_HEIGHT, active && on ? UiPalette.GREEN : ModalShell.BORDER);
        int knobX = on ? x + width - KNOB_GAP - KNOB : x + KNOB_GAP;
        g.fill(knobX, y + KNOB_GAP, knobX + KNOB, y + SWITCH_HEIGHT - KNOB_GAP, color);
        int labelX = on ? x + KNOB_GAP : x + 2 * KNOB_GAP + KNOB;
        g.drawString(font, label, labelX + (labelWidth - font.width(label)) / 2, y + 2, color, false);
        return x;
    }
}
