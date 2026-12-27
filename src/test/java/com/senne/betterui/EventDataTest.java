package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import javax.tools.ToolProvider;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventDataTest {
    private static final UUID PLAYER = new UUID(0, 2);
    private static final Predicate<String> EVERY_MOD = mod -> true;
    private static final String MOD = "com.betterevents.BetterEvents";
    private static final String API = "com.betterevents.EventsApi";
    private static final LagData.ClassSource VERSION_1_0 = classes(Map.of(MOD, BetterEvents.class));
    private static final LagData.ClassSource VERSION_1_1 = classes(Map.of(MOD, BetterEvents.class, API, EventsApi.class));

    // Same names, signatures and visibility as Better-Events 1.0.0, which is not on the test classpath.
    private static final Map<String, String> BETTER_EVENTS = Map.of(
            "EventType", """
                    package com.betterevents;
                    public enum EventType {
                        SCAVENGER_HUNT, TRIVIA, PRECISION_CRAFT, BATTLE_BLITZ;
                        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
                    }
                    """,
            "Round", """
                    package com.betterevents;
                    import java.util.List;
                    import java.util.UUID;
                    public record Round(EventType type, String prompt, List<String> targets, List<Entry> standings) {
                        public record Entry(UUID id, String name, int points) {}
                        static Round of(EventType type, int players) {
                            return new Round(type, "Find each item.", List.of("Cake", "Clock"),
                                    java.util.stream.IntStream.rangeClosed(1, players)
                                            .mapToObj(i -> new Entry(new UUID(0, i), "Player" + i, 100 - i)).toList());
                        }
                        public long endMillis() { return 61_500; }
                        public int score(UUID id) {
                            return standings.stream().filter(e -> e.id().equals(id)).mapToInt(Entry::points).sum();
                        }
                        public int rank(UUID id) { return standings.stream().map(Entry::id).toList().indexOf(id) + 1; }
                    }
                    """,
            "Config", """
                    package com.betterevents;
                    import java.util.LinkedHashMap;
                    import java.util.Map;
                    public record Config(int communityGoal) {
                        public record Reward(long coins, long xp, Map<String, Integer> items) {}
                        public record Table(Reward first, Reward second, Reward third, Reward participation, Reward communityGoal) {}
                        public Table activeRewards() {
                            Map<String, Integer> many = new LinkedHashMap<>();
                            many.put("minecraft:diamond", 5);
                            many.put("minecraft:clock", 1);
                            many.put("minecraft:cake", 2);
                            many.put("minecraft:egg", 3);
                            many.put("minecraft:bone", 4);
                            return new Table(new Reward(1500, 250, Map.of("minecraft:diamond", 5, "missing:item", 1)),
                                    new Reward(0, 0, many), new Reward(0, 0, Map.of()), new Reward(50, 0, Map.of()),
                                    new Reward(0, 50, Map.of()));
                        }
                    }
                    """,
            "Presentation", """
                    package com.betterevents;
                    public final class Presentation {
                        static String displayName(EventType type) { return "Event " + type.name().toLowerCase(java.util.Locale.ROOT); }
                        static String instructions(Round round) {
                            return round.prompt() + "\\n" + String.join(", ", round.targets());
                        }
                    }
                    """,
            "Cobblemon", """
                    package com.betterevents;
                    public final class Cobblemon {
                        public static boolean available(EventType type) { return type != EventType.BATTLE_BLITZ; }
                    }
                    """,
            "Controller", """
                    package com.betterevents;
                    public final class Controller {
                        private final Round current;
                        private final Round last;
                        private final int goal;
                        private Controller(Round current, Round last, int goal) {
                            this.current = current;
                            this.last = last;
                            this.goal = goal;
                        }
                        public static Controller fresh() { return new Controller(null, null, 0); }
                        public static Controller idle() { return new Controller(null, Round.of(EventType.TRIVIA, 7), 100); }
                        public static Controller unscored() { return new Controller(null, Round.of(EventType.TRIVIA, 0), 100); }
                        public static Controller hunt() {
                            return new Controller(Round.of(EventType.SCAVENGER_HUNT, 7), Round.of(EventType.TRIVIA, 1), 100);
                        }
                        public static Controller trivia() { return new Controller(Round.of(EventType.TRIVIA, 1), null, 100); }
                        public Round current() { return current; }
                        Round last() { return last; }
                        Config config() { return new Config(goal); }
                        boolean allowed(EventType type) { return type != EventType.PRECISION_CRAFT; }
                        long now() { return 1_000; }
                        long nextStart() { return 31_000; }
                    }
                    """);

    @TempDir
    static Path directory;
    private static Class<?> controllers;

    @BeforeAll
    static void compileBetterEvents() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        controllers = compile("", "");
    }

    @BeforeEach
    void startBetterEvents() throws Exception {
        BetterEvents.controller = controller(controllers, "hunt");
        EventsApi.events = null;
        EventsApi.failure = null;
        EventsApi.player = null;
        EventsApi.answer = null;
    }

    @Test
    void missingModIsReportedAsAbsent() {
        assertThrows(ClassNotFoundException.class, () -> EventData.read(null));
        assertFalse(Bridge.snapshot(null).has("events"));
    }

    @Test
    void runningEventKeepsTheOldFieldsAndGainsTheNewOnes() throws Exception {
        JsonObject events = read("hunt");

        assertEquals("Event scavenger_hunt", events.get("title").getAsString());
        assertEquals(61, events.get("remaining").getAsLong());
        assertEquals(98, events.get("score").getAsInt());
        assertEquals(2, events.get("rank").getAsInt());
        assertEquals(5, events.getAsJsonArray("top").size());
        assertEquals(row("Player1", "99"), events.getAsJsonArray("top").get(0));
        assertFalse(events.has("next"));
        assertEquals("Find each item.\nCake, Clock", events.get("objective").getAsString());
        assertTrue(events.get("canSubmit").getAsBoolean());
        assertEquals("Event trivia", events.get("lastTitle").getAsString());
        assertEquals(1, events.getAsJsonArray("lastTop").size());
        assertEquals(events, JsonParser.parseString(events.toString()));
    }

    @Test
    void onlyScavengerHuntsAcceptSubmissions() throws Exception {
        assertFalse(read("trivia").get("canSubmit").getAsBoolean());
        assertFalse(read("idle").get("canSubmit").getAsBoolean());
    }

    @Test
    void idleShowsTheNextStartAndTheLastResult() throws Exception {
        JsonObject events = read("idle");

        assertEquals(Set.of("next", "canSubmit", "rewards", "types", "lastTitle", "lastTop"), events.keySet());
        assertEquals(30, events.get("next").getAsLong());
        assertEquals("Event trivia", events.get("lastTitle").getAsString());
        assertEquals(5, events.getAsJsonArray("lastTop").size());
        assertEquals(row("Player1", "99"), events.getAsJsonArray("lastTop").get(0));
    }

    @Test
    void lastResultNeedsAFinishedEvent() throws Exception {
        JsonObject fresh = read("fresh");
        assertFalse(fresh.has("lastTitle"));
        assertFalse(fresh.has("lastTop"));

        JsonObject unscored = read("unscored");
        assertEquals("Event trivia", unscored.get("lastTitle").getAsString());
        assertTrue(unscored.getAsJsonArray("lastTop").isEmpty());
    }

    @Test
    void rewardsListWhatThisServerPays() throws Exception {
        assertEquals(JsonParser.parseString("""
                [{"name":"1st place","value":"1,500 coins, 250 XP, 5x Diamond"},
                 {"name":"2nd place","value":"5x Diamond, 1x Clock, 2x Cake, +2 more"},
                 {"name":"Everyone who scores","value":"50 coins"},
                 {"name":"Community goal (100 points)","value":"50 XP"}]
                """), read("idle").get("rewards"));
        assertEquals(JsonParser.parseString("""
                [{"name":"1st place","value":"5x Diamond"},
                 {"name":"2nd place","value":"5x Diamond, 1x Clock, 2x Cake, +2 more"}]
                """), EventData.read(controller(controllers, "fresh"), PLAYER, mod -> false).get("rewards"));
    }

    @Test
    void typesAreLimitedToTheProfileAndInstalledMods() throws Exception {
        assertEquals(JsonParser.parseString("[{\"name\":\"Event scavenger_hunt\"},{\"name\":\"Event trivia\"}]"),
                read("idle").get("types"));
    }

    @ParameterizedTest
    @CsvSource({
            "String instructions(, objective",
            "String id(, canSubmit",
            "Config config(, rewards",
            "boolean available(, types",
            "Round last(, lastTitle lastTop"})
    void incompatibleMemberOnlyDropsItsOwnFields(String member, String fields) throws Exception {
        String renamed = member.replace("(", "Renamed(");
        Set<String> expected = new HashSet<>(read("hunt").keySet());
        expected.removeAll(Set.of(fields.split(" ")));

        assertEquals(expected, EventData.read(controller(compile(member, renamed), "hunt"), PLAYER, EVERY_MOD).keySet());
    }

    @Test
    void failingMemberOnlyDropsItsOwnField() throws Exception {
        Class<?> failing = compile("return new Config(goal);", "throw new NoClassDefFoundError(\"gone\");");

        JsonObject events = EventData.read(controller(failing, "hunt"), PLAYER, EVERY_MOD);

        assertFalse(events.has("rewards"));
        assertEquals("Event scavenger_hunt", events.get("title").getAsString());
        assertTrue(events.has("types"));
    }

    @Test
    void apiSnapshotIsTheWholeSection() throws Exception {
        EventsApi.events = """
                {"id":"word_scramble","round":"1798387200000","title":"Word Scramble","task":"Unscramble DNOIMAD",
                 "canAnswer":true,"answer":{"result":"wrong","count":2}}
                """;
        ServerPlayer player = player();

        assertEquals(JsonParser.parseString(EventsApi.events), EventData.read(player, VERSION_1_1));
        assertSame(player, EventsApi.player);
    }

    @Test
    void versionWithoutTheApiIsReadFromItsController() throws Exception {
        JsonObject events = EventData.read(player(), VERSION_1_0);

        assertEquals("Event scavenger_hunt", events.get("title").getAsString());
        assertEquals(98, events.get("score").getAsInt());
        assertFalse(events.has("canAnswer"));
    }

    @Test
    void stoppedEventsAreReportedByBothVersions() throws Exception {
        BetterEvents.controller = null;

        for (LagData.ClassSource version : List.of(VERSION_1_0, VERSION_1_1)) {
            ServerPlayer player = player();
            assertEquals("Better-Events is not running",
                    assertThrows(ReflectiveOperationException.class, () -> EventData.read(player, version)).getMessage());
        }
    }

    @Test
    void brokenApiNeverFallsBackToTheController() throws Exception {
        ServerPlayer player = player();
        EventsApi.failure = new IllegalStateException("broken");

        assertSame(EventsApi.failure,
                assertThrows(InvocationTargetException.class, () -> EventData.read(player, VERSION_1_1)).getCause());
        assertThrows(NoSuchMethodException.class,
                () -> EventData.read(player, classes(Map.of(MOD, BetterEvents.class, API, Object.class))));
    }

    @Test
    void answerGoesToTheApiUnchanged() throws Exception {
        ServerPlayer player = player();

        EventData.answer(player, "Mace of Doom", VERSION_1_1);

        assertSame(player, EventsApi.player);
        assertEquals("Mace of Doom", EventsApi.answer);
    }

    @Test
    void answerNeedsTheApi() throws Exception {
        ServerPlayer player = player();
        assertThrows(ClassNotFoundException.class, () -> EventData.answer(player, "diamond", VERSION_1_0));

        EventsApi.failure = new IllegalStateException("broken");
        assertThrows(InvocationTargetException.class, () -> EventData.answer(player, "diamond", VERSION_1_1));
    }

    private static LagData.ClassSource classes(Map<String, Class<?>> found) {
        return name -> {
            Class<?> type = found.get(name);
            if (type == null) {
                throw new ClassNotFoundException(name);
            }
            return type;
        };
    }

    private static ServerPlayer player() throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return (ServerPlayer) ((Unsafe) unsafe.get(null)).allocateInstance(TestPlayer.class);
    }

    private static JsonObject read(String scenario) throws ReflectiveOperationException {
        return EventData.read(controller(controllers, scenario), PLAYER, EVERY_MOD);
    }

    private static Object controller(Class<?> type, String scenario) throws ReflectiveOperationException {
        return type.getMethod(scenario).invoke(null);
    }

    private static JsonObject row(String name, String value) {
        JsonObject row = new JsonObject();
        row.addProperty("name", name);
        row.addProperty("value", value);
        return row;
    }

    private static Class<?> compile(String original, String replacement) throws IOException, ClassNotFoundException {
        Path root = Files.createTempDirectory(directory, "betterevents");
        for (Map.Entry<String, String> source : BETTER_EVENTS.entrySet()) {
            Files.writeString(root.resolve(source.getKey() + ".java"), source.getValue().replace(original, replacement));
        }
        String[] files = BETTER_EVENTS.keySet().stream().map(name -> root.resolve(name + ".java").toString()).toArray(String[]::new);
        String[] arguments = new String[files.length + 3];
        arguments[0] = "-proc:none";
        arguments[1] = "-d";
        arguments[2] = root.toString();
        System.arraycopy(files, 0, arguments, 3, files.length);
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, arguments));
        URLClassLoader loader = new URLClassLoader(new URL[] {root.toUri().toURL()}, EventDataTest.class.getClassLoader());
        return Class.forName("com.betterevents.Controller", true, loader);
    }

    // Allocated without running constructors, which would need a live server.
    private static final class TestPlayer extends ServerPlayer {
        private TestPlayer() {
            super(null, null, null, null);
        }

        @Override
        public UUID getUUID() {
            return PLAYER;
        }
    }

    public static final class BetterEvents {
        private static Object controller;

        public static Object controller() {
            return controller;
        }
    }

    // The public methods that Better-Events 1.1.0 declares.
    public static final class EventsApi {
        private static String events;
        private static RuntimeException failure;
        private static ServerPlayer player;
        private static String answer;

        public static String snapshot(ServerPlayer player) {
            called(player);
            return events;
        }

        public static String answer(ServerPlayer player, String text) {
            called(player);
            answer = text;
            return "right";
        }

        private static void called(ServerPlayer caller) {
            if (failure != null) {
                throw failure;
            }
            player = caller;
        }
    }
}
