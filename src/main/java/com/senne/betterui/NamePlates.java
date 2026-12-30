package com.senne.betterui;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;

/** The name plate behind a chat name. Better-Leveling marks the sender name with it; vanilla clients see only the name. */
final class NamePlates {
    /** What a plate adds to the width of its name. */
    static final int EXTRA_WIDTH = 10;
    static final int TEXT_OFFSET = 5;
    private static final Pattern MARKER = Pattern.compile("betterleveling:plate:([0-9a-f]{6}):([0-9a-f]{6}):(.+)");
    private static final int WHITE = 0xFFFFFF;
    private static final float READABLE = 3;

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
        int right = x + textWidth + EXTRA_WIDTH;
        g.fill(x, y - 1, right, y + 9, MenuPainter.alpha(plate.border(), alpha));
        g.fill(x + 1, y, right - 1, y + 8, MenuPainter.alpha(plate.fill(), alpha));
        int dot = MenuPainter.alpha(WHITE, alpha);
        g.fill(x + 2, y + 2, x + 4, y + 4, dot);
        g.fill(right - 4, y + 2, right - 2, y + 4, dot);
    }

    /** The name in its own colours, except where one would vanish on the plate. */
    static FormattedCharSequence readable(FormattedCharSequence name, Plate plate) {
        return sink -> name.accept((index, style, codePoint) -> sink.accept(index, readable(style, plate.fill()), codePoint));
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
