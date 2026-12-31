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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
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
import org.junit.jupiter.params.provider.ValueSource;

class EventStageTest {
    private static final int WIDTH = 416;
    private static final int HEIGHT = 350;
    private static final int BIG_PICTURE = 56;
    private static final int RING_MIDDLE = WIDTH - 12 - 30;
    // The stage at the size of the owner, at 667x393, stacked at GUI scale 4, in the smallest window and below that.
    private static final List<int[]> SIZES = List.of(new int[] {WIDTH, HEIGHT}, new int[] {346, 271}, new int[] {364, 172},
            new int[] {244, 150}, new int[] {204, 90});

    private static final String HOW = "Each one counts once. You must do it yourself.";
    private static final List<String> HOW_LINES = List.of("Each one counts once.", "You must do it yourself.");
    private static final String ROWS = "\"rewards\":[{\"name\":\"Reach the goal\",\"value\":\"300 coins, 150 XP, 3x Diamond\"}]";
    private static final String COMMUNITY = """
            "community":{"points":60,"goal":100},"rewards":[{"name":"Reach the goal","value":"300 coins"},
            {"name":"Community goal (100 points)","value":"100 coins, 50 XP, 2x Diamond"}]""";

    private static final String WORD = quiz("word_scramble", "Word Scramble", "Unscramble DNOIMAD");
    private static final String WORD_WRONG = WORD.replace("\"canAnswer\":true", "\"canAnswer\":true,\"answer\":{\"result\":\"wrong\",\"count\":12}");
    private static final String WORD_RIGHT = WORD.replace("\"canAnswer\":true", "\"canAnswer\":false,\"answer\":{\"result\":\"right\",\"count\":3}")
            .replace("\"reached\":false", "\"reached\":true").replace("\"score\":0", "\"score\":10,\"rank\":12");
    private static final String QUESTION = quiz("trivia", "Trivia", "Which block do you need to stand on to call a beacon beam down to you?");
    private static final String LIST = event("scavenger_hunt", "Scavenger Hunt", "Find the 6 items, then use /event submit", "items", """
            "goal":6,"progress":2,"steps":[{"name":"Oak Log","done":true},{"name":"Bread","done":true},{"name":"Iron Ingot","done":false},
            {"name":"Writable Book","done":false},{"name":"Bone","done":false},{"name":"String","done":false}]""")
            .replace("\"canSubmit\":false", "\"canSubmit\":true");
    private static final String LIST_DONE = LIST.replace("\"done\":false", "\"done\":true").replace("\"progress\":2", "\"progress\":6")
            .replace("\"reached\":false", "\"reached\":true");
    private static final String GOAL_REACHED = "Goal reached! Your reward comes when the event ends.";
    private static final String LIST_TOGETHER = LIST.replace(ROWS, COMMUNITY);
    private static final String CRAFT = event("precision_craft", "Precision Craft", "Craft or brew the 2 items on the list", "items", """
            "goal":2,"progress":1,"steps":[{"name":"Lantern","done":true},{"name":"Potion of Healing II","done":false}]""");
    private static final String CRAFT_DONE = CRAFT.replace("\"done\":false", "\"done\":true").replace("\"progress\":1", "\"progress\":2")
            .replace("\"reached\":false", "\"reached\":true");
    private static final String BOUNTY = event("variety_mob_bounty", "Variety Mob Bounty", "Defeat the 2 mobs on the list", "mobs", """
            "goal":2,"progress":1,"steps":[{"name":"Zombie","done":true},{"name":"Spider","done":false}]""");
    private static final String FISHING = points("fishing_derby", "Fishing Derby", "Catch fish: score 50 points", 15, 50);
    private static final String FISHING_TOGETHER = FISHING.replace(ROWS, COMMUNITY);
    private static final String CATCHING = points("type_catch_contest", "Type Catch Contest", "Catch Fire-type Pokémon: score 50 points", 10, 50);
    private static final String BATTLES = points("battle_blitz", "Battle Blitz", "Win battles: score 30 points", 10, 30);
    private static final String HARVEST = points("apricorn_harvest", "Apricorn Harvest", "Harvest apricorns or berries: score 40 points", 1, 40);
    private static final String NEW_KIND = event("treasure_rush", "Treasure Rush", "Dig up the chest in the desert", "", "\"scorers\":0");
    private static final String OLD_LIST = """
            {"title":"Scavenger Hunt","remaining":522,"score":30,"rank":2,"canSubmit":true,"bossbar":true,
            "objective":"Find and submit each listed item. The fastest players earn bonus points!\\nOak Log, Bread, Iron Ingot",%s}""".formatted(ROWS);
    private static final String OLDEST = "{\"title\":\"Trivia\"}";
    // What a real server sent in a game; with the letter widths of the game it wraps as it did there.
    private static final Font GAME_WIDTH = ViewCanvas.font(new Glyphs(EventStageTest::gameWidth));
    private static final Font MODERN_WIDTH = ViewCanvas.font(new Glyphs(character -> 5));
    private static final String RULES = "Hold or carry the items and use /event submit. One of each is taken. Renamed or enchanted items only count in your hand.";
    private static final String TASK = "Find the 6 items, then use /event submit";
    private static final String SCREEN_RULES = "One of each is taken. Renamed or enchanted items only count in your hand.";
    private static final String SCREEN_TASK = "Find these 6 items and hand them in here";
    private static final String HUNT = """
            {"id":"scavenger_hunt","round":"1798406030385","title":"Scavenger Hunt","remaining":594,"duration":600,"task":"%s","how":"%s","score":20,"rank":2,
            "scorers":5,"community":{"points":80,"goal":100},"goal":6,"progress":2,"goalUnit":"items","reached":false,"steps":[
            {"name":"Cake","done":true,"kind":"item","id":"minecraft:cake"},{"name":"Cherry Log","done":true,"kind":"item","id":"minecraft:cherry_log"},
            {"name":"Jukebox","done":false,"kind":"item","id":"minecraft:jukebox"},{"name":"Amethyst Shard","done":false,"kind":"item","id":"minecraft:amethyst_shard"},
            {"name":"Kelp","done":false,"kind":"item","id":"minecraft:kelp"},{"name":"Spider Eye","done":false,"kind":"item","id":"minecraft:spider_eye"}],
            "canAnswer":false,"canSubmit":true,"bossbar":true,"rewards":[{"name":"Reach the goal","value":"300 coins, 150 XP, 3x Allthemodium Nugget"},
            {"name":"Take part","value":"50 coins, 50 XP, 8x Golden Carrot"},{"name":"Community goal (100 points)","value":"100 coins, 50 XP, 2x Diamond",
            "parts":{"coins":100,"xp":50,"items":[{"id":"minecraft:diamond","count":2}]}}]}""".formatted(TASK, RULES);
    // The server goes on sending the button and every instruction after the last item.
    private static final String HUNT_DONE = HUNT.replace("\"done\":false", "\"done\":true").replace("\"progress\":2", "\"progress\":6")
            .replace("\"reached\":false", "\"reached\":true");
    private static final String RANKING_RULES = "5 points per catch, 15 for treasure. Move or look around between catches. "
            + "Same score: whoever got there first is higher.";
    private static final String FIRST_POINTS = "Your first points already earn you this";
    /** What a texture becomes without a game: first the curtain, then its hem and the floor. */
    private static final int TEXTURE = UiPalette.PANEL_BOTTOM;
    private static final Set<Item> CLOCK = Set.of(Items.CLOCK);
    private static final Set<Item> FISH = Set.of(Items.TROPICAL_FISH, Items.COD, Items.SALMON);
    private static final String PRIZES = """
            "partReward":"25 coins, 25 XP, 2x Golden Carrot","rewards":[
            {"name":"1st place","value":"500 coins, 250 XP, 5x Diamond","parts":{"coins":500,"xp":250,"items":[{"id":"minecraft:diamond","count":5}]},
            "mode":"ranking","place":1},
            {"name":"2nd place","value":"300 coins, 150 XP, 3x Diamond","parts":{"coins":300,"xp":150,"items":[{"id":"minecraft:diamond","count":3}]},
            "mode":"ranking","place":2},
            {"name":"3rd place","value":"150 coins, 100 XP, 1x Diamond","parts":{"coins":150,"xp":100,"items":[{"id":"minecraft:diamond","count":1}]},
            "mode":"ranking","place":3},
            {"name":"Take part","value":"25 coins, 25 XP, 2x Golden Carrot","parts":{"coins":25,"xp":25,"items":[{"id":"minecraft:golden_carrot","count":2}]},
            "mode":"ranking","place":0}]""";
    private static final String RANKED_FIRST = ranking("\"score\":85,\"rank\":1");
    private static final String RANKED_FOURTH = ranking("\"score\":30,\"rank\":4,\"ahead\":{\"place\":3,\"points\":16}");
    private static final String UNRANKED = ranking("\"score\":0,\"ahead\":{\"place\":3,\"points\":46}");
    private static final String NOBODY_RANKED = ranking("\"score\":0,\"ahead\":{\"place\":1,\"points\":1}");
    private static final List<String> RANKINGS = List.of(RANKED_FIRST, RANKED_FOURTH, UNRANKED, NOBODY_RANKED);
    // The stage in windows of 960x540, 667x393, 640x360 and 480x270.
    private static final List<int[]> RANKING_SIZES = List.of(new int[] {WIDTH, HEIGHT}, new int[] {347, 271}, new int[] {329, 238},
            new int[] {364, 172});
    private static final String IDLE = "{\"next\":4210,\"canSubmit\":false,\"bossbar\":false,\"lastTitle\":\"Trivia\",\"lastAnswer\":\"Creeper\"}";

