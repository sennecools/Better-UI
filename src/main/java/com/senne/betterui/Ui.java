package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The parts every page is made of: a few text sizes, button heights and distances, and the parts that use them. A page
 * chooses from these and has no sizes of its own for them, so a change here changes every page. All parts are described
 * in docs/components.md; {@link PageFrame} says where they stand.
 */
final class Ui {
    /** Distances. Between small parts of one thing, between things, and between groups. */
    static final int TIGHT = 2;
    static final int SMALL = 4;
    static final int NORMAL = 8;
    static final int WIDE = 12;

    static final int LINE = 10;
    static final int SWITCH_WIDTH = 22;
    static final int SWITCH_HEIGHT = 12;
    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final int CAPITAL = 7;
    private static final String DOTS = "...";
    private static final Pattern BARE_NUMBER = Pattern.compile("[-+~<]?\\d[\\d,]*(?:\\.\\d+)?[kKMB]?");
    private static final Pattern ONE = Pattern.compile("[-+~<]?1");

    private Ui() {
    }

    /** The only text sizes. The smaller sizes after it are for when a text does not fit. */
    enum Type {
        /** Labels, help, everything in a list. */
        BODY(1),
        /** The name of a card or a part of the page. */
        HEADING(1.5F, 1),
        /** The title of a page, and an important number. */
        TITLE(2, 1.5F, 1),
        /** The title of a question or a result, and the one number a page is about. */
        HERO(3, 2, 1.5F, 1);

        private final float[] scales;

        Type(float... scales) {
            this.scales = scales;
        }

        float largest() {
            return scales[0];
        }

        int height() {
            return (int) (GLYPH * scales[0]);
        }

        /** The scale at which the text fits, else 0. */
        float in(Font font, String value, int room) {
            return ShopArt.scaleFor(font, value, room, scales);
        }
    }

    /** The only button heights, each with its own text size. The width follows from the text and the padding. */
    enum Button {
        /** In a card or a row of choices. */
        SMALL(16, 6, 1),
        /** On the bottom row and beside a title. */
        NORMAL(20, 8, 1),
        /** The one main button of a page and its counterpart. */
        LARGE(32, 12, 2);

        final int height;
        final int padding;
        final float text;

        Button(int height, int padding, float text) {
            this.height = height;
            this.padding = padding;
            this.text = text;
        }

        /** The button one step smaller, for a small window. */
        Button smaller() {
            return this == LARGE ? NORMAL : SMALL;
        }

        int width(Font font, @Nullable ShopArt.Icon icon, String label) {
            int picture = icon == null ? 0 : (icon.width() + Ui.SMALL) * Math.max(1, (int) text);
            return 2 * padding + picture + Math.round(font.width(label) * text);
        }
    }

    enum Align {
        LEFT, CENTER, RIGHT
    }

    /** What a card says by its fill and border. */
    enum State {
        PLAIN(UiPalette.RAISED, 0),
        /** The player picked it. */
        CHOSEN(UiPalette.CHOSEN_FILL, UiPalette.CYAN),
        /** Finished, won or allowed. */
        DONE(UiPalette.DONE_FILL, UiPalette.GREEN),
        /** About coins or a prize. */
        GOLD(UiPalette.GOLD_FILL, UiPalette.GOLD),
        /** Different from a moment ago. */
        CHANGED(UiPalette.CHANGED_FILL, UiPalette.ORANGE),
        /** Sold out, lost or not allowed. */
        STOPPED(UiPalette.RAISED, UiPalette.RED),
        /** A field to fill in. */
        FIELD(UiPalette.BACKDROP, UiPalette.BORDER);

        final int fill;
        final int border;

        State(int fill, int border) {
            this.fill = fill;
            this.border = border;
        }
    }

    static void button(GuiGraphics g, Font font, Rect box, @Nullable ShopArt.Icon icon, List<String> labels, ShopArt.Look look, boolean hovered) {
        ShopArt.button(g, font, box, icon, labels, look, hovered, box.height() >= Button.LARGE.height ? Button.LARGE.text : 1);
    }

    static void back(GuiGraphics g, Font font, Rect box, boolean hovered) {
        back(g, font, box, "Back", hovered);
    }

    /** For a way back to one fixed page, by its name. */
    static void back(GuiGraphics g, Font font, Rect box, String label, boolean hovered) {
        button(g, font, box, ShopArt.Icon.BACK, List.of(label), ShopArt.Look.QUIET, hovered);
    }

