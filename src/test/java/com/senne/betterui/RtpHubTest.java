package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RtpHubTest {
    private static final Rect LARGE = new Rect(13, 39, 660, 350);
    private static final int NOTHING = -1;
    private static final int CLOUD = 0x96FFFFFF;
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String READY = "Balance: 883 coins\nLevel: 63\nReady to teleport";
    private static final String WAITING = "Balance: 883 coins\nReady in 1m 5s";
    private static final String FREE = "Price: free\nCooldown: 2m\nClick to teleport";
    private static final String PAID = "Price: 250 coins\nCooldown: 5m\nClick to teleport";
    private static final String BIOMES = "Pick the biome you land in\nPrice: 10 coins\nCooldown: 3m";
    private static final String STRUCTURES = "Teleport near a structure\nPrice: from 15 coins\nCooldown: 5m";

    private long now = 5000;
    private final RtpHub hub = new RtpHub(() -> now);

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
        MenuLayout layout = hub.arrange(LARGE, menu(READY, FREE, BIOMES, STRUCTURES), false);
        ViewCanvas canvas = draw(NOTHING);
        for (String text : List.of("Overworld", "Ready to teleport", "You", "?", "Random teleport", "Free", "Again after 2 min",
                "Find a biome or structure by name", "Biomes", "Pick the biome you land in", "10 coins", "3 min", "Structures",
                "Teleport near a structure", "from 15 coins", "5 min", "Don't move while you teleport")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertFalse(canvas.joined().contains("..."), canvas.joined());
        for (String large : List.of("Overworld", "Random teleport", "Biomes", "Structures", "?")) {
            assertEquals(2, canvas.text(large).scale(), large);
        }
        assertEquals(2, canvas.icons(Icon.COIN).size(), "free has no coin");
        assertEquals(3, canvas.icons(Icon.CLOCK).size());
        assertEquals(1, canvas.icons(Icon.FIND).size());
        assertEquals(2, canvas.icons(Icon.RIGHT).size());
        assertEquals(13, canvas.stacks.size(), "two piles of six blocks and the pearl");
        assertEquals(UiPalette.GREEN, canvas.color("Ready to teleport"));
        assertEquals(List.of(RtpHub.RANDOM, RtpHub.SEARCH, RtpHub.BIOMES, RtpHub.STRUCTURES),
                layout.cells().stream().map(MenuLayout.Cell::slot).toList());
        assertNull(layout.pager());
        canvas.assertInside(LARGE);
        canvas.assertTextsApart();
    }

    @Test
    void anOlderServerWithoutTermsOnTheCardsLeavesThatRowOut() {
        for (Rect area : List.of(LARGE, new Rect(7, 9, 300, 208))) {
            MenuLayout layout = hub.arrange(area, menu(READY, FREE, "Pick the biome you land in", "Teleport near a structure"), false);
            ViewCanvas canvas = draw(NOTHING);
            assertTrue(canvas.shows("Free") && canvas.icons(Icon.COIN).isEmpty(), "only the random teleport has a price, and it is free");
            assertEquals(1, canvas.icons(Icon.CLOCK).size());
            assertEquals(2, canvas.icons(Icon.RIGHT).size());
            assertFalse(canvas.joined().toLowerCase().contains("unknown"), "a card does not guess what was not sent");
            assertNotNull(cell(layout, RtpHub.BIOMES));
            assertNotNull(cell(layout, RtpHub.STRUCTURES));
            canvas.assertInside(area);
            canvas.assertTextsApart();
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "460, 220", "364, 172", "300, 208", "300, 160"})
    void everySizeShowsTheTermsOfAllThree(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        String biomes = "Pick the biome you land in\nPrice: 10 coins\nCooldown: 3m 26s (level 63, normally 5m)";
        String structures = "Teleport near a structure\nPrice: from 2,500 coins\nCooldown: 6m 51s (level 63, normally 10m)";
        for (String random : List.of(FREE, PAID)) {
            hub.arrange(area, menu(READY.replace("883", "9,883"), random, biomes, structures), false);
            ViewCanvas canvas = draw(NOTHING);
            assertEquals(random.equals(FREE) ? 2 : 3, canvas.icons(Icon.COIN).size(), canvas.joined());
            assertEquals(3, canvas.icons(Icon.CLOCK).size(), canvas.joined());
            assertTrue(canvas.shows("10 coins") || canvas.shows("10"), canvas.joined());
            assertTrue(canvas.shows("from 2,500 coins") || canvas.shows("from 2,500"), canvas.joined());
            assertTrue(canvas.shows("3m 26s") && canvas.shows("6m 51s"), canvas.joined());
            assertTrue(canvas.joined().contains("Don't move"), canvas.joined());
            canvas.assertInside(area);
            canvas.assertTextsApart();
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "460, 220", "364, 172", "300, 208", "300, 160"})
    void theAnswersStandInThePlaceOfTheButton(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        List<MenuEntry> menu = menu(READY, PAID, BIOMES, STRUCTURES);
        MenuLayout before = hub.arrange(area, menu, false);
        assertNull(cell(before, RtpView.CONFIRM));
        MenuLayout armed = hub.arrange(area, menu, true);
        assertNull(cell(armed, RtpHub.RANDOM));
        for (MenuLayout.Cell cell : before.cells().stream().filter(cell -> cell.slot() != RtpHub.RANDOM).toList()) {
            assertEquals(cell, cell(armed, cell.slot()), "nothing else moves while confirming");
        }
        Rect button = box(before, RtpHub.RANDOM);
        Rect confirm = box(armed, RtpView.CONFIRM);
        assertEquals(PageFrame.split(button).yes(), confirm);
        assertEquals(PageFrame.split(button).no(), box(armed, RtpView.CANCEL));

        ViewCanvas canvas = draw(NOTHING);
        assertTrue(canvas.shows("Pay 250 coins"), canvas.joined());
        assertTrue(canvas.shows("Cancel"), canvas.joined());
        assertEquals(1, canvas.fills.stream().filter(fill -> fill.color() == UiPalette.CYAN && fill.area().height() == confirm.height()
                && fill.area().width() == confirm.width() - 2).count(), "confirm is the one bright button");
        assertTrue(canvas.icons(Icon.COIN).size() == 3, "the price stays while confirming");
        canvas.assertInside(area);
        canvas.assertTextsApart();
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 1", "60, 30", "5, 350", "660, 4", "204, 60", "120, 350"})
    void aCollapsedWindowKeepsEverythingInside(int width, int height) {
        Rect area = new Rect(9, 11, width, height);
        for (boolean armed : new boolean[]{false, true}) {
            for (MenuLayout.Cell cell : hub.arrange(area, menu(READY, PAID, BIOMES, STRUCTURES), armed).cells()) {
                Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
                assertEquals(box, box.intersect(area));
            }
            draw(NOTHING).assertInside(area);
        }
    }

    @Test
    void thePearlFliesOnceWhenTheButtonIsPointedAtAndThenRests() {
        hub.arrange(LARGE, menu(READY, FREE, BIOMES, STRUCTURES), false);
        Rect goal = pearl(NOTHING);
        now += 60_000;
        assertEquals(goal, pearl(NOTHING), "without the pointer nothing moves");

        Rect start = pearl(RtpHub.RANDOM);
        assertTrue(start.x() < goal.x() - 100, start + " starts at the player, not at " + goal);
        now += RtpHub.FLIGHT_MILLIS / 2;
        Rect halfway = pearl(RtpHub.RANDOM);
        assertTrue(halfway.x() > start.x() && halfway.x() < goal.x() && halfway.y() < goal.y(), halfway + " is in the air");
        now += RtpHub.FLIGHT_MILLIS / 2;
        assertEquals(goal, pearl(RtpHub.RANDOM));
        for (int wait : new int[]{1, 100, 199, 200, 5000}) {
            now += wait;
            assertEquals(goal, pearl(RtpHub.RANDOM), "it does not loop");
        }

        assertEquals(goal, pearl(NOTHING));
        assertEquals(start, pearl(RtpHub.RANDOM), "pointing again throws it again");
    }

    @Test
    void thePearlStaysWhenThereIsNothingToPress() {
        String disabled = "";
        for (List<MenuEntry> menu : List.of(menu(WAITING, FREE, BIOMES, STRUCTURES), menu(READY, disabled, BIOMES, STRUCTURES))) {
            hub.arrange(LARGE, menu, false);
            assertFalse(hub.open());
            assertEquals(pearl(NOTHING), pearl(RtpHub.RANDOM));
        }
        hub.arrange(LARGE, menu(READY, PAID, BIOMES, STRUCTURES), true);
        assertEquals(pearl(NOTHING), pearl(RtpHub.RANDOM));
    }

    @Test
    void withoutAnimationsThePearlNeverMoves(@TempDir Path directory) {
        ChatConfig.Values original = ChatConfig.current();
        try {
            ChatConfig.set(directory.resolve("still.json"), ChatConfig.parse("{\"chatAnimations\":false}"));
            hub.arrange(LARGE, menu(READY, FREE, BIOMES, STRUCTURES), false);
            assertEquals(pearl(NOTHING), pearl(RtpHub.RANDOM));
        } finally {
            ChatConfig.set(directory.resolve("restore.json"), original);
        }
    }

    @Test
    void theCountdownReplacesTheLabelAndIsShownOnce() {
        hub.arrange(LARGE, menu(WAITING, PAID, BIOMES, STRUCTURES), false);
        ViewCanvas canvas = draw(RtpHub.RANDOM);
        assertFalse(canvas.shows("Random teleport"));
        assertEquals(1, canvas.texts.stream().filter(text -> text.value().contains("Ready in")).count());
        assertEquals(UiPalette.DISABLED, canvas.color("Ready in 1m 5s"));
        assertTrue(canvas.shows("250 coins") && canvas.shows("Again after 5 min"), "the terms stay readable");
    }

    @ParameterizedTest
    @CsvSource({"3m, 3 min", "10m, 10 min", "1m 5s, 1m 5s", "45s, 45s", "1h, 1h", "1h 5m, 1h 5m", "none, none", "No cooldown, No cooldown",
            "'', ''", "m, m", "3 min, 3 min", "about 3m, about 3m"})
    void onlyWholeMinutesAreWrittenOut(String sent, String shown) {
        assertEquals(shown, RtpHub.formatTime(sent));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "364, 172", "300, 160"})
    void aCountdownOfWholeMinutesIsWrittenOutAndStillBlocks(int width, int height) {
        hub.arrange(new Rect(17, 23, width, height), menu("Ready in 3m", PAID, BIOMES, STRUCTURES), false);
        ViewCanvas canvas = draw(RtpHub.RANDOM);
        assertEquals(UiPalette.DISABLED, canvas.color("Ready in 3 min"));
        assertFalse(canvas.shows("Ready in 3m"), canvas.joined());
        assertFalse(hub.open());
        assertEquals("Ready in 3 min", hub.describe(RtpHub.RANDOM).get(1));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "460, 220", "364, 172", "300, 208", "300, 160"})
    void nothingFreeHasACoin(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        hub.arrange(area, menu(READY, FREE, BIOMES.replace("10 coins", "free"), STRUCTURES.replace("15 coins", "free")), false);
        ViewCanvas canvas = draw(NOTHING);
        assertEquals(2, canvas.texts.stream().filter(text -> text.value().equals("Free")).count(), canvas.joined());
        assertEquals(UiPalette.TEXT, canvas.color("Free"));
        assertEquals(UiPalette.TEXT, canvas.color("from free"));
        assertEquals(List.of(), canvas.icons(Icon.COIN));
        assertEquals(3, canvas.icons(Icon.CLOCK).size(), canvas.joined());
        assertTrue(hub.open());
        canvas.assertInside(area);
        canvas.assertTextsApart();
    }

    @Test
    void aSmallCardShortensThePriceBeforeTheMinutes() {
        hub.arrange(new Rect(17, 23, 364, 172), menu(READY, FREE, BIOMES, STRUCTURES), false);
        ViewCanvas canvas = draw(NOTHING);
        for (String text : List.of("Again after 2 min", "10 coins", "3 min", "from 15", "5 min")) {
            assertTrue(canvas.shows(text), "Missing " + text + " in " + canvas.joined());
        }
        assertEquals(2, canvas.icons(Icon.RIGHT).size());
        canvas.assertTextsApart();
    }

    @Test
    void theNarrowestCardKeepsItsRowWithTheTimeAsSent() {
        Rect area = new Rect(17, 23, 300, 208);
        hub.arrange(area, menu(READY, FREE, BIOMES, STRUCTURES), false);
        ViewCanvas canvas = draw(NOTHING);
        assertTrue(canvas.shows("from 15") && canvas.shows("5m"), canvas.joined());
        assertEquals(canvas.text("from 15").area().y(), canvas.text("5m").area().y());
        canvas.assertInside(area);
        canvas.assertTextsApart();
    }

    @Test
    void aDisabledRandomTeleportHasNoTerms() {
        List<MenuEntry> menu = new ArrayList<>(menu(READY, "", BIOMES, STRUCTURES));
        menu.set(1, card(RtpHub.RANDOM, "Random teleport disabled", ""));
        hub.arrange(LARGE, menu, false);
        ViewCanvas canvas = draw(NOTHING);
        assertEquals(UiPalette.DISABLED, canvas.color("Random teleport disabled"));
        assertEquals(2, canvas.icons(Icon.COIN).size(), "only the two cards have a price");
        assertFalse(hub.open());
    }

    @Test
    void aPriceThatWasNotSentIsCalledUnknown() {
        hub.arrange(LARGE, menu(READY, "Click to teleport", BIOMES, STRUCTURES), false);
        assertTrue(draw(NOTHING).shows("Price unknown"));
        assertTrue(hub.describe(RtpHub.RANDOM).contains("Price unknown"));
        hub.arrange(LARGE, menu(READY, "Click to teleport", BIOMES, STRUCTURES), true);
        ViewCanvas asked = draw(NOTHING);
        assertTrue(asked.shows("Price unknown") && asked.shows("Confirm"), asked.joined());
        assertEquals("Confirm: price unknown", hub.describe(RtpView.CONFIRM).getFirst());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "4 coins | 10 coins | true",
            "4 coins | from 15 coins | true",
            "1 coin | 2 coins | true",
            "0 coins | 1 coin | true",
            "$9.99 | $10 | true",
            "1,999 coins | 2,500 coins | true",
            "10 coins | 10 coins | false",
            "883 coins | from 15 coins | false",
            "4 coins | Free | false",
            "4 coins | from free | false",
            "loading | 10 coins | false",
            "unavailable | 10 coins | false",
            "4 gems | 10 coins | false",
            "$4 | 10 coins | false",
            "1.2k coins | 10 coins | false",
            "1.000 coins | 250 coins | false",
            "'' | 10 coins | false"
    })
    void onlyTwoAmountsOfOneCurrencyCanFallShort(String balance, String price, boolean lacks) {
        assertEquals(lacks, RtpHub.lacks(balance, price));
    }

    @Test
    void tooLittleMoneyIsWarnedAboutButStillPressable() {
        hub.arrange(LARGE, menu("Balance: 12 coins\nReady to teleport", PAID, BIOMES, STRUCTURES), false);
        ViewCanvas canvas = draw(NOTHING);
        assertTrue(canvas.shows("Random teleport costs 250 coins, you have 12 coins"), canvas.joined());
        assertEquals(UiPalette.RED, canvas.color("250 coins"));
        assertEquals(UiPalette.GOLD, canvas.color("10 coins"));
        assertEquals(UiPalette.RED, canvas.color("from 15 coins"));
        assertEquals(UiPalette.ORANGE, canvas.color("You have only 12 coins"));
        assertEquals(UiPalette.TEXT, canvas.color("Random teleport"), "a button that does not invite");
        assertTrue(hub.open(), "the server decides, because the balance is only as new as the menu");

        for (String balance : List.of("Balance: loading\n", "Balance: unavailable\n", "")) {
            hub.arrange(LARGE, menu(balance + "Ready to teleport", PAID, BIOMES, STRUCTURES), false);
            canvas = draw(NOTHING);
            assertEquals(UiPalette.GOLD, canvas.color("250 coins"));
            assertFalse(canvas.joined().contains("only"), canvas.joined());
        }
    }

    @ParameterizedTest
    @CsvSource({"minecraft:overworld, Overworld", "minecraft:the_nether, The Nether", "minecraft:the_end, The End",
            "allthemodium:mining, Mining", "'', Unknown dimension", "not a dimension, Not a dimension"})
    void theLandscapeIsOfTheDimensionYouAreIn(String dimension, String name) {
        hub.arrange(LARGE, menu(READY, FREE, BIOMES, STRUCTURES), false);
        ViewCanvas canvas = new ViewCanvas();
        hub.draw(canvas, ViewCanvas.FONT, NOTHING, dimension);
        assertTrue(canvas.shows(name), canvas.joined());
        assertTrue(canvas.fills.stream().noneMatch(fill -> fill.color() == CLOUD), "clouds are a part of the scene, not drawn over its trees");
    }

    @Test
    void aLongDimensionNameIsCutInsideItsLandscape() {
        for (Rect area : List.of(LARGE, new Rect(0, 0, 300, 160))) {
            hub.arrange(area, menu(READY, FREE, BIOMES, STRUCTURES), false);
            ViewCanvas canvas = new ViewCanvas();
            hub.draw(canvas, ViewCanvas.FONT, NOTHING, "mod:the_remarkably_long_name_of_a_dimension_that_never_ever_fits_in_any_window_at_all");
            assertTrue(canvas.joined().contains("..."));
            canvas.assertInside(area);
            canvas.assertTextsApart();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {RtpHub.SEARCH, RtpHub.BIOMES, RtpHub.STRUCTURES})
    void whatIsPointedAtGetsAnOutline(int slot) {
        MenuLayout layout = hub.arrange(LARGE, menu(READY, FREE, BIOMES, STRUCTURES), false);
        Rect box = box(layout, slot);
        Rect edge = new Rect(box.x() + 1, box.y(), box.width() - 2, 1);
        assertFalse(draw(NOTHING).fills(edge, UiPalette.CYAN));
        assertTrue(draw(slot).fills(edge, UiPalette.CYAN));
    }

    @Test
    void everythingIsDescribedForTheNarrator() {
        hub.arrange(LARGE, menu(READY, PAID, BIOMES, STRUCTURES), true);
        assertEquals(List.of("Random teleport", "Price: 250 coins", "Cooldown: 5 min", "You confirm before you pay"), hub.describe(RtpHub.RANDOM));
        assertEquals(List.of("Biomes", "Pick the biome you land in", "Price: 10 coins", "Cooldown: 3 min"), hub.describe(RtpHub.BIOMES));
        assertEquals(List.of("Structures", "Teleport near a structure", "Price: from 15 coins", "Cooldown: 5 min"), hub.describe(RtpHub.STRUCTURES));
        assertEquals(List.of("Search", "Find a biome or structure by name"), hub.describe(RtpHub.SEARCH));
        assertEquals(List.of("Pay 250 coins", "Random teleport"), hub.describe(RtpView.CONFIRM));
        assertEquals(List.of("Cancel", "Nothing is paid"), hub.describe(RtpView.CANCEL));
        assertEquals(List.of(), hub.describe(49));

        hub.arrange(LARGE, menu(WAITING, "Price: free\nCooldown: none\nClick to teleport", "Pick", "Near"), false);
        assertEquals(List.of("Random teleport", "Ready in 1m 5s", "Price: Free", "No cooldown"), hub.describe(RtpHub.RANDOM));
        assertEquals(List.of("Biomes", "Pick"), hub.describe(RtpHub.BIOMES));
    }

    @Test
    void aPriceThatDoesNotFitTurnsTheTeleportOff() {
        String dear = PAID.replace("250 coins", "$123,456,789,012,345,678.90");
        hub.arrange(new Rect(17, 23, 300, 160), menu(READY, dear, BIOMES, STRUCTURES), false);
        ViewCanvas canvas = draw(RtpHub.RANDOM);
        assertFalse(canvas.joined().contains("123,456"), canvas.joined());
        assertEquals(UiPalette.DISABLED, canvas.color("Random teleport"));
        assertFalse(hub.open());
        assertTrue(hub.describe(RtpHub.RANDOM).contains("Price: $123,456,789,012,345,678.90"));
        hub.arrange(LARGE, menu(READY, PAID, BIOMES, STRUCTURES), false);
        draw(NOTHING);
        assertTrue(hub.open());
    }

    @Test
    void theTwoPilesDiffer() {
        hub.arrange(LARGE, menu(READY, FREE, BIOMES, STRUCTURES), false);
        ViewCanvas canvas = draw(NOTHING);
        assertTrue(canvas.stacks.stream().anyMatch(stack -> stack.stack().is(Items.GRASS_BLOCK)));
        assertTrue(canvas.stacks.stream().anyMatch(stack -> stack.stack().is(Items.CHISELED_STONE_BRICKS)));
        assertNotEquals(canvas.stacks.get(1).stack().getItem(), canvas.stacks.get(7).stack().getItem());
    }

    @Test
    void thePointedCardRisesAndItsPileGrows() {
        Motion.enabled = () -> true;
        hub.arrange(LARGE, menu(READY, FREE, BIOMES, STRUCTURES), false);
        long[] later = {1_000_000};
        Motion.clock = () -> later[0];
        Motion.reset();
        ViewCanvas resting = draw(NOTHING);
        draw(RtpHub.BIOMES);
        later[0] += 1_000;
        ViewCanvas pointed = draw(RtpHub.BIOMES);
        assertEquals(-Motion.LIFT, pointed.text("Biomes").area().y() - resting.text("Biomes").area().y());
        assertEquals(resting.text("Structures"), pointed.text("Structures"));
        assertTrue(grass(pointed).width() > grass(resting).width());
    }

    private static Rect grass(ViewCanvas canvas) {
        return canvas.stacks.stream().filter(stack -> stack.stack().is(Items.GRASS_BLOCK)).findFirst().orElseThrow().area();
    }

    private Rect pearl(int pointed) {
        return draw(pointed).stacks.stream().filter(stack -> stack.stack().is(Items.ENDER_PEARL)).findFirst().orElseThrow().area();
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        hub.draw(canvas, ViewCanvas.FONT, pointed, OVERWORLD);
        return canvas;
    }

    private static Rect box(MenuLayout layout, int slot) {
        MenuLayout.Cell cell = cell(layout, slot);
        assertNotNull(cell, "no cell for " + slot);
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static MenuLayout.Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElse(null);
    }

    private static MenuEntry card(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.Role.CARD);
    }

    private static List<MenuEntry> menu(String status, String random, String biomes, String structures) {
        return List.of(card(4, "Your status", status), card(RtpHub.RANDOM, "Random teleport", random), card(RtpHub.BIOMES, "Biomes", biomes),
                card(RtpHub.STRUCTURES, "Structures", structures), card(RtpHub.SEARCH, "Search", "Find a biome or structure by name"),
                new MenuEntry(49, "Close", "", MenuKind.Role.CONTROL));
    }
}
