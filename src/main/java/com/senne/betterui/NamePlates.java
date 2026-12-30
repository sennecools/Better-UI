package com.senne.betterui;

import java.util.Optional;
import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;

/** The name plate behind a chat name. Better-Leveling marks the sender name with it; vanilla clients see only the name. */
final class NamePlates {
    /** What a plate adds to the width of its name. */
    static final int EXTRA_WIDTH = 18;
    static final int TEXT_OFFSET = 9;
    private static final Pattern MARKER = Pattern.compile("betterleveling:plate:([0-9a-f]{6}):([0-9a-f]{6}):(.+)");
    private static final int WHITE = 0xFFFFFF;
    private static final float PLAIN_READABLE = 3;
    private static final float READABLE = 4;
    // Between the drop shadow of a name and the name itself, which the font draws 0.03 apart.
    private static final float SHADOW_DEPTH = 0.015F;

    record Plate(int fill, int border, String name) {
    }

    private NamePlates() {
    }

    /** The plate a message carries for its sender. */
    static Optional<Plate> find(Component message) {
        String insertion = message.getStyle().getInsertion();
        if (insertion != null) {
            Matcher marker = MARKER.matcher(insertion);
            if (marker.matches()) {
                return Optional.of(new Plate(Integer.parseInt(marker.group(1), 16), Integer.parseInt(marker.group(2), 16),
                        marker.group(3)));
            }
        }
        if (message.getContents() instanceof TranslatableContents translated) {
            for (Object argument : translated.getArgs()) {
                if (argument instanceof Component part) {
                    Optional<Plate> found = find(part);
                    if (found.isPresent()) {
                        return found;
                    }
                }
            }
        }
        return message.getSiblings().stream().map(NamePlates::find).flatMap(Optional::stream).findFirst();
    }

    /** The frame of a plate for a name of the given width; {@code y} is the top of the text, drawn at {@link #TEXT_OFFSET}. */
    static void frame(GuiGraphics g, Plate plate, int x, int y, int textWidth, int alpha) {
        frame(g, plate, x, y, textWidth, alpha, IntUnaryOperator.identity());
    }

    static void frame(GuiGraphics g, Plate plate, int x, int y, int textWidth, int alpha, IntUnaryOperator tone) {
        paint(g, PlateArt.of(plate), x, y, textWidth, alpha, tone);
    }

    /** The frame behind a name as {@link #readable} returns it: deep inside unless the name is plain. */
    static void frame(GuiGraphics g, Plate plate, int x, int y, int textWidth, int alpha, FormattedCharSequence name) {
        frame(g, plate, x, y, textWidth, alpha, IntUnaryOperator.identity(), name);
    }

    static void frame(GuiGraphics g, Plate plate, int x, int y, int textWidth, int alpha, IntUnaryOperator tone,
            FormattedCharSequence name) {
        paint(g, art(plate, name), x, y, textWidth, alpha, tone);
    }

    private static void paint(GuiGraphics g, PlateArt art, int x, int y, int textWidth, int alpha, IntUnaryOperator tone) {
        double seconds = ChatConfig.chatAnimations() ? Util.getMillis() / 1000.0 : 0;
        g.drawManaged(() -> art.paint(textWidth + EXTRA_WIDTH, seconds, (from, to, row, rgb) -> g.fill(
                x + from, y - 1 + row, x + to, y + row, MenuPainter.alpha(tone.applyAsInt(rgb), alpha))));
    }

    /** A name on a plate with its shadow behind it; pass it as {@link #readable} returns it. */
    static void drawName(GuiGraphics g, Font font, FormattedCharSequence name, Plate plate, int x, int y, int alpha) {
        drawName(g, font, name, plate, x, y, alpha, IntUnaryOperator.identity());
    }

    static void drawName(GuiGraphics g, Font font, FormattedCharSequence name, Plate plate, int x, int y, int alpha,
            IntUnaryOperator tone) {
        drawName(g, font, name, plate, x, y, alpha, tone,
                (text, textX) -> g.drawString(font, text, textX, y, MenuPainter.alpha(WHITE, alpha)));
    }

    /** For the chat, whose drawer draws at {@code y} with the font's drop shadow, which keeps the letters in front. */
    static void drawName(GuiGraphics g, Font font, FormattedCharSequence name, Plate plate, int x, int y, int alpha,
            ChatLine.TextDrawer drawer) {
        drawName(g, font, name, plate, x, y, alpha, IntUnaryOperator.identity(), drawer);
    }

    private static void drawName(GuiGraphics g, Font font, FormattedCharSequence name, Plate plate, int x, int y, int alpha,
            IntUnaryOperator tone, ChatLine.TextDrawer drawer) {
        // The font draws an almost transparent color fully opaque.
        if (alpha < 4) {
            return;
        }
        int dark = tone.applyAsInt(PlateArt.of(plate).dark());
        FormattedCharSequence flat = sink -> name.accept(
                (index, style, codePoint) -> sink.accept(index, style.withColor(dark), codePoint));
        g.pose().pushPose();
        g.pose().translate(0, 0, SHADOW_DEPTH);
        g.drawString(font, flat, x + 1, y + 1, MenuPainter.alpha(dark, alpha), false);
        g.pose().popPose();
        drawer.draw(name, x);
    }

    /** The plate a name stands on: bright for a plain one, the same shape with a deep inside for a coloured one. */
    static PlateArt art(Plate plate, FormattedCharSequence name) {
        PlateArt art = PlateArt.of(plate);
        return coloured(name, ink(art)) ? art.deep() : art;
    }

    /** A plain name in the plate's ink; a coloured one mixed with white until it can be read. */
    static FormattedCharSequence readable(FormattedCharSequence name, Plate plate) {
        PlateArt art = PlateArt.of(plate);
        int ink = ink(art);
        if (!coloured(name, ink)) {
            return recolor(name, color -> ink);
        }
        int body = art.deep().top();
        return recolor(name, color -> soften(color, body));
    }

    // White, or black on a plate too light for it.
    private static int ink(PlateArt art) {
        return contrast(WHITE, art.body()) >= PLAIN_READABLE ? WHITE : 0;
    }

    // The ink counts as plain too, so a name that was made readable is still told apart.
    private static boolean coloured(FormattedCharSequence name, int ink) {
        return !name.accept((index, style, codePoint) -> color(style) == WHITE || color(style) == ink);
    }

    private static int color(Style style) {
        return style.getColor() == null ? WHITE : style.getColor().getValue();
    }

    private static FormattedCharSequence recolor(FormattedCharSequence name, IntUnaryOperator colors) {
        return sink -> name.accept((index, style, codePoint) -> {
            int color = color(style);
            int changed = colors.applyAsInt(color);
            return sink.accept(index, changed == color ? style : style.withColor(changed), codePoint);
        });
    }

    private static int soften(int color, int body) {
        for (int step = 0; step < 20; step++) {
            int mixed = PlateArt.mix(color, WHITE, step / 20.0);
            if (contrast(mixed, body) >= READABLE) {
                return mixed;
            }
        }
        return WHITE;
    }

    private static float contrast(int first, int second) {
        float a = BadgeRenderer.Look.luminance(first) + 0.05F;
        float b = BadgeRenderer.Look.luminance(second) + 0.05F;
        return Math.max(a, b) / Math.min(a, b);
    }
}
