package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.EventsView.Layout;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.glfw.GLFW;

class EventsViewTest {
    private static final String SEND = "Send";
    private static final String SUBMIT = "Hand in what I have";
    private static final String BAR = "Bar on screen";
    private static final int WIDE_ADVANCE = 6;
    private static final int MODERN_ADVANCE = 5;
    private static final int[] ADVANCES = {WIDE_ADVANCE, MODERN_ADVANCE};
    private static final Font MODERN = new Font(id -> new Glyphs(), false);
    private static final List<int[]> SIZES = List.of(new int[] {660, 350}, new int[] {551, 271}, new int[] {490, 220}, new int[] {489, 220},
            new int[] {364, 172}, new int[] {325, 150}, new int[] {264, 150}, new int[] {204, 90}, new int[] {660, 60});

    private static final int SILVER = 0xFFB9C4D6;
    private static final int BRONZE = 0xFFC98553;
    private static final int DONE = 0xFF17302A;
    private static final Set<Integer> SURFACES = Set.of(UiPalette.BACKDROP, UiPalette.RAISED, UiPalette.HOVER, UiPalette.DISABLED, DONE);
    private static final Set<Integer> MARKS = Set.of(UiPalette.BORDER, UiPalette.MUTED, UiPalette.CYAN, UiPalette.GREEN, UiPalette.GOLD,
            UiPalette.RED, SILVER, BRONZE);
    /** What a text may say in each color; a color that is not here is not for text. */
    private static final Map<Integer, String> MEANINGS = Map.of(
            UiPalette.TEXT, ".*",
            UiPalette.MUTED, ".*",
            UiPalette.BACKDROP, "Send|Hand in.*",
            UiPalette.RED, "LIVE|Not the word, try again\\.|Not right, try again\\.",
            UiPalette.GREEN, "in|[\\d,]+|Goal reached!.*|The answer was: .*",
            UiPalette.GOLD, "[\\d,]+(?:(?:st|nd|rd|th) place)?",
            SILVER, "2",
            BRONZE, "3");

    private static final String STANDINGS = """
            [{"name":"Alex","value":"42"},{"name":"LongPlayerName16","value":"30"},{"name":"Steve","value":"21"},
            {"name":"Robin","value":"9"},{"name":"Sam","value":"3"}]""";
    private static final String OLD_REWARDS = """
            "rewards":[{"name":"1st place","value":"500 coins, 250 XP, 5x Diamond"},{"name":"2nd place","value":"300 coins, 150 XP"},
            {"name":"3rd place","value":"150 coins"},{"name":"Everyone who scores","value":"50 coins, 25 XP"},
            {"name":"Community goal (100 points)","value":"100 coins, 50 XP, 2x Emerald, +2 more"}]""";
    private static final String OLD_HUNT = """
            {"title":"Scavenger Hunt","remaining":522,"score":30,"rank":2,"canSubmit":true,"bossbar":true,
            "objective":"Find and submit each listed item. The fastest players earn bonus points!\\nOak Log, Bread, Iron Ingot",
            "top":%s,%s}""".formatted(STANDINGS, OLD_REWARDS);
    private static final String OLD_IDLE = """
            {"next":4210,"canSubmit":false,"bossbar":false,"lastTitle":"Fishing Derby","lastTop":%s,%s,
            "types":[{"name":"Scavenger Hunt"},{"name":"Fishing Derby"},{"name":"Trivia"},{"name":"Word Scramble"},{"name":"Variety Mob Bounty"},
            {"name":"Precision Craft"},{"name":"Type Catch Contest"},{"name":"Battle Blitz"},{"name":"Apricorn Harvest"}]}"""
            .formatted(STANDINGS, OLD_REWARDS);
    private static final String BARE_LIVE = "{\"title\":\"Trivia\"}";
    private static final String BARE_IDLE = "{\"next\":60}";

