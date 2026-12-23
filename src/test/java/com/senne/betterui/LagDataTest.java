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

    private final Map<String, Class<?>> classes = new HashMap<>(Map.of(
            LagData.MOD, Mod.class, LagData.CLAIMS, Claims.class, LagData.DIAGNOSTICS, Diagnostics.class));

    private long nanos = -5;
    private final LagData lagData = new LagData(this::find, () -> nanos);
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
        Diagnostics.diagnosed = new ArrayList<>();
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
        Row cheap = new Row(BASE, "block_entity");
        Row costly = new Row(FARM, "block_entity");
        Mod.own = report(1, "player", cheap, costly);
        Diagnostics.found = List.of(new Finding("Hopper", 1_234, 3.41, costly.tp(), List.of(cheap, costly)),
                new Finding("Loaded chunks", 0, 0, "", List.of()));

        assertEquals(JsonParser.parseString("""
                [{"name":"Hopper","value":"1.23 ms/t (3.4%)","x":100,"y":70,"z":100,"dimension":"minecraft:the_nether"}]"""),
                lagData.snapshot(player).get("findings"));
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
        assertFalse(lagData.snapshot(player).has("findings"));
        Mod.own = report(1, "player");
        assertEquals(new JsonArray(), lagData.snapshot(player).get("findings"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void onlyOwnedRowsAreDiagnosed(boolean admin) throws ReflectiveOperationException {
        player.admin = admin;
        Row mine = new Row(BASE, "block_entity");
        Mod.own = report(1, "player", mine, new Row(BASE, "ae2_grid"), new Row(NEIGHBOUR, "block_entity"));
        Mod.world = report(2, "world", new Row(NEIGHBOUR, "block_entity"));

        JsonObject json = lagData.snapshot(player);
        assertEquals(new JsonArray(), json.get("findings"));
        assertEquals(1, Diagnostics.diagnosed.size());
        Report diagnosed = Diagnostics.diagnosed.getFirst();
        assertEquals(List.of(mine), diagnosed.rows());
        assertEquals(List.of(), diagnosed.timeline());
        assertEquals(Mod.own.mspt(), diagnosed.mspt());
        assertEquals((admin ? "World" : "Claim") + " scan: 25.00 MSPT, 20.00 TPS", json.get("summary").getAsString());
    }

    @Test
    void diagnosisRunsAgainOnlyForANewScanOrChangedClaims() throws ReflectiveOperationException {
        Row base = new Row(BASE, "block_entity");
        Row farm = new Row(FARM, "block_entity");
        Mod.own = report(1, "player", base, farm);
        lagData.snapshot(player);
        lagData.snapshot(player);
        assertEquals(1, Diagnostics.diagnosed.size());

        Claims.owned.remove(FARM);
        lagData.snapshot(player);
        assertEquals(List.of(base), Diagnostics.diagnosed.getLast().rows());

        Mod.own = report(1, "player", base, farm);
        lagData.snapshot(player);
        assertEquals(3, Diagnostics.diagnosed.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {LagData.CLAIMS, LagData.DIAGNOSTICS})
    void missingInternalsOnlyDropTheFindings(String missing) throws ReflectiveOperationException {
        Mod.own = report(1, "player", new Row(BASE, "block_entity"));
        classes.remove(missing);
        assertEquals(Set.of("tps", "mspt", "verdict", "samples", "samplesAveraged", "summary"), lagData.snapshot(player).keySet());
    }

    @Test
    void failingDiagnosisOnlyDropsTheFindings() throws ReflectiveOperationException {
        Mod.own = report(1, "player", new Row(BASE, "block_entity"));
        Diagnostics.found = null;
        JsonObject json = lagData.snapshot(player);
        assertFalse(json.has("findings"));
        assertTrue(json.has("summary"));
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

    private static List<Double> samples(JsonObject json) {
        return json.getAsJsonArray("samples").asList().stream().map(sample -> sample.getAsDouble()).toList();
    }

    private static Report report(long timestamp, String scope, Row... rows) {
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
        private static Report own;
        private static Report world;

        public static Report latest(ServerPlayer player, boolean admin) {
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

    public record Row(Spot spot, String kind) {
        public String tp() {
            return "/lagwatch tp " + spot.dim() + " " + spot.x() + " " + spot.y() + " " + spot.z();
        }
    }

    public record Report(long timestamp, String scope, int ticks, double mspt, double tps, long heapBytes, long gcMillis, List<Row> rows,
            List<String> timeline) {
        public Report(long timestamp, String scope, int ticks, double mspt, double tps, long heapBytes, long gcMillis, List<Row> rows) {
            this(timestamp, scope, ticks, mspt, tps, heapBytes, gcMillis, rows, List.of());
        }
    }

    public record Finding(String simpleName, double impactUs, double percentOfTick, String tp, List<Row> rows) {
    }

    public static final class Claims {
        private static Set<Spot> owned;

        public static boolean owns(ServerPlayer player, Spot spot) {
            return owned.contains(spot);
        }
    }

    public static final class Diagnostics {
        private static List<Finding> found;
        private static List<Report> diagnosed;

        public static List<Finding> findings(Report report) {
            diagnosed.add(report);
            return List.copyOf(found);
        }
    }
}
