package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.HubPage.Target;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.TodayView.Layout;
import com.senne.betterui.TodayView.Measure;
import com.senne.betterui.TodayView.Quest;
import com.senne.betterui.ViewCanvas.Stack;
import com.senne.betterui.ViewCanvas.Text;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

class TodayViewTest {
    private static final int BUTTON = Ui.Button.SMALL.height;
    private static final String STATUS = """
            "level":12,"xp":120,"needed":480,"nextUnlock":"Level 15: Title, $50.00","claimed":true,"streak":4,"dailyXp":150,"dailyCap":600""";
    private static final String MINE = """
            {"id":"2026-12-23:0:0","title":"Mine 64 stone in the Overworld","bonus":false,"icon":"minecraft:stone","progress":64,"target":64,"xp":35,"tracked":false}""";
    private static final String CRAFT = """
            {"id":"2026-12-23:0:1","title":"Craft 8 chests","bonus":false,"icon":"minecraft:chest","progress":1,"target":8,"xp":30,"tracked":false,"rerollPrice":5000,"rerollLabel":"$50.00"}""";
    private static final String CATCH = """
            {"id":"2026-12-23:2:0","title":"Catch 10 fish","bonus":false,"icon":"minecraft:cod","progress":3,"target":10,"xp":40,"tracked":true,"rerollPrice":0}""";
    private static final String REGULAR = MINE + "," + CRAFT + "," + CATCH;
    private static final String BONUS_A = """
            {"id":"2026-12-23:3:0","title":"Defeat 40 zombies","bonus":true,"icon":"minecraft:iron_sword","progress":12,"target":40,"xp":60,"tracked":false,"rerollPrice":0}""";
    private static final String BONUS_B = """
            {"id":"2026-12-23:4:0","title":"Smelt 128 iron","bonus":true,"icon":"minecraft:furnace","progress":0,"target":128,"xp":60,"tracked":true,"rerollPrice":2500,"rerollLabel":"$25.00"}""";
    private static final String BONUS_DONE = """
            {"id":"2026-12-23:5:0","title":"Trade 5 times","bonus":true,"icon":"minecraft:emerald","progress":5,"target":5,"xp":60,"tracked":false}""";
    private static final String BONUS_C = BONUS_DONE.replace("\"progress\":5", "\"progress\":2");
    private static final String OPEN_BONUS = BONUS_A + "," + BONUS_B + "," + BONUS_C;

    private static final String LONG_TITLE = "Craft 2,500 Reinforced Deepslate Tile Stairs with Advanced Crafting Tables in the Mining Dimension";
    private static final String LONG = """
            {"id":"2026-12-26:0:1","title":"%s","difficulty":"Expert","bonus":false,"icon":"minecraft:chest","progress":0,"target":2500,"xp":1250,"coins":"$1,250.00","tracked":true,"rerollPrice":5000,"rerollLabel":"$50.00"}""".formatted(LONG_TITLE);
    private static final String MEDIUM = """
            {"id":"2026-12-26:1:1","title":"Mine 12,500 blocks","difficulty":"Medium","bonus":false,"icon":"minecraft:stone","progress":1250,"target":12500,"xp":35,"coins":"$25.00","tracked":false,"rerollPrice":5000,"rerollLabel":"$50.00"}""";
    private static final String LORE = """
            {"id":"2026-12-26:2:1","title":"Catch 10 fish\\nOnly counts in rivers of the Overworld\\n\\nAuto-fishers do not count","difficulty":"Hard","bonus":false,"icon":"minecraft:cod","progress":3,"target":10,"xp":40,"tracked":false,"rerollPrice":0}""";
    private static final String LONG_BONUS = """
            {"id":"2026-12-26:3:1","title":"Complete quest: The Long Road to the Allthemodium Smithing Template","difficulty":"Nightmare","bonus":true,"icon":"minecraft:book","progress":0,"target":1,"xp":600,"coins":"$5,000.00","tracked":false,"rerollPrice":0}""";
    private static final String HARD = """
            {"id":"2026-12-26:4:1","title":"Mine 2,500 Deepslate","difficulty":"Hard","bonus":false,"icon":"minecraft:stone","progress":0,"target":2500,"xp":120,"coins":"2,500 coins","tracked":false,"rerollPrice":0}""";
    private static final String LONG_DAY = String.join(",", LONG, MEDIUM, LORE, LONG_BONUS, BONUS_A, BONUS_B);

    // What the servers of 27 December 2026 really send, before and after they name the things that count.
    private static final String SENT = """
            {"id":"2026-12-27:0:0","title":"Collect 128 Wheat","bonus":false,"icon":"minecraft:chest","progress":100,"target":128,"xp":50,"coins":"75 coins","difficulty":"Medium","tracked":false,"rerollPrice":0},
            {"id":"2026-12-27:1:0","title":"Craft 4 Enchanting Tables","bonus":false,"icon":"minecraft:crafting_table","progress":4,"target":4,"xp":90,"coins":"150 coins","difficulty":"Hard","tracked":false},
            {"id":"2026-12-27:2:0","title":"Mine 2560 Deepslate or Tuff","bonus":false,"icon":"minecraft:stone","progress":640,"target":2560,"xp":160,"coins":"300 coins","difficulty":"Expert","tracked":false,"rerollPrice":0},
            {"id":"2026-12-27:3:0","title":"Defeat 25 Creepers","bonus":true,"icon":"minecraft:zombie_head","progress":17,"target":25,"xp":100,"coins":"150 coins","tracked":false,"rerollPrice":0}""";
    private static final String NAMED = SENT
            .replace("\"id\":\"2026-12-27:0:0\"", "\"id\":\"2026-12-27:0:0\",\"subjects\":[{\"kind\":\"item\",\"id\":\"minecraft:wheat\"}]")
            .replace("\"id\":\"2026-12-27:2:0\"", "\"id\":\"2026-12-27:2:0\",\"subjects\":[{\"kind\":\"block\",\"id\":\"minecraft:deepslate\"},{\"kind\":\"block\",\"id\":\"minecraft:tuff\"}]");
    private static final String PAID = NAMED.replace("\"75 coins\"", "\"1,250 coins\"").replace("\"150 coins\"", "\"2,500 coins\"")
            .replace("\"300 coins\"", "\"9,750 coins\"").replace("\"xp\":50,", "\"xp\":1050,").replace("\"xp\":90,", "\"xp\":1090,")
            .replace("\"xp\":160,", "\"xp\":1160,");
    private static final String RESET = ",\"resetIn\":15600";

    private static final String READY = """
            {"claimed":false,"currentStreak":12,"day":13,"cycleDay":6,"cycleLength":7,"reward":"570 coins","bonus":"500 coins","zone":"Europe/Brussels",\
            "nextResetAt":1798498800000,"nextClaimAt":1798498800000,"resetOnMissedDay":true,"effectiveGrace":1,"usesGrace":false,"payoutMayBeBlocked":false}""";
    private static final String BLOCKED = READY.replace("\"payoutMayBeBlocked\":false", "\"payoutMayBeBlocked\":true");
    private static final String COLLECTED = READY.replace("\"claimed\":false,\"currentStreak\":12", "\"claimed\":true,\"currentStreak\":13")
            .replace(",\"payoutMayBeBlocked\":false", "");
    private static final String RICH = BLOCKED.replace("570 coins", "$1,234,567,890.00").replace("\"currentStreak\":12,\"day\":13", "\"currentStreak\":1233,\"day\":1234");

    private static final Font MODERN = ViewCanvas.font(new Glyphs());
    private static final List<String> SPOKEN = new ArrayList<>();

    @BeforeAll
    static void startClient() throws Exception {
        HubPage.startClient();
        Unsafe unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        field(Minecraft.class, "narrator").set(Minecraft.getInstance(), unsafe.allocateInstance(Narrator.class));
    }

    @AfterAll
    static void stopClient() throws Exception {
        HubPage.stopClient();
    }

    @AfterEach
    void leaveServer() {
        ClientUi.onLoggingOut(null);
    }

