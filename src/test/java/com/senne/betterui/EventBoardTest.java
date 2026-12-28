package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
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
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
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

        /** The blocks of the podium, first place first. */
        List<Rect> steps() {
            return canvas.fills.stream().filter(fill -> fill.color() == UiPalette.HOVER).map(ViewCanvas.Fill::area).toList();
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
        font.set(Minecraft.getInstance(), new Font(id -> new Glyphs(), false));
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

    @ParameterizedTest
    @MethodSource("boards")
    void everythingFitsAtItsLeastHeightAndWithMoreRoom(String events, int width, int height) {
        int least = board(events, width, height).height();
        for (int more : new int[] {0, 1, 40, 200}) {
            Shown shown = show(events, width, height, least + more);
            assertFalse(shown.canvas().joined().contains("..."), shown.canvas().joined());
        }
    }

    @Test
    void aRunningEventNeedsNoScrollingInTheWindowOfTheOwner() {
        assertTrue(board(HUNT, 195, 271).height() <= 271);
        assertTrue(board(HUNT, 234, 350).height() <= 350);
        assertTrue(board(IDLE, 234, 350).height() <= 350);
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

    @Test
    void morePlaceMakesTheStepsHigherUpToALimit() {
        int least = board(HUNT, 234, 350).height();
        int low = show(HUNT, 234, 350, least).steps().getFirst().height();
        int high = show(HUNT, 234, 350, least + 300).steps().getFirst().height();

        assertTrue(high > low);
        assertEquals(high, show(HUNT, 234, 350, least + 400).steps().getFirst().height());
    }

    @Test
    void theRoomThatIsLeftIsAboveThePodiumAndNotBelowIt() {
        int least = board(HUNT, 234, 350).height();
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
        assertEquals(0, board(HUNT, 234, 350).typesHeight(416));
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
        EventBoard board = new EventBoard(host, events, 234, 350);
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
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("1")).count(), "The step and the medal");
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
        assertTrue(canvas.shows("100") && canvas.shows("50") && canvas.shows("x8"));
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

    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void sixTypesAreLargePicturesWithTheirExplanationForTheOwner(int advance) {
        useFont(advance);
        int height = board(IDLE, 234, 350).typesHeight(416);
        assertTrue(height <= 234, "The clock needs the rest: " + height);
        Shown shown = showTypes(IDLE, 416, 350, 0);

        String all = shown.canvas().joined();
        for (JsonObject kind : kinds(IDLE)) {
            assertTrue(all.contains(HubData.string(kind, "name") + " " + explanation(kind)), kind + " is not in " + all);
        }
        assertEquals(List.of("spyglass", "fishing_rod", "book", "name_tag", "iron_sword", "crafting_table"), shown.items());
        assertEquals(List.of(64), shown.pictureSizes());
        assertTypesAreOpenAndExplained(shown, IDLE);
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void nineTypesFitForTheOwnerToo(int advance) {
        useFont(advance);
        for (String events : List.of(NINE, NINE.replaceAll(",\"about\":\"[^\"]*\"", ""))) {
            int height = board(events, 234, 350).typesHeight(416);
            assertTrue(height <= 234, "The clock needs the rest: " + height);
            Shown shown = showTypes(events, 416, 350, 0);

            assertEquals(9, shown.items().size());
            assertEquals(List.of(48), shown.pictureSizes());
            assertTypesAreOpenAndExplained(shown, events);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDE_ADVANCE, MODERN_ADVANCE})
    void sixTypesFitUnderTheClockInASmallerWindow(int advance) {
        useFont(advance);
        int height = board(IDLE, 195, 271).typesHeight(346);

        assertTrue(height <= 173, "The clock needs the rest: " + height);
    }

    @ParameterizedTest
    @CsvSource({"346, 271", "308, 220", "489, 90", "376, 172", "204, 90"})
    void inASmallWindowTheExplanationIsInTheTip(int width, int viewportHeight) {
        for (String events : List.of(IDLE, NINE)) {
            Shown shown = showTypes(events, width, viewportHeight, 0);

            assertEquals(kinds(events).size(), shown.items().size());
            assertEquals(List.of(48), shown.pictureSizes());
            assertFalse(shown.canvas().joined().contains("points"), shown.canvas().joined());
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
        Shown shown = showTypes(IDLE.replace("Catch fish and treasure for points.", longer), 416, 350, 0);

        assertEquals(List.of(64), shown.pictureSizes());
        assertFalse(shown.canvas().joined().contains("treasure"));
        assertEquals(longer, String.join(" ", shown.target("Fishing Derby").tip()));
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270"})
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
            showTypes(IDLE, 416, 350, more);
            showTypes(IDLE, 346, 271, more);
        }
    }

    @Test
    void anOlderServerSendsTypesByNameOnly() {
        Shown shown = showTypes(OLD_IDLE, 346, 271, 0);

        assertEquals(List.of("book", "firework_rocket", "firework_rocket"), shown.items());
        assertTrue(shown.targets().isEmpty());
        assertEquals(0, board("{}", 234, 350).typesHeight(416));
        assertEquals(0, board("{\"types\":[{\"id\":\"trivia\"}]}", 234, 350).typesHeight(416));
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

    private static EventBoard board(String events, int width, int viewportHeight) {
        return new EventBoard(host, json(events), width, viewportHeight);
    }

    private static Shown show(String events, int width, int viewportHeight) {
        return show(events, width, viewportHeight, Math.max(viewportHeight, board(events, width, viewportHeight).height()));
    }

    private static Shown show(String events, int width, int viewportHeight, int height) {
        Rect area = new Rect(20, 30, width, height);
        return drawn(area, s -> board(events, width, viewportHeight).draw(s, area));
    }

    private static Shown showTypes(String events, int width, int viewportHeight, int more) {
        EventBoard board = board(events, 195, viewportHeight);
        Rect area = new Rect(20, 30, width, board.typesHeight(width) + more);
        return drawn(area, s -> board.drawTypes(s, area));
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
