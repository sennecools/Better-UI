package com.senne.betterui;

import com.google.gson.JsonObject;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimitsDataTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final UUID ME = new UUID(0, 1);
    private static final UUID MATE = new UUID(0, 2);
    private static final UUID STRANGER = new UUID(0, 3);
    private static final BlockPos AT = new BlockPos(0, 64, 0);
    private static final Group CHESTS = new Group("Chests", List.of("minecraft:chest"), 8, 16);
    private static final Group FURNACES = new Group("Furnaces", List.of("minecraft:furnace"), -1, 0);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void reportsAMissingModAsAbsent() {
        assertThrows(ClassNotFoundException.class, () -> LimitsData.read(null));
        assertThrows(ClassNotFoundException.class, () -> LimitsData.highlight(null, OVERWORLD + " 1 2 3"));
        assertFalse(Bridge.snapshot(null).has("limits"));
    }

    @Test
    void listsTheBlocksOfTheWholeTeamNearestFirst() throws ReflectiveOperationException {
        Controller controller = new Controller(List.of(CHESTS, FURNACES), List.of(
                new Placement(new Key(NETHER, 1, 64, 1), CHESTS, ME),
                new Placement(new Key(OVERWORLD, -30, 64, 40), CHESTS, ME),
                new Placement(new Key(OVERWORLD, 2, 65, 1), CHESTS, MATE),
                new Placement(new Key(OVERWORLD, 0, 64, 0), CHESTS, STRANGER)));

        List<JsonObject> groups = read(controller);

        assertEquals("""
                {"name":"Chests","count":2,"limit":8,"teamCount":3,"teamLimit":16,"icon":"minecraft:chest","placed":[\
                {"x":2,"y":65,"z":1,"dimension":"minecraft:overworld","distance":2,"owner":"Player 2"},\
                {"x":-30,"y":64,"z":40,"dimension":"minecraft:overworld","distance":50,"owner":"Player 1"},\
                {"x":1,"y":64,"z":1,"dimension":"minecraft:the_nether","owner":"Player 1"}]}""",
                groups.get(0).toString());
        assertEquals("""
                {"name":"Furnaces","count":0,"limit":-1,"teamCount":0,"teamLimit":0,"icon":"minecraft:furnace","placed":[]}""",
                groups.get(1).toString());
    }

    @ParameterizedTest
    @CsvSource({
        "minecraft:chest, minecraft:chest",
        "minecraft:wall_torch, minecraft:torch",
        "missing:block minecraft:water minecraft:furnace, minecraft:furnace",
        "missing:block minecraft:water, minecraft:barrier"
    })
    void iconIsTheFirstBlockWithAnItem(String blocks, String icon) throws ReflectiveOperationException {
        Group group = new Group("Group", List.of(blocks.split(" ")), 1, 1);

        assertEquals(icon, HubData.string(read(new Controller(List.of(group), List.of())).getFirst(), "icon"));
    }

    @Test
    void boundsTheRowsAndStillReportsEveryGroup() throws ReflectiveOperationException {
        List<Group> groups = IntStream.range(0, 40)
                .mapToObj(i -> new Group("Group " + i, List.of("minecraft:chest"), -1, -1)).toList();
        List<Placement> placements = new ArrayList<>();
        for (int distance = 100; distance > 0; distance--) {
            for (Group group : groups) {
                placements.add(new Placement(new Key(OVERWORLD, distance, 64, 0), group, ME));
            }
        }

        List<JsonObject> entries = read(new Controller(groups, placements));

        assertEquals(40, entries.size());
        int rows = 0;
        for (JsonObject entry : entries) {
            List<JsonObject> placed = HubData.objects(entry, "placed");
            assertEquals(100, entry.get("teamCount").getAsInt());
            assertTrue(placed.size() >= LimitsData.MAX_PLACED / 40);
            assertEquals(1, placed.getFirst().get("distance").getAsInt());
            assertEquals(placed.size(), placed.getLast().get("distance").getAsInt());
            rows += placed.size();
        }
        assertEquals(LimitsData.MAX_PLACED, rows);
    }

    @Test
    void aSmallGroupLeavesItsRowsToTheNext() throws ReflectiveOperationException {
        List<Placement> placements = new ArrayList<>();
        placements.add(new Placement(new Key(OVERWORLD, 1, 64, 0), CHESTS, ME));
        for (int x = 0; x < 1_000; x++) {
            placements.add(new Placement(new Key(OVERWORLD, x, 70, 0), FURNACES, ME));
        }

        List<JsonObject> groups = read(new Controller(List.of(CHESTS, FURNACES), placements));

        assertEquals(1, HubData.objects(groups.get(0), "placed").size());
        assertEquals(LimitsData.MAX_PLACED - 1, HubData.objects(groups.get(1), "placed").size());
    }

    @Test
    void aFailingListKeepsTheRestOfTheSection() throws ReflectiveOperationException {
        Controller controller = new Controller(List.of(CHESTS, FURNACES), List.of(
                new Placement(new Key(OVERWORLD, 1, 64, 0), CHESTS, ME),
                new Placement(new Key(OVERWORLD, 2, 64, 0), FURNACES, ME)));
        controller.engine.broken = CHESTS;

        List<JsonObject> groups = read(controller);

        assertEquals("""
                {"name":"Chests","count":1,"limit":8,"teamCount":1,"teamLimit":16,"icon":"minecraft:chest"}""",
                groups.get(0).toString());
        assertEquals(1, HubData.objects(groups.get(1), "placed").size());
    }

    @Test
    void aVersionWithoutBlocksOrPositionsKeepsItsUsage() throws ReflectiveOperationException {
        JsonObject limits = LimitsData.read(new UsageOnlyController(), ME, OVERWORLD, AT);

        assertEquals("""
                {"groups":[{"name":"Chests","count":3,"limit":8,"teamCount":5,"teamLimit":16}]}""", limits.toString());
    }

    @Test
    void highlightsABlockOfTheTeam() throws ReflectiveOperationException {
        Key pos = new Key("mod:deep/dark", -12, -60, 7);
        Controller controller = new Controller(List.of(CHESTS, FURNACES), List.of(
                new Placement(new Key(OVERWORLD, -12, -60, 7), CHESTS, ME), new Placement(pos, FURNACES, MATE)));
        TestPlayer player = player();

        LimitsData.highlight(controller, player, "mod:deep/dark -12 -60 7");

        assertEquals(List.of(pos), controller.highlighted);
        assertEquals(List.of(player), controller.viewers);
        assertEquals(List.of(), player.chat);
    }

    @ParameterizedTest
    @ValueSource(strings = {"minecraft:overworld 9 64 9", "minecraft:the_nether 1 64 1", "minecraft:overworld 1 64 2"})
    void refusesABlockThatThePlayerMayNotSee(String arg) throws ReflectiveOperationException {
        Controller controller = new Controller(List.of(CHESTS), List.of(
                new Placement(new Key(OVERWORLD, 1, 64, 1), CHESTS, ME),
                new Placement(new Key(OVERWORLD, 9, 64, 9), CHESTS, STRANGER)));
        TestPlayer player = player();

        LimitsData.highlight(controller, player, arg);

        assertEquals(List.of(), controller.highlighted);
        assertEquals(List.of("That block is no longer in your block limits."),
                player.chat.stream().map(Component::getString).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "minecraft:overworld", "minecraft:overworld 1 64", "minecraft:overworld 1 64 1 1",
        "minecraft:overworld  1 64 1", " minecraft:overworld 1 64 1", "overworld 1 64 1", "Minecraft:overworld 1 64 1",
        "minecraft:overworld 1.5 64 1", "minecraft:overworld 1 64 x", "minecraft:overworld 1 64 99999999999",
        "minecraft:overworld 1 64 1\n"})
    void rejectsAMalformedPosition(String arg) throws ReflectiveOperationException {
        Controller controller = new Controller(List.of(CHESTS),
                List.of(new Placement(new Key(OVERWORLD, 1, 64, 1), CHESTS, ME)));
        TestPlayer player = player();

        assertThrows(IllegalArgumentException.class, () -> LimitsData.highlight(controller, player, arg));
        assertEquals(List.of(), controller.highlighted);
    }

    private static List<JsonObject> read(Controller controller) throws ReflectiveOperationException {
        return HubData.objects(LimitsData.read(controller, ME, OVERWORLD, AT), "groups");
    }

    private static TestPlayer player() throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        TestPlayer player = (TestPlayer) ((Unsafe) unsafe.get(null)).allocateInstance(TestPlayer.class);
        player.chat = new ArrayList<>();
        return player;
    }

    // The stubs mirror the public methods of Better-Limits 1.0.0 that the bridge reflects.
    public record Key(String dimension, int x, int y, int z) {
    }

    public record Placement(Key pos, Group group, UUID owner) {
    }

    public record Group(String name, Collection<String> blocks, int perPlayer, int perTeam) {
    }

    public record Usage(int player, int team) {
    }

    public record Settings(Collection<Group> groups) {
    }

    public static final class Engine {
        private final List<Placement> placements;
        private Group broken;

        private Engine(List<Placement> placements) {
            this.placements = placements;
        }

        public Usage usage(UUID player, Group group) {
            return new Usage(of(player, group, false).size(), of(player, group, true).size());
        }

        public List<Placement> list(UUID player, Group group, boolean team) {
            if (group.equals(broken)) {
                throw new IllegalStateException("broken");
            }
            return of(player, group, team);
        }

        private List<Placement> of(UUID player, Group group, boolean team) {
            Set<UUID> owners = team ? Set.of(player, MATE) : Set.of(player);
            return placements.stream()
                    .filter(placement -> placement.group().equals(group) && owners.contains(placement.owner())).toList();
        }
    }

    public static final class Controller {
        private final Settings settings;
        private final Engine engine;
        private final List<Key> highlighted = new ArrayList<>();
        private final List<ServerPlayer> viewers = new ArrayList<>();

        private Controller(List<Group> groups, List<Placement> placements) {
            settings = new Settings(groups);
            engine = new Engine(placements);
        }

        public Settings settings() {
            return settings;
        }

        public Engine engine() {
            return engine;
        }

        public String playerName(UUID player) {
            return "Player " + player.getLeastSignificantBits();
        }

        public void highlight(ServerPlayer player, Key pos) {
            viewers.add(player);
            highlighted.add(pos);
        }
    }

    public record UsageOnlyGroup(String name, int perPlayer, int perTeam) {
    }

    public static final class UsageOnlyController {
        public UsageOnlyController settings() {
            return this;
        }

        public UsageOnlyController engine() {
            return this;
        }

        public Collection<UsageOnlyGroup> groups() {
            return List.of(new UsageOnlyGroup("Chests", 8, 16));
        }

        public Usage usage(UUID player, UsageOnlyGroup group) {
            return new Usage(3, 5);
        }
    }

    // Allocated without running constructors, which would need a live server.
    private static final class TestPlayer extends ServerPlayer {
        private List<Component> chat;

        private TestPlayer() {
            super(null, null, null, null);
        }

        @Override
        public UUID getUUID() {
            return ME;
        }

        @Override
        public void sendSystemMessage(Component message) {
            chat.add(message);
        }
    }
}