    @BeforeAll
    static void startClient() throws Exception {
        HubPage.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        HubPage.stopClient();
    }

    static Stream<Arguments> kinds() {
        return Stream.of(
                Arguments.of(WORD, "word_scramble", List.of("Word Scramble", "Put the letters in the right order", "D", "N", "O", "I", "M", "A")),
                Arguments.of(QUESTION, "trivia", List.of("Trivia", "Press Enter to send")),
                Arguments.of(LIST, "scavenger_hunt", List.of("Scavenger Hunt", "2 of 6 items", "Bread", "in", "to do", "20 points", "2nd place")),
                Arguments.of(CRAFT, "precision_craft", List.of("Precision Craft", "1 of 2 items", "Lantern", "made", "to do")),
                Arguments.of(BOUNTY, "variety_mob_bounty", List.of("Variety Mob Bounty", "1 of 2 mobs", "Zombie", "beaten", "to do")),
                Arguments.of(FISHING, "fishing_derby", List.of("Fishing Derby", "Your progress", "15", "of 50 points")),
                Arguments.of(CATCHING, "type_catch_contest", List.of("Type Catch Contest", "10", "of 50 points")),
                Arguments.of(BATTLES, "battle_blitz", List.of("Battle Blitz", "10", "of 30 points")),
                Arguments.of(HARVEST, "apricorn_harvest", List.of("Apricorn Harvest", "1", "of 40 points")));
    }

    static Stream<Arguments> panels() {
        return Stream.concat(RANKINGS.stream(), Stream.of(WORD, WORD_WRONG, WORD_RIGHT, QUESTION, LIST, LIST_DONE, LIST_TOGETHER, CRAFT, BOUNTY,
                        FISHING, FISHING_TOGETHER, CATCHING, BATTLES, HARVEST, NEW_KIND, OLD_LIST, OLDEST, HUNT,
                        forScreen(HUNT, SCREEN_TASK, SCREEN_RULES), CRAFT_DONE, HUNT_DONE, forScreen(HUNT_DONE, SCREEN_TASK, SCREEN_RULES), IDLE, "{}"))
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
    @MethodSource("panels")
    void everythingStaysInsideThePanelWithoutOverlap(String events, int width, int viewport) {
        Host host = new Host(events, width, viewport);
        for (int extra : new int[] {0, 37}) {
            host.draw(host.stage.height() + extra);
            host.canvas.assertInside(host.area);
            host.canvas.assertTextsApart();
            for (Control hit : host.hits) {
                assertEquals(hit.area(), hit.area().intersect(host.area), "outside the panel: " + hit.label());
            }
        }
    }

    @ParameterizedTest
    @MethodSource("kinds")
    void everyKindShowsItsPictureTaskAndRules(String events, String id, List<String> expected) {
        Host host = new Host(events, WIDTH, HEIGHT);
        expected.forEach(text -> assertTrue(host.canvas.shows(text), text + " in " + host.canvas.joined()));
        assertTrue(host.canvas.shows("LIVE"));
        assertTrue(host.canvas.joined().contains(HOW), host.canvas.joined());
        Item picture = Pictures.event(id, "").getItem();
        assertTrue(host.canvas.stacks.stream().anyMatch(stack -> stack.area().width() == BIG_PICTURE && stack.stack().is(picture)));
    }

    @Test
    void aKindThatIsNotKnownShowsItsTaskLarge() {
        Host host = new Host(NEW_KIND, WIDTH, HEIGHT);
        assertTrue(host.canvas.text("Dig up the chest in the desert").scale() > 1);
        assertTrue(host.canvas.stacks.stream().anyMatch(stack -> stack.stack().is(Items.FIREWORK_ROCKET)));
        assertEquals(List.of(EventStage.BAR), host.labels());
        Host withList = new Host(NEW_KIND.replace("\"scorers\":0", "\"steps\":[{\"name\":\"Sand\",\"done\":true}]"), WIDTH, HEIGHT);
        assertTrue(withList.canvas.shows("Sand"));
        assertTrue(withList.canvas.shows("done"));
        assertFalse(withList.canvas.joined().contains(" of "), "without a goal there is no count");
    }

    @Test
    void anOlderServerKeepsItsObjective() {
        Host host = new Host(OLD_LIST, WIDTH, HEIGHT);
        assertTrue(host.canvas.shows("Oak Log, Bread, Iron Ingot"), "targets start on their own line");
        assertTrue(host.canvas.shows("30 points"));
        assertTrue(host.canvas.shows("8:42"));
        assertEquals(List.of(EventStage.SUBMIT, EventStage.BAR), host.labels());
        assertEquals(List.of(), host.hit(EventStage.SUBMIT).tip());
        assertFalse(new Host(LIST, WIDTH, HEIGHT).canvas.joined().contains("Old text"), "a task replaces the objective");
    }

    @ParameterizedTest
    @ValueSource(strings = {"word_scramble", "trivia"})
    void aLiveQuizNeverShowsAnAnswer(String id) {
        for (String events : List.of(WORD, WORD_WRONG, WORD_RIGHT)) {
            String leaking = events.replace("word_scramble", id).replace("\"score\"", "\"lastAnswer\":\"Diamond\",\"solution\":\"Diamond\",\"score\"")
                    .replace("\"count\"", "\"text\":\"Diamond\",\"count\"");
            for (int[] size : SIZES) {
                Host host = new Host(leaking, size[0], size[1]);
                assertFalse(host.canvas.joined().contains("Diamond"), host.canvas.joined());
                assertTrue(host.hits.stream().noneMatch(hit -> (hit.label() + hit.tip()).contains("Diamond")));
            }
        }
        assertFalse(new Host(IDLE, WIDTH, HEIGHT).canvas.joined().contains("Creeper"), "the last answer belongs to the board");
    }

    @Test
    void onlyTheLettersOfAScrambleBecomeTiles() {
        List<String> letters = new Host(WORD, WIDTH, HEIGHT).canvas.texts.stream().filter(text -> text.scale() > 1 && text.value().length() == 1)
                .map(ViewCanvas.Text::value).toList();
        assertEquals(List.of("D", "N", "O", "I", "M", "A", "D"), letters);
        for (String events : List.of(WORD.replace("Unscramble DNOIMAD", "Which word is DNOIMAD?"), WORD.replace("word_scramble", "trivia"))) {
            Host host = new Host(events, WIDTH, HEIGHT);
            assertFalse(host.canvas.shows("N"));
            assertTrue(host.canvas.texts.stream().anyMatch(text -> text.value().contains("DNOIMAD")));
        }
    }

    @Test
    void theRingIsTheTimeThatIsLeftOfTheWholeEvent() {
        Host host = new Host(FISHING.replace("\"remaining\":522", "\"remaining\":300"), WIDTH, HEIGHT);
        List<Rect> half = host.quads(UiPalette.CYAN);
        assertEquals(30, half.size());
        assertTrue(half.stream().allMatch(quad -> quad.x() >= RING_MIDDLE - 2), "half the time is the right half: " + half);
        assertTrue(host.canvas.shows("5:00"));
        host.events.addProperty("remaining", 299);
        host.draw();
        assertTrue(host.canvas.shows("4:59"), "the host counts down inside the same snapshot");
        host.events.addProperty("remaining", 0);
        host.draw();
        assertEquals(List.of(), host.quads(UiPalette.CYAN));
        assertEquals(List.of(), host.quads(UiPalette.ORANGE));
        assertTrue(host.canvas.shows("0:00"));
    }

    @ParameterizedTest
    @CsvSource({"31, false", "30, true"})
    void theLastSecondsAreNamedAndColored(int remaining, boolean urgent) {
        Host host = new Host(FISHING.replace("\"remaining\":522", "\"remaining\":" + remaining), WIDTH, HEIGHT);
        assertEquals(urgent, host.canvas.shows("Ending soon"));
        assertEquals(urgent, !host.quads(UiPalette.ORANGE).isEmpty());
        assertEquals(urgent ? UiPalette.ORANGE : UiPalette.TEXT, host.canvas.color("0:" + remaining));
    }

    @Test
    void withoutALengthThereIsNoRing() {
        Host host = new Host(OLD_LIST, WIDTH, HEIGHT);
        assertEquals(List.of(), host.quads(UiPalette.CYAN));
        assertTrue(host.canvas.shows("Time left"));
        Host unknown = new Host(OLDEST, WIDTH, HEIGHT);
        assertEquals(List.of(), unknown.quads(UiPalette.CYAN));
        assertTrue(unknown.canvas.shows("unknown"));
    }

    @Test
    void aRankingShowsEverythingWithoutScrolling() {
        for (String events : RANKINGS) {
            for (int[] size : RANKING_SIZES) {
                for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
                    Host host = new Host(events, size[0], size[1], font);
                    String shown = host.canvas.joined();
                    assertTrue(host.stage.height() <= size[1], host.stage.height() + " of " + size[1] + " for " + shown);
                    for (String expected : List.of("Fishing Derby", "LIVE", "5:12", "Catch fish. Most points when the time is up wins.", RANKING_RULES)) {
                        assertTrue(shown.contains(expected), expected + " in " + shown);
                    }
                    assertEquals(List.of(EventStage.BAR), host.labels());
                    assertControlsVisible(host, size[1]);
                    host.canvas.assertInside(host.area);
                    host.canvas.assertTextsApart();
                }
            }
        }
    }

