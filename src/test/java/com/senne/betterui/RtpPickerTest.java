package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.IntStream;
import net.minecraft.Util;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RtpPickerTest {
    private static final Rect LARGE = new Rect(30, 40, 660, 350);
    private static final Rect SMALL = new Rect(13, 48, 244, 150);
    private static final String PAID = "Price: 25 coins\nCooldown: 3m 26s (level 63, normally 5m)\nClick to teleport";
    private static final String FREE = "Price: free\nCooldown: none\nClick to teleport";
    private static final String NETHER = "minecraft:the_nether";
    private static final List<String> NAMES = List.of("Ancient City", "Desert Pyramid", "Igloo", "Jungle Pyramid", "Mansion", "Mineshaft",
            "Monument", "Pillager Outpost", "Ruined Portal", "Stronghold", "Trial Chambers", "Village Plains", "Village Taiga");
    private static final int NONE = -1;

    private final RtpPicker picker = new RtpPicker();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void still() {
        Motion.enabled = () -> false;
    }

    @AfterEach
    void stopMoving() {
        Motion.reset();
        Motion.clock = Util::getMillis;
        Motion.enabled = ChatConfig::menuAnimations;
    }

    @Test
    void theOwnersWindowShowsTheSketch() {
        MenuLayout layout = arrange(LARGE, menu(45, PAID, 1, 2, 61), 0);
        List<Cell> cards = cards(layout);
        assertEquals(IntStream.range(0, 12).boxed().toList(), cards.stream().map(Cell::slot).toList());
        assertEquals(4, cards.stream().map(Cell::x).distinct().count());
        assertEquals(3, cards.stream().map(Cell::y).distinct().count());
        assertTrue(cards.stream().allMatch(card -> card.width() == 97 && card.height() >= 85), cards.toString());
        assertEquals(PageFrame.of(LARGE).pager(), layout.pager());
        assertEquals(4, layout.pages());

        ViewCanvas canvas = draw(NONE);
        for (String text : List.of("Structures", "Desert Pyramid", "Igloo", "Structure from Minecraft", "25 coins", "3m 26s", "You keep 858 coins", "Teleport",
                "You confirm before you pay", "Back", "Mod: All")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.joined().contains("..."), canvas.joined());
        assertEquals(List.of(1F, 2F), canvas.texts.stream().filter(text -> text.value().equals("Ancient City"))
                .map(ViewCanvas.Text::scale).toList());
        assertEquals(2, canvas.text("Teleport").scale());
        assertEquals(UiPalette.CYAN, canvas.color("Ancient City"));
        assertEquals(UiPalette.TEXT, canvas.color("Igloo"));
        for (Icon icon : List.of(Icon.FIND, Icon.BACK, Icon.COIN, Icon.CLOCK)) {
            assertEquals(1, canvas.icons(icon).size(), icon.toString());
        }
        assertEquals(13, canvas.stacks.size());
        assertEquals(80, canvas.stacks.getLast().area().width(), "the preview is the large picture");
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "480, 219", "364, 172", "325, 150", "300, 160", "244, 150", "228, 130", "244, 350", "660, 130"})
    void everyDestinationIsReachableAndNothingOverlaps(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        for (List<MenuEntry> menu : List.of(menu(45, PAID, 2, 3, 100), menu(13, FREE, 1, 1, 13), menu(1, PAID, 1, 1, 1), hard(), empty())) {
            TreeSet<Integer> reached = new TreeSet<>();
            int pages = arrange(area, menu, 0).pages();
            for (int page = 0; page < pages; page++) {
                MenuLayout layout = arrange(area, menu, page);
                assertEquals(page, layout.page());
                assertTrue(cards(layout).size() <= 12, "a page is never more than twelve pictures");
                cards(layout).forEach(card -> reached.add(card.slot()));
                check(area, layout);
                MenuLayout armed = picker.arrange(area, menu, "", page, picker.selected(), true);
                assertEquals(picker.selected() != null, cell(armed, RtpView.CONFIRM) != null);
                check(area, armed);
            }
            assertEquals(new TreeSet<>(menu.stream().map(MenuEntry::slot).filter(slot -> slot < 45).toList()), reached);
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "325, 150", "244, 150", "228, 130"})
    void everyButtonAndPriceCanBeReadAtEverySize(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        assertTrue(cards(arrange(area, menu, 0)).stream().map(Cell::x).distinct().count() >= 2);
        ViewCanvas canvas = draw(NONE);
        for (String text : List.of("25 coins", "3m 26s", "Teleport", "Back")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertTrue(canvas.texts.stream().anyMatch(text -> text.value().contains("858")), canvas.joined());
        assertTrue(canvas.stacks.size() > cards(arrange(area, menu, 0)).size(), "the preview has a picture too");

        picker.arrange(area, menu, "", 0, picker.selected(), true);
        canvas = draw(NONE);
        assertTrue(canvas.joined().contains("Pay 25"), canvas.joined());
        assertTrue(canvas.shows("Cancel") || canvas.shows("No"), canvas.joined());
        assertTrue(canvas.shows("25 coins"), "the price stays while confirming");
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "244, 150", "228, 130"})
    void theAnswersStandInThePlaceOfTeleport(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        for (String terms : List.of(PAID, FREE, "Click to teleport")) {
            List<MenuEntry> menu = menu(45, terms, 2, 3, 100);
            Rect teleport = box(cell(picker.arrange(area, menu, "", 0, menu.get(7), false), RtpView.TELEPORT));
            for (MenuEntry other : List.of(menu.get(3), menu.get(11))) {
                assertEquals(teleport, box(cell(picker.arrange(area, menu, "", 0, other, false), RtpView.TELEPORT)));
            }
            MenuLayout armed = picker.arrange(area, menu, "", 0, menu.get(7), true);
            assertNull(cell(armed, RtpView.TELEPORT));
            assertEquals(PageFrame.split(teleport).yes(), box(cell(armed, RtpView.CONFIRM)));
            assertEquals(PageFrame.split(teleport).no(), box(cell(armed, RtpView.CANCEL)));
            ViewCanvas canvas = draw(NONE);
            assertFalse(canvas.shows("Teleport"), canvas.joined());
            assertTrue(inside(canvas, box(cell(armed, RtpView.CONFIRM))).stream().anyMatch(fill -> fill.color() == UiPalette.CYAN));
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "244, 150", "228, 130"})
    void theBlockStandsOnAFlatFloorUnderOneSky(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        for (String biome : List.of("Forest", "Snowy Taiga", "Savanna", "Desert", "Plains", "Ocean")) {
            arrange(area, List.of(entry(0, biome, "Biome from Minecraft\n" + PAID)), 0);
            ViewCanvas canvas = draw(NONE);
            Rect sky = scene(canvas);
            Rect block = canvas.stacks.getLast().area();
            Rect floor = inside(canvas, sky).getLast().area();
            assertEquals(new Rect(sky.x(), block.bottom() - 1, sky.width(), sky.bottom() - block.bottom() + 1), floor, biome);
            assertEquals(block, block.intersect(sky));
            for (ViewCanvas.Fill fill : inside(canvas, sky)) {
                assertTrue(fill.area().equals(floor) || !overlap(fill.area(), block), fill + " is behind " + block);
            }
            canvas.assertInside(area);
        }
    }

    @ParameterizedTest
    @CsvSource({"Forest, grass_block_side, OAK", "Birch Forest, grass_block_side, BIRCH", "Desert, sand, CACTUS", "Beach, sand, NONE",
            "Snowy Plains, grass_block_snow, SPRUCE", "Snowy Taiga, grass_block_snow, SPRUCE", "Ocean, water_still, NONE",
            "Plains, grass_block_side, FLOWERS"})
    void aBiomeHasItsOwnLandInEveryDimension(String name, String ground, RtpPicker.Plant plant) {
        MenuEntry biome = entry(0, name, "Biome from Minecraft\n" + PAID);
        assertEquals(new RtpPicker.Land("block/" + ground, plant), RtpPicker.land(biome));
        arrange(LARGE, List.of(biome), 0);
        ViewCanvas first = draw(NONE, "minecraft:overworld");
        List<Integer> sky = first.quads().getFirst().corners().stream().map(ViewCanvas.Vertex::color).distinct().toList();
        assertEquals(2, sky.size());
        assertTrue(sky.containsAll(List.of(Scenery.Kind.OVERWORLD.skyTop, Scenery.Kind.OVERWORLD.skyBottom)), sky.toString());
        assertEquals(plant == RtpPicker.Plant.NONE, inside(first, scene(first)).size() == 1, "something stands on both sides");
        for (String dimension : List.of(NETHER, "minecraft:the_end", "allthemodium:mining")) {
            ViewCanvas other = draw(NONE, dimension);
            assertEquals(first.fills, other.fills, dimension);
            assertEquals(first.quads(), other.quads(), dimension);
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 5", "600, 320, 3", "524, 238, 3", "480, 219, 3", "364, 172, 0", "244, 150, 0"})
    void aTreeIsWholeOrNotThere(int width, int height, int widest) {
        for (String biome : List.of("Forest", "Snowy Taiga", "Savanna")) {
            arrange(new Rect(17, 23, width, height), List.of(entry(0, biome, "Biome from Minecraft\n" + PAID)), 0);
            ViewCanvas canvas = draw(NONE);
            Rect sky = scene(canvas);
            List<Rect> parts = inside(canvas, sky).stream().map(ViewCanvas.Fill::area).filter(part -> part.width() < sky.width()).toList();
            assertEquals(widest * 16, parts.stream().mapToInt(Rect::width).max().orElse(0), biome);
            assertTrue(parts.stream().allMatch(part -> part.width() % 32 == 16 && part.height() % 16 == 0), "a block is cut: " + parts);
        }
    }

    @ParameterizedTest
    @CsvSource({"Forest, Biome from Some Mod, stone", "Desert, Biome from Minecraft Dungeons, stone", "Forest, Structure from Minecraft, stone",
            "Forest, '', stone", "Unheard Of, Biome from Minecraft, stone", "Lush Caves, Biome from Minecraft, moss_block",
            "Crimson Forest, Biome from Minecraft, nether_wart_block", "End Highlands, Biome from Minecraft, end_stone"})
    void whatHasNoKnownSurfaceStandsOnALedge(String name, String source, String wall) {
        MenuEntry entry = entry(0, name, source + "\n" + PAID);
        assertNull(RtpPicker.land(entry));
        assertEquals("block/" + wall, RtpPicker.wall(entry, new ItemStack(Items.OAK_SAPLING)));
        arrange(LARGE, List.of(entry), 0);
        assertEquals(draw(NONE, "minecraft:overworld").fills, draw(NONE, NETHER).fills);
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "244, 150", "228, 130"})
    void aStructureStandsOnALedgeOfItsOwnWallInEveryDimension(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        arrange(area, menu(45, PAID, 2, 3, 100), 0);
        ViewCanvas first = draw(NONE, "minecraft:overworld");
        Rect block = first.stacks.getLast().area();
        List<ViewCanvas.Fill> behind = first.fills.stream().filter(fill -> overlap(fill.area(), block)).toList();
        Rect wall = behind.get(behind.size() - 2).area();
        ViewCanvas.Fill shade = behind.getLast();
        assertEquals(new Rect(wall.x(), wall.y(), wall.width(), block.bottom() - 1 - wall.y()), shade.area(), "the ledge stays light");
        assertTrue(shade.area().bottom() < wall.bottom(), "there is a ledge");
        assertTrue(shade.color() >>> 24 > 0 && shade.color() >>> 24 < 255, "the wall shows through its shade");
        assertEquals(block, block.intersect(wall));
        assertFalse(first.quads().isEmpty(), "a glow");
        assertTrue(first.quads().stream().allMatch(quad -> quad.area().equals(quad.area().intersect(wall))), "the glow stays on the wall");
        for (String dimension : List.of(NETHER, "minecraft:the_end", "allthemodium:mining")) {
            ViewCanvas other = draw(NONE, dimension);
            assertEquals(first.fills, other.fills, dimension);
            assertEquals(first.quads(), other.quads(), dimension);
        }
    }

    @ParameterizedTest
    @CsvSource({"Ancient City, deepslate_bricks", "Desert Pyramid, sandstone", "Igloo, packed_ice", "Jungle Pyramid, mossy_cobblestone",
            "Monument, prismarine_bricks", "Mansion, dark_oak_planks", "Trial Chambers, tuff_bricks", "Sky Dungeon, stone"})
    void theWallIsWhatTheStructureIsBuiltOf(String name, String block) {
        assertEquals("block/" + block, RtpPicker.wall(entry(0, name, "Structure from Minecraft\n" + PAID), new ItemStack(Items.FILLED_MAP)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Ancient City", "Mansion"})
    void aModWithTheNameOfAVanillaStructureDoesNotGetItsWall(String name) {
        for (String source : List.of("Some Mod", "Minecraft Dungeons")) {
            MenuEntry modded = entry(0, name, "Structure from " + source + "\n" + PAID);
            assertEquals("block/stone", RtpPicker.wall(modded, new ItemStack(Items.FILLED_MAP)), source);
        }
    }

    @Test
    void onlyAWholeBlockCanBeTheWallOfAnUnknownStructure() {
        assertEquals(Blocks.GILDED_BLACKSTONE.defaultBlockState(), RtpPicker.wholeBlock(new ItemStack(Items.GILDED_BLACKSTONE)));
        for (Item item : List.of(Items.CROSSBOW, Items.RAIL, Items.SPAWNER, Items.CHEST, Items.BELL, Items.AIR)) {
            assertNull(RtpPicker.wholeBlock(new ItemStack(item)), item.toString());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Structure from Minecraft", "Biome from Minecraft"})
    void aNoteThatDoesNotFitOnlyNamesItsSource(String note) {
        List<MenuEntry> menu = List.of(entry(0, "Beach", note + "\n" + PAID), entry(45, "Back", ""));
        arrange(LARGE, menu, 0);
        assertTrue(draw(NONE).shows(note));
        arrange(new Rect(17, 23, 330, 172), menu, 0);
        ViewCanvas canvas = draw(NONE);
        assertTrue(canvas.shows("Minecraft"), canvas.joined());
        assertFalse(canvas.joined().contains(" from ") || canvas.joined().contains("..."), canvas.joined());
        assertEquals(note, picker.describe(0).get(2), "the narrator still says all of it");
    }

    @ParameterizedTest
    @CsvSource({"3m, 3 min", "10m, 10 min", "'3m (level 63, normally 5m)', 3 min", "1m 30s, 1m 30s", "45s, 45s", "1h, 1h"})
    void wholeMinutesAreWrittenOut(String cooldown, String shown) {
        List<MenuEntry> menu = menu(3, "Price: free\nCooldown: " + cooldown + "\nClick to teleport", 1, 1, 3);
        for (Rect area : List.of(LARGE, new Rect(17, 23, 364, 172), SMALL)) {
            arrange(area, menu, 0);
            assertTrue(draw(NONE).shows(shown), draw(NONE).joined());
        }
        assertTrue(picker.describe(0).contains("Cooldown: " + shown), picker.describe(0).toString());
        assertTrue(picker.describe(RtpView.TELEPORT).contains("Cooldown: " + shown));
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 1", "60, 30", "5, 350", "660, 4", "660, 40", "120, 90"})
    void aCollapsedWindowKeepsEverythingInside(int width, int height) {
        Rect area = new Rect(9, 11, width, height);
        for (List<MenuEntry> menu : List.of(menu(45, PAID, 2, 3, 100), empty())) {
            arrange(area, menu, 0);
            check(area, picker.arrange(area, menu, "", 0, picker.selected(), true));
        }
    }

    @Test
    void theStripForPagesIsThereWhenAnotherPageIs() {
        Rect strip = PageFrame.of(LARGE).pager();
        assertEquals(strip, arrange(LARGE, menu(45, PAID, 1, 1, 45), 0).pager());
        assertEquals(strip, arrange(LARGE, menu(3, PAID, 2, 2, 48), 0).pager());
        assertEquals(strip, arrange(LARGE, menu(3, PAID, 1, 2, 48), 0).pager());
        assertNull(arrange(LARGE, menu(3, PAID, 1, 1, 3), 0).pager());
        MenuLayout last = arrange(LARGE, menu(45, PAID, 2, 3, 100), 3);
        assertEquals(List.of(36, 37, 38, 39, 40, 41, 42, 43, 44), cards(last).stream().map(Cell::slot).toList());
    }

    @Test
    void theTitleNamesTheKindOfPlace() {
        List<MenuEntry> menu = new ArrayList<>(biomes(menu(3, PAID, 1, 1, 3)));
        arrange(LARGE, menu, 0);
        assertTrue(draw(NONE).shows("Biomes"));
        menu.set(1, entry(1, "Igloo", "Structure from Minecraft\n" + PAID));
        arrange(LARGE, menu, 0);
        assertTrue(draw(NONE).shows("Destinations"));
    }

    @Test
    void anyPageNumberIsBroughtBackToOneThatExists() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        assertEquals(3, arrange(LARGE, menu, Integer.MAX_VALUE).page());
        assertEquals(0, arrange(LARGE, menu, Integer.MIN_VALUE).page());
        assertEquals(0, arrange(LARGE, empty(), Integer.MAX_VALUE).page());
    }

    @Test
    void theSearchFiltersThisPage() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuLayout found = picker.arrange(LARGE, menu, "  MINECRAFT village ", 0, null, false);
        assertTrue(cards(found).stream().map(Cell::slot).allMatch(slot -> menu.get(slot).name().startsWith("Village")));
        assertTrue(cards(found).size() > 1);

        assertTrue(cards(picker.arrange(LARGE, menu, "nowhere", 0, null, false)).isEmpty());
        assertNull(picker.selected());
        ViewCanvas canvas = draw(NONE);
        assertTrue(canvas.shows("Not on this page, Enter searches all"), canvas.joined());
        assertTrue(canvas.stacks.isEmpty());
        assertFalse(canvas.shows("Teleport"));
        picker.arrange(LARGE, menu.stream().filter(entry -> entry.slot() != 46).toList(), "nowhere", 0, null, false);
        assertTrue(draw(NONE).shows("Nothing matches your search"));
    }

    @Test
    void theFieldForTheSearchLeavesItsIconFree() {
        for (Rect area : List.of(LARGE, SMALL)) {
            MenuLayout layout = arrange(area, menu(45, PAID, 1, 2, 61), 0);
            Rect frame = picker.searchFrame();
            assertTrue(frame.width() >= 40 && frame.height() >= 16, frame.toString());
            ViewCanvas resting = draw(NONE);
            Rect icon = resting.icons(Icon.FIND).getFirst();
            assertTrue(icon.x() >= area.x() && icon.right() <= frame.x() && icon.y() >= frame.y() && icon.bottom() <= frame.bottom());
            assertNull(cell(layout, 46), "the icon is no button, Enter in the field searches everything");
            assertTrue(layout.cells().stream().noneMatch(cell -> overlap(box(cell), icon)));
            assertEquals(resting.fills, draw(46).fills);
        }
    }

    @Test
    void theFirstThatCanBeChosenIsChosen() {
        List<MenuEntry> menu = new ArrayList<>(menu(45, PAID, 2, 3, 100));
        menu.set(0, entry(0, "Closed Place", "Structure from Minecraft\nPrice: 25 coins"));
        arrange(LARGE, menu, 0);
        assertEquals(menu.get(1), picker.selected());
        arrange(LARGE, menu, 1);
        assertEquals(menu.get(12), picker.selected());
        assertEquals(UiPalette.DISABLED, colorOnCard(arrange(LARGE, menu, 0), 0, "Closed Place"));
    }

    @Test
    void aChoiceStaysWhileItIsOfferedAndNoLonger() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuEntry chosen = menu.get(7);
        for (int page : new int[]{0, 2}) {
            picker.arrange(LARGE, menu, "", page, chosen, false);
            assertEquals(chosen, picker.selected());
        }
        List<MenuEntry> dearer = new ArrayList<>(menu);
        dearer.set(7, entry(7, chosen.name(), chosen.lore().replace("25", "90")));
        picker.arrange(LARGE, dearer, "", 0, chosen, false);
        assertEquals(dearer.getFirst(), picker.selected());
        picker.arrange(LARGE, menu, "igloo", 0, chosen, false);
        assertEquals("Igloo", picker.selected().name());
    }

    @Test
    void aConfirmationIsOnlyAboutTheChoiceItWasAskedFor() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuEntry chosen = menu.get(7);
        assertNotNull(cell(picker.arrange(LARGE, menu, "", 0, chosen, true), RtpView.CONFIRM));
        assertNull(cell(picker.arrange(LARGE, menu, "igloo", 0, chosen, true), RtpView.CONFIRM));
        assertNull(cell(picker.arrange(LARGE, menu, "", 0, null, true), RtpView.CONFIRM));
        assertNull(cell(picker.arrange(LARGE, empty(), "", 0, chosen, true), RtpView.TELEPORT));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "25 coins | 883 coins | You keep 858 coins",
            "25 coins | 25 coins | You keep 0 coins",
            "25 coins | 10 coins | You need 15 more coins",
            "1 coin | 883 coins | You keep 882 coins",
            "25 coins | 1 coin | You need 24 more coins",
            "24 coins | 25 coins | You keep 1",
            "2,500 coins | 1,234,567 coins | You keep 1,232,067 coins",
            "$250 | $500 | You keep $250",
            "$1.50 | $2 | You keep $0.50",
            "$500 | $250.25 | You need $249.75 more",
            "25€ | 100€ | You keep 75€",
    })
    void whatIsLeftIsOnlyWorkedOutFromTwoWholeAmounts(String price, String balance, String expected) {
        arrange(LARGE, priced(price, balance), 0);
        ViewCanvas canvas = draw(NONE);
        assertEquals(expected.startsWith("You need") ? UiPalette.RED : UiPalette.MUTED, canvas.color(expected));
        assertEquals(expected.startsWith("You need") ? UiPalette.TEXT : UiPalette.BACKDROP, canvas.color("Teleport"));
        assertNotNull(cell(arrange(LARGE, priced(price, balance), 0), RtpView.TELEPORT), "the server decides, not this sum");
        assertTrue(picker.describe(RtpView.TELEPORT).contains(expected));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "25 coins | loading", "25 coins | unavailable", "25 coins | 883 gems", "25 coins | $883", "25 coins | 1.2k coins",
            "1.1k coins | 1.2k coins",
            "25 coins | 1.234 coins", "25 coins | -5 coins", "25 coins | 1,23 coins", "from 25 coins | 883 coins", "free | 883 coins",
            "free trial | 883 coins", "25 coins or 2 gems | 883 coins or 2 gems"})
    void anythingElseIsLeftOut(String price, String balance) {
        arrange(LARGE, priced(price, balance), 0);
        String shown = draw(NONE).joined();
        assertFalse(shown.contains("You keep") || shown.contains("You need"), shown);
    }

    @ParameterizedTest
    @CsvSource({"25 gems, 25 gems", "1 gem, 1 gem", "'2,500 Stars', '2,500 Stars'", "$250, $250", "25€, 25€", "25, 25 coins", "1 coin, 1 coin"})
    void thePriceKeepsTheCurrencyOfTheServer(String price, String shown) {
        List<MenuEntry> menu = priced(price, "loading");
        arrange(LARGE, menu, 0);
        ViewCanvas canvas = draw(NONE);
        assertEquals(UiPalette.GOLD, canvas.color(shown), canvas.joined());
        assertEquals(1, canvas.icons(Icon.COIN).size());
        assertTrue(picker.priced());
        for (int described : new int[]{0, RtpView.TELEPORT}) {
            assertTrue(picker.describe(described).contains("Price: " + shown), picker.describe(described).toString());
        }
        picker.arrange(LARGE, menu, "", 0, picker.selected(), true);
        assertEquals("Pay " + shown, picker.describe(RtpView.CONFIRM).getFirst());
        assertTrue(draw(NONE).shows("Pay " + shown), draw(NONE).joined());
    }

    @Test
    void aCurrencyThatDoesNotFitLeavesOnlyItsNumber() {
        arrange(SMALL, priced("25 Extraordinary Adventure Tokens", "loading"), 0);
        ViewCanvas canvas = draw(NONE);
        assertEquals(UiPalette.GOLD, canvas.color("25"), canvas.joined());
        assertFalse(canvas.joined().contains("25 coins"), canvas.joined());
        assertTrue(picker.priced());
    }

    @Test
    void aPriceIsShownWholeOrTheButtonIsOff() {
        List<MenuEntry> menu = priced("$12,345,678.90", "$5");
        for (Rect area : List.of(LARGE, SMALL)) {
            arrange(area, menu, 0);
            ViewCanvas canvas = draw(NONE);
            boolean fits = area == LARGE;
            assertEquals(fits, canvas.shows("$12,345,678.90"), canvas.joined());
            assertEquals(fits, picker.priced());
            assertEquals(fits ? UiPalette.TEXT : UiPalette.DISABLED, canvas.color("Teleport"));
            assertEquals(!fits, canvas.shows("Window too small"), canvas.joined());
            assertTrue(picker.describe(RtpView.TELEPORT).contains("Price: $12,345,678.90"));
            assertTrue(canvas.texts.stream().allMatch(text -> text.scale() >= 1));
            canvas.assertInside(area);
        }
    }

    @Test
    void aFreeTeleportHasNoCoinAndNoTalkOfPaying() {
        arrange(LARGE, menu(3, FREE, 1, 1, 3), 0);
        ViewCanvas canvas = draw(NONE);
        assertTrue(canvas.shows("Free") && canvas.shows("No cooldown") && canvas.shows("Don't move during warmup"), canvas.joined());
        assertTrue(canvas.icons(Icon.COIN).isEmpty());
        assertFalse(canvas.shows("You confirm before you pay"));
        assertTrue(canvas.texts.stream().noneMatch(text -> text.color() == UiPalette.GOLD));
    }

    @Test
    void confirmingAFreeTeleportSaysThatItIsFree() {
        List<MenuEntry> menu = menu(3, FREE, 1, 1, 3);
        arrange(LARGE, menu, 0);
        MenuLayout layout = picker.arrange(LARGE, menu, "", 0, picker.selected(), true);
        assertNotNull(cell(layout, RtpView.CONFIRM));
        assertNotNull(cell(layout, RtpView.CANCEL));
        ViewCanvas canvas = draw(NONE);
        for (String text : List.of("Free", "Confirm: free", "Cancel")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.joined().toLowerCase().contains("pay"), canvas.joined());
        assertEquals(List.of("Confirm: free", "Teleport to Ancient City"), picker.describe(RtpView.CONFIRM));
    }

    @Test
    void theArrowKeyLeavesTheLastColumnForTheTeleport() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuLayout layout = arrange(LARGE, menu, 0);
        for (int slot : new int[]{3, 7, 11}) {
            assertEquals(RtpView.TELEPORT, rightOf(layout, slot), "Card " + slot);
        }
        for (int slot : new int[]{2, 6, 10}) {
            assertEquals(slot + 1, rightOf(layout, slot));
        }
        MenuLayout armed = picker.arrange(LARGE, menu, "", 0, menu.getFirst(), true);
        for (int slot : new int[]{3, 7, 11}) {
            assertEquals(RtpView.CONFIRM, rightOf(armed, slot), "Card " + slot);
        }
    }

    @Test
    void whatAnOlderOrBrokenServerLeavesOutIsNotMadeUp() {
        List<MenuEntry> menu = List.of(entry(0, "Beach", "Click to teleport"), entry(45, "Back", ""));
        MenuLayout layout = arrange(LARGE, menu, 0);
        assertEquals(List.of(0, 45, RtpView.TELEPORT), layout.cells().stream().map(Cell::slot).toList());
        ViewCanvas canvas = draw(NONE);
        assertTrue(canvas.shows("Price unknown") && canvas.shows("You confirm before you pay"), canvas.joined());
        assertTrue(canvas.icons(Icon.CLOCK).isEmpty() && canvas.icons(Icon.COIN).isEmpty());
        assertEquals(List.of("Teleport to Beach", "Price: unknown", "You confirm before you pay", "Don't move during warmup"),
                picker.describe(RtpView.TELEPORT));
        picker.arrange(LARGE, menu, "", 0, menu.getFirst(), true);
        assertEquals(List.of("Confirm: price unknown", "Teleport to Beach"), picker.describe(RtpView.CONFIRM));
        assertTrue(cards(arrange(LARGE, List.of(entry(45, "Back", "")), 0)).isEmpty());
        assertTrue(draw(NONE).shows("Nothing to show"));
    }

    @Test
    void anEmptyListShowsTheNoticeOfTheServer() {
        MenuLayout layout = arrange(LARGE, empty(), 0);
        assertEquals(List.of(22), cards(layout).stream().map(Cell::slot).toList());
        assertNull(picker.selected());
        assertNull(cell(layout, RtpView.TELEPORT));
        assertTrue(cell(layout, 22).width() == 401, "one message instead of one small card");
        ViewCanvas canvas = draw(22);
        assertTrue(canvas.shows("Nothing to show") && canvas.shows("No destination to choose here"), canvas.joined());
        assertEquals(List.of("Nothing to show"), picker.describe(22));
    }

    @Test
    void aLongNameIsWrappedBeforeItIsCut() {
        List<MenuEntry> menu = new ArrayList<>(menu(3, PAID, 1, 1, 3));
        menu.set(1, entry(1, "Warped Forest Bastion", "Structure from Minecraft\n" + PAID));
        menu.set(2, entry(2, "Overgrown Reinforced Deepslate Watchtower Ruins", "Structure from Minecraft\n" + PAID));
        MenuLayout layout = arrange(LARGE, menu, 0);
        ViewCanvas canvas = draw(NONE);
        assertEquals(List.of("Warped Forest", "Bastion"), onCard(canvas, layout, 1).stream().map(ViewCanvas.Text::value).toList());
        List<ViewCanvas.Text> cut = onCard(canvas, layout, 2);
        assertEquals(2, cut.size());
        assertTrue(cut.stream().allMatch(text -> text.scale() == 1) && cut.getLast().value().endsWith("..."), cut.toString());
        assertEquals("Overgrown Reinforced Deepslate Watchtower Ruins", picker.describe(2).getFirst());
    }

    @Test
    void theFilterShowsWhichModIsChosen() {
        List<MenuEntry> menu = new ArrayList<>(menu(3, PAID, 1, 1, 3));
        arrange(LARGE, menu, 0);
        assertEquals(UiPalette.TEXT, draw(NONE).color("Mod: All"));
        menu.replaceAll(entry -> entry.slot() == 52 ? entry(52, "Mod: Example Structures", entry.lore()) : entry);
        arrange(LARGE, menu, 0);
        assertEquals(UiPalette.CYAN, draw(NONE).color("Mod: Example Structures"));
        menu.removeIf(entry -> entry.slot() == 52);
        assertNull(cell(arrange(LARGE, menu, 0), 52));
        assertFalse(draw(NONE).joined().contains("Mod"));
    }

    @Test
    void thePointerLightsUpWhatItCanPress() {
        List<MenuEntry> menu = menu(45, PAID, 2, 3, 100);
        MenuLayout layout = arrange(LARGE, menu, 0);
        ViewCanvas resting = draw(NONE);
        for (int id : new int[]{3, 45, 52, RtpView.TELEPORT}) {
            assertTrue(changed(resting, draw(id), box(cell(layout, id))), "Cell " + id);
        }
        layout = picker.arrange(LARGE, menu, "", 0, menu.getFirst(), true);
        resting = draw(NONE);
        assertTrue(changed(resting, draw(RtpView.CONFIRM), box(cell(layout, RtpView.CONFIRM))));
        assertTrue(changed(resting, draw(RtpView.CANCEL), box(cell(layout, RtpView.CANCEL))));
    }

    @Test
    void theNarratorSaysWhatThePictureShows() {
        List<MenuEntry> menu = menu(45, PAID, 1, 3, 100);
        arrange(LARGE, menu, 0);
        assertEquals(List.of("Ancient City", "Chosen", "Structure from Minecraft", "Price: 25 coins", "Cooldown: 3m 26s"),
                picker.describe(0));
        assertEquals(List.of("Igloo", "Structure from Minecraft", "Price: 25 coins", "Cooldown: 3m 26s"), picker.describe(2));
        assertEquals(List.of("Teleport to Ancient City", "Price: 25 coins", "Cooldown: 3m 26s", "You keep 858 coins",
                "You confirm before you pay", "Don't move during warmup"), picker.describe(RtpView.TELEPORT));
        for (int usual : new int[]{44, 45, 46, 48, 49, 50, 52, 53, 999}) {
            assertEquals(List.of(), picker.describe(usual), "Slot " + usual);
        }
        picker.arrange(LARGE, menu, "", 0, menu.getFirst(), true);
        assertEquals(List.of("Pay 25 coins", "Teleport to Ancient City"), picker.describe(RtpView.CONFIRM));
        assertEquals(List.of("Cancel"), picker.describe(RtpView.CANCEL));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "minecraft:overworld", "minecraft:the_end", "allthemodium:mining", "Not An Id!"})
    void anyDimensionCanBeDrawn(String dimension) {
        arrange(LARGE, menu(3, PAID, 1, 1, 3), 0);
        ViewCanvas canvas = new ViewCanvas();
        picker.draw(canvas, ViewCanvas.FONT, RtpPickerTest::stack, NONE, dimension);
        canvas.assertInside(LARGE);
        assertFalse(canvas.joined().contains(dimension) && !dimension.isEmpty(), "the floor is not the name of a place");
    }

    @Test
    void anotherPageComesInAgainButTypingDoesNot() {
        Motion.enabled = () -> true;
        List<MenuEntry> menu = menu(30, PAID, 1, 1, 30);
        long[] now = {1_000_000};
        Motion.clock = () -> now[0];
        Motion.reset();
        Motion.frame();
        arrange(LARGE, menu, 0);
        now[0] += 10_000;
        int resting = draw(NONE).stacks.getFirst().area().y();
        picker.arrange(LARGE, menu, "a", 0, null, false);
        assertEquals(resting, draw(NONE).stacks.getFirst().area().y());

        arrange(LARGE, menu, 1);
        int arriving = draw(NONE).stacks.getFirst().area().y();
        assertTrue(arriving > resting && arriving < resting + Motion.CARD_RISE);
        now[0] += Motion.CARD;
        assertEquals(resting, draw(NONE).stacks.getFirst().area().y());
    }

    private void check(Rect area, MenuLayout layout) {
        List<Rect> boxes = new ArrayList<>(layout.cells().stream().map(RtpPickerTest::box).toList());
        if (layout.pager() != null && area.height() >= 90 && area.width() >= 200) {
            boxes.add(layout.pager());
        }
        assertEquals(layout.cells().size(), layout.cells().stream().map(Cell::slot).distinct().count());
        assertTrue(boxes.stream().allMatch(box -> box.width() > 0 && box.height() > 0), boxes.toString());
        if (picker.searchFrame() != null && picker.searchFrame().width() > 0 && picker.searchFrame().height() > 0) {
            boxes.add(picker.searchFrame());
        }
        for (int i = 0; i < boxes.size(); i++) {
            assertEquals(boxes.get(i), boxes.get(i).intersect(area));
            for (Rect other : boxes.subList(i + 1, boxes.size())) {
                assertFalse(overlap(boxes.get(i), other), boxes.get(i) + " overlaps " + other + " in " + area);
            }
        }
        for (int pointed : new int[]{NONE, layout.cells().isEmpty() ? NONE : layout.cells().getFirst().slot(), RtpView.TELEPORT}) {
            ViewCanvas canvas = draw(pointed);
            canvas.assertInside(area);
            canvas.assertTextsApart();
        }
    }

    private static int colorOnCard(ViewCanvas canvas, MenuLayout layout, int slot, String value) {
        return onCard(canvas, layout, slot).stream().filter(text -> text.value().equals(value)).findFirst().orElseThrow().color();
    }

    private int colorOnCard(MenuLayout layout, int slot, String value) {
        return colorOnCard(draw(NONE), layout, slot, value);
    }

    private static List<ViewCanvas.Text> onCard(ViewCanvas canvas, MenuLayout layout, int slot) {
        Rect card = box(cell(layout, slot));
        return canvas.texts.stream().filter(text -> text.area().equals(text.area().intersect(card))).toList();
    }

    /** The rule of the menu for the arrow keys: the nearest middle to the right, where a step aside counts three times. */
    private static int rightOf(MenuLayout layout, int slot) {
        Rect from = box(cell(layout, slot));
        return layout.cells().stream().filter(cell -> middleX(box(cell)) > middleX(from))
                .min(Comparator.comparingInt(cell -> middleX(box(cell)) - middleX(from) + 3 * Math.abs(middleY(box(cell)) - middleY(from))))
                .orElseThrow().slot();
    }

    private static int middleX(Rect box) {
        return box.x() + box.width() / 2;
    }

    private static int middleY(Rect box) {
        return box.y() + box.height() / 2;
    }

    private static boolean changed(ViewCanvas resting, ViewCanvas pointed, Rect box) {
        return !inside(resting, box).equals(inside(pointed, box));
    }

    private static List<ViewCanvas.Fill> inside(ViewCanvas canvas, Rect box) {
        return canvas.fills.stream().filter(fill -> fill.area().equals(fill.area().intersect(box))).toList();
    }

    private static Rect scene(ViewCanvas canvas) {
        assertEquals(1, canvas.quads().size(), "one sky and no light around the block");
        return canvas.quads().getFirst().area();
    }

    private static boolean overlap(Rect one, Rect other) {
        Rect shared = one.intersect(other);
        return shared.width() > 0 && shared.height() > 0;
    }

    private MenuLayout arrange(Rect area, List<MenuEntry> entries, int page) {
        return picker.arrange(area, entries, "", page, null, false);
    }

    private ViewCanvas draw(int pointed) {
        return draw(pointed, NETHER);
    }

    private ViewCanvas draw(int pointed, String dimension) {
        ViewCanvas canvas = new ViewCanvas();
        picker.draw(canvas, ViewCanvas.FONT, RtpPickerTest::stack, pointed, dimension);
        return canvas;
    }

    private static ItemStack stack(int slot) {
        return new ItemStack(slot == 22 ? Items.BARRIER : Items.SCULK);
    }

    private static List<Cell> cards(MenuLayout layout) {
        return layout.cells().stream().filter(cell -> cell.slot() < 45).toList();
    }

    @Nullable
    private static Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElse(null);
    }

    private static Rect box(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, slot < 45 ? MenuKind.Role.CARD : MenuKind.Role.CONTROL);
    }

    private static List<MenuEntry> menu(int count, String terms, int page, int pages, int total) {
        return menu(count, terms, page, pages, total + " destinations");
    }

    /** The first page starts with the names of the sketch, after that they get their slot. */
    private static List<MenuEntry> menu(int count, String terms, int page, int pages, String total) {
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < count; slot++) {
            String name = NAMES.get(slot % NAMES.size());
            entries.add(entry(slot, slot < NAMES.size() ? name : name + " " + slot, "Structure from Minecraft\n" + terms));
        }
        entries.add(entry(45, "Back", ""));
        entries.add(entry(46, "Search", "Find a biome or structure by name"));
        if (page > 1) {
            entries.add(entry(48, "Previous page", ""));
        }
        entries.add(entry(49, "Page " + page + " of " + pages, total + "\nBalance: 883 coins"));
        if (page < pages) {
            entries.add(entry(50, "Next page", ""));
        }
        entries.add(entry(52, "Mod: All", "Left click: next mod\nRight click: previous mod"));
        entries.add(entry(53, "Close", ""));
        return List.copyOf(entries);
    }

    private static List<MenuEntry> biomes(List<MenuEntry> menu) {
        return menu.stream().map(entry -> entry(entry.slot(), entry.name(), entry.lore().replace("Structure from", "Biome from"))).toList();
    }

    private static List<MenuEntry> priced(String price, String balance) {
        return menu(3, PAID.replace("25 coins", price), 1, 1, 3).stream()
                .map(entry -> entry.slot() == 49 ? entry(49, entry.name(), "3 destinations\nBalance: " + balance) : entry).toList();
    }

    private static List<MenuEntry> hard() {
        String name = "A Remarkably Long Destination Name That Never Fits Anywhere";
        String terms = "Price: 9,999,999,999,999.99 coins\nCooldown: 364d 23h 59m 59s\nClick to teleport";
        List<MenuEntry> entries = new ArrayList<>(menu(45, terms, 9999, 99999, "4,499,955 destinations"));
        entries.replaceAll(entry -> switch (entry.slot()) {
            case 49 -> entry(49, entry.name(), "4,499,955 destinations\nBalance: 9,999,999,999,998.98 coins");
            case 52 -> entry(52, "Mod: " + name, entry.lore());
            default -> entry.slot() < 45 && entry.slot() % 2 == 0
                    ? entry(entry.slot(), name, "Structure from " + name + "\n" + entry.lore()) : entry;
        });
        return entries;
    }

    private static List<MenuEntry> empty() {
        List<MenuEntry> entries = new ArrayList<>(menu(0, PAID, 1, 1, 0));
        entries.addFirst(entry(22, "Nothing to show", ""));
        return List.copyOf(entries);
    }
}
