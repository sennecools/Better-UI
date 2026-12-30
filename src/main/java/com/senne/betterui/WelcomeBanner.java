package com.senne.betterui;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** One of the chat lines of a welcome: the server name in large letters, or one line with a link below it. */
public final class WelcomeBanner implements ChatLine {
    private static final int LARGEST_NAME = 2;
    static final int TITLE_TOP = 9;
    static final int INDENT = 6;
    private static final int TITLE_GAP = 9;
    private static final int OUTLINE = 0x2A1704;
    private static final int TOP_COLOR = 0xFFE9A8;
    private static final int BOTTOM_COLOR = 0xF59E0B;
    private static final int GLYPH_HEIGHT = 8;
    private static final ResourceLocation FONT = ResourceLocation.withDefaultNamespace("textures/font/ascii.png");
    // A test reads the same picture of the game's font from the classpath.
    static IoSupplier<InputStream> fontSheet =
            () -> Minecraft.getInstance().getResourceManager().getResourceOrThrow(FONT).open();
    // Keyed by the message itself, so that the picture comes back when the chat is wrapped again.
    private static final Map<Component, Welcome> SHOWN = new MapMaker().weakKeys().makeMap();

    private final Art art;
    private final int row;
    private final int lineHeight;
    @Nullable
    private final Welcome.Link link;
    @Nullable
    private final Style style;

    /** The large name as boxes, the links below it and the width of the widest of them. */
    record Art(List<ChatReply.Box> boxes, List<Welcome.Link> links, int width, int titleBottom) {
        /** The first chat line below the name. */
        int linkRow(int lineHeight) {
            return Mth.positiveCeilDiv(titleBottom + TITLE_GAP, lineHeight);
        }

        // An empty line closes the links off from the chat that follows.
        int rows(int lineHeight) {
            return linkRow(lineHeight) + (links.isEmpty() ? 0 : links.size() + 1);
        }
    }

    /** One letter of the game's font: its ink for each row and how far the plain font moves on after it. */
    private record Glyph(BitSet[] rows, int advance) {
    }

    private WelcomeBanner(Art art, int row, int lineHeight) {
        this.art = art;
        this.row = row;
        this.lineHeight = lineHeight;
        int index = row - art.linkRow(lineHeight);
        link = index >= 0 && index < art.links.size() ? art.links.get(index) : null;
        style = link == null ? null : link.click();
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
        return IntStream.range(0, art.rows(lineHeight))
                .mapToObj(row -> new WelcomeBanner(art, row, lineHeight))
                .toList();
    }

