package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.LimitsView.Block;
import com.senne.betterui.LimitsView.Group;
import com.senne.betterui.LimitsView.Layout;
import com.senne.betterui.LimitsView.Pane;
import com.senne.betterui.LimitsView.Usage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Random;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import sun.misc.Unsafe;

class LimitsViewTest {
    private static final String OLD = """
            {"limits":{"groups":[{"name":"Hoppers","count":5,"limit":8},{"name":"Spawners","count":2,"limit":2}]}}""";
    private static final String HOPPERS = """
            {"name":"Hoppers","count":3,"limit":4,"teamCount":3,"teamLimit":-1,"icon":"minecraft:hopper","placed":[
            {"x":120,"y":64,"z":-340,"dimension":"minecraft:overworld","distance":56,"owner":"Ally"},
            {"x":204,"y":70,"z":-360,"dimension":"minecraft:overworld","distance":61,"owner":"Steve"},
            {"x":216,"y":12,"z":-260,"dimension":"minecraft:overworld","distance":64,"owner":"Steve"}]}""";
    private static final String FURNACES = """
            {"name":"Furnaces","count":2,"limit":8,"teamCount":2,"teamLimit":16,"icon":"minecraft:furnace"}""";
    private static final String BEACONS = """
            {"name":"Beacons","count":0,"limit":1,"teamCount":0,"teamLimit":2,"icon":"minecraft:beacon","placed":[]}""";
    private static final String SPAWNERS = """
            {"name":"Spawners","count":0,"limit":0,"teamCount":0,"teamLimit":0,"icon":"minecraft:spawner","placed":[]}""";
    private static final String SKETCH = groupsJson(HOPPERS + "," + FURNACES + "," + BEACONS + "," + SPAWNERS);
    private static final String ELSEWHERE = groupsJson("""
            {"name":"Hoppers","count":2,"limit":8,"icon":"minecraft:hopper","placed":[
            {"x":120,"y":64,"z":-340,"dimension":"minecraft:overworld","distance":37,"owner":"Ally"},
            {"x":8,"y":70,"z":9,"dimension":"minecraft:the_nether","owner":"Steve"}]}""");
    private static final String ODD = groupsJson("""
            {"name":"Free","count":900,"limit":-1,"teamCount":123456789,"teamLimit":-1,"icon":"minecraft:chest","placed":[]},
            {"name":"Over","count":11,"limit":9,"teamCount":11,"teamLimit":-1,"icon":"minecraft:hopper","placed":[]},
            {"name":"Forbidden here but still placed by somebody","count":3,"limit":0,"teamCount":123456,"teamLimit":0,"icon":"minecraft:tnt"},
            {"name":"Huge","count":987654321,"limit":999999999,"teamCount":987654321,"teamLimit":2147483647,"icon":"no icon"},
            {"name":"Only the team","teamCount":15,"teamLimit":16,"icon":"nothing:here"},{"name":"Nothing known"},{},
            {"name":"Forty","count":39,"limit":40,"icon":"minecraft:item_frame","placed":[{"x":1,"y":2,"z":3}]}""");
    private static final int DEFAULT_ADVANCE = 6;
    private static final int MODERN_ADVANCE = 5;
    private static final Font MODERN = ViewCanvas.font(new Glyphs());
    private static final List<String> SPOKEN = new ArrayList<>();

    @BeforeAll
    static void startClient() throws Exception {
        HubPage.startClient();
        Unsafe unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        field(Minecraft.class, "narrator").set(Minecraft.getInstance(), unsafe.allocateInstance(Narrator.class));
    }

    @AfterAll
    static void stopClient() throws Exception {
        HubPage.stopClient();
    }

    @BeforeEach
    void forget() {
        SPOKEN.clear();
        Motion.enabled = () -> false;
    }

    @AfterEach
    void stopMoving() {
        Motion.reset();
        Motion.enabled = ChatConfig::menuAnimations;
    }

    static Stream<Arguments> screens() {
        return Stream.of(arguments(960, 540), arguments(667, 393), arguments(480, 270), arguments(427, 240), arguments(320, 240), arguments(160, 120));
    }

    static Stream<Arguments> drawings() {
        List<String> snapshots = List.of(SKETCH, many(9, 40, 512), many(3, 2), many(1, 0), OLD, ELSEWHERE, ODD,
                groupsJson(SPAWNERS), "{}", "{\"limits\":{\"groups\":[]}}");
        return screens().flatMap(screen -> IntStream.range(0, snapshots.size())
                .mapToObj(i -> arguments(screen.get()[0], screen.get()[1], i, snapshots.get(i))));
    }

    static Stream<Arguments> positions() {
        int[][] sizes = {{660, 350}, {551, 271}, {364, 172}, {340, 189}, {264, 150}, {204, 70}};
        List<int[]> positions = List.of(new int[] {120, 64, -340}, new int[] {-25000, 319, -25000}, new int[] {-29999984, 319, -29999984});
        return Stream.of(sizes).flatMap(size -> Stream.of(DEFAULT_ADVANCE, MODERN_ADVANCE).flatMap(advance -> positions.stream()
                .map(at -> arguments(size[0], size[1], advance, at[0], at[1], at[2]))));
    }

