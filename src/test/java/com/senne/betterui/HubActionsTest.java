package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.RootCommandNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.mojang.brigadier.builder.LiteralArgumentBuilder.literal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HubActionsTest {
    private static final String BAR = "event.bar";
    private static final String UPDATES = "ui.updates";

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @CsvSource({
        "shop, simpleeconomy, shops",
        "my_shop, simpleeconomy, shop",
        "economy_hub, simpleeconomy, economy",
        "inbox, simpleeconomy, inbox",
        "daily_reward, simpleeconomy, daily",
        "games, simpleeconomy, games",
        "coinflip, simpleeconomy, coinflip",
        "level, betterleveling, level",
        "today, betterleveling, today",
        "dailies, betterleveling, dailies",
        "wardrobe, betterleveling, wardrobe",
        "rtp_picker, betterrtp, betterrtp",
        "block_limits, betterlimits, limits"
    })
    void mapsMenusToTheirModAndCommand(String id, String mod, String command) {
        Actions.Menu menu = Actions.Menu.find(id).orElseThrow();
        assertEquals(id, menu.id());
        assertEquals(mod, menu.mod());
        assertEquals(command, menu.command());
    }

    @Test
    void menusHaveDistinctCommandsAndLabels() {
        int count = Actions.Menu.values().length;
        assertEquals(13, count);
        assertEquals(count, Arrays.stream(Actions.Menu.values()).map(Actions.Menu::command).distinct().count());
        assertEquals(count, Arrays.stream(Actions.Menu.values()).map(Actions.Menu::label).distinct().count());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "SHOP", "shops", "op me", "shop "})
    void rejectsAnythingThatIsNotAMenuId(String id) {
        assertEquals(Optional.empty(), Actions.Menu.find(id));
    }

    @Test
    void tabsLinkEveryMenu() {
        Set<Actions.Menu> onTabs = EnumSet.noneOf(Actions.Menu.class);
        Stream.of(HubContent.LEVELING_MENUS, HubContent.ECONOMY_MENUS, HubContent.LIMITS_MENUS).forEach(onTabs::addAll);
        assertEquals(EnumSet.allOf(Actions.Menu.class), onTabs);
    }

    @ParameterizedTest(name = "games {0} coinflip {1}")
    @CsvSource({"true, true, GAMES", "true, false, GAMES", "false, true, COINFLIP", "false, false, GAMES"})
    void gamesReplaceCoinflipUnlessOnlyCoinflipCanOpen(boolean games, boolean coinflip, Actions.Menu shown) {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        if (games) {
            dispatcher.register(literal("games").executes(context -> 1));
        }
        if (coinflip) {
            dispatcher.register(literal("coinflip").executes(context -> 1));
        }
        List<Actions.Menu> menus = HubContent.economyMenus(dispatcher.getRoot());
        assertEquals(HubContent.ECONOMY_MENUS.size() - 1, menus.size());
        assertEquals(shown, menus.getLast());
    }

    @ParameterizedTest
    @EnumSource(Actions.Menu.class)
    void enablesOnlyMenusWhoseCommandTheServerOffers(Actions.Menu menu) {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        RootCommandNode<Object> root = dispatcher.getRoot();
        assertFalse(HubContent.canOpen(root, menu));

        dispatcher.register(literal(menu.command()).then(literal("reload").executes(context -> 1)));
        assertFalse(HubContent.canOpen(root, menu));

        dispatcher.register(literal(menu.command()).executes(context -> 1));
        assertTrue(HubContent.canOpen(root, menu));
    }

    @ParameterizedTest
    @CsvSource({
        "false, false, Event BossBar [ON], 3D Lag Overlay [ON]",
        "true, false, Event BossBar [OFF], 3D Lag Overlay [ON]",
        "false, true, Event BossBar [ON], 3D Lag Overlay [OFF]",
        "true, true, Event BossBar [OFF], 3D Lag Overlay [OFF]"
    })
    void togglesShowTheStateFromTheSnapshot(boolean hidden, boolean off, String bossBar, String overlay) {
        JsonObject snapshot = snapshot();
        Bridge.addToggle(snapshot, "events", "bossbar", player -> hidden, null);
        Bridge.addToggle(snapshot, "lagwatch", "overlay", player -> off, null);

        List<HubContent.Action> actions = hubActions(JsonParser.parseString(snapshot.toString()).getAsJsonObject());
        assertEquals(List.of(bossBar, overlay, "Scan My Base"), labels(actions));
        assertTrue(actions.stream().allMatch(HubContent.Action::enabled));
    }

    @Test
    void anUnreadableStateKeepsTheSectionAndClaimsNoState() {
        JsonObject snapshot = snapshot();
        snapshot.getAsJsonObject("lagwatch").addProperty("tps", 20);
        Bridge.addToggle(snapshot, "lagwatch", "overlay", player -> {
            throw new NoSuchFieldException("OFF");
        }, null);

        assertEquals(20, snapshot.getAsJsonObject("lagwatch").get("tps").getAsInt());
        assertFalse(snapshot.getAsJsonObject("lagwatch").has("overlay"));
        assertEquals(List.of("Event BossBar", "3D Lag Overlay", "Scan My Base"), labels(hubActions(snapshot)));
    }

    @Test
    void aMissingModGetsNoStateAndDisabledActions() {
        JsonObject snapshot = new JsonObject();
        Bridge.addToggle(snapshot, "events", "bossbar", player -> false, null);

        assertEquals(new JsonObject(), snapshot);
        List<HubContent.Action> actions = hubActions(snapshot);
        assertEquals(3, actions.size());
        assertTrue(actions.stream().noneMatch(HubContent.Action::enabled));
    }

    @Test
    void theBossBarButtonFollowsTheChosenEventBar() throws Exception {
        ServerPlayer player = NoticesTest.player();
        assertEquals("Event BossBar [ON]", bossBarLabel(player));

        Notices.set(player, "event.popup", false);
        assertEquals("Event BossBar [ON]", bossBarLabel(player));
        Notices.set(player, BAR, false);
        assertEquals("Event BossBar [OFF]", bossBarLabel(player));
        Notices.set(player, BAR, true);
        assertEquals("Event BossBar [ON]", bossBarLabel(player));

        Notices.setQuiet(player, true);
        assertEquals("Event BossBar [OFF]", bossBarLabel(player));
        Notices.set(player, BAR, true);
        assertEquals("Event BossBar [ON]", bossBarLabel(player));
    }

    // Asks for the kinds the way Better-Events 1.2.0 answers.
    private static String bossBarLabel(ServerPlayer player) {
        JsonObject snapshot = snapshot();
        Bridge.addToggle(snapshot, "events", "bossbar",
                asked -> Actions.eventDisplayHidden(asked, Map.of(BAR, Notices.wants(asked, BAR, true))), player);
        return HubContent.toggleBossBar(HubData.section(snapshot, "events")).label();
    }

    @Test
    void withoutTheKindTheOlderBetterEventsIsAskedAndAMissingOneIsHarmless() throws Exception {
        ServerPlayer player = NoticesTest.player();
        Notices.set(player, BAR, false);

        assertThrows(ClassNotFoundException.class, () -> Actions.eventDisplayHidden(player, Map.of()));
        assertThrows(ClassNotFoundException.class, () -> Actions.eventDisplayHidden(player));
        JsonObject snapshot = snapshot();
        Bridge.addToggle(snapshot, "events", "bossbar", Actions::eventDisplayHidden, player);
        assertEquals("Event BossBar", HubContent.toggleBossBar(HubData.section(snapshot, "events")).label());
    }

    @Test
    void aNoticeChoiceIsSavedAndCanBeRepeated() throws Exception {
        ServerPlayer player = NoticesTest.player();

        Actions.run(player, "notice", UPDATES + " off");
        Actions.run(player, "notice", UPDATES + " off");
        assertFalse(Notices.wants(player, UPDATES, true));

        Actions.run(player, "notice", UPDATES + " on");
        assertTrue(Notices.wants(player, UPDATES, false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "off", " off", "ui.updates", "ui.updates ", "ui.updates  off", " ui.updates off",
        "ui.updates off ", "ui.updates off\n", "ui.updates\toff", "ui.updates OFF", "ui.updates false", "off ui.updates",
        "ui.updates off ui.updates off", "UI.UPDATES off", "ui.updates.more off", "ui.unknown off", "event.bar off"})
    void aMalformedChoiceOrAnUnknownKindSavesNothing(String arg) throws Exception {
        ServerPlayer player = NoticesTest.player();

        Actions.run(player, "notice", arg);

        assertTrue(player.getPersistentData().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {33, 252, 100_000})
    void anOversizedKindSavesNothing(int length) throws Exception {
        ServerPlayer player = NoticesTest.player();
        String kind = "event." + "x".repeat(length - 6);

        Actions.run(player, "notice", kind + " off");
        Actions.notice(player, kind + " off", asked -> Map.of(kind, true));

        assertTrue(player.getPersistentData().isEmpty());
    }

    @Test
    void onlyAKindThatTheServerSendsCanBeChosen() throws Exception {
        ServerPlayer player = NoticesTest.player();

        Actions.notice(player, "event.bar off", asked -> Map.of("event.popup", true));
        assertTrue(player.getPersistentData().isEmpty());

        Actions.notice(player, "event.not_known_yet off", asked -> Map.of("event.not_known_yet", true));
        assertTrue(player.getPersistentData().isEmpty(), "this version has no switch for it");

        Actions.notice(player, "event.bar off", asked -> Map.of(BAR, true));
        assertFalse(Notices.wants(player, BAR, true));
        assertTrue(Notices.wants(player, "event.popup", true));
    }

    @Test
    void quietIsOneActionAndGivesTheEarlierChoiceBack() throws Exception {
        ServerPlayer player = NoticesTest.player();

        Actions.run(player, "notices_quiet", "on");
        assertFalse(Notices.wants(player, UPDATES, true));
        assertFalse(Notices.wants(player, BAR, true));

        Actions.run(player, "notice", UPDATES + " on");
        Actions.run(player, "notices_quiet", "on");
        assertTrue(Notices.wants(player, UPDATES, true), "a repeat keeps the exception");

        Actions.run(player, "notices_quiet", "off");
        assertTrue(Notices.wants(player, BAR, true));
        assertFalse(Notices.wants(player, UPDATES, false), "the exception was not saved as a choice");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ON", "true", "1", "on ", " on", "on\n", "on off", "onononononononononononononononononon"})
    void aMalformedQuietModeChangesNothing(String arg) throws Exception {
        ServerPlayer player = NoticesTest.player();
        Actions.run(player, "notices_quiet", arg);
        assertTrue(player.getPersistentData().isEmpty());

        Notices.setQuiet(player, true);
        Actions.run(player, "notices_quiet", arg);
        assertFalse(Notices.wants(player, UPDATES, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "notices", "Notice", "notice ", "quiet"})
    void anUnknownActionChangesNothing(String action) throws Exception {
        ServerPlayer player = NoticesTest.player();

        Actions.run(player, action, UPDATES + " off");

        assertTrue(player.getPersistentData().isEmpty());
    }

    @Test
    void submittingNeedsALiveEvent() {
        JsonObject events = new JsonObject();
        assertFalse(HubContent.submitItem(null).enabled());
        assertFalse(HubContent.submitItem(events).enabled());

        events.addProperty("title", "Mining Rush");
        assertEquals("Submit Event Item", HubContent.submitItem(events).label());
        assertTrue(HubContent.submitItem(events).enabled());
    }

    private static JsonObject snapshot() {
        JsonObject snapshot = new JsonObject();
        snapshot.add("events", new JsonObject());
        snapshot.add("lagwatch", new JsonObject());
        return snapshot;
    }

    private static List<HubContent.Action> hubActions(JsonObject snapshot) {
        JsonObject events = HubData.section(snapshot, "events");
        JsonObject lagWatch = HubData.section(snapshot, "lagwatch");
        return List.of(HubContent.toggleBossBar(events), HubContent.toggleOverlay(lagWatch), HubContent.scanBase(lagWatch));
    }

    private static List<String> labels(List<HubContent.Action> actions) {
        return actions.stream().map(HubContent.Action::label).toList();
    }

    @Test
    void clicksRunTheButtonUnderTheCursor() {
        List<String> clicked = new ArrayList<>();
        List<BetterUiScreen.Hit> hits = new ArrayList<>();
        for (Actions.Menu menu : Actions.Menu.values()) {
            hits.add(new BetterUiScreen.Hit(new HubLayout.Rect(10, menu.ordinal() * 26, 80, 20), () -> clicked.add(menu.id())));
        }
        for (Actions.Menu menu : Actions.Menu.values()) {
            BetterUiScreen.hitAt(hits, 50, menu.ordinal() * 26 + 10).orElseThrow().action().run();
        }
        assertEquals(Arrays.stream(Actions.Menu.values()).map(Actions.Menu::id).toList(), clicked);
        assertTrue(BetterUiScreen.hitAt(hits, 50, 23).isEmpty());
        assertTrue(BetterUiScreen.hitAt(hits, 90, 10).isEmpty());
    }

    @Test
    void theTopmostOverlappingButtonWins() {
        BetterUiScreen.Hit below = new BetterUiScreen.Hit(new HubLayout.Rect(0, 0, 20, 20), () -> { });
        BetterUiScreen.Hit above = new BetterUiScreen.Hit(new HubLayout.Rect(10, 0, 20, 20), () -> { });
        assertEquals(Optional.of(above), BetterUiScreen.hitAt(List.of(below, above), 15, 5));
    }
}
