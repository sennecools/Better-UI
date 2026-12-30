package com.senne.betterui;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

class WelcomeTest {
    private static final String DISCORD = "https://discord.gg/example";
    private static final String WEBSITE = "https://example.org";
    private static final Welcome WELCOME = new Welcome("Sen's Network", DISCORD, WEBSITE);
    private static final StringSplitter SPLITTER = new StringSplitter((codePoint, style) -> 6);

    @Test
    void thePlainMessageNamesTheNetworkAndLinksBoth() {
        Component message = WELCOME.message();

        assertEquals("Sen's Network\n[Discord\u200c]  [Website\u200c]   click one", message.getString());
        assertEquals(List.of(DISCORD, WEBSITE), links(message));
    }

    @Test
    void theNameRunsThroughTheGoldOfTheTabHeader() {
        List<Component> letters = WELCOME.message().getSiblings().getFirst().getSiblings();

        assertEquals(0xF59E0B, letters.getFirst().getStyle().getColor().getValue());
        assertEquals(0xFDE68A, letters.getLast().getStyle().getColor().getValue());
    }

    @Test
    void anOlderClientDoesNotTurnTheDiscordLinkIntoItsLogo() {
        Component message = WELCOME.message();

        assertEquals(1, RankBadges.find(Component.literal("[Discord]"), 0, 9).size());
        assertEquals(List.of(), RankBadges.find(message, 0, message.getString().length()));
    }

    @Test
    void aMissingLinkIsLeftOut() {
        Component message = new Welcome("Sen's Network", "", WEBSITE).message();

        assertEquals("Sen's Network\n[Website\u200c]", message.getString());
        assertEquals(List.of(WEBSITE), links(message));
    }

    @Test
    void thePictureTakesFourLinesWithButtonsThatOpenTheLinks() {
        List<FormattedCharSequence> lines = wrap(WelcomeBanner.remember(WELCOME), 320);

        assertEquals(4, lines.size());
        WelcomeBanner name = assertInstanceOf(WelcomeBanner.class, lines.getFirst());
        WelcomeBanner buttons = assertInstanceOf(WelcomeBanner.class, lines.getLast());
        WelcomeBanner.Art art = WelcomeBanner.art(WELCOME, 320);
        WelcomeBanner.Button discord = art.buttons().getFirst();
        WelcomeBanner.Button website = art.buttons().getLast();
        assertNull(name.styleAt(SPLITTER, discord.left()));
        assertEquals(DISCORD, buttons.styleAt(SPLITTER, discord.right() - 1).getClickEvent().getValue());
        assertNull(buttons.styleAt(SPLITTER, discord.right()));
        assertEquals(WEBSITE, buttons.styleAt(SPLITTER, website.left()).getClickEvent().getValue());
    }

    @Test
    void theLinesTogetherDrawTheWholePicture() {
        List<WelcomeBanner> lines = WelcomeBanner.lines(WelcomeBanner.remember(WELCOME), 320, 9);

        assertEquals(area(WelcomeBanner.art(WELCOME, 320).boxes()), lines.stream().mapToInt(line -> area(line.slice())).sum());
    }

    @Test
    void theNameShrinksToTheChatAndTooNarrowAChatGetsText() {
        Welcome named = new Welcome("Sen's Network", "", "");
        assertEquals(21, height(named, 320));
        assertEquals(7, height(named, 90));
        assertNull(WelcomeBanner.art(WELCOME, 100));
        assertNull(WelcomeBanner.art(new Welcome("\u00dcber Craft", DISCORD, ""), 320));
        assertEquals(List.of(), WelcomeBanner.lines(WELCOME.message(), 320, 9));
    }

    private static int height(Welcome welcome, int width) {
        return WelcomeBanner.art(welcome, width).height();
    }

    private static int area(List<ChatReply.Box> boxes) {
        return boxes.stream().mapToInt(box -> (box.right() - box.left()) * (box.bottom() - box.top())).sum();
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
