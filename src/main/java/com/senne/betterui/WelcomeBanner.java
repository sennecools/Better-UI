package com.senne.betterui;

import com.google.common.collect.MapMaker;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** One of the chat lines of a welcome picture: the server name in large letters above a button for every link. */
public final class WelcomeBanner implements ChatLine {
    private static final int LARGEST_NAME = 3;
    private static final int BUTTON_TOP = 23;
    private static final int BUTTON_BOTTOM = BUTTON_TOP + 13;
    private static final int BUTTON_PADDING = 6;
    private static final int BUTTON_GAP = 5;
    private static final int OUTLINE = 0x2A1704;
    // Keyed by the message itself, so that the picture comes back when the chat is wrapped again.
    private static final Map<Component, Welcome> SHOWN = new MapMaker().weakKeys().makeMap();

    private final Art art;
    private final int row;
    private final int lineHeight;

    /** The whole picture as boxes, with the range of every button. */
    record Art(List<ChatReply.Box> boxes, List<Button> buttons, int width, int height) {
    }

    record Button(int left, int right, Style style) {
    }

    private WelcomeBanner(Art art, int row, int lineHeight) {
        this.art = art;
        this.row = row;
        this.lineHeight = lineHeight;
    }

    static void show(Welcome welcome) {
        Minecraft.getInstance().gui.getChat().addMessage(remember(welcome));
    }

    /** The plain message of the welcome, which {@link #lines} knows from now on. */
    static Component remember(Welcome welcome) {
        Component message = welcome.message();
        SHOWN.put(message, welcome);
        return message;
    }

    /** The lines of the picture, or none when the message is not a welcome or the picture cannot show all of it. */
    static List<WelcomeBanner> lines(Component message, int maxWidth, int lineHeight) {
        Welcome welcome = SHOWN.get(message);
        Art art = welcome == null ? null : art(welcome, maxWidth);
        if (art == null) {
            return List.of();
        }
        return IntStream.range(0, Mth.positiveCeilDiv(art.height, lineHeight))
                .mapToObj(row -> new WelcomeBanner(art, row, lineHeight))
                .toList();
    }

    /** Null when the name has letters that the large font lacks, or when something is wider than the chat. */
    @Nullable
    static Art art(Welcome welcome, int maxWidth) {
        String name = welcome.name();
        if (!BadgeFont.covers(name)) {
            return null;
        }
        // One font pixel of outline on either side.
        int letters = BadgeFont.width(name) + 2;
        int scale = Math.min(LARGEST_NAME, maxWidth / letters);
        if (scale == 0) {
            return null;
        }
        List<ChatReply.Box> boxes = new ArrayList<>();
        title(boxes, name, scale);
        List<Button> buttons = new ArrayList<>();
        int end = 0;
        for (Welcome.Link link : welcome.links()) {
            int left = buttons.isEmpty() ? 0 : end + BUTTON_GAP;
            end = left + BadgeFont.width(link.label()) + 2 * BUTTON_PADDING;
            int face = link.buttonColor();
            int light = ColoredText.blend(new int[] {face, 0xFFFFFF}, 2, 5);
            int shade = ColoredText.blend(new int[] {face, 0}, 7, 20);
            boxes.add(new ChatReply.Box(left, BUTTON_TOP, end, BUTTON_TOP + 1, light));
            boxes.add(new ChatReply.Box(left, BUTTON_TOP + 1, end, BUTTON_BOTTOM - 2, face));
            boxes.add(new ChatReply.Box(left, BUTTON_BOTTOM - 2, end, BUTTON_BOTTOM, shade));
            label(boxes, link.label(), left + BUTTON_PADDING, BUTTON_TOP + 3);
            buttons.add(new Button(left, end, link.click()));
        }
        int width = Math.max(letters * scale, end);
        if (width > maxWidth) {
            return null;
        }
        int height = buttons.isEmpty() ? (BadgeFont.HEIGHT + 2) * scale : BUTTON_BOTTOM;
        return new Art(List.copyOf(boxes), List.copyOf(buttons), width, height);
    }

    // One colour for each row from light at the top to dark at the bottom, inside an outline.
    private static void title(List<ChatReply.Box> boxes, String name, int scale) {
        BitSet[] ink = BadgeFont.rows(name, 1);
        for (int row = 0; row < ink.length + 2; row++) {
            BitSet around = new BitSet();
            for (int near = Math.max(0, row - 2); near <= Math.min(ink.length - 1, row); near++) {
                ink[near].stream().forEach(column -> around.set(column - 1, column + 2));
            }
            runs(boxes, around, row, scale, OUTLINE);
        }
        int[] stops = {Welcome.NAME_COLORS[1], Welcome.NAME_COLORS[0]};
        for (int row = 0; row < ink.length; row++) {
            runs(boxes, ink[row], row + 1, scale, ColoredText.blend(stops, row, ink.length - 1));
        }
    }

    private static void runs(List<ChatReply.Box> boxes, BitSet columns, int row, int scale, int color) {
        for (int from = columns.nextSetBit(0); from >= 0; from = columns.nextSetBit(columns.nextClearBit(from))) {
            boxes.add(new ChatReply.Box(from * scale, row * scale, columns.nextClearBit(from) * scale, (row + 1) * scale, color));
        }
    }

    // Like the small letters of Ui, white with a shadow one font pixel away.
    private static void label(List<ChatReply.Box> boxes, String text, int x, int y) {
        BitSet[] rows = BadgeFont.rows(text, 0);
        for (int line = 0; line < rows.length; line++) {
            for (int column = rows[line].nextSetBit(0); column >= 0; column = rows[line].nextSetBit(column + 1)) {
                boxes.add(pixel(x + column, y + line, 0xFFFFFF));
                if (line + 1 == rows.length || !rows[line + 1].get(column + 1)) {
                    boxes.add(pixel(x + column + 1, y + line + 1, 0x3F3F3F));
                }
            }
        }
    }

    private static ChatReply.Box pixel(int x, int y, int color) {
        return new ChatReply.Box(x, y, x + 1, y + 1, color);
    }

    /** The part of the picture that this line draws, with its top at the top of the picture. */
    List<ChatReply.Box> slice() {
        int from = row * lineHeight;
        int to = from + lineHeight;
        return art.boxes.stream()
                .map(box -> {
                    int top = Math.max(box.top(), from);
                    int bottom = Math.min(box.bottom(), to);
                    return top < bottom ? new ChatReply.Box(box.left(), top, box.right(), bottom, box.color()) : null;
                })
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public boolean accept(FormattedCharSink sink) {
        return true;
    }

    @Override
    public int draw(GuiGraphics graphics, Font font, int x, int y, int alpha, TextDrawer drawer) {
        double spacing = InlineImageLine.spacing();
        if (InlineImageLine.lineHeight(spacing) != lineHeight) {
            InlineImages.layOutAgain();
        }
        int top = InlineImageLine.top(y, spacing) - row * lineHeight;
        for (ChatReply.Box box : slice()) {
            graphics.fill(x + box.left(), top + box.top(), x + box.right(), top + box.bottom(), MenuPainter.alpha(box.color(), alpha));
        }
        return x + art.width;
    }

    @Override
    public int width(StringSplitter splitter) {
        return art.width;
    }

    @Override
    @Nullable
    public Style styleAt(StringSplitter splitter, int x) {
        if ((row + 1) * lineHeight <= BUTTON_TOP || row * lineHeight >= BUTTON_BOTTOM) {
            return null;
        }
        return art.buttons.stream()
                .filter(button -> x >= button.left && x < button.right)
                .map(Button::style)
                .findFirst()
                .orElse(null);
    }
}
