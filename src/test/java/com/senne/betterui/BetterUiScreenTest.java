package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.InputConstants;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

class BetterUiScreenTest {
    private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
    private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
    private static final int REACH = 4;
    private static final Rect WHOLE_PAGE = new Rect(0, 0, 660, 350);
    private static final String CHALLENGES = """
            {"leveling":{"level":3,"challenges":[{"id":"craft","title":"Craft 8 chests","icon":"minecraft:chest","progress":2,"target":8,"xp":50}]}}""";
    private static final String LEVEL_ONLY = "{\"leveling\":{\"level\":63,\"xp\":120,\"needed\":480}}";
    private static final List<String> SPOKEN = new ArrayList<>();
    private static int sounds;
    // The keys that the fake keyboard of the client reports as down.
    private static Set<Integer> down;
    private static Unsafe unsafe;
    private static HubPage server;

    private final List<String> pressed = new ArrayList<>();

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void startClient() throws Exception {
        HubPage.startClient();
        unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        field(Minecraft.class, "narrator").set(Minecraft.getInstance(), unsafe.allocateInstance(Narrator.class));
        field(Minecraft.class, "soundManager").set(Minecraft.getInstance(), unsafe.allocateInstance(Sounds.class));
        down = (Set<Integer>) field(NativeMenuScreenTest.class, "HELD_KEYS").get(null);
    }

    @AfterAll
    static void stopClient() throws Exception {
        HubPage.stopClient();
    }

    @BeforeEach
    void reset() {
        Util.timeSource = System::nanoTime;
        SPOKEN.clear();
        down.clear();
        sounds = 0;
        NativeMenuScreen.openingBy(null);
        Minecraft.getInstance().setScreen(null);
        // The latest page plays the server for every screen.
        server = HubPage.of(Tab.PROGRESS, 660, 350);
    }

