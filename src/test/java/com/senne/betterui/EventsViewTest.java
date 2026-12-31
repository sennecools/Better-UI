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
import java.util.ArrayList;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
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
    private static final Font MODERN = ViewCanvas.font(new Glyphs());
    private static final List<int[]> SIZES = List.of(new int[] {660, 350}, new int[] {551, 271}, new int[] {490, 220},
            new int[] {489, 220}, new int[] {364, 172}, new int[] {204, 90});
    private static final List<int[]> WINDOWS = List.of(new int[] {660, 350}, new int[] {551, 271}, new int[] {364, 172});

    private static final int SILVER = 0xFFB9C4D6;
    private static final int BRONZE = 0xFFC98553;
    private static final int DONE = 0xFF17302A;
    private static final int SOFT = 0xFFC5CDDE;
    /** A block texture has the color of the bottom of a panel without a loaded game. */
    private static final Set<Integer> SURFACES = Set.of(UiPalette.BACKDROP, UiPalette.RAISED, UiPalette.HOVER, UiPalette.DISABLED,
            UiPalette.PANEL_BOTTOM, DONE);
    private static final Set<Integer> MARKS = Set.of(UiPalette.BORDER, UiPalette.MUTED, UiPalette.CYAN, UiPalette.GREEN, UiPalette.GOLD,
            UiPalette.TEXT, UiPalette.RED, SILVER, BRONZE,
            // The lower edge of a main button.
            Motion.mix(UiPalette.CYAN, 0xFF000000, 0.45F));
    /** What a text may say in each color; a color that is not here is not for text. */
    private static final Map<Integer, String> MEANINGS = Map.of(
            UiPalette.TEXT, ".*",
            UiPalette.MUTED, ".*",
            SOFT, ".*",
            UiPalette.BACKDROP, "Send|Hand in.*",
            UiPalette.RED, "LIVE|Not the word, try again\\.|Not right, try again\\.",
            UiPalette.GREEN, "in|[\\d,]+(?: XP)?|Goal reached!.*|The answer was: .*",
            UiPalette.GOLD, "[\\d,]+(?:(?:st|nd|rd|th) place| coins?)?|1st|You are in the lead",
            SILVER, "2|2nd",
            BRONZE, "3|3rd");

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

    private static final String PLACES = String.join(",", prize("1st place", 500, 250, 5, "\"mode\":\"ranking\",\"place\":1"),
            prize("2nd place", 300, 150, 3, "\"mode\":\"ranking\",\"place\":2"),
            prize("3rd place", 150, 100, 1, "\"mode\":\"ranking\",\"place\":3"), prize("Take part", 25, 25, 1, "\"mode\":\"ranking\",\"place\":0"));
    private static final String RANKED = """
            {"id":"fishing_derby","round":"1","title":"Fishing Derby","mode":"ranking","remaining":312,"duration":600,
            "task":"Catch fish. Most points when the time is up wins.","how":"5 points per catch, 15 for treasure. Move or look around between \
            catches. Same score: whoever got there first is higher.","objective":"Old text","bossbar":true,"canAnswer":false,"canSubmit":false,
            "partReward":"25 coins, 25 XP, 1x Diamond","rewards":[%s],%%s}""".formatted(PLACES);
    private static final String RANKED_FIRST = RANKED.formatted("\"score\":42,\"rank\":1,\"scorers\":7,\"top\":" + STANDINGS);
    private static final String RANKED_FOURTH = RANKED.formatted(
            "\"score\":9,\"rank\":4,\"scorers\":7,\"ahead\":{\"place\":3,\"points\":13},\"top\":" + STANDINGS);
    private static final String RANKED_UNSCORED = RANKED.formatted(
            "\"score\":0,\"scorers\":7,\"ahead\":{\"place\":3,\"points\":22},\"top\":" + STANDINGS);
    private static final String RANKED_EMPTY = RANKED.formatted("\"score\":0,\"scorers\":0,\"ahead\":{\"place\":1,\"points\":1},\"top\":[]");
    private static final List<String> RANKINGS = List.of(RANKED_FIRST, RANKED_FOURTH, RANKED_UNSCORED, RANKED_EMPTY);
    private static final String FINISH = mode("finish", LIST_1_3);
    private static final String QUIZ = mode("answer", QUESTION);

    private static final String NEXT = """
            {"next":4210,"canSubmit":false,"bossbar":true,"rewards":[%s,%s],"types":[
            {"name":"Scavenger Hunt","id":"scavenger_hunt","mode":"finish","about":"Find the items on a list and hand them in."},
            {"name":"Fishing Derby","id":"fishing_derby","mode":"ranking","about":"Catch fish and treasure. Most points wins."},
            {"name":"Trivia","id":"trivia","mode":"answer","about":"Type the answer to a question in chat."},
            {"name":"Word Scramble","id":"word_scramble","mode":"answer","about":"Put the letters in the right order and type the word in chat."},
            {"name":"Variety Mob Bounty","id":"variety_mob_bounty","mode":"finish","about":"Defeat every mob on a list once."},
            {"name":"Precision Craft","id":"precision_craft","mode":"finish","about":"Craft the items on a list and brew a potion."}]}"""
            .formatted(PLACES.replace("Take part", "take part").replace("\"name\":\"", "\"name\":\"Points events: "), String.join(",",
                    prize("Lists: finish everything", 300, 150, 3, "\"mode\":\"finish\""),
                    prize("Lists: take part", 25, 25, 1, "\"mode\":\"finish\",\"place\":0"),
                    prize("Lists: community goal (100 points)", 100, 50, 2, "\"mode\":\"finish\""),
                    prize("Quizzes: right answer", 150, 100, 1, "\"mode\":\"answer\""),
                    prize("Quizzes: community goal (100 points)", 100, 50, 2, "\"mode\":\"answer\"")));
    private static final String LAST_RANKING = """
            {"lastTitle":"Battle Blitz","lastMode":"ranking","lastTop":[{"name":"Mira","value":"640","place":1},
            {"name":"Otis","value":"333","place":2},{"name":"Jun","value":"222","place":3},
            {"name":"Pia","value":"111","place":4}],"lastScorers":8,"lastRank":6,"lastScore":77,
            "lastReward":{"coins":26,"xp":27,"items":[{"id":"minecraft:diamond","count":4}]}}""";
    private static final String PRAISE = "Well done, you came 6th of 8!";
    private static final String LAST_LIST = """
            {"lastTitle":"Precision Craft","lastMode":"finish","lastWinners":2,"lastTop":[{"name":"Mira","value":"60","place":1,"won":true},
            {"name":"Otis","value":"60","place":2,"won":true},{"name":"Jun","value":"40","place":3,"won":false}]}""";
    private static final String LAST_QUIZ = """
            {"lastTitle":"Trivia","lastMode":"answer","lastAnswer":"Obsidian","lastWinners":6,"lastTop":[
            {"name":"Mira","value":"10","place":1,"won":true},{"name":"Otis","value":"10","place":2,"won":true},
            {"name":"Jun","value":"10","place":3,"won":true},
            {"name":"Pia","value":"10","place":4,"won":true},{"name":"Bo","value":"10","place":5,"won":true}]}""";
    private static final String LAST_UNSOLVED = """
            {"lastTitle":"Trivia","lastMode":"answer","lastAnswer":"Obsidian","lastWinners":0,"lastTop":[]}""";
    private static final List<String> RESULTS = List.of(LAST_RANKING, LAST_LIST, LAST_QUIZ, LAST_UNSOLVED);

    private static final List<String> LIVE = List.of(OLD_HUNT, BARE_LIVE, WORD, WORD_WRONG, WORD_RIGHT, QUESTION, LIST, LIST_1_3, POINTS,
            LONG_LEADER, POINTS_REACHED, RANKED_FIRST, RANKED_FOURTH, RANKED_UNSCORED, RANKED_EMPTY, FINISH, QUIZ);
    private static final List<String> OLD_BETWEEN = List.of(OLD_IDLE, IDLE, BARE_IDLE, "{}");
    /** Three items for every prize and all nine events. */
    private static final String FULL = fullest(NEXT).replace("brew a potion.\"}", """
            brew a potion."},
            {"name":"Type Catch Contest","id":"type_catch_contest","mode":"ranking","about":"Catch Pokémon of one type. Most points wins."},
            {"name":"Battle Blitz","id":"battle_blitz","mode":"ranking","about":"Win Pokémon battles. Most points wins."},
            {"name":"Apricorn Harvest","id":"apricorn_harvest","mode":"ranking","about":"Pick apricorns. Most points wins."}""");
    private static final List<String> FULL_BETWEEN = Stream.concat(Stream.of(FULL),
            RESULTS.stream().map(last -> with(FULL, fullest(last)))).toList();
    private static final List<String> BETWEEN = Stream.of(OLD_BETWEEN.stream(), Stream.of(NEXT), RESULTS.stream().map(last -> with(NEXT, last)),
            FULL_BETWEEN.stream())
            .flatMap(states -> states).toList();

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

    /** Every state, without the older spellings of a list, a quiz and points. */
    static Stream<Arguments> pages() {
        return Stream.concat(LIVE.stream(), BETWEEN.stream()).filter(events -> !Set.of(LIST, LIST_1_3, QUESTION, POINTS).contains(events))
                .flatMap(events -> Stream.concat(SIZES.stream().map(size -> Arguments.of(events, size[0], size[1], WIDE_ADVANCE)),
                        Stream.of(Arguments.of(events, 551, 271, MODERN_ADVANCE))));
    }

    static Stream<Arguments> sizes() {
        return SIZES.stream().flatMap(size -> Stream.of(WIDE_ADVANCE, MODERN_ADVANCE).map(advance -> Arguments.of(size[0], size[1], advance)));
    }

    static Stream<Arguments> windows() {
        return WINDOWS.stream().flatMap(size -> Stream.of(WIDE_ADVANCE, MODERN_ADVANCE).map(advance -> Arguments.of(size[0], size[1], advance)));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "490, 220"})
    void aRunningEventStandsNextToABoardOfTheSameHeight(int width, int height) {
        for (int[] need : new int[][] {{100, 80}, {height, 80}, {100, height}, {height + 40, 80}, {100, height + 60}}) {
            Layout layout = Layout.running(width, height, need[0], need[1]);
            int total = Math.max(height, Math.max(need[0], need[1]));
            assertEquals(new Rect(0, 0, Layout.stageWidth(width), total), layout.stage());
            assertEquals(new Rect(layout.stage().right() + EventsView.GAP, 0, Layout.boardWidth(width), total), layout.board());
            assertEquals(width, layout.board().right());
            assertEquals(0, layout.prizes().height() + layout.types().height());
            assertEquals(total, layout.height());
        }
    }

    @Test
    void aNarrowPageStacksTheStageAndTheBoard() {
        Layout live = Layout.running(489, 400, 150, 120);
        assertEquals(new Rect(0, 0, 489, 270), live.stage());
        assertEquals(new Rect(0, 280, 489, 120), live.board());
        assertEquals(400, live.height());
        assertEquals(280, Layout.running(489, 220, 150, 120).height());
    }

    @Test
    void betweenEventsEachColumnFillsTheHeightByItself() {
        Rect clock = new Rect(0, 0, 416, 90);
        Rect prizes = new Rect(0, 100, 416, 250);
        assertEquals(new Layout(clock, new Rect(426, 0, 234, 166), prizes, new Rect(426, 176, 234, 174)),
                Layout.between(660, 350, 74, 151, 218, 142, false));
        for (int results : new int[] {60, 109, 198}) {
            Layout layout = Layout.between(660, 350, 74, results, 218, 142, false);
            assertEquals(List.of(clock, prizes), List.of(layout.stage(), layout.prizes()), "the last result does not move the clock or the prizes");
            assertEquals(350, layout.height());
        }
        assertEquals(384, Layout.between(660, 350, 74, 151, 300, 142, false).height());
        assertEquals(384, Layout.between(660, 350, 74, 151, 300, 142, false).types().bottom());
    }

    @Test
    void aPartThatIsNotThereLeavesItsRoomToTheOthers() {
        Layout withoutTypes = Layout.between(660, 350, 74, 151, 218, 0, false);
        assertEquals(List.of(new Rect(0, 100, 416, 250), new Rect(426, 0, 234, 350)), List.of(withoutTypes.prizes(), withoutTypes.board()));
        assertEquals(0, withoutTypes.types().height());
        Layout withoutPrizes = Layout.between(660, 350, 74, 151, 0, 142, false);
        assertEquals(List.of(new Rect(0, 0, 416, 166), new Rect(426, 0, 234, 166), new Rect(0, 176, 660, 174)),
                List.of(withoutPrizes.stage(), withoutPrizes.board(), withoutPrizes.types()));
        assertEquals(0, withoutPrizes.prizes().height());
        Layout alone = Layout.between(660, 350, 74, 151, 0, 0, false);
        assertEquals(List.of(new Rect(0, 0, 416, 350), new Rect(426, 0, 234, 350)), List.of(alone.stage(), alone.board()));
        assertEquals(350, alone.height());
    }

    @Test
    void betweenEventsANarrowPagePutsAnEmptyResultLast() {
        Rect stage = new Rect(0, 0, 489, 150);
        assertEquals(new Layout(stage, new Rect(0, 160, 489, 60), new Rect(0, 230, 489, 90), new Rect(0, 330, 489, 70)),
                Layout.between(489, 400, 150, 60, 90, 40, false));
        assertEquals(new Layout(stage, new Rect(0, 310, 489, 90), new Rect(0, 160, 489, 90), new Rect(0, 260, 489, 40)),
                Layout.between(489, 400, 150, 60, 90, 40, true));
        assertEquals(370, Layout.between(489, 220, 150, 60, 90, 40, true).height());
        assertEquals(new Rect(0, 160, 489, 240), Layout.between(489, 400, 150, 60, 0, 0, false).board());
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void thePrizesStandBelowTheClockAndWhatComesNextBelowTheResult(int width, int height, int advance) throws ReflectiveOperationException {
        String nobody = with(NEXT, "{\"lastTitle\":\"Fishing Derby\",\"lastMode\":\"ranking\",\"lastTop\":[],\"lastScorers\":0}");
        for (String events : Stream.concat(Stream.of(NEXT, nobody, OLD_IDLE, IDLE), RESULTS.stream().map(last -> with(NEXT, last))).toList()) {
            Layout layout = laidOut(view(page(events, width, height, advance))).layout();
            if (width >= EventsView.SIDE_BY_SIDE) {
                for (List<Rect> column : List.of(List.of(layout.stage(), layout.prizes()), List.of(layout.board(), layout.types()))) {
                    Rect above = column.getFirst();
                    Rect below = column.getLast();
                    assertEquals(List.of(above.x(), above.width(), above.bottom() + EventsView.GAP), List.of(below.x(), below.width(), below.y()), events);
                    assertEquals(layout.height(), below.bottom(), events);
                }
            } else {
                boolean empty = EventsView.emptyLast(json(events));
                List<Rect> order = empty ? List.of(layout.stage(), layout.prizes(), layout.types(), layout.board())
                        : List.of(layout.stage(), layout.board(), layout.prizes(), layout.types());
                for (int i = 1; i < order.size(); i++) {
                    assertEquals(order.get(i - 1).bottom() + EventsView.GAP, order.get(i).y(), events);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"next\":60} | true",
            "{\"lastTitle\":\"Fishing Derby\",\"lastTop\":[]} | true",
            "{\"lastTitle\":\"Fishing Derby\",\"lastScorers\":7} | false",
            "{\"lastTitle\":\"Precision Craft\",\"lastMode\":\"finish\",\"lastWinners\":0} | true",
            "{\"lastRank\":null,\"lastScore\":null,\"lastReward\":null,\"lastWinners\":null,\"lastTop\":null,\"lastAnswer\":null} | true",
            "{\"lastTop\":[{\"name\":\"Alex\",\"value\":\"1\"}]} | false",
            "{\"lastTitle\":\"Trivia\",\"lastAnswer\":\"Obsidian\",\"lastWinners\":0} | false",
            "{\"lastTitle\":\"Trivia\",\"lastWinners\":2} | false",
            "{\"lastRank\":6} | false",
            "{\"lastScore\":3} | false",
            "{\"lastReward\":{\"coins\":25}} | false",
            "{\"title\":\"Trivia\"} | false"})
    void onlyALastEventWithoutAnyResultIsEmpty(String events, boolean empty) {
        assertEquals(empty, EventsView.emptyLast(json(events)));
    }

    @Test
    void thePartsMoveBelowEachOtherJustUnderTheBreakpoint() throws ReflectiveOperationException {
        assertEquals(490, EventsView.SIDE_BY_SIDE);
        for (String events : List.of(WORD, LIST)) {
            Layout beside = laidOut(view(page(events, 490, 220))).layout();
            assertEquals(0, beside.board().y());
            assertEquals(beside.stage().right() + EventsView.GAP, beside.board().x());
            assertEquals(490, beside.board().right());
            assertEquals(beside.height(), beside.board().height());

            Layout stacked = laidOut(view(page(events, 489, 220))).layout();
            assertEquals(new Rect(0, 0, 489, stacked.stage().height()), stacked.stage());
            assertEquals(new Rect(0, stacked.stage().bottom() + EventsView.GAP, 489, stacked.board().height()), stacked.board());
            assertEquals(stacked.height(), stacked.board().bottom());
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
        assertTrue(layout.prizes().height() >= laidOut.prizes().height());
        assertTrue(layout.types().height() >= laidOut.types().height());
        List<Rect> parts = Stream.of(layout.stage(), layout.board(), layout.prizes(), layout.types()).filter(part -> part.height() > 0).toList();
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
        assertNoTextIsCutOff(page);
        assertEverythingToPressIsNamedAndApart(page.targets());
    }

    @ParameterizedTest
    @MethodSource("pages")
    void everyColorKeepsItsMeaning(String events, int width, int height, int advance) throws ReflectiveOperationException {
        HubPage page = page(events, width, height, advance);
        ViewCanvas canvas = page.canvas();
        JsonObject snapshot = json(events);
        boolean live = EventsView.live(snapshot);
        List<ViewCanvas.Text> praise = sentence(canvas, PRAISE);
        assertEquals(snapshot.has("lastRank"), !praise.isEmpty(), () -> canvas.joined());
        assertTrue(praise.stream().allMatch(line -> line.color() == UiPalette.GOLD), () -> "The wrong color for " + praise);
        for (ViewCanvas.Text text : canvas.texts) {
            assertTrue(praise.contains(text) || text.value().matches(MEANINGS.getOrDefault(text.color(), "")), () -> "The wrong color for " + text);
            int behind = canvas.fills.stream().filter(fill -> inside(fill.area(), text.area())).reduce((below, above) -> above).orElseThrow().color();
            boolean dark = text.color() == UiPalette.BACKDROP;
            assertTrue(dark ? behind == UiPalette.CYAN : SURFACES.contains(behind), () -> "Hard to read: " + text);
        }
        Rect stage = laidOut(view(page)).layout().stage();
        List<Rect> coins = canvas.icons(ShopArt.Icon.COIN);
        for (ViewCanvas.Fill fill : canvas.fills) {
            boolean coin = ShopArt.COIN_INKS.contains(fill.color()) && coins.stream().anyMatch(area -> inside(area, fill.area()));
            assertTrue(coin || SURFACES.contains(fill.color()) || MARKS.contains(fill.color()), () -> "Not in the palette: " + fill);
            assertTrue(fill.color() != UiPalette.CYAN || inside(stage, fill.area()), () -> "Only the stage has something to do: " + fill);
        }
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

    private static void assertNoTextIsCutOff(HubPage page) {
        assertTrue(page.canvas().texts.stream().noneMatch(text -> text.value().endsWith("...")), () -> page.canvas().joined());
        for (HubPage.Target button : page.targets().stream().filter(target -> Set.of(SEND, SUBMIT, BAR).contains(target.label())).toList()) {
            assertTrue(page.canvas().texts.stream().anyMatch(text -> inside(button.area(), text.area())), () -> "No words on " + button);
        }
    }

    private static void assertEverythingToPressIsNamedAndApart(List<HubPage.Target> targets) {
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

    @Test
    void theOwnersSizeStillShowsEveryPrizeAndEveryEvent() throws ReflectiveOperationException {
        for (String events : FULL_BETWEEN) {
            for (int advance : ADVANCES) {
                HubPage page = page(events, 660, 350, advance);
                ViewCanvas canvas = page.canvas();
                Rect prizes = laidOut(view(page)).layout().prizes();
                int rewards = json(events).getAsJsonArray("rewards").size();
                for (ShopArt.Icon icon : List.of(ShopArt.Icon.COIN, ShopArt.Icon.XP)) {
                    assertEquals(rewards, canvas.icons(icon).stream().filter(area -> inside(prizes, area)).count(), events);
                }
                for (Item item : List.of(Items.DIAMOND, Items.EMERALD, Items.GOLDEN_CARROT)) {
                    assertEquals(rewards, canvas.stacks.stream().filter(shown -> shown.stack().is(item) && inside(prizes, shown.area())).count(), events);
                }
                json(events).getAsJsonArray("types").forEach(type -> {
                    String name = type.getAsJsonObject().get("name").getAsString();
                    assertFalse(sentence(canvas, name).isEmpty(), () -> name + " is not in " + canvas.joined());
                });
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
    @MethodSource("windows")
    void everyStateOpensWithItsControlsInTheWindow(int width, int height, int advance) {
        for (String events : Stream.concat(LIVE.stream(), BETWEEN.stream()).toList()) {
            HubPage page = page(events, width, height, advance);
            for (String label : controls(json(events))) {
                Rect button = target(page, label).area();
                assertTrue(inside(page.visible(), button), () -> label + " is at " + button + " and the window ends at " + height + " in " + events);
            }
        }
    }

    @ParameterizedTest
    @MethodSource("windows")
    void theArrowsReachTheBarInEveryWindow(int width, int height, int advance) {
        List<String> states = new ArrayList<>(RANKINGS);
        states.addAll(List.of(FINISH, NEXT));
        RESULTS.forEach(last -> states.add(with(NEXT, last)));
        for (String events : states) {
            HubPage page = page(events.replace("\"bossbar\":false", "\"bossbar\":true"), width, height, advance);
            for (int i = 0; i < 2 * page.targets().size() && !tip(page).contains("It is on now"); i++) {
                page.press(i % 2 == 0 ? InputConstants.KEY_DOWN : InputConstants.KEY_RIGHT);
            }
            assertTrue(tip(page).contains("It is on now"), () -> "The arrows do not reach the button: " + page.targets());
            assertTrue(inside(page.visible(), target(page, BAR).area()), events);
            page.press(InputConstants.KEY_RETURN);
            assertEquals(List.of("event_toggle_bossbar:"), page.actions(), events);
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
            "{\"title\":\"Fishing Derby\",\"mode\":\"ranking\"} | true | false",
            "{\"title\":\"Fishing Derby\",\"mode\":\"ranking\",\"goalUnit\":\"answer\"} | true | false",
            "{\"title\":\"Fishing Derby\",\"goalUnit\":\"points\"} | false | false",
            "{\"title\":\"Fishing Derby\"} | false | false",
            "{\"mode\":\"ranking\"} | false | false",
            "{\"lastTitle\":\"Fishing Derby\",\"lastMode\":\"ranking\"} | false | false",
            "{\"title\":\"Scavenger Hunt\",\"mode\":\"finish\",\"goalUnit\":\"items\"} | false | false",
            "{\"title\":\"Trivia\",\"mode\":\"answer\",\"goalUnit\":\"answer\"} | false | true",
            "{\"title\":\"Trivia\",\"goalUnit\":\"answer\"} | false | true",
            "{\"title\":\"Trivia\",\"mode\":\"relay\",\"goalUnit\":\"answer\"} | false | true"})
    void theServerSaysWhatKindOfEventRuns(String events, boolean ranking, boolean quiz) {
        assertEquals(ranking, EventsView.ranking(json(events)));
        assertEquals(quiz, EventsView.quiz(json(events)));
    }

    @Test
    void aRankingHasNoGoalToReachAndNothingToHandIn() {
        JsonObject events = json("{\"id\":\"scavenger_hunt\",\"title\":\"Fishing Derby\",\"mode\":\"ranking\",\"goal\":50,\"goalUnit\":\"points\"}");
        assertFalse(EventsView.canSubmit(events), "only an old server leaves out what takes items");
        events.addProperty("reached", true);
        assertFalse(EventsView.reached(events));
        events.addProperty("canSubmit", true);
        assertTrue(EventsView.canSubmit(events), "the server knows best");
    }

    @ParameterizedTest
    @MethodSource("windows")
    void aRankingNeverSpeaksOfAGoal(int width, int height, int advance) {
        for (String events : RANKINGS) {
            HubPage page = page(events, width, height, advance);
            String shown = page.canvas().joined() + page.targets();
            for (String wrong : List.of("goal", "Goal", "Together", "reaches", "Your progress", "Old text")) {
                assertFalse(shown.contains(wrong), () -> wrong + " in " + shown);
            }
            assertTrue(page.target(SUBMIT).isEmpty());
            assertTrue(page.target(SEND).isEmpty());
        }
    }

    @ParameterizedTest
    @MethodSource("windows")
    void theModeChangesNothingForAListOrAQuiz(int width, int height, int advance) {
        at(1000);
        for (String events : List.of(LIST, LIST_1_3, WORD, WORD_WRONG, WORD_RIGHT, QUESTION)) {
            HubPage before = page(events, width, height, advance);
            HubPage after = page(mode(EventsView.quiz(json(events)) ? "answer" : "finish", events), width, height, advance);
            assertEquals(before.canvas().texts, after.canvas().texts, events);
            assertEquals(before.targets(), after.targets(), events);
            assertEquals(before.content(), after.content(), events);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Scavenger Hunt\",\"canSubmit\":true} | true",
            "{\"title\":\"Trivia\",\"canSubmit\":false} | false",
            "{\"title\":\"Trivia\"} | true",
            "{\"title\":\"Fishing Derby\",\"mode\":\"ranking\"} | false",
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
            "{\"title\":\"Fishing Derby\",\"mode\":\"ranking\",\"top\":[]} | No scores yet",
            "{\"title\":\"Fishing Derby\",\"mode\":\"ranking\",\"scorers\":7} | Standings unavailable",
            "{\"title\":\"Fishing Derby\",\"score\":2} | Standings unavailable",
            "{\"lastTitle\":\"Fishing Derby\",\"lastScorers\":7} | Standings unavailable",
            "{\"lastTitle\":\"Fishing Derby\",\"lastRank\":4,\"lastScore\":30} | Standings unavailable",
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
            "{\"title\":\"Fishing Derby\",\"mode\":\"ranking\",\"reward\":\"5 XP\"} | ''",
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

    @ParameterizedTest
    @CsvSource({"660, 350", "364, 172"})
    void aRunningEventSaysNothingAboutTheLastOne(int width, int height) {
        at(1000);
        for (String events : LIVE) {
            HubPage alone = page(events, width, height);
            for (String last : RESULTS) {
                HubPage both = page(with(events, last), width, height);
                assertEquals(alone.canvas().texts, both.canvas().texts, events);
                assertEquals(alone.targets(), both.targets(), events);
                assertEquals(alone.content(), both.content(), events);
            }
        }
    }

    @ParameterizedTest
    @MethodSource("windows")
    void theAnswerIsToldWhenTheRoundIsOver(int width, int height, int advance) {
        for (String last : List.of(LAST_QUIZ, LAST_UNSOLVED)) {
            HubPage page = page(with(NEXT, last), width, height, advance);
            assertTrue(page.canvas().joined().contains("Obsidian"), () -> page.canvas().joined());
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
    @ValueSource(strings = {"right", "list", "points", "ranking", "idle", "result", "unavailable"})
    void theAnswerBoxGoesAwayWithItsQuiz(String next) throws ReflectiveOperationException {
        HubPage page = page(WORD, 660, 350);
        page.type("diamond");
        Rect send = target(page, SEND).area();
        page.show(switch (next) {
            case "right" -> root(WORD_RIGHT);
            case "list" -> root(LIST);
            case "points" -> root(POINTS);
            case "ranking" -> root(RANKED_UNSCORED);
            case "idle" -> root(IDLE);
            case "result" -> root(with(NEXT, LAST_QUIZ));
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

    private static String with(String events, String more) {
        JsonObject both = json(events);
        json(more).entrySet().forEach(field -> both.add(field.getKey(), field.getValue()));
        return both.toString();
    }

    private static String without(String events, String... fields) {
        JsonObject rest = json(events);
        List.of(fields).forEach(rest::remove);
        return rest.toString();
    }

    /** The same with three items per reward and the longest names of players. */
    private static String fullest(String events) {
        return events.replaceAll("\"items\":\\[\\s*(\\{[^}]*})]",
                        "\"items\":[$1,{\"id\":\"minecraft:emerald\",\"count\":16},{\"id\":\"minecraft:golden_carrot\",\"count\":64}]")
                .replace("\"Mira\"", "\"LongestPlayer_16\"").replace("\"Otis\"", "\"AnotherLongName2\"").replace("\"Jun\"", "\"ThirdLongPlayer3\"");
    }

    private static String mode(String mode, String events) {
        return with(events, "{\"mode\":\"" + mode + "\"}");
    }

    private static String prize(String name, int coins, int xp, int diamonds, String kind) {
        return """
                {"name":"%s","value":"%d coins, %d XP, %dx Diamond","parts":{"coins":%d,"xp":%d,"items":[
                {"id":"minecraft:diamond","count":%d}]},%s}"""
                .formatted(name, coins, xp, diamonds, coins, xp, diamonds, kind);
    }

    /** What the player can press in the stage. */
    private static List<String> controls(JsonObject events) {
        List<String> controls = new ArrayList<>(List.of(BAR));
        if (EventsView.canSubmit(events)) {
            controls.add(SUBMIT);
        }
        if (HubData.string(events, "canAnswer").equals("true")) {
            controls.add(SEND);
        }
        return controls;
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

    /** The lines that together read as this sentence; empty when it is not there. */
    private static List<ViewCanvas.Text> sentence(ViewCanvas canvas, String value) {
        for (int first = 0; first < canvas.texts.size(); first++) {
            String read = canvas.texts.get(first).value();
            int next = first + 1;
            while (next < canvas.texts.size() && value.startsWith(read + " " + canvas.texts.get(next).value())) {
                read += " " + canvas.texts.get(next).value();
                next++;
            }
            if (read.equals(value)) {
                return List.copyOf(canvas.texts.subList(first, next));
            }
        }
        return List.of();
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
