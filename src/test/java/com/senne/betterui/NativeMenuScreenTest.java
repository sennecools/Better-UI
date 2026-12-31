package com.senne.betterui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.senne.betterui.NativeMenuScreen.Forward;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.TimeSource;
import net.minecraft.util.Unit;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.joml.Vector2ic;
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
    private static final int ONE = MenuView.FIRST_VIRTUAL;
    private static final int TYPED = MenuView.FIRST_VIRTUAL + 4;
    private static final int TAKE_OUT = MenuView.FIRST_VIRTUAL + 5;
    private static final int ADD = MenuView.FIRST_VIRTUAL + 6;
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
    private static final List<String> SPOKEN = new ArrayList<>();

    private final List<Forward> sent = new ArrayList<>();
    private SimpleContainer container;
    private ChestMenu menu;
    private int containerId = CONTAINER_ID;
    private NativeMenuScreen screen;

    @BeforeAll
    static void startClient() throws Exception {
        // Screens are checked at rest; the tests of the movement switch it on themselves.
        Motion.reset();
        Motion.enabled = () -> false;
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        minecraft = allocate(RecordingMinecraft.class);
        set(Minecraft.class, minecraft, "soundManager", allocate(SilentSounds.class));
        Window window = allocate(Window.class);
        set(Window.class, window, "window", 1L);
        set(Minecraft.class, minecraft, "window", window);
        set(Minecraft.class, minecraft, "narrator", allocate(SilentNarrator.class));
        set(Minecraft.class, minecraft, "options", allocate(Options.class));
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
        Util.timeSource = System::nanoTime;
    }

    @BeforeEach
    void resetClient() throws Exception {
        Util.timeSource = System::nanoTime;
        set(NativeMenuScreen.class, null, "sentPress", null);
        set(NativeMenuScreen.class, null, "stockPrompt", null);
        HELD_KEYS.clear();
        closedContainers = 0;
        closedScreens = 0;
        sentPackets = 0;
        ACTIONS.clear();
        SPOKEN.clear();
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
            "false, 45, 0", "false, 52, 0", "false, 52, 1"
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

    @ParameterizedTest(name = "{0} sends slot {1}, shift {2}")
    @CsvSource({"previous, 48, false", "previous, 48, true", "next, 50, false", "next, 50, true"})
    void destinationPagesTurnWithTheSharedArrowsByPlainClicksOnly(String name, int slot, boolean shift) throws Exception {
        openTeleports(false);
        for (int gone : List.of(48, 50, 53)) {
            assertNull(cell(gone), "the arrows and the x of the window do this");
        }
        AbstractButton arrow = arrow(name);
        assertTrue(arrow.visible && arrow.active);
        screen.mouseClicked(arrow.getX() + 2, arrow.getY() + 2, 1);
        screen.mouseClicked(arrow.getX() + 2, arrow.getY() + 2, 2);
        assertEquals(List.of(), sent);

        if (shift) {
            HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        }
        press(arrow);
        assertSent(slot, 0, ClickType.PICKUP);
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
        click(RtpView.CONFIRM, 0);
        assertEquals(List.of(), sent, "the rest of a double click never pays");

        settle();
        click(RtpView.CONFIRM, 0);
        assertSent(destination, 0, ClickType.PICKUP);
        assertNull(cell(RtpView.CONFIRM), "one confirmation must not serve two teleports");
    }

    @Test
    void cancelledTeleportSendsNothing() throws Exception {
        openTeleports(true);
        click(20, 0);
        settle();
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
        settle();
        clickMiddle(new HubLayout.Rect(confirm.x(), confirm.y(), confirm.width(), confirm.height()));
        assertEquals(redrawn, cell(RtpView.CONFIRM) != null, "the click asks again about the new price, if that was already shown");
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

        settle();
        moveTo(RtpView.CONFIRM, InputConstants.KEY_LEFT);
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
    void shopCardShowsItsOwnTooltipAndShiftTheNormalOne() throws Exception {
        openShop("Marketplace", 960, 540);
        enterLevel();
        render(0, 0);
        HubLayout.Rect card = box(cell(1));

        TipCanvas own = render(card.x() + card.width() / 2, card.y() + card.height() / 2);
        assertNull(own.tip);
        assertTrue(own.texts.containsAll(List.of("Click", "Shift")), own.texts.toString());

        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        TipCanvas normal = render(card.x() + card.width() / 2, card.y() + card.height() / 2);
        HELD_KEYS.clear();
        assertTrue(normal.tip.lines().contains("Price: $7.00 each"), normal.tip.lines().toString());
        assertFalse(normal.texts.contains("Click"));
    }

    @Test
    void heldEnterDoesNotConfirmAListing() throws Exception {
        openShop("Marketplace", 960, 540);
        click(0, 0);
        screen.keyPressed(InputConstants.KEY_DOWN, 0, 0);
        moveTo(ShopView.ACTION, InputConstants.KEY_LEFT);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertEquals(List.of(), sent);
        screen.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        tap(InputConstants.KEY_RETURN);
        assertSent(0, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0}x{1} more pages {2}")
    @CsvSource({
            "960, 540, false", "960, 540, true", "667, 393, false", "667, 393, true", "480, 270, false", "480, 270, true",
            "427, 240, false", "427, 240, true", "320, 240, false", "320, 240, true"
    })
    void arrowsGoFromTheFirstListingToItsButtonAndReachTheRest(int width, int height, boolean more) throws Exception {
        openShop("Marketplace", width, height);
        for (int slot = 2; slot < 12; slot++) {
            put(slot, "Item " + slot, "Price: $5.00 each", "Stock: 5", "Click to view");
        }
        if (more) {
            put(53, "Next page");
        }
        screen.containerTick();
        tap(InputConstants.KEY_DOWN);
        assertEquals(0, get("selected"));
        tap(InputConstants.KEY_LEFT);
        assertEquals(ShopView.ACTION, get("selected"));
        tap(InputConstants.KEY_RIGHT);
        assertTrue((int) get("selected") < 12, "back to the listings");

        set(NativeMenuScreen.class, screen, "selected", 0);
        tap(InputConstants.KEY_RIGHT);
        assertEquals(1, get("selected"));
        tap(InputConstants.KEY_LEFT);
        assertEquals(0, get("selected"));

        MenuView shown = (MenuView) get("custom");
        MenuLayout layout = (MenuLayout) get("layout");
        Set<Integer> expected = new HashSet<>();
        layout.cells().stream().map(MenuLayout.Cell::slot).filter(shown::focusable).forEach(expected::add);
        assertTrue(layout.cells().stream().noneMatch(cell -> cell.slot() == 53), "the shared strip turns to the server's page");
        assertEquals(expected, reachedByArrows());

        for (int page = 1; page < layout.pages(); page++) {
            turnPage("page keys", true);
        }
        assertEquals(layout.pages() - 1, get("page"));
        assertEquals(List.of(), sent);
        assertEquals(more, arrow("next").visible && arrow("next").active);
        if (more) {
            turnPage("tab", true);
            assertSent(53, 0, ClickType.PICKUP);
        }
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

    @ParameterizedTest(name = "by keyboard {0}")
    @ValueSource(booleans = {false, true})
    void partOfACustomViewCanStandForARightClick(boolean keyboard) throws Exception {
        RecordingView custom = openCustom("Marketplace");
        custom.answer = 0;
        custom.sends = 1;
        if (keyboard) {
            set(NativeMenuScreen.class, screen, "selected", MenuView.FIRST_VIRTUAL);
            screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
            screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        } else {
            click(MenuView.FIRST_VIRTUAL, 0);
        }
        assertEquals("press 1000 0 false", custom.calls.getFirst());
        assertSent(0, 1, ClickType.PICKUP);
    }

    @Test
    void rightClickOfAPartKeepsEveryCheck() throws Exception {
        RecordingView custom = openCustom("Marketplace");
        custom.answer = 0;
        custom.sends = 1;
        click(MenuView.FIRST_VIRTUAL, 2);
        assertEquals(List.of(), sent, "the middle button stays without effect");
        put(0, "Emerald");
        click(MenuView.FIRST_VIRTUAL, 0);
        assertEquals(List.of(), sent, "the player has not seen this item");
        custom.answer = -1;
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        click(MenuView.FIRST_VIRTUAL, 0);
        assertEquals("press 1000 0 true", custom.calls.stream().filter(call -> call.startsWith("press")).toList().getLast());
        assertEquals(List.of(), sent, "the view decides about shift");
        HELD_KEYS.clear();
        custom.answer = 0;
        click(0, 0);
        assertSent(0, 0, ClickType.PICKUP);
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

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Price: 20 coins for 16 items, 1.25 coins each|Per purchase: 16 items|Stock: 64|Sold: 0",
            "Price: $5.00 each|Stock: 64|Sold: 0"})
    void ownListingOfEveryServerGetsItsOwnViewOnceItsTermsArrive(String lore) throws Exception {
        open("Manage listing", 4, Map.of(27, "Back"));
        assertNull(get("custom"));
        fillManaged(64);
        put(4, "Steak", lore.split("\\|"));
        screen.containerTick();
        assertSame(get("manageView"), get("custom"));
        assertFalse(((FlatButton) get("inventoryButton")).visible);

        put(4, "No longer available");
        screen.containerTick();
        assertNull(get("custom"));
        assertHeadingFits("Manage listing");
    }

    @ParameterizedTest(name = "shop opened {0}")
    @ValueSource(booleans = {true, false})
    void ownShopGetsItsOwnView(boolean opened) throws Exception {
        openOwnShop(opened, 960, 540);
        assertSame(get("myShopView"), get("custom"));
        assertFalse(((FlatButton) get("inventoryButton")).visible);
    }

    @ParameterizedTest(name = "{0}, {1} rows, slot {2}: {3}")
    @CsvSource({
            "Manage listing, 4, 4, No longer available,", "Manage listing, 4, 18, Economy unavailable,",
            "Manage listing, 4, 10, Restock 16 items,", "My shop, 6, 27, Economy unavailable,",
            "My shop, 6, 4, Steak, Price: 20 coins each|Stock: 5",
            "Manage listing, 6, 4, Steak, Price: 20 coins each|Stock: 5", "Manage listing, 3, 4, Steak, Price: 20 coins each|Stock: 5",
            "My shop, 5, 40, Alex's Shop, Slots used: 1/9", "My shop, 4, 22, Open your shop,"
    })
    void otherContentsUnderAShopTitleKeepTheOrdinaryLayoutAndItsClicks(String title, int rows, int slot, String name, String lore)
            throws Exception {
        open(title, rows, Map.of(27, "Back"));
        put(slot, name, lore == null ? new String[0] : lore.split("\\|"));
        screen.containerTick();
        assertNull(get("custom"));
        assertEquals(title, call("heading"));
        click(slot, 0);
        assertSent(slot, 0, ClickType.PICKUP);
    }

    @ParameterizedTest
    @ValueSource(strings = {"My shop", "Manage listing", "Shops", "Buy orders", "Inbox"})
    void playerShopNamedAfterAnotherMenuStaysAShop(String title) throws Exception {
        openShop(title, 960, 540);
        assertSame(get("shopView"), get("custom"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "Games, 4, gamesView", "Play Connect four, 4, gamesView", "Pig race, 36, raceView", "Connect four, 8, fourView"
    })
    void gameGetsItsOwnViewOnceItsMarkedItemsArrive(String title, int info, String view) throws Exception {
        open(title, 6, Map.of(info, "Info", 45, "Back"));
        assertNull(get("custom"));

        fillGame(title);
        screen.containerTick();
        assertSame(get(view), get("custom"));

        CompoundTag newer = GameData.read(container.getItem(info));
        newer.putInt("v", 2);
        putGame(info, "Info", newer);
        screen.containerTick();
        assertNull(get("custom"), "a version this client does not know");
    }

    @ParameterizedTest(name = "{0} slot {1}")
    @CsvSource({"Games, 22", "Play Connect four, 53", "Pig race, 53", "Connect four, 1"})
    void gameWithoutItsMarkedItemKeepsTheOrdinaryLayoutAndItsClicks(String title, int slot) throws Exception {
        open(title, 6, Map.of(slot, "Item"));
        assertNull(get("custom"));
        assertEquals(title, call("heading"));
        click(slot, 0);
        assertSent(slot, 0, ClickType.PICKUP);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Games", "Play Connect four", "Pig race", "Connect four"})
    void markedItemsMeanNothingUnderTheTitleOfAnotherMenu(String game) throws Exception {
        open("Coinflip Lobby", 6, Map.of(45, "Back"));
        fillGame(game);
        screen.containerTick();
        assertNull(get("custom"));
    }

    @Test
    void escapeNeverGivesUpAGameOfConnectFour() throws Exception {
        openFour(true, 600);
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        assertEquals(List.of(), sent);
        assertClosed(1);
    }

    @Test
    void narratorSaysAChangeInAGameOnceAndNotEveryFrame() throws Exception {
        openFour(true, 600);
        assertInstanceOf(FourView.class, get("custom"));
        screen.containerTick();
        String yours = ((FourView) get("custom")).announcement();
        assertFalse(yours.isEmpty());
        for (int ticks = 580; ticks >= 520; ticks -= 20) {
            fillFour(true, ticks);
            screen.containerTick();
            screen.containerTick();
        }
        assertEquals(List.of(yours), SPOKEN);

        fillFour(false, 600);
        screen.containerTick();
        String theirs = ((FourView) get("custom")).announcement();
        fillFour(false, 580);
        screen.containerTick();
        fillFour(true, 600);
        screen.containerTick();
        assertEquals(List.of(yours, theirs, yours), SPOKEN);
    }

    @ParameterizedTest(name = "own heading {0}")
    @CsvSource({"true, '', 0", "false, Bob's shop, 20"})
    void viewWithItsOwnHeadingGetsTheRoomOfTheTitle(boolean own, String heading, int taken) throws Exception {
        StagedView staged = openStaged("Bob's shop", own);
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        assertEquals(heading, call("heading"));
        assertEquals(new HubLayout.Rect(content.x(), content.y() + taken, content.width(), content.height() - taken), staged.area);
    }

    @ParameterizedTest(name = "button {0} shift {1}")
    @CsvSource({"0, false", "1, false", "0, true", "1, true"})
    void playersItemsInAViewWithoutAnInventoryAreOnlyAPicture(int button, boolean shift) throws Exception {
        StagedView staged = openStaged("Marketplace", true);
        carry(9);
        screen.containerTick();
        staged.answer = StagedView.OWN_ITEM;
        if (shift) {
            HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        }
        click(StagedView.OWN_ITEM, button);
        assertEquals(List.of(StagedView.OWN_ITEM), staged.pressed);
        assertEquals(List.of(), sent);
    }

    @Test
    void clicksOnYourOwnItemsBesideAListingSendNothing() throws Exception {
        openManaged(64);
        for (int slot = 0; slot < 36; slot++) {
            carry(slot);
        }
        screen.containerTick();
        for (int slot = 36; slot < 72; slot++) {
            assertNotNull(cell(slot), "slot " + slot + " is not on screen");
            click(slot, 0);
            click(slot, 1);
        }
        assertEquals(List.of(), sent);
    }

    @Test
    void stockButtonsSendTheSlotOfTheChosenAmount() throws Exception {
        openManaged(64);
        click(TAKE_OUT, 0);
        assertSent(20, 0, ClickType.PICKUP);

        answered();
        click(ONE, 0);
        assertEquals(List.of(), sent, "an amount is only chosen");
        click(ADD, 0);
        assertEquals(List.of(), sent, "the player has none");
        click(TAKE_OUT, 0);
        assertSent(19, 0, ClickType.PICKUP);
    }

    @ParameterizedTest
    @ValueSource(ints = {16, 18, 25, 27, 34})
    void otherButtonsOfAListingSendTheirOwnSlot(int slot) throws Exception {
        openManaged(64);
        click(slot, 0);
        assertSent(slot, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "by keyboard {0}")
    @ValueSource(booleans = {true, false})
    void viewCanLeaveTheWayEscapeDoes(boolean keyboard) throws Exception {
        StagedView staged = openStaged("Marketplace", true);
        staged.answer = MenuView.LEAVE;
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        if (keyboard) {
            moveTo(StagedView.BUTTON, InputConstants.KEY_RIGHT);
            tap(InputConstants.KEY_RETURN);
        } else {
            click(StagedView.BUTTON, 0);
        }
        assertSent(46, 0, ClickType.PICKUP);
        assertNull(minecraft.screen);
    }

    @ParameterizedTest(name = "home on the server {0}")
    @ValueSource(booleans = {true, false})
    void backInMyShopLeadsHomeOrCloses(boolean home) throws Exception {
        openOwnShop(true, 960, 540);
        if (home) {
            set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        }
        click(MenuView.FIRST_VIRTUAL, 0);
        assertEquals(List.of(), sent);
        assertClosed(home ? 0 : 1);
        assertEquals(home, minecraft.screen instanceof BetterUiScreen);
    }

    @Test
    void buttonOfAViewStaysSelectedAndActsOncePerPress() throws Exception {
        StagedView staged = openStaged("Marketplace", true);
        staged.answer = 0;
        moveTo(StagedView.BUTTON, InputConstants.KEY_RIGHT);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        assertSent(0, 0, ClickType.PICKUP);
        assertEquals(StagedView.BUTTON, get("selected"));

        screen.keyReleased(InputConstants.KEY_RETURN, 0, 0);
        answered();
        tap(InputConstants.KEY_RETURN);
        assertSent(0, 0, ClickType.PICKUP);

        answered();
        staged.buttonGoesAfterAPress = true;
        tap(InputConstants.KEY_RETURN);
        assertSent(0, 0, ClickType.PICKUP);
        assertEquals(-1, get("selected"));
    }

    @Test
    void buttonThatTheClickItselfTakesAwayIsNotSelectedAnymore() throws Exception {
        StagedView staged = openStaged("Marketplace", true);
        staged.buttonOnSecondPageOnly = true;
        staged.answer = 46;
        tap(InputConstants.KEY_PAGEDOWN);
        moveTo(StagedView.BUTTON, InputConstants.KEY_RIGHT);
        tap(InputConstants.KEY_RETURN);
        assertSent(46, 0, ClickType.PICKUP);
        assertEquals(0, get("page"));
        assertEquals(-1, get("selected"));
    }

    @Test
    void mouseClickOnAButtonOfAViewSelectsNothing() throws Exception {
        StagedView staged = openStaged("Marketplace", true);
        click(StagedView.BUTTON, 0);
        assertEquals(-1, get("selected"));
        staged.answer = 0;
        click(StagedView.BUTTON, 0);
        assertEquals(-1, get("selected"));
    }

    @Test
    void arrowKeysSkipCellsThatAreOnlyAPicture() throws Exception {
        StagedView staged = openStaged("Marketplace", true);
        carry(9);
        screen.containerTick();
        tap(InputConstants.KEY_RIGHT);
        assertEquals(0, get("selected"), "the first card that can be focused");
        for (int key : List.of(InputConstants.KEY_RIGHT, InputConstants.KEY_RIGHT, InputConstants.KEY_RIGHT)) {
            tap(key);
        }
        assertEquals(StagedView.PLAIN, get("selected"));
        assertFalse(staged.described.contains(StagedView.OWN_ITEM));
    }

    @Test
    void narratorSaysTheDescriptionAndElseTheUsualLabel() throws Exception {
        StagedView staged = openStaged("Marketplace", true);
        moveTo(StagedView.BUTTON, InputConstants.KEY_RIGHT);
        assertEquals(List.of("Diamond", "Add. You have none"), SPOKEN);

        SPOKEN.clear();
        tap(InputConstants.KEY_RETURN);
        assertEquals(List.of("Add. You have none"), SPOKEN, "a press that sends nothing says why");

        SPOKEN.clear();
        staged.answer = 0;
        tap(InputConstants.KEY_RETURN);
        assertEquals(1, sent.size());
        assertEquals(List.of(), SPOKEN);

        tap(InputConstants.KEY_RIGHT);
        assertEquals(StagedView.PLAIN, get("selected"));
        assertEquals(List.of(), SPOKEN, "a button without a description stays silent");
    }

    @Test
    void ownButtonShowsItsDescriptionAndAnItemItsRealTooltip() throws Exception {
        openStaged("Marketplace", true);
        enterLevel();
        MenuLayout.Cell button = cell(StagedView.BUTTON);
        assertEquals(new Tip(List.of("Add", "You have none"), button.x() + 3, button.y() + 4),
                render(button.x() + 3, button.y() + 4).tip);

        MenuLayout.Cell plain = cell(StagedView.PLAIN);
        assertNull(render(plain.x() + 3, plain.y() + 4).tip);

        MenuLayout.Cell item = cell(0);
        Tip real = render(item.x() + 3, item.y() + 4).tip;
        assertEquals("Diamond", real.lines().getFirst());
        assertTrue(real.lines().contains("Price: $5.00 each"), real::toString);

        moveTo(StagedView.BUTTON, InputConstants.KEY_RIGHT);
        TipCanvas canvas = render(0, 0);
        assertEquals(new Tip(List.of("Add", "You have none"), button.x() + button.width() / 2, button.y() + button.height()), canvas.tip);
        assertEquals(200, canvas.outline(box(button)), "the selection must stay above large items");
    }

    @Test
    void ownItemsKeepTheirRealTooltipWithoutAnInventory() throws Exception {
        openManaged(64);
        enterLevel();
        carry(9);
        screen.containerTick();
        MenuLayout.Cell own = cell(36);
        assertEquals("Oak Log", render(own.x() + 3, own.y() + 3).tip.lines().getFirst());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "427, 240", "480, 270", "640, 360", "960, 540", "1920, 1080"})
    void tooltipOfATeleportQuestionLeavesItsPriceAndButtonsClear(int width, int height) throws Exception {
        openTeleports(false, width, height);
        askForTeleport();
        for (int id : List.of(RtpView.CONFIRM, RtpView.CANCEL)) {
            HubLayout.Rect byMouse = assertQuestionClear(renderAtMouse(id), id);
            assertEquals(byMouse, assertQuestionClear(renderAtKeyboard(id), id), "both ways of pointing give the same place");
        }
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "427, 240", "480, 270"})
    void longTooltipOfATeleportQuestionLeavesItClearInANarrowWindow(int width, int height) throws Exception {
        openTeleports(false, width, height);
        put(1, "The Remarkably Deep and Long Forgotten Sunken Temple of the Western Ocean", "Structure from Minecraft",
                "Price: $250.00", "Cooldown: 5m", "Click to teleport");
        screen.containerTick();
        askForTeleport();
        for (TipCanvas canvas : List.of(renderAtMouse(RtpView.CONFIRM), renderAtKeyboard(RtpView.CONFIRM))) {
            assertQuestionClear(canvas, RtpView.CONFIRM);
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 120", "320, 240", "427, 240", "480, 270", "960, 540"})
    void tooltipOfTheHubQuestionLeavesItsButtonsClear(int width, int height) throws Exception {
        openHubWithoutItsPicture(width, height);
        click(RtpHub.RANDOM, 0);
        for (int id : List.of(RtpView.CONFIRM, RtpView.CANCEL)) {
            assertEquals(assertQuestionClear(renderAtMouse(id), id), assertQuestionClear(renderAtKeyboard(id), id));
        }
    }

    @ParameterizedTest(name = "keyboard {0} on {1}x{2}")
    @CsvSource({
            "false, 320, 120", "false, 320, 240", "false, 427, 240", "false, 480, 270", "false, 640, 360", "false, 960, 540",
            "true, 320, 120", "true, 320, 240", "true, 427, 240", "true, 480, 270", "true, 640, 360", "true, 960, 540"
    })
    void theQuestionOfTheRandomTeleportReplacesItsButtonAndTooltip(boolean keyboard, int width, int height) throws Exception {
        openHubWithoutItsPicture(width, height);
        if (keyboard) {
            tap(InputConstants.KEY_DOWN);
            assertEquals(RtpHub.RANDOM, get("selected"));
        }
        MenuLayout.Cell random = cell(RtpHub.RANDOM);
        int mouseX = keyboard ? 0 : random.x() + random.width() / 2;
        int mouseY = keyboard ? 0 : random.y() + random.height() / 2;
        TipCanvas before = render(mouseX, mouseY);
        assertNull(before.placed, "without a question the item keeps its ordinary tooltip");
        assertEquals(mouseX + (keyboard ? random.x() + random.width() / 2 : 0), before.tip.x());
        assertEquals(mouseY + (keyboard ? random.y() + random.height() : 0), before.tip.y());
        assertTrue(before.tip.lines().containsAll(List.of("Random teleport", "Price: $250.00", "", "Click to teleport")), before.tip::toString);

        if (keyboard) {
            tap(InputConstants.KEY_RETURN);
        } else {
            click(RtpHub.RANDOM, 0);
        }
        assertNull(cell(RtpHub.RANDOM));
        assertEquals(-1, get("selected"));
        if (keyboard) {
            tap(InputConstants.KEY_RETURN);
            moveTo(RtpView.CONFIRM, InputConstants.KEY_LEFT);
        } else {
            click(RtpView.CONFIRM, 0);
        }
        assertEquals(List.of(), sent);
        assertQuestionClear(render(mouseX, mouseY), RtpView.CONFIRM);

        settle();
        click(RtpView.CONFIRM, 0);
        assertSent(RtpHub.RANDOM, 0, ClickType.PICKUP);
    }

    @Test
    void destinationInTheSlotOfTheRandomTeleportKeepsItsOrdinaryTooltip() throws Exception {
        openTeleports(false);
        put(RtpHub.RANDOM, "Savanna", "Biome from Minecraft", "Price: $250.00", "Cooldown: 5m", "Click to teleport");
        screen.containerTick();
        enterLevel();
        askForTeleport();
        MenuLayout.Cell card = cell(RtpHub.RANDOM);
        TipCanvas canvas = renderAtMouse(RtpHub.RANDOM);
        assertNull(canvas.placed);
        assertEquals("Savanna", canvas.tip.lines().getFirst());
        assertEquals(List.of(card.x() + 3, card.y() + 4), List.of(canvas.tip.x(), canvas.tip.y()));
    }

    // The picture of the hub needs a real client; its cells, clicks and texts are the real ones.
    private void openHubWithoutItsPicture(int width, int height) throws Exception {
        openTeleports(true, width, height);
        put(RtpHub.RANDOM, "Random teleport", "Price: $250.00", "Cooldown: 5m", "", "Click to teleport");
        container.getItem(RtpHub.RANDOM).set(DataComponents.CUSTOM_NAME, Component.literal("Random teleport").withColor(0x123456));
        set(NativeMenuScreen.class, screen, "rtpView", new Undrawn((MenuView) get("rtpView")));
        screen.init(minecraft, width, height);
        enterLevel();
    }

    @Test
    void keyboardTeleportQuestionKeepsItsTooltipApartAndItsNarrationWhole() throws Exception {
        openTeleports(false);
        tap(InputConstants.KEY_DOWN);
        tap(InputConstants.KEY_RETURN);
        moveTo(RtpView.TELEPORT, InputConstants.KEY_RIGHT);
        tap(InputConstants.KEY_RETURN);
        moveTo(RtpView.CONFIRM, InputConstants.KEY_LEFT);
        assertEquals("Pay $250.00. Teleport to Plains", SPOKEN.getLast());
        assertQuestionClear(render(0, 0), RtpView.CONFIRM);

        moveTo(RtpView.CANCEL, InputConstants.KEY_RIGHT);
        assertEquals("Cancel", SPOKEN.getLast());
        assertQuestionClear(render(0, 0), RtpView.CANCEL);
        assertEquals(List.of(), sent);
    }

    @Test
    void teleportButtonKeepsItsOrdinaryTooltipBeforeTheQuestion() throws Exception {
        openTeleports(false);
        click(1, 0);
        MenuLayout.Cell button = cell(RtpView.TELEPORT);
        TipCanvas canvas = renderAtMouse(RtpView.TELEPORT);
        assertNull(canvas.placed);
        assertEquals(new Tip(described(RtpView.TELEPORT), button.x() + 3, button.y() + 4), canvas.tip);
    }

    /** Lets the time pass in which the answers of a teleport question ignore a press. */
    private static void settle() {
        TimeSource.NanoTimeSource clock = Util.timeSource;
        Util.timeSource = () -> clock.getAsLong() + RtpView.SETTLE_MILLIS * 1_000_000L;
    }

    private void askForTeleport() throws Exception {
        click(1, 0);
        click(RtpView.TELEPORT, 0);
        assertNotNull(cell(RtpView.CONFIRM));
    }

    private TipCanvas renderAtMouse(int id) throws ReflectiveOperationException {
        set(NativeMenuScreen.class, screen, "selected", -1);
        MenuLayout.Cell cell = cell(id);
        return render(cell.x() + 3, cell.y() + 4);
    }

    private TipCanvas renderAtKeyboard(int id) throws ReflectiveOperationException {
        set(NativeMenuScreen.class, screen, "selected", id);
        return render(0, 0);
    }

    private List<String> described(int id) throws ReflectiveOperationException {
        return ((MenuView) get("custom")).describe(id, slot -> ItemStack.EMPTY);
    }

    private HubLayout.Rect assertQuestionClear(TipCanvas canvas, int id) throws ReflectiveOperationException {
        HubLayout.Rect tip = assertPlacedClear(canvas);
        assertEquals(String.join(" ", described(id)), String.join(" ", canvas.tip.lines()));
        return tip;
    }

    private HubLayout.Rect assertPlacedClear(TipCanvas canvas) throws ReflectiveOperationException {
        HubLayout.Rect tip = canvas.placed;
        assertNotNull(tip, "the screen must place this tooltip itself");
        assertEquals(tip, tip.intersect(new HubLayout.Rect(0, 0, screen.width, screen.height)), "the tooltip leaves the window");
        List<HubLayout.Rect> kept = new ArrayList<>(List.of(box(cell(RtpView.CONFIRM)), box(cell(RtpView.CANCEL))));
        if (cell(45) != null) {
            int top = ((ModalShell) get("shell")).content().y();
            HubLayout.Rect confirm = box(cell(RtpView.CONFIRM));
            kept.add(new HubLayout.Rect(confirm.x(), top, box(cell(RtpView.CANCEL)).right() - confirm.x(), confirm.y() - top));
        }
        for (HubLayout.Rect area : kept) {
            HubLayout.Rect shared = tip.intersect(area);
            assertTrue(shared.width() == 0 || shared.height() == 0, () -> tip + " covers " + area);
        }
        return tip;
    }

    @Test
    void openSettingsPopupHidesTheDescriptionBelowIt() throws Exception {
        openStaged("Marketplace", true);
        openPopup();
        MenuLayout.Cell button = cell(StagedView.BUTTON);
        assertNull(render(button.x() + 3, button.y() + 4).tip);
    }

    @ParameterizedTest(name = "{0} on {1}x{2}")
    @CsvSource({
            "Manage listing, 960, 540", "Manage listing, 667, 393", "Manage listing, 640, 360", "Manage listing, 480, 270",
            "Manage listing, 427, 240", "Manage listing, 320, 240", "My shop, 960, 540", "My shop, 667, 393", "My shop, 640, 360",
            "My shop, 480, 270", "My shop, 427, 240", "My shop, 320, 240"
    })
    void arrowKeysReachEveryButtonOfTheShopScreens(String title, int width, int height) throws Exception {
        if (title.equals("My shop")) {
            openOwnShop(true, width, height);
        } else {
            openManaged(64, width, height);
        }
        assertCellsInsideModal();
        assertCellsApart();
        MenuView shown = (MenuView) get("custom");
        for (int page = 0; page < ((MenuLayout) get("layout")).pages(); page++) {
            assertEquals(page, get("page"));
            Set<Integer> expected = new HashSet<>();
            ((MenuLayout) get("layout")).cells().stream().map(MenuLayout.Cell::slot).filter(shown::focusable).forEach(expected::add);
            assertEquals(expected, reachedByArrows(), "page " + page);
            tap(InputConstants.KEY_PAGEDOWN);
        }
    }

    private Set<Integer> reachedByArrows() throws ReflectiveOperationException {
        set(NativeMenuScreen.class, screen, "selected", -1);
        tap(InputConstants.KEY_DOWN);
        Set<Integer> reached = new HashSet<>(Set.of((int) get("selected")));
        List<Integer> open = new ArrayList<>(reached);
        while (!open.isEmpty()) {
            int from = open.removeLast();
            for (int key : List.of(InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT, InputConstants.KEY_UP, InputConstants.KEY_DOWN)) {
                set(NativeMenuScreen.class, screen, "selected", from);
                tap(key);
                int to = (int) get("selected");
                if (reached.add(to)) {
                    open.add(to);
                }
            }
        }
        return reached;
    }

    private void openManaged(int stock) throws Exception {
        openManaged(stock, 960, 540);
    }

    private void openManaged(int stock, int width, int height) throws Exception {
        open("Manage listing", 4, Map.of(), width, height);
        fillManaged(stock);
        screen.containerTick();
    }

    // The items SimpleEconomy 2.2.0 sends to an owner who carries none of the item.
    private void fillManaged(int stock) {
        put(4, "Steak", "Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: " + stock, "Sold: 0");
        int[] amounts = {1, 16, 64};
        for (int index = 0; index < amounts.length; index++) {
            String items = amounts[index] + (amounts[index] == 1 ? " item" : " items");
            put(10 + index, "Restock " + items, "Unavailable: you have none");
            put(19 + index, "Withdraw " + items, amounts[index] > stock ? "Unavailable: only " + stock + " in stock" : "Items go to /inbox");
        }
        put(13, "Restock all", "Unavailable: you have none");
        put(16, "Change price", "Now: 20 coins for 16 items");
        put(18, "Items per purchase: 16", "Now: 20 coins for 16 items");
        put(22, "Withdraw all (" + stock + ")", "Items go to /inbox");
        put(23, "Withdraw custom amount", "Up to " + stock + " items");
        put(25, "Feature listing", "Price: 500 coins", "Lasts 24h 0m");
        put(27, "Back");
        put(34, "Remove listing", "Remaining stock goes to /inbox");
    }

    // The items SimpleEconomy 2.2.0 sends for a shop with one listing, and before the shop is opened.
    private void openOwnShop(boolean opened, int width, int height) throws Exception {
        open("My shop", 6, Map.of(51, "Inbox", 52, "Marketplace"), width, height);
        if (opened) {
            put(0, "Steak", "Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: 64",
                    "Sold: 0", "Click to manage");
            for (int slot = 1; slot < 9; slot++) {
                put(slot, "Empty slot", "Click to sell an item");
            }
            put(40, "Alex's Shop", "Slots used: 1/9", "Balance: 883 coins");
            put(46, "Sell an item");
            put(47, "Rename shop");
            put(48, "Buy an extra slot", "Price: 1000 coins");
            put(50, "View as customer");
        } else {
            put(22, "Open your shop");
        }
        screen.containerTick();
    }

    // The server answered the last click, and with it the menu may be used again.
    private void answered() {
        sent.clear();
        menu.incrementStateId();
        screen.containerTick();
    }

    private StagedView openStaged(String title, boolean ownHeading) throws Exception {
        openShop(title, 960, 540);
        StagedView staged = new StagedView(ownHeading);
        set(NativeMenuScreen.class, screen, "shopView", staged);
        screen.init(minecraft, 960, 540);
        SPOKEN.clear();
        return staged;
    }

    // An item asks the level of the player which features are on before it shows its tooltip.
    private static void enterLevel() throws Exception {
        ClientLevel level = allocate(ClientLevel.class);
        set(ClientLevel.class, level, "connection", allocate(RecordingConnection.class));
        set(Entity.class, minecraft.player, "level", level);
    }

    private TipCanvas render(int mouseX, int mouseY) {
        TipCanvas canvas = new TipCanvas(screen.width, screen.height);
        screen.render(canvas, mouseX, mouseY, 0);
        return canvas;
    }

    // Clicks where the first button and the one of the next menu overlap.
    @ParameterizedTest(name = "{0} slot {1} over {3} of {2} on {4}x{5}")
    @CsvSource({
            "Full shop, 8, Manage listing, 25, 667, 393", "Full shop, 8, Manage listing, 1005, 960, 540",
            "Full shop, 8, Manage listing, 1005, 640, 360", "My shop, 0, Manage listing, 18, 480, 270",
            "Manage listing, 27, My shop, 1000, 667, 393", "Manage listing, 27, Full shop, 1000, 427, 240"
    })
    void doubleClickActsOnTheFirstMenuOnly(String from, int slot, String to, int next, int width, int height) throws Exception {
        openByName(to, width, height);
        HubLayout.Rect below = box(cell(next));
        at(1000);
        openByName(from, width, height);
        HubLayout.Rect both = box(cell(slot)).intersect(below);
        assertTrue(both.width() > 8 && both.height() > 8, () -> "no overlap: " + both);
        clickMiddle(both);
        assertEquals(slot, sent.getFirst().slot());

        at(1100);
        openByName(to, width, height);
        assertQuickClicksDropped(both);
        assertEquals(next == MenuView.FIRST_VIRTUAL ? List.of() : List.of(next == TAKE_OUT ? 20 : next),
                sent.stream().map(Forward::slot).toList());
        assertEquals(next == MenuView.FIRST_VIRTUAL, minecraft.screen instanceof BetterUiScreen);
    }

    @ParameterizedTest(name = "{0} slot {1} opens {2} with {3} below it")
    @CsvSource({
            "Manage listing, 34, Remove listing?, 11, QUICK_MOVE", "Manage listing, 34, Remove listing?, 15, PICKUP",
            "Manage listing, 25, Feature listing?, 11, QUICK_MOVE", "My shop, 48, Buy a slot?, 11, QUICK_MOVE",
            "Buy orders, 0, Cancel buy order?, 11, QUICK_MOVE", "Listing, 10, Confirm purchase, 11, QUICK_MOVE",
            "Economy Menu, 14, Daily Rewards, 4, PICKUP", "Remove listing?, 15, Manage listing, 34, PICKUP",
            "Remove listing?, 11, My shop, 1000,", "Feature listing?, 11, Manage listing, 27, PICKUP",
            "Buy a slot?, 15, My shop, 1000,", "Cancel buy order?, 15, Buy orders, 0, PICKUP",
            "Confirm purchase, 15, Listing, 10, PICKUP", "My shop, 46, Sell an item, 13, PICKUP",
            "My shop, 46, Sell an item, 22, PICKUP", "Sell an item, 45, My shop, 1000,", "Listing, 27, Marketplace, 46, PICKUP"
    })
    void doubleClickNeverReachesWhatTheNextMenuPutsBelowIt(String from, int slot, String to, int next, ClickType type) throws Exception {
        at(1000);
        openByName(from, 667, 393);
        HubLayout.Rect tile = box(cell(slot));
        clickMiddle(tile);
        assertEquals(slot, sent.getFirst().slot());

        at(1100);
        openByName(to, 667, 393);
        set(NativeMenuScreen.class, screen, "layout", new MenuLayout(
                List.of(new MenuLayout.Cell(next, tile.x(), tile.y(), tile.width(), tile.height())), 0, 1, null));
        assertQuickClicksDropped(tile);
        assertEquals(type == null ? List.of() : List.of(new Forward(containerId, next, 0, type)), sent);
        assertEquals(type == null, minecraft.screen instanceof BetterUiScreen);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "Confirm purchase, Price: 20 coins each|Per purchase: 1 item|Stock: 64|Buying: 16 items|Total: 320 coins|Balance: 5000 coins, 320, 480",
            "Confirm sale, Selling: 16|Unit price: 5 coins|You receive: 76 coins|Buyer: Alex, 76, 60"
    })
    void doubleClickNeverConfirmsTheNewPriceUnderTheSameTitle(String title, String lore, String before, String after) throws Exception {
        at(1000);
        openMarkedConfirmation(title, lore);
        HubLayout.Rect confirm = box(cell(11));
        click(11, 0);
        assertSent(11, 0, ClickType.QUICK_MOVE);

        at(1100);
        openMarkedConfirmation(title, lore.replace(before + " coins", after + " coins"));
        set(NativeMenuScreen.class, screen, "layout", new MenuLayout(
                List.of(new MenuLayout.Cell(11, confirm.x(), confirm.y(), confirm.width(), confirm.height())), 0, 1, null));
        assertQuickClicksDropped(confirm);
        assertSent(11, 0, ClickType.QUICK_MOVE);

        at(1500);
        openMarkedConfirmation(title, lore);
        sent.clear();
        click(15, 0);
        assertSent(15, 0, ClickType.PICKUP);
    }

    // Both tiles are placed by hand, so the guard is tested whatever the views look like.
    @ParameterizedTest(name = "{0} slot {1} opens {2} with {3} below it")
    @CsvSource({
            "Buy orders, 51, New buy order, 31, QUICK_MOVE", "Categories, 3, New buy order, 31, QUICK_MOVE",
            "New buy order, 24, Categories, 3, PICKUP", "New buy order, 27, Buy orders, 0, PICKUP",
            "Buy orders, 0, Sell to buy order, 13, PICKUP", "Sell to buy order, 13, Confirm purchase, 11, QUICK_MOVE",
            "Sell to buy order, 22, Buy orders, 0, PICKUP", "Economy Menu, 14, Inbox, 0, PICKUP",
            "Economy Menu, 14, Coinflip Lobby, 1, PICKUP", "Coinflip Lobby, 0, Accept Coinflip?, 11, PICKUP",
            "Coinflip Lobby, 49, New Coinflip, 22, PICKUP", "New Coinflip, 22, Coinflip Lobby, 1, PICKUP",
            "Accept Coinflip?, 15, Coinflip Lobby, 1, PICKUP", "Coinflip, 22, Coinflip Lobby, 1, PICKUP",
            "Admin shop, 0, Edit admin listing, 40, PICKUP", "Admin shop, 0, Edit admin listing, 21, PICKUP",
            "Admin shop, 47, New admin listing, 31, PICKUP", "Edit admin listing, 40, Admin shop, 0, PICKUP",
            "Edit admin listing, 36, Admin shop, 0, PICKUP", "Categories, 3, Edit admin listing, 40, PICKUP",
            "Edit admin listing, 44, Remove listing?, 11, QUICK_MOVE", "Remove listing?, 15, Edit admin listing, 44, PICKUP"
    })
    void secondClickNeverActsOnAFormOrTheInbox(String from, int slot, String to, int next, ClickType type) throws Exception {
        HubLayout.Rect tile = new HubLayout.Rect(300, 200, 60, 20);
        at(1000);
        openByName(from, 667, 393);
        showOnly(slot, tile);
        clickMiddle(tile);
        assertEquals(slot, sent.getFirst().slot());

        at(1100);
        openByName(to, 667, 393);
        showOnly(next, tile);
        assertQuickClicksDropped(tile);
        assertEquals(List.of(new Forward(containerId, next, 0, type)), sent);
    }

    private void showOnly(int slot, HubLayout.Rect tile) throws ReflectiveOperationException {
        set(NativeMenuScreen.class, screen, "custom", null);
        set(NativeMenuScreen.class, screen, "layout", new MenuLayout(
                List.of(new MenuLayout.Cell(slot, tile.x(), tile.y(), tile.width(), tile.height())), 0, 1, null));
    }

    @Test
    void doubleClickOnViewListingDoesNotMakeItAFavorite() throws Exception {
        at(1000);
        openShop("Marketplace", 667, 393);
        put(0, "Diamond", "Price: $5.00 each", "Stock: 0", "Click to view");
        screen.containerTick();
        HubLayout.Rect view = box(cell(ShopView.ACTION));
        click(ShopView.ACTION, 0);
        assertSent(0, 0, ClickType.PICKUP);

        at(1100);
        openByName("Listing", 667, 393);
        put(31, "Add to favorites");
        screen.containerTick();
        set(NativeMenuScreen.class, screen, "layout", new MenuLayout(
                List.of(new MenuLayout.Cell(31, view.x(), view.y(), view.width(), view.height())), 0, 1, null));
        assertQuickClicksDropped(view);
        assertSent(31, 0, ClickType.PICKUP);
    }

    private void openMarkedConfirmation(String title, String lore) throws Exception {
        openConfirmation(title, 667, 393, lore.split("\\|"));
        put(11, "Shift-click", "Shift-click to " + (title.equals("Confirm sale") ? "sell" : "buy"));
        screen.containerTick();
        sent.clear();
    }

    @Test
    void dailyRewardsOpenedByAClickOnTodayIgnoreItsSecondHalf() throws Exception {
        HubLayout.Rect collect = openDailyFromToday(0, 1000, 1100);
        clickMiddle(collect);
        assertEquals(List.of(), sent);
        assertQuickClicksDropped(collect);
        assertSent(4, 0, ClickType.PICKUP);
    }

    @Test
    void clickElsewhereInDailyRewardsCountsAtOnce() throws Exception {
        HubLayout.Rect collect = openDailyFromToday(5, 1000, 1100);
        clickMiddle(collect);
        assertSent(4, 0, ClickType.PICKUP);

        openDailyFromToday(0, 1000, 1100);
        sent.clear();
        click(0, 0);
        assertSent(0, 0, ClickType.PICKUP);

        openDailyFromToday(0, 1000, 1100);
        clickClose();
        assertClosed(1);
    }

    @Test
    void clickOnTodayTooLongAgoIsForgotten() throws Exception {
        clickMiddle(openDailyFromToday(0, 1000, 3001));
        assertSent(4, 0, ClickType.PICKUP);
    }

    // The keyboard and /daily hand over no click.
    @ParameterizedTest(name = "slot {0}")
    @ValueSource(ints = {0, 4})
    void dailyRewardsThatNoClickOpenedTakeTheFirstClick(int slot) throws Exception {
        at(1000);
        NativeMenuScreen.openingBy(null);
        openByName("Daily Rewards", 667, 393);
        click(slot, 0);
        assertSent(slot, 0, ClickType.PICKUP);
    }

    @Test
    void dailyRewardsThatNoClickOpenedCanBeClosedAtOnce() throws Exception {
        at(1000);
        openByName("Daily Rewards", 667, 393);
        clickClose();
        assertEquals(List.of(), sent);
        assertClosed(1);
    }

    /** Where Collect is, this far beside the click on Today that opened the menu. */
    private HubLayout.Rect openDailyFromToday(int beside, long clicked, long opened) throws Exception {
        at(clicked);
        NativeMenuScreen.openingBy(null);
        openByName("Daily Rewards", 667, 393);
        HubLayout.Rect collect = box(cell(4));
        NativeMenuScreen.openingBy(new NativeMenuScreen.MousePress("Today", collect.x() + collect.width() / 2.0 + beside,
                collect.y() + collect.height() / 2.0, clicked));
        at(opened);
        openByName("Daily Rewards", 667, 393);
        return collect;
    }

    private void clickClose() {
        HubLayout.Rect close = ModalShell.of(667, 393).closeArea(UiFonts.select(minecraft.font)::width);
        clickMiddle(close);
    }

    @Test
    void doubleClickOnACategoryDoesNotPickTheItemBelowIt() throws Exception {
        openByName("Sell an item", 667, 393);
        List<HubLayout.Rect> items = dock().stream().map(NativeMenuScreenTest::box).toList();
        at(1000);
        open("Categories", 3, Map.of(0, "Food", 1, "Tools", 2, "Building", 3, "Ingredients", 4, "Combat", 5, "Magic", 6, "Redstone",
                7, "Farming", 8, "Decoration", 22, "Back"), 667, 393);
        HubLayout.Rect both = null;
        int category = -1;
        int item = -1;
        for (int slot = 0; slot < 9 && both == null; slot++) {
            for (int index = 0; index < items.size() && both == null; index++) {
                HubLayout.Rect shared = box(cell(slot)).intersect(items.get(index));
                if (shared.width() > 8 && shared.height() > 8) {
                    both = shared;
                    category = slot;
                    item = 54 + index;
                }
            }
        }
        assertNotNull(both, "no category lies over the inventory");
        clickMiddle(both);
        assertSent(category, 0, ClickType.PICKUP);

        at(1100);
        openByName("Sell an item", 667, 393);
        for (int slot = 0; slot < 36; slot++) {
            carry(slot);
        }
        screen.containerTick();
        assertQuickClicksDropped(both);
        assertSent(item, 0, ClickType.PICKUP);
    }

    // The menu opened at 1100: nothing happens up to 1349, and the click at 1350 counts.
    private void assertQuickClicksDropped(HubLayout.Rect place) throws Exception {
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        sent.clear();
        screen.mouseClicked(place.x() + place.width() / 2.0 + 2, place.y() + place.height() / 2.0 - 2, 0);
        at(1349);
        clickMiddle(place);
        assertEquals(List.of(), sent);
        assertNull(minecraft.screen);
        at(1350);
        clickMiddle(place);
    }

    @Test
    void firstClickOfAMenuThatNoClickOpenedCountsAtOnce() throws Exception {
        at(1000);
        openManaged(64);
        click(TAKE_OUT, 0);
        assertSent(20, 0, ClickType.PICKUP);
    }

    @Test
    void clickElsewhereInTheNextMenuCountsAtOnce() throws Exception {
        at(1000);
        openByName("Full shop", 667, 393);
        click(8, 0);
        openByName("Manage listing", 667, 393);
        sent.clear();
        click(27, 0);
        assertSent(27, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "keyboard first {0}")
    @ValueSource(booleans = {true, false})
    void keyboardIsNeverHalfOfADoubleClick(boolean keyboardFirst) throws Exception {
        at(1000);
        openByName("Manage listing", 667, 393);
        MenuLayout.Cell back = cell(27);
        if (keyboardFirst) {
            click(27, 0);
            answered();
            set(NativeMenuScreen.class, screen, "selected", 27);
            tap(InputConstants.KEY_RETURN);
        } else {
            click(27, 0);
        }
        assertSent(27, 0, ClickType.PICKUP);

        openByName("My shop", 667, 393);
        if (keyboardFirst) {
            clickMiddle(box(back));
        } else {
            set(NativeMenuScreen.class, screen, "selected", MenuView.FIRST_VIRTUAL);
            tap(InputConstants.KEY_RETURN);
        }
        assertClosed(1);
    }

    @ParameterizedTest(name = "menu opened again {0}")
    @ValueSource(booleans = {true, false})
    void stockButtonTakesEveryQuickClick(boolean reopened) throws Exception {
        at(1000);
        openManaged(64);
        for (int count = 0; count < 4; count++) {
            at(1000 + 40 * count);
            click(TAKE_OUT, 0);
            assertSent(20, 0, ClickType.PICKUP);
            answered();
            if (reopened) {
                openManaged(64);
            }
        }
    }

    @Test
    void clickThatOpenedNothingInTimeIsForgotten() throws Exception {
        at(1000);
        openByName("Full shop", 667, 393);
        MenuLayout.Cell listing = cell(8);
        click(8, 0);
        at(3001);
        openByName("Manage listing", 667, 393);
        sent.clear();
        clickMiddle(box(listing));
        assertFalse(sent.isEmpty());
    }

    @Test
    void otherMenusKeepTheirQuickClicks() throws Exception {
        at(1000);
        open("Shops", 6, Map.of(0, "Alex's Shop"));
        MenuLayout.Cell shop = cell(0);
        click(0, 0);
        open("Categories", 3, Map.of(0, "Food"));
        sent.clear();
        clickMiddle(box(shop));
        assertSent(0, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "slot {0}, {1}, next number {2}, {3}")
    @CsvSource({
            "23, Withdraw how many?, 9, false, true", "14, Restock how many?, 9, false, true",
            "23, Withdraw how many?, 10, false, false", "23, Withdraw how many?, 9, true, false"
    })
    void menuAfterATypedAmountOfStockShowsTheSamePageAndChoice(int slot, String question, int number, boolean another, boolean kept)
            throws Exception {
        openNarrowStock();
        click(TYPED, 0);
        click(slot == 14 ? ADD : TAKE_OUT, 0);
        assertSent(slot, 0, ClickType.PICKUP);
        assertInstanceOf(TextPromptScreen.class, opening(screen, anvil(Component.literal(question))).getNewScreen());

        containerId = number;
        if (another) {
            openByName("My shop", 427, 240);
        }
        openManaged(64, 427, 240);
        assertEquals(kept ? 1 : 0, get("page"));
        sent.clear();
        set(NativeMenuScreen.class, screen, "page", 1);
        screen.init(minecraft, 427, 240);
        click(TAKE_OUT, 0);
        assertSent(kept ? 23 : 20, 0, ClickType.PICKUP);

        containerId++;
        openManaged(64, 427, 240);
        assertEquals(0, get("page"), "only the menu right after the question");
    }

    @Test
    void otherQuestionsOfAListingAreNotRemembered() throws Exception {
        openManaged(64, 427, 240);
        click(16, 0);
        opening(screen, anvil(Component.literal("Items for 20 coins")));
        assertNull(field(NativeMenuScreen.class, "stockPrompt").get(null));

        openNarrowStock();
        click(TYPED, 0);
        click(TAKE_OUT, 0);
        answered();
        click(27, 0);
        opening(screen, anvil(Component.literal("Withdraw how many?")));
        assertNull(field(NativeMenuScreen.class, "stockPrompt").get(null));
    }

    private void openNarrowStock() throws Exception {
        openManaged(64, 427, 240);
        put(14, "Restock custom amount", "Up to 5 items");
        screen.containerTick();
        tap(InputConstants.KEY_PAGEDOWN);
        assertEquals(1, get("page"));
    }

    private static void at(long millis) {
        Util.timeSource = () -> millis * 1_000_000;
    }

    private void openByName(String name, int width, int height) throws Exception {
        switch (name) {
            case "Manage listing" -> openManaged(64, width, height);
            case "Sell an item" -> openSell(true, width, height);
            case "My shop", "Full shop" -> {
                openOwnShop(true, width, height);
                for (int slot = 1; slot < 9 && name.equals("Full shop"); slot++) {
                    put(slot, "Steak", "Price: 20 coins each", "Per purchase: 1 item", "Stock: 64", "Sold: 0", "Click to manage");
                    put(40, "Alex's Shop", "Slots used: 9/9");
                    put(46, "All slots are in use");
                    put(48, "Maximum slots reached");
                }
                screen.containerTick();
            }
            case "Buy orders" -> {
                open(name, 6, Map.of(49, "Back", 51, "New buy order"), width, height);
                put(0, "Steak", CANCEL_TERMS);
                screen.containerTick();
            }
            case "Listing" -> {
                open(name, 4, Map.of(27, "Back"), width, height);
                put(4, "Oak Log", "Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: 64");
                put(10, "Buy 16 items", "Total: 20 coins");
                screen.containerTick();
            }
            case "Marketplace" -> openShop(name, width, height);
            case "New buy order", "Sell to buy order", "Inbox", "Categories", "Shops", "Coinflip Lobby", "New Coinflip",
                    "Accept Coinflip?", "Coinflip", "Level", "Admin shops", "Admin shop", "New admin listing", "Edit admin listing" ->
                    openFilled(name, width, height);
            case "Economy Menu" -> open(name, 3, Map.of(14, "Daily Reward", 22, "Close"), width, height);
            case "Daily Rewards" -> {
                open(name, 3, Map.of(), width, height);
                fillDaily("ready", 7);
                screen.containerTick();
            }
            case "Confirm purchase" -> {
                openConfirmation(name, width, height, MARKED_TERMS);
                put(11, "Shift-click", "Shift-click to buy");
                screen.containerTick();
            }
            default -> openDecision(name, true, width, height);
        }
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
        assertEquals(width < 640, ((FlatButton) get("inventoryButton")).visible);
        assertNamedOnce("Sell an item");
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

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270", "427, 240", "320, 240"})
    void smallSellMenuSwitchesBetweenTheInventoryAndTheSteps(int width, int height) throws Exception {
        at(1000);
        openSell(false, width, height);
        fillSell(true);
        screen.containerTick();
        assertEquals(false, call("inventoryShown"), "the chosen item opens the steps");
        assertNotNull(cell(13));
        HubLayout.Rect submit = box(cell(49));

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
        int item = hotbarOver(submit);
        HubLayout.Rect both = box(cell(item)).intersect(submit);
        clickMiddle(both);
        assertSent(item, 0, ClickType.PICKUP);
        assertEquals(false, call("inventoryShown"));
        assertNotNull(cell(13));

        // The new item keeps the price that was already set.
        answered();
        assertEquals(submit, box(cell(49)));
        for (long time : new long[]{1100, 1249}) {
            at(time);
            clickMiddle(both);
            screen.mouseClicked(both.x() + both.width() / 2.0 + 2, both.y() + both.height() / 2.0 - 2, 0);
        }
        assertEquals(List.of(), sent, "the second half of the pick must not list the item");
        at(1250);
        clickMiddle(both);
        assertSent(49, 0, ClickType.PICKUP);
    }

    @Test
    void inventoryThatClosesOnceTheServerAnswersAlsoIgnoresTheSecondClick() throws Exception {
        openSell(true, 480, 270);
        HubLayout.Rect submit = box(cell(49));
        at(1000);
        openSell(false, 480, 270);
        int item = hotbarOver(submit);
        HubLayout.Rect both = box(cell(item)).intersect(submit);
        clickMiddle(both);
        assertSent(item, 0, ClickType.PICKUP);
        assertEquals(true, call("inventoryShown"));

        at(1300);
        fillSell(true);
        answered();
        assertEquals(false, call("inventoryShown"));
        at(1549);
        clickMiddle(both);
        assertEquals(List.of(), sent);
        at(1550);
        clickMiddle(both);
        assertSent(49, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "by keyboard {0}")
    @ValueSource(booleans = {true, false})
    void onlyTheClickThatClosedTheInventoryIsGuarded(boolean keyboard) throws Exception {
        at(1000);
        openSell(true, 480, 270);
        HubLayout.Rect submit = box(cell(49));
        press((FlatButton) get("inventoryButton"));
        int item = hotbarOver(submit);
        HubLayout.Rect both = box(cell(item)).intersect(submit);
        if (keyboard) {
            set(NativeMenuScreen.class, screen, "selected", item);
            tap(InputConstants.KEY_RETURN);
        } else {
            clickMiddle(both);
        }
        assertSent(item, 0, ClickType.PICKUP);
        answered();
        assertEquals(false, call("inventoryShown"));
        if (keyboard) {
            clickMiddle(both);
            assertSent(49, 0, ClickType.PICKUP);
        } else {
            click(45, 0);
            assertSent(45, 0, ClickType.PICKUP);
        }
    }

    @Test
    void inventoryThatStaysOpenTakesEveryQuickClick() throws Exception {
        at(1000);
        openSell(true, 960, 540);
        for (int count = 0; count < 3; count++) {
            click(54, 0);
            assertSent(54, 0, ClickType.PICKUP);
            answered();
        }
    }

    /** Puts something in the hotbar slot that lies over this button and returns its slot in the menu. */
    private int hotbarOver(HubLayout.Rect button) throws ReflectiveOperationException {
        for (int index = 0; index < 9; index++) {
            HubLayout.Rect shared = box(dock().get(27 + index)).intersect(button);
            if (shared.width() > 8 && shared.height() > 8) {
                carry(index);
                screen.containerTick();
                return 81 + index;
            }
        }
        throw new AssertionError("no hotbar slot lies over " + button);
    }

    @Test
    void closedInventoryLeavesTheSellViewTheWholeWidth() throws Exception {
        openSell(true, 560, 360);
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
        for (int[] size : SIZES) {
            for (int slot : List.of(11, 15)) {
                NativeMenuScreen.openingBy(null);
                openConfirmation(title, size[0], size[1], lore.replace(';', ',').split("\\|"));
                assertSame(get("confirmView"), get("custom"));
                assertFalse(((FlatButton) get("inventoryButton")).visible);
                assertNamedOnce(title);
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
            "Confirm purchase, Shop not found", "Confirm sale, Shop not found", "Accept Coinflip?, Stake: 100 coins|Balance: 500 coins"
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

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270, 364, 92", "667, 393, 551, 271", "960, 540, 660, 350"})
    void tradeAlwaysShowsTheInventoryAndHasNoToolbar(int width, int height, int roomWidth, int roomHeight) throws Exception {
        openTrade("Trade", width, height);
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        assertSame(get("tradeView"), get("custom"));
        assertEquals(true, call("inventoryShown"));
        assertEquals(0, call("toolbarHeight"));
        assertFalse(((FlatButton) get("inventoryButton")).visible);
        assertEquals(new HubLayout.Rect(content.x(), content.y(), roomWidth, roomHeight), call("customArea"));
        assertCellsInsideModal();
        assertCellsApart();
        assertDockApart(true);
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"480, 270", "667, 393", "960, 540"})
    void tradeConfirmationHasNoInventoryAndNoToolbar(int width, int height) throws Exception {
        openTrade("Confirm trade", width, height);
        assertSame(get("tradeView"), get("custom"));
        assertEquals(0, call("toolbarHeight"));
        assertFalse(((FlatButton) get("inventoryButton")).visible);
        assertEquals(((ModalShell) get("shell")).content(), call("customArea"));
        assertCellsInsideModal();
        assertCellsApart();
        assertDockApart(false);
    }

    @ParameterizedTest(name = "button {0}")
    @ValueSource(ints = {0, 1})
    void tradeOffersAnItemFromTheInventoryWithItsOwnButton(int button) throws Exception {
        openTrade("Trade", 480, 270);
        click(54, button);
        assertSent(54, button, ClickType.PICKUP);
        assertDockApart(true);
    }

    @Test
    void arrowKeysReachTheInventoryOfATrade() throws Exception {
        openTrade("Trade", 480, 270);
        for (int step = 0; step < 20 && (int) get("selected") < 54; step++) {
            tap(InputConstants.KEY_DOWN);
        }
        assertTrue((int) get("selected") >= 54);
    }

    @Test
    void inventoryClosedWhileATradeLoadsIsShownOnceItsItemsArrive() throws Exception {
        open("Trade", 6, Map.of());
        put(49, "How to trade", "Click an item in your inventory");
        screen.containerTick();
        assertNull(get("custom"));
        press((FlatButton) get("inventoryButton"));
        fillTrade("Trade");
        screen.containerTick();
        assertDockApart(true);
    }

    @ParameterizedTest(name = "{0}: {1}, {2}")
    @CsvSource({"Trade, You: not ready, Cancel", "Trade, Alex: not ready, Cancel trade", "Confirm trade, You: your turn, Cancel"})
    void otherContentsUnderATradeTitleKeepTheOrdinaryCards(String title, String first, String last) throws Exception {
        open(title, 6, Map.of(0, first, 50, last));
        screen.containerTick();
        assertNull(get("custom"));
        assertEquals(title, call("heading"));
        click(50, 0);
        assertSent(50, 0, ClickType.PICKUP);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Trade", "Confirm trade"})
    void playerShopNamedAfterATradeStaysAShop(String title) throws Exception {
        openShop(title, 960, 540);
        assertSame(get("shopView"), get("custom"));
    }

    private void openTrade(String title, int width, int height) throws Exception {
        open(title, 6, Map.of(), width, height);
        fillTrade(title);
        carry(9);
        screen.containerTick();
    }

    private void fillTrade(String title) {
        boolean editing = title.equals("Trade");
        put(0, editing ? "You: not ready" : "You: your turn");
        put(1, editing ? "You add $250.00" : "You give $250.00", "Balance: $500.00");
        put(7, editing ? "Alex adds $0.00" : "You get $0.00");
        put(8, editing ? "Alex: not ready" : "Alex: not confirmed");
        put(9, "Oak Log", editing ? "Click to take it back" : "");
        put(15, "Diamond");
        for (int slot : new int[]{12, 14, 21, 23, 30, 32}) {
            put(slot, editing ? "Not ready" : "Not confirmed");
        }
        if (editing) {
            put(48, "Ready");
            put(49, "How to trade");
        } else {
            put(45, "Back to the offers");
            put(49, "Shift-click", "Shift-click to trade", "You give:", "1x Oak Log", "You get:", "1x Diamond");
        }
        put(50, "Cancel trade");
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
            NativeMenuScreen.openingBy(null);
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
            if (DECISIONS.contains(title)) {
                putDecision(title);
            } else {
                put(13, "Oak Log", title.equals("Confirm sale")
                        ? new String[]{"Selling: 16", "Unit price: 5 coins", "You receive: 76 coins", "Buyer: Alex"} : MARKED_TERMS);
            }
            put(15, "Cancel");
        } else {
            put(4, "Oak Log");
            put(27, "Back");
        }
        put(slot, "Shift-click", marker, "Buyers pay 20 coins and get 16 items.", "Balance: 500 coins");
        screen.containerTick();
    }

    private static final int[][] SIZES = {{427, 240}, {480, 270}, {640, 360}, {667, 393}, {960, 540}};
    private static final List<String> DECISIONS = List.of("Remove listing?", "Feature listing?", "Buy a slot?", "Cancel buy order?");
    private static final String[] CANCEL_TERMS = {"Pays: 5 coins each", "Wanted: 48 of 64", "Buyer: Alex", "Click to cancel your order"};

    // The items SimpleEconomy 2.3.0 asks its four questions about.
    private void putDecision(String title) {
        switch (title) {
            case "Remove listing?" -> put(13, "Steak", "Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: 64",
                    "Sold: 0", "Remaining stock goes to /inbox");
            case "Feature listing?" -> put(13, "Steak", "Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: 64",
                    "Sold: 0", "Feature for 24h 0m", "Cost: 500 coins", "Balance: 5000 coins");
            case "Buy a slot?" -> put(13, "Extra shop slot", "Price: 1000 coins", "Balance: 5000 coins");
            case "Accept request?" -> put(13, "Alex", "wants to play Connect four for 100 coins.", "Balance: 5000 coins");
            default -> put(13, "Steak", CANCEL_TERMS);
        }
    }

    // Servers up to 2.1.0 send an unmarked Confirm.
    private void openDecision(String title, boolean marked, int width, int height) throws Exception {
        open(title, 3, Map.of(11, "Confirm", 15, "Cancel"), width, height);
        if (marked) {
            put(11, "Shift-click", "Shift-click to " + title.toLowerCase(Locale.ROOT).replace("?", ""));
        }
        putDecision(title);
        screen.containerTick();
    }

    @ParameterizedTest(name = "{0} marked {1}")
    @CsvSource({
            "Remove listing?, true", "Feature listing?, true", "Buy a slot?, true", "Cancel buy order?, true", "Accept request?, true",
            "Remove listing?, false", "Feature listing?, false", "Buy a slot?, false", "Cancel buy order?, false"
    })
    void questionsGetTheirOwnViewAndKeepTheirButtons(String title, boolean marked) throws Exception {
        for (int[] size : SIZES) {
            for (int slot : List.of(11, 15)) {
                openDecision(title, marked, size[0], size[1]);
                assertSame(get("decisionView"), get("custom"));
                assertFalse(((FlatButton) get("inventoryButton")).visible);
                assertNamedOnce(title);
                assertCellsInsideModal();
                assertCellsApart();
                assertEquals(List.of(), sent, "opening a question answers nothing");
                ((RecordingGameMode) minecraft.gameMode).predictPickup = true;
                click(slot, 0);
                click(slot, 0);
                assertSent(slot, 0, marked && slot == 11 ? ClickType.QUICK_MOVE : ClickType.PICKUP);
                sent.clear();
            }
        }
    }

    @Test
    void adminRemovalUsesTheViewOfItsQuestion() throws Exception {
        open("Remove listing?", 3, Map.of(11, "Confirm", 13, "Remove Steak", 15, "Cancel"));
        assertSame(get("decisionView"), get("custom"));
        click(11, 0);
        assertSent(11, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Remove listing?", "Feature listing?", "Buy a slot?", "Cancel buy order?"})
    void questionWithoutItsItemShowsWhatTheViewSupportsAndCanBeCancelled(String title) throws Exception {
        open(title, 3, Map.of(11, "Confirm", 15, "Cancel"));
        boolean supported = new DecisionView().supports(title, ordered());
        assertSame(supported ? get("decisionView") : null, get("custom"));
        click(15, 0);
        assertSent(15, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0}, {1} rows")
    @CsvSource({"Remove listing, 3", "remove listing?, 3", "Remove listing?, 4", "Buy a slot, 3", "Accept Coinflip?, 3"})
    void onlyTheExactQuestionsUseTheDecisionView(String title, int rows) throws Exception {
        open(title, rows, Map.of(11, "Confirm", 15, "Cancel"));
        putDecision("Remove listing?");
        screen.containerTick();
        assertNull(get("custom"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Remove listing?", "Feature listing?", "Buy a slot?", "Cancel buy order?"})
    void questionWhoseTermsChangedOrThatIsOnItsWayIsNotConfirmed(String title) throws Exception {
        openDecision(title, true, 960, 540);
        put(13, "Steak", "Price: 30 coins for 16 items, 1.88 coins each", "Per purchase: 16 items", "Stock: 64", "Sold: 0");
        click(11, 0);
        assertEquals(List.of(), sent, "the player has not seen these terms");

        putDecision(title);
        put(11, "Processing...");
        screen.containerTick();
        for (int slot : new int[]{11, 15, 11, 15}) {
            click(slot, 0);
        }
        assertEquals(List.of(), sent, "the server ignores both buttons until it is done");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Remove listing?", "Feature listing?", "Buy a slot?", "Cancel buy order?", "Daily Rewards",
            "Sell to buy order", "Inbox", "Categories", "Shops", "Coinflip Lobby", "New Coinflip", "Accept Coinflip?", "Coinflip",
            "Level", "Admin shops", "Admin shop"})
    void newViewsLeaveTheInventoryAndInheritedClicksAlone(String title) throws Exception {
        at(1000);
        openByName(title, 960, 540);
        at(2000);
        carry(0);
        screen.containerTick();
        assertEquals(List.of(), get("dock"));
        for (int slot : new int[]{4, 11, 13, menu.slots.size() - 1}) {
            for (ClickType type : ClickType.values()) {
                screen.slotClicked(menu.getSlot(slot), slot, 0, type);
            }
        }
        screen.mouseScrolled(480, 270, 0, 1);
        screen.mouseScrolled(480, 270, 0, -1);
        screen.mouseDragged(480, 270, 0, 5, 5);
        screen.mouseReleased(480, 270, 0);
        assertEquals(List.of(), sent);
    }

    // The items SimpleEconomy sends for Daily Rewards, on the third day of a cycle.
    private void fillDaily(String state, int days) {
        put(0, "Back");
        switch (state) {
            case "loading" -> put(4, "Loading...");
            case "claiming" -> put(4, "Claiming...");
            case "failed" -> put(4, "Could not load your streak", "Click to retry");
            default -> fillCalendar(state, days);
        }
    }

    private void fillCalendar(String state, int days) {
        boolean claimed = state.equals("claimed");
        String[] open = state.equals("capped") ? new String[]{"Reward: 350 coins", "Balance limit: this may pay no coins",
                "Claiming still uses up today's reward", "Click to claim"} : new String[]{"Reward: 350 coins", "Click to claim"};
        put(8, "Your streak", "Current: " + (claimed ? 3 : 2), "Best: 12", "Grace days: 1", "Time zone: Europe/Brussels",
                "Next reset: 2026-12-29 00:00 (UTC+01:00)", "Your grace day covers one missed day");
        if (claimed) {
            put(4, "Claimed today", "Reward: 350 coins", "Come back tomorrow");
        } else {
            put(4, "Claim day 3", open);
        }
        for (int day = 1; day <= days; day++) {
            int slot = 9 + (day - 1) / 7 * 9 + 1 + (day - 1) % 7;
            if (day == 3 && !claimed) {
                put(slot, "Day 3", open);
            } else {
                put(slot, "Day " + day, "Reward: " + (200 + 50 * day) + " coins",
                        day <= 3 ? "Claimed" : claimed && day == 4 ? "Tomorrow" : "Upcoming");
            }
        }
    }

    // Opened long enough ago, so no click counts as the second half of a double-click.
    private void openDaily(String state, int days, int width, int height) throws Exception {
        at(1000);
        open("Daily Rewards", Math.min(6, (days + 6) / 7 + 2), Map.of(), width, height);
        fillDaily(state, days);
        screen.containerTick();
        at(2000);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"ready, 4 12", "capped, 4 12", "claimed, ''", "loading, ''", "claiming, ''", "failed, 4"})
    void dailyRewardsOnlySendTheButtonsOfTheServer(String state, String buttons) throws Exception {
        List<Integer> allowed = new ArrayList<>(List.of(0));
        Stream.of(buttons.split(" ")).filter(slot -> !slot.isEmpty()).map(Integer::valueOf).forEach(allowed::add);
        for (int[] size : SIZES) {
            for (int days : new int[]{7, 14, 30}) {
                openDaily(state, days, size[0], size[1]);
                assertSame(get("dailyView"), get("custom"));
                assertFalse(((FlatButton) get("inventoryButton")).visible);
                assertNamedOnce("Daily Rewards");
                assertCellsApart();
                screen.containerTick();
                assertEquals(List.of(), sent, "nothing is collected by itself");

                Set<Integer> answered = new HashSet<>();
                for (MenuLayout.Cell cell : ((MenuLayout) get("layout")).cells()) {
                    clickMiddle(box(cell));
                    assertTrue(sent.stream().allMatch(click -> click.button() == 0 && click.type() == ClickType.PICKUP), sent::toString);
                    sent.forEach(click -> answered.add(click.slot()));
                    answered();
                }
                assertTrue(allowed.containsAll(answered), () -> state + " sent " + answered);
                assertEquals(allowed.contains(4), answered.contains(4), () -> state + " sent " + answered);
            }
        }
    }

    @Test
    void dailyRewardIsCollectedOncePerPress() throws Exception {
        openDaily("ready", 14, 960, 540);
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        click(4, 0);
        assertTrue(sent.stream().noneMatch(forward -> forward.type() == ClickType.PICKUP), () -> "sent " + sent);
        HELD_KEYS.clear();
        answered();

        set(NativeMenuScreen.class, screen, "selected", 4);
        ((RecordingGameMode) minecraft.gameMode).predictPickup = true;
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        click(4, 0);
        assertSent(4, 0, ClickType.PICKUP);
    }

    @Test
    void dailyRewardThatWasJustCollectedElsewhereIsNotSentAgain() throws Exception {
        openDaily("ready", 7, 960, 540);
        HubLayout.Rect collect = box(cell(4));
        fillDaily("claimed", 7);
        clickMiddle(collect);
        clickMiddle(collect);
        assertEquals(List.of(), sent);
    }

    @Test
    void unknownDailyItemsKeepTheOrdinaryLayout() throws Exception {
        open("Daily Rewards", 3, Map.of(0, "Back", 10, "Something else"));
        assertSame(DailyView.supports(ordered()) ? get("dailyView") : null, get("custom"));
        assertEquals("Today", NativeMenuScreen.activeTab((MenuKind) get("kind"), (String) get("roleTitle")));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "DAILY, Daily Rewards, Today", "LEVELING, Level, Today", "LEVELING, Daily Challenges, Today", "LEVELING, Today, Today",
            "LEVELING, Wardrobe, Wardrobe", "SHOP, Marketplace, Shop", "SHOP, Sell an item, Shop", "SHOP, Remove listing?, Shop",
            "ECONOMY, Economy Menu, Shop", "RTP, RTP Hub, RTP", "LIMITS, Block limits, Limits", "GENERIC, Unknown chest, ''"
    })
    void menusHighlightTheTabTheyBelongTo(MenuKind kind, String title, String tab) {
        assertEquals(tab, NativeMenuScreen.activeTab(kind, title));
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"640, 360", "667, 393", "960, 540", "1920, 1080"})
    void inventoryIsLeftOfTheSellViewOnly(int width, int height) throws Exception {
        openSell(true, width, height);
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        assertEquals(content, call("customArea"));
        assertEquals(((MenuView) get("custom")).inventory().x(), dock().getFirst().x());
        assertTrue(dock().get(8).x() + 18 < content.x() + content.width() / 2);
        assertDockApart(true);

        open("Sell an item", 4, Map.of(4, "Choose an item"), width, height);
        put(4, "Choose an item", "Click an item in your inventory");
        screen.containerTick();
        assertEquals(content.right(), dock().get(8).x() + 18, "the older form keeps its inventory on the right");
        open("Unknown chest", 3, Map.of(5, "Item"), width, height);
        assertEquals(content.right(), dock().get(8).x() + 18);
    }

    @ParameterizedTest(name = "{0} on {1}x{2}, item chosen {3}")
    @CsvSource({
            "Sell an item, 560, 360, true, true", "New buy order, 560, 360, true, true", "Sell an item, 560, 360, false, false",
            "New buy order, 560, 360, false, false", "Sell an item, 667, 393, true, false", "New buy order, 667, 393, true, false", "Sell an item, 480, 270, true, false", "New buy order, 480, 270, true, false"
    })
    void pickedItemIsPicturedBelowTheInventoryWithoutACell(String title, int width, int height, boolean chosen, boolean pictured)
            throws Exception {
        if (title.equals("Sell an item")) {
            openSell(chosen, width, height);
        } else {
            openForm(title, chosen, width, height);
        }
        TipCanvas canvas = new TipCanvas(width, height);
        Method draw = NativeMenuScreen.class.getDeclaredMethod("renderPicked", GuiGraphics.class);
        draw.setAccessible(true);
        draw.invoke(screen, canvas);
        assertEquals(pictured ? List.of("Oak Log") : List.of(), canvas.texts);
        if (pictured) {
            MenuLayout.Cell last = dock().getLast();
            screen.mouseClicked(last.x() - 60, last.y() + 60, 0);
            assertEquals(List.of(), sent);
        }
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"427, 240", "480, 270"})
    void inventoryStaysBelowASmallSellView(int width, int height) throws Exception {
        openSell(false, width, height);
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        assertEquals(content.bottom(), dock().getLast().y() + 18);
        assertEquals(content.x(), ((HubLayout.Rect) call("customArea")).x());
    }

    @SuppressWarnings("unchecked")
    private List<MenuLayout.Cell> dock() throws ReflectiveOperationException {
        return (List<MenuLayout.Cell>) get("dock");
    }

    @SuppressWarnings("unchecked")
    private List<MenuEntry> ordered() throws ReflectiveOperationException {
        return (List<MenuEntry>) call("ordered");
    }

    private String lore(int slot) throws ReflectiveOperationException {
        return ((MenuEntry) ((Map<?, ?>) get("entries")).get(slot)).lore();
    }

    private void openConfirmation(String title, int width, int height, String... lore) throws Exception {
        open(title, 3, Map.of(11, "Confirm", 15, "Cancel"), width, height);
        put(13, "Oak Log", lore);
        screen.containerTick();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "Economy Menu, economyView", "Inbox, inboxView", "Categories, categoriesView", "Shops, shopsView",
            "Buy orders, ordersView", "New buy order, createOrderView", "Sell to buy order, fillOrderView",
            "Coinflip Lobby, lobbyView", "New Coinflip, createFlipView", "Accept Coinflip?, acceptFlipView", "Level, levelView",
            "Admin shops, adminShopsView", "Admin shop, adminShopView", "New admin listing, adminListingView",
            "Edit admin listing, adminListingView"
    })
    void menuOfTheServerGetsItsOwnView(String title, String view) throws Exception {
        for (int[] size : SIZES) {
            openFilled(title, size[0], size[1]);
            assertSame(get(view), get("custom"));
            assertNamedOnce(title);
            assertCellsInsideModal();
        }
    }

    @ParameterizedTest(name = "{0}, {1} rows")
    @CsvSource({
            "Economy Menu, 3", "Inbox, 6", "Categories, 3", "Shops, 6", "Buy orders, 6", "New buy order, 4", "Sell to buy order, 3",
            "Economy Menu, 6", "Inbox, 5", "Shops, 5", "New buy order, 3", "Coinflip Lobby, 6", "New Coinflip, 3", "Coinflip, 6",
            "Level, 6", "Admin shops, 6", "Admin shop, 6", "Edit admin listing, 4"
    })
    void unknownItemsUnderAMenuTitleKeepTheOrdinaryLayoutAndItsClicks(String title, int rows) throws Exception {
        open(title, rows, Map.of(10, "Unknown item"));
        assertNull(get("custom"));
        assertEquals(title, call("heading"));
        click(10, 0);
        assertSent(10, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Categories, 22", "Shops, 49", "Buy orders, 49", "New buy order, 27", "Sell to buy order, 22",
            "Coinflip Lobby, 45", "New Coinflip, 18", "Accept Coinflip?, 15", "Coinflip, 22",
            "Admin shops, 49", "Admin shop, 49", "New admin listing, 36", "Edit admin listing, 36"})
    void escapeInAMenuOfTheServerGoesBackOnce(String title, int back) throws Exception {
        openFilled(title, 960, 540);
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        assertSent(back, 0, ClickType.PICKUP);
        assertClosed(0);
    }

    @ParameterizedTest(name = "{0} on {1}x{2} item chosen {3} inventory {4}")
    @CsvSource({
            "New buy order, 480, 270, false, true", "New buy order, 480, 270, true, false",
            "New buy order, 427, 240, false, true", "New buy order, 427, 240, true, false",
            "New buy order, 560, 360, false, true", "New buy order, 560, 360, true, true",
            "New buy order, 667, 393, false, true", "New buy order, 667, 393, true, true",
            "New buy order, 960, 540, false, true", "New buy order, 960, 540, true, true",
            "New admin listing, 480, 270, false, true", "New admin listing, 480, 270, true, false",
            "New admin listing, 667, 393, false, true", "New admin listing, 667, 393, true, true",
            "Edit admin listing, 427, 240, true, false", "Edit admin listing, 960, 540, true, true"
    })
    void formMakesRoomForTheInventoryAndForItsSteps(String title, int width, int height, boolean chosen, boolean inventory)
            throws Exception {
        openForm(title, chosen, width, height);
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        HubLayout.Rect area = (HubLayout.Rect) call("customArea");
        assertEquals(width < 640, ((FlatButton) get("inventoryButton")).visible);
        assertEquals(inventory, call("inventoryShown"));
        assertDockApart(inventory);
        assertEquals(content.right(), area.right());
        if (width >= 640) {
            assertEquals(content, area);
        } else if (inventory && width >= 560) {
            assertEquals(content.x(), dock().getFirst().x());
            assertEquals(dock().get(8).x() + 18 + MenuLayout.MARGIN, area.x());
        } else {
            assertEquals(content.x(), area.x());
        }
    }

    @ParameterizedTest(name = "{0} button {1} shift {2}")
    @CsvSource({"New buy order, 0, false, PICKUP", "New buy order, 1, false, PICKUP", "New buy order, 0, true, QUICK_MOVE",
            "New admin listing, 0, false, PICKUP", "New admin listing, 1, false, PICKUP", "New admin listing, 0, true, QUICK_MOVE"})
    void itemOfAFormIsPickedFromTheInventory(String title, int button, boolean shift, ClickType type) throws Exception {
        for (int[] size : SIZES) {
            sent.clear();
            HELD_KEYS.clear();
            openForm(title, false, size[0], size[1]);
            int item = menu.slots.size() - 36;
            if (shift) {
                HELD_KEYS.add(InputConstants.KEY_LSHIFT);
            }
            click(item + 1, button);
            assertEquals(List.of(), sent, "an empty place picks nothing");
            click(item, button);
            assertSent(item, button, type);
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"New buy order", "New admin listing"})
    void pickThatOpensTheStepsOfAFormIgnoresItsSecondHalf(String title) throws Exception {
        at(1000);
        openForm(title, false, 480, 270);
        HubLayout.Rect item = box(cell(menu.slots.size() - 36));
        clickMiddle(item);
        assertSent(menu.slots.size() - 36, 0, ClickType.PICKUP);
        fillForm(title, true);
        answered();
        assertEquals(false, call("inventoryShown"));
        at(1249);
        clickMiddle(item);
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"New buy order", "New admin listing", "Edit admin listing"})
    void arrowKeysReachTheInventoryOfAForm(String title) throws Exception {
        openForm(title, true, 667, 393);
        assertTrue(reachedByArrows().containsAll(dock().stream().map(MenuLayout.Cell::slot).toList()));
    }

    @ParameterizedTest(name = "slot {0} button {1}")
    @CsvSource({"21, 0", "21, 1", "23, 0", "23, 1", "25, 0", "25, 1"})
    void bothClicksOnTheLimitsOfAnAdminListingReachTheServer(int slot, int button) throws Exception {
        openForm("Edit admin listing", true, 960, 540);
        showOnly(slot, new HubLayout.Rect(300, 200, 60, 20));
        click(slot, button);
        assertSent(slot, button, ClickType.PICKUP);
    }

    @Test
    void oneViewServesBothAdminListingFormsAndFollowsTheirTitle() throws Exception {
        openForm("New admin listing", true, 960, 540);
        assertSame(get("adminListingView"), get("custom"));
        assertFalse(((Map<?, ?>) get("entries")).containsKey(44));
        openForm("Edit admin listing", true, 960, 540);
        assertSame(get("adminListingView"), get("custom"));
        assertTrue(((Map<?, ?>) get("entries")).containsKey(44));
    }

    // The items the server sends under each title.
    private void fillMenu(String title) {
        switch (title) {
            case "Economy Menu" -> {
                put(4, "Alex", "Balance: 5000 coins");
                put(10, "Market", "Browse player and server shops");
                put(11, "My Shop", "Manage your listings");
                put(12, "Inbox", "Claim waiting items");
                put(14, "Daily Reward", "Claim and view your streak");
                put(16, "Coinflip", "Wager against other players");
                put(22, "Close");
            }
            case "Inbox" -> {
                put(0, "Oak Log", "Quantity: 16", "From: Market purchase", "Received: 2026-12-01 12:00 UTC", "Click to claim");
                put(46, "Marketplace");
                put(49, "Claim all");
                put(51, "Refresh");
            }
            case "Categories" -> {
                List<String> names = List.of("All categories", "Building", "Nature", "Redstone", "Tools", "Combat", "Food",
                        "Brewing", "Enchanting", "Ingredients", "Misc");
                for (int slot = 0; slot < names.size(); slot++) {
                    put(slot, names.get(slot));
                }
                put(22, "Back");
            }
            case "Shops" -> {
                put(0, "Alex's Shop", "Owner: Alex", "Listings: 3", "Left click to open", "Right click to favorite");
                put(1, "Server Shop", "Owner: Server", "Listings: 12", "Left click to open", "Right click to unfavorite");
                put(49, "Back");
            }
            case "Buy orders" -> {
                put(0, "Steak", "Pays: 5 coins each", "Wanted: 48 of 64", "Buyer: Alex", "Click to sell to this order");
                put(1, "Steak", CANCEL_TERMS);
                put(47, "My orders only: off");
                put(49, "Back");
                put(51, "New buy order");
            }
            case "Sell to buy order" -> {
                put(4, "Oak Log", "Pays: 5 coins each", "Wanted: 64", "You have: 40", "Buyer: Alex");
                put(10, "Sell 1");
                put(11, "Sell 16");
                put(12, "Cannot sell 64");
                put(13, "Sell 40");
                put(14, "Sell custom amount");
                put(22, "Back");
            }
            case "Coinflip Lobby" -> {
                put(0, "Alex", "Stake: 100 coins", "Creator picked: Heads", "Expires in 90s", "Click to accept");
                put(1, "Your challenge", "Stake: 50 coins", "Creator picked: Tails", "Expires in 60s", "Click to cancel and refund");
                put(45, "Back");
                put(49, "Create challenge", "Stake 10 coins to 5000 coins");
                put(53, "Refresh");
            }
            case "New Coinflip" -> {
                put(4, "Your balance", "5000 coins");
                put(10, "Side: Heads", "Click to switch");
                put(12, "10 coins");
                put(13, "50 coins");
                put(14, "250 coins");
                put(15, "1000 coins");
                put(16, "Custom amount", "Min: 10 coins", "Max: 5000 coins");
                put(18, "Back");
                put(22, "Create challenge", "Stake: 10 coins", "Side: Heads", "Winner receives: 20 coins", "Expires after 120s");
            }
            case "Accept Coinflip?" -> {
                put(11, "Accept", FLIP_TERMS);
                put(13, "Alex", FLIP_TERMS);
                put(15, "Back");
            }
            case "Coinflip" -> fillFlip(true);
            case "Level" -> {
                put(4, "[1] Alex", "Level 12", "Total XP: 3400");
                put(11, "Progress", "|||||||||........... 45%", "450 / 1000 XP to level 13", "Next star in 8 levels");
                put(13, "XP today", "Total: 120 / 1000", "Mining: 80 / 400", "Combat: 40 / 400");
                put(15, "Next milestone: level 15", "Coins: 500 coins", "+5 claim chunks");
                put(20, "Daily Challenges", "Click to open");
                put(22, "Level perks", "+10 claim chunks", "+2 force-load chunks", "+1 homes");
                put(24, "Wardrobe", "Click to open");
            }
            case "Admin shops" -> {
                put(0, "Server Shop", "Listings: 12", "Click to manage");
                put(49, "Back");
                put(51, "Create admin shop");
            }
            case "Admin shop" -> {
                put(0, "Oak Log", "Price: 20 coins for 16 items, 1.25 coins each", "Per purchase: 16 items", "Stock: Unlimited",
                        "Buys at: 1 coin per item", "Click to edit");
                put(47, "Add listing");
                put(49, "Back");
                put(51, "View as customer");
            }
            default -> fillForm(title, true);
        }
    }

    private static final String[] FLIP_TERMS = {"Stake: 100 coins", "Your side: Tails", "Winner receives: 200 coins"};

    private void fillFlip(boolean revealed) {
        put(11, "Alex", "Heads");
        put(13, revealed ? "Tails" : "Heads", "Stake: 100 coins");
        put(15, "Sam", "Tails");
        put(6, revealed ? "Winner" : null);
        put(24, revealed ? "Winner" : null);
        put(22, revealed ? "Back to lobby" : null);
    }

    // Without the view the menu keeps its ordinary cards, and both must keep the result secret.
    private void openFlip(boolean view, boolean revealed) throws Exception {
        open("Coinflip", 3, Map.of());
        fillFlip(revealed);
        if (!view) {
            put(11, null);
        }
        set(LocalPlayer.class, minecraft.player, "connection", allocate(OldServerConnection.class));
        screen.containerTick();
        if (!view) {
            set(NativeMenuScreen.class, screen, "custom", null);
        }
        ACTIONS.clear();
    }

    private List<String> barTexts() {
        TipCanvas canvas = new TipCanvas(screen.width, screen.height);
        screen.renderBg(canvas, 0, -1, -1);
        return canvas.texts;
    }

    private void clickCoins() throws ReflectiveOperationException {
        clickMiddle(((ModalShell) get("shell")).nav(UiFonts.select(minecraft.font)::width).coins());
    }

    @ParameterizedTest(name = "own view {0}")
    @ValueSource(booleans = {true, false})
    void coinsStayHiddenUntilTheFlipIsRevealed(boolean view) throws Exception {
        Object header = field(ClientUi.class, "header").get(null);
        set(ClientUi.class, null, "header", new HeaderStats("5,100 coins", "Lv. 12", ""));
        try {
            openFlip(view, false);
            assertFalse(barTexts().contains("5,100"), "a new balance gives the result away");
            assertTrue(barTexts().contains("Lv. 12"));
            clickCoins();
            var nav = ((ModalShell) get("shell")).nav(UiFonts.select(minecraft.font)::width);
            clickMiddle(nav.tabs().getFirst());
            clickMiddle(nav.tabs().get(3));
            clickMiddle(nav.level());
            clickMiddle(nav.settings());
            assertEquals(List.of(), get("popup"));
            assertEquals(List.of(), ACTIONS);

            fillFlip(true);
            screen.containerTick();
            assertTrue(barTexts().contains("5,100"));
            clickCoins();
            assertEquals(List.of("/economy"), ACTIONS);
        } finally {
            set(ClientUi.class, null, "header", header);
        }
    }

    @Test
    void coinsAreHiddenBeforeTheFirstItemsOfAFlipArriveAndShownInOtherMenus() throws Exception {
        open("Coinflip", 3, Map.of());
        assertEquals(true, get("hidesCoins"));
        for (String title : List.of("Coinflip Lobby", "New Coinflip", "Accept Coinflip?", "Economy Menu", "Shops")) {
            openFilled(title, 960, 540);
            assertEquals(false, get("hidesCoins"), title);
        }
    }

    @ParameterizedTest(name = "slot {0} changes first")
    @ValueSource(ints = {11, 13})
    void coinsStayHiddenWhileAnAcceptedFlipSettles(int first) throws Exception {
        Object header = field(ClientUi.class, "header").get(null);
        set(ClientUi.class, null, "header", new HeaderStats("5,100 coins", "Lv. 12", ""));
        try {
            openFilled("Accept Coinflip?", 960, 540);
            set(LocalPlayer.class, minecraft.player, "connection", allocate(OldServerConnection.class));
            assertTrue(barTexts().contains("5,100"));
            showOnly(11, new HubLayout.Rect(300, 200, 60, 20));
            click(11, 0);
            assertSent(11, 0, ClickType.PICKUP);
            assertCoinsHidden();

            carry(9);
            screen.containerTick();
            assertCoinsHidden();
            for (int slot : new int[]{first, 24 - first}) {
                put(slot, slot == 13 ? "Flipping..." : null);
                screen.containerTick();
                assertCoinsHidden();
            }
            put(15, null);
            screen.containerTick();
            assertCoinsHidden();

            fillMenu("Accept Coinflip?");
            screen.containerTick();
            assertTrue(barTexts().contains("5,100"), "the question is back");
            clickCoins();
            assertEquals("/economy", ACTIONS.getLast());
        } finally {
            set(ClientUi.class, null, "header", header);
        }
    }

    private void assertCoinsHidden() throws ReflectiveOperationException {
        assertFalse(barTexts().contains("5,100"), "a new balance gives the result away");
        ACTIONS.clear();
        clickCoins();
        assertEquals(List.of(), ACTIONS);
    }

    @Test
    void newBalanceIsAskedOnceWhenTheFlipIsRevealed() throws Exception {
        open("Coinflip", 3, Map.of());
        fillFlip(false);
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        screen.init(minecraft, 960, 540);
        for (int tick = 0; tick < 250; tick++) {
            screen.containerTick();
        }
        assertEquals(0, sentPackets, "the server already settled the flip");

        fillFlip(true);
        screen.containerTick();
        assertEquals(1, sentPackets);
        for (int tick = 1; tick < 100; tick++) {
            screen.containerTick();
        }
        assertEquals(1, sentPackets);
        screen.containerTick();
        assertEquals(2, sentPackets);
    }

    @Test
    void balanceIsAskedSoonAfterAnOpenMenuChanged() throws Exception {
        open("Coinflip", 3, Map.of());
        fillFlip(true);
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        screen.init(minecraft, 960, 540);
        screen.containerTick();
        int opened = sentPackets;
        for (int tick = 0; tick < 41; tick++) {
            screen.containerTick();
        }
        assertEquals(opened, sentPackets, "nothing changed yet");
        put(6, "Winner", "Paid");
        for (int tick = 0; tick < 41; tick++) {
            screen.containerTick();
        }
        assertEquals(opened + 1, sentPackets);
    }

    @Test
    void escapeDuringAFlipDoesNotShowTheBalanceOnHome() throws Exception {
        open("Coinflip", 3, Map.of());
        fillFlip(false);
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        screen.containerTick();
        screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        assertNull(minecraft.screen);
        assertEquals(0, sentPackets);
        assertEquals(List.of(), sent);
        assertClosed(1);
    }

    @ParameterizedTest(name = "own view {0} by keyboard {1}")
    @CsvSource({"true, false", "true, true", "false, false", "false, true"})
    void challengesOfTheLevelMenuOpenTodayWhereItExists(boolean view, boolean keyboard) throws Exception {
        openLevel(view);
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        pressChallenges(keyboard);
        assertInstanceOf(BetterUiScreen.class, minecraft.screen);
        assertEquals(List.of(), sent);
        assertEquals(2, sentPackets, "the page request and the closed container");
    }

    @ParameterizedTest(name = "own view {0} by keyboard {1}")
    @CsvSource({"true, false", "true, true", "false, false", "false, true"})
    void challengesOfTheLevelMenuOpenTheTodayMenuOfAServerWithoutOurHub(boolean view, boolean keyboard) throws Exception {
        openLevel(view);
        set(LocalPlayer.class, minecraft.player, "connection", allocate(OldServerConnection.class));
        ACTIONS.clear();
        pressChallenges(keyboard);
        assertEquals(List.of("/today"), ACTIONS);
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "own view {0}")
    @ValueSource(booleans = {true, false})
    void challengesOfTheLevelMenuKeepTheirOwnMenuWithoutToday(boolean view) throws Exception {
        openLevel(view);
        pressChallenges(false);
        assertSent(20, 0, ClickType.PICKUP);
    }

    @Test
    void otherItemsOfTheLevelMenuAreSentAsBefore() throws Exception {
        openLevel(false);
        set(LocalPlayer.class, minecraft.player, "connection", allocate(RecordingConnection.class));
        showOnly(24, new HubLayout.Rect(300, 200, 60, 20));
        click(24, 0);
        assertSent(24, 0, ClickType.PICKUP);
        openLevel(false);
        sent.clear();
        put(20, "Something else");
        screen.containerTick();
        showOnly(20, new HubLayout.Rect(300, 200, 60, 20));
        click(20, 0);
        assertSent(20, 0, ClickType.PICKUP);
    }

    private void openLevel(boolean view) throws Exception {
        openFilled("Level", 960, 540);
        if (!view) {
            showOnly(20, new HubLayout.Rect(300, 200, 60, 20));
        }
    }

    private void pressChallenges(boolean keyboard) throws Exception {
        if (keyboard) {
            set(NativeMenuScreen.class, screen, "selected", 20);
            screen.keyPressed(InputConstants.KEY_RETURN, 0, 0);
        } else {
            click(20, 0);
        }
    }

    private void fillForm(String title, boolean chosen) {
        if (chosen) {
            put(4, "Oak Log", "Click one in your inventory", "Click another inventory item to change");
        } else {
            put(4, "Choose an item", "Click one in your inventory");
        }
        switch (title) {
            case "New buy order" -> {
                put(10, "Quantity 1");
                put(11, "Quantity 16");
                put(12, "Quantity 64");
                put(14, "Quantity: 16", "Click to type an amount");
                put(20, chosen ? "Price per item: 5 coins" : "Price per item: not set", "Click to type a price");
                put(24, "Category: Building", "Click to change");
                put(27, "Back");
                if (chosen) {
                    put(31, "Shift-click", "Shift-click to place buy order: 16 items for 80 coins", "16x Oak Log",
                            "Held in escrow: 80 coins", "Balance: 500 coins");
                } else {
                    put(31, "Choose an item and price");
                }
            }
            case "New admin listing", "Edit admin listing" -> {
                put(19, chosen ? "Price per purchase: 20 coins" : "Price per purchase: not set", "What a buyer pays each time",
                        "Click to type a price");
                put(21, "Stock: 640", "Left: set a limit", "Right: unlimited");
                put(22, "Items per purchase: 16", "What a buyer gets each time", "Click to type a number");
                put(23, "Buyback price: 1 coin per item", "Left: set a price", "Right: turn off");
                put(25, "Buyback budget: 2000 coins", "Left: set a budget", "Right: unlimited");
                put(31, "Category: Building", "Click to change");
                put(36, "Back");
                if (chosen) {
                    put(40, "Save listing", "Buyers pay 20 coins and get 16 items.");
                } else {
                    put(40, "Save listing", "Choose an item in your inventory", "Set a price per purchase");
                }
                if (title.equals("Edit admin listing")) {
                    put(44, "Remove listing");
                }
            }
            default -> throw new IllegalArgumentException(title);
        }
    }

    private void openFilled(String title, int width, int height) throws Exception {
        int rows = switch (title) {
            case "New buy order" -> 4;
            case "New admin listing", "Edit admin listing" -> 5;
            case "Inbox", "Shops", "Buy orders", "Coinflip Lobby", "Admin shops", "Admin shop" -> 6;
            default -> 3;
        };
        open(title, rows, Map.of(), width, height);
        fillMenu(title);
        screen.containerTick();
    }

    private void openForm(String title, boolean chosen, int width, int height) throws Exception {
        openFilled(title, width, height);
        fillForm(title, chosen);
        carry(9);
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
        assertEquals(-1, get("selected"));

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
            "Games, 6, 45, false",
            "Play Connect four, 6, 45, false",
            "Pig race, 6, 45, false",
            "RTP Hub, 6, 45, false",
            "RTP Hub, 6, 45, true",
            "Block limits, 6, 45, false",
            "Listing, 4, 27, false",
            "Daily Rewards, 3, 0, false"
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
        assertEquals(expected, call("inventoryOffered"));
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

        assertNamedOnce(title);
        HubLayout.Rect area = (HubLayout.Rect) get("headingArea");
        int top = call("heading").equals("") ? area.y() : area.bottom();
        List<MenuLayout.Cell> cells = ((MenuLayout) get("layout")).cells();
        assertFalse(cells.isEmpty());
        assertTrue(cells.stream().allMatch(cell -> cell.y() >= top), "an item covers the title");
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

    private void assertNamedOnce(String title) throws ReflectiveOperationException {
        if (get("custom") instanceof MenuView view && view.ownHeading() || (boolean) call("viewHoldsInventory")) {
            assertEquals("", call("heading"));
        } else {
            assertHeadingFits(get("custom") == null ? title : switch (title) {
                case "New buy order" -> "What do you want to buy?";
                case "New admin listing" -> "New listing";
                case "Edit admin listing" -> "Edit listing";
                default -> title;
            });
        }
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
        assertFalse(arrow("previous").visible);
        assertFalse(arrow("next").visible);

        openSearchedList("Block limits", null, "Block limits");
        HubLayout.Rect content = ((ModalShell) get("shell")).content();
        for (String name : List.of("previous", "next")) {
            AbstractButton button = arrow(name);
            assertTrue(button.visible);
            assertTrue(button.getX() >= content.x() && button.getRight() <= content.right()
                    && button.getY() >= content.y() && button.getBottom() <= content.bottom(), () -> name + " leaves " + content);
        }
        int page = (int) get("page");
        press(arrow("previous"));
        assertEquals(page - 1, get("page"));
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "page {0} of {1}, server before {2} after {3}: {4}")
    @CsvSource({
            "1, 3, false, false, 2 / 3", "1, 3, false, true, 2 / 3+", "1, 3, true, true, 2 / 3+", "1, 3, true, false, ''",
            "0, 1, false, false, 1 / 1", "0, 1, false, true, ''", "0, 1, true, false, ''"
    })
    void pageLabelNeverMakesUpATotal(int page, int pages, boolean before, boolean after, String label) {
        assertEquals(label, NativeMenuScreen.pageLabel(page, pages, before, after));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"mouse", "tab", "page keys"})
    void arrowsTurnThePagesHereAndThenPressTheOnesOfTheServer(String how) throws Exception {
        RecordingView custom = openPaged(3);
        assertTrue(arrow("previous").active, "the server has a page before the first one here");
        turnPage(how, true);
        turnPage(how, true);
        assertEquals(2, get("page"));
        assertTrue(render(0, 0).texts.contains("3 / 3+"));
        assertEquals(List.of(), sent);
        turnPage(how, true);
        assertSent(53, 0, ClickType.PICKUP);

        answered();
        set(NativeMenuScreen.class, screen, "page", 1);
        turnPage(how, false);
        assertEquals(0, get("page"));
        assertEquals(List.of(), sent);
        turnPage(how, false);
        assertSent(45, 0, ClickType.PICKUP);
        assertEquals(List.of("press 53 0 false", "press 45 0 false"), custom.calls.stream().filter(call -> call.startsWith("press")).toList());
    }

    @Test
    void aPageOfTheServerOpensAtTheEndWhereThePlayerComesIn() throws Exception {
        openPaged(3);
        set(NativeMenuScreen.class, screen, "page", 2);
        turnPage("page keys", true);
        assertSent(53, 0, ClickType.PICKUP);
        answered();
        assertEquals(2, get("page"), "the old page stays until the new cards are there");
        put(10, "Emerald");
        screen.containerTick();
        assertEquals(0, get("page"));

        turnPage("page keys", false);
        assertSent(45, 0, ClickType.PICKUP);
        answered();
        put(10, "Gold");
        screen.containerTick();
        assertEquals(2, get("page"));

        turnPage("page keys", false);
        put(10, "Iron");
        screen.containerTick();
        assertEquals(1, get("page"), "a page the player turned to stays");
    }

    @Test
    void theVariantsOfAnItemShowTheirOwnTooltipAndOpenOne() throws Exception {
        open("Choose a variant", 6, Map.of(46, "Back", 49, "Balance: 100 coins"));
        put(0, "Diamond Sword", "Forged long ago", "Price: 20 coins each", "Per purchase: 1 item", "Stock: 1", "Sold one at a time");
        put(1, "No longer available");
        screen.containerTick();
        assertSame(get("shopView"), get("custom"));
        assertNull(cell(1), "a variant that is gone is no card");
        enterLevel();
        MenuLayout.Cell picture = cell(ShopView.PICTURE);
        assertNull(render(picture.x() + picture.width() / 2, picture.y() + picture.height() / 2).tip, "it has its own tooltip");
        HELD_KEYS.add(InputConstants.KEY_LSHIFT);
        TipCanvas canvas = render(picture.x() + picture.width() / 2, picture.y() + picture.height() / 2);
        HELD_KEYS.clear();
        assertTrue(canvas.tip.lines().containsAll(List.of("Diamond Sword", "Forged long ago", "Sold one at a time")), canvas.tip.toString());
        click(ShopView.ACTION, 0);
        assertEquals(List.of(), sent);
        click(ShopView.ACTION, 0);
        assertSent(0, 0, ClickType.PICKUP);
    }

    @ParameterizedTest(name = "the view answers {0}")
    @ValueSource(ints = {-1, 46})
    void theViewDecidesWhichServerSlotTheArrowPresses(int answer) throws Exception {
        RecordingView custom = openPaged(1);
        custom.answersTheSlot = false;
        custom.answer = answer;
        press(arrow("next"));
        assertEquals(answer < 0 ? List.of() : List.of(answer), sent.stream().map(Forward::slot).toList());
    }

    @Test
    void oneServerClickIsSentUntilTheAnswer() throws Exception {
        openPaged(1);
        ((RecordingGameMode) minecraft.gameMode).predictPickup = true;
        press(arrow("next"));
        press(arrow("next"));
        press(arrow("previous"));
        assertSent(53, 0, ClickType.PICKUP);
    }

    @Test
    void oneLocalPageKeepsTheArrowsOfTheServer() throws Exception {
        openPaged(1);
        put(45, null);
        screen.containerTick();
        assertTrue(arrow("next").visible && arrow("next").active);
        assertTrue(arrow("previous").visible);
        assertFalse(arrow("previous").active, "the server has no page before this one");
        assertTrue(render(0, 0).texts.stream().noneMatch(text -> text.contains(" / ")));
        turnPage("page keys", false);
        assertEquals(List.of(), sent);
    }

    @Test
    void scrollingAndAnOutdatedPageButtonAskTheServerNothing() throws Exception {
        openPaged(1);
        screen.mouseScrolled(0, 0, 0, -1);
        screen.mouseScrolled(0, 0, 0, 1);
        put(53, null);
        press(arrow("next"));
        assertFalse(arrow("next").active);
        assertEquals(List.of(), sent);
    }

    @ParameterizedTest(name = "strip of {0}")
    @ValueSource(ints = {600, 90, 60})
    void pagesStandAtTheRightEndOfTheirRow(int width) throws Exception {
        RecordingView custom = openPaged(3);
        custom.pagerWidth = width;
        put(10, "Emerald");
        screen.containerTick();
        HubLayout.Rect strip = ((MenuLayout) get("layout")).pager();
        AbstractButton previous = arrow("previous");
        AbstractButton next = arrow("next");
        assertEquals(strip.right(), next.getRight());
        assertEquals(strip.right() - Math.min(PageFrame.PAGER, width), previous.getX());
        assertTrue(previous.getRight() < next.getX());
        assertEquals(List.of(strip.y(), strip.y()), List.of(previous.getY(), next.getY()));
    }

    private RecordingView openPaged(int pages) throws Exception {
        RecordingView custom = openCustom("Marketplace");
        custom.pages = pages;
        custom.pagerWidth = PageFrame.PAGER;
        custom.answersTheSlot = true;
        put(45, "Previous page");
        put(53, "Next page");
        screen.containerTick();
        custom.calls.clear();
        return custom;
    }

    private void turnPage(String how, boolean forward) throws ReflectiveOperationException {
        AbstractButton arrow = arrow(forward ? "next" : "previous");
        switch (how) {
            case "mouse" -> press(arrow);
            case "tab" -> {
                for (int step = 0; step < 10 && screen.getFocused() != arrow; step++) {
                    // The step that Tab makes, without the key settings a real client has.
                    ComponentPath path = screen.nextFocusPath(new FocusNavigationEvent.TabNavigation(true));
                    if (path == null) {
                        screen.setFocused(null);
                    } else {
                        path.applyFocus(true);
                    }
                }
                assertSame(arrow, screen.getFocused(), "Tab must reach the arrow");
                assertEquals(forward ? "Next page" : "Previous page", arrow.getMessage().getString());
                tap(InputConstants.KEY_RETURN);
            }
            default -> tap(forward ? InputConstants.KEY_PAGEDOWN : InputConstants.KEY_PAGEUP);
        }
    }

    private AbstractButton arrow(String name) throws ReflectiveOperationException {
        return (AbstractButton) get(name);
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
            "Daily Rewards, 6, 320, 240", "Remove listing?, 3, 320, 240", "Coinflip, 3, 320, 240",
            "Games, 6, 320, 240", "Play Connect four, 6, 320, 240", "Pig race, 6, 320, 240", "Connect four, 6, 320, 240"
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

    private void press(AbstractButton button) {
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

    private static CompoundTag gameInfo(String game) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("v", 1);
        tag.putString("game", game);
        return tag;
    }

    private void putGame(int slot, String name, CompoundTag game) {
        put(slot, name);
        CompoundTag root = new CompoundTag();
        root.put("simpleeconomy_game", game);
        container.getItem(slot).set(DataComponents.CUSTOM_DATA, CustomData.of(root));
    }

    // The items without which a view may leave the menu alone.
    private void fillGame(String title) {
        switch (title) {
            case "Games" -> {
                CompoundTag info = gameInfo("lobby");
                info.putBoolean("invites", true);
                info.putString("racePhase", "IDLE");
                info.putInt("raceTicks", 0);
                info.putBoolean("playing", false);
                putGame(4, "Games", info);
                putAct(20, "Coinflip", "coinflip");
                putAct(22, "Pig race", "race");
                putAct(24, "Connect four", "connect4");
                putAct(45, "Back", "back");
                putAct(53, "Chat invites: On", "invites");
            }
            case "Play Connect four" -> {
                CompoundTag info = gameInfo("picker");
                info.putLong("stake", 0);
                info.putInt("page", 1);
                info.putInt("pages", 1);
                putGame(4, "Pick a player", info);
                putAct(36, "Free game", "free");
                putAct(45, "Back", "back");
            }
            case "Pig race" -> fillRace();
            case "Connect four" -> fillFour(true, 600);
            default -> throw new IllegalArgumentException(title);
        }
    }

    private void putAct(int slot, String name, String act) {
        CompoundTag tag = new CompoundTag();
        tag.putString("act", act);
        putGame(slot, name, tag);
    }

    // As the server draws a race that nobody joined yet.
    private void fillRace() {
        List<String> pigs = List.of("Truffle", "Biscuit", "Hamlet", "Turbo");
        for (int slot = 0; slot < 36; slot++) {
            CompoundTag lane = new CompoundTag();
            lane.putString("act", "pick:" + (slot / 9 + 1));
            if (slot % 9 == 0) {
                lane.putInt("pig", slot / 9 + 1);
                lane.putLong("total", 0);
                lane.putInt("count", 0);
                lane.put("top", new ListTag());
            }
            putGame(slot, pigs.get(slot / 9), lane);
        }
        CompoundTag info = gameInfo("race");
        info.putString("phase", "IDLE");
        info.putLong("pot", 0);
        putGame(36, "0 coins in the pot", info);
        CompoundTag clock = new CompoundTag();
        clock.putInt("ticks", 0);
        clock.putInt("of", 600);
        clock.putIntArray("pos", new int[4]);
        putGame(44, "Back a pig to start a race", clock);
        putAct(45, "Back", "back");
    }

    private void openFour(boolean yourTurn, int ticks) throws Exception {
        open("Connect four", 6, Map.of());
        fillFour(yourTurn, ticks);
        screen.init(minecraft, 960, 540);
        SPOKEN.clear();
    }

    // As the server draws a free game without any pieces yet.
    private void fillFour(boolean yourTurn, int ticks) {
        for (int cell = 0; cell < 42; cell++) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("col", cell % 7);
            tag.putInt("row", cell / 7);
            if (yourTurn) {
                tag.putString("act", "drop:" + cell % 7);
            }
            putGame(cell / 7 * 9 + cell % 7 + 1, "Column " + (cell % 7 + 1), tag);
        }
        CompoundTag you = gameInfo("connect4");
        you.putString("phase", "PLAYING");
        you.putString("round", "00000000-0000-0000-0000-000000000001");
        you.putString("you", "red");
        fillPlayer(8, "Alex", "red", yourTurn, you);
        fillPlayer(0, "Jade", "gold", !yourTurn, new CompoundTag());
        CompoundTag clock = new CompoundTag();
        clock.putInt("ticks", ticks);
        clock.putInt("of", 600);
        put(yourTurn ? 18 : 26, null);
        putGame(yourTurn ? 26 : 18, ticks / 20 + " seconds left", clock);
        putAct(45, "Give up", "giveup");
    }

    private void fillPlayer(int slot, String name, String piece, boolean turn, CompoundTag tag) {
        tag.putString("id", "00000000-0000-0000-0000-00000000001" + slot);
        tag.putString("name", name);
        tag.putString("piece", piece);
        if (turn) {
            tag.putBoolean("turn", true);
        }
        putGame(slot, name, tag);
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
        menu = new ChestMenu(type, containerId, inventory, container, rows);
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
        assertEquals(List.of(new Forward(containerId, slot, button, type)), sent);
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
        private boolean answersTheSlot;
        private boolean virtual = true;
        private boolean frame = true;
        // The button for the server when its own part is pressed; it only holds until the next layout.
        private Integer sends;
        private int pages = 3;
        // Without a width there is no strip for the pages, and with one the server has pages too.
        private int pagerWidth;
        private HubLayout.Rect area;

        @Override
        public MenuLayout arrange(HubLayout.Rect area, List<MenuEntry> entries, String query, int page) {
            calls.add("arrange");
            this.area = area;
            MenuLayout.Cell item = new MenuLayout.Cell(0, area.x(), area.y() + 40, 20, 20);
            MenuLayout.Cell own = new MenuLayout.Cell(FIRST_VIRTUAL, area.x() + 40, area.y() + 40, 20, 20);
            return new MenuLayout(virtual ? List.of(item, own) : List.of(item), Math.min(page, pages - 1), pages, pagerWidth == 0 ? null
                    : new HubLayout.Rect(area.right() - pagerWidth, area.bottom() - FlatButton.HEIGHT, pagerWidth, FlatButton.HEIGHT));
        }

        @Override
        public int serverPage(boolean next) {
            return pagerWidth == 0 ? -1 : next ? 53 : 45;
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
            return answersTheSlot ? slot : answer;
        }

        @Override
        public int sentButton(int id, int button) {
            return sends != null && id == FIRST_VIRTUAL && calls.getLast().startsWith("press") ? sends : button;
        }

        @Override
        public void reset() {
            calls.add("reset");
        }
    }

    /** From left to right: one of the player's own items, the first item, a button that says why it is off, and a silent button. */
    private static final class StagedView implements MenuView {
        private static final int OWN_ITEM = 54;
        private static final int BUTTON = FIRST_VIRTUAL;
        private static final int PLAIN = FIRST_VIRTUAL + 1;
        private final List<Integer> pressed = new ArrayList<>();
        private final Set<Integer> described = new HashSet<>();
        private final boolean ownHeading;
        private int answer = -1;
        private boolean buttonGoesAfterAPress;
        private boolean buttonOnSecondPageOnly;
        private HubLayout.Rect area;

        private StagedView(boolean ownHeading) {
            this.ownHeading = ownHeading;
        }

        @Override
        public MenuLayout arrange(HubLayout.Rect area, List<MenuEntry> entries, String query, int page) {
            this.area = area;
            boolean gone = buttonGoesAfterAPress && !pressed.isEmpty() || buttonOnSecondPageOnly && page == 0;
            return new MenuLayout(Stream.of(OWN_ITEM, 0, BUTTON, OWN_ITEM + 1, PLAIN).filter(id -> !gone || id != BUTTON)
                    .map(id -> new MenuLayout.Cell(id, area.x() + 30 * List.of(OWN_ITEM, 0, BUTTON, OWN_ITEM + 1, PLAIN).indexOf(id),
                            area.y() + 40, 20, 20)).toList(), page, 2, null);
        }

        @Override
        public HubLayout.Rect searchFrame() {
            return null;
        }

        @Override
        public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        }

        @Override
        public int press(int slot, int button, boolean shift) {
            pressed.add(slot);
            return answer;
        }

        @Override
        public void reset() {
        }

        @Override
        public boolean ownHeading() {
            return ownHeading;
        }

        @Override
        public boolean focusable(int id) {
            return id != OWN_ITEM && id != OWN_ITEM + 1;
        }

        @Override
        public List<String> describe(int id, IntFunction<ItemStack> stacks) {
            described.add(id);
            return id == BUTTON ? List.of("Add", "You have none") : List.of();
        }
    }

    /** Everything of the given view except its picture. */
    private record Undrawn(MenuView view) implements MenuView {
        @Override
        public MenuLayout arrange(HubLayout.Rect area, List<MenuEntry> entries, String query, int page) {
            return view.arrange(area, entries, query, page);
        }

        @Override
        public HubLayout.Rect searchFrame() {
            return view.searchFrame();
        }

        @Override
        public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        }

        @Override
        public int press(int slot, int button, boolean shift) {
            return view.press(slot, button, shift);
        }

        @Override
        public int sentButton(int id, int button) {
            return view.sentButton(id, button);
        }

        @Override
        public void reset() {
            view.reset();
        }

        @Override
        public boolean ownHeading() {
            return view.ownHeading();
        }

        @Override
        public boolean focusable(int id) {
            return view.focusable(id);
        }

        @Override
        public List<String> describe(int id, IntFunction<ItemStack> stacks) {
            return view.describe(id, stacks);
        }
    }

    private record Tip(List<String> lines, int x, int y) {
    }

    /** Records the tooltip and the outlines, and draws nothing. */
    private static final class TipCanvas extends GuiGraphics {
        private final Map<HubLayout.Rect, Float> fills = new HashMap<>();
        private final int screenWidth;
        private final int screenHeight;
        private final Set<TextColor> colors = new HashSet<>();
        private final List<String> texts = new ArrayList<>();
        private Tip tip;
        // With its frame, only for a tooltip that the screen places itself.
        private HubLayout.Rect placed;

        private TipCanvas(int screenWidth, int screenHeight) {
            super(minecraft, new ViewCanvas().bufferSource());
            this.screenWidth = screenWidth;
            this.screenHeight = screenHeight;
        }

        private float outline(HubLayout.Rect cell) {
            return fills.get(new HubLayout.Rect(cell.x() - 1, cell.y() - 1, cell.width() + 2, 1));
        }

        @Override
        public void fill(RenderType type, int left, int top, int right, int bottom, int z, int color) {
            fills.put(new HubLayout.Rect(left, top, right - left, bottom - top), pose().last().pose().m32() + z);
        }

        @Override
        public void fillGradient(RenderType type, int left, int top, int right, int bottom, int from, int to, int z) {
        }

        @Override
        public int drawString(Font font, String text, float x, float y, int color, boolean shadow) {
            texts.add(text);
            return 0;
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
            return 0;
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
        }

        @Override
        public void renderItemDecorations(Font font, ItemStack stack, int x, int y, String count) {
        }

        @Override
        public void flush() {
        }

        @Override
        public void renderTooltip(Font font, List<Component> lines, Optional<TooltipComponent> image, ItemStack stack, int x, int y) {
            renderComponentTooltip(font, lines, x, y);
        }

        @Override
        public void renderComponentTooltip(Font font, List<Component> lines, int x, int y) {
            tip = new Tip(lines.stream().map(line -> plain(line.getVisualOrderText())).toList(), x, y);
        }

        @Override
        public void renderTooltip(Font font, List<FormattedCharSequence> lines, ClientTooltipPositioner positioner, int x, int y) {
            int width = lines.stream().mapToInt(line -> font.width(line)).max().orElse(0);
            int height = lines.size() == 1 ? 8 : 10 * lines.size();
            Vector2ic at = positioner.positionTooltip(screenWidth, screenHeight, x, y, width, height);
            tip = new Tip(lines.stream().map(this::plain).toList(), at.x(), at.y());
            placed = new HubLayout.Rect(at.x() - 4, at.y() - 4, width + 8, height + 8);
        }

        private String plain(FormattedCharSequence line) {
            StringBuilder text = new StringBuilder();
            line.accept((index, style, codePoint) -> {
                text.appendCodePoint(codePoint);
                colors.add(style.getColor());
                return true;
            });
            return text.toString();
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
        private boolean predictPickup;

        RecordingGameMode(List<Forward> sent) {
            super(null, null);
            this.sent = sent;
        }

        @Override
        public void handleInventoryMouseClick(int containerId, int slot, int button, ClickType type, Player player) {
            // The real client predicts a pickup before the host refreshes at the end of activate().
            if (predictPickup && type == ClickType.PICKUP) {
                player.containerMenu.setCarried(player.containerMenu.getSlot(slot).getItem().copy());
            }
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

    private static class RecordingConnection extends ClientPacketListener {
        private RecordingConnection() {
            super(null, null, null);
        }

        @Override
        public FeatureFlagSet enabledFeatures() {
            return FeatureFlags.DEFAULT_FLAGS;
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

    /** A server without Better-UI that has the menus of the other mods. */
    private static final class OldServerConnection extends RecordingConnection {
        @Override
        public boolean hasChannel(ResourceLocation payloadId) {
            return false;
        }

        @Override
        public CommandDispatcher<SharedSuggestionProvider> getCommands() {
            CommandDispatcher<SharedSuggestionProvider> commands = new CommandDispatcher<>();
            for (String name : List.of("economy", "today")) {
                commands.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name).executes(context -> 1));
            }
            return commands;
        }

        @Override
        public void sendCommand(String command) {
            ACTIONS.add("/" + command);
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
            SPOKEN.add(message);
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
