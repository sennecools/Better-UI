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
    private static final float READABLE = 3;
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
        PlateArt art = PlateArt.of(plate);
        double seconds = ChatConfig.chatAnimations() ? Util.getMillis() / 1000.0 : 0;
        g.drawManaged(() -> art.paint(textWidth + EXTRA_WIDTH, seconds, (from, to, row, rgb) -> g.fill(
                x + from, y - 1 + row, x + to, y + row, MenuPainter.alpha(tone.applyAsInt(rgb), alpha))));
    }

    /** The shadow of a name on a plate; draw it first, then the name at {@code x} and {@code y}. */
    static void shadow(GuiGraphics g, Font font, FormattedCharSequence name, Plate plate, int x, int y, int alpha) {
        shadow(g, font, name, plate, x, y, alpha, IntUnaryOperator.identity());
    }

    static void shadow(GuiGraphics g, Font font, FormattedCharSequence name, Plate plate, int x, int y, int alpha,
            IntUnaryOperator tone) {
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
    }

    /** The name in its own colours, except where one would vanish on the plate. */
    static FormattedCharSequence readable(FormattedCharSequence name, Plate plate) {
        int body = PlateArt.of(plate).body();
        return sink -> name.accept((index, style, codePoint) -> sink.accept(index, readable(style, body), codePoint));
    }

    static Style readable(Style style, int fill) {
        int color = style.getColor() == null ? WHITE : style.getColor().getValue();
        if (contrast(color, fill) >= READABLE) {
            return style;
        }
        return style.withColor(contrast(WHITE, fill) >= contrast(0, fill) ? WHITE : 0);
    }

    private static float contrast(int first, int second) {
        float a = BadgeRenderer.Look.luminance(first) + 0.05F;
        float b = BadgeRenderer.Look.luminance(second) + 0.05F;
        return Math.max(a, b) / Math.min(a, b);
    }
}
