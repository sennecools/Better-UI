package com.senne.betterui;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.widget.ExtendedButton;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForeignWidgetsTest {
    private static Minecraft minecraft;

    private Inventory inventory;

    private enum Ours {
        HUB, MENU, PROMPT, SETTINGS, UPDATE
    }

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        minecraft = Minecraft.getInstance();
        set(Minecraft.class, minecraft, "mouseHandler", new MouseHandler(minecraft));
        minecraft.setLastInputType(InputType.MOUSE);
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void joinWorld() throws Exception {
        LocalPlayer player = allocate(LocalPlayer.class);
        inventory = new Inventory(player);
        set(Player.class, player, "inventory", inventory);
        minecraft.player = player;
        ClientUi.forgetCursor();
    }

    @ParameterizedTest
    @EnumSource(Ours.class)
    void ourScreensKeepTheirOwnWidgetsAndDropForeignButtons(Ours kind) throws Exception {
        Screen screen = open(kind);
        List<GuiEventListener> own = List.copyOf(screen.children());
        assertTrue(own.stream().anyMatch(AbstractButton.class::isInstance), "the screen must have buttons of its own");

        assertEquals(own, shown(screen, own, EventPriority.NORMAL, sortButton(), Button.builder(Component.empty(), pressed -> { }).build()));
        assertEquals(own, shown(screen, own, EventPriority.HIGHEST, sortButton()));
    }

    @Test
    void buttonsAddedBeforeOurInitAreDroppedToo() throws Exception {
        Screen screen = open(Ours.MENU);
        List<GuiEventListener> own = List.copyOf(screen.children());
        List<GuiEventListener> early = new ArrayList<>(List.of(sortButton()));
        early.addAll(own);
        assertEquals(own, shown(screen, early, EventPriority.NORMAL));
    }

    @Test
    void otherForeignListenersStay() throws Exception {
        Screen screen = open(Ours.MENU);
        List<GuiEventListener> own = List.copyOf(screen.children());
        GuiEventListener overlay = new EditBox(minecraft.font, 0, 0, 10, 10, Component.empty());
        List<GuiEventListener> expected = new ArrayList<>(own);
        expected.add(overlay);
        assertEquals(expected, shown(screen, own, EventPriority.NORMAL, overlay, sortButton()));
    }

    @Test
    void aDroppedButtonLosesTheFocusAndOurOwnWidgetKeepsIt() throws Exception {
        Screen screen = open(Ours.PROMPT);
        List<GuiEventListener> own = List.copyOf(screen.children());
        GuiEventListener input = screen.getFocused();
        assertTrue(own.contains(input));
        shown(screen, own, EventPriority.NORMAL, sortButton());
        assertSame(input, screen.getFocused());

        GuiEventListener foreign = sortButton();
        screen.setFocused(foreign);
        shown(screen, own, EventPriority.NORMAL, foreign);
        assertNull(screen.getFocused());
    }

    @Test
    void screensOfTheGameAndOtherModsKeepEveryButton() {
        ContainerScreen chest = new ContainerScreen(chest(), inventory, Component.literal("Chest"));
        for (Screen screen : List.of(new PauseScreen(true), chest)) {
            GuiEventListener foreign = sortButton();
            assertTrue(shown(screen, List.of(), EventPriority.NORMAL, foreign).contains(foreign), screen.getClass().getSimpleName());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Buy how many?", "How many times 16 items?", "How many times 2304 items?",
            "Items per purchase", "Items for 20 coins", "Items for $1,250.50", "Items for 1 coin",
            "Price per purchase", "Price per item", "Price for 1 item", "Price for 16 items",
            "Put in stock", "Stock", "Quantity", "Unit price", "New unit price", "Your coins"
    })
    void shopPromptsAreRecognizedWithoutAMenuBehindThem(String title) {
        assertTrue(TextPromptScreen.isPromptTitle(title));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "Name your pet", "Items for sale", "Price for a pet", "Price for 16 items each",
            "How many times?", "My How many times 16 items?", "Repair & Name", "Your coins:"
    })
    void otherAnvilTitlesAreNotShopPrompts(String title) {
        assertFalse(TextPromptScreen.isPromptTitle(title));
    }

    // The same bus and priorities as in the game, with another mod that adds its widgets when a screen opens.
    private static List<GuiEventListener> shown(
            Screen screen, List<GuiEventListener> present, EventPriority priority, GuiEventListener... foreign) {
        IEventBus bus = BusBuilder.builder().build();
        bus.register(ClientUi.class);
        Consumer<ScreenEvent.Init.Post> otherMod = event -> List.of(foreign).forEach(event::addListener);
        bus.addListener(priority, false, ScreenEvent.Init.Post.class, otherMod);
        List<GuiEventListener> children = new ArrayList<>(present);
        bus.post(new ScreenEvent.Init.Post(screen, children, children::add, children::remove));
        return children;
    }

    private Screen open(Ours kind) {
        Screen screen = switch (kind) {
            case HUB -> new BetterUiScreen(Tab.OVERVIEW);
            case MENU -> new NativeMenuScreen(chest(), Component.literal("Marketplace"), MenuKind.SHOP);
            case PROMPT -> new TextPromptScreen(new AnvilMenu(8, inventory), Component.literal("Quantity"), "1");
            case SETTINGS -> new BetterUiConfigScreen(null);
            case UPDATE -> new UpdateScreen(null);
        };
        screen.init(minecraft, 960, 540);
        return screen;
    }

    private ChestMenu chest() {
        return new ChestMenu(MenuType.GENERIC_9x6, 7, inventory, new SimpleContainer(54), 6);
    }

    // Inventory Tweaks draws its sort buttons with this class.
    private static GuiEventListener sortButton() {
        return new ExtendedButton(0, 0, 14, 16, Component.empty(), pressed -> { });
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(((Unsafe) unsafe.get(null)).allocateInstance(type));
    }

    private static void set(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
