package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/** Reads the live tick window and the latest reports of Better-LagWatch. Server thread only. */
final class LagData {
    static final String MOD = "com.betterlagwatch.BetterLagWatch";
    static final String CLAIMS = "com.betterlagwatch.integration.Claims";
    static final String DIAGNOSTICS = "com.betterlagwatch.report.Diagnostics";
    static final int MAX_SAMPLES = 100;
    static final int MAX_FINDINGS = 5;
    static final int MAX_CHUNKS = 64;
    static final int MAX_TIP_LENGTH = 256;
    static final int MAX_ID_LENGTH = 128;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int ADMIN_PERMISSION = 2;
    private static final double TICK_BUDGET_MS = 50;
    private static final double HEAVY_LAG_TPS = 15;
    private static final double NANOS_PER_MILLI = 1_000_000;
    private static final double MICROS_PER_MILLI = 1000;
    private static final long SAMPLE_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(1);
    private static final long SAMPLE_MAX_AGE_NANOS = TimeUnit.MINUTES.toNanos(10);

    private static final Set<String> ENTITY_KINDS = Set.of("entity", "create_entity");

    private static final LagData LIVE = new LagData(name -> Class.forName(name), System::nanoTime, System::currentTimeMillis);

    private final ClassSource classes;
    private final LongSupplier nanoClock;
    private final LongSupplier wallClock;
    private final Map<Accessor, Method> accessors = new HashMap<>();
    private final Set<String> reported = new HashSet<>();
    private final Map<ServerPlayer, Base> bases = new WeakHashMap<>();
    private final Deque<Sample> averages = new ArrayDeque<>();
    private WeakReference<Object> averagedEngine = new WeakReference<>(null);

    LagData(ClassSource classes, LongSupplier nanoClock, LongSupplier wallClock) {
        this.classes = classes;
        this.nanoClock = nanoClock;
        this.wallClock = wallClock;
    }

    @FunctionalInterface
    interface ClassSource {
        Class<?> find(String name) throws ClassNotFoundException;
    }

    @FunctionalInterface
    private interface Part {
        void addTo(JsonObject json) throws ReflectiveOperationException;
    }

    private record Accessor(Class<?> type, String name) {
    }

    private record Sample(long nanos, double mspt) {
    }

    private record Chunk(String dimension, int x, int z) {
    }

    private record OwnRow(Object row, Chunk chunk) {
    }

    /** The fields made from one claim scan, which stay valid while the player owns the same scanned chunks. */
    private record Base(Object report, Map<Chunk, Object> spots, Set<Chunk> owned, JsonObject fields) {
    }

    static JsonObject read(ServerPlayer p) throws ReflectiveOperationException {
        return LIVE.snapshot(p);
    }

    JsonObject snapshot(ServerPlayer p) throws ReflectiveOperationException {
        Class<?> mod = classes.find(MOD);
        Object engine = field(mod, null, "engine");
        if (engine == null) {
            throw new ReflectiveOperationException("Better-LagWatch is not running");
        }

        boolean admin = p != null && p.hasPermissions(ADMIN_PERMISSION);
        JsonObject json = new JsonObject();
        Object watchdog = field(engine.getClass(), engine, "watchdog");
        double mspt = (double) call(watchdog, "mspt");
        // Better-LagWatch measures nothing during its startup grace period and then reports 0.
        if (mspt > 0) {
            double tps = (double) call(watchdog, "tps");
            json.addProperty("tps", tps);
            json.addProperty("mspt", mspt);
            json.addProperty("verdict", verdict(tps, mspt));
            recordAverage(engine, mspt);
            // Better-LagWatch shows its server-wide tick timeline to admins only.
            isolated("samples", json, admin ? target -> addSamples(target, ticks(watchdog), false)
                    : target -> addSamples(target, averages.stream().map(Sample::mspt).toList(), true));
        }
        if (p == null) {
            return json;
        }

        Object own = latest(mod, p, false);
        Object report = newest(own, admin ? latest(mod, p, true) : null);
        if (report != null) {
            json.addProperty("summary", summary(report));
            isolated("summary age", json, target -> target.addProperty("summaryAge", age(report)));
        }
        if (own == null) {
            bases.remove(p);
        } else {
            isolated("findings age", json, target -> target.addProperty("findingsAge", age(own)));
            isolated("own claims", json, target -> base(p, own).fields().entrySet()
                    .forEach(field -> target.add(field.getKey(), field.getValue())));
        }
        // The dashboard shows server-wide data, so Better-LagWatch links it to admins only.
        Object web = admin ? field(engine.getClass(), engine, "web") : null;
        if (web != null) {
            json.addProperty("url", (String) call(web, "url"));
        }
        return json;
    }

