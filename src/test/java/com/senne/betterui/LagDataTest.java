package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LagDataTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final Spot BASE = new Spot(OVERWORLD, -20, 64, 35);
    private static final Spot FARM = new Spot(NETHER, 100, 70, 100);
    private static final Spot NEIGHBOUR = new Spot(OVERWORLD, 500, 64, 500);
    private static final Set<String> LIVE_FIELDS = Set.of("tps", "mspt", "verdict", "samples", "samplesAveraged", "summary");

    private final Map<String, Class<?>> classes = new HashMap<>(Map.of(
            LagData.MOD, Mod.class, LagData.CLAIMS, Claims.class, LagData.DIAGNOSTICS, Diagnostics.class));

    private long nanos = -5;
    private long millis = 1_000_000;
    private final LagData lagData = new LagData(this::find, () -> nanos, () -> millis);
    private Watchdog watchdog;
    private TestPlayer player;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        player = allocate(TestPlayer.class);
        watchdog = new Watchdog(12.5);
        Mod.engine = new Engine(watchdog);
        Mod.own = null;
        Mod.world = null;
        Claims.owned = new HashSet<>(Set.of(BASE, FARM));
        Diagnostics.found = List.of();
        Diagnostics.diagnosis = report -> List.copyOf(Diagnostics.found);
        Diagnostics.diagnosed = new ArrayList<>();
        Row.costsRead = 0;
        Report.rowsRead = 0;
    }

    @Test
    void absentModHasNoSection() {
        classes.clear();
        assertThrows(ClassNotFoundException.class, () -> lagData.snapshot(player));
        assertThrows(ClassNotFoundException.class, () -> LagData.read(player));
    }

    @Test
    void stoppedModHasNoSection() {
        Mod.engine = null;
        assertThrows(ReflectiveOperationException.class, () -> lagData.snapshot(player));
    }

    @Test
    void startupGraceMeasuresNothing() throws ReflectiveOperationException {
        Mod.engine = new Engine(new Watchdog(0));
        assertEquals(new JsonObject(), lagData.snapshot(player));
    }

    @ParameterizedTest
    @CsvSource({"12.5, 20, Smooth", "50, 20, Smooth", "50.1, 19.96, Lagging", "66, 15.15, Lagging", "80, 12.5, Heavy Lag"})
    void verdictFollowsTheLiveTickTime(double mspt, double tps, String verdict) throws ReflectiveOperationException {
        Mod.engine = new Engine(new Watchdog(mspt));
        JsonObject json = lagData.snapshot(null);
        assertEquals(mspt, json.get("mspt").getAsDouble());
        assertEquals(tps, json.get("tps").getAsDouble(), 0.01);
        assertEquals(verdict, json.get("verdict").getAsString());
    }

    @Test
    void adminsSeeTheTickRingOldestFirst() throws ReflectiveOperationException {
        player.admin = true;
        watchdog.ring(2, 4, 3_000_000, 4_128_000, 1_000_000, 2_000_000);
        JsonObject json = lagData.snapshot(player);
        assertEquals(List.of(1.0, 2.0, 3.0, 4.13), samples(json));
        assertFalse(json.get("samplesAveraged").getAsBoolean());

        watchdog.ring(2, 2, 3_000_000, 4_000_000, 0, 0);
        assertEquals(List.of(3.0, 4.0), samples(lagData.snapshot(player)));
    }

    @Test
    void tickSamplesAreBounded() throws ReflectiveOperationException {
        player.admin = true;
        long[] durations = IntStream.rangeClosed(1, 300).mapToLong(ms -> ms * 1_000_000L).toArray();
        watchdog.ring(0, durations.length, durations);
        List<Double> samples = samples(lagData.snapshot(player));
        assertEquals(LagData.MAX_SAMPLES, samples.size());
        assertEquals(201, samples.getFirst());
        assertEquals(300, samples.getLast());
    }

    @Test
    void playersSeeAveragesOfAtMostOnePerSecond() throws ReflectiveOperationException {
        watchdog.ring(0, 2, 90_000_000, 1_000_000);
        JsonObject json = lagData.snapshot(player);
        assertEquals(List.of(12.5), samples(json));
        assertTrue(json.get("samplesAveraged").getAsBoolean());

        watchdog.mspt = 20;
        nanos += TimeUnit.SECONDS.toNanos(1) - 1;
        assertEquals(List.of(12.5), samples(lagData.snapshot(player)));
        nanos++;
        assertEquals(List.of(12.5, 20.0), samples(lagData.snapshot(allocate(TestPlayer.class))));
    }

    @Test
    void averagesAreBoundedAndRecentAndBelongToOneServer() throws ReflectiveOperationException {
        for (int i = 1; i <= LagData.MAX_SAMPLES + 5; i++) {
            watchdog.mspt = i;
            nanos += TimeUnit.SECONDS.toNanos(1);
            lagData.snapshot(player);
        }
        List<Double> samples = samples(lagData.snapshot(player));
        assertEquals(LagData.MAX_SAMPLES, samples.size());
        assertEquals(6, samples.getFirst());

        nanos += TimeUnit.MINUTES.toNanos(11);
        assertEquals(List.of(105.0), samples(lagData.snapshot(player)));

        Mod.engine = new Engine(new Watchdog(7));
        assertEquals(List.of(7.0), samples(lagData.snapshot(player)));
    }

    @Test
    void findingsNameTheirMostExpensiveSource() throws ReflectiveOperationException {
        Row cheap = new Row(BASE, "block", "minecraft:furnace", 200, 160);
        Row costly = new Row(FARM, "block", "minecraft:hopper", 1_034, 160);
        Mod.own = report(1, "player", cheap, costly);
        Diagnostics.found = List.of(new Finding("Hopper", 1_234, 3.41, costly.tp(), "Together, these 2 add up.", "Lock unused hoppers.",
                List.of(cheap, costly)), new Finding("Loaded chunks", 0, 0, "", List.of()));

        assertEquals(JsonParser.parseString("""
                [{"name":"Hopper","value":"1.23 ms/t (3.4%)","x":100,"y":70,"z":100,"dimension":"minecraft:the_nether",
                "subject":{"kind":"block","id":"minecraft:hopper"},"count":2,"why":"Together, these 2 add up.","fix":"Lock unused hoppers."}]"""),
                lagData.snapshot(player).get("findings"));
    }

    @ParameterizedTest
    @CsvSource({"block, block", "create_block, block", "entity, entity", "create_entity, entity", "ae2_node, item"})
    void subjectsFollowTheKindOfTheSource(String kind, String subject) throws ReflectiveOperationException {
        assertEquals(JsonParser.parseString("{\"kind\":\"" + subject + "\",\"id\":\"ae2:storage_bus\"}"),
                onlyFinding(new Row(BASE, kind, "ae2:storage_bus", 900, 160)).get("subject"));
    }

    @Test
    void aNameThatIsNoIdHasNoSubject() throws ReflectiveOperationException {
        String longest = "a:" + "b".repeat(LagData.MAX_ID_LENGTH - 2);
        assertEquals(longest, onlyFinding(new Row(BASE, "block", longest, 900, 160)).getAsJsonObject("subject").get("id").getAsString());
        for (String name : Arrays.asList(longest + "b", "Hopper", "hopper", ":hopper", "<null>", "", null)) {
            JsonObject finding = onlyFinding(new Row(BASE, "block", name, 900, 160));
            assertEquals(Set.of("name", "value", "x", "y", "z", "dimension", "count", "why", "fix"), finding.keySet(), name);
        }
    }

    @Test
    void tipsAreBounded() throws ReflectiveOperationException {
        Row row = new Row(BASE, "block");
        Mod.own = report(1, "player", row);
        String text = "x".repeat(LagData.MAX_TIP_LENGTH);
        Diagnostics.found = List.of(new Finding("Hopper", 900, 1, row.tp(), text + "why", text + "fix", List.of(row)));
        JsonObject finding = lagData.snapshot(player).getAsJsonArray("findings").get(0).getAsJsonObject();
        assertEquals(text, finding.get("why").getAsString());
        assertEquals(text, finding.get("fix").getAsString());
    }

    // A report covers 160 ticks, and an entity is called once per tick.
    @Test
    void entitiesAreCountedByTheirCalls() throws ReflectiveOperationException {
        Row herd = new Row(BASE, "entity", "minecraft:cow", 900, 3 * 160);
        Row passing = new Row(FARM, "entity", "minecraft:cow", 10, 90);
        assertEquals(4, onlyFinding(herd, passing).get("count").getAsInt());
        assertEquals(6, onlyFinding(herd, passing, new Row(BASE, "create_block"), new Row(BASE, "block")).get("count").getAsInt());
        assertFalse(onlyFinding(new Row(BASE, "create_entity", "create:contraption", 900, 79)).has("count"));
    }

    @Test
    void aReportWithoutTicksCountsNoEntities() throws ReflectiveOperationException {
        Row cow = new Row(BASE, "entity", "minecraft:cow", 900, 160);
        Mod.own = new Report(1, "player", 0, 25, 20, 1, 0, List.of(cow));
        Diagnostics.found = List.of(new Finding("Cow", 900, 1, cow.tp(), List.of(cow)));
        assertFalse(lagData.snapshot(player).getAsJsonArray("findings").get(0).getAsJsonObject().has("count"));
    }

    @Test
    void chunksAddUpTheirOwnSourcesHighestFirst() throws ReflectiveOperationException {
        Spot sameChunk = new Spot(OVERWORLD, -32, -60, 47);
        Spot otherDimension = new Spot(NETHER, -20, 64, 35);
        Claims.owned.addAll(Set.of(sameChunk, otherDimension));
        Mod.own = report(1, "player", new Row(FARM, "block", "minecraft:hopper", 1_250, 160),
                new Row(BASE, "ae2_node", "ae2:storage_bus", 1_000, 160), new Row(sameChunk, "entity", "minecraft:cow", 500, 160),
                new Row(otherDimension, "block", "minecraft:hopper", 0.5, 160));

        JsonObject json = lagData.snapshot(player);
        assertEquals(JsonParser.parseString("""
                [{"x":-2,"z":2,"dimension":"minecraft:overworld","ms":1.5},{"x":6,"z":6,"dimension":"minecraft:the_nether","ms":1.25},
                {"x":-2,"z":2,"dimension":"minecraft:the_nether","ms":0.0005}]"""), json.get("chunks"));
        assertEquals(3, json.get("chunkCount").getAsInt());
    }

    @Test
    void chunksAreBounded() throws ReflectiveOperationException {
        Row[] rows = IntStream.rangeClosed(0, LagData.MAX_CHUNKS + 1)
                .mapToObj(i -> new Row(new Spot(OVERWORLD, i * 16, 64, 0), "block", "minecraft:hopper", i * 1_000, 160)).toArray(Row[]::new);
        Arrays.stream(rows).map(Row::spot).forEach(Claims.owned::add);
        Mod.own = report(1, "player", rows);

        JsonObject json = lagData.snapshot(player);
        List<Integer> costs = json.getAsJsonArray("chunks").asList().stream().map(chunk -> chunk.getAsJsonObject().get("ms").getAsInt()).toList();
        assertEquals(IntStream.iterate(65, ms -> ms - 1).limit(LagData.MAX_CHUNKS).boxed().toList(), costs);
        // The first chunk was measured without a cost.
        assertEquals(LagData.MAX_CHUNKS + 1, json.get("chunkCount").getAsInt());
    }

    @Test
    void findingsAreBounded() throws ReflectiveOperationException {
        Row row = new Row(BASE, "block_entity");
        Mod.own = report(1, "player", row);
        Diagnostics.found = IntStream.range(0, 20)
                .mapToObj(i -> new Finding("Finding " + i, 1_000 - i, 1, row.tp(), List.of(row))).toList();
        JsonArray findings = lagData.snapshot(player).getAsJsonArray("findings");
        assertEquals(LagData.MAX_FINDINGS, findings.size());
        assertEquals("Finding 0", findings.get(0).getAsJsonObject().get("name").getAsString());
    }

    @Test
    void noScanDiffersFromAScanWithoutFindings() throws ReflectiveOperationException {
        JsonObject none = lagData.snapshot(player);
        List.of("findings", "findingsAge", "chunks", "chunkCount", "summary", "summaryAge").forEach(field -> assertFalse(none.has(field), field));

        Mod.own = report(1, "player");
        JsonObject empty = lagData.snapshot(player);
        assertEquals(new JsonArray(), empty.get("findings"));
        assertEquals(new JsonArray(), empty.get("chunks"));
        assertEquals(0, empty.get("chunkCount").getAsInt());
        assertTrue(empty.has("findingsAge"));
    }

    @Test
    void agesAreSecondsOnTheClockOfTheServer() throws ReflectiveOperationException {
        Mod.own = report(millis - 61_999, "player");
        JsonObject json = lagData.snapshot(player);
        assertEquals(61, json.get("findingsAge").getAsLong());
        assertEquals(61, json.get("summaryAge").getAsLong());

        millis += 1;
        assertEquals(62, lagData.snapshot(player).get("findingsAge").getAsLong());
        millis -= 100_000;
        json = lagData.snapshot(player);
        assertEquals(0, json.get("findingsAge").getAsLong());
        assertEquals(0, json.get("summaryAge").getAsLong());
    }

    @Test
    void adminsGetTheAgeOfEachScan() throws ReflectiveOperationException {
        Mod.own = report(millis - 600_000, "player");
        Mod.world = report(millis - 20_000, "world");
        assertEquals(600, lagData.snapshot(player).get("summaryAge").getAsLong());

        player.admin = true;
        JsonObject json = lagData.snapshot(player);
        assertEquals(600, json.get("findingsAge").getAsLong());
        assertEquals(20, json.get("summaryAge").getAsLong());

        Mod.own = null;
        json = lagData.snapshot(player);
        assertFalse(json.has("findingsAge"));
        assertEquals(20, json.get("summaryAge").getAsLong());
        player.admin = false;
        assertFalse(lagData.snapshot(player).has("summaryAge"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void onlyOwnedRowsAreDiagnosed(boolean admin) throws ReflectiveOperationException {
        player.admin = admin;
        Row mine = new Row(BASE, "block_entity");
        Report own = report(1, "player", mine, new Row(BASE, "ae2_grid"), new Row(NEIGHBOUR, "block_entity"));
        Mod.own = own;
        Mod.world = report(2, "world", new Row(NEIGHBOUR, "block_entity"));

        JsonObject json = lagData.snapshot(player);
        assertEquals(new JsonArray(), json.get("findings"));
        assertEquals(1, Diagnostics.diagnosed.size());
        Report diagnosed = Diagnostics.diagnosed.getFirst();
        assertEquals(List.of(mine), diagnosed.rows());
        assertEquals(List.of(), diagnosed.timeline());
        assertEquals(own.mspt(), diagnosed.mspt());
        assertEquals((admin ? "World" : "Claim") + " scan: 25.00 MSPT, 20.00 TPS", json.get("summary").getAsString());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void chunksAndCountsHoldNothingOfNeighboursOrNetworks(boolean admin) throws ReflectiveOperationException {
        player.admin = admin;
        Row mine = new Row(BASE, "block", "minecraft:hopper", 100, 160);
        Mod.own = report(1, "player", new Row(BASE, "ae2_grid", "ae2:controller", 9_000, 160),
                new Row(NEIGHBOUR, "block", "minecraft:hopper", 8_000, 160), mine);
        Mod.world = report(2, "world", new Row(NEIGHBOUR, "block", "minecraft:hopper", 8_000, 160), mine, mine);
        Diagnostics.diagnosis = report -> List.of(new Finding("Everything", 100, 1, report.rows().getFirst().tp(), report.rows()));

        JsonObject json = lagData.snapshot(player);
        JsonObject finding = json.getAsJsonArray("findings").get(0).getAsJsonObject();
        assertEquals(1, finding.get("count").getAsInt());
        assertEquals("minecraft:hopper", finding.getAsJsonObject("subject").get("id").getAsString());
        assertEquals(JsonParser.parseString("""
                [{"x":-2,"z":2,"dimension":"minecraft:overworld","ms":0.1}]"""), json.get("chunks"));
        assertEquals(1, json.get("chunkCount").getAsInt());

        Claims.owned.clear();
        Diagnostics.diagnosis = report -> List.of();
        json = lagData.snapshot(player);
        assertEquals(new JsonArray(), json.get("findings"));
        assertEquals(new JsonArray(), json.get("chunks"));
        assertEquals(0, json.get("chunkCount").getAsInt());
    }

    @Test
    void diagnosisRunsAgainOnlyForANewScanOrChangedClaims() throws ReflectiveOperationException {
        Row base = new Row(BASE, "block_entity");
        Row farm = new Row(FARM, "block_entity");
        Mod.own = report(1, "player", base, farm);
        JsonObject first = lagData.snapshot(player);
        int rowsRead = Report.rowsRead;
        assertEquals(first, lagData.snapshot(player));
        assertEquals(1, Diagnostics.diagnosed.size());
        assertEquals(2, Row.costsRead);
        assertEquals(rowsRead, Report.rowsRead);

        Claims.owned.remove(FARM);
        assertEquals(1, lagData.snapshot(player).get("chunkCount").getAsInt());
        assertEquals(3, Row.costsRead);
        assertEquals(List.of(base), Diagnostics.diagnosed.getLast().rows());

        Mod.own = report(1, "player", base, farm);
        lagData.snapshot(player);
        assertEquals(3, Diagnostics.diagnosed.size());
    }

    @Test
    void missingInternalsOnlyDropWhatNeedsThem() throws ReflectiveOperationException {
        Mod.own = report(1, "player", new Row(BASE, "block_entity"));
        classes.remove(LagData.DIAGNOSTICS);
        assertEquals(liveAnd("summaryAge", "findingsAge", "chunks", "chunkCount"), lagData.snapshot(player).keySet());

        Mod.own = report(1, "player", new Row(BASE, "block_entity"));
        classes.remove(LagData.CLAIMS);
        assertEquals(liveAnd("summaryAge", "findingsAge"), lagData.snapshot(player).keySet());
    }

    @Test
    void failingDiagnosisOnlyDropsTheFindingsAndIsNotRepeated() throws ReflectiveOperationException {
        Mod.own = report(1, "player", new Row(BASE, "block_entity"));
        Diagnostics.found = null;
        assertEquals(liveAnd("summaryAge", "findingsAge", "chunks", "chunkCount"), lagData.snapshot(player).keySet());
        assertEquals(liveAnd("summaryAge", "findingsAge", "chunks", "chunkCount"), lagData.snapshot(player).keySet());
        assertEquals(1, Diagnostics.diagnosed.size());
    }

    @Test
    void anOlderRowOnlyDropsTheFieldThatNeedsIt() throws ReflectiveOperationException {
        assertOnlyMissing("subject", new RowWithoutName(BASE, "entity", 900, 160));
        assertOnlyMissing("count", new RowWithoutCalls(BASE, "entity", "minecraft:cow", 900));

        Source row = new RowWithoutMicros(BASE, "entity", "minecraft:cow", 160);
        Mod.own = report(1, "player", row);
        Diagnostics.found = List.of(new Finding("Cow", 900, 1, row.tp(), List.of(row)));
        JsonObject json = lagData.snapshot(player);
        assertEquals(liveAnd("summaryAge", "findingsAge", "findings"), json.keySet());
        assertEquals(findingAnd("subject", "count", "why", "fix"), json.getAsJsonArray("findings").get(0).getAsJsonObject().keySet());
    }

    @Test
    void anOlderFindingOnlyDropsTheMissingTip() throws ReflectiveOperationException {
        Row row = new Row(BASE, "block");
        Mod.own = report(1, "player", row);
        Diagnostics.diagnosis = report -> List.of(new FindingWithoutWhy("Hopper", 900, 1, row.tp(), "Fix.", List.of(row)),
                new FindingWithoutFix("Hopper", 800, 1, row.tp(), "Why.", List.of(row)));
        JsonArray findings = lagData.snapshot(player).getAsJsonArray("findings");
        assertEquals(findingAnd("subject", "count", "fix"), findings.get(0).getAsJsonObject().keySet());
        assertEquals(findingAnd("subject", "count", "why"), findings.get(1).getAsJsonObject().keySet());
    }

    @Test
    void aReportWithoutATimeHasNoAge() throws ReflectiveOperationException {
        Mod.own = new UntimedReport("player", 25, 20, List.of(new Row(BASE, "block")));
        assertEquals(liveAnd("chunks", "chunkCount"), lagData.snapshot(player).keySet());
    }

    @Test
    void watchdogWithoutARingOnlyDropsTheAdminSamples() throws ReflectiveOperationException {
        player.admin = true;
        Mod.engine = new Engine(new OldWatchdog());
        Mod.engine.web = new Web();
        assertEquals(Set.of("tps", "mspt", "verdict", "url"), lagData.snapshot(player).keySet());
    }

    @Test
    void onlyAdminsGetTheDashboardLink() throws ReflectiveOperationException {
        Mod.engine.web = new Web();
        assertFalse(lagData.snapshot(player).has("url"));
        player.admin = true;
        assertEquals("http://localhost:8080", lagData.snapshot(player).get("url").getAsString());
    }

    private Class<?> find(String name) throws ClassNotFoundException {
        Class<?> found = classes.get(name);
        if (found == null) {
            throw new ClassNotFoundException(name);
        }
        return found;
    }

    private JsonObject onlyFinding(Source... rows) throws ReflectiveOperationException {
        Mod.own = report(1, "player", rows);
        Diagnostics.found = List.of(new Finding("Finding", 900, 1, rows[0].tp(), List.of(rows)));
        return lagData.snapshot(player).getAsJsonArray("findings").get(0).getAsJsonObject();
    }

    private void assertOnlyMissing(String field, Source row) throws ReflectiveOperationException {
        Set<String> expected = new HashSet<>(findingAnd("subject", "count", "why", "fix"));
        expected.remove(field);
        assertEquals(expected, onlyFinding(row).keySet());
        assertEquals(1, lagData.snapshot(player).get("chunkCount").getAsInt());
    }

    private static Set<String> liveAnd(String... fields) {
        return union(LIVE_FIELDS, fields);
    }

    private static Set<String> findingAnd(String... fields) {
        return union(Set.of("name", "value", "x", "y", "z", "dimension"), fields);
    }

    private static Set<String> union(Set<String> fields, String... more) {
        Set<String> all = new HashSet<>(fields);
        all.addAll(List.of(more));
        return all;
    }

    private static List<Double> samples(JsonObject json) {
        return json.getAsJsonArray("samples").asList().stream().map(sample -> sample.getAsDouble()).toList();
    }

    private static Report report(long timestamp, String scope, Source... rows) {
        return new Report(timestamp, scope, 160, 25, 20, 1, 0, List.of(rows), List.of("tick"));
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(((Unsafe) unsafe.get(null)).allocateInstance(type));
    }

    // Allocated without running constructors, which would need a live server.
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

    // The stubs below have the member names and types that Better-LagWatch declares.
    public static final class Mod {
        private static Engine engine;
        private static Object own;
        private static Object world;

        public static Object latest(ServerPlayer player, boolean admin) {
            return admin ? world : own;
        }
    }

    private static final class Engine {
        private final Object watchdog;
        private Web web;

        private Engine(Object watchdog) {
            this.watchdog = watchdog;
        }
    }

    public static final class Watchdog {
        private double mspt;
        private long[] durations = new long[100];
        private int next;
        private int size;

        private Watchdog(double mspt) {
            this.mspt = mspt;
        }

        private void ring(int next, int size, long... durations) {
            this.next = next;
            this.size = size;
            this.durations = durations;
        }

        public double mspt() {
            return mspt;
        }

        public double tps() {
            return Math.min(20, 1000 / mspt);
        }
    }

    public static final class OldWatchdog {
        public double mspt() {
            return 10;
        }

        public double tps() {
            return 20;
        }
    }

    public static final class Web {
        public String url() {
            return "http://localhost:8080";
        }
    }

    public record Spot(String dim, int x, int y, int z) {
    }

    public interface Source {
        Spot spot();

        default String tp() {
            return "/lagwatch tp " + spot().dim() + " " + spot().x() + " " + spot().y() + " " + spot().z();
        }
    }

    public record Row(Spot spot, String kind, String name, double micros, long calls) implements Source {
        private static int costsRead;

        private Row(Spot spot, String kind) {
            this(spot, kind, "minecraft:hopper", 1_000, 160);
        }

        @Override
        public double micros() {
            costsRead++;
            return micros;
        }
    }

    public record RowWithoutName(Spot spot, String kind, double micros, long calls) implements Source {
    }

    public record RowWithoutMicros(Spot spot, String kind, String name, long calls) implements Source {
    }

    public record RowWithoutCalls(Spot spot, String kind, String name, double micros) implements Source {
    }

    public record Report(long timestamp, String scope, int ticks, double mspt, double tps, long heapBytes, long gcMillis,
            List<? extends Source> rows, List<String> timeline) {
        private static int rowsRead;

        public Report(long timestamp, String scope, int ticks, double mspt, double tps, long heapBytes, long gcMillis, List<? extends Source> rows) {
            this(timestamp, scope, ticks, mspt, tps, heapBytes, gcMillis, rows, List.of());
        }

        @Override
        public List<? extends Source> rows() {
            rowsRead++;
            return rows;
        }
    }

    public record UntimedReport(String scope, double mspt, double tps, List<? extends Source> rows) {
    }

    public record Finding(String simpleName, double impactUs, double percentOfTick, String tp, String simpleWhy, String simpleFix,
            List<? extends Source> rows) {
        private Finding(String simpleName, double impactUs, double percentOfTick, String tp, List<? extends Source> rows) {
            this(simpleName, impactUs, percentOfTick, tp, "Why.", "Fix.", rows);
        }
    }

    public record FindingWithoutWhy(String simpleName, double impactUs, double percentOfTick, String tp, String simpleFix,
            List<? extends Source> rows) {
    }

    public record FindingWithoutFix(String simpleName, double impactUs, double percentOfTick, String tp, String simpleWhy,
            List<? extends Source> rows) {
    }

    public static final class Claims {
        private static Set<Spot> owned;

        public static boolean owns(ServerPlayer player, Spot spot) {
            return owned.contains(spot);
        }
    }

    public static final class Diagnostics {
        private static List<Finding> found;
        private static Function<Report, List<?>> diagnosis;
        private static List<Report> diagnosed;

        public static List<?> findings(Report report) {
            diagnosed.add(report);
            return diagnosis.apply(report);
        }
    }
}
