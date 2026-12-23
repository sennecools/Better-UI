package com.senne.betterui;

import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

/** Cuts styled wardrobe text to the room it has, keeping its colours. */
final class WardrobePreview {
    private static final String ELLIPSIS = "...";

    private WardrobePreview() {
    }

    static FormattedText fit(StringSplitter splitter, Component line, int room) {
        if (splitter.stringWidth(line) <= room) {
            return line;
        }
        int head = Math.max(0, room - (int) Math.ceil(splitter.stringWidth(ELLIPSIS)));
        return FormattedText.composite(splitter.headByWidth(line, head, Style.EMPTY), FormattedText.of(ELLIPSIS));
    }
}