    @Test
    void theLargestModalShowsFourGroupsNextToTheSelectedOne() {
        Layout layout = Layout.of(660, 350, 9);

        assertEquals(new Rect(0, 0, 338, 322), layout.list());
        assertEquals(new Rect(346, 0, 314, 322), layout.detail());
        assertEquals(PageFrame.of(new Rect(0, 0, 660, 350)).pager(), layout.pager());
        assertEquals(4, layout.rows());
        assertEquals(77, layout.rowHeight());
        assertEquals(350, layout.height());
        assertEquals(78, Layout.of(660, 350, 4).rowHeight());
        assertNull(Layout.of(660, 350, 4).pager());

        Pane pane = Pane.of(layout.detail());
        assertEquals(new Rect(358, 26, 190, 190), pane.map());
        assertEquals(new Rect(556, 26, 92, 190), pane.blocks());
        assertEquals(3, pane.perPage());
    }

    @Test
    void compactModalsKeepBothPanesAndOnlyTheSmallestScrolls() {
        assertEquals(271, Layout.of(551, 271, 9).height());
        assertEquals(4, Layout.of(551, 271, 9).rows());
        assertEquals(238, Layout.of(544, 238, 9).height());
        assertEquals(238, Layout.of(544, 238, 3).height());

        Layout small = Layout.of(364, 162, 9);
        assertEquals(209, small.height());
        assertEquals(new Rect(0, 0, 156, 189), small.list());
        assertEquals(new Rect(164, 0, 200, 189), small.detail());
        assertEquals(3, small.rows());
        assertEquals(2, Pane.of(small.detail()).perPage());
    }