    // In the game the second click opened Wardrobe at the first two sizes, 66 ms after the first one and with a snapshot in between.
    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"960, 540", "480, 270", "667, 393"})
    void aDoubleClickOnBackOpensNothingFromHome(int width, int height) throws Exception {
        at(1000);
        Home home = leaveMyShop(LEFT, width, height);
        at(1016);
        home.render();
        home.receive();
        at(1050);
        home.render();
        at(1066);
        assertTrue(home.click(0, 0));
        home.screen.mouseReleased(home.x, home.y, LEFT);
        assertEquals(List.of(), server.actions());
        assertEquals(Tab.OVERVIEW, value(home.screen, "tab"));
        home.cover();
        assertTrue(home.click(0, 0));
        assertEquals(List.of(), pressed);
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"960, 540", "480, 270", "667, 393"})
    void onlyQuickClicksInTheSamePlaceAreDropped(int width, int height) throws Exception {
        at(1000);
        Home home = leaveMyShop(LEFT, width, height);
        at(1300);
        home.draw();
        for (long time : new long[] {1300, 1366, 1549}) {
            at(time);
            assertTrue(home.click(0, 0));
            assertTrue(home.click(REACH, -REACH));
        }
        assertEquals(List.of(), pressed);
        assertTrue(home.click(REACH + 1, 0));
        assertEquals(List.of("below"), pressed);
        at(1550);
        assertTrue(home.click(0, 0));
        assertEquals(List.of("below", "below"), pressed);
    }

    @Test
    void anUnseenHomeDoesNotTakeTheSecondClickHoweverLongItsFirstFrameTakes() throws Exception {
        at(1000);
        Home home = leaveMyShop(LEFT, 667, 393);
        at(9000);
        home.cover();
        assertTrue(home.click(0, 0));
        assertEquals(List.of(), pressed);
    }

    @ParameterizedTest
    @CsvSource({"5, 0", "-5, 0", "0, 5", "0, -5"})
    void clickBesideBackCountsAtOnce(int dx, int dy) throws Exception {
        at(1000);
        Home home = leaveMyShop(LEFT, 667, 393);
        home.draw();
        at(1066);
        assertTrue(home.click(dx, dy));
        assertEquals(List.of("below"), pressed);
    }

    @ParameterizedTest
    @ValueSource(ints = {InputConstants.KEY_RETURN, InputConstants.KEY_ESCAPE})
    void clickAfterLeavingByKeyboardCountsAtOnce(int key) throws Exception {
        at(1000);
        Home home = leaveMyShop(-key, 667, 393);
        home.draw();
        at(1066);
        assertTrue(home.click(0, 0));
        assertEquals(List.of("below"), pressed);
    }

    @Test
    void theGuardLeavesTheShellOtherButtonsAndKeysAlone() throws Exception {
        at(1000);
        Home home = leaveMyShop(LEFT, 667, 393);
        home.render();
        home.cover();
        at(1066);
        assertFalse(home.screen.mouseClicked(home.x, home.y, RIGHT));
        assertTrue(home.screen.keyPressed(InputConstants.KEY_DOWN, 0, 0));
        assertTrue(home.screen.keyPressed(InputConstants.KEY_RETURN, 0, 0));
        assertEquals(List.of("below"), pressed);

        Rect today = ModalShell.of(667, 393).hubArea(Tab.TODAY, UiFonts.select(ViewCanvas.FONT)::width);
        assertTrue(home.screen.mouseClicked(today.x() + today.width() / 2.0, today.y() + today.height() / 2.0, LEFT));
        assertEquals(Tab.TODAY, value(home.screen, "tab"));
    }

    // Something else was clicked before, also in the menu of the coins itself.
    @ParameterizedTest(name = "{0} {1} after {2}")
    @CsvSource({
            "today_claim, '', Daily Rewards", "today_claim, '', My shop", "today_claim, '',",
            "menu, daily_reward, Daily Rewards", "menu, daily_reward,"
    })
    void aClickThatOpensDailyRewardsIsHandedOver(String action, String arg, String before) throws Exception {
        at(1000);
        BetterUiScreen today = todayWith(action, arg);
        NativeMenuScreen.openingBy(before == null ? null : new NativeMenuScreen.MousePress(before, 300, 200, 900));
        assertTrue(today.mouseClicked(300, 200, LEFT));
        assertEquals(new NativeMenuScreen.MousePress("Today", 300, 200, 1000), handedOver());
        assertEquals(List.of(action + ":" + arg), server.actions());
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"today_claim, ''", "menu, daily_reward"})
    void theKeyboardHandsOverNoClick(String action, String arg) throws Exception {
        at(1000);
        BetterUiScreen today = todayWith(action, arg);
        assertTrue(today.mouseClicked(300, 200, LEFT));
        assertNotNull(handedOver());
        assertTrue(today.keyPressed(InputConstants.KEY_DOWN, 0, 0));
        assertTrue(today.keyPressed(InputConstants.KEY_RETURN, 0, 0));
        assertNull(handedOver());
        assertEquals(2, server.actions().size());
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"menu, inbox", "event_submit, ''", "today_track, 1"})
    void otherClicksHandOverNothing(String action, String arg) throws Exception {
        NativeMenuScreen.MousePress before = new NativeMenuScreen.MousePress("My shop", 1, 2, 3);
        BetterUiScreen today = todayWith(action, arg);
        NativeMenuScreen.openingBy(before);
        assertTrue(today.mouseClicked(300, 200, LEFT));
        assertEquals(before, handedOver());
        assertEquals(List.of(action + ":" + arg), server.actions());
    }

    @Test
    void aFailedClickIsNotHandedOverLater() throws Exception {
        BetterUiScreen today = todayWith("today_claim", "");
        today.hit(WHOLE_PAGE, "Broken", List.of(), () -> {
            throw new IllegalStateException();
        });
        assertThrows(IllegalStateException.class, () -> today.mouseClicked(300, 200, LEFT));
        today.action("today_claim", "");
        assertNull(handedOver());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"OVERVIEW, Home", "PROGRESS, ''"})
    void theDailyRewardButtonOfAPageHandsOverItsClick(Tab tab, String title) throws Exception {
        at(1000);
        HubPage page = HubPage.of(tab, 660, 350).show(LEVEL_ONLY);
        NativeMenuScreen.openingBy(new NativeMenuScreen.MousePress("Daily Rewards", 1, 2, 900));
        page.click("Daily Reward");
        int x = field(HubPage.class, "mouseX").getInt(page);
        int y = field(HubPage.class, "mouseY").getInt(page);
        assertEquals(new NativeMenuScreen.MousePress(title, x, y, 1000), handedOver());
        assertEquals(List.of("menu:daily_reward"), page.actions());

        chooseByLabel(page, "Daily Reward");
        assertTrue(page.press(InputConstants.KEY_RETURN));
        assertNull(handedOver());
        assertEquals(List.of("menu:daily_reward", "menu:daily_reward"), page.actions());
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"OVERVIEW, Daily Challenges, dailies", "PROGRESS, Inbox, inbox", "PROGRESS, Dailies, dailies"})
    void otherMenuButtonsOfAPageStayAsTheyWere(Tab tab, String label, String menu) throws Exception {
        HubPage page = HubPage.of(tab, 660, 350).show(LEVEL_ONLY);
        NativeMenuScreen.MousePress before = new NativeMenuScreen.MousePress("My shop", 1, 2, 3);
        NativeMenuScreen.openingBy(before);
        Object refresh = value(page, "refreshTicks");
        page.click(label);
        chooseByLabel(page, label);
        assertTrue(page.press(InputConstants.KEY_RETURN));
        assertEquals(before, handedOver());
        assertEquals(refresh, value(page, "refreshTicks"), "only Daily Rewards goes through the screen");
        assertEquals(List.of("menu:" + menu, "menu:" + menu), page.actions());
    }

    // Reaches the button without depending on where the page puts it.
    private static void chooseByLabel(HubPage page, String label) throws ReflectiveOperationException {
        Object target = ((List<?>) value(page, "hits")).stream().filter(hit -> ((BetterUiScreen.Hit) hit).label().equals(label)).findFirst().orElseThrow();
        Method choose = BetterUiScreen.class.getDeclaredMethod("choose", BetterUiScreen.Hit.class);
        choose.setAccessible(true);
        choose.invoke(page, target);
    }

    private static BetterUiScreen todayWith(String action, String arg) {
        BetterUiScreen today = new BetterUiScreen(Tab.TODAY);
        today.init(Minecraft.getInstance(), 667, 393);
        today.hit(WHOLE_PAGE, "Action", List.of(), () -> today.action(action, arg));
        return today;
    }

    private static Object handedOver() throws ReflectiveOperationException {
        return field(NativeMenuScreen.class, "sentPress").get(null);
    }

    @Test
    void homeThatNoClickOpenedTakesTheFirstClick() {
        at(1000);
        Page page = new Page(spot("A", 10, 10));
        page.click("A");
        page.click("A");
        assertEquals(List.of("A", "A"), pressed);
    }

    @Test
    void arrowsChooseByPlaceAndSpeak() {
        Page page = new Page(spot("A", 10, 10), spot("B", 120, 10, "More", "Lines"), spot("C", 10, 60), spot("D", 120, 60));
        assertTrue(page.tap(InputConstants.KEY_LEFT));
        page.assertChosen("A");
        page.tap(InputConstants.KEY_RIGHT);
        page.assertChosen("B");
        page.tap(InputConstants.KEY_DOWN);
        page.assertChosen("D");
        page.tap(InputConstants.KEY_LEFT);
        page.assertChosen("C");
        assertTrue(page.tap(InputConstants.KEY_LEFT));
        page.assertChosen("C");
        page.tap(InputConstants.KEY_UP);
        page.assertChosen("A");
        assertEquals(List.of("A", "B. More. Lines", "D", "C", "A"), SPOKEN);
        assertEquals(List.of(), pressed);
    }

    @ParameterizedTest
    @ValueSource(ints = {InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE})
    void aHeldKeyPressesOnce(int key) {
        Page page = new Page(spot("A", 10, 10));
        assertFalse(page.tap(key));
        page.tap(InputConstants.KEY_DOWN);
        for (int i = 0; i < 3; i++) {
            assertTrue(page.press(key));
            assertEquals(key == InputConstants.KEY_SPACE, page.charTyped(' ', 0));
        }
        assertEquals(List.of("A"), pressed);
        page.keyReleased(key, 0, 0);
        assertFalse(page.charTyped(' ', 0));
        page.tap(key);
        assertEquals(List.of("A", "A"), pressed);
    }

    @Test
    void comingBackAsksTheKeyboardWhichKeysAreStillDown() {
        Page page = new Page(spot("A", 10, 10));
        page.tap(InputConstants.KEY_DOWN);
        page.press(InputConstants.KEY_RETURN);
        page.removed();
        page.added();
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("A", "A"), pressed);

        down.add(InputConstants.KEY_RETURN);
        page.removed();
        page.added();
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("A", "A"), pressed);
        page.press(InputConstants.KEY_NUMPADENTER);
        assertEquals(List.of("A", "A", "A"), pressed);
    }

    @ParameterizedTest
    @ValueSource(ints = {InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE})
    void holdingAKeyOnTheEventsLinkLeavesTheDraftAlone(int key) {
        HubPage page = HubPage.of(Tab.EVENTS, 660, 350).show(quiz(1));
        page.type("iron");
        page.select(Tab.OVERVIEW);
        page.draw();
        page.setFocused(link(page, "Events"));
        repeat(page, key);
        assertEquals(Tab.EVENTS, page.tab());
        assertEquals(1, sounds);
        page.keyReleased(key, 0, 0);
        finishDraft(page, key);
    }

    @ParameterizedTest(name = "key {0}, left by mouse {1}")
    @CsvSource({"257, true", "335, true", "32, true", "257, false", "335, false", "32, false"})
    void holdingTheKeyThatClosedSettingsLeavesTheDraftAlone(int key, boolean mouse) throws Exception {
        KeyboardClient client = keyboardClient();
        HubPage page = HubPage.window(Tab.EVENTS, 960, 540).show(quiz(1));
        page.init(client, 960, 540);
        assertEquals(link(page, "Home"), page.getFocused());
        client.screen = page;
        page.draw();
        page.type("iron");
        if (mouse) {
            Rect gear = ModalShell.of(960, 540).settingsArea(UiFonts.select(ViewCanvas.FONT)::width);
            page.mouseClicked(gear.x() + gear.width() / 2.0, gear.y() + gear.height() / 2.0, LEFT);
        } else {
            page.press(InputConstants.KEY_TAB);
            page.setFocused(link(page, "Settings"));
            page.press(key);
        }
        assertInstanceOf(BetterUiConfigScreen.class, client.screen);

        down.add(key);
        client.setScreen(page);
        page.draw();
        assertNull(page.getFocused());
        repeat(page, key);
        assertEquals(Tab.EVENTS, page.tab());
        assertNull(page.getFocused());
        down.clear();
        page.keyReleased(key, 0, 0);
        if (!mouse) {
            page.press(InputConstants.KEY_TAB);
        }
        finishDraft(page, key);
    }

    @Test
    void aSpaceTypedWhileEnterIsStillDownBelongsToTheAnswer() {
        HubPage page = HubPage.of(Tab.EVENTS, 660, 350).show(quiz(1));
        page.type("iron");
        down.add(InputConstants.KEY_RETURN);
        page.added();
        page.press(InputConstants.KEY_RETURN);
        page.press(InputConstants.KEY_SPACE);
        page.type(" ");
        page.keyReleased(InputConstants.KEY_SPACE, 0, 0);
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of(), page.actions());
        page.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        page.type("ingot");
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:iron ingot"), page.actions());
    }

    // One press with its repeats; the keyboard also types a character for every one of Space.
    private static void repeat(HubPage page, int key) {
        for (int i = 0; i < 4; i++) {
            page.press(key);
            if (key == InputConstants.KEY_SPACE) {
                page.charTyped(' ', 0);
            }
        }
        assertEquals(List.of(), page.actions());
    }

    // The answer shows that the draft got no other space than the one typed here.
    private static void finishDraft(HubPage page, int key) {
        page.press(InputConstants.KEY_SPACE);
        page.type(" ");
        page.keyReleased(InputConstants.KEY_SPACE, 0, 0);
        page.type("ingot");
        page.press(key == InputConstants.KEY_SPACE ? InputConstants.KEY_RETURN : key);
        assertEquals(List.of("event_answer:iron ingot"), page.actions());
    }

    private static AbstractButton link(BetterUiScreen screen, String label) {
        return screen.children().stream().map(AbstractButton.class::cast)
                .filter(link -> link.getMessage().getString().equals(label)).findFirst().orElseThrow();
    }

    private static KeyboardClient keyboardClient() throws Exception {
        KeyboardClient client = (KeyboardClient) unsafe.allocateInstance(KeyboardClient.class);
        for (String name : List.of("window", "soundManager", "narrator", "options", "font")) {
            Field field = field(Minecraft.class, name);
            field.set(client, field.get(Minecraft.getInstance()));
        }
        return client;
    }

    @Test
    void theChoiceFollowsItsLabelThroughSnapshots() {
        Page page = new Page(spot("Reroll", 10, 10), spot("Reroll", 10, 40), spot("Other", 10, 70));
        page.tap(InputConstants.KEY_DOWN);
        page.tap(InputConstants.KEY_DOWN);
        assertEquals(page.spots.get(1).area(), page.outlined());

        page.show(spot("New", 10, 10), spot("Reroll", 10, 40), spot("Reroll", 10, 70));
        assertEquals(page.spots.get(2).area(), page.outlined());

        page.show(spot("Reroll", 10, 10), spot("Confirm", 10, 70));
        assertNull(page.outlined());
        assertFalse(page.tap(InputConstants.KEY_RETURN));
        assertEquals(List.of(), pressed);
    }

    @Test
    void anAreaWithoutLabelIsOnlyForTheMouse() {
        Page page = new Page(spot("", 10, 10), spot("A", 10, 60));
        page.tap(InputConstants.KEY_DOWN);
        page.assertChosen("A");
        page.tap(InputConstants.KEY_UP);
        page.assertChosen("A");
        page.click("");
        assertEquals(List.of(""), pressed);

        page.show(spot("", 10, 10));
        page.tap(InputConstants.KEY_DOWN);
        assertNull(choice(page));
        assertInstanceOf(AbstractButton.class, page.getFocused());
        assertEquals(List.of("A"), SPOKEN);
    }

    @Test
    void theLastOfTwoOverlappingAreasGetsTheClickAndTheTip() {
        Page page = new Page(spot("Card", 10, 10, "Card tip"), new Spot("Button", new Rect(20, 14, 20, 10), List.of("Button tip")));
        page.point(30, 18);
        assertEquals(List.of(new ViewCanvas.Tip(List.of("Button tip"), 30, 18)), page.canvas.tips);
        assertTrue(page.mouseClicked(page.mouseX, page.mouseY, LEFT));
        page.point(80, 18);
        assertEquals(List.of(new ViewCanvas.Tip(List.of("Card tip"), 80, 18)), page.canvas.tips);
        assertTrue(page.mouseClicked(page.mouseX, page.mouseY, LEFT));
        assertEquals(List.of("Button", "Card"), pressed);
        page.point(300, 200);
        assertEquals(List.of(), page.canvas.tips);
    }

    @Test
    void anAreaWithoutActionOnlyExplains() {
        Page page = new Page(new Spot("Reward", new Rect(10, 10, 80, 20), List.of("150 coins"), true), spot("A", 10, 60));
        page.click("Reward");
        assertEquals(List.of(new ViewCanvas.Tip(List.of("150 coins"), 50, 20)), page.canvas.tips);
        page.tap(InputConstants.KEY_DOWN);
        page.assertChosen("Reward");
        assertEquals(List.of(new ViewCanvas.Tip(List.of("150 coins"), 50, 30)), page.canvas.tips);
        assertEquals(List.of("Reward. 150 coins"), SPOKEN);
        for (int key : new int[] {InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE}) {
            assertTrue(page.tap(key));
            page.assertChosen("Reward");
        }
        assertEquals(List.of(), pressed);
        assertEquals(0, sounds);

        page.tap(InputConstants.KEY_DOWN);
        page.tap(InputConstants.KEY_RETURN);
        assertEquals(1, sounds);
        page.click("A");
        assertEquals(2, sounds);
        assertEquals(List.of("A", "A"), pressed);
    }

    @Test
    void theTipOfTheChoiceReplacesThatOfTheMouse() {
        Page page = new Page(spot("A", 10, 10, "Tip A"), spot("B", 10, 60));
        page.tap(InputConstants.KEY_DOWN);
        Rect area = page.spots.getFirst().area();
        assertEquals(List.of(new ViewCanvas.Tip(List.of("Tip A"), area.x() + area.width() / 2, area.bottom())), page.canvas.tips);
        page.tap(InputConstants.KEY_DOWN);
        page.point(12, 12);
        assertEquals(List.of(), page.canvas.tips);
        page.mouseMoved(page.mouseX, page.mouseY);
        page.draw();
        assertNull(page.outlined());
        assertEquals(List.of(new ViewCanvas.Tip(List.of("Tip A"), 12, 12)), page.canvas.tips);
    }

    @Test
    void theChoiceScrollsIntoView() {
        Page page = new Page(320, 240, spot("Top", 0, 0), spot("Middle", 0, 60));
        int end = (int) page.number("contentHeight");
        page.show(spot("Top", 0, 0), spot("Middle", 0, 60), spot("Bottom", 0, end - 20));
        int view = page.layout.viewport().height();
        assertTrue(end > view + 60, "needs a page that scrolls");
        page.tap(InputConstants.KEY_DOWN);
        page.tap(InputConstants.KEY_DOWN);
        assertEquals(0, page.number("scroll"));
        page.tap(InputConstants.KEY_DOWN);
        page.assertChosen("Bottom");
        assertEquals(end - view, page.number("scroll"));
        page.tap(InputConstants.KEY_RETURN);
        assertEquals(List.of("Bottom"), pressed);
        page.tap(InputConstants.KEY_UP);
        page.assertChosen("Middle");
        assertEquals(Math.min(60, end - view), page.number("scroll"));
    }

    @Test
    void scrollingEndsTheChoiceAndTheNextOneStartsInView() {
        Page page = new Page(320, 240, spot("Top", 0, 0));
        int end = (int) page.number("contentHeight");
        page.show(spot("Top", 0, 0), spot("Bottom", 0, end - 20));
        for (Runnable scroll : List.<Runnable>of(() -> page.press(InputConstants.KEY_END),
                () -> page.mouseScrolled(page.layout.viewport().x(), page.layout.viewport().y(), 0, -100))) {
            page.press(InputConstants.KEY_HOME);
            page.tap(InputConstants.KEY_DOWN);
            page.assertChosen("Top");
            scroll.run();
            page.draw();
            assertNull(page.outlined());
            assertFalse(page.tap(InputConstants.KEY_RETURN));
            page.tap(InputConstants.KEY_DOWN);
            page.assertChosen("Bottom");
        }
        assertEquals(List.of(), pressed);
    }

    @Test
    void focusAndChoiceNeverHoldTheKeyboardTogether() {
        Page page = new Page(spot("A", 10, 10));
        page.tap(InputConstants.KEY_DOWN);
        page.press(InputConstants.KEY_TAB);
        AbstractButton link = assertInstanceOf(AbstractButton.class, page.getFocused());
        assertNull(page.outlined());
        assertEquals("Home", link.getMessage().getString());
        page.tap(InputConstants.KEY_DOWN);
        page.assertChosen("A");
        assertNull(page.getFocused());
        assertFalse(link.isFocused());
        page.press(InputConstants.KEY_TAB);
        assertTrue(page.tap(InputConstants.KEY_RETURN));
        assertEquals(List.of(), pressed);
        assertNull(choice(page));
    }

    @Test
    void anotherTabStartsWithoutAChoice() {
        HubPage page = HubPage.of(Tab.PROGRESS, 660, 350).show("{}");
        page.press(InputConstants.KEY_DOWN);
        assertNotNull(choice(page));
        page.select(Tab.PROGRESS);
        assertNotNull(choice(page));
        page.show("{}");
        assertNotNull(choice(page));
        page.select(Tab.LIMITS);
        assertNull(choice(page));
        page.select(Tab.PROGRESS);
        page.draw();
        assertNull(choice(page));
        page.press(InputConstants.KEY_DOWN);
        assertTrue(page.press(InputConstants.KEY_ESCAPE));
        assertEquals(Tab.OVERVIEW, page.tab());
        assertNull(choice(page));
    }

    @Test
    void buttonsOfAPageWorkWithMouseAndKeyboard() {
        String label = Actions.Menu.SHOP.label();
        HubPage page = HubPage.of(Tab.PROGRESS, 660, 350).show("{}");
        page.offer(Actions.Menu.SHOP);
        page.click(label);
        page.press(InputConstants.KEY_DOWN);
        page.press(InputConstants.KEY_RETURN);
        page.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of("menu:shop", "menu:shop"), page.actions());
        assertEquals(List.of(label), SPOKEN);
    }

    @ParameterizedTest
    @EnumSource(value = Actions.Menu.class, names = {"TODAY", "DAILIES"})
    void progressWithChallengesHasOneLinkToTheTodayTab(Actions.Menu offered) {
        HubPage page = HubPage.of(Tab.PROGRESS, 660, 350).show(CHALLENGES).offer(offered);
        assertFalse(page.canvas().shows("Dailies"));
        assertEquals(1, page.targets().stream().filter(target -> target.label().equals("Today")).count());
        page.click("Today");
        assertEquals(Tab.TODAY, page.tab());

        page.select(Tab.PROGRESS);
        page.draw();
        page.press(InputConstants.KEY_DOWN);
        page.press(InputConstants.KEY_RETURN);
        assertEquals(Tab.TODAY, page.tab());
        assertEquals(List.of("Today"), SPOKEN);
        assertEquals(List.of(), page.actions());
    }

    @Test
    void progressKeepsTheOtherLevelingMenusBesideTheTodayTab() {
        HubPage page = HubPage.of(Tab.PROGRESS, 660, 350).show(CHALLENGES);
        page.click(Actions.Menu.LEVEL.label());
        page.click(Actions.Menu.WARDROBE.label());
        assertEquals(List.of("menu:level", "menu:wardrobe"), page.actions());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{'leveling':{'level':3}}", "{'leveling':{'challenges':'none'}}", "{'leveling':{'challenges':[]}}",
            "{'leveling':{'challenges':[null,'x',{},{'title':' '}]}}"})
    void progressWithoutChallengesKeepsBothServerMenus(String json) {
        HubPage page = HubPage.of(Tab.PROGRESS, 660, 350).show(json.replace('\'', '"'));
        page.click("Today");
        page.click("Dailies");
        assertEquals(List.of("menu:today", "menu:dailies"), page.actions());
        assertEquals(Tab.PROGRESS, page.tab());

        page.offer(Actions.Menu.DAILIES);
        assertTrue(page.target("Today").isEmpty());
        assertTrue(page.target("Dailies").isPresent());
    }

    @Test
    void progressLinksNoChallengesWhenTheServerOffersNeitherMenu() {
        HubPage page = HubPage.of(Tab.PROGRESS, 660, 350).show(CHALLENGES).offer();
        for (String label : List.of("Today", "Dailies")) {
            assertTrue(page.canvas().shows(label));
            assertTrue(page.target(label).isEmpty());
        }
    }

    @Test
    void theAnswerBoxGetsKeysFirst() {
        HubPage page = HubPage.of(Tab.EVENTS, 660, 350).show(quiz(1));
        page.type("iron");
        for (int key : new int[] {InputConstants.KEY_UP, InputConstants.KEY_DOWN, InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT}) {
            assertTrue(page.press(key));
            assertNull(choice(page));
        }
        page.press(InputConstants.KEY_SPACE);
        page.type(" ingot");
        assertEquals(List.of(), page.actions());
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:iron ingot"), page.actions());
    }

    @Test
    void theAnswerBoxTakesTheKeyboardFromTheChoice() {
        HubPage page = HubPage.of(Tab.EVENTS, 660, 350).show(quiz(1));
        page.press(InputConstants.KEY_TAB);
        page.press(InputConstants.KEY_DOWN);
        assertNotNull(choice(page));
        page.press(InputConstants.KEY_TAB);
        assertNull(choice(page));
        page.press(InputConstants.KEY_SPACE);
        page.type("a");

        page.press(InputConstants.KEY_TAB);
        page.press(InputConstants.KEY_DOWN);
        assertNotNull(choice(page));
        page.show(quiz(2));
        assertNull(choice(page));
        page.press(InputConstants.KEY_SPACE);
        page.type("b");
        assertEquals(List.of(), page.actions());
        page.press(InputConstants.KEY_RETURN);
        assertEquals(List.of("event_answer:b"), page.actions());
    }

    private static String quiz(int round) {
        return """
                {"events":{"id":"word_scramble","round":"%d","title":"Word Scramble","remaining":72,"duration":90,"task":"Unscramble DNOIMAD",
                "how":"Type it","score":0,"top":[],"goal":1,"progress":0,"goalUnit":"answer","reached":false,"canSubmit":false,"canAnswer":true}}"""
                .formatted(round);
    }

    private static Spot spot(String label, int x, int y, String... tip) {
        return new Spot(label, new Rect(x, y, 80, 20), List.of(tip));
    }

    private static void at(long millis) {
        Util.timeSource = () -> millis * 1_000_000;
    }

    /** Leaves My shop through its Back button with this mouse button, or with this key when negative. */
    private Home leaveMyShop(int input, int width, int height) throws Exception {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = (LocalPlayer) unsafe.allocateInstance(LocalPlayer.class);
        Inventory inventory = new Inventory(player);
        field(Player.class, "inventory").set(player, inventory);
        field(LocalPlayer.class, "connection").set(player, client.getConnection());
        SimpleContainer items = new SimpleContainer(54);
        items.setItem(0, item("Steak", "Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: 64", "Sold: 0",
                "Click to manage"));
        for (int slot = 1; slot < 9; slot++) {
            items.setItem(slot, item("Empty slot", "Click to sell an item"));
        }
        items.setItem(40, item("Alex's Shop", "Slots used: 1/9", "Balance: 883 coins"));
        Map.of(46, "Sell an item", 47, "Rename shop", 50, "View as customer", 51, "Inbox", 52, "Marketplace")
                .forEach((slot, name) -> items.setItem(slot, item(name)));
        ChestMenu menu = new ChestMenu(MenuType.GENERIC_9x6, 7, inventory, items, 6);
        menu.incrementStateId();
        player.containerMenu = menu;
        client.player = player;
        try {
            NativeMenuScreen shop = new NativeMenuScreen(menu, Component.literal("My shop"), MenuKind.detect("My shop", 6));
            client.setScreen(shop);
            shop.init(client, width, height);
            Method cell = NativeMenuScreen.class.getDeclaredMethod("cell", int.class);
            cell.setAccessible(true);
            MenuLayout.Cell back = (MenuLayout.Cell) cell.invoke(shop, MenuView.FIRST_VIRTUAL);
            double x = back.x() + back.width() / 2.0;
            // In the smallest of the tested windows only the upper half of Back lies over Wardrobe.
            double y = back.y() + back.height() / 3.0;
            if (input >= 0) {
                shop.mouseClicked(x, y, input);
            } else {
                field(NativeMenuScreen.class, "selected").set(shop, MenuView.FIRST_VIRTUAL);
                shop.keyPressed(-input, 0, 0);
            }
            BetterUiScreen screen = assertInstanceOf(BetterUiScreen.class, client.screen);
            screen.init(client, width, height);
            return new Home(screen, HubLayout.of(width, height).viewport(), x, y);
        } finally {
            // Without a player the stage of Home stays empty.
            client.player = null;
        }
    }

    private static ItemStack item(String name, String... lore) {
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(List.of(lore).stream().<Component>map(Component::literal).toList()));
        return stack;
    }

    private static Object choice(BetterUiScreen screen) {
        return value(screen, "choice");
    }

    private static Object value(BetterUiScreen screen, String name) {
        try {
            return field(BetterUiScreen.class, name).get(screen);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** The real Home that Back opened, which can have one more button over the whole page. */
    private final class Home {
        private final BetterUiScreen screen;
        private final Rect viewport;
        private final double x;
        private final double y;

        private Home(BetterUiScreen screen, Rect viewport, double x, double y) {
            this.screen = screen;
            this.viewport = viewport;
            this.x = x;
            this.y = y;
        }

        private void receive() {
            screen.update("{\"leveling\":{\"level\":63,\"xp\":120,\"needed\":480},\"economy\":{\"coins\":\"858\"}}");
        }

        private void render() {
            screen.render(new ViewCanvas(viewport), -1, -1, 0);
        }

        private void draw() {
            receive();
            render();
            cover();
        }

        private void cover() {
            screen.hit(WHOLE_PAGE, "Below", List.of(), () -> pressed.add("below"));
        }

        private boolean click(double dx, double dy) {
            return screen.mouseClicked(x + dx, y + dy, LEFT);
        }
    }

    private record Spot(String label, Rect area, List<String> tip, boolean passive) {
        private Spot(String label, Rect area, List<String> tip) {
            this(label, area, tip, false);
        }
    }

    /** A page of the real host with these areas in place of its own. */
    private final class Page extends BetterUiScreen {
        private final HubLayout layout;
        private List<Spot> spots;
        private ViewCanvas canvas;
        private boolean placed;
        private int mouseX = -1;
        private int mouseY = -1;

        private Page(Spot... spots) {
            this(667, 393, spots);
        }

        private Page(int width, int height, Spot... spots) {
            super(Tab.PROGRESS);
            layout = HubLayout.of(width, height);
            this.spots = List.of(spots);
            init(Minecraft.getInstance(), width, height);
            update("{}");
            draw();
        }

        private void show(Spot... shown) {
            spots = List.of(shown);
            update("{}");
            draw();
        }

        private void draw() {
            placed = false;
            canvas = new ViewCanvas(layout.viewport());
            canvas.pose().translate(-layout.viewport().x(), -layout.originY(number("scroll")), 0);
            render(canvas, mouseX, mouseY, 0);
        }

        @Override
        void hit(Rect content, String label, List<String> tip, Runnable onClick) {
            if (!placed) {
                placed = true;
                spots.forEach(spot -> super.hit(spot.area(), spot.label(), spot.tip(), spot.passive() ? null : () -> pressed.add(spot.label())));
            }
        }

        private void point(int x, int y) {
            mouseX = layout.viewport().x() + x;
            mouseY = layout.originY(number("scroll")) + y;
            draw();
        }

        private void click(String label) {
            Rect area = spots.stream().filter(spot -> spot.label().equals(label)).findFirst().orElseThrow().area();
            point(area.x() + area.width() / 2, area.y() + area.height() / 2);
            assertTrue(mouseClicked(mouseX, mouseY, LEFT));
            mouseReleased(mouseX, mouseY, LEFT);
        }

        private boolean press(int key) {
            boolean used = keyPressed(key, 0, 0);
            draw();
            return used;
        }

        private boolean tap(int key) {
            boolean used = press(key);
            keyReleased(key, 0, 0);
            return used;
        }

        private double number(String name) {
            return ((Number) value(this, name)).doubleValue();
        }

        private void assertChosen(String label) {
            Spot chosen = spots.stream().filter(spot -> spot.area().equals(outlined())).findFirst().orElseThrow();
            assertEquals(label, chosen.label());
        }

        /** The area with the outline of the choice, which lies above items. */
        private Rect outlined() {
            return spots.stream().map(Spot::area)
                    .filter(area -> canvas.fills.contains(new ViewCanvas.Fill(new Rect(area.x(), area.y(), area.width(), 1), UiPalette.CYAN, 200)))
                    .findFirst().orElse(null);
        }
    }

    /** A player who last used the keyboard, with the order of calls of the game when a screen opens. */
    private static final class KeyboardClient extends Minecraft {
        private KeyboardClient() {
            super(null);
        }

        @Override
        public InputType getLastInputType() {
            return InputType.KEYBOARD_TAB;
        }

        @Override
        public void setScreen(Screen shown) {
            screen.removed();
            screen = shown;
            shown.added();
            if (shown instanceof BetterUiScreen) {
                shown.init(this, 960, 540);
            }
        }
    }

    private static final class Sounds extends SoundManager {
        private Sounds() {
            super(null);
        }

        @Override
        public void play(SoundInstance sound) {
            sounds++;
        }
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
}