    // An older Better-LagWatch without these internals keeps every other field.
    private void isolated(String name, JsonObject json, Part part) {
        try {
            part.addTo(json);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            if (reported.add(name + ' ' + unavailable)) {
                LOGGER.warn("Better-UI could not read the {} of Better-LagWatch", name, unavailable);
            }
        }
    }

    // The words and limits of the Better-LagWatch dashboard.
    private static String verdict(double tps, double mspt) {
        if (tps < HEAVY_LAG_TPS) {
            return "Heavy Lag";
        }
        return mspt > TICK_BUDGET_MS ? "Lagging" : "Smooth";
    }

    private void recordAverage(Object engine, double mspt) {
        if (averagedEngine.get() != engine) {
            averagedEngine = new WeakReference<>(engine);
            averages.clear();
        }
        long now = nanoClock.getAsLong();
        averages.removeIf(sample -> now - sample.nanos() > SAMPLE_MAX_AGE_NANOS);
        if (!averages.isEmpty() && now - averages.getLast().nanos() < SAMPLE_INTERVAL_NANOS) {
            return;
        }
        averages.addLast(new Sample(now, mspt));
        if (averages.size() > MAX_SAMPLES) {
            averages.removeFirst();
        }
    }

    // The watchdog keeps a ring, so the oldest tick is the one that will be overwritten next.
    private static List<Double> ticks(Object watchdog) throws ReflectiveOperationException {
        Class<?> type = watchdog.getClass();
        long[] durations = (long[]) field(type, watchdog, "durations");
        int next = (int) field(type, watchdog, "next");
        int count = Math.min((int) field(type, watchdog, "size"), MAX_SAMPLES);
        List<Double> ticks = new ArrayList<>(count);
        for (int age = count; age > 0; age--) {
            ticks.add(durations[Math.floorMod(next - age, durations.length)] / NANOS_PER_MILLI);
        }
        return ticks;
    }

    private static void addSamples(JsonObject json, List<Double> samples, boolean averaged) {
        JsonArray array = new JsonArray(samples.size());
        samples.forEach(mspt -> array.add(Math.round(mspt * 100) / 100.0));
        json.add("samples", array);
        json.addProperty("samplesAveraged", averaged);
    }

    // Claims can change after a scan, so ownership is checked for every snapshot and the rows are only read again when it changed.
    private Base base(ServerPlayer p, Object report) throws ReflectiveOperationException {
        Base known = bases.get(p);
        boolean sameReport = known != null && known.report() == report;
        Map<Chunk, Object> spots = sameReport ? known.spots() : spots(report);
        Set<Chunk> owned = owned(p, spots);
        if (!sameReport || !known.owned().equals(owned)) {
            List<OwnRow> rows = ownRows(report, owned);
            JsonObject fields = new JsonObject();
            isolated("findings", fields, target -> target.add("findings", diagnose(report, rows)));
            isolated("chunks", fields, target -> addChunks(target, rows));
            known = new Base(report, spots, owned, fields);
            bases.put(p, known);
        }
        return known;
    }

    private Map<Chunk, Object> spots(Object report) throws ReflectiveOperationException {
        Map<Chunk, Object> spots = new HashMap<>();
        for (Object row : (List<?>) call(report, "rows")) {
            Object spot = call(row, "spot");
            spots.putIfAbsent(chunk(spot), spot);
        }
        return spots;
    }

