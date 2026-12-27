package com.senne.betterui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.senne.betterui.NativeMenuScreen.Forward;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Unit;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.Callback;
import org.lwjgl.system.CallbackI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libffi.FFICIF;
import org.lwjgl.system.libffi.LibFFI;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NativeMenuScreenTest {
    private static final int CONTAINER_ID = 7;
    private static final int PROMPT_ID = 8;
    private static final int GLYPH_ADVANCE = 6;
    private static final Forward CONFIRM = new Forward(PROMPT_ID, 2, 0, ClickType.PICKUP);
    private static final Unsafe UNSAFE = unsafe();
    private static final Set<Integer> HELD_KEYS = new HashSet<>();
    private static Object originalMinecraft;
    private static long originalGetKey;
    private static long fakeGetKey;
    private static Minecraft minecraft;
    private static int closedContainers;
    private static int closedScreens;
    private static int sentPackets;
    // Typed names and clicks in the order the server receives them.
    private static final List<Object> ACTIONS = new ArrayList<>();

    private final List<Forward> sent = new ArrayList<>();
    private SimpleContainer container;
    private ChestMenu menu;
    private NativeMenuScreen screen;

    @BeforeAll
    static void startClient() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        minecraft = allocate(RecordingMinecraft.class);
        set(Minecraft.class, minecraft, "soundManager", allocate(SilentSounds.class));
        Window window = allocate(Window.class);
        set(Window.class, window, "window", 1L);
        set(Minecraft.class, minecraft, "window", window);
        set(Minecraft.class, minecraft, "narrator", allocate(SilentNarrator.class));
        Map<ResourceLocation, FontSet> glyphs = new HashMap<>();
        set(Minecraft.class, minecraft, "font", new Font(id -> glyphs.computeIfAbsent(id, Glyphs::new), false));

        Field instance = field(Minecraft.class, "instance");
        originalMinecraft = instance.get(null);
        instance.set(null, minecraft);
        fakeGetKey = new HeldKeys().address();
        originalGetKey = swapGetKey(fakeGetKey);
    }

    @AfterAll
    static void stopClient() throws Exception {
        if (fakeGetKey != 0) {
            swapGetKey(originalGetKey);
            Callback.free(fakeGetKey);
        }
        field(Minecraft.class, "instance").set(null, originalMinecraft);
    }

    @BeforeEach
    void resetClient() {
        HELD_KEYS.clear();
        closedContainers = 0;
        closedScreens = 0;
        sentPackets = 0;
        ACTIONS.clear();
        minecraft.screen = null;
    }

    @ParameterizedTest
    @CsvSource({
            "0, false, PICKUP",
            "1, false, PICKUP",
            "0, true, QUICK_MOVE",
            "1, true, QUICK_MOVE"
    })
    void forwardKeepsContainerSlotAndButton(int button, boolean shift, ClickType type) {
        assertEquals(new Forward(CONTAINER_ID, 15, button, type), Forward.of(CONTAINER_ID, 15, button, shift));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 2, 3})
    void otherButtonsAreNotForwarded(int button) {
        assertNull(Forward.of(CONTAINER_ID, 15, button, false));
        assertNull(Forward.of(CONTAINER_ID, 15, button, true));
    }

    @ParameterizedTest(name = "{0} slot {2} button {3}")
    @CsvSource({
            "Shops, 6, 0, 0",
            "Shops, 6, 0, 1",
            "Confirm purchase, 3, 11, 0",
            "Confirm purchase, 3, 15, 0",
            "Unknown chest, 3, 5, 0",
            "Unknown chest, 3, 5, 1"
    })
    void plainMouseClickSendsPickup(String title, int rows, int slot, int button) throws Exception {
        open(title, rows, slot);
        click(slot, button);
        assertSent(slot, button, ClickType.PICKUP);
    }

    // The servers act on PICKUP only, so QUICK_MOVE is what keeps a shift-click from teleporting or buying.
    @ParameterizedTest(name = "{0} slot {2} button {3} key {4}")
    @CsvSource({
            "Shops, 6, 0, 0, 340",
            "Shops, 6, 0, 0, 344",
            "Shops, 6, 0, 1, 340",
            "Confirm purchase, 3, 11, 0, 340",
            "Confirm purchase, 3, 15, 0, 340",
            "Confirm purchase, 3, 15, 1, 344",
            "Unknown chest, 3, 5, 0, 340",
            "Unknown chest, 3, 5, 1, 344"
    })
    void shiftMouseClickNeverSendsPickup(String title, int rows, int slot, int button, int shiftKey) throws Exception {
        open(title, rows, slot);
        HELD_KEYS.add(shiftKey);
        click(slot, button);
        assertSent(slot, button, ClickType.QUICK_MOVE);
    }

    @ParameterizedTest(name = "key {0}")
    @ValueSource(ints = {InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE})
    void shiftActivationKeyNeverSendsPickup(int key) throws Exception {
        open("Shops", 6, 0);
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        screen.keyPressed(key, 0, GLFW.GLFW_MOD_SHIFT);
        assertSent(0, 0, ClickType.QUICK_MOVE);
    }

    @Test
    void enterSendsOneLeftPickupUntilReleased() throws Exception {
        open("Shops", 6, 0);
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertSent(0, 0, ClickType.PICKUP);
    }

    @Test
    void controlEnterSendsRightPickup() throws Exception {
        open("Shops", 6, 0);
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        HELD_KEYS.add(InputConstants.KEY_LCONTROL);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, GLFW.GLFW_MOD_CONTROL);
        assertSent(0, 1, ClickType.PICKUP);
    }

    @Test
    void middleClickSendsNothing() throws Exception {
        open("Shops", 6, 0);
        click(0, 2);
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "hub {0} slot {1} button {2}")
    @CsvSource({
            "true, 22, 0", "true, 22, 1", "true, 24, 0", "true, 40, 0",
            "false, 45, 0", "false, 48, 0", "false, 50, 0", "false, 52, 0", "false, 52, 1", "false, 53, 0"
    })
    void teleportMenuLinksSendPlainClicksOnly(boolean hub, int slot, int button) throws Exception {
        openTeleports(hub);
        click(slot, 2);
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        click(slot, button);
        assertEquals(List.of(), sent);

        HELD_KEYS.clear();
        click(slot, button);
        assertSent(slot, button, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "hub {0}")
    @ValueSource(booleans = {true, false})
    void paidTeleportIsSentOnlyByAPlainClickOnConfirm(boolean hub) throws Exception {
        openTeleports(hub);
        int destination = hub ? 20 : 1;
        click(destination, 1);
        click(destination, 0);
        if (!hub) {
            assertNull(cell(RtpView.CONFIRM), "choosing a destination must not ask for its confirmation yet");
            click(RtpView.TELEPORT, 0);
        }
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        click(RtpView.CONFIRM, 0);
        HELD_KEYS.clear();
        click(RtpView.CONFIRM, 1);
        click(RtpView.CONFIRM, 2);
        assertEquals(List.of(), sent);

        click(RtpView.CONFIRM, 0);
        assertSent(destination, 0, ClickType.PICKUP);
        assertNull(cell(RtpView.CONFIRM), "one confirmation must not serve two teleports");
    }

    @Test
    void cancelledTeleportSendsNothing() throws Exception {
        openTeleports(true);
        click(20, 0);
        click(RtpView.CANCEL, 0);
        assertNull(cell(RtpView.CONFIRM));
        assertEquals(List.of(), sent);
    }

    @Test
    void freeTeleportNeedsNoConfirmation() throws Exception {
        openTeleports(true);
        put(20, "Random teleport", "Price: free", "Cooldown: none", "Click to teleport");
        screen.containerTick();
        click(20, 0);
        assertSent(20, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "redrawn before the click {0}")
    @ValueSource(booleans = {true, false})
    void changedPriceTakesBackTheTeleportConfirmation(boolean redrawn) throws Exception {
        openTeleports(false);
        click(0, 0);
        click(RtpView.TELEPORT, 0);
        MenuLayout.Cell confirm = cell(RtpView.CONFIRM);
        put(0, "Plains", "Biome from Minecraft", "Price: $900.00", "Cooldown: 5m", "Click to teleport");
        if (redrawn) {
            screen.containerTick();
        }
        clickMiddle(new HubLayout.Rect(confirm.x(), confirm.y(), confirm.width(), confirm.height()));
        assertNull(cell(RtpView.CONFIRM));
        assertEquals(List.of(), sent);
    }

    @Test
    void searchingTakesBackTheTeleportConfirmation() throws Exception {
        openTeleports(false);
        click(0, 0);
        click(RtpView.TELEPORT, 0);
        type("pl");
        assertNotNull(cell(RtpView.TELEPORT), "the chosen destination still matches");
        assertNull(cell(RtpView.CONFIRM));
        assertEquals(List.of(), sent);
    }

    @Test
    void teleportByKeyboardNeedsItsOwnConfirmation() throws Exception {
        openTeleports(false);
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        assertEquals(0, get("selected"));
        tap(InputConstants.KEY_RETURN);
        moveTo(RtpView.TELEPORT, InputConstants.KEY_RIGHT);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        screen.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        tap(InputConstants.KEY_RETURN);
        assertEquals(List.of(), sent, "the teleport button itself never confirms");

        moveTo(RtpView.CONFIRM, InputConstants.KEY_DOWN);
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        tap(InputConstants.KEY_RETURN);
        assertEquals(List.of(), sent);
        HELD_KEYS.clear();
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertSent(0, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Marketplace", "Bob's shop"})
    void listingOpensOnlyAfterItsOwnConfirmation(String title) throws Exception {
        openShop(title, 960, 540);
        click(1, 0);
        assertNotNull(cell(ShopView.ACTION));
        assertEquals(List.of(), sent, "a card only selects");
        click(ShopView.ACTION, 0);
        assertEquals(List.of(), sent);
        click(ShopView.ACTION, 0);
        assertSent(1, 0, ClickType.PICKUP);
    }

    @Test
    void listingThatChangedBeforeItsConfirmationIsNotSent() throws Exception {
        openShop("Marketplace", 960, 540);
        click(0, 0);
        click(ShopView.ACTION, 0);
        put(0, "Diamond", "Price: $900.00 each", "Stock: 5", "Click to view");
        click(ShopView.ACTION, 0);
        assertEquals(List.of(), sent);
        click(ShopView.ACTION, 0);
        assertEquals(List.of(), sent, "the new price needs a confirmation of its own");
    }

    @Test
    void heldEnterDoesNotConfirmAListing() throws Exception {
        openShop("Marketplace", 960, 540);
        click(0, 0);
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        moveTo(ShopView.ACTION, InputConstants.KEY_RIGHT);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of(), sent);
        screen.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        tap(InputConstants.KEY_RETURN);
        assertSent(0, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0} answers {1}")
    @CsvSource({
            "Marketplace, -1", "Marketplace, 1000", "Marketplace, 30", "Marketplace, 54",
            "RTP Hub, -1", "RTP Hub, 1000", "RTP Hub, 30", "RTP Hub, 54"
    })
    void customViewsCanOnlySendItemsOfTheMenu(String title, int answer) throws Exception {
        RecordingView custom = openCustom(title);
        custom.answer = answer;
        click(MenuView.FIRST_VIRTUAL, 0);
        assertEquals(List.of("press 1000 0 false", "arrange"), custom.calls, "a local change is arranged without a reset");
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "{0} button {1} shift {2}")
    @CsvSource({
            "Marketplace, 0, false, PICKUP", "Marketplace, 1, false, PICKUP", "Marketplace, 0, true, QUICK_MOVE",
            "RTP Hub, 0, false, PICKUP", "RTP Hub, 1, false, PICKUP", "RTP Hub, 1, true, QUICK_MOVE"
    })
    void slotOfACustomViewIsSentWithTheClickItWasGiven(String title, int button, boolean shift, ClickType type) throws Exception {
        RecordingView custom = openCustom(title);
        custom.answer = 0;
        if (shift) {
            HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        }
        click(MenuView.FIRST_VIRTUAL, button);
        assertEquals("press 1000 " + button + " " + shift, custom.calls.getFirst());
        assertSent(0, button, type);
    }

    @Test
    void customViewsNeverSeeAClickOnAnOutdatedMenuOrWithAnotherButton() throws Exception {
        RecordingView custom = openCustom("Marketplace");
        custom.answer = 0;
        click(MenuView.FIRST_VIRTUAL, 2);
        assertEquals(List.of(), custom.calls);
        put(0, "Emerald");
        click(MenuView.FIRST_VIRTUAL, 0);
        assertEquals(List.of("reset", "arrange"), custom.calls);
        assertEquals(List.of(), sent);
    }

    @Test
    void customViewsAreResetByTheMenuTheSearchAndThePageOnly() throws Exception {
        RecordingView custom = openCustom("Marketplace");
        put(10, "Emerald");
        screen.containerTick();
        assertEquals(List.of("reset", "arrange"), custom.calls);

        custom.calls.clear();
        type("d");
        assertEquals(List.of("reset", "arrange"), custom.calls);

        custom.calls.clear();
        screen.mouseScrolled(0, 0, 0, -1);
        assertEquals(List.of("reset", "arrange"), custom.calls);
        assertEquals(1, get("page"));

        custom.calls.clear();
        minecraft.player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
        screen.containerTick();
        assertEquals(List.of("arrange"), custom.calls, "the player's own items must not take back a confirmation");
    }

    @Test
    void selectedVirtualCellSurvivesARedrawUntilItDisappears() throws Exception {
        RecordingView custom = openCustom("Marketplace");
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        moveTo(MenuView.FIRST_VIRTUAL, InputConstants.KEY_RIGHT);
        put(10, "Emerald");
        screen.containerTick();
        assertEquals(MenuView.FIRST_VIRTUAL, get("selected"));

        custom.virtual = false;
        put(10, "Gold");
        screen.containerTick();
        assertEquals(-1, get("selected"));
    }

    @Test
    void customViewWithoutASearchFrameHidesTheSearch() throws Exception {
        RecordingView custom = openCustom("Marketplace");
        assertTrue(((EditBox) get("search")).visible);
        custom.frame = false;
        put(10, "Emerald");
        screen.containerTick();
        assertFalse(((EditBox) get("search")).visible);
        type("d");
        assertEquals("", get("query"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Marketplace, 0", "RTP Hub, 0", "Bob's shop, 20"})
    void customViewsGetTheContentBelowTheShopName(String title, int taken) throws Exception {
        HubLayout.Rect content = ModalShell.of(960, 540).content();
        assertEquals(new HubLayout.Rect(content.x(), content.y() + taken, content.width(), content.height() - taken),
                openCustom(title).area);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Price: 20 coins for 16 items, 1.25 coins each|Per purchase: 16 items|Stock: 64", "Price: $5.00 each|Stock: 64"})
    void listingOfEveryServerGetsItsOwnViewOnceItsTermsArrive(String lore) throws Exception {
        open("Listing", 4, Map.of(10, "Buy 16 items", 27, "Back"));
        assertNull(get("custom"), "without terms there is nothing to show but the plain cards");
        put(4, "Oak Log", lore.split("\\|"));
        put(10, "Buy 16 items", "Total: 20 coins");
        screen.containerTick();
        assertSame(get("listingView"), get("custom"));
        assertFalse(((FlatButton) get("inventoryButton")).visible);
        assertCellsInsideModal();
        assertCellsApart();
        click(10, 0);
        assertSent(10, 0, ClickType.PICKUP);

        put(4, "No longer available");
        screen.containerTick();
        assertNull(get("custom"));
    }

    @Test
    void impossibleAmountOfAListingSendsNothing() throws Exception {
        open("Listing", 4, Map.of(27, "Back"));
        put(4, "Oak Log", "Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: 28");
        put(10, "Buy 32 items", "Total: 40 coins", "Unavailable: only 28 in stock");
        screen.containerTick();
        click(10, 0);
        assertEquals(List.of(), sent);
    }

    @Test
    void sellMenuOfAnOlderServerKeepsItsCardsAndItsInventory() throws Exception {
        open("Sell an item", 4, Map.of(4, "Choose an item", 27, "Back"));
        put(4, "Choose an item", "Click an item in your inventory");
        carry(9);
        screen.containerTick();
        assertNull(get("custom"));
        click(36, 0);
        assertSent(36, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0}x{1} item chosen {2} inventory {3}")
    @CsvSource({
            "480, 270, false, true", "480, 270, true, false", "427, 240, false, true", "427, 240, true, false",
            "640, 360, false, true", "640, 360, true, true", "960, 540, false, true", "960, 540, true, true",
            "1920, 1080, true, true"
    })
    void sellViewMakesRoomForTheInventoryAndForItsSteps(int width, int height, boolean chosen, boolean inventory) throws Exception {
        openSell(chosen, width, height);
        assertSame(get("sellView"), get("custom"));
        assertEquals(inventory, call("inventoryShown"));
        assertEquals(chosen || width >= 640, cell(13) != null, "the steps need the room of the inventory");
        assertTrue(((FlatButton) get("inventoryButton")).visible);
        assertHeadingFits("Sell an item");
        assertCellsInsideModal();
        assertCellsApart();
        assertDockApart(inventory);
    }

    @ParameterizedTest(name = "{0}x{1} button {2} shift {3}")
    @CsvSource({
            "480, 270, 0, false, PICKUP", "480, 270, 1, false, PICKUP", "960, 540, 0, false, PICKUP",
            "960, 540, 1, false, PICKUP", "960, 540, 0, true, QUICK_MOVE"
    })
    void itemToSellIsPickedFromTheInventory(int width, int height, int button, boolean shift, ClickType type) throws Exception {
        openSell(false, width, height);
        if (shift) {
            HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        }
        click(54, button);
        assertSent(54, button, type);
    }

    @Test
    void emptyInventorySlotSendsNothingToTheSellMenu() throws Exception {
        openSell(false, 960, 540);
        click(55, 0);
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "slot {0} button {1}")
    @CsvSource({"13, 0", "20, 0", "20, 1", "24, 0", "24, 1", "40, 0", "45, 0", "49, 0"})
    void sellStepIsSentWithItsOwnButton(int slot, int button) throws Exception {
        openSell(true, 960, 540);
        click(slot, button);
        assertSent(slot, button, ClickType.PICKUP);
    }

    @Test
    void sellStepThatIsNotPossibleSendsNothing() throws Exception {
        openSell(false, 960, 540);
        for (int slot : List.of(4, 20, 49)) {
            click(slot, 0);
            click(slot, 1);
        }
        assertEquals(List.of(), sent);
    }

    @Test
    void smallSellMenuSwitchesBetweenTheInventoryAndTheSteps() throws Exception {
        openSell(false, 480, 270);
        fillSell(true);
        screen.containerTick();
        assertEquals(false, call("inventoryShown"), "the chosen item opens the steps");
        assertNotNull(cell(13));

        press((FlatButton) get("inventoryButton"));
        assertEquals(true, call("inventoryShown"));
        assertNull(cell(13));
        assertEquals(List.of(), sent);
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        click(54, 0);
        assertEquals(true, call("inventoryShown"), "a shift click picks nothing");

        HELD_KEYS.clear();
        sent.clear();
        menu.incrementStateId();
        screen.containerTick();
        click(54, 0);
        assertSent(54, 0, ClickType.PICKUP);
        assertEquals(false, call("inventoryShown"));
        assertNotNull(cell(13));
    }

    @Test
    void closedInventoryLeavesTheSellViewTheWholeWidth() throws Exception {
        openSell(true, 960, 540);
        int beside = cell(13).width();
        press((FlatButton) get("inventoryButton"));
        assertEquals(false, call("inventoryShown"));
        assertTrue(cell(13).width() > beside);
        assertCellsInsideModal();
    }

    private void openSell(boolean chosen, int width, int height) throws Exception {
        open("Sell an item", 6, Map.of(), width, height);
        fillSell(chosen);
        carry(9);
        screen.containerTick();
    }

    // The items SimpleEconomy 2.2.0 sends before and after the player picked something to sell.
    private void fillSell(boolean chosen) {
        String missing = "Unavailable: choose an item first";
        put(4, chosen ? "Oak Log" : "Choose an item", chosen ? "Click another inventory item to change" : "Click one in your inventory");
        put(10, "-16", "Unavailable: at least 1 item");
        put(11, "-1", "Unavailable: at least 1 item");
        put(13, "Items per purchase: 1", "Click to type a number");
        put(15, "+1", "Click to set 2 items");
        put(16, "+16", "Click to set 16 items");
        put(20, "-1 coin", chosen ? "Left: set 19 coins" : "Unavailable: no price set yet");
        put(22, chosen ? "Price per purchase: 20 coins" : "Price per purchase: not set", "Click to type a price");
        put(24, "+1 coin", "Left: set 21 coins", "Right: set 30 coins");
        put(28, "-10", chosen ? "Click to set 54 items" : missing);
        put(29, "-1", chosen ? "Click to set 63 items" : missing);
        put(31, chosen ? "Put in stock: 64 items" : "Put in stock: 0 items", chosen ? "Click to type an amount" : missing);
        put(33, "+1", chosen ? "Click to set 65 items" : missing);
        put(34, "+10", chosen ? "Click to set 74 items" : missing);
        put(35, chosen ? "All (128)" : "All (0)", chosen ? "" : missing);
        put(40, "Category: Building", "Click to change");
        put(45, "Back");
        put(49, "List for sale", chosen ? "Buyers pay 20 coins and get 1 item." : "Choose an item in your inventory");
    }

    private static void carry(int inventorySlot) {
        minecraft.player.getInventory().setItem(inventorySlot, new ItemStack(Items.OAK_LOG, 64));
    }

    @SuppressWarnings("unchecked")
    private void assertDockApart(boolean shown) throws ReflectiveOperationException {
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        List<MenuLayout.Cell> dock = (List<MenuLayout.Cell>) get("dock");
        assertEquals(shown ? 36 : 0, dock.size());
        for (MenuLayout.Cell own : dock) {
            assertEquals(box(own), box(own).intersect(content), () -> own + " leaves " + content);
            for (MenuLayout.Cell cell : ((MenuLayout) get("layout")).cells()) {
                HubLayout.Rect shared = box(cell).intersect(box(own));
                assertTrue(shared.width() <= 0 || shared.height() <= 0, () -> own + " covers " + cell);
            }
        }
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
            "Confirm purchase, Price: 20 coins for 16 items; 1.25 coins each|Per purchase: 16 items|Stock: 64|Shop: Logs (Alex)|Sold: 0"
                    + "|Buying: 32 items (2 purchases)|Total: 40 coins|Balance: 500 coins",
            "Confirm purchase, Price: $5.00 each|Stock: 64|Shop: Logs (Alex)|Sold: 0|Buying: 16|Unit price: $5.00|Total: $80.00|Balance: $500.00",
            "Confirm sale, Price: 20 coins each|Per purchase: 1 item|Stock: 64|Shop: Logs (Alex)|Sold: 0|Selling: 16 items"
                    + "|Unit price: 5 coins per item|Total: 80 coins|Balance: 500 coins",
            "Confirm sale, Selling: 16|Unit price: $5.00|Tax: $4.00|You receive: $76.00|Buyer: Alex",
            "Confirm sale, Price: $5.00 each|Stock: 64|Shop: Logs (Alex)|Sold: 0|Selling: 16|Unit price: $5.00|Total: $80.00|Balance: $500.00"
    })
    void confirmationOfEveryServerGetsItsOwnViewAndKeepsItsButtons(String title, String lore) throws Exception {
        for (int[] size : new int[][]{{427, 240}, {480, 270}, {640, 360}, {960, 540}}) {
            for (int slot : List.of(11, 15)) {
                openConfirmation(title, size[0], size[1], lore.replace(';', ',').split("\\|"));
                assertSame(get("confirmView"), get("custom"));
                assertFalse(((FlatButton) get("inventoryButton")).visible);
                assertHeadingFits(title);
                assertCellsInsideModal();
                assertCellsApart();
                sent.clear();
                click(slot, 0);
                assertSent(slot, 0, ClickType.PICKUP);
            }
        }
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
            "Confirm purchase, Shop not found", "Confirm sale, Shop not found",
            "Remove listing?, Price: $5.00 each|Stock: 64|Buying: 16|Total: $80.00",
            "Cancel buy order?, Price: $5.00 each|Stock: 64|Selling: 16|Total: $80.00"
    })
    void otherConfirmationsKeepTheOrdinaryLayoutAndItsButtons(String title, String lore) throws Exception {
        for (int slot : List.of(11, 15)) {
            openConfirmation(title, 960, 540, lore.split("\\|"));
            assertNull(get("custom"));
            sent.clear();
            click(slot, 0);
            assertSent(slot, 0, ClickType.PICKUP);
        }
    }

    @Test
    void purchaseThatIsNotPossibleCanOnlyBeCancelled() throws Exception {
        openConfirmation("Confirm purchase", 960, 540, "Price: 20 coins each", "Per purchase: 1 item", "Stock: 64",
                "Buying: 16 items", "Total: 320 coins", "Balance: 5 coins", "Unavailable: you need 315 coins more");
        click(11, 0);
        assertEquals(List.of(), sent);
        click(15, 0);
        assertSent(15, 0, ClickType.PICKUP);
    }

    @Test
    void purchaseWhosePriceChangedSinceTheLastFrameIsNotConfirmed() throws Exception {
        openConfirmation("Confirm purchase", 960, 540, "Price: $5.00 each", "Stock: 64", "Buying: 16", "Total: $80.00");
        put(13, "Oak Log", "Price: $9.00 each", "Stock: 64", "Price changed to $9.00", "Buying: 16", "Total: $144.00");
        click(11, 0);
        assertEquals(List.of(), sent);
        assertSame(get("confirmView"), get("custom"));
        click(11, 0);
        assertSent(11, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "slot {0}")
    @ValueSource(ints = {11, 15})
    void shiftClickInAConfirmationNeverSendsPickup(int slot) throws Exception {
        openConfirmation("Confirm purchase", 960, 540, "Price: $5.00 each", "Stock: 64", "Buying: 16", "Total: $80.00");
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        click(slot, 0);
        assertTrue(sent.stream().noneMatch(forward -> forward.type() == ClickType.PICKUP), () -> "sent " + sent);
    }

    private static final String[] MARKED_TERMS = {"Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: 64",
            "Buying: 32 items (2 purchases)", "Total: 40 coins", "Balance: 500 coins"};

    @ParameterizedTest(name = "{0} slot {2} with {4}")
    @CsvSource({
            "Confirm purchase, 3, 11, Confirm, Shift-click to buy", "Confirm sale, 3, 11, Confirm, Shift-click to sell",
            "Buy a slot?, 3, 11, Confirm, Shift-click to buy a slot", "Feature listing?, 3, 11, Confirm, Shift-click to feature listing",
            "Cancel buy order?, 3, 11, Confirm, Shift-click to cancel buy order",
            "Remove listing?, 3, 11, Confirm, Shift-click to remove listing",
            "New buy order, 4, 31, Place buy order, Shift-click to place buy order: 16 items for 80 coins",
            "Sell an item, 6, 49, List for sale, Shift-click to list for sale"
    })
    void markedButtonSettlesOnOneOrdinaryLeftClickOrEnter(String title, int rows, int slot, String label, String marker) throws Exception {
        for (String input : List.of("click", "shift click", "enter")) {
            sent.clear();
            HELD_KEYS.clear();
            openMarked(title, rows, slot, marker);
            assertEquals(label, name(slot));
            String lore = lore(slot);
            assertFalse(lore.contains("Shift-click"), () -> "shows " + lore);
            assertTrue(lore.contains("Balance: 500 coins"), "the summary below the marker stays");
            if (input.equals("enter")) {
                set(NativeMenuScreen.class, screen, "selected", slot);
                screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
                screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
            } else {
                if (input.equals("shift click")) {
                    HELD_KEYS.add(InputConstants.KEY_LSHIFT);
                }
                click(slot, 0);
                click(slot, 0);
            }
            assertSent(slot, 0, ClickType.QUICK_MOVE);
        }
    }

    @ParameterizedTest(name = "{0} slot {2}")
    @CsvSource({
            "Confirm purchase, 3, 11, Shift-click to buy", "Buy a slot?, 3, 11, Shift-click to buy a slot",
            "New buy order, 4, 31, Shift-click to place buy order", "Sell an item, 6, 49, Shift-click to list for sale"
    })
    void markedButtonIgnoresOtherButtonsAndScrolling(String title, int rows, int slot, String marker) throws Exception {
        openMarked(title, rows, slot, marker);
        MenuLayout.Cell cell = cell(slot);
        for (int step : new int[]{1, -1}) {
            screen.mouseScrolled(cell.x() + 2, cell.y() + 2, 0, step);
        }
        screen.slotClicked(menu.getSlot(slot), slot, 0, ClickType.PICKUP);
        screen.slotClicked(menu.getSlot(slot), slot, 0, ClickType.QUICK_MOVE);
        click(slot, 1);
        click(slot, 2);
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        click(slot, 1);
        HELD_KEYS.clear();
        HELD_KEYS.add(InputConstants.KEY_LCONTROL);
        set(NativeMenuScreen.class, screen, "selected", slot);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, GLFW.GLFW_MOD_CONTROL);
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "{0} slot {2}")
    @CsvSource({
            "Confirm purchase, 3, 15, Shift-click to buy", "Sell an item, 6, 45, Shift-click to list for sale",
            "Sell an item, 4, 31, Shift-click to list for sale", "New buy order, 4, 27, Shift-click to place buy order",
            "Accept Coinflip?, 3, 11, Shift-click to buy", "Confirm purchase, 3, 11, Shift-click to sell",
            "Unknown chest, 3, 11, Shift-click to buy"
    })
    void markerOutsideItsOwnButtonChangesNothing(String title, int rows, int slot, String marker) throws Exception {
        openMarked(title, rows, slot, marker);
        assertEquals("Shift-click", name(slot));
        click(slot, 0);
        assertSent(slot, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0} slot {2}")
    @CsvSource({"Confirm purchase, 3, 11, 15, Shift-click to buy", "Sell an item, 6, 49, 45, Shift-click to list for sale"})
    void buttonBesideAMarkedOneKeepsItsOrdinaryClick(String title, int rows, int slot, int other, String marker) throws Exception {
        openMarked(title, rows, slot, marker);
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        click(other, 0);
        assertEquals(List.of(), sent);
        HELD_KEYS.clear();
        click(other, 0);
        assertSent(other, 0, ClickType.PICKUP);
    }

    @Test
    void markedPurchaseWhoseTermsChangedNeedsAnotherClick() throws Exception {
        openMarked("Confirm purchase", 3, 11, "Shift-click to buy");
        put(13, "Oak Log", "Price: 30 coins for 16 items, 1.88 coins each", "Per purchase: 16 items", "Stock: 64",
                "Buying: 32 items (2 purchases)", "Total: 60 coins", "Balance: 500 coins");
        click(11, 0);
        assertEquals(List.of(), sent);
        put(11, "Processing...");
        click(11, 0);
        click(11, 0);
        assertEquals(List.of(), sent, "a purchase on its way is not confirmed again");
        put(11, "Shift-click", "Shift-click to buy");
        screen.containerTick();
        click(11, 0);
        assertSent(11, 0, ClickType.QUICK_MOVE);
    }

    private void openMarked(String title, int rows, int slot, String marker) throws Exception {
        open(title, rows, Map.of());
        if (title.equals("Sell an item") && rows == 6) {
            fillSell(true);
        } else if (rows == 3) {
            put(11, "Confirm");
            put(13, "Oak Log", title.equals("Confirm sale")
                    ? new String[]{"Selling: 16", "Unit price: 5 coins", "You receive: 76 coins", "Buyer: Alex"} : MARKED_TERMS);
            put(15, "Cancel");
        } else {
            put(4, "Oak Log");
            put(27, "Back");
        }
        put(slot, "Shift-click", marker, "Buyers pay 20 coins and get 16 items.", "Balance: 500 coins");
        screen.containerTick();
    }

    private String lore(int slot) throws ReflectiveOperationException {
        return ((MenuEntry) ((Map<?, ?>) get("entries")).get(slot)).lore();
    }

    private void openConfirmation(String title, int width, int height, String... lore) throws Exception {
        open(title, 3, Map.of(11, "Confirm", 15, "Cancel"), width, height);
        put(13, "Oak Log", lore);
        screen.containerTick();
    }

    @Test
    void clickIsDroppedOnceAnotherContainerIsOpen() throws Exception {
        open("Confirm purchase", 3, 15);
        minecraft.player.containerMenu = new ChestMenu(MenuType.GENERIC_9x3, CONTAINER_ID + 1,
                minecraft.player.getInventory(), new SimpleContainer(27), 3);
        click(15, 0);
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "{0}: {1}/{2} to {3}/{4}")
    @CsvSource({
            "RTP Hub, Back, Page 1 of 2, , ",
            "Block limits, , Block limits, Back, Chests",
            "Block limits, Back, Chests, , Block limits",
            "Block limits, Back, Chests, Back, Furnaces"
    })
    void anotherViewInTheSameContainerClearsSearchPageAndSelection(
            String title, String back, String heading, String nextBack, String nextHeading) throws Exception {
        openSearchedList(title, back, heading);
        setView(nextBack, nextHeading);
        screen.containerTick();
        assertEquals("", get("query"));
        assertEquals("", ((EditBox) get("search")).getValue());
        assertEquals(0, get("page"));
        assertEquals(-1, get("selected"));
    }

    @Test
    void destinationListOpenedFromTheHubStartsClean() throws Exception {
        openTeleports(true);
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        moveTo(20, InputConstants.KEY_LEFT);
        tap(InputConstants.KEY_RETURN);
        assertNotNull(cell(RtpView.CONFIRM));
        assertEquals(20, get("selected"));

        setView("Back", "Page 1 of 2");
        screen.containerTick();
        assertEquals("", get("query"));
        assertEquals(0, get("page"));
        assertEquals(-1, get("selected"));
        assertNull(cell(RtpView.CONFIRM));
        assertTrue(((EditBox) get("search")).visible);
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "{0}: {1}/{2} to {3}/{4}")
    @CsvSource({
            "RTP Hub, Back, Page 1 of 2, Back, Page 2 of 2",
            "Block limits, , Block limits, , Block limits",
            "Block limits, Back, Chests, Back, Chests"
    })
    void redrawOfTheSameViewKeepsSearchPageAndSelection(
            String title, String back, String heading, String nextBack, String nextHeading) throws Exception {
        openSearchedList(title, back, heading);
        Object query = get("query");
        Object page = get("page");
        Object selected = get("selected");
        setView(nextBack, nextHeading);
        put(53, "Close now");
        screen.containerTick();
        assertEquals("Close now", name(53));
        assertEquals(query, get("query"));
        assertEquals(page, get("page"));
        assertEquals(selected, get("selected"));
    }

    @ParameterizedTest(name = "challenge {0} reroll {1}")
    @CsvSource({"9, 18", "13, 22", "17, 26", "27, 36", "31, 40", "35, 44"})
    void rerollIsNamedAfterTheChallengeAboveIt(int challenge, int reroll) throws Exception {
        open("Daily Challenges", 5, Map.of(challenge, "Mine stone", reroll, "Reroll"));
        assertEquals("Mine stone", name(challenge));
        assertEquals("Reroll: Mine stone", name(reroll));

        put(challenge, "Catch fish");
        screen.containerTick();
        assertEquals("Reroll: Catch fish", name(reroll));
    }

    @Test
    void rerollWithoutAChallengeKeepsItsOwnName() throws Exception {
        open("Daily Challenges", 5, Map.of(12, "Mine stone", 22, "Reroll"));
        assertEquals("Reroll", name(22));
    }

    @Test
    void rerollIsClickedThroughTheButtonInsideItsChallenge() throws Exception {
        openChallenge();
        assertNull(cell(22), "the reroll must not get a card of its own");

        MenuLayout.Cell button = rerollButton();
        screen.mouseClicked(button.x() + 1, button.y() + 1, 0);
        assertSent(22, 0, ClickType.PICKUP);
    }

    @Test
    void shiftClickOnAnInlineRerollNeverSendsPickup() throws Exception {
        openChallenge();
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        MenuLayout.Cell button = rerollButton();
        screen.mouseClicked(button.x() + 1, button.y() + 1, 0);
        assertSent(22, 0, ClickType.QUICK_MOVE);
    }

    @Test
    void restOfTheChallengeCardStillTracksTheChallenge() throws Exception {
        openChallenge();
        MenuLayout.Cell card = cell(13);
        screen.mouseClicked(card.x() + 2, card.y() + 2, 0);
        assertSent(13, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0} with {2} in slot {3}")
    @CsvSource({
            "Marketplace, 6, Search, 39, true",
            "Marketplace, 6, Item, 11, false",
            "Wardrobe, 6, Item, 11, true",
            "RTP Hub, 6, Back, 45, true",
            "RTP Hub, 6, Item, 11, false",
            "Shops, 6, Search, 39, false",
            "Buy orders, 6, Search, 39, false",
            "Admin shop, 6, Search, 39, false",
            "Economy Menu, 3, Item, 11, false",
            "Daily Rewards, 3, Item, 11, false",
            "Today, 5, Item, 11, false",
            "Daily Challenges, 5, Item, 11, false",
            "Block limits, 6, Back, 45, false",
            "Unknown chest, 3, Item, 11, false"
    })
    void onlyListingsDestinationsAndWardrobeAreSearchable(
            String title, int rows, String name, int slot, boolean expected) throws Exception {
        open(title, rows, Map.of(10, "Item", slot, name));
        type("item");
        assertEquals(expected, ((EditBox) get("search")).visible);
        assertEquals(expected ? "item" : "", get("query"));
        assertEquals(expected, screen.getFocused() == get("search"));
    }

    @Test
    void leavingADestinationListHidesTheSearchBar() throws Exception {
        open("RTP Hub", 6, Map.of(0, "Plains", 45, "Back"));
        type("pl");
        put(45, null);
        screen.containerTick();
        assertFalse(((EditBox) get("search")).visible);
        assertEquals("", get("query"));
        assertNull(screen.getFocused());
    }

    @ParameterizedTest(name = "key {0}")
    @ValueSource(ints = {InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER})
    void enterInTheMarketSearchOpensTheServerSearchOnce(int key) throws Exception {
        open("Marketplace", 6, Map.of(0, "Diamond", 39, "Search"));
        assertNull(cell(39), "the search bar replaces the search item");
        type("emerald");
        screen.keyPressed(key, 0, 0);
        screen.keyPressed(key, 0, 0);
        assertSent(39, 0, ClickType.PICKUP);
    }

    @Test
    void rightClickOnTheMarketSearchClearsTheServerSearch() throws Exception {
        open("Marketplace", 6, Map.of(0, "Diamond", 39, "Search"));
        HubLayout.Rect frame = (HubLayout.Rect) get("searchFrame");
        screen.mouseClicked(frame.x() + 4, frame.y() + 4, 1);
        assertSent(39, 1, ClickType.PICKUP);
    }

    @Test
    void marketSearchHintNamesTheActiveServerSearch() throws Exception {
        open("Marketplace", 6, Map.of(0, "Diamond", 39, "Search"));
        assertEquals("Search... (Enter: all listings)", searchHint(400));
        assertEquals("Enter: search all", searchHint(110));
        put(39, "Search", "Searching: emerald", "Right click to clear");
        screen.containerTick();
        assertEquals("Searching: emerald", searchHint(400));
    }

    @Test
    void enterInAnotherSearchSelectsTheFirstCard() throws Exception {
        open("RTP Hub", 6, Map.of(0, "Plains", 1, "Desert", 45, "Back"));
        assertEquals("Search...", searchHint(400));
        type("des");
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of(), sent);
        assertEquals(1, get("selected"));
    }

    @ParameterizedTest(name = "{0} and {1}")
    @CsvSource({"Plains, Desert", "Village, Woodland Mansion"})
    void biomesAndStructuresFilterFromTheSearchBarInsteadOfASearchButton(String first, String second) throws Exception {
        openDestinations(first, second);
        assertNull(cell(46), "the search button must not be shown");
        assertTrue(((EditBox) get("search")).visible);
        assertNotNull(cell(0));

        type(second.substring(0, 3));
        assertNull(cell(0));
        assertNotNull(cell(1));
        assertEquals(List.of(), sent, "filtering must not open the server's prompt");
    }

    @ParameterizedTest(name = "key {0}")
    @ValueSource(ints = {InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER})
    void enterInTheDestinationSearchSearchesTheServerOnce(int key) throws Exception {
        openDestinations("Plains", "Desert");
        type("village");
        screen.keyPressed(key, 0, 0);
        screen.keyPressed(key, 0, 0);
        assertSent(46, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"RTP Hub, 46", "Marketplace, 39"})
    void enterInABlankSearchSelectsTheFirstCard(String title, int searchSlot) throws Exception {
        open(title, 6, Map.of(0, "Item", 45, "Back", searchSlot, "Search"));
        type(" ");
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of(), sent);
        assertEquals(0, get("selected"));
    }

    @Test
    void destinationSearchHintNamesTheActiveServerSearch() throws Exception {
        openDestinations("Plains", "Desert");
        assertEquals("Search... (Enter: all destinations)", searchHint(400));
        assertEquals("Enter: search all", searchHint(110));
        put(49, "Page 1 of 1", "2 destinations", "Search: village", "Balance: 10");
        screen.containerTick();
        assertEquals("Search: village", searchHint(400));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"RTP Hub, 46, Search destinations", "Marketplace, 39, Search"})
    void serverSearchAnswersThePromptWithoutShowingIt(String title, int searchSlot, String promptTitle) throws Exception {
        open(title, 6, Map.of(0, "Item", 45, "Back", searchSlot, "Search"));
        AnvilScreen prompt = searchServer("village", promptTitle);
        assertTrue(opening(screen, prompt).isCanceled());

        Forward search = new Forward(CONTAINER_ID, searchSlot, 0, ClickType.PICKUP);
        assertEquals(List.of(search, "village"), ACTIONS);
        screen.containerTick();
        assertEquals(List.of(search, "village", CONFIRM), ACTIONS);
        for (int tick = 0; tick < ServerSearch.CLICK_INTERVAL_TICKS; tick++) {
            screen.containerTick();
        }
        assertEquals(List.of(search, "village", CONFIRM, CONFIRM), ACTIONS, "an ignored click must be repeated");
        assertNull(minecraft.screen);
    }

    @Test
    void serverSearchWithoutMatchesLeavesTheTextToTheTextPrompt() throws Exception {
        openDestinations("Plains", "Desert");
        AnvilScreen prompt = searchServer("vilage", "Search destinations");
        opening(screen, prompt);
        fill(prompt.getMenu(), "vilage", "No matches");
        ACTIONS.clear();
        screen.containerTick();

        TextPromptScreen shown = assertInstanceOf(TextPromptScreen.class, minecraft.screen);
        shown.init(minecraft, 960, 540);
        assertEquals("vilage", input(shown).getValue());
        assertEquals("No matches", TextPromptScreen.error(prompt.getMenu()));
        assertEquals(List.of(), ACTIONS);
        assertNull(get("serverSearch"));
    }

    @Test
    void unansweredServerSearchShowsTheTextPrompt() throws Exception {
        openDestinations("Plains", "Desert");
        opening(screen, searchServer("village", "Search destinations"));
        for (int tick = 0; tick < ServerSearch.TIMEOUT_TICKS; tick++) {
            screen.containerTick();
        }
        assertNull(minecraft.screen);
        screen.containerTick();
        assertInstanceOf(TextPromptScreen.class, minecraft.screen);
    }

    @Test
    void serverSearchStopsOnceItsPromptIsGone() throws Exception {
        openDestinations("Plains", "Desert");
        opening(screen, searchServer("village", "Search destinations"));
        minecraft.player.containerMenu = menu;
        ACTIONS.clear();
        screen.containerTick();
        assertEquals(List.of(), ACTIONS);
        assertNull(get("serverSearch"));
    }

    @ParameterizedTest(name = "{0} from our menu {1}")
    @CsvSource({
            "Shop name, true, true",
            "Shop name, false, true",
            "Quantity, false, true",
            "Name your pet, true, true",
            "Name your pet, false, false"
    })
    void anvilPromptsOfMenusBecomeTextPrompts(String title, boolean fromMenu, boolean replaced) throws Exception {
        open("Marketplace", 6, 0);
        AnvilScreen anvil = anvil(Component.literal(title));
        ScreenEvent.Opening event = opening(fromMenu ? screen : null, anvil);
        assertFalse(event.isCanceled());
        assertEquals(replaced, event.getNewScreen() instanceof TextPromptScreen);
        assertEquals(!replaced, event.getNewScreen() == anvil);
    }

    @ParameterizedTest(name = "from our menu {0}")
    @ValueSource(booleans = {true, false})
    void realAnvilsStayVanilla(boolean fromMenu) throws Exception {
        open("Marketplace", 6, 0);
        AnvilScreen anvil = anvil(Component.translatable("container.repair"));
        assertSame(anvil, opening(fromMenu ? screen : null, anvil).getNewScreen());
    }

    @Test
    void promptThatTurnsOutToBeAnEmptyAnvilGoesBackToVanilla() throws Exception {
        open("Marketplace", 6, 0);
        AnvilScreen anvil = anvil(Component.literal("Renamed anvil"));
        TextPromptScreen prompt = (TextPromptScreen) opening(screen, anvil).getNewScreen();
        prompt.init(minecraft, 960, 540);
        anvil.getMenu().initializeContents(1, List.of(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY), ItemStack.EMPTY);
        prompt.tick();

        assertEquals(AnvilScreen.class, minecraft.screen.getClass());
        assertSame(minecraft.screen, opening(prompt, minecraft.screen).getNewScreen());
    }

    @Test
    void textPromptWaitsForTheServersTextAndThenReplacesIt() throws Exception {
        TextPromptScreen prompt = prompt("Shop name");
        prompt.charTyped('x', 0);
        prompt.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        prompt.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of(), ACTIONS);

        fill((AnvilMenu) minecraft.player.containerMenu, "Steve's Shop", null);
        prompt.tick();
        assertEquals("Steve's Shop", input(prompt).getValue());
        assertEquals(List.of(), ACTIONS);
        prompt.charTyped('G', 0);
        prompt.charTyped('o', 0);
        assertEquals("Go", input(prompt).getValue());
        prompt.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        prompt.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of("G", "Go", "Go", CONFIRM), ACTIONS);
    }

    @Test
    void confirmButtonSendsTheNameAndTakesTheResult() throws Exception {
        TextPromptScreen prompt = filledPrompt("Shop name", "Steve's Shop");
        press(prompt, "Confirm");
        assertEquals(List.of("Steve's Shop", CONFIRM), ACTIONS);
        assertEquals(0, closedContainers);
    }

    @ParameterizedTest(name = "escape {0}")
    @ValueSource(booleans = {true, false})
    void cancelAndEscapeCloseTheTextPrompt(boolean escape) throws Exception {
        TextPromptScreen prompt = filledPrompt("Shop name", "Steve's Shop");
        if (escape) {
            prompt.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        } else {
            press(prompt, "Cancel");
        }
        assertEquals(1, closedContainers);
        assertEquals(List.of(), ACTIONS);
    }

    @Test
    void enterHeldSinceBeforeTheTextPromptDoesNotConfirmIt() throws Exception {
        HELD_KEYS.add(InputConstants.KEY_RETURN);
        TextPromptScreen prompt = filledPrompt("Quantity", "1");
        prompt.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of(), ACTIONS);
        prompt.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        prompt.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of("1", CONFIRM), ACTIONS);
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "427, 240", "1920, 1080"})
    void textPromptStaysCenteredAndKeepsItsTextWhenResized(int width, int height) throws Exception {
        TextPromptScreen prompt = filledPrompt("Shop name", "Steve's Shop");
        prompt.charTyped('G', 0);
        ACTIONS.clear();
        prompt.resize(minecraft, width, height);
        HubLayout.Rect box = (HubLayout.Rect) field(TextPromptScreen.class, "box").get(prompt);
        assertEquals("G", input(prompt).getValue());
        assertEquals(List.of(), ACTIONS);
        assertTrue(box.x() >= 0 && box.y() >= 0 && box.right() <= width && box.bottom() <= height);
        assertEquals(width - box.right(), box.x(), 1);
        assertEquals(height - box.bottom(), box.y(), 1);
    }

    @Test
    void headerIsRequestedOnOpenAndEveryHundredTicks() throws Exception {
        open("RTP Hub", 6, 0);
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        screen.init(minecraft, 960, 540);
        assertEquals(1, sentPackets);
        for (int tick = 1; tick < 100; tick++) {
            screen.containerTick();
        }
        assertEquals(1, sentPackets);
        screen.containerTick();
        assertEquals(2, sentPackets);
        for (int tick = 0; tick < 100; tick++) {
            screen.containerTick();
        }
        assertEquals(3, sentPackets);
    }

    @ParameterizedTest(name = "{0} slot {2} searching {3}")
    @CsvSource({
            "Daily Challenges, 5, 0, false",
            "RTP Hub, 6, 45, false",
            "RTP Hub, 6, 45, true",
            "Block limits, 6, 45, false",
            "Listing, 4, 27, false"
    })
    void escapeInASubviewGoesBackOnce(String title, int rows, int back, boolean searching) throws Exception {
        open(title, rows, Map.of(back, "Back", 10, "Item"));
        if (searching) {
            type("item");
        }
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        assertSent(back, 0, ClickType.PICKUP);
        assertClosed(0);
    }

    @ParameterizedTest(name = "{0} back {2}")
    @CsvSource({
            "Today, 5, 0",
            "Wardrobe, 6, 46",
            "RTP Hub, 6,",
            "Block limits, 6,",
            "Unknown chest, 3,"
    })
    void escapeInARootViewClosesWithoutClicking(String title, int rows, Integer back) throws Exception {
        open(title, rows, back == null ? Map.of(10, "Item") : Map.of(back, "Back", 10, "Item"));
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        assertEquals(List.of(), sent);
        assertClosed(1);
    }

    @ParameterizedTest(name = "{0} back {2}")
    @CsvSource({
            "Today, 5, 0",
            "Wardrobe, 6, 46",
            "RTP Hub, 6,",
            "Unknown chest, 3,"
    })
    void escapeInARootViewReturnsHomeWhenTheServerSupportsIt(String title, int rows, Integer back) throws Exception {
        open(title, rows, back == null ? Map.of(10, "Item") : Map.of(back, "Back", 10, "Item"));
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        assertInstanceOf(BetterUiScreen.class, minecraft.screen);
        assertEquals(2, sentPackets, "the page request and the closed container");
        assertEquals(List.of(), sent);
        assertClosed(0);
    }

    @Test
    void escapeInTheWardrobeLeavesOneThingAtATime() throws Exception {
        DressLayout layout = openWardrobe();
        type("ha");
        clickMiddle(layout.options());
        openPopup();

        tap(InputConstants.KEY_ESCAPE);
        assertEquals(List.of(), popup());
        assertTrue(dressRoom().drawerOpen());

        tap(InputConstants.KEY_ESCAPE);
        assertFalse(dressRoom().drawerOpen());
        assertEquals("ha", get("query"));

        tap(InputConstants.KEY_ESCAPE);
        assertEquals("", get("query"));
        assertClosed(0);

        tap(InputConstants.KEY_ESCAPE);
        assertEquals(List.of(), sent);
        assertClosed(1);
    }

    @ParameterizedTest(name = "slot {0} shift {1}")
    @CsvSource({"1, false", "1, true", "45, false", "45, true", "53, false", "53, true"})
    void wardrobeNavigationSendsOnePlainLeftClick(int slot, boolean shift) throws Exception {
        DressLayout layout = openWardrobe();
        if (shift) {
            HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        }
        clickMiddle(switch (slot) {
            case 45 -> layout.previous();
            case 53 -> layout.next();
            default -> layout.tabs().get(slot);
        });
        assertSent(slot, 0, ClickType.PICKUP);
    }

    @Test
    void wardrobeCardOnlyPreviewsUntilItsActionIsPressed() throws Exception {
        DressLayout layout = openWardrobe();
        HubLayout.Rect action = layout.action();
        clickMiddle(layout.card(0, 0));
        screen.mouseClicked(action.x() + 2, action.y() + 2, 1);
        assertEquals(List.of(), sent);

        // Like the real client, which holds the clicked item until the server answers.
        menu.setCarried(new ItemStack(Items.ENDER_PEARL));
        clickMiddle(action);
        clickMiddle(action);
        assertSent(9, 0, ClickType.PICKUP);
    }

    @Test
    void enterInTheWardrobeCommitsOncePerPress() throws Exception {
        openWardrobe();
        tap(InputConstants.KEY_RETURN);
        assertEquals(List.of(), sent, "nothing is previewed yet");

        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        menu.incrementStateId();
        screen.containerTick();
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertSent(9, 0, ClickType.PICKUP);

        screen.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(2, sent.size());
    }

    @Test
    void arrowsInTheWardrobeSearchStayInTheSearch() throws Exception {
        openWardrobe();
        type("ha");
        EditBox search = (EditBox) get("search");
        screen.keyPressed(InputConstants.KEY_LEFT, 0, 0);
        assertEquals(1, search.getCursorPosition());
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        assertSame(search, screen.getFocused());
        assertNull(dressRoom().model().selected());

        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(9, dressRoom().model().selected().entry().slot());
        assertEquals(List.of(), sent);
    }

    @Test
    void openWardrobeDrawerHidesTheSearchField() throws Exception {
        DressLayout layout = openWardrobe();
        EditBox search = (EditBox) get("search");
        type("ha");
        clickMiddle(layout.options());
        assertFalse(search.visible);
        assertNull(screen.getFocused());
        clickMiddle(dressRoom().layout().toggles().getFirst());
        assertSent(48, 0, ClickType.PICKUP);

        tap(InputConstants.KEY_ESCAPE);
        assertTrue(search.visible);
        assertEquals("ha", get("query"));
    }

    @Test
    void settingsButtonOffersClassicViewAndSettings() throws Exception {
        open("RTP Hub", 6, 0);
        openPopup();
        assertEquals(List.of("Classic view", "Better UI settings"),
                popup().stream().map(choice -> choice.getMessage().getString()).toList());
        assertEquals(List.of(), sent);
        assertClosed(0);
    }

    @Test
    void escapeDismissesTheSettingsPopupOnlyOnceWhileHeld() throws Exception {
        open("RTP Hub", 6, Map.of(0, "Plains", 45, "Back"));
        openPopup();
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        assertEquals(List.of(), popup());
        assertEquals(List.of(), sent);
        assertClosed(0);
    }

    @Test
    void clickOutsideTheSettingsPopupOnlyDismissesIt() throws Exception {
        open("Shops", 6, 0);
        openPopup();
        click(0, 0);
        assertEquals(List.of(), popup());
        assertEquals(List.of(), sent);
        click(0, 0);
        assertSent(0, 0, ClickType.PICKUP);
    }

    @Test
    void settingsPopupKeepsClicksAndScrollingFromTheMenu() throws Exception {
        openSearchedList("Block limits", null, "Block limits");
        Object page = get("page");
        openPopup();
        FlatButton first = popup().getFirst();
        screen.mouseClicked(first.getX() - 2, first.getY() - 2, 0);
        screen.mouseScrolled(0, 0, 0, 1);
        assertEquals(2, popup().size());
        assertEquals(page, get("page"));
        assertEquals(List.of(), sent);
    }

    @Test
    void classicViewKeepsTheContainerOpen() throws Exception {
        open("RTP Hub", 6, 0);
        openPopup();
        press(popup().getFirst());
        assertSame(menu, assertInstanceOf(ContainerScreen.class, minecraft.screen).getMenu());
        assertEquals(List.of(), sent);
        assertClosed(0);
    }

    @Test
    void settingsCloseTheContainerFirst() throws Exception {
        open("RTP Hub", 6, 0);
        openPopup();
        press(popup().getLast());
        assertInstanceOf(BetterUiConfigScreen.class, minecraft.screen);
        assertEquals(List.of(), sent);
        assertEquals(1, closedContainers);
        assertEquals(0, closedScreens);
    }

    @Test
    void keyThatOpensTheSettingsPopupDoesNotPickAChoice() throws Exception {
        open("RTP Hub", 6, 0);
        screen.setFocused((FlatButton) get("settingsButton"));
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(2, popup().size());
        assertNull(minecraft.screen);

        screen.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertInstanceOf(ContainerScreen.class, minecraft.screen);
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "{0}: {2}")
    @CsvSource({
            "Unknown chest, 3, Plain item, true",
            "Sell an item, 4, Click an item in your inventory, true",
            "Sell an item, 6, Click to change, true",
            "Marketplace, 6, Click to view, false",
            "Wardrobe, 6, Click an item in your inventory, false"
    })
    void inventoryIsOfferedOnlyWhereItIsNeeded(String title, int rows, String lore, boolean expected) throws Exception {
        open(title, rows, 10);
        put(10, "Item", lore);
        screen.containerTick();
        assertEquals(expected, ((FlatButton) get("inventoryButton")).visible);
    }

    @ParameterizedTest(name = "{0} on {2}x{3}")
    @CsvSource({
            "Remove listing?, 3, 320, 240", "Remove listing?, 3, 960, 540",
            "Cancel buy order?, 3, 320, 240", "Confirm purchase, 3, 960, 540",
            "My shop, 6, 320, 240", "Daily Challenges, 5, 320, 240", "Level, 3, 960, 540",
            "Unknown chest, 3, 320, 240", "Unknown chest, 3, 960, 540", "Today, 3, 960, 540"
    })
    void dialogsAndSubmenusNameThemselvesAboveTheirItems(String title, int rows, int width, int height) throws Exception {
        Map<Integer, String> names = new HashMap<>();
        for (int slot = 0; slot < rows * 9; slot++) {
            names.put(slot, "Item " + slot);
        }
        open(title, rows, names, width, height);

        HubLayout.Rect area = assertHeadingFits(title);
        List<MenuLayout.Cell> cells = ((MenuLayout) get("layout")).cells();
        assertFalse(cells.isEmpty());
        assertTrue(cells.stream().allMatch(cell -> cell.y() >= area.bottom()), "an item covers the title");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Marketplace, 6", "Today, 5", "RTP Hub, 6", "Block limits, 6", "Wardrobe, 6"})
    void menusNamedByTheirTabHaveNoSecondTitle(String title, int rows) throws Exception {
        open(title, rows, 10);
        assertEquals("", call("heading"));
        assertEquals(0, call("toolbarHeight"));
    }

    @ParameterizedTest(name = "{0} on {1}x{2}")
    @CsvSource({
            "Bob's shop, 320, 240", "Bob's shop, 640, 360", "Bob's shop, 960, 540", "Today, 320, 240", "Wardrobe, 960, 540",
            "The Grand Emporium of Everything, 320, 240"
    })
    void playerShopKeepsItsNameAboveTheSearch(String title, int width, int height) throws Exception {
        open(title, 6, playerShop(), width, height);

        HubLayout.Rect area = assertHeadingFits(title);
        HubLayout.Rect frame = assertSearchFits();
        assertTrue(frame.y() >= area.bottom(), () -> frame + " covers " + area);
        assertTrue(((MenuLayout) get("layout")).cells().stream().allMatch(cell -> cell.y() >= area.bottom()), "an item covers the name");
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "427, 240", "640, 360", "960, 540", "1920, 1080"})
    void marketKeepsRoomToSearch(int width, int height) throws Exception {
        openShop("Marketplace", width, height);
        assertSearchFits();
    }

    private HubLayout.Rect assertSearchFits() throws ReflectiveOperationException {
        HubLayout.Rect frame = (HubLayout.Rect) get("searchFrame");
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        assertTrue(((EditBox) get("search")).visible);
        assertTrue(frame.width() >= 100 && frame.x() >= content.x() && frame.right() <= content.right(), () -> frame + " in " + content);
        assertCellsApart();
        for (MenuLayout.Cell cell : ((MenuLayout) get("layout")).cells()) {
            assertTrue(box(cell).intersect(frame).width() <= 0 || box(cell).intersect(frame).height() <= 0, () -> cell + " covers " + frame);
        }
        return frame;
    }

    private void assertCellsApart() throws ReflectiveOperationException {
        List<MenuLayout.Cell> cells = ((MenuLayout) get("layout")).cells();
        for (MenuLayout.Cell one : cells) {
            for (MenuLayout.Cell other : cells) {
                HubLayout.Rect shared = box(one).intersect(box(other));
                assertTrue(one == other || shared.width() <= 0 || shared.height() <= 0, () -> one + " covers " + other);
            }
        }
    }

    private static HubLayout.Rect box(MenuLayout.Cell cell) {
        return new HubLayout.Rect(cell.x(), cell.y(), cell.width(), cell.height());
    }

    private HubLayout.Rect assertHeadingFits(String title) throws ReflectiveOperationException {
        HubLayout.Rect area = (HubLayout.Rect) get("headingArea");
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        FlatButton inventory = (FlatButton) get("inventoryButton");
        int right = inventory.visible ? inventory.getX() : content.right();
        assertEquals(title, call("heading"));
        assertTrue(area.width() >= UiFonts.select(minecraft.font).width(title), () -> title + " is cut off in " + area);
        assertTrue(area.x() >= content.x() && area.y() >= content.y() && area.right() <= right, () -> area + " leaves " + content);
        return area;
    }

    private static Map<Integer, String> playerShop() {
        return Map.ofEntries(Map.entry(0, "Diamond"), Map.entry(36, "Browse shops"), Map.entry(37, "Categories"),
                Map.entry(38, "Sort: Newest"), Map.entry(39, "Search"), Map.entry(40, "Favorites only: off"),
                Map.entry(41, "Featured only: off"), Map.entry(42, "Buy orders"), Map.entry(44, "Add to favorites"),
                Map.entry(46, "Back"), Map.entry(47, "Inbox"), Map.entry(49, "Balance: $10"), Map.entry(51, "My shop"));
    }

    @Test
    void pageButtonsAppearOnlyWithSeveralPages() throws Exception {
        open("Block limits", 6, 0);
        assertFalse(((FlatButton) get("previous")).visible);
        assertFalse(((FlatButton) get("next")).visible);

        openSearchedList("Block limits", null, "Block limits");
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        for (String name : List.of("previous", "next")) {
            FlatButton button = (FlatButton) get(name);
            assertTrue(button.visible);
            assertTrue(button.getX() >= content.x() && button.getRight() <= content.right()
                    && button.getY() >= content.y() && button.getBottom() <= content.bottom(), () -> name + " leaves " + content);
        }
        int page = (int) get("page");
        press((FlatButton) get("previous"));
        assertEquals(page - 1, get("page"));
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "{0} slot {2} {3}")
    @CsvSource({
            "Daily Challenges, 5, 0, Back, 0",
            "RTP Hub, 6, 45, Back, 45",
            "Block limits, 6, 45, Back, 45",
            "Listing, 4, 27, Back, 27",
            "RTP Hub, 6, 53, Close, -1",
            "RTP Hub, 6, 10, Back, -1",
            "Today, 5, 0, Back, -1",
            "Wardrobe, 6, 46, Back, -1"
    })
    void onlyABackControlInASubviewIsTheBackSlot(String title, int rows, int slot, String name, int expected) {
        MenuEntry entry = new MenuEntry(slot, name, "", MenuKind.detect(title, rows).role(title, rows, slot));
        assertEquals(expected, NativeMenuScreen.backSlot(title, List.of(entry)));
    }

    @ParameterizedTest(name = "{0}: {3}")
    @CsvSource({
            "Today, 5, 0, Back, false,",
            "Today, 5, 40, Daily Challenges, false,",
            "Wardrobe, 6, 0, Titles, false,",
            "Wardrobe, 6, 46, Back, false,",
            "Wardrobe, 6, 48, Level up effects: on, false,",
            "Wardrobe, 6, 53, Next page, false,",
            "RTP Hub, 6, 45, Back, false,",
            "RTP Hub, 6, 46, Search, false,",
            "RTP Hub, 6, 50, Next, false,",
            "RTP Hub, 6, 52, Mod: All, false,",
            "RTP Hub, 6, 53, Close, false,",
            "Block limits, 6, 53, Close, false,",
            "Wardrobe, 6, 9, Ember, false,",
            "RTP Hub, 6, 0, Plains, true, Biome from Minecraft|Price: $250.00|Cooldown: 5m|Click to teleport",
            "Marketplace, 6, 0, Diamond, true, Price: $250.00 each|Stock: 64|Shop: Gems (Alex)|Click to view"
    })
    void onlyCardsShowAChestIcon(String title, int rows, int slot, String name, boolean expected, String lore) {
        assertEquals(expected, showsIcon(title, rows, slot, name, lore));
    }

    @ParameterizedTest(name = "{0}: {3}")
    @CsvSource({
            "Sell an item, 4, 10, Quantity 1,",
            "Sell an item, 4, 14, Quantity: 1, Click to type an amount",
            "Sell an item, 4, 20, Set unit price, Click to type a price",
            "Sell an item, 4, 20, Unit price: $250.00, Click to type a price",
            "Sell an item, 4, 24, Category: Blocks, Click to change",
            "New Coinflip, 3, 10, Side: Heads, Click to switch",
            "New Coinflip, 3, 16, Custom amount, Min: $1.00|Max: $500.00",
            "RTP Hub, 6, 20, Random teleport, Price: free|Cooldown: none|Click to teleport",
            "RTP Hub, 6, 22, Biomes, Pick the biome you land in",
            "RTP Hub, 6, 24, Structures, Teleport near a structure"
    })
    void actionCardsShowNoChestIcon(String title, int rows, int slot, String name, String lore) {
        assertEquals(MenuKind.Role.CARD, MenuKind.detect(title, rows).role(title, rows, slot));
        assertFalse(showsIcon(title, rows, slot, name, lore));
    }

    private static boolean showsIcon(String title, int rows, int slot, String name, String lore) {
        MenuKind kind = MenuKind.detect(title, rows);
        String lines = lore == null ? "" : lore.replace('|', '\n');
        return MenuPainter.showIcon(kind, new MenuEntry(slot, name, lines, kind.role(title, rows, slot)));
    }

    @ParameterizedTest(name = "{0} on {2}x{3}")
    @CsvSource({
            "Today, 5, 320, 240", "Today, 5, 640, 360", "Today, 5, 1920, 1080",
            "Marketplace, 6, 320, 240", "Marketplace, 6, 640, 360", "Marketplace, 6, 1920, 1080",
            "Listing, 4, 320, 240", "My shop, 6, 320, 240", "Level, 3, 320, 240", "Daily Challenges, 5, 320, 240",
            "Daily Rewards, 6, 320, 240", "Remove listing?, 3, 320, 240", "Coinflip, 3, 320, 240"
    })
    void everyItemIsDrawnInsideTheModalBelowItsNavigation(String title, int rows, int width, int height) throws Exception {
        Map<Integer, String> names = new HashMap<>();
        for (int slot = 0; slot < rows * 9; slot++) {
            names.put(slot, "Item " + slot);
        }
        open(title, rows, names, width, height);
        assertCellsInsideModal();
    }

    @ParameterizedTest(name = "hub {0} on {1}x{2}")
    @CsvSource({
            "true, 320, 240", "true, 640, 360", "true, 1920, 1080",
            "false, 320, 240", "false, 640, 360", "false, 1920, 1080"
    })
    void teleportMenusStayInsideTheModalWhileConfirming(boolean hub, int width, int height) throws Exception {
        openTeleports(hub, width, height);
        assertCellsInsideModal();
        click(hub ? 20 : 0, 0);
        if (!hub) {
            click(RtpView.TELEPORT, 0);
        }
        assertNotNull(cell(RtpView.CONFIRM));
        assertNotNull(cell(RtpView.CANCEL));
        assertCellsInsideModal();
        assertCellsApart();
    }

    private void assertCellsInsideModal() throws ReflectiveOperationException {
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        List<MenuLayout.Cell> cells = ((MenuLayout) get("layout")).cells();

        assertTrue(cells.size() > 1);
        for (MenuLayout.Cell cell : cells) {
            assertTrue(cell.x() >= content.x() && cell.x() + cell.width() <= content.right()
                    && cell.y() >= content.y() && cell.y() + cell.height() <= content.bottom(), () -> cell + " leaves " + content);
        }
    }

    @Test
    void navigationCloseButtonClosesWithoutClickingAnItem() throws Exception {
        open("RTP Hub", 6, Map.of(45, "Back", 0, "Plains"));
        ModalShell shell = ModalShell.of(960, 540);
        screen.mouseClicked(shell.x() + shell.width() - 4, shell.y() + 13, 0);
        assertEquals(List.of(), sent);
        assertClosed(1);
    }

    private static void assertClosed(int times) {
        assertEquals(times, closedContainers, "closed containers");
        assertEquals(times, closedScreens, "closed screens");
    }

    private void openSearchedList(String title, String back, String heading) throws Exception {
        Map<Integer, String> names = new HashMap<>();
        for (int slot = 0; slot < 45; slot++) {
            names.put(slot, "Place " + slot);
        }
        names.put(53, "Close");
        if (back != null) {
            names.put(45, back);
        }
        if (heading != null) {
            names.put(49, heading);
        }
        open(title, 6, names, 320, 240);
        boolean searchable = title.equals("RTP Hub") && back != null;
        if (searchable) {
            type("p");
        }
        screen.mouseScrolled(0, 0, 0, -1);
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        assertEquals(searchable ? "p" : "", get("query"));
        assertTrue((int) get("page") > 0, "the list must span pages");
        assertTrue((int) get("selected") >= 0, "a card must be selected");
    }

    private DressLayout openWardrobe() throws Exception {
        open("Wardrobe", 6, Map.of(0, "Titles", 1, "Badges", 9, "Halo", 10, "Crown",
                45, "Previous page", 46, "Back", 48, "Level up effects: on", 53, "Next page"));
        put(9, "Halo", "Owned - click to equip");
        put(10, "Crown", "Owned - click to equip");
        screen.containerTick();
        return dressRoom().layout();
    }

    private DressRoom dressRoom() throws ReflectiveOperationException {
        return (DressRoom) get("dressRoom");
    }

    private void openPopup() throws ReflectiveOperationException {
        clickMiddle(((ModalShell) get("shell")).settingsArea(UiFonts.select(minecraft.font)::width));
    }

    @SuppressWarnings("unchecked")
    private List<FlatButton> popup() throws ReflectiveOperationException {
        return (List<FlatButton>) get("popup");
    }

    private void press(FlatButton button) {
        screen.mouseClicked(button.getX() + 2, button.getY() + 2, 0);
    }

    private void clickMiddle(HubLayout.Rect area) {
        screen.mouseClicked(area.x() + area.width() / 2.0, area.y() + area.height() / 2.0, 0);
    }

    private void tap(int key) {
        screen.keyPressed(key, 0, 0);
        screen.keyReleased(key, 0, 0);
    }

    private void openDestinations(String first, String second) throws Exception {
        open("RTP Hub", 6, Map.of(0, first, 1, second, 45, "Back", 46, "Search", 49, "Page 1 of 2", 53, "Close"));
    }

    private void openTeleports(boolean hub) throws Exception {
        openTeleports(hub, 960, 540);
    }

    // The items Better-RTP sends for its hub and for one page of biomes.
    private void openTeleports(boolean hub, int width, int height) throws Exception {
        open("RTP Hub", 6, hub
                ? Map.of(4, "Your status", 20, "Random teleport", 22, "Biomes", 24, "Structures", 40, "Search", 49, "Close")
                : Map.of(0, "Plains", 1, "Desert", 45, "Back", 46, "Search", 48, "Previous page", 49, "Page 2 of 3",
                        50, "Next page", 52, "Mod: All", 53, "Close"), width, height);
        if (hub) {
            put(4, "Your status", "Balance: $500.00", "Ready to teleport");
            put(20, "Random teleport", "Price: $250.00", "Cooldown: 5m", "Click to teleport");
        } else {
            put(0, "Plains", "Biome from Minecraft", "Price: $250.00", "Cooldown: 5m", "Click to teleport");
            put(1, "Desert", "Biome from Minecraft", "Price: $250.00", "Cooldown: 5m", "Click to teleport");
        }
        screen.containerTick();
    }

    private void openShop(String title, int width, int height) throws Exception {
        open(title, 6, playerShop(), width, height);
        put(0, "Diamond", "Price: $5.00 each", "Stock: 5", "Click to view");
        put(1, "Emerald", "Price: $7.00 each", "Stock: 9", "Click to view");
        screen.containerTick();
    }

    private RecordingView openCustom(String title) throws Exception {
        openShopOrTeleports(title);
        RecordingView custom = new RecordingView();
        set(NativeMenuScreen.class, screen, title.equals("RTP Hub") ? "rtpView" : "shopView", custom);
        screen.init(minecraft, 960, 540);
        custom.calls.clear();
        return custom;
    }

    private void openShopOrTeleports(String title) throws Exception {
        if (title.equals("RTP Hub")) {
            openTeleports(false);
        } else {
            openShop(title, 960, 540);
        }
    }

    private void moveTo(int cell, int key) throws ReflectiveOperationException {
        for (int step = 0; step < 20 && !get("selected").equals(cell); step++) {
            tap(key);
        }
        assertEquals(cell, get("selected"), "the arrow keys must reach the cell");
    }

    private AnvilScreen searchServer(String text, String promptTitle) throws Exception {
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        type(text);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        return anvil(Component.literal(promptTitle));
    }

    private static AnvilScreen anvil(Component title) {
        Inventory inventory = minecraft.player.getInventory();
        AnvilMenu anvil = new AnvilMenu(PROMPT_ID, inventory);
        minecraft.player.containerMenu = anvil;
        return new AnvilScreen(anvil, inventory, title);
    }

    private static ScreenEvent.Opening opening(Screen from, Screen to) {
        ScreenEvent.Opening event = new ScreenEvent.Opening(from, to);
        ClientUi.onScreenOpening(event);
        return event;
    }

    private static void fill(AnvilMenu anvil, String text, String error) {
        ItemStack input = new ItemStack(Items.PAPER);
        input.set(DataComponents.CUSTOM_NAME, Component.literal(text));
        ItemStack result = new ItemStack(error == null ? Items.PAPER : Items.BARRIER);
        result.set(DataComponents.CUSTOM_NAME, Component.literal(error == null ? text : error));
        anvil.initializeContents(1, List.of(input, ItemStack.EMPTY, result), ItemStack.EMPTY);
    }

    private TextPromptScreen prompt(String title) throws Exception {
        open("Marketplace", 6, 0);
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        TextPromptScreen prompt = (TextPromptScreen) opening(screen, anvil(Component.literal(title))).getNewScreen();
        prompt.init(minecraft, 960, 540);
        return prompt;
    }

    private TextPromptScreen filledPrompt(String title, String text) throws Exception {
        TextPromptScreen prompt = prompt(title);
        fill((AnvilMenu) minecraft.player.containerMenu, text, null);
        prompt.tick();
        return prompt;
    }

    private static EditBox input(TextPromptScreen prompt) throws ReflectiveOperationException {
        return (EditBox) field(TextPromptScreen.class, "input").get(prompt);
    }

    private static void press(TextPromptScreen prompt, String label) {
        FlatButton button = prompt.children().stream()
                .filter(FlatButton.class::isInstance).map(FlatButton.class::cast)
                .filter(child -> child.getMessage().getString().equals(label))
                .findFirst().orElseThrow();
        prompt.mouseClicked(button.getX() + 2, button.getY() + 2, 0);
    }

    private void setView(String back, String heading) {
        put(45, back);
        put(49, heading);
    }

    private void type(String text) {
        HELD_KEYS.add(InputConstants.KEY_LCONTROL);
        screen.keyPressed(InputConstants.KEY_F, 0, GLFW.GLFW_MOD_CONTROL);
        HELD_KEYS.clear();
        text.chars().forEach(letter -> screen.charTyped((char) letter, 0));
    }

    private void openChallenge() throws Exception {
        open("Daily Challenges", 5, Map.of(13, "Mine 64 stone", 22, "Reroll"));
        put(13, "Mine 64 stone", "3 / 64", "|||....... 4%", "Reward: 50 XP", "Click to track");
        put(22, "Reroll", "Cost: free (daily free reroll)", "Progress on this challenge is lost", "Click to reroll");
        screen.containerTick();
    }

    @SuppressWarnings("unchecked")
    private MenuLayout.Cell rerollButton() throws ReflectiveOperationException {
        List<MenuEntry> entries = List.copyOf(((Map<Integer, MenuEntry>) get("entries")).values());
        MenuLayout.Cell button = MenuExtras.rerollButton(entries, cell(13));
        assertNotNull(button, "the challenge must carry its reroll");
        return button;
    }

    private String searchHint(int width) throws ReflectiveOperationException {
        Method hint = NativeMenuScreen.class.getDeclaredMethod("searchHint", int.class);
        hint.setAccessible(true);
        return (String) hint.invoke(screen, width);
    }

    private void put(int slot, String name, String... lore) {
        ItemStack stack = new ItemStack(name == null ? Items.GRAY_STAINED_GLASS_PANE : Items.ENDER_PEARL);
        if (name == null) {
            stack.set(DataComponents.HIDE_TOOLTIP, Unit.INSTANCE);
        } else {
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
            stack.set(DataComponents.LORE, new ItemLore(Stream.of(lore).<Component>map(Component::literal).toList()));
        }
        container.setItem(slot, stack);
    }

    private Object get(String name) throws ReflectiveOperationException {
        return field(NativeMenuScreen.class, name).get(screen);
    }

    private Object call(String name) throws ReflectiveOperationException {
        Method method = NativeMenuScreen.class.getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(screen);
    }

    private String name(int slot) throws ReflectiveOperationException {
        return ((MenuEntry) ((Map<?, ?>) get("entries")).get(slot)).name();
    }

    private void open(String title, int rows, int filledSlot) throws Exception {
        open(title, rows, Map.of(filledSlot, "Item"));
    }

    private void open(String title, int rows, Map<Integer, String> names) throws Exception {
        open(title, rows, names, 960, 540);
    }

    private void open(String title, int rows, Map<Integer, String> names, int width, int height) throws Exception {
        LocalPlayer player = allocate(RecordingPlayer.class);
        Inventory inventory = new Inventory(player);
        set(Player.class, player, "inventory", inventory);
        container = new SimpleContainer(rows * 9);
        for (int slot = 0; slot < rows * 9; slot++) {
            put(slot, names.get(slot));
        }
        MenuType<ChestMenu> type = switch (rows) {
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
        menu = new ChestMenu(type, CONTAINER_ID, inventory, container, rows);
        menu.incrementStateId();
        player.containerMenu = menu;
        minecraft.player = player;
        minecraft.gameMode = new RecordingGameMode(sent);
        Component name = Component.literal(title);
        screen = new NativeMenuScreen(menu, name, MenuKind.detect(title, rows));
        screen.init(minecraft, width, height);
    }

    private MenuLayout.Cell cell(int slot) throws ReflectiveOperationException {
        Method lookup = NativeMenuScreen.class.getDeclaredMethod("cell", int.class);
        lookup.setAccessible(true);
        return (MenuLayout.Cell) lookup.invoke(screen, slot);
    }

    private void click(int slot, int button) throws Exception {
        MenuLayout.Cell cell = cell(slot);
        assertNotNull(cell, "slot " + slot + " is not on screen");
        screen.mouseClicked(cell.x() + cell.width() / 2.0, cell.y() + cell.height() / 2.0, button);
    }

    private void assertSent(int slot, int button, ClickType type) {
        assertEquals(List.of(new Forward(CONTAINER_ID, slot, button, type)), sent);
    }

    private static long swapGetKey(long address) throws Exception {
        Field getKey = GLFW.Functions.class.getField("GetKey");
        long previous = getKey.getLong(null);
        UNSAFE.putLong(UNSAFE.staticFieldBase(getKey), UNSAFE.staticFieldOffset(getKey), address);
        return previous;
    }

    private static Unsafe unsafe() {
        try {
            return (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static <T> T allocate(Class<T> type) throws InstantiationException {
        return type.cast(UNSAFE.allocateInstance(type));
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void set(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
        field(owner, name).set(target, value);
    }

    /** Shows the first item beside one cell of its own and records what the screen asks of it. */
    private static final class RecordingView implements MenuView {
        private final List<String> calls = new ArrayList<>();
        private int answer = -1;
        private boolean virtual = true;
        private boolean frame = true;
        private HubLayout.Rect area;

        @Override
        public MenuLayout arrange(HubLayout.Rect area, List<MenuEntry> entries, String query, int page) {
            calls.add("arrange");
            this.area = area;
            MenuLayout.Cell item = new MenuLayout.Cell(0, area.x(), area.y() + 40, 20, 20);
            MenuLayout.Cell own = new MenuLayout.Cell(FIRST_VIRTUAL, area.x() + 40, area.y() + 40, 20, 20);
            return new MenuLayout(virtual ? List.of(item, own) : List.of(item), page, 3, null);
        }

        @Override
        public HubLayout.Rect searchFrame() {
            return frame ? new HubLayout.Rect(area.x(), area.y(), 120, FlatButton.HEIGHT) : null;
        }

        @Override
        public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        }

        @Override
        public int press(int slot, int button, boolean shift) {
            calls.add("press " + slot + " " + button + " " + shift);
            return answer;
        }

        @Override
        public void reset() {
            calls.add("reset");
        }
    }

    private static final class Glyphs extends FontSet {
        private Glyphs(ResourceLocation id) {
            super(null, id);
        }

        @Override
        public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return new Glyph(GLYPH_ADVANCE);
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

    private static final class RecordingGameMode extends MultiPlayerGameMode {
        private final List<Forward> sent;

        RecordingGameMode(List<Forward> sent) {
            super(null, null);
            this.sent = sent;
        }

        @Override
        public void handleInventoryMouseClick(int containerId, int slot, int button, ClickType type, Player player) {
            Forward forward = new Forward(containerId, slot, button, type);
            sent.add(forward);
            ACTIONS.add(forward);
        }
    }

    private static final class RecordingMinecraft extends Minecraft {
        private RecordingMinecraft() {
            super(null);
        }

        @Override
        public void popGuiLayer() {
            closedScreens++;
        }

        @Override
        public void setScreen(Screen shown) {
            screen = shown;
        }
    }

    private static final class RecordingPlayer extends LocalPlayer {
        private RecordingPlayer() {
            super(null, null, null, null, null, false, false);
        }

        @Override
        public void closeContainer() {
            closedContainers++;
        }
    }

    private static final class RecordingConnection extends ClientPacketListener {
        private RecordingConnection() {
            super(null, null, null);
        }

        @Override
        public boolean hasChannel(ResourceLocation payloadId) {
            return true;
        }

        @Override
        public void send(Packet<?> packet) {
            sentPackets++;
            if (packet instanceof ServerboundRenameItemPacket rename) {
                ACTIONS.add(rename.getName());
            }
        }
    }

    private static final class SilentSounds extends SoundManager {
        private SilentSounds() {
            super(null);
        }

        @Override
        public void play(SoundInstance sound) {
        }
    }

    private static final class SilentNarrator extends GameNarrator {
        private SilentNarrator() {
            super(null);
        }

        @Override
        public boolean isActive() {
            return false;
        }

        @Override
        public void sayNow(String message) {
        }
    }

    private static final class HeldKeys implements CallbackI {
        private static final FFICIF SIGNATURE = APIUtil.apiCreateCIF(LibFFI.FFI_DEFAULT_ABI,
                LibFFI.ffi_type_sint32, LibFFI.ffi_type_pointer, LibFFI.ffi_type_sint32);

        @Override
        public FFICIF getCallInterface() {
            return SIGNATURE;
        }

        @Override
        public void callback(long result, long arguments) {
            int key = MemoryUtil.memGetInt(MemoryUtil.memGetAddress(arguments + POINTER_SIZE));
            APIUtil.apiClosureRet(result, HELD_KEYS.contains(key) ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE);
        }
    }
}