    static Stream<Arguments> podium() {
        return Stream.of(new int[] {960, 540}, new int[] {667, 393}, new int[] {480, 270})
                .flatMap(window -> Stream.of(1, 2, 3).flatMap(rank -> Stream.of(5, 105)
                        .map(score -> Arguments.of(window[0], window[1], rank, score))));
    }

    @ParameterizedTest
    @MethodSource("podium")
    void aPlaceOnThePodiumNeverReadsAsPartOfThePoints(int windowWidth, int windowHeight, int rank, int score) {
        Rect page = HubLayout.of(windowWidth, windowHeight).viewport();
        int width = EventsView.Layout.stageWidth(page.width());
        ViewCanvas medal = new ViewCanvas();
        ShopArt.step(medal, ViewCanvas.FONT, new Rect(0, 0, 40, 40), rank);
        String ahead = rank == 1 ? "" : ",\"ahead\":{\"place\":%d,\"points\":16}".formatted(rank - 1);
        for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
            Host host = new Host(ranking("\"score\":%d,\"rank\":%d%s".formatted(score, rank, ahead)), width, page.height(), font);
            assertTrue(host.stage.height() <= page.height(), host.stage.height() + " of " + page.height());
            for (int height : new int[] {host.stage.height(), page.height()}) {
                host.draw(height);
                ViewCanvas.Text place = host.canvas.text(List.of("1st", "2nd", "3rd").get(rank - 1));
                ViewCanvas.Text word = host.canvas.text("place");
                ViewCanvas.Text points = host.canvas.text(Integer.toString(score));
                assertEquals(medal.color(Integer.toString(rank)), place.color(), "the color of its medal");
                assertEquals(UiPalette.TEXT, word.color());
                assertEquals(UiPalette.TEXT, points.color());
                assertFalse(host.canvas.shows(Integer.toString(rank)), "no number without its ending");
                assertEquals(List.of(), filled(host, UiPalette.HOVER), "no medal");

                assertTrue(3 * place.scale() <= 2 * points.scale(), place + " is too large beside " + points);
                assertTrue(place.area().bottom() <= word.area().y(), "the word is below the place");
                int gap = points.area().x() - Math.max(place.area().right(), word.area().right());
                assertTrue(gap >= Math.max(8, 2 * points.scale()), gap + " between " + place + " and " + points);

                host.canvas.assertInside(host.area);
                host.canvas.assertTextsApart();
                assertControlsVisible(host, page.height());
            }
        }
    }

    @Test
    void theOwnerSeesThePlaceAtAThirdOfThePoints() {
        for (int rank : new int[] {1, 2, 3, 4}) {
            Host host = new Host(ranking("\"score\":105,\"rank\":" + rank), WIDTH, HEIGHT);
            host.draw(HEIGHT);
            assertEquals(3, host.canvas.text(EventStage.ordinal(rank)).scale());
            assertEquals(9, host.canvas.text("105").scale());
        }
    }

    @Test
    void thePlaceAndThePointsStandInTheMiddleAboveTheNextPlace() {
        Map<String, List<String>> shown = Map.of(RANKED_FIRST, List.of("1st", "85", "You are in the lead"),
                RANKED_FOURTH, List.of("4th", "30", "16 more points for 3rd place"),
                ranking("\"score\":12345,\"rank\":2,\"ahead\":{\"place\":1,\"points\":1200}"),
                List.of("2nd", "12.3k", "1,200 more points for 1st place"));
        shown.forEach((events, texts) -> {
            for (int[] size : RANKING_SIZES) {
                for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
                    Host host = new Host(events, size[0], size[1], font);
                    for (int height : new int[] {host.stage.height(), size[1]}) {
                        host.draw(height);
                        Rect points = host.canvas.text(texts.get(1)).area();
                        Rect next = host.canvas.text(texts.getLast()).area();
                        int left = Math.min(host.canvas.text(texts.getFirst()).area().x(), host.canvas.text("place").area().x());
                        assertEquals(size[0] / 2F, (left + host.canvas.text("points").area().right()) / 2F, 2, host.canvas.joined());
                        assertEquals(size[0] / 2F, next.x() + next.width() / 2F, 2, host.canvas.joined());
                        assertTrue(points.bottom() <= next.y(), points + " and " + next);
                    }
                }
            }
        });
    }

    @Test
    void everyEventHasTheCurtainAndTheFloorWithAVeilBehindEveryWord() {
        Stream<String> unknown = RANKINGS.stream().map(events -> events.replace("fishing_derby", "treasure_rush"));
        for (String events : Stream.concat(Stream.concat(RANKINGS.stream(), unknown), Stream.of(HUNT, WORD, QUESTION, OLDEST, IDLE, "{}")).toList()) {
            for (int[] size : SIZES) {
                Host host = new Host(events, size[0], size[1]);
                for (int height : new int[] {host.stage.height(), Math.max(host.stage.height(), size[1])}) {
                    host.draw(height);
                    List<Rect> textures = filled(host, TEXTURE);
                    assertEquals(3, textures.size());
                    Rect wool = textures.getFirst();
                    Rect planks = textures.getLast();
                    assertEquals(new Rect(0, 0, size[0], planks.y()), wool);
                    assertEquals(size[0], planks.width());
                    assertTrue(planks.height() >= 7, "a floor of " + planks.height());
                    Rect stage = new Rect(0, 0, size[0], planks.bottom());
                    Rect button = host.hit(EventStage.BAR).area();
                    List<Rect> words = host.canvas.texts.stream().map(ViewCanvas.Text::area)
                            .filter(text -> meets(text, stage) && !text.equals(text.intersect(button))).toList();
                    assertFalse(words.isEmpty());
                    List<Rect> veils = host.canvas.quads().stream()
                            .filter(quad -> quad.corners().stream().allMatch(corner -> corner.color() == EventStage.VEIL)).map(ViewCanvas.Quad::area).toList();
                    for (Rect text : words) {
                        assertTrue(veils.stream().anyMatch(veil -> text.equals(text.intersect(veil))), text + " without a veil in " + veils);
                    }
                    assertTrue(filled(host, UiPalette.BACKDROP).stream().filter(dark -> meets(dark, stage))
                            .allMatch(dark -> dark.equals(dark.intersect(button))), "no dark box");
                }
            }
        }
    }

    @Test
    void theFishStandOnTheFloorBelowTheWords() {
        for (String events : RANKINGS) {
            for (int[] size : RANKING_SIZES.subList(0, 2)) {
                Host host = new Host(events, size[0], size[1]);
                host.draw(size[1]);
                Rect planks = filled(host, TEXTURE).getLast();
                List<Rect> fish = pictures(host, FISH);
                assertEquals(3, fish.size());
                assertTrue(fish.stream().allMatch(area -> area.bottom() > planks.y() && area.bottom() < planks.bottom()), fish + " on " + planks);
                assertTrue(fish.get(0).right() < fish.get(1).x() && fish.get(1).right() < fish.get(2).x(), "spread over the width: " + fish);
                assertTrue(host.canvas.texts.stream().noneMatch(text -> fish.stream().anyMatch(area -> meets(area, text.area()))));
            }
            Host owner = new Host(events, WIDTH, HEIGHT);
            owner.draw(HEIGHT);
            assertTrue(pictures(owner, FISH).stream().allMatch(area -> area.width() == 72), "almost twice the 40 of before");
        }
    }

    @Test
    void otherThingsStandOnTheFloor() {
        Host host = new Host(RANKED_FOURTH.replace("fishing_derby", "battle_blitz"), WIDTH, HEIGHT);
        host.draw(HEIGHT);
        List<Rect> swords = pictures(host, Set.of(Items.IRON_SWORD));
        assertEquals(1, swords.size(), "the test has no Cobblemon");
        Rect planks = filled(host, TEXTURE).getLast();
        assertTrue(swords.getFirst().bottom() > planks.y() && swords.getFirst().bottom() < planks.bottom());
        assertTrue(host.canvas.texts.stream().noneMatch(text -> meets(text.area(), swords.getFirst())));
        assertEquals(List.of(), pictures(host, FISH));
    }

    @Test
    void aLowerPlaceHasTheColorOfOtherText() {
        for (int[] size : RANKING_SIZES) {
            Host host = new Host(RANKED_FOURTH, size[0], size[1]);
            assertEquals(UiPalette.TEXT, host.canvas.color("4th"));
            assertTrue(host.canvas.shows("place"));
            assertFalse(host.canvas.shows("4"));
        }
    }

    @Test
    void theOwnPointsAreTheLargestText() {
        String earlyLead = ranking("\"score\":5,\"rank\":1");
        for (Map.Entry<String, String> own : Map.of(RANKED_FIRST, "85", earlyLead, "5", RANKED_FOURTH, "30").entrySet()) {
            for (int[] size : RANKING_SIZES) {
                for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
                    Host host = new Host(own.getKey(), size[0], size[1], font);
                    for (int height : new int[] {host.stage.height(), size[1]}) {
                        host.draw(height);
                        ViewCanvas.Text points = host.canvas.text(own.getValue());
                        assertTrue(host.canvas.texts.stream().allMatch(text -> text.scale() <= points.scale()), host.canvas.joined());
                        assertTrue(pictures(host, FISH).stream().allMatch(fish -> fish.height() <= points.area().height()), "larger than the fish");
                        assertTrue(host.canvas.shows("points"));
                    }
                }
            }
            Host owner = new Host(own.getKey(), WIDTH, HEIGHT);
            owner.draw(HEIGHT);
            assertEquals(9, owner.canvas.text(own.getValue()).scale());
        }
        assertTrue(new Host(ranking("\"score\":1,\"rank\":7"), WIDTH, HEIGHT).canvas.shows("point"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2 | 1 | 1 | 1 more point for 1st place",
            "4 | 3 | 16 | 16 more points for 3rd place",
            "12 | 11 | 1200 | 1,200 more points for 11th place"})
    void theWayToThePlaceAboveIsWrittenOut(int rank, int place, int points, String expected) {
        String own = "\"score\":30,\"rank\":%d,\"ahead\":{\"place\":%d,\"points\":%d}".formatted(rank, place, points);
        Host host = new Host(ranking(own), WIDTH, HEIGHT);
        assertTrue(host.canvas.shows(expected), host.canvas.joined());
        assertFalse(host.canvas.shows("You are in the lead"));
        assertFalse(host.canvas.joined().contains("first points"), "after the first points only the next place counts");
    }

    @Test
    void onlyTheFirstPlaceIsInTheLead() {
        for (int[] size : RANKING_SIZES) {
            Host first = new Host(RANKED_FIRST, size[0], size[1]);
            assertEquals(UiPalette.GOLD, first.canvas.color("You are in the lead"));
            assertFalse(first.canvas.joined().contains("more point"));
        }
        for (String ahead : List.of("", ",\"ahead\":{}", ",\"ahead\":{\"place\":3}", ",\"ahead\":{\"points\":16}")) {
            String shown = new Host(ranking("\"score\":30,\"rank\":4" + ahead), WIDTH, HEIGHT).canvas.joined();
            assertFalse(shown.contains("lead") || shown.contains("more point"), "nothing is guessed in " + shown);
        }
    }

    @Test
    void theFirstPointsLeadToTheSmallReward() {
        for (int[] size : RANKING_SIZES) {
            for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
                Host host = new Host(UNRANKED, size[0], size[1], font);
                for (int height : new int[] {host.stage.height(), size[1]}) {
                    host.draw(height);
                    List<Rect> lead = paragraph(host.canvas, FIRST_POINTS);
                    assertFalse(lead.isEmpty(), host.canvas.joined());
                    ViewCanvas.Text way = host.canvas.text("46 points for 3rd place right now");
                    Rect reward = pictures(host, Set.of(Items.GOLDEN_CARROT)).getFirst();
                    assertTrue(lead.getLast().bottom() < reward.y());
                    assertTrue(reward.bottom() < way.area().y());
                    assertEquals(UiPalette.TEXT, way.color());
                    for (Rect line : List.of(lead.getFirst(), way.area())) {
                        assertEquals(size[0] / 2F, line.x() + line.width() / 2F, 2, "in the middle");
                    }
                    assertFalse(host.canvas.shows("0"), "the first points say more than no points");
                }
            }
        }
        assertTrue(new Host(NOBODY_RANKED, WIDTH, HEIGHT).canvas.shows("1 point for 1st place right now"));
    }

    @Test
    void theFirstRewardIsLargeWhereThereIsRoom() {
        for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
            Host owner = new Host(UNRANKED, WIDTH, HEIGHT, font);
            owner.draw(HEIGHT);
            assertTrue(owner.canvas.text(FIRST_POINTS).scale() >= 1.5F);
            assertEquals(32, pictures(owner, Set.of(Items.GOLDEN_CARROT)).getFirst().width());
            Rect coins = owner.canvas.icons(ShopArt.Icon.COIN).getFirst();
            assertEquals(WIDTH / 2F, (coins.x() + owner.canvas.text("x2").area().right()) / 2F, 2, "the whole reward is in the middle");
            Host smaller = new Host(UNRANKED, 347, 271, font);
            smaller.draw(271);
            assertEquals(24, pictures(smaller, Set.of(Items.GOLDEN_CARROT)).getFirst().width());
        }
    }

    @Test
    void theSmallRewardHasItsRealPictures() {
        Host host = new Host(UNRANKED, 364, 172);
        assertEquals(List.of(Items.GOLDEN_CARROT), rewardItems(host));
        assertEquals(1, host.canvas.icons(ShopArt.Icon.COIN).size());
        assertEquals(1, host.canvas.icons(ShopArt.Icon.XP).size());
        assertTrue(host.canvas.shows("x2"));
        assertEquals(List.of(Items.BREAD), rewardItems(new Host(UNRANKED.replace("minecraft:golden_carrot", "minecraft:bread"), 364, 172)),
                "the picture follows the item, not the words");
        assertEquals(List.of(), rewardItems(new Host(RANKED_FOURTH, 364, 172)));
    }

    @Test
    void aRewardThatWasNotSentIsNotPromised() {
        String ofAnotherMode = UNRANKED.replace("\"mode\":\"ranking\",\"place\":0", "\"mode\":\"finish\",\"place\":0");
        for (String events : List.of(ofAnotherMode, UNRANKED.replace(PRIZES, "\"types\":[]"))) {
            for (int[] size : RANKING_SIZES) {
                Host host = new Host(events, size[0], size[1]);
                assertTrue(host.canvas.shows("No points yet"));
                assertTrue(host.canvas.shows("46 points for 3rd place right now"));
                assertFalse(host.canvas.joined().contains("earn"));
                assertFalse(host.canvas.shows("x2"));
            }
        }
    }

    @Test
    void aRankingHasNoGoalAndNothingToReachTogether() {
        for (String events : RANKINGS) {
            String more = """
                    "goal":50,"goalUnit":"points","progress":15,"reached":true,"reward":"5 Emerald","community":{"points":60,"goal":100},""";
            for (int[] size : SIZES) {
                String shown = new Host("{" + more + events.substring(1).replace(PRIZES, "\"types\":[]"), size[0], size[1]).canvas.joined();
                for (String goal : List.of("of 50", "rogress", "oal", "Together", "Everyone who", "Emerald")) {
                    assertFalse(shown.contains(goal), goal + " in " + shown);
                }
            }
        }
    }

    @Test
    void aRankingWithoutAScoreClaimsNothingAboutThePlayer() {
        for (int[] size : RANKING_SIZES) {
            String shown = new Host(ranking("\"types\":[]"), size[0], size[1]).canvas.joined();
            assertTrue(shown.contains("Most points when the time is up wins."), shown);
            assertFalse(shown.contains("first points") || shown.contains("place") || shown.contains("No points"), shown);
        }
    }

    @Test
    void otherModesKeepTheirLayout() {
        for (String events : List.of(HUNT, HUNT_DONE, LIST_TOGETHER, CRAFT, BOUNTY, WORD, WORD_WRONG, WORD_RIGHT, QUESTION)) {
            String mode = events.contains("\"goalUnit\":\"answer\"") ? "answer" : "finish";
            for (int[] size : SIZES) {
                Host before = new Host(events, size[0], size[1]);
                Host host = new Host("{\"mode\":\"" + mode + "\"," + events.substring(1), size[0], size[1]);
                assertEquals(before.canvas.texts, host.canvas.texts);
                assertEquals(before.labels(), host.labels());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDTH, 204})
    void betweenEventsOnlyTheTimeToTheNextOneIsShown(int width) {
        Host host = new Host(IDLE, width, HEIGHT);
        assertTrue(host.canvas.shows("Next event in"));
        assertEquals(3, host.canvas.text("1:10:10").scale());
        assertFalse(host.canvas.shows("LIVE"));
        assertEquals(List.of(), host.quads(UiPalette.CYAN), "the time between events is not sent, so there is no ring");
        assertEquals(List.of(EventStage.BAR), host.labels());
        List<ViewCanvas.Fill> around = host.canvas.fills;
        host.events.addProperty("next", 4209);
        host.draw();
        assertTrue(host.canvas.shows("1:10:09"));
        assertEquals(around, host.canvas.fills, "only the digits change");
    }

    @ParameterizedTest
    @CsvSource({"416, 350, 74", "346, 271, 74", "364, 172, 74", "308, 220, 89", "244, 150, 89", "204, 90, 89"})
    void theCountdownIsTheLargestText(int width, int viewport, int height) {
        for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
            Host host = new Host(IDLE, width, viewport, font);
            ViewCanvas.Text time = host.canvas.text("1:10:10");
            assertEquals(3, time.scale());
            assertTrue(host.canvas.texts.stream().allMatch(text -> text == time || text.scale() == 1), host.canvas.joined());
            assertEquals(height, host.stage.height());
        }
    }

    @Test
    void anyWaitIsReadableAndLeavesTheButtonFree() {
        List<String> waits = Stream.of("0", "45", "3599", "35999", "359999", "864000", "1000000000")
                .map(next -> "{\"bossbar\":true,\"next\":" + next + "}").toList();
        for (int[] size : Stream.concat(SIZES.stream(), Stream.of(new int[] {308, 220}, new int[] {320, 150}, new int[] {489, 220})).toList()) {
            for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
                int height = new Host(IDLE, size[0], size[1], font).stage.height();
                for (String events : Stream.concat(waits.stream(), Stream.of("{}", "{\"next\":\"soon\",\"bossbar\":false}")).toList()) {
                    Host host = new Host(events, size[0], size[1], font);
                    assertEquals(height, host.stage.height(), "the panel keeps its size");
                    host.canvas.assertInside(host.area);
                    host.canvas.assertTextsApart();
                    Rect button = host.hit(EventStage.BAR).area();
                    for (ViewCanvas.Text text : host.canvas.texts) {
                        Rect shared = text.area().intersect(button);
                        assertTrue(shared.equals(text.area()) || shared.width() == 0 || shared.height() == 0, text + " covers the button in " + events);
                    }
                    assertTrue(host.canvas.fills.stream().filter(fill -> fill.color() == UiPalette.BACKDROP)
                            .allMatch(fill -> fill.area().equals(fill.area().intersect(button))), "only the button has a dark box");
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"next\":4210,\"bossbar\":true}", "{\"next\":864000,\"bossbar\":false}", "{\"next\":60}", "{\"bossbar\":true}", "{}"})
    void theButtonIsInViewInTheShortestWindow(String events) {
        for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
            Host host = new Host(events, 204, 90, font);
            Rect button = host.hit(EventStage.BAR).area();
            assertEquals(18, button.height());
            assertEquals(button, button.intersect(new Rect(0, 0, 204, 90)));
        }
    }

    @Test
    void aRealClockWithoutAFrameStandsOnTheFloorBesideEveryCountdown() {
        for (int[] size : Stream.concat(SIZES.stream(), Stream.of(new int[] {308, 220}, new int[] {489, 220}, new int[] {204, HEIGHT})).toList()) {
            for (Font font : List.of(ViewCanvas.FONT, MODERN_WIDTH, GAME_WIDTH)) {
                for (int extra : new int[] {0, 37, 200}) {
                    List<Rect> first = List.of();
                    for (String events : List.of(IDLE, "{\"next\":0}", "{\"next\":35999}", "{\"next\":359999}", "{\"next\":864000}", "{}")) {
                        Host host = new Host(events, size[0], size[1], font);
                        host.draw(host.stage.height() + extra);
                        assertEquals(1, host.canvas.stacks.size());
                        Rect clock = pictures(host, CLOCK).getFirst();
                        assertEquals(48, clock.width(), "whole pixels");
                        assertFalse(meets(clock, host.hit(EventStage.BAR).area()));
                        assertTrue(host.canvas.texts.stream().noneMatch(text -> meets(clock, text.area())), host.canvas.joined());
                        Rect panel = new Rect(host.area.x() + 1, host.area.y(), host.area.width() - 2, host.area.height());
                        for (ViewCanvas.Fill fill : host.canvas.fills) {
                            if (meets(clock, fill.area())) {
                                assertTrue(fill.color() == TEXTURE || fill.color() == UiPalette.RAISED && fill.area().equals(panel),
                                        () -> "Unexpected frame around " + clock + ": " + fill);
                            }
                        }
                        Rect planks = filled(host, TEXTURE).getLast();
                        assertTrue(clock.bottom() > planks.y() && clock.bottom() < planks.bottom(), clock + " on " + planks);
                        assertEquals(host.area.bottom(), planks.bottom());
                        assertTrue(first.isEmpty() || first.equals(List.of(clock)), "the clock does not move with the time");
                        first = List.of(clock);
                    }
                }
            }
        }
    }

    @Test
    void aShorterTimeKeepsThePlaceOfEverythingElse() {
        Host host = new Host("{\"next\":3600}", WIDTH, HEIGHT);
        Rect button = host.hit(EventStage.BAR).area();
        ViewCanvas.Text hour = host.canvas.text("1:00:00");
        host.events.addProperty("next", 3599);
        host.draw();
        ViewCanvas.Text minutes = host.canvas.text("59:59");
        assertEquals(hour.scale(), minutes.scale());
        assertEquals(List.of(hour.area().x(), hour.area().y()), List.of(minutes.area().x(), minutes.area().y()));
        assertEquals(button, host.hit(EventStage.BAR).area());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"bossbar\":true}", "{\"next\":\"soon\"}"})
    void withoutAPlannedEventThereIsNoCountdown(String events) {
        for (int[] size : SIZES) {
            Host host = new Host(events, size[0], size[1]);
            assertEquals(UiPalette.TEXT, host.canvas.color("No event is running"));
            assertFalse(host.canvas.shows("Next event in"));
            assertEquals(1, pictures(host, CLOCK).size());
            assertTrue(host.canvas.fills.stream().noneMatch(fill -> fill.color() == UiPalette.CYAN), "nothing is counting down");
            assertEquals(List.of(EventStage.BAR), host.labels());
        }
    }

    @Test
    void aPageWithoutTypesKeepsEverythingInTheMiddle() {
        Host host = new Host("{\"next\":60}", WIDTH, HEIGHT);
        host.draw(HEIGHT);
        assertEquals(new Rect(WIDTH - 12 - 120, HEIGHT / 2 - 9, 120, 18), host.hit(EventStage.BAR).area());
        Rect time = host.canvas.text("1:00").area();
        assertEquals(HEIGHT / 2F, time.y() + time.height() / 2F, 12, "in the middle");
    }

    @ParameterizedTest
    @CsvSource({"{}, No event is running", "{\"next\":864000}, 10d 0h"})
    void aMissingOrLongWaitIsWrittenOut(String events, String expected) {
        assertTrue(new Host(events, WIDTH, HEIGHT).canvas.shows(expected));
    }

    @ParameterizedTest
    @CsvSource({"0, 50, 0, 20", "1, 1000, 1, 20", "15, 50, 6, 20", "49, 50, 19, 20", "65, 50, 20, 20", "3, 10, 3, 10", "0, 0, 1, 1"})
    void theBarHasAPiecePerShareOfTheGoal(int progress, int goal, int filled, int places) {
        Host host = new Host(points("fishing_derby", "Fishing Derby", "Catch fish", progress, goal), WIDTH, HEIGHT);
        List<ViewCanvas.Fill> pieces = host.canvas.fills.stream().filter(fill -> fill.area().height() == 10
                && (fill.color() == UiPalette.GREEN || fill.color() == UiPalette.BORDER)).toList();
        assertEquals(places, pieces.size());
        assertEquals(filled, pieces.stream().filter(piece -> piece.color() == UiPalette.GREEN).count());
    }

    @ParameterizedTest
    @MethodSource("reachedGoals")
    void aReachedGoalIsNamedAtEverySize(String events) {
        for (int[] size : SIZES) {
            assertTrue(new Host(events, size[0], size[1]).canvas.joined().contains("Goal reached!"));
        }
    }

    @Test
    void aFinishedListAlsoSaysWhenTheRewardComes() {
        assertTrue(new Host(CRAFT_DONE, WIDTH, HEIGHT).canvas.shows(GOAL_REACHED));
    }

    static Stream<String> reachedGoals() {
        return Stream.of(LIST_DONE, CRAFT_DONE, FISHING.replace("\"reached\":false", "\"reached\":true").replace("\"progress\":15", "\"progress\":65"));
    }

    @Test
    void aStepShowsExactlyTheThingThatWasSent() {
        String steps = """
                "steps":[{"name":"Bread","done":false,"kind":"item","id":"minecraft:golden_apple"},{"name":"Zombie","done":false,"kind":"entity",
                "id":"minecraft:zombie"},{"name":"Potion of Healing II","done":false,"kind":"potion","id":"minecraft:strong_healing"}]""";
        Host host = new Host(event("scavenger_hunt", "Scavenger Hunt", "Find them", "items", steps), WIDTH, HEIGHT);
        assertEquals(List.of(Items.GOLDEN_APPLE, Items.ZOMBIE_HEAD, Items.POTION), host.things());
        Host missing = new Host(event("scavenger_hunt", "Scavenger Hunt", "Find it", "items",
                "\"steps\":[{\"name\":\"Bread\",\"done\":false,\"kind\":\"item\",\"id\":\"gone:bread\"}]"), WIDTH, HEIGHT);
        assertEquals(List.of(), missing.things(), "the name must not stand in for an item this client does not have");
        assertTrue(missing.canvas.shows("Bread"));
        assertFalse(missing.canvas.icons(ShopArt.Icon.FIND).isEmpty());
    }

    @Test
    void anOlderStepIsFoundByItsName() {
        assertEquals(List.of(Items.LANTERN, Items.POTION), new Host(CRAFT, WIDTH, HEIGHT).things());
        assertEquals(List.of(Items.ZOMBIE_HEAD, Items.SPIDER_SPAWN_EGG), new Host(BOUNTY, WIDTH, HEIGHT).things());
    }

    @Test
    void aFinishedStepIsGreenWithACheck() {
        for (int[] size : SIZES) {
            Host host = new Host(LIST, size[0], size[1]);
            assertEquals(2, host.canvas.icons(ShopArt.Icon.CHECK).size(), size[0] + "x" + size[1]);
        }
    }

    @Test
    void aStepThatWasJustFinishedFlashes() {
        Motion.enabled = () -> true;
        long[] now = {1_000_000};
        Motion.reset();
        Motion.clock = () -> now[0];
        Host host = new Host(LIST, WIDTH, HEIGHT);
        assertFalse(flashed(host));
        host.show(LIST.replace("\"Iron Ingot\",\"done\":false", "\"Iron Ingot\",\"done\":true"));
        assertTrue(flashed(host));
        now[0] += Motion.FLASH;
        host.draw();
        assertFalse(flashed(host));
    }

    private static boolean flashed(Host host) {
        return host.canvas.fills.stream().anyMatch(fill -> fill.z() == 200 && (fill.color() & 0xFFFFFF) == (UiPalette.GREEN & 0xFFFFFF));
    }

    @Test
    void theStageShowsOnlyThePointsAndPlaceThatWereSent() {
        assertTrue(new Host(LIST.replace("\"score\":20,\"rank\":2", "\"score\":1,\"rank\":3"), WIDTH, HEIGHT).canvas.shows("1 point"));
        Host unranked = new Host(LIST.replace("\"score\":20,\"rank\":2", "\"score\":0"), WIDTH, HEIGHT);
        assertTrue(unranked.canvas.shows("0 points"));
        assertTrue(unranked.canvas.shows("No place yet"));
        assertFalse(new Host(LIST.replace("\"score\":20,\"rank\":2,", ""), WIDTH, HEIGHT).canvas.joined().contains("place"));
        assertFalse(new Host(WORD, WIDTH, HEIGHT).canvas.joined().contains("points"), "a quiz has no score before the answer");
        Host right = new Host(WORD_RIGHT, WIDTH, HEIGHT);
        assertTrue(right.canvas.shows("10 points"));
        assertTrue(right.canvas.shows("12th place"));
        assertFalse(new Host(LIST, WIDTH, HEIGHT).canvas.joined().contains("+"), "the points per item are not sent");
    }

    @ParameterizedTest
    @CsvSource({"1, 1st", "2, 2nd", "3, 3rd", "4, 4th", "10, 10th", "11, 11th", "12, 12th", "13, 13th", "21, 21st", "102, 102nd", "111, 111th"})
    void placesAreWrittenAsWords(int rank, String expected) {
        assertEquals(expected, EventStage.ordinal(rank));
    }

    @Test
    void theRewardIsOnlyWrittenHereWhenTheBoardHasNoRows() {
        String line = "\"reward\":\"5 XP\"";
        assertFalse(new Host(FISHING.replace(ROWS, ROWS + "," + line), WIDTH, HEIGHT).canvas.joined().contains("5 XP"));
        assertTrue(new Host(FISHING.replace(ROWS, line), WIDTH, HEIGHT).canvas.shows("Everyone who reaches 50 points wins 5 XP"));
    }

    @ParameterizedTest
    @CsvSource({"416, 350", "346, 271", "204, 90"})
    void theCommunityGoalStandsBelowTheControls(int width, int viewport) {
        assertFalse(new Host(LIST, width, viewport).canvas.shows("Together"));
        Host host = new Host(LIST_TOGETHER, width, viewport);
        assertTrue(host.canvas.text("Together").area().y() >= host.hit(EventStage.SUBMIT).area().bottom());
        assertTrue(host.canvas.joined().contains("60 of 100 points"));
    }

    @Test
    void theButtonsSendTheirActionsAndExplainThemselves() {
        Host host = new Host(LIST, WIDTH, HEIGHT);
        assertEquals(List.of(EventStage.SUBMIT, EventStage.BAR), host.labels());
        assertEquals(HOW_LINES, host.hit(EventStage.SUBMIT).tip());
        assertEquals(List.of("It is on now", "The BossBar button also hides event titles"), host.hit(EventStage.BAR).tip());
        host.hits.forEach(hit -> hit.action().run());
        assertEquals(List.of("event_submit:", "event_toggle_bossbar:"), host.actions);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Scavenger Hunt\",\"canSubmit\":true} | true",
            "{\"title\":\"Trivia\",\"canSubmit\":false} | false",
            "{\"title\":\"Trivia\"} | true",
            "{\"id\":\"scavenger_hunt\",\"title\":\"Scavenger Hunt\",\"canSubmit\":true,\"reached\":false} | true",
            "{\"id\":\"scavenger_hunt\",\"title\":\"Scavenger Hunt\",\"canSubmit\":true,\"reached\":true} | false",
            "{\"canSubmit\":true} | false",
            "{\"next\":60} | false"})
    void handingInIsOfferedOnlyWhenTheRunningEventTakesItems(String events, boolean offered) {
        assertEquals(offered, new Host(events, 364, 172).labels().contains(EventStage.SUBMIT));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"bossbar\":true | Bar on screen: on | BossBar [ON] | It is on now",
            "\"bossbar\":false | Bar on screen: off | BossBar [OFF] | It is off now",
            "\"other\":1 | Bar on screen | Bar on screen | ''"})
    void theBarButtonKeepsItsNameAndTellsItsState(String state, String shown, String shownInAHalfRow, String now) {
        List<String> tip = Stream.of(now, "The BossBar button also hides event titles").filter(line -> !line.isEmpty()).toList();
        for (String events : List.of("{" + state + "}", "{\"title\":\"Trivia\",\"canSubmit\":false," + state + "}")) {
            Host host = new Host(events, WIDTH, HEIGHT);
            assertEquals(List.of("Bar on screen"), host.labels(), "the keyboard finds the button back by its label");
            assertEquals(tip, host.hit("Bar on screen").tip());
            assertTrue(host.canvas.shows(shown));
        }
        assertTrue(new Host("{\"title\":\"Trivia\",\"canSubmit\":false," + state + "}", 204, 90).canvas.shows(shownInAHalfRow));
    }

    @Test
    void theAnswerBoxSaysWhatHappenedToTheAnswer() {
        Host host = new Host(WORD, WIDTH, HEIGHT);
        assertTrue(host.canvas.shows(AnswerBox.PLACEHOLDER));
        assertEquals(List.of(EventStage.SEND, EventStage.BAR), host.labels());
        assertEquals(HOW_LINES, host.hit(EventStage.SEND).tip());
        host.type("nomadid");
        host.hit(EventStage.SEND).action().run();
        assertEquals(List.of("event_answer:nomadid"), host.actions);
        host.draw();
        assertTrue(host.canvas.shows("Checking..."));

        host.show(WORD_WRONG);
        assertEquals(UiPalette.RED, host.canvas.color("Not the word, try again."));
        assertTrue(host.canvas.shows("12 tries"));
        assertTrue(new Host(WORD_WRONG.replace("word_scramble", "trivia"), WIDTH, HEIGHT).canvas.shows("Not right, try again."));

        host.show(WORD_RIGHT);
        assertTrue(host.canvas.joined().contains("Right! Your reward comes when the round ends."));
        assertFalse(host.canvas.shows(AnswerBox.PLACEHOLDER));
        assertEquals(List.of(EventStage.BAR), host.labels());
    }

    @ParameterizedTest
    @CsvSource({"416, 350", "346, 271", "364, 172"})
    void theControlsOfEveryEventAreVisibleWithoutScrolling(int width, int viewport) {
        for (String events : List.of(WORD, WORD_WRONG, WORD_RIGHT, QUESTION, LIST, LIST_DONE, LIST_TOGETHER, CRAFT, BOUNTY, FISHING, FISHING_TOGETHER,
                RANKED_FIRST, RANKED_FOURTH, UNRANKED, NOBODY_RANKED)) {
            assertControlsVisible(new Host(events, width, viewport), viewport);
        }
    }

    @ParameterizedTest
    @CsvSource({"416, 350", "346, 271"})
    void aBoardHigherThanTheWindowOnlyStretchesTheBackground(int width, int viewport) {
        for (String events : List.of(WORD, WORD_RIGHT, QUESTION, LIST, LIST_DONE, LIST_TOGETHER, HUNT, CRAFT, BOUNTY, FISHING, FISHING_TOGETHER, OLD_LIST,
                NEW_KIND, IDLE, RANKED_FIRST, RANKED_FOURTH, UNRANKED, NOBODY_RANKED)) {
            Host host = new Host(events, width, viewport);
            host.draw(Math.max(host.stage.height(), viewport));
            List<ViewCanvas.Text> inTheWindow = host.canvas.texts;
            List<Rect> controls = host.hits.stream().map(Control::area).toList();
            host.draw(host.area.height() + 180);
            assertEquals(inTheWindow, host.canvas.texts, events);
            assertEquals(controls, host.hits.stream().map(Control::area).toList(), events);
            assertControlsVisible(host, viewport);
            assertTrue(host.canvas.fills(new Rect(1, 0, width - 2, host.area.height()), UiPalette.RAISED), "the panel still ends with the board");
        }
    }

    @Test
    void theSmallestWindowStillShowsTheQuizAndTheProgress() {
        for (String events : List.of(WORD, WORD_WRONG, WORD_RIGHT, QUESTION, FISHING, RANKED_FIRST, RANKED_FOURTH, UNRANKED, NOBODY_RANKED)) {
            assertControlsVisible(new Host(events, 244, 150), 150);
        }
        assertTrue(new Host(UNRANKED, 244, 150).canvas.shows("Your first points earn you this"));
    }

    @Test
    void theStageOfTheOwnerNeedsNoScrolling() {
        for (String events : List.of(WORD, WORD_RIGHT, QUESTION, LIST, LIST_TOGETHER, CRAFT, BOUNTY, FISHING, FISHING_TOGETHER, OLD_LIST, IDLE)) {
            assertTrue(new Host(events, WIDTH, HEIGHT).stage.height() <= HEIGHT, events);
        }
    }

    @Test
    void whatDoesNotFitANarrowPanelMovesBelowTheControls() {
        Host host = new Host(LIST, 204, 90);
        for (String name : List.of("Oak Log", "Bread", "Iron Ingot", "Bone", "String")) {
            assertTrue(host.canvas.joined().contains(name), name);
        }
        assertTrue(host.canvas.joined().contains(HOW));
        assertTrue(host.canvas.text("Each one counts once. You must").area().y() >= host.hit(EventStage.BAR).area().bottom());
        assertTrue(host.canvas.texts.stream().noneMatch(text -> text.value().endsWith("...")), "nothing is cut off");
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270", "320, 240"})
    void thePageSendsWhatTheStageOffers(int windowWidth, int windowHeight) {
        HubPage page = HubPage.window(Tab.EVENTS, windowWidth, windowHeight).show(root(LIST));
        page.click(EventStage.SUBMIT);
        page.click(EventStage.BAR);
        assertEquals(List.of("event_submit:", "event_toggle_bossbar:"), page.actions());
        HubPage quiz = HubPage.window(Tab.EVENTS, windowWidth, windowHeight).show(root(WORD));
        quiz.type("diamond");
        quiz.click(EventStage.SEND);
        assertEquals(List.of("event_answer:diamond"), quiz.actions());
    }

    @Test
    void theKeyboardReachesTheButtons() {
        HubPage page = HubPage.of(Tab.EVENTS, 660, 350).show(root(LIST));
        assertTrue(page.press(InputConstants.KEY_DOWN));
        assertTrue(page.press(InputConstants.KEY_RETURN));
        assertEquals(List.of("event_submit:"), page.actions());
        assertEquals(HOW_LINES, page.canvas().tips.getFirst().lines());
    }

    @ParameterizedTest
    @CsvSource({"true, true", "true, false", "false, true", "false, false"})
    void aHuntPrefersTheWordsForThisScreen(boolean ownTask, boolean ownRules) {
        String task = ownTask ? SCREEN_TASK : TASK;
        String rules = ownRules ? SCREEN_RULES : RULES;
        Host host = new Host(forScreen(HUNT, ownTask ? SCREEN_TASK : "", ownRules ? SCREEN_RULES : ""), WIDTH, HEIGHT, GAME_WIDTH);
        assertTrue(host.canvas.shows(task), host.canvas.joined());
        assertTrue(host.canvas.joined().contains(rules), host.canvas.joined());
        assertFalse(host.canvas.joined().contains(ownTask ? TASK : SCREEN_TASK));
        assertEquals(!ownRules, host.canvas.joined().contains("Hold or carry"));
        assertEquals(rules, String.join(" ", host.hit(EventStage.SUBMIT).tip()), "the tooltip has every whole sentence");
        assertEquals(ownRules ? 2 : 3, host.hit(EventStage.SUBMIT).tip().size());
    }

    @Test
    void withoutTheHandInButtonTheGeneralWordsStay() {
        List<String> others = List.of(WORD, WORD_WRONG, WORD_RIGHT, QUESTION, CRAFT, BOUNTY, FISHING, CATCHING, BATTLES, HARVEST, NEW_KIND,
                HUNT.replace("\"canSubmit\":true", "\"canSubmit\":false"));
        for (String events : others) {
            for (int[] size : SIZES) {
                Host general = new Host(events, size[0], size[1]);
                Host host = new Host(forScreen(events, SCREEN_TASK, SCREEN_RULES), size[0], size[1]);
                assertEquals(general.canvas.texts, host.canvas.texts);
                assertEquals(general.hits.stream().map(Control::tip).toList(), host.hits.stream().map(Control::tip).toList());
            }
        }
    }

    static Stream<String> finishedHunts() {
        return Stream.of(HUNT_DONE, forScreen(HUNT_DONE, SCREEN_TASK, SCREEN_RULES), forScreen(HUNT_DONE, SCREEN_TASK, ""),
                forScreen(HUNT_DONE, "", SCREEN_RULES), HUNT_DONE.replace("\"canSubmit\":true", "\"canSubmit\":false"), LIST_DONE);
    }

    @ParameterizedTest
    @MethodSource("finishedHunts")
    void aFinishedHuntSaysItIsDoneAndAsksNothing(String events) {
        for (int[] size : SIZES) {
            for (Font font : List.of(ViewCanvas.FONT, GAME_WIDTH)) {
                Host host = new Host(events, size[0], size[1], font);
                String shown = host.canvas.joined();
                for (String expected : List.of("Scavenger Hunt", GOAL_REACHED, "Your progress", "6 of 6 items", "20 points", "2nd place")) {
                    assertTrue(shown.contains(expected), expected + " in " + shown);
                }
                assertEquals(shown.indexOf(GOAL_REACHED), shown.lastIndexOf(GOAL_REACHED), "said once");
                assertEquals(7, host.canvas.icons(ShopArt.Icon.CHECK).size(), "six items and the message");
                assertFalse(shown.contains("to do"));
                assertAsksNothing(host);
            }
        }
    }

    @Test
    void aFinishedHuntIsTheSameWithTheWordsForThisScreen() {
        for (int[] size : SIZES) {
            Host general = new Host(HUNT_DONE, size[0], size[1]);
            Host host = new Host(forScreen(HUNT_DONE, SCREEN_TASK, SCREEN_RULES), size[0], size[1]);
            assertEquals(general.canvas.texts, host.canvas.texts);
            assertEquals(general.labels(), host.labels());
            assertEquals(general.hits.stream().map(Control::tip).toList(), host.hits.stream().map(Control::tip).toList());
        }
    }

    @Test
    void aFinishedHuntKeepsTheCountPointsAndPlaceThatWereSent() {
        Host host = new Host(HUNT_DONE.replace("\"progress\":6", "\"progress\":5").replace("\"Spider Eye\",\"done\":true", "\"Spider Eye\",\"done\":false")
                .replace("\"score\":20,\"rank\":2", "\"score\":45,\"rank\":3"), WIDTH, HEIGHT);
        for (String expected : List.of(GOAL_REACHED, "5 of 6 items", "to do", "45 points", "3rd place")) {
            assertTrue(host.canvas.joined().contains(expected), expected + " in " + host.canvas.joined());
        }
    }

    @Test
    void aFinishedHuntWithoutItsListAlsoAsksNothing() {
        String events = """
                {"id":"scavenger_hunt","title":"Scavenger Hunt","remaining":594,"task":"%s","how":"%s","objective":"Find and submit each listed item.",
                "score":20,"rank":2,"reached":true,"canSubmit":true,"bossbar":true}""".formatted(TASK, RULES);
        for (String hunt : List.of(events, events.replace("\"task\"", "\"oldTask\""))) {
            for (int[] size : SIZES) {
                Host host = new Host(hunt, size[0], size[1]);
                assertTrue(host.canvas.joined().contains(GOAL_REACHED), host.canvas.joined());
                assertAsksNothing(host);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aSmallWindowOpensWithoutHalfALineOfTheRules(boolean newServer) {
        Host host = new Host(newServer ? forScreen(HUNT, SCREEN_TASK, SCREEN_RULES) : HUNT, 364, 172, GAME_WIDTH);
        assertEquals(1, Stream.of("Cake", "Jukebox", "Kelp").map(name -> host.canvas.text(name).area().y()).distinct().count(), "six steps in one row");
        assertTrue(host.canvas.shows("Amethyst") && host.canvas.shows("Shard"), "long names wrap");
        assertControlsVisible(host, 172);
        List<Rect> rules = paragraph(host.canvas, newServer ? SCREEN_RULES : RULES);
        assertEquals(2, rules.size());
        assertTrue(host.hit(EventStage.BAR).area().bottom() < 172 - 11, "one line fits here, so half of the second one used to show");
        assertEquals(172, rules.getFirst().y(), "the whole paragraph starts below the window");
        assertTrue(rules.getLast().bottom() <= host.stage.height());
        assertTrue(host.canvas.text("Together").area().y() > rules.getLast().bottom());
    }

    @Test
    void noParagraphIsCutByTheBottomOfASmallWindow() {
        String reward = "Everyone who finishes the list wins 300 coins, 150 XP, 3x Allthemodium Nugget and a very long list of other things";
        String unlisted = LIST.replace(ROWS, "\"reward\":\"" + reward.substring("Everyone who finishes the list wins ".length()) + "\"");
        for (String events : List.of(HUNT, forScreen(HUNT, SCREEN_TASK, SCREEN_RULES), LIST, LIST_TOGETHER, unlisted, CRAFT, BOUNTY, FISHING,
                FISHING_TOGETHER, WORD, WORD_WRONG, QUESTION, NEW_KIND, RANKED_FIRST, RANKED_FOURTH, UNRANKED, NOBODY_RANKED)) {
            for (Font font : List.of(ViewCanvas.FONT, GAME_WIDTH)) {
                for (int viewport : new int[] {140, 150, 160, 172, 185, 196, 208, 220}) {
                    Host host = new Host(events, 364, viewport, font);
                    host.draw(host.stage.height() + viewport % 3 * 50);
                    for (String text : List.of(RULES, SCREEN_RULES, HOW, RANKING_RULES, reward)) {
                        for (Rect line : paragraph(host.canvas, text)) {
                            assertTrue(line.bottom() <= viewport || line.y() >= viewport, line + " is cut at " + viewport + " in " + events);
                        }
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theRulesOfASmallPageCanBeScrolledIntoView(boolean newServer) {
        String rules = newServer ? SCREEN_RULES : RULES;
        HubPage page = HubPage.window(Tab.EVENTS, 480, 270).show(root(newServer ? forScreen(HUNT, SCREEN_TASK, SCREEN_RULES) : HUNT));
        assertEquals(new Rect(0, 0, 364, 172), page.visible());
        List<Rect> lines = paragraph(page.canvas(), rules);
        assertTrue(lines.size() > 1, page.canvas().joined());
        for (Rect line : lines) {
            assertTrue(line.bottom() <= 172 || line.y() >= 172, line + " is cut");
        }
        page.point(lines.getLast());
        page.click(EventStage.SUBMIT);
        assertEquals(List.of("event_submit:"), page.actions());
        assertEquals(rules, String.join(" ", page.canvas().tips.getFirst().lines()));
    }

    /** The lines that together read as this whole text; empty when it is not there. */
    private static List<Rect> paragraph(ViewCanvas canvas, String value) {
        for (int first = 0; first < canvas.texts.size(); first++) {
            String read = "";
            for (int next = first; next < canvas.texts.size() && value.startsWith(read + canvas.texts.get(next).value()); next++) {
                read += canvas.texts.get(next).value();
                if (read.equals(value)) {
                    return canvas.texts.subList(first, next + 1).stream().map(ViewCanvas.Text::area).toList();
                }
                read += " ";
            }
        }
        return List.of();
    }

    /** Adds what only newer servers send; an empty text is left out. */
    private static String forScreen(String events, String task, String rules) {
        String added = (task.isEmpty() ? "" : "\"screenTask\":\"" + task + "\",") + (rules.isEmpty() ? "" : "\"screenHow\":\"" + rules + "\",");
        return "{" + added + events.substring(1);
    }

    private static void assertAsksNothing(Host host) {
        List<String> words = new ArrayList<>(host.labels());
        host.hits.forEach(hit -> words.addAll(hit.tip()));
        words.add(host.canvas.joined());
        for (String asked : List.of("submit", "Hand in", "hand them in", "Hold or carry", "One of each", "Renamed", "Find ", "Each one counts", "Old text")) {
            assertTrue(words.stream().noneMatch(text -> text.contains(asked)), asked + " in " + words);
        }
        assertEquals(1, host.labels().stream().filter(EventStage.BAR::equals).count());
        host.hits.stream().filter(hit -> hit.action() != null).forEach(hit -> assertEquals(EventStage.BAR, hit.label()));
    }

    private static void assertControlsVisible(Host host, int viewport) {
        for (Control hit : host.hits) {
            boolean control = hit.label().equals(EventStage.SUBMIT) || hit.label().equals(EventStage.SEND) || hit.label().equals(EventStage.BAR);
            assertTrue(!control || hit.area().bottom() <= viewport, hit.label() + " ends at " + hit.area().bottom() + " of " + viewport
                    + " in " + host.canvas.joined());
        }
    }

    private static String event(String id, String title, String task, String unit, String more) {
        return """
                {"id":"%s","round":"1","title":"%s","remaining":522,"duration":600,"task":"%s","how":"%s","objective":"Old text",
                "score":20,"rank":2,"goalUnit":"%s","reached":false,"canSubmit":false,"canAnswer":false,"bossbar":true,%s,%s}"""
                .formatted(id, title, task, HOW, unit, ROWS, more);
    }

    private static String quiz(String id, String title, String task) {
        return event(id, title, task, "answer", "\"goal\":1,\"progress\":0").replace("\"canAnswer\":false", "\"canAnswer\":true")
                .replace("\"score\":20,\"rank\":2", "\"score\":0");
    }

    private static String points(String id, String title, String task, int progress, int goal) {
        return event(id, title, task, "points", "\"goal\":" + goal + ",\"progress\":" + progress);
    }

    /** A running event where most points wins, with what the server says about this player. */
    private static String ranking(String own) {
        return """
                {"id":"fishing_derby","round":"1","title":"Fishing Derby","mode":"ranking","remaining":312,"duration":600,
                "task":"Catch fish. Most points when the time is up wins.","how":"%s","objective":"Old text",%s,"scorers":7,
                "canAnswer":false,"canSubmit":false,"bossbar":true,%s}""".formatted(RANKING_RULES, own, PRIZES);
    }

    /** Without the picture of the event and what lives in its scene. */
    private static List<Item> rewardItems(Host host) {
        return host.canvas.stacks.stream().map(stack -> stack.stack().getItem())
                .filter(item -> item != Items.FISHING_ROD && !FISH.contains(item)).toList();
    }

    private static List<Rect> pictures(Host host, Set<Item> items) {
        return host.canvas.stacks.stream().filter(stack -> items.contains(stack.stack().getItem())).map(ViewCanvas.Stack::area).toList();
    }

    private static List<Rect> filled(Host host, int color) {
        return host.canvas.fills.stream().filter(fill -> fill.color() == color).map(ViewCanvas.Fill::area).toList();
    }

    private static boolean meets(Rect one, Rect other) {
        Rect shared = one.intersect(other);
        return shared.width() > 0 && shared.height() > 0;
    }

    private static String root(String events) {
        return "{\"events\":" + events + "}";
    }

    private record Control(Rect area, String label, List<String> tip, Runnable action) {
    }

    /** Draws only the stage, with the answer box that the page would have. */
    private static final class Host extends BetterUiScreen {
        private final AnswerBox answer = new AnswerBox();
        private final List<Control> hits = new ArrayList<>();
        private final List<String> actions = new ArrayList<>();
        private final int width;
        private final int viewport;
        private final Font glyphs;
        private JsonObject events;
        private EventStage stage;
        private ViewCanvas canvas;
        private Rect area;

        private Host(String events, int width, int viewport) {
            this(events, width, viewport, ViewCanvas.FONT);
        }

        private Host(String events, int width, int viewport, Font glyphs) {
            super(Tab.EVENTS);
            this.width = width;
            this.viewport = viewport;
            this.glyphs = glyphs;
            show(events);
        }

        private void show(String json) {
            events = JsonParser.parseString(json).getAsJsonObject();
            answer.sync(this, events);
            stage = new EventStage(this, events, width, viewport, answer);
            draw();
        }

        private void draw() {
            draw(stage.height());
        }

        private void draw(int height) {
            hits.clear();
            canvas = new ViewCanvas();
            area = new Rect(0, 0, width, height);
            stage.draw(this, area);
        }

        private void type(String text) {
            text.chars().forEach(character -> assertTrue(answer.charTyped((char) character, 0)));
        }

        private List<String> labels() {
            return hits.stream().map(Control::label).toList();
        }

        private Control hit(String label) {
            return hits.stream().filter(hit -> hit.label().equals(label)).findFirst().orElseThrow(() -> new AssertionError("No " + label + " in " + labels()));
        }

        private List<Rect> quads(int color) {
            return canvas.quads().stream().filter(quad -> quad.corners().getFirst().color() == color).map(ViewCanvas.Quad::area).toList();
        }

        /** What the list asks for, so without the picture of the event. */
        private List<Item> things() {
            return canvas.stacks.stream().filter(stack -> stack.area().width() < BIG_PICTURE).map(stack -> stack.stack().getItem()).toList();
        }

        @Override
        Font font() {
            return glyphs;
        }

        @Override
        GuiGraphics graphics() {
            return canvas;
        }

        @Override
        boolean pointed(Rect content) {
            return false;
        }

        @Override
        void hit(Rect content, String label, List<String> tip, Runnable onClick) {
            hits.add(new Control(content, label, tip, onClick));
        }

        @Override
        void action(String action, String arg) {
            actions.add(action + ":" + arg);
        }

        @Override
        public void text(String value, int x, int y, int maxWidth, int color) {
            assertTrue(font().width(value) <= maxWidth, "cut off: " + value);
            canvas.drawString(font(), value, x, y, color, false);
        }

        @Override
        void fill(int x, int y, int width, int height, int color) {
            canvas.fill(x, y, x + width, y + height, color);
        }

        @Override
        void widget(AbstractWidget widget) {
            widget.render(canvas, -1, -1, 0);
        }
    }

    private static int gameWidth(int character) {
        return "i.,:!'".indexOf(character) >= 0 ? 2 : character == 'l' ? 3 : "tI ".indexOf(character) >= 0 ? 4 : "fk".indexOf(character) >= 0 ? 5 : 6;
    }

    private static final class Glyphs extends FontSet {
        private final IntUnaryOperator width;

        private Glyphs(IntUnaryOperator width) {
            super(null, Style.DEFAULT_FONT);
            this.width = width;
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(width.applyAsInt(character));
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
