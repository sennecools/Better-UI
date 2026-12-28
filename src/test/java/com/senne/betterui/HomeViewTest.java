package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.senne.betterui.HomeView.Layout;
import com.senne.betterui.HomeView.Quest;
import com.senne.betterui.HomeView.Stop;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

class HomeViewTest {
    private static final String LIVE = "\"events\":{\"title\":\"Mining Rush\",\"remaining\":90}";
    private static final String QUESTION = "Which block do you place next to a bookshelf to read a book together with your friends?";
    private static final String QUIZ = "\"events\":{\"id\":\"trivia\",\"title\":\"Trivia\",\"remaining\":72,\"duration\":120,\"task\":\"" + QUESTION
            + "\",\"goal\":1,\"progress\":0,\"goalUnit\":\"answer\",\"canAnswer\":true}";
    private static final String HUNT = """
            "events":{"id":"scavenger_hunt","title":"Scavenger Hunt","remaining":862,"duration":1200,"task":"Find the 5 items, then use /event submit",
            "canAnswer":false,"steps":[{"name":"Carved Pumpkin","done":true},{"name":"Quartz","done":true},{"name":"Red Mushroom","done":false},
            {"name":"Pufferfish","done":false},{"name":"Some Unknown Thing","done":false}]}""";
    private static final String BOUNTY = """
            "events":{"id":"variety_mob_bounty","title":"Variety Mob Bounty","remaining":1800,"duration":1800,"steps":[{"name":"Zombie","done":false},
            {"name":"Not A Name","kind":"entity","id":"minecraft:creeper","done":true}]}""";
    private static final String TO_CATCH = "Catch fish. Most points when the time is up wins.";
    private static final String OWN = "\"score\":30,\"rank\":4";
    private static final String RANKING = """
            "events":{"id":"fishing_derby","title":"Fishing Derby","mode":"ranking","remaining":312,"duration":600,"task":"%s",%s,
            "ahead":{"place":3,"points":16},"scorers":7,"top":[{"name":"Player01","value":"85"}],"canAnswer":false,"canSubmit":false,
            "partReward":"25 coins","lastTitle":"Battle Blitz","lastMode":"ranking","lastRank":1,"lastScore":95}""".formatted(TO_CATCH, OWN);
    private static final String UNSCORED = RANKING.replace(OWN, "\"score\":0");
    private static final String UPCOMING = """
            "events":{"next":600,"types":[{"name":"Trivia","id":"trivia","about":"Type the answer."},{"name":"Fishing Derby","id":"fishing_derby"}]}""";
    private static final String RTP = "\"rtp\":{\"dimensions\":[{\"id\":\"minecraft:overworld\",\"name\":\"Overworld\"}],\"cooldown\":0}";
    private static final String WAITING = RTP.replace("\"cooldown\":0", "\"cooldown\":75");
    private static final String FREE = priced(RTP, "{\"amount\":0}");
    private static final String PAID = priced(RTP, "{\"amount\":250}");
    private static final String CHALLENGES = """
            "challenges":[{"title":"Collect 128 Wheat","icon":"minecraft:chest","progress":100,"target":128,"xp":50,"coins":"75 coins","difficulty":"Medium"},
            {"title":"Craft 4 Enchanting Tables","icon":"minecraft:crafting_table","progress":4,"target":4,"xp":90},
            {"title":"Mine 2560 Deepslate or Tuff","icon":"minecraft:stone","progress":640,"target":2560,"xp":160,"tracked":true},
            {"title":"Defeat 25 Creepers","bonus":true,"icon":"minecraft:zombie_head","progress":17,"target":25,"xp":100}]""";
    private static final String LEVEL = "\"level\":64,\"xp\":2170,\"needed\":2301";
    private static final String OLD = LEVEL + ",\"nextUnlock\":\"Level 65: Unbroken, 650 coins\"," + CHALLENGES;
    private static final String NEW = OLD.replace("\"title\":\"Mine 2560 Deepslate or Tuff\"",
            "\"title\":\"Mine 2560 Deepslate or Tuff\",\"subjects\":[{\"kind\":\"block\",\"id\":\"minecraft:tuff\"}]") + """
            ,"milestones":[{"level":65,"rewards":["Unbroken","650 coins"]},{"level":70,"rewards":["700 coins"]},{"level":75,"rewards":[]},
            {"level":80,"rewards":["+2 claim chunks","Sky Walker","900 coins"]}]""";
    private static final String LONG = "The Extraordinarily Long Name Of Something That Never Ends And Then Continues";
    private static final String EXTREME = """
            "rtp":{"dimensions":[{"id":"some_mod:%1$s","name":"%2$s"}],"cooldown":360000},"events":{"next":360000},"leveling":{"level":1234567,"xp":1,
            "needed":999999999,"nextUnlock":"%2$s","challenges":[{"title":"%2$s","progress":1234567,"target":99999999,"tracked":true,"coins":"%2$s"},
            {"title":"Averyveryverylongwordwithoutanyspacesinsideofit","progress":-5,"target":0,"bonus":true},{},{"title":"Four"},{"title":"Five"}]}"""
            .formatted(LONG.toLowerCase().replace(' ', '_'), LONG);
    private static final String MALFORMED = """
            {"rtp":[],"economy":7,"events":{"title":"Odd","duration":"x","remaining":"y","steps":[1,{"name":""},{"name":"Bread","kind":"block","id":":::"}]},
            "leveling":{"level":3,"xp":9,"needed":-1,"nextUnlock":[],"milestones":[{},{"level":-4,"rewards":["No"]}],"challenges":[null,"x",{"target":"many"},
            {"title":"Half","progress":"some","target":8,"subjects":[{"kind":"item","id":"nothing:here"}]}]}}""";
    private static final int SKY = 0xFF142F3F;
    private static final String LONG_HUNT = HUNT.replace("Scavenger Hunt", LONG).replace("Quartz", LONG);

    private static final Font MODERN = new Font(id -> new Glyphs(), false);
    private static final List<String> SPOKEN = new ArrayList<>();

    @BeforeAll
    static void startClient() throws Exception {
        HubPage.startClient();
        Unsafe unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        field(Minecraft.class, "narrator").set(Minecraft.getInstance(), unsafe.allocateInstance(Narrator.class));
    }

    @AfterAll
    static void stopClient() throws Exception {
        topBar(HeaderStats.EMPTY);
        field(ParticleSprites.class, "index").set(null, null);
        HubPage.stopClient();
    }

    @BeforeEach
    void reset() throws Exception {
        SPOKEN.clear();
        field(ParticleSprites.class, "index").set(null, Map.of());
        topBar(new HeaderStats("2,500 coins", "Lv. 64", ""));
    }

    static Stream<Arguments> screens() {
        int[][] windows = {{854, 480}, {1280, 960}, {1920, 1080}, {2560, 1440}, {3840, 2160}};
        Stream<Arguments> scaled = Stream.of(windows).flatMap(window -> IntStream.rangeClosed(1, 4)
                .mapToObj(scale -> arguments(Math.ceilDiv(window[0], scale), Math.ceilDiv(window[1], scale))));
        return Stream.concat(scaled, Stream.of(arguments(667, 393), arguments(600, 340), arguments(480, 270), arguments(320, 240), arguments(160, 120)));
    }

