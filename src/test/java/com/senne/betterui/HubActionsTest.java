package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.RootCommandNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.mojang.brigadier.builder.LiteralArgumentBuilder.literal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HubActionsTest {
    @ParameterizedTest
    @CsvSource({
        "shop, simpleeconomy, shops",
        "my_shop, simpleeconomy, shop",
        "economy_hub, simpleeconomy, economy",
        "inbox, simpleeconomy, inbox",
        "daily_reward, simpleeconomy, daily",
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
        assertEquals(12, count);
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
