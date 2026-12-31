package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RtpViewTest {
    private static final Rect LARGE = new Rect(30, 40, 660, 350);
    private static final String READY = "Balance: $500\nLevel: 4\nReady to teleport";
    private static final String PAID = "Price: $250\nCooldown: 5m\nClick to teleport";
    private static final String FREE = "Price: free\nCooldown: none\nClick to teleport";
    private static final int RANDOM = 20;
    private static final int PREVIOUS = 48;
    private static final int NEXT = 50;
    private static final int NOTHING = -1;

    /** Every look at the clock is later by this much: enough to settle a question, unless a test clicks faster. */
    private long step = RtpView.SETTLE_MILLIS;
    private long now;
    private final RtpView view = new RtpView(() -> "minecraft:the_nether", () -> now += step);

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    /** Does what the menu screen does around a view: it asks for page 0 after a sent control and keeps the page it gets back. */
    private final class Host {
        private final Rect area;
        private final List<Integer> sent = new ArrayList<>();
        private List<MenuEntry> entries;
        private String query = "";
        private int page;
        private int selected = NOTHING;
        private MenuLayout layout;

        private Host(Rect area, List<MenuEntry> entries) {
            this.area = area;
            receive(entries);
        }

        private void receive(List<MenuEntry> entries) {
            this.entries = entries;
            view.reset();
            arrange();
        }

        private void arrange() {
            layout = view.arrange(area, entries, query, page);
            page = layout.page();
            if (cell(layout, selected) == null) {
                selected = NOTHING;
            }
        }

        private void show(int target) {
            page = target;
            view.reset();
            arrange();
        }

        /** Page up, page down and the wheel. */
        private void turn(int step) {
            int target = Math.clamp(page + step, 0, layout.pages() - 1);
            if (target != page) {
                show(target);
            }
        }

        private void type(String value) {
            query = value;
            show(0);
        }

        /** An arrow of the strip: the pages here first, then the slot of the server. */
        private void arrowTo(boolean next) {
            int target = page + (next ? 1 : -1);
            if (target >= 0 && target < layout.pages()) {
                show(target);
            } else {
                send(view.serverPage(next));
            }
        }

        private void click(int id) {
            assertNotNull(cell(layout, id), "no cell for " + id + " in " + layout);
            send(id);
        }

        private void send(int id) {
            int slot = view.press(id, 0, false);
            arrange();
            if (slot == NOTHING) {
                return;
            }
            int kept = id < MenuView.FIRST_VIRTUAL ? NOTHING : selected;
            selected = NOTHING;
            sent.add(slot);
            if (entries.stream().anyMatch(entry -> entry.slot() == slot && entry.role() != MenuKind.Role.CARD)) {
                show(0);
            }
            selected = cell(layout, kept) == null ? NOTHING : kept;
        }

        /** The cell at this point of the window; the first one wins. */
        private int at(int x, int y) {
            return layout.cells().stream().filter(cell -> x >= cell.x() && x < cell.x() + cell.width()
                    && y >= cell.y() && y < cell.y() + cell.height()).map(MenuLayout.Cell::slot).findFirst().orElse(NOTHING);
        }

        /** An arrow key, scored as in {@link NativeMenuScreen}. */
        private void arrow(int stepX, int stepY) {
            List<MenuLayout.Cell> stops = layout.cells().stream().filter(cell -> view.focusable(cell.slot())).toList();
            MenuLayout.Cell from = cell(layout, selected);
            if (from == null) {
                selected = stops.stream().filter(cell -> cell.slot() < MenuView.FIRST_VIRTUAL).findFirst().orElse(stops.getFirst()).slot();
                return;
            }
            int bestCost = Integer.MAX_VALUE;
            for (MenuLayout.Cell cell : stops) {
                int dx = cell.x() + cell.width() / 2 - from.x() - from.width() / 2;
                int dy = cell.y() + cell.height() / 2 - from.y() - from.height() / 2;
                int forward = dx * stepX + dy * stepY;
                int cost = forward + 3 * (Math.abs(dx * stepY) + Math.abs(dy * stepX));
                if (forward > 0 && cost < bestCost) {
                    bestCost = cost;
                    selected = cell.slot();
                }
            }
        }

        private void enter() {
            click(selected);
        }

        /** Everything the arrow keys can get to from here. */
        private Set<Integer> reachable(int start) {
            Set<Integer> reached = new LinkedHashSet<>(Set.of(start));
            List<Integer> open = new ArrayList<>(reached);
            while (!open.isEmpty()) {
                int from = open.removeLast();
                for (int[] step : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
                    selected = from;
                    arrow(step[0], step[1]);
                    if (reached.add(selected)) {
                        open.add(selected);
                    }
                }
            }
            return reached;
        }

        private void walkToTheLastLocalPage() {
            show(layout.pages() - 1);
        }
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
    void aPaidRandomTeleportIsForwardedOnlyByItsConfirmButton() {
        List<MenuEntry> hub = hub(READY, PAID);
        assertNull(cell(arrange(LARGE, hub), RtpView.CONFIRM));
        assertEquals(NOTHING, view.press(RANDOM, 0, false));
        assertNotNull(cell(arrange(LARGE, hub), RtpView.CONFIRM));
        assertEquals(RANDOM, view.press(RtpView.CONFIRM, 0, false));
        assertEquals(NOTHING, view.press(RtpView.CONFIRM, 0, false), "one confirmation pays once");
        assertNull(cell(arrange(LARGE, hub), RtpView.CONFIRM));
    }

    @Test
    void aRefusedTeleportHasToBeConfirmedAgain() {
        for (List<MenuEntry> menu : List.of(hub(READY, PAID), picker(3, PAID))) {
            Host host = new Host(LARGE, menu);
            int button = menu.getFirst().slot() == 4 ? RANDOM : RtpView.TELEPORT;
            host.click(button);
            host.click(RtpView.CONFIRM);
            assertEquals(1, host.sent.size());
            // The server keeps the menu open and changes nothing in it.
            host.receive(menu);
            assertUnconfirmed(host.layout);
            host.click(button);
            assertEquals(1, host.sent.size(), "a refusal is no permission to pay the next time");
        }
    }

    @Test
    void theFirstDestinationIsShownAndNothingIsSentForIt() {
        List<MenuEntry> picker = picker(9, PAID);
        assertNotNull(cell(arrange(LARGE, picker), RtpView.TELEPORT));
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
        assertNotNull(cell(arrange(LARGE, picker), RtpView.CONFIRM));
        assertEquals(0, view.press(RtpView.CONFIRM, 0, false));
    }

    @Test
    void aPaidDestinationIsSelectedThenOfferedThenConfirmed() {
        List<MenuEntry> picker = picker(9, PAID);
        arrange(LARGE, picker);
        assertEquals(NOTHING, view.press(7, 0, false));
        assertNull(cell(arrange(LARGE, picker), RtpView.CONFIRM));
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
        assertNotNull(cell(arrange(LARGE, picker), RtpView.CONFIRM));
        assertEquals(7, view.press(RtpView.CONFIRM, 0, false));
    }

    @Test
    void aFreeTeleportThatWasChosenNeedsNoConfirmation() {
        arrange(LARGE, hub(READY, FREE));
        assertEquals(RANDOM, view.press(RANDOM, 0, false));

        List<MenuEntry> picker = picker(3, FREE);
        arrange(LARGE, picker);
        assertEquals(NOTHING, view.press(1, 0, false), "selecting never teleports");
        arrange(LARGE, picker);
        assertEquals(1, view.press(RtpView.TELEPORT, 0, false));
    }

    @Test
    void aFreePreviewThatNobodyChoseIsConfirmed() {
        Host host = new Host(LARGE, picker(9, FREE));
        host.click(RtpView.TELEPORT);
        assertEquals(List.of(), host.sent);
        host.click(RtpView.CANCEL);
        assertUnconfirmed(host.layout);
        host.click(RtpView.TELEPORT);
        host.click(RtpView.CONFIRM);
        assertEquals(List.of(0), host.sent);
        host.click(RtpView.TELEPORT);
        assertEquals(List.of(0), host.sent, "confirming once does not choose it");

        host.click(0);
        assertUnconfirmed(host.layout);
        host.click(RtpView.TELEPORT);
        assertEquals(List.of(0, 0), host.sent, "the same card, but now chosen");
    }

    @Test
    void theSecondPressOfADoubleClickOnStructuresNeverTeleports() {
        int x = 535;
        int y = 294;
        List<MenuEntry> structures = picker(9, FREE);
        Host host = new Host(new Rect(0, 0, 660, 350), structures);
        host.click(0);
        host.click(45);
        host.receive(hub(READY, FREE));
        assertEquals(24, host.at(x, y));
        host.click(host.at(x, y));
        assertEquals(List.of(45, 24), host.sent);

        host.receive(structures);
        assertEquals(RtpView.TELEPORT, host.at(x, y), "the big button is under the pointer now");
        step = RtpView.SETTLE_MILLIS - 1;
        for (int press = 0; press < 3; press++) {
            host.click(host.at(x, y));
            assertEquals(List.of(45, 24), host.sent, "the earlier choice of the same slot is forgotten");
            assertEquals(RtpView.CONFIRM, host.at(x, y));
        }
        step = RtpView.SETTLE_MILLIS;
        host.click(RtpView.CONFIRM);
        assertEquals(List.of(45, 24, 0), host.sent);
    }

    @Test
    void aChoiceStaysAChoiceOnAnotherLocalPage() {
        Host host = new Host(LARGE, picker(45, FREE));
        host.click(3);
        host.arrowTo(true);
        host.click(RtpView.TELEPORT);
        assertEquals(List.of(3), host.sent);
    }

    @Test
    void aNamesakeFromAnotherModIsNotTheChoice() {
        List<MenuEntry> before = new ArrayList<>(picker(3, FREE));
        before.set(1, card(1, "Village", "Structure from Minecraft\n" + FREE));
        List<MenuEntry> after = new ArrayList<>(before);
        after.set(1, card(1, "Village", "Structure from Towns\n" + FREE));
        Host host = new Host(LARGE, before);
        host.click(1);
        host.receive(after);
        host.click(RtpView.TELEPORT);
        assertEquals(List.of(), host.sent);
    }

    @ParameterizedTest
    @ValueSource(ints = {45, PREVIOUS, NEXT, 52})
    void leavingTheListForgetsThatItWasChosen(int link) {
        List<MenuEntry> picker = picker(3, FREE);
        Host host = new Host(LARGE, picker);
        host.click(1);
        host.send(link);
        host.receive(picker);
        host.click(RtpView.TELEPORT);
        assertEquals(List.of(link), host.sent);
        host.click(RtpView.CONFIRM);
        assertEquals(List.of(link, 1), host.sent);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Click to teleport", "Price: $0\nClick to teleport", "Price: free trial\nClick to teleport"})
    void aPriceThatIsNotClearlyFreeIsConfirmed(String lore) {
        arrange(LARGE, hub(READY, lore));
        assertEquals(NOTHING, view.press(RANDOM, 0, false));
        assertNotNull(cell(arrange(LARGE, hub(READY, lore)), RtpView.CONFIRM));

        List<MenuEntry> picker = picker(3, lore);
        arrange(LARGE, picker);
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
        assertNotNull(cell(arrange(LARGE, picker), RtpView.CONFIRM));
    }

    @Test
    void clickingOnInTheSameSpotNeverPays() {
        for (List<MenuEntry> menu : List.of(hub(READY, PAID), picker(9, PAID))) {
            int teleport = menu.getFirst().slot() == 4 ? RANDOM : RtpView.TELEPORT;
            for (int part : new int[]{1, 5, 9}) {
                Host host = new Host(LARGE, menu);
                Rect button = box(host.layout, teleport);
                int x = button.x() + button.width() * part / 10;
                int y = button.y() + button.height() / 2;
                step = RtpView.SETTLE_MILLIS - 1;
                for (int press = 0; press < 5; press++) {
                    host.click(host.at(x, y));
                    assertEquals(List.of(), host.sent);
                    assertNotNull(cell(host.layout, RtpView.CONFIRM), "a fast press answers nothing");
                    assertNull(cell(host.layout, teleport), "the answers replace the button");
                }
                step = RtpView.SETTLE_MILLIS;
                host.click(RtpView.CONFIRM);
                assertEquals(1, host.sent.size(), "after a moment the same button pays");
            }
        }
        List<MenuEntry> picker = picker(9, PAID);
        for (int press = 0; press < 5; press++) {
            arrange(LARGE, picker);
            assertEquals(NOTHING, view.press(7, 0, false));
            assertUnconfirmed(arrange(LARGE, picker));
        }
    }

    @Test
    void aPriceThatDoesNotFitIsNeverPaid() {
        List<MenuEntry> dear = picker(9, PAID.replace("$250", "$12,345,678.90"));
        Rect small = new Rect(0, 0, 244, 150);
        arrange(small, dear);
        assertFalse(draw().joined().contains("12,345"));
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
        assertUnconfirmed(arrange(small, dear));
        assertTrue(view.describe(RtpView.TELEPORT, slot -> ItemStack.EMPTY).contains("Price: $12,345,678.90"));

        arrange(LARGE, dear);
        view.press(RtpView.TELEPORT, 0, false);
        assertNull(cell(arrange(LARGE, dear), RtpView.CONFIRM), "only the next frame shows that it fits");
        draw();
        view.press(RtpView.TELEPORT, 0, false);
        assertNotNull(cell(arrange(LARGE, dear), RtpView.CONFIRM));
    }

    @ParameterizedTest
    @CsvSource({"0, true", "1, false", "1, true", "2, false", "-1, false", "8, true"})
    void onlyAPlainLeftClickSelectsArmsOrConfirms(int button, boolean shift) {
        List<MenuEntry> hub = hub(READY, PAID);
        arrange(LARGE, hub);
        assertEquals(NOTHING, view.press(RANDOM, button, shift));
        assertNull(cell(arrange(LARGE, hub), RtpView.CONFIRM));
        view.press(RANDOM, 0, false);
        arrange(LARGE, hub);
        assertEquals(NOTHING, view.press(RtpView.CONFIRM, button, shift));

        arrange(LARGE, hub(READY, FREE));
        assertEquals(NOTHING, view.press(RANDOM, button, shift));

        List<MenuEntry> picker = picker(9, FREE);
        arrange(LARGE, picker);
        assertEquals(NOTHING, view.press(3, button, shift));
        arrange(LARGE, picker);
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, button, shift));
        assertUnconfirmed(arrange(LARGE, picker));
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
        arrange(LARGE, picker);
        assertEquals(0, view.press(RtpView.CONFIRM, 0, false), "the first one is still previewed");
    }

    @Test
    void anyChangeOfTheHubDropsTheConfirmation() {
        String dearer = PAID.replace("$250", "$900");
        for (List<MenuEntry> changed : List.of(hub(READY, dearer), hub(READY.replace("$500", "$100"), PAID),
                hub("Ready in 1m 5s", PAID), picker(9, PAID), List.<MenuEntry>of())) {
            arrange(LARGE, hub(READY, PAID));
            view.press(RANDOM, 0, false);
            assertNotNull(cell(arrange(LARGE, hub(READY, PAID)), RtpView.CONFIRM));
            assertUnconfirmed(arrange(LARGE, changed));
        }
    }

    @Test
    void anyChangeOfThePickerDropsTheConfirmation() {
        armPicker();
        assertUnconfirmed(arrange(LARGE, picker(9, PAID.replace("$250", "$900"))));

        armPicker();
        assertUnconfirmed(view.arrange(LARGE, picker(9, PAID), "biome", 0));

        armPicker();
        view.press(8, 0, false);
        assertUnconfirmed(arrange(LARGE, picker(9, PAID)));

        armPicker();
        view.press(RtpView.CANCEL, 0, false);
        assertUnconfirmed(arrange(LARGE, picker(9, PAID)));

        armPicker();
        assertUnconfirmed(arrange(LARGE, hub(READY, PAID)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void turningALocalPageDropsTheConfirmationAndSendsNothing(boolean arrow) {
        Host host = new Host(LARGE, picker(45, PAID));
        host.click(2);
        host.click(RtpView.TELEPORT);
        assertNotNull(cell(host.layout, RtpView.CONFIRM));
        if (arrow) {
            host.arrowTo(true);
        } else {
            host.turn(1);
        }
        assertEquals(1, host.page);
        assertUnconfirmed(host.layout);
        assertNotNull(cell(host.layout, RtpView.TELEPORT));
        assertEquals(List.of(), host.sent);
    }

    @Test
    void resetDropsTheConfirmationBeforeTheNextArrange() {
        armPicker();
        view.reset();
        assertEquals(NOTHING, view.press(RtpView.CONFIRM, 0, false));
        assertUnconfirmed(arrange(LARGE, picker(9, PAID)));
    }

    @Test
    void anotherDestinationInTheSameSlotIsNeverTheChoice() {
        List<MenuEntry> picker = picker(9, FREE);
        arrange(LARGE, picker);
        view.press(7, 0, false);
        arrange(LARGE, picker);
        List<MenuEntry> replaced = new ArrayList<>(picker);
        replaced.set(7, card(7, "Other Biome", "Biome from Minecraft\n" + FREE));
        arrange(LARGE, replaced);
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
        arrange(LARGE, replaced);
        assertEquals(0, view.press(RtpView.CONFIRM, 0, false));

        Host host = new Host(LARGE, picker);
        host.click(7);
        host.type("biome 5");
        host.click(RtpView.TELEPORT);
        host.type("");
        assertUnconfirmed(host.layout);
        host.click(RtpView.TELEPORT);
        assertEquals(List.of(), host.sent, "a choice that is filtered out is gone");
        host.click(RtpView.CONFIRM);
        assertEquals(List.of(5), host.sent);
    }

    @Test
    void aNewPriceKeepsTheChoiceButNotItsConfirmation() {
        armPicker();
        List<MenuEntry> dearer = picker(9, PAID.replace("$250", "$900"));
        assertUnconfirmed(arrange(LARGE, dearer));
        assertEquals(NOTHING, view.press(RtpView.TELEPORT, 0, false));
        arrange(LARGE, dearer);
        assertTrue(view.describe(RtpView.CONFIRM, slot -> ItemStack.EMPTY).getFirst().contains("$900"));
        assertEquals(7, view.press(RtpView.CONFIRM, 0, false));
        arrange(LARGE, picker(9, FREE));
        assertEquals(7, view.press(RtpView.TELEPORT, 0, false));
    }

    @Test
    void randomTeleportCannotBePressedWhileItIsUnavailable() {
        for (String terms : List.of(FREE, PAID)) {
            arrange(LARGE, hub("Ready in 1m 5s", terms));
            assertEquals(NOTHING, view.press(RANDOM, 0, false));
            assertUnconfirmed(arrange(LARGE, hub("Ready in 1m 5s", terms)));
        }
        List<MenuEntry> disabled = new ArrayList<>(hub(READY, FREE));
        disabled.set(1, card(RANDOM, "Random teleport disabled", ""));
        arrange(LARGE, disabled);
        assertEquals(NOTHING, view.press(RANDOM, 0, false));
        assertUnconfirmed(arrange(LARGE, disabled));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void serverControlsAreForwardedUnchanged(int button) {
        for (int slot : new int[]{22, 24, 40}) {
            arrange(LARGE, hub(READY, PAID));
            assertEquals(slot, view.press(slot, button, false));
            assertEquals(NOTHING, view.press(slot, button, true));
        }
        for (int slot : new int[]{45, PREVIOUS, NEXT, 52}) {
            arrange(LARGE, picker(9, PAID));
            assertEquals(slot, view.press(slot, button, false));
            assertEquals(NOTHING, view.press(slot, button, true));
        }
        for (int slot : new int[]{49, 53}) {
            assertNull(cell(arrange(LARGE, picker(9, PAID)), slot));
            assertEquals(NOTHING, view.press(slot, button, false), "the page label and Close are no buttons");
        }
    }

    @Test
    void missingControlsAreNeitherShownNorForwarded() {
        List<MenuEntry> single = without(picker(3, PAID), 46, PREVIOUS, NEXT, 52);
        MenuLayout layout = arrange(LARGE, single);
        for (int slot : new int[]{46, PREVIOUS, NEXT, 52}) {
            assertNull(cell(layout, slot));
            assertEquals(NOTHING, view.press(slot, 0, false));
        }
        assertNull(layout.pager(), "one page has no arrows");
        assertEquals(cell(arrange(LARGE, picker(45, PAID)), 45), cell(layout, 45));
    }

    @Test
    void aHalfUpdatedMenuOffersNothing() {
        List<MenuEntry> half = List.of(card(RANDOM, "Badlands", PAID), card(22, "Beach", PAID), card(24, "Structures", ""));
        assertEquals(List.of(), arrange(LARGE, half).cells());
        assertNull(view.searchFrame());
        for (int slot : new int[]{RANDOM, 22, 24, 45, RtpView.TELEPORT, RtpView.CONFIRM, NEXT}) {
            assertEquals(NOTHING, view.press(slot, 0, false));
        }
        assertEquals(List.of(), view.describe(RANDOM, slot -> ItemStack.EMPTY));
        assertEquals(List.of(), draw().texts);
    }

    @Test
    void anEmptyListShowsItsNoticeWithoutOfferingIt() {
        List<MenuEntry> empty = new ArrayList<>(picker(0, PAID));
        empty.add(card(22, "Nothing to show", ""));
        assertNotNull(cell(arrange(LARGE, empty), 22));
        assertEquals(NOTHING, view.press(22, 0, false));
        assertNull(cell(arrange(LARGE, empty), RtpView.TELEPORT));
        assertTrue(draw().joined().contains("Nothing to show"));
    }

    @Test
    void theSearchFieldIsOnlyInThePicker() {
        arrange(LARGE, hub(READY, PAID));
        assertNull(view.searchFrame());
        arrange(LARGE, picker(9, PAID));
        assertNotNull(view.searchFrame());
        arrange(LARGE, hub(READY, PAID));
        assertNull(view.searchFrame());
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "300, 208"})
    void everyDestinationIsReachableAndSendsItsOwnSlot(int width, int height) {
        for (int count : new int[]{1, 13, 45}) {
            Host host = new Host(new Rect(17, 23, width, height), picker(count, PAID));
            Set<Integer> reached = new LinkedHashSet<>();
            for (boolean last = false; !last; ) {
                List<Integer> shown = destinations(host.layout);
                for (int slot : shown) {
                    host.click(slot);
                    host.click(RtpView.TELEPORT);
                    host.sent.clear();
                    host.click(RtpView.CONFIRM);
                    assertEquals(List.of(slot), host.sent);
                }
                reached.addAll(shown);
                last = host.page == host.layout.pages() - 1;
                if (!last) {
                    host.sent.clear();
                    host.arrowTo(true);
                    assertEquals(List.of(), host.sent);
                }
            }
            assertEquals(IntStream.range(0, count).boxed().toList(), List.copyOf(reached));
        }
    }

    @Test
    void theStripTurnsTheseCardsBeforeItAsksTheServer() {
        Host host = new Host(LARGE, picker(45, PAID));
        assertEquals(List.of(NEXT, PREVIOUS), List.of(view.serverPage(true), view.serverPage(false)));
        assertEquals(PageFrame.of(LARGE).pager(), host.layout.pager());
        int last = host.layout.pages() - 1;
        assertTrue(last > 1, "45 destinations take several pages");
        for (int page = 1; page <= last; page++) {
            host.arrowTo(true);
            assertEquals(page, host.page);
        }
        for (int page = last - 1; page >= 0; page--) {
            host.arrowTo(false);
            assertEquals(page, host.page);
        }
        assertEquals(List.of(), host.sent);
        host.arrowTo(false);
        assertEquals(List.of(PREVIOUS), host.sent);

        arrange(LARGE, without(picker(3, PAID), PREVIOUS));
        assertEquals(List.of(NEXT, NOTHING), List.of(view.serverPage(true), view.serverPage(false)));
        assertNotNull(arrange(LARGE, picker(3, PAID)).pager(), "one page here, but the server has more");
        arrange(LARGE, hub(READY, PAID));
        assertEquals(NOTHING, view.serverPage(true));
    }

    @Test
    void theSearchItemOfThePickerIsLeftToItsField() {
        Host host = new Host(LARGE, picker(45, PAID));
        for (int page = 0; page < host.layout.pages(); page++) {
            host.show(page);
            assertNull(cell(host.layout, 46));
            assertEquals(NOTHING, view.press(46, 0, false));
            assertEquals(NOTHING, view.press(46, 1, false));
            assertNotNull(view.searchFrame());
        }
    }

    @Test
    void whileThePickerAsksOnlyItsAnswersTakeTheArrowKeys() {
        List<MenuEntry> picker = picker(45, PAID);
        assertTrue(arrange(LARGE, picker).cells().stream().allMatch(cell -> view.focusable(cell.slot())));
        view.press(RtpView.TELEPORT, 0, false);
        assertEquals(List.of(RtpView.CANCEL, RtpView.CONFIRM), arrange(LARGE, picker).cells().stream().map(MenuLayout.Cell::slot)
                .filter(view::focusable).toList(), "the first arrow key does not stop at the payment");
    }

    @ParameterizedTest
    @CsvSource({"660, 350, 1", "524, 238, 1", "460, 220, 1", "364, 172, 1", "300, 208, 3", "300, 160, 3"})
    void rightFromTheLastColumnReachesTeleport(int width, int height, int most) {
        Host host = new Host(new Rect(17, 23, width, height), picker(45, PAID));
        int edge = destinations(host.layout).stream().mapToInt(slot -> box(host.layout, slot).x()).max().orElseThrow();
        for (int slot : destinations(host.layout).stream().filter(slot -> box(host.layout, slot).x() == edge).toList()) {
            host.selected = slot;
            for (int press = 0; press < most && host.selected != RtpView.TELEPORT; press++) {
                host.arrow(1, 0);
            }
            assertEquals(RtpView.TELEPORT, host.selected, "from card " + slot);
        }
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "460, 220", "364, 172", "300, 208", "300, 160"})
    void whileTheHubAsksTheArrowKeysStayWithTheQuestion(int width, int height) {
        Host host = new Host(new Rect(17, 23, width, height), hub(READY, PAID));
        assertEquals(Set.of(RANDOM, 22, 24, 40), host.reachable(RANDOM));
        host.selected = NOTHING;
        host.arrow(0, 1);
        assertEquals(RANDOM, host.selected);
        host.enter();
        assertEquals(NOTHING, host.selected, "Enter alone never pays");
        assertNotNull(cell(host.layout, RtpView.CONFIRM));
        host.arrow(1, 0);
        assertEquals(RtpView.CANCEL, host.selected, "the first arrow does not stop at the payment");
        assertEquals(Set.of(RtpView.CONFIRM, RtpView.CANCEL), host.reachable(RtpView.CANCEL));
        host.selected = RtpView.CANCEL;
        host.enter();
        assertUnconfirmed(host.layout);
        assertEquals(List.of(), host.sent);
        assertEquals(Set.of(RANDOM, 22, 24, 40), host.reachable(RANDOM));

        host.selected = RANDOM;
        host.enter();
        host.selected = RtpView.CONFIRM;
        host.enter();
        assertEquals(List.of(RANDOM), host.sent);
    }

    @Test
    void fortySixDestinationsAreWalkedForwardAndBackOverTwoServerPages() {
        List<MenuEntry> first = without(serverPage(0, 45, "Page 1 of 2"), PREVIOUS);
        List<MenuEntry> second = without(serverPage(45, 1, "Page 2 of 2"), NEXT);
        Host host = new Host(LARGE, first);
        assertEquals(NOTHING, view.serverPage(false));
        host.walkToTheLastLocalPage();
        int last = host.page;
        List<Integer> shown = destinations(host.layout);

        host.arrowTo(true);
        assertEquals(List.of(NEXT), host.sent);
        assertEquals(last, host.page, "the old page stays until the server answers");
        assertEquals(shown, destinations(host.layout));

        host.receive(second);
        assertEquals(0, host.page);
        assertEquals(List.of(0), destinations(host.layout));
        assertEquals(1, host.layout.pages());
        assertEquals(NOTHING, view.serverPage(true));
        host.sent.clear();
        host.click(RtpView.TELEPORT);
        host.click(RtpView.CONFIRM);
        assertEquals(List.of(0), host.sent, "number 46 is slot 0 of its own page");

        host.sent.clear();
        host.arrowTo(false);
        assertEquals(List.of(PREVIOUS), host.sent);
        host.receive(first);
        assertEquals(last, host.page, "going back continues at the last cards");
        assertEquals(shown, destinations(host.layout));
        host.arrowTo(false);
        assertEquals(last - 1, host.page, "and only once");
        host.receive(first);
        assertEquals(last - 1, host.page);
    }

    @Test
    void aPageThatArrivesInPartsOpensOnceItsLabelIsThere() {
        List<MenuEntry> second = serverPage(45, 45, "Page 2 of 3");
        List<MenuEntry> first = serverPage(0, 45, "Page 1 of 3");
        Host host = new Host(LARGE, second);
        host.send(PREVIOUS);
        List<MenuEntry> half = new ArrayList<>(second);
        half.subList(0, 45).clear();
        half.addAll(0, first.subList(0, 45));
        host.receive(half);
        assertEquals(0, host.page);
        host.receive(first);
        assertEquals(host.layout.pages() - 1, host.page);

        host.send(NEXT);
        half = new ArrayList<>(first);
        half.subList(0, 45).clear();
        half.addAll(0, second.subList(0, 45));
        host.receive(half);
        host.receive(second);
        assertEquals(0, host.page);
    }

    @Test
    void aPageTurnThatTheServerIgnoresLeavesEverythingUsable() {
        List<MenuEntry> picker = picker(45, PAID);
        Host host = new Host(LARGE, picker);
        host.walkToTheLastLocalPage();
        int last = host.page;
        host.send(NEXT);
        host.receive(picker);
        assertEquals(last, host.page);
        host.turn(-1);
        assertEquals(last - 1, host.page);
        while (host.page > 0) {
            host.turn(-1);
        }
        host.send(PREVIOUS);
        host.receive(picker);
        host.arrowTo(true);
        assertEquals(1, host.page);
        List<MenuEntry> other = new ArrayList<>(picker);
        other.replaceAll(entry -> entry.slot() == 49 ? new MenuEntry(49, "Page 1 of 3", "", entry.role()) : entry);
        host.receive(other);
        assertEquals(1, host.page, "a turn that was given up does not move a later page");
    }

    @Test
    void typingWhileThePageIsOnItsWayStartsAtTheFirstMatch() {
        Host host = new Host(LARGE, picker(45, PAID));
        host.walkToTheLastLocalPage();
        host.send(NEXT);
        host.type("biome");
        assertEquals(0, host.page);
        assertEquals(0, destinations(host.layout).getFirst());
    }

    @Test
    void thePageKeysOfTheMenuTurnLocalPagesAndStopAtTheEnds() {
        Host host = new Host(LARGE, picker(45, PAID));
        host.turn(-1);
        assertEquals(0, host.page);
        for (int i = 0; i < 20; i++) {
            host.turn(1);
        }
        assertEquals(host.layout.pages() - 1, host.page);
        assertEquals(List.of(), host.sent, "a scroll wheel never clicks for the player");
    }

    @Test
    void openingAnotherListStartsAtItsFirstPage() {
        Host host = new Host(LARGE, picker(45, PAID));
        host.send(PREVIOUS);
        host.receive(hub(READY, PAID));
        List<MenuEntry> other = new ArrayList<>(picker(45, PAID));
        other.replaceAll(entry -> entry.slot() == 49 ? new MenuEntry(49, "Page 1 of 1", "", entry.role()) : entry);
        host.receive(other);
        assertEquals(0, host.page);
    }

    @ParameterizedTest
    @CsvSource({"660, 350", "524, 238", "364, 172", "300, 208"})
    void nothingOverlapsAndEveryButtonIsInside(int width, int height) {
        Rect area = new Rect(17, 23, width, height);
        Host host = new Host(area, hub(READY, PAID));
        assertApart(area, host.layout, null);
        host.click(RANDOM);
        assertApart(area, host.layout, null);
        for (int count : new int[]{0, 1, 13, 45}) {
            host = new Host(area, picker(count, PAID));
            for (int page = 0; page < host.layout.pages(); page++) {
                host.show(page);
                assertApart(area, host.layout, view.searchFrame());
                if (count > 0) {
                    host.click(RtpView.TELEPORT);
                    assertNotNull(cell(host.layout, RtpView.CONFIRM));
                    assertApart(area, host.layout, view.searchFrame());
                }
                assertEquals(PageFrame.of(area).pager(), host.layout.pager());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 1", "60, 30", "5, 350", "660, 4"})
    void aCollapsedWindowKeepsEverythingInside(int width, int height) {
        Rect area = new Rect(9, 11, width, height);
        for (List<MenuEntry> menu : List.of(hub(READY, PAID), picker(45, PAID))) {
            assertApart(area, arrange(area, menu), view.searchFrame());
            draw().assertInside(area);
        }
    }

    @Test
    void eachModeDrawsAndDescribesItsOwnPage() {
        arrange(LARGE, hub(READY, PAID));
        ViewCanvas hub = draw();
        assertTrue(hub.shows("The Nether") && hub.shows("Random teleport") && hub.shows("$250"), hub.joined());
        assertEquals("Random teleport", view.describe(RANDOM, slot -> ItemStack.EMPTY).getFirst());

        arrange(LARGE, picker(9, PAID));
        ViewCanvas picker = draw();
        assertFalse(picker.shows("Random teleport"));
        assertTrue(picker.shows("Teleport"), picker.joined());
        assertNotEquals(List.of(), view.describe(RtpView.TELEPORT, slot -> ItemStack.EMPTY));
    }

    private void armPicker() {
        List<MenuEntry> picker = picker(9, PAID);
        arrange(LARGE, picker);
        view.press(7, 0, false);
        arrange(LARGE, picker);
        view.press(RtpView.TELEPORT, 0, false);
        assertNotNull(cell(arrange(LARGE, picker), RtpView.CONFIRM));
    }

    private void assertUnconfirmed(MenuLayout layout) {
        assertNull(cell(layout, RtpView.CONFIRM));
        assertNull(cell(layout, RtpView.CANCEL));
        assertEquals(NOTHING, view.press(RtpView.CONFIRM, 0, false));
    }

    private MenuLayout arrange(Rect area, List<MenuEntry> entries) {
        return view.arrange(area, entries, "", 0);
    }

    private ViewCanvas draw() {
        ViewCanvas canvas = new ViewCanvas();
        view.draw(canvas, ViewCanvas.FONT, slot -> new ItemStack(Items.GRASS_BLOCK), NOTHING);
        return canvas;
    }

    private static MenuLayout.Cell cell(MenuLayout layout, int slot) {
        return layout.cells().stream().filter(cell -> cell.slot() == slot).findFirst().orElse(null);
    }

    private static Rect box(MenuLayout layout, int slot) {
        MenuLayout.Cell cell = cell(layout, slot);
        assertNotNull(cell, "no cell for " + slot);
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private static int area(Rect box) {
        return box.width() * box.height();
    }

    private static List<Integer> destinations(MenuLayout layout) {
        return layout.cells().stream().map(MenuLayout.Cell::slot).filter(slot -> slot < 45).toList();
    }

    private static MenuEntry card(int slot, String name, String lore) {
        return new MenuEntry(slot, name, lore, MenuKind.Role.CARD);
    }

    private static List<MenuEntry> hub(String status, String random) {
        return List.of(card(4, "Your status", status), card(RANDOM, "Random teleport", random),
                card(22, "Biomes", "Pick the biome you land in"), card(24, "Structures", "Teleport near a structure"),
                card(40, "Search", "Find a biome or structure by name"), new MenuEntry(49, "Close", "", MenuKind.Role.CONTROL));
    }

    private static List<MenuEntry> picker(int count, String terms) {
        return page(0, count, terms, "Page 2 of 3");
    }

    private static List<MenuEntry> serverPage(int from, int count, String label) {
        return page(from, count, PAID, label);
    }

    private static List<MenuEntry> page(int from, int count, String terms, String label) {
        List<MenuEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < count; slot++) {
            entries.add(card(slot, "Biome " + (from + slot), "Biome from Minecraft\n" + terms));
        }
        String[] controls = {"Back", "Search", "", "Previous page", label, "Next page", "", "Mod: All", "Close"};
        for (int index = 0; index < controls.length; index++) {
            if (!controls[index].isEmpty()) {
                entries.add(new MenuEntry(45 + index, controls[index], "", MenuKind.Role.CONTROL));
            }
        }
        return entries;
    }

    private static List<MenuEntry> without(List<MenuEntry> entries, Integer... slots) {
        return entries.stream().filter(entry -> !List.of(slots).contains(entry.slot())).toList();
    }

    private static void assertApart(Rect area, MenuLayout layout, Rect search) {
        List<Rect> rects = new ArrayList<>();
        layout.cells().forEach(cell -> rects.add(new Rect(cell.x(), cell.y(), cell.width(), cell.height())));
        if (search != null) {
            rects.add(search);
        }
        for (int index = 0; index < rects.size(); index++) {
            Rect rect = rects.get(index);
            assertEquals(rect, area(rect) == 0 ? rect : rect.intersect(area), "inside " + area);
            for (Rect other : rects.subList(index + 1, rects.size())) {
                assertEquals(0, area(rect.intersect(other)), rect + " overlaps " + other);
            }
        }
    }
}
