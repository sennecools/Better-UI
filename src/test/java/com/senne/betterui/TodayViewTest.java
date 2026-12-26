package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.Network.UiActionPayload;
import com.senne.betterui.TodayView.Layout;
import com.senne.betterui.TodayView.Measure;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

class TodayViewTest {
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
            {"id":"2026-12-26:4:1","title":"Mine 2,500 Deepslate","difficulty":"Hard","bonus":false,"icon":"minecraft:deepslate","progress":0,"target":2500,"xp":120,"coins":"2,500 coins","tracked":false,"rerollPrice":0}""";
    private static final String LONG_DAY = String.join(",", LONG, MEDIUM, LORE, LONG_BONUS, BONUS_A, BONUS_B);

    private static final List<UiActionPayload> SENT = new ArrayList<>();
    private static List<String> serverCommands;

    private long now;
    private final TodayView view = new TodayView(() -> now);

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        LocalPlayer player = allocate(LocalPlayer.class);
        field(LocalPlayer.class, "connection").set(player, allocate(Connection.class));
        Minecraft.getInstance().player = player;
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void reset() {
        SENT.clear();
        serverCommands = List.of("daily", "today", "dailies");
        now = 10_000;
    }

    @Test
    void compactScreensGiveTheExpectedViewports() {
        assertEquals(new Rect(0, 0, 364, 172), atOrigin(HubLayout.of(480, 270).viewport()));
        assertEquals(new Rect(0, 0, 524, 238), atOrigin(HubLayout.of(640, 360).viewport()));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "544, 238", "524, 238"})
    void aNormalDayFillsWideViewportsWithoutScrolling(int width, int height) throws Exception {
        Layout layout = Layout.of(width, height, 3, 3, sizes(44, 91, 71));

        assertEquals(height, layout.height());
        assertEquals(height, draw(day(REGULAR + "," + OPEN_BONUS), width, height).height());
        assertEquals(1, layout.regular().stream().map(Rect::y).distinct().count());
        assertEquals(1, layout.bonus().stream().map(Rect::y).distinct().count());
    }

    @ParameterizedTest
    @CsvSource({"364, 172", "364, 162", "204, 90"})
    void narrowViewportsStackAndScroll(int width, int height) throws Exception {
        Layout layout = Layout.of(width, height, 3, 3, sizes(44, 53, 53));

        assertTrue(layout.height() > height);
        assertTrue(draw(day(REGULAR + "," + OPEN_BONUS), width, height).height() > height);
        for (Rect card : layout.regular()) {
            assertEquals(width, card.width());
        }
    }

    @Test
    void everyCardGetsTheHeightItsTextNeeds() {
        for (int width : new int[] {204, 364, 524, 660}) {
            Layout layout = Layout.of(width, 172, 5, 3, UNEVEN);
            for (int i = 0; i < 5; i++) {
                assertTrue(layout.regular().get(i).height() >= UNEVEN.card(false, i, layout.regular().get(i).width()));
            }
            for (int i = 0; i < 3; i++) {
                assertTrue(layout.bonus().get(i).height() >= UNEVEN.card(true, i, layout.bonus().get(i).width()));
            }
            assertTrue(layout.xp().height() >= UNEVEN.xp(layout.xp().width()));
        }
    }

    @Test
    void everyLayoutStaysInBoundsWithoutOverlap() {
        for (int width = HubLayout.MIN_CONTENT_WIDTH; width <= 700; width += 7) {
            for (int height : new int[] {60, 162, 172, 238, 350, 600}) {
                for (int regular = 0; regular <= 9; regular++) {
                    for (int bonus = 0; bonus <= 3; bonus++) {
                        Layout layout = Layout.of(width, height, regular, bonus, UNEVEN);
                        String name = width + "x" + height + " with " + regular + "+" + bonus;
                        List<Rect> outer = Stream.concat(Stream.of(layout.streak(), layout.xp(), layout.heading(), layout.notice()),
                                        Stream.concat(layout.regular().stream(), layout.bonus().stream()))
                                .filter(rect -> rect.height() > 0).toList();
                        Rect content = new Rect(0, 0, width, layout.height());

                        assertEquals(regular, layout.regular().size(), name);
                        assertEquals(bonus, layout.bonus().size(), name);
                        assertTrue(layout.height() >= height, name);
                        assertApart(outer, name);
                        outer.forEach(rect -> assertInside(rect, content, name));
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "544, 238", "524, 238", "480, 200", "364, 172", "364, 162", "320, 160", "319, 160", "204, 90"})
    void nothingDrawnOverlapsOrLeavesItsCard(int width, int height) throws Exception {
        String closed = "," + OPEN_BONUS.replace(BONUS_C, BONUS_DONE) + "],\"bonusPaid\":true,\"bonusXp\":60";
        for (String day : List.of(day(REGULAR + "," + OPEN_BONUS), day(LONG_DAY), day(LONG_DAY + "," + BONUS_DONE), day(HARD + "," + LONG_BONUS), STATUS + ",\"challenges\":[" + REGULAR + closed, day(MINE), day(BONUS_A), day(""), STATUS)) {
            Drawn drawn = draw(day, width, height);
            Rect content = new Rect(0, 0, width, drawn.height());
            List<Rect> pieces = new ArrayList<>(drawn.canvas().buttons);
            pieces.addAll(drawn.canvas().icons.values());
            pieces.addAll(drawn.canvas().bars);
            drawn.canvas().texts.stream().filter(text -> !drawn.isLabel(text)).forEach(text -> pieces.add(text.area()));

            assertApart(pieces, day);
            for (Rect piece : pieces) {
                assertInside(piece, content, day);
                boolean inCard = drawn.canvas().cards.stream().anyMatch(card -> card.intersect(piece).equals(piece));
                assertTrue(inCard || drawn.isBonusHeading(piece), () -> piece + " crosses a card edge in " + day);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172"})
    void aNormalDayIsNeverCutOff(int width, int height) throws Exception {
        List<String> values = draw(day(REGULAR + "," + OPEN_BONUS), width, height).values();

        assertTrue(values.stream().noneMatch(value -> value.endsWith("...") || value.endsWith("…")), values::toString);
        assertTrue(values.containsAll(List.of("4-day login streak", "Login XP auto-claimed", "150 / 600", "Next unlock: Level 15: Title, $50.00",
                "64 / 64", "1 / 8", "+30 XP", "Reroll $50.00", "Reroll Free", "Completed", "Finish any ONE bonus, the others then close", "+60 XP")), values::toString);
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "480, 200", "364, 172", "320, 160", "319, 160", "204, 90"})
    void longChallengesAreReadInFull(int width, int height) throws Exception {
        List<String> values = draw(day(LONG_DAY), width, height).values();
        String text = String.join(" ", values);

        assertTrue(values.stream().noneMatch(value -> value.endsWith("...") || value.isEmpty()), values::toString);
        for (String expected : List.of(LONG_TITLE + " Expert", "Mine 12,500 blocks Medium", "Catch 10 fish Hard Only counts in rivers of the Overworld Auto-fishers do not count",
                "Complete quest: The Long Road to the Allthemodium Smithing Template Nightmare")) {
            assertTrue(text.contains(expected), () -> expected + " is missing from " + values);
        }
        assertTrue(values.containsAll(List.of("0 / 2,500", "1,250 / 12,500", "+1,250 XP", "$1,250.00", "+35 XP", "$25.00", "+40 XP", "+600 XP", "$5,000.00")), values::toString);
    }

    @ParameterizedTest
    @CsvSource({"524, 238, true", "364, 172, true", "364, 162, true", "320, 160, true", "204, 90, false"})
    void aChallengeIsReadAtOnceOnCompactScreens(int width, int height, boolean withoutScrolling) throws Exception {
        Drawn drawn = draw(day(HARD + "," + MEDIUM), width, height);
        List<Text> first = drawn.cardTexts(0);

        assertEquals("Mine 2,500 Deepslate Hard 0 / 2,500 +120 XP 2,500 coins", joined(first));
        assertEquals("Mine 12,500 blocks Medium 1,250 / 12,500 +35 XP $25.00", joined(drawn.cardTexts(1)));
        assertTrue(first.getLast().area().bottom() - first.getFirst().area().y() <= height);
        assertTrue(!withoutScrolling || first.getLast().area().bottom() <= height, first::toString);
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "544, 238", "524, 238", "480, 200"})
    void aSingleBonusLinesItsActionsUpWithTheLastColumn(int width, int height) throws Exception {
        Drawn drawn = draw(day(REGULAR + "," + BONUS_A), width, height);
        List<Rect> buttons = drawn.canvas().buttons;

        assertEquals(List.of("Daily coins", "Track", "Reroll $50.00", "Untrack", "Reroll Free", "Track", "Reroll Free"), drawn.labels());
        for (int column = 3; column <= 4; column++) {
            assertEquals(buttons.get(column).x(), buttons.get(column + 2).x());
            assertEquals(buttons.get(column).width(), buttons.get(column + 2).width());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {204, 319, 320, 364, 479, 480, 524, 660})
    void noActionStretchesAcrossTheScreen(int width) throws Exception {
        String used = CRAFT.replace(",\"rerollPrice\":5000,\"rerollLabel\":\"$50.00\"", "");
        for (String day : List.of(CRAFT, used, CRAFT + "," + CATCH, REGULAR + "," + BONUS_A, REGULAR + "," + BONUS_A + "," + BONUS_B)) {
            List<Rect> buttons = draw(day(day), width, 238).canvas().buttons;

            assertTrue(buttons.stream().allMatch(button -> button.width() <= 200), () -> buttons + " in " + day);
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "204, 90"})
    void aLongUnlockIsReadInFull(int width, int height) throws Exception {
        String unlock = "Level 20: Sparkle trail, Aurora gradient, $20,000.00, +2 claim chunks, +1 force-load chunks, +1 homes";
        List<String> values = draw(day(REGULAR).replace("Level 15: Title, $50.00", unlock), width, height).values();

        assertTrue(String.join(" ", values).contains("Next unlock: " + unlock), values::toString);
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "204, 90"})
    void theConfirmButtonStaysUnderThePointer(int width, int height) throws Exception {
        Drawn before = draw(day(LONG_DAY), width, height);
        before.click("Reroll $50.00");
        now += TodayView.MIN_CONFIRM_MILLIS;
        Drawn armed = draw(day(LONG_DAY), width, height);

        assertTrue(armed.values().contains("Loses progress"), armed.values()::toString);
        assertEquals(before.canvas().buttons, armed.canvas().buttons);
        assertEquals(before.height(), armed.height());
    }

    @Test
    void coloursKeepTheirMeaning() throws Exception {
        draw(day(LONG_DAY), 660, 350).click("Reroll $50.00");
        List<Text> texts = draw(day(LONG_DAY + "," + MINE), 660, 350).canvas().texts;

        assertEquals(List.of("$1,250.00", "$25.00", "$5,000.00"), colored(texts, UiPalette.GOLD));
        assertEquals(List.of("Loses progress"), colored(texts, UiPalette.RED));
        assertEquals(List.of("Login XP auto-claimed", "Completed"), colored(texts, UiPalette.GREEN));
    }

    @Test
    void challengeCardsShowLargeItemIcons() throws Exception {
        Map<String, Rect> icons = draw(day(REGULAR + "," + OPEN_BONUS), 660, 350).canvas().icons;

        for (String item : List.of("minecraft:stone", "minecraft:chest", "minecraft:cod")) {
            assertEquals(32, icons.get(item).width());
        }
    }

    @Test
    void trackingSendsThePlainId() throws Exception {
        draw(day(CRAFT), 660, 350).click("Track");
        draw(day(CATCH), 660, 350).click("Untrack");

        assertEquals(List.of(new UiActionPayload("today_track", "2026-12-23:0:1"), new UiActionPayload("today_track", "2026-12-23:2:0")), SENT);
    }

    @Test
    void finishedAndClosedChallengesCanOnlyBeUntracked() throws Exception {
        assertEquals(List.of("Daily coins"), draw(day(MINE), 660, 350).labels());
        assertEquals(List.of("Daily coins", "Untrack"), draw(day(MINE.replace("\"tracked\":false", "\"tracked\":true")), 660, 350).labels());
        assertEquals(List.of("Daily coins", "Untrack"), draw(day(BONUS_A + "," + BONUS_B + "," + BONUS_DONE), 660, 350).labels());
    }

    @Test
    void oneFinishedBonusClosesTheOthers() throws Exception {
        List<String> open = draw(day(OPEN_BONUS), 660, 350).values();
        assertTrue(open.contains("Finish any ONE bonus, the others then close"));
        assertFalse(open.contains("Another bonus was done"));

        List<String> completed = draw(day(BONUS_A + "," + BONUS_DONE), 660, 350).values();
        assertTrue(completed.containsAll(List.of("Bonus completed, the others are closed", "Another bonus was done", "Completed")), completed::toString);

        List<String> paid = draw(day(BONUS_A + "," + BONUS_DONE).replace("\"bonusPaid\":false", "\"bonusPaid\":true"), 660, 350).values();
        assertTrue(paid.containsAll(List.of("Bonus paid, the others are closed", "Another bonus was done", "Bonus paid")), paid::toString);
    }

    @Test
    void aFinishedBonusLeavesRegularChallengesOpen() throws Exception {
        List<String> labels = draw(day(CRAFT + "," + BONUS_A + "," + BONUS_DONE), 660, 350).labels();

        assertEquals(List.of("Daily coins", "Track", "Reroll $50.00"), labels);
    }

    @ParameterizedTest
    @CsvSource({"Reroll $50.00, Confirm $50.00, 2026-12-23:0:1 5000", "Reroll Free, Confirm Free, 2026-12-23:2:0 0"})
    void rerollSendsTheShownPriceAfterASecondPress(String reroll, String confirm, String arg) throws Exception {
        String day = day(CRAFT + "," + CATCH);
        draw(day, 660, 350).click(reroll);
        assertEquals(List.of(), SENT);

        now += TodayView.MIN_CONFIRM_MILLIS;
        Drawn armed = draw(day, 660, 350);
        assertTrue(armed.values().contains("Loses progress"));
        armed.click(confirm);

        assertEquals(List.of(new UiActionPayload("today_reroll", arg)), SENT);
        assertTrue(draw(day, 660, 350).labels().contains(reroll));
    }

    @Test
    void aDoubleClickDoesNotConfirm() throws Exception {
        Drawn drawn = draw(day(CRAFT), 660, 350);
        drawn.click("Reroll $50.00");
        now += TodayView.MIN_CONFIRM_MILLIS - 1;
        drawn.click("Reroll $50.00");

        assertEquals(List.of(), SENT);
    }

    @Test
    void confirmationExpiresAndNeverCoversAnotherOffer() throws Exception {
        draw(day(CRAFT), 660, 350).click("Reroll $50.00");
        now += TodayView.MIN_CONFIRM_MILLIS;
        String dearer = day(CRAFT.replace("5000", "7500").replace("$50.00", "$75.00"));
        draw(dearer, 660, 350).click("Reroll $75.00");
        assertEquals(List.of(), SENT);

        now += TodayView.MAX_CONFIRM_MILLIS + 1;
        draw(dearer, 660, 350).click("Reroll $75.00");
        assertEquals(List.of(), SENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",\"rerollLabel\":\"\"", ",\"rerollLabel\":\"1,000,000,000,000,000,000 server coins\""})
    void anUnreadablePriceOpensTheServerMenuInstead(String label) throws Exception {
        Drawn drawn = draw(day(CRAFT.replace(",\"rerollLabel\":\"$50.00\"", label)), 204, 238);

        assertTrue(drawn.values().stream().noneMatch(value -> value.contains("5000") || value.contains("5,000")), drawn.values()::toString);
        drawn.click("Reroll in Dailies");
        assertEquals(List.of(new UiActionPayload("menu", "dailies")), SENT);
    }

    @Test
    void noOfferMeansNoReroll() throws Exception {
        String used = CRAFT.replace(",\"rerollPrice\":5000,\"rerollLabel\":\"$50.00\"", "");

        assertEquals(List.of("Daily coins", "Track"), draw(day(used), 660, 350).labels());
    }

    @Test
    void coinsOpenTheirOwnClaim() throws Exception {
        draw(day(REGULAR), 660, 350).click("Daily coins");
        assertEquals(List.of(new UiActionPayload("today_claim", "")), SENT);

        SENT.clear();
        draw("\"level\":12", 660, 350).click("Daily coins");
        assertEquals(List.of(new UiActionPayload("menu", "daily_reward")), SENT);
    }

    @Test
    void coinsAreDisabledWithoutTheCommand() throws Exception {
        serverCommands = List.of();
        Drawn drawn = draw(day(REGULAR), 660, 350);

        assertTrue(drawn.labels().contains("Daily coins"));
        assertTrue(drawn.hitAt("Daily coins").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"true, Login XP auto-claimed", "false, Login XP not claimed yet"})
    void loginStatusFollowsTheServer(String claimed, String text) throws Exception {
        assertTrue(draw(day(REGULAR).replace("\"claimed\":true", "\"claimed\":" + claimed), 660, 350).values().contains(text));
    }

    @Test
    void aZeroCapIsNotShownAsALimit() throws Exception {
        List<String> values = draw(day(REGULAR).replace("\"dailyCap\":600", "\"dailyCap\":0"), 660, 350).values();

        assertTrue(values.contains("150"));
        assertFalse(values.contains("150 / 0"));
    }

    @Test
    void anOlderServerFallsBackToItsMenus() throws Exception {
        Drawn drawn = draw("\"level\":12,\"xp\":120,\"needed\":480", 364, 172);
        assertTrue(drawn.values().containsAll(List.of("Level 12", "120/480 XP", "Open them in the server menu")), drawn.values()::toString);
        assertTrue(drawn.values().stream().noneMatch(value -> value.contains("streak") || value.contains("Login XP")), drawn.values()::toString);

        drawn.click("Today's overview");
        drawn.click("Daily Challenges");
        assertEquals(List.of(new UiActionPayload("menu", "today"), new UiActionPayload("menu", "dailies")), SENT);
    }

    @Test
    void aServerWithoutLevelingSaysSo() throws Exception {
        serverCommands = List.of("daily");
        Drawn drawn = draw(null, 364, 172);

        assertEquals(2, drawn.values().stream().filter("Not available on this server"::equals).count());
        assertEquals(List.of("Daily coins"), drawn.labels());
    }

    @Test
    void anEmptyDayStillLinksToTheMenus() throws Exception {
        Drawn drawn = draw(day(""), 660, 350);

        assertTrue(drawn.values().contains("No challenges for today yet"));
        assertEquals(List.of("Daily coins", "Today's overview", "Daily Challenges"), drawn.labels());
        assertEquals(350, drawn.height());
    }

    private static final Measure UNEVEN = new Measure() {
        @Override
        public int xp(int width) {
            return width < 260 ? 66 : 44;
        }

        @Override
        public int card(boolean bonus, int index, int width) {
            return (bonus ? 71 : 91) + 11 * (index % 3) + (width < 200 ? 22 : 0);
        }
    };

    private static Measure sizes(int xp, int regular, int bonus) {
        return new Measure() {
            @Override
            public int xp(int width) {
                return xp;
            }

            @Override
            public int card(boolean extra, int index, int width) {
                return extra ? bonus : regular;
            }
        };
    }

    private static String joined(List<Text> texts) {
        return texts.stream().map(Text::value).collect(Collectors.joining(" "));
    }

    private static List<String> colored(List<Text> texts, int color) {
        return texts.stream().filter(text -> text.color() == color).map(Text::value).toList();
    }

    private static String day(String challenges) {
        return STATUS + ",\"challenges\":[" + challenges + "],\"bonusPaid\":false,\"bonusXp\":60";
    }

    private Drawn draw(String leveling, int width, int height) throws ReflectiveOperationException {
        BetterUiScreen screen = new BetterUiScreen(Tab.TODAY);
        Canvas canvas = new Canvas();
        // A tall viewport at the origin keeps every hit unclipped and in content coordinates.
        Rect viewport = new Rect(0, 0, width, 4_000);
        field(Screen.class, "font").set(screen, Minecraft.getInstance().font);
        field(BetterUiScreen.class, "layout").set(screen, new HubLayout(viewport, viewport, new Rect(0, 0, 0, 0), width));
        field(BetterUiScreen.class, "graphics").set(screen, canvas);
        String root = leveling == null ? "{}" : "{\"leveling\":{" + leveling + "}}";
        int drawn = view.draw(screen, JsonParser.parseString(root).getAsJsonObject(), width, height);
        return new Drawn(screen, canvas, drawn);
    }

    private static Rect atOrigin(Rect rect) {
        return new Rect(0, 0, rect.width(), rect.height());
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

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        return type.cast(((Unsafe) field(Unsafe.class, "theUnsafe").get(null)).allocateInstance(type));
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private record Text(String value, Rect area, int color) {
    }

    private record Drawn(BetterUiScreen screen, Canvas canvas, int height) {
        private List<String> values() {
            return canvas.texts.stream().map(Text::value).toList();
        }

        private boolean isLabel(Text text) {
            return canvas.buttons.stream().anyMatch(button -> button.contains(text.area().x(), text.area().y()));
        }

        /** The first two cards are the streak and the daily XP. */
        private List<Text> cardTexts(int challenge) {
            Rect card = canvas.cards.get(challenge + 2);
            return canvas.texts.stream().filter(text -> !isLabel(text) && card.contains(text.area().x(), text.area().y())).toList();
        }

        private boolean isBonusHeading(Rect area) {
            return canvas.texts.stream().anyMatch(text -> text.area().equals(area) && area.x() == 0
                    && Stream.of("Finish any ONE bonus", "Bonus ", "Daily bonus").anyMatch(text.value()::startsWith));
        }

        private List<String> labels() {
            return canvas.texts.stream().filter(this::isLabel).map(Text::value).toList();
        }

        @SuppressWarnings("unchecked")
        private Optional<BetterUiScreen.Hit> hitAt(String label) throws ReflectiveOperationException {
            Rect area = canvas.texts.stream().filter(text -> isLabel(text) && text.value().equals(label)).findFirst().orElseThrow().area();
            return BetterUiScreen.hitAt((List<BetterUiScreen.Hit>) field(BetterUiScreen.class, "hits").get(screen), area.x(), area.y());
        }

        private void click(String label) throws ReflectiveOperationException {
            hitAt(label).orElseThrow().action().run();
        }
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Text> texts = new ArrayList<>();
        private final List<Rect> buttons = new ArrayList<>();
        private final List<Rect> cards = new ArrayList<>();
        private final List<Rect> bars = new ArrayList<>();
        private final Map<String, Rect> icons = new LinkedHashMap<>();

        private Canvas() {
            super(Minecraft.getInstance(), null);
        }

        @Override
        public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
            texts.add(new Text(text, new Rect(x, y, font.width(text), 8), color));
            return x + font.width(text);
        }

        @Override
        public void fill(int left, int top, int right, int bottom, int color) {
            Rect area = new Rect(left, top, right - left, bottom - top);
            if (area.height() == 20) {
                buttons.add(area);
            } else if (area.height() == 4 && color == UiPalette.BACKDROP) {
                bars.add(area);
            } else if (area.height() >= TodayView.STREAK_HEIGHT && area.width() > 2) {
                cards.add(area);
            }
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
            Matrix4f pose = pose().last().pose();
            int size = Math.round(16 * pose.m00());
            icons.put(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), new Rect(Math.round(pose.m30()), Math.round(pose.m31()), size, size));
        }
    }

    private static final class Connection extends ClientPacketListener {
        private Connection() {
            super(null, null, null);
        }

        @Override
        public CommandDispatcher<SharedSuggestionProvider> getCommands() {
            CommandDispatcher<SharedSuggestionProvider> dispatcher = new CommandDispatcher<>();
            for (String command : serverCommands) {
                dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(command).executes(context -> 1));
            }
            return dispatcher;
        }

        @Override
        public boolean hasChannel(ResourceLocation payloadId) {
            return true;
        }

        @Override
        public void send(Packet<?> packet) {
            SENT.add((UiActionPayload) ((ServerboundCustomPayloadPacket) packet).payload());
        }
    }
}
