package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.senne.betterui.EventsView.Layout;
import com.senne.betterui.EventsView.Needs;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventsViewTest {
    private static final int TEXT_HEIGHT = 9;
    private static final int BUTTON_HEIGHT = 20;
    private static final int WIDE_ADVANCE = 6;
    private static final int MODERN_ADVANCE = 5;
    private static final List<int[]> SIZES = List.of(new int[] {660, 350}, new int[] {544, 238}, new int[] {524, 238},
            new int[] {364, 172}, new int[] {364, 162}, new int[] {340, 150}, new int[] {339, 150}, new int[] {300, 150}, new int[] {204, 90}, new int[] {660, 60});

    private static final String REWARDS = """
            "rewards":[{"name":"1st place","value":"500 coins, 250 XP, 5x Diamond"},{"name":"2nd place","value":"300 coins, 150 XP"},
            {"name":"3rd place","value":"150 coins"},{"name":"Everyone who scores","value":"50 coins, 25 XP"},
            {"name":"Community goal (100 points)","value":"100 coins, 50 XP, 2x Emerald, +2 more"}]""";
    private static final String STANDINGS = """
            [{"name":"Alex","value":"42"},{"name":"LongPlayerName16","value":"30"},{"name":"Steve","value":"21"},
            {"name":"Robin","value":"9"},{"name":"Sam","value":"3"}]""";
    private static final String HUNT = """
            {"title":"Scavenger Hunt","remaining":522,"score":30,"rank":2,"canSubmit":true,"bossbar":true,
            "objective":"Find and submit each listed item. The fastest players earn bonus points!\\nOak Log, Bread, Iron Ingot",
            "top":%s,%s}""".formatted(STANDINGS, REWARDS);
    private static final String IDLE = """
            {"next":4210,"canSubmit":false,"bossbar":false,"lastTitle":"Fishing Derby","lastTop":%s,%s,
            "types":[{"name":"Scavenger Hunt"},{"name":"Fishing Derby"},{"name":"Trivia"},{"name":"Word Scramble"},{"name":"Variety Mob Bounty"},
            {"name":"Precision Craft"},{"name":"Type Catch Contest"},{"name":"Battle Blitz"},{"name":"Apricorn Harvest"}]}""".formatted(STANDINGS, REWARDS);
    private static final String OLD_LIVE = "{\"title\":\"Trivia\",\"remaining\":75,\"top\":[]}";
    private static final String OLD_IDLE = "{\"next\":60}";
    private static final String NO_REMAINING_TIME = "{\"title\":\"Trivia\"}";

    static Stream<Arguments> pages() {
        return Stream.of(HUNT, IDLE, OLD_LIVE, OLD_IDLE, NO_REMAINING_TIME, "{}")
                .flatMap(events -> SIZES.stream().flatMap(size -> Stream.of(WIDE_ADVANCE, MODERN_ADVANCE)
                        .map(advance -> Arguments.of(events, size[0], size[1], advance))));
    }

    static Stream<Arguments> sizes() {
        return SIZES.stream().map(size -> Arguments.of(size[0], size[1]));
    }

    @ParameterizedTest
    @MethodSource("pages")
    void everythingStaysInsideItsCardWithoutOverlap(String events, int width, int height, int advance) {
        Page page = page(events, width, height, advance);
        Rect content = new Rect(0, 0, width, page.height);
        assertTrue(page.height >= height);
        assertSeparate(page.cards, "cards");
        for (Rect card : page.cards) {
            assertInside(content, card);
        }
        List<Rect> items = new ArrayList<>(page.icons);
        page.texts.forEach(text -> items.add(text.area()));
        page.buttons.forEach(button -> items.add(button.area()));
        assertSeparate(items, "items");
        for (Rect item : Stream.of(items, page.fills).flatMap(List::stream).toList()) {
            assertTrue(page.cards.stream().anyMatch(card -> inside(card, item)), () -> item + " is outside every card");
        }
    }

    @ParameterizedTest
    @MethodSource("pages")
    void textIsNeverDrawnWithoutRoom(String events, int width, int height, int advance) {
        Page page = page(events, width, height, advance);
        assertTrue(page.texts.stream().allMatch(text -> text.room() > 0));
        assertTrue(page.buttons.stream().allMatch(button -> button.label().length() * advance <= button.area().width() - 8),
                () -> "Cut off button in " + page.buttons);
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 6", "660, 350, 5", "544, 238, 6", "524, 238, 6", "524, 238, 5", "364, 172, 6", "364, 172, 5", "364, 162, 5"})
    void theWholeStageIsVisibleWithoutScrolling(int width, int height, int advance) {
        for (String events : List.of(HUNT, IDLE)) {
            Page page = page(events, width, height, advance);
            assertTrue(page.buttons.stream().allMatch(button -> button.area().bottom() <= height), () -> page.buttons.toString());
            assertTrue(page.cards.getFirst().bottom() <= height && page.cards.get(1).bottom() <= height, () -> page.cards.toString());
        }
    }

    @Test
    void theFullScreenNeedsNoScrolling() {
        assertEquals(350, page(HUNT, 660, 350, WIDE_ADVANCE).height);
        assertEquals(350, page(IDLE, 660, 350, WIDE_ADVANCE).height);
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void anUnavailablePageFillsTheScreenWithOneCard(int width, int height) {
        Page page = new Page(WIDE_ADVANCE);
        assertEquals(height, new EventsView().draw(page, new JsonObject(), width, height));
        assertEquals(List.of(new Rect(0, 0, width, height)), page.cards);
        assertEquals(List.of(), page.buttons);
        assertTrue(page.shows("Not available on this server"));
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "544, 238", "364, 162", "340, 100"})
    void theColumnsFillTheScreenWhenTheyFit(int width, int height) {
        Layout layout = Layout.of(width, height, new Needs(w -> 60, w -> 50, w -> 20, w -> 30));
        assertEquals(height, layout.height());
        assertEquals(height, layout.types().bottom());
        assertEquals(height, layout.rewards().bottom());
        assertEquals(width, layout.podium().right());
        assertEquals(EventsView.GAP, layout.podium().x() - layout.stage().right());
        assertEquals(EventsView.GAP, layout.types().y() - layout.stage().bottom());
        assertEquals(EventsView.GAP, layout.rewards().y() - layout.podium().bottom());
        assertTrue(layout.stage().width() > layout.podium().width());
    }

    @Test
    void detailsMoveBelowTheStageAndPodiumWhenTheColumnsAreTooTall() {
        Layout layout = Layout.of(364, 162, new Needs(w -> 150, w -> 90, w -> 60, w -> 70));
        assertEquals(162, layout.stage().height());
        assertEquals(162, layout.podium().height());
        assertEquals(new Rect(0, 172, 364, 60), layout.types());
        assertEquals(new Rect(0, 242, 364, 70), layout.rewards());
        assertEquals(312, layout.height());
    }

    @Test
    void narrowScreensStackEverySection() {
        Layout layout = Layout.of(EventsView.SIDE_BY_SIDE - 1, 500, new Needs(w -> 100, w -> 90, w -> 0, w -> 70));
        assertEquals(new Rect(0, 0, 339, 320), layout.stage());
        assertEquals(new Rect(0, 330, 339, 90), layout.podium());
        assertEquals(new Rect(0, 430, 339, 70), layout.rewards());
        assertEquals(500, layout.height());
    }

    @Test
    void aLiveEventShowsItsOwnStandingsObjectiveAndRewards() {
        Page page = page(HUNT, 660, 350, WIDE_ADVANCE);
        for (String text : List.of("Live event", "Scavenger Hunt", "Time left", "Objective", "30", "#2", "Leaderboard", "Alex", "42", "Sam",
                "Rewards", "Community goal (100 points)", "500 coins, 250 XP, 5x Diamond")) {
            assertTrue(page.shows(text), text);
        }
        assertTrue(page.shows("Oak Log, Bread, Iron Ingot"), "targets start on their own line");
        assertFalse(page.shows("Possible events"));
    }

    @Test
    void anIdlePageShowsTheLastResultAndWhatCanComeNext() {
        Page page = page(IDLE, 660, 350, WIDE_ADVANCE);
        for (String text : List.of("Next event in", "Last event", "Fishing Derby", "Alex", "42", "Possible events", "Apricorn Harvest", "Rewards")) {
            assertTrue(page.shows(text), text);
        }
        assertFalse(page.shows("Live event"));
        assertFalse(page.shows("Score"));
        assertEquals(List.of("BossBar [OFF]"), page.labels());
    }

    @ParameterizedTest
    @MethodSource("sizes")
    void aRunningEventIsAlwaysMarkedLive(int width, int height) {
        Page page = page(HUNT, width, height, WIDE_ADVANCE);
        assertTrue(page.shows("Live event") || page.shows("Live"));
        assertFalse(page(IDLE, width, height, WIDE_ADVANCE).shows("Live"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Trivia\",\"remaining\":31} | Time left | false",
            "{\"title\":\"Trivia\",\"remaining\":30} | Ending soon | true",
            "{\"title\":\"Trivia\",\"remaining\":0} | Ending soon | true",
            "{\"next\":10} | Next event in | false"})
    void theLastSecondsAreNamedAndAccented(String events, String caption, boolean accented) {
        Page page = page(events, 660, 350, WIDE_ADVANCE);
        assertTrue(page.shows(caption));
        assertEquals(accented, page.fillColors.contains(UiPalette.CYAN));
    }

    @ParameterizedTest
    @MethodSource("pages")
    void onlyNeutralColorsAndTheAccentAreUsed(String events, int width, int height, int advance) {
        Page page = page(events, width, height, advance);
        assertTrue(Set.of(UiPalette.TEXT, UiPalette.MUTED, UiPalette.CYAN).containsAll(page.textColors));
        assertTrue(Set.of(UiPalette.TEXT, UiPalette.MUTED, UiPalette.CYAN, UiPalette.BACKDROP).containsAll(page.fillColors));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Trivia\",\"top\":[]} | No scores yet",
            "{\"title\":\"Trivia\",\"lastTitle\":\"Fishing Derby\",\"lastTop\":[{\"name\":\"Alex\",\"value\":\"1\"}]} | No scores yet",
            "{\"lastTitle\":\"Trivia\",\"lastTop\":[]} | Nobody scored",
            "{\"next\":60} | No results yet"})
    void anEmptyPodiumSaysWhy(String events, String expected) {
        assertTrue(page(events, 660, 350, WIDE_ADVANCE).shows(expected));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Trivia\"} | Time left unknown",
            "{} | No event is running",
            "{\"next\":864000} | 10d 0h"})
    void aMissingOrVeryLongTimeIsWrittenOut(String events, String expected) {
        assertTrue(page(events, 660, 350, WIDE_ADVANCE).shows(expected));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"title\":\"Scavenger Hunt\",\"canSubmit\":true} | true",
            "{\"title\":\"Trivia\",\"canSubmit\":false} | false",
            "{\"title\":\"Trivia\"} | true",
            "{\"canSubmit\":true} | false",
            "{\"next\":60} | false"})
    void submitIsOfferedOnlyWhenTheRunningEventTakesItems(String events, boolean offered) {
        assertEquals(offered, EventsView.canSubmit(json(events)));
        assertEquals(offered, page(events, 364, 172, WIDE_ADVANCE).labels().contains("Submit items"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"{\"bossbar\":true} | BossBar [ON]", "{\"bossbar\":false} | BossBar [OFF]", "{} | BossBar"})
    void theBossBarButtonShowsItsState(String events, String label) {
        assertEquals(List.of(label), page(events, 364, 172, WIDE_ADVANCE).labels());
    }

    @Test
    void theButtonsSendTheirServerActions() {
        Page page = page(HUNT, 544, 238, WIDE_ADVANCE);
        page.buttons.forEach(button -> button.onClick().run());
        assertEquals(List.of("event_submit:", "event_toggle_bossbar:"), page.actions);
    }

    @Test
    void theWinnerStandsInTheMiddleOnTheHighestStep() {
        Page page = page(HUNT, 660, 350, WIDE_ADVANCE);
        Rect first = page.textArea("Alex");
        Rect second = page.textArea("LongPlayer...");
        Rect third = page.textArea("Steve");
        assertTrue(second.x() < first.x() && first.x() < third.x());
        assertTrue(first.y() < second.y() && second.y() < third.y());
    }

    @ParameterizedTest
    @CsvSource({"0, 0:00", "-5, 0:00", "0.2, 0:01", "59, 0:59", "61, 1:01", "3599, 59:59", "3600, 1:00:00", "359999, 99:59:59", "360000, ''", "1e12, ''"})
    void theClockUsesHoursOnlyWhenNeeded(double seconds, String expected) {
        assertEquals(expected, EventsView.clock(seconds));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0:00", "59:59", "99:59:59"})
    void digitsGrowWithTheirSpaceAndStayInside(String clock) {
        int previous = 0;
        for (int width = 60; width <= 660; width += 20) {
            int scale = EventsView.digitScale(clock, width, width / 2 + 11);
            assertTrue(scale >= previous);
            assertTrue(EventsView.digitUnits(clock) * scale <= width);
            previous = scale;
        }
        assertTrue(previous > 1);
    }

    @Test
    void everyEventTypeHasItsOwnIcon() {
        List<String> names = HubData.objects(json(IDLE), "types").stream().map(type -> HubData.string(type, "name")).toList();
        assertEquals(names.size(), names.stream().map(EventsView::icon).distinct().count());
        names.forEach(name -> assertNotEquals(EventsView.icon("Something new"), EventsView.icon(name)));
    }

    private static JsonObject json(String events) {
        return JsonParser.parseString(events).getAsJsonObject();
    }

    private static Page page(String events, int width, int height, int advance) {
        JsonObject root = new JsonObject();
        root.add("events", json(events));
        Page page = new Page(advance);
        page.height = new EventsView().draw(page, root, width, height);
        return page;
    }

    private static boolean inside(Rect outer, Rect inner) {
        return inner.x() >= outer.x() && inner.y() >= outer.y() && inner.right() <= outer.right() && inner.bottom() <= outer.bottom();
    }

    private static void assertInside(Rect outer, Rect inner) {
        assertTrue(inside(outer, inner), () -> inner + " is outside " + outer);
    }

    private static void assertSeparate(List<Rect> areas, String what) {
        IntStream.range(0, areas.size()).forEach(i -> areas.subList(i + 1, areas.size()).forEach(other -> {
            Rect shared = areas.get(i).intersect(other);
            assertTrue(shared.width() == 0 || shared.height() == 0, () -> what + " overlap: " + areas.get(i) + " and " + other);
        }));
    }

    private record Text(String value, Rect area, int room) {
    }

    private record Button(String label, Rect area, Runnable onClick) {
    }

    /** Records what the view draws instead of drawing it. */
    private static final class Page extends BetterUiScreen {
        private final List<Rect> cards = new ArrayList<>();
        private final List<Rect> fills = new ArrayList<>();
        private final List<Rect> icons = new ArrayList<>();
        private final Set<Integer> textColors = new HashSet<>();
        private final Set<Integer> fillColors = new HashSet<>();
        private final List<Text> texts = new ArrayList<>();
        private final List<Button> buttons = new ArrayList<>();
        private final List<String> actions = new ArrayList<>();
        private final Font glyphs;
        private int height;

        private Page(int advance) {
            super(Tab.EVENTS);
            glyphs = new Font(id -> new Glyphs(advance), false);
        }

        private boolean shows(String value) {
            return texts.stream().anyMatch(text -> text.value().equals(value));
        }

        private Rect textArea(String value) {
            return texts.stream().filter(text -> text.value().equals(value)).findFirst().orElseThrow().area();
        }

        private List<String> labels() {
            return buttons.stream().map(Button::label).toList();
        }

        @Override
        Font font() {
            return glyphs;
        }

        @Override
        public void text(String value, int x, int y, int maxWidth, int color) {
            String shown = glyphs.width(value) <= maxWidth ? value
                    : glyphs.plainSubstrByWidth(value, Math.max(0, maxWidth - glyphs.width("..."))) + "...";
            texts.add(new Text(shown, new Rect(x, y, Math.min(maxWidth, glyphs.width(value)), TEXT_HEIGHT), maxWidth));
            textColors.add(color);
        }

        @Override
        public void card(int x, int y, int w, int h) {
            cards.add(new Rect(x, y, w, h));
        }

        @Override
        void fill(int x, int y, int width, int height, int color) {
            fills.add(new Rect(x, y, width, height));
            fillColors.add(color);
        }

        @Override
        void icon(String itemId, int x, int y, int size) {
            icons.add(new Rect(x, y, size, size));
        }

        @Override
        public void button(String label, int x, int y, int width, boolean enabled, Runnable onClick) {
            assertTrue(enabled);
            buttons.add(new Button(label, new Rect(x, y, width, BUTTON_HEIGHT), onClick));
        }

        @Override
        void action(String action, String arg) {
            actions.add(action + ":" + arg);
        }
    }

    private static final class Glyphs extends FontSet {
        private final int advance;

        private Glyphs(int advance) {
            super(null, Style.DEFAULT_FONT);
            this.advance = advance;
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(advance);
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
