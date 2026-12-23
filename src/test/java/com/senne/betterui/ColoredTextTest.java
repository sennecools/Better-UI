package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ColoredTextTest {

    @Test
    void gradientRunsLinearlyFromTheFirstToTheLastColour() {
        assertEquals(List.of("a#000000", "b#323232", "c#646464"), spans("<gradient:#000000:#646464>abc</gradient>"));
        assertEquals(List.of("a#FF0000", "b#800080", "c#0000FF"), spans("<gradient:#FF0000:#0000FF>abc</gradient>"));
        assertEquals(List.of("a#102030", "b#203040", "c#304050", "d#405060"),
                spans("<gradient:#102030:#405060>abcd</gradient>"));
    }

    @Test
    void everySegmentOfALongerGradientIsInterpolated() {
        assertEquals(List.of("a#000000", "b#323232", "c#646464", "d#323232", "e#000000"),
                spans("<gradient:#000000:#646464:#000000>abcde</gradient>"));
    }

    @Test
    void shortGradientsStartOnTheFirstColour() {
        assertEquals(List.of(), spans("<gradient:#FF0000:#0000FF></gradient>"));
        assertEquals(List.of("a#FF0000"), spans("<gradient:#FF0000:#0000FF>a</gradient>"));
        assertEquals(List.of("a#FF0000", "b#0000FF"), spans("<gradient:#FF0000:#0000FF>ab</gradient>"));
    }

    @Test
    void spacesAndEmojiEachTakeOneStep() {
        assertEquals(List.of("a#000000", " #323232", "b#646464"), spans("<gradient:#000000:#646464>a b</gradient>"));
        assertEquals(List.of("a#000000", "😀#323232", "b#646464"), spans("<gradient:#000000:#646464>a😀b</gradient>"));
    }

    @Test
    void textAroundGradientsKeepsItsOwnColour() {
        assertEquals(List.of("[gray", "a#FF0000", "b#0000FF", "]gray"),
                spans("&7[<gradient:#FF0000:#0000FF>ab</gradient>&7]"));
        assertEquals(List.of("a#FF0000", "b#0000FF", "-", "c#00FF00", "d#FF0000"),
                spans("<gradient:#FF0000:#0000FF>ab</gradient>&r-<gradient:#00FF00:#FF0000>cd</gradient>"));
    }

    @Test
    void colourCodesInsideAGradientAreHiddenAndTakeNoStep() {
        List<String> expected = List.of("a#000000", "b#323232", "c#646464");

        assertEquals(expected, spans("<gradient:#000000:#646464>a&cb&#00FF00c</gradient>"));
        assertEquals(expected, spans("<gradient:#000000:#646464>&la<#00FF00>b§x§1§2§3§4§5§6c</gradient>"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<gradient:#ff5f6d:#ffc371>[Owner]</gradient> Alex",
        "<GRADIENT:#FF5F6D:#FFC371>[Owner]</GRADIENT> Alex",
        "&l<gradient:#FF5F6D:#FFC371>[Owner]</gradient> Alex",
        "<gradient:#FF5F6D:#FFC371>&l[Owner]</gradient> Alex",
        "<gradient:#FF5F6D:#FFC371>[Ow</gradient><gradient:#FFC371:#4FACFE>ner]</gradient> Alex"
    })
    void wellFormedTagsAreNeverVisible(String raw) {
        assertEquals("[Owner] Alex", ColoredText.parse(raw).getString());
    }

    @Test
    void incompleteTagsStayTextLikeInTheTabList() {
        assertEquals(List.of("<gradient:#FF0000>ab</gradient>"), spans("<gradient:#FF0000>ab</gradient>"));
        assertEquals(List.of("<gradient:#FF0000:#0000FF>ab"), spans("<gradient:#FF0000:#0000FF>ab"));
    }

    @Test
    void cutGradientsKeepTheirColours() {
        StringSplitter splitter = new StringSplitter((codePoint, style) -> 6);
        FormattedText cut = WardrobePreview.fit(splitter,
                ColoredText.parse("<gradient:#000000:#646464>abcde</gradient>fghij"), 36);

        assertEquals(List.of("a#000000", "b#191919", "c#323232", "..."), spans(cut));
    }

    private static List<String> spans(String raw) {
        return spans(ColoredText.parse(raw));
    }

    private static List<String> spans(FormattedText text) {
        List<String> spans = new ArrayList<>();
        text.visit((style, part) -> {
            spans.add(part + (style.getColor() == null ? "" : style.getColor().serialize()));
            return Optional.empty();
        }, Style.EMPTY);
        return spans;
    }
}
