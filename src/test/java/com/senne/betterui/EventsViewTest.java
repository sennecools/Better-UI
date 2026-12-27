package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.EventsView.Layout;
import com.senne.betterui.EventsView.Needs;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventsViewTest {
    private static final int TEXT_HEIGHT = 9;
    private static final int BUTTON_HEIGHT = 20;
    private static final int WIDE_ADVANCE = 6;
    private static final int MODERN_ADVANCE = 5;
    private static final List<int[]> SIZES = List.of(new int[] {660, 350}, new int[] {544, 238}, new int[] {524, 238},
            new int[] {364, 172}, new int[] {364, 162}, new int[] {340, 150}, new int[] {339, 150}, new int[] {300, 150}, new int[] {204, 90}, new int[] {660, 60});

    private static final String REWARDS = """
            "rewards":[{"name":"1st place","value":"500 coins, 250 XP, 5x Diamond"},{"name":"2nd place","value":"300 coins, 150 XP"},
            {"name":"3rd place","value":"150 coins"},{"name":"Everyone who scores","value":"50 coins, 25 XP"},
            {"name":"Community goal (100 points)","value":"100 coins, 50 XP, 2x Emerald, +2 more"}]""";
    private static final String STANDINGS = """
            [{"name":"Alex","value":"42"},{"name":"LongPlayerName16","value":"30"},{"name":"Steve","value":"21"},
            {"name":"Robin","value":"9"},{"name":"Sam","value":"3"}]""";
    private static final String HUNT = """
            {"title":"Scavenger Hunt","remaining":522,"score":30,"rank":2,"canSubmit":true,"bossbar":true,
            "objective":"Find and submit each listed item. The fastest players earn bonus points!\\nOak Log, Bread, Iron Ingot",
            "top":%s,%s}""".formatted(STANDINGS, REWARDS);
    private static final String IDLE = """
            {"next":4210,"canSubmit":false,"bossbar":false,"lastTitle":"Fishing Derby","lastTop":%s,%s,
            "types":[{"name":"Scavenger Hunt"},{"name":"Fishing Derby"},{"name":"Trivia"},{"name":"Word Scramble"},{"name":"Variety Mob Bounty"},
            {"name":"Precision Craft"},{"name":"Type Catch Contest"},{"name":"Battle Blitz"},{"name":"Apricorn Harvest"}]}""".formatted(STANDINGS, REWARDS);
    private static final String OLD_LIVE = "{\"title\":\"Trivia\",\"remaining\":75,\"top\":[]}";
    private static final String OLD_IDLE = "{\"next\":60}";
    private static final String NO_REMAINING_TIME = "{\"title\":\"Trivia\"}";

    private static final String QUIZ_REWARDS = """
            "reward":"150 coins, 100 XP, 1x Allthemodium Nugget","rewards":[{"name":"Right answer","value":"150 coins, 100 XP, 1x Allthemodium Nugget"},
            {"name":"Community goal (100 points)","value":"100 coins, 50 XP, 8x Bottle o' Enchanting"}]""";
    private static final String EVENT_REWARDS = """
            "reward":"300 coins, 150 XP, 3x Diamond","partReward":"50 coins, 25 XP","rewards":[{"name":"Reach the goal","value":"300 coins, 150 XP, 3x Diamond"},
            {"name":"Take part","value":"50 coins, 25 XP"},{"name":"Community goal (100 points)","value":"100 coins, 50 XP, 8x Bottle o' Enchanting"}]""";
    private static final String WORD = """
            {"id":"word_scramble","round":"1","title":"Word Scramble","remaining":72,"duration":90,"task":"Unscramble DNOIMAD",
            "how":"Type the word in chat or in the answer box. Nobody else sees your answer.","objective":"Old text","score":0,"top":[],"bossbar":true,
            "goal":1,"progress":0,"goalUnit":"answer","reached":false,"canSubmit":false,"canAnswer":true,%s}""".formatted(QUIZ_REWARDS);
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
    private static final String POINTS = """
            {"id":"fishing_derby","round":"1","title":"Fishing Derby","remaining":522,"duration":600,"task":"Catch fish",
            "how":"5 points per catch, 15 for treasure. Move or look around between catches.","score":15,"rank":3,"top":%s,"bossbar":true,
            "goal":50,"progress":15,"goalUnit":"points","reached":false,"canSubmit":false,"canAnswer":false,%s}""".formatted(STANDINGS, EVENT_REWARDS);
    private static final String POINTS_REACHED = POINTS.replace("\"progress\":15", "\"progress\":65").replace("\"reached\":false", "\"reached\":true");
    private static final String KINDS = """
            {"next":4210,"canSubmit":false,"bossbar":true,"lastTitle":"Word Scramble","lastTop":%s,"lastAnswer":"Diamond","rewards":[
            {"name":"Word Scramble and Trivia","value":"150 coins, 100 XP, 1x Allthemodium Nugget"},{"name":"Other events: reach the goal","value":"300 coins, 150 XP"},
            {"name":"Other events: take part","value":"50 coins, 25 XP"},{"name":"Community goal (100 points)","value":"100 coins, 50 XP"}],
            "types":[{"id":"scavenger_hunt","name":"Scavenger Hunt","about":"Find and hand in the items"},
            {"id":"fishing_derby","name":"Fishing Derby","about":"Catch fish for points"},{"id":"trivia","name":"Trivia","about":"Answer the question"},
            {"id":"word_scramble","name":"Word Scramble","about":"Put the letters in the right order"},
            {"id":"variety_mob_bounty","name":"Variety Mob Bounty","about":"Defeat every mob on the list"},
            {"id":"precision_craft","name":"Precision Craft","about":"Craft or brew everything on the list"}]}""".formatted(STANDINGS);

    static Stream<Arguments> pages() {
        return Stream.of(HUNT, IDLE, OLD_LIVE, OLD_IDLE, NO_REMAINING_TIME, "{}",
                        WORD, WORD_WRONG, WORD_RIGHT, QUESTION, LIST, POINTS, POINTS_REACHED, KINDS)
                .flatMap(events -> SIZES.stream().flatMap(size -> Stream.of(WIDE_ADVANCE, MODERN_ADVANCE)
                        .map(advance -> Arguments.of(events, size[0], size[1], advance))));
    }

    static Stream<Arguments> sizes() {
        return SIZES.stream().map(size -> Arguments.of(size[0], size[1]));
    }

    @ParameterizedTest
    @MethodSource("pages")
    void everythingStaysInsideItsCardWithoutOverlap(String events, int width, int height, int advance) {
        Page page = page(events, width, height, advance);
        Rect content = new Rect(0, 0, width, page.height);
        assertTrue(page.height >= height);
        assertSeparate(page.cards, "cards");
        for (Rect card : page.cards) {
            assertInside(content, card);
        }
        List<Rect> items = new ArrayList<>(page.icons);
        page.texts.forEach(text -> items.add(text.area()));
        page.buttons.forEach(button -> items.add(button.area()));
        assertSeparate(items, "items");
        for (Rect item : Stream.of(items, page.fills, page.inputs).flatMap(List::stream).toList()) {
            assertTrue(page.cards.stream().anyMatch(card -> inside(card, item)), () -> item + " is outside every card");
        }
    }

    @ParameterizedTest
    @MethodSource("pages")
    void textIsNeverDrawnWithoutRoom(String events, int width, int height, int advance) {
        Page page = page(events, width, height, advance);
        assertTrue(page.texts.stream().allMatch(text -> text.room() > 0));
        assertTrue(page.buttons.stream().allMatch(button -> button.label().length() * advance <= button.area().width() - 8),
                () -> "Cut off button in " + page.buttons);
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 6", "660, 350, 5", "544, 238, 6", "524, 238, 6", "524, 238, 5", "364, 172, 6", "364, 172, 5", "364, 162, 5"})
    void theWholeStageIsVisibleWithoutScrolling(int width, int height, int advance) {
        for (String events : List.of(HUNT, IDLE)) {
            Page page = page(events, width, height, advance);
            assertTrue(page.buttons.stream().allMatch(button -> button.area().bottom() <= height), () -> page.buttons.toString());
            assertTrue(page.cards.getFirst().bottom() <= height && page.cards.get(1).bottom() <= height, () -> page.cards.toString());
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "544, 238", "524, 238", "364, 172", "364, 162", "340, 150", "339, 150", "300, 150", "244, 150"})
    void theTaskTheAnswerBoxAndTheButtonsAreVisibleWithoutScrolling(int width, int height) {
        for (String events : List.of(WORD, WORD_WRONG, WORD_RIGHT, QUESTION, POINTS, POINTS_REACHED)) {
            Page page = page(events, width, height, WIDE_ADVANCE);
            assertTrue(page.cards.getFirst().bottom() <= height, () -> page.cards.toString());
            assertTrue(page.buttons.stream().allMatch(button -> button.area().bottom() <= height), () -> page.buttons.toString());
            assertTrue(page.inputs.stream().allMatch(input -> input.bottom() <= height), () -> page.inputs.toString());
        }
    }

    @Test
    void aSmallWindowMovesTheClockIntoTheHeader() {
        Page small = page(WORD, 364, 172, WIDE_ADVANCE);
        assertTrue(small.shows("1:12"));
        assertFalse(small.shows("Time left"));
        Page large = page(WORD, 660, 350, WIDE_ADVANCE);
        assertFalse(large.shows("1:12"));
        assertTrue(large.shows("Time left"));
    }

    @Test
    void theFullScreenNeedsNoScrolling() {
        assertEquals(350, page(HUNT, 660, 350, WIDE_ADVANCE).height);
        assertEquals(350, page(IDLE, 660, 350, WIDE_ADVANCE).height);
        for (String events : List.of(WORD, WORD_RIGHT, QUESTION, LIST, POINTS, KINDS)) {
            assertEquals(350, page(events, 660, 350, WIDE_ADVANCE).height);
        }
    }

    @Test
    void theKindsStayUnderTheClockWhenOnlyTheRewardsDoNotFit() {
        Needs needs = new Needs(w -> 71, w -> 144, w -> 155, w -> 141);
        Layout layout = Layout.of(524, 238, needs, true);
        assertEquals(new Rect(0, 0, 305, 73), layout.stage());
        assertEquals(new Rect(315, 0, 209, 238), layout.podium());
        assertEquals(new Rect(0, 83, 305, 155), layout.types());
        assertEquals(new Rect(0, 248, 524, 141), layout.rewards());
        assertEquals(238, page(KINDS, 524, 238, WIDE_ADVANCE).cards.get(2).bottom());
        assertEquals(248, Layout.of(524, 238, needs).types().y(), "a page without explanations keeps its old layout");
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void anUnavailablePageFillsTheScreenWithOneCard(int width, int height) {
        Page page = new Page(WIDE_ADVANCE);
        assertEquals(height, new EventsView().draw(page, new JsonObject(), width, height));
        assertEquals(List.of(new Rect(0, 0, width, height)), page.cards);
        assertEquals(List.of(), page.buttons);
        assertTrue(page.shows("Not available on this server"));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "544, 238", "364, 162", "340, 100"})
    void theColumnsFillTheScreenWhenTheyFit(int width, int height) {
        Layout layout = Layout.of(width, height, new Needs(w -> 60, w -> 50, w -> 20, w -> 30));
        assertEquals(height, layout.height());
        assertEquals(height, layout.types().bottom());
        assertEquals(height, layout.rewards().bottom());
        assertEquals(width, layout.podium().right());
        assertEquals(EventsView.GAP, layout.podium().x() - layout.stage().right());
        assertEquals(EventsView.GAP, layout.types().y() - layout.stage().bottom());
        assertEquals(EventsView.GAP, layout.rewards().y() - layout.podium().bottom());
        assertTrue(layout.stage().width() > layout.podium().width());
    }

    @Test
    void detailsMoveBelowTheStageAndPodiumWhenTheColumnsAreTooTall() {
        Layout layout = Layout.of(364, 162, new Needs(w -> 150, w -> 90, w -> 60, w -> 70));
        assertEquals(162, layout.stage().height());
        assertEquals(162, layout.podium().height());
        assertEquals(new Rect(0, 172, 364, 60), layout.types());
        assertEquals(new Rect(0, 242, 364, 70), layout.rewards());
        assertEquals(312, layout.height());
    }

    @Test
    void narrowScreensStackEverySection() {
        Layout layout = Layout.of(EventsView.SIDE_BY_SIDE - 1, 500, new Needs(w -> 100, w -> 90, w -> 0, w -> 70));
        assertEquals(new Rect(0, 0, 339, 320), layout.stage());
        assertEquals(new Rect(0, 330, 339, 90), layout.podium());
        assertEquals(new Rect(0, 430, 339, 70), layout.rewards());
        assertEquals(500, layout.height());
    }

    @Test
    void aLiveEventShowsItsOwnStandingsObjectiveAndRewards() {
        Page page = page(HUNT, 660, 350, WIDE_ADVANCE);
        for (String text : List.of("Live event", "Scavenger Hunt", "Time left", "Objective", "30", "#2", "Leaderboard", "Alex", "42", "Sam",
                "Rewards", "Community goal (100 points)", "500 coins, 250 XP, 5x Diamond")) {
            assertTrue(page.shows(text), text);
        }
        assertTrue(page.shows("Oak Log, Bread, Iron Ingot"), "targets start on their own line");
        assertFalse(page.shows("Possible events"));
    }

    @Test
    void anIdlePageShowsTheLastResultAndWhatCanComeNext() {
        Page page = page(IDLE, 660, 350, WIDE_ADVANCE);
        for (String text : List.of("Next event in", "Last event", "Fishing Derby", "Alex", "42", "Possible events", "Apricorn Harvest", "Rewards")) {
            assertTrue(page.shows(text), text);
        }
        assertFalse(page.shows("Live event"));
        assertFalse(page.shows("Score"));
        assertEquals(List.of("BossBar [OFF]"), page.labels());
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void aRunningEventIsAlwaysMarkedLive(int width, int height) {
        Page page = page(HUNT, width, height, WIDE_ADVANCE);
        assertTrue(page.shows("Live event") || page.shows("Live"));
        assertFalse(page(IDLE, width, height, WIDE_ADVANCE).shows("Live"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Trivia\",\"remaining\":31} | Time left | false",
            "{\"title\":\"Trivia\",\"remaining\":30} | Ending soon | true",
            "{\"title\":\"Trivia\",\"remaining\":0} | Ending soon | true",
            "{\"next\":10} | Next event in | false"})
    void theLastSecondsAreNamedAndAccented(String events, String caption, boolean accented) {
        Page page = page(events, 660, 350, WIDE_ADVANCE);
        assertTrue(page.shows(caption));
        assertEquals(accented, page.fillColors.contains(UiPalette.CYAN));
    }

    @ParameterizedTest
    @MethodSource("pages")
    void onlyNeutralColorsAndTheAccentAreUsed(String events, int width, int height, int advance) {
        Page page = page(events, width, height, advance);
        assertTrue(Set.of(UiPalette.TEXT, UiPalette.MUTED, UiPalette.CYAN).containsAll(page.textColors));
        assertTrue(Set.of(UiPalette.TEXT, UiPalette.MUTED, UiPalette.CYAN, UiPalette.BACKDROP).containsAll(page.fillColors));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Trivia\",\"top\":[]} | No scores yet",
            "{\"title\":\"Trivia\",\"lastTitle\":\"Fishing Derby\",\"lastTop\":[{\"name\":\"Alex\",\"value\":\"1\"}]} | No scores yet",
            "{\"lastTitle\":\"Trivia\",\"lastTop\":[]} | Nobody scored",
            "{\"next\":60} | No results yet"})
    void anEmptyPodiumSaysWhy(String events, String expected) {
        assertTrue(page(events, 660, 350, WIDE_ADVANCE).shows(expected));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Trivia\"} | Time left unknown",
            "{} | No event is running",
            "{\"next\":864000} | 10d 0h"})
    void aMissingOrVeryLongTimeIsWrittenOut(String events, String expected) {
        assertTrue(page(events, 660, 350, WIDE_ADVANCE).shows(expected));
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
        assertEquals(offered, page(events, 364, 172, WIDE_ADVANCE).labels().contains("Submit items"));
    }

    @Test
    void anExplainedEventReadsFromTheTaskDownToTheAnswerBox() {
        Page page = page(WORD, 660, 350, WIDE_ADVANCE);
        List<Integer> tops = Stream.of("Word Scramble", "Unscramble DNOIMAD", "Time left",
                        "Type the word in chat or in the answer box. Nobody else sees", "Everyone who gets it right wins 150 coins, 100 XP, 1x",
                        AnswerBox.PLACEHOLDER, "Press Enter to send")
                .map(text -> page.textArea(text).y()).toList();
        assertEquals(tops.stream().sorted().distinct().toList(), tops);
        assertFalse(page.shows("Old text"));
        assertFalse(page.shows("Score"));
        assertTrue(page.shows("Got it right"));
        assertTrue(page.shows("Nobody yet"));
        assertEquals(List.of("Send", "BossBar [ON]"), page.labels());
    }

    @Test
    void aListShowsWhatIsDoneAndWhatIsLeft() {
        Page page = page(LIST, 660, 350, WIDE_ADVANCE);
        for (String text : List.of("Your progress", "2/6 items", "Oak Log", "Bread", "Iron Ingot", "Book and Quill", "Bone", "String", "You: #2")) {
            assertTrue(page.shows(text), text);
        }
        assertEquals(2, page.texts.stream().filter(text -> text.value().equals("✓")).count());
        assertEquals(List.of(), page.bars);
        assertEquals(List.of("BossBar [OFF]", "Submit items"), page.labels());
    }

    @Test
    void pointsFillABarUpToTheGoal() {
        Page page = page(POINTS, 660, 350, WIDE_ADVANCE);
        assertTrue(page.shows("15/50 points"));
        assertEquals(List.of(0.3), page.bars);
        Page reached = page(POINTS_REACHED, 660, 350, WIDE_ADVANCE);
        assertTrue(reached.shows("Goal reached!"));
        assertTrue(reached.shows("65/50 points"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"goalUnit\":\"answer\",\"reward\":\"5 XP\"} | Everyone who gets it right wins 5 XP",
            "{\"goalUnit\":\"items\",\"reward\":\"5 XP\"} | Everyone who finishes the list wins 5 XP",
            "{\"goalUnit\":\"mobs\",\"reward\":\"5 XP\"} | Everyone who finishes the list wins 5 XP",
            "{\"goalUnit\":\"points\",\"goal\":50,\"reward\":\"5 XP\"} | Everyone who reaches 50 points wins 5 XP",
            "{\"goalUnit\":\"answer\",\"reached\":true,\"reward\":\"5 XP\"} | Your reward: 5 XP",
            "{\"goalUnit\":\"points\",\"reached\":true,\"reward\":\"5 XP\"} | Your reward when the event ends: 5 XP",
            "{\"goalUnit\":\"answer\"} | ''"})
    void theRewardSaysWhoGetsIt(String events, String expected) {
        assertEquals(expected, EventsView.rewardLine(json(events)));
    }

    @Test
    void aRightAnswerReplacesTheAnswerBox() {
        Page page = page(WORD_RIGHT, 660, 350, WIDE_ADVANCE);
        assertEquals(List.of(), page.inputs);
        assertEquals(List.of("BossBar [ON]"), page.labels());
        assertTrue(page.shows("Right! Your reward comes when the round ends."));
        assertTrue(page.shows("You: #12"));
    }

    @ParameterizedTest
    @CsvSource({"word_scramble, 'Not the word, try again.'", "trivia, 'Not right, try again.'"})
    void aWrongAnswerSaysSoAndCountsTheTries(String id, String expected) {
        Page page = page(WORD_WRONG.replace("word_scramble", id), 660, 350, WIDE_ADVANCE);
        assertTrue(page.shows(expected));
        assertTrue(page.shows("12 tries"));
        assertEquals(1, page.inputs.size());
    }

    @Test
    void anOldServerGetsNoAnswerBox() {
        for (String events : List.of(HUNT, OLD_LIVE, IDLE)) {
            assertEquals(List.of(), page(events, 660, 350, WIDE_ADVANCE).inputs);
        }
    }

    @Test
    void theLastAnswerAndTheKindsAreExplainedBetweenEvents() {
        Page page = page(KINDS, 660, 350, WIDE_ADVANCE);
        for (String text : List.of("Next event in", "Last event", "The answer was: Diamond", "Possible events", "Precision Craft",
                "Craft or brew everything on the list")) {
            assertTrue(page.shows(text), text);
        }
        assertFalse(page(WORD.replace("\"score\":0", "\"lastAnswer\":\"Diamond\""), 660, 350, WIDE_ADVANCE).shows("The answer was: Diamond"));
    }

    @Test
    void enterSendsTheTrimmedAnswerOnce() {
        Typing typing = new Typing(WORD);
        typing.type("  diamond ");
        assertTrue(typing.press(InputConstants.KEY_RETURN));
        typing.press(InputConstants.KEY_NUMPADENTER);
        assertEquals(List.of("event_answer:diamond"), typing.page.actions);
        assertTrue(typing.draw(typing.events).shows("Checking..."));
    }

    @Test
    void anEmptyAnswerIsNotSent() {
        Typing typing = new Typing(WORD);
        typing.type("   ");
        assertTrue(typing.press(InputConstants.KEY_RETURN));
        assertEquals(List.of(), typing.page.actions);
    }

    @Test
    void theAnswerIsLimitedTo64Characters() {
        Typing typing = new Typing(WORD);
        typing.type("a".repeat(80));
        typing.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:" + "a".repeat(64)), typing.page.actions);
    }

    @Test
    void aSnapshotKeepsWhatIsBeingTyped() {
        Typing typing = new Typing(WORD);
        typing.type("dia");
        typing.draw(json(WORD));
        typing.type("mond");
        typing.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:diamond"), typing.page.actions);
    }

    @Test
    void aRefusedAnswerIsNotSentTwiceAndIsReplacedByTheNextOne() {
        Typing typing = new Typing(WORD);
        typing.type("nomadid");
        typing.press(InputConstants.KEY_RETURN);
        typing.draw(json(WORD_WRONG));
        typing.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:nomadid"), typing.page.actions);
        typing.type("diamond");
        typing.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:nomadid", "event_answer:diamond"), typing.page.actions);
    }

    @Test
    void anUnansweredTryCanBeSentAgain() {
        Typing typing = new Typing(WORD);
        typing.type("diamond");
        typing.press(InputConstants.KEY_RETURN);
        typing.draw(json(WORD));
        typing.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:diamond", "event_answer:diamond"), typing.page.actions);
    }

    @Test
    void aNewRoundStartsWithAnEmptyFocusedBox() {
        Typing typing = new Typing(WORD);
        typing.type("diamond");
        assertFalse(typing.view.click(typing.page, -1, -1));
        typing.draw(json(QUESTION.replace("\"round\":\"1\"", "\"round\":\"2\"")));
        assertTrue(typing.page.shows(AnswerBox.PLACEHOLDER));
        typing.type("obsidian");
        typing.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:obsidian"), typing.page.actions);
    }

    @Test
    void keysGoToTheBoxOnlyWhileItHasTheFocus() {
        Typing typing = new Typing(WORD);
        assertTrue(typing.press(InputConstants.KEY_DOWN));
        assertTrue(typing.press(InputConstants.KEY_RETURN));
        assertFalse(typing.view.click(typing.page, -1, -1));
        for (int key : new int[] {InputConstants.KEY_DOWN, InputConstants.KEY_RETURN, InputConstants.KEY_HOME, InputConstants.KEY_END}) {
            assertFalse(typing.press(key));
        }
        assertFalse(typing.view.charTyped('a', 0));
    }

    @Test
    void tabGoesRoundThroughTheBoxAndTheLinks() {
        Typing typing = new Typing(WORD);
        EditBox first = typing.page.link();
        EditBox last = typing.page.link();
        assertFalse(typing.press(InputConstants.KEY_TAB), "the screen moves on to its first link");
        typing.page.setFocused(first);
        assertFalse(typing.press(InputConstants.KEY_TAB));
        typing.page.setFocused(last);
        assertTrue(typing.press(InputConstants.KEY_TAB));
        assertNull(typing.page.getFocused());
        assertFalse(last.isFocused());
        typing.type("diamond");
        assertFalse(typing.view.keyPressed(typing.page, InputConstants.KEY_TAB, 0, GLFW.GLFW_MOD_SHIFT));
        typing.page.setFocused(first);
        assertTrue(typing.view.keyPressed(typing.page, InputConstants.KEY_TAB, 0, GLFW.GLFW_MOD_SHIFT));
        typing.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:diamond"), typing.page.actions);
    }

    @Test
    void theSendButtonSendsAndKeepsTheFocus() {
        Typing typing = new Typing(WORD);
        typing.type("diamond");
        typing.view.click(typing.page, -1, -1);
        typing.page.buttons.getFirst().onClick().run();
        assertEquals(List.of("event_answer:diamond"), typing.page.actions);
        assertTrue(typing.press(InputConstants.KEY_DOWN), "the box has the keyboard again");
    }

    @Test
    void returningToTheSameQuizRestoresFocusAndKeepsTheDraft() throws ReflectiveOperationException {
        Page page = new Page(WIDE_ADVANCE);
        Field field = BetterUiScreen.class.getDeclaredField("eventsView");
        field.setAccessible(true);
        EventsView view = (EventsView) field.get(page);
        JsonObject root = new JsonObject();
        root.add("events", json(WORD));
        view.draw(page, root, 660, 350);
        assertTrue(page.charTyped('a', 0));
        assertFalse(view.click(page, -1, -1));
        assertFalse(page.charTyped('b', 0));
        page.select(Tab.OVERVIEW);
        page.select(Tab.EVENTS);
        view.draw(page, root, 660, 350);
        assertTrue(page.charTyped('b', 0));
        assertTrue(page.keyPressed(InputConstants.KEY_RETURN, 0, 0));
        assertEquals(List.of("event_answer:ab"), page.actions);
    }

    @Test
    void theScreenRoutesTypingOnlyOnTheEventsTab() throws ReflectiveOperationException {
        Page page = new Page(WIDE_ADVANCE);
        Field field = BetterUiScreen.class.getDeclaredField("eventsView");
        field.setAccessible(true);
        JsonObject root = new JsonObject();
        root.add("events", json(WORD));
        ((EventsView) field.get(page)).draw(page, root, 660, 350);
        assertTrue(page.charTyped('a', 0));
        assertTrue(page.keyPressed(InputConstants.KEY_RETURN, 0, 0));
        assertEquals(List.of("event_answer:a"), page.actions);
        assertTrue(page.keyPressed(InputConstants.KEY_ESCAPE, 0, 0), "Escape still goes back to Home");
        assertFalse(page.charTyped('b', 0));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"{\"bossbar\":true} | BossBar [ON]", "{\"bossbar\":false} | BossBar [OFF]", "{} | BossBar"})
    void theBossBarButtonShowsItsState(String events, String label) {
        assertEquals(List.of(label), page(events, 364, 172, WIDE_ADVANCE).labels());
    }

    @Test
    void theButtonsSendTheirServerActions() {
        Page page = page(HUNT, 544, 238, WIDE_ADVANCE);
        page.buttons.forEach(button -> button.onClick().run());
        assertEquals(List.of("event_submit:", "event_toggle_bossbar:"), page.actions);
    }

    @Test
    void theWinnerStandsInTheMiddleOnTheHighestStep() {
        Page page = page(HUNT, 660, 350, WIDE_ADVANCE);
        Rect first = page.textArea("Alex");
        Rect second = page.textArea("LongPlayer...");
        Rect third = page.textArea("Steve");
        assertTrue(second.x() < first.x() && first.x() < third.x());
        assertTrue(first.y() < second.y() && second.y() < third.y());
    }

    @ParameterizedTest
    @CsvSource({"0, 0:00", "-5, 0:00", "0.2, 0:01", "59, 0:59", "61, 1:01", "3599, 59:59", "3600, 1:00:00", "359999, 99:59:59", "360000, ''", "1e12, ''"})
    void theClockUsesHoursOnlyWhenNeeded(double seconds, String expected) {
        assertEquals(expected, EventsView.clock(seconds));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0:00", "59:59", "99:59:59"})
    void digitsGrowWithTheirSpaceAndStayInside(String clock) {
        int previous = 0;
        for (int width = 60; width <= 660; width += 20) {
            int scale = EventsView.digitScale(clock, width, width / 2 + 11);
            assertTrue(scale >= previous);
            assertTrue(EventsView.digitUnits(clock) * scale <= width);
            previous = scale;
        }
        assertTrue(previous > 1);
    }

    @Test
    void everyEventTypeHasItsOwnIcon() {
        List<String> names = HubData.objects(json(IDLE), "types").stream().map(type -> HubData.string(type, "name")).toList();
        assertEquals(names.size(), names.stream().map(EventsView::icon).distinct().count());
        names.forEach(name -> assertNotEquals(EventsView.icon("Something new"), EventsView.icon(name)));
    }

    private static JsonObject json(String events) {
        return JsonParser.parseString(events).getAsJsonObject();
    }

    private static Page page(String events, int width, int height, int advance) {
        JsonObject root = new JsonObject();
        root.add("events", json(events));
        Page page = new Page(advance);
        page.height = new EventsView().draw(page, root, width, height);
        return page;
    }

    private static boolean inside(Rect outer, Rect inner) {
        return inner.x() >= outer.x() && inner.y() >= outer.y() && inner.right() <= outer.right() && inner.bottom() <= outer.bottom();
    }

    private static void assertInside(Rect outer, Rect inner) {
        assertTrue(inside(outer, inner), () -> inner + " is outside " + outer);
    }

    private static void assertSeparate(List<Rect> areas, String what) {
        IntStream.range(0, areas.size()).forEach(i -> areas.subList(i + 1, areas.size()).forEach(other -> {
            Rect shared = areas.get(i).intersect(other);
            assertTrue(shared.width() == 0 || shared.height() == 0, () -> what + " overlap: " + areas.get(i) + " and " + other);
        }));
    }

    private record Text(String value, Rect area, int room) {
    }

    private record Button(String label, Rect area, Runnable onClick) {
    }

    /** One open Events tab that somebody types in. */
    private static final class Typing {
        private final EventsView view = new EventsView();
        private final Page page = new Page(WIDE_ADVANCE);
        private JsonObject events;

        private Typing(String events) {
            draw(json(events));
        }

        private Page draw(JsonObject shown) {
            events = shown;
            JsonObject root = new JsonObject();
            root.add("events", shown);
            page.texts.clear();
            page.buttons.clear();
            view.draw(page, root, 660, 350);
            return page;
        }

        private void type(String text) {
            text.chars().forEach(character -> assertTrue(view.charTyped((char) character, 0)));
        }

        private boolean press(int key) {
            return view.keyPressed(page, key, 0, 0);
        }
    }

    /** Records what the view draws instead of drawing it. */
    private static final class Page extends BetterUiScreen {
        private final List<Rect> cards = new ArrayList<>();
        private final List<Rect> fills = new ArrayList<>();
        private final List<Rect> icons = new ArrayList<>();
        private final List<Rect> inputs = new ArrayList<>();
        private final List<Double> bars = new ArrayList<>();
        private final Set<Integer> textColors = new HashSet<>();
        private final Set<Integer> fillColors = new HashSet<>();
        private final List<Text> texts = new ArrayList<>();
        private final List<Button> buttons = new ArrayList<>();
        private final List<String> actions = new ArrayList<>();
        private final Font glyphs;
        private int height;

        private Page(int advance) {
            super(Tab.EVENTS);
            glyphs = new Font(id -> new Glyphs(advance), false);
        }

        private boolean shows(String value) {
            return texts.stream().anyMatch(text -> text.value().equals(value));
        }

        private Rect textArea(String value) {
            return texts.stream().filter(text -> text.value().equals(value)).findFirst().orElseThrow().area();
        }

        private List<String> labels() {
            return buttons.stream().map(Button::label).toList();
        }

        @Override
        Font font() {
            return glyphs;
        }

        @Override
        public void text(String value, int x, int y, int maxWidth, int color) {
            String shown = glyphs.width(value) <= maxWidth ? value
                    : glyphs.plainSubstrByWidth(value, Math.max(0, maxWidth - glyphs.width("..."))) + "...";
            texts.add(new Text(shown, new Rect(x, y, Math.min(maxWidth, glyphs.width(value)), TEXT_HEIGHT), maxWidth));
            textColors.add(color);
        }

        @Override
        public void card(int x, int y, int w, int h) {
            cards.add(new Rect(x, y, w, h));
        }

        @Override
        void fill(int x, int y, int width, int height, int color) {
            fills.add(new Rect(x, y, width, height));
            fillColors.add(color);
        }

        @Override
        public void bar(int x, int y, int width, double fraction) {
            fills.add(new Rect(x, y, width, 4));
            bars.add(fraction);
        }

        @Override
        void widget(AbstractWidget widget) {
            inputs.add(new Rect(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
        }

        private EditBox link() {
            return addWidget(new EditBox(glyphs, 10, 10, Component.empty()));
        }

        @Override
        void icon(String itemId, int x, int y, int size) {
            icons.add(new Rect(x, y, size, size));
        }

        @Override
        public void button(String label, int x, int y, int width, boolean enabled, Runnable onClick) {
            assertTrue(enabled);
            buttons.add(new Button(label, new Rect(x, y, width, BUTTON_HEIGHT), onClick));
        }

        @Override
        void action(String action, String arg) {
            actions.add(action + ":" + arg);
        }
    }

    private static final class Glyphs extends FontSet {
        private final int advance;

        private Glyphs(int advance) {
            super(null, Style.DEFAULT_FONT);
            this.advance = advance;
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(advance);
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