    private static final String QUIZ_REWARDS = """
            "reward":"150 coins, 100 XP, 1x Diamond","rewards":[{"name":"Right answer","value":"150 coins, 100 XP, 1x Diamond"},
            {"name":"Community goal (100 points)","value":"100 coins, 50 XP, 8x Bottle o' Enchanting"}]""";
    private static final String EVENT_REWARDS = """
            "reward":"300 coins, 150 XP, 3x Diamond","partReward":"50 coins, 25 XP","rewards":[
            {"name":"Reach the goal","value":"300 coins, 150 XP, 3x Diamond"},{"name":"Take part","value":"50 coins, 25 XP"},
            {"name":"Community goal (100 points)","value":"100 coins, 50 XP, 8x Bottle o' Enchanting"}]""";
    private static final String WORD = """
            {"id":"word_scramble","round":"1","title":"Word Scramble","remaining":72,"duration":90,"task":"Unscramble DNOIMAD",
            "how":"Type the word in the answer box, or only the word in chat. Nobody else sees a right answer.","objective":"Old text",
            "score":0,"top":[],"bossbar":true,"goal":1,"progress":0,"goalUnit":"answer","reached":false,"canSubmit":false,"canAnswer":true,%s}"""
            .formatted(QUIZ_REWARDS);
    private static final String WORD_WRONG = WORD.replace("\"canAnswer\":true", "\"canAnswer\":true,\"answer\":{\"result\":\"wrong\",\"count\":12}");
    private static final String WORD_RIGHT = WORD.replace("\"canAnswer\":true", "\"canAnswer\":false,\"answer\":{\"result\":\"right\",\"count\":3}")
            .replace("\"reached\":false", "\"reached\":true").replace("\"top\":[]", "\"rank\":12,\"top\":" + STANDINGS);
    private static final String QUESTION = WORD.replace("word_scramble", "trivia").replace("Word Scramble", "Trivia")
            .replace("Unscramble DNOIMAD", "Which block do you need to stand on to call a beacon beam down to you?");
    private static final String LIST = """
            {"id":"scavenger_hunt","round":"1","title":"Scavenger Hunt","remaining":522,"duration":600,"task":"Find the items on the list",
            "how":"Hold or carry the items and use /event submit. One of each is taken.","score":20,"rank":2,"top":%s,"bossbar":false,
            "goal":6,"progress":2,"goalUnit":"items","reached":false,"canSubmit":true,"canAnswer":false,"steps":[{"name":"Oak Log","done":true},
            {"name":"Bread","done":true},{"name":"Iron Ingot","done":false},{"name":"Book and Quill","done":false},{"name":"Bone","done":false},
            {"name":"String","done":false}],%s}""".formatted(STANDINGS, EVENT_REWARDS);
    private static final String LIST_1_3 = LIST.replace("\"goal\":6", "\"scorers\":7,\"community\":{\"points\":60,\"goal\":100},\"goal\":6")
            .replace("\"name\":\"Oak Log\"", "\"kind\":\"item\",\"id\":\"minecraft:oak_log\",\"name\":\"Oak Log\"")
            .replace("\"value\":\"50 coins, 25 XP\"", "\"value\":\"50 coins, 25 XP\",\"parts\":{\"coins\":50,\"xp\":25}");
    private static final String POINTS = """
            {"id":"fishing_derby","round":"1","title":"Fishing Derby","remaining":522,"duration":600,"task":"Catch fish",
            "how":"5 points per catch, 15 for treasure. Move or look around between catches.","score":15,"rank":3,"top":%s,"bossbar":true,
            "goal":50,"progress":15,"goalUnit":"points","reached":false,"canSubmit":false,"canAnswer":false,%s}"""
            .formatted(STANDINGS, EVENT_REWARDS);
    private static final String LONG_LEADER = POINTS.replace("\"Alex\"", "\"LongestPlayer_16\"").replace(EVENT_REWARDS, """
            "rewards":[{"name":"Reach the goal","value":"300 coins, 150 XP, 3x Diamond"},{"name":"Take part","value":"50 coins, 25 XP"}]""");
    private static final String POINTS_REACHED = POINTS.replace("\"progress\":15", "\"progress\":65").replace("\"reached\":false", "\"reached\":true");
    private static final String IDLE = """
            {"next":4210,"canSubmit":false,"bossbar":true,"lastTitle":"Word Scramble","lastTop":%s,"lastAnswer":"Diamond","rewards":[
            {"name":"Word Scramble and Trivia","value":"150 coins, 100 XP, 1x Diamond"},{"name":"Other events: reach the goal","value":"300 coins, 150 XP"},
            {"name":"Other events: take part","value":"50 coins, 25 XP"},{"name":"Community goal (100 points)","value":"100 coins, 50 XP"}],
            "types":[{"id":"scavenger_hunt","name":"Scavenger Hunt","about":"Find the items on a list and hand them in."},
            {"id":"fishing_derby","name":"Fishing Derby","about":"Catch fish and treasure for points."},
            {"id":"trivia","name":"Trivia","about":"Type the answer to a question in chat."},
            {"id":"word_scramble","name":"Word Scramble","about":"Put the letters in the right order and type the word in chat."},
            {"id":"variety_mob_bounty","name":"Variety Mob Bounty","about":"Defeat every mob on a list once."},
            {"id":"precision_craft","name":"Precision Craft","about":"Craft the items on a list and brew a potion."}]}""".formatted(STANDINGS);
    private static final List<String> LIVE = List.of(OLD_HUNT, BARE_LIVE, WORD, WORD_WRONG, WORD_RIGHT, QUESTION, LIST, LIST_1_3, POINTS,
            LONG_LEADER, POINTS_REACHED);
    private static final List<String> BETWEEN = List.of(OLD_IDLE, IDLE, BARE_IDLE, "{}");

    @BeforeAll
    static void startClient() throws Exception {
        HubPage.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        HubPage.stopClient();
    }

    @AfterEach
    void runTheClock() {
        Util.timeSource = System::nanoTime;
    }

    static Stream<Arguments> pages() {
        return Stream.concat(LIVE.stream(), BETWEEN.stream())
                .flatMap(events -> sizes().map(size -> Arguments.of(events, size.get()[0], size.get()[1], size.get()[2])));
    }