    @BeforeEach
    void reset() {
        SPOKEN.clear();
        at(10_000);
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238"})
    void aNormalDayFitsWideWindowsWithoutScrolling(int width, int height) {
        for (String day : List.of(day(REGULAR + "," + OPEN_BONUS), day(REGULAR + "," + BONUS_A), day(SENT), day(NAMED) + RESET)) {
            HubPage page = show(day, width, height);

            assertTrue(page.content().height() <= height, () -> page.content() + " for " + day);
        }
    }

    @ParameterizedTest
    @CsvSource({"364, 172", "204, 90"})
    void narrowWindowsScroll(int width, int height) {
        HubPage page = show(day(REGULAR + "," + OPEN_BONUS), width, height);

        assertTrue(page.content().height() > height);
        assertEquals(width, page.content().width());
    }

    @Test
    void everyLayoutStaysInBoundsWithoutOverlap() {
        for (int width : new int[] {HubLayout.MIN_CONTENT_WIDTH, 299, 300, 319, 320, 364, 479, 480, 551, 660}) {
            for (int height : new int[] {60, 172, 271, 350}) {
                for (int regular : new int[] {0, 1, 3, 4, 9}) {
                    for (int bonus = 0; bonus <= 3; bonus++) {
                        for (int with = 0; with < 8; with++) {
                            boolean streak = with % 2 == 1;
                            int foot = new int[] {0, 8, 18, 0}[with / 2];
                            int hints = new int[] {0, 0, 28, 8}[with / 2];
                            Layout layout = Layout.of(width, height, streak, regular, bonus, hints, foot, UNEVEN);
                            String name = width + "x" + height + " with " + regular + "+" + bonus + ", streak " + streak + ", hints " + hints + ", foot " + foot;
                            List<Rect> parts = Stream.of(List.of(layout.streak(), layout.coins(), layout.xp(), layout.hints(), layout.heading(), layout.foot(), layout.notice()),
                                    layout.regular(), layout.bonus()).flatMap(List::stream).filter(rect -> rect.height() > 0).toList();
                            Rect content = new Rect(0, 0, width, layout.height());

                            assertTrue(layout.coins().height() >= UNEVEN.coins(layout.coins().width()), name);
                            assertEquals(regular, layout.regular().size(), name);
                            assertEquals(bonus, layout.bonus().size(), name);
                            assertEquals(streak, layout.streak().height() > 0, name);
                            assertEquals(foot, layout.foot().height(), name);
                            assertEquals(hints, layout.hints().height(), name);
                            assertTrue(hints == 0 || layout.hints().y() == layout.xp().bottom() + TodayView.GAP, name);
                            assertEquals(bonus > 1 || bonus == 1 && width < TodayView.ROW_WIDTH, layout.heading().height() > 0, name);
                            assertEquals(regular + bonus == 0, layout.notice().height() > 0, name);
                            assertApart(parts, name);
                            parts.forEach(rect -> assertInside(rect, content, name));
                        }
                    }
                }
            }
        }
    }

    @Test
    void everyCardGetsTheHeightItsTextNeeds() {
        for (int width : new int[] {204, 364, 524, 660}) {
            for (int height : new int[] {90, 350}) {
                Layout layout = Layout.of(width, height, true, 5, 3, 8, 8, UNEVEN);
                for (int i = 0; i < 5; i++) {
                    assertTrue(layout.regular().get(i).height() >= needed(false, i, layout.regular().get(i).width()));
                }
                for (int i = 0; i < 3; i++) {
                    assertTrue(layout.bonus().get(i).height() >= needed(true, i, layout.bonus().get(i).width()));
                }
                assertTrue(layout.xp().height() >= UNEVEN.xp(layout.xp().width()));
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "480, 200", "479, 200", "364, 172", "319, 160", "204, 90"})
    void nothingDrawnOverlapsOrLeavesThePage(int width, int height) {
        String closed = "," + OPEN_BONUS.replace(BONUS_C, BONUS_DONE);
        for (String day : List.of(day(REGULAR + "," + OPEN_BONUS), day(LONG_DAY), day(LONG_DAY + "," + BONUS_DONE), day(HARD + "," + LONG_BONUS),
                day(REGULAR + closed).replace("\"bonusPaid\":false", "\"bonusPaid\":true"), day(REGULAR + "," + BONUS_DONE), day(MINE), day(BONUS_A),
                day(LONG + "," + MEDIUM + "," + LORE + "," + HARD), day(SENT) + RESET, day(NAMED) + RESET, day(""), day("") + RESET, STATUS)) {
            assertTidy(show(day, width, height), day);
        }
        assertTidy(page(width, height).show("{}"), "nothing");
        // Between the two presses of a swap the texts are different.
        HubPage page = show(day(LONG_DAY), width, height);
        page.click(target(page, "Swap: "));
        assertTidy(page, "armed");
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "364, 172", "204, 90"})
    void longChallengesAreReadInFull(int width, int height) {
        HubPage page = show(day(LONG_DAY), width, height);
        String text = page.canvas().joined();

        for (String expected : List.of(LONG_TITLE, "Mine 12,500 blocks", "Only counts in rivers of the Overworld", "Auto-fishers do not count",
                "Complete quest: The Long Road to the Allthemodium Smithing Template", "Nightmare", "Expert", "Medium", "Hard", "0 of 2,500",
                "1,250 of 12,500", "+1,250 XP", "$1,250.00", "+35 XP", "$25.00", "+40 XP", "+600 XP", "$5,000.00")) {
            assertTrue(text.contains(expected), () -> expected + " is missing from " + text);
        }
        assertFalse(text.contains("..."), text);
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "204, 90"})
    void aLongUnlockIsReadInFull(int width, int height) {
        String unlock = "Level 20: Sparkle trail, Aurora gradient, $20,000.00, +2 claim chunks, +1 force-load chunks, +1 homes";
        String text = show(day(REGULAR).replace("Level 15: Title, $50.00", unlock), width, height).canvas().joined();

        assertTrue(text.contains("At level 20: " + unlock.substring(10)), text);
    }

    @ParameterizedTest
    @CsvSource({"524, 238, '2,500 coins'", "364, 172, '2,500 coins'", "325, 150, '2,500'", "304, 194, '2,500 coins'"})
    void theFirstChallengeIsReadAtOnceOnCompactScreens(int width, int height, String coins) {
        HubPage page = show(day(HARD + "," + MEDIUM), width, height);

        for (String text : List.of("Mine 2,500 Deepslate", "Hard", "0 of 2,500", "+120 XP", coins)) {
            Rect area = page.canvas().text(text).area();
            assertEquals(area, area.intersect(page.visible()), text);
        }
    }

    @Test
    void aChallengeShowsABigPictureOfTheThingThatCounts() {
        HubPage page = show(day(NAMED), 660, 350);

        assertEquals(64, stack(page, "minecraft:wheat").area().width());
        assertEquals(64, stack(page, "minecraft:enchanting_table").area().width());
        assertEquals(48, stack(page, "minecraft:creeper_head").area().width());
        Stack front = stack(page, "minecraft:deepslate");
        Stack behind = stack(page, "minecraft:tuff");
        assertEquals(64, front.area().width());
        assertEquals(48, behind.area().width());
        assertTrue(behind.z() < front.z());
        assertEquals(front.area().bottom(), behind.area().bottom());
    }

    @Test
    void anOlderServerShowsTheThingInTheTitleOrTheKind() {
        HubPage page = show(day(SENT), 660, 350);

        assertEquals(64, stack(page, "minecraft:wheat").area().width());
        assertEquals(64, stack(page, "minecraft:stone").area().width());
        assertEquals(1, page.canvas().stacks.stream().filter(stack -> item(stack).equals("minecraft:chest")).count(), "Only the daily coins");
    }

    @Test
    void aChallengeWithoutAnyPictureKeepsItsText() {
        HubPage page = show(day(CRAFT.replace("Craft 8 chests", "Do something").replace("minecraft:chest", "")), 660, 350);

        assertTrue(page.canvas().shows("Do something"));
        assertEquals(List.of("minecraft:chest", "minecraft:experience_bottle"), page.canvas().stacks.stream().map(TodayViewTest::item).toList());
    }

    @ParameterizedTest
    @CsvSource({"0, 128, 0", "1, 128, 1", "40, 64, 10", "100, 128, 13", "127, 128, 15", "128, 128, 16", "1000000, 2147483647, 1"})
    void theBarShowsALittleAndIsOnlyFullWhenDone(int progress, int target, int filled) {
        HubPage page = show(day(CRAFT.replace("\"progress\":1", "\"progress\":" + progress).replace("\"target\":8", "\"target\":" + target)), 660, 350);
        int color = progress == target ? UiPalette.GREEN : UiPalette.CYAN;
        int top = page.canvas().text("Craft 8 chests").area().bottom();

        assertEquals(filled, page.canvas().fills.stream().filter(fill -> fill.color() == color && fill.area().height() == 8 && fill.area().y() >= top).count());
    }

    @Test
    void aShortChallengeHasOnePiecePerStep() {
        HubPage page = show(day(CRAFT), 660, 350);
        int top = page.canvas().text("Craft 8 chests").area().bottom();

        assertEquals(7, page.canvas().fills.stream()
                .filter(fill -> fill.color() == UiPalette.BORDER && fill.area().height() == 8 && fill.area().y() >= top).count());
    }

