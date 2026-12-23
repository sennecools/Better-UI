package com.senne.betterui;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandExceptionType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.senne.betterui.RankBadges.Badge;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShowcaseTest {
    private static final Set<String> RANKS_AND_TITLES = Set.of("OWNER", "ADMIN", "MOD", "INFERIUM", "PRUDENTIUM", "TERTIUM",
            "IMPERIUM", "SUPREMIUM", "INSANIUM", "MYTHIC", "CHAMPION");
    private static final int TAB_COLUMN_ROWS = 20;
    private static final int OPEN_CHAT_ROWS = 20;
    private static final List<PlayerInfo> ONLINE = List.of(new PlayerInfo(new GameProfile(new UUID(0, 1), "Online"), false));

    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
    private final List<Component> chat = new ArrayList<>();

    @BeforeAll
    static void prepareClient() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void register() {
        Showcase.register(dispatcher);
    }

    @AfterEach
    void turnOff() {
        Showcase.onLoggingOut(null);
    }

    @Test
    void theTabListIsLeftAloneUntilTheShowcaseIsOn() throws CommandSyntaxException {
        assertSame(ONLINE, Showcase.withPlayers(ONLINE));
        run("ui showcase tab on");
        assertEquals(17, Showcase.withPlayers(ONLINE).size());
        assertSame(ONLINE.getFirst(), Showcase.withPlayers(ONLINE).getFirst());
        run("ui showcase tab on");
        assertEquals(17, Showcase.withPlayers(ONLINE).size());
        run("ui showcase tab off");
        assertSame(ONLINE, Showcase.withPlayers(ONLINE));
        assertEquals(3, chat.size());
    }

    @Test
    void leavingTheServerTurnsTheShowcaseOff() throws CommandSyntaxException {
        run("ui showcase tab on");
        Showcase.onLoggingOut(null);
        assertSame(ONLINE, Showcase.withPlayers(ONLINE));
    }

    @Test
    void theTabListShowsEveryRankServerAndPlaytime() throws CommandSyntaxException {
        run("ui showcase tab on");
        List<PlayerInfo> players = Showcase.withPlayers(List.of());
        List<Component> lines = players.stream().map(PlayerInfo::getTabListDisplayName).toList();
        assertEquals(Stream.concat(RANKS_AND_TITLES.stream(), Stream.of("MONS", "ATM10")).collect(Collectors.toSet()),
                badges(lines));
        assertEquals(16, players.stream().map(player -> player.getProfile().getId()).distinct().count());
        assertTrue(Showcase.withPlayers(ONLINE).size() <= TAB_COLUMN_ROWS);
        for (PlayerInfo player : players) {
            String name = player.getProfile().getName();
            String line = player.getTabListDisplayName().getString();
            assertTrue(name.length() <= 16, name);
            assertTrue(line.matches(".*\\b" + name + "  \\d+h"), line);
        }
        assertTrue(players.stream().anyMatch(player -> player.getProfile().getName().length() == 16));
        for (String playtime : List.of("  0h", "  18h", "  412h", "  2048h")) {
            assertTrue(lines.stream().anyMatch(line -> line.getString().endsWith(playtime)), playtime);
        }
    }

    @Test
    void theTabListGoesFromOwnerToPlainWithTheServerOnEveryRow() throws CommandSyntaxException {
        run("ui showcase tab on");
        List<Component> lines = Showcase.withPlayers(List.of()).stream().map(PlayerInfo::getTabListDisplayName).toList();
        assertEquals(List.of(
                "[ATM10] [Owner] Steve  1536h",
                "[Mons] [Owner] Robin  1204h",
                "[Mons] [Admin] Alex  412h",
                "[ATM10] [Mod] Noor  238h",
                "[ATM10] [Insanium] LongestNameEver_  873h",
                "[Mons] ♛ Champion [Insanium] Efe  2048h",
                "[ATM10] Mythic [Supremium] Kai  389h",
                "[Mons] [Imperium] Makena  125h",
                "[ATM10] [Tertium] Milo  96h",
                "[Mons] [Tertium] Zuri  64h",
                "[ATM10] [Prudentium] Ari  7h",
                "[Mons] [Prudentium] Nia  18h",
                "[ATM10] [Inferium] Sunny  0h",
                "[ATM10] ♛ Mythic Wren  3h",
                "[ATM10] Olive  1h",
                "[Mons] Juno  0h"), lines.stream().map(Component::getString).toList());
        assertEquals(List.of("ATM10 OWNER", "MONS OWNER", "MONS ADMIN", "ATM10 MOD", "ATM10 INSANIUM", "MONS CHAMPION INSANIUM",
                "ATM10 MYTHIC SUPREMIUM", "MONS IMPERIUM", "ATM10 TERTIUM", "MONS TERTIUM", "ATM10 PRUDENTIUM", "MONS PRUDENTIUM",
                "ATM10 INFERIUM", "ATM10 MYTHIC", "ATM10", "MONS"),
                lines.stream().map(line -> RankBadges.find(line, 0, line.getString().length()).stream()
                        .map(Badge::label).collect(Collectors.joining(" "))).toList());
    }

    @Test
    void theTabListKeepsTheBrightEndOfAGradient() throws CommandSyntaxException {
        run("ui showcase tab on");
        Set<Integer> colors = Showcase.withPlayers(List.of()).stream()
                .flatMap(player -> player.getTabListDisplayName().toFlatList().stream())
                .map(part -> part.getStyle().getColor()).filter(Objects::nonNull).map(TextColor::getValue)
                .collect(Collectors.toSet());
        assertTrue(colors.containsAll(Set.of(0xC7F55A, 0xFFE06A, 0x9BE0B5)), colors.toString());
    }

    @Test
    void theChatShowsEveryKindOfMessage() throws CommandSyntaxException {
        assertEquals(14, run("ui showcase chat"));
        assertEquals(14, chat.size());
        assertEquals(Stream.concat(RANKS_AND_TITLES.stream(), Stream.of("ATM10", "MONS", "DISCORD")).collect(Collectors.toSet()),
                badges(chat));
        List<String> texts = chat.stream().map(Component::getString).toList();
        for (String text : texts) {
            String body = ChatReply.parse(text) == null ? text : text.substring(ChatReply.parse(text).bodyStart());
            assertNotNull(ChatTokens.sender(body), text);
            assertFalse(text.contains("<gradient:") || text.contains("&"), text);
        }
        assertTrue(texts.stream().mapToLong(text -> text.lines().count()).sum() <= OPEN_CHAT_ROWS);
        assertEquals("<♛ Champion [Insanium] Efe> Badge, title and gradient at once", texts.get(8));
        assertEquals("Efe", ChatTokens.sender(texts.get(8)).name());
        assertEquals(2, RankBadges.find(chat.get(7), 0, texts.get(7).length()).size(), texts.get(7));
        assertEquals(1, texts.stream().filter(text -> ChatReply.parse(text) != null).count());
        assertEquals(List.of("catjam 128", "pepeheart 12", "catjam 3", "tnt 1"),
                texts.stream().flatMap(text -> ChatReactions.parse(text).stream())
                        .map(reaction -> reaction.emote() + " " + reaction.count()).toList());
        assertSame(ONLINE, Showcase.withPlayers(ONLINE));
    }

    @Test
    void theChatShowsVanillaAndRelayedSenders() throws CommandSyntaxException {
        run("ui showcase chat");
        Component vanilla = chat.get(9);
        assertEquals("<Olive> No rank yet, just a plain message", vanilla.getString());
        assertEquals(new ChatTokens.Sender("Olive", 1, false), ChatTokens.sender(vanilla.getString()));
        assertEquals(Set.of(), badges(List.of(vanilla)));

        Component atm10 = chat.get(10);
        assertEquals("[ATM10] ★128 [Tertium] Milo: Hello from All the Mods 10", atm10.getString());
        assertEquals(new ChatTokens.Sender("Milo", 23, false), ChatTokens.sender(atm10.getString()));
        assertEquals(Set.of("ATM10", "TERTIUM"), badges(List.of(atm10)));

        Component mons = chat.get(11);
        assertEquals("[Mons] ★57 [Owner] Robin: Hello from All the Mons\n  └─ Reactions: :catjam: 128", mons.getString());
        assertEquals(new ChatTokens.Sender("Robin", 19, false), ChatTokens.sender(mons.getString()));
        assertEquals(Set.of("MONS", "OWNER"), badges(List.of(mons)));
    }

    // The client passes a command on to the server only after one of these two errors.
    @Test
    void theOtherUiCommandsStillGoToTheServer() {
        var errors = CommandSyntaxException.BUILT_IN_EXCEPTIONS;
        assertEquals(errors.dispatcherUnknownCommand(), error("ui"));
        assertEquals(errors.dispatcherUnknownArgument(), error("ui events"));
        assertEquals(errors.dispatcherUnknownArgument(), error("ui lagwatch"));
    }

    private CommandExceptionType error(String command) {
        return assertThrows(CommandSyntaxException.class, () -> run(command)).getType();
    }

    private int run(String command) throws CommandSyntaxException {
        CommandSource source = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                chat.add(message);
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return true;
            }
        };
        return dispatcher.execute(command, new CommandSourceStack(source, Vec3.ZERO, Vec2.ZERO, null, 0, "Tester",
                Component.literal("Tester"), null, null));
    }

    private static Set<String> badges(List<Component> texts) {
        return texts.stream().flatMap(text -> RankBadges.find(text, 0, text.getString().length()).stream())
                .map(Badge::label).collect(Collectors.toSet());
    }
}