    static Stream<Arguments> sizes() {
        return SIZES.stream().flatMap(size -> Stream.of(WIDE_ADVANCE, MODERN_ADVANCE).map(advance -> Arguments.of(size[0], size[1], advance)));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "490, 220"})
    void aRunningEventStandsNextToABoardOfTheSameHeight(int width, int height) {
        for (int[] need : new int[][] {{100, 80}, {height, 80}, {100, height}, {height + 40, 80}, {100, height + 60}}) {
            Layout layout = Layout.of(width, height, need[0], need[1], 0);
            int total = Math.max(height, Math.max(need[0], need[1]));
            assertEquals(new Rect(0, 0, Layout.stageWidth(width), total), layout.stage());
            assertEquals(new Rect(layout.stage().right() + EventsView.GAP, 0, Layout.boardWidth(width), total), layout.board());
            assertEquals(width, layout.board().right());
            assertEquals(0, layout.types().height());
            assertEquals(total, layout.height());
        }
    }

    @ParameterizedTest
    @CsvSource({"100, 80, 90, 350", "100, 350, 90, 350", "100, 80, 300, 410", "100, 500, 90, 500"})
    void theTypesTakeTheRoomUnderACompactStage(int stage, int board, int types, int total) {
        Layout layout = Layout.of(660, 350, stage, board, types);
        assertEquals(new Rect(0, 0, Layout.stageWidth(660), stage), layout.stage());
        assertEquals(new Rect(0, stage + EventsView.GAP, layout.stage().width(), total - stage - EventsView.GAP), layout.types());
        assertEquals(total, layout.board().height());
        assertEquals(total, layout.height());
    }

    @Test
    void aNarrowPageStacksTheStageTheBoardAndTheTypes() {
        Layout tight = Layout.of(489, 220, 150, 120, 90);
        assertEquals(new Layout(new Rect(0, 0, 489, 150), new Rect(0, 160, 489, 120), new Rect(0, 290, 489, 90)), tight);
        assertEquals(380, tight.height());
        Layout roomy = Layout.of(489, 400, 150, 120, 90);
        assertEquals(new Layout(new Rect(0, 0, 489, 150), new Rect(0, 160, 489, 120), new Rect(0, 290, 489, 110)), roomy);
        Layout live = Layout.of(489, 400, 150, 120, 0);
        assertEquals(new Rect(0, 0, 489, 270), live.stage());
        assertEquals(new Rect(0, 280, 489, 120), live.board());
        assertEquals(400, live.height());
        assertEquals(280, Layout.of(489, 220, 150, 120, 0).height());
    }

    @Test
    void thePartsMoveBelowEachOtherJustUnderTheBreakpoint() throws ReflectiveOperationException {
        assertEquals(490, EventsView.SIDE_BY_SIDE);
        for (String events : List.of(WORD, LIST, IDLE)) {
            Layout beside = laidOut(view(page(events, 490, 220))).layout();
            assertEquals(0, beside.board().y());
            assertEquals(beside.stage().right() + EventsView.GAP, beside.board().x());
            assertEquals(490, beside.board().right());
            assertEquals(beside.height(), beside.board().height());

            Layout stacked = laidOut(view(page(events, 489, 220))).layout();
            assertEquals(new Rect(0, 0, 489, stacked.stage().height()), stacked.stage());
            assertEquals(new Rect(0, stacked.stage().bottom() + EventsView.GAP, 489, stacked.board().height()), stacked.board());

            boolean idle = !EventsView.live(json(events));
            for (Layout layout : List.of(beside, stacked)) {
                assertEquals(idle, layout.types().height() > 0);
                assertEquals(layout.stage().width(), layout.types().width());
                assertEquals(layout.height(), idle ? layout.types().bottom() : layout.board().bottom());
            }
            if (idle) {
                assertEquals(beside.stage().bottom() + EventsView.GAP, beside.types().y());
                assertEquals(stacked.board().bottom() + EventsView.GAP, stacked.types().y());
            }
        }
    }

    @Test
    void theOwnersSizeComesCloseToTheSketch() {
        assertEquals(408, Layout.stageWidth(660), 10);
        assertEquals(229, Layout.boardWidth(660), 10);
    }

    @ParameterizedTest
    @MethodSource("pages")
    void everyPartHasItsRoomAndDrawsOnlyThere(String events, int width, int height, int advance) throws ReflectiveOperationException {
        HubPage page = page(events, width, height, advance);
        assertEquals(advance, page.font().width("m"));
        EventsView.Page laidOut = laidOut(view(page));
        Layout layout = laidOut.layout();
        assertTrue(layout.stage().height() >= laidOut.stage().height());
        assertTrue(layout.board().height() >= laidOut.board().height());
        List<Rect> parts = Stream.of(layout.stage(), layout.board(), layout.types()).filter(part -> part.height() > 0).toList();
        assertEquals(new Rect(0, 0, width, layout.height()), page.content());
        assertTrue(layout.height() >= height);
        for (Rect drawn : page.canvas().all()) {
            assertTrue(parts.stream().anyMatch(part -> inside(part, drawn)), () -> drawn + " crosses the edge of " + parts);
        }
        for (Rect part : parts) {
            assertTrue(page.canvas().all().stream().anyMatch(drawn -> inside(part, drawn)), () -> "Nothing in " + part);
        }
        page.canvas().assertTextsApart();
        for (ViewCanvas.Stack picture : page.canvas().stacks) {
            assertTrue(page.canvas().texts.stream().noneMatch(text -> overlaps(picture.area(), text.area())), () -> picture + " covers a text");
        }
    }

    @ParameterizedTest
    @MethodSource("pages")
    void everyColorKeepsItsMeaning(String events, int width, int height, int advance) throws ReflectiveOperationException {
        HubPage page = page(events, width, height, advance);
        ViewCanvas canvas = page.canvas();
        for (ViewCanvas.Text text : canvas.texts) {
            assertTrue(text.value().matches(MEANINGS.getOrDefault(text.color(), "")), () -> "The wrong color for " + text);
            int behind = canvas.fills.stream().filter(fill -> inside(fill.area(), text.area())).reduce((below, above) -> above).orElseThrow().color();
            boolean dark = text.color() == UiPalette.BACKDROP;
            assertTrue(dark ? behind == UiPalette.CYAN : SURFACES.contains(behind), () -> "Hard to read: " + text);
        }
        Rect stage = laidOut(view(page)).layout().stage();
        for (ViewCanvas.Fill fill : canvas.fills) {
            assertTrue(SURFACES.contains(fill.color()) || MARKS.contains(fill.color()), () -> "Not in the palette: " + fill);
            assertTrue(fill.color() != UiPalette.CYAN || inside(stage, fill.area()), () -> "Only the stage has something to do: " + fill);
        }
        boolean live = EventsView.live(json(events));
        assertEquals(live, canvas.shows("LIVE"));
        assertEquals(live, canvas.fills.stream().anyMatch(fill -> fill.color() == UiPalette.RED));
    }

    @ParameterizedTest
    @CsvSource({"31, false", "30, true", "0, true"})
    void orangeIsOnlyForTheLastSeconds(int remaining, boolean urgent) {
        for (int[] size : SIZES) {
            for (int advance : ADVANCES) {
                HubPage page = page(LIST.replace("\"remaining\":522", "\"remaining\":" + remaining), size[0], size[1], advance);
                assertEquals(urgent, page.canvas().texts.stream().anyMatch(text -> text.color() == UiPalette.ORANGE));
            }
        }
    }

    @ParameterizedTest
    @MethodSource("pages")
    void noTextIsCutOff(String events, int width, int height, int advance) {
        HubPage page = page(events, width, height, advance);
        assertTrue(page.canvas().texts.stream().noneMatch(text -> text.value().endsWith("...")), () -> page.canvas().joined());
        for (HubPage.Target button : page.targets().stream().filter(target -> Set.of(SEND, SUBMIT, BAR).contains(target.label())).toList()) {
            assertTrue(page.canvas().texts.stream().anyMatch(text -> inside(button.area(), text.area())), () -> "No words on " + button);
        }
    }

    @ParameterizedTest
    @MethodSource("pages")
    void everythingToPressIsNamedAndApart(String events, int width, int height, int advance) {
        List<HubPage.Target> targets = page(events, width, height, advance).targets();
        for (int i = 0; i < targets.size(); i++) {
            HubPage.Target target = targets.get(i);
            assertFalse(target.label().isEmpty(), () -> "No name for " + target);
            for (HubPage.Target other : targets.subList(i + 1, targets.size())) {
                Rect shared = target.area().intersect(other.area());
                assertTrue(shared.width() == 0 || shared.height() == 0, () -> target + " covers " + other);
            }
        }
    }

    @Test
    void theOwnersSizeNeedsNoScrolling() {
        for (String events : Stream.concat(LIVE.stream(), BETWEEN.stream()).toList()) {
            for (int advance : ADVANCES) {
                assertEquals(350, page(events, 660, 350, advance).content().height(), events);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172", "325, 150"})
    void aQuizIsAnsweredWithoutScrolling(int width, int height) {
        for (String events : List.of(WORD, WORD_WRONG, QUESTION)) {
            for (int advance : ADVANCES) {
                HubPage page = page(events, width, height, advance);
                assertTrue(target(page, SEND).area().bottom() <= height, () -> page.targets().toString());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"490, 220, 6", "490, 220, 5", "524, 238, 6", "524, 238, 5"})
    void aTallBoardLeavesTheControlsInTheWindow(int width, int height, int advance) {
        assertTrue(page(OLD_HUNT, width, height, advance).content().height() > height, "the board has to be higher than the window here");
        for (String events : List.of(OLD_HUNT, LIST, LIST_1_3, LONG_LEADER)) {
            HubPage page = page(events, width, height, advance);
            for (String label : EventsView.canSubmit(json(events)) ? List.of(SUBMIT, BAR) : List.of(BAR)) {
                Rect button = target(page, label).area();
                assertTrue(inside(page.visible(), button), () -> label + " is at " + button + " and the window ends at " + height);
            }
        }
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void anUnavailablePageOnlySaysSo(int width, int height, int advance) {
        HubPage page = open(width, height, advance).show("{}");
        assertEquals(new Rect(0, 0, width, height), page.content());
        assertEquals(List.of(EventsView.UNAVAILABLE), page.canvas().texts.stream().map(ViewCanvas.Text::value).toList());
        assertEquals(List.of(), page.targets());
        page.canvas().assertInside(page.content());
        page.canvas().stacks.forEach(stack -> assertFalse(
                overlaps(stack.area(), page.canvas().text(EventsView.UNAVAILABLE).area()), "The picture covers the text"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Scavenger Hunt\",\"canSubmit\":true} | true",
            "{\"title\":\"Trivia\",\"canSubmit\":false} | false",
            "{\"title\":\"Trivia\"} | true",
            "{\"canSubmit\":true} | false",
            "{\"next\":60} | false"})
    void submitIsOfferedOnlyWhenTheRunningEventTakesItems(String events, boolean offered) {
        assertEquals(offered, EventsView.canSubmit(json(events)));
        for (int[] size : SIZES) {
            for (int advance : ADVANCES) {
                assertEquals(offered, page(events, size[0], size[1], advance).target(SUBMIT).isPresent());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"scavenger_hunt, true, false", "scavenger_hunt, false, true", "precision_craft, true, true", "'', true, true"})
    void onlyAFinishedHuntTakesNoMoreItems(String id, boolean reached, boolean offered) {
        JsonObject events = json("{\"title\":\"Scavenger Hunt\",\"canSubmit\":true}");
        events.addProperty("id", id);
        events.addProperty("reached", reached);
        assertEquals(offered, EventsView.canSubmit(events));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"bossbar\":true} | It is on now", "{\"bossbar\":false} | It is off now", "{} | ''",
            "{\"title\":\"Trivia\",\"bossbar\":true} | It is on now", "{\"title\":\"Trivia\"} | ''"})
    void theBarButtonKeepsItsLabelAndTellsItsState(String events, String state) {
        for (int[] size : SIZES) {
            for (int advance : ADVANCES) {
                HubPage page = page(events, size[0], size[1], advance);
                assertEquals(1, page.targets().stream().filter(target -> target.label().equals(BAR)).count());
                assertTrue(page.targets().stream().noneMatch(target -> target.label().startsWith("BossBar")));
                assertEquals(state, String.join(" ", target(page, BAR).tip().stream().filter(line -> line.startsWith("It is")).toList()));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"live", "idle"})
    void theKeyboardSwitchesTheBarOffAndOnAgain(String state) {
        String on = (state.equals("live") ? LIST : IDLE).replace("\"bossbar\":false", "\"bossbar\":true");
        String off = on.replace("\"bossbar\":true", "\"bossbar\":false");
        HubPage page = page(on, 660, 350);
        for (int i = 0; i < page.targets().size() && !tip(page).contains("It is on now"); i++) {
            page.press(InputConstants.KEY_DOWN);
        }
        assertTrue(tip(page).contains("It is on now"), () -> "The arrows do not reach the button: " + page.targets());
        page.press(InputConstants.KEY_RETURN);
        page.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        page.show(root(off));
        assertTrue(tip(page).contains("It is off now"), "the same button stays chosen");
        page.press(InputConstants.KEY_RETURN);
        page.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        page.show(root(on));
        assertTrue(tip(page).contains("It is on now"), "the same button stays chosen");
        assertEquals(List.of("event_toggle_bossbar:", "event_toggle_bossbar:"), page.actions());
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void theButtonsSendTheirServerActions(int width, int height, int advance) {
        HubPage page = page(LIST, width, height, advance);
        page.click(SUBMIT);
        page.click(BAR);
        assertEquals(List.of("event_submit:", "event_toggle_bossbar:"), page.actions());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Trivia\",\"top\":[]} | No scores yet",
            "{\"title\":\"Trivia\",\"goalUnit\":\"answer\"} | Nobody yet",
            "{\"title\":\"Trivia\",\"lastTitle\":\"Fishing Derby\",\"lastTop\":[{\"name\":\"Alex\",\"value\":\"1\"}]} | No scores yet",
            "{\"lastTitle\":\"Trivia\",\"lastTop\":[]} | Nobody scored",
            "{\"next\":60} | No results yet"})
    void anEmptyPodiumSaysWhy(String events, String expected) {
        assertEquals(List.of(), EventsView.standings(json(events)));
        assertEquals(expected, EventsView.emptyPodium(json(events)));
    }

    @Test
    void theStandingsAreTheFirstFiveOfTheRightEvent() {
        String six = STANDINGS.replace("]", ",{\"name\":\"Noor\",\"value\":\"1\"}]");
        String events = "\"top\":" + six + ",\"lastTop\":[{\"name\":\"Kai\",\"value\":\"8\"}]}";
        assertEquals(List.of("Alex", "LongPlayerName16", "Steve", "Robin", "Sam"),
                EventsView.standings(json("{\"title\":\"Trivia\"," + events)).stream().map(row -> HubData.string(row, "name")).toList());
        assertEquals(List.of("Kai"),
                EventsView.standings(json("{" + events)).stream().map(row -> HubData.string(row, "name")).toList());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"goalUnit\":\"answer\",\"reward\":\"5 XP\"} | Everyone who gets it right wins 5 XP",
            "{\"goalUnit\":\"items\",\"reward\":\"5 XP\"} | Everyone who finishes the list wins 5 XP",
            "{\"goalUnit\":\"mobs\",\"reward\":\"5 XP\"} | Everyone who finishes the list wins 5 XP",
            "{\"goalUnit\":\"points\",\"goal\":50,\"reward\":\"5 XP\"} | Everyone who reaches 50 points wins 5 XP",
            "{\"goalUnit\":\"points\",\"reward\":\"5 XP\"} | Everyone who reaches the goal wins 5 XP",
            "{\"goalUnit\":\"points\",\"goal\":\"many\",\"reward\":\"5 XP\"} | Everyone who reaches the goal wins 5 XP",
            "{\"reward\":\"5 XP\"} | Everyone who reaches the goal wins 5 XP",
            "{\"goalUnit\":\"answer\",\"reached\":true,\"reward\":\"5 XP\"} | Your reward: 5 XP",
            "{\"goalUnit\":\"points\",\"reached\":true,\"reward\":\"5 XP\"} | Your reward when the event ends: 5 XP",
            "{\"goalUnit\":\"answer\"} | ''"})
    void theRewardSaysWhoGetsIt(String events, String expected) {
        assertEquals(expected, EventsView.rewardLine(json(events)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"id\":\"word_scramble\"} | false | Press Enter to send",
            "{\"id\":\"word_scramble\",\"answer\":{\"result\":\"wrong\"}} | false | Not the word, try again.",
            "{\"id\":\"trivia\",\"answer\":{\"result\":\"wrong\"}} | false | Not right, try again.",
            "{\"id\":\"trivia\",\"answer\":{\"result\":\"wrong\"}} | true | Checking..."})
    void theStatusFollowsTheLastTry(String events, boolean waiting, String expected) {
        assertEquals(expected, EventsView.answerStatus(json(events), waiting));
    }

    @ParameterizedTest
    @CsvSource({"0, 0:00", "-5, 0:00", "0.2, 0:01", "59, 0:59", "61, 1:01", "3599, 59:59", "3600, 1:00:00", "359999, 99:59:59", "360000, ''", "1e12, ''"})
    void theClockUsesHoursOnlyWhenNeeded(double seconds, String expected) {
        assertEquals(expected, EventsView.clock(seconds));
    }

    @Test
    void theAnswerIsOnlyShownAfterItsRound() {
        assertTrue(page(IDLE.replace("1x Diamond", "1x Emerald"), 660, 350).canvas().joined().contains("Diamond"));
        for (String quiz : List.of(WORD, WORD_WRONG, WORD_RIGHT, QUESTION)) {
            String secret = quiz.replace("1x Diamond", "1x Emerald").replace("\"score\":0", "\"score\":0,\"lastAnswer\":\"Diamond\"");
            HubPage page = page(secret, 660, 350);
            assertFalse(page.canvas().joined().contains("Diamond"), () -> page.canvas().joined());
            assertTrue(page.targets().stream().noneMatch(target -> target.toString().contains("Diamond")));
        }
    }

    @Test
    void aSnapshotIsLaidOutOnceForItsSizeAndFont() throws ReflectiveOperationException {
        HubPage page = page(LIST, 660, 350);
        EventsView view = view(page);
        EventsView.Page first = laidOut(view);
        page.draw();
        page.scroll(-1);
        assertSame(first, laidOut(view));
        page.show(root(LIST));
        EventsView.Page second = laidOut(view);
        assertNotSame(first, second, "a snapshot can change everything, also when it reads the same");

        JsonObject events = second.events();
        Font font = page.font();
        assertTrue(second.shows(events, 660, 350, font));
        assertFalse(second.shows(json(LIST), 660, 350, font));
        assertFalse(second.shows(events, 659, 350, font));
        assertFalse(second.shows(events, 660, 349, font));
        assertFalse(second.shows(events, 660, 350, new Font(font.fonts, font.filterFishyGlyphs)), "the UI style changes the font");
        page.show("{}");
        assertNull(laidOut(view));
    }

    @Test
    void theTimesKeepRunningBetweenSnapshots() throws ReflectiveOperationException {
        at(1000);
        HubPage live = page(LIST, 660, 350);
        assertTrue(live.canvas().joined().contains("8:42"));
        EventsView.Page laidOut = laidOut(view(live));
        at(4000);
        live.tick();
        live.draw();
        assertTrue(live.canvas().joined().contains("8:39"), () -> live.canvas().joined());
        assertSame(laidOut, laidOut(view(live)));
        live.show(root(LIST));
        assertTrue(live.canvas().joined().contains("8:42"), "the server knows the time better");

        HubPage idle = page(IDLE, 660, 350);
        assertTrue(idle.canvas().joined().contains("1:10:10"));
        at(7000);
        idle.tick();
        idle.draw();
        assertTrue(idle.canvas().joined().contains("1:10:07"), () -> idle.canvas().joined());
    }

    @Test
    void enterSendsTheTrimmedAnswerOnce() {
        HubPage page = page(WORD, 660, 350);
        page.type("  diamond ");
        assertTrue(page.press(InputConstants.KEY_RETURN));
        page.press(InputConstants.KEY_NUMPADENTER);
        assertEquals(List.of("event_answer:diamond"), page.actions());
        assertTrue(page.canvas().joined().contains("Checking..."), () -> page.canvas().joined());
    }

    @Test
    void anEmptyAnswerIsNotSent() {
        HubPage page = page(WORD, 660, 350);
        page.type("   ");
        assertTrue(page.press(InputConstants.KEY_RETURN));
        page.click(SEND);
        assertEquals(List.of(), page.actions());
    }

    @Test
    void theAnswerIsLimitedTo64Characters() {
        HubPage page = page(WORD, 660, 350);
        page.type("a".repeat(80));
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:" + "a".repeat(64)), page.actions());
    }

    @Test
    void aSnapshotKeepsWhatIsBeingTyped() {
        HubPage page = page(WORD, 660, 350);
        page.type("dia");
        page.show(root(WORD));
        page.type("mond");
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:diamond"), page.actions());
    }

    @Test
    void aRefusedAnswerIsNotSentTwiceAndIsReplacedByTheNextOne() {
        HubPage page = page(WORD, 660, 350);
        page.type("nomadid");
        page.press(InputConstants.KEY_RETURN);
        page.show(root(WORD_WRONG));
        assertTrue(page.canvas().joined().contains("Not the word, try again."), () -> page.canvas().joined());
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:nomadid"), page.actions());
        page.type("diamond");
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:nomadid", "event_answer:diamond"), page.actions());
    }

    @Test
    void anUnansweredTryCanBeSentAgain() {
        HubPage page = page(WORD, 660, 350);
        page.type("diamond");
        page.press(InputConstants.KEY_RETURN);
        page.show(root(WORD));
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:diamond", "event_answer:diamond"), page.actions());
    }

    @Test
    void aNewRoundStartsWithAnEmptyFocusedBox() throws ReflectiveOperationException {
        HubPage page = page(WORD, 660, 350);
        page.type("diamond");
        assertFalse(view(page).click(page, -1, -1));
        page.show(root(QUESTION.replace("\"round\":\"1\"", "\"round\":\"2\"")));
        assertTrue(page.canvas().shows(AnswerBox.PLACEHOLDER));
        page.type("obsidian");
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:obsidian"), page.actions());
    }

    @Test
    void keysGoToTheBoxOnlyWhileItHasTheFocus() throws ReflectiveOperationException {
        HubPage page = page(WORD, 660, 350);
        EventsView view = view(page);
        assertTrue(view.keyPressed(page, InputConstants.KEY_DOWN, 0, 0));
        assertTrue(view.keyPressed(page, InputConstants.KEY_RETURN, 0, 0));
        assertFalse(view.click(page, -1, -1));
        for (int key : new int[] {InputConstants.KEY_DOWN, InputConstants.KEY_RETURN, InputConstants.KEY_HOME, InputConstants.KEY_END}) {
            assertFalse(view.keyPressed(page, key, 0, 0));
        }
        assertFalse(view.charTyped('a', 0));
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void aClickOnTheBoxGivesItTheKeyboardBack(int width, int height, int advance) throws ReflectiveOperationException {
        HubPage page = page(WORD, width, height, advance);
        Rect placeholder = page.canvas().texts.stream().filter(text -> text.value().startsWith("Type your")).findFirst().orElseThrow().area();
        view(page).click(page, -1, -1);
        assertFalse(page.charTyped('a', 0));
        page.click(placeholder);
        page.type("diamond");
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:diamond"), page.actions());
    }

    @Test
    void tabGoesRoundThroughTheBoxAndTheLinks() throws ReflectiveOperationException {
        HubPage page = page(WORD, 660, 350);
        EventsView view = view(page);
        GuiEventListener first = page.children().getFirst();
        GuiEventListener last = page.children().getLast();
        assertFalse(view.keyPressed(page, InputConstants.KEY_TAB, 0, 0), "the screen moves on to its first link");
        page.setFocused(first);
        assertFalse(view.keyPressed(page, InputConstants.KEY_TAB, 0, 0));
        page.setFocused(last);
        assertTrue(view.keyPressed(page, InputConstants.KEY_TAB, 0, 0));
        assertNull(page.getFocused());
        assertFalse(last.isFocused());
        page.type("diamond");
        assertFalse(view.keyPressed(page, InputConstants.KEY_TAB, 0, GLFW.GLFW_MOD_SHIFT));
        page.setFocused(first);
        assertTrue(view.keyPressed(page, InputConstants.KEY_TAB, 0, GLFW.GLFW_MOD_SHIFT));
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:diamond"), page.actions());
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void theSendButtonSendsAndKeepsTheFocus(int width, int height, int advance) throws ReflectiveOperationException {
        HubPage page = page(WORD, width, height, advance);
        page.type("diamond");
        view(page).click(page, -1, -1);
        page.click(SEND);
        assertEquals(List.of("event_answer:diamond"), page.actions());
        assertTrue(view(page).keyPressed(page, InputConstants.KEY_DOWN, 0, 0), "the box has the keyboard again");
    }

    @Test
    void returningToTheSameQuizRestoresFocusAndKeepsTheDraft() throws ReflectiveOperationException {
        HubPage page = page(WORD, 660, 350);
        page.type("a");
        assertFalse(view(page).click(page, -1, -1));
        assertFalse(page.charTyped('b', 0));
        page.select(Tab.OVERVIEW);
        page.select(Tab.EVENTS);
        page.draw();
        page.type("b");
        assertTrue(page.press(InputConstants.KEY_RETURN));
        assertEquals(List.of("event_answer:ab"), page.actions());
    }

    @Test
    void theScreenRoutesTypingOnlyOnTheEventsTab() {
        HubPage page = page(WORD, 660, 350);
        page.type("a");
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:a"), page.actions());
        assertTrue(page.keyPressed(InputConstants.KEY_ESCAPE, 0, 0), "Escape still goes back to Home");
        assertEquals(Tab.OVERVIEW, page.tab());
        assertFalse(page.charTyped('b', 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"right", "list", "points", "idle", "unavailable"})
    void theAnswerBoxGoesAwayWithItsQuiz(String next) throws ReflectiveOperationException {
        HubPage page = page(WORD, 660, 350);
        page.type("diamond");
        Rect send = target(page, SEND).area();
        page.show(switch (next) {
            case "right" -> root(WORD_RIGHT);
            case "list" -> root(LIST);
            case "points" -> root(POINTS);
            case "idle" -> root(IDLE);
            default -> "{}";
        });
        assertTrue(page.target(SEND).isEmpty());
        assertFalse(page.canvas().joined().contains("diamond"), () -> page.canvas().joined());
        assertFalse(page.charTyped('a', 0));
        assertFalse(view(page).keyPressed(page, InputConstants.KEY_RETURN, 0, 0));
        for (int x = 0; x < send.right(); x += 4) {
            assertFalse(view(page).click(page, x, send.y() + send.height() / 2.0), "the old box takes a click");
        }
        assertEquals(List.of(), page.actions());
    }

    @Test
    void anOldServerGetsNoAnswerBox() {
        for (String events : List.of(OLD_HUNT, BARE_LIVE, OLD_IDLE)) {
            HubPage page = page(events, 660, 350);
            assertTrue(page.target(SEND).isEmpty());
            assertFalse(page.charTyped('a', 0));
        }
    }

    private static JsonObject json(String events) {
        return JsonParser.parseString(events).getAsJsonObject();
    }

    private static String root(String events) {
        return "{\"events\":" + events + "}";
    }

    private static HubPage page(String events, int width, int height) {
        return page(events, width, height, WIDE_ADVANCE);
    }

    private static HubPage page(String events, int width, int height, int advance) {
        return open(width, height, advance).show(root(events));
    }

    /** A screen takes its font from the game when it opens and keeps it, so the game has the narrow one only that long. */
    private static HubPage open(int width, int height, int advance) {
        Minecraft client = Minecraft.getInstance();
        try {
            Field font = field(Minecraft.class, "font");
            font.set(client, advance == MODERN_ADVANCE ? MODERN : ViewCanvas.FONT);
            try {
                return HubPage.of(Tab.EVENTS, width, height);
            } finally {
                font.set(client, ViewCanvas.FONT);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** The lines of the tooltip, which are also what the narrator says after the label. */
    private static List<String> tip(HubPage page) {
        return page.canvas().tips.stream().flatMap(tip -> tip.lines().stream()).toList();
    }

    private static HubPage.Target target(HubPage page, String label) {
        return page.target(label).orElseThrow(() -> new AssertionError("Missing: " + label + " in: " + page.targets()));
    }

    private static EventsView view(HubPage page) throws ReflectiveOperationException {
        return (EventsView) field(BetterUiScreen.class, "eventsView").get(page);
    }

    private static EventsView.Page laidOut(EventsView view) throws ReflectiveOperationException {
        return (EventsView.Page) field(EventsView.class, "page").get(view);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void at(long millis) {
        Util.timeSource = () -> millis * 1_000_000;
    }

    private static boolean inside(Rect outer, Rect inner) {
        return inner.x() >= outer.x() && inner.y() >= outer.y() && inner.right() <= outer.right() && inner.bottom() <= outer.bottom();
    }

    private static boolean overlaps(Rect one, Rect other) {
        Rect shared = one.intersect(other);
        return shared.width() > 0 && shared.height() > 0;
    }

    /** The characters of the modern style, one pixel narrower than those of {@link ViewCanvas#FONT}. */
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
}