    @Test
    void coloursKeepTheirMeaning() {
        HubPage page = show(day(LONG + "," + MEDIUM + "," + MINE + "," + BONUS_A), 660, 350);
        ViewCanvas canvas = page.canvas();

        assertEquals(UiPalette.GOLD, canvas.color("$1,250.00"));
        assertEquals(UiPalette.GREEN, canvas.color("+1,250 XP"));
        assertEquals(UiPalette.GREEN, canvas.color("Done!"));
        assertEquals(UiPalette.GREEN, canvas.color("Login XP is in"));
        assertEquals(UiPalette.GOLD, canvas.color("Bonus of the day"));
        assertTrue(canvas.texts.stream().noneMatch(text -> text.color() == UiPalette.RED));

        page.click("Swap: " + LONG_TITLE);
        assertEquals(List.of("Loses progress", "Confirm: $50.00"),
                page.canvas().texts.stream().filter(text -> text.color() == UiPalette.RED).map(Text::value).toList());
    }

    @Test
    void doneAndPinnedCardsStandOut() {
        HubPage page = show(day(REGULAR), 660, 350);
        List<Integer> edges = page.canvas().fills.stream().filter(fill -> fill.area().width() == 1 && fill.area().height() > 100).map(ViewCanvas.Fill::color).distinct().toList();

        assertTrue(edges.containsAll(List.of(UiPalette.GREEN, UiPalette.CYAN)), edges::toString);
        assertEquals(1, page.canvas().icons(Icon.CHECK).size());
        assertEquals(2, page.canvas().icons(Icon.PIN).size());
        assertEquals(2, page.canvas().icons(Icon.DICE).size());
    }

    @Test
    void trackingSendsThePlainId() {
        HubPage page = show(day(CRAFT + "," + CATCH), 660, 350);
        assertTrue(page.canvas().shows("Show"));
        assertTrue(page.canvas().shows("On screen"));

        page.click("On screen: Craft 8 chests");
        page.click("On screen: Catch 10 fish");

        assertEquals(List.of("today_track:2026-12-23:0:1", "today_track:2026-12-23:2:0"), page.actions());
    }

    @Test
    void finishedAndClosedChallengesCanOnlyBeTakenOffTheScreen() {
        assertEquals(List.of("Open daily coins"), labels(show(day(MINE), 660, 350)));
        assertEquals(List.of("Open daily coins", "On screen: Mine 64 stone in the Overworld"),
                labels(show(day(MINE.replace("\"tracked\":false", "\"tracked\":true")), 660, 350)));
        assertEquals(List.of("Open daily coins", "On screen: Smelt 128 iron"), labels(show(day(BONUS_A + "," + BONUS_B + "," + BONUS_DONE), 660, 350)));
    }

    @Test
    void oneFinishedBonusClosesTheOthers() {
        ViewCanvas open = show(day(OPEN_BONUS), 660, 350).canvas();
        assertTrue(open.shows("Finish one of these for the bonus, the others then close"));
        assertFalse(open.shows("Another bonus was done"));

        ViewCanvas done = show(day(BONUS_A + "," + BONUS_DONE), 660, 350).canvas();
        assertTrue(done.shows("Bonus done, the others are closed"));
        assertTrue(done.shows("Another bonus was done"));
        assertTrue(done.shows("Done!"));

        ViewCanvas paid = show(day(BONUS_A + "," + BONUS_DONE).replace("\"bonusPaid\":false", "\"bonusPaid\":true"), 660, 350).canvas();
        assertTrue(paid.shows("Bonus paid, the others are closed"));
        assertTrue(paid.shows("Done! Bonus is in"));
    }

    @Test
    void aFinishedBonusLeavesRegularChallengesOpen() {
        assertEquals(List.of("Open daily coins", "On screen: Craft 8 chests", "Swap: Craft 8 chests"),
                labels(show(day(CRAFT + "," + BONUS_A + "," + BONUS_DONE), 660, 350)));
    }

    @Test
    void noOfferMeansNoSwap() {
        String used = CRAFT.replace(",\"rerollPrice\":5000,\"rerollLabel\":\"$50.00\"", "");

        assertEquals(List.of("Open daily coins", "On screen: Craft 8 chests"), labels(show(day(used), 660, 350)));
    }

