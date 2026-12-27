package com.senne.betterui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** A choice on a settings page, with a name and a line that says what it does. */
abstract class SettingButton extends AbstractButton {
    static final int PADDING = 8;
    static final int DESCRIBED_HEIGHT = 24;
    private static final int GLYPH_HEIGHT = 8;
    private static final int LINE_GAP = 2;

    private final Component description;

    SettingButton(HubLayout.Rect area, Component name, Component description) {
        super(area.x(), area.y(), area.width(), area.height(), name);
        this.description = description;
    }

    abstract Component narratedState();

    @Override
    protected MutableComponent createNarrationMessage() {
        return wrapDefaultNarrationMessage(narratedState());
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
        output.add(NarratedElementType.HINT, description);
    }

    /** For a row that can be too low to draw its description. */
    void explainWhenLow() {
        if (getHeight() < DESCRIBED_HEIGHT) {
            // The description is already narrated as the hint of every row.
            setTooltip(Tooltip.create(description, null));
        }
    }

    /** Draws the name, and the description below it when that fits, up to the given edge. */
    void drawLabels(GuiGraphics g, int right) {
        int left = getX() + PADDING;
        int room = right - PADDING - left;
        int color = active ? UiPalette.TEXT : UiPalette.DISABLED;
        if (getHeight() < DESCRIBED_HEIGHT) {
            drawText(g, getMessage(), left, centered(getY(), getHeight()), room, color);
            return;
        }
        int top = getY() + (getHeight() - 2 * GLYPH_HEIGHT - LINE_GAP) / 2;
        drawText(g, getMessage(), left, top, room, color);
        drawText(g, description, left, top + GLYPH_HEIGHT + LINE_GAP, room, active ? UiPalette.MUTED : UiPalette.DISABLED);
    }

    /** Call this last, so neither a frame nor a neighbour covers the outline. */
    static void outlineFocused(GuiGraphics g, @Nullable GuiEventListener focused) {
        if (focused instanceof SettingButton button && Minecraft.getInstance().getLastInputType().isKeyboard()) {
            g.renderOutline(button.getX(), button.getY(), button.getWidth(), button.getHeight(), UiPalette.TEXT);
        }
    }

    static int centered(int top, int height) {
        return top + (height - GLYPH_HEIGHT) / 2;
    }

    // Selected again for every use, because changing the style on the settings page also changes the font.
    static Font font() {
        return UiFonts.select(Minecraft.getInstance().font);
    }

    static void drawText(GuiGraphics g, Component text, int x, int y, int maxWidth, int color) {
        g.drawString(font(), fit(text, maxWidth), x, y, color, false);
    }

    static FormattedCharSequence fit(Component text, int maxWidth) {
        Font font = font();
        if (font.width(text) <= maxWidth) {
            return text.getVisualOrderText();
        }
        FormattedText start = font.substrByWidth(text, Math.max(0, maxWidth - font.width(CommonComponents.ELLIPSIS)));
        return Language.getInstance().getVisualOrder(FormattedText.composite(start, CommonComponents.ELLIPSIS));
    }
}