    /** Null when the name has letters outside plain ASCII, or when something is wider than the chat. */
    @Nullable
    static Art art(Welcome welcome, int maxWidth) {
        String name = welcome.name();
        if (name.isEmpty() || !name.chars().allMatch(letter -> letter >= ' ' && letter <= '~')) {
            return null;
        }
        try (InputStream in = fontSheet.get(); NativeImage sheet = NativeImage.read(in)) {
            // Bold: every pixel once more to the right, which leaves column 0 for the outline.
            BitSet[] ink = new BitSet[GLYPH_HEIGHT];
            Arrays.setAll(ink, line -> new BitSet());
            int end = 1;
            for (char letter : name.toCharArray()) {
                Glyph glyph = glyph(sheet, letter);
                for (int line = 0; line < GLYPH_HEIGHT; line++) {
                    for (int column = glyph.rows[line].nextSetBit(0); column >= 0; column = glyph.rows[line].nextSetBit(column + 1)) {
                        ink[line].set(end + column, end + column + 2);
                    }
                }
                end += glyph.advance + 1;
            }
            // The last column of ink is two before the end, and the outline is one beyond it.
            int columns = end - 1;
            int scale = Math.min(LARGEST_NAME, (maxWidth - INDENT) / columns);
            if (scale <= 0) {
                return null;
            }
            int width = INDENT + columns * scale;
            for (Welcome.Link link : welcome.links()) {
                int wide = INDENT + link.text().getString().chars().map(letter -> glyph(sheet, (char) letter).advance).sum();
                width = Math.max(width, wide);
            }
            if (width > maxWidth) {
                return null;
            }
            List<ChatReply.Box> boxes = new ArrayList<>();
            title(boxes, ink, scale);
            // Outline, the seven rows of a capital and the thickness below them.
            int titleBottom = TITLE_TOP + (1 + GLYPH_HEIGHT) * scale;
            return new Art(List.copyOf(boxes), welcome.links(), width, titleBottom);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Glyph glyph(NativeImage sheet, char letter) {
        int cell = sheet.getWidth() / 16;
        BitSet[] rows = new BitSet[GLYPH_HEIGHT];
        Arrays.setAll(rows, line -> new BitSet());
        for (int y = 0; y < GLYPH_HEIGHT; y++) {
            for (int x = 0; x < 8; x++) {
                int pixel = sheet.getPixelRGBA((letter & 15) * cell + x * cell / 8, (letter >> 4) * cell + y * cell / 8);
                rows[y].set(x, pixel >>> 24 != 0);
            }
        }
        int right = Arrays.stream(rows).mapToInt(BitSet::length).max().orElse(0);
        return new Glyph(rows, letter == ' ' ? 4 : right + 1);
    }

    // Outline all around, one font pixel of thickness below, then the face with a light top edge.
    private static void title(List<ChatReply.Box> boxes, BitSet[] ink, int scale) {
        for (int row = -1; row <= ink.length + 1; row++) {
            BitSet around = new BitSet();
            for (int near = Math.max(0, row - 2); near <= Math.min(ink.length - 1, row + 1); near++) {
                ink[near].stream().forEach(column -> around.set(column - 1, column + 2));
            }
            runs(boxes, around, row, scale, OUTLINE);
        }
        int depth = ColoredText.blend(new int[] {BOTTOM_COLOR, 0}, 9, 20);
        for (int row = 0; row < ink.length; row++) {
            runs(boxes, ink[row], row + 1, scale, depth);
        }
        for (int row = 0; row < ink.length; row++) {
            int face = ColoredText.blend(new int[] {TOP_COLOR, BOTTOM_COLOR}, row, ink.length - 1);
            runs(boxes, ink[row], row, scale, face);
            BitSet edge = (BitSet) ink[row].clone();
            if (row > 0) {
                edge.andNot(ink[row - 1]);
            }
            runs(boxes, edge, row, scale, ColoredText.blend(new int[] {face, 0xFFFFFF}, 11, 20));
        }
    }

    // Column 1 of the ink stands at the indent, and row -1 is the outline at the top.
    private static void runs(List<ChatReply.Box> boxes, BitSet columns, int row, int scale, int color) {
        int top = TITLE_TOP + (row + 1) * scale;
        for (int from = columns.nextSetBit(0); from >= 0; from = columns.nextSetBit(columns.nextClearBit(from))) {
            boxes.add(new ChatReply.Box(INDENT + (from - 1) * scale, top,
                    INDENT + (columns.nextClearBit(from) - 1) * scale, top + scale, color));
        }
    }

    /** The part of the name that this line draws, with its top at the top of the picture. */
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
        if (link != null) {
            boolean hovered = hovered();
            drawer.draw(link.text().withStyle(text -> text.withUnderlined(hovered)).getVisualOrderText(), x + INDENT);
        }
        return x + width(font.getSplitter());
    }

    // The chat knows which line is under the mouse, also when it is scrolled or scaled.
    private boolean hovered() {
        Minecraft client = Minecraft.getInstance();
        if (!(client.screen instanceof ChatScreen)) {
            return false;
        }
        double x = client.mouseHandler.xpos() * client.getWindow().getGuiScaledWidth() / client.getWindow().getScreenWidth();
        double y = client.mouseHandler.ypos() * client.getWindow().getGuiScaledHeight() / client.getWindow().getScreenHeight();
        return client.gui.getChat().getClickedComponentStyleAt(x, y) == style;
    }

    @Override
    public int width(StringSplitter splitter) {
        return link == null ? art.width : INDENT + Mth.ceil(splitter.stringWidth(link.text()));
    }

    @Override
    @Nullable
    public Style styleAt(StringSplitter splitter, int x) {
        return link != null && x >= INDENT && x < width(splitter) ? style : null;
    }
}
