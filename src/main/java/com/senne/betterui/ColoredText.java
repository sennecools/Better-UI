package com.senne.betterui;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/** Parses the colour codes and gradients Better-TabList accepts in rank prefixes. */
final class ColoredText {
    private static final String HEX = "#[0-9a-f]{6}";
    private static final Pattern TOKEN = Pattern.compile(
            "<gradient:(?<stops>" + HEX + "(?::" + HEX + ")+)>(?<inner>.*?)</gradient>"
                    + "|<(?<from>" + HEX + ")>(?<between>(?:(?!<" + HEX + ">).)*?)</(?<to>" + HEX + ")>"
                    + "|<(?<tag>" + HEX + ")>"
                    + "|[&§](?<hex>" + HEX + ")"
                    + "|[&§]x(?<digits>(?:[&§][0-9a-f]){6})"
                    + "|[&§](?<code>[0-9a-fk-or])",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private ColoredText() {
    }

    static Component parse(String raw) {
        MutableComponent out = Component.empty();
        append(out, raw, Style.EMPTY);
        return out;
    }

    private static Style append(MutableComponent out, String raw, Style start) {
        Style style = start;
        Matcher token = TOKEN.matcher(raw);
        int end = 0;
        while (token.find()) {
            literal(out, raw.substring(end, token.start()), style);
            end = token.end();
            if (token.group("stops") != null) {
                style = gradient(out, token.group("inner"), style, token.group("stops").split(":"));
            } else if (token.group("from") != null) {
                style = gradient(out, token.group("between"), style, token.group("from"), token.group("to"));
            } else if (token.group("tag") != null) {
                style = style.withColor(rgb(token.group("tag")));
            } else if (token.group("hex") != null) {
                style = style.withColor(rgb(token.group("hex")));
            } else if (token.group("digits") != null) {
                style = style.withColor(rgb("#" + token.group("digits").replaceAll("[&§]", "")));
            } else {
                style = style.applyLegacyFormat(ChatFormatting.getByCode(token.group("code").charAt(0)));
            }
        }
        literal(out, raw.substring(end), style);
        return style;
    }

    private static Style gradient(MutableComponent out, String inner, Style start, String... hexes) {
        int[] stops = Arrays.stream(hexes).mapToInt(ColoredText::rgb).toArray();
        MutableComponent text = Component.empty();
        Style end = append(text, inner, start);
        int last = (int) text.getString().codePoints().count() - 1;
        if (last < 0) {
            return end;
        }
        int[] index = {0};
        text.visit((style, part) -> {
            part.codePoints().forEach(point ->
                    literal(out, Character.toString(point), style.withColor(blend(stops, index[0]++, last))));
            return Optional.empty();
        }, Style.EMPTY);
        return end.withColor(stops[last == 0 ? 0 : stops.length - 1]);
    }

    /** The text with a color for every character, blended through the stops. */
    static MutableComponent gradient(String text, int... stops) {
        MutableComponent out = Component.empty();
        int last = (int) text.codePoints().count() - 1;
        int[] index = {0};
        text.codePoints().forEach(point ->
                literal(out, Character.toString(point), Style.EMPTY.withColor(blend(stops, index[0]++, last))));
        return out;
    }

    static int blend(int[] stops, int index, int last) {
        double position = last == 0 ? 0 : (double) index / last * (stops.length - 1);
        int segment = Math.min((int) position, stops.length - 2);
        int color = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int from = stops[segment] >> shift & 0xFF;
            int to = stops[segment + 1] >> shift & 0xFF;
            color |= (int) Math.round(from + (to - from) * (position - segment)) << shift;
        }
        return color;
    }

    private static int rgb(String hex) {
        return Integer.parseInt(hex.substring(1), 16);
    }

    private static void literal(MutableComponent out, String text, Style style) {
        if (!text.isEmpty()) {
            out.append(Component.literal(text).withStyle(style));
        }
    }
}
