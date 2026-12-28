package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.CommandEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiCommandTest {
    private static final String NOTHING = "Nothing available here on this server.";
    private static final String FULL_SNAPSHOT = """
            {"events":{"title":"Mining"},"leveling":{"level":3,"streak":2},"economy":{"balance":"$5"},
             "limits":{"groups":[]},"rtp":{},"lagwatch":{"tps":20}}""";

    private static final String CHALLENGES =
            "{\"leveling\":{\"challenges\":[{\"title\":\"Craft 8 chests\",\"progress\":1,\"target\":8}]}}";

    // No other mod is installed here, so only the notice of Better-UI itself is left.
    private static final String FRESH_SNAPSHOT = "{\"notices\":{\"quiet\":false,\"kinds\":{\"ui.updates\":true}}}";

    private CommandDispatcher<CommandSourceStack> dispatcher;
    private TestPlayer player;
    private TestConnection connection;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        dispatcher = new CommandDispatcher<>();
        UiCommand.register(dispatcher);

        TestCommands commands = allocate(TestCommands.class);
        commands.dispatcher = dispatcher;
        TestServer server = allocate(TestServer.class);
        server.commands = commands;
        connection = allocate(TestConnection.class);
        connection.channels = Set.of(Network.OpenUiPayload.TYPE, Network.SnapshotPayload.TYPE, Network.ServerVersionPayload.TYPE);
        connection.sent = new ArrayList<>();
        player = allocate(TestPlayer.class);
        player.chat = new ArrayList<>();
        player.connection = connection;
        Field serverField = ServerPlayer.class.getField("server");
        serverField.setAccessible(true);
        serverField.set(player, server);
    }

    @Test
    void remindsOnlyPlayersWithoutTheModAndRespectsTheirChoice() {
        long now = 1_800_000_000_000L;
        long day = ModReminder.IGNORED.toMillis();
        connection.channels = Set.of(Network.OpenUiPayload.TYPE, Network.ServerVersionPayload.TYPE);
        ModReminder.remind(player, now);
        assertTrue(player.chat.isEmpty());

        connection.channels = Set.of();
        ModReminder.remind(player, now);
        assertEquals(1, player.chat.size());
        assertTrue(player.chat.getFirst().getString().startsWith("Better-UI is not installed in your game yet."));
        assertReminderButtons(player.chat.getFirst());
        ModReminder.remind(player, now + day - 1);
        assertEquals(1, player.chat.size());
        ModReminder.remind(player, now + day);
        assertEquals(2, player.chat.size());

        assertEquals(1, ModReminder.dismiss(player, now + day));
        assertEquals("You will not see this message for 7 days.", player.chat.getLast().getString());
        ModReminder.remind(player, now + 8 * day - 1);
        assertEquals(3, player.chat.size());
        ModReminder.remind(player, now + 8 * day);
        assertEquals(4, player.chat.size());
    }

    @Test
    void tellsPlayersWithAModThatCannotUpdateItselfThatItIsOutOfDate() {
        connection.channels = Set.of(Network.OpenUiPayload.TYPE, Network.SnapshotPayload.TYPE);
        long now = 1_800_000_000_000L;
        ModReminder.remind(player, now);
        assertEquals(1, player.chat.size());
        assertTrue(player.chat.getFirst().getString().startsWith("Your Better-UI is out of date."));
        assertReminderButtons(player.chat.getFirst());
        ModReminder.remind(player, now + ModReminder.IGNORED.toMillis() - 1);
        assertEquals(1, player.chat.size());
        ModReminder.dismiss(player, now);
        ModReminder.remind(player, now + ModReminder.DISMISSED.toMillis() - 1);
        assertEquals(2, player.chat.size());
    }

    private static void assertReminderButtons(Component message) {
        List<ClickEvent> clicks = message.toFlatList().stream()
                .map(part -> part.getStyle().getClickEvent()).filter(java.util.Objects::nonNull).toList();
        assertEquals(List.of(new ClickEvent(ClickEvent.Action.OPEN_URL, "https://github.com/sennecools/Better-UI/releases/latest"),
                new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ui dismiss")), clicks);
    }

    @Test
    void sendsTheServerVersionOnlyToClientsThatKnowIt() {
        connection.channels = Set.of(Network.OpenUiPayload.TYPE, Network.SnapshotPayload.TYPE);
        Network.sendVersion(player, "3.3.0");
        assertTrue(connection.sent.isEmpty());

        connection.channels = Set.of(Network.ServerVersionPayload.TYPE);
        Network.sendVersion(player, "3.3.0");
        assertEquals(List.of(new Network.ServerVersionPayload("3.3.0")), connection.sent);
    }

    @Test
    void registersOnlyTheUiRoot() {
        assertEquals(List.of("ui"), dispatcher.getRoot().getChildren().stream().map(node -> node.getName()).toList());
    }

    @Test
    void opensOverviewWithoutArgument() throws CommandSyntaxException {
        assertEquals(1, run("ui"));
        assertOpened(Tab.OVERVIEW);
    }

    @ParameterizedTest
    @EnumSource(Tab.class)
    void opensTheRequestedTab(Tab tab) throws CommandSyntaxException {
        assertEquals(1, run("ui " + tab.id()));
        assertOpened(tab);
    }

    @Test
    void thePacketHoldsTheChoiceOfThePlayer() throws CommandSyntaxException {
        Notices.set(player, "ui.updates", false);

        assertEquals(1, run("ui"));

        assertEquals(new Network.SnapshotPayload(FRESH_SNAPSHOT.replace("true", "false")), connection.sent.getLast());
    }

    @ParameterizedTest
    @ValueSource(strings = {"today", "dailies"})
    void dailyCommandsOpenTodayWithTheSnapshotThatHasTheChallenges(String name) {
        command(name);

        assertTrue(opensToday(name, CHALLENGES));

        assertEquals(List.of(new Network.OpenUiPayload("today"), new Network.SnapshotPayload(CHALLENGES)), connection.sent);
        assertTrue(player.chat.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"leveling\":{\"level\":3}}", "{\"leveling\":{\"challenges\":[]}}",
            "{\"leveling\":{\"challenges\":[{}, {\"title\":\" \"}]}}"})
    void dailyCommandsKeepTheServerMenuWithoutChallenges(String json) {
        command("dailies");

        assertFalse(opensToday("dailies", json));
        assertNothingSent();
    }

    @Test
    void dailyCommandsKeepTheServerMenuWhenTheSnapshotIsTooLarge() {
        command("dailies");
        JsonObject snapshot = JsonParser.parseString(CHALLENGES).getAsJsonObject();
        snapshot.addProperty("filler", "x".repeat(262_144));

        assertFalse(opensToday("dailies", snapshot.toString()));
        assertNothingSent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "open_ui", "snapshot", "legacy", "no_open", "no_snapshot"})
    void dailyCommandsKeepTheServerMenuUnlessTodayIsSupported(String available) {
        command("dailies");
        connection.channels = switch (available) {
            case "legacy" -> Set.of(Network.OpenUiPayload.TYPE, Network.SnapshotPayload.TYPE);
            case "no_open" -> Set.of(Network.ServerVersionPayload.TYPE, Network.SnapshotPayload.TYPE);
            case "no_snapshot" -> Set.of(Network.ServerVersionPayload.TYPE, Network.OpenUiPayload.TYPE);
            case "open_ui" -> Set.of(Network.OpenUiPayload.TYPE);
            case "snapshot" -> Set.of(Network.SnapshotPayload.TYPE);
            default -> Set.of();
        };

        assertFalse(opensToday("dailies", CHALLENGES));
        assertNothingSent();
    }

    @Test
    void aFakePlayerKeepsTheServerCommand() {
        command("today");
        player.fake = true;
        assertFalse(opensToday("today", CHALLENGES));
        assertNothingSent();
    }

    @Test
    void menuButtonsOfTheUiReachTheServerMenuAndOnlyThose() {
        command("dailies");

        UiCommand.withServerMenus(() -> assertFalse(opensToday("dailies", CHALLENGES)));
        assertNothingSent();
        assertThrows(IllegalStateException.class, () -> UiCommand.withServerMenus(() -> {
            throw new IllegalStateException();
        }));

        assertTrue(opensToday("dailies", CHALLENGES));
    }

    @Test
    void todayKeepsTheCommandPermission() {
        dispatcher.register(literal("dailies").requires(source -> source.hasPermission(2)).executes(context -> 1));
        assertFalse(opensToday("dailies", CHALLENGES));
        assertNothingSent();

        player.permission = 2;
        assertTrue(opensToday("dailies", CHALLENGES));
    }

    @ParameterizedTest
    @ValueSource(strings = {"daily", "level", "ui today", "today extra", "today reset", "dailies ", "todays"})
    void leavesOtherCommandsAlone(String input) {
        command("daily");
        command("level");
        command("dailies");
        command("today");
        command("today", "reset");

        assertFalse(opensToday(input, CHALLENGES));
        assertNothingSent();
    }

    @Test
    void leavesDailyCommandsWithoutAPlayerAlone() {
        command("dailies");

        assertFalse(UiCommand.opensToday(dispatcher.parse("dailies", source(null, 4)),
                ignored -> JsonParser.parseString(CHALLENGES).getAsJsonObject()));
    }

    @Test
    void aCommandThatDoesNotOpenTodayStillRuns() {
        command("dailies");
        CommandEvent event = new CommandEvent(dispatcher.parse("dailies", source(player, 0)));

        UiCommand.onCommand(event);

        assertFalse(event.isCanceled());
        assertNothingSent();
    }

    @ParameterizedTest
    @CsvSource({"ToDay, TODAY", "LIMITS, LIMITS", "LagWatch, LAGWATCH", "unknown, OVERVIEW", "rtp, OVERVIEW"})
    void toleratesCaseAndUnknownTabs(String argument, Tab expected) throws CommandSyntaxException {
        assertEquals(1, run("ui " + argument));
        assertOpened(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ui limits extra", "ui limits:rtp", "uix"})
    void rejectsMalformedInput(String command) {
        assertThrows(CommandSyntaxException.class, () -> run(command));
        assertNothingSent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ui", "ui events"})
    void rejectsSourcesThatAreNotPlayers(String command) {
        CommandSyntaxException error = assertThrows(CommandSyntaxException.class,
                () -> dispatcher.execute(command, source(null, 4)));
        assertEquals(CommandSourceStack.ERROR_NOT_PLAYER.create().getMessage(), error.getMessage());
    }

    @ParameterizedTest
    @CsvSource({
            "'ui ', 'dismiss,events,lagwatch,limits,overview,progress,today'",
            "'ui l', 'lagwatch,limits'",
            "'ui LI', 'limits'",
            "'ui t', 'today'",
            "'ui zzz', ''"
    })
    void suggestsMatchingTabs(String input, String expected) {
        List<String> suggestions = dispatcher.getCompletionSuggestions(dispatcher.parse(input, source(player, 0)))
                .join().getList().stream().map(Suggestion::getText).sorted().toList();

        assertEquals(expected, String.join(",", suggestions));
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "open_ui", "snapshot"})
    void fallsBackToChatUnlessBothChannelsExist(String available) throws CommandSyntaxException {
        connection.channels = switch (available) {
            case "open_ui" -> Set.of(Network.OpenUiPayload.TYPE);
            case "snapshot" -> Set.of(Network.SnapshotPayload.TYPE);
            default -> Set.of();
        };

        assertEquals(1, run("ui events"));

        assertTrue(connection.sent.isEmpty());
        assertEquals(List.of("[Overview] [Today] [Events] [Progress] [Limits & RTP] [LagWatch] ", NOTHING), texts(player.chat));
        assertColor(ChatFormatting.GRAY, player.chat.get(1));
    }

    @ParameterizedTest
    @EnumSource(Tab.class)
    void everyTabFallsBackToItsOwnChatSummary(Tab tab) throws Exception {
        connection.channels = Set.of();

        assertEquals(1, run("ui " + tab.id()));

        assertTrue(connection.sent.isEmpty());
        assertEquals(summary(tab, "{}"), player.chat);
    }

    @ParameterizedTest
    @EnumSource(Tab.class)
    void navigationHighlightsTheCurrentTabAndLinksTheOthers(Tab selected) throws Exception {
        Component navigation = summary(selected, "{}").getFirst();

        assertEquals(Tab.values().length, navigation.getSiblings().size());
        for (Tab tab : Tab.values()) {
            Component entry = navigation.getSiblings().get(tab.ordinal());
            assertEquals("[" + tab.label() + "] ", entry.getString());
            if (tab == selected) {
                assertColor(ChatFormatting.GOLD, entry);
                assertTrue(entry.getStyle().isBold());
                assertNull(entry.getStyle().getClickEvent());
            } else {
                assertRuns("/ui " + tab.id(), entry);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "OVERVIEW, 'Today,Event,Leveling,Balance,Limits,RTP,Server'",
            "TODAY, 'Today'",
            "EVENTS, 'Event'",
            "PROGRESS, 'Leveling,Balance'",
            "LIMITS, 'Limits,RTP'",
            "LAGWATCH, 'Server'"
    })
    void showsOnlyTheSectionsOfTheTab(Tab tab, String sections) throws Exception {
        List<String> titles = body(tab, FULL_SNAPSHOT).stream().map(text -> text.substring(0, text.indexOf(':'))).toList();

        assertEquals(sections, String.join(",", titles));
    }

    @ParameterizedTest
    @CsvSource({"TODAY, events", "EVENTS, rtp", "PROGRESS, events", "LIMITS, leveling", "LAGWATCH, limits"})
    void saysNothingIsAvailableWhenOnlyOtherSectionsExist(Tab tab, String section) throws Exception {
        assertEquals(List.of(NOTHING), body(tab, "{\"" + section + "\":{}}"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{'level':7}|Today: no daily progress ",
            "{'claimed':false,'streak':0}|Today: login XP pending, 0-day streak ",
            "{'dailyXp':25}|Today: 25 XP ",
            "{'dailyXp':25,'dailyCap':0}|Today: 25 XP ",
            "{'bonusPaid':false}|Today: no daily progress ",
            "{'bonusPaid':true,'bonusXp':60}|Today: bonus earned ",
            "{'claimed':true,'streak':4,'dailyXp':1500,'dailyCap':6000,'bonusPaid':false,'bonusXp':60}"
                    + "|Today: login XP earned, 4-day streak, 1,500/6,000 XP, bonus +60 XP "
    }, quoteCharacter = '`', ignoreLeadingAndTrailingWhitespace = false)
    void describesToday(String leveling, String expected) throws Exception {
        assertEquals(List.of(expected), body(Tab.TODAY, "{'leveling':" + leveling + "}"));
    }

    @Test
    void listsChallengesOnlyOnToday() throws Exception {
        String json = """
                {'leveling':{'challenges':[
                  {'title':'Mine stone','progress':64,'target':64,'tracked':true},
                  {'title':'Catch','progress':3,'target':10,'tracked':true},
                  {'title':'Craft','progress':0,'target':1200,'bonus':true}]}}""";

        List<Component> lines = summary(Tab.TODAY, json);
        assertEquals(List.of("Today: 1/3 challenges ", "  Mine stone: done", "  Catch: 3/10, tracked",
                "  Bonus: Craft: 0/1,200"), texts(lines.subList(1, lines.size())));
        assertColor(ChatFormatting.GREEN, lines.get(2));
        assertColor(ChatFormatting.GRAY, lines.get(3));
        assertEquals(List.of("Today: 1/3 challenges ", "Leveling: "), body(Tab.OVERVIEW, json));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1:64       |        | 0/1",
            "64:64      |        | 1/1",
            "           | 0:5    | 0/1",
            "           | 0:5 1:5 2:5 | 0/1",
            "64:64 3:10 | 0:5 1:5 2:5 | 1/3",
            "64:64 3:10 | 0:5 5:5 2:5 | 2/3",
            "64:64 9:9  | 5:5 0:5 0:5 | 3/3"
    })
    void countsAllBonusChoicesAsOneChallenge(String regular, String bonus, String expected) throws Exception {
        String challenges = String.join(",", Stream.concat(challenges(regular, false), challenges(bonus, true)).toList());

        for (Tab tab : List.of(Tab.TODAY, Tab.OVERVIEW)) {
            assertEquals("Today: " + expected + " challenges ",
                    body(tab, "{'leveling':{'challenges':[" + challenges + "]}}").getFirst());
        }
    }

    @Test
    void closesTheOtherBonusChoicesOnceOneIsDone() throws Exception {
        List<Component> lines = summary(Tab.TODAY, """
                {'leveling':{'challenges':[
                  {'title':'Catch','progress':3,'target':10,'bonus':false},
                  {'title':'Craft','progress':2,'target':8,'bonus':true,'tracked':true},
                  {'title':'Quest','progress':1,'target':1,'bonus':true}]}}""");

        assertEquals(List.of("Today: 1/2 challenges ", "  Catch: 3/10", "  Bonus: Craft: closed", "  Bonus: Quest: done"),
                texts(lines.subList(1, lines.size())));
        assertColor(ChatFormatting.GRAY, lines.get(3));
        assertColor(ChatFormatting.GREEN, lines.get(4));
    }

    @Test
    void linksTodayCommands() throws Exception {
        for (String name : List.of("today", "dailies", "daily")) {
            command(name);
        }
        String json = "{'leveling':{'streak':1}}";

        assertEquals(List.of("/today", "/dailies", "/daily"), commands(summary(Tab.TODAY, json).get(1)));
        assertEquals(List.of("/today", "/daily"), commands(summary(Tab.OVERVIEW, json).get(1)));
        assertEquals(List.of("Today: no daily progress [Today] [Dailies] [Daily reward] "),
                body(Tab.TODAY, "{'economy':{}}"));
    }

    @Test
    void overviewSkipsTodayWithoutDailyProgress() throws Exception {
        assertEquals(List.of("Leveling: level 7 ", "Balance: "),
                body(Tab.OVERVIEW, "{'leveling':{'level':7},'economy':{}}"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|Event: none running ",
            "{'next':90}|Event: none running, next in 1m 30s ",
            "{'title':'Mining','remaining':61,'score':1234.56,'rank':2}|Event: Mining, 1m 1s left, 1,234.6 points, rank #2 ",
            "{'title':'Fishing Derby','mode':'ranking','remaining':312,'score':30,'rank':4,'ahead':{'place':3,'points':16},'lastRank':1,'lastScore':95}|Event: Fishing Derby, 5m 12s left, 30 points, rank #4 ",
            "{'title':'Fishing Derby','mode':'ranking','remaining':312,'score':0,'lastRank':1,'lastScore':95}|Event: Fishing Derby, 5m 12s left, 0 points "
    }, quoteCharacter = '`', ignoreLeadingAndTrailingWhitespace = false)
    void describesEvents(String events, String expected) throws Exception {
        assertEquals(List.of(expected), body(Tab.EVENTS, "{'events':" + events + "}"));
    }

    @Test
    void offersSubmitOnlyWhileAnEventRuns() throws Exception {
        command("event", "status");
        command("event", "submit");

        assertEquals(List.of("/event status"), commands(summary(Tab.EVENTS, "{'events':{}}").get(1)));
        assertEquals(List.of("/event status", "/event submit"),
                commands(summary(Tab.EVENTS, "{'events':{'title':'Mining'}}").get(1)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|Leveling: ",
            "{'level':7}|Leveling: level 7 ",
            "{'xp':1500}|Leveling: 1,500 XP ",
            "{'level':7,'xp':12.5,'needed':1000}|Leveling: level 7, 12.5/1,000 XP "
    }, quoteCharacter = '`', ignoreLeadingAndTrailingWhitespace = false)
    void describesLeveling(String leveling, String expected) throws Exception {
        assertEquals(List.of(expected), body(Tab.PROGRESS, "{'leveling':" + leveling + "}"));
    }

    @Test
    void linksProgressCommands() throws Exception {
        for (String name : List.of("level", "dailies", "transactions", "baltop")) {
            command(name);
        }
        List<Component> lines = summary(Tab.PROGRESS, "{'leveling':{},'economy':{'balance':'$1,234.50'}}");

        assertEquals(List.of("/level", "/dailies"), commands(lines.get(1)));
        assertEquals("Balance: $1,234.50 [Transactions] [Top] ", lines.get(2).getString());
        assertEquals(List.of("/transactions", "/baltop"), commands(lines.get(2)));
    }

    @Test
    void toleratesAnEconomyWithoutBalance() throws Exception {
        assertEquals(List.of("Balance: "), body(Tab.PROGRESS, "{'economy':{}}"));
    }

    @ParameterizedTest
    @CsvSource({"events, EVENTS", "leveling, PROGRESS", "economy, PROGRESS"})
    void listsTheTopThreeOnlyOnItsOwnTab(String section, Tab tab) throws Exception {
        String json = "{'" + section + "':{'top':[{'name':'Alex','value':'50'},{'name':'Sam','value':'40'},"
                + "{'name':'Kim','value':'30'},{'name':'Lee','value':'20'}]}}";

        List<Component> own = summary(tab, json);
        assertEquals(3, own.size());
        assertEquals("  Top: #1 Alex 50, #2 Sam 40, #3 Kim 30", own.getLast().getString());
        assertColor(ChatFormatting.GRAY, own.getLast());
        assertEquals(1, body(Tab.OVERVIEW, json).size());
    }

    @Test
    void omitsAnEmptyTop() throws Exception {
        assertEquals(List.of("Event: none running "), body(Tab.EVENTS, "{'events':{'top':[]}}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{'groups':[]}"})
    void saysWhenNoBlocksAreLimited(String limits) throws Exception {
        assertEquals(List.of("Limits: no limited blocks "), body(Tab.LIMITS, "{'limits':" + limits + "}"));
    }

    @Test
    void sortsLimitsByFullness() throws Exception {
        String json = """
                {'limits':{'groups':[
                  {'name':'Empty','count':0,'limit':10},
                  {'name':'Half','count':5,'limit':10},
                  {'name':'Full','count':10,'limit':10},
                  {'name':'Team','count':1,'limit':10,'teamCount':9,'teamLimit':10},
                  {'name':'Free','count':99,'limit':-1}]}}""";

        assertEquals(List.of("Limits: ", "  Full: 10/10", "  Team: 1/10, team 9/10", "  Half: 5/10",
                "  Empty: 0/10", "  Free: 99"), body(Tab.LIMITS, json));
        assertEquals(List.of("Limits: ", "  Full: 10/10", "  Team: 1/10, team 9/10", "  Half: 5/10"),
                body(Tab.OVERVIEW, json));
    }

    @ParameterizedTest
    @CsvSource({
            "OVERVIEW, 3, 3, Placed blocks", "OVERVIEW, 4, 3, All 4",
            "LIMITS, 8, 8, Placed blocks", "LIMITS, 9, 8, All 9"
    })
    void capsLimitsAndLinksToTheRest(Tab tab, int groups, int shown, String label) throws Exception {
        command("limits");
        String all = String.join(",", Collections.nCopies(groups, "{'name':'Hopper','count':1,'limit':2}"));
        List<Component> lines = summary(tab, "{'limits':{'groups':[" + all + "]}}");

        assertEquals(2 + shown, lines.size());
        assertEquals("Limits: [" + label + "] ", lines.get(1).getString());
        assertEquals(List.of("/limits"), commands(lines.get(1)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "'count':9,'limit':10|  B: 9/10|GRAY",
            "'count':10,'limit':10|  B: 10/10|RED",
            "'count':11,'limit':10|  B: 11/10|RED",
            "'count':0,'limit':0|  B: 0/0|GRAY",
            "'count':1,'limit':0|  B: 1/0|RED",
            "'count':500,'limit':-1|  B: 500|GRAY",
            "'count':5|  B: 5|GRAY",
            "'count':0,'limit':5,'teamCount':8,'teamLimit':8|  B: 0/5, team 8/8|RED",
            "'count':0,'limit':5,'teamCount':8,'teamLimit':-1|  B: 0/5, team 8|GRAY"
    }, quoteCharacter = '`', ignoreLeadingAndTrailingWhitespace = false)
    void marksReachedLimits(String usage, String expected, ChatFormatting color) throws Exception {
        Component line = summary(Tab.LIMITS, "{'limits':{'groups':[{'name':'B'," + usage + "}]}}").get(2);

        assertEquals(expected, line.getString());
        assertColor(color, line);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{'dimensions':[{}]}|ready|true",
            "{'dimensions':[{}],'cooldown':0}|ready|true",
            "{'dimensions':[{}],'cooldown':0.4}|ready in 1s|false",
            "{'dimensions':[],'cooldown':0}|random not available here|false",
            "{}|random not available here|false"
    }, quoteCharacter = '`')
    void offersRandomTeleportOnlyWhenReadyAndAllowed(String rtp, String status, boolean random) throws Exception {
        dispatcher.register(literal("betterrtp").executes(context -> 1)
                .then(literal("random").executes(context -> 1)));

        for (Tab tab : List.of(Tab.OVERVIEW, Tab.LIMITS)) {
            Component line = summary(tab, "{'rtp':" + rtp + "}").get(1);
            assertEquals("RTP: " + status + " [Destinations] " + (random ? "[Random] " : ""), line.getString());
            assertEquals(random ? List.of("/betterrtp", "/betterrtp random") : List.of("/betterrtp"), commands(line));
        }
    }

    @Test
    void describesLagwatchAndLinksTheReport() throws Exception {
        command("lagwatch", "scan");
        String url = "https://example.com/report";
        Component line = summary(Tab.LAGWATCH,
                "{'lagwatch':{'tps':19.96,'mspt':48.04,'summary':'Healthy','url':'" + url + "'}}").get(1);

        assertEquals("Server: 20 TPS, 48 ms/tick, Healthy [Scan] [Report] ", line.getString());
        Component report = line.getSiblings().getLast();
        assertEquals(new ClickEvent(ClickEvent.Action.OPEN_URL, url), report.getStyle().getClickEvent());
        assertEquals(url, report.getStyle().getHoverEvent().getValue(HoverEvent.Action.SHOW_TEXT).getString());
        assertEquals(List.of("Server: [Scan] "), body(Tab.LAGWATCH, "{'lagwatch':{}}"));
    }

    @Test
    void hidesLinksThePlayerCannotRun() throws Exception {
        String json = "{'limits':{}}";
        String withoutLink = "Limits: no limited blocks ";
        assertEquals(List.of(withoutLink), body(Tab.LIMITS, json));

        dispatcher.register(literal("limits").requires(source -> source.hasPermission(2)).executes(context -> 1));
        assertEquals(List.of(withoutLink), body(Tab.LIMITS, json));

        player.permission = 2;
        assertEquals(List.of(withoutLink + "[Placed blocks] "), body(Tab.LIMITS, json));
    }

    @Test
    void hidesLinksToIncompleteCommands() throws Exception {
        dispatcher.register(literal("limits").then(argument("page",
                IntegerArgumentType.integer()).executes(context -> 1)));

        assertEquals(List.of("Limits: no limited blocks "), body(Tab.LIMITS, "{'limits':{}}"));
    }

    @ParameterizedTest
    @CsvSource({
            "-5, 0s", "0, 0s", "0.2, 1s", "59, 59s", "59.5, 1m 0s", "60, 1m 0s",
            "3599, 59m 59s", "3600, 1h 0m", "3661, 1h 1m", "90000, 25h 0m"
    })
    void formatsDurations(String seconds, String expected) throws Exception {
        assertEquals(List.of("Event: none running, next in " + expected + " "),
                body(Tab.EVENTS, "{'events':{'next':" + seconds + "}}"));
    }

    private int run(String command) throws CommandSyntaxException {
        return dispatcher.execute(command, source(player, 0));
    }

    private boolean opensToday(String command, String snapshot) {
        return UiCommand.opensToday(dispatcher.parse(command, player.createCommandSourceStack()),
                ignored -> JsonParser.parseString(snapshot).getAsJsonObject());
    }

    private void command(String name, String... children) {
        var root = literal(name);
        if (children.length == 0) {
            root.executes(context -> 1);
        }
        for (String child : children) {
            root.then(literal(child).executes(context -> 1));
        }
        dispatcher.register(root);
    }

    @SuppressWarnings("unchecked")
    private List<Component> summary(Tab tab, String json) throws ReflectiveOperationException {
        Method method = UiCommand.class.getDeclaredMethod("summary", ServerPlayer.class, Tab.class, JsonObject.class);
        method.setAccessible(true);
        return (List<Component>) method.invoke(null, player, tab, JsonParser.parseString(json).getAsJsonObject());
    }

    private List<String> body(Tab tab, String json) throws ReflectiveOperationException {
        List<Component> lines = summary(tab, json);
        return texts(lines.subList(1, lines.size()));
    }

    private void assertOpened(Tab tab) {
        assertEquals(List.of(new Network.OpenUiPayload(tab.id()), new Network.SnapshotPayload(FRESH_SNAPSHOT)), connection.sent);
        assertTrue(player.chat.isEmpty());
    }

    private void assertNothingSent() {
        assertTrue(connection.sent.isEmpty());
        assertTrue(player.chat.isEmpty());
    }

    private static Stream<String> challenges(String progress, boolean bonus) {
        return progress == null ? Stream.empty() : Arrays.stream(progress.split(" ")).map(entry -> entry.split(":"))
                .map(entry -> "{'title':'C','progress':" + entry[0] + ",'target':" + entry[1] + ",'bonus':" + bonus + "}");
    }

    private static List<String> texts(List<Component> lines) {
        return lines.stream().map(Component::getString).toList();
    }

    private static List<String> commands(Component line) {
        return line.getSiblings().stream()
                .map(part -> part.getStyle().getClickEvent())
                .filter(click -> click != null && click.getAction() == ClickEvent.Action.RUN_COMMAND)
                .map(ClickEvent::getValue)
                .toList();
    }

    private static void assertRuns(String command, Component button) {
        assertColor(ChatFormatting.GREEN, button);
        assertFalse(button.getStyle().isBold());
        assertEquals(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command), button.getStyle().getClickEvent());
        assertEquals(command, button.getStyle().getHoverEvent().getValue(HoverEvent.Action.SHOW_TEXT).getString());
    }

    private static void assertColor(ChatFormatting color, Component component) {
        assertEquals(TextColor.fromLegacyFormat(color), component.getStyle().getColor());
    }

    private static CommandSourceStack source(ServerPlayer player, int permission) {
        return new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, permission, "Tester",
                Component.literal("Tester"), null, player);
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(((Unsafe) unsafe.get(null)).allocateInstance(type));
    }

    // The stubs are allocated without running constructors, which would need a live server.
    private static final class TestPlayer extends ServerPlayer {
        private List<Component> chat;
        private int permission;
        private boolean fake;

        private TestPlayer() {
            super(null, null, null, null);
        }

        @Override
        public boolean isFakePlayer() {
            return fake;
        }

        @Override
        public CommandSourceStack createCommandSourceStack() {
            return source(this, permission);
        }

        @Override
        public void sendSystemMessage(Component message) {
            chat.add(message);
        }
    }

    private static final class TestConnection extends ServerGamePacketListenerImpl {
        private Set<CustomPacketPayload.Type<?>> channels;
        private List<CustomPacketPayload> sent;

        private TestConnection() {
            super(null, null, null, null);
        }

        @Override
        public boolean hasChannel(CustomPacketPayload.Type<?> type) {
            return channels.contains(type);
        }

        @Override
        public void send(Packet<?> packet) {
            sent.add(((ClientboundCustomPayloadPacket) packet).payload());
        }
    }

    private static final class TestServer extends DedicatedServer {
        private Commands commands;

        private TestServer() {
            super(null, null, null, null, null, null, null, null);
        }

        @Override
        public Commands getCommands() {
            return commands;
        }
    }

    private static final class TestCommands extends Commands {
        private CommandDispatcher<CommandSourceStack> dispatcher;

        private TestCommands() {
            super(null, null);
        }

        @Override
        public CommandDispatcher<CommandSourceStack> getDispatcher() {
            return dispatcher;
        }
    }
}