    @ParameterizedTest
    @CsvSource({"Craft 8 chests, $50.00, 2026-12-23:0:1 5000", "Catch 10 fish, free, 2026-12-23:2:0 0"})
    void aSwapSendsTheShownPriceAfterASecondPress(String title, String price, String arg) {
        HubPage page = show(day(CRAFT + "," + CATCH), 660, 350);
        assertTrue(page.canvas().shows("Swap: " + price));
        page.click("Swap: " + title);
        assertEquals(List.of(), page.actions());
        assertTrue(page.canvas().shows("Loses progress"));
        assertTrue(page.canvas().shows("Confirm: " + price));

        at(10_000 + TodayView.MIN_CONFIRM_MILLIS);
        page.click("Swap: " + title);
        assertEquals(List.of("today_reroll:" + arg), page.actions());
        assertTrue(page.canvas().shows("Swap: " + price));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172", "320, 150", "319, 150", "204, 90"})
    void theVerbAndTheExactPriceAreOnTheButtonBeforeBothPresses(int width, int height) {
        for (String price : List.of("50 coins", "1,000 coins")) {
            for (String bonus : List.of(BONUS_A, BONUS_A + "," + BONUS_B + "," + BONUS_B.replace(":4:0", ":4:1").replace("iron", "gold"))) {
                String challenges = (NAMED + "," + bonus).replaceAll("\"rerollPrice\":\\d+(,\"rerollLabel\":\"[^\"]*\")?",
                        "\"rerollPrice\":100000,\"rerollLabel\":\"" + price + "\"");
                List<Target> swaps = show(day(challenges), width, height).targets().stream().filter(target -> target.label().startsWith("Swap")).toList();
                assertEquals(challenges.split("rerollPrice").length - 1, swaps.size());
                for (Target swap : swaps) {
                    String name = swap.label() + " for " + price + " at " + width;
                    at(10_000);
                    HubPage page = show(day(challenges), width, height);
                    assertEquals(List.of("Swap: " + price), on(page, swap.area()), name);
                    assertTidy(page, name);

                    page.click(swap.label());
                    assertEquals(List.of("Confirm: " + price), on(page, swap.area()), name);
                    assertEquals(Optional.of(swap.area()), page.target(swap.label()).map(Target::area), name);
                    assertTrue(page.canvas().shows("Loses progress"), name);
                    assertEquals(List.of(), page.actions(), name);
                    assertTidy(page, name);

                    at(10_000 + TodayView.MIN_CONFIRM_MILLIS);
                    page.click(swap.label());
                    assertEquals(1, page.actions().size(), name);
                    assertTrue(page.actions().getFirst().matches("today_reroll:2026-12-2\\d:\\d:\\d 100000"), name);
                }
            }
        }
    }

    @Test
    void thePinStaysBesideALongPrice() {
        String paid = CATCH.replace("\"rerollPrice\":0", "\"rerollPrice\":100000,\"rerollLabel\":\"1,000 coins\"");
        for (int width : new int[] {660, 551, 524, 319, 204}) {
            HubPage page = show(day(paid + "," + CRAFT + "," + MINE), width, 238);
            Rect pin = target(page, "On screen: Catch").area();
            assertTrue(pin.width() >= BUTTON, () -> pin + " at " + width);
            page.click("On screen: Catch 10 fish");
            assertEquals(List.of("today_track:2026-12-23:2:0"), page.actions());
        }
    }

    @Test
    void aDoubleClickDoesNotConfirm() {
        HubPage page = show(day(CRAFT), 660, 350);
        page.click("Swap: Craft 8 chests");
        at(10_000 + TodayView.MIN_CONFIRM_MILLIS - 1);
        page.click("Swap: Craft 8 chests");

        assertEquals(List.of(), page.actions());
    }

    @Test
    void confirmationExpiresAndNeverCoversAnotherOffer() {
        HubPage page = show(day(CRAFT), 660, 350);
        page.click("Swap: Craft 8 chests");
        at(10_000 + TodayView.MIN_CONFIRM_MILLIS);
        page.show(root(day(CRAFT.replace("5000", "7500").replace("$50.00", "$75.00"))));
        assertFalse(page.canvas().shows("Loses progress"));
        page.click("Swap: Craft 8 chests");
        assertEquals(List.of(), page.actions());

        at(10_000 + TodayView.MIN_CONFIRM_MILLIS + TodayView.MAX_CONFIRM_MILLIS + 1);
        page.draw();
        assertFalse(page.canvas().shows("Loses progress"));
        page.click("Swap: Craft 8 chests");
        assertEquals(List.of(), page.actions());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "364, 172", "204, 90"})
    void theConfirmButtonStaysUnderThePointer(int width, int height) {
        HubPage page = show(day(LONG_DAY), width, height);
        Rect content = page.content();
        page.click("Swap: " + LONG_TITLE);
        List<Rect> before = page.targets().stream().map(Target::area).toList();
        assertTrue(page.canvas().shows("Loses progress"));

        at(10_000 + TodayView.MAX_CONFIRM_MILLIS + 1);
        page.draw();
        assertFalse(page.canvas().shows("Loses progress"));
        assertEquals(before, page.targets().stream().map(Target::area).toList());
        assertEquals(content, page.content());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",\"rerollLabel\":\"\"", ",\"rerollLabel\":\"1,000,000,000,000,000,000 server coins\""})
    void anUnreadablePriceOpensTheServerMenuInstead(String label) {
        for (int width : new int[] {204, 364, 660}) {
            HubPage page = show(day(CRAFT.replace(",\"rerollLabel\":\"$50.00\"", label)), width, 238 > width ? 90 : 172);

            assertFalse(page.canvas().joined().contains("5000"));
            page.click("Swap in Dailies: Craft 8 chests");
            assertEquals(List.of("menu:dailies"), page.actions());
        }
    }

    @Test
    void theKeyboardSwapsWithTwoPressesAndTheNarratorSaysSo() {
        HubPage page = show(day(CRAFT), 660, 350);
        walk(page, "Swap: Craft 8 chests");
        assertEquals("Swap: Craft 8 chests. Another challenge, for $50.00. 1 of 8, +30 XP", SPOKEN.getLast());

        press(page, InputConstants.KEY_RETURN);
        assertEquals("Loses progress. Press again to swap for $50.00", SPOKEN.getLast());
        assertEquals(List.of(), page.actions());
        at(10_000 + TodayView.MIN_CONFIRM_MILLIS);
        press(page, InputConstants.KEY_RETURN);
        assertEquals(List.of("today_reroll:2026-12-23:0:1 5000"), page.actions());
    }

    @Test
    void theKeyboardKeepsItsChoiceWhenAChallengeGoesOnScreen() {
        HubPage page = show(day(CRAFT), 660, 350);
        walk(page, "On screen: Craft 8 chests");
        press(page, InputConstants.KEY_RETURN);
        page.show(root(day(CRAFT.replace("\"tracked\":false", "\"tracked\":true"))));
        press(page, InputConstants.KEY_RETURN);

        assertEquals(List.of("today_track:2026-12-23:0:1", "today_track:2026-12-23:0:1"), page.actions());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "364, 172", "204, 90"})
    void theKeyboardReachesEverythingAndTheNarratorReadsIt(int width, int height) {
        HubPage page = show(day(NAMED + "," + BONUS_A) + RESET, width, height);

        for (Target target : page.targets()) {
            walk(page, target.label());
            assertEquals(target.area(), target.area().intersect(page.visible()), target.label());
        }
        assertTrue(SPOKEN.containsAll(List.of("4 days in a row. Login XP is in", "XP today. 150 of 600. At level 15: Title, $50.00",
                "Craft 4 Enchanting Tables. Done, 4 of 4, +90 XP, 150 coins, Hard", "New challenges in 4 hours 20 minutes")
                .stream().filter(text -> width > 204 || !text.startsWith("New")).toList()), SPOKEN::toString);
        assertEquals(List.of(), page.actions());
    }

    @ParameterizedTest
    @ValueSource(ints = {479, 364, 319, 204})
    void theDownArrowPassesEveryChallengeOfOneColumn(int width) {
        for (String challenges : List.of(NAMED + "," + BONUS_A, NAMED + "," + BONUS_A + "," + BONUS_B, MINE + "," + CRAFT, CRAFT, CRAFT + "," + MINE + "," + BONUS_A,
                CRAFT.replace("$50.00", "1,000 coins") + "," + NAMED + "," + BONUS_B)) {
            HubPage page = show(day(challenges) + RESET, width, 150);
            SPOKEN.clear();
            for (int step = 0; step < 30; step++) {
                press(page, InputConstants.KEY_DOWN);
            }
            for (Target button : buttons(page)) {
                String title = button.label().replaceFirst("^(On screen|Swap): ", "");
                assertTrue(title.equals("Open daily coins") || SPOKEN.stream().anyMatch(text -> text.contains(": " + title + ".")),
                        () -> title + " is skipped at " + width + " in " + SPOKEN);
            }
        }
    }

    @Test
    void aSingleBonusIsNamedAtEveryWidth() {
        for (int width : new int[] {660, 551, 364, 319, 204}) {
            assertTrue(show(day(CRAFT + "," + BONUS_A), width, 200).canvas().shows("Bonus of the day"), () -> "at " + width);
        }
    }

    @Test
    void aFinishedChallengeHasNothingToPress() {
        HubPage page = show(day(MINE), 660, 350);
        String card = "Mine 64 stone in the Overworld. Done, 64 of 64, +35 XP";
        walk(page, card);
        press(page, InputConstants.KEY_RETURN);
        page.click(card);

        assertEquals(List.of(), page.actions());
        assertTrue(page.canvas().tips.isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"Mine 2560 Deepslate or Tuff, 2560, 'Mine 2,560 Deepslate or Tuff'", "Earn 1000000 XP, 1000000, 'Earn 1,000,000 XP'",
            "'Mine 2,560 Deepslate', 2560, 'Mine 2,560 Deepslate'", "Collect 128 Wheat, 128, Collect 128 Wheat", "Mine 25600 Stone, 2560, Mine 25600 Stone",
            "Smelt 1024 Iron Ingots, 2048, Smelt 1024 Iron Ingots", "Complete quest: 2560 Stars, 2560, Complete quest: 2560 Stars",
            "Craft 5 Stacks of 2560 Things, 2560, Craft 5 Stacks of 2560 Things", "Visit 2560, 2560, Visit 2560"})
    void onlyTheGoalOfAPlainTitleIsGrouped(String title, int target, String shown) {
        Quest quest = TodayView.quest(JsonParser.parseString("{\"title\":\"" + title + "\",\"progress\":0,\"target\":" + target + "}").getAsJsonObject(), false);

        assertEquals(shown, quest.shown());
        assertEquals(title, quest.title());
        assertEquals(title, quest.name());
        assertEquals(title, TodayView.quest(JsonParser.parseString("{\"title\":\"" + title + "\"}").getAsJsonObject(), false).shown());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271"})
    void aTitleOnTwoLinesLeavesNoWordAlone(int width, int height) {
        HubPage page = show(day(NAMED + "," + BONUS_A + "," + BONUS_B), width, height);

        for (String line : List.of("Craft 4", "Enchanting Tables", "Mine 2,560", "Deepslate or Tuff")) {
            assertTrue(page.canvas().shows(line), () -> line + " is not a line of " + page.canvas().texts);
        }
        assertFalse(page.canvas().joined().contains("2560"));
        assertTidy(page, "two lines at " + width);
    }

    @Test
    void aGroupedTitleKeepsTheWordsAndActionsOfTheServer() {
        HubPage page = show(day(SENT), 660, 350);
        assertEquals(64, stack(page, "minecraft:stone").area().width());
        assertEquals(List.of("Open daily coins", "On screen: Collect 128 Wheat", "Swap: Collect 128 Wheat", "On screen: Mine 2560 Deepslate or Tuff",
                "Swap: Mine 2560 Deepslate or Tuff", "On screen: Defeat 25 Creepers", "Swap: Defeat 25 Creepers"), labels(page));

        page.click("On screen: Mine 2560 Deepslate or Tuff");
        page.click("Swap: Mine 2560 Deepslate or Tuff");
        at(10_000 + TodayView.MIN_CONFIRM_MILLIS);
        page.click("Swap: Mine 2560 Deepslate or Tuff");
        assertEquals(List.of("today_track:2026-12-27:2:0", "today_reroll:2026-12-27:2:0 0"), page.actions());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238"})
    void cardsBesideEachOtherLineUp(int width, int height) {
        HubPage page = show(day(NAMED + "," + BONUS_A + "," + BONUS_B), width, height);
        List<Stack> pictures = Stream.of("minecraft:wheat", "minecraft:enchanting_table", "minecraft:deepslate").map(item -> stack(page, item)).toList();
        List<Text> progress = Stream.of("100 of 128", "4 of 4", "640 of 2,560").map(page.canvas()::text).toList();
        List<Text> titles = Stream.of("Collect 128", "Craft 4", "Mine 2,560")
                .map(start -> page.canvas().texts.stream().filter(text -> text.value().startsWith(start)).findFirst().orElseThrow()).toList();

        assertEquals(1, pictures.stream().map(stack -> stack.area().width()).distinct().count());
        assertEquals(1, pictures.stream().map(stack -> stack.area().y()).distinct().count());
        assertEquals(1, progress.stream().map(text -> text.area().y()).distinct().count());
        assertEquals(1, titles.stream().map(Text::scale).distinct().count());
        assertEquals(1, Stream.of("Collect 128 Wheat", "Mine 2560 Deepslate or Tuff")
                .map(title -> page.target("Swap: " + title).orElseThrow().area().y()).distinct().count());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void fourDigitRewardsKeepTheirUnitsBelowTheProgress(boolean modern) throws ReflectiveOperationException {
        Rect view = HubLayout.of(960, 540).viewport();
        HubPage page = open(view.width(), view.height(), modern).show(root(day(PAID), READY));

        List<Rect> progress = Stream.of("100 of 128", "4 of 4", "640 of 2,560").map(text -> page.canvas().text(text).area()).toList();
        List<Rect> coins = Stream.of("1,250 coins", "2,500 coins", "9,750 coins").map(text -> page.canvas().text(text).area()).toList();
        List<Rect> xp = Stream.of("+1,050 XP", "+1,090 XP", "+1,160 XP").map(text -> page.canvas().text(text).area()).toList();
        assertEquals(1, progress.stream().map(Rect::y).distinct().count());
        assertEquals(1, Stream.concat(coins.stream(), xp.stream()).map(Rect::y).distinct().count());
        assertTrue(coins.getFirst().y() >= progress.getFirst().bottom());
        assertTrue(page.content().height() <= view.height());
        assertEquals(64, stack(page, "minecraft:wheat").area().width());
        assertTidy(page, "modern " + modern);
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "480, 200", "479, 200", "364, 172", "325, 150", "320, 160", "319, 160", "304, 194", "244, 150", "204, 90"})
    void equalCardsWordTheirCoinsAlikeAndASwapMovesNoReward(int width, int height) throws ReflectiveOperationException {
        String mixed = NAMED.replace("\"75 coins\"", "\"5 coins\"").replace("\"300 coins\"", "\"9,750 coins\"");
        for (boolean modern : new boolean[] {false, true}) {
            for (String challenges : List.of(mixed, mixed + "," + BONUS_A + "," + BONUS_B, PAID)) {
                at(10_000);
                HubPage page = open(width, height, modern).show(root(day(challenges), READY));
                String name = width + " modern " + modern + " with " + challenges;
                List<Text> rewards = rewards(page);
                if (!challenges.equals(PAID)) {
                    assertEquals(page.canvas().shows("5 coins"), page.canvas().shows("9,750 coins"), name);
                    assertEquals(page.canvas().shows("5"), page.canvas().shows("9,750"), name);
                }
                assertTidy(page, name);

                page.click("Swap: Mine 2560 Deepslate or Tuff");
                assertTrue(page.canvas().shows("Loses progress"), name);
                assertEquals(rewards, rewards(page), name);
                assertTidy(page, name);
            }
        }
    }

    @Test
    void progressAndRewardsShareALineWhereThatSavesScrolling() {
        String day = day(REGULAR + "," + OPEN_BONUS);
        HubPage low = show(day, 524, 238);
        assertEquals(low.canvas().text("3 of 10").area().y(), low.canvas().text("+40 XP").area().y());
        assertTrue(low.content().height() <= 238);

        HubPage high = show(day, 660, 350);
        assertTrue(high.canvas().text("+40 XP").area().y() >= high.canvas().text("3 of 10").area().bottom());
    }

    @Test
    void everyButtonExplainsItself() {
        HubPage page = show(day(NAMED), 660, 350);
        page.point(target(page, "On screen: ").area());
        assertEquals(List.of("Keeps its progress on your screen", "100 of 128, +50 XP, 75 coins, Medium"), page.canvas().tips.getFirst().lines());

        page.click("Swap: Collect 128 Wheat");
        assertEquals(List.of("Loses progress", "Press again to swap free"), page.canvas().tips.getFirst().lines());
        assertTrue(buttons(page).stream().noneMatch(target -> target.label().isEmpty() || target.tip().isEmpty()));
    }

    @Test
    void coinsOpenTheirOwnMenuAndPromiseNothing() {
        HubPage page = show(day(REGULAR), 660, 350);
        assertTrue(page.canvas().shows("Open"));
        assertTrue(page.canvas().shows("One reward every day"));
        assertFalse(page.canvas().shows("Collect"));
        assertFalse(page.canvas().joined().contains("ready"));
        page.click("Open daily coins");
        assertEquals(List.of("today_claim:"), page.actions());

        HubPage older = show("\"level\":12", 660, 350);
        older.click("Open daily coins");
        assertEquals(List.of("menu:daily_reward"), older.actions());
    }

    @Test
    void readyCoinsShowTheirAmountAndOwnStreak() {
        HubPage page = show(day(REGULAR), READY, 660, 350);

        for (String text : List.of("Daily coins", "Day 13 is ready", "Coin streak: 12", "Collect 570 coins", "4 days", "Login XP is in")) {
            assertTrue(page.canvas().shows(text), () -> text + " is missing from " + page.canvas().joined());
        }
        assertTrue(show(day(REGULAR), READY, 524, 238).canvas().shows("Collect 570 coins"), "The big chest gives way to the unit");
        assertFalse(page.canvas().shows("One reward every day"));
        assertEquals("", joined(page, UiPalette.ORANGE));
        assertEquals(List.of(), page.actions());
    }

    @Test
    void collectOnlyOpensTheDailyMenuAndSaysSo() {
        HubPage page = show(day(CRAFT), READY, 660, 350);
        page.click("Open daily coins");

        assertEquals(List.of("today_claim:"), page.actions());
        assertEquals(List.of("Day 13 is ready, 570 coins", "Coin streak: 12", "Opens the daily menu to collect"), page.canvas().tips.getFirst().lines());

        HubPage alone = page(660, 350).show("{\"economy\":{\"daily\":" + READY + "}}");
        alone.click("Open daily coins");
        assertEquals(List.of("today_claim:"), alone.actions());
    }

    @Test
    void collectedCoinsPromiseNoAmount() {
        for (String daily : List.of(COLLECTED, COLLECTED.replace("\"usesGrace\":false", "\"usesGrace\":false,\"payoutMayBeBlocked\":true"))) {
            HubPage page = show(day(CRAFT), daily, 660, 350);
            page.point(page.target("Open daily coins").orElseThrow().area());

            assertEquals(UiPalette.GREEN, page.canvas().color("Day 13 is done"));
            assertEquals(1, page.canvas().icons(Icon.CHECK).size());
            assertTrue(page.canvas().shows("Coin streak: 13"));
            assertTrue(page.canvas().shows("Open"));
            assertFalse(page.canvas().joined().contains("Collect") || page.canvas().joined().contains("570"), () -> page.canvas().joined());
            assertEquals(List.of("Day 13 is done", "Coin streak: 13", "Opens the daily menu"), page.canvas().tips.getFirst().lines());
            assertEquals("", joined(page, UiPalette.ORANGE));
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "480, 200", "364, 172", "304, 194", "244, 150", "204, 90"})
    void theBalanceLimitIsReadInFullOnlyWhenTheServerSaysSo(int width, int height) throws ReflectiveOperationException {
        for (boolean modern : new boolean[] {false, true}) {
            HubPage page = open(width, height, modern).show(root(day(REGULAR), BLOCKED));
            assertEquals("Coins may not fit", joined(page, UiPalette.ORANGE));
            assertTrue(page.target("Open daily coins").orElseThrow().tip().contains("Your balance limit may stop the coins, the day still counts"));

            for (String silent : List.of(READY, READY.replace(",\"payoutMayBeBlocked\":false", ""), BLOCKED.replace("Blocked\":true", "Blocked\":\"true\""))) {
                HubPage other = open(width, height, modern).show(root(day(REGULAR), silent));
                assertEquals("", joined(other, UiPalette.ORANGE), silent);
                assertTrue(other.target("Open daily coins").orElseThrow().tip().stream().noneMatch(line -> line.contains("limit")), silent);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}", "[]", "7", "\"ready\"", "{\"claimed\":false}"})
    void coinsStayNeutralWithoutTheDailyData(String daily) {
        assertNeutral(daily);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"\"claimed\":false|\"claimed\":\"false\"", "\"claimed\":false|\"claimed\":null", "\"day\":13|\"day\":0", "\"day\":13|\"day\":1.5",
            "\"day\":13|\"day\":\"13\"", "\"currentStreak\":12|\"currentStreak\":-1", "\"currentStreak\":12|\"streak\":12", "\"reward\":\"570 coins\"|\"reward\":570",
            "\"reward\":\"570 coins\"|\"reward\":\" \""})
    void coinsStayNeutralWhenAnythingNeededIsUnreadable(String sent, String wrong) {
        assertTrue(READY.contains(sent), sent);
        assertNeutral(READY.replace(sent, wrong));
    }

    @Test
    void theDailyDataDoesNotReplaceThePermission() {
        HubPage page = show(day(REGULAR), READY, 660, 350).offer(Actions.Menu.TODAY);

        assertTrue(page.canvas().shows("Not on this server"));
        assertFalse(page.canvas().joined().contains("Collect"));
        assertTrue(page.target("Open daily coins").isEmpty());
        assertTidy(page, "no permission");
    }

    @Test
    void aStreakThatStartsAgainIsShownAsZero() {
        HubPage page = show(day(REGULAR), READY.replace("\"currentStreak\":12,\"day\":13", "\"currentStreak\":0,\"day\":1"), 660, 350);

        assertTrue(page.canvas().shows("Day 1 is ready"));
        assertTrue(page.canvas().shows("Coin streak: 0"));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "524, 238", "480, 200", "479, 200", "364, 172", "325, 150", "320, 160", "319, 160", "304, 194", "299, 160", "244, 150", "204, 90"})
    void dailyCoinsFitAtEverySizeInBothFonts(int width, int height) throws ReflectiveOperationException {
        for (boolean modern : new boolean[] {false, true}) {
            for (String daily : List.of(READY, BLOCKED, COLLECTED, RICH)) {
                for (String day : List.of(day(REGULAR + "," + OPEN_BONUS), day(REGULAR).replace("\"claimed\":true,\"streak\":4,", ""), day(""))) {
                    assertCoins(open(width, height, modern).show(root(day, daily)), daily, width + " modern " + modern + " with " + daily);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"960, 540", "667, 393", "480, 270", "427, 240", "320, 240"})
    void dailyCoinsFitInEveryWindow(int width, int height) {
        for (String daily : List.of(READY, BLOCKED, COLLECTED, RICH)) {
            assertCoins(HubPage.window(Tab.TODAY, width, height).show(root(day(REGULAR + "," + BONUS_A), daily)), daily, width + " with " + daily);
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "551, 271", "544, 238", "524, 238"})
    void dailyCoinsLeaveANormalDayWithoutScrolling(int width, int height) {
        for (String daily : List.of(READY, COLLECTED)) {
            HubPage page = show(day(REGULAR + "," + OPEN_BONUS), daily, width, height);

            assertTrue(page.content().height() <= height, () -> page.content() + " with " + daily);
        }
    }

    @ParameterizedTest
    @CsvSource({"524, 238, '2,500 coins'", "364, 172, '2,500 coins'", "325, 150, '2,500'", "304, 194, '2,500 coins'"})
    void theFirstChallengeIsStillReadAtOnceBelowDailyCoins(int width, int height, String coins) {
        HubPage page = show(day(HARD + "," + MEDIUM), READY, width, height);

        for (String text : List.of("Mine 2,500 Deepslate", "Hard", "0 of 2,500", "+120 XP", coins)) {
            Rect area = page.canvas().text(text).area();
            assertEquals(area, area.intersect(page.visible()), text);
        }
    }

    @Test
    void theKeyboardOpensDailyCoinsBeforeAndAfterCollecting() {
        for (int width : new int[] {660, 364, 204}) {
            SPOKEN.clear();
            HubPage page = show(day(CRAFT), READY, width, 172);
            walk(page, "Open daily coins");
            assertEquals("Open daily coins. Day 13 is ready, 570 coins. Coin streak: 12. Opens the daily menu to collect", SPOKEN.getLast());
            press(page, InputConstants.KEY_RETURN);
            page.show(root(day(CRAFT), COLLECTED));
            press(page, InputConstants.KEY_RETURN);

            assertEquals(List.of("today_claim:", "today_claim:"), page.actions(), "at " + width);
        }
    }

    @Test
    void coinsAreOffWithoutTheCommand() {
        HubPage page = show(day(REGULAR), 660, 350).offer(Actions.Menu.TODAY, Actions.Menu.DAILIES);

        assertTrue(page.canvas().shows("Not on this server"));
        assertTrue(page.target("Open daily coins").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"true, Login XP is in", "false, Login XP is not in yet"})
    void loginStatusFollowsTheServer(String claimed, String text) {
        for (int width : new int[] {204, 660}) {
            assertTrue(show(day(REGULAR).replace("\"claimed\":true", "\"claimed\":" + claimed), width, 90).canvas().shows(text));
        }
    }

    @ParameterizedTest
    @CsvSource({"0, No streak yet", "1, 1 day", "4, 4 days", "1234, '1,234 days'"})
    void theStreakIsCounted(int days, String text) {
        assertTrue(show(day(REGULAR).replace("\"streak\":4", "\"streak\":" + days), 660, 350).canvas().shows(text));
    }

    @Test
    void onlyAnUnknownStreakGivesTheRoomOfItsPictureToTheText() {
        Rect burning = show(day(CRAFT), 660, 350).canvas().text("Login XP is in").area();
        Rect broken = show(day(CRAFT).replace("\"streak\":4", "\"streak\":0"), 660, 350).canvas().text("Login XP is in").area();
        HubPage unknown = show(day(CRAFT).replace(",\"streak\":4", ""), 660, 350);

        assertEquals(burning.x(), broken.x());
        assertTrue(unknown.canvas().shows("Daily login"));
        assertEquals(48 + 8, burning.x() - unknown.canvas().text("Login XP is in").area().x());
    }

    @Test
    void theDailyCoinsHaveAChestInWholePixels() {
        for (int width : new int[] {204, 364, 660}) {
            Rect chest = stack(show(day(CRAFT), READY, width, 350), "minecraft:chest").area();

            assertEquals(width == 660 ? 48 : 32, chest.width(), "at " + width);
            assertEquals(chest.width(), chest.height(), "at " + width);
        }
    }

    @Test
    void aStreakThatWasNotSentIsLeftOut() {
        HubPage page = show(day(REGULAR).replace("\"claimed\":true,\"streak\":4,", ""), 660, 350);
        String text = page.canvas().joined();

        assertFalse(text.contains("streak") || text.contains("Login XP") || text.contains("in a row"), text);
        assertTidy(page, "no streak");
    }

    @Test
    void aZeroCapIsNotShownAsALimit() {
        ViewCanvas canvas = show(day(REGULAR).replace("\"dailyCap\":600", "\"dailyCap\":0"), 660, 350).canvas();

        assertTrue(canvas.shows("150 XP"));
        assertFalse(canvas.joined().contains("of 0"));
    }

    @Test
    void fullXpIsGreen() {
        assertEquals(UiPalette.TEXT, show(day(REGULAR), 660, 350).canvas().color("150 of 600 XP"));
        assertEquals(UiPalette.GREEN, show(day(REGULAR).replace("\"dailyXp\":150", "\"dailyXp\":600"), 660, 350).canvas().color("600 of 600 XP"));
    }

    @Test
    void newChallengesAreOnlyAnnouncedWhenTheServerKnows() {
        assertFalse(show(day(REGULAR), 660, 350).canvas().joined().contains("New challenges"));
        assertTrue(show(day(REGULAR) + RESET, 660, 350).canvas().shows("New challenges in 4 hours 20 minutes"));
        assertTrue(show(day(REGULAR) + ",\"resetIn\":0", 660, 350).canvas().shows("New challenges soon"));
        assertTrue(show(day("") + RESET, 660, 350).canvas().shows("New challenges in 4 hours 20 minutes"));
        for (String wrong : List.of("-1", "\"soon\"", "null", "1.5")) {
            assertFalse(show(day(REGULAR) + ",\"resetIn\":" + wrong, 660, 350).canvas().joined().contains("New challenges"), wrong);
        }
        assertTrue(show(day(REGULAR) + ",\"resetIn\":86340", 204, 90).canvas().shows("New challenges in 23h 59m"));
    }

    @ParameterizedTest
    @CsvSource({"1, 1 minute", "60, 1 minute", "61, 2 minutes", "3600, 1 hour", "3601, 1 hour 1 minute", "86400, 24 hours"})
    void theTimeLeftIsRoundedUpToMinutes(long seconds, String text) {
        assertEquals("New challenges in " + text, TodayView.reset(OptionalLong.of(seconds)).getFirst());
    }

    @Test
    void anOlderServerFallsBackToItsMenus() {
        HubPage page = show("\"level\":12,\"xp\":120,\"needed\":480", 364, 172);
        for (String text : List.of("Level 12", "120/480 XP", "Open them in the server menu")) {
            assertTrue(page.canvas().shows(text), text);
        }

        page.click("Today's overview");
        page.click("Daily Challenges");
        assertEquals(List.of("menu:today", "menu:dailies"), page.actions());
    }

    @Test
    void aServerWithoutLevelingSaysSo() {
        HubPage page = page(660, 350).show("{}").offer(Actions.Menu.DAILY_REWARD);

        assertEquals(1, page.canvas().texts.stream().filter(text -> text.value().equals("Not available on this server") && text.area().y() > 64).count());
        assertEquals(List.of("Open daily coins"), labels(page));
    }

    @Test
    void anEmptyDayStillLinksToTheMenus() {
        HubPage page = show(day(""), 660, 350);

        assertTrue(page.canvas().shows("No challenges for today yet"));
        assertEquals(List.of("Open daily coins", "Today's overview", "Daily Challenges"), labels(page));
        assertEquals(350, page.content().height());
    }

    @Test
    void aPauseIsReadInFullRightAboveTheChallenges() {
        for (int width : new int[] {660, 551, 364, 319, 204}) {
            for (String text : List.of("Progress paused: Creative mode", "Progress paused: a mode of the server with a name that is much longer than one line")) {
                HubPage page = show(day(REGULAR + "," + BONUS_A) + paused(text), width, 238);
                Rect hint = page.target(text).orElseThrow().area();

                assertEquals(text, joined(page, UiPalette.RED), "at " + width);
                assertTrue(hint.y() >= stack(page, "minecraft:experience_bottle").area().bottom(), "at " + width);
                assertTrue(buttons(page).stream().filter(button -> !button.label().equals("Open daily coins")).allMatch(button -> button.area().y() > hint.bottom()));
                assertTidy(page, "paused at " + width);
            }
        }
        HubPage empty = show(day("") + paused("Progress paused: Spectator mode"), 364, 172);
        assertTrue(empty.canvas().shows("Progress paused: Spectator mode"));
        assertTidy(empty, "paused without challenges");
    }

    @Test
    void aPinThatCannotShowSaysWhy() {
        String warning = "Your pin won't show, the Challenge bar is off in Notifications";
        for (int width : new int[] {660, 551, 364, 319, 204}) {
            HubPage page = show(day(CRAFT + "," + CATCH), width, 238);
            assertTrue(page.canvas().shows("On screen"));

            bar(false);
            page.draw();
            assertEquals(warning, joined(page, UiPalette.ORANGE), "at " + width);
            assertTrue(page.target(warning).isPresent());
            assertTrue(page.canvas().shows("Pinned"));
            assertFalse(page.canvas().shows("On screen"));
            assertEquals("Pinned, but the Challenge bar is off", page.target("On screen: Catch 10 fish").orElseThrow().tip().getFirst());
            assertEquals("Pins it, but the Challenge bar is off", page.target("On screen: Craft 8 chests").orElseThrow().tip().getFirst());
            assertTidy(page, "bar off at " + width);

            bar(true);
            page.draw();
            assertTrue(page.target(warning).isEmpty());
            assertTrue(page.canvas().shows("On screen"));
        }
    }

    @Test
    void withoutAPinOrAKnownBarThereIsNoWarning() {
        bar(false);
        assertFalse(show(day(CRAFT), 660, 350).canvas().joined().contains("won't show"));
        ClientUi.noticeSync().update(NoticeState.NONE);
        assertFalse(show(day(CATCH), 660, 350).canvas().joined().contains("won't show"));
        ClientUi.onLoggingOut(null);
        assertFalse(show(day(CATCH), 660, 350).canvas().joined().contains("won't show"));
    }

    @Test
    void bothHintsAreReachedWithTheKeyboard() {
        bar(false);
        for (int width : new int[] {660, 364, 204}) {
            HubPage page = show(day(CATCH) + paused("Progress paused: Creative mode"), width, 172);
            SPOKEN.clear();
            walk(page, "Progress paused: Creative mode");
            walk(page, "Your pin won't show, the Challenge bar is off in Notifications");
            press(page, InputConstants.KEY_RETURN);
            assertEquals(List.of(), page.actions());
        }
    }

    @ParameterizedTest
    @CsvSource({"2, 1, '2 swaps left today, 1 free'", "2, 2, '2 swaps left today, 2 free'", "1, 0, '1 swap left today, none free'", "3, , 3 swaps left today",
            "1, 2, 1 swap left today", "0, 0, No swaps left today", "0, , No swaps left today", ", 1, 1 free swap left today", ", 0, No free swaps left today"})
    void theSwapSaysHowManyAreLeft(String left, String free, String text) {
        HubPage page = show(day(CRAFT) + swaps(left, free), 660, 350);

        assertEquals(List.of("Another challenge, for $50.00", "1 of 8, +30 XP", text), page.target("Swap: Craft 8 chests").orElseThrow().tip());
    }

    @Test
    void theServerMenuButtonAlsoSaysHowManySwapsAreLeft() {
        HubPage page = show(day(CRAFT.replace(",\"rerollLabel\":\"$50.00\"", "")) + swaps("1", "0"), 660, 350);

        assertEquals(List.of("Opens the server menu with the price", "1 swap left today, none free"),
                page.target("Swap in Dailies: Craft 8 chests").orElseThrow().tip());
    }

    @Test
    void noSwapsLeftIsReadAtTheFootWhileAChallengeIsOpen() {
        String used = CRAFT.replace(",\"rerollPrice\":5000,\"rerollLabel\":\"$50.00\"", "");
        for (int width : new int[] {660, 551, 364, 319, 204}) {
            for (String reset : List.of("", RESET)) {
                HubPage before = show(day(used) + reset, width, 172);
                HubPage page = show(day(used) + reset + swaps("0", "0"), width, 172);

                assertTrue(page.canvas().shows("No swaps left today"), "at " + width);
                assertTrue(page.target("No swaps left today").isPresent());
                assertEquals(before.canvas().joined().contains("New challenges in"), page.canvas().joined().contains("New challenges in"));
                assertTidy(page, "no swaps at " + width);
            }
        }
        assertFalse(show(day(MINE) + swaps("0", "0"), 660, 350).canvas().joined().contains("swaps left"));
        assertFalse(show(day("") + swaps("0", "0"), 660, 350).canvas().joined().contains("swaps left"));
    }

    @Test
    void theFootSharesOneLineOnlyWhereBothTextsFit() {
        String used = day(CRAFT.replace(",\"rerollPrice\":5000,\"rerollLabel\":\"$50.00\"", "")) + RESET + swaps("0", "0");
        ViewCanvas wide = show(used, 660, 350).canvas();
        assertEquals(wide.text("New challenges in 4 hours 20 minutes").area().y(), wide.text("No swaps left today").area().y());
        assertEquals(show(used.replace(swaps("0", "0"), ""), 660, 350).content(), show(used, 660, 350).content());

        ViewCanvas narrow = show(used, 319, 350).canvas();
        assertTrue(narrow.text("New challenges in 4 hours 20 minutes").area().bottom() < narrow.text("No swaps left today").area().y());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"paused\":null", "\"paused\":\"\"", "\"paused\":\" \\n \"", "\"paused\":true", "\"paused\":7", "\"paused\":{}", "\"paused\":[\"x\"]",
            "\"swapsLeft\":-1", "\"swapsLeft\":1.5", "\"swapsLeft\":\"none\"", "\"swapsLeft\":null", "\"swapsLeft\":[0]", "\"freeSwapsLeft\":-1",
            "\"freeSwapsLeft\":false", "\"freeSwapsLeft\":{}"})
    void unreadableHintsChangeNothing(String wrong) {
        for (int width : new int[] {660, 364, 204}) {
            HubPage plain = show(day(REGULAR + "," + BONUS_A) + RESET, width, 238);
            HubPage page = show(day(REGULAR + "," + BONUS_A) + RESET + "," + wrong, width, 238);

            assertEquals(plain.targets(), page.targets(), wrong);
            assertEquals(plain.canvas().texts, page.canvas().texts, wrong);
            assertEquals(plain.content(), page.content(), wrong);
        }
    }

    @Test
    void swapsThatAreLeftDoNotMoveAnything() {
        for (int width : new int[] {660, 364, 204}) {
            HubPage plain = show(day(REGULAR + "," + BONUS_A) + RESET, width, 238);
            HubPage page = show(day(REGULAR + "," + BONUS_A) + RESET + swaps("2", "1"), width, 238);

            assertEquals(plain.canvas().texts, page.canvas().texts);
            assertEquals(plain.targets().stream().map(Target::area).toList(), page.targets().stream().map(Target::area).toList());
        }
    }

    @Test
    void aNewSnapshotIsShownAtOnce() {
        HubPage page = show(day(CRAFT), 660, 350);
        page.show(root(day(CRAFT.replace("\"progress\":1", "\"progress\":2"))));

        assertTrue(page.canvas().shows("2 of 8"));
    }

    private static void assertNeutral(String daily) {
        for (int width : new int[] {660, 364, 204}) {
            HubPage plain = show(day(REGULAR), width, 172);
            HubPage page = show(day(REGULAR), daily, width, 172);

            assertEquals(plain.targets(), page.targets(), daily);
            assertEquals(plain.canvas().texts, page.canvas().texts, daily);
            assertEquals(plain.content(), page.content(), daily);
        }
    }

    private static void assertCoins(HubPage page, String daily, String name) {
        assertTidy(page, name);
        boolean ready = !daily.equals(COLLECTED);
        Rect button = page.target("Open daily coins").orElseThrow().area();
        Rect chest = stack(page, "minecraft:chest").area();
        String label = String.join("", on(page, button));
        String beside = page.canvas().texts.stream().filter(text -> text.area().x() >= button.x() && text.area().right() <= page.content().width()
                        && text.area().y() >= chest.y() - 40 && text.area().bottom() <= button.y())
                .map(Text::value).collect(Collectors.joining(" "));

        assertTrue(ready ? label.startsWith("Collect") : label.equals("Open"), () -> label + " in " + name);
        assertTrue(beside.contains(ready ? "eady" : "Done") || beside.contains(" done"), () -> beside + " in " + name);
        assertTrue(beside.contains("treak: "), () -> beside + " in " + name);
        if (ready) {
            String amount = daily.equals(RICH) ? "$1,234,567,890.00" : "570";
            assertTrue((label + beside.replace(" ", "")).contains(amount), () -> label + " and " + beside + " in " + name);
        }
    }

    private static final Measure UNEVEN = new Measure() {
        @Override
        public int coins(int width) {
            return width < 180 ? 70 : 50;
        }

        @Override
        public int xp(int width) {
            return width < 260 ? 66 : 44;
        }

        @Override
        public int row(boolean bonus, int first, List<Rect> cells) {
            return IntStream.range(0, cells.size()).map(i -> needed(bonus, first + i, cells.get(i).width())).max().orElseThrow();
        }
    };

    private static int needed(boolean bonus, int index, int width) {
        return (bonus ? 71 : 91) + 11 * (index % 3) + (width < 200 ? 22 : 0);
    }

    private static void assertTidy(HubPage page, String name) {
        ViewCanvas canvas = page.canvas();
        canvas.assertInside(page.content());
        canvas.assertTextsApart();
        List<Rect> buttons = buttons(page).stream().map(Target::area).toList();
        assertApart(buttons, name);
        page.targets().forEach(target -> assertInside(target.area(), page.content(), name));
        for (Rect button : buttons) {
            assertTrue(button.width() <= TodayView.MAX_BUTTON, () -> button + " in " + name);
            for (Text text : canvas.texts) {
                Rect shared = text.area().intersect(button);
                assertTrue(shared.width() == 0 || shared.height() == 0 || shared.equals(text.area()), () -> text + " crosses " + button + " in " + name);
            }
        }
        for (Stack stack : canvas.stacks) {
            for (Rect other : Stream.concat(buttons.stream(), canvas.texts.stream().map(Text::area)).toList()) {
                Rect shared = stack.area().intersect(other);
                assertTrue(shared.width() == 0 || shared.height() == 0, () -> stack + " covers " + other + " in " + name);
            }
        }
        assertFalse(canvas.joined().contains("..."), () -> canvas.joined() + " in " + name);
    }

    private static void press(HubPage page, int key) {
        assertTrue(page.press(key));
        page.keyReleased(key, 0, 0);
    }

    private static HubPage page(int width, int height) {
        return HubPage.of(Tab.TODAY, width, height);
    }

    private static HubPage show(String leveling, int width, int height) {
        return page(width, height).show(root(leveling));
    }

    private static HubPage show(String leveling, String daily, int width, int height) {
        return page(width, height).show(root(leveling, daily));
    }

    /** A screen takes its font from the game when it opens and keeps it, so the game has the narrow one only that long. */
    private static HubPage open(int width, int height, boolean modern) throws ReflectiveOperationException {
        Field font = field(Minecraft.class, "font");
        font.set(Minecraft.getInstance(), modern ? MODERN : ViewCanvas.FONT);
        try {
            return page(width, height);
        } finally {
            font.set(Minecraft.getInstance(), ViewCanvas.FONT);
        }
    }

    private static String root(String leveling, String daily) {
        String root = "{\"leveling\":{" + leveling + "},\"economy\":{\"balance\":\"883 coins\",\"daily\":" + daily + "}}";
        JsonParser.parseString(root);
        return root;
    }

    private static String root(String leveling) {
        String root = "{\"leveling\":{" + leveling + "}}";
        JsonParser.parseString(root);
        return root;
    }

    private static String day(String challenges) {
        return STATUS + ",\"challenges\":[" + challenges + "],\"bonusPaid\":false,\"bonusXp\":60";
    }

    private static String paused(String text) {
        return ",\"paused\":\"" + text + "\"";
    }

    private static String swaps(@Nullable String left, @Nullable String free) {
        return (left == null ? "" : ",\"swapsLeft\":" + left) + (free == null ? "" : ",\"freeSwapsLeft\":" + free);
    }

    private static void bar(boolean on) {
        ClientUi.noticeSync().update(new NoticeState(false, Map.of(NoticeKind.CHALLENGE_BAR, on)));
    }

    /** All lines in one color as one text. */
    private static String joined(HubPage page, int color) {
        return page.canvas().texts.stream().filter(text -> text.color() == color).map(Text::value).collect(Collectors.joining(" "));
    }

    private static List<Text> rewards(HubPage page) {
        return page.canvas().texts.stream().filter(text -> text.value().matches("\\+[\\d,]+ XP|[\\d,]+( coins)?")).toList();
    }

    private static List<Target> buttons(HubPage page) {
        return page.targets().stream().filter(target -> target.area().height() == BUTTON).toList();
    }

    private static List<String> on(HubPage page, Rect button) {
        return page.canvas().texts.stream().filter(text -> text.area().equals(text.area().intersect(button))).map(Text::value).toList();
    }

    private static List<String> labels(HubPage page) {
        return buttons(page).stream().map(Target::label).toList();
    }

    /** Walks with the arrow keys to the target, like a player who sees where it is. */
    private static void walk(HubPage page, String label) {
        Target goal = page.target(label).orElseThrow();
        for (int step = 0; step < 30 && !chosen(page).equals(Optional.of(goal)); step++) {
            Rect at = chosen(page).map(Target::area).orElse(new Rect(0, 0, 0, 0));
            int dx = goal.area().x() + goal.area().width() / 2 - at.x() - at.width() / 2;
            int dy = goal.area().y() + goal.area().height() / 2 - at.y() - at.height() / 2;
            boolean down = step % 5 == 4 ? Math.abs(dy) < Math.abs(dx) : Math.abs(dy) >= Math.abs(dx);
            press(page, down ? dy > 0 ? InputConstants.KEY_DOWN : InputConstants.KEY_UP : dx > 0 ? InputConstants.KEY_RIGHT : InputConstants.KEY_LEFT);
        }
        assertEquals(Optional.of(goal), chosen(page));
    }

    /** The one that was spoken last. */
    private static Optional<Target> chosen(HubPage page) {
        return SPOKEN.isEmpty() ? Optional.empty() : page.targets().stream().filter(target -> spoken(target).equals(SPOKEN.getLast())).findFirst();
    }

    private static String spoken(Target target) {
        return String.join(". ", Stream.concat(Stream.of(target.label()), target.tip().stream()).toList());
    }

    private static Target target(HubPage page, String start) {
        return page.targets().stream().filter(target -> target.label().startsWith(start)).findFirst().orElseThrow();
    }

    private static Stack stack(HubPage page, String item) {
        return page.canvas().stacks.stream().filter(stack -> item(stack).equals(item)).findFirst()
                .orElseThrow(() -> new AssertionError(item + " is not among " + page.canvas().stacks));
    }

    private static String item(Stack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.stack().getItem()).toString();
    }

    private static void at(long millis) {
        Util.timeSource = () -> millis * 1_000_000;
    }

    private static void assertInside(Rect inner, Rect outer, String name) {
        assertEquals(inner, inner.intersect(outer), () -> inner + " leaves " + outer + " in " + name);
    }

    private static void assertApart(List<Rect> areas, String name) {
        for (int i = 0; i < areas.size(); i++) {
            for (Rect other : areas.subList(i + 1, areas.size())) {
                Rect shared = areas.get(i).intersect(other);
                assertTrue(shared.width() == 0 || shared.height() == 0, areas.get(i) + " overlaps " + other + " in " + name);
            }
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class Narrator extends GameNarrator {
        private Narrator() {
            super(null);
        }

        @Override
        public boolean isActive() {
            return false;
        }

        @Override
        public void sayNow(String message) {
            SPOKEN.add(message);
        }
    }

    private static final class Glyphs extends FontSet {
        private Glyphs() {
            super(null, Style.DEFAULT_FONT);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(5);
        }
    }

    private record Glyph(float advance) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return advance;
        }

        @Override
        public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitcher) {
            throw new UnsupportedOperationException();
        }
    }
}
