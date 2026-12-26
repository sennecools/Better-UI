package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.LimitsView.Block;
import com.senne.betterui.LimitsView.Group;
import com.senne.betterui.LimitsView.Layout;
import com.senne.betterui.LimitsView.Usage;
import com.senne.betterui.Network.UiActionPayload;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import sun.misc.Unsafe;

class LimitsViewTest {
    private static final int TEXT_HEIGHT = 9;
    // Sent actions and closed screens, in order.
    private static final List<Object> EVENTS = new ArrayList<>();
    private static final String OLD = """
            {"limits":{"groups":[{"name":"Hoppers","count":5,"limit":8},{"name":"Spawners","count":2,"limit":2}]}}""";
    private static boolean menuAvailable;

    private LimitsView view;
    private BetterUiScreen screen;
    private JsonObject root;
    private int width;
    private int height;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        LocalPlayer player = allocate(LocalPlayer.class);
        set(LocalPlayer.class, player, "connection", allocate(Connection.class));
        Minecraft.getInstance().player = player;
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void openScreen() throws Exception {
        EVENTS.clear();
        menuAvailable = true;
        view = new LimitsView();
        screen = new BetterUiScreen(Tab.LIMITS) {
            @Override
            public void onClose() {
                EVENTS.add("closed");
            }
        };
        set(Screen.class, screen, "font", Minecraft.getInstance().font);
    }

    static Stream<Arguments> screens() {
        int[][] windows = {{854, 480}, {1280, 960}, {1920, 1080}, {2560, 1440}, {3840, 2160}};
        Stream<Arguments> scaled = Stream.of(windows).flatMap(window -> IntStream.rangeClosed(1, 4)
                .mapToObj(scale -> arguments(Math.ceilDiv(window[0], scale), Math.ceilDiv(window[1], scale))));
        return Stream.concat(scaled, Stream.of(arguments(320, 240), arguments(160, 120)));
    }

    static Stream<Arguments> drawings() {
        List<String> snapshots = List.of(many(9, 40), many(9, 40, 512), many(3, 2), many(1, 0), OLD, "{}", "{\"limits\":{\"groups\":[]}}");
        int[][] sizes = {{660, 350}, {544, 238}, {364, 162}, {300, 200}, {264, 150}, {204, 60}};
        return Stream.of(sizes).flatMap(size -> IntStream.range(0, snapshots.size())
                .mapToObj(i -> arguments(size[0], size[1], i, snapshots.get(i))));
    }

    @Test
    void theLargestModalShowsSixGroupsNextToTheSelectedOne() {
        Layout layout = Layout.of(660, 350, 9);

        assertEquals(new Rect(0, 0, 300, 350), layout.list());
        assertEquals(new Rect(310, 0, 350, 350), layout.detail());
        assertEquals(51, layout.rowHeight());
        assertEquals(350, layout.height());
    }

    @Test
    void compactModalsKeepBothPanesAndOnlyTheSmallestScrolls() {
        assertEquals(238, Layout.of(544, 238, 9).height());
        assertEquals(238, Layout.of(544, 238, 3).height());

        Layout small = Layout.of(364, 162, 9);
        assertEquals(236, small.height());
        assertEquals(new Rect(0, 0, 165, 236), small.list());
        assertEquals(new Rect(175, 0, 189, 236), small.detail());
    }

