package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.senne.betterui.HomeView.Entry;
import com.senne.betterui.HomeView.Line;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class HomeViewTest {
    private static final String LIVE = "\"events\":{\"title\":\"Mining Rush\",\"remaining\":90}";
    private static final String QUESTION = "Which block do you place next to a bookshelf to read a book together with your friends?";
    private static final String QUIZ = "\"events\":{\"id\":\"trivia\",\"title\":\"Trivia\",\"remaining\":72,\"task\":\"" + QUESTION
            + "\",\"score\":0,\"goal\":1,\"progress\":0,\"goalUnit\":\"answer\",\"reached\":false,\"canSubmit\":false,\"canAnswer\":true}";
    private static final String DERBY = "\"events\":{\"id\":\"fishing_derby\",\"title\":\"Fishing Derby\",\"remaining\":300,\"task\":\"Catch fish\","
            + "\"score\":15,\"rank\":3,\"top\":[{\"name\":\"Ally\",\"value\":\"40\"}],\"goal\":50,\"progress\":15,\"goalUnit\":\"points\","
            + "\"reached\":false,\"canSubmit\":false,\"canAnswer\":false}";
    private static final String UPCOMING = "\"events\":{\"next\":600}";
    private static final String RTP = "\"rtp\":{\"dimensions\":[{\"id\":\"minecraft:overworld\",\"name\":\"Overworld\"}],\"cooldown\":0}";
    private static final String DAILY = """
            "level":12,"xp":120,"needed":480,"nextUnlock":"Sparkle trail","top":[{"name":"Ally","value":"Level 40"}],
            "claimed":true,"streak":4,"dailyXp":150,"dailyCap":600,"bonusPaid":false,"bonusXp":60,"challenges":[
            {"id":"mine","title":"Mine stone","icon":"minecraft:stone","progress":64,"target":64,"xp":35,"tracked":false},
            {"id":"craft","title":"Craft","icon":"minecraft:chest","progress":1,"target":8,"xp":30,"tracked":false,"rerollPrice":5000,"rerollLabel":"50 coins"},
            {"id":"catch","title":"Catch","icon":"minecraft:egg","progress":3,"target":10,"xp":40,"tracked":true,"rerollPrice":0}]""";

    private static final HubLayout HUB = HubLayout.of(1920, 1080);
    // The vanilla font is wider than the modern one, so what fits here fits in both.
    private static final StringSplitter SPLITTER = new StringSplitter((character, style) -> switch (character) {
        case 'i', '.', ',', ':', '\'' -> 2;
        case 'l' -> 3;
        case ' ', 't', 'I' -> 4;
        case 'f', 'k' -> 5;
        default -> 6;
    });
    private static final Font FONT = new Font(location -> null, false) {
        @Override
        public int width(String text) {
            return (int) Math.ceil(SPLITTER.stringWidth(text));
        }

        @Override
        public String plainSubstrByWidth(String text, int width) {
            return SPLITTER.plainHeadByWidth(text, width, Style.EMPTY);
        }

        @Override
        public StringSplitter getSplitter() {
            return SPLITTER;
        }
    };

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    static Stream<Arguments> screens() {
        int[][] windows = {{854, 480}, {1280, 960}, {1920, 1080}, {2560, 1440}, {3840, 2160}};
        Stream<Arguments> scaled = Stream.of(windows).flatMap(window -> IntStream.rangeClosed(1, 4)
                .mapToObj(scale -> arguments(Math.ceilDiv(window[0], scale), Math.ceilDiv(window[1], scale))));
        return Stream.concat(scaled, Stream.of(arguments(320, 240), arguments(160, 120)));
    }

    @Test
    void theLargestModalShowsTheFullDesignWithoutScrolling() {
        HubLayout screen = HubLayout.of(1920, 1080);
        HomeView.Layout layout = HomeView.Layout.of(screen.contentWidth(), screen.viewport().height());

        assertEquals(new Rect(0, 0, 220, 350), layout.stage());
        assertEquals(new Rect(230, 0, 430, 110), layout.hero());
        assertEquals(new Rect(230, 120, 210, 130), layout.today());
        assertEquals(new Rect(450, 120, 210, 130), layout.events());
        assertEquals(new Rect(230, 260, 430, 90), layout.progress());
        assertEquals(0, screen.maxScroll(layout.height()));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void sectionsStayInsideTheContentWithoutOverlap(int width, int height) {
        HubLayout screen = HubLayout.of(width, height);
        HomeView.Layout layout = HomeView.Layout.of(screen.contentWidth(), screen.viewport().height());
        List<Rect> sections = List.of(layout.stage(), layout.hero(), layout.today(), layout.events(), layout.progress());

        for (int i = 0; i < sections.size(); i++) {
            Rect section = sections.get(i);
            assertTrue(section.x() >= 0 && section.y() >= 0 && section.right() <= screen.contentWidth()
                    && section.bottom() <= layout.height(), section + " leaves the content");
            for (Rect other : sections.subList(i + 1, sections.size())) {
                assertTrue(gap(section, other) >= HomeView.GAP, section + " is too close to " + other);
            }
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void sectionsKeepRoomForTheirButtons(int width, int height) {
        HubLayout screen = HubLayout.of(width, height);
        HomeView.Layout layout = HomeView.Layout.of(screen.contentWidth(), screen.viewport().height());

        assertTrue(layout.stage().height() >= HomeView.MIN_TOP_HEIGHT);
        assertTrue(layout.hero().height() >= HomeView.MIN_HERO_HEIGHT);
        assertTrue(layout.today().height() >= HomeView.MIN_TILE_HEIGHT);
        assertEquals(layout.today().height(), layout.events().height());
        assertTrue(layout.progress().height() >= HomeView.COMPACT_PROGRESS_HEIGHT);
        assertTrue(Math.min(layout.today().width(), layout.events().width()) >= 125);
    }

    @Test
    void twoColumnsShrinkToTheVisibleHeightBeforeTheyScroll() {
        for (int height = HomeView.MIN_HEIGHT; height <= HomeView.HEIGHT; height++) {
            HomeView.Layout layout = HomeView.Layout.of(660, height);
            assertEquals(height, layout.height());
            assertEquals(height, layout.stage().height());
            assertTrue(layout.progress().height() >= HomeView.MIN_PROGRESS_HEIGHT, "progress is squeezed at " + height);
        }
        assertEquals(HomeView.HEIGHT, HomeView.Layout.of(660, 1000).height());
    }

    @Test
    void aShortScreenPutsTheStageBesideTheHeroAndProgress() {
        HubLayout screen = HubLayout.of(480, 270);
        HomeView.Layout layout = HomeView.Layout.of(screen.contentWidth(), screen.viewport().height());

        assertEquals(new Rect(0, 0, 145, 172), layout.stage());
        assertEquals(new Rect(155, 0, 209, 90), layout.hero());
        assertEquals(new Rect(155, 100, 209, 72), layout.progress());
        assertEquals(new Rect(0, 182, 177, 104), layout.today());
        assertEquals(new Rect(187, 182, 177, 104), layout.events());
    }

    @Test
    void aWiderShortScreenAlsoShowsWhereTheTilesStart() {
        HubLayout screen = HubLayout.of(640, 360);
        HomeView.Layout layout = HomeView.Layout.of(screen.contentWidth(), screen.viewport().height());

        assertEquals(new Rect(0, 0, 209, 210), layout.stage());
        assertEquals(new Rect(219, 0, 305, 110), layout.hero());
        assertEquals(new Rect(219, 120, 305, 90), layout.progress());
        assertEquals(new Rect(0, 220, 257, 104), layout.today());
        assertEquals(new Rect(267, 220, 257, 104), layout.events());
        assertTrue(layout.today().y() < screen.viewport().height());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"427, 240", "480, 270", "640, 360", "1920, 1080"})
    void stageHeroAndProgressNeedNoScrolling(int width, int height) {
        HubLayout screen = HubLayout.of(width, height);
        assertFirstScreen(HomeView.Layout.of(screen.contentWidth(), screen.viewport().height()), screen.viewport().height());
    }

    @Test
    void everySideBySideSizeKeepsTheMainActionsInView() {
        for (int width = HomeView.SIDE_BY_SIDE; width <= 660; width++) {
            for (int height = HomeView.MIN_TOP_HEIGHT; height <= HomeView.HEIGHT; height++) {
                assertFirstScreen(HomeView.Layout.of(width, height), height);
            }
        }
    }

    @Test
    void theNarrowestContentStacksTheSections() {
        HomeView.Layout layout = HomeView.Layout.of(HomeView.SIDE_BY_SIDE - 1, 200);
        List<Rect> sections = List.of(layout.stage(), layout.hero(), layout.today(), layout.events(), layout.progress());

        for (int i = 0; i < sections.size(); i++) {
            assertEquals(HomeView.SIDE_BY_SIDE - 1, sections.get(i).width());
            assertEquals(i == 0 ? 0 : sections.get(i - 1).bottom() + HomeView.GAP, sections.get(i).y());
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void theStageScrollsAlongWithTheContent(int width, int height) {
        HubLayout screen = HubLayout.of(width, height);
        Rect stage = HomeView.Layout.of(screen.contentWidth(), screen.viewport().height()).stage();

        for (int scroll : new int[] {0, 37}) {
            assertEquals(new Rect(screen.viewport().x(), screen.originY(scroll), stage.width(), stage.height()),
                    HomeView.stageArea(screen.viewport(), scroll));
        }
    }

    @Test
    void aLiveEventComesFirst() {
        HomeView.Hero hero = HomeView.hero(snapshot(LIVE, RTP));

        assertEquals("Live event", hero.label());
        assertEquals("Mining Rush", hero.title());
        assertEquals("", hero.task());
        assertEquals("1m 30s left", hero.detail());
        assertEquals("View event", hero.action());
        assertTrue(hero.enabled());
    }

    @Test
    void anOpenQuizAsksForAnAnswer() throws Exception {
        HomeView.Hero hero = HomeView.hero(snapshot(QUIZ, RTP));

        assertEquals("Trivia", hero.title());
        assertEquals(QUESTION, hero.task());
        assertEquals("Answer now", hero.action());
        assertEquals(Tab.EVENTS, tabAfterClicking(draw(snapshot(QUIZ, RTP), HUB), "Answer now"));
    }

    @Test
    void anAnsweredQuizAndOtherEventsAreOnlyViewed() {
        assertEquals("View event", HomeView.hero(snapshot(QUIZ.replace("\"canAnswer\":true", "\"canAnswer\":false"))).action());
        assertEquals("View event", HomeView.hero(snapshot(DERBY)).action());
        assertEquals("Catch fish", HomeView.hero(snapshot(DERBY)).task());
    }

    @Test
    void anOlderServerKeepsTheTimeUnderTheEventTitle() throws Exception {
        Drawn drawn = draw(snapshot(LIVE), HUB);

        int y = drawn.text("Live event").y();
        assertEquals(y + 13, drawn.text("Mining Rush").y());
        assertEquals(y + 24, drawn.text("1m 30s left").y());
    }

    @Test
    void theWholeTaskIsReadableOnALargeScreen() throws Exception {
        Drawn drawn = draw(snapshot(QUIZ), HUB);
        Rect hero = HomeView.Layout.of(HUB.contentWidth(), HUB.viewport().height()).hero();

        String shown = drawn.canvas().texts.stream().filter(text -> hero.contains(text.area().x(), text.area().y()) && !drawn.isLabel(text))
                .map(Text::value).collect(Collectors.joining(" "));
        assertTrue(shown.contains(QUESTION), shown);
        assertEquals(drawn.text("Live event").y(), drawn.text("1m 12s left").y());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void theTaskStaysAboveTheHeroButtonOnEveryScreen(int width, int height) throws Exception {
        HubLayout screen = HubLayout.of(width, height);
        Rect hero = HomeView.Layout.of(screen.contentWidth(), screen.viewport().height()).hero();
        Drawn drawn = draw(snapshot(QUIZ), screen);

        assertTrue(drawn.values().stream().anyMatch(value -> value.startsWith("Which block")), drawn.values().toString());
        for (Text text : drawn.canvas().texts) {
            Rect area = text.area();
            if (hero.contains(area.x(), area.y()) && !drawn.isLabel(text)) {
                assertTrue(area.right() <= hero.right() - 8 && area.bottom() <= hero.bottom() - 28, text + " leaves the hero");
            }
        }
    }

    @Test
    void randomTeleportComesBeforeAnUpcomingEvent() {
        HomeView.Hero hero = HomeView.hero(snapshot(UPCOMING, RTP));

        assertEquals("Explore Overworld", hero.title());
        assertEquals("Ready", hero.detail());
        assertEquals(UiPalette.TEXT, hero.detailColor());
        assertEquals("Teleport now", hero.action());
        assertTrue(hero.enabled());
    }

    @Test
    void aCooldownBlocksTheTeleport() {
        HomeView.Hero hero = HomeView.hero(snapshot(RTP.replace("\"cooldown\":0", "\"cooldown\":75")));

        assertEquals("Ready in 1m 15s", hero.detail());
        assertFalse(hero.enabled());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "`\"rtp\":{\"dimensions\":[],\"cooldown\":0}`",
        "`\"rtp\":{\"dimensions\":[{\"id\":\"\",\"name\":\"Overworld\"}],\"cooldown\":0}`"})
    void theNextEventReplacesAnUnusableTeleport(String rtp) {
        HomeView.Hero hero = HomeView.hero(snapshot(UPCOMING, rtp));

        assertEquals("No live event", hero.title());
        assertEquals("Next in 10m 0s", hero.detail());
        assertEquals("View events", hero.action());
    }

    @Test
    void anEmptySnapshotStillOffersOneAction() throws Exception {
        HomeView.Hero hero = HomeView.hero(new JsonObject());
        Drawn drawn = draw(new JsonObject(), HUB);

        assertEquals("Levels and leaderboards", hero.title());
        assertEquals("View progress", hero.action());
        assertTrue(hero.enabled());
        assertEquals(2, drawn.count("Not available on this server"), "Events and Leveling each say it once");
        assertFalse(drawn.labels().contains("Event BossBar") || drawn.labels().contains("View events"), drawn.labels().toString());
    }

    @Test
    void submittingAnItemIsOfferedOnlyDuringAnEventThatTakesItems() {
        assertEquals(List.of("Submit Event Item", "Event BossBar"), eventActions(snapshot(LIVE), false));
        assertEquals(List.of("Event BossBar"), eventActions(snapshot(LIVE.replace("}", ",\"canSubmit\":false}")), false));
        assertEquals(List.of("Event BossBar", "View events"), eventActions(snapshot(UPCOMING), false));
    }

    @Test
    void theEventCardOffersNothingTheHeroAlreadyDoes() {
        assertEquals(List.of("Event BossBar"), eventActions(snapshot(UPCOMING), true));
        assertEquals(List.of(), eventActions(new JsonObject(), true));
    }

    @Test
    void theRunningEventIsNamedOnce() throws Exception {
        Drawn drawn = draw(snapshot(LIVE.replace("}", ",\"score\":12,\"rank\":3,\"top\":[{\"name\":\"Ally\",\"value\":\"40\"}]}"), RTP), HUB);

        assertEquals(1, drawn.count("Mining Rush"));
        assertEquals(1, drawn.count("1m 30s left"));
        assertTrue(drawn.values().containsAll(List.of("Event standings", "Score: 12", "#3", "Top: Ally", "40")), drawn.values().toString());
    }

    @Test
    void theGoalReplacesTheRank() throws Exception {
        Drawn drawn = draw(snapshot(DERBY), HUB);

        assertTrue(drawn.values().containsAll(List.of("Event standings", "Score: 15", "15/50 points", "Top: Ally", "40")), drawn.values().toString());
        assertFalse(drawn.values().contains("#3"), drawn.values().toString());
        assertEquals(UiPalette.MUTED, drawn.color("15/50 points"));
    }

    @Test
    void aReachedGoalTurnsGreen() throws Exception {
        String reached = DERBY.replace("\"progress\":15", "\"progress\":65").replace("\"reached\":false", "\"reached\":true");

        assertEquals(UiPalette.GREEN, draw(snapshot(reached), HUB).color("65/50 points"));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void theGoalCountIsNeverCutOff(int width, int height) throws Exception {
        Drawn drawn = draw(snapshot(DERBY), HubLayout.of(width, height));

        assertEquals(1, drawn.count("15/50 points") + drawn.count("15/50"), drawn.values().toString());
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void theNextEventIsAnnouncedOnce(boolean teleport) throws Exception {
        Drawn drawn = draw(teleport ? snapshot(UPCOMING, RTP) : snapshot(UPCOMING), HUB);

        assertEquals(1, drawn.count("Next in 10m 0s"));
        assertEquals(1, drawn.count("View events"));
        assertTrue(drawn.labels().contains("Event BossBar"));
    }

    @Test
    void theHeroHoldsTheOnlyFilledButton() throws Exception {
        Drawn drawn = draw(snapshot(LIVE, RTP), HUB);
        Rect hero = HomeView.Layout.of(HUB.contentWidth(), HUB.viewport().height()).hero();
        Rect label = drawn.label("View event");

        List<Rect> filled = drawn.fills(UiPalette.CYAN);
        assertEquals(1, filled.size(), filled.toString());
        assertTrue(hero.contains(label.x(), label.y()) && filled.getFirst().contains(label.x(), label.y())
                && filled.getFirst().contains(label.right() - 1, label.bottom() - 1), label + " leaves " + filled);
        assertEquals(Tab.EVENTS, tabAfterClicking(drawn, "View event"));
    }

    @Test
    void aBlockedTeleportIsNotFilled() throws Exception {
        Drawn drawn = draw(snapshot(RTP.replace("\"cooldown\":0", "\"cooldown\":75")), HUB);

        assertTrue(drawn.labels().contains("Teleport now"));
        assertEquals(List.of(), drawn.fills(UiPalette.CYAN));
    }

    @Test
    void theBalanceIsLeftToTheShell() throws Exception {
        assertEquals(0, draw(snapshot("\"economy\":{\"balance\":\"52,150 coins\"}"), HUB).count("52,150 coins"));
    }

    @Test
    void theGoalCountsDownToTheNextLevel() {
        HomeView.Goal goal = HomeView.goal(leveling("\"level\":12,\"xp\":120,\"needed\":480"));

        assertEquals(new HomeView.Goal("Level 12", "Next: level 13", "360 XP to go", 0.25, UiPalette.CYAN, ""), goal);
    }

    @Test
    void theHighestLevelHasNoNextGoal() {
        HomeView.Goal goal = HomeView.goal(leveling("\"level\":100,\"xp\":0"));

        assertEquals(new HomeView.Goal("Level 100", "Max level reached", "", 1, UiPalette.GREEN, ""), goal);
    }

    @Test
    void missingLevelingHasNoGoal() {
        assertNull(HomeView.goal(null));
        assertNull(HomeView.goal(new JsonObject()));
    }

    @Test
    void theGoalNamesTheNextUnlock() {
        assertEquals("Sparkle trail", HomeView.goal(leveling(DAILY)).unlock());
    }

    @Test
    void todayShowsTheServerValuesWithTheTrackedChallengeFirst() {
        assertEquals(List.of(
                new Entry("", List.of(new Line("Login XP earned", UiPalette.GREEN, "Streak 4", UiPalette.MUTED))),
                new Entry("", List.of(new Line("Daily XP", UiPalette.TEXT, "150/600", UiPalette.MUTED))),
                new Entry("", List.of(new Line("Goals 1/3", UiPalette.TEXT, "Bonus +60 XP", UiPalette.MUTED))),
                new Entry("minecraft:egg", List.of(new Line("Catch", UiPalette.CYAN, "3/10", UiPalette.MUTED),
                        new Line("+40 XP, tracked", UiPalette.MUTED, "Free reroll", UiPalette.MUTED))),
                new Entry("minecraft:chest", List.of(new Line("Craft", UiPalette.TEXT, "1/8", UiPalette.MUTED))),
                new Entry("minecraft:stone", List.of(new Line("Mine stone", UiPalette.GREEN, "Done", UiPalette.GREEN)))),
                HomeView.todayEntries(leveling(DAILY)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "`\"claimed\":false,\"streak\":0`                | Login XP pending | Streak 0",
        "`\"streak\":1`                                  | ``               | Streak 1",
        "`\"dailyXp\":600,\"dailyCap\":600`              | Daily XP         | 600/600",
        "`\"dailyXp\":25`                                | Daily XP         | 25",
        "`\"bonusPaid\":true,\"bonusXp\":60`             | ``               | Bonus earned"})
    void aPartialSnapshotShowsOnlyWhatItKnows(String fields, String left, String right) {
        List<Entry> entries = HomeView.todayEntries(leveling(fields));

        assertEquals(1, entries.size());
        assertEquals(left, entries.getFirst().lines().getFirst().left());
        assertEquals(right, entries.getFirst().lines().getFirst().right());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "`,\"rerollPrice\":0`    | Free reroll",
        "`,\"rerollPrice\":5000,\"rerollLabel\":\"50 coins\"` | Reroll: 50 coins",
        "`,\"rerollPrice\":5000` | Paid reroll",
        "``                      | ``"})
    void theFirstOpenChallengeShowsItsRewardAndReroll(String price, String reroll) {
        List<Entry> entries = HomeView.todayEntries(leveling(
                "\"challenges\":[{\"title\":\"Craft\",\"progress\":0,\"target\":8,\"xp\":30" + price + "}]"));

        assertEquals(new Line("+30 XP", UiPalette.MUTED, reroll, UiPalette.MUTED), entries.getLast().lines().getLast());
    }

    @ParameterizedTest
    @CsvSource({"'', 0/3", "0, 1/3", "2, 1/3", "'0,1,2', 3/3"})
    void allBonusChoicesCountAsOneGoal(String done, String goals) {
        List<String> completed = List.of(done.split(","));
        String challenges = IntStream.range(0, 5).mapToObj(i -> "{\"title\":\"Goal\",\"progress\":"
                + (completed.contains(String.valueOf(i)) ? 5 : 1) + ",\"target\":5,\"bonus\":" + (i >= 2) + "}").collect(Collectors.joining(","));

        assertEquals("Goals " + goals, HomeView.todayEntries(leveling("\"challenges\":[" + challenges + "]")).getFirst().lines().getFirst().left());
    }

    @Test
    void aServerWithoutDailyValuesHasNoEntries() {
        assertEquals(List.of(), HomeView.todayEntries(null));
        assertEquals(List.of(), HomeView.todayEntries(leveling("\"level\":12,\"xp\":120,\"needed\":480")));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void theTrackedChallengeFitsAboveTheButtonsOnEveryScreen(int width, int height) throws Exception {
        HubLayout screen = HubLayout.of(width, height);
        Rect today = HomeView.Layout.of(screen.contentWidth(), screen.viewport().height()).today();
        Drawn drawn = draw(DAILY, screen);

        assertEquals(new Rect(today.x() + 8, today.y() + 54, 16, 16), drawn.canvas().icons.get("minecraft:egg"));
        assertTrue(drawn.values().containsAll(List.of("Login XP earned", "Streak 4", "150/600", "Goals 1/3", "Bonus +60 XP", "3/10",
                "Free reroll")),
                drawn.values().toString());
        int buttons = drawn.label("Today").y();
        for (Text text : drawn.canvas().texts) {
            Rect area = text.area();
            if (today.contains(area.x(), area.y()) && !drawn.isLabel(text)) {
                assertTrue(area.right() <= today.right() - 8 && area.y() + 11 <= buttons, text + " leaves the Today card");
            }
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"550, 450", "427, 240", "640, 480", "1920, 1080"})
    void theTodayButtonsNeverShortenTheirLabels(int width, int height) throws Exception {
        assertTrue(draw(DAILY, HubLayout.of(width, height)).labels().containsAll(List.of("Today", "Dailies", "Reward")));
    }

    @Test
    void aPaidRerollKeepsItsPriceOnANarrowCard() throws Exception {
        String challenge = "\"challenges\":[{\"title\":\"Craft\",\"progress\":0,\"target\":8,\"xp\":30,\"tracked\":true,"
                + "\"rerollPrice\":125050,\"rerollLabel\":\"1,250.50 coins\"}]";

        assertTrue(draw(challenge, HubLayout.of(427, 240)).values().contains("Reroll: 1,250.50 coins"));
    }

    @Test
    void theLargestTodayCardShowsEveryChallenge() throws Exception {
        assertEquals(List.of("minecraft:egg", "minecraft:chest", "minecraft:stone"),
                List.copyOf(draw(DAILY, HubLayout.of(1920, 1080)).canvas().icons.keySet()));
    }

    @Test
    void theProgressCardShowsTheNextUnlockAndKeepsTheLeader() throws Exception {
        Drawn drawn = draw(DAILY, HubLayout.of(1920, 1080));

        assertTrue(drawn.values().containsAll(List.of("Next: level 13", "Next unlock: Sparkle trail", "Top: Ally")), drawn.values().toString());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void theNextUnlockFitsAboveTheButtonsOnEveryScreen(int width, int height) throws Exception {
        HubLayout screen = HubLayout.of(width, height);
        Rect progress = HomeView.Layout.of(screen.contentWidth(), screen.viewport().height()).progress();
        Drawn drawn = draw(DAILY, screen);

        assertEquals(1, drawn.count("Next unlock: Sparkle trail"));
        int buttons = drawn.label("Progress").y();
        for (Text text : drawn.canvas().texts) {
            Rect area = text.area();
            if (progress.contains(area.x(), area.y()) && !drawn.isLabel(text)) {
                assertTrue(area.right() <= progress.right() - 8 && area.y() + 11 <= buttons, text + " leaves the progress card");
            }
        }
    }

    @Test
    void theLevelBarIsDrawnOnlyOnTheStage() throws Exception {
        Drawn drawn = draw(DAILY, HUB);
        Rect stage = HomeView.Layout.of(HUB.contentWidth(), HUB.viewport().height()).stage();

        List<Rect> tracks = drawn.fills(UiPalette.BACKDROP);
        assertEquals(1, tracks.size(), tracks.toString());
        assertTrue(stage.contains(tracks.getFirst().x(), tracks.getFirst().y()));
        assertTrue(drawn.values().containsAll(List.of("Level 12", "120/480 XP", "360 XP to go")), drawn.values().toString());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {"true | Today", "false | Today's overview"})
    void theTodayButtonOpensTheTodayTab(boolean daily, String label) throws Exception {
        Drawn drawn = draw(daily ? DAILY : "\"level\":12", HUB);

        assertEquals(Tab.TODAY, tabAfterClicking(drawn, label));
    }

    @Test
    void anOlderServerKeepsTheThreeFullButtons() throws Exception {
        Drawn drawn = draw("\"level\":12,\"xp\":120,\"needed\":480", HubLayout.of(1920, 1080));

        assertTrue(drawn.labels().containsAll(List.of("Today's overview", "Daily Challenges", "Daily Reward")));
        assertTrue(drawn.values().contains("Your daily goals"));
        assertEquals(Map.of(), drawn.canvas().icons);
    }

    @Test
    void theNameplateShowsTheTabListNameWithoutPlaytime() {
        assertEquals("[Miner] Ally", HomeView.name(Component.literal("[Miner] Ally 12h"), "[VIP] ", "Ally").getString());
        assertEquals("[Miner] Ally", HomeView.name(Component.literal("[Miner] Ally"), "[VIP] ", "Ally").getString());
        assertEquals("[VIP] Ally", HomeView.name(null, "[VIP] ", "Ally").getString());
    }

    private static void assertFirstScreen(HomeView.Layout layout, int visible) {
        for (Rect section : List.of(layout.stage(), layout.hero(), layout.progress())) {
            assertTrue(section.bottom() <= visible, section + " needs scrolling at height " + visible);
        }
    }

    private static int gap(Rect a, Rect b) {
        int horizontal = Math.max(a.x() - b.right(), b.x() - a.right());
        int vertical = Math.max(a.y() - b.bottom(), b.y() - a.bottom());
        return Math.max(horizontal, vertical);
    }

    private static Object tabAfterClicking(Drawn drawn, String label) throws ReflectiveOperationException {
        Rect button = HUB.toScreen(drawn.label(label), 0);
        List<BetterUiScreen.Hit> hits = ((List<?>) field(BetterUiScreen.class, "hits").get(drawn.screen())).stream()
                .map(BetterUiScreen.Hit.class::cast).toList();
        BetterUiScreen.hitAt(hits, button.x(), button.y()).orElseThrow().action().run();
        return field(BetterUiScreen.class, "tab").get(drawn.screen());
    }

    private static Drawn draw(String leveling, HubLayout layout) throws ReflectiveOperationException {
        return draw(snapshot("\"leveling\":{" + leveling + "}"), layout);
    }

    private static Drawn draw(JsonObject root, HubLayout layout) throws ReflectiveOperationException {
        BetterUiScreen screen = new BetterUiScreen(Tab.OVERVIEW);
        Canvas canvas = new Canvas();
        field(Screen.class, "font").set(screen, FONT);
        field(BetterUiScreen.class, "layout").set(screen, layout);
        field(BetterUiScreen.class, "graphics").set(screen, canvas);
        HomeView.draw(screen, root, layout.contentWidth(), layout.viewport().height());

        return new Drawn(screen, canvas);
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static List<String> eventActions(JsonObject root, boolean nextInHero) {
        return HomeView.eventActions(null, HubData.section(root, "events"), nextInHero).stream().map(HubContent.Action::label).toList();
    }

    private static JsonObject leveling(String fields) {
        return JsonParser.parseString("{" + fields + "}").getAsJsonObject();
    }

    private static JsonObject snapshot(String... sections) {
        return JsonParser.parseString("{" + String.join(",", sections) + "}").getAsJsonObject();
    }

    private record Text(String value, Rect area, int color) {}

    private record Fill(Rect area, int color) {}

    /** Home drawn by the real screen, in content coordinates. */
    private record Drawn(BetterUiScreen screen, Canvas canvas) {
        private List<String> values() {
            return canvas.texts.stream().map(Text::value).toList();
        }

        private long count(String value) {
            return values().stream().filter(value::equals).count();
        }

        private Rect text(String value) {
            return find(value).area();
        }

        private int color(String value) {
            return find(value).color();
        }

        private Text find(String value) {
            return canvas.texts.stream().filter(text -> text.value().equals(value)).findFirst().orElseThrow();
        }

        private List<Rect> fills(int color) {
            return canvas.fills.stream().filter(fill -> fill.color() == color).map(Fill::area).toList();
        }

        private boolean isLabel(Text text) {
            return canvas.buttons.stream().anyMatch(button -> button.contains(text.area().x(), text.area().y()));
        }

        private List<String> labels() {
            return canvas.texts.stream().filter(this::isLabel).map(Text::value).toList();
        }

        private Rect label(String label) {
            return canvas.texts.stream().filter(text -> isLabel(text) && text.value().equals(label)).findFirst().orElseThrow().area();
        }
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Text> texts = new ArrayList<>();
        private final List<Rect> buttons = new ArrayList<>();
        private final List<Fill> fills = new ArrayList<>();
        private final Map<String, Rect> icons = new LinkedHashMap<>();

        private Canvas() {
            super(Minecraft.getInstance(), null);
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            texts.add(new Text(text, new Rect(x, y, font.width(text), 8), color));
            return x + font.width(text);
        }

        @Override
        public void fill(int left, int top, int right, int bottom, int color) {
            fills.add(new Fill(new Rect(left, top, right - left, bottom - top), color));
            if (bottom - top == 20) {
                buttons.add(new Rect(left, top, right - left, 20));
            }
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
            Matrix4f pose = pose().last().pose();
            int size = Math.round(16 * pose.m00());
            icons.put(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), new Rect(Math.round(pose.m30()), Math.round(pose.m31()), size, size));
        }
    }
}
