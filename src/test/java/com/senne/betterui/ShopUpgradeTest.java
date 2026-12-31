package com.senne.betterui;

import java.lang.reflect.Field;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

class ShopUpgradeTest {
    private static final Map<Integer, String> TOOLBAR = Map.ofEntries(Map.entry(36, "Browse shops"), Map.entry(37, "Categories"),
            Map.entry(38, "Sort: Newest"), Map.entry(39, "Search"), Map.entry(40, "Favorites only: off"),
            Map.entry(41, "Featured only: off"), Map.entry(42, "Buy orders"), Map.entry(44, "Add to favorites"),
            Map.entry(46, "Back"), Map.entry(47, "Inbox"), Map.entry(49, "Balance: $1,250.00"), Map.entry(51, "My shop"));
    private static Minecraft minecraft;

    private final IEventBus bus = BusBuilder.builder().build();
    private LocalPlayer player;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        minecraft = Minecraft.getInstance();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void joinWorld() throws Exception {
        player = allocate(LocalPlayer.class);
        Inventory inventory = new Inventory(player);
        set(player, "inventory", inventory);
        set(player, "inventoryMenu", new InventoryMenu(inventory, false, player));
        minecraft.player = player;
        minecraft.screen = null;
        bus.register(ClientUi.class);
    }

    // Packets are handled every frame, but the game ticks only 20 times a second.
    @Test
    void aShopIsOursInTheFirstFrameAfterItsContentsArrived() {
        ContainerScreen chest = open("Kai's Shop", 6);
        fill(chest);
        beforeFrame();
        NativeMenuScreen shop = assertInstanceOf(NativeMenuScreen.class, minecraft.screen);
        assertSame(chest.getMenu(), shop.getMenu());
        assertSame(chest.getTitle(), shop.getTitle());

        beforeFrame();
        assertSame(shop, minecraft.screen);
    }

    @Test
    void aShopWhoseContentsComeLaterIsUpgradedThen() {
        ContainerScreen chest = open("Kai's Shop", 6);
        beforeFrame();
        assertSame(chest, minecraft.screen);
        fill(chest);
        beforeFrame();
        assertInstanceOf(NativeMenuScreen.class, minecraft.screen);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6})
    void otherChestsStayVanilla(int rows) {
        ContainerScreen chest = open("Kai's Shop", rows);
        for (int slot = 0; slot < rows * 9; slot++) {
            chest.getMenu().getSlot(slot).set(named("Diamond"));
        }
        beforeFrame();
        assertSame(chest, minecraft.screen);
    }

    @Test
    void aShopInClassicViewStaysClassic() {
        ContainerScreen chest = open("Kai's Shop", 6);
        fill(chest);
        ClientUi.showClassic(chest.getMenu(), chest.getTitle());
        Screen classic = minecraft.screen;
        beforeFrame();
        assertSame(classic, minecraft.screen);
    }

    @Test
    void aMenuThatTheServerAlreadyLeftIsNotUpgraded() {
        ContainerScreen chest = open("Kai's Shop", 6);
        fill(chest);
        player.containerMenu = player.inventoryMenu;
        beforeFrame();
        assertSame(chest, minecraft.screen);
    }

    private void beforeFrame() {
        bus.post(new RenderFrameEvent.Pre(DeltaTracker.ZERO));
    }

    private ContainerScreen open(String title, int rows) {
        MenuType<?>[] types = {MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3,
                MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6};
        ChestMenu menu = new ChestMenu(types[rows - 1], 7, player.getInventory(), new SimpleContainer(rows * 9), rows);
        player.containerMenu = menu;
        ContainerScreen screen = new ContainerScreen(menu, player.getInventory(), Component.literal(title));
        minecraft.screen = screen;
        return screen;
    }

    private static void fill(ContainerScreen chest) {
        TOOLBAR.forEach((slot, name) -> chest.getMenu().getSlot(slot).set(named(name)));
    }

    private static ItemStack named(String name) {
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(((Unsafe) unsafe.get(null)).allocateInstance(type));
    }

    private static void set(Player player, String name, Object value) throws ReflectiveOperationException {
        Field field = Player.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(player, value);
    }
}
