package com.senne.betterui;

import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** One of the chat lines an image is spread over; each draws its own slice, so scrolling and fading work per line. */
public final class InlineImageLine implements ChatLine {
    static final int MAX_LINES = 6;
    static final int MAX_WIDTH = 180;
    private static final int PADDING = 1;

    private final String url;
    private final Style style;
    private final int width;
    private final int height;
    private final int lineHeight;
    private final int row;

    private InlineImageLine(String url, int width, int height, int lineHeight, int row) {
        this.url = url;
        this.width = width;
        this.height = height;
        this.lineHeight = lineHeight;
        this.row = row;
        style = Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
    }

    static List<InlineImageLine> lines(String url, InlineImages.Size size, int maxWidth, int lineHeight) {
        double scale = Math.min(1, Math.min(
                (double) Math.min(MAX_WIDTH, maxWidth) / size.width(),
                (double) (MAX_LINES * lineHeight - 2 * PADDING) / size.height()));
        int width = Math.max(1, (int) Math.round(size.width() * scale));
        int height = Math.max(1, (int) Math.round(size.height() * scale));
        return IntStream.range(0, Mth.positiveCeilDiv(height + 2 * PADDING, lineHeight))
                .mapToObj(row -> new InlineImageLine(url, width, height, lineHeight, row))
                .toList();
    }

    static int lineHeight() {
        return lineHeight(spacing());
    }

    // The same as ChatComponent.getLineHeight, which is private.
    static int lineHeight(double spacing) {
        return (int) (9 * (spacing + 1));
    }

    /** The top of a line whose text ChatComponent draws at {@code y}. */
    static int top(int y, double spacing) {
        return y - (int) Math.round(-8 * (spacing + 1) + 4 * spacing) - lineHeight(spacing);
    }

    private static double spacing() {
        return Minecraft.getInstance().options.chatLineSpacing().get();
    }

    /** The first row of the image on this line. */
    int from() {
        return Math.max(0, row * lineHeight - PADDING);
    }

    /** The row after the last one on this line. */
    int to() {
        return Math.min(height, (row + 1) * lineHeight - PADDING);
    }

    @Override
    public boolean accept(FormattedCharSink sink) {
        return true;
    }

    @Override
    public int draw(GuiGraphics graphics, Font font, int x, int y, int alpha, TextDrawer drawer) {
        // Lines from before the setting changed stay until the next tick.
        if (!ChatConfig.inlineImages()) {
            return x;
        }
        double spacing = spacing();
        if (lineHeight(spacing) != lineHeight) {
            InlineImages.layOutAgain();
        }
        int imageTop = top(y, spacing) + PADDING - row * lineHeight;
        ChatMedia.Frame frame = ChatMedia.get(url);
        if (from() < to()) {
            if (frame == null) {
                graphics.fill(x, imageTop + from(), x + width, imageTop + to(), MenuPainter.alpha(MenuPainter.BORDER, alpha));
            } else {
                frame.draw(graphics, x, imageTop, width, height, from(), to(), alpha);
            }
        }
        return x + width;
    }

    @Override
    public int width(StringSplitter splitter) {
        return width;
    }

    @Override
    @Nullable
    public Style styleAt(StringSplitter splitter, int x) {
        return x >= 0 && x < width ? style : null;
    }
}
