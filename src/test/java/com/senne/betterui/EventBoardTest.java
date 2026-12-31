package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.EventsView.Part;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class EventBoardTest {
    /** The board in the window of the owner, in a larger one, alone at the least width, and below the stage. */
    private static final List<int[]> SIZES = List.of(new int[] {195, 271}, new int[] {234, 350}, new int[] {204, 90},
            new int[] {395, 150}, new int[] {396, 150}, new int[] {489, 238});
    private static final int GIFT_BAR = 10;
    private static final int SILVER = 0xFFB9C4D6;
    private static final int BRONZE = 0xFFC98553;
    private static final int WIDE_ADVANCE = 6;
    private static final int MODERN_ADVANCE = 5;
    private static final List<Integer> ARROWS = List.of(InputConstants.KEY_DOWN, InputConstants.KEY_RIGHT, InputConstants.KEY_LEFT,
            InputConstants.KEY_UP);

    private static final String TOP = """
            [{"name":"Alex","value":"30"},{"name":"Steve","value":"20"},{"name":"Kai","value":"10"},{"name":"Noor","value":"9"},
            {"name":"Robin","value":"1"}]""";
    private static final String GOAL = """
            {"name":"Community goal (100 points)","value":"100 coins, 50 XP, 8x Bottle o' Enchanting",
            "parts":{"coins":100,"xp":50,"items":[{"id":"minecraft:experience_bottle","count":8}]}}""";
    private static final String REWARDS = """
            [{"name":"Reach the goal","value":"300 coins, 150 XP, 3x Diamond",
            "parts":{"coins":300,"xp":150,"items":[{"id":"minecraft:diamond","count":3}]}},
            {"name":"Take part","value":"50 coins, 50 XP, 8x Golden Carrot",
            "parts":{"coins":50,"xp":50,"items":[{"id":"minecraft:golden_carrot","count":8}]}},%s]""".formatted(GOAL);
    /** Better-Events 1.3.0, also with what is left of the event before. */
    private static final String HUNT = """
            {"id":"scavenger_hunt","title":"Scavenger Hunt","remaining":880,"duration":1200,"task":"Find the items on the list","score":20,
            "rank":2,"top":%s,"scorers":7,"community":{"points":60,"goal":100},"goal":5,"progress":2,"goalUnit":"items","reached":false,
            "canSubmit":true,"rewards":%s,"lastTitle":"Word Scramble","lastAnswer":"Emerald","lastTop":[{"name":"Zoe","value":"1"}],
            "types":[{"name":"Trivia"},{"name":"Fishing Derby"}]}""".formatted(TOP, REWARDS);
    /** Better-Events 1.0.0, read by an older or newer Better-UI on the server. */
    private static final String OLD_HUNT = """
            {"title":"Scavenger Hunt","remaining":522,"score":20,"rank":2,"top":%s,"canSubmit":true,"rewards":[
            {"name":"1st place","value":"500 coins, 250 XP, 5x Diamond"},{"name":"2nd place","value":"300 coins, 150 XP, 3x Diamond"},
            {"name":"3rd place","value":"150 coins, 100 XP"},{"name":"Everyone who scores","value":"50 coins, 25 XP, 2x Mystery Relic, +2 more"},
            {"name":"Community goal (100 points)","value":"100 coins, 50 XP, 2x Emerald"}]}""".formatted(TOP);
    private static final String KINDS = """
            [{"name":"Scavenger Hunt","id":"scavenger_hunt","about":"Find the items on a list and hand them in."},
            {"name":"Fishing Derby","id":"fishing_derby","about":"Catch fish and treasure for points."},
            {"name":"Trivia","id":"trivia","about":"Type the answer to a question in chat."},
            {"name":"Word Scramble","id":"word_scramble","about":"Put the letters in the right order and type the word in chat."},
            {"name":"Variety Mob Bounty","id":"variety_mob_bounty","about":"Defeat every mob on a list once."},
            {"name":"Precision Craft","id":"precision_craft","about":"Craft the items on a list and brew a potion."}]""";
    private static final String IDLE = """
            {"next":7184,"canSubmit":false,"bossbar":true,"lastTitle":"Word Scramble","lastAnswer":"Emerald","lastTop":%s,"rewards":[
            {"name":"Word Scramble and Trivia","value":"150 coins, 100 XP, 1x Diamond"},
            {"name":"Other events: reach the goal","value":"300 coins, 150 XP, 3x Diamond"},
            {"name":"Other events: take part","value":"50 coins, 50 XP, 8x Golden Carrot"},%s],"types":%s}""".formatted(TOP, GOAL, KINDS);
    /** All the types that exist, more than one server has. */
    private static final String NINE = IDLE.replace("brew a potion.\"}", """
            brew a potion."},{"name":"Type Catch Contest","id":"type_catch_contest","about":"Catch different Pokémon of one type for points."},
            {"name":"Battle Blitz","id":"battle_blitz","about":"Win Pokémon battles for points."},
            {"name":"Apricorn Harvest","id":"apricorn_harvest","about":"Pick apricorns and berries for points."}""");
    private static final String OLD_IDLE = """
            {"next":60,"types":[{"name":"Trivia"},{"name":"Type Catch Contest"},{"name":"Something New"}]}""";
    private static final String LONG = """
            {"title":"Fishing Derby","goalUnit":"points","rank":5,"scorers":1234567,"top":[{"name":"LongPlayerName16","value":"2147483647"},
            {"name":"WWWWWWWWWWWWWWWW","value":"2147483646"},{"name":"Another_Long_One","value":"1000000000"},
            {"name":"FourthLongName_4","value":"999999999"},{"name":"FifthLongName__5","value":"999999998"}],"rewards":[
            {"name":"A very long name for a reward that needs more than one line","value":"many",
            "parts":{"coins":9223372036854775807,"xp":9223372036854775807,"items":[{"id":"minecraft:diamond","count":2147483647}]}},
            {"name":"1st place","value":"1,000,000 coins, 1,000,000 XP, 64x An item with a name that does not fit on one line either"}]}""";

    /** The board in the four windows that must work: 660x350, 551x271, 524x238 and 364x172. */
    private static final List<int[]> WINDOWS = List.of(new int[] {234, 350}, new int[] {194, 271}, new int[] {185, 238}, new int[] {364, 172});
    private static final String SMALL_REWARD = "{\"coins\":25,\"xp\":25,\"items\":[{\"id\":\"minecraft:apple\",\"count\":2}]}";
    private static final String LAST_REWARD = ",\"lastReward\":" + SMALL_REWARD;
    private static final String PLACES = String.join(",",
            prize("1st place", "\"mode\":\"ranking\",\"place\":1", 500, 250, "diamond", 5),
            prize("2nd place", "\"mode\":\"ranking\",\"place\":2", 300, 150, "diamond", 3),
            prize("3rd place", "\"mode\":\"ranking\",\"place\":3", 150, 100, "diamond", 1),
            prize("Take part", "\"mode\":\"ranking\",\"place\":0", 25, 25, "apple", 2));
    /** Better-Events 1.3.0: most points wins, also with what is left of the event before. */
    private static final String RACE = """
            {"id":"fishing_derby","title":"Fishing Derby","mode":"ranking","remaining":312,"duration":600,"task":"Catch fish.","score":9,
            "rank":4,"top":%s,"scorers":7,"ahead":{"place":3,"points":2},"canSubmit":false,"rewards":[%s],"lastTitle":"Trivia",
            "lastMode":"answer","lastAnswer":"Emerald","lastWinners":6,"lastTop":[{"name":"Zoe","value":"10","place":1,"won":true}]}"""
            .formatted(TOP, PLACES);
    private static final String ALL_PRIZES = String.join(",",
            PLACES.replace("\"name\":\"", "\"name\":\"Points events: "),
            prize("Lists: finish everything", "\"mode\":\"finish\"", 300, 150, "diamond", 3),
            prize("Lists: take part", "\"mode\":\"finish\",\"place\":0", 25, 25, "apple", 2),
            prize("Lists: community goal (100 points)", "\"mode\":\"finish\"", 100, 50, "emerald", 2),
            prize("Quizzes: right answer", "\"mode\":\"answer\"", 150, 100, "diamond", 1),
            prize("Quizzes: community goal (100 points)", "\"mode\":\"answer\"", 100, 50, "emerald", 2));
    private static final String NEW_IDLE = "{\"next\":4210,\"canSubmit\":false,\"rewards\":[" + ALL_PRIZES + "]}";
    /** Only the small prizes have an item, as in the window of the owner. */
    private static final String BARE_PLACES = NEW_IDLE
            .replaceAll("((?:\"place\":[123]|finish everything\"|right answer\"),.*?\"xp\":\\d+),\"items\":\\[\\{[^}]*}]", "$1");
    private static final String RACED = NEW_IDLE.replace("\"next\":4210", """
            "next":6580,"lastTitle":"Fishing Derby","lastMode":"ranking","lastTop":[{"name":"Alex","value":"85","place":1},
            {"name":"Steve","value":"60","place":2},{"name":"Kai","value":"45","place":3},{"name":"Noor","value":"30","place":4},
            {"name":"Robin","value":"30","place":5}],"lastScorers":7,"lastRank":4,"lastScore":30""" + LAST_REWARD);
    private static final String HUNTED = NEW_IDLE.replace("\"next\":4210", """
            "next":6580,"lastTitle":"Scavenger Hunt","lastMode":"finish","lastTop":[{"name":"Alex","value":"60","place":1,"won":true},
            {"name":"Steve","value":"60","place":2,"won":true},{"name":"Kai","value":"40","place":3,"won":false},
            {"name":"Noor","value":"20","place":4,"won":false},{"name":"Robin","value":"10","place":5,"won":false}],"lastWinners":2""");
    private static final String GUESSED = NEW_IDLE.replace("\"next\":4210", """
            "next":6580,"lastTitle":"Trivia","lastAnswer":"Obsidian","lastMode":"answer","lastTop":[
            {"name":"Alex","value":"10","place":1,"won":true},{"name":"Steve","value":"10","place":2,"won":true},
            {"name":"Kai","value":"10","place":3,"won":true},{"name":"Noor","value":"10","place":4,"won":true},
            {"name":"Robin","value":"10","place":5,"won":true}],"lastWinners":6""");

    private static final String[] ALL_TYPES = {"ranking fishing_derby", "ranking type_catch_contest", "ranking battle_blitz",
            "ranking apricorn_harvest", "finish scavenger_hunt", "finish variety_mob_bounty", "finish precision_craft", "answer trivia",
            "answer word_scramble"};

    private static HubPage wide;
    private static HubPage modern;
    private static HubPage host;

    private record Shown(ViewCanvas canvas, List<HubPage.Target> targets) {
        List<String> labels() {
            return targets.stream().map(HubPage.Target::label).toList();
        }

        HubPage.Target target(String label) {
            return targets.stream().filter(target -> target.label().equals(label)).findFirst()
                    .orElseThrow(() -> new AssertionError("Missing: " + label + " in: " + labels()));
        }

        List<String> items() {
            return canvas.stacks.stream().map(stack -> BuiltInRegistries.ITEM.getKey(stack.stack().getItem()).getPath()).toList();
        }

        List<Integer> pictureSizes() {
            return canvas.stacks.stream().flatMap(stack -> Stream.of(stack.area().width(), stack.area().height())).distinct().toList();
        }

        /** The blocks of the podium, first place first; without a loaded game their texture is one color. */
        List<Rect> steps() {
            return canvas.fills.stream().filter(fill -> fill.color() == UiPalette.PANEL_BOTTOM).map(ViewCanvas.Fill::area).toList();
        }

        long goalPieces() {
            return canvas.fills.stream().filter(fill -> fill.color() == UiPalette.GOLD && fill.area().height() == GIFT_BAR).count();
        }
    }

    private interface Painter {
        void draw(BetterUiScreen s);
    }

    @BeforeAll
    static void startClient() throws Exception {
        HubPage.startClient();
        wide = HubPage.of(Tab.PROGRESS, 660, 350).show("{}");
        // A screen keeps the font that the game has when it opens.
        Field font = Minecraft.class.getDeclaredField("font");
        font.setAccessible(true);
        font.set(Minecraft.getInstance(), ViewCanvas.font(new Glyphs()));
        modern = HubPage.of(Tab.PROGRESS, 660, 350).show("{}");
        font.set(Minecraft.getInstance(), ViewCanvas.FONT);
        host = wide;
    }

    @AfterEach
    void useTheWideFont() {
        host = wide;
    }

    @AfterAll
    static void stopClient() throws Exception {
        HubPage.stopClient();
    }

    static Stream<Arguments> boards() {
        return Stream.of(HUNT, OLD_HUNT, IDLE, OLD_IDLE, LONG, "{}", "{\"title\":\"Trivia\"}")
                .flatMap(events -> SIZES.stream().map(size -> Arguments.of(events, size[0], size[1])));
    }

    @BeforeEach
    void still() {
        Motion.enabled = () -> false;
    }

    @AfterEach
    void stopMoving() {
        Motion.reset();
        Motion.clock = Util::getMillis;
        Motion.enabled = ChatConfig::menuAnimations;
    }

    @ParameterizedTest
    @MethodSource("boards")
    void everythingFitsAtItsLeastHeightAndWithMoreRoom(String events, int width, int height) {
        int least = board(events, width).height();
        for (int more : new int[] {0, 40}) {
            Shown shown = show(events, width, height, least + more);
            assertFalse(shown.canvas().joined().contains("..."), shown.canvas().joined());
        }
    }

    @Test
    void aRunningEventNeedsNoScrollingInTheWindowOfTheOwner() {
        assertTrue(board(HUNT, 195).height() <= 271);
        assertTrue(board(HUNT, 234).height() <= 350);
        assertTrue(board(IDLE, 234).height() <= 350);
    }

    @Test
    void thePodiumHasTheFirstInTheMiddleAndTheOthersBelow() {
        Shown shown = show(HUNT, 195, 271);
        ViewCanvas canvas = shown.canvas();
        List<Rect> steps = shown.steps();

        assertEquals(3, steps.size());
        assertTrue(steps.get(0).height() > steps.get(1).height() && steps.get(1).height() > steps.get(2).height(), steps.toString());
        assertTrue(steps.get(1).x() < steps.get(0).x() && steps.get(0).x() < steps.get(2).x(), steps.toString());
        assertEquals(1, steps.stream().mapToInt(Rect::bottom).distinct().count());
        assertUnder(steps.get(0), canvas.text("Alex").area());
        assertUnder(steps.get(1), canvas.text("You").area());
        assertUnder(steps.get(2), canvas.text("Kai").area());
        assertTrue(canvas.shows("30 points") && canvas.shows("20 points") && canvas.shows("10 points"));

        List<Rect> crowns = canvas.icons(ShopArt.Icon.CROWN);
        assertEquals(1, crowns.size());
        assertTrue(crowns.getFirst().bottom() < steps.getFirst().y());
        assertTrue(crowns.getFirst().x() > steps.getFirst().x() && crowns.getFirst().right() < steps.getFirst().right());

        assertEquals(canvas.text("Noor").area().y(), canvas.text("9 points").area().y());
        assertEquals(canvas.text("Robin").area().y(), canvas.text("1 point").area().y());
        assertEquals(canvas.text("Noor").area().y(), canvas.text("4").area().y());
        assertEquals(canvas.text("Robin").area().y(), canvas.text("5").area().y());
        assertTrue(canvas.text("Alex").area().bottom() < canvas.text("Noor").area().y());
        assertTrue(canvas.text("Noor").area().bottom() < canvas.text("Robin").area().y());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 8, 40, 60, 160, 400})
    void thePodiumStandsOnWholeBlocksWithANumberOnEach(int more) {
        for (String events : List.of(HUNT, "{}")) {
            Shown shown = show(events, 234, 0, board(events, 234).height() + more);
            List<Rect> steps = shown.steps();
            assertEquals(3, steps.size());
            assertEquals(0, steps.getFirst().height() % 16, steps.toString());
            assertEquals(steps.getFirst().height() - steps.get(1).height(), steps.get(1).height() - steps.get(2).height());
            assertEquals(0, steps.getLast().height() % 16, steps.toString());
            for (int place = 1; place <= 3; place++) {
                Rect step = steps.get(place - 1);
                String number = Integer.toString(place);
                assertEquals(64, step.width());
                Rect plate = shown.canvas().fills.stream().filter(fill -> fill.color() == UiPalette.BACKDROP).map(ViewCanvas.Fill::area)
                        .filter(area -> area.intersect(step).equals(area)).findFirst().orElseThrow();
                assertTrue(shown.canvas().texts.stream().anyMatch(text -> text.value().equals(number)
                        && text.area().intersect(plate).equals(text.area())), "Missing number on step " + number);
            }
            assertEquals(1, shown.canvas().texts.stream().filter(text -> List.of("1", "2", "3").contains(text.value()))
                    .map(ViewCanvas.Text::scale).distinct().count(), "The numbers have one size");
        }
    }

    @Test
    void morePlaceMakesTheStepsHigherUpToALimit() {
        int least = board(HUNT, 234).height();
        int low = show(HUNT, 234, 350, least).steps().getFirst().height();
        int high = show(HUNT, 234, 350, least + 300).steps().getFirst().height();

        assertTrue(high > low);
        assertEquals(high, show(HUNT, 234, 350, least + 400).steps().getFirst().height());
    }

    @Test
    void theRoomThatIsLeftIsAboveThePodiumAndNotBelowIt() {
        int least = board(HUNT, 234).height();
        for (int height = least; height <= least + 160; height += 8) {
            assertPlacesStayTogether(show(HUNT, 234, 350, height), "Who is winning?");
        }
        Shown large = show(HUNT, 234, 350);
        int above = large.canvas().icons(ShopArt.Icon.CROWN).getFirst().y() - large.canvas().text("Who is winning?").area().bottom();
        assertTrue(above > belowThePodium(large) && above <= 44, "Above the crown: " + above);
        assertEquals(32, headSize(large));

        Shown small = show(HUNT, 195, 271);
        assertPlacesStayTogether(small, "Who is winning?");
        assertEquals(24, headSize(small));
        assertPlacesStayTogether(show(IDLE, 234, 350), "The answer was: Emerald");
    }

    @Test
    void onlyTheRankOfTheRunningEventMakesSomebodyYou() {
        Shown live = show(HUNT, 234, 350);
        assertTrue(live.canvas().shows("You"));
        assertFalse(live.canvas().shows("Steve"));
        assertTrue(live.canvas().shows("S"), "The head needs the real name");

        assertFalse(show(HUNT.replace("\"rank\":2,", ""), 234, 350).canvas().shows("You"));
        assertFalse(show(HUNT.replace("\"rank\":2,", "\"rank\":9,"), 234, 350).canvas().shows("You"));
        assertFalse(show(IDLE.replace("\"next\"", "\"rank\":2,\"next\""), 234, 350).canvas().shows("You"));
    }

    @Test
    void aPlaceThatNobodyHasStaysOpen() {
        Shown one = show("{\"title\":\"Trivia\",\"goalUnit\":\"answer\",\"top\":[{\"name\":\"Alex\",\"value\":\"10\"}]}", 195, 271);

        assertEquals(3, one.steps().size());
        assertEquals(1, one.canvas().icons(ShopArt.Icon.CROWN).size());
        assertTrue(one.canvas().shows("Who got it right?"));
        assertEquals(List.of("10 points"), one.canvas().texts.stream().map(ViewCanvas.Text::value).filter(text -> text.contains("point")).toList());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Fishing Derby\",\"scorers\":0,\"top\":[]}|Who is winning?|No scores yet",
            "{\"title\":\"Trivia\",\"goalUnit\":\"answer\"}|Who got it right?|Nobody yet",
            "{\"lastTitle\":\"Trivia\",\"lastTop\":[]}|Last event: Trivia|Nobody scored",
            "{}|Last event|No results yet"
    })
    void withoutScoresThePodiumIsEmpty(String events, String heading, String reason) {
        Shown shown = show(events, 195, 271);

        assertTrue(shown.canvas().shows(heading) && shown.canvas().shows(reason), shown.canvas().joined());
        assertEquals(3, shown.steps().size());
        assertTrue(shown.canvas().icons(ShopArt.Icon.CROWN).isEmpty());
        assertFalse(shown.canvas().joined().contains("point"), shown.canvas().joined());
        assertFalse(shown.canvas().joined().contains("What can you win?"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1|1 player has points",
            "7|7 players have points",
            "1234|1,234 players have points",
            "0|''",
            "-3|''",
            "2.5|''",
            "\"7\"|''",
            "null|''"
    })
    void onlyTheServerCountsWhoHasPoints(String scorers, String expected) {
        ViewCanvas canvas = show(HUNT.replace("\"scorers\":7", "\"scorers\":" + scorers), 234, 350).canvas();

        assertEquals(expected, canvas.texts.stream().map(ViewCanvas.Text::value).filter(text -> text.contains("player")).findFirst().orElse(""));
    }

    @Test
    void theCountIsNotMadeFromTheRowsAndNotShownForTheLastEvent() {
        assertFalse(show(OLD_HUNT, 234, 350).canvas().joined().contains("player"));
        assertFalse(show(IDLE.replace("\"next\"", "\"scorers\":7,\"next\""), 234, 350).canvas().joined().contains("player"));
    }

    @Test
    void aRunningEventHidesWhatIsLeftOfTheOneBefore() {
        for (String word : List.of("Emerald", "Zoe", "Last event", "Word Scramble", "answer was")) {
            assertFalse(show(HUNT, 234, 350).canvas().joined().contains(word), word);
        }
    }

    @Test
    void theAnswerIsShownOnlyAfterTheEvent() {
        assertTrue(show(IDLE, 234, 350).canvas().shows("The answer was: Emerald"));
        assertTrue(show(IDLE, 234, 350).canvas().shows("Last event: Word Scramble"));
        assertFalse(show(IDLE.replace("\"lastAnswer\":\"Emerald\",", ""), 234, 350).canvas().joined().contains("answer"));

        String quiz = IDLE.replace("\"next\":7184", "\"title\":\"Word Scramble\",\"goalUnit\":\"answer\"");
        for (String answer : List.of("Emerald", "emerald")) {
            Shown running = show(quiz.replace("Emerald", answer), 234, 350);
            assertFalse((running.canvas().joined() + running.targets()).toLowerCase(Locale.ROOT).contains("emerald"));
        }
    }

    @ParameterizedTest
    @CsvSource({"mekanism, Mekanism", "Mekanism, Mekanism", "ender IO, Ender IO", "mcDonald, McDonald", "8 blocks, 8 blocks", "élan, Élan"})
    void theAnswerStartsWithACapitalAndTheRestStays(String sent, String shown) {
        JsonObject events = json(IDLE.replace("Emerald", sent));
        EventBoard board = new EventBoard(host.font(), events, 234);
        Rect area = new Rect(20, 30, 234, 350);

        assertTrue(drawn(area, s -> board.draw(s, area)).canvas().shows("The answer was: " + shown));
        assertEquals(sent, events.get("lastAnswer").getAsString());
    }

    @Test
    void longNamesAndNumbersAreWrappedAndNotCut() {
        for (int[] size : SIZES) {
            String all = show(LONG, size[0], size[1]).canvas().joined().replace(" ", "");
            for (String whole : List.of("999999999points", "999999998points", "9,223,372,036,854,775,807", "x2,147,483,647", "FourthLongName_4", "1,000,000",
                    "64xAnitemwithanamethatdoesnotfitononelineeither", "Averylongnameforarewardthatneedsmorethanoneline")) {
                assertTrue(all.contains(whole), whole + " is not in " + all);
            }
            for (String name : List.of("LongPlayerName16", "WWWWWWWWWWWWWWWW", "Another_Long_One")) {
                assertTrue(all.contains(name), name + " is not in " + all);
            }
        }
    }

    @Test
    void rewardsArePicturesWithAmountsAndTheirWordsAreInTheTip() {
        Shown shown = show(HUNT, 234, 350);
        ViewCanvas canvas = shown.canvas();

        assertEquals(List.of("Reach the goal", "Take part"), shown.labels());
        assertEquals("300 coins, 150 XP, 3x Diamond", String.join(" ", shown.target("Reach the goal").tip()));
        assertEquals(List.of("diamond", "golden_carrot"), shown.items());
        assertEquals(2, canvas.icons(ShopArt.Icon.COIN).size());
        assertEquals(2, canvas.icons(ShopArt.Icon.XP).size());
        assertTrue(canvas.shows("300") && canvas.shows("150") && canvas.shows("x3") && canvas.shows("x8"));
        assertEquals(1, canvas.icons(ShopArt.Icon.COIN).stream().mapToInt(Rect::x).distinct().count());
        assertFalse(canvas.joined().contains("Diamond"));
    }

    @Test
    void anOlderServerSendsOnlyTheWords() {
        Shown shown = show(OLD_HUNT, 195, 271);
        ViewCanvas canvas = shown.canvas();

        assertEquals(List.of("1st place", "2nd place", "3rd place", "Everyone who scores"), shown.labels());
        assertEquals(List.of("diamond", "diamond"), shown.items());
        assertFalse(canvas.shows("1st place"));
        assertTrue(canvas.shows("500") && canvas.shows("x5") && canvas.shows("Everyone who scores"));
        assertTrue(canvas.shows("2x Mystery Relic") && canvas.shows("+2 more"));
        assertEquals(List.of(UiPalette.GOLD, SILVER, BRONZE), Stream.of("1st", "2nd", "3rd").map(canvas::color).toList());
    }

    @Test
    void anItemThatIsNotKnownHereKeepsItsWords() {
        ViewCanvas canvas = show("""
                {"title":"Trivia","rewards":[{"name":"Right answer","value":"150 coins, 1x Allthemodium Nugget",
                "parts":{"coins":150,"items":[{"id":"allthemodium:allthemodium_nugget","count":1}]}}]}""", 195, 271).canvas();

        assertTrue(canvas.shows("1x Allthemodium Nugget") && canvas.shows("150"), canvas.joined());
        assertEquals(1, canvas.icons(ShopArt.Icon.COIN).size());
    }

    @Test
    void aRewardWithoutContentIsLeftOut() {
        Shown shown = show("""
                {"title":"Trivia","rewards":[{"name":"Nothing"},{"name":"Blank","value":" "},{"name":"Empty","parts":{"items":[]}}]}""", 195, 271);

        assertTrue(shown.targets().isEmpty());
        assertFalse(shown.canvas().shows("What can you win?"));
    }

    @Test
    void theCommunityGoalIsOnTheStageOnlyWhileAnEventRuns() {
        assertFalse(show(HUNT, 234, 350).labels().contains("Community goal (100 points)"));
        assertFalse(show(OLD_HUNT, 234, 350).labels().contains("Community goal (100 points)"));
        assertTrue(gift(HUNT, 322).height() > 0 && gift(OLD_HUNT, 322).height() > 0);

        Shown idle = show(IDLE, 234, 350);
        assertEquals(List.of("Word Scramble and Trivia", "Other events: reach the goal", "Other events: take part", "Community goal (100 points)"),
                idle.labels());
        assertEquals(List.of("diamond", "diamond", "golden_carrot", "experience_bottle"), idle.items());
        assertEquals(0, gift(IDLE.replace("\"next\"", "\"community\":{\"points\":60,\"goal\":100},\"next\""), 322).height());
    }

    @ParameterizedTest
    @ValueSource(ints = {392, 322, 180})
    void theCommunityBarShowsWhatTheServerCounted(int width) {
        Shown shown = showGift(HUNT, width);
        ViewCanvas canvas = shown.canvas();

        assertTrue(canvas.shows("Together") && canvas.shows("60 of 100 points"));
        assertTrue(canvas.joined().contains("Reach 100 together and everyone with points gets"), canvas.joined());
        assertEquals(12, shown.goalPieces());
        assertEquals(List.of("bundle", "experience_bottle"), shown.items());
        assertTrue(canvas.shows("100 coins") && canvas.shows("50 XP") && canvas.shows("x8"));
        HubPage.Target target = shown.target("Community goal (100 points)");
        assertEquals("60 of 100 points", target.tip().getFirst());
        assertEquals("100 coins, 50 XP, 8x Bottle o' Enchanting", String.join(" ", target.tip().subList(1, target.tip().size())));
    }

    @ParameterizedTest
    @CsvSource({
            "0, 100, 0, 0 of 100 points",
            "1, 1000, 1, '1 of 1,000 points'",
            "99, 100, 19, 99 of 100 points",
            "100, 100, 20, 100 of 100 points",
            "130, 100, 20, 130 of 100 points",
            "2, 5, 2, 2 of 5 points",
            "2147483647, 2147483647, 20, '2,147,483,647 of 2,147,483,647 points'"
    })
    void theCommunityBarIsFullOnlyWhenTheGoalIsReached(int points, int goal, int pieces, String amount) {
        String events = HUNT.replace("\"points\":60,\"goal\":100", "\"points\":" + points + ",\"goal\":" + goal);
        for (int width : new int[] {392, 180}) {
            Shown shown = showGift(events, width);
            assertEquals(pieces, shown.goalPieces());
            assertTrue(shown.canvas().joined().contains(amount), shown.canvas().joined());
            assertEquals(points >= goal, shown.canvas().joined().contains("Goal reached!"));
        }
    }

    @Test
    void anOlderServerHasACommunityRewardWithoutABar() {
        Shown shown = showGift(OLD_HUNT, 322);

        assertTrue(shown.canvas().shows("Community goal (100 points)"));
        assertFalse(shown.canvas().shows("Together"));
        assertEquals(0, shown.goalPieces());
        assertEquals(List.of("bundle", "emerald"), shown.items());
        assertEquals("100 coins, 50 XP, 2x Emerald", String.join(" ", shown.target("Community goal (100 points)").tip()));
    }

    @Test
    void theCommunityGoalCanBeMissingOrHaveNoReward() {
        assertEquals(0, gift("{\"title\":\"Trivia\"}", 322).height());
        assertEquals(0, gift("{\"title\":\"Trivia\",\"community\":{\"points\":5,\"goal\":0}}", 322).height());

        Shown bar = showGift("{\"title\":\"Trivia\",\"community\":{\"points\":50,\"goal\":100}}", 322);
        assertEquals(10, bar.goalPieces());
        assertTrue(bar.items().isEmpty() && bar.targets().isEmpty());
        assertFalse(bar.canvas().joined().contains("gets"));
    }

    /** The list beside the prizes in the window of the owner. */
    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void sixTypesHaveTheirNameAndOneShortLineForTheOwner(int advance) {
        useFont(advance);
        Shown shown = showTypes(IDLE, 234, 232, 0);

        assertTrue(types(IDLE, 234, 232).height() <= 232);
        assertEquals(List.of("spyglass", "fishing_rod", "book", "name_tag", "iron_sword", "crafting_table"), shown.items());
        assertEquals(List.of(32), shown.pictureSizes());
        assertEquals(1, shown.canvas().stacks.stream().mapToInt(stack -> stack.area().x()).distinct().count());
        assertEquals(1 + 2 * 6, shown.canvas().texts.size(), shown.canvas().joined());
        assertTypesAreOpenAndExplained(shown, IDLE);
    }

    @ParameterizedTest
    @CsvSource({"234, 232, 6, 32", "234, 232, 5, 32", "194, 153, 6, 16", "194, 153, 5, 16"})
    void moreTypesOrLessRoomMakeTheListMoreCompact(int width, int room, int advance, int picture) {
        useFont(advance);
        for (String events : List.of(NINE, NINE.replaceAll(",\"about\":\"[^\"]*\"", ""))) {
            assertTrue(types(events, width, room).height() <= room, "Needs " + types(events, width, room).height());
            Shown shown = showTypes(events, width, room, 0);
            assertEquals(9, shown.items().size());
            assertEquals(List.of(picture), shown.pictureSizes());
            assertTypesAreOpenAndExplained(shown, events);
        }
    }

    @Test
    void sixTypesKeepTheirLineInASmallerWindow() {
        Shown shown = showTypes(IDLE, 194, 153, 0);
        assertTrue(types(IDLE, 194, 153).height() <= 153);
        assertTrue(shown.canvas().shows("Unscramble a word"), shown.canvas().joined());
        assertTypesAreOpenAndExplained(shown, IDLE);
    }

    @ParameterizedTest
    @CsvSource({"234, 1", "364, 2", "489, 2", "204, 1"})
    void aListToScrollThroughHasLargePictures(int width, int columns) {
        for (String events : List.of(IDLE, NINE)) {
            Shown shown = showTypes(events, width, Integer.MAX_VALUE, 0);
            assertEquals(List.of(32), shown.pictureSizes());
            assertEquals(columns, shown.canvas().stacks.stream().mapToInt(stack -> stack.area().x()).distinct().count());
            assertTypesAreOpenAndExplained(shown, events);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "trivia|Trivia|Answer in chat.|Type the answer to a question.",
            "trivia|Another title|Answer in chat.|Type the answer to a question.",
            "''|Trivia|Answer in chat.|Type the answer to a question.",
            "word_scramble|Word Scramble|Type it in chat.|Put the letters in order and type the word.",
            "''|Word Scramble|Type it in chat.|Put the letters in order and type the word.",
            "trivia|Trivia|Say it out loud.|Say it out loud.",
            "''|Word Scramble|Mix the letters.|Mix the letters.",
            "mining_rush|Mining Rush|Shout in chat.|Shout in chat.",
            "trivia_night|Trivia|Shout in chat.|Shout in chat.",
            "''|Trivia Night|Shout in chat.|Shout in chat.",
            "trivia|Trivia|''|''",
            "''|Word Scramble|''|''"
    })
    void onlyTheKnownQuizzesLoseTheChatFromTheirExplanation(String id, String name, String sent, String shown) {
        JsonObject type = new JsonObject();
        type.addProperty("name", name);
        if (!id.isEmpty()) {
            type.addProperty("id", id);
        }
        if (!sent.isEmpty()) {
            type.addProperty("about", sent);
        }
        Shown gallery = showTypes("{\"types\":[" + type + "]}", 416, 350, 0);

        assertEquals(shown.isEmpty() ? List.of() : List.of(name), gallery.labels());
        assertEquals(("What could come next? " + name + " " + shown).strip(), gallery.canvas().joined());
        if (!shown.isEmpty()) {
            assertEquals(shown, String.join(" ", gallery.target(name).tip()));
        }
    }

    @Test
    void aLongExplanationMovesToTheTip() {
        String longer = "Catch fish and treasure for points. ".repeat(6).strip();
        Shown shown = showTypes(IDLE.replace("Catch fish and treasure for points.", longer), 234, 232, 0);

        assertTrue(shown.canvas().shows("Catch fish for points"), shown.canvas().joined());
        assertFalse(shown.canvas().joined().contains("treasure"));
        assertEquals(longer, String.join(" ", shown.target("Fishing Derby").tip()));
    }

    @ParameterizedTest
    @CsvSource({"667, 393", "480, 270"})
    void theArrowKeysReachEveryExplanation(int windowWidth, int windowHeight) {
        for (String events : List.of(IDLE, NINE)) {
            Set<String> explanations = new HashSet<>(kinds(events).stream().map(EventBoardTest::explanation).toList());
            Set<String> reached = new HashSet<>();
            Deque<List<Integer>> paths = new ArrayDeque<>(List.of(List.of(InputConstants.KEY_DOWN)));
            while (!paths.isEmpty()) {
                List<Integer> path = paths.remove();
                HubPage page = HubPage.window(Tab.EVENTS, windowWidth, windowHeight).show("{\"events\":" + events + "}");
                path.forEach(key -> page.press(key));
                String tip = String.join(" ", page.canvas().tips.stream().flatMap(shown -> shown.lines().stream()).toList());
                if (reached.add(tip)) {
                    for (int arrow : ARROWS) {
                        List<Integer> further = new ArrayList<>(path);
                        further.add(arrow);
                        paths.add(further);
                    }
                }
                if (explanations.contains(tip)) {
                    page.press(InputConstants.KEY_RETURN);
                    assertTrue(page.actions().isEmpty(), "An explanation does nothing");
                }
            }
            assertTrue(reached.containsAll(explanations), () -> "The arrows reach only " + reached);
        }
    }

    @Test
    void theTypesFillAHigherPanel() {
        for (int more : new int[] {1, 27, 120}) {
            showTypes(IDLE, 234, 232, more);
            showTypes(NINE, 194, 153, more);
        }
    }

    @Test
    void anOlderServerSendsTypesByNameOnly() {
        Shown shown = showTypes(OLD_IDLE, 234, 232, 0);

        assertEquals(List.of("book", "firework_rocket", "firework_rocket"), shown.items());
        assertTrue(shown.targets().isEmpty());
        for (String nothing : List.of("{}", "{\"types\":[{\"id\":\"trivia\"}]}")) {
            assertEquals(0, types(nothing, 234, 232).height());
            assertFalse(EventBoard.hasTypes(json(nothing)));
        }
    }

    @ParameterizedTest
    @CsvSource({"667, 393", "960, 540", "427, 240"})
    void onThePageARewardGivesItsWordsToTheMouseAndTheKeyboard(int windowWidth, int windowHeight) {
        HubPage page = HubPage.window(Tab.EVENTS, windowWidth, windowHeight).show("{\"events\":" + HUNT + "}");
        HubPage.Target reward = page.target("Reach the goal").orElseThrow();
        page.point(reward.area());

        assertEquals("Reach the goal", page.hovered().orElseThrow().label());
        assertEquals("300 coins, 150 XP, 3x Diamond", String.join(" ", page.canvas().tips.getLast().lines()));
        assertTrue(page.press(InputConstants.KEY_DOWN));
        assertTrue(page.target("Take part").isPresent());
        assertTrue(page.actions().isEmpty());
    }

    static Stream<Arguments> windows() {
        return Stream.of(RACE, NEW_IDLE, RACED, HUNTED, GUESSED, withoutPrizes(RACED), withoutPrizes(GUESSED),
                        GUESSED.replace("\"lastWinners\":6", "\"lastWinners\":1234567"), GUESSED.replace("Robin", "WWWWWWWWWWWWWWWW"),
                        HUNTED.replace("Steve", "LongPlayerName16"),
                        HUNTED.replace("true", "false").replace("\"lastWinners\":2", "\"lastWinners\":0"),
                        RACED.replace("\"lastRank\":4", "\"lastRank\":1234567"), RACED.replace("5x Diamond", "5x An item without a picture here")
                                .replace("minecraft:diamond", "nowhere:nothing"))
                .flatMap(events -> WINDOWS.stream().flatMap(size -> Stream.of(WIDE_ADVANCE, MODERN_ADVANCE)
                        .map(advance -> Arguments.of(events, size[0], size[1], advance))));
    }

    @ParameterizedTest
    @MethodSource("windows")
    void everyKindOfEventFitsInEveryWindow(String events, int width, int height, int advance) {
        useFont(advance);
        int least = board(events, width).height();
        for (int more : new int[] {0, 23, 24}) {
            assertFalse(show(events, width, height, least + more).canvas().joined().contains("..."));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void aPointsEventNeedsNoScrollingInTheLargerWindows(int advance) {
        useFont(advance);
        assertTrue(board(RACE, 194).height() <= 271, "Running: " + board(RACE, 194).height());
        for (String events : List.of(RACE, NEW_IDLE, RACED, HUNTED, GUESSED)) {
            int height = board(events, 234).height();
            assertTrue(height <= 350, height + " for " + events);
        }
    }

    @Test
    void aRunningPointsEventHasAPrizePerPlaceAndASmallOneForTheRest() {
        Shown shown = show(RACE, 234, 350);
        ViewCanvas canvas = shown.canvas();

        assertEquals(List.of("1st place", "2nd place", "3rd place", "Take part"), shown.labels());
        assertEquals("25 coins, 25 XP, 2x Apple", String.join(" ", shown.target("Take part").tip()));
        assertEquals(List.of("diamond", "diamond", "diamond", "apple"), shown.items());
        assertEquals(List.of(18, 16, 14, 12), canvas.stacks.stream().map(stack -> stack.area().height()).toList());
        Shown narrow = show(RACE, 185, 238);
        assertEquals(List.of(18, 16, 14, 12), narrow.canvas().stacks.stream().map(stack -> stack.area().height()).toList());
        assertEquals(3, shown.steps().size(), "Only the podium");
        for (String words : List.of("1st", "2nd", "3rd", "500 coins", "250 XP", "x5", "25 coins", "25 XP", "x2")) {
            assertTrue(canvas.shows(words), words + " is not in " + canvas.joined());
        }
        assertEquals(1, canvas.icons(ShopArt.Icon.COIN).stream().mapToInt(Rect::x).distinct().count());
        assertEquals(UiPalette.TEXT, canvas.color("Take part"));
        assertFalse(canvas.joined().contains("Most points wins"), "There is no other kind of event to tell it from");
        assertWithoutBoxes(shown);

        assertTrue(canvas.shows("Who is winning?") && canvas.shows("You") && canvas.shows("7 players have points"), canvas.joined());
        assertFalse(canvas.shows("Noor"));
        for (String before : List.of("Emerald", "Zoe", "Trivia", "right", "Well done")) {
            assertFalse(canvas.joined().contains(before), before);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {234, 185})
    void everyPrizeForAPlaceStartsWithItsName(int width) {
        for (String events : List.of(RACE, NEW_IDLE)) {
            Shown shown = show(events, width, 350);
            for (int i = 0; i < 3; i++) {
                Rect row = shown.targets().get(i).area();
                ViewCanvas.Text place = shown.canvas().text(List.of("1st", "2nd", "3rd").get(i));
                assertEquals(place.area(), place.area().intersect(row));
                assertEquals(row.x(), place.area().x());
                assertEquals(List.of(UiPalette.GOLD, SILVER, BRONZE).get(i), place.color());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"234, 6", "234, 5", "194, 6", "194, 5", "185, 6", "185, 5"})
    void theRowsOfPrizesStandAtEvenDistancesWithTheSameUnits(int width, int advance) {
        useFont(advance);
        ViewCanvas race = show(RACE, width, 350).canvas();
        assertEvenSteps(Stream.of("1st", "2nd", "3rd", "Take part").map(label -> race.text(label).area().y()).toList());
        long units = race.texts.stream().filter(text -> text.value().matches("[\\d,]+ (coins|XP)")).count();
        assertTrue(units == 0 || units == 8, "Every amount has its unit or none: " + race.joined());

        ViewCanvas idle = show(NEW_IDLE, width, 350).canvas();
        assertEvenSteps(Stream.of("1st", "2nd", "3rd", "Take part").map(label -> idle.text(label).area().y()).toList());
    }

    @Test
    void aPrizeOnTwoLinesTakesMoreRoomAndCoversNothing() {
        ViewCanvas canvas = show(RACE.replace("\"coins\":300", "\"coins\":1000000000"), 185, 350).canvas();
        List<Integer> places = Stream.of("1st", "2nd", "3rd").map(label -> canvas.text(label).area().y()).toList();

        assertTrue(canvas.shows("1,000,000,000"), canvas.joined());
        assertTrue(canvas.stacks.get(1).area().y() > canvas.text("1,000,000,000").area().bottom(), "The item is on the second line");
        assertTrue(places.get(1) - places.get(0) > 18 && places.get(2) - places.get(1) > 18, places.toString());
    }

    @Test
    void aPointsEventHasNoCommunityGoal() {
        String events = RACE.replace("\"rewards\":[", "\"community\":{\"points\":60,\"goal\":100},\"rewards\":[" + GOAL + ",");

        assertEquals(0, gift(events, 322).height());
        assertFalse(show(events, 234, 350).labels().contains("Community goal (100 points)"));
        assertTrue(gift(events.replace("\"mode\":\"ranking\",\"remaining\"", "\"mode\":\"finish\",\"remaining\""), 322).height() > 0);
    }

    @Test
    void theOtherRunningEventsUseTheirModeToo() {
        String hunt = "{\"title\":\"Scavenger Hunt\",\"mode\":\"finish\",\"rewards\":["
                + prize("Finish the list", "\"mode\":\"finish\"", 300, 150, "diamond", 3) + ","
                + prize("Take part", "\"mode\":\"finish\",\"place\":0", 25, 25, "apple", 2) + "," + GOAL + "]}";
        Shown shown = show(hunt, 234, 350);

        assertEquals(List.of("Finish the list", "Take part"), shown.labels());
        assertTrue(shown.canvas().shows("Finish the list") && shown.canvas().shows("Take part"));
        assertEquals(3, shown.steps().size(), "Only the podium");
        assertWithoutBoxes(shown);
        assertTrue(gift(hunt, 322).height() > 0);
    }

    @Test
    void withoutAnEventThePrizesAreGroupedByKind() {
        Shown shown = show(NEW_IDLE, 234, 350);
        ViewCanvas canvas = shown.canvas();

        assertEquals(kindsOfPrizes(), shown.labels());
        List<String> words = List.of("Most points wins", "Take part", "Finish the list", "Take part", "Group goal", "Right answer",
                "Group goal");
        assertEquals(words, canvas.texts.stream().map(ViewCanvas.Text::value).filter(words::contains).toList());
        for (String group : List.of("events:", "Lists", "Quizzes")) {
            assertFalse(canvas.joined().contains(group), canvas.joined());
        }
        assertEquals(List.of(18, 16, 14, 12, 16, 12, 12, 16, 12), canvas.stacks.stream().map(stack -> stack.area().height()).toList());
        assertEquals(1, canvas.icons(ShopArt.Icon.COIN).stream().mapToInt(Rect::x).distinct().count());
        assertEquals("Lists: community goal (100 points) 100 coins, 50 XP, 2x Emerald",
                String.join(" ", shown.target("Lists: community goal (100 points)").tip()));
        assertEquals(2, canvas.fills.stream().filter(fill -> fill.color() == UiPalette.BORDER).count(), "A line between the groups");
        assertWithoutBoxes(shown);
    }

    @ParameterizedTest
    @CsvSource({"234, 6", "234, 5", "185, 6", "185, 5", "364, 6"})
    void picturesShareTheirMiddleAndAmountsTheirLeftEdge(int width, int advance) {
        useFont(advance);
        for (String events : List.of(RACE, NEW_IDLE)) {
            ViewCanvas canvas = show(events, width, 350).canvas();
            List<Rect> pictures = canvas.stacks.stream().map(ViewCanvas.Stack::area).toList();
            List<Rect> amounts = canvas.texts.stream().filter(text -> text.value().matches("x\\d+")).map(ViewCanvas.Text::area).toList();

            assertEquals(4, pictures.stream().map(Rect::width).distinct().count(), "The sizes stay different");
            assertEquals(1, pictures.stream().map(EventBoardTest::middle).distinct().count(), pictures.toString());
            assertEquals(pictures.size(), amounts.size());
            assertEquals(1, amounts.stream().map(Rect::x).distinct().count(), amounts.toString());
            assertEquals(pictures.stream().mapToInt(Rect::right).max().orElseThrow() + 3, amounts.getFirst().x());
        }
    }

    @Test
    void differentPartsInOneColumnLineUpAndWordsStartAtItsLeft() {
        Shown shown = show("{\"rewards\":[" + prize("1st place", "\"mode\":\"ranking\",\"place\":1", 500, 250, "diamond", 5) + """
                ,{"name":"2nd place","value":"A surprise","mode":"ranking","place":2},
                {"name":"Take part","value":"2x Apple","mode":"ranking","place":0,"parts":{"items":[{"id":"minecraft:apple","count":2}]}}]}""",
                364, 172);
        ViewCanvas canvas = shown.canvas();
        Rect apple = canvas.stacks.getLast().area();

        assertEquals(List.of("diamond", "apple"), shown.items());
        assertEquals(middle(canvas.icons(ShopArt.Icon.COIN).getFirst()), middle(apple));
        assertEquals(canvas.text("500 coins").area().x(), canvas.text("x2").area().x());
        assertEquals(apple.x(), canvas.text("A surprise").area().x());
        assertTrue(canvas.icons(ShopArt.Icon.XP).getFirst().x() > canvas.text("A surprise").area().right());
    }

    @ParameterizedTest
    @CsvSource({"234, 6, Group goal", "234, 5, Group goal", "270, 6, Group goal", "271, 6, All together 100 points",
            "364, 5, All together 100 points"})
    void theGroupPrizeTellsItsGoalOnlyWhenThatFitsBesideTheRewards(int width, int advance, String label) {
        useFont(advance);
        Shown shown = show(NEW_IDLE, width, 350);
        List<ViewCanvas.Text> labels = shown.canvas().texts.stream().filter(text -> text.value().equals(label)).toList();

        assertEquals(2, labels.size(), shown.canvas().joined());
        for (int i = 0; i < 2; i++) {
            Rect row = shown.target(List.of("Lists: community goal (100 points)", "Quizzes: community goal (100 points)").get(i)).area();
            assertEquals(12, row.height(), "The label stands beside the rewards");
            assertEquals(labels.get(i).area(), labels.get(i).area().intersect(row));
            assertEquals(UiPalette.TEXT, labels.get(i).color());
        }
        assertFalse(shown.canvas().shows("Together"));
    }

    @Test
    void aGroupPrizeWithoutRoomBesideItTellsItsGoalAbove() {
        ViewCanvas canvas = show(NEW_IDLE, 185, 238).canvas();
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("All together 100 points")).count(), canvas.joined());
        assertFalse(canvas.shows("Group goal"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "'' | ' (100 points)' | All together 100 points",
            "'' | ' (1000 points)' | All together 1,000 points",
            "'' | ' (1 points)' | All together 1 point",
            "'\"community\":{\"points\":60,\"goal\":2500},' | ' (100 points)' | All together 2,500 points",
            "'\"community\":{\"points\":60,\"goal\":2500},' | '' | All together 2,500 points",
            "'\"community\":{\"points\":60},' | ' (100 points)' | All together 100 points",
            "'' | '' | Group goal",
            "'' | ' (0 points)' | Group goal",
            "'' | ' (many points)' | Group goal"
    })
    void theGroupGoalIsNeverGuessedFromTheRewards(String community, String named, String label) {
        String name = "Lists: community goal" + named;
        Shown shown = show("{" + community + "\"rewards\":[" + prize(name, "\"mode\":\"finish\"", 100, 50, "emerald", 2) + "]}", 364, 172);

        assertTrue(shown.canvas().shows(label), shown.canvas().joined());
        assertEquals(name + " 100 coins, 50 XP, 2x Emerald", String.join(" ", shown.target(name).tip()));
    }

    @Test
    void anOlderServerKeepsTheNameOfTheGroupPrize() {
        ViewCanvas canvas = show(IDLE, 364, 172).canvas();
        assertTrue(canvas.shows("Community goal (100 points)"), canvas.joined());
        assertFalse(canvas.shows("Group goal") || canvas.joined().contains("All together"));
    }

    @Test
    void thePrizesStandInOrderAndNothingIsLost() {
        List<String> rows = new ArrayList<>(HubData.objects(json(NEW_IDLE), "rewards").stream().map(JsonObject::toString).toList());
        List<String> mixed = new ArrayList<>(rows.subList(4, 9));
        mixed.addAll(rows.subList(0, 4).reversed());
        mixed.addFirst("{\"name\":\"Something new\",\"value\":\"5 coins\",\"mode\":\"later\"}");
        mixed.addFirst("{\"name\":\"Without a mode\",\"value\":\"A surprise\"}");
        Shown shown = show("{\"rewards\":" + mixed + "}", 234, 350);

        List<String> expected = new ArrayList<>(kindsOfPrizes());
        expected.addAll(List.of("Without a mode", "Something new"));
        assertEquals(expected, shown.labels());
        assertTrue(shown.canvas().shows("Something new") && shown.canvas().shows("Without a mode") && shown.canvas().shows("A surprise"));
    }

    @Test
    void aPrizeWithoutPartsOrPictureKeepsItsWords() {
        ViewCanvas canvas = show("""
                {"rewards":[{"name":"Points events: 1st place","value":"500 coins, 5x Allthemodium Nugget","mode":"ranking","place":1,
                "parts":{"coins":500,"items":[{"id":"allthemodium:allthemodium_nugget","count":5}]}},
                {"name":"Points events: take part","value":"A small surprise","mode":"ranking","place":0}]}""", 234, 350).canvas();

        assertTrue(canvas.shows("500") && canvas.shows("5x Allthemodium Nugget") && canvas.shows("A small surprise"), canvas.joined());
        assertTrue(canvas.stacks.isEmpty());
    }

    @Test
    void afterAPointsEventThePodiumHasThreePlacesAndThePlayerTheirOwn() {
        Shown shown = show(withoutPrizes(RACED), 234, 350);
        ViewCanvas canvas = shown.canvas();

        assertEquals(3, shown.steps().size());
        assertTrue(canvas.shows("Last event: Fishing Derby") && canvas.shows("85 points") && canvas.shows("45 points"), canvas.joined());
        assertFalse(canvas.shows("Noor") || canvas.shows("Robin") || canvas.shows("You"), canvas.joined());
        assertTrue(canvas.shows("Well done, you came 4th of 7!") && canvas.shows("30 points"), canvas.joined());
        assertEquals(List.of("apple"), shown.items());
        assertTrue(canvas.shows("25 coins") && canvas.shows("25 XP"), canvas.joined());
        assertEquals(canvas.text("30 points").area().y(), canvas.text("x2").area().y());
        assertFalse(canvas.joined().contains("scored"));
        assertEquals(List.of("Your reward"), shown.labels());
        assertEquals("25 coins, 25 XP, 2x Apple", String.join(" ", show(RACED, 234, 350).target("Your reward").tip()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1|85|7|Well done, you came 1st of 7!|85 points|A",
            "2|60|7|Well done, you came 2nd of 7!|60 points|S",
            "3|45|3|Well done, you came 3rd of 3!|45 points|K",
            "11|1|40|Well done, you came 11th of 40!|1 point|''",
            "22|30|null|Well done, you came 22nd!|30 points|''",
            "1|85|1|Well done, you came 1st!|85 points|A"
    })
    void theOwnPlaceComesFromTheRankAndNotFromAName(int rank, int score, String scorers, String praise, String points, String head) {
        Shown shown = show(withoutPrizes(RACED).replace("\"lastRank\":4", "\"lastRank\":" + rank)
                .replace("\"lastScore\":30", "\"lastScore\":" + score).replace("\"lastScorers\":7", "\"lastScorers\":" + scorers), 234, 350);
        ViewCanvas canvas = shown.canvas();

        assertTrue(canvas.shows(praise) && canvas.shows(points), canvas.joined());
        assertEquals(!head.isEmpty(), canvas.shows("You"));
        if (!head.isEmpty()) {
            assertUnder(shown.steps().get(rank - 1), canvas.text("You").area());
            assertTrue(canvas.shows(head), "The head needs the real name");
        }
    }

    @Test
    void withoutAPersonalResultThereIsOnlyThePodium() {
        String events = withoutPrizes(RACED);
        for (String missing : List.of("\"lastRank\":4,", "\"lastScore\":30,")) {
            Shown shown = show(events.replace(missing, ""), 234, 350);
            String all = shown.canvas().joined();
            assertTrue(all.contains("Alex") && all.contains("7 players scored"), all);
            assertFalse(all.contains("You") || all.contains("Well done") || all.contains("30 points"), all);
            assertTrue(shown.items().isEmpty() && shown.targets().isEmpty());
        }
        Shown unpaid = show(events.replace(LAST_REWARD, ""), 234, 350);
        assertTrue(unpaid.canvas().shows("Well done, you came 4th of 7!") && unpaid.canvas().shows("30 points"));
        assertTrue(unpaid.items().isEmpty() && unpaid.targets().isEmpty());
        assertTrue(show(events.replace("\"lastScorers\":7", "\"lastScorers\":1").replace("\"lastRank\":4,", ""), 234, 350)
                .canvas().shows("1 player scored"));
    }

    @Test
    void theServerDecidesThePlacesOfTheLastPointsEvent() {
        String swapped = withoutPrizes(RACED).replace("\"value\":\"85\",\"place\":1", "\"value\":\"85\",\"place\":3")
                .replace("\"value\":\"45\",\"place\":3", "\"value\":\"45\",\"place\":1");
        Shown shown = show(swapped, 234, 350);

        assertUnder(shown.steps().get(0), shown.canvas().text("Kai").area());
        assertUnder(shown.steps().get(2), shown.canvas().text("Alex").area());
    }

    @Test
    void aGapOrDuplicateNeverMovesAPersonToAnotherMedal() {
        String third = withoutPrizes(RACED).replace("\"lastRank\":4", "\"lastRank\":3").replace("\"lastScore\":30", "\"lastScore\":45");
        for (String second : List.of("", "{\"name\":\"Steve\",\"value\":\"60\",\"place\":1},", "{\"name\":\"Steve\",\"value\":\"60\"},")) {
            Shown shown = show(third.replace("{\"name\":\"Steve\",\"value\":\"60\",\"place\":2},", second), 234, 350);
            assertUnder(shown.steps().get(0), shown.canvas().text("Alex").area());
            assertUnder(shown.steps().get(2), shown.canvas().text("You").area());
            assertTrue(shown.canvas().shows("K"));
            assertFalse(shown.canvas().shows("Steve") || shown.canvas().shows("Noor") || shown.canvas().shows("30 points"));
        }
        Shown legacy = show(third.replaceAll(",\"place\":[1-5]", ""), 234, 350);
        assertUnder(legacy.steps().get(1), legacy.canvas().text("Steve").area());
        assertUnder(legacy.steps().get(2), legacy.canvas().text("You").area());
    }

    @Test
    void whoFinishedTheListStandsOnOneLevel() {
        Shown shown = show(withoutPrizes(HUNTED), 234, 350);
        ViewCanvas canvas = shown.canvas();

        assertTrue(shown.steps().isEmpty() && canvas.icons(ShopArt.Icon.CROWN).isEmpty());
        assertEquals(canvas.text("A").area().y(), canvas.text("S").area().y());
        assertEquals("Last event: Scavenger Hunt A Alex S Steve 2 players finished the list", canvas.joined());
        assertTrue(shown.targets().isEmpty(), "Both names are in view");
        assertTrue(show(withoutPrizes(HUNTED.replace("\"place\":2,\"won\":true", "\"place\":2,\"won\":false")
                .replace("\"lastWinners\":2", "\"lastWinners\":1")), 234, 350).canvas().shows("1 player finished the list"));
    }

    @Test
    void whoHadItRightIsCountedByTheServer() {
        useFont(WIDE_ADVANCE);
        Shown shown = show(withoutPrizes(GUESSED), 185, 238);
        ViewCanvas canvas = shown.canvas();

        assertTrue(canvas.shows("The answer was: Obsidian") && canvas.shows("+1") && canvas.shows("6 players had it right"), canvas.joined());
        assertEquals(1, Stream.of("A", "S", "K", "N", "R").mapToInt(letter -> canvas.text(letter).area().y()).distinct().count());
        assertTrue(shown.steps().isEmpty() && !canvas.joined().contains("point"));
        assertEquals("Alex, Steve, Kai, Noor, Robin and 1 more", String.join(" ", shown.target("6 players had it right").tip()));

        Shown five = show(withoutPrizes(GUESSED.replace("\"lastWinners\":6", "\"lastWinners\":5")), 185, 238);
        assertTrue(five.canvas().shows("5 players had it right"));
        assertFalse(five.canvas().joined().contains("+"));
    }

    @ParameterizedTest
    @CsvSource({"finish, Nobody finished the list this time", "answer, Nobody had it right this time"})
    void withoutWinnersThereIsNoEmptyPodium(String mode, String sentence) {
        String nobody = "{\"lastTitle\":\"The last one\",\"lastMode\":\"" + mode + "\",\"lastWinners\":0,\"lastTop\":[%s]}";
        for (String rows : List.of("", "{\"name\":\"Alex\",\"value\":\"20\",\"place\":1,\"won\":false}")) {
            Shown shown = show(nobody.formatted(rows), 234, 350);
            assertEquals("Last event: The last one " + sentence, shown.canvas().joined());
            assertTrue(shown.steps().isEmpty() && shown.targets().isEmpty());
        }
    }

    @Test
    void withoutCompleteFieldsThePodiumOfOlderServersStays() {
        for (String events : List.of(GUESSED.replace(",\"lastWinners\":6", ""), GUESSED.replace("\"lastWinners\":6", "\"lastWinners\":\"6\""),
                GUESSED.replace("\"lastWinners\":6", "\"lastWinners\":4"), GUESSED.replace("\"place\":5,\"won\":true", "\"place\":5"),
                GUESSED.replace("\"place\":5,\"won\":true", "\"place\":5,\"won\":\"true\""), GUESSED.replace("\"lastMode\":\"answer\",", ""))) {
            Shown shown = show(withoutPrizes(events), 234, 350);
            assertEquals(3, shown.steps().size(), events);
            assertTrue(shown.canvas().shows("The answer was: Obsidian") && shown.canvas().shows("Robin"), shown.canvas().joined());
            assertFalse(shown.canvas().joined().contains("had it right"), shown.canvas().joined());
        }
        assertEquals(3, show(withoutPrizes(RACED).replace("\"lastScorers\":7", "\"lastWinners\":1"), 234, 350).steps().size());
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void betweenEventsEveryKindOfEventHasACardWithItsWholeReward(int advance) {
        useFont(advance);
        assertTrue(prizes(NEW_IDLE, 416, 232).height() <= 232);
        assertTrue(prizes(BARE_PLACES, 416, 192).height() <= 192, "Also beside the podium of a points event");
        Shown shown = showPrizes(NEW_IDLE, 416, 232);
        ViewCanvas canvas = shown.canvas();

        assertEquals(Set.copyOf(kindsOfPrizes()), Set.copyOf(shown.labels()));
        assertEquals("Lists: community goal (100 points) 100 coins, 50 XP, 2x Emerald",
                String.join(" ", shown.target("Lists: community goal (100 points)").tip()));
        assertEquals(3, shown.targets().stream().mapToInt(target -> target.area().x()).distinct().count(), "Three cards");
        for (String words : List.of("1st", "2nd", "3rd", "500 coins", "250 XP", "5x Diamond", "25 coins", "25 XP",
                "2x Apple", "2x Emerald")) {
            assertTrue(canvas.shows(words), words + " is not in " + canvas.joined());
        }
        assertEquals(List.of(16), shown.pictureSizes());
        for (String title : List.of("Most points wins", "Finish the list", "Right answer")) {
            assertEquals(UiPalette.TEXT, canvas.color(title));
            assertEquals(1, canvas.texts.stream().filter(text -> text.value().equals(title)).count(), "Only as the title of its card");
        }
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("Group goal")).count());
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void withRoomThePrizesAreLargeAndTheItemsHaveTheirName(int advance) {
        useFont(advance);
        ViewCanvas canvas = showPrizes(BARE_PLACES, 416, 229).canvas();
        for (String words : List.of("1st", "2nd", "3rd", "500 coins", "250 XP", "25 coins", "25 XP", "100 coins")) {
            assertEquals(1.5F, canvas.text(words).scale(), words);
        }
        assertTrue(canvas.shows("2x Apple") && canvas.shows("2x Emerald"), canvas.joined());
        assertEquals(List.of(UiPalette.GOLD, SILVER, BRONZE), Stream.of("1st", "2nd", "3rd").map(canvas::color).toList());
        assertTrue(canvas.texts.stream().noneMatch(text -> text.color() == UiPalette.MUTED), "Nothing here is inactive");
    }

    @Test
    void anItemWithoutRoomForItsNameKeepsItInTheTip() {
        Shown shown = showPrizes(BARE_PLACES.replace("minecraft:apple", "minecraft:enchanted_golden_apple"), 416, 229);
        assertTrue(shown.canvas().shows("x2"), shown.canvas().joined());
        assertFalse(shown.canvas().joined().contains("Enchanted"));
        assertEquals("25 coins, 25 XP, 2x Apple", String.join(" ", shown.target("Points events: Take part").tip()));
    }

    @Test
    void oneCoinIsNotWrittenAsMore() {
        ViewCanvas canvas = showPrizes(BARE_PLACES.replace("\"coins\":500", "\"coins\":1"), 416, 229).canvas();
        assertTrue(canvas.shows("1 coin") && !canvas.shows("1 coins"), canvas.joined());
    }

    @ParameterizedTest
    @CsvSource({"416, 232, 6", "416, 232, 5", "347, 153, 5", "364, 172, 6"})
    void allCardsShareOneGrid(int width, int room, int advance) {
        useFont(advance);
        for (String events : List.of(NEW_IDLE, BARE_PLACES)) {
            Shown shown = showPrizes(events, width, room);
            ViewCanvas canvas = shown.canvas();
            List<Rect> coins = canvas.icons(ShopArt.Icon.COIN);
            assertEquals(9, coins.size());
            List<Rect> xp = canvas.icons(ShopArt.Icon.XP);
            assertEquals(coins.stream().map(EventBoardTest::middle).toList(), xp.stream().map(EventBoardTest::middle).toList(), "XP under coins");
            Set<Integer> cards = shown.targets().stream().map(target -> target.area().x()).collect(Collectors.toSet());
            Rect first = canvas.text("1st").area();
            Set<Integer> starts = new HashSet<>();
            for (int i = 0; i < coins.size(); i++) {
                Rect coin = coins.get(i);
                int card = cards.stream().filter(x -> x <= coin.x()).mapToInt(Integer::intValue).max().orElseThrow();
                // Only the places stand before their amounts.
                starts.add(coin.x() - (i < 3 ? first.right() : card));
            }
            assertEquals(2, starts.size(), "Every other reward starts at the left edge of its card: " + starts);
            Set<Integer> middles = new HashSet<>(coins.stream().map(EventBoardTest::middle).toList());
            assertTrue(canvas.stacks.stream().map(ViewCanvas.Stack::area).allMatch(item -> middles.contains(middle(item))),
                    "Items stand under the coins");
            for (String label : List.of("Take part", "Group goal")) {
                List<Rect> labels = canvas.texts.stream().filter(text -> text.value().equals(label)).map(ViewCanvas.Text::area).toList();
                assertEquals(2, labels.size(), canvas.joined());
                assertEquals(1, labels.stream().mapToInt(Rect::y).distinct().count(), label + " starts at one height");
                for (Rect area : labels) {
                    int below = coins.stream().filter(coin -> coin.x() >= area.x() && coin.x() < area.right() && coin.y() > area.y())
                            .mapToInt(Rect::y).min().orElseThrow() - area.bottom();
                    assertTrue(below >= 2, "Between " + label + " and its amounts: " + below);
                }
            }
        }
    }

    @Test
    void aSmallerWindowHasSmallAmountsWithTheSameSpaceAndScrolls() {
        assertEquals(1, showPrizes(NEW_IDLE, 364, 172).canvas().text("500 coins").scale());
        assertEquals(prizes(NEW_IDLE, 364, Integer.MAX_VALUE).height(), prizes(NEW_IDLE, 364, 100).height());
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void aCardShowsEveryEventOfItsKind(int advance) {
        useFont(advance);
        String known = typed("ranking fishing_derby", "finish scavenger_hunt", "answer trivia", "answer word_scramble", "finish variety_mob_bounty",
                "finish precision_craft");
        assertTrue(prizes(known, 416, 232).height() <= 232, "Needs " + prizes(known, 416, 232).height());
        Shown shown = showPrizes(known, 416, 232);
        ViewCanvas canvas = shown.canvas();
        int first = canvas.text("500 coins").area().y();
        List<ViewCanvas.Stack> events = canvas.stacks.stream().filter(stack -> stack.area().bottom() <= first).toList();

        assertEquals(List.of("fishing_rod", "spyglass", "iron_sword", "crafting_table", "book", "name_tag"),
                events.stream().map(stack -> BuiltInRegistries.ITEM.getKey(stack.stack().getItem()).getPath()).toList());
        assertEquals(1, events.stream().mapToInt(stack -> stack.area().y()).distinct().count());
        for (int i = 1; i < events.size(); i++) {
            assertTrue(events.get(i - 1).area().right() < events.get(i).area().x(), "The pictures stand apart");
        }
        assertTrue(canvas.joined().contains("Most points wins") && canvas.joined().contains("Finish the list"), canvas.joined());
        for (String amount : List.of("300 coins", "150 coins")) {
            assertTrue(canvas.texts.stream().anyMatch(text -> text.value().equals(amount) && text.area().y() == first), "The first prizes line up");
        }
        assertEquals(showPrizes(BARE_PLACES, 416, 232).items(), shown.items().stream().filter(List.of("apple", "emerald")::contains).toList());
    }

    @Test
    void fourEventsOfOneKindFitBesideAShorterTitle() {
        String known = typed("ranking fishing_derby", "ranking trivia", "ranking word_scramble", "ranking precision_craft");
        Shown shown = showPrizes(known, 416, 232);
        assertEquals(showPrizes(BARE_PLACES, 416, 232).items().size() + 4, shown.items().size());
        assertTrue(shown.canvas().joined().contains("Most points"), shown.canvas().joined());
    }

    @Test
    void eventsWithTheSamePictureShareIt() {
        String unknownItems = typed("ranking fishing_derby", "ranking type_catch_contest", "ranking battle_blitz", "ranking apricorn_harvest");
        List<String> items = showPrizes(unknownItems, 416, 266).items();
        assertEquals(1, items.stream().filter("firework_rocket"::equals).count(), items.toString());
        assertEquals(1, items.stream().filter("fishing_rod"::equals).count(), items.toString());
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void theOwnersPageHasNamesAndPicturesForEveryPrizeAndEvent(int advance) {
        useFont(advance);
        String events = withTypes(NEW_IDLE.replace("minecraft:diamond", "minecraft:gold_nugget"), ALL_TYPES);
        assertTrue(prizes(events, 416, 266).height() <= 266, "Needs " + prizes(events, 416, 266).height());
        Shown shown = showPrizes(events, 416, 266);

        assertEquals(9, shown.canvas().texts.stream().filter(text -> text.value().matches("\\dx .+")).count(), shown.canvas().joined());
        assertTrue(shown.canvas().shows("5x Gold Nugget") && shown.canvas().shows("2x Emerald"), shown.canvas().joined());
        assertEquals(9 + 7, shown.items().size(), "Three events share a picture here");
    }

    @Test
    void oneNameThatDoesNotFitLeavesOutAllNames() {
        for (int room : new int[] {232, 266}) {
            ViewCanvas canvas = showPrizes(NEW_IDLE.replace("minecraft:apple", "minecraft:enchanted_golden_apple"), 416, room).canvas();
            assertEquals(9, canvas.texts.stream().filter(text -> text.value().matches("x\\d")).count(), canvas.joined());
            assertTrue(canvas.texts.stream().noneMatch(text -> text.value().matches("\\dx .+")), canvas.joined());
        }
    }

    @ParameterizedTest
    @CsvSource({"5, 6, false", "5, 5, false", "64, 6, true", "64, 5, false", "128, 6, true", "128, 5, true"})
    void threeItemsPerPrizeFitOnTheOwnersPage(int count, int advance, boolean paired) {
        useFont(advance);
        String events = withTypes(NEW_IDLE.replaceAll("\"items\":\\[[^\\]]*]", "\"items\":[" + Stream.of("diamond", "apple", "emerald")
                .map(item -> "{\"id\":\"minecraft:" + item + "\",\"count\":" + count + "}").collect(Collectors.joining(",")) + "]"), ALL_TYPES);
        assertTrue(prizes(events, 416, 266).height() <= 266, "Needs " + prizes(events, 416, 266).height());
        ViewCanvas canvas = showPrizes(events, 416, 266).canvas();

        assertEquals(27, canvas.texts.stream().filter(text -> text.value().equals("x" + count)).count(), canvas.joined());
        assertTrue(canvas.shows("500 coins") && canvas.shows("250 XP"), canvas.joined());
        List<Integer> coins = canvas.icons(ShopArt.Icon.COIN).stream().map(Rect::y).toList();
        List<Integer> xp = canvas.icons(ShopArt.Icon.XP).stream().map(Rect::y).toList();
        assertEquals(paired, coins.equals(xp), "XP shares the line of the coins only when that saves the page from scrolling");
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void nineTypesFitBelowAHighResult(int advance) {
        useFont(advance);
        assertTrue(types(NINE, 234, 149).height() <= 149, "Needs " + types(NINE, 234, 149).height());
        Shown shown = showTypes(NINE, 234, 149, 0);
        assertEquals(9, shown.items().size());
        assertEquals(List.of(16), shown.pictureSizes());
        assertEquals(2, shown.canvas().stacks.stream().mapToInt(stack -> stack.area().x()).distinct().count());
        assertTypesAreOpenAndExplained(shown, NINE);
    }

    @Test
    void eventsAreLeftOutWithoutTheirKindOrTheRoom() {
        String known = typed("ranking fishing_derby", "finish scavenger_hunt", "finish variety_mob_bounty", "finish precision_craft",
                "answer trivia");
        List<String> without = showPrizes(BARE_PLACES, 416, 232).items();
        for (String unknown : List.of(known.replaceAll(",\"mode\":\"\\w+\"}(?=[,\\]])", "}"),
                known.replaceAll("\"id\":\"(trivia|\\w+_\\w+)\"", "\"id\":\"new\""))) {
            assertEquals(without, showPrizes(unknown, 416, 232).items());
        }
        // The narrowest vertical fit leaves just enough room for a one-line heading.
        int room = java.util.stream.IntStream.rangeClosed(100, 232)
                .filter(height -> prizes(BARE_PLACES, 416, height).height() <= height).findFirst().orElseThrow();
        assertTrue(prizes(known, 416, room).height() <= room);
        assertEquals(without, showPrizes(known, 416, room).items(), "Not when only that makes the page scroll");
        assertEquals(without.size() + 5, showPrizes(known, 416, 100).items().size());
    }

    @Test
    void prizesThatDoNotFitInACardStayWholeInTheList() {
        assertWithoutBoxes(showPrizes(NEW_IDLE, 204, Integer.MAX_VALUE));
        Shown rich = showPrizes(NEW_IDLE.replace("\"coins\":500", "\"coins\":9223372036854775807"), 416, 232);
        assertWithoutBoxes(rich);
        assertEquals(kindsOfPrizes(), rich.labels());
        assertTrue(rich.canvas().joined().contains("9,223,372,036,854,775,807"), rich.canvas().joined());
        assertEquals(0, prizes("{}", 416, 232).height());
    }

    @Test
    void theStageBorrowsTheRewardForTakingPart() {
        EventBoard.Flow flow = EventBoard.takePart(host.font(), json(RACE), 200);
        Rect area = new Rect(20, 30, 200, flow.height());
        Shown shown = drawn(area, s -> flow.draw(s.graphics(), s.font(), area.x(), area.y()));

        assertEquals(16, flow.height());
        assertEquals(List.of("apple"), shown.items());
        assertEquals("25 coins 25 XP x2", shown.canvas().joined());
        for (String events : List.of("{}", HUNT, HUNTED.replace("\"mode\":\"ranking\",\"place\":0", "\"mode\":\"ranking\""))) {
            EventBoard.Flow nothing = EventBoard.takePart(host.font(), json(events), 200);
            assertEquals(List.of(0, 0), List.of(nothing.width(), nothing.height()));
        }
    }

    @ParameterizedTest
    @CsvSource({"200, 16, 147, 16, 25 coins 25 XP x2", "200, 32, 163, 32, 25 coins 25 XP x2", "60, 32, 54, 66, 25 25 x2"})
    void theStageCanEnlargeAndCenterTheRewardForTakingPart(int room, int itemSize, int width, int height, String words) {
        EventBoard.Flow flow = EventBoard.takePart(host.font(), json(RACE), room, itemSize);
        assertEquals(List.of(width, height), List.of(flow.width(), flow.height()));

        Rect area = new Rect(20, 30, flow.width(), flow.height());
        Shown shown = drawn(area, s -> flow.draw(s.graphics(), s.font(), area.x(), area.y()));
        assertEquals(words, shown.canvas().joined());
        assertEquals(List.of(itemSize), shown.pictureSizes());
        assertEquals(area.right(), shown.canvas().texts.stream().mapToInt(text -> text.area().right()).max().orElseThrow());
    }

    private static List<String> kindsOfPrizes() {
        return List.of("Points events: 1st place", "Points events: 2nd place", "Points events: 3rd place", "Points events: Take part",
                "Lists: finish everything", "Lists: take part", "Lists: community goal (100 points)", "Quizzes: right answer",
                "Quizzes: community goal (100 points)");
    }

    private static String prize(String name, String kind, int coins, int xp, String item, int count) {
        String words = "%d coins, %d XP, %dx %s".formatted(coins, xp, count, item.substring(0, 1).toUpperCase(Locale.ROOT) + item.substring(1));
        return "{\"name\":\"%s\",%s,\"value\":\"%s\",\"parts\":{\"coins\":%d,\"xp\":%d,\"items\":[{\"id\":\"minecraft:%s\",\"count\":%d}]}}"
                .formatted(name, kind, words, coins, xp, item, count);
    }

    /** So that only the results are drawn. */
    private static String withoutPrizes(String events) {
        JsonObject results = json(events);
        results.remove("rewards");
        return results.toString();
    }

    /** Apart from the plates on the podium. */
    private static void assertWithoutBoxes(Shown shown) {
        List<Rect> boxes = shown.canvas().fills.stream().filter(fill -> fill.color() == UiPalette.BACKDROP).map(ViewCanvas.Fill::area).toList();
        assertTrue(boxes.stream().allMatch(box -> shown.steps().stream().anyMatch(step -> box.intersect(step).equals(box))), boxes.toString());
    }

    private static void assertEvenSteps(List<Integer> tops) {
        assertEquals(1, java.util.stream.IntStream.range(1, tops.size()).map(i -> tops.get(i) - tops.get(i - 1)).distinct().count(),
                tops.toString());
    }

    private static void useFont(int advance) {
        host = advance == MODERN_ADVANCE ? modern : wide;
        assertEquals(advance, host.font().width("m"));
    }

    private static List<JsonObject> kinds(String events) {
        return HubData.objects(json(events), "types");
    }

    /** What a player reads: the page has an answer box, so it does not send anybody to the chat. */
    private static String explanation(JsonObject kind) {
        return switch (HubData.string(kind, "about")) {
            case "Type the answer to a question in chat." -> "Type the answer to a question.";
            case "Put the letters in the right order and type the word in chat." -> "Put the letters in order and type the word.";
            default -> HubData.string(kind, "about");
        };
    }

    /** Only the panel is filled, so no type stands in a box of its own. */
    private static void assertTypesAreOpenAndExplained(Shown shown, String events) {
        assertTrue(shown.canvas().fills.stream().allMatch(fill -> fill.color() == UiPalette.RAISED), shown.canvas().fills.toString());
        assertFalse((shown.canvas().joined() + shown.targets()).contains("chat"));
        List<JsonObject> explained = kinds(events).stream().filter(kind -> !explanation(kind).isEmpty()).toList();
        assertEquals(explained.stream().map(kind -> HubData.string(kind, "name")).toList(), shown.labels());
        for (JsonObject kind : explained) {
            assertEquals(explanation(kind), String.join(" ", shown.target(HubData.string(kind, "name")).tip()));
        }
        for (JsonObject kind : kinds(events)) {
            assertTrue(shown.canvas().joined().contains(HubData.string(kind, "name")), kind + " has no name in view");
        }
    }

    private static void assertPlacesStayTogether(Shown shown, String lastHeading) {
        int below = belowThePodium(shown);
        assertTrue(below > 0 && below <= 18, "Between the podium and the fourth place: " + below);
        Rect heading = shown.canvas().text(lastHeading).area();
        assertTrue(shown.canvas().icons(ShopArt.Icon.CROWN).getFirst().y() > heading.bottom(), "The crown touches " + lastHeading);
    }

    private static int belowThePodium(Shown shown) {
        return shown.canvas().text("Noor").area().y() - shown.canvas().text("30 points").area().bottom();
    }

    /** The crown is 8 above the head, which is 2 above its step. */
    private static int headSize(Shown shown) {
        return shown.steps().getFirst().y() - shown.canvas().icons(ShopArt.Icon.CROWN).getFirst().y() - 10;
    }

    private static EventBoard board(String events, int width) {
        return new EventBoard(host.font(), json(events), width);
    }

    private static Shown show(String events, int width, int viewportHeight) {
        return show(events, width, viewportHeight, Math.max(viewportHeight, board(events, width).height()));
    }

    private static Shown show(String events, int width, int viewportHeight, int height) {
        Rect area = new Rect(20, 30, width, height);
        return drawn(area, s -> board(events, width).draw(s, area));
    }

    private static Part types(String events, int width, int room) {
        return EventBoard.types(host.font(), json(events), width, room);
    }

    private static Shown showTypes(String events, int width, int room, int more) {
        Part part = types(events, width, room);
        Rect area = new Rect(20, 30, width, part.height() + more);
        return drawn(area, s -> part.draw(s, area));
    }

    /** The prizes with these types of events, each written as its kind and its id. */
    private static String typed(String... types) {
        return withTypes(BARE_PLACES, types);
    }

    private static String withTypes(String events, String... types) {
        String sent = Stream.of(types).map(type -> type.split(" "))
                .map(type -> "{\"name\":\"Event\",\"id\":\"" + type[1] + "\",\"mode\":\"" + type[0] + "\"}").collect(Collectors.joining(","));
        return events.replace("\"rewards\":", "\"types\":[" + sent + "],\"rewards\":");
    }

    private static Part prizes(String events, int width, int room) {
        return EventBoard.prizes(host.font(), json(events), width, room);
    }

    private static Shown showPrizes(String events, int width, int room) {
        Part part = prizes(events, width, room);
        Rect area = new Rect(20, 30, width, part.height() + 9);
        return drawn(area, s -> part.draw(s, area));
    }

    private static EventBoard.Gift gift(String events, int width) {
        return EventBoard.community(host, json(events), width);
    }

    private static Shown showGift(String events, int width) {
        EventBoard.Gift gift = gift(events, width);
        Rect area = new Rect(20, 30, width, gift.height());
        return drawn(area, s -> gift.draw(s, area));
    }

    /** Draws one part alone, so nothing here depends on the stage. */
    private static Shown drawn(Rect area, Painter painter) {
        host.draw();
        int before = host.targets().size();
        ViewCanvas canvas = new ViewCanvas();
        graphics(canvas);
        painter.draw(host);
        graphics(null);

        List<HubPage.Target> targets = host.targets().subList(before, host.targets().size());
        canvas.assertInside(area);
        canvas.assertTextsApart();
        for (ViewCanvas.Stack stack : canvas.stacks) {
            for (ViewCanvas.Text text : canvas.texts) {
                assertApart(stack.area(), text.area(), text.value());
            }
        }
        for (HubPage.Target target : targets) {
            assertEquals(target.area(), target.area().intersect(area));
            targets.stream().filter(other -> other != target).forEach(other -> assertApart(target.area(), other.area(), other.label()));
        }
        return new Shown(canvas, targets);
    }

    private static void graphics(@Nullable GuiGraphics canvas) {
        try {
            Field graphics = BetterUiScreen.class.getDeclaredField("graphics");
            graphics.setAccessible(true);
            graphics.set(host, canvas);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** Twice the middle, so that half pixels count too. */
    private static int middle(Rect area) {
        return area.x() + area.right();
    }

    private static void assertApart(Rect one, Rect other, String what) {
        Rect overlap = one.intersect(other);
        assertTrue(overlap.width() == 0 || overlap.height() == 0, one + " covers " + what + " at " + other);
    }

    private static void assertUnder(Rect step, Rect label) {
        assertTrue(label.x() >= step.x() && label.right() <= step.right() && label.y() >= step.bottom(), label + " is not under " + step);
    }

    private static JsonObject json(String events) {
        return JsonParser.parseString(events).getAsJsonObject();
    }

    /** Every character is as wide as most are in the modern font. */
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
