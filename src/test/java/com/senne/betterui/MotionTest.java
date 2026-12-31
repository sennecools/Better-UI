package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemCooldowns;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MotionTest {
    private static final Rect CARD = new Rect(10, 10, 80, 60);

    private final NativeMenuScreenTest client = new NativeMenuScreenTest();
    private LongSupplier clock;
    private BooleanSupplier enabled;
    private long now = 1_000;
    private boolean moving = true;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        // Drawing an item asks how far the frame is between two ticks.
        field(Minecraft.class, "timer").set(Minecraft.getInstance(), new DeltaTracker.Timer(20, 0, millis -> millis));
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void take() throws Exception {
        client.resetClient();
        clock = Motion.clock;
        enabled = Motion.enabled;
        Motion.clock = () -> now;
        Motion.enabled = () -> moving;
        Motion.reset();
    }

    @AfterEach
    void putBack() {
        Motion.reset();
        Motion.clock = clock;
        Motion.enabled = enabled;
    }

    @Test
    void everyCardIsInPlaceHalfASecondAfterItsPageOpened() {
        ViewCanvas canvas = new ViewCanvas();
        open("shop");
        assertNotSame(Motion.Scope.NONE, closed(Motion.enter(canvas, CARD, 30)));

        now += Motion.SETTLED;
        assertSame(Motion.Scope.NONE, Motion.enter(canvas, CARD, 30));
    }

    @Test
    void theFirstCardIsVisibleAsSoonAsTheNextTabArrives() {
        open("shop");
        now += Motion.WINDOW;
        open("today");
        ViewCanvas canvas = new ViewCanvas();
        closed(Motion.enter(canvas, CARD, 0));
        assertTrue((canvas.fills.getFirst().color() >>> 24) < 255);
        closed(Motion.enter(canvas, CARD, 1));
        assertEquals(255, canvas.fills.getLast().color() >>> 24);
    }

    @Test
    void aServerRefreshDoesNotOpenTheSamePageAgain() {
        ViewCanvas canvas = new ViewCanvas();
        open("shop");
        now += 100;
        Motion.frame();
        Motion.page("shop");
        now += Motion.SETTLED - 100;
        assertSame(Motion.Scope.NONE, Motion.enter(canvas, CARD, 0));
    }

    @Test
    void nothingIsLeftOfTheEntranceAfterAReset() {
        open("shop");
        Motion.reset();
        assertSame(Motion.Scope.NONE, Motion.enter(new ViewCanvas(), CARD, 0));
    }

    @Test
    void withMenuAnimationsOffEverythingIsInPlaceAtOnce() {
        moving = false;
        open("shop");
        ViewCanvas canvas = new ViewCanvas();

        assertSame(Motion.Scope.NONE, Motion.card(canvas, CARD, 4, true));
        assertEquals(0.5F, Motion.fill("bar", 0.5));
        assertEquals(1, Motion.hover(CARD, true));
        assertEquals(0, Motion.drop(0));
        assertEquals(1, Motion.pop(10));
        Motion.since("pick", "first");
        assertEquals(Long.MAX_VALUE, Motion.since("pick", "second"));
    }

    @Test
    void aBarFillsOnceOnOpeningAndThenMovesFromWhereItWas() {
        open("today");
        assertEquals(0, Motion.fill("bar", 0.5));
        now += 2_000;
        assertEquals(0.5F, Motion.fill("bar", 0.5));

        assertEquals(0.5F, Motion.fill("bar", 1));
        now += Motion.BAR;
        assertEquals(1, Motion.fill("bar", 1));
    }

    @Test
    void aChallengeFlashesOnlyWhenItFinishesInFrontOfThePlayer() {
        assertEquals(-1, Motion.flash("old", true));
        assertEquals(-1, Motion.flash("new", false));
        assertEquals(0, Motion.flash("new", true));
        now += Motion.FLASH;
        assertEquals(-1, Motion.flash("new", true));
    }

    @Test
    void aPurchaseShowsOnItsOwnAmountAfterTheServersAnswer() throws Exception {
        listing(7, "Steak", "20");
        press(11);
        confirmation(8, "20");
        press(11);
        assertFalse(answer("Someone joined", ChatFormatting.GREEN));
        assertTrue(answer("Bought 16x Biefstuk for 320 coins", ChatFormatting.GREEN), "The server has its own language for items");

        listing(9, "Steak", "20");
        assertBought(11);
        now += Motion.BOUGHT;
        assertBought(-1);
    }

    @Test
    void theAmountIsKeptWhenThePriceChangesAndThePlayerConfirmsAgain() throws Exception {
        listing(100, "Steak", "20");
        press(11);
        confirmation(1, "20");
        press(11);
        assertTrue(answer("The terms changed. Please check and try again.", ChatFormatting.RED));
        confirmation(2, "30");
        press(11);
        assertFalse(answer("Bought 16x Steak for 320 coins", ChatFormatting.GREEN), "That is the old price");
        assertTrue(answer("Bought 16x Steak for 480 coins", ChatFormatting.GREEN));

        listing(3, "Steak", "30");
        assertBought(11);
    }

    @Test
    void aClickThatSendsNothingDoesNotMoveTheAmount() throws Exception {
        listing(7, "Steak", "20");
        press(11);
        confirmation(8, "20");
        MenuLayout.Cell yes = cell(11);
        screen().mouseClicked(yes.x() - 3, yes.y() - 3, 0);
        screen().mouseClicked(yes.x() - 9, yes.y() - 9, 0);
        press(11);
        assertTrue(answer("Bought 16x Steak for 320 coins", ChatFormatting.GREEN));

        listing(9, "Steak", "20");
        assertBought(11);
    }

    @Test
    void anotherListingOnTheSamePlaceShowsNothing() throws Exception {
        listing(7, "Steak", "20");
        press(11);
        confirmation(8, "20");
        press(11);
        assertTrue(answer("Bought 16x Steak for 320 coins", ChatFormatting.GREEN));

        listing(9, "Bread", "20");
        assertBought(-1);
        listing(11, "Steak", "20");
        assertBought(-1);
        listing(9, "Steak", "20");
        assertBought(11);
    }

    @Test
    void aNewChoiceReplacesTheOneThatWasCancelled() throws Exception {
        listing(7, "Steak", "20");
        press(10);
        confirmation(8, "20");
        press(15);
        assertFalse(answer("Bought 16x Steak for 320 coins", ChatFormatting.GREEN), "Nothing was confirmed");
        listing(9, "Steak", "20");
        press(11);
        confirmation(10, "20");
        press(11);
        assertTrue(answer("Bought 16x Steak for 320 coins", ChatFormatting.GREEN));

        listing(11, "Steak", "20");
        assertBought(11);
    }

    @Test
    void anUnrelatedRedLineNeitherRefusesNorEndsTheConfirmation() {
        Motion.asked(Motion.Question.cosmetic(1, "Flame trail"));
        assertFalse(answer("You were hit by a creeper", ChatFormatting.RED));
        assertFalse(answer("Purchased Snow trail", ChatFormatting.GREEN));
        assertTrue(answer("Purchased Flame trail", ChatFormatting.GREEN));
        assertTrue(Motion.purchased("Flame trail"));
    }

    @Test
    void aRefusalShakesButTheRealSuccessStillCounts() {
        ViewCanvas canvas = new ViewCanvas();
        Motion.press(20, 20);
        Motion.asked(Motion.Question.cosmetic(1, "Flame trail"));
        assertTrue(answer("Busy, try again", ChatFormatting.RED));
        now += 40;
        assertNotEquals(0, Motion.shake(canvas, CARD));
        assertFalse(Motion.purchased("Flame trail"));

        assertTrue(answer("Purchased Flame trail", ChatFormatting.GREEN));
        assertEquals(0, Motion.shake(canvas, CARD));
        assertTrue(Motion.purchased("Flame trail"));
    }

    @Test
    void onlyTheConfirmedCosmeticIsPurchasedAndOnlyForAMoment() {
        assertFalse(answer("Purchased Flame trail", ChatFormatting.GREEN), "Nothing was confirmed");
        Motion.asked(Motion.Question.cosmetic(1, "Flame trail"));
        assertFalse(Motion.purchased("Flame trail"));
        assertFalse(answer("Purchased Flame trail", ChatFormatting.WHITE));
        assertTrue(answer("Purchased Flame trail", ChatFormatting.GREEN));
        assertTrue(Motion.purchased("Flame trail"));
        assertFalse(Motion.purchased("Snow trail"));
        assertFalse(Motion.purchased(""));
        now += Motion.BOUGHT;
        assertFalse(Motion.purchased("Flame trail"));
    }

    @Test
    void aNewConfirmationEndsTheLastPurchase() {
        Motion.asked(Motion.Question.cosmetic(1, "Flame trail"));
        assertTrue(answer("Purchased Flame trail", ChatFormatting.GREEN));
        Motion.asked(Motion.Question.cosmetic(1, "Snow trail"));
        assertFalse(Motion.purchased("Flame trail"));
        assertFalse(Motion.purchased("Snow trail"));
    }

    @Test
    void theArmedCosmeticIsTheOneThatIsConfirmed() throws Exception {
        menu("Wardrobe", 6, 7);
        put(3, "Trails");
        put(9, "Flame trail", "Particle: minecraft:flame", "Price: 50 coins", "Click to buy");
        tick();
        send(9);
        assertFalse(answer("Purchased Flame trail", ChatFormatting.GREEN), "The first click only arms it");
        put(9, "Flame trail", "Particle: minecraft:flame", "Price: 50 coins", "Click again to confirm");
        tick();
        send(9);
        assertTrue(answer("Purchased Flame trail", ChatFormatting.GREEN));
        assertTrue(Motion.purchased("Flame trail"));
    }

    @Test
    void aLateAnswerIsNotTakenForTheConfirmation() {
        Motion.asked(Motion.Question.cosmetic(1, "Flame trail"));
        now += Motion.ANSWER + 1;
        assertFalse(answer("Purchased Flame trail", ChatFormatting.GREEN));
    }

    @Test
    void theBalanceCountsToWhatTheServerSentInItsOwnFormat() {
        assertEquals("1000 coins", Motion.balance("1000 coins"));
        assertEquals("1000 coins", Motion.balance("500 coins"), "The count starts at the old amount");
        now += Motion.COUNT;
        assertEquals("500 coins", Motion.balance("500 coins"));
        assertEquals("625 coins", Motion.counted("1,250 coins", 0, 0.5F));
    }

    private void open(String page) {
        Motion.frame();
        Motion.page(page);
    }

    private static Motion.Scope closed(Motion.Scope scope) {
        scope.close();
        return scope;
    }

    private static boolean answer(String text, ChatFormatting color) {
        return Motion.answer(Component.empty().withStyle(color).append(text));
    }

    // The items SimpleEconomy sends for a listing of single items.
    private void listing(int id, String item, String price) throws Exception {
        menu("Listing", 4, id);
        put(4, item, "Price: " + price + " coins each", "Per purchase: 1 item", "Stock: 640", "Shop: Alex's Shop (Alex)", "Sold: 0");
        int[] amounts = {1, 16, 64};
        for (int i = 0; i < amounts.length; i++) {
            put(10 + i, "Buy " + amounts[i] + (amounts[i] == 1 ? " item" : " items"),
                    "Total: " + amounts[i] * Integer.parseInt(price) + " coins");
        }
        put(13, "Buy another amount", "Up to 640 items");
        put(27, "Back");
        tick();
    }

    private void confirmation(int id, String price) throws Exception {
        menu("Confirm purchase", 3, id);
        put(11, "Shift-click", "Shift-click to buy");
        put(13, "Steak", "Price: " + price + " coins each", "Per purchase: 1 item", "Stock: 640", "Shop: Alex's Shop (Alex)", "Sold: 0",
                "Buying: 16 items", "Total: " + 16 * Integer.parseInt(price) + " coins", "Balance: 1000 coins");
        put(15, "Cancel");
        tick();
    }

    private void assertBought(int slot) throws Exception {
        ViewCanvas canvas = drawn();
        for (int amount = 10; amount <= 12 && cell(amount) != null; amount++) {
            assertEquals(amount == slot, Motion.bought(box(cell(amount))), "slot " + amount);
        }
        assertEquals(slot < 0 ? 0 : 1, canvas.texts.stream().filter(text -> text.value().startsWith("Bought")).count());
        assertEquals(slot >= 0, closed(Motion.hop(canvas, CARD)) != Motion.Scope.NONE);
    }

    private static Rect box(MenuLayout.Cell cell) {
        return new Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private void press(int slot) throws Exception {
        Rect area = box(cell(slot));
        int before = sent().size();
        screen().mouseClicked(area.x() + area.width() / 2.0, area.y() + area.height() / 2.0, 0);
        assertEquals(before + 1, sent().size(), "slot " + slot + " was not sent");
    }

    // The dressing room has buttons of its own, so this goes past them.
    private void send(int slot) throws Exception {
        Method activate = NativeMenuScreen.class.getDeclaredMethod("activate", int.class, int.class, boolean.class);
        activate.setAccessible(true);
        assertEquals(true, activate.invoke(screen(), slot, 0, false));
    }

    private void menu(String title, int rows, int id) throws Exception {
        Util.timeSource = () -> now * 1_000_000;
        client("containerId").setInt(client, id);
        Method open = NativeMenuScreenTest.class.getDeclaredMethod("open", String.class, int.class, Map.class);
        open.setAccessible(true);
        open.invoke(client, title, rows, Map.of());
        field(Player.class, "cooldowns").set(Minecraft.getInstance().player, new ItemCooldowns());
    }

    private void put(int slot, String name, String... lore) throws Exception {
        Method put = NativeMenuScreenTest.class.getDeclaredMethod("put", int.class, String.class, String[].class);
        put.setAccessible(true);
        put.invoke(client, slot, name, lore);
    }

    private void tick() throws Exception {
        ((ChestMenu) client("menu").get(client)).incrementStateId();
        screen().containerTick();
        // Past the time in which the second half of a double-click is dropped.
        now += 300;
    }

    // The canvas has no tints, so the screen is drawn at rest.
    private ViewCanvas drawn() throws Exception {
        ViewCanvas canvas = new ViewCanvas();
        moving = false;
        screen().render(canvas, 0, 0, 0);
        moving = true;
        return canvas;
    }

    private MenuLayout.Cell cell(int slot) throws Exception {
        Method cell = NativeMenuScreen.class.getDeclaredMethod("cell", int.class);
        cell.setAccessible(true);
        return (MenuLayout.Cell) cell.invoke(screen(), slot);
    }

    private NativeMenuScreen screen() throws Exception {
        return (NativeMenuScreen) client("screen").get(client);
    }

    private List<?> sent() throws Exception {
        return (List<?>) client("sent").get(client);
    }

    private static Field client(String name) throws Exception {
        return field(NativeMenuScreenTest.class, name);
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
