package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.HubPage.Target;
import com.senne.betterui.LagWatchView.Bar;
import com.senne.betterui.LagWatchView.Body;
import com.senne.betterui.LagWatchView.Cause;
import com.senne.betterui.LagWatchView.Column;
import com.senne.betterui.LagWatchView.Ground;
import com.senne.betterui.LagWatchView.Layout;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ViewCanvas.Quad;
import com.senne.betterui.ViewCanvas.Text;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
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
import sun.misc.Unsafe;

class LagWatchViewTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final String LIVE = "\"tps\":20.0,\"mspt\":12.5,\"verdict\":\"Smooth\"";
    private static final String SUMMARY = "\"summary\":\"Claim scan: 12.50 MSPT, 20.00 TPS\"";
    private static final String SAMPLES = "\"samples\":" + IntStream.range(0, 100)
            .mapToObj(i -> i % 25 == 0 ? "140" : "12.5").collect(Collectors.joining(",", "[", "]")) + ",\"samplesAveraged\":false";
    private static final String FINDING =
            "{\"name\":\"Hopper\",\"value\":\"1.23 ms/t (3.4%)\",\"x\":-1200,\"y\":64,\"z\":3500,\"dimension\":\"minecraft:overworld\"}";
    private static final String FAR_FINDING = """
            {"name":"Everything from Applied Energistics 2","value":"48.96 ms/t (195.8%)","x":-29999984,"y":-64,"z":29999983,"dimension":"allthemodium:mining",\
            "subject":{"kind":"block","id":"gone:block"},"count":131072,"why":"Together, these 131,072 add up.","fix":"Connect or remove devices outside your main network."}""";
    private static final String FULL = LIVE + "," + SUMMARY + "," + SAMPLES + ",\"overlay\":true,\"url\":\"https://lag.example.org/\",\"findings\":["
            + String.join(",", Collections.nCopies(5, FINDING)) + "]";
    private static final String CROWDED = LIVE + ",\"summary\":\"Automatic scan: 1234.50 MSPT, 0.81 TPS\",\"summaryAge\":86400,\"findingsAge\":7200," + SAMPLES
            + ",\"findings\":[" + String.join(",", Collections.nCopies(5, FAR_FINDING)) + "],\"chunkCount\":769,\"chunks\":[" + IntStream.range(0, 64)
            .mapToObj(i -> chunk(i % 8, i / 8, NETHER, 64 - i)).collect(Collectors.joining(",")) + "]";
    private static final Set<String> NEW_FIELDS = Set.of("summaryAge", "findingsAge", "chunks", "chunkCount");
    private static final Set<String> NEW_DETAILS = Set.of("subject", "count", "why", "fix");

    private static JsonObject current;
    private static JsonObject admin;

    @BeforeAll
    static void startClient() throws Exception {
        HubPage.startClient();
        current = Server.snapshot(false);
        admin = Server.snapshot(true);
    }

    @AfterAll
    static void stopClient() throws Exception {
        HubPage.stopClient();
    }

    @BeforeEach
    void still() {
        Motion.enabled = () -> false;
    }

    @AfterEach
    void stopMoving() {
        Motion.reset();
        Motion.enabled = ChatConfig::menuAnimations;
    }

    static Stream<Arguments> pages() {
        int[][] windows = {{1920, 1080}, {960, 540}, {854, 480}, {667, 393}, {640, 360}, {600, 300}, {480, 270}, {427, 240}, {400, 300}, {320, 240}, {160, 120}};
        return Stream.of(windows).flatMap(window -> states().entrySet().stream()
                .map(state -> arguments(window[0], window[1], state.getKey(), state.getValue())));
    }

    private static Map<String, String> states() {
        return Map.ofEntries(Map.entry("nothing yet", ""), Map.entry("live only", LIVE), Map.entry("summary only", LIVE + "," + SUMMARY),
                Map.entry("clean", LIVE + ",\"samples\":[],\"findings\":[]"), Map.entry("clean with chunks", LIVE + ",\"findings\":[],\"findingsAge\":61,\"chunks\":["
                        + chunk(1, 1, NETHER, 0.01) + "],\"chunkCount\":1,\"overlay\":false"), Map.entry("full legacy", FULL),
                Map.entry("long verdict", FULL.replace("Smooth", "A verdict of a newer server that needs far more room than there is")),
                Map.entry("crowded", CROWDED), Map.entry("chunks without causes", LIVE + ",\"findingsAge\":5,\"chunks\":[" + chunk(0, 0, OVERWORLD, 1) + "]"),
                Map.entry("current", fields(current)), Map.entry("current admin", fields(admin)), Map.entry("legacy", fields(legacy(current))));
    }

    @ParameterizedTest(name = "{0}x{1} {2}")
    @MethodSource("pages")
    void nothingOverlapsOrLeavesItsCard(int width, int height, String name, String fields) {
        HubPage page = HubPage.window(Tab.LAGWATCH, width, height).show(root(fields));
        ViewCanvas canvas = page.canvas();
        List<Rect> cards = cards(page);

        canvas.assertInside(page.content());
        canvas.assertTextsApart();
        assertApart(cards);
        for (Rect drawn : canvas.all()) {
            assertEquals(1, cards.stream().filter(card -> card.intersect(drawn).equals(drawn)).count(), drawn + " is not inside one card");
        }
        for (ViewCanvas.Stack stack : canvas.stacks) {
            canvas.texts.forEach(text -> assertEquals(0, area(text.area().intersect(stack.area())), text + " covers " + stack));
        }
        page.targets().forEach(target -> assertEquals(target.area(), target.area().intersect(page.content()), target.toString()));
        page.targets().forEach(target -> assertFalse(target.label().isEmpty(), target.toString()));
    }

    @Test
    void theOwnersWindowShowsEverythingWithoutScrolling() {
        for (JsonObject sent : List.of(current, admin, legacy(current), object(FULL))) {
            assertEquals(350, HubPage.of(Tab.LAGWATCH, 660, 350).show(root(fields(sent))).content().height());
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "544, 238", "480, 200", "364, 172", "304, 194"})
    void theScanIsInViewAtOnce(int width, int height) {
        HubPage page = page(fields(current), width, height);
        Rect scan = page.target(LagWatchView.SCAN).orElseThrow().area();

        assertEquals(scan, scan.intersect(page.visible()));
    }

    @Test
    void narrowPagesPutTheBaseBetweenTheMeterAndTheGraph() {
        Layout wide = Layout.of(LagWatchView.SIDE_BY_SIDE, 200, 0, 300);
        assertTrue(wide.base().x() > wide.server().right() && wide.base().y() == wide.server().y());
        assertEquals(wide.graph(), wide.graph().intersect(wide.server()));

        Layout narrow = Layout.of(LagWatchView.SIDE_BY_SIDE - 1, 200, 0, 300);
        assertTrue(narrow.server().bottom() < narrow.base().y() && narrow.base().bottom() < narrow.history().y());
        assertEquals(narrow.graph(), narrow.graph().intersect(narrow.history()));
        assertEquals(narrow.history().bottom(), narrow.height());
    }

    @Test
    void theRatingOfTheServerStandsApartFromTheCostsOfTheBase() {
        for (int[] size : new int[][] {{660, 350}, {544, 238}, {364, 172}, {204, 90}}) {
            for (JsonObject sent : List.of(current, admin, legacy(current))) {
                HubPage page = page(fields(sent), size[0], size[1]);
                Rect base = cards(page).get(1);
                String own = page.canvas().texts.stream().filter(text -> inside(text.area(), base)).map(Text::value).collect(Collectors.joining("\n"));
                String server = page.canvas().texts.stream().filter(text -> !inside(text.area(), base)).map(Text::value).collect(Collectors.joining(" "));

                assertTrue(server.contains(LagWatchView.SERVER) && server.contains("Runs smoothly") && server.contains("2.1 of 50 ms"), server);
                assertTrue(server.contains("scan: 2.10 MSPT"), server);
                assertTrue(own.contains("0.42 ms") && (own.contains("Your base") || own.contains("What costs the most")), own);
                assertFalse(own.contains("MSPT") || own.contains("TPS") || own.contains("per second") || own.contains("Runs"), own);
                assertFalse(server.contains("0.42 ms") || server.contains("Hopper"), server);
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "Smooth | 12.5 | Runs smoothly",
        "Lagging | 61 | Runs slowly",
        "Heavy Lag | 90 | Lags heavily",
        "Under maintenance | 12.5 | Under maintenance",
        "`` | 50 | Runs smoothly",
        "`` | 50.1 | Runs slowly",
        "`` | | Not measured yet"
    })
    void theVerdictReadsLikeASentence(String sent, Double mspt, String shown) {
        assertEquals(shown, LagWatchView.verdict(sent, mspt == null ? OptionalDouble.empty() : OptionalDouble.of(mspt)));
    }

    @Test
    void theMeterWarnsInTheWordsOfTheServer() {
        assertEquals(UiPalette.GREEN, page(LIVE, 660, 350).canvas().color("Runs smoothly"));
        assertEquals(UiPalette.ORANGE, page("\"tps\":16.4,\"mspt\":61,\"verdict\":\"Lagging\"", 660, 350).canvas().color("Runs slowly"));
        assertEquals(UiPalette.RED, page("\"tps\":11.1,\"mspt\":90,\"verdict\":\"Heavy Lag\"", 660, 350).canvas().color("Lags heavily"));
        // An older server without a verdict is judged by its tick time.
        assertEquals(UiPalette.GREEN, page("\"tps\":20,\"mspt\":50", 660, 350).canvas().color("Runs smoothly"));
        assertEquals(UiPalette.ORANGE, page("\"tps\":19.9,\"mspt\":50.1", 660, 350).canvas().color("Runs slowly"));
        assertEquals(UiPalette.TEXT, page(LIVE.replace("Smooth", "Under maintenance"), 660, 350).canvas().color("Under maintenance"));
        assertEquals(UiPalette.RED, page("\"tps\":11.1,\"mspt\":90,\"verdict\":\"Heavy Lag\"", 660, 350).canvas().color("11.1"));
    }

    @Test
    void theNeedleGoesFromFastToSlowAndStopsAtTheEnd() {
        int[] tips = Stream.of("0.1", "25", "50", "75", "100", "900").mapToInt(mspt -> {
            Rect needle = needle(page("\"tps\":20,\"mspt\":" + mspt, 660, 350));
            return needle.x() + needle.right();
        }).toArray();

        for (int i = 1; i < 5; i++) {
            assertTrue(tips[i] > tips[i - 1], List.of(tips[i - 1], tips[i]).toString());
        }
        assertEquals(tips[4], tips[5]);
    }

    @Test
    void anUnmeasuredServerHasAGreyMeterWithoutANeedle() {
        HubPage page = page("", 660, 350);

        assertTrue(page.canvas().quads().stream().flatMap(quad -> quad.corners().stream()).allMatch(corner -> corner.color() == UiPalette.BORDER));
        assertTrue(page.canvas().shows("Not measured yet") && page.canvas().shows("No ticks measured yet") && page.canvas().shows("No scan yet"));
        assertFalse(page.canvas().joined().contains("per tick") || page.canvas().joined().contains("per second"));
        assertEquals(List.of("Not measured yet"), page.target(LagWatchView.SERVER).orElseThrow().tip());
    }

    @Test
    void onlyAdminsSeeSingleTicks() {
        HubPage player = page(fields(current), 660, 350);
        assertEquals("true", HubData.string(current, "samplesAveraged"));
        assertTrue(player.canvas().shows("Recent averages") && player.canvas().shows("Highest average 2.1 ms"), player.canvas().joined());
        assertFalse(player.canvas().joined().contains("Last 100 ticks"));
        assertTrue(player.target(LagWatchView.GRAPH).orElseThrow().tip().contains("Every bar is an average, not a single tick"));

        HubPage operator = page(fields(admin), 660, 350);
        assertTrue(operator.canvas().shows("Last 100 ticks") && operator.canvas().shows("Highest 140 ms"), operator.canvas().joined());
        assertFalse(operator.canvas().joined().toLowerCase().contains("average"));

        HubPage unclear = page(LIVE + ",\"samples\":[20,30]", 660, 350);
        assertTrue(unclear.canvas().shows("Recent tick times"), unclear.canvas().joined());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "20, 30, 55 | false | Last 3 ticks | Highest 55.0 ms",
        "20 | false | Last 1 tick | Highest 20.0 ms",
        "20, 30, 250 | true | Recent averages | Highest average 250 ms"
    })
    void theGraphNamesWhatItShows(String samples, boolean averaged, String title, String highest) {
        HubPage page = page(LIVE + ",\"samples\":[" + samples + "],\"samplesAveraged\":" + averaged, 660, 350);

        assertTrue(page.canvas().shows(title) && page.canvas().shows(highest), page.canvas().joined());
        assertTrue(page.canvas().shows("Limit 50 ms") || page.canvas().shows("50 ms"), page.canvas().joined());
        assertEquals(List.of(title, highest), page.target(LagWatchView.GRAPH).orElseThrow().tip().subList(0, 2));
    }

    @Test
    void anOlderServerWithoutAHistorySaysSo() {
        assertTrue(page(LIVE, 660, 350).canvas().shows("No tick history"));
        assertTrue(page(LIVE + ",\"samples\":[]", 660, 350).canvas().shows("No ticks measured yet"));
    }

    @Test
    void theLimitLineCrossesTheBarsAboveIt() {
        ViewCanvas canvas = page(LIVE + ",\"samples\":[20,45,55]", 660, 350).canvas();
        Rect server = new Rect(0, 0, 216, 350);
        List<ViewCanvas.Fill> bars = canvas.fills.stream().filter(fill -> inside(fill.area(), server) && fill.color() != UiPalette.RAISED
                && fill.area().height() > 12 && fill.area().width() < 20).toList();
        ViewCanvas.Fill limit = canvas.fills.stream().filter(fill -> fill.color() == 0xA0FF5C5C).findFirst().orElseThrow();

        assertEquals(List.of(UiPalette.GREEN, UiPalette.ORANGE, UiPalette.RED), bars.stream().map(ViewCanvas.Fill::color).toList());
        assertTrue(bars.getLast().area().y() < limit.area().y() && bars.get(1).area().y() > limit.area().y());
        assertTrue(canvas.fills.indexOf(bars.getLast()) < canvas.fills.indexOf(limit));
    }

    @Test
    void samplesKeepOnlyUsableNumbers() {
        assertNull(LagWatchView.samples(object(LIVE)));
        assertNull(LagWatchView.samples(object("\"samples\":\"none\"")));
        assertEquals(List.of(0.0, 12.5, 80.0), LagWatchView.samples(object("\"samples\":[0,12.5,null,\"9\",-3,[1],1e999,80]")));
    }

    @Test
    void barsEndAtTheNewestSampleAndClipSpikes() {
        Rect plot = new Rect(10, 20, 120, 60);
        List<Bar> bars = LagWatchView.bars(List.of(0.0, 25.0, 40.0, 50.0, 500.0), plot, 100);

        assertEquals(List.of(UiPalette.GREEN, UiPalette.GREEN, UiPalette.ORANGE, UiPalette.ORANGE, UiPalette.RED), bars.stream().map(Bar::color).toList());
        assertEquals(List.of(1, 15, 24, 30, 60), bars.stream().map(bar -> bar.area().height()).toList());
        assertEquals(plot.right(), bars.getLast().area().right());
        assertTrue(bars.stream().allMatch(bar -> bar.area().bottom() == plot.bottom()));
        assertApart(bars.stream().map(Bar::area).toList());
    }

    @ParameterizedTest
    @ValueSource(ints = {104, 154, 370})
    void aFullHistoryFillsThePlot(int width) {
        Rect plot = new Rect(0, 0, width, 60);
        List<Rect> bars = LagWatchView.bars(Collections.nCopies(100, 12.5), plot, 60).stream().map(Bar::area).toList();

        assertEquals(0, bars.getFirst().x());
        assertEquals(width, bars.getLast().right());
        assertTrue(bars.stream().allMatch(bar -> bar.width() > 0));
        assertApart(bars);
    }

    @Test
    void aCurrentServerShowsPicturesCountsAndCosts() {
        HubPage page = page(fields(current), 660, 350);
        ViewCanvas canvas = page.canvas();

        for (String text : List.of("Hopper", "0.42 ms", "192, 64, -128", "0.24 ms", "208, 64, -112", "Furnace", "0.09 ms", "176, 64, -128", "Scanned 2 minutes ago")) {
            assertTrue(canvas.shows(text), () -> text + " is missing from " + canvas.joined());
        }
        assertEquals(List.of("minecraft:hopper", "minecraft:zombie_head", "minecraft:furnace"), canvas.stacks.stream().filter(stack -> stack.area().width() == 24)
                .sorted((one, other) -> one.area().y() - other.area().y()).map(stack -> id(stack.stack())).toList());
        assertEquals(List.of(UiPalette.RED, UiPalette.ORANGE, UiPalette.GOLD), List.of(canvas.color("0.42 ms"), canvas.color("0.24 ms"), canvas.color("0.09 ms")));
        assertEquals(List.of("Hopper", "0.42 ms per tick (20.0%)", "64 of them", "192, 64, -128 · Overworld", "Together, these 64 add up.",
                "Lock unused hoppers with redstone and shorten hopper chains.", "Closes this page and marks the spot"),
                page.target(LagWatchView.SHOW + "Hopper").orElseThrow().tip());
    }

    @Test
    void anOlderServerKeepsEveryCauseWithoutGuessingItsPicture() {
        HubPage page = page(fields(legacy(current)), 660, 350);
        ViewCanvas canvas = page.canvas();

        // The number together is a part of the name on every server; only the count of entities is new.
        for (String text : List.of("Hopper", "0.42 ms", "192, 64, -128", "208, 64, -112", "1", "2", "3", "From your last scan")) {
            assertTrue(canvas.shows(text), () -> text + " is missing from " + canvas.joined());
        }
        assertEquals(List.of("minecraft:spyglass"), canvas.stacks.stream().map(stack -> id(stack.stack())).toList());
        assertTrue(page.target(LagWatchView.SHOW + "Hopper").orElseThrow().tip().contains("64 of them"));
        assertTrue(page.target(LagWatchView.TIP).isEmpty());
        assertTrue(canvas.shows("Hottest spot of each cause"));
    }

    @Test
    void theBarOfACauseIsRelativeToTheFirst() {
        ViewCanvas canvas = page(LIVE + ",\"findings\":[" + finding("A", "2.00 ms/t (9%)") + "," + finding("B", "0.50 ms/t (2%)") + ","
                + finding("C", "0.00 ms/t (0%)") + "," + finding("D", "a lot") + "]", 660, 350).canvas();
        Rect first = bar(canvas, "A", UiPalette.RED).getFirst();

        assertEquals(first.width() / 4, bar(canvas, "B", UiPalette.GOLD).getFirst().width());
        assertEquals(List.of(), bar(canvas, "C", UiPalette.GREEN));
        // A value that is no number is only shown as it was sent.
        assertTrue(canvas.shows("a lot"));
        assertEquals(List.of(), bar(canvas, "D", UiPalette.BACKDROP));
        assertEquals(1, bar(canvas, "A", UiPalette.BACKDROP).size());
    }

    @Test
    void aLongNameIsReadInFullInItsTooltip() {
        HubPage page = page(CROWDED, 660, 350);
        Target cause = page.target(LagWatchView.SHOW + "Everything from Applied Energistics 2").orElseThrow();

        assertTrue(page.canvas().texts.stream().anyMatch(text -> text.value().startsWith("Every") && text.value().endsWith("...")));
        assertEquals(List.of("Everything from Applied Energistics 2", "48.96 ms per tick (195.8%)", "131,072 of them", "-29999984, -64, 29999983 · Mining"),
                cause.tip().subList(0, 4));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "304, 194", "204, 90"})
    void coordinatesAreNeverCutShort(int width, int height) {
        for (String x : List.of("-1200", "-29999984")) {
            HubPage page = page(LIVE + ",\"findings\":[" + FINDING.replace("-1200", x) + "]", width, height);
            assertTrue(page.canvas().shows(x + ", 64, 3500"), page.canvas().joined());
        }
    }

    @Test
    void showInWorldHighlightsTheSpotAndGivesTheViewBack() {
        HubPage page = page(LIVE + ",\"findings\":[" + FINDING.replace("overworld", "the_nether") + "]", 660, 350);
        page.click(LagWatchView.SHOW + "Hopper");

        assertEquals(List.of("lagwatch_highlight:minecraft:the_nether -1200 64 3500"), page.actions());
        assertTrue(Actions.isSpot("minecraft:the_nether -1200 64 3500"));
        assertTrue(page.closed());
    }

    @Test
    void highlightRequiresTheSameDimension() {
        ResourceLocation overworld = ResourceLocation.parse(OVERWORLD);
        Cause cause = Cause.of(JsonParser.parseString(FINDING.replace("overworld", "the_nether").replace("Hopper", "Hopper (1,064 together)")).getAsJsonObject());

        assertTrue(cause.canHighlight(ResourceLocation.parse(NETHER)));
        assertFalse(cause.canHighlight(overworld));
        assertEquals("Hopper", cause.name());
        assertEquals("1,064 of them · -1200, 64, 3500", cause.positions(null).getFirst());
        assertEquals("1,064 of them · The Nether · -1200, 64, 3500", cause.positions(overworld).getFirst());
        assertEquals("Go to The Nether to see it", cause.tip(overworld).getLast());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"x\":-1200,", "\"y\":64,", "\"z\":3500,", ",\"dimension\":\"minecraft:overworld\"", "minecraft:overworld"})
    void aCauseWithoutACompletePositionCannotBeShown(String missing) {
        HubPage page = page(LIVE + ",\"findings\":[" + FINDING.replace(missing, "") + "]", 660, 350);

        assertTrue(page.canvas().shows("Hopper") && page.canvas().shows("Position unknown"), page.canvas().joined());
        assertTrue(page.targets().stream().noneMatch(target -> target.label().startsWith(LagWatchView.SHOW)));
        assertTrue(page.target("Hopper").isPresent());
        assertFalse(page.canvas().shows("Hottest spot of each cause"));
    }

    @Test
    void theScanAndOverlayRunTheirAction() {
        HubPage page = page(fields(current), 660, 350);
        page.click(LagWatchView.SCAN);
        page.click(LagWatchView.OVERLAY);

        assertEquals(List.of("lagwatch_scan:", "lagwatch_overlay_toggle:"), page.actions());
        assertFalse(page.closed());
    }

    @Test
    void theKeyboardReachesEveryAction() {
        HubPage page = page(FULL, 364, 172);
        Set<String> reached = new HashSet<>();
        int[] arrows = {InputConstants.KEY_DOWN, InputConstants.KEY_RIGHT, InputConstants.KEY_UP, InputConstants.KEY_LEFT};
        Random random = new Random(1);
        for (int i = 0; i < 200; i++) {
            page.press(arrows[random.nextInt(arrows.length)]);
            page.canvas().tips.forEach(tip -> reached.addAll(tip.lines()));
        }

        assertTrue(reached.contains("Measures what your own claims cost") && reached.contains("It is on now")
                && reached.contains("Closes this page and marks the spot"), reached.toString());
    }

    @Test
    void theOverlayShowsAKnownStateUnderTheSameLabel() {
        Target on = page(LIVE + ",\"overlay\":true", 660, 350).target(LagWatchView.OVERLAY).orElseThrow();
        Target off = page(LIVE + ",\"overlay\":false", 660, 350).target(LagWatchView.OVERLAY).orElseThrow();
        HubPage unknown = page(LIVE, 660, 350);

        assertEquals("It is on now", on.tip().getFirst());
        assertEquals("It is off now", off.tip().getFirst());
        assertEquals(1, unknown.target(LagWatchView.OVERLAY).orElseThrow().tip().size());
        assertTrue(unknown.canvas().shows("Show or hide heavy spots"));
        assertEquals(1, knobs(page(LIVE + ",\"overlay\":true", 660, 350), UiPalette.GREEN));
        assertEquals(0, knobs(page(LIVE + ",\"overlay\":false", 660, 350), UiPalette.GREEN));
    }

    @Test
    void onlyAValidDashboardAddressAddsTheWebViewer() {
        assertTrue(page(fields(admin), 660, 350).target(LagWatchView.VIEWER).isPresent());
        assertTrue(page(fields(current), 660, 350).target(LagWatchView.VIEWER).isEmpty());
        HubPage wrong = page(LIVE + ",\"url\":\"file:///etc/passwd\"", 660, 350);
        assertTrue(wrong.target(LagWatchView.VIEWER).isEmpty() && wrong.canvas().icons(Icon.LINK).isEmpty());
    }

    @Test
    void theLinkIsAboveTheDescriptionOfTheGraph() {
        HubPage page = page(FULL, 660, 350);
        page.point(page.target(LagWatchView.VIEWER).orElseThrow().area());

        assertEquals(LagWatchView.VIEWER, page.hovered().orElseThrow().label());
    }

    @Test
    void noScanDiffersFromACleanScan() {
        assertNull(LagWatchView.causes(object(LIVE)));
        assertEquals(List.of(), LagWatchView.causes(object("\"findings\":[]")));

        ViewCanvas none = page(LIVE, 660, 350).canvas();
        assertTrue(none.shows("No scan yet") && none.shows("Not scanned yet") && none.shows("Scan my base"), none.joined());
        ViewCanvas clean = page(LIVE + ",\"findings\":[]", 660, 350).canvas();
        assertTrue(clean.shows("No costly spots") && clean.shows("Scan again"), clean.joined());
        assertFalse(clean.shows("No scan yet"));
        assertEquals(2, clean.text("No costly spots").scale(), "the good news takes the room");
        assertEquals(2, none.text("No scan yet").scale());
    }

    @Test
    void aSummaryAloneIsAScanOfTheBaseOnlyOnAnOlderServer() {
        ViewCanvas older = page(LIVE + "," + SUMMARY, 660, 350).canvas();
        assertTrue(older.shows("No causes for your base yet") && older.shows("Scan again"), older.joined());

        // A newer server dates both scans, so without an own age this is the world scan of an admin.
        ViewCanvas world = page(LIVE + ",\"summary\":\"World scan: 12.50 MSPT, 20.00 TPS\",\"summaryAge\":20", 660, 350).canvas();
        assertTrue(world.shows("No scan yet") && world.shows("Scan my base") && world.joined().contains("just now"), world.joined());
    }

    @Test
    void aCleanScanHasAGreenMap() {
        ViewCanvas canvas = page(LIVE + ",\"findings\":[],\"findingsAge\":61,\"chunks\":[" + chunk(1, 1, OVERWORLD, 0.01) + "," + chunk(2, 1, OVERWORLD, 0.02)
                + "],\"chunkCount\":2", 660, 350).canvas();
        List<Integer> tops = mapColors(canvas);

        assertTrue(canvas.shows("Your chunks: higher = heavier") && canvas.shows("Scanned 1 minute ago"), canvas.joined());
        assertTrue(tops.contains(shade(UiPalette.GREEN)));
        assertFalse(tops.contains(shade(UiPalette.RED)));
    }

    @Test
    void theHeaviestChunkIsTheHighestColumn() {
        ViewCanvas canvas = page(fields(current), 660, 350).canvas();
        List<Integer> tops = mapColors(canvas);

        assertTrue(tops.containsAll(List.of(shade(UiPalette.RED), shade(UiPalette.ORANGE), shade(UiPalette.GOLD))));
        Rect red = top(canvas, UiPalette.RED);
        Rect orange = top(canvas, UiPalette.ORANGE);
        assertTrue(red.y() < orange.y(), red + " and " + orange);
        // Chunk 13, -7 is two half steps in front of 12, -8, and so straight below it.
        assertEquals(red.x() + red.width() / 2, orange.x() + orange.width() / 2);
    }

    @Test
    void theMapHoldsTheHeaviestPartOfALargeBase() {
        String chunks = "\"chunkCount\":9,\"chunks\":[" + String.join(",", chunk(0, 0, OVERWORLD, 5), chunk(6, 0, OVERWORLD, 1), chunk(-4, 0, OVERWORLD, 3),
                chunk(-3, 2, OVERWORLD, 1), chunk(0, 0, NETHER, 4), chunk(500, 500, OVERWORLD, 4)) + "]";
        Ground ground = Ground.of(object(chunks), null, null);

        assertEquals(List.of(new Column(-4, 0, 3), new Column(-3, 2, 1), new Column(0, 0, 5)), ground.columns());
        assertEquals(LagWatchView.SMALL_GROUND, ground.side());
        assertEquals(9, ground.total());
        assertEquals("3 of 9 chunks", ground.outside(ResourceLocation.parse(OVERWORLD)));
        assertEquals("3 of 9 chunks in Overworld", ground.outside(ResourceLocation.parse(NETHER)));
        assertEquals("Chunk 0, 0: 5.00 ms per tick", ground.tip(null).getFirst());
    }

    @Test
    void everyColumnStandsOnTheGround() {
        for (int spread = 0; spread < LagWatchView.LARGE_GROUND; spread++) {
            Ground ground = Ground.of(object("\"chunks\":[" + chunk(-2, 7, OVERWORLD, 2) + "," + chunk(-2 + spread, 7 - spread, OVERWORLD, 1) + "]"), null, null);
            assertEquals(spread < 5 ? 5 : 7, ground.side());
            for (Column column : ground.columns()) {
                assertTrue(column.x() >= ground.west() && column.x() < ground.west() + ground.side() && column.z() >= ground.north()
                        && column.z() < ground.north() + ground.side(), column + " is outside " + ground);
            }
        }
    }

    @Test
    void pointingAtAColumnNamesItsChunk() {
        HubPage page = page(fields(current), 660, 350);
        Rect red = top(page.canvas(), UiPalette.RED);
        page.point(new Rect(red.x() + red.width() / 2 - 1, red.y() + red.height() / 2 - 1, 2, 2));

        assertEquals(List.of("Chunk 12, -8", "0.42 ms per tick"), page.hovered().orElseThrow().tip());
        assertEquals("less than 0.01 ms per tick", new Column(0, 0, 0.0005).cost());
    }

    @Test
    void withoutChunkCostsOnlyTheHottestSpotsStandOnTheMap() {
        ResourceLocation overworld = ResourceLocation.parse(OVERWORLD);
        List<Cause> causes = Stream.of(at(0, 0, 2.0), at(15, 15, 3.0), at(-1, 40, 1.0)).toList();
        Ground ground = Ground.of(new JsonObject(), causes, overworld);

        // Causes overlap, so two in one chunk show the highest and never their sum.
        assertEquals(List.of(new Column(0, 0, 3.0), new Column(-1, 2, 1.0)), ground.columns());
        assertTrue(ground.hotspots());
        assertNull(Ground.of(new JsonObject(), causes, ResourceLocation.parse(NETHER)));
        assertNull(Ground.of(new JsonObject(), List.of(at(0, 0, 2.0), at(7 * 16, 0, 1.0)), overworld));
        assertNotNull(Ground.of(new JsonObject(), List.of(at(0, 0, 2.0), at(7 * 16 - 1, 0, 1.0)), overworld));
    }

    @Test
    void anEmptyChunkListIsNotReplacedByHotspots() {
        assertNull(Ground.of(object("\"chunks\":[]"), List.of(at(0, 0, 2.0)), null));
        assertTrue(Ground.of(object("\"chunks\":\"none\""), List.of(at(0, 0, 2.0)), null).hotspots());
        assertNull(Ground.of(new JsonObject(), null, null));
    }

    @Test
    void theTipIsTheFixOfTheFirstCauseThatHasOne() {
        HubPage page = page(fields(current), 660, 350);
        assertTrue(page.canvas().shows("Best tip: Hopper"), page.canvas().joined());
        assertEquals("Hopper", page.target(LagWatchView.TIP).orElseThrow().tip().getFirst());

        String later = LIVE + ",\"findings\":[" + finding("A", "2.00 ms/t (9%)") + "," + finding("B", "1.00 ms/t (4%)").replace("}", ",\"fix\":\"Do this.\"}") + "]";
        assertTrue(page(later, 660, 350).canvas().shows("Best tip: B"));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "204, 90"})
    void aTipIsReadInFull(int width, int height) {
        String fix = "Lock unused hoppers with redstone and shorten hopper chains.";
        assertTrue(page(fields(current), width, height).canvas().joined().contains(fix));
    }

    @ParameterizedTest
    @CsvSource({"0, just now, just now", "59, just now, just now", "60, 1 minute ago, 1m ago", "3599, 59 minutes ago, 59m ago", "3600, 1 hour ago, 1h ago",
        "86399, 23 hours ago, 23h ago", "172800, 2 days ago, 2d ago"})
    void theAgeIsReadAsTheServerCountedIt(long seconds, String full, String brief) {
        assertEquals(full, LagWatchView.ago(seconds).getFirst());
        assertEquals(brief, LagWatchView.ago(seconds).getLast());
    }

    @Test
    void aMissingModShowsOneNoticeWithoutActions() {
        HubPage page = HubPage.of(Tab.LAGWATCH, 660, 350).show("{}");

        assertEquals(List.of("LagWatch", "Not available on this server"), page.canvas().texts.stream().map(Text::value).toList());
        assertEquals(List.of("LagWatch: Not available on this server"), page.targets().stream().map(Target::label).toList());
    }

    @Test
    void atMostFiveCausesAreShown() {
        assertEquals(LagWatchView.MAX_CAUSES, LagWatchView.causes(object("\"findings\":[" + String.join(",", Collections.nCopies(9, FINDING)) + "]")).size());
    }

    @Test
    void aNewSnapshotReplacesTheOldOne() {
        HubPage page = page(LIVE, 660, 350);
        page.show(root(fields(current)));

        assertTrue(page.canvas().shows("2.1 of 50 ms per tick") && page.canvas().shows("Hopper"));
        page.show(root(LIVE));
        assertTrue(page.canvas().shows("12.5 of 50 ms per tick") && page.canvas().shows("No scan yet"));
    }

    @Test
    void aLoadedBlockIsThePictureOnlyUnderItsOwnName() {
        assertTrue(LagWatchView.isNamed(ResourceLocation.parse("minecraft:oak_chest"), "Oak chest"));
        assertTrue(LagWatchView.isNamed(ResourceLocation.parse("ae2:part/storage.bus"), "Part storage bus"));
        assertFalse(LagWatchView.isNamed(ResourceLocation.parse("minecraft:chest"), "Oak chest"));
        assertFalse(LagWatchView.isNamed(null, "Oak chest"));
    }

    private static HubPage page(String fields, int width, int height) {
        return HubPage.of(Tab.LAGWATCH, width, height).show(root(fields));
    }

    private static String root(String fields) {
        return "{\"lagwatch\":{" + fields + "}}";
    }

    private static JsonObject object(String fields) {
        return JsonParser.parseString("{" + fields + "}").getAsJsonObject();
    }

    private static String fields(JsonObject object) {
        String json = object.toString();
        return json.substring(1, json.length() - 1);
    }

    /** What Better-UI 3.5.0 sent for the same scan. */
    private static JsonObject legacy(JsonObject sent) {
        JsonObject older = sent.deepCopy();
        NEW_FIELDS.forEach(older::remove);
        for (JsonElement finding : older.getAsJsonArray("findings")) {
            NEW_DETAILS.forEach(finding.getAsJsonObject()::remove);
        }
        return older;
    }

    private static String chunk(int x, int z, String dimension, double ms) {
        return "{\"x\":" + x + ",\"z\":" + z + ",\"dimension\":\"" + dimension + "\",\"ms\":" + ms + "}";
    }

    private static String finding(String name, String value) {
        return FINDING.replace("Hopper", name).replace("1.23 ms/t (3.4%)", value);
    }

    private static Cause at(int x, int z, double ms) {
        return new Cause("Hopper", ms + " ms/t", ms, 1, ResourceLocation.parse(OVERWORLD), x, 64, z, "", "");
    }

    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** The server card, the base card and on a narrow page the history card, as the whole panels that were drawn. */
    private static List<Rect> cards(HubPage page) {
        List<Rect> cards = new ArrayList<>();
        for (ViewCanvas.Fill fill : page.canvas().fills) {
            Rect inner = fill.area();
            if (fill.color() == UiPalette.RAISED && inner.width() > 100) {
                cards.add(new Rect(inner.x() - 1, inner.y(), inner.width() + 2, inner.height()));
            }
        }
        cards.sort((one, other) -> one.x() != other.x() ? one.x() - other.x() : one.y() - other.y());
        return cards;
    }

    private static Rect needle(HubPage page) {
        return page.canvas().quads().stream().filter(quad -> quad.corners().getFirst().color() == UiPalette.TEXT).findFirst().map(Quad::area).orElseThrow();
    }

    /** The colored part or the dark track of the bar in the row with this name. */
    private static List<Rect> bar(ViewCanvas canvas, String name, int color) {
        Rect text = canvas.text(name).area();
        return canvas.fills.stream().filter(fill -> fill.color() == color && fill.area().height() == 4 && fill.area().x() == text.x()
                && fill.area().y() == text.y() + 10).map(ViewCanvas.Fill::area).toList();
    }

    private static long knobs(HubPage page, int color) {
        return page.canvas().fills.stream().filter(fill -> fill.color() == color && fill.area().height() == 8 && fill.area().width() == 6).count();
    }

    private static int shade(int color) {
        return FastColor.ARGB32.multiply(color, 0xFFF2F2F2);
    }

    private static List<Integer> mapColors(ViewCanvas canvas) {
        return canvas.quads().stream().map(quad -> quad.corners().getFirst().color()).distinct().toList();
    }

    private static Rect top(ViewCanvas canvas, int color) {
        return canvas.quads().stream().filter(quad -> quad.corners().getFirst().color() == shade(color)).findFirst().map(Quad::area).orElseThrow();
    }

    private static boolean inside(Rect drawn, Rect card) {
        return card.intersect(drawn).equals(drawn);
    }

    private static int area(Rect rect) {
        return rect.width() * rect.height();
    }

    private static void assertApart(List<Rect> areas) {
        for (int i = 0; i < areas.size(); i++) {
            for (Rect other : areas.subList(i + 1, areas.size())) {
                assertEquals(0, area(areas.get(i).intersect(other)), areas.get(i) + " covers " + other);
            }
        }
    }

    /** The real reader of this version on stand-ins with the member names of Better-LagWatch 1.0.0. */
    private static final class Server {
        private static final int TICKS = 160;

        static JsonObject snapshot(boolean admin) throws ReflectiveOperationException {
            List<Row> hoppers = rows("minecraft:hopper", 64, 192, 420);
            List<Row> furnaces = rows("minecraft:furnace", 12, 176, 90);
            Row zombies = new Row(new Spot(OVERWORLD, 208, 64, -112), "entity", "minecraft:zombie", 240, 31L * TICKS);
            Diagnostics.found = List.of(
                    new Finding("Hopper (64 together)", 420, 20, "Together, these 64 add up.", "Lock unused hoppers with redstone and shorten hopper chains.", hoppers),
                    new Finding("Zombie in one chunk", 240, 11.4, "They are close together and need constant updates.", "Reduce their number or spread them out.", List.of(zombies)),
                    new Finding("Furnace (12 together)", 90, 4.3, "Together, these 12 add up.", "Use fewer, or remove unused ones.", furnaces));
            Mod.own = new Report(1_000_000, "player", TICKS, 2.1, 20, 0, 0, Stream.of(hoppers, List.of(zombies), furnaces).flatMap(List::stream).toList());
            Mod.engine = new Engine();
            TestPlayer player = allocate(TestPlayer.class);
            player.admin = admin;
            Map<String, Class<?>> classes = Map.of(LagData.MOD, Mod.class, LagData.CLAIMS, Claims.class, LagData.DIAGNOSTICS, Diagnostics.class);
            return new LagData(classes::get, () -> 0, () -> 1_125_000).snapshot(player);
        }

        private static List<Row> rows(String name, int count, int x, double micros) {
            return IntStream.range(0, count).mapToObj(i -> new Row(new Spot(OVERWORLD, x + i % 16, 64, -128 + i / 16), "block", name, micros / count, TICKS)).toList();
        }

        private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
            Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
            unsafe.setAccessible(true);
            return type.cast(((Unsafe) unsafe.get(null)).allocateInstance(type));
        }
    }

    private static final class TestPlayer extends ServerPlayer {
        private boolean admin;

        private TestPlayer() {
            super(null, null, null, null);
        }

        @Override
        public boolean hasPermissions(int level) {
            return admin;
        }
    }

    public static final class Mod {
        private static Engine engine;
        private static Report own;

        public static Object latest(ServerPlayer player, boolean world) {
            return world ? null : own;
        }
    }

    private static final class Engine {
        private final Watchdog watchdog = new Watchdog();
        private final Web web = new Web();
    }

    public static final class Watchdog {
        private final long[] durations = IntStream.range(0, 100).mapToLong(i -> i == 40 ? 140_000_000 : 2_100_000).toArray();
        private final int next = 0;
        private final int size = 100;

        public double mspt() {
            return 2.1;
        }

        public double tps() {
            return 20;
        }
    }

    public static final class Web {
        public String url() {
            return "https://lag.example.org/";
        }
    }

    public record Spot(String dim, int x, int y, int z) {
    }

    public record Row(Spot spot, String kind, String name, double micros, long calls) {
        public String tp() {
            return "/lagwatch tp " + spot;
        }
    }

    public record Report(long timestamp, String scope, int ticks, double mspt, double tps, long heapBytes, long gcMillis, List<Row> rows) {
    }

    public record Finding(String simpleName, double impactUs, double percentOfTick, String simpleWhy, String simpleFix, List<Row> rows) {
        public String tp() {
            return rows.getFirst().tp();
        }
    }

    public static final class Claims {
        public static boolean owns(ServerPlayer player, Spot spot) {
            return true;
        }
    }

    public static final class Diagnostics {
        private static List<Finding> found;

        public static List<Finding> findings(Report report) {
            return found;
        }
    }
}