    static Stream<Arguments> pages() {
        return screens().flatMap(screen -> Stream.of(root(leveling(OLD), RTP), root(leveling(NEW), HUNT), root(leveling(OLD), QUIZ), root(leveling(NEW), UPCOMING),
                root(leveling(LEVEL), LIVE), root(leveling("\"level\":100,\"xp\":0"), BOUNTY), "{}", "{" + EXTREME + "}", MALFORMED, root(leveling(OLD), LONG_HUNT),
                root(leveling(NEW), RANKING), root(leveling(OLD), UNSCORED), root(leveling(OLD), PAID))
                .map(json -> arguments(screen.get()[0], screen.get()[1], json)));
    }

    @Test
    void theOwnersWindowFollowsTheSketchWithoutScrolling() {
        HubLayout screen = HubLayout.of(960, 540);
        Layout layout = Layout.of(screen.contentWidth(), screen.viewport().height());

        assertEquals(new Rect(0, 0, 216, 350), layout.stage());
        assertEquals(new Rect(226, 0, 434, 115), layout.hero());
        assertEquals(new Rect(226, 121, 434, 115), layout.today());
        assertEquals(new Rect(226, 242, 434, 108), layout.road());
        assertEquals(0, screen.maxScroll(layout.height()));
    }

    @Test
    void aWindowOf667By393AlsoShowsEverythingAtOnce() {
        HubLayout screen = HubLayout.of(667, 393);
        Layout layout = Layout.of(screen.contentWidth(), screen.viewport().height());

        assertEquals(0, screen.maxScroll(layout.height()));
        assertTrue(layout.hero().width() >= 300, layout.toString());
    }

    @Test
    void sectionsStayInsideTheContentWithoutOverlap() {
        for (int width = HubLayout.MIN_CONTENT_WIDTH; width <= 660; width++) {
            for (int height = 60; height <= HomeView.HEIGHT; height += 5) {
                Layout layout = Layout.of(width, height);
                List<Rect> sections = List.of(layout.stage(), layout.hero(), layout.today(), layout.road());
                for (int i = 0; i < sections.size(); i++) {
                    Rect section = sections.get(i);
                    assertTrue(section.x() >= 0 && section.y() >= 0 && section.right() <= width && section.bottom() <= layout.height(), section + " leaves " + layout);
                    for (Rect other : sections.subList(i + 1, sections.size())) {
                        assertTrue(gap(section, other) >= HomeView.ROW_GAP, section + " is too close to " + other);
                    }
                }
                assertTrue(layout.stage().height() >= HomeView.MIN_TOP_HEIGHT && layout.hero().height() >= HomeView.MIN_HERO_HEIGHT
                        && layout.today().height() >= HomeView.MIN_TODAY_HEIGHT && layout.road().height() >= HomeView.MIN_ROAD_HEIGHT, layout.toString());
            }
        }
    }

