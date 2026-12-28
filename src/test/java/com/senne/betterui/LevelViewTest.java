package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LevelViewTest {
    private static final Rect LARGE = content(960, 540);
    private static final int PINK = 0xFFFF55FF;
    private static final String TODAY = "Total: 120 / 650\nLogin: 20 / 20\nActive time: 50 / 120\nQuest: 20 / 160\n"
            + "Daily challenge: 35 / 300\nDaily bonus: 0 / 100\nMining: 18 / 60\nCombat: 12 / 60\nCobblemon: 0 / 100";
    private static final String GIFTS = "Coins: 650 coins\nCosmetic: Unbroken";
    private static final String EVERY_GIFT = "Coins: 100,000 coins\nCosmetic: Mythic\nCosmetic: Mythic Badge\nCosmetic: Mythic Effect\n"
            + "+2 claim chunks\n+1 force-load chunks\n+1 homes";

    private static final List<Item> BLOCKS = List.of(Items.END_STONE, Items.PURPUR_BLOCK, Items.END_STONE_BRICKS, Items.GOLD_BLOCK,
            Items.QUARTZ_BLOCK);

    private LevelView view;
    private MenuLayout layout;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void create() {
        view = new LevelView();
    }

    @Test
    void showsWhatTheServerSent() {
        arrange(LARGE, menu());
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, "Steve", "63", "59,925 XP in total", "414 XP to level 64", "1,831 of 2,245 XP", "Next reward in 2 levels",
                "Next star in 7 levels", "120 of 650 XP today", "On top of the 650", "20/20", "50/120", "35/300", "0/100",
                "You get at level 65", "650", "coins", "Unbroken", "+12", "+3", "+2");
        assertEquals(PINK, canvas.color("63"), "The star of the server gives the color");
        assertEquals(UiPalette.GOLD, canvas.color("65"));
        assertTrue(view.ownHeading());
    }

    @ParameterizedTest
    @CsvSource({"960, 540, 40", "667, 393, 32", "480, 270, 24"})
    void theStarsAndTheChestAreRealItemsOnTheirBlocks(int width, int height, int starSize) {
        arrange(content(width, height), menu());
        ViewCanvas canvas = draw(-1);
        Rect stairs = rect(cell(11));
        Rect large = onlyItem(canvas, Items.NETHER_STAR, rect(cell(4)));
        Rect next = onlyItem(canvas, Items.NETHER_STAR, stairs);
        Rect chest = onlyItem(canvas, Items.CHEST, stairs);
        onlyItem(canvas, Items.NETHER_STAR, rect(cell(13)));
        assertEquals(0, large.width() % 16, "Whole texture pixels: " + large);
        assertEquals(starSize, next.width());
        assertTrue(large.right() <= canvas.text("63").area().x(), "The level stands beside its star");
        assertStandsOn(chest, onlyItem(canvas, Items.GOLD_BLOCK, stairs));
        assertStandsOn(onlyItem(canvas, Items.PLAYER_HEAD, stairs), onlyItem(canvas, Items.END_STONE, stairs));
        Rect quartz = onlyItem(canvas, Items.QUARTZ_BLOCK, stairs);
        assertTrue(next.bottom() <= quartz.y() && next.bottom() >= quartz.y() - 5, next + " floats just above " + quartz);
        assertTrue(next.y() >= stairs.y() && next.right() <= stairs.right(), next + " is cut off by " + stairs);
    }

    @Test
    void theStarAndTheChestShareABlock() {
        List<MenuEntry> entries = replaced(menu(), entry(4, "[✬69] Steve", "Level 69\nTotal XP: 70000"));
        entries = replaced(entries, entry(11, "Progress", "||||.... 40%\n10 / 2500 XP to level 70\nNext star in 1 level"));
        entries = replaced(entries, entry(15, "Next milestone: level 70", GIFTS));
        for (Rect area : List.of(LARGE, content(667, 393), content(480, 270))) {
            arrange(area, entries);
            ViewCanvas canvas = draw(-1);
            Rect stairs = rect(cell(11));
            Rect star = onlyItem(canvas, Items.NETHER_STAR, stairs);
            Rect chest = onlyItem(canvas, Items.CHEST, stairs);
            // The picture of a chest leaves the top of its square empty.
            assertTrue(star.bottom() <= chest.y() + chest.height() / 8 + 1, star + " covers " + chest);
            assertStandsOn(chest, onlyItem(canvas, Items.GOLD_BLOCK, stairs));
            assertEquals(8, blocks(canvas).size());
        }
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270"})
    void eightRealBlocksRiseEvenlyWithoutTouching(int width, int height) {
        arrange(content(width, height), menu());
        ViewCanvas canvas = draw(-1);
        List<ViewCanvas.Stack> blocks = blocks(canvas);
        assertEquals(List.of(Items.END_STONE, Items.PURPUR_BLOCK, Items.GOLD_BLOCK, Items.END_STONE_BRICKS, Items.PURPUR_BLOCK,
                Items.END_STONE_BRICKS, Items.PURPUR_BLOCK, Items.QUARTZ_BLOCK),
                blocks.stream().map(block -> block.stack().getItem()).toList());
        int rise = blocks.get(0).area().y() - blocks.get(1).area().y();
        assertTrue(rise > 0);
        for (int i = 1; i < blocks.size(); i++) {
            Rect before = blocks.get(i - 1).area();
            Rect block = blocks.get(i).area();
            assertTrue(before.right() <= block.x(), before + " touches " + block);
            assertTrue(Math.abs(before.y() - block.y() - rise) <= 1, before + " to " + block);
            assertTrue(Math.abs(before.width() - block.width()) <= 1);
        }
    }

    @Test
    void aNarrowWindowDropsOnlyLevelsInBetween() {
        arrange(content(320, 240), menu());
        ViewCanvas canvas = draw(-1);
        List<Item> blocks = blocks(canvas).stream().map(block -> block.stack().getItem()).toList();
        assertTrue(blocks.size() < 8, blocks.toString());
        assertTrue(blocks.containsAll(List.of(Items.END_STONE, Items.GOLD_BLOCK, Items.QUARTZ_BLOCK)), blocks.toString());
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270"})
    void everyNumberStandsOnAnEqualPlateInTheMiddleOfItsBlock(int width, int height) {
        arrange(content(width, height), menu());
        ViewCanvas canvas = draw(-1);
        List<Rect> plates = canvas.fills.stream().filter(fill -> fill.color() == MenuPainter.alpha(UiPalette.BACKDROP, 0xD7))
                .map(ViewCanvas.Fill::area).toList();
        List<ViewCanvas.Stack> blocks = blocks(canvas);
        assertEquals(blocks.size(), plates.size());
        for (int i = 0; i < plates.size(); i++) {
            Rect plate = plates.get(i);
            Rect block = blocks.get(i).area();
            assertEquals(plates.getFirst().width(), plate.width());
            assertEquals(plates.getFirst().height(), plate.height());
            assertTrue(Math.abs(2 * plate.x() + plate.width() - 2 * block.x() - block.width()) <= 3, plate + " on " + block);
            assertEquals(block.intersect(plate), plate);
        }
        for (String level : List.of("64", "66", "67", "68", "69")) {
            assertEquals(0xFFC8D0E0, canvas.color(level));
        }
        assertEquals(UiPalette.TEXT, canvas.color("70"));
    }

    @Test
    void aMilestoneWithoutRewardsHasNoChest() {
        arrange(LARGE, replaced(menu(), entry(15, "Next milestone: level 65", "")));
        ViewCanvas canvas = draw(-1);
        onlyItem(canvas, Items.GOLD_BLOCK, rect(cell(11)));
        assertFalse(canvas.stacks.stream().anyMatch(shown -> shown.stack().is(Items.CHEST)));
        assertShows(canvas, "Next milestone in 2 levels");
    }

    @Test
    void theBonusStarIsAsDimAsTheOtherSourcesWithoutXp() {
        arrange(LARGE, menu());
        ViewCanvas canvas = draw(-1);
        Rect sources = rect(cell(13));
        int shade = MenuPainter.alpha(UiPalette.BACKDROP, 153);
        assertTrue(canvas.fills(onlyItem(canvas, Items.NETHER_STAR, sources), shade));
        assertTrue(canvas.fills(onlyItem(canvas, Items.EXPERIENCE_BOTTLE, sources), shade));
    }

    @Test
    void onlyTheTwoButtonsAnswerAndWithTheirOwnSlot() {
        arrange(LARGE, menu());
        assertEquals(List.of(20, 24, 4, 11, 13, 15, 22), layout.cells().stream().map(Cell::slot).toList());
        for (int slot : new int[]{20, 24}) {
            assertEquals(slot, view.press(slot, 0, false));
            assertEquals(slot, view.press(slot, 1, false));
            assertEquals(-1, view.press(slot, 0, true));
        }
        for (int slot : new int[]{4, 11, 13, 15, 22, 0, 1000}) {
            assertEquals(-1, view.press(slot, 0, false));
        }
    }

    @Test
    void aButtonThatWasNotSentIsNotThere() {
        arrange(LARGE, menu());
        assertShows(draw(-1), "Daily Challenges", "Wardrobe");
        arrange(LARGE, without(menu(), 20));
        assertFalse(layout.cells().stream().anyMatch(cell -> cell.slot() == 20));
        assertEquals(-1, view.press(20, 0, false));
        assertEquals(24, view.press(24, 0, false));
        ViewCanvas canvas = draw(-1);
        // The XP source has the short name here, so the long ones could only be the button.
        assertShows(canvas, "Daily", "35/300", "Wardrobe");
        assertFalse(canvas.shows("Challenges") || canvas.shows("Daily Challenges"));
        arrange(LARGE, without(without(menu(), 20), 24));
        assertEquals(-1, view.press(24, 0, false));
        assertFalse(draw(-1).shows("Wardrobe"));
    }

    @Test
    void theHighestLevelPromisesNothingMore() {
        List<MenuEntry> entries = replaced(menu(), entry(4, "[❂100] Steve", "Level 100\nTotal XP: 200000"));
        entries = replaced(entries, entry(11, "Progress", "Maximum level reached\nMaximum star reached"));
        entries = replaced(entries, entry(15, "All milestones reached", ""));
        arrange(LARGE, entries);
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, "100", "93", "Maximum level reached", "Maximum star reached", "All milestones reached");
        assertFalse(canvas.shows("101"));
        List<Item> blocks = blocks(canvas).stream().map(block -> block.stack().getItem()).toList();
        assertEquals(8, blocks.size());
        assertEquals(Items.END_STONE, blocks.getLast());
        assertFalse(blocks.contains(Items.GOLD_BLOCK) || blocks.contains(Items.QUARTZ_BLOCK));
        assertFalse(canvas.joined().contains("Next"));
    }

    @Test
    void missingXpAndPerksAreNotMadeUp() {
        arrange(LARGE, without(without(menu(), 13), 22));
        ViewCanvas canvas = draw(-1);
        assertShows(canvas, "XP today is not available");
        assertFalse(canvas.joined().contains("Extra from"));
        assertEquals(List.of(20, 24, 4, 11, 15), layout.cells().stream().map(Cell::slot).toList());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "63 | 64,65,70 | 63,64,65,66,67,68,69,70",
            "61 | 62,65,70 | 61,62,63,64,65,66,67,70",
            "69 | 70,70,70 | 63,64,65,66,67,68,69,70",
            "1 | 2,5,10 | 1,2,3,4,5,6,7,10",
            "2 | 3 | 1,2,3"})
    void theStairsAlwaysHoldYourLevelAndEveryGoal(int level, String goals, String steps) {
        assertEquals(numbers(steps), LevelView.steps(level, numbers(goals), 8));
    }

    @Test
    void theNarratorSkipsTheBarOfSigns() {
        arrange(LARGE, menu());
        assertEquals(List.of("Progress", "1831 / 2245 XP to level 64", "Next star in 7 levels"), view.describe(11, slot -> ItemStack.EMPTY));
        assertEquals(List.of("Steve", "Level 63", "Total XP: 59925"), view.describe(4, slot -> ItemStack.EMPTY));
        assertEquals(List.of(), view.describe(20, slot -> ItemStack.EMPTY));
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270"})
    void everythingFits(int width, int height) {
        Rect area = content(width, height);
        for (String gifts : List.of(GIFTS, EVERY_GIFT, "")) {
            arrange(area, replaced(menu(), entry(15, "Next milestone: level 65", gifts)));
            ViewCanvas canvas = draw(20);
            canvas.assertInside(area);
            canvas.assertTextsApart();
            assertShows(canvas, "63", "65", "70", width > 480 ? "35/300" : "35", "+12", "+3", "+2");
            List<Cell> cells = layout.cells();
            Rect challenges = rect(cells.get(0));
            Rect wardrobe = rect(cells.get(1));
            assertEquals(area.x(), challenges.x(), "Small buttons stand at the bottom left");
            assertEquals(PageFrame.of(area).after(challenges, wardrobe.width()), wardrobe);
            assertEquals(PageFrame.of(area).foot().y(), wardrobe.y());
            for (int i = 0; i < cells.size(); i++) {
                for (Cell other : cells.subList(i + 1, cells.size())) {
                    Rect overlap = rect(cells.get(i)).intersect(rect(other));
                    assertTrue(overlap.width() == 0 || overlap.height() == 0, cells.get(i) + " covers " + other);
                }
            }
        }
    }

    @Test
    void unknownItemsKeepTheOrdinaryCards() {
        assertTrue(LevelView.supports(menu()));
        assertFalse(LevelView.supports(List.of()));
        for (int slot : new int[]{4, 11, 15}) {
            assertFalse(LevelView.supports(without(menu(), slot)));
        }
        List<MenuEntry> more = new ArrayList<>(menu());
        more.add(entry(26, "Prestige", "Click to open"));
        assertFalse(LevelView.supports(more), "A new button must stay reachable");
        assertFalse(LevelView.supports(replaced(menu(), entry(20, "Quests", "Click to open"))));
        assertFalse(LevelView.supports(replaced(menu(), entry(15, "Next milestone: level 65", "A free horse"))));
        assertFalse(LevelView.supports(replaced(menu(), entry(11, "Progress", "Soon"))));
        assertTrue(arrange(LARGE, List.of()).cells().isEmpty());
        assertEquals(-1, view.press(20, 0, false));
    }

    private static List<MenuEntry> menu() {
        return List.of(
                entry(4, "[✬63] Steve", "Level 63\nTotal XP: 59925"),
                entry(11, "Progress", "||||||||||||||||.... 81%\n1831 / 2245 XP to level 64\nNext star in 7 levels"),
                entry(13, "XP today", TODAY),
                entry(15, "Next milestone: level 65", GIFTS),
                entry(20, "Daily Challenges", "Click to open"),
                entry(22, "Level perks", "+12 claim chunks\n+3 force-load chunks\n+2 homes"),
                entry(24, "Wardrobe", "Click to open"));
    }

    private static MenuEntry entry(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.LEVELING.role("Level", 3, slot));
    }

    private static List<MenuEntry> replaced(List<MenuEntry> entries, MenuEntry replacement) {
        return entries.stream().map(entry -> entry.slot() == replacement.slot() ? replacement : entry).toList();
    }

    private static List<MenuEntry> without(List<MenuEntry> entries, int slot) {
        return entries.stream().filter(entry -> entry.slot() != slot).toList();
    }

    private static List<Integer> numbers(String values) {
        return List.of(values.split(",")).stream().map(Integer::valueOf).toList();
    }

    private MenuLayout arrange(Rect area, List<MenuEntry> entries) {
        layout = view.arrange(area, entries, "", 0);
        return layout;
    }

    private ViewCanvas draw(int pointed) {
        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
        head.set(DataComponents.CUSTOM_NAME, Component.empty()
                .append(Component.literal("[✬63] ").withColor(0xFF55FF)).append(Component.literal("Steve").withColor(0xFFFFFF)));
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> slot == 4 ? head : ItemStack.EMPTY, pointed);
        return canvas;
    }

    private static void assertShows(ViewCanvas canvas, String... texts) {
        for (String text : texts) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
    }

    private Cell cell(int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow();
    }

    private static Rect onlyItem(ViewCanvas canvas, Item item, Rect frame) {
        List<Rect> found = canvas.stacks.stream().filter(shown -> shown.stack().is(item)).map(ViewCanvas.Stack::area)
                .filter(area -> area.intersect(frame).equals(area)).toList();
        assertEquals(1, found.size(), item + " in " + frame);
        return found.getFirst();
    }

    private List<ViewCanvas.Stack> blocks(ViewCanvas canvas) {
        Rect stairs = rect(cell(11));
        return canvas.stacks.stream().filter(shown -> BLOCKS.contains(shown.stack().getItem()))
                .filter(shown -> shown.area().intersect(stairs).equals(shown.area())).toList();
    }

    private static void assertStandsOn(Rect item, Rect block) {
        assertTrue(Math.abs(2 * item.x() + item.width() - 2 * block.x() - block.width()) <= 3, item + " beside " + block);
        assertTrue(item.bottom() > block.y() && item.bottom() <= block.y() + block.height() / 2, item + " on " + block);
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static Rect content(int width, int height) {
        return ModalShell.of(width, height).content();
    }
}