    /** A button with an item as its picture. The item alone stays when no label fits beside it. */
    static void itemButton(GuiGraphics g, Font font, Rect box, ItemStack picture, List<String> labels, ShopArt.Look look, boolean hovered) {
        button(g, font, box, null, List.of(""), look, hovered);
        int room = box.width() - 2 * SMALL - ITEM - SMALL;
        String label = fitting(font, labels, room);
        int width = ITEM + (label.isEmpty() ? 0 : SMALL + font.width(label));
        int left = box.x() + (box.width() - width) / 2;
        ShopArt.item(g, font, picture, left, box.y() + (box.height() - ITEM) / 2, 1, 0, 0);
        text(g, font, label, new Rect(left + ITEM + SMALL, box.y(), font.width(label), box.height()), Type.BODY, Align.LEFT, look.text());
    }

    static void card(GuiGraphics g, Rect box, State state, boolean hovered) {
        float lit = Motion.hover(box, hovered);
        ShopArt.panel(g, box, state == State.PLAIN ? Motion.mix(state.fill, UiPalette.HOVER, lit) : state.fill, Motion.mix(state.border, UiPalette.CYAN, lit));
    }

    /** One line in the middle of the height of the box. A text that does not fit at any size of the type is cut with dots. */
    static void text(GuiGraphics g, Font font, String value, Rect box, Type type, Align align, int color) {
        float scale = type.in(font, value, box.width());
        String shown = value;
        if (scale == 0) {
            scale = 1;
            shown = fit(font, value, box.width());
        }
        int free = box.width() - Math.round(font.width(shown) * scale);
        int x = box.x() + (align == Align.LEFT ? 0 : align == Align.CENTER ? free / 2 : free);
        ShopArt.text(g, font, shown, x, box.y() + (int) ((box.height() - CAPITAL * scale) / 2), scale, color);
    }

    /**
     * A price or an amount: whole or not at all, never rounded and never cut. The values go from long to short, such as
     * "1,250 coins" and "1,250". False when none fits; then the page says it in the tooltip and to the narrator.
     */
    static boolean number(GuiGraphics g, Font font, List<String> longestFirst, Rect box, Type type, Align align, int color) {
        for (String value : longestFirst) {
            if (type.in(font, value, box.width()) > 0) {
                text(g, font, value, box, type, align, color);
                return true;
            }
        }
        return false;
    }

    /** The number with its unit, such as "500 coins", "1 coin" or "250 XP". Any other text stays as it is. */
    static String units(ShopArt.Icon icon, String value) {
        if (!BARE_NUMBER.matcher(value).matches()) {
            return value;
        }
        return switch (icon) {
            case COIN -> value + (ONE.matcher(value).matches() ? " coin" : " coins");
            case XP -> value + " XP";
            default -> value;
        };
    }

    /** The number with its unit when that fits, else as it is. The room is for the text alone, without the icon. */
    static String units(Font font, ShopArt.Icon icon, String value, int room) {
        String full = units(icon, value);
        return font.width(full) <= room ? full : value;
    }

    /** Coins: the number of {@link #number} with a coin before it, as one thing, and with its unit when that fits at any size of the type. */
    static boolean amount(GuiGraphics g, Font font, List<String> longestFirst, Rect box, Type type, Align align, int color) {
        List<String> values = Stream.concat(longestFirst.stream().map(value -> units(ShopArt.Icon.COIN, value)), longestFirst.stream()).distinct().toList();
        return amountExact(g, font, values, box, type, align, color);
    }

    /** {@link #amount} with only the given wordings, such as "4 gems" and "4" for another currency. */
    static boolean amountExact(GuiGraphics g, Font font, List<String> longestFirst, Rect box, Type type, Align align, int color) {
        ShopArt.Icon coin = ShopArt.Icon.COIN;
        for (String value : longestFirst) {
            for (float scale : type.scales) {
                int size = Math.max(1, (int) scale);
                int picture = (coin.width() + SMALL) * size;
                int width = picture + Math.round(font.width(value) * scale);
                if (width <= box.width()) {
                    int left = box.x() + (align == Align.LEFT ? 0 : (box.width() - width) / (align == Align.CENTER ? 2 : 1));
                    ShopArt.icon(g, coin, left, box.y() + (box.height() - coin.height() * size) / 2, size, color);
                    ShopArt.text(g, font, value, left + picture, box.y() + (int) ((box.height() - CAPITAL * scale) / 2), scale, color);
                    return true;
                }
            }
        }
        return false;
    }

    /** The width in GUI pixels of {@link #small}, without its shadow. */
    static int smallWidth(String text) {
        return BadgeFont.width(text);
    }