    private Set<Chunk> owned(ServerPlayer p, Map<Chunk, Object> spots) throws ReflectiveOperationException {
        Set<Chunk> owned = new HashSet<>();
        if (spots.isEmpty()) {
            return owned;
        }
        Method owns = classes.find(CLAIMS).getMethod("owns", ServerPlayer.class, spots.values().iterator().next().getClass());
        for (Map.Entry<Chunk, Object> entry : spots.entrySet()) {
            if ((boolean) owns.invoke(null, p, entry.getValue())) {
                owned.add(entry.getKey());
            }
        }
        return owned;
    }

    private List<OwnRow> ownRows(Object report, Set<Chunk> owned) throws ReflectiveOperationException {
        List<OwnRow> rows = new ArrayList<>();
        for (Object row : (List<?>) call(report, "rows")) {
            // An AE2 grid can span several claims, so its total would reveal the load of other players.
            if (call(row, "kind").equals("ae2_grid")) {
                continue;
            }
            Chunk chunk = chunk(call(row, "spot"));
            if (owned.contains(chunk)) {
                rows.add(new OwnRow(row, chunk));
            }
        }
        return rows;
    }

    // Only an AE2 grid contains the time of other rows, so the own rows of a chunk can be added up.
    private void addChunks(JsonObject json, List<OwnRow> rows) throws ReflectiveOperationException {
        Map<Chunk, Double> costs = new LinkedHashMap<>();
        for (OwnRow own : rows) {
            double micros = (double) call(own.row(), "micros");
            if (micros > 0) {
                costs.merge(own.chunk(), micros, Double::sum);
            }
        }
        JsonArray chunks = new JsonArray();
        costs.entrySet().stream().sorted(Map.Entry.<Chunk, Double>comparingByValue().reversed()).limit(MAX_CHUNKS).forEach(cost -> {
            JsonObject chunk = new JsonObject();
            chunk.addProperty("x", cost.getKey().x());
            chunk.addProperty("z", cost.getKey().z());
            chunk.addProperty("dimension", cost.getKey().dimension());
            chunk.addProperty("ms", cost.getValue() / MICROS_PER_MILLI);
            chunks.add(chunk);
        });
        json.add("chunks", chunks);
        json.addProperty("chunkCount", costs.size());
    }

    private JsonArray diagnose(Object report, List<OwnRow> rows) throws ReflectiveOperationException {
        // A report without a timeline has no server-wide findings.
        Object visible = report.getClass()
                .getConstructor(long.class, String.class, int.class, double.class, double.class, long.class, long.class, List.class)
                .newInstance(call(report, "timestamp"), call(report, "scope"), call(report, "ticks"), call(report, "mspt"),
                        call(report, "tps"), call(report, "heapBytes"), call(report, "gcMillis"),
                        rows.stream().map(OwnRow::row).toList());
        List<?> found = (List<?>) classes.find(DIAGNOSTICS).getMethod("findings", report.getClass()).invoke(null, visible);
        JsonArray findings = new JsonArray();
        for (Object finding : found) {
            // Findings are sorted by impact, and an impact of 0 means that the cost was not measured.
            if (findings.size() == MAX_FINDINGS || (double) call(finding, "impactUs") <= 0) {
                break;
            }
            findings.add(finding(report, finding));
        }
        return findings;
    }

    private JsonObject finding(Object report, Object finding) throws ReflectiveOperationException {
        Object source = source(finding);
        Object spot = call(source, "spot");
        JsonObject json = new JsonObject();
        json.addProperty("name", (String) call(finding, "simpleName"));
        json.addProperty("value", String.format(Locale.ROOT, "%.2f ms/t (%.1f%%)",
                (double) call(finding, "impactUs") / MICROS_PER_MILLI, (double) call(finding, "percentOfTick")));
        json.addProperty("x", (int) call(spot, "x"));
        json.addProperty("y", (int) call(spot, "y"));
        json.addProperty("z", (int) call(spot, "z"));
        json.addProperty("dimension", (String) call(spot, "dim"));
        isolated("finding subject", json, target -> addSubject(target, source));
        isolated("finding count", json, target -> addCount(target, report, finding));
        isolated("finding cause", json, target -> target.addProperty("why", tip(finding, "simpleWhy")));
        isolated("finding fix", json, target -> target.addProperty("fix", tip(finding, "simpleFix")));
        return json;
    }