    @Test
    void theHeroPartsNeverTouchEachOther() {
        for (int width = HubLayout.MIN_CONTENT_WIDTH; width <= 660; width++) {
            for (int height = 60; height <= HomeView.HEIGHT; height += 5) {
                Rect hero = Layout.of(width, height).hero();
                HomeView.Banner banner = HomeView.Banner.of(hero);
                List<Rect> parts = List.of(banner.label(), banner.title(), banner.middle(), banner.ring(), banner.button());
                for (int i = 0; i < parts.size(); i++) {
                    Rect part = parts.get(i);
                    assertEquals(part, part.intersect(hero), part + " leaves " + hero);
                    for (Rect other : parts.subList(i + 1, parts.size())) {
                        assertTrue(gap(part, other) >= 0, part + " covers " + other + " in " + hero);
                    }
                }
                assertTrue(banner.middle().height() >= 18 && banner.middle().width() >= 60, banner.toString());
            }
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"427, 240", "480, 270", "640, 360", "667, 393", "960, 540"})
    void theStageAndHeroNeedNoScrolling(int width, int height) {
        HubLayout screen = HubLayout.of(width, height);
        Layout layout = Layout.of(screen.contentWidth(), screen.viewport().height());

        assertTrue(Math.max(layout.stage().bottom(), layout.hero().bottom()) <= screen.viewport().height(), layout.toString());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void theStageScrollsAlongWithTheContent(int width, int height) {
        HubLayout screen = HubLayout.of(width, height);
        Rect stage = Layout.of(screen.contentWidth(), screen.viewport().height()).stage();

        for (int scroll : new int[] {0, 37}) {
            assertEquals(new Rect(screen.viewport().x(), screen.originY(scroll), stage.width(), stage.height()), HomeView.stageArea(screen.viewport(), scroll));
        }
    }

    @ParameterizedTest(name = "{0}x{1} {2}")
    @MethodSource("pages")
    void nothingOverlapsOrLeavesThePageOnAnyScreen(int width, int height, String json) {
        HubPage page = HubPage.window(Tab.OVERVIEW, width, height).show(json);

        page.canvas().assertInside(page.content());
        page.canvas().assertTextsApart();
        for (HubPage.Target target : page.targets()) {
            assertEquals(target.area(), target.area().intersect(page.content()), target + " leaves the page");
            assertFalse(target.label().isBlank(), target + " has no name");
        }
    }

    @ParameterizedTest(name = "{0}x{1} {2}")
    @MethodSource("pages")
    void everyTargetCanBeReachedByMouse(int width, int height, String json) {
        HubPage page = HubPage.window(Tab.OVERVIEW, width, height).show(json);

        for (HubPage.Target target : page.targets()) {
            // The smallest window cuts off the right side of every tab.
            if (target.area().x() + target.area().width() / 2 >= page.visible().right()) {
                assertEquals(160, width, target + " is out of reach");
                continue;
            }
            page.point(target.area());
            assertEquals(target.label(), page.hovered().orElseThrow().label());
        }
    }

    @Test
    void aLiveEventComesFirst() {
        HomeView.Hero hero = HomeView.hero(snapshot(LIVE, RTP));

        assertEquals("LIVE NOW", hero.label());
        assertEquals("Mining Rush", hero.title());
        assertEquals("View event", hero.action());
        assertTrue(hero.enabled());
    }

    @Test
    void theItemsToBringShowWhichOnesAreDone() {
        HubPage page = page(leveling(OLD), HUNT);
        ViewCanvas canvas = page.canvas();

        assertTrue(canvas.shows("LIVE NOW") && canvas.shows("Scavenger Hunt") && canvas.shows("14:22") && canvas.shows("time left"), canvas.joined());
        assertTrue(items(page).containsAll(List.of(Items.CARVED_PUMPKIN, Items.QUARTZ, Items.RED_MUSHROOM, Items.PUFFERFISH)), items(page).toString());
        assertTrue(canvas.shows("?"), "An item without a picture is not hidden");
        Rect hero = Layout.of(660, 350).hero();
        assertEquals(2, canvas.icons(ShopArt.Icon.CHECK).stream().filter(icon -> hero.contains(icon.x(), icon.y())).count());
        assertEquals(List.of("Carved Pumpkin", "Done"), page.target("Step 1 of 5").orElseThrow().tip());
        assertEquals(List.of("Some Unknown Thing", "Still to do"), page.target("Step 5 of 5").orElseThrow().tip());
        assertEquals(List.of("14m 22s left"), page.target("Time left").orElseThrow().tip());
    }

    @Test
    void aMobListShowsTheMobs() {
        assertTrue(items(page(BOUNTY)).containsAll(List.of(Items.ZOMBIE_HEAD, Items.CREEPER_HEAD)));
    }

    @Test
    void anOpenQuizShowsTheWholeQuestionAndAsksForAnAnswer() {
        HubPage page = page(QUIZ, RTP);

        assertTrue(page.canvas().joined().contains("Which block do you place next to a bookshelf"), page.canvas().joined());
        assertEquals(QUESTION, page.canvas().texts.stream().map(ViewCanvas.Text::value).filter(line -> QUESTION.contains(line)).collect(Collectors.joining(" ")));
        assertEquals(List.of(), page.target(QUESTION).orElseThrow().tip());
        page.click("Answer now");
        assertEquals(Tab.EVENTS, page.tab());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @MethodSource("screens")
    void aQuestionThatDoesNotFitIsInTheTooltip(int width, int height) {
        HubPage page = HubPage.window(Tab.OVERVIEW, width, height).show(root(QUIZ));

        boolean cut = page.canvas().texts.stream().anyMatch(text -> text.value().endsWith("..."));
        assertEquals(cut ? QUESTION : "", String.join(" ", page.target(QUESTION).orElseThrow().tip()));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "\"score\":85,\"rank\":1|85 points|1st place|true",
            "\"score\":1,\"rank\":3|1 point|3rd place|true",
            "\"score\":30,\"rank\":4|30 points|4th place|false",
            "\"score\":12345,\"rank\":12|12.3k points|12th place|false"})
    void aRankingShowsThePointsAndPlaceOfThePlayer(String own, String points, String place, boolean podium) {
        HubPage page = page(RANKING.replace(OWN, own));

        assertEquals(Set.of("LIVE NOW", "Fishing Derby", "5:12", "time left", points, place, "View event"), heroTexts(page));
        assertEquals(UiPalette.TEXT, page.canvas().color(points));
        assertEquals(podium ? UiPalette.GOLD : UiPalette.TEXT, page.canvas().color(place));
        HubPage.Target standing = page.target(points + ", " + place).orElseThrow();
        assertEquals(TO_CATCH, String.join(" ", standing.tip()));
        page.click(standing);
        assertEquals(Tab.EVENTS, page.tab());
    }

    @Test
    void aPlayerWithoutPointsHasNoPlaceYet() {
        HubPage page = page(UNSCORED);

        assertEquals(Set.of("LIVE NOW", "Fishing Derby", "5:12", "time left", "No points yet", "View event"), heroTexts(page));
        assertEquals(TO_CATCH, String.join(" ", page.target("No points yet").orElseThrow().tip()));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(delimiter = '|', value = {
            "\"score\":30|30 points",
            "\"rank\":4|4th place",
            "\"score\":\"x\",\"rank\":0|" + TO_CATCH})
    void aStandingIsNeverGuessed(String own, String label) {
        HubPage page = page(RANKING.replace(OWN, own));

        assertTrue(page.target(label).isPresent(), page.targets().toString());
        assertFalse(page.canvas().shows("1st place") || page.canvas().shows("95 points"), page.canvas().joined());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\"mode\":\"finish\",", "\"mode\":\"answer\","})
    void onlyARankingShowsAStanding(String mode) {
        HubPage page = page(RANKING.replace("\"mode\":\"ranking\",", mode));

        assertTrue(page.target(TO_CATCH).isPresent(), page.targets().toString());
        assertFalse(page.canvas().shows("30 points") || page.canvas().shows("4th place"), page.canvas().joined());
    }

    static Stream<Arguments> rankings() {
        return Stream.of(new int[] {660, 350}, new int[] {551, 271}, new int[] {524, 238}, new int[] {364, 172})
                .flatMap(size -> Stream.of(true, false).map(modern -> arguments(size[0], size[1], modern)));
    }

    @ParameterizedTest(name = "{0}x{1}, modern font: {2}")
    @MethodSource("rankings")
    void aStandingIsWholeAndInViewWithItsButton(int width, int height, boolean modern) throws Exception {
        for (String events : List.of(RANKING, UNSCORED)) {
            HubPage page = open(width, height, modern).show(root(leveling(NEW), events));
            List<String> own = events.equals(RANKING) ? List.of("30 points", "4th place") : List.of("No points yet");
            Rect hero = Layout.of(width, height).hero();
            HomeView.Banner banner = HomeView.Banner.of(hero);

            assertEquals(modern ? 5 : 6, page.font().width("m"));
            assertTrue(hero.bottom() <= height, hero.toString());
            for (String text : own) {
                assertTrue(holds(banner.middle(), page.canvas().text(text).area()), text + " in " + banner);
            }
            assertTrue(page.target(String.join(", ", own)).isPresent(), page.targets().toString());
            assertEquals(banner.button(), page.target("View event").orElseThrow().area());
            page.canvas().assertInside(page.content());
            page.canvas().assertTextsApart();
        }
    }

    @Test
    void aNarrowStandingKeepsItsNumbers() {
        HubPage page = HubPage.of(Tab.OVERVIEW, 300, 200).show(root(RANKING.replace(OWN, "\"score\":1234,\"rank\":4")));

        assertTrue(page.canvas().shows("1,234") && page.canvas().shows("4th place"), page.canvas().joined());
        assertTrue(page.target("1,234 points, 4th place").isPresent(), page.targets().toString());
    }

    @Test
    void anOlderServerHasATimeWithoutARing() {
        HubPage page = page(LIVE);

        assertTrue(page.canvas().shows("1m 30s left"));
        assertTrue(page.target("Time left").isEmpty());
        assertTrue(items(page).contains(Items.FIREWORK_ROCKET));
    }

    @Test
    void anEventThatJustEndedStaysReadable() {
        HubPage page = page(HUNT.replace("\"remaining\":862", "\"remaining\":0"));

        assertTrue(page.canvas().shows("0:00"));
        assertEquals("View event", page.target("View event").orElseThrow().label());
    }

    @Test
    void randomTeleportComesBeforeAnUpcomingEventAndStillNamesIt() {
        HubPage page = page(UPCOMING, RTP);

        assertTrue(page.canvas().shows("Explore Overworld") && page.canvas().shows("Ready") && page.canvas().shows("Next event in 10m 0s"), page.canvas().joined());
        assertTrue(items(page).contains(Items.ENDER_PEARL));
        page.click("Teleport now");
        assertEquals(List.of("rtp:minecraft:overworld"), page.actions());
    }

    @Test
    void aCooldownBlocksTheTeleportAndSaysWhy() {
        HubPage page = page(WAITING);

        assertTrue(page.canvas().shows("Ready in 1m 15s") && page.canvas().shows("Teleport now"));
        assertFalse(HomeView.hero(snapshot(WAITING)).enabled());
        assertEquals(List.of("Explore Overworld", "Ready in 1m 15s"), page.target("Teleport now").orElseThrow().tip());
        page.press(InputConstants.KEY_DOWN);
        assertEquals("Teleport now. Explore Overworld. Ready in 1m 15s", SPOKEN.getLast());
    }

    @Test
    void aFreeTeleportStartsRightAway() {
        HubPage page = page(UPCOMING, FREE);

        assertTrue(page.target("Check price").isEmpty());
        assertEquals(List.of("Explore Overworld", "Ready", "Next event in 10m 0s"), page.target("Teleport now").orElseThrow().tip());
        page.click("Teleport now");
        assertEquals(List.of("rtp:minecraft:overworld"), page.actions());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"amount\":250}", "{\"amount\":1}", "{}", "null", "{\"amount\":null}", "{\"amount\":\"0\"}", "{\"amount\":\"free\"}",
        "{\"amount\":false}", "{\"amount\":-1}", "{\"amount\":0.5}", "{\"amount\":1e-400}", "{\"amount\":[0]}", "{\"amount\":{}}", "{\"price\":0}",
        "0", "\"0\"", "false", "[]"})
    void aPriceThatIsNotSurelyFreeIsShownInTheMenuFirst(String price) {
        HubPage page = page(UPCOMING, priced(RTP, price));

        assertTrue(page.target("Teleport now").isEmpty());
        assertTrue(page.canvas().shows("Explore Overworld") && page.canvas().shows("Ready") && page.canvas().shows("Next event in 10m 0s"), page.canvas().joined());
        assertEquals(List.of("Explore Overworld", "Ready", "Next event in 10m 0s"), page.target("Check price").orElseThrow().tip());
        page.click("Check price");
        assertEquals(List.of("menu:rtp_picker"), page.actions());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {"`{\"amount\":0}`|Teleport now", "`{\"amount\":250}`|Check price", "{}|Check price", "null|Check price"})
    void aCooldownBlocksTheButtonAtEveryPrice(String price, String button) {
        String waiting = priced(WAITING, price);
        HubPage page = page(waiting);

        assertFalse(HomeView.hero(snapshot(waiting)).enabled());
        assertEquals(List.of("Explore Overworld", "Ready in 1m 15s"), page.target(button).orElseThrow().tip());
        page.press(InputConstants.KEY_DOWN);
        assertEquals(button + ". Explore Overworld. Ready in 1m 15s", SPOKEN.getLast());
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of(), page.actions());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "`\"rtp\":{\"dimensions\":[],\"cooldown\":0}`",
        "`\"rtp\":{\"dimensions\":[{\"id\":\"\",\"name\":\"Overworld\"}],\"cooldown\":0}`"})
    void theNextEventReplacesAnUnusableTeleport(String rtp) {
        HubPage page = page(UPCOMING, rtp);

        assertTrue(page.canvas().shows("Next event in 10m 0s"));
        assertEquals(List.of("Trivia", "Type the answer."), page.target("Event 1 of 2").orElseThrow().tip());
        assertEquals(List.of("Fishing Derby"), page.target("Event 2 of 2").orElseThrow().tip());
        page.click("View events");
        assertEquals(Tab.EVENTS, page.tab());
    }

    @Test
    void anUnknownNextEventIsNotInvented() {
        assertEquals("No live event", HomeView.hero(snapshot("\"events\":{}")).title());
    }

    @Test
    void anEmptySnapshotStillOffersAWay() {
        HubPage page = HubPage.of(Tab.OVERVIEW, 660, 350).show("{}");

        assertTrue(page.canvas().shows("Levels and leaderboards") && page.canvas().shows("Not available on this server"), page.canvas().joined());
        assertTrue(page.target("Level 0").isEmpty());
        page.click("View progress");
        assertEquals(Tab.PROGRESS, page.tab());
    }

    @Test
    void theBadgesAndBarShowTheWayToTheNextLevel() {
        HubPage page = page(leveling(OLD));

        assertTrue(page.canvas().shows("64") && page.canvas().shows("65") && page.canvas().shows("131 XP to go"), page.canvas().joined());
        assertEquals(List.of("2,170/2,301 XP", "131 XP to level 65"), page.target("Level 64").orElseThrow().tip());
        page.click("Level 64");
        assertEquals(Tab.PROGRESS, page.tab());
    }

    @Test
    void unfinishedLevelProgressDoesNotRoundToCompletion() {
        HubPage page = page(leveling("\"level\":64,\"xp\":12460,\"needed\":12500"));

        assertEquals(List.of("12,460/12,500 XP", "40 XP to level 65"), page.target("Level 64").orElseThrow().tip());
    }

    @Test
    void theHighestLevelHasNoNextBadge() {
        HubPage page = page(leveling("\"level\":100,\"xp\":0"));

        assertTrue(page.canvas().shows("Highest level reached") && page.canvas().shows("Max level"), page.canvas().joined());
        assertFalse(page.canvas().shows("101"));
        assertEquals(1, HomeView.goal(object("\"level\":100,\"xp\":0")).fraction());
    }

    @Test
    void missingLevelingHasNoGoal() {
        assertNull(HomeView.goal(null));
        assertNull(HomeView.goal(new JsonObject()));
    }

    @Test
    void theWardrobeOpensOnlyWhereTheServerHasIt() {
        HubPage page = page(leveling(OLD));
        page.click("Wardrobe");
        assertEquals(List.of("menu:wardrobe"), page.actions());

        page.offer(Actions.Menu.SHOP);
        assertTrue(page.target("Wardrobe").isEmpty());
        assertTrue(page.canvas().shows("Wardrobe"));
    }

    @Test
    void thePinnedChallengeComesFirstAndADoneOneLast() {
        assertEquals(List.of("Mine 2560 Deepslate or Tuff", "Collect 128 Wheat", "Defeat 25 Creepers", "Craft 4 Enchanting Tables"),
                HomeView.quests(object(OLD)).stream().map(Quest::title).toList());
    }

    @Test
    void theRingsShowTheThingWithItsProgress() {
        HubPage page = page(leveling(OLD));
        ViewCanvas canvas = page.canvas();

        assertTrue(canvas.shows("Your challenges today") && canvas.shows("1 of 4 done") && canvas.shows("+1 more"), canvas.joined());
        assertTrue(canvas.shows("640/2,560") && canvas.shows("Collect Wheat") && canvas.shows("100/128") && canvas.shows("Defeat Creepers"), canvas.joined());
        assertTrue(items(page).containsAll(List.of(Items.STONE, Items.WHEAT, Items.CREEPER_HEAD)), items(page).toString());
        assertEquals(1, canvas.icons(ShopArt.Icon.PIN).size());
        assertEquals(List.of("100 of 128", "+50 XP, 75 coins", "Medium"), page.target("Collect 128 Wheat").orElseThrow().tip());
        assertEquals(List.of("17 of 25", "+100 XP", "Bonus"), page.target("Defeat 25 Creepers").orElseThrow().tip());
    }

    @Test
    void aNewerServerNamesTheExactThing() {
        assertTrue(items(page(leveling(NEW))).contains(Items.TUFF));
    }

    @Test
    void aDoneChallengeIsGreen() {
        ViewCanvas canvas = page(leveling("\"challenges\":[{\"title\":\"Bake 16 Bread\",\"progress\":16,\"target\":16}]")).canvas();

        assertTrue(canvas.shows("Bake Bread") && canvas.shows("All done"));
        assertEquals(UiPalette.GREEN, canvas.color("Bake Bread"));
        assertEquals(UiPalette.GREEN, canvas.color("Done"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Craft 4 Enchanting Tables | 4 | Craft Enchanting Tables; Enchanting Tables",
        "Travel 5,000 Blocks | 5000 | Travel Blocks; Blocks",
        "Use 3 Portals | 5 | Use 3 Portals",
        "Win an event | 1 | Win an event"})
    void aTitleOnlyLosesTheNumberOfItsProgress(String title, int target, String titles) {
        Quest quest = HomeView.quests(object("\"challenges\":[{\"title\":\"" + title + "\",\"progress\":0,\"target\":" + target + "}]")).getFirst();

        assertEquals(List.of(titles.split("; ")), quest.titles());
    }

    @ParameterizedTest
    @CsvSource({"'', 0 of 3 done", "0, 1 of 3 done", "2, 1 of 3 done", "'2,3', 1 of 3 done", "'0,1,2', All done"})
    void allBonusChoicesCountAsOneGoal(String done, String goals) {
        List<String> completed = List.of(done.split(","));
        String challenges = IntStream.range(0, 5).mapToObj(i -> "{\"title\":\"Goal\",\"progress\":" + (completed.contains(String.valueOf(i)) ? 5 : 1)
                + ",\"target\":5,\"bonus\":" + (i >= 2) + "}").collect(Collectors.joining(","));

        assertEquals(goals, HomeView.goals(HomeView.quests(object("\"challenges\":[" + challenges + "]"))));
    }

    @ParameterizedTest(name = "paid {0}, chicken {1}: {2}")
    @CsvSource(delimiter = '|', value = {
        "false | 5  | Mine 8 Stone; Defeat 25 Creepers; Defeat 10 Chickens | 0 of 2 done",
        "false | 10 | Mine 8 Stone; Defeat 10 Chickens                     | 1 of 2 done",
        "true  | 10 | Mine 8 Stone; Defeat 10 Chickens                     | 1 of 2 done",
        "true  | 5  | Mine 8 Stone                                         | 0 of 1 done"})
    void aClosedBonusIsNoLongerOffered(boolean paid, int chickens, String titles, String goals) {
        String bonus = "\"bonusPaid\":" + paid + """
                ,"challenges":[{"title":"Defeat 25 Creepers","bonus":true,"progress":24,"target":25,"xp":100,"coins":"150 coins","tracked":true},
                {"title":"Mine 8 Stone","progress":1,"target":8,"xp":20},{"title":"Defeat 10 Chickens","bonus":true,"progress":%d,"target":10,"xp":100}]"""
                .formatted(chickens);
        List<Quest> quests = HomeView.quests(object(bonus));
        ViewCanvas canvas = page(leveling(bonus)).canvas();

        assertEquals(Set.of(titles.split("; ")), quests.stream().map(Quest::title).collect(Collectors.toSet()));
        assertEquals(goals, HomeView.goals(quests));
        assertTrue(canvas.shows(goals), canvas.joined());
        assertEquals(titles.contains("Creepers"), canvas.shows("Defeat Creepers"));
        assertEquals(titles.contains("Creepers"), page(leveling(bonus)).target("Defeat 25 Creepers").isPresent());
    }

    @Test
    void aFinishedBonusWithoutATitleAlsoClosesTheOthers() {
        assertEquals(List.of(), HomeView.quests(object("""
                "challenges":[{"bonus":true,"progress":5,"target":5},{"title":"Defeat 25 Creepers","bonus":true,"progress":1,"target":25}]""")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "12460    | 12500     | 12,460/12,500 | 12,460 of 12,500",
        "999999   | 1000000   | 1 to go       | 999,999 of 1,000,000",
        "99960000 | 100000000 | 40.0k to go   | 99,960,000 of 100,000,000",
        "63.96    | 64        | 63/64         | 63 of 64",
        "-5       | 8         | 0/8           | 0 of 8",
        "12500    | 12500     | Done          | 12,500 of 12,500"})
    void onlyAFinishedChallengeLooksFinished(String progress, String target, String count, String tip) {
        // Three narrow rings, so the largest numbers need their short form.
        String quest = "{\"title\":\"Mine Stone\",\"progress\":" + progress + ",\"target\":" + target + "}";
        HubPage page = HubPage.window(Tab.OVERVIEW, 427, 240).show(root(leveling("\"challenges\":[" + String.join(",", quest, quest, quest) + "]")));

        assertEquals(3, page.canvas().texts.stream().filter(text -> text.value().equals(count)).count(), page.canvas().joined());
        assertEquals(tip, page.target("Mine Stone").orElseThrow().tip().getFirst());
        assertEquals(count.equals("Done"), page.canvas().shows("All done"));
    }

    @Test
    void onlyTheFirstLineOfADescriptionIsTheTitle() {
        HubPage page = page(leveling("\"challenges\":[{\"title\":\"Craft 16 Bread \\n Any bread counts\",\"progress\":2,\"target\":16}]"));

        assertTrue(page.canvas().shows("Craft Bread") && page.canvas().shows("2/16"), page.canvas().joined());
        assertFalse(page.canvas().joined().contains("counts"), page.canvas().joined());
        assertTrue(items(page).contains(Items.BREAD));
        assertEquals(List.of("2 of 16"), page.target("Craft 16 Bread").orElseThrow().tip());
    }

    @ParameterizedTest
    @CsvSource({"Mine 2560 Deepslate or Tuff", "1 more challenge"})
    void theChallengesLeadToToday(String label) {
        HubPage page = page(leveling(OLD));
        page.click(label);
        assertEquals(Tab.TODAY, page.tab());
    }

    @Test
    void anOlderServerKeepsTheWaysToTheDailyMenus() {
        HubPage page = page(leveling(LEVEL));
        page.click("Daily Challenges");
        page.click("Daily Reward");
        assertEquals(List.of("menu:dailies", "menu:daily_reward"), page.actions());

        page.offer(Actions.Menu.DAILIES);
        assertTrue(page.target("Daily Reward").isEmpty());
        page.click("Today's overview");
        assertEquals(Tab.TODAY, page.tab());
    }

    @Test
    void theOldUnlockTextBecomesOnePlacePerReward() {
        assertEquals(List.of(next(65, "Unbroken"), next(65, "650 coins")), road(OLD, 4));
        assertEquals(List.of(next(65, "Unbroken", "650 coins")), road(OLD, 1));
        assertEquals(List.of(next(0, "Sparkle trail")), road(LEVEL + ",\"nextUnlock\":\"Sparkle trail\"", 4));
        assertEquals(List.of(), road(LEVEL + ",\"nextUnlock\":\"Level 65\"", 4));
        assertEquals(List.of(), road(LEVEL, 4));
    }

    @Test
    void aNewerServerShowsTheRoadWithoutLevelsThatGiveNothing() {
        assertEquals(List.of(65, 70, 80), road(NEW, 4).stream().map(Stop::level).toList());
        assertEquals(List.of(true, false, false), road(NEW, 4).stream().map(Stop::next).toList());

        HubPage page = page(leveling(NEW));
        ViewCanvas canvas = page.canvas();
        assertTrue(Stream.of("What you unlock next", "Lv. 64", "You", "Lv. 65", "Unbroken", "Lv. 70", "Lv. 80", "+2 more").allMatch(canvas::shows), canvas.joined());
        assertEquals(List.of("+2 claim chunks", "Sky Walker", "900 coins"), page.target("Level 80: +2 claim chunks").orElseThrow().tip());
        assertTrue(items(page).contains(Items.GRASS_BLOCK));
        page.click("Level 65: Unbroken");
        assertEquals(Tab.PROGRESS, page.tab());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"TITLE, minecraft:name_tag", "NAME_GRADIENT, minecraft:magenta_dye", "JOIN_MESSAGE, minecraft:feather", "LEAVE_MESSAGE, minecraft:feather",
        "DEATH_MESSAGE, minecraft:feather", "TRAIL, minecraft:glowstone_dust", "LEVEL_UP_EFFECT, minecraft:firework_rocket"})
    void aDescribedUnlockHasItsOwnPicture(String kind, String item) {
        ViewCanvas canvas = unlocks("{\"kind\":\"" + kind + "\"}");

        Item expected = BuiltInRegistries.ITEM.get(ResourceLocation.parse(item));
        assertEquals(2, items(canvas).stream().filter(expected::equals).count(), items(canvas).toString());
        assertEquals(List.of(), canvas.icons(ShopArt.Icon.STAR));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"TRAIL", "LEVEL_UP_EFFECT"})
    void aKnownParticleIsShownItself(String kind) throws Exception {
        try (SpriteContents contents = new SpriteContents(ResourceLocation.withDefaultNamespace("flame"), new FrameSize(8, 8),
                new NativeImage(8, 8, false), ResourceMetadata.EMPTY)) {
            field(ParticleSprites.class, "index").set(null, Map.of("minecraft:flame", new OneSprite(new TextureAtlasSprite(
                    ResourceLocation.withDefaultNamespace("particles"), contents, 16, 16, 0, 0) {
            })));

            ViewCanvas known = unlocks("{\"kind\":\"" + kind + "\",\"resourceId\":\"minecraft:flame\"}");
            ViewCanvas unknown = unlocks("{\"kind\":\"" + kind + "\",\"resourceId\":\"othermod:sparkle\"}");

            Rect road = Layout.of(660, 350).road();
            assertEquals(2, known.quads().stream().filter(quad -> holds(road, quad.area())).count(), known.quads().toString());
            assertEquals(0, unknown.quads().stream().filter(quad -> holds(road, quad.area())).count());
            assertEquals(items(known).size() + 2, items(unknown).size());
            assertEquals(List.of(), known.icons(ShopArt.Icon.STAR));
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"VIP, 16755200, 0xFFFFAA00, 1.5", "A, 255, 0xFF0000FF, 2", "A, 0, 0xFFE8ECF5, 2", "WWWW, 16777215, 0xFFFFFFFF, 1"})
    void aBadgeIsShownInItsOwnColor(String text, int color, String shown, float scale) {
        ViewCanvas canvas = unlocks("{\"kind\":\"BADGE\",\"text\":\"" + text + "\",\"color\":" + color + "}");

        assertEquals(2, canvas.texts.stream().filter(drawn -> drawn.value().equals(text)).count(), canvas.joined());
        assertEquals(Long.decode(shown).intValue(), canvas.color(text));
        assertEquals(scale, canvas.text(text).scale());
        assertEquals(List.of(), canvas.icons(ShopArt.Icon.STAR));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"{\"kind\":\"BADGE\"}", "{\"kind\":\"PET\"}", "{}", "null"})
    void anUnlockWithoutAKnownPictureKeepsTheStar(String icon) {
        assertEquals(2, unlocks(icon).icons(ShopArt.Icon.STAR).size());
    }

    @Test
    void coinsAreGoldAtEveryDistance() {
        String old = ",\"milestones\":[{\"level\":65,\"rewards\":[\"650 coins\"]},{\"level\":70,\"rewards\":[\"$5.00\"]}]";
        for (ViewCanvas canvas : List.of(unlocks("{\"kind\":\"COINS\"}"), page(leveling(LEVEL + old)).canvas())) {
            List<Rect> coins = canvas.icons(ShopArt.Icon.COIN);
            assertEquals(6, coins.size());
            assertTrue(coins.stream().allMatch(coin -> canvas.fills.stream().anyMatch(fill -> holds(coin, fill.area()) && fill.color() == UiPalette.GOLD)));
        }
    }

    @Test
    void onlyTheFirstRewardGetsTheIconOfItsLevel() {
        String fields = LEVEL + ",\"milestones\":[{\"level\":65,\"rewards\":[\"Unbroken\",\"650 coins\",\"Sky Walker\"],\"icon\":{\"kind\":\"TITLE\"}}]";

        assertEquals(List.of(true, false, false), road(fields, 4).stream().map(stop -> stop.icon().isPresent()).toList());
        ViewCanvas canvas = page(leveling(fields)).canvas();
        assertEquals(1, items(canvas).stream().filter(Items.NAME_TAG::equals).count());
        assertEquals(1, canvas.icons(ShopArt.Icon.STAR).size());
    }

    @Test
    void onlyWhatIsFurtherAwayIsDimmed() {
        ViewCanvas canvas = unlocks("{\"kind\":\"BADGE\",\"text\":\"A\",\"color\":255}");

        List<Rect> badges = canvas.texts.stream().filter(text -> text.value().equals("A")).map(ViewCanvas.Text::area).toList();
        List<Rect> dimmed = canvas.fills.stream().filter(fill -> fill.z() == 200 && alpha(fill.color()) < 0xFF).map(ViewCanvas.Fill::area).toList();
        assertEquals(1, dimmed.size());
        assertFalse(holds(dimmed.getFirst(), badges.getFirst()));
        assertTrue(holds(dimmed.getFirst(), badges.getLast()));
    }

    static Stream<Arguments> heroes() {
        return Stream.of(new int[] {660, 350}, new int[] {465, 240}, new int[] {320, 200}, new int[] {250, 300}, new int[] {204, 120})
                .flatMap(size -> Stream.of(HUNT, BOUNTY, LONG_HUNT, QUIZ, UPCOMING, RTP, RTP.replace("overworld", "the_nether"), RTP.replace("overworld", "the_end"),
                        WAITING, LIVE, EXTREME, UNSCORED, RANKING.replace("\"rank\":4", "\"rank\":2")).map(json -> arguments(size[0], size[1], json)));
    }

    @ParameterizedTest(name = "{0}x{1} {2}")
    @MethodSource("heroes")
    void theLandscapeIsOneEvenSkyAboveTheGround(int width, int height, String json) {
        HubPage page = HubPage.of(Tab.OVERVIEW, width, height).show(root(json));
        ViewCanvas canvas = page.canvas();
        Rect hero = Layout.of(width, height).hero();
        HomeView.Banner banner = HomeView.Banner.of(hero);
        int sky = canvas.fills.indexOf(new ViewCanvas.Fill(hero, SKY, 0));
        assertTrue(sky >= 0, canvas.fills.toString());

        List<Integer> layers = List.of(SKY, canvas.fills.get(sky + 2).color(), canvas.fills.get(sky + 1).color());
        assertEquals(3, Set.copyOf(layers).size());
        int[][] painted = painted(canvas, hero);
        for (int x = 0; x < hero.width(); x++) {
            int deepest = 0;
            for (int y = 0; y < hero.height(); y++) {
                Rect pixel = new Rect(hero.x() + x, hero.y() + y, 1, 1);
                // The icon of a note starts one pixel above its text.
                if (Stream.of(banner.label(), banner.middle(), banner.button()).anyMatch(part -> gap(part, pixel) < 1)) {
                    continue;
                }
                int layer = layers.indexOf(painted[x][y]);
                assertTrue(layer >= deepest, "Color " + Integer.toHexString(painted[x][y]) + " at " + pixel + " in " + hero);
                deepest = layer;
            }
            assertEquals(2, deepest, "No ground at " + x + " in " + hero);
        }
        // Only the ring itself is no fill, so there is no glow or gradient either.
        boolean ring = page.target("Time left").isPresent();
        assertTrue(canvas.quads().stream().map(ViewCanvas.Quad::area).filter(area -> gap(area, hero) < 0)
                .allMatch(area -> ring && holds(banner.ring(), area)), canvas.quads().toString());
    }

    @Test
    void theGroundHasTheOutlineOfTheDesign() {
        Rect hero = Layout.of(660, 350).hero();
        ViewCanvas canvas = page(leveling(NEW), HUNT).canvas();

        List<Rect> grass = canvas.fills.stream().filter(fill -> fill.color() == 0xFF304823).map(ViewCanvas.Fill::area).toList();
        List<Integer> heights = IntStream.range(0, 27).map(column -> hero.x() + 16 * column + 8)
                .mapToObj(x -> grass.stream().filter(area -> area.x() <= x && x < area.right()).findFirst().orElseThrow())
                .map(area -> (hero.bottom() - area.y()) / 16).toList();
        assertEquals(List.of(2, 2, 3, 3, 2, 2, 1, 1, 2, 2, 2, 3, 3, 4, 4, 3, 3, 2, 2, 2, 3, 3, 2, 2, 1, 1, 1), heights);
        assertEquals(hero.right(), grass.getLast().right());
    }

    @Test
    void theEventsPageHasTheSameLandscape() {
        ViewCanvas banner = new ViewCanvas();
        HomeView.eventLandscape(banner, Layout.of(660, 350).hero());

        assertFalse(banner.fills.isEmpty());
        assertTrue(Collections.indexOfSubList(page(HUNT).canvas().fills, banner.fills) >= 0, banner.fills.toString());
        assertEquals(List.of(), banner.quads());
    }

    @ParameterizedTest(name = "{0}x{1} {2}")
    @MethodSource("heroes")
    void everyTextOnTheLandscapeStandsOut(int width, int height, String json) {
        ViewCanvas canvas = HubPage.of(Tab.OVERVIEW, width, height).show(root(json)).canvas();

        Rect hero = Layout.of(width, height).hero();
        Rect button = HomeView.Banner.of(hero).button();
        int[][] painted = painted(canvas, hero);
        List<ViewCanvas.Text> texts = canvas.texts.stream().filter(text -> holds(hero, text.area()) && !holds(button, text.area())).toList();
        assertTrue(texts.size() >= 2, texts.toString());
        for (ViewCanvas.Text text : texts) {
            Rect area = text.area();
            for (int x = area.x(); x < area.right(); x++) {
                for (int y = area.y(); y < area.bottom(); y++) {
                    int behind = painted[x - hero.x()][y - hero.y()];
                    assertTrue(contrast(text.color(), behind) >= 4, text + " on " + Integer.toHexString(behind));
                }
            }
        }
    }

    @Test
    void withoutAKnownUnlockTheRoadLeadsToTheNextLevel() {
        ViewCanvas canvas = page(leveling(LEVEL)).canvas();

        assertTrue(canvas.shows("Your next level") && canvas.shows("Lv. 65") && canvas.shows("Next level"), canvas.joined());
    }

    @Test
    void theTopBarAlreadyLeadsToProgressAndEconomy() {
        HubPage page = page(leveling(OLD));

        assertTrue(page.target("Progress").isEmpty() && page.target("Economy").isEmpty());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"160, 120", "270, 200"})
    void aWindowWithoutPillsKeepsTheLinks(int width, int height) {
        HubPage page = HubPage.window(Tab.OVERVIEW, width, height).show(root(leveling(OLD)));

        page.click("Economy");
        assertEquals(List.of("menu:economy_hub"), page.actions());
        page.click("Progress");
        assertEquals(Tab.PROGRESS, page.tab());
    }

    @Test
    void aServerWithoutHeaderValuesKeepsTheLinksInTheRoad() throws Exception {
        topBar(HeaderStats.EMPTY);
        HubPage page = page(leveling(OLD));

        Rect road = Layout.of(660, 350).road();
        assertEquals(350, page.content().height());
        for (String link : List.of("Progress", "Economy")) {
            Rect area = page.target(link).orElseThrow().area();
            assertEquals(area, area.intersect(road));
        }
        assertTrue(page.offer(Actions.Menu.SHOP).target("Economy").isEmpty());
    }

    @Test
    void theKeyboardReachesEveryTargetAndSpeaksIt() {
        HubPage page = page(leveling(NEW), HUNT);

        assertTrue(page.press(InputConstants.KEY_DOWN));
        assertEquals("View event. Scavenger Hunt", SPOKEN.getLast());
        assertTrue(page.press(InputConstants.KEY_UP));
        assertEquals("Step 3 of 5. Red Mushroom. Still to do", SPOKEN.getLast());
        assertTrue(page.press(InputConstants.KEY_DOWN));
        assertTrue(page.press(InputConstants.KEY_RETURN));
        assertEquals(Tab.EVENTS, page.tab());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"960, 540", "667, 393", "427, 240", "160, 120"})
    void everyTargetIsWithinReachOfTheArrows(int width, int height) {
        HubPage page = HubPage.window(Tab.OVERVIEW, width, height).show(root(leveling(NEW), RTP));
        List<String> wanted = page.targets().stream().map(HubPage.Target::label).toList();
        int[] keys = {InputConstants.KEY_DOWN, InputConstants.KEY_RIGHT, InputConstants.KEY_UP, InputConstants.KEY_LEFT};
        new Random(1).ints(1_500, 0, keys.length).forEach(key -> page.press(keys[key]));
        for (String label : wanted) {
            assertTrue(SPOKEN.stream().anyMatch(line -> line.startsWith(label)), label + " was never chosen");
        }
    }

    @Test
    void aNewSnapshotReplacesTheOldValues() {
        HubPage page = page(leveling(OLD));
        page.show(root(leveling(OLD.replace("\"progress\":100", "\"progress\":101"))));

        assertTrue(page.canvas().shows("101/128"));
    }

    @Test
    void anUnreadableSnapshotKeepsTheLastOneOnScreen() {
        HubPage page = page(leveling(OLD));
        page.show("oops");

        assertTrue(page.canvas().shows("100/128"));
    }

    @Test
    void unreadableFieldsAreLeftOut() {
        ViewCanvas canvas = HubPage.of(Tab.OVERVIEW, 660, 350).show(MALFORMED).canvas();

        assertTrue(canvas.shows("Odd") && canvas.shows("Half") && canvas.shows("0/8") && canvas.shows("0 of 1 done"), canvas.joined());
        assertFalse(canvas.shows("time left") || canvas.shows("No"), canvas.joined());
    }

    @Test
    void theBalanceIsLeftToTheShell() {
        assertFalse(page("\"economy\":{\"balance\":\"52,150 coins\"}").canvas().shows("52,150 coins"));
    }

    @Test
    void theNameplateShowsTheTabListNameWithoutPlaytime() {
        assertEquals("[Miner] Ally", HomeView.name(Component.literal("[Miner] Ally 12h"), "[VIP] ", "Ally").getString());
        assertEquals("[Miner] Ally", HomeView.name(Component.literal("[Miner] Ally"), "[VIP] ", "Ally").getString());
        assertEquals("[VIP] Ally", HomeView.name(null, "[VIP] ", "Ally").getString());
    }

    private static HubPage page(String... sections) {
        return HubPage.of(Tab.OVERVIEW, 660, 350).show(root(sections));
    }

    /** A screen takes its font from the game when it opens and keeps it, so the game has the narrow one only that long. */
    private static HubPage open(int width, int height, boolean modern) throws ReflectiveOperationException {
        Field font = field(Minecraft.class, "font");
        font.set(Minecraft.getInstance(), modern ? MODERN : ViewCanvas.FONT);
        try {
            return HubPage.of(Tab.OVERVIEW, width, height);
        } finally {
            font.set(Minecraft.getInstance(), ViewCanvas.FONT);
        }
    }

    private static Set<String> heroTexts(HubPage page) {
        Rect hero = Layout.of(660, 350).hero();
        return page.canvas().texts.stream().filter(text -> holds(hero, text.area()) && !text.value().isBlank())
                .map(ViewCanvas.Text::value).collect(Collectors.toSet());
    }

    private static List<Item> items(HubPage page) {
        return items(page.canvas());
    }

    private static Stop next(int level, String... rewards) {
        return new Stop(level, List.of(rewards), true, Optional.empty());
    }

    /** A road where the first reward of level 65 and of level 70 have this icon. */
    private static ViewCanvas unlocks(String icon) {
        String place = "{\"level\":%d,\"rewards\":[\"Something\"],\"icon\":" + icon + "}";
        return page(leveling(LEVEL + ",\"milestones\":[" + place.formatted(65) + "," + place.formatted(70) + "]")).canvas();
    }

    private static List<Item> items(ViewCanvas canvas) {
        return canvas.stacks.stream().map(drawn -> drawn.stack().getItem()).toList();
    }

    private static int alpha(int color) {
        return color >>> 24;
    }

    /** The color of every pixel of this area after all fills, by x and then y. */
    private static int[][] painted(ViewCanvas canvas, Rect area) {
        int[][] painted = new int[area.width()][area.height()];
        for (ViewCanvas.Fill fill : canvas.fills) {
            Rect part = fill.area().intersect(area);
            for (int x = part.x(); x < part.right(); x++) {
                for (int y = part.y(); y < part.bottom(); y++) {
                    int below = painted[x - area.x()][y - area.y()];
                    painted[x - area.x()][y - area.y()] = FastColor.ARGB32.opaque(FastColor.ARGB32.lerp(alpha(fill.color()) / 255F, below, fill.color()));
                }
            }
        }
        return painted;
    }

    /** The contrast ratio of WCAG, from 1 to 21. */
    private static double contrast(int a, int b) {
        double first = luminance(a) + 0.05;
        double second = luminance(b) + 0.05;
        return Math.max(first, second) / Math.min(first, second);
    }

    private static double luminance(int color) {
        double[] light = IntStream.of(16, 8, 0).mapToDouble(shift -> (color >> shift & 0xFF) / 255.0)
                .map(value -> value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4)).toArray();
        return 0.2126 * light[0] + 0.7152 * light[1] + 0.0722 * light[2];
    }

    private static boolean holds(Rect outer, Rect inner) {
        return inner.equals(inner.intersect(outer));
    }

    private static List<Stop> road(String fields, int room) {
        JsonObject leveling = object(fields);
        return HomeView.road(leveling, HomeView.goal(leveling), room);
    }

    private static int gap(Rect a, Rect b) {
        return Math.max(Math.max(a.x() - b.right(), b.x() - a.right()), Math.max(a.y() - b.bottom(), b.y() - a.bottom()));
    }

    private static String leveling(String fields) {
        return "\"leveling\":{" + fields + "}";
    }

    private static String priced(String rtp, String price) {
        return rtp.replace("\"cooldown\"", "\"randomPrice\":" + price + ",\"cooldown\"");
    }

    private static String root(String... sections) {
        return "{" + String.join(",", sections) + "}";
    }

    private static JsonObject object(String fields) {
        return JsonParser.parseString("{" + fields + "}").getAsJsonObject();
    }

    private static JsonObject snapshot(String... sections) {
        return object(String.join(",", sections));
    }

    private static void topBar(HeaderStats stats) throws ReflectiveOperationException {
        field(ClientUi.class, "header").set(null, stats);
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private record OneSprite(TextureAtlasSprite sprite) implements SpriteSet {
        @Override
        public TextureAtlasSprite get(int age, int lifetime) {
            return sprite;
        }

        @Override
        public TextureAtlasSprite get(RandomSource random) {
            return sprite;
        }
    }

    /** The characters of the modern style, one pixel narrower than those of {@link ViewCanvas#FONT}. */
    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return (GlyphInfo.SpaceGlyphInfo) () -> 5;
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
