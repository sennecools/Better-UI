package com.senne.betterui;

import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** A chat line that draws and measures itself instead of leaving that to vanilla. */
public sealed interface ChatLine extends FormattedCharSequence permits ChatLayout, InlineImageLine, LevelLine, WelcomeBanner {
    int TINT = 0x1E1F22;

    /** The background of the chat in the current style, exactly as translucent as the vanilla one. */
    static int background(int vanilla) {
        return ChatConfig.modern() ? MenuPainter.alpha(TINT, vanilla >>> 24) : vanilla;
    }

    /** Draws the line and returns the x where it ends. */
    int draw(GuiGraphics graphics, Font font, int x, int y, int alpha, TextDrawer drawer);

    int width(StringSplitter splitter);

    @Nullable
    Style styleAt(StringSplitter splitter, int x);

    @FunctionalInterface
    interface TextDrawer {
        void draw(FormattedCharSequence text, int x);
    }
}
