package com.senne.betterui;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class WelcomeTest {
    private static final String DISCORD = "https://discord.gg/example";
    private static final String WEBSITE = "https://example.org";
    private static final String PATREON = "https://patreon.com/example";
    private static final Welcome WELCOME = new Welcome("Sen's Network", WEBSITE, PATREON, "");
    private static final StringSplitter SPLITTER = new StringSplitter((codePoint, style) -> 6);

    @BeforeAll
    static void readTheFontFromTheClasspath() {
        WelcomeBanner.fontSheet = () -> Objects.requireNonNull(
                Minecraft.class.getResourceAsStream("/assets/minecraft/textures/font/ascii.png"));
    }

    @Test
    void thePlainMessageHasALineForEveryLink() {
        Component message = WELCOME.message();

        assertEquals("Sen's Network\nVisit our website (click)\nSupport us on Patreon (click)", message.getString());
        assertEquals(List.of(WEBSITE, PATREON), links(message));
        assertEquals(List.of(), RankBadges.find(message, 0, message.getString().length()));
    }

    @Test
    void discordComesLastAndOnlyWhenItIsSet() {
        Component message = new Welcome("Sen's Network", "", PATREON, DISCORD).message();

        assertEquals("Sen's Network\nSupport us on Patreon (click)\nJoin our Discord (click)", message.getString());
        assertEquals(List.of(PATREON, DISCORD), links(message));
    }

    @Test
    void theNameRunsThroughTheGoldOfTheTabHeader() {
        List<Component> letters = WELCOME.message().getSiblings().getFirst().getSiblings();

        assertEquals(0xF59E0B, letters.getFirst().getStyle().getColor().getValue());
        assertEquals(0xFDE68A, letters.getLast().getStyle().getColor().getValue());
    }

    @Test
    void theNameHasRoomAboveAndTheLinksALineEachWithAnEmptyLineBelow() {
        List<FormattedCharSequence> lines = wrap(WelcomeBanner.remember(WELCOME), 320);

        assertEquals(7, lines.size());
        lines.forEach(line -> assertInstanceOf(WelcomeBanner.class, line));
        List<ChatReply.Box> boxes = WelcomeBanner.art(WELCOME, 320).boxes();
        assertEquals(9, boxes.stream().mapToInt(ChatReply.Box::top).min().orElseThrow());
        assertEquals(4, boxes.stream().mapToInt(ChatReply.Box::left).min().orElseThrow());
    }

    @Test
    void theWholeTextOfALinkLineOpensIt() {
        List<FormattedCharSequence> lines = wrap(WelcomeBanner.remember(WELCOME), 320);
        WelcomeBanner name = (WelcomeBanner) lines.get(1);
        WelcomeBanner website = (WelcomeBanner) lines.get(4);
        WelcomeBanner patreon = (WelcomeBanner) lines.get(5);
        int end = WelcomeBanner.INDENT + "Visit our website (click)".length() * 6;

        assertNull(name.styleAt(SPLITTER, WelcomeBanner.INDENT));
        assertNull(website.styleAt(SPLITTER, WelcomeBanner.INDENT - 1));
        assertEquals(WEBSITE, website.styleAt(SPLITTER, WelcomeBanner.INDENT).getClickEvent().getValue());
        assertEquals(WEBSITE, website.styleAt(SPLITTER, end - 1).getClickEvent().getValue());
        assertNull(website.styleAt(SPLITTER, end));
        assertEquals(PATREON, patreon.styleAt(SPLITTER, WelcomeBanner.INDENT).getClickEvent().getValue());
    }

    @Test
    void theNameKeepsItsSmallLetters() {
        Welcome small = new Welcome("sen", "", "", "");
        Welcome capitals = new Welcome("SEN", "", "", "");

        assertNotEquals(WelcomeBanner.art(small, 320).boxes(), WelcomeBanner.art(capitals, 320).boxes());
    }

    @Test
    void theNameShrinksToTheChatAndTooNarrowAChatGetsText() {
        Welcome named = new Welcome("Sen's Network", "", "", "");

        assertEquals(27, WelcomeBanner.art(named, 320).titleBottom());
        assertEquals(18, WelcomeBanner.art(named, 100).titleBottom());
        assertNull(WelcomeBanner.art(named, 80));
        assertNull(WelcomeBanner.art(WELCOME, 120));
        assertNull(WelcomeBanner.art(new Welcome("\u00dcber Craft", "", "", DISCORD), 320));
        assertEquals(List.of(), WelcomeBanner.lines(WELCOME.message(), 320, 9));
    }

    private static List<String> links(Component message) {
        return message.getSiblings().stream()
                .map(Component::getStyle)
                .flatMap(style -> Optional.ofNullable(style.getClickEvent()).stream())
                .map(click -> click.getValue())
                .toList();
    }

    private static List<FormattedCharSequence> wrap(Component message, int width) {
        return ChatLayout.wrap(message, width, 9, SPLITTER, true, text -> List.of(FormattedCharSequence.forward("", Style.EMPTY)));
    }
}