    private void addSubject(JsonObject json, Object source) throws ReflectiveOperationException {
        String name = (String) call(source, "name");
        ResourceLocation id = ResourceLocation.tryParse(name);
        // A name without a namespace would silently become a minecraft id.
        if (id == null || !id.toString().equals(name) || name.length() > MAX_ID_LENGTH) {
            return;
        }
        String kind = (String) call(source, "kind");
        JsonObject subject = new JsonObject();
        // AE2 parts such as buses are items without a block of their own.
        subject.addProperty("kind", ENTITY_KINDS.contains(kind) ? "entity" : kind.equals("ae2_node") ? "item" : "block");
        subject.addProperty("id", name);
        json.add("subject", subject);
    }

    // Entities of one type on one block share a row, so only their calls tell how many there were on average.
    private void addCount(JsonObject json, Object report, Object finding) throws ReflectiveOperationException {
        long count = 0;
        long entityCalls = 0;
        for (Object row : (List<?>) call(finding, "rows")) {
            if (ENTITY_KINDS.contains((String) call(row, "kind"))) {
                entityCalls += (long) call(row, "calls");
            } else {
                count++;
            }
        }
        int ticks = (int) call(report, "ticks");
        if (ticks > 0) {
            count += Math.round((double) entityCalls / ticks);
        }
        if (count > 0) {
            json.addProperty("count", count);
        }
    }

    private String tip(Object finding, String accessor) throws ReflectiveOperationException {
        String tip = (String) call(finding, accessor);
        return tip.substring(0, Math.min(tip.length(), MAX_TIP_LENGTH));
    }

    // A finding only names its most expensive source through that row's teleport command.
    private Object source(Object finding) throws ReflectiveOperationException {
        Object command = call(finding, "tp");
        for (Object row : (List<?>) call(finding, "rows")) {
            if (call(row, "tp").equals(command)) {
                return row;
            }
        }
        throw new ReflectiveOperationException("A Better-LagWatch finding has no source");
    }

    private Chunk chunk(Object spot) throws ReflectiveOperationException {
        return new Chunk((String) call(spot, "dim"), (int) call(spot, "x") >> 4, (int) call(spot, "z") >> 4);
    }

    private static Object latest(Class<?> mod, ServerPlayer p, boolean world) throws ReflectiveOperationException {
        return mod.getMethod("latest", ServerPlayer.class, boolean.class).invoke(null, p, world);
    }

    // Admins have both a server-wide report and their own scan; the newest one counts.
    private Object newest(Object own, Object world) throws ReflectiveOperationException {
        if (own == null || world == null) {
            return own == null ? world : own;
        }
        return (long) call(world, "timestamp") > (long) call(own, "timestamp") ? world : own;
    }

    // Counted here, because the clock of a player can be wrong.
    private long age(Object report) throws ReflectiveOperationException {
        return Math.max(0, TimeUnit.MILLISECONDS.toSeconds(wallClock.getAsLong() - (long) call(report, "timestamp")));
    }

    private String summary(Object report) throws ReflectiveOperationException {
        String title = switch ((String) call(report, "scope")) {
            case "auto" -> "Automatic scan";
            case "world" -> "World scan";
            default -> "Claim scan";
        };
        return String.format(Locale.ROOT, "%s: %.2f MSPT, %.2f TPS", title,
                (double) call(report, "mspt"), (double) call(report, "tps"));
    }

    private static Object field(Class<?> owner, Object target, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    // A scan can hold thousands of rows, so each accessor is looked up only once.
    private Object call(Object target, String name) throws ReflectiveOperationException {
        Accessor key = new Accessor(target.getClass(), name);
        Method method = accessors.get(key);
        if (method == null) {
            method = key.type().getMethod(name);
            accessors.put(key, method);
        }
        return method.invoke(target);
    }
}
