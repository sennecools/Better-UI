package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.LagWatchView.Bar;
import com.senne.betterui.LagWatchView.Cause;
import com.senne.betterui.LagWatchView.Layout;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class LagWatchViewTest {
    private static final String LIVE = "\"tps\":20.0,\"mspt\":12.5,\"verdict\":\"Smooth\"";
    private static final String SCAN = "\"summary\":\"Claim scan: 12.50 MSPT, 20.00 TPS\"";
    private static final String SAMPLES = "\"samples\":" + IntStream.range(0, 100)
            .mapToObj(i -> i % 25 == 0 ? "140" : "12.5").collect(Collectors.joining(",", "[", "]")) + ",\"samplesAveraged\":false";
    private static final String FINDING =
            "{\"name\":\"Hopper\",\"value\":\"1.23 ms/t (3.4%)\",\"x\":-1200,\"y\":64,\"z\":3500,\"dimension\":\"minecraft:overworld\"}";
    private static final String NETHER_FINDING = FINDING.replace("overworld", "the_nether");
    private static final String FULL = LIVE + "," + SCAN + "," + SAMPLES + ",\"url\":\"https://lag.example.org/\",\"findings\":["
            + String.join(",", Collections.nCopies(5, FINDING)) + "]";
    private static final HubLayout LARGE = HubLayout.of(1920, 1080);

    private static final List<Network.UiActionPayload> SENT = new ArrayList<>();
    private static TestMinecraft minecraft;
    private static int closed;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        Font font = Minecraft.getInstance().font;
        minecraft = allocate(TestMinecraft.class);
        field(Minecraft.class, "font").set(minecraft, font);
        field(TestMinecraft.class, "connection").set(minecraft, allocate(TestConnection.class));
        field(Minecraft.class, "instance").set(null, minecraft);
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void reset() {
        SENT.clear();
        closed = 0;
    }

    static Stream<Arguments> screens() {
        int[][] screens = {{1920, 1080}, {960, 540}, {854, 480}, {640, 360}, {480, 270}, {427, 240}, {320, 240}, {160, 120}};
        List<String> states = List.of("", LIVE, LIVE + "," + SCAN, LIVE + ",\"samples\":[],\"findings\":[]", FULL,
                FULL.replace("Smooth", "A verdict of a newer server that needs far more room than there is"));
        return Stream.of(screens).flatMap(screen -> states.stream().map(state -> arguments(screen[0], screen[1], state)));
    }

    @Test
    void theLargestModalShowsEverythingInTheAgreedSizes() {
        int needed = LagWatchView.baseHeight(true, LagWatchView.MAX_CAUSES);
        Layout layout = Layout.of(660, 350, needed);

        assertEquals(new Rect(0, 0, 660, 90), layout.strip());
        assertEquals(new Rect(0, 100, 420, 250), layout.graph());
        assertEquals(new Rect(430, 100, 230, 250), layout.base());
        assertEquals(350, layout.height());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "544, 238", "524, 238", "364, 162"})
    void theGraphStaysInViewNextToTheBase(int width, int height) {
        Layout layout = Layout.of(width, height, LagWatchView.baseHeight(true, LagWatchView.MAX_CAUSES));

        assertEquals(height, layout.graph().bottom());
        assertEquals(layout.graph().y(), layout.base().y());
        assertEquals(width, layout.base().right());
        assertTrue(layout.graph().width() >= LagWatchView.MIN_GRAPH_WIDTH);
        assertTrue(layout.base().width() >= LagWatchView.MIN_BASE_WIDTH);
    }

    @Test
    void narrowScreensPutTheScanBeforeTheGraph() {
        Layout layout = Layout.of(LagWatchView.SIDE_BY_SIDE - 1, 162, 120);

        assertTrue(layout.strip().bottom() < layout.base().y());
        assertTrue(layout.base().bottom() < layout.graph().y());
        assertEquals(layout.graph().bottom(), layout.height());
    }

    @ParameterizedTest(name = "{0}x{1} {2}")
    @MethodSource("screens")
    void nothingOverlapsOrLeavesItsCard(int width, int height, String state) throws Exception {
        HubLayout screen = HubLayout.of(width, height);
        View view = draw(state, screen);
        JsonObject lagWatch = lagWatch(state);
        List<Cause> causes = LagWatchView.causes(lagWatch);
        Layout layout = Layout.of(screen.contentWidth(), screen.viewport().height(),
                LagWatchView.baseHeight(lagWatch.has("summary"), causes == null ? 0 : causes.size()));
        List<Rect> cards = List.of(layout.strip(), layout.graph(), layout.base());

        assertEquals(layout.height(), view.height);
        assertApart(cards, LagWatchView.GAP);
        for (Rect card : cards) {
            assertTrue(card.x() >= 0 && card.right() <= screen.contentWidth(), card.toString());
        }
        List<Rect> marks = Stream.concat(view.canvas.texts.stream().map(Drawn::area), view.canvas.icons.stream()).toList();
        assertApart(marks, 0);
        for (Rect mark : Stream.concat(marks.stream(), view.canvas.fills.stream().map(Bar::area)).toList()) {
            assertEquals(1, cards.stream().filter(card -> card.intersect(mark).equals(mark)).count(), mark + " is not inside one card");
        }
    }

    @ParameterizedTest
    @CsvSource({"1920, 1080", "640, 360", "480, 270"})
    void whatMattersIsNeverShortened(int width, int height) throws Exception {
        List<String> texts = draw(FULL, HubLayout.of(width, height)).texts();

        assertTrue(texts.containsAll(List.of("Running smoothly", " · 12.5 of 50 ms per tick", "20.0 TPS", "Tick Graph", "50 ms",
                "Web Viewer", "Peak 140 ms", "Your Base", "Scan My Base", "Hopper", "1.23 ms/t (3.4%)", "-1200, 64, 3500", "Show in world")), texts.toString());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "Smooth | 12.5 | Running smoothly",
        "Lagging | 61 | Running slowly",
        "Heavy Lag | 90 | Lagging heavily",
        "Under maintenance | 12.5 | Under maintenance",
        "`` | 50 | Running smoothly",
        "`` | 50.1 | Running slowly",
        "`` | | Not measured yet"
    })
    void theVerdictReadsLikeASentence(String sent, Double mspt, String shown) {
        assertEquals(shown, LagWatchView.verdict(sent, mspt == null ? OptionalDouble.empty() : OptionalDouble.of(mspt)));
    }

    @Test
    void startupGraceClaimsNoTickTime() throws Exception {
        List<String> texts = draw("", LARGE).texts();

        assertTrue(texts.containsAll(List.of("Not measured yet", "No ticks measured yet", "No scan yet")), texts.toString());
        assertTrue(texts.stream().noneMatch(text -> text.contains("TPS") || text.contains("of 50 ms")), texts.toString());
    }

    @Test
    void anOlderServerKeepsWhatItSends() throws Exception {
        List<String> texts = draw("\"tps\":20,\"mspt\":12.5," + SCAN, LARGE).texts();

        assertTrue(texts.containsAll(List.of("Running smoothly", "No tick history", "Claim scan: 12.50 MSPT, 20.00 TPS",
                "No causes for your base yet", "3D Lag Overlay")), texts.toString());
        assertFalse(texts.contains("No scan yet"));
    }

    @Test
    void aMissingModShowsOneNoticeWithoutActions() throws Exception {
        View view = draw(null, LARGE);

        assertEquals(List.of("LagWatch", "Not available on this server"), view.texts());
        assertEquals(List.of(), view.hits);
    }

    @Test
    void noScanDiffersFromACleanScan() throws Exception {
        assertNull(LagWatchView.causes(lagWatch(LIVE)));
        assertEquals(List.of(), LagWatchView.causes(lagWatch("\"findings\":[]")));
        assertTrue(draw(LIVE, LARGE).texts().contains("No scan yet"));

        List<String> clean = draw(LIVE + ",\"findings\":[]", LARGE).texts();
        assertTrue(clean.contains("No costly spots"));
        assertFalse(clean.contains("No scan yet"));
    }

    @Test
    void theBaseCardListsAtMostFiveCauses() {
        String findings = "\"findings\":[" + String.join(",", Collections.nCopies(9, FINDING)) + "]";
        assertEquals(LagWatchView.MAX_CAUSES, LagWatchView.causes(lagWatch(findings)).size());
    }

    @Test
    void theScanAndOverlayButtonsRunTheirAction() throws Exception {
        View view = draw(LIVE, LARGE);
        view.click("Scan My Base");
        view.click("3D Lag Overlay");

        assertEquals(List.of(new Network.UiActionPayload("lagwatch_scan", ""), new Network.UiActionPayload("lagwatch_overlay_toggle", "")), SENT);
        assertEquals(0, closed);
    }

    @Test
    void theOverlayButtonShowsAKnownState() throws Exception {
        assertTrue(draw(LIVE + ",\"overlay\":true", LARGE).texts().contains("3D Lag Overlay [ON]"));
        assertTrue(draw(LIVE + ",\"overlay\":false", LARGE).texts().contains("3D Lag Overlay [OFF]"));
    }

    @Test
    void highlightRequiresTheSameDimension() {
        ResourceLocation nether = ResourceLocation.parse("minecraft:the_nether");
        Cause cause = new Cause("Hopper", "1 ms/t", nether, -1200, 64, 3500);
        assertTrue(cause.canHighlight(nether));
        assertFalse(cause.canHighlight(ResourceLocation.parse("minecraft:overworld")));
    }

    @Test
    void showInWorldHighlightsTheSpotAndGivesTheViewBack() throws Exception {
        View view = draw(LIVE + ",\"findings\":[" + NETHER_FINDING + "]", LARGE);
        view.click("-1200, 64, 3500 · The Nether");

        assertEquals(List.of(new Network.UiActionPayload("lagwatch_highlight", "minecraft:the_nether -1200 64 3500")), SENT);
        assertTrue(Actions.isSpot(SENT.getFirst().arg()));
        assertEquals(1, closed);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1920, 1080 | minecraft:overworld | -1200 | -1200, 64, 3500 | Show in world",
        "1920, 1080 | minecraft:the_nether | -1200 | -1200, 64, 3500 · The Nether | Show",
        "480, 270 | minecraft:overworld | -1200 | -1200, 64, 3500 | Show in world",
        "480, 270 | minecraft:the_nether | -1200 | -1200, 64, 3500 | Show in world",
        "480, 270 | minecraft:the_nether | -29999984 | -29999984, 64, 3500 | Show",
        "160, 120 | minecraft:the_nether | -29999984 | -29999984, 64, 3500 | Show"
    })
    void coordinatesAreNeverCutShort(String size, String dimension, String x, String position, String show) throws Exception {
        String[] screen = size.split(", ");
        String finding = FINDING.replace("minecraft:overworld", dimension).replace("-1200", x);
        View view = draw(LIVE + ",\"findings\":[" + finding + "]", HubLayout.of(Integer.parseInt(screen[0]), Integer.parseInt(screen[1])));

        assertTrue(view.texts().containsAll(List.of(position, show)), view.texts().toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"x\":-1200,", "\"y\":64,", "\"z\":3500,", ",\"dimension\":\"minecraft:overworld\"", "minecraft:overworld"})
    void aCauseWithoutACompletePositionIsNotClickable(String missing) throws Exception {
        View view = draw(LIVE + ",\"findings\":[" + FINDING.replace(missing, "") + "]", LARGE);

        assertTrue(view.texts().containsAll(List.of("Hopper", "Position unknown")), view.texts().toString());
        assertTrue(view.texts().stream().noneMatch(text -> text.startsWith("Show")));
        assertTrue(view.hitOn("Hopper").isEmpty());
    }

    @Test
    void onlyAValidDashboardAddressAddsTheWebViewer() throws Exception {
        assertTrue(draw(FULL, LARGE).hitOn("Web Viewer").isPresent());
        assertFalse(draw(LIVE, LARGE).texts().contains("Web Viewer"));
        assertFalse(draw(LIVE + ",\"url\":\"file:///etc/passwd\"", LARGE).texts().contains("Web Viewer"));
    }

    @Test
    void samplesKeepOnlyUsableNumbers() {
        assertNull(LagWatchView.samples(lagWatch(LIVE)));
        assertNull(LagWatchView.samples(lagWatch("\"samples\":\"none\"")));
        assertEquals(List.of(0.0, 12.5, 80.0), LagWatchView.samples(lagWatch("\"samples\":[0,12.5,null,\"9\",-3,[1],1e999,80]")));
    }

    @Test
    void barsEndAtTheNewestSampleAndClipSpikes() {
        Rect plot = new Rect(10, 20, 120, 60);
        List<Bar> bars = LagWatchView.bars(List.of(0.0, 25.0, 45.0, 500.0), plot, 100);

        assertEquals(List.of(UiPalette.MUTED, UiPalette.MUTED, UiPalette.MUTED, UiPalette.RED), bars.stream().map(Bar::color).toList());
        assertEquals(List.of(1, 15, 27, 60), bars.stream().map(bar -> bar.area().height()).toList());
        assertEquals(plot.right(), bars.getLast().area().right());
        assertTrue(bars.stream().allMatch(bar -> bar.area().bottom() == plot.bottom()));
        assertApart(bars.stream().map(Bar::area).toList(), 2);
    }

    @ParameterizedTest
    @ValueSource(ints = {104, 154, 370})
    void aFullHistoryFillsThePlot(int width) {
        Rect plot = new Rect(0, 0, width, 60);
        List<Rect> bars = LagWatchView.bars(Collections.nCopies(100, 12.5), plot, 60).stream().map(Bar::area).toList();

        assertEquals(0, bars.getFirst().x());
        assertEquals(width, bars.getLast().right());
        assertTrue(bars.stream().allMatch(bar -> bar.width() > 0));
        assertApart(bars, 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "20, 30, 55 | false | Last 3 ticks | Peak 55.0 ms",
        "20 | false | Last 1 tick | Peak 20.0 ms",
        "20, 30, 250 | true | Recent tick averages | Peak 250 ms"
    })
    void theGraphNamesWhatItShows(String samples, boolean averaged, String label, String peak) throws Exception {
        View view = draw(LIVE + ",\"samples\":[" + samples + "],\"samplesAveraged\":" + averaged, LARGE);
        assertTrue(view.texts().containsAll(List.of(label, peak, "50 ms", "Tick budget")), view.texts().toString());
    }

    @ParameterizedTest
    @CsvSource({"12.5, true", "50, true", "50.1, false"})
    void theLoadBarTurnsRedOnlyOverTheBudget(double mspt, boolean withinBudget) throws Exception {
        List<Integer> colors = draw("\"tps\":20,\"mspt\":" + mspt, LARGE).canvas.fills.stream()
                .filter(fill -> fill.area().bottom() <= LagWatchView.FULL_STRIP).map(Bar::color).toList();

        assertEquals(withinBudget, colors.contains(UiPalette.CYAN));
        assertEquals(!withinBudget, colors.contains(UiPalette.RED));
    }

    @Test
    void theBudgetLineCrossesTheBarsAboveIt() throws Exception {
        View view = draw(LIVE + ",\"samples\":[20,55]", LARGE);
        List<Bar> fills = view.canvas.fills;
        Bar spike = fills.stream().filter(fill -> fill.color() == UiPalette.RED).findFirst().orElseThrow();
        Bar budget = fills.stream().filter(fill -> fill.color() == UiPalette.TEXT && fill.area().width() > 100).findFirst().orElseThrow();

        assertTrue(spike.area().y() < budget.area().y());
        assertTrue(fills.indexOf(spike) < fills.indexOf(budget));
    }

    private static void assertApart(List<Rect> areas, int gap) {
        for (int i = 0; i < areas.size(); i++) {
            for (int j = i + 1; j < areas.size(); j++) {
                Rect a = areas.get(i);
                Rect b = areas.get(j);
                int horizontal = Math.max(a.x() - b.right(), b.x() - a.right());
                int vertical = Math.max(a.y() - b.bottom(), b.y() - a.bottom());
                assertTrue(Math.max(horizontal, vertical) >= gap, a + " is too close to " + b);
            }
        }
    }

    private static JsonObject lagWatch(String fields) {
        return JsonParser.parseString("{" + fields + "}").getAsJsonObject();
    }

    private static View draw(String fields, HubLayout layout) throws ReflectiveOperationException {
        JsonObject root = new JsonObject();
        if (fields != null) {
            root.add("lagwatch", lagWatch(fields));
        }
        Canvas canvas = new Canvas();
        BetterUiScreen screen = new BetterUiScreen(Tab.LAGWATCH);
        field(Screen.class, "minecraft").set(screen, minecraft);
        field(Screen.class, "font").set(screen, minecraft.font);
        field(BetterUiScreen.class, "layout").set(screen, layout);
        field(BetterUiScreen.class, "graphics").set(screen, canvas);
        int height = new LagWatchView().draw(screen, root, layout.contentWidth(), layout.viewport().height());
        @SuppressWarnings("unchecked")
        List<BetterUiScreen.Hit> hits = (List<BetterUiScreen.Hit>) field(BetterUiScreen.class, "hits").get(screen);
        return new View(canvas, hits, layout, height);
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        return type.cast(((Unsafe) field(Unsafe.class, "theUnsafe").get(null)).allocateInstance(type));
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private record Drawn(String text, Rect area) {
    }

    private record View(Canvas canvas, List<BetterUiScreen.Hit> hits, HubLayout layout, int height) {
        List<String> texts() {
            return canvas.texts.stream().map(Drawn::text).toList();
        }

        Optional<BetterUiScreen.Hit> hitOn(String text) {
            Rect area = canvas.texts.stream().filter(drawn -> drawn.text().equals(text)).findFirst().orElseThrow().area();
            return BetterUiScreen.hitAt(hits, layout.viewport().x() + area.x() + area.width() / 2.0, layout.viewport().y() + area.y() + 4);
        }

        void click(String text) {
            hitOn(text).orElseThrow().action().run();
        }
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Drawn> texts = new ArrayList<>();
        private final List<Bar> fills = new ArrayList<>();
        private final List<Rect> icons = new ArrayList<>();

        private Canvas() {
            super(minecraft, null);
        }

        @Override
        public void fill(int minX, int minY, int maxX, int maxY, int color) {
            fills.add(new Bar(new Rect(minX, minY, maxX - minX, maxY - minY), color));
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            if (!text.isEmpty()) {
                texts.add(new Drawn(text, new Rect(x, y, font.width(text), 8)));
            }
            return 0;
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
            assertFalse(stack.isEmpty());
            var pose = pose().last().pose();
            icons.add(new Rect((int) pose.m30() + x, (int) pose.m31() + y, (int) (16 * pose.m00()), (int) (16 * pose.m11())));
        }
    }

    private static final class TestMinecraft extends Minecraft {
        private ClientPacketListener connection;

        private TestMinecraft() {
            super(null);
        }

        @Override
        public ClientPacketListener getConnection() {
            return connection;
        }

        @Override
        public void popGuiLayer() {
            closed++;
        }
    }

    private static final class TestConnection extends ClientPacketListener {
        private TestConnection() {
            super(null, null, null);
        }

        @Override
        public boolean hasChannel(ResourceLocation payloadId) {
            return true;
        }

        @Override
        public void send(Packet<?> packet) {
            SENT.add((Network.UiActionPayload) ((ServerboundCustomPayloadPacket) packet).payload());
        }
    }
}
