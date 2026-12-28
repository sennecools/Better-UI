package com.senne.betterui;

import com.mojang.serialization.Lifecycle;
import com.senne.betterui.Pictures.Catalog;
import com.senne.betterui.Pictures.Reward;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PicturesTest {
    private static final String KIND = "minecraft:crafting_table";

    private static Map<Item, String> titles;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        titles = Map.of(Items.BREAD, "Bread", Items.HOPPER, "Steel Casing", Items.ANVIL, "Plate", Items.CLOCK, "Gear", Items.COMPASS, "Gear");
    }

    @AfterAll
    static void stopClient() throws Exception {
        Pictures.clear();
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void readTheGame() {
        Pictures.clear();
        readAll();
    }

    @ParameterizedTest
    @CsvSource({
            "Honey Bottle, honey_bottle",
            "Hay Block, hay_block",
            "Glow Ink Sac, glow_ink_sac",
            "Quartz, quartz",
            "Slime Ball, slime_ball",
            "Target, target",
            "minecraft:honey_bottle, honey_bottle",
            "honey_bottle:, ''",
            "Hay Bale, ''",
            "honey bottle, ''",
            "honey_bottle, ''",
            "Honey  Bottle, ''",
            "Honey Bottles, ''",
            "Air, ''",
            "minecraft:air, ''",
            "minecraft:no_such_item, ''",
            "no_such_mod:steel_casing, ''",
            "Not an id: at all, ''",
            "'', ''"
    })
    void itemIsTheExactWayBackFromAStep(String name, String expected) {
        assertPicture(expected, Pictures.item(name));
    }

    @Test
    void theBrewedStepIsThatPotion() {
        ItemStack potion = Pictures.item("Potion of Healing II");

        assertPicture("potion", potion);
        assertTrue(potion.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.STRONG_HEALING));
        assertPicture("", Pictures.item("Potion of Healing"));
    }

    @ParameterizedTest
    @CsvSource({
            "Zombie, zombie_head",
            "Creeper, creeper_head",
            "Skeleton, skeleton_skull",
            "Wither Skeleton, wither_skeleton_skull",
            "Piglin, piglin_head",
            "Ender Dragon, dragon_head",
            "Magma Cube, magma_cube_spawn_egg",
            "Enderman, enderman_spawn_egg",
            "minecraft:witch, witch_spawn_egg",
            "Pig, pig_spawn_egg",
            "Item Frame, ''",
            "Unknown Beast, ''",
            "no_such_mod:zombie, ''",
            "zombie, ''",
            "'', ''"
    })
    void mobIsItsHeadOrElseItsSpawnEgg(String name, String expected) {
        assertPicture(expected, Pictures.mob(name));
    }

    @ParameterizedTest
    @CsvSource({
            "scavenger_hunt, Scavenger Hunt, spyglass",
            "'', Scavenger Hunt, spyglass",
            "'', Fishing Derby, fishing_rod",
            "'', Trivia, book",
            "'', Word Scramble, name_tag",
            "'', Variety Mob Bounty, iron_sword",
            "'', Precision Craft, crafting_table",
            "trivia, A title of the server, book",
            "a_newer_id, Trivia, book",
            "a_newer_id, Mining Rush, firework_rocket",
            "'', Mining Rush, firework_rocket",
            "type_catch_contest, Type Catch Contest, firework_rocket",
            "'', '', ''"
    })
    void eventGoesByIdAndThenByTitle(String id, String title, String expected) {
        assertPicture(expected, Pictures.event(id, title));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Craft 48 Bread|bread",
            "Craft 256 Torches|torch",
            "Craft 1,024 Stone Bricks|stone_bricks",
            "Craft 6 Golden Apples|golden_apple",
            "Craft 12 TNT|tnt",
            "Craft a Beacon|beacon",
            "Craft an Anvil|anvil",
            "Collect 48 Slimeballs|slime_ball",
            "Collect 128 Nether Quartz|quartz",
            "Collect 64 Raw Iron|raw_iron",
            "Mine 48 Coal Ore|coal_ore",
            "Mine Stone|stone",
            "Defeat 12 Creepers|creeper_head",
            "Defeat 15 Zombies|zombie_head",
            "Defeat 30 Wither Skeletons|wither_skeleton_skull",
            "Defeat 5 Witches|witch_spawn_egg",
            "Defeat 10 Chickens|chicken_spawn_egg"
    })
    void challengeIsTheThingInItsTitle(String title, String expected) {
        assertPicture(expected, Pictures.challenge(title, KIND));
        assertPicture(expected, Pictures.challenge(title + "\nOnly in the Overworld", KIND));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Mine 768 blocks", "Craft 64 items", "Chop 192 logs", "Defeat 50 hostile mobs", "Collect 64 raw meat",
            "Defeat 25 Zombies, Husks or Drowned", "Mine 1024 Deepslate or Tuff", "Craft 12 pieces of Iron Armor",
            "Catch 3 Water-type Pokémon", "Play actively for 45 minutes", "Complete quest: Collect 5 Diamonds", "Trade 5 Emeralds",
            "Craft 3 Music Discs", "Craft 3 Maps", "Defeat 5 Diamonds", "Craft 5 Zombies", "Craft 5 s", "Craft 5 es", "Craft", "", "\n"
    })
    void anyOtherChallengeIsThePictureOfItsKind(String title) {
        assertPicture("crafting_table", Pictures.challenge(title, KIND));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Not an id", "no_such_mod:thing", "minecraft:air"})
    void challengeWithoutAnyKnownPictureIsEmpty(String kindIcon) {
        assertPicture("", Pictures.challenge("Mine 768 blocks", kindIcon));
        assertPicture("bread", Pictures.challenge("Craft 48 Bread", kindIcon));
    }

    @ParameterizedTest
    @CsvSource({
            "ITEM, minecraft:diamond, diamond",
            "ITEM, minecraft:wall_torch, torch",
            "BLOCK, minecraft:hopper, hopper",
            "BLOCK, minecraft:redstone_wire, redstone",
            "BLOCK, minecraft:diamond, diamond",
            "BLOCK, minecraft:water, ''",
            "ENTITY, minecraft:zombie, zombie_head",
            "ENTITY, minecraft:cow, cow_spawn_egg",
            "ENTITY, minecraft:diamond, ''",
            "POTION, minecraft:strong_healing, potion",
            "ITEM, minecraft:strong_healing, ''"
    })
    void subjectIsLookedUpInItsOwnRegistry(HubExtras.Kind kind, String id, String expected) {
        assertPicture(expected, Pictures.subject(new HubExtras.Subject(kind, ResourceLocation.parse(id))));
    }

    @ParameterizedTest
    @EnumSource(HubExtras.Kind.class)
    void subjectOfAMissingModOrAirIsEmpty(HubExtras.Kind kind) {
        assertPicture("", Pictures.subject(new HubExtras.Subject(kind, ResourceLocation.parse("no_such_mod:zombie"))));
        assertPicture("", Pictures.subject(new HubExtras.Subject(kind, ResourceLocation.parse("minecraft:air"))));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1,500 coins, 250 XP, 5x Diamond|COIN 1,500; XP 250; diamond 5",
            "1 coin|COIN 1",
            "8x Bottle o' Enchanting|experience_bottle 8",
            "5x Diamond, 1x Clock, 2x Cake, +2 more|diamond 5; clock 1; cake 2; text +2 more",
            "150 coins, 1x Allthemodium Nugget, 100 XP|COIN 150; text 1x Allthemodium Nugget; XP 100",
            "2x Gear, Large, 3x Emerald|text 2x Gear, Large; emerald 3",
            "1x Music Disc|text 1x Music Disc",
            "1x Slime Ball|text 1x Slime Ball",
            "1x Air|text 1x Air",
            "Flame trail, 650 coins|text Flame trail; COIN 650",
            "$5.00|COIN $5.00",
            "$650|COIN $650",
            "$1,250.50|COIN $1,250.50",
            "12.50 coins|COIN 12.50",
            "1.00 coin|COIN 1.00",
            "$300.00, 150 XP, 3x Diamond|COIN $300.00; XP 150; diamond 3",
            "Sparkle trail, $5.00, +2 claim chunks, +1 homes|text Sparkle trail; COIN $5.00; text +2 claim chunks; text +1 homes",
            "Flame trail, Title, 1,012.50 coins, +1 homes|text Flame trail, Title; COIN 1,012.50; text +1 homes",
            "Something else, and more|text Something else, and more"
    })
    void rewardsKeepTheirOrderAndEveryUnknownText(String value, String expected) {
        assertEquals(expected, Pictures.rewards(value).stream().map(PicturesTest::describe).collect(Collectors.joining("; ")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "$", "$5.", "$.50", "$1,50", "$ 5.00", "-$5.00", "US$5.00", "\u20ac5.00", "$5.00 coins", "$5.00 hat", "Hat, $5 off", "5.00",
            "12.50", "12.50 Diamond", "12.50 XP", "1.5x Diamond", "1,50 coins", "12.50 coinsx", "Level 10: $5.00", "$5x Diamond"
    })
    void anythingLikeAnAmountStaysText(String value) {
        assertEquals("text " + value, Pictures.rewards(value).stream().map(PicturesTest::describe).collect(Collectors.joining("; ")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void noRewardIsNoPart(String value) {
        assertEquals(List.of(), Pictures.rewards(value));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void answersAreSharedUntilLogoutOrReload(boolean logout) {
        HubExtras.Subject subject = new HubExtras.Subject(HubExtras.Kind.ITEM, ResourceLocation.parse("minecraft:diamond"));
        List<Object> first = answers(subject);
        List<Object> again = answers(subject);
        if (logout) {
            Pictures.loggedOut();
        } else {
            Pictures.clear();
        }
        List<Object> later = answers(subject);

        for (int i = 0; i < first.size(); i++) {
            assertSame(first.get(i), again.get(i));
            assertNotSame(first.get(i), later.get(i));
        }
    }

    @Test
    void onlyTheLatestAnswersAreRemembered() {
        ItemStack used = Pictures.item("Diamond");
        ItemStack unused = Pictures.item("Emerald");
        for (int i = 0; i < 300; i++) {
            Pictures.item("Unknown " + i);
            assertSame(used, Pictures.item("Diamond"));
        }
        assertNotSame(unused, Pictures.item("Emerald"));
    }

    @Test
    void oneModWithThePathIsExactAndTwoAreNot() {
        Catalog<String> names = catalog("mekanism:steel_casing", "a:gear", "b:gear", "minecraft:hopper", "a:hopper");

        assertEquals(List.of("mekanism:steel_casing"), names.byPath("Steel Casing"));
        assertEquals(2, names.byPath("Gear").size());
        assertEquals(List.of("minecraft:hopper"), names.byPath("Hopper"));
        assertEquals(List.of(), names.byPath("Steel casing"));
        assertEquals(List.of(), names.byPath(""));
    }

    @Test
    void titlesAreExactAndSharedTitlesAreAmbiguous() {
        Catalog<String> names = catalog("a:ingot_steel=Steel Ingot", "b:steel=Steel Ingot", "a:nugget=Allthemodium Nugget",
                "minecraft:diamond=Diamond", "a:gem=Diamond");

        assertEquals(2, names.byTitle("Steel Ingot").size());
        assertEquals(List.of("a:nugget=Allthemodium Nugget"), names.byTitle("Allthemodium Nugget"));
        assertEquals(List.of("minecraft:diamond=Diamond"), names.byTitle("Diamond"));
        assertEquals(List.of(), names.byTitle("Nugget"));
    }

    @Test
    void pluralsPreferTheGameAndThenTheExactName() {
        Catalog<String> names = catalog("minecraft:arrow", "a:arrows", "minecraft:brick", "minecraft:bricks", "a:axe", "b:ax", "a:lens", "a:len",
                "minecraft:filled_map=Map", "minecraft:map=Empty Map");

        assertEquals(List.of("minecraft:arrow"), names.counted("Arrows"));
        assertEquals(List.of("minecraft:bricks"), names.counted("Bricks"));
        assertEquals(List.of("a:lens"), names.counted("Lens"));
        assertEquals(List.of("a:axe", "b:ax"), names.counted("Axes"));
        assertEquals(2, names.counted("Maps").size());
        assertEquals(List.of(), names.counted("s"));
    }

    @Test
    void sureNamesOfTheGameNeedNoReading() {
        Pictures.clear();

        assertPicture("slime_ball", Pictures.item("Slime Ball"));
        assertPicture("potion", Pictures.item("Potion of Healing II"));
        assertPicture("magma_cube_spawn_egg", Pictures.mob("Magma Cube"));
        assertPicture("spyglass", Pictures.event("", "Scavenger Hunt"));
        assertPicture("torch", Pictures.challenge("Craft 256 Torches", KIND));
        assertPicture("creeper_head", Pictures.challenge("Defeat 12 Creepers", KIND));
        assertEquals("diamond 5", describe(Pictures.rewards("5x Diamond").getFirst()));
        assertPicture("crafting_table", Pictures.challenge("Craft 3 Maps", KIND));
        assertPicture("crafting_table", Pictures.challenge("Collect 48 Slimeballs", KIND));
        assertEquals("text 8x Bottle o' Enchanting", describe(Pictures.rewards("8x Bottle o' Enchanting").getFirst()));

        readAll();

        assertPicture("crafting_table", Pictures.challenge("Craft 3 Maps", KIND));
        assertPicture("slime_ball", Pictures.challenge("Collect 48 Slimeballs", KIND));
        assertEquals("experience_bottle 8", describe(Pictures.rewards("8x Bottle o' Enchanting").getFirst()));
    }

    @Test
    void namesOfModsWaitUntilAllAreRead() {
        Catalog<String> names = new Catalog<>(registry("minecraft:hopper=Hopper", "a:gear", "b:gear", "a:hopper", "a:casing"), PicturesTest::title);
        int steps = 0;
        for (; !names.complete(); steps++) {
            assertEquals(List.of("minecraft:hopper=Hopper"), names.byPath("Hopper"));
            assertEquals(List.of("minecraft:hopper=Hopper"), names.counted("Hoppers"));
            assertEquals(List.of(), names.byPath("Gear"));
            assertEquals(List.of(), names.byTitle("a:casing"));
            assertEquals(0, names.read(1));
        }

        assertEquals(5, steps);
        assertEquals(2, names.byPath("Gear").size());
        assertEquals(List.of("a:casing"), names.byTitle("a:casing"));
        assertEquals(1, names.read(1));
    }

    @Test
    void aHugePackIsReadInSmallStepsAndNeverAgain() {
        int things = 45_000;
        int shared = 20_000;
        String[] all = new String[things];
        for (int i = 0; i < things; i++) {
            all[i] = "mod" + i % 400 + ":thing_" + i + "=" + (i < shared ? "Facade" : "Thing " + i);
        }
        int[] read = {0};
        Catalog<String> names = new Catalog<>(registry(all), thing -> {
            read[0]++;
            return title(thing);
        });
        int steps = 0;
        for (; !names.complete(); steps++) {
            int before = read[0];
            names.read(Pictures.READ_PER_TICK);
            assertTrue(read[0] - before <= Pictures.READ_PER_TICK);
            assertEquals(names.complete() ? 1 : 0, names.byTitle("Thing 44999").size());
        }

        assertEquals(things / Pictures.READ_PER_TICK, steps);
        assertEquals(things, read[0]);
        assertEquals(2, names.byTitle("Facade").size());
        assertEquals(List.of("mod0:thing_0=Facade"), names.byPath("Thing 0"));
        for (int i = 0; i < 100; i++) {
            assertEquals(List.of(), names.counted("Unknown Things " + i + "s"));
        }
        assertEquals(things, read[0]);
    }

    @Test
    void missesAreFoundAgainOnceAllNamesAreRead() throws Exception {
        install();
        ItemStack vanilla = Pictures.item("Bread");
        assertPicture("bread", vanilla);
        assertModded(false);

        ClientUi.readPictureNames(null);
        assertModded(false);
        assertSame(vanilla, Pictures.item("Bread"));

        readAll();
        assertModded(true);
        assertPicture("", Pictures.item("Gear"));
        assertEquals("text 2x Gear", describe(Pictures.rewards("2x Gear").getFirst()));
        assertPicture("bread", Pictures.item("Bread"));
    }

    @Test
    void anIdleTickChangesNothing() throws Exception {
        int[] read = install();
        readAll();
        int all = read[0];
        ItemStack stack = Pictures.item("Steel Casing");
        for (int i = 0; i < 100; i++) {
            ClientUi.readPictureNames(null);
        }

        assertEquals(all, read[0]);
        assertSame(stack, Pictures.item("Steel Casing"));
    }

    @Test
    void logoutKeepsTheNamesButNoAnswers() throws Exception {
        int[] read = install();
        readAll();
        int all = read[0];
        ItemStack stack = Pictures.item("Steel Casing");

        ClientUi.onLoggingOut(null);

        assertModded(true);
        assertNotSame(stack, Pictures.item("Steel Casing"));
        assertEquals(all, read[0]);
    }

    @Test
    void logoutHalfwayGoesOnWithTheRest() throws Exception {
        int[] read = install();
        ClientUi.readPictureNames(null);
        assertModded(false);

        ClientUi.onLoggingOut(null);
        assertModded(false);
        readAll();

        assertModded(true);
        assertEquals(BuiltInRegistries.ITEM.size(), read[0]);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void newNumericIdsOnLoginChangeNoName(int ticksBefore) throws Exception {
        Synced items = new Synced();
        int[] read = install(items);
        for (int i = 0; i < ticksBefore; i++) {
            ClientUi.readPictureNames(null);
        }
        assertModded(ticksBefore == 2);
        int id = items.getId(Items.HOPPER);

        items.join(7);

        assertNotEquals(id, items.getId(Items.HOPPER));
        assertModded(ticksBefore == 2);
        readAll();
        assertModded(true);
        assertEveryNameIsExact();
        assertEquals(items.size(), read[0]);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void rejoiningWithOtherNumericIdsKeepsTheNamesButNoAnswers(int ticksBefore) throws Exception {
        Synced items = new Synced();
        int[] read = install(items);
        items.join(7);
        for (int i = 0; i < ticksBefore; i++) {
            ClientUi.readPictureNames(null);
        }
        assertModded(ticksBefore == 2);
        ItemStack bread = Pictures.item("Bread");
        List<Reward> plates = Pictures.rewards("3x Plate");
        int id = items.getId(Items.HOPPER);

        ClientUi.onLoggingOut(null);
        items.join(-7);
        items.join(11);

        assertNotEquals(id, items.getId(Items.HOPPER));
        assertNotSame(bread, Pictures.item("Bread"));
        assertNotSame(plates, Pictures.rewards("3x Plate"));
        assertModded(ticksBefore == 2);
        readAll();
        assertModded(true);
        assertEveryNameIsExact();
        assertEquals(items.size(), read[0]);
    }

    @Test
    void reloadForgetsAllAndReadsTheNewLanguage() throws Exception {
        install();
        readAll();
        assertModded(true);
        ReloadableResourceManager resources = new ReloadableResourceManager(PackType.CLIENT_RESOURCES);
        ClientUi.registerReload(new RegisterClientReloadListenersEvent(resources));
        Language english = Language.getInstance();
        Language.inject(new Dutch(english));
        try {
            resources.createReload(Runnable::run, Runnable::run, CompletableFuture.completedFuture(Unit.INSTANCE), List.of()).done().join();

            assertModded(false);
            readAll();
            assertModded(false);
            assertEquals("diamond 5", describe(Pictures.rewards("5x Diamant").getFirst()));
            assertEquals("text 5x Diamond", describe(Pictures.rewards("5x Diamond").getFirst()));
            assertPicture("diamond", Pictures.item("Diamond"));
        } finally {
            Language.inject(english);
        }
    }

    /** A pack with mods that takes two ticks, made of items that exist; counts how many titles are read. */
    private static int[] install() throws Exception {
        return install(new Synced());
    }

    private static int[] install(Synced items) throws Exception {
        Registry.register(items, ResourceLocation.parse("minecraft:bread"), Items.BREAD);
        Registry.register(items, ResourceLocation.parse("a:steel_casing"), Items.HOPPER);
        Registry.register(items, ResourceLocation.parse("a:flat_thing"), Items.ANVIL);
        Registry.register(items, ResourceLocation.parse("a:gear"), Items.CLOCK);
        Registry.register(items, ResourceLocation.parse("b:gear"), Items.COMPASS);
        BuiltInRegistries.ITEM.stream().filter(item -> !titles.containsKey(item))
                .forEach(item -> Registry.register(items, BuiltInRegistries.ITEM.getKey(item).withPrefix("other_"), item));
        assertTrue(items.size() > Pictures.READ_PER_TICK && items.size() < 2 * Pictures.READ_PER_TICK);
        Registry<EntityType<?>> mobs = new MappedRegistry<>(ResourceKey.createRegistryKey(ResourceLocation.parse("test:mobs")), Lifecycle.stable());
        Registry.register(mobs, ResourceLocation.parse("a:big_beast"), EntityType.COW);
        int[] read = {0};
        Field index = Pictures.class.getDeclaredField("index");
        index.setAccessible(true);
        index.set(null, new Pictures.Index(new Catalog<>(items, item -> {
            read[0]++;
            return titles.getOrDefault(item, "Other");
        }), new Catalog<>(mobs, mob -> "Beast")));
        return read;
    }

    private static void readAll() {
        for (int i = 0; i < 50; i++) {
            ClientUi.readPictureNames(null);
        }
    }

    private static void assertModded(boolean known) {
        assertPicture(known ? "hopper" : "", Pictures.item("Steel Casing"));
        assertPicture(known ? "cow_spawn_egg" : "", Pictures.mob("Big Beast"));
        assertPicture(known ? "hopper" : "crafting_table", Pictures.challenge("Craft 5 Steel Casings", KIND));
        assertPicture(known ? "cow_spawn_egg" : "crafting_table", Pictures.challenge("Defeat 5 Beasts", KIND));
        assertEquals(known ? "anvil 3" : "text 3x Plate", describe(Pictures.rewards("3x Plate").getFirst()));
    }

    private static void assertEveryNameIsExact() {
        BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR && !titles.containsKey(item)).forEach(item -> {
            String path = "other_" + BuiltInRegistries.ITEM.getKey(item).getPath();
            String name = Arrays.stream(path.split("_")).map(StringUtils::capitalize).collect(Collectors.joining(" "));
            assertSame(item, Pictures.item(name).getItem(), name);
        });
        assertPicture("bread", Pictures.item("Bread"));
        assertPicture("", Pictures.item("Gear"));
        assertPicture("", Pictures.item("Unknown"));
    }

    /** Each thing is its id, with "=" and the title after it when that is not simply the id. */
    private static Catalog<String> catalog(String... things) {
        Catalog<String> names = new Catalog<>(registry(things), PicturesTest::title);
        while (!names.complete()) {
            names.read(Integer.MAX_VALUE);
        }
        return names;
    }

    private static String title(String thing) {
        return thing.substring(thing.indexOf('=') + 1);
    }

    private static Registry<String> registry(String... things) {
        Registry<String> registry = new MappedRegistry<>(ResourceKey.createRegistryKey(ResourceLocation.parse("test:things")), Lifecycle.stable());
        for (String thing : things) {
            Registry.register(registry, ResourceLocation.parse(thing.split("=")[0]), thing);
        }
        return registry;
    }

    private static List<Object> answers(HubExtras.Subject subject) {
        return List.of(Pictures.item("Diamond"), Pictures.mob("Zombie"), Pictures.event("trivia", "Trivia"),
                Pictures.challenge("Craft 48 Bread", KIND), Pictures.subject(subject), Pictures.rewards("5x Diamond"));
    }

    /** Takes numeric ids from a server in the same steps as NeoForge on login. */
    private static final class Synced extends MappedRegistry<Item> {
        private Synced() {
            super(ResourceKey.createRegistryKey(ResourceLocation.parse("test:items")), Lifecycle.stable());
        }

        @SuppressWarnings("deprecation")
        private void join(int shift) {
            List<ResourceKey<Item>> keys = new ArrayList<>(holders().map(Holder.Reference::key).toList());
            Collections.rotate(keys, shift);
            unfreeze();
            clear(false);
            for (int id = 0; id < keys.size(); id++) {
                registerIdMapping(keys.get(id), id);
            }
            freeze();
        }
    }

    private static final class Dutch extends Language {
        private final Language english;

        private Dutch(Language english) {
            this.english = english;
        }

        @Override
        public String getOrDefault(String key, String fallback) {
            return key.equals("item.minecraft.diamond") ? "Diamant" : english.getOrDefault(key, fallback);
        }

        @Override
        public boolean has(String key) {
            return english.has(key);
        }

        @Override
        public boolean isDefaultRightToLeft() {
            return false;
        }

        @Override
        public FormattedCharSequence getVisualOrder(FormattedText text) {
            return english.getVisualOrder(text);
        }
    }

    private static String describe(Reward reward) {
        if (reward.icon() != null) {
            assertTrue(reward.stack().isEmpty());
            return reward.icon() + " " + reward.text();
        }
        return (reward.stack().isEmpty() ? "text" : path(reward.stack())) + " " + reward.text();
    }

    private static void assertPicture(String expected, ItemStack stack) {
        assertEquals(expected, stack.isEmpty() ? "" : path(stack));
    }

    private static String path(ItemStack stack) {
        assertEquals(1, stack.getCount());
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }
}
