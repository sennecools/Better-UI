package com.senne.betterui;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatTokensTest {
    private static final String AVATAR = "https://cdn.discordapp.com/avatars/80351110224678912/8342729096ea3675442027381ff50dfe.png";
    private static final String OTHER_AVATAR = "https://cdn.discordapp.com/avatars/41771983429993937/1269e74af4df7417b13759eae50c83dc.png";

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '>', textBlock = """
            ':w|'                 > 0  > w
            ':wave|'              > 0  > wave
            'hi :wa|'             > 3  > wa
            'hi :wa| there'       > 3  > wa
            'hi :wa|ve'           > 3  > wa
            '(:wa|'               > 1  > wa
            ':party::wa|'         > 7  > wa
            ':party: :wa|'        > 8  > wa
            ':wa| :party:'        > 0  > wa
            'https://a.example/ :D|' > 19 > D
            """)
    void findsTheEmoteBeingTyped(String marked, int start, String query) {
        int cursor = marked.indexOf('|');
        assertEquals(new ChatTokens.Token(start, cursor, query), ChatTokens.unfinished(marked.replace("|", ""), cursor));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "|",
        ":|",
        "|:wave",
        ":wave |",
        ":wave:|",
        ":wa|ve:",
        "wave|",
        "note:wa|",
        "12:30|",
        ":wa-ve|",
        "https://a.example/:wa|",
        "/msg Steve :wa|",
        "  /msg Steve :wa|"
    })
    void suggestsNothingElsewhere(String marked) {
        assertNull(ChatTokens.unfinished(marked.replace("|", ""), marked.indexOf('|')));
    }

    @Test
    void findsTheSenderAndEmoteOfARankedMessage() {
        String text = "[Owner] senne1009: hey :pepe:";
        assertEquals(new ChatTokens.Sender("senne1009", 8, false), ChatTokens.sender(text));
        assertEquals(List.of(new ChatTokens.Token(23, 29, "pepe")), ChatTokens.emotes(text));
        assertEquals(":pepe:", text.substring(23, 29));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            <senne1009> hey                                      | 1
            <senne1009>                                          | 1
            <[Owner] senne1009> hey                              | 9
            <[Owner]senne1009> hey                               | 8
            <[✧1] [0] senne1009> hey                             | 10
            <✧1 [Owner] senne1009> [Discord] Ally: hey           | 12
            [Owner] senne1009: [Discord] Ally: hey               | 8
            [Owner]senne1009: hey                                | 7
            [Owner] senne1009:                                   | 8
            [ATM10] senne1009: hey                               | 8
            [ATM10] [Owner] senne1009: hey                       | 16
            [ATM10] ★100 [Owner] senne1009: hey                  | 21
            [ATM10] 100 [Owner] senne1009: hey                   | 20
            [All The Mons] senne1009: hey                        | 15
            [All The Mons] [Owner] senne1009: hey                | 23
            [All The Mons] ✧1 [Admin] senne1009: hey             | 26
            [All The Mods 10] ✧1 senne1009: hey                  | 21
            [12:34] [ATM10] [Owner] senne1009: hey               | 24
            [12:34:56] <senne1009> hey                           | 12
            [1:23 PM] <[Owner] senne1009> hey                    | 19
            """)
    void findsMinecraftSenders(String text, int start) {
        assertEquals(new ChatTokens.Sender("senne1009", start, false), ChatTokens.sender(text));
    }

    @Test
    void countsUtf16UnitsBeforeTheName() {
        String text = "[ATM10] 🌟5 [👑] senne1009: hey";
        ChatTokens.Sender sender = ChatTokens.sender(text);
        assertEquals(new ChatTokens.Sender("senne1009", 17, false), sender);
        assertEquals("senne1009", text.substring(sender.start(), sender.start() + sender.name().length()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            [Discord] SenNerd: hey                                                 | SenNerd         | 10
            [Discord] SenNerd:                                                     | SenNerd         | 10
            [Discord] 👨‍🦼: hey                                                       | 👨‍🦼               | 10
            [Discord] Jean Pierre 🎉: look: here                                    | Jean Pierre 🎉   | 10
            [Discord] [Mod] Ally: hey                                              | [Mod] Ally      | 10
            [Discord] a:b: hey                                                     | a:b             | 10
            [Discord] SenNerd (he/him): hey                                        | SenNerd (he/him)| 10
            [Discord] SenNerd (replying to [All of Create] [Owner] senne1009): hey | SenNerd         | 10
            [12:34] [Discord] SenNerd: hey                                         | SenNerd         | 18
            """)
    void findsDiscordSenders(String text, String name, int start) {
        assertEquals(new ChatTokens.Sender(name, start, true), ChatTokens.sender(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "  ┌─ Reply: [Owner] senne1009: is this fixed?",
        "┌─ [Owner] senne1009: is this fixed?",
        "Reply: [Owner] senne1009: is this fixed?",
        "↳ [Owner] senne1009: is this fixed?",
        "↳ Reply: [Discord] Ally: is this fixed?",
        "  ┌─ ↳ Reply: is this fixed?",
        "[12:34] Reply: is this fixed?",
        "[12:34]   ┌─ Reply: is this fixed?",
        "  ┌─ Reply: "
    })
    void skipsTheQuotedReplyAboveADiscordMessage(String reply) {
        String text = reply + "\n[Discord] SenNerd: yes";
        assertEquals(new ChatTokens.Sender("SenNerd", text.indexOf("SenNerd"), true), ChatTokens.sender(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "hey",
        "senne1009 joined the game",
        "* senne1009 waves: hey",
        "Reminder: vote today",
        "JourneyMap: press J",
        "[12:34] JourneyMap: press J",
        " - For issues, visit: https://example.com",
        "[BANK] Weekly interest: 5 coins",
        "[Waypoint] X: 10 Y: 64",
        "[senne1009: Set own game mode to Creative Mode]",
        "[senne1009 -> me] hey",
        "[ATM10] senne1009 has made the advancement [Stone Age]",
        "[ATM10] starts at 12:30",
        "[ATM10] far_too_long_for_a_name: hey",
        "[Discord] SenNerd joined",
        "  ┌─ Reply: [Owner] senne1009: is this fixed?",
        "Reply: [Discord] SenNerd: hey",
        "↳ [Discord] SenNerd: hey",
        "Replying: hey\n[Discord] SenNerd: hey",
        "Reply: hey\nyou\n[Discord] SenNerd: hey",
        "<--- Page 1 --->",
        "<senne1009>hey",
        "hello\n[Owner] senne1009: hey"
    })
    void ignoresLinesWithoutASender(String text) {
        assertNull(ChatTokens.sender(text));
    }

    @Test
    void findsEveryEmoteInOrder() {
        String text = "👋 :pepe: (:Pog_2:), :pepe::kek:!";
        assertEquals(List.of("pepe", "Pog_2", "pepe", "kek"), names(text));
        assertEquals(List.of(":pepe:", ":Pog_2:", ":pepe:", ":kek:"), slices(text));
    }

    @Test
    void coversTheWholeRawDiscordEmote() {
        String text = "hey<:pepe:123456789012345678>you <a:party:42>";
        assertEquals(List.of("pepe", "party"), names(text));
        assertEquals(List.of("<:pepe:123456789012345678>", "<a:party:42>"), slices(text));
        assertEquals(List.of(":pepe:"), slices("<:pepe:>"));
    }

    @Test
    void findsAnEmoteAfterATimeOrLink() {
        assertEquals(List.of("pepe"), names("10:30:45 :pepe:"));
        assertEquals(List.of("pepe"), names("https://example.com/:kek:/a :pepe:"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "hey",
        "10:30:45",
        "[10:30:45] hey",
        "minecraft:stone:1",
        "std::vec::Vec",
        ":a:",
        "::",
        ": pepe :",
        ":pe pe:",
        ":pe-pe:",
        ":pepe",
        ":pepe:s",
        "hey:pepe:",
        ":abcdefghijklmnopqrstuvwxyz1234567:",
        "http://example.com:8080:pepe:"
    })
    void ignoresColonsThatAreNoEmote(String text) {
        assertEquals(List.of(), ChatTokens.emotes(text));
    }

    @Test
    void readsTheAvatarFromTheSenderLink() {
        assertEquals(AVATAR, avatar(discord(named(click(AVATAR)), "hey")));
    }

    @Test
    void readsTheAvatarFromTheSenderTooltip() {
        assertEquals(AVATAR, avatar(discord(named(hover("SenNerd\n" + AVATAR)), "hey")));
    }

    @Test
    void readsTheAvatarFromTheDiscordTag() {
        Component line = Component.empty().append(Component.literal("[Discord] ").withStyle(style -> style.withClickEvent(click(AVATAR))))
                .append("SenNerd: hey");
        assertEquals(AVATAR, avatar(line));
    }

    @Test
    void prefersTheSenderOverTheTag() {
        Component line = Component.empty().append(Component.literal("[Discord] ").withStyle(style -> style.withClickEvent(click(OTHER_AVATAR))))
                .append(named(click(AVATAR))).append(": hey");
        assertEquals(AVATAR, avatar(line));
    }

    @Test
    void ignoresUntrustedAvatarLinks() {
        assertNull(avatar(discord(named(click("https://evil.example/avatars/1/a.png")), "hey")));
        assertNull(avatar(discord(named(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, AVATAR)), "hey")));
        assertNull(avatar(discord(Component.literal("SenNerd"), "hey")));
    }

    @Test
    void ignoresAvatarsPostedInTheMessageOrTheQuotedReply() {
        MutableComponent message = Component.literal(AVATAR).withStyle(style -> style.withClickEvent(click(AVATAR)));
        assertNull(avatar(discord(Component.literal("SenNerd"), "").append(message)));
        Component reply = Component.literal("  ┌─ Reply: look\n").withStyle(style -> style.withHoverEvent(hover(AVATAR)));
        assertNull(avatar(Component.empty().append(reply).append(discord(Component.literal("SenNerd"), "hey"))));
    }

    private static List<String> names(String text) {
        return ChatTokens.emotes(text).stream().map(ChatTokens.Token::name).toList();
    }

    private static List<String> slices(String text) {
        return ChatTokens.emotes(text).stream().map(token -> text.substring(token.start(), token.end())).toList();
    }

    private static String avatar(Component line) {
        return ChatHeads.discordAvatar(line, ChatTokens.sender(line.getString()));
    }

    private static MutableComponent discord(Component name, String message) {
        return Component.empty().append("[Discord] ").append(name).append(": ").append(message);
    }

    private static Component named(ClickEvent click) {
        return Component.literal("SenNerd").withStyle(style -> style.withClickEvent(click));
    }

    private static Component named(HoverEvent hover) {
        return Component.literal("SenNerd").withStyle(style -> style.withHoverEvent(hover));
    }

    private static ClickEvent click(String url) {
        return new ClickEvent(ClickEvent.Action.OPEN_URL, url);
    }

    private static HoverEvent hover(String text) {
        return new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(text));
    }
}
