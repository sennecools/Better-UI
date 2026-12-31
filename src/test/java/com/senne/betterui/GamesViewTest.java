package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;
import net.minecraft.Util;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GamesViewTest {
    private static final String LONG_NAME = "WWWWWWWWWWWWWWWW";

    private final Map<Integer, ItemStack> menu = new TreeMap<>();
    private final RaceCard race = new RaceCard();
    private final GamesView view = new GamesView(slot -> menu.getOrDefault(slot, ItemStack.EMPTY), race);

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
    void theCardsComeInOneAfterTheOtherAndThePointedOneRises() {
        Motion.enabled = () -> true;
        lobby("IDLE", 0, true, false);
        arrange(960, 540);
        long[] now = {1_000_000};
        Motion.clock = () -> now[0];
        Motion.reset();
        Motion.frame();
        now[0] += Motion.CARD_DELAY + Motion.CARD_STEP;
        ViewCanvas arriving = draw(-1);
        now[0] += 10_000;
        ViewCanvas resting = draw(-1);
        int first = arriving.text("Coinflip").area().y() - resting.text("Coinflip").area().y();
        int last = arriving.text("Connect four").area().y() - resting.text("Connect four").area().y();
        assertTrue(first > 0 && last > first, first + " " + last);

        draw(20);
        now[0] += 1_000;
        ViewCanvas pointed = draw(20);
        assertEquals(-Motion.LIFT, pointed.text("Coinflip").area().y() - resting.text("Coinflip").area().y());
        assertEquals(resting.text("Pig race"), pointed.text("Pig race"));
    }

    static ItemStack stack(Item item, String tag, String name, String... lore) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(Arrays.stream(lore).<Component>map(Component::literal).toList()));
        if (!tag.isEmpty()) {
            CompoundTag root = new CompoundTag();
            try {
                root.put("simpleeconomy_game", TagParser.parseTag("{tag:" + tag + "}").get("tag"));
            } catch (CommandSyntaxException broken) {
                throw new IllegalArgumentException(tag, broken);
            }
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
        }
        return stack;
    }

    private static String act(String act) {
        return "{act:'" + act + "'}";
    }

    private void lobby(String phase, int ticks, boolean invites, boolean playing) {
        menu.clear();
        menu.put(4, stack(Items.NETHER_STAR, "{v:1,decimals:2,game:'lobby',invites:" + (invites ? 1 : 0) + "b,racePhase:'" + phase
                + "',raceTicks:" + ticks + ",playing:" + (playing ? 1 : 0) + "b}", "Games", "Play against other players"));
        menu.put(20, stack(Items.SUNFLOWER, act("coinflip"), "Coinflip", "Open challenges"));
        menu.put(22, stack(Items.PLAYER_HEAD, act("race"), "Pig race", "Text of the server"));
        menu.put(24, stack(Items.GOLD_BLOCK, act("connect4"), "Connect four", playing ? "Back to your game" : "Paid or free"));
        menu.put(45, stack(Items.ARROW, act("back"), "Back"));
        menu.put(53, stack(Items.LIME_DYE, act("invites"), "Chat invites: " + (invites ? "On" : "Off"), "For all games"));
    }

    private void info(String fields, String name, String... lore) {
        menu.put(4, stack(Items.PAPER, "{v:1,decimals:2,game:'picker'," + fields + "}", name, lore));
    }

    private static String id(int person) {
        return "00000000-0000-0000-0000-" + String.format("%012d", person);
    }

    private void person(int index, String name, boolean picked, boolean busy) {
        String button = busy ? "" : ",act:'player:" + id(index) + "'";
        menu.put(9 + index, stack(Items.PLAYER_HEAD, "{id:'" + id(index) + "',name:'" + name + "',picked:" + (picked ? 1 : 0)
                + "b,busy:" + (busy ? 1 : 0) + "b" + button + "}", name, busy ? "Already in a game" : picked ? "Picked" : "Click to pick"));
    }

    private void picker(int people) {
        menu.clear();
        info("stake:0L,page:0,pages:1", "Pick a player");
        IntStream.range(0, people).forEach(index -> person(index, "Player" + index, false, false));
        if (people == 0) {
            menu.put(22, stack(Items.PAPER, "", "Nobody else is online"));
        }
        menu.put(36, stack(Items.PAPER, act("free"), "Free game", "No stake"));
        int slot = 38;
        for (int amount : new int[] {10, 100, 1000, 10000}) {
            menu.put(slot++, stack(Items.GOLD_NUGGET, act("stake:" + amount * 100), String.format("%,d coins", amount)));
        }
        menu.put(42, stack(Items.NAME_TAG, act("other"), "Other amount", "Min: 10 coins", "Max: 100,000 coins"));
        menu.put(45, stack(Items.ARROW, act("back"), "Back"));
        menu.put(53, stack(Items.GRAY_CONCRETE, "", "Pick a player first"));
    }

    private void hardPicker() {
        picker(27);
        info("target:{id:'" + id(0) + "',name:'" + LONG_NAME + "'},stake:1234567800L,page:1,pages:12", LONG_NAME + ", 12,345,678.00 coins");
        IntStream.range(0, 27).forEach(index -> person(index, LONG_NAME, index == 0, index % 5 == 1));
        menu.put(42, stack(Items.NAME_TAG, act("other"), "Other amount", "Chosen: 12,345,678.00 coins", "Min: 10 coins", "Max: 100,000,000 coins"));
        menu.put(48, stack(Items.SPECTRAL_ARROW, act("prev"), "Previous page"));
        menu.put(50, stack(Items.SPECTRAL_ARROW, act("next"), "Next page"));
        menu.put(53, stack(Items.LIME_CONCRETE, act("send"), "Ask " + LONG_NAME + " for 12,345,678.00 coins"));
    }

    private void refused() {
        info("target:{id:'" + id(0) + "',name:'Jade'},stake:0L,page:0,pages:1", "Jade, free game",
                "Free games only", LONG_NAME + " does not want invites for games right now.");
    }

    private List<MenuEntry> entries(String title) {
        return menu.entrySet().stream().map(slot -> new MenuEntry(slot.getKey(), slot.getValue().getHoverName().getString(),
                String.join("\n", slot.getValue().getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream().map(Component::getString).toList()),
                MenuKind.ECONOMY.role(title, 6, slot.getKey()))).toList();
    }

    private String title() {
        return GameData.string(GameData.read(menu.getOrDefault(4, ItemStack.EMPTY)), "game").equals("picker") ? GamesView.PICKER : GamesView.LOBBY;
    }

    private boolean supported(String title) {
        return view.supports(title, 6, entries(title));
    }

    private MenuLayout arrange(Rect area) {
        return view.arrange(area, entries(title()), "", 0);
    }

    private MenuLayout arrange(int width, int height) {
        return arrange(ModalShell.of(width, height).content());
    }

    private ViewCanvas draw(int pointed) {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> menu.getOrDefault(slot, ItemStack.EMPTY), pointed);
        return canvas;
    }

    private static Rect rect(Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElseThrow(() -> new AssertionError("No cell " + slot));
    }

    @ParameterizedTest
    @CsvSource({"480,270", "667,393", "960,540"})
    void nothingIsCutOffOrCovered(int width, int height) {
        Rect area = ModalShell.of(width, height).content();
        List<Runnable> menus = List.of(() -> lobby("JOINING", 799, true, false), () -> picker(3), this::hardPicker, () -> {
            picker(8);
            refused();
        });
        for (Runnable fill : menus) {
            fill.run();
            List<Cell> cells = arrange(area).cells();
            for (int i = 0; i < cells.size(); i++) {
                Rect cell = rect(cells.get(i));
                assertEquals(cell, cell.intersect(area));
                for (Cell other : cells.subList(i + 1, cells.size())) {
                    Rect overlap = cell.intersect(rect(other));
                    assertTrue(overlap.width() == 0 || overlap.height() == 0, cells.get(i) + " covers " + other);
                }
            }
            ViewCanvas canvas = draw(-1);
            canvas.assertInside(area);
            canvas.assertTextsApart();
        }
    }

    @Test
    void theLobbyShowsItsGamesTheRaceTimeAndTheSwitch() {
        lobby("JOINING", 781, false, true);
        arrange(960, 540);
        ViewCanvas canvas = draw(-1);
        for (String text : List.of("Coinflip", "Pig race", "Race starts in 40 s", "Connect four", "Back to your game", "Chat invites", "Back")) {
            assertTrue(canvas.shows(text), text + " in: " + canvas.joined());
        }
        Rect card = rect(cell(arrange(960, 540), 22));
        assertEquals(1, race.boxes.size());
        assertEquals(race.boxes.getFirst(), race.boxes.getFirst().intersect(card));
        assertEquals("Chat invites: Off", view.describe(53, slot -> ItemStack.EMPTY).getFirst());
    }

    @ParameterizedTest
    @CsvSource({"667,393", "960,540"})
    void theCardsFillTheRoomBetweenTheTitleAndBack(int width, int height) {
        lobby("IDLE", 0, true, false);
        Map<Integer, Rect> places = new TreeMap<>();
        arrange(width, height).cells().forEach(cell -> places.put(cell.slot(), rect(cell)));
        for (int slot : new int[] {20, 22, 24}) {
            Rect card = places.get(slot);
            int above = card.y() - places.get(53).bottom();
            int below = places.get(45).y() - card.bottom();
            assertTrue(above >= 0 && above <= Ui.NORMAL, "Above " + slot + ": " + above);
            assertTrue(below >= 0 && below <= Ui.NORMAL, "Below " + slot + ": " + below);
        }
    }

    @Test
    void aClickGoesToTheSlotOfTheButton() {
        lobby("IDLE", 0, true, false);
        menu.put(31, menu.remove(22));
        arrange(480, 270);
        for (int slot : new int[] {20, 24, 31, 45, 53}) {
            assertEquals(slot, view.press(slot, 0, false));
        }
        assertEquals(-1, view.press(22, 0, false));
        assertEquals(-1, view.press(31, 0, true));
        assertEquals(-1, view.press(4, 0, false));
    }

    @Test
    void aClosedGameSaysWhyAndHasNoClick() {
        lobby("HALTED", 0, true, false);
        menu.put(20, stack(Items.GRAY_DYE, "", "Coinflip", "Not available now"));
        menu.put(22, stack(Items.BARRIER, "", "Race unavailable", "Pending stakes are held for recovery"));
        arrange(960, 540);
        assertEquals(UiPalette.RED, draw(-1).color("Not available now"));
        assertTrue(draw(-1).joined().contains("Pending stakes are held"), draw(-1).joined());
        assertEquals(-1, view.press(20, 0, false));
        assertEquals(-1, view.press(22, 0, false));
    }

    @Test
    void onlyFreePeopleAreButtons() {
        picker(3);
        person(1, "Moss", false, true);
        person(2, "Jade", true, false);
        arrange(960, 540);
        ViewCanvas canvas = draw(-1);
        assertEquals(UiPalette.DISABLED, canvas.color("Moss"));
        assertTrue(canvas.shows("Already in a game"));
        assertEquals(UiPalette.CYAN, canvas.color("Jade"));
        assertEquals(9, view.press(9, 0, false));
        assertEquals(-1, view.press(10, 0, false));
        assertEquals(List.of("Moss", "Already in a game"), view.describe(10, slot -> ItemStack.EMPTY));
    }

    @Test
    void theChosenStakeStandsOut() {
        picker(2);
        arrange(960, 540);
        assertEquals(UiPalette.CYAN, draw(-1).color("Free game"));
        assertEquals(UiPalette.TEXT, draw(-1).color("100 coins"));
        info("stake:10000L,page:0,pages:1", "Pick a player");
        arrange(960, 540);
        assertEquals(UiPalette.CYAN, draw(-1).color("100 coins"));
        assertEquals(39, view.press(39, 0, false));
        info("stake:7700L,page:0,pages:1", "Pick a player");
        menu.put(42, stack(Items.NAME_TAG, act("other"), "Other amount", "Chosen: 77 coins"));
        arrange(960, 540);
        assertEquals(UiPalette.CYAN, draw(-1).color("77 coins"));
    }

    @ParameterizedTest
    @CsvSource({"'decimals:2,',1000000,'10,000'", "'decimals:0,',10000000,", "'decimals:-1,',1000000,"})
    void aStakeIsShownWholeOrNotAtAll(String decimals, long units, String expected) {
        picker(2);
        menu.put(4, stack(Items.PAPER, "{v:1," + decimals + "game:'picker',stake:0L,page:0,pages:1}", "Pick a player"));
        menu.put(41, stack(Items.GOLD_NUGGET, act("stake:" + units), "An amount in a currency with a long name"));
        Rect box = rect(cell(arrange(480, 270), 41));
        List<String> labels = draw(-1).texts.stream().filter(text -> box.contains(text.area().x(), text.area().y())).map(ViewCanvas.Text::value).toList();
        assertEquals(expected == null ? List.of() : List.of(expected), labels);
    }

    @Test
    void peopleStartAtTheTopLeftAndTheStakesStandAboveTheMainButton() {
        picker(1);
        Rect area = ModalShell.of(960, 540).content();
        MenuLayout layout = arrange(area);
        PageFrame frame = PageFrame.of(area);
        Rect person = rect(cell(layout, 9));
        assertEquals(area.x(), person.x());
        assertEquals(frame.title().bottom() + frame.size().gap, person.y());
        assertEquals(frame.back(), rect(cell(layout, 45)));
        assertEquals(area.right(), rect(cell(layout, 53)).right());
        assertTrue(rect(cell(layout, 36)).bottom() < rect(cell(layout, 53)).y());
    }

    @Test
    void aRequestShowsItsWholePriceOrCannotBeSent() {
        hardPicker();
        arrange(480, 270);
        assertTrue(draw(-1).shows("Ask for 12,345,678.00 coins"), draw(-1).joined());
        assertEquals(53, view.press(53, 0, false));
        arrange(new Rect(0, 0, 220, 150));
        assertFalse(draw(-1).joined().contains("12,345"), draw(-1).joined());
        assertEquals(-1, view.press(53, 0, false));
    }

    @Test
    void sendAndPagesFollowTheServer() {
        picker(2);
        arrange(480, 270);
        assertEquals(UiPalette.DISABLED, draw(-1).color("Pick a player first"));
        assertEquals(-1, view.press(53, 0, false));
        hardPicker();
        menu.remove(50);
        Rect area = ModalShell.of(960, 540).content();
        MenuLayout layout = arrange(area);
        assertEquals(PageFrame.of(area).pager(), layout.pager());
        assertTrue(view.announcement().endsWith("Page 2 of 12"));
        assertEquals(48, view.serverPage(false));
        assertEquals(-1, view.serverPage(true));
        draw(-1);
        assertEquals(53, view.press(53, 0, false));
        assertEquals(48, view.press(48, 0, false));
        assertEquals(-1, view.press(50, 0, false));
    }

    @Test
    void theNarratorHearsNewsAndNotEverySecond() {
        Set<String> heard = new HashSet<>();
        for (int ticks = 800; ticks >= 0; ticks -= 20) {
            lobby("JOINING", ticks, true, false);
            arrange(480, 270);
            heard.add(view.announcement());
        }
        assertEquals(Set.of("A pig race is open", "The pig race starts within 10 seconds"), heard);
        lobby("JOINING", 0, false, false);
        arrange(480, 270);
        assertEquals("Chat invites are off", view.announcement());
        picker(2);
        refused();
        arrange(480, 270);
        assertEquals(LONG_NAME + " does not want invites for games right now.", view.announcement());
    }

    @Test
    void anotherTitleOrInfoItemKeepsTheOrdinaryCards() {
        lobby("IDLE", 0, true, false);
        assertTrue(supported(GamesView.LOBBY));
        assertFalse(supported(GamesView.PICKER));
        assertFalse(view.supports(GamesView.LOBBY, 3, entries(GamesView.LOBBY)));
        for (String tag : List.of("", "1", "{game:'lobby'}", "{v:2,game:'lobby'}", "{v:'1',game:'lobby'}", "{v:1,game:'race'}")) {
            menu.put(4, stack(Items.NETHER_STAR, tag, "Games"));
            assertFalse(supported(GamesView.LOBBY), tag);
        }
    }

    @Test
    void brokenFieldsAreSafe() {
        picker(4);
        info("target:'Jade',stake:'all',page:-1,pages:[]", "Pick a player");
        menu.put(9, stack(Items.PLAYER_HEAD, "{id:5,name:'Jade',act:'player:5'}", "Jade"));
        menu.put(10, stack(Items.PLAYER_HEAD, "{id:'" + id(1) + "',name:'Moss',act:'player:" + id(2) + "'}", "Moss"));
        menu.put(38, stack(Items.GOLD_NUGGET, act("stake:-5"), "Odd"));
        menu.put(39, stack(Items.GOLD_NUGGET, act("stake:99999999999999999999"), "Huge"));
        arrange(480, 270);
        assertFalse(draw(-1).shows("Jade"));
        for (int slot : new int[] {9, 10, 38, 39}) {
            assertEquals(-1, view.press(slot, 0, false));
        }
        assertEquals(40, view.press(40, 0, false));
    }
}
