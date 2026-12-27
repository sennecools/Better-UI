package com.senne.betterui;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;

/** Shows the image behind a hovered chat link on a card above the cursor. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class ChatPreview {
    private static final int BACKGROUND = 0x0E1014;
    private static final int MAX_WIDTH = 180;
    private static final int MAX_HEIGHT = 120;
    private static final int FRAME = 4;
    private static final int MARGIN = 4;
    // Clears a one-line vanilla tooltip, which reaches 16 pixels above the cursor.
    private static final int GAP = 18;
    private static final int RISE = 6;
    private static final float FADE_MILLIS = 140;
    // Vanilla tooltips are drawn at 400.
    private static final int DEPTH = 450;

    @Nullable
    private static String shown;
    private static long shownAt;

    private ChatPreview() {
    }

    @SubscribeEvent
    static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof ChatScreen)) {
            return;
        }
        boolean hidden = !ChatConfig.inlineImages() || EmotePicker.isOpen()
                || EmoteSuggestions.covers(event.getMouseX(), event.getMouseY());
        String url = hidden ? null : hoveredUrl(event.getMouseX(), event.getMouseY());
        ChatMedia.Frame frame = url == null ? null : ChatMedia.get(url);
        if (frame == null) {
            shown = null;
            return;
        }
        long now = Util.getMillis();
        if (!url.equals(shown)) {
            shown = url;
            shownAt = now;
        }
        GuiGraphics g = event.getGuiGraphics();
        Card card = Card.place(g.guiWidth(), g.guiHeight(), event.getMouseX(), event.getMouseY(), frame.width(), frame.height());
        draw(g, card, frame, ChatUrls.video(url), ease((now - shownAt) / FADE_MILLIS));
    }

    @SubscribeEvent
    static void onScreenClosing(ScreenEvent.Closing event) {
        if (event.getScreen() instanceof ChatScreen) {
            shown = null;
        }
    }

    @Nullable
    private static String hoveredUrl(int mouseX, int mouseY) {
        return previewUrl(Minecraft.getInstance().gui.getChat().getClickedComponentStyleAt(mouseX, mouseY));
    }

    @Nullable
    static String previewUrl(@Nullable Style style) {
        ClickEvent click = style == null ? null : style.getClickEvent();
        return click != null && click.getAction() == ClickEvent.Action.OPEN_URL && ChatUrls.media(click.getValue()) ? click.getValue() : null;
    }

    static float ease(float progress) {
        float left = 1 - Mth.clamp(progress, 0, 1);
        return 1 - left * left * left;
    }

    private static void draw(GuiGraphics g, Card card, ChatMedia.Frame frame, boolean video, float shade) {
        int alpha = Math.round(255 * shade);
        int right = card.x + card.width;
        int bottom = card.y + card.height;
        g.pose().pushPose();
        g.pose().translate(0, (1 - shade) * RISE, DEPTH);
        g.fill(card.x, card.y, right, bottom, MenuPainter.alpha(BACKGROUND, alpha));
        g.renderOutline(card.x, card.y, card.width, card.height, MenuPainter.alpha(MenuPainter.BORDER, alpha));
        int width = card.width - 2 * FRAME;
        int height = card.height - 2 * FRAME;
        frame.draw(g, card.x + FRAME, card.y + FRAME, width, height, alpha);
        if (video) {
            InlineImageLine.drawPlayMark(g, card.x + FRAME, card.y + FRAME, width, height, 0, height, alpha);
        }
        g.pose().popPose();
    }

    record Card(int x, int y, int width, int height) {
        static Card place(int screenWidth, int screenHeight, int mouseX, int mouseY, int imageWidth, int imageHeight) {
            int edges = 2 * (FRAME + MARGIN);
            float scale = Math.min(1, Math.min(
                    (float) Math.min(MAX_WIDTH, screenWidth - edges) / imageWidth,
                    (float) Math.min(MAX_HEIGHT, screenHeight - edges) / imageHeight));
            int width = Math.max(1, Math.round(imageWidth * scale)) + 2 * FRAME;
            int height = Math.max(1, Math.round(imageHeight * scale)) + 2 * FRAME;
            int x = Math.max(MARGIN, Math.min(mouseX - width / 2, screenWidth - MARGIN - width));
            int y = Math.max(MARGIN, Math.min(mouseY - GAP - height, screenHeight - MARGIN - height));
            return new Card(x, y, width, height);
        }
    }
}