    @Test
    void aNarrowScreenStacksThePanes() {
        Layout layout = Layout.of(264, 150, 2);

        assertEquals(new Rect(0, 0, 264, 68), layout.list());
        assertEquals(new Rect(0, 78, 264, LimitsView.MIN_DETAIL), layout.detail());
        assertEquals(layout.detail().bottom(), layout.height());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void panesStayInsideTheContentWithoutOverlap(int width, int height) {
        HubLayout modal = HubLayout.of(width, height);
        int content = modal.contentWidth();
        int visible = modal.viewport().height();
        for (int groups : new int[] {1, 2, 6, 7, 40}) {
            Layout layout = Layout.of(content, visible, groups);
            Rect list = layout.list();
            Rect detail = layout.detail();

            assertTrue(layout.height() >= visible, "the view leaves space unused");
            assertTrue(list.x() >= 0 && list.right() <= content && list.bottom() <= layout.height(), list + " leaves the content");
            assertTrue(detail.x() >= 0 && detail.right() <= content && detail.bottom() <= layout.height(), detail + " leaves the content");
            assertTrue(detail.x() - list.right() >= LimitsView.GAP || detail.y() - list.bottom() >= LimitsView.GAP, "the panes overlap");
            assertTrue(layout.rowHeight() >= LimitsView.MIN_ROW);
            int rows = Math.min(groups, LimitsView.ROWS);
            int pager = groups > LimitsView.ROWS ? LimitsView.ROW_GAP + 20 : 0;
            assertTrue(rows * (layout.rowHeight() + LimitsView.ROW_GAP) - LimitsView.ROW_GAP + pager <= list.height(), "rows leave the list");
        }
    }

    @ParameterizedTest(name = "{0}x{1} snapshot {2}")
    @MethodSource("drawings")
    void nothingOverlapsOrLeavesTheContent(int width, int height, int snapshot, String json) throws Exception {
        Drawing drawing = draw(json, width, height);
        Rect content = new Rect(0, 0, width, drawing.height());

        assertTrue(drawing.height() >= height);
        List<Rect> parts = new ArrayList<>(drawing.canvas().texts.stream().map(Text::area).toList());
        parts.addAll(drawing.canvas().icons);
        parts.addAll(drawing.canvas().bars);
        for (int i = 0; i < parts.size(); i++) {
            Rect part = parts.get(i);
            assertTrue(inside(part, content), part + " leaves the content");
            for (Rect other : parts.subList(i + 1, parts.size())) {
                assertFalse(overlap(part, other), part + " overlaps " + other);
            }
            for (BetterUiScreen.Hit hit : drawing.hits()) {
                assertTrue(inside(part, hit.area()) || !overlap(part, hit.area()), part + " sticks out of " + hit.area());
            }
        }
        for (int i = 0; i < drawing.hits().size(); i++) {
            Rect hit = drawing.hits().get(i).area();
            assertTrue(inside(hit, content), hit + " leaves the content");
            for (BetterUiScreen.Hit other : drawing.hits().subList(i + 1, drawing.hits().size())) {
                assertFalse(overlap(hit, other.area()), hit + " overlaps " + other.area());
            }
        }
    }

    @Test
    void groupsNearestToACapComeFirst() {
        List<Group> groups = groups("""
                {"name":"Free","count":900,"limit":-1,"teamCount":900,"teamLimit":-1},
                {"name":"Half","count":4,"limit":8,"teamCount":4,"teamLimit":16},
                {"name":"Unused ban","count":0,"limit":0,"teamCount":0,"teamLimit":0},
                {"name":"Team full","count":1,"limit":8,"teamCount":16,"teamLimit":16},
                {"name":"Empty","count":0,"limit":8,"teamCount":0,"teamLimit":16}""");

        assertEquals(List.of("Team full", "Unused ban", "Half", "Empty", "Free"), groups.stream().map(Group::name).toList());
    }

    @Test
    void equallyUsedGroupsKeepTheServersOrder() {
        List<Group> groups = groups("""
                {"name":"B","count":1,"limit":2},{"name":"A","count":2,"limit":4},{"name":"C","count":4,"limit":8}""");

        assertEquals(List.of("B", "A", "C"), groups.stream().map(Group::name).toList());
    }

    @Test
    void groupsWithTheSameNameStayApart() {
        List<Group> groups = groups("{\"name\":\"Machines\",\"count\":1,\"limit\":2},{\"name\":\"Machines\",\"count\":0,\"limit\":2}");

        assertEquals(2, groups.stream().map(Group::key).distinct().count());
    }

    @ParameterizedTest(name = "{0} of {1}")
    @CsvSource({"0, 8, false", "7, 8, false", "8, 8, true", "9, 8, true", "0, 0, true", "3, 0, true", "500, -1, false"})
    void onlyBlockedUsageTurnsRed(int used, int limit, boolean blocked) {
        Usage usage = new Usage("You", used, limit);

        assertEquals(blocked ? UiPalette.RED : UiPalette.TEXT, usage.color(UiPalette.TEXT));
        assertEquals(blocked ? UiPalette.RED : UiPalette.CYAN, usage.color(UiPalette.CYAN));
    }

    @ParameterizedTest(name = "{0} of {1}, team {2} of {3}")
    @CsvSource({
        "5, 8, 5, 16, ''",
        "6, 8, 6, 16, 2 left",
        "5, 8, 15, 16, 1 left",
        "8, 8, 8, 16, Full",
        "5, 8, 16, 16, Full",
        "0, 0, 0, 0, Not allowed",
        "500, -1, 500, -1, ''"
    })
    void theListNamesWhatNeedsAttention(int count, int limit, int teamCount, int teamLimit, String tag) throws Exception {
        String group = "{\"name\":\"Hoppers\",\"count\":%d,\"limit\":%d,\"teamCount\":%d,\"teamLimit\":%d,\"placed\":[]}"
                .formatted(count, limit, teamCount, teamLimit);

        assertEquals(tag, groups(group).getFirst().tag());
        assertTrue(draw(groupsJson(group), 364, 162).shows(tag));
    }

    @ParameterizedTest(name = "{0} of {1}")
    @CsvSource({"5, 8, You 5/8, 5 / 8", "5, -1, You 5, '5, no limit'", "0, 0, You 0/0, Not allowed", "2, 0, You 2/0, 2 / 0"})
    void usageNamesItsLimit(int used, int limit, String brief, String text) {
        Usage usage = new Usage("You", used, limit);

        assertEquals(brief, usage.brief());
        assertEquals(text, usage.text());
    }

    @ParameterizedTest(name = "{4}")
    @CsvSource({
        "5, 8, 11, 16, 3 more can be placed",
        "5, 8, 15, 16, 1 more can be placed",
        "8, 8, 11, 16, Your limit is reached",
        "5, 8, 16, 16, Your team's limit is reached",
        "0, 0, 0, 0, Cannot be placed on this server",
        "5, -1, 5, -1, No limit",
        "5, -1, 15, 16, 1 more can be placed"
    })
    void theStatusNamesTheNearestCap(int count, int limit, int teamCount, int teamLimit, String status) {
        assertEquals(status, groups("{\"name\":\"Hoppers\",\"count\":%d,\"limit\":%d,\"teamCount\":%d,\"teamLimit\":%d}"
                .formatted(count, limit, teamCount, teamLimit)).getFirst().status());
    }

    @Test
    void anUnusedBanIsStatedOncePerPane() throws Exception {
        String ban = "{\"name\":\"Spawners\",\"count\":0,\"limit\":0,\"teamCount\":0,\"teamLimit\":0,\"placed\":[]}";
        Drawing drawing = draw(groupsJson(ban), 660, 350);

        assertEquals(List.of("Spawners", "Not allowed", "Spawners", "Cannot be placed on this server"),
                drawing.canvas().texts.stream().map(Text::value).filter(text -> !text.isEmpty()).toList());
        assertEquals(List.of(), drawing.canvas().bars);

        Drawing older = draw(groupsJson(ban.replace(",\"placed\":[]", "")), 660, 350);
        assertEquals(1, older.count("Not allowed"));
        assertEquals(1, older.count("Open Limits Menu"));
        assertEquals(List.of(), older.canvas().bars);

        draw(groupsJson("{\"name\":\"Hoppers\",\"count\":9,\"limit\":8}," + ban), 660, 350).click("Hoppers");
        Drawing other = redraw();
        assertEquals(0, other.count("Cannot be placed on this server"));
        other.click("Not allowed");
        assertEquals(1, redraw().count("Cannot be placed on this server"));
    }

    @ParameterizedTest(name = "{0} of {1}, team {2} of {3}")
    @CsvSource({"0, 0, 2, 16, You 0/0, Team 2/16", "0, 0, 0, 16, You 0/0, Team 0/16", "0, 0, 0, -1, You 0/0, Team 0", "0, 0, 1, 0, You 0/0, Team 1/0"})
    void aBanWithUsageOrAnotherScopeKeepsItsNumbers(int count, int limit, int teamCount, int teamLimit, String own, String team) throws Exception {
        Drawing drawing = draw(groupsJson("{\"name\":\"Spawners\",\"count\":%d,\"limit\":%d,\"teamCount\":%d,\"teamLimit\":%d,\"placed\":[{\"x\":1,\"y\":2,\"z\":3}]}"
                .formatted(count, limit, teamCount, teamLimit)), 660, 350);

        assertEquals(1, drawing.count(own));
        assertEquals(1, drawing.count(team));
        assertTrue(drawing.shows("1, 2, 3"));
        assertFalse(drawing.canvas().bars.isEmpty());
        assertFalse(groups("{\"name\":\"Spawners\",\"count\":%d,\"limit\":%d,\"teamCount\":%d,\"teamLimit\":%d,\"placed\":[]}"
                .formatted(count, limit, teamCount, teamLimit)).getFirst().isUnusedBan());
    }

    @Test
    void placedBlocksTellWhereTheyAre() {
        Block near = new Block("minecraft:overworld", 120, 64, -340, OptionalDouble.of(37), "Ally");
        Block far = new Block("minecraft:the_nether", 8, 70, 9, OptionalDouble.empty(), "");

        assertEquals("120, 64, -340", near.position());
        assertEquals("37 blocks · Ally", near.where());
        assertEquals("1 block", new Block("minecraft:overworld", 0, 0, 0, OptionalDouble.of(1), "").where());
        assertEquals("The Nether", far.where());
        assertEquals("minecraft:overworld 120 64 -340", near.argument());
        assertTrue(near.canHighlight());
        assertFalse(far.canHighlight());
    }

    @Test
    void entriesWithoutCoordinatesAreNotListed() {
        Group group = groups("{\"name\":\"Hoppers\",\"count\":2,\"limit\":8,\"placed\":[{\"x\":1,\"y\":2},{\"x\":1,\"y\":2,\"z\":3}]}").getFirst();

        assertEquals(List.of("1, 2, 3"), group.placed().stream().map(Block::position).toList());
        assertNull(groups("{\"name\":\"Hoppers\",\"count\":2,\"limit\":8}").getFirst().placed());
    }

    @Test
    void aCappedListOfPositionsNamesTheTotal() {
        Group partial = groups("{\"name\":\"H\",\"count\":2,\"limit\":9,\"teamCount\":3,\"teamLimit\":9,\"placed\":[{\"x\":1,\"y\":2,\"z\":3}]}").getFirst();
        Group complete = groups("{\"name\":\"H\",\"count\":1,\"limit\":9,\"teamCount\":1,\"teamLimit\":9,\"placed\":[{\"x\":1,\"y\":2,\"z\":3}]}").getFirst();
        Group unlisted = groups("{\"name\":\"H\",\"count\":2,\"limit\":9,\"teamCount\":3,\"teamLimit\":9,\"placed\":[]}").getFirst();
        Group empty = groups("{\"name\":\"H\",\"count\":0,\"limit\":9,\"teamCount\":0,\"teamLimit\":9,\"placed\":[]}").getFirst();

        assertEquals("Nearest blocks 1 of 3", partial.blocksTitle() + " " + partial.blocksCount());
        assertEquals("Placed blocks 1", complete.blocksTitle() + " " + complete.blocksCount());
        assertEquals("Positions are not available", unlisted.blocksNotice());
        assertEquals("No blocks placed", empty.blocksNotice());
    }

    @Test
    void everyBlockIsOnExactlyOnePage() {
        List<Integer> blocks = IntStream.range(0, 512).boxed().toList();
        for (int room : new int[] {10, 60, 160, 268}) {
            int perPage = LimitsView.blocksPerPage(room, blocks.size());
            List<Integer> shown = IntStream.range(0, LimitsView.pages(blocks.size(), perPage)).boxed()
                    .flatMap(page -> LimitsView.page(blocks, page, perPage).stream()).toList();
            assertEquals(blocks, shown);
        }
        assertEquals(1, LimitsView.pages(0, 4));
    }

    @Test
    void allGroupsCanBeReachedAndSelected() throws Exception {
        String json = many(9, 0);
        Drawing first = draw(json, 660, 350);
        assertTrue(first.shows("1 / 2"));
        assertEquals(2, first.count("Group 0"));
        assertEquals(1, first.count("Group 1"));
        assertFalse(first.shows("Group 6"));

        first.click("Group 1");
        Drawing selected = redraw();
        assertEquals(1, selected.count("Group 0"));
        assertEquals(2, selected.count("Group 1"));

        selected.click("Next");
        Drawing second = redraw();
        assertTrue(second.shows("2 / 2"));
        assertTrue(second.shows("Group 8"));
        assertEquals(1, second.count("Group 1"));
    }

    @Test
    void aRefreshKeepsTheSelectionWhileGroupsMove() throws Exception {
        draw(groupsJson("{\"name\":\"A\",\"count\":7,\"limit\":8},{\"name\":\"B\",\"count\":1,\"limit\":8}"), 660, 350).click("B");
        assertEquals(2, redraw().count("B"));

        assertEquals(2, draw(groupsJson("{\"name\":\"A\",\"count\":1,\"limit\":8},{\"name\":\"B\",\"count\":8,\"limit\":8}"), 660, 350).count("B"));
        assertEquals(2, draw(groupsJson("{\"name\":\"A\",\"count\":1,\"limit\":8}"), 660, 350).count("A"));
    }

    @Test
    void blockPagesFollowTheSelectionAndShrinkWithTheList() throws Exception {
        Drawing drawing = draw(many(2, 40), 660, 350);
        assertTrue(drawing.shows("0, 64, 0"));
        drawing.click("Next");
        Drawing second = redraw();
        assertFalse(second.shows("0, 64, 0"));

        second.click("Group 1");
        assertTrue(redraw().shows("0, 64, 0"));

        redraw().click("Next");
        assertTrue(draw(many(2, 1), 660, 350).shows("0, 64, 0"));
    }

    @Test
    void highlightSendsThePositionOfTheBlockAndShowsTheWorld() throws Exception {
        Drawing drawing = draw(groupsJson("""
                {"name":"Hoppers","count":2,"limit":8,"placed":[
                {"x":120,"y":64,"z":-340,"dimension":"minecraft:overworld","distance":37},
                {"x":8,"y":70,"z":9,"dimension":"minecraft:the_nether"}]}"""), 660, 350);
        assertEquals(2, drawing.count("Highlight"));

        Rect other = drawing.canvas().texts.stream().filter(text -> text.value().equals("Highlight")).skip(1).findFirst().orElseThrow().area();
        assertEquals(Optional.empty(), BetterUiScreen.hitAt(drawing.hits(), other.x() + 5, other.y() + 4));

        drawing.click("Highlight");
        assertEquals(List.of(new UiActionPayload("limits_highlight", "minecraft:overworld 120 64 -340"), "closed"), EVENTS);
    }

    @Test
    void olderServersStillShowTheirUsage() throws Exception {
        Drawing drawing = draw(OLD, 660, 350);

        assertTrue(drawing.canvas().icons.isEmpty());
        assertTrue(drawing.shows("You 5/8"));
        assertTrue(drawing.shows("Your limit is reached"));
        assertTrue(drawing.shows("Positions are not available"));
        assertFalse(drawing.canvas().texts.stream().anyMatch(text -> text.value().startsWith("Team")));
    }

    @Test
    void withoutPositionsTheLimitsMenuIsStillInReach() throws Exception {
        Drawing old = draw(OLD, 660, 350);
        old.click("Open Limits Menu");
        assertEquals(List.of(new UiActionPayload("menu", "block_limits")), EVENTS);

        menuAvailable = false;
        Drawing unavailable = redraw();
        Rect button = unavailable.canvas().texts.stream().filter(text -> text.value().equals("Open Limits Menu")).findFirst().orElseThrow().area();
        assertEquals(Optional.empty(), BetterUiScreen.hitAt(unavailable.hits(), button.x() + 5, button.y() + 4));
    }

    @ParameterizedTest(name = "{0} of {1}")
    @CsvSource({"0, 0, false", "3, 3, false", "0, 5, true", "3, 5, true", "40, 512, true"})
    void theLimitsMenuListsTheBlocksThatTheSnapshotLeavesOut(int listed, int placed, boolean expected) throws Exception {
        for (int[] size : new int[][] {{660, 350}, {544, 238}, {364, 162}}) {
            Drawing drawing = draw(many(1, listed, placed), size[0], size[1]);
            assertEquals(expected ? 1 : 0, drawing.count("Open Limits Menu"));
            assertEquals(listed > 0, drawing.shows("0, 64, 0"));
            if (expected) {
                EVENTS.clear();
                drawing.click("Open Limits Menu");
                assertEquals(List.of(new UiActionPayload("menu", "block_limits")), EVENTS);
            }
        }
    }

    @Test
    void blocksOutOfReachSayWhyTheyCannotBeHighlighted() throws Exception {
        Drawing drawing = draw(groupsJson("""
                {"name":"Hoppers","count":2,"limit":8,"placed":[
                {"x":1,"y":64,"z":1,"dimension":"minecraft:overworld","distance":256},
                {"x":2,"y":64,"z":2,"dimension":"minecraft:overworld","distance":257,"owner":"Ally"}]}"""), 660, 350);

        assertEquals(1, drawing.count("Highlight"));
        assertEquals(1, drawing.count("256 blocks"));
        assertEquals(1, drawing.count("257 blocks (max 256) · Ally"));
        Rect tooFar = drawing.canvas().texts.stream().filter(text -> text.value().equals("Too far")).findFirst().orElseThrow().area();
        assertEquals(Optional.empty(), BetterUiScreen.hitAt(drawing.hits(), tooFar.x() + 5, tooFar.y() + 4));

        drawing.click("Highlight");
        assertEquals(List.of(new UiActionPayload("limits_highlight", "minecraft:overworld 1 64 1"), "closed"), EVENTS);
    }

    @Test
    void missingLimitsAreExplained() throws Exception {
        assertTrue(draw("{}", 660, 350).shows("Not available on this server"));
        assertTrue(draw("{\"limits\":{\"groups\":[]}}", 660, 350).shows("No blocks are limited on this server"));
    }

    private static String many(int groups, int blocks) {
        return many(groups, blocks, blocks);
    }

    private static String many(int groups, int blocks, int teamCount) {
        JsonArray list = new JsonArray();
        for (int i = 0; i < groups; i++) {
            JsonObject group = new JsonObject();
            group.addProperty("name", "Group " + i + (i % 3 == 2 ? " with a name that is far too long for its row" : ""));
            group.addProperty("count", 9 - i);
            group.addProperty("limit", i == 8 ? -1 : 10);
            group.addProperty("teamCount", teamCount);
            group.addProperty("teamLimit", i == 8 ? -1 : 1000);
            group.addProperty("icon", "minecraft:hopper");
            JsonArray placed = new JsonArray();
            for (int block = 0; block < blocks; block++) {
                JsonObject row = new JsonObject();
                row.addProperty("x", block * 1_000_000);
                row.addProperty("y", 64);
                row.addProperty("z", block * -1_000_000);
                row.addProperty("dimension", block % 2 == 0 ? "minecraft:overworld" : "allthemodium:the_other_with_a_long_name");
                if (block % 2 == 0) {
                    row.addProperty("distance", block * 1000);
                }
                row.addProperty("owner", "PlayerNameOf16Ch");
                placed.add(row);
            }
            group.add("placed", placed);
            list.add(group);
        }
        JsonObject limits = new JsonObject();
        limits.add("groups", list);
        JsonObject root = new JsonObject();
        root.add("limits", limits);
        return root.toString();
    }

    private static String groupsJson(String groups) {
        return "{\"limits\":{\"groups\":[" + groups + "]}}";
    }

    private static List<Group> groups(String groups) {
        return LimitsView.groups(JsonParser.parseString(groupsJson(groups)).getAsJsonObject().getAsJsonObject("limits"));
    }

    private Drawing draw(String json, int width, int height) throws Exception {
        root = JsonParser.parseString(json).getAsJsonObject();
        this.width = width;
        this.height = height;
        return redraw();
    }

    @SuppressWarnings("unchecked")
    private Drawing redraw() throws Exception {
        Canvas canvas = new Canvas();
        // An unclipped viewport keeps clicks in the same coordinates as the drawing.
        Rect everything = new Rect(0, 0, width, 10_000);
        set(BetterUiScreen.class, screen, "layout", new HubLayout(everything, everything, new Rect(0, 0, 0, 0), width));
        set(BetterUiScreen.class, screen, "graphics", canvas);
        List<BetterUiScreen.Hit> hits = (List<BetterUiScreen.Hit>) field(BetterUiScreen.class, "hits").get(screen);
        hits.clear();
        int drawn = view.draw(screen, root, width, height);
        return new Drawing(canvas, List.copyOf(hits), drawn);
    }

    private static boolean inside(Rect part, Rect area) {
        return part.x() >= area.x() && part.y() >= area.y() && part.right() <= area.right() && part.bottom() <= area.bottom();
    }

    private static boolean overlap(Rect one, Rect other) {
        return one.x() < other.right() && other.x() < one.right() && one.y() < other.bottom() && other.y() < one.bottom();
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        return type.cast(((Unsafe) field(Unsafe.class, "theUnsafe").get(null)).allocateInstance(type));
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void set(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
        field(owner, name).set(target, value);
    }

    private record Text(String value, Rect area) {
    }

    private record Drawing(Canvas canvas, List<BetterUiScreen.Hit> hits, int height) {
        private long count(String value) {
            return canvas.texts.stream().filter(text -> text.value().equals(value)).count();
        }

        private boolean shows(String value) {
            return canvas.texts.stream().anyMatch(text -> text.value().startsWith(value));
        }

        private void click(String value) {
            Rect area = canvas.texts.stream().filter(text -> text.value().equals(value)).findFirst().orElseThrow().area();
            BetterUiScreen.hitAt(hits, area.x() + area.width() / 2.0, area.y() + area.height() / 2.0).orElseThrow().action().run();
        }
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Text> texts = new ArrayList<>();
        private final List<Rect> bars = new ArrayList<>();
        private final List<Rect> icons = new ArrayList<>();

        private Canvas() {
            super(Minecraft.getInstance(), null);
        }

        @Override
        public void fill(int minX, int minY, int maxX, int maxY, int color) {
            if (color == UiPalette.BACKDROP) {
                bars.add(new Rect(minX, minY, maxX - minX, maxY - minY));
            }
        }

        @Override
        public void fillGradient(int minX, int minY, int maxX, int maxY, int from, int to) {
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            texts.add(new Text(text, new Rect(x, y, font.width(text), TEXT_HEIGHT)));
            return 0;
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
            Matrix4f pose = pose().last().pose();
            icons.add(new Rect((int) pose.m30(), (int) pose.m31(), (int) (16 * pose.m00()), (int) (16 * pose.m11())));
        }
    }

    private static final class Connection extends ClientPacketListener {
        private Connection() {
            super(null, null, null);
        }

        @Override
        public CommandDispatcher<SharedSuggestionProvider> getCommands() {
            CommandDispatcher<SharedSuggestionProvider> commands = new CommandDispatcher<>();
            if (menuAvailable) {
                commands.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("limits").executes(context -> 1));
            }
            return commands;
        }

        @Override
        public boolean hasChannel(ResourceLocation payloadId) {
            return true;
        }

        @Override
        public void send(Packet<?> packet) {
            EVENTS.add(((ServerboundCustomPayloadPacket) packet).payload());
        }
    }
}
