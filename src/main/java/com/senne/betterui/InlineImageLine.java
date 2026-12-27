package com.senne.betterui;

import java.util.ArrayList;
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
    private static final int PLAY_SIZE = 15;

    private final String url;
    private final Style style;
    private final int width;
    private final int height;
    private final int lineHeight;
    private final int row;
    private final boolean placeholder;
    private final boolean video;

    private InlineImageLine(String url, InlineImages.Size shown, int lineHeight, int row, boolean placeholder, boolean video) {
        this.url = url;
        width = shown.width();
        height = shown.height();
        this.lineHeight = lineHeight;
        this.row = row;
        this.placeholder = placeholder;
        this.video = video;
        style = Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
    }

    static List<InlineImageLine> lines(String url, InlineImages.Size size, int maxWidth, int lineHeight) {
        InlineImages.Size shown = fit(size, widest(maxWidth), highest(MAX_LINES, lineHeight));
        return rows(url, shown, lineHeight, count(shown, lineHeight), false);
    }

    /** The lines of a placeholder, or of the image that came in its place and fits in the same lines whatever its link promised. */
    static List<InlineImageLine> reserved(String url, @Nullable InlineImages.Size size, int maxWidth, int lineHeight) {
        int widest = widest(maxWidth);
        InlineImages.Size placeholder = placeholder(url, widest, highest(MAX_LINES, lineHeight));
        int count = count(placeholder, lineHeight);
        InlineImages.Size shown = size == null ? placeholder : fit(size, widest, highest(count, lineHeight));
        return rows(url, shown, lineHeight, count, size == null);
    }

    // Without a size in the link it is as high as any image can get.
    private static InlineImages.Size placeholder(String url, int widest, int highest) {
        ChatUrls.Dimensions promised = ChatUrls.dimensions(url);
        return promised == null
                ? new InlineImages.Size(Math.min(widest, highest * 16 / 9), highest)
                : fit(new InlineImages.Size(promised.width(), promised.height()), widest, highest);
    }

    private static List<InlineImageLine> rows(String url, InlineImages.Size shown, int lineHeight, int count, boolean placeholder) {
        boolean video = ChatUrls.video(url);
        return IntStream.range(0, count)
                .mapToObj(row -> new InlineImageLine(url, shown, lineHeight, row, placeholder, video))
                .toList();
    }

    private static InlineImages.Size fit(InlineImages.Size size, int widest, int highest) {
        double scale = Math.min(1, Math.min((double) widest / size.width(), (double) highest / size.height()));
        return new InlineImages.Size(
                Math.max(1, (int) Math.round(size.width() * scale)),
                Math.max(1, (int) Math.round(size.height() * scale)));
    }

    private static int widest(int maxWidth) {
        return Math.min(MAX_WIDTH, maxWidth);
    }

    private static int highest(int count, int lineHeight) {
        return count * lineHeight - 2 * PADDING;
    }

    private static int count(InlineImages.Size shown, int lineHeight) {
        return Mth.positiveCeilDiv(shown.height() + 2 * PADDING, lineHeight);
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

    /** The first row of the image on this line; the same as {@link #to} on a line below the image. */
    int from() {
        return Mth.clamp(row * lineHeight - PADDING, 0, height);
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
        if (frame == null ? ChatMedia.state(url) == ChatMedia.State.FAILED : placeholder) {
            InlineImages.replace(url);
        }
        if (from() < to()) {
            if (frame == null || placeholder) {
                graphics.fill(x, imageTop + from(), x + width, imageTop + to(), MenuPainter.alpha(MenuPainter.BORDER, alpha));
            } else {
                frame.draw(graphics, x, imageTop, width, height, from(), to(), alpha);
                if (video) {
                    drawPlayMark(graphics, x, imageTop, width, height, from(), to(), alpha);
                }
            }
        }
        return x + width;
    }

    /** Marks a picture as the still of a video, on its rows {@code from} up to {@code to}. */
    static void drawPlayMark(GuiGraphics graphics, int x, int y, int width, int height, int from, int to, int alpha) {
        for (ChatReply.Box box : playMark(x, y, width, height, from, to)) {
            graphics.fill(box.left(), box.top(), box.right(), box.bottom(), MenuPainter.alpha(box.color(), alpha));
        }
    }

    /** A triangle on a disc in the middle of the picture, as one or two boxes for every row. */
    static List<ChatReply.Box> playMark(int x, int y, int width, int height, int from, int to) {
        List<ChatReply.Box> boxes = new ArrayList<>();
        int size = Math.min(PLAY_SIZE, Math.min(width, height));
        float radius = size / 2F;
        int left = x + (width - size) / 2;
        int top = (height - size) / 2;
        int point = left + Math.round(size * 0.36F);
        for (int line = Math.max(from, top); line < Math.min(to, top + size); line++) {
            float off = Math.abs(line - top + 0.5F - radius);
            int edge = Math.round(radius - Mth.sqrt(radius * radius - off * off));
            boxes.add(new ChatReply.Box(left + edge, y + line, left + size - edge, y + line + 1, UiPalette.BACKDROP));
            int length = Math.round(size * 0.5F - off * 1.6F);
            if (length > 0) {
                boxes.add(new ChatReply.Box(point, y + line, point + length, y + line + 1, UiPalette.TEXT));
            }
        }
        return boxes;
    }

    @Override
    public int width(StringSplitter splitter) {
        return width;
    }

    @Override
    @Nullable
    public Style styleAt(StringSplitter splitter, int x) {
        return x >= 0 && x < width && from() < to() ? style : null;
    }
}
