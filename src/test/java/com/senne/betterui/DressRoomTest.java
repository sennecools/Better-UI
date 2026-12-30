package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.client.StringSplitter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DressRoomTest {
    private static final Rect FULL = new Rect(100, 50, 660, 350);
    private static final List<String> CATEGORIES = List.of("Title", "Badge", "Name gradient", "Trail", "Join message", "Leave message",
            "Death message", "Level up effect");
    private static final int MESSAGES_TAB = 4;
    private static final int TRAIL = 3;
    private static final int JOIN = 4;
    private static final int LEVEL_UP = 7;
    private static final int NOTHING = -1;
    private static final HeaderStats SNAPSHOT = new HeaderStats("", "", "", null, "cherry_leaves", true);
    private static final StringSplitter SPLITTER = new StringSplitter((codePoint, style) -> 6);
    private static final String EQUIPPED = "Equipped - click to unequip";
    private static final String OWNED = "Owned - click to equip";
    private static final String BUY = "Click to buy";
    private static final String CONFIRM = "Click again to confirm";

    private final Map<Integer, MenuEntry> entries = new TreeMap<>();
    private final Map<Integer, ItemStack> stacks = new TreeMap<>();
    private final List<String> spoken = new ArrayList<>();
    private long now = 1000;
    private final DressRoom room = new DressRoom(() -> now, spoken::add);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    @AfterEach
    void forgetTheTrailOfTheSession() {
        EquippedTrail.clear();
    }

    @BeforeEach
    void menu() {
        open(0);
        put(48, "Other players' trails: on", "Click to turn off");
        put(49, "Level up effects: off", "Click to turn on");
        put(50, "XP action bar: on", "Click to turn off");
        put(51, "Challenge boss bar: on", "Click to turn off");
    }

    @Test
    void theFullPanelHasTheAgreedColumns() {
        DressLayout layout = DressLayout.of(FULL, false, false, 9, 4);

        assertEquals(new Rect(100, 50, 230, 350), layout.stage());
        assertEquals(340, layout.tabs().getFirst().x());
        assertEquals(40, layout.tabs().getFirst().width());
        assertEquals(390, layout.search().x());
        assertEquals(760, layout.owned().right());
        assertEquals(3, layout.columns());
        assertEquals(0, layout.maxScroll());
        assertEquals(layout.cards().x(), layout.card(0, 0).x());
        assertEquals(layout.cards().right(), layout.card(2, 0).right());
        assertTrue(layout.action().y() >= layout.stage().bottom() - PlayerStage.RESERVED);
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "480, 260", "407, 210", "300, 190"})
    void nothingOverlapsOrLeavesTheContent(int width, int height) {
        Rect content = new Rect(7, 40, width, height);
        DressLayout layout = DressLayout.of(content, true, true, 36, 4);

        List<Rect> areas = Stream.of(List.of(layout.stage(), layout.options(), layout.search(), layout.owned(), layout.cards(),
                layout.previous(), layout.page(), layout.next()), layout.tabs(), layout.messages()).flatMap(List::stream).toList();
        assertApart(content, areas);
        assertApart(layout.stage(), List.of(layout.action()));
        assertApart(layout.drawer(), Stream.concat(Stream.of(layout.close()), layout.toggles().stream()).toList());
        assertApart(content, List.of(layout.stage(), layout.drawer()));
        Rect wide = new Rect(layout.cards().x(), layout.cards().y(), layout.track().x() - layout.cards().x(), layout.cards().height());
        assertApart(wide, IntStream.range(0, layout.columns()).mapToObj(card -> layout.card(card, 0)).toList());
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 1", "60, 30"})
    void aCollapsedWindowIsHarmless(int width, int height) {
        put(9, "Crown", OWNED);
        room.update(new Rect(0, 0, width, height), List.copyOf(entries.values()), stacks::get, "");

        assertEquals(-1, room.click(0, 0, 1));
        room.scroll(-1);
        room.key(GLFW.GLFW_KEY_RIGHT);
        room.layout().thumb(room.scrolled());
    }

    @Test
    void theLastRowScrollsExactlyToTheBottom() {
        DressLayout layout = DressLayout.of(FULL, false, false, 36, 4);

        assertEquals(layout.cards().bottom(), layout.card(35, layout.maxScroll()).bottom());
        assertEquals(layout.track().bottom(), layout.thumb(layout.maxScroll()).bottom());
        assertEquals(layout.track().y(), layout.thumb(0).y());
        assertEquals(0, layout.scrollAt(layout.track().y()));
        assertEquals(layout.maxScroll(), layout.scrollAt(layout.track().bottom()));
        assertTrue(layout.card(35, 0).x() + layout.card(35, 0).width() < layout.track().x());
    }

    @Test
    void aCardIsOnlyPreviewedAndTheActionCommitsIt() {
        put(9, "Crown", OWNED);
        put(20, "Star", "Price: $50", BUY);
        update("");

        assertEquals(-1, click(card(20)));
        assertEquals(20, room.model().selected().entry().slot());
        assertEquals(20, click(room.layout().action()));
        assertEquals(-1, click(card(9)));
        assertEquals(9, click(room.layout().action()));
    }

    @Test
    void theActionDoesNothingForLockedOrMissingSelections() {
        put(9, "Crown", "Requires level 40");
        update("");

        assertEquals(-1, click(room.layout().action()));
        assertEquals(-1, room.enter());
        click(card(9));
        assertEquals(-1, click(room.layout().action()));
        assertEquals(-1, room.enter());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void otherMouseButtonsNeverReachTheServerOrTheSelection(int button) {
        put(9, "Crown", OWNED);
        update("");

        for (Rect area : List.of(card(9), room.layout().tabs().get(1), room.layout().options(), room.layout().action())) {
            assertEquals(-1, room.click(area.x() + 1, area.y() + 1, button));
        }
        assertNull(room.model().selected());
        assertFalse(room.drawerOpen());
    }

    @Test
    void aPurchaseCanOnlyBeConfirmedAfterTheServerListensAgain() {
        put(9, "Crown", "Price: $50", BUY);
        update("");
        click(card(9));
        assertEquals(9, click(room.layout().action()));

        put(9, "Crown", "Price: $50", CONFIRM);
        update("");
        assertEquals(-1, click(room.layout().action()));
        now += DressRoom.CONFIRM_HOLD - 1;
        update("");
        assertEquals(-1, room.enter());
        now++;
        assertEquals(9, room.enter());
    }

    @Test
    void everyNewConfirmationWaitsAgain() {
        put(9, "Crown", "Price: $50", CONFIRM);
        update("");
        click(card(9));
        now += DressRoom.CONFIRM_HOLD;
        assertEquals(9, room.enter());

        put(9, "Crown", "Price: $50", BUY);
        update("");
        put(9, "Crown", "Price: $50", CONFIRM);
        update("");
        assertEquals(-1, room.enter());
    }

    @Test
    void railTabsSendTheirServerSlotUnlessTheyAreOpen() {
        put(8, "Chat color");
        put(47, "Name plate");
        update("");

        List<Integer> sent = room.layout().tabs().stream().map(this::click).toList();
        assertEquals(List.of(-1, 1, 2, 3, 4, 7, 8, 47), sent);
        assertTrue(room.layout().messages().isEmpty());
    }

    @Test
    void messagesHaveTheirOwnSelector() {
        open(5);
        update("");

        assertEquals(-1, click(room.layout().tabs().get(MESSAGES_TAB)));
        assertEquals(List.of(4, -1, 6), room.layout().messages().stream().map(this::click).toList());
        assertEquals(0, click(room.layout().tabs().getFirst()));
    }

    @Test
    void slotsTheServerDoesNotOfferAreNeverSent() {
        entries.keySet().removeIf(slot -> slot >= 1);
        update("");

        assertEquals(List.of(-1, -1, -1, -1, -1, -1, -1, -1), room.layout().tabs().stream().map(this::click).toList());
        assertEquals(-1, click(room.layout().options()));
        assertFalse(room.drawerOpen());
    }

    @Test
    void pageButtonsExistOnlyWithTheirServerSlot() {
        put(9, "Crown", OWNED);
        put(53, "Next page", "Page 2 / 3");
        update("");
        assertEquals(53, click(room.layout().next()));
        assertEquals(-1, click(room.layout().previous()));

        put(45, "Previous page", "Page 1 / 3");
        put(53, "Next page", "Page 3 / 3");
        update("");
        assertEquals(45, click(room.layout().previous()));
        assertEquals(53, click(room.layout().next()));
    }

    @Test
    void theTogglesLiveInThePopupOnly() {
        put(9, "Crown", OWNED);
        update("");
        assertEquals(-1, click(room.layout().options()));
        assertTrue(room.drawerOpen());

        assertEquals(List.of(48, 49, 50, 51), room.layout().toggles().stream().map(this::click).toList());
        assertTrue(room.drawerOpen());
        assertEquals(-1, click(room.layout().close()));
        assertFalse(room.drawerOpen());
    }

    @Test
    void aClickBesideThePopupOnlyClosesIt() {
        put(9, "Crown", OWNED);
        update("");
        click(room.layout().options());

        assertEquals(-1, click(room.layout().tabs().get(1)));
        assertFalse(room.drawerOpen());
        assertNull(room.model().selected());
        assertEquals(1, click(room.layout().tabs().get(1)));
    }

    @Test
    void escapeClosesOnlyAnOpenPopup() {
        update("");
        assertFalse(room.escape());
        click(room.layout().options());
        assertTrue(room.escape());
        assertFalse(room.drawerOpen());
        assertFalse(room.escape());
    }

    @Test
    void thePopupSurvivesARefreshButBlocksTheActionAndTheWheel() {
        fill(36);
        update("");
        click(card(9));
        click(room.layout().options());
        update("");

        assertTrue(room.drawerOpen());
        assertEquals(-1, room.enter());
        assertTrue(room.scroll(-1));
        assertEquals(0, room.scrolled());
    }

    @Test
    void theWheelScrollsOnlyWhatDoesNotFit() {
        fill(9);
        update("");
        assertFalse(room.scroll(-1));

        fill(36);
        update("");
        assertTrue(room.scroll(-1));
        assertTrue(room.scrolled() > 0);
        room.scroll(-1000);
        assertEquals(room.layout().maxScroll(), room.scrolled());
        room.scroll(1000);
        assertEquals(0, room.scrolled());
    }

    @Test
    void scrollStaysOnARefreshAndResetsOnAnotherView() {
        fill(36);
        update("");
        room.scroll(-3);
        double scrolled = room.scrolled();
        update("");
        assertEquals(scrolled, room.scrolled());

        update("item");
        assertEquals(0, room.scrolled());
        room.scroll(-3);
        open(1);
        update("item");
        assertEquals(0, room.scrolled());
    }

    @Test
    void cardsAreNotClickableOutsideTheirViewport() {
        open(4);
        fill(36);
        update("");
        room.scroll(-1);

        Rect first = room.layout().card(0, room.scrolled());
        assertTrue(first.y() < room.layout().cards().y());
        assertEquals(-1, room.click(first.x() + 1, first.y() + 1, 0));
        assertNull(room.model().selected());
        click(first.intersect(room.layout().cards()));
        assertEquals(9, room.model().selected().entry().slot());
    }

    @Test
    void aClickOnTheTrackJumpsThere() {
        fill(36);
        update("");
        Rect track = room.layout().track();

        assertEquals(-1, room.click(track.x(), track.bottom() - 1, 0));
        assertEquals(room.layout().maxScroll(), room.scrolled());
    }

    @Test
    void arrowsWalkTheCardsAndPreviewThem() {
        fill(8);
        update("");

        assertTrue(room.key(GLFW.GLFW_KEY_DOWN));
        assertEquals(9, selected());
        room.key(GLFW.GLFW_KEY_RIGHT);
        assertEquals(10, selected());
        room.key(GLFW.GLFW_KEY_DOWN);
        assertEquals(13, selected());
        room.key(GLFW.GLFW_KEY_DOWN);
        assertEquals(16, selected());
        room.key(GLFW.GLFW_KEY_RIGHT);
        assertEquals(16, selected());
        room.key(GLFW.GLFW_KEY_UP);
        assertEquals(13, selected());
        assertEquals("Item 13, Owned, Equip", spoken.getLast());
        assertEquals(13, room.enter());
        assertFalse(room.key(GLFW.GLFW_KEY_A));
    }

    @Test
    void arrowsContinueFromAClickedCardAndKeepItInView() {
        fill(36);
        update("");
        click(card(12));
        IntStream.range(0, 9).forEach(step -> room.key(GLFW.GLFW_KEY_DOWN));

        assertEquals(39, selected());
        Rect shown = card(39);
        assertEquals(shown, shown.intersect(room.layout().cards()));
    }

    @Test
    void arrowsReachTheRailAndEnterPressesIt() {
        put(9, "Crown", OWNED);
        update("");
        room.key(GLFW.GLFW_KEY_RIGHT);
        room.key(GLFW.GLFW_KEY_LEFT);
        assertEquals("Title", spoken.getLast());
        assertEquals(-1, room.enter());
        room.key(GLFW.GLFW_KEY_DOWN);
        assertEquals("Badge", spoken.getLast());
        assertEquals(1, room.enter());
        assertEquals(9, selected());
    }

    @Test
    void upAndDownStayInTheGridAndReachThePager() {
        fill(3);
        update("");
        click(card(10));
        room.key(GLFW.GLFW_KEY_DOWN);
        assertEquals(10, room.enter());
        assertTrue(spoken.isEmpty());

        put(53, "Next page", "Page 2 / 2");
        update("");
        click(card(10));
        room.key(GLFW.GLFW_KEY_DOWN);
        assertEquals(53, room.enter());
        room.key(GLFW.GLFW_KEY_UP);
        assertEquals(11, selected());
    }

    @Test
    void thePopupWorksFromTheKeyboard() {
        update("");
        room.key(GLFW.GLFW_KEY_DOWN);
        IntStream.range(0, 6).forEach(step -> room.key(GLFW.GLFW_KEY_DOWN));
        assertEquals("Display options", spoken.getLast());
        assertEquals(-1, room.enter());

        assertTrue(room.drawerOpen());
        assertEquals("Other players' trails: on", spoken.getLast());
        assertEquals(48, room.enter());
        room.key(GLFW.GLFW_KEY_DOWN);
        assertEquals(49, room.enter());
        assertTrue(room.escape());
        assertEquals(-1, room.enter());
        assertTrue(room.drawerOpen());
    }

    @Test
    void searchHidesCardsAndDropsTheirSelection() {
        put(9, "Crown", OWNED);
        put(10, "Star", OWNED);
        update("");
        click(card(9));
        update("star");

        assertEquals(1, room.layout().cardCount());
        assertEquals(-1, room.enter());
        click(room.layout().card(0, 0));
        assertEquals(10, room.enter());
    }

    @Test
    void theTooltipDropsTheServerInstructions() {
        put(9, "Crown", "[King]", "Price: $50", CONFIRM);
        put(10, "Star", "[Star]", EQUIPPED);

        assertEquals(List.of("Crown", "[King]", "Price: $50"), described(9));
        assertEquals(List.of("Star", "[Star]", "Equipped"), described(10));
    }

    @Test
    void theStageShowsThePointedThenTheSelectedThenTheEquippedTrail() {
        open(TRAIL);
        put(9, "Flames", "Particle: minecraft:flame", EQUIPPED);
        put(10, "Hearts", "§7Particle: minecraft:heart", OWNED);
        put(11, "Starlight", "Particle: end_rod", "Requires level 40");
        update("");
        assertEquals("minecraft:flame", room.trail(NOTHING, SNAPSHOT));

        click(card(10));
        assertEquals("minecraft:heart", room.trail(NOTHING, SNAPSHOT));
        assertEquals("minecraft:heart", room.trail(53, SNAPSHOT));
        assertEquals("minecraft:end_rod", room.trail(11, SNAPSHOT));
    }

    @Test
    void theEquippedTrailStaysOnTheOtherTabs() {
        update("");
        assertEquals("minecraft:cherry_leaves", room.trail(NOTHING, SNAPSHOT));

        open(TRAIL);
        put(9, "Flames", "Particle: minecraft:flame", EQUIPPED);
        update("");
        room.trail(NOTHING, SNAPSHOT);
        open(0);
        put(9, "Crown", "[King]", OWNED);
        update("");
        click(card(9));
        assertEquals("minecraft:flame", room.trail(9, SNAPSHOT));
    }

    @Test
    void aSearchThatHidesTheEquippedTrailDoesNotTakeItOff() {
        open(TRAIL);
        put(9, "Flames", "Particle: minecraft:flame", EQUIPPED);
        put(10, "Hearts", "Particle: minecraft:heart", OWNED);
        update("hearts");

        assertEquals("minecraft:flame", room.trail(NOTHING, SNAPSHOT));
    }

    @Test
    void onlyACompletePageProvesThatNoTrailIsEquipped() {
        open(TRAIL);
        update("");
        assertEquals("minecraft:cherry_leaves", room.trail(NOTHING, SNAPSHOT));

        put(9, "Flames", "Particle: minecraft:flame", OWNED);
        put(53, "Next page", "Page 2 / 2");
        update("");
        assertEquals("minecraft:cherry_leaves", room.trail(NOTHING, SNAPSHOT));

        entries.remove(53);
        update("");
        assertEquals("", room.trail(NOTHING, SNAPSHOT));
    }

    @Test
    void takingTheTrailOffIsSeenOnAPageOfMany() {
        open(TRAIL);
        put(9, "Flames", "Particle: minecraft:flame", EQUIPPED);
        put(53, "Next page", "Page 2 / 2");
        update("");
        assertEquals("minecraft:flame", room.trail(NOTHING, SNAPSHOT));

        put(9, "Flames", "Particle: minecraft:flame", OWNED);
        update("");
        update("");
        assertEquals("", room.trail(NOTHING, SNAPSHOT));
    }

    @Test
    void fireworksHaveTheColoursOfTheirSwatches() {
        putEffect(9, 0xFF5555, 0x55FF55);
        put(10, "Quiet", "Sound: minecraft:entity.player.levelup", "No fireworks", OWNED);
        put(11, "Broken");

        assertArrayEquals(new int[]{0xFFFF5555, 0xFF55FF55}, DressRoom.fireworks(stacks.get(9)));
        assertEquals(0, DressRoom.fireworks(stacks.get(10)).length);
        assertEquals(0, DressRoom.fireworks(stacks.get(11)).length);
    }

    @Test
    void everySelectionOfALevelUpEffectFiresOnce() {
        open(LEVEL_UP);
        putEffect(9, 0xFFD700);
        putEffect(10, 0xFF5555, 0x5555FF);
        put(11, "Quiet", "Sound: minecraft:entity.player.levelup", "No fireworks", OWNED);
        update("");
        assertNull(room.burst());

        click(card(9));
        GuiParticles.Burst clicked = room.burst();
        assertNotNull(clicked);
        update("");
        assertSame(clicked, room.burst());

        room.key(GLFW.GLFW_KEY_RIGHT);
        GuiParticles.Burst walked = room.burst();
        assertNotNull(walked);
        assertNotSame(clicked, walked);
        click(card(10));
        assertNotSame(walked, room.burst());

        room.key(GLFW.GLFW_KEY_RIGHT);
        assertEquals(11, selected());
        assertNull(room.burst());
    }

    @Test
    void fireworksEndWithTheirSelectionAndBelongToLevelUpEffects() {
        open(LEVEL_UP);
        putEffect(9, 0xFFD700);
        update("");
        click(card(9));
        update("nothing like it");
        assertNull(room.burst());

        open(0);
        update("");
        click(card(9));
        assertEquals(9, selected());
        assertNull(room.burst());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "480, 260", "407, 210", "300, 190"})
    void aLongMessageIsShownWhole(int width, int height) {
        String message = "SixteenCharsName has descended from the heavens!";
        Rect card = DressLayout.of(new Rect(0, 0, width, height), true, true, 15, 4).card(0, 0);
        List<FormattedText> lines = DressRoom.wrap(SPLITTER, Component.literal(message), DressRoom.textRoom(card), DressRoom.SAMPLE_LINES);

        assertEquals(message, lines.stream().map(FormattedText::getString).collect(Collectors.joining(" ")));
    }

    @Test
    void onlyTextBeyondTheLastLineIsCut() {
        List<FormattedText> lines = DressRoom.wrap(SPLITTER, Component.literal("one two three four five six"), 60, 2);

        assertEquals(List.of("one two", "three f..."), lines.stream().map(FormattedText::getString).toList());
        assertTrue(lines.stream().allMatch(line -> SPLITTER.stringWidth(line) <= 60));
    }

    @ParameterizedTest
    @CsvSource({
            "0, Novice, Novice, true", "0, Novice, §6Novice, true", "1, Star, Star, true",
            "0, Novice, The Novice, false", "1, Star, ✦, false",
            "2, Alex, Alex, false", "3, Flame, Flame, false", "4, Storm, Storm, false", "7, Classic, Classic, false"
    })
    void onlyTitlesAndBadgesThatReadLikeTheirNameAreDrawnOnce(int category, String name, String sample, boolean once) {
        put(9, name, sample, OWNED);

        assertEquals(once, DressRoom.samplesItsName(category, entries.get(9)));
    }

    @Test
    void aCardWithoutAPreviewKeepsItsName() {
        put(9, "Novice");

        assertFalse(DressRoom.samplesItsName(0, entries.get(9)));
    }

    @Test
    void messagesAreReadOutInFull() {
        open(JOIN);
        put(9, "Storm", "Alex rode in on the storm", OWNED);
        update("");
        room.key(GLFW.GLFW_KEY_DOWN);

        assertEquals("Storm, Alex rode in on the storm, Owned, Equip", spoken.getLast());
        assertTrue(described(9).contains("Alex rode in on the storm"));
    }

    private List<String> described(int slot) {
        return DressRoom.describe(stacks.get(slot)).stream().map(Component::getString).toList();
    }

    private int selected() {
        return room.model().selected().entry().slot();
    }

    private Rect card(int slot) {
        List<WardrobeModel.Item> items = room.model().items();
        int index = IntStream.range(0, items.size()).filter(i -> items.get(i).entry().slot() == slot).findFirst().orElseThrow();
        return room.layout().card(index, room.scrolled());
    }

    private int click(Rect area) {
        return room.click(area.x() + area.width() / 2.0, area.y() + area.height() / 2.0, 0);
    }

    private void open(int category) {
        for (int slot = 0; slot < CATEGORIES.size(); slot++) {
            put(slot, CATEGORIES.get(slot));
        }
        stacks.get(category).set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
    }

    private void fill(int count) {
        IntStream.range(9, 9 + count).forEach(slot -> put(slot, "Item " + slot, OWNED));
    }

    private void putEffect(int slot, int... colors) {
        MutableComponent fireworks = Component.empty().append(Component.literal("Fireworks: ").withColor(0xAAAAAA));
        IntStream.of(colors).forEach(color -> fireworks.append(Component.literal("█").withColor(color)));
        put(slot, "Effect " + slot, List.of(Component.literal("Sound: minecraft:entity.player.levelup"), fireworks, Component.literal(OWNED)));
    }

    private void put(int slot, String name, String... lore) {
        put(slot, name, Stream.of(lore).<Component>map(Component::literal).toList());
    }

    private void put(int slot, String name, List<Component> lore) {
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        stacks.put(slot, stack);
        entries.put(slot, new MenuEntry(slot, name, lore.stream().map(Component::getString).collect(Collectors.joining("\n")),
                MenuKind.Role.CARD));
    }

    private void update(String query) {
        room.update(FULL, List.copyOf(entries.values()), stacks::get, query);
    }

    private static void assertApart(Rect outer, List<Rect> areas) {
        for (int i = 0; i < areas.size(); i++) {
            Rect area = areas.get(i);
            assertTrue(area.width() > 0 && area.height() > 0, "empty " + area);
            assertEquals(area, area.intersect(outer), "outside " + outer);
            for (Rect other : areas.subList(i + 1, areas.size())) {
                Rect shared = area.intersect(other);
                assertTrue(shared.width() == 0 || shared.height() == 0, area + " covers " + other);
            }
        }
    }
}
