package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class TabListTest {
    private static final TabList.Measure CHROME = (room, tight, pixel) -> tight ? new TabList.Chrome(40, 30, 0) : new TabList.Chrome(60, 40, 0);

    @Test
    void theTagNamesTheServerAndLeavesTheNameWithItsColors() {
        Component line = Component.literal("§8[ATM10] §6[Owner] §fNova§7  12h");
        TabList.Tagged tagged = TabList.untag(line);
        assertEquals(TabList.Server.ATM10, tagged.server());
        assertEquals("[Owner] Nova  12h", tagged.line().getString());
        assertEquals(ChatFormatting.GOLD.getColor(), TabPlaytime.cells(tagged.line()).getFirst().style().getColor().getValue());
    }

    @Test
    void bothSpellingsOfMonsAreOneServer() {
        assertEquals(TabList.Server.MONS, TabList.untag(Component.literal("[Mons] Pip")).server());
        assertEquals(TabList.Server.MONS, TabList.untag(Component.literal("[ATMons] Pip")).server());
        assertNull(TabList.untag(Component.literal("[Admin] Monster")).server());
    }

    @Test
    void theOwnServerComesFirstAndKeepsTheOrderOfVanilla() {
        List<TabList.Group<String>> groups = TabList.group(List.of("a1", "m1", "a2", "m2"),
                name -> name.startsWith("a") ? TabList.Server.ATM10 : TabList.Server.MONS, TabList.Server.MONS);
        assertEquals(List.of(new TabList.Group<>(TabList.Server.MONS, List.of("m1", "m2")),
                new TabList.Group<>(TabList.Server.ATM10, List.of("a1", "a2"))), groups);
    }

    @Test
    void everyGroupKeepsTheRankOrderOfTheServerInsteadOfSortingByName() {
        // Better-TabList orders by rank through team names, so the names here are deliberately not alphabetical.
        List<TabList.Group<String>> groups = TabList.group(List.of("Zed", "Yara", "Wim", "Bo", "Ann", "Cas"),
                name -> switch (name) {
                    case "Zed", "Bo" -> TabList.Server.ATM10;
                    case "Wim" -> null;
                    default -> TabList.Server.MONS;
                }, TabList.Server.ATM10);
        assertEquals(List.of(new TabList.Group<>(TabList.Server.ATM10, List.of("Zed", "Wim", "Bo")),
                new TabList.Group<>(TabList.Server.MONS, List.of("Yara", "Ann", "Cas"))), groups);
    }

    @Test
    void playersWithoutATagBelongToTheOwnServer() {
        List<TabList.Group<String>> groups = TabList.group(List.of("guest", "a1"),
                name -> name.equals("a1") ? TabList.Server.ATM10 : null, TabList.Server.ATM10);
        assertEquals(List.of(new TabList.Group<>(TabList.Server.ATM10, List.of("guest", "a1"))), groups);
    }

    @Test
    void withoutTagsThereIsOneGroupWithoutAServer() {
        List<TabList.Group<String>> groups = TabList.group(List.of("a", "b"), name -> null, null);
        assertEquals(List.of(new TabList.Group<>(null, List.of("a", "b"))), groups);
    }

    @Test
    void onlyTheEmptyLinesAroundAHeaderGo() {
        List<List<TabPlaytime.Cell>> lines = TabList.lines(Component.literal("\n \nNetwork\n\nCoins\n\n"));
        assertEquals(3, lines.size());
        assertTrue(lines.get(1).isEmpty());
        assertTrue(TabList.lines(Component.empty()).isEmpty());
    }

    @Test
    void theWideLettersHaveTheDotOfTheServerHeader() {
        assertTrue("Sen's Network · ATM10".codePoints().allMatch(BadgeFont::has));
    }

    @Test
    void theListOfThePictureIsRoomyInTwoColumns() {
        TabList.Layout layout = TabList.plan(640, 360, 3, List.of(6, 5), true, 150, 160, CHROME);
        assertEquals(new TabList.Layout(1, TabList.Mode.ROOMY, 640, List.of(1, 1), 224), layout);
    }

    @Test
    void manyPlayersTakeMoreColumnsBeforeSmallerRows() {
        TabList.Layout layout = TabList.plan(640, 360, 3, List.of(25, 19), true, 130, 140, CHROME);
        assertEquals(TabList.Mode.ROOMY, layout.mode());
        assertEquals(1, layout.scale());
        assertEquals(List.of(2, 2), layout.columns());
    }

    @Test
    void theListStaysOnEveryScreen() {
        int[][] windows = {{960, 540, 2}, {640, 360, 3}, {480, 270, 4}, {427, 240, 2}, {320, 240, 4}};
        for (int[] window : windows) {
            for (List<Integer> sizes : List.of(List.of(1), List.of(25, 19), List.of(80))) {
                TabList.Layout layout = TabList.plan(window[0], window[1], window[2], sizes, true, 150, 160, CHROME);
                String at = window[0] + "x" + window[1] + " " + sizes + " " + layout;
                int rows = 0;
                int width = 0;
                for (int index = 0; index < sizes.size(); index++) {
                    rows = Math.max(rows, Math.ceilDiv(sizes.get(index), layout.columns().get(index)));
                    width += layout.columns().get(index) * layout.columnWidth();
                }
                TabList.Chrome chrome = CHROME.measure(0, layout.mode() != TabList.Mode.ROOMY, false);
                int height = 10 + chrome.header() + 17 + rows * layout.mode().pitch + chrome.footer();
                assertTrue(height <= window[1] / layout.scale(), at);
                assertTrue(width < window[0] / layout.scale(), at);
            }
        }
    }

    @Test
    void aFullServerNeverGetsLessThanOneScreenPixel() {
        int[][] windows = {{640, 480, 2}, {854, 480, 2}, {1280, 720, 3}, {1920, 1080, 4}};
        for (int[] window : windows) {
            for (List<Integer> sizes : List.of(List.of(28, 16), List.of(35, 19), List.of(54))) {
                TabList.Layout layout = TabList.plan(window[0] / window[2], window[1] / window[2], window[2], sizes, true, 150, 160, CHROME);
                assertTrue(layout.scale() * window[2] > 0.99F, window[0] + "x" + window[1] + " " + sizes + " " + layout);
            }
        }
    }

    @Test
    void onlyOneScreenPixelTakesTheMinecraftFont() {
        TabList.Layout small = TabList.plan(320, 240, 2, List.of(35, 19), true, 150, 160, CHROME);
        TabList.Layout large = TabList.plan(640, 360, 3, List.of(6, 5), true, 150, 160, CHROME);
        assertTrue(TabList.onePixel(small.scale(), 2));
        assertFalse(TabList.onePixel(large.scale(), 3));
    }

    @Test
    void aSmallWindowKeepsTheRankBesideTheNameByPackingTighter() {
        // 130 is "[Imperium] Makena  125h" with its ping in the smooth font, which did not fit a column of 145.
        TabList.Layout layout = TabList.plan(320, 240, 2, List.of(7, 4), true, 130, 140, CHROME);
        assertEquals(TabList.Mode.NARROW, layout.mode());
        assertEquals(1, layout.scale());
        assertTrue(layout.columnWidth() >= layout.mode().spacing.nameX() + 130 + layout.mode().spacing.edge(), layout.toString());
    }

    @Test
    void aNameTooWideForTighterRowsTakesASmallerWholeStepBeforeItIsCut() {
        TabList.Layout layout = TabList.plan(320, 240, 2, List.of(7, 4), true, 160, 170, CHROME);
        assertEquals(0.5F, layout.scale());
        assertEquals(TabList.Mode.ROOMY, layout.mode());
        assertTrue(layout.columnWidth() >= layout.mode().spacing.nameX() + 170 + layout.mode().spacing.edge(), layout.toString());
    }

    @Test
    void pingBarsFollowVanilla() {
        assertEquals(List.of(0, 5, 4, 3, 2, 1), List.of(TabList.bars(-1), TabList.bars(149), TabList.bars(150),
                TabList.bars(300), TabList.bars(999), TabList.bars(1000)));
    }
}