    @Test
    void aNarrowScreenStacksThePanes() {
        Layout layout = Layout.of(264, 150, 2);

        assertEquals(new Rect(0, 0, 264, 112), layout.list());
        assertEquals(new Rect(0, 120, 264, LimitsView.MIN_DETAIL), layout.detail());
        assertEquals(layout.detail().bottom(), layout.height());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void panesStayInsideTheContentWithoutOverlap(int width, int height) {
        HubLayout modal = HubLayout.of(width, height);
        int content = modal.contentWidth();
        int visible = modal.viewport().height();
        for (int groups : new int[] {1, 2, 3, 4, 5, 40}) {
            Layout layout = Layout.of(content, visible, groups);
            Rect list = layout.list();
            Rect detail = layout.detail();

            assertTrue(layout.height() >= visible, "the view leaves space unused");
            assertTrue(list.x() >= 0 && list.right() <= content && list.bottom() <= layout.height(), list + " leaves the content");
            assertTrue(detail.x() >= 0 && detail.right() <= content && detail.bottom() <= layout.height(), detail + " leaves the content");
            assertTrue(detail.x() - list.right() >= LimitsView.GAP || detail.y() - list.bottom() >= LimitsView.GAP, "the panes overlap");
            assertTrue(layout.rowHeight() >= LimitsView.MIN_ROW);
            int rows = Math.min(groups, layout.rows());
            assertEquals(groups > layout.rows(), layout.pager() != null);
            if (layout.pager() != null) {
                assertTrue(layout.pager().right() == content && layout.pager().y() >= list.bottom(), layout.pager() + " is not at the bottom right");
            }
            assertTrue(rows * (layout.rowHeight() + LimitsView.ROW_GAP) - LimitsView.ROW_GAP <= list.height(), "rows leave the list");
        }
    }

    @Test
    void theMapIsSquareAndLeavesRoomForItsBlocksAtEverySize() {
        for (int width : new int[] {200, 264, 299, 300, 314, 340}) {
            for (int height : new int[] {LimitsView.MIN_DETAIL, 197, 238, 271, 350}) {
                Rect area = new Rect(7, 5, width, height);
                Pane pane = Pane.of(area);

                assertTrue(pane.map().width() == pane.map().height() && pane.map().width() >= 90 && pane.map().width() <= LimitsView.MAP, pane.toString());
                assertTrue(pane.blocks().x() - pane.map().right() == LimitsView.GAP && pane.blocks().right() == area.right() - pane.pad(), pane.toString());
                assertTrue(pane.blocks().width() >= 84 && pane.blockRow() >= LimitsView.BLOCK_ROW, pane.toString());
                assertTrue(pane.blocks().bottom() + 6 + 17 + 8 + 32 <= area.bottom(), pane + " leaves " + area);
            }
        }
    }

    @ParameterizedTest(name = "{0}x{1} snapshot {2}")
    @MethodSource("drawings")
    void nothingOverlapsOrLeavesTheContent(int width, int height, int snapshot, String json) {
        HubPage page = HubPage.window(Tab.LIMITS, width, height).show(json);

        assertTrue(page.content().height() >= page.visible().height());
        page.canvas().assertInside(page.content());
        page.canvas().assertTextsApart();
        List<HubPage.Target> targets = page.targets();
        for (int i = 0; i < targets.size(); i++) {
            Rect area = targets.get(i).area();
            assertEquals(area, area.intersect(page.content()), targets.get(i) + " leaves the content");
            for (HubPage.Target other : targets.subList(i + 1, targets.size())) {
                Rect both = area.intersect(other.area());
                assertTrue(both.width() == 0 || both.height() == 0, targets.get(i) + " overlaps " + other);
            }
            for (ViewCanvas.Text text : page.canvas().texts) {
                Rect both = text.area().intersect(area);
                assertTrue(both.width() == 0 || both.height() == 0 || both.equals(text.area()), text + " sticks out of " + targets.get(i));
            }
        }
    }

    @ParameterizedTest(name = "{0}x{1} snapshot {2}")
    @MethodSource("drawings")
    void everyTargetCanBeReachedByMouse(int width, int height, int snapshot, String json) {
        HubPage page = HubPage.window(Tab.LIMITS, width, height).show(json);

        for (HubPage.Target target : page.targets()) {
            // A window smaller than the game allows cuts off the right side of every tab.
            if (target.area().x() + target.area().width() / 2 >= page.visible().right()) {
                assertTrue(width < 320 && page.visible().width() < HubLayout.MIN_CONTENT_WIDTH, target + " is out of reach");
                continue;
            }
            page.point(target.area());
            assertEquals(target.label(), page.hovered().orElseThrow().label());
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

        assertEquals(List.of("Team full", "Half", "Empty", "Unused ban", "Free"), groups.stream().map(Group::name).toList());
    }

    @Test
    void equallyUsedGroupsKeepTheServersOrder() {
        List<Group> groups = groups("""
                {"name":"B","count":1,"limit":2},{"name":"A","count":2,"limit":4},{"name":"C","count":4,"limit":8}""");

        assertEquals(List.of("B", "A", "C"), groups.stream().map(Group::name).toList());
    }

    @Test
    void groupsWithTheSameNameStayApart() {
        String machines = "{\"name\":\"Machines\",\"count\":1,\"limit\":2},{\"name\":\"Machines\",\"count\":0,\"limit\":2}";
        assertEquals(2, groups(machines).stream().map(Group::key).distinct().count());

        HubPage page = page(groupsJson(machines));
        List<HubPage.Target> cards = page.targets().stream().filter(target -> target.label().equals("Machines")).toList();
        page.click(cards.get(1));
        assertEquals(List.of(false, true), page.targets().stream().filter(target -> target.label().equals("Machines"))
                .map(target -> target.tip().contains("Selected")).toList());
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
        "5, 8, 5, 16, 3 left, GREEN",
        "6, 8, 6, 16, 2 left, ORANGE",
        "0, 1, 0, 2, 1 left, GREEN",
        "5, 8, 15, 16, 1 left, ORANGE",
        "8, 8, 8, 16, Full, RED",
        "5, 8, 16, 16, Full, RED",
        "11, 9, 11, 16, 2 too many, RED",
        "500, -1, 500, -1, No limit, MUTED"
    })
    void theCardNamesWhatIsLeft(int count, int limit, int teamCount, int teamLimit, String tag, String color) throws Exception {
        String group = "{\"name\":\"Hoppers\",\"count\":%d,\"limit\":%d,\"teamCount\":%d,\"teamLimit\":%d,\"placed\":[]}"
                .formatted(count, limit, teamCount, teamLimit);

        assertEquals(tag, groups(group).getFirst().tag());
        for (int[] size : new int[][] {{660, 350}, {364, 162}}) {
            assertEquals(field(UiPalette.class, color).get(null), page(groupsJson(group), size[0], size[1]).canvas().color(tag));
        }
    }

    @ParameterizedTest(name = "{0} {1} of {2}")
    @CsvSource({
        "You, 5, 8, You placed 5 of 8, You 5 of 8, You 5/8",
        "You, 5, -1, You placed 5, You 5, You 5",
        "You, 2, 0, You placed 2 of 0, You 2 of 0, You 2/0",
        "Team, 5, 8, Team 5 of 8, Team 5/8,",
        "Team, 5, -1, Team 5, Team 5,"
    })
    void usageNamesItsLimit(String label, int used, int limit, String longest, String shorter, String shortest) {
        assertEquals(Stream.of(longest, shorter, shortest).filter(text -> text != null).toList(), new Usage(label, used, limit).texts());
    }

    @ParameterizedTest(name = "{4}")
    @CsvSource({
        "5, 8, 11, 16, 3 more can be placed",
        "7, 8, 11, 16, One more and you are full",
        "5, 8, 15, 16, One more and your team is full",
        "8, 8, 11, 16, Your limit is reached",
        "5, 8, 16, 16, Your team's limit is reached",
        "0, 0, 0, 0, Cannot be placed on this server",
        "5, -1, 5, -1, No limit",
        "5, -1, 14, 16, 2 more can be placed"
    })
    void theStatusNamesTheNearestCap(int count, int limit, int teamCount, int teamLimit, String status) {
        String group = "{\"name\":\"Hoppers\",\"count\":%d,\"limit\":%d,\"teamCount\":%d,\"teamLimit\":%d}".formatted(count, limit, teamCount, teamLimit);

        assertEquals(status, groups(group).getFirst().status());
        assertTrue(page(groupsJson(group)).canvas().shows(status));
    }

    @ParameterizedTest(name = "{0} of {1}, team {2} of {3}")
    @CsvSource({
        "3, 4, 3, 16, Break one of yours to free a place",
        "4, 4, 4, 16, Break one of yours to free a place",
        "6, 4, 6, 16, Break 3 of yours to free a place",
        "1, 4, 16, 16, Break one to free a place",
        "1, 4, 18, 16, Break 3 to free a place",
        "5, 8, 5, 16, You placed 5 of 8 · Team 5 of 16",
        "0, 1, 0, 2, You placed 0 of 1 · Team 0 of 2",
        "2, 0, 2, 0, You placed 2 of 0 · Team 2 of 0",
        "9, -1, 9, -1, You placed 9 · Team 9"
    })
    void adviceOnlyPromisesAPlaceThatBreakingReallyFrees(int count, int limit, int teamCount, int teamLimit, String note) {
        assertTrue(page(groupsJson("{\"name\":\"Hoppers\",\"count\":%d,\"limit\":%d,\"teamCount\":%d,\"teamLimit\":%d,\"placed\":[]}"
                .formatted(count, limit, teamCount, teamLimit))).canvas().shows(note));
    }

    @Test
    void everyAllowedBlockIsOnePlace() {
        HubPage page = page(SKETCH);

        assertPlaces(page, "Hoppers", 4, 1);
        assertPlaces(page, "Furnaces", 8, 6);
        assertPlaces(page, "Beacons", 1, 1);
        ViewCanvas canvas = page.canvas();
        assertTrue(canvas.shows("You placed 3 of 4") && canvas.shows("Team 3") && canvas.shows("You placed 2 of 8") && canvas.shows("Team 2 of 16"), canvas.joined());
        assertEquals(UiPalette.ORANGE, canvas.color("1 left"));
        assertEquals(UiPalette.GREEN, canvas.color("6 left"));
        assertTrue(canvas.shows("Where are your hoppers?") && canvas.shows("3 placed"), canvas.joined());
        assertTrue(canvas.shows("One more and you are full") && canvas.shows("Break one of yours to free a place"), canvas.joined());
    }

    @Test
    void placesFollowTheTeamOnlyWithoutAnOwnLimit() {
        assertPlaces(page(groupsJson(FURNACES.replace("\"limit\":8", "\"limit\":-1").replace("16", "6"))), "Furnaces", 6, 4);
        assertPlaces(page(groupsJson(FURNACES.replace("\"limit\":8", "\"limit\":-1").replace("16", "-1"))), "Furnaces", 1, 0);
        assertPlaces(page(groupsJson(FURNACES.replace("\"count\":2,\"limit\":8,", "").replace("16", "6"))), "Furnaces", 6, 4);
    }

    @Test
    void aLimitWithMorePlacesThanFitBecomesABar() {
        String many = groupsJson(FURNACES.replace("\"limit\":8", "\"limit\":32"));
        HubPage pieces = page(many);
        Rect card = pieces.target("Furnaces").orElseThrow().area();
        assertPlaces(pieces, "Furnaces", 1, 0);
        assertEquals(2, pieces.canvas().fills.stream().filter(fill -> inside(fill.area(), card) && fill.color() == UiPalette.CYAN && fill.area().height() == 10).count());
        assertEquals(30, pieces.canvas().fills.stream().filter(fill -> inside(fill.area(), card) && fill.color() == UiPalette.BORDER && fill.area().height() == 10).count());

        HubPage bar = page(many.replace("32", "4000"));
        assertEquals(1, bar.canvas().fills.stream().filter(fill -> inside(fill.area(), card) && fill.color() == UiPalette.CYAN && fill.area().height() == 10).count());
        assertEquals(0, bar.canvas().fills.stream().filter(fill -> inside(fill.area(), card) && fill.color() == UiPalette.BORDER && fill.area().height() == 10).count());
    }

    @Test
    void aGroupOverItsLimitHasOnlyRedPlaces() {
        HubPage page = page(groupsJson(FURNACES.replace("\"count\":2", "\"count\":10")));
        Rect card = page.target("Furnaces").orElseThrow().area();

        assertPlaces(page, "Furnaces", 8, 0);
        assertEquals(2 * 8, page.canvas().fills.stream().filter(fill -> inside(fill.area(), card) && fill.color() == UiPalette.RED && fill.area().height() == 1).count());
        assertTrue(page.canvas().shows("2 too many"));
    }

    @Test
    void anUnusedBanIsARedCardWithOneMessage() {
        HubPage page = page(groupsJson(SPAWNERS));

        assertEquals(List.of("Spawners", "Cannot be placed on this server", "Spawners", "Cannot be placed on this server"),
                page.canvas().texts.stream().map(ViewCanvas.Text::value).toList());
        assertEquals(52, page.target("Spawners").orElseThrow().area().height());
        assertTrue(page.canvas().fills.stream().anyMatch(fill -> fill.color() == UiPalette.RED && fill.z() == 200), "No line through the picture");

        HubPage older = page(groupsJson(SPAWNERS.replace(",\"placed\":[]", "")));
        assertTrue(older.canvas().shows("Positions are not available") && older.target(LimitsView.OPEN_MENU).isPresent());
        assertFalse(older.canvas().joined().contains("0 of 0"));

        HubPage other = page(groupsJson(FURNACES.replace("\"count\":2", "\"count\":10") + "," + SPAWNERS));
        assertEquals(1, count(other, "Cannot be placed on this server"));
        other.click("Spawners");
        assertEquals(2, count(other, "Cannot be placed on this server"));
    }

    @ParameterizedTest(name = "{0} of {1}, team {2} of {3}")
    @CsvSource({"0, 0, 2, 16, You placed 0 of 0, Team 2 of 16", "0, 0, 0, 16, You placed 0 of 0, Team 0 of 16", "0, 0, 0, -1, You placed 0 of 0, Team 0",
        "0, 0, 1, 0, You placed 0 of 0, Team 1 of 0"})
    void aBanWithUsageOrAnotherScopeKeepsItsNumbers(int count, int limit, int teamCount, int teamLimit, String own, String team) {
        String numbers = "{\"name\":\"Spawners\",\"count\":%d,\"limit\":%d,\"teamCount\":%d,\"teamLimit\":%d,".formatted(count, limit, teamCount, teamLimit);
        ViewCanvas canvas = page(groupsJson(numbers + "\"placed\":[{\"x\":1,\"y\":2,\"z\":3}]}")).canvas();

        assertTrue(canvas.shows(own) && canvas.shows(team) && canvas.shows("1, 2, 3"), canvas.joined());
        assertTrue(canvas.shows(own + " · " + team), canvas.joined());
        assertFalse(groups(numbers + "\"placed\":[]}").getFirst().isUnusedBan());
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
        assertEquals(List.of("120, 64, -340", "37 blocks · Ally"), near.tip());
        assertEquals(List.of("8, 70, 9", "The Nether", "Go to The Nether to show it"), far.tip());
        assertEquals(List.of("0, 0, 0", "Unknown dimension"), new Block("", 0, 0, 0, OptionalDouble.empty(), "").tip());
    }

    @Test
    void everyBlockHasItsNumberPlaceAndOwner() {
        ViewCanvas canvas = page(SKETCH).canvas();

        for (String text : List.of("1", "56 blocks", "120, 64, -340", "Ally", "2", "61 blocks", "204, 70, -360", "3", "64 blocks", "216, 12, -260")) {
            assertTrue(canvas.shows(text), text + " is missing in: " + canvas.joined());
        }
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("Steve")).count());
        assertEquals(3, canvas.icons(ShopArt.Icon.EYE).size());
    }

    @ParameterizedTest(name = "{0}x{1} letters of {2}: {3}, {4}, {5}")
    @MethodSource("positions")
    void aPositionIsNeverCutAndMovesNothingElse(int width, int height, int advance, int x, int y, int z) throws Exception {
        HubPage page = positionPage(width, height, advance, x, y, z, true);
        String position = x + ", " + y + ", " + z;
        assertEquals(advance, page.font().width("m"));

        // In a low row the second line of a position takes the place of the owner.
        boolean owner = width == 660 || page.canvas().shows(position);
        assertEquals("1 56 blocks " + position + (owner ? " Steve" : ""), rowText(page, "", position));
        assertEquals("2 The Nether " + position + (owner ? " Ally" : "") + " Not here", rowText(page, "Block 2", position));
        page.canvas().assertInside(page.content());
        page.canvas().assertTextsApart();
        for (ViewCanvas.Text text : page.canvas().texts) {
            assertTrue(text.scale() >= 1, text + " is too small to read");
        }

        HubPage shorter = positionPage(width, height, advance, 1, 2, 3, true);
        assertEquals(shorter.targets().stream().map(HubPage.Target::area).toList(), page.targets().stream().map(HubPage.Target::area).toList());
        page.click("Show block 1");
        assertEquals(List.of("limits_highlight:minecraft:overworld " + x + " " + y + " " + z), page.actions());
    }

    @ParameterizedTest(name = "{0}x{1} letters of {2}: {3}, {4}, {5}")
    @MethodSource("positions")
    void aPositionWithoutAnOwnerIsNotCutEither(int width, int height, int advance, int x, int y, int z) throws Exception {
        HubPage page = positionPage(width, height, advance, x, y, z, false);
        String position = x + ", " + y + ", " + z;

        assertEquals("1 56 blocks " + position, rowText(page, "", position));
        assertEquals("2 The Nether " + position + " Not here", rowText(page, "Block 2", position));
        page.canvas().assertInside(page.content());
        page.canvas().assertTextsApart();
        List<HubPage.Target> targets = page.targets();
        for (int i = 0; i < targets.size(); i++) {
            for (HubPage.Target other : targets.subList(i + 1, targets.size())) {
                assertFalse(touch(targets.get(i).area(), other.area()), targets.get(i) + " overlaps " + other);
            }
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"660, 350", "551, 271", "364, 172", "204, 70"})
    void anImpossiblePositionIsLeftToTheTooltip(int width, int height) throws Exception {
        for (int advance : new int[] {DEFAULT_ADVANCE, MODERN_ADVANCE}) {
            HubPage page = positionPage(width, height, advance, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, true);

            assertEquals("1 56 blocks Steve", rowText(page, "", "-2147483648, -2147483648, -2147483648"));
            page.canvas().assertInside(page.content());
            page.canvas().assertTextsApart();
        }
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

        assertEquals(List.of("Nearest 1 of 3", "1 of 3"), partial.blocksCounts());
        assertEquals(List.of("1 placed", "1"), complete.blocksCounts());
        assertEquals("Positions are not available", unlisted.blocksNotice());
        assertEquals("No blocks placed", empty.blocksNotice());
    }

    @ParameterizedTest
    @CsvSource({"Hoppers, Where are your hoppers?", "Mob spawners, Where are your mob spawners?", "AE2 Drives, Where are your AE2 Drives?", "TNT, TNT", "Glass, Glass", "'', Unnamed limit"})
    void onlyAPluralNameBecomesAQuestion(String name, String title) {
        String group = "{\"name\":\"%s\",\"count\":1,\"limit\":9,\"placed\":[%s]}";

        assertTrue(page(groupsJson(group.formatted(name, "{\"x\":1,\"y\":2,\"z\":3}"))).canvas().shows(title));
        assertEquals(1, groups(group.formatted(name, "")).getFirst().titles().size());
    }

    @Test
    void everyBlockIsOnExactlyOnePage() {
        List<Integer> blocks = IntStream.range(0, 512).boxed().toList();
        for (int perPage : new int[] {1, 2, 3}) {
            List<Integer> shown = IntStream.range(0, LimitsView.pages(blocks.size(), perPage)).boxed()
                    .flatMap(page -> LimitsView.page(blocks, page, perPage).stream()).toList();
            assertEquals(blocks, shown);
        }
        assertEquals(1, LimitsView.pages(0, 3));
    }

    @Test
    void allGroupsCanBeReachedAndSelected() {
        HubPage page = page(many(9, 0));
        assertTrue(page.canvas().shows("1 / 3"));
        assertEquals(2, count(page, "Group 0"));
        assertEquals(1, count(page, "Group 1"));
        assertTrue(page.target("Group 4").isEmpty());

        page.click("Group 1");
        assertEquals(1, count(page, "Group 0"));
        assertEquals(2, count(page, "Group 1"));

        page.click("Next limits");
        page.click("Next limits");
        assertTrue(page.canvas().shows("3 / 3"));
        assertTrue(page.target("Group 8 with a name that is far too long for its row").isPresent());
        assertEquals(1, count(page, "Group 1"));

        page.click("Previous limits");
        assertTrue(page.canvas().shows("2 / 3") && page.target("Group 4").isPresent());
    }

    @Test
    void aRefreshKeepsTheSelectionWhileGroupsMove() {
        HubPage page = page(groupsJson("{\"name\":\"A\",\"count\":7,\"limit\":8},{\"name\":\"B\",\"count\":1,\"limit\":8}"));
        page.click("B");
        assertEquals(2, count(page, "B"));

        page.show(groupsJson("{\"name\":\"A\",\"count\":1,\"limit\":8},{\"name\":\"B\",\"count\":8,\"limit\":8}"));
        assertEquals(2, count(page, "B"));
        page.show(groupsJson("{\"name\":\"A\",\"count\":1,\"limit\":8}"));
        assertEquals(2, count(page, "A"));
    }

    @Test
    void blockPagesFollowTheSelectionAndShrinkWithTheList() {
        HubPage page = page(many(2, 40));
        assertTrue(page.canvas().shows("0, 64, 0") && page.canvas().shows("1 / 14"));
        page.click("Next blocks");
        assertFalse(page.canvas().shows("0, 64, 0"));

        page.click("Group 1");
        assertTrue(page.canvas().shows("0, 64, 0"));

        page.click("Next blocks");
        page.show(many(2, 1));
        assertTrue(page.canvas().shows("0, 64, 0"));
        assertTrue(page.target("Next blocks").isEmpty());
    }

    @Test
    void showItSendsThePositionOfTheBlockAndShowsTheWorld() {
        HubPage page = page(ELSEWHERE);
        assertTrue(page.target("Show block 2").isEmpty());
        assertEquals(List.of("8, 70, 9", "The Nether · Steve", "Go to The Nether to show it"), page.target("Block 2").orElseThrow().tip());
        assertTrue(page.canvas().shows("Not here"));

        page.click("Show block 1");
        assertEquals(List.of("limits_highlight:minecraft:overworld 120 64 -340"), page.actions());
        assertTrue(page.closed());
    }

    @Test
    void theSecondPageShowsItsOwnBlocks() {
        String rows = String.join(",", IntStream.rangeClosed(1, 5)
                .mapToObj(i -> "{\"x\":%d,\"y\":64,\"z\":0,\"dimension\":\"minecraft:overworld\",\"distance\":%d}".formatted(i, i)).toList());
        HubPage page = page(groupsJson("{\"name\":\"Hoppers\",\"count\":5,\"limit\":8,\"placed\":[" + rows + "]}"));
        page.click("Next blocks");
        assertTrue(page.target("Show block 3").isEmpty());

        page.click("Show block 2");
        assertEquals(List.of("limits_highlight:minecraft:overworld 5 64 0"), page.actions());
    }

    @Test
    void withoutAMapTheDimensionOfTheBlocksIsNamed() {
        String nether = ELSEWHERE.replace("\"dimension\":\"minecraft:overworld\",\"distance\":37,", "\"dimension\":\"minecraft:the_nether\",");
        assertEquals(3, count(page(nether), "The Nether"));
        assertTrue(page(nether).canvas().shows("No map from here"));

        assertTrue(page(ELSEWHERE.replace("\"dimension\":\"minecraft:overworld\",\"distance\":37,", "\"dimension\":\"minecraft:the_end\",")).canvas().shows("Other dimensions"));
    }

    @Test
    void olderServersStillShowTheirUsage() {
        HubPage page = page(OLD);
        ViewCanvas canvas = page.canvas();

        assertTrue(canvas.stacks.isEmpty());
        assertTrue(canvas.shows("You placed 5 of 8"));
        assertTrue(canvas.shows("Your limit is reached"));
        assertTrue(canvas.shows("Positions are not available"));
        assertFalse(canvas.joined().contains("Team"));
    }

    @Test
    void withoutPositionsTheLimitsMenuIsStillInReach() {
        HubPage page = page(OLD);
        page.click(LimitsView.OPEN_MENU);
        assertEquals(List.of("menu:block_limits"), page.actions());

        page.offer();
        assertEquals(List.of("Not available on this server"), page.target(LimitsView.OPEN_MENU).orElseThrow().tip());
        assertEquals(UiPalette.DISABLED, page.canvas().color(LimitsView.OPEN_MENU));
    }

    @ParameterizedTest(name = "{0} of {1}")
    @CsvSource({"0, 0, false", "3, 3, false", "0, 5, true", "3, 5, true", "40, 512, true"})
    void theLimitsMenuListsTheBlocksThatTheSnapshotLeavesOut(int listed, int placed, boolean expected) {
        for (int[] size : new int[][] {{660, 350}, {544, 238}, {364, 162}}) {
            HubPage page = page(many(1, listed, placed), size[0], size[1]);
            assertEquals(expected, page.target(LimitsView.OPEN_MENU).isPresent());
            assertEquals(listed > 0, page.canvas().shows("0, 64, 0"));
            if (expected) {
                page.click(LimitsView.OPEN_MENU);
                assertEquals(List.of("menu:block_limits"), page.actions());
            }
        }
    }

    @Test
    void blocksOutOfReachSayWhyTheyCannotBeShown() {
        HubPage page = page(groupsJson("""
                {"name":"Hoppers","count":2,"limit":8,"placed":[
                {"x":1,"y":64,"z":1,"dimension":"minecraft:overworld","distance":256},
                {"x":2,"y":64,"z":2,"dimension":"minecraft:overworld","distance":257,"owner":"Ally"}]}"""));

        assertTrue(page.canvas().shows("256 blocks") && page.canvas().shows("257 blocks") && page.canvas().shows("Too far"), page.canvas().joined());
        assertTrue(page.target("Show block 2").isEmpty());
        assertEquals(List.of("2, 64, 2", "257 blocks (max 256) · Ally", "Come within 256 blocks to show it"), page.target("Block 2").orElseThrow().tip());

        page.click("Show block 1");
        assertEquals(List.of("limits_highlight:minecraft:overworld 1 64 1"), page.actions());
    }

    @Test
    void missingLimitsAreExplained() {
        assertTrue(page("{}").canvas().shows("Not available on this server"));
        assertTrue(page("{\"limits\":{\"groups\":[]}}").canvas().shows("No blocks are limited on this server"));
    }

    @Test
    void anUnknownIconIsLeftOut() {
        assertTrue(groups(FURNACES.replace("minecraft:furnace", "nothing:here")).getFirst().icon().isEmpty());
        assertTrue(groups(FURNACES.replace("minecraft:furnace", "no icon")).getFirst().icon().isEmpty());
        assertTrue(groups(FURNACES).getFirst().icon().is(Items.FURNACE));
    }

    @Test
    void theKeyboardSpeaksTheStateOfEveryLimit() {
        HubPage page = page(groupsJson(FURNACES + "," + HOPPERS));

        assertTrue(page.press(InputConstants.KEY_DOWN));
        assertEquals("Hoppers. One more and you are full. You placed 3 of 4. Team 3. Selected", SPOKEN.getLast());
        assertTrue(page.press(InputConstants.KEY_DOWN));
        assertEquals("Furnaces. 6 more can be placed. You placed 2 of 8. Team 2 of 16", SPOKEN.getLast());
        assertTrue(page.press(InputConstants.KEY_RETURN));
        assertTrue(page.target("Furnaces").orElseThrow().tip().contains("Selected"));
    }

    @Test
    void theKeyboardKeepsItsPlaceOnTheLastPage() {
        HubPage page = page(many(1, 4));
        for (int i = 0; i < 40 && (SPOKEN.isEmpty() || !SPOKEN.getLast().startsWith("Next blocks")); i++) {
            page.press(i % 2 == 0 ? InputConstants.KEY_RIGHT : InputConstants.KEY_DOWN);
        }
        assertEquals("Next blocks. Page 2 of 2", SPOKEN.getLast());

        page.press(InputConstants.KEY_RETURN);
        assertTrue(page.canvas().shows("2 / 2"));
        assertEquals(List.of("No more pages"), page.target("Next blocks").orElseThrow().tip());
        page.press(InputConstants.KEY_LEFT);
        assertEquals("Previous blocks. Page 1 of 2", SPOKEN.getLast());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"960, 540", "480, 270", "160, 120"})
    void everyNamedTargetIsWithinReachOfTheArrows(int width, int height) {
        HubPage page = HubPage.window(Tab.LIMITS, width, height).show(many(9, 40, 512));
        List<String> wanted = page.targets().stream().map(HubPage.Target::label).filter(label -> !label.isEmpty()).toList();
        int[] keys = {InputConstants.KEY_DOWN, InputConstants.KEY_RIGHT, InputConstants.KEY_UP, InputConstants.KEY_LEFT};
        new Random(1).ints(1_500, 0, keys.length).forEach(key -> page.press(keys[key]));
        for (String label : wanted) {
            assertTrue(SPOKEN.stream().anyMatch(line -> line.startsWith(label)), label + " was never chosen");
        }
    }

    private static void assertPlaces(HubPage page, String group, int places, int empty) {
        Rect card = page.target(group).orElseThrow().area();
        assertEquals(places, page.canvas().stacks.stream().filter(stack -> inside(stack.area(), card)).count(), "places of " + group);
        int shade = MenuPainter.alpha(UiPalette.BACKDROP, 204);
        assertEquals(empty, page.canvas().fills.stream().filter(fill -> inside(fill.area(), card) && fill.color() == shade).count(), "empty places of " + group);
    }

    /** Two blocks at the same place, one within reach and one in another dimension. */
    private static HubPage positionPage(int width, int height, int advance, int x, int y, int z, boolean owned) throws ReflectiveOperationException {
        String at = "{\"x\":" + x + ",\"y\":" + y + ",\"z\":" + z + ",";
        String json = groupsJson("{\"name\":\"Hoppers\",\"count\":2,\"limit\":8,\"icon\":\"minecraft:hopper\",\"placed\":["
                + at + "\"dimension\":\"minecraft:overworld\",\"distance\":56,\"owner\":\"" + (owned ? "Steve" : "") + "\"},"
                + at + "\"dimension\":\"minecraft:the_nether\",\"owner\":\"" + (owned ? "Ally" : "") + "\"}]}");
        Field font = field(Minecraft.class, "font");
        // A screen keeps the font that the game has when it opens.
        font.set(Minecraft.getInstance(), advance == MODERN_ADVANCE ? MODERN : ViewCanvas.FONT);
        try {
            return HubPage.of(Tab.LIMITS, width, height).show(json);
        } finally {
            font.set(Minecraft.getInstance(), ViewCanvas.FONT);
        }
    }

    /** What the player reads in the row of this block, from top to bottom, with only its number on the tile. */
    private static String rowText(HubPage page, String label, String position) {
        Rect row = page.targets().stream().filter(target -> target.label().equals(label) && !target.tip().isEmpty() && target.tip().getFirst().equals(position))
                .findFirst().orElseThrow().area();
        Rect tile = new Rect(row.x(), row.y(), 10, 10);
        assertEquals(1, page.canvas().texts.stream().filter(text -> touch(text.area(), tile)).count(), "texts on the number of " + position);
        return page.canvas().texts.stream().filter(text -> inside(text.area(), row)).map(ViewCanvas.Text::value).collect(Collectors.joining(" "));
    }

    private static boolean touch(Rect a, Rect b) {
        Rect both = a.intersect(b);
        return both.width() > 0 && both.height() > 0;
    }

    private static long count(HubPage page, String value) {
        return page.canvas().texts.stream().filter(text -> text.value().equals(value)).count();
    }

    private static HubPage page(String json) {
        return page(json, 660, 350);
    }

    private static HubPage page(String json, int width, int height) {
        return HubPage.of(Tab.LIMITS, width, height).show(json);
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

    private static boolean inside(Rect part, Rect area) {
        return part.equals(part.intersect(area));
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(MODERN_ADVANCE);
        }
    }

    private record Glyph(float advance) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return advance;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Narrator extends GameNarrator {
        private Narrator() {
            super(null);
        }

        @Override
        public boolean isActive() {
            return false;
        }

        @Override
        public void sayNow(String text) {
            SPOKEN.add(text);
        }
    }
}
