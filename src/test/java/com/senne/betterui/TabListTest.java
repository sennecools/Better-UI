package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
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
    void thePlateMarkerStaysOnTheNameWithoutTagAndHours() {
        Component name = Component.literal("Nova").withStyle(style -> style.withInsertion("betterleveling:plate:5a2fb0:b48cff:Nova"));
        Component line = Component.empty().append("[Mons] [Owner] ").append(name).append("  12h");
        Component shown = TabPlaytime.of(TabList.untag(line).line()).name();
        assertEquals(new NamePlates.Plate(0x5A2FB0, 0xB48CFF, "Nova"), NamePlates.find(shown).orElseThrow());
    }

    @Test
    void everyServerTintsItsRowsAfterItsAccent() {
        assertEquals(List.of(0xBE5C430A, 0xBE443208), List.of(TabList.Server.ATM10.rowLight, TabList.Server.ATM10.rowDark));
        assertEquals(List.of(0xBE5C1619, 0xBE441112), List.of(TabList.Server.MONS.rowLight, TabList.Server.MONS.rowDark));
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
    void theTitleInBlockLettersDoesNotNameTheServer() {
        String line = "Sen's Network · ATM10";
        String title = line.substring(0, line.length() - TabHeader.suffix(line));
        assertEquals("Sen's Network", title);
        assertTrue(TabHeader.hasBlockLetters(title.toUpperCase(Locale.ROOT)));
        assertEquals(0, TabHeader.suffix("Sen's Network · Season 2"));
    }

    @Test
    void theNumbersOfTheServerHeaderAreRecognised() {
        assertEquals(List.of(new TabHeader.Stat(TabHeader.Kind.COINS, "14,669"), new TabHeader.Stat(TabHeader.Kind.LEVEL, "65"),
                new TabHeader.Stat(TabHeader.Kind.TPS, "20.0"), new TabHeader.Stat(TabHeader.Kind.ONLINE, "11")),
                TabHeader.stats("Coins 14,669 coins  |  Lv. 65  |  20.0 TPS  |  11 Online"));
        assertTrue(TabHeader.stats("Coins 5  |  Lv.   |  20.0 TPS").isEmpty());
        assertTrue(TabHeader.stats("Welcome | 11 Online").isEmpty());
    }

    @Test
    void theWaveOfTheTitleRestsBetweenItsPasses() {
        for (int letter = 0; letter < 13; letter++) {
            assertEquals(0, TabHeader.lift(0, letter));
            assertEquals(0, TabHeader.lift(3400, letter));
        }
        assertEquals(3, TabHeader.lift(825, 0));
    }

    @Test
    void theWidestBadgeFitsBesideALongNameOnAGuiScaleThreeScreen() {
        // A ribbon badge with its icon is about 60 wide, a name of 16 wide letters about 96 and the hours 30.
        TabList.Layout layout = TabList.plan(640, 360, 3, List.of(7, 4), true, 60 + 2 + 96 + 4 + 35 + 7, 200, CHROME);
        assertEquals(TabList.Mode.ROOMY, layout.mode());
        assertEquals(1, layout.scale());
    }

    @Test
    void theListOfThePictureIsRoomyInTwoColumns() {
        TabList.Layout layout = TabList.plan(640, 360, 3, List.of(6, 5), true, 150, 160, CHROME);
        assertEquals(new TabList.Layout(1, TabList.Mode.ROOMY, 640, List.of(1, 1), 240), layout);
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
                int height = 12 + chrome.header() + 16 + rows * layout.mode().pitch + chrome.footer();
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