    /**
     * The wide small letters, one GUI pixel per pixel and 5 high, with their shadow. The colors are ARGB; more than one
     * makes a gradient over the text, with one color per letter.
     */
    static void small(GuiGraphics g, String text, int x, int y, int... colors) {
        String capitals = text.toUpperCase(Locale.ROOT);
        int width = smallWidth(capitals);
        g.drawManaged(() -> {
            int left = 0;
            for (int codePoint : capitals.codePoints().toArray()) {
                String letter = Character.toString(codePoint);
                smallLetter(g, letter, x + left, y, gradient(colors, (float) left / Math.max(1, width)));
                left += BadgeFont.width(letter) + BadgeFont.SPACING;
            }
        });
    }

    private static int gradient(int[] stops, float place) {
        int last = stops.length - 1;
        if (last == 0) {
            return stops[0];
        }
        int stop = Math.min((int) (place * last), last - 1);
        return FastColor.ARGB32.lerp(place * last - stop, stops[stop], stops[stop + 1]);
    }

    // The shadow leaves out the pixels of the letter itself, so a faded text does not add up where they meet.
    private static void smallLetter(GuiGraphics g, String letter, int x, int y, int color) {
        int shadow = color & 0xFF000000 | (color & 0xFCFCFC) >> 2;
        BitSet[] rows = BadgeFont.rows(letter, 0);
        for (int row = 0; row <= rows.length; row++) {
            BitSet ink = row < rows.length ? rows[row] : new BitSet();
            fillRow(g, ink, x, y + row, color);
            if (row > 0) {
                BitSet shade = new BitSet();
                rows[row - 1].stream().forEach(pixel -> shade.set(pixel + 1));
                shade.andNot(ink);
                fillRow(g, shade, x, y + row, shadow);
            }
        }
    }

    private static void fillRow(GuiGraphics g, BitSet row, int x, int y, int color) {
        int end;
        for (int start = row.nextSetBit(0); start >= 0; start = row.nextSetBit(end)) {
            end = row.nextClearBit(start);
            g.fill(x + start, y, x + end, y + 1, color);
        }
    }

    /** The text, cut with dots when it is too wide; nothing when not even the dots fit. */
    static String fit(Font font, String value, int room) {
        if (font.width(value) <= room) {
            return value;
        }
        int head = room - font.width(DOTS);
        return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + DOTS;
    }

    /** The first wording that fits, else nothing, so a number is never cut. */
    static String fitting(Font font, List<String> longestFirst, int room) {
        return ShopArt.fitting(font, longestFirst, room);
    }

    /** The text over at most so many lines; what is left goes on the last line, cut with dots. */
    static List<String> wrap(Font font, String value, int room, int most) {
        List<String> all = font.getSplitter().splitLines(value, Math.max(1, room), Style.EMPTY).stream().map(FormattedText::getString).toList();
        if (all.size() <= most) {
            return all;
        }
        if (most < 1) {
            return List.of();
        }
        List<String> shown = new ArrayList<>(all.subList(0, most - 1));
        shown.add(fit(font, String.join(" ", all.subList(most - 1, all.size())), room));
        return shown;
    }

    /** The strip of {@link PageFrame#pager}: two arrows and what stands between them, which is empty when the count is not known. */
    static void pager(GuiGraphics g, Font font, Rect strip, String label, boolean hasPrevious, boolean hasNext, boolean overPrevious, boolean overNext) {
        Rect previous = PageFrame.previous(strip);
        Rect next = PageFrame.next(strip);
        button(g, font, previous, ShopArt.Icon.LEFT, List.of(""), hasPrevious ? ShopArt.Look.QUIET : ShopArt.Look.OFF, hasPrevious && overPrevious);
        button(g, font, next, ShopArt.Icon.RIGHT, List.of(""), hasNext ? ShopArt.Look.QUIET : ShopArt.Look.OFF, hasNext && overNext);
        text(g, font, label, new Rect(previous.right(), strip.y(), next.x() - previous.right(), strip.height()), Type.BODY, Align.CENTER, UiPalette.TEXT);
    }

    /** Green with the knob at the right is on, grey with the knob at the left is off. */
    static void toggle(GuiGraphics g, Rect box, boolean on, boolean active, boolean hovered) {
        boolean lit = on && active;
        ShopArt.panel(g, box, lit ? UiPalette.DONE_FILL : UiPalette.BACKDROP, hovered && active ? UiPalette.CYAN : lit ? UiPalette.GREEN : UiPalette.BORDER);
        int knob = box.height() - 4;
        ShopArt.panel(g, new Rect(on ? box.right() - 2 - knob : box.x() + 2, box.y() + 2, knob, knob),
                !active ? UiPalette.DISABLED : on ? UiPalette.GREEN : UiPalette.MUTED, 0);
    }
}
