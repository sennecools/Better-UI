package com.senne.betterui;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
public final class ClientUi {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MENU_TIMEOUT_TICKS = 60;
    static final KeyMapping OPEN_KEY = new KeyMapping(
            "key.betterui.open",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_U,
            "key.categories.betterui");
    // Menus the player, or their contents, asked to keep in the vanilla chest screen.
    private static final Set<ChestMenu> CLASSIC = Collections.newSetFromMap(new WeakHashMap<>());
    private static final MenuCursor CURSOR = new MenuCursor();
    private static HeaderStats header = HeaderStats.EMPTY;
    private static final NoticeSync.Server NOTICE_SERVER = new NoticeSync.Server() {
        @Override
        public boolean request() {
            return Network.request(Tab.OVERVIEW);
        }

        @Override
        public void send(String action, String arg) {
            Network.action(action, arg);
        }
    };
    // Belongs to the connection and not to the page, so choices that still wait are sent after the page closed.
    private static NoticeSync noticeSync = new NoticeSync(NOTICE_SERVER);
    // The left menu that stays on screen until the server opens the requested one.
    @Nullable
    private static Screen leaving;
    private static int leavingTicks;

    private ClientUi() {
    }

    public static void open(Tab tab) {
        Minecraft minecraft = Minecraft.getInstance();
        leaveContainer(minecraft.player);
        minecraft.setScreen(new BetterUiScreen(tab));
    }

    static void openMenu(String command) {
        Minecraft minecraft = Minecraft.getInstance();
        leaveContainer(minecraft.player);
        // Sent as the player's own command, so menus also open on servers without Better-UI.
        minecraft.player.connection.sendCommand(command);
        leaving = minecraft.screen instanceof NativeMenuScreen ? minecraft.screen : null;
        leavingTicks = 0;
    }

    // LocalPlayer.closeContainer() would also drop to the game, which flickers and centers the cursor.
    private static void leaveContainer(LocalPlayer player) {
        if (player.containerMenu != player.inventoryMenu) {
            player.connection.send(new ServerboundContainerClosePacket(player.containerMenu.containerId));
            player.containerMenu = player.inventoryMenu;
        }
    }

    static void forgetCursor() {
        CURSOR.forget();
    }

    static HeaderStats header() {
        return header;
    }

    /** Null until the current server has sent a snapshot; with the choices that it did not confirm yet. */
    @Nullable
    static NoticeState notices() {
        return noticeSync.answered() ? noticeSync.shown() : null;
    }

    static NoticeSync noticeSync() {
        return noticeSync;
    }

    static void requestHeader() {
        Network.request(Tab.OVERVIEW);
    }

    public static void snapshot(String json) {
        NoticeState answer = null;
        try {
            header = HeaderStats.parse(json);
            answer = NoticeState.parse(JsonParser.parseString(json).getAsJsonObject());
        } catch (JsonParseException | IllegalStateException invalid) {
            LOGGER.warn("Could not read the server snapshot", invalid);
            header = HeaderStats.EMPTY;
        }
        if (answer != null) {
            noticeSync.update(answer);
        }
        EquippedTrail.snapshot(header.trailsEnabled(), header.trailParticle());
        Screen open = Minecraft.getInstance().screen;
        if (open instanceof BetterUiScreen screen) {
            screen.update(json);
        } else if (open instanceof NoticeScreen screen) {
            screen.rebuildWhenChanged();
        }
    }

    @SubscribeEvent
    static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN_KEY);
    }

    @SubscribeEvent
    static void registerReload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            Scenery.clear();
            Pictures.clear();
        });
    }

    @SubscribeEvent
    static void readPictureNames(ClientTickEvent.Post event) {
        Pictures.tick();
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        boolean pressed = false;
        while (OPEN_KEY.consumeClick()) {
            pressed = true;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!pressed || minecraft.player == null || minecraft.screen != null) {
            return;
        }
        if (Network.request(Tab.OVERVIEW)) {
            open(Tab.OVERVIEW);
        } else {
            minecraft.player.displayClientMessage(Component.translatable("message.betterui.unsupported"), true);
        }
    }

    // An open page ticks the choices itself.
    @SubscribeEvent
    static void sendNotices(ClientTickEvent.Post event) {
        if (!(Minecraft.getInstance().screen instanceof NoticeScreen)) {
            noticeSync.tick(false);
        }
    }

    @SubscribeEvent
    static void closeUnansweredMenu(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (leaving == null) {
            return;
        }
        if (minecraft.screen != leaving) {
            leaving = null;
        } else if (++leavingTicks >= MENU_TIMEOUT_TICKS) {
            leaving = null;
            minecraft.setScreen(null);
        }
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        header = HeaderStats.EMPTY;
        noticeSync = new NoticeSync(NOTICE_SERVER);
        EquippedTrail.clear();
        CURSOR.forget();
        Scenery.clear();
        Pictures.loggedOut();
    }

    // Player shops have free-form titles, so they are only recognizable once their contents arrive, which can be between two ticks.
    @SubscribeEvent
    static void upgradeShop(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !isVanillaChest(minecraft.screen)) {
            return;
        }
        ContainerScreen screen = (ContainerScreen) minecraft.screen;
        ChestMenu menu = screen.getMenu();
        if (minecraft.player.containerMenu == menu && !CLASSIC.contains(menu)
                && MenuKind.detectShop(menu.getRowCount(), slot -> menu.getSlot(slot).getItem().getHoverName().getString())) {
            minecraft.setScreen(new NativeMenuScreen(menu, screen.getTitle(), detect(screen)));
        }
    }

    static void showClassic(ChestMenu menu, Component title) {
        Minecraft minecraft = Minecraft.getInstance();
        CLASSIC.add(menu);
        minecraft.setScreen(new ContainerScreen(menu, minecraft.player.getInventory(), title));
    }

    // Titles can be copied by renaming a chest, but stored items rarely have a custom name or lore.
    static boolean isServerMenu(ChestMenu menu) {
        for (int slot = 0; slot < menu.getRowCount() * 9; slot++) {
            ItemStack stack = menu.getSlot(slot).getItem();
            if (stack.has(DataComponents.CUSTOM_NAME) || !stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isVanillaChest(Screen screen) {
        return screen != null && screen.getClass() == ContainerScreen.class;
    }

    static boolean isOurs(@Nullable Screen screen) {
        return screen instanceof BetterUiScreen || screen instanceof NativeMenuScreen || screen instanceof TextPromptScreen
                || screen instanceof BetterUiConfigScreen || screen instanceof NoticeScreen;
    }

    private static MenuKind detect(ContainerScreen screen) {
        return MenuKind.detect(screen.getTitle().getString(), screen.getMenu().getRowCount());
    }

    @SubscribeEvent
    static void onScreenOpening(ScreenEvent.Opening event) {
        if (event.getNewScreen() instanceof AnvilScreen anvil && TextPromptScreen.replaces(anvil, event.getCurrentScreen())) {
            if (event.getCurrentScreen() instanceof NativeMenuScreen menu && menu.takesPrompt(anvil)) {
                event.setCanceled(true);
                return;
            }
            event.setNewScreen(new TextPromptScreen(anvil.getMenu(), anvil.getTitle()));
        }
        boolean chest = isVanillaChest(event.getNewScreen());
        Minecraft minecraft = Minecraft.getInstance();
        CURSOR.opening(minecraft.mouseHandler, minecraft.getWindow(), Util.getMillis(), chest || isOurs(event.getNewScreen()));
        if (!chest) {
            return;
        }
        ContainerScreen screen = (ContainerScreen) event.getNewScreen();
        MenuKind kind = detect(screen);
        if (kind != MenuKind.GENERIC && !CLASSIC.contains(screen.getMenu())) {
            event.setNewScreen(new NativeMenuScreen(screen.getMenu(), screen.getTitle(), kind));
        }
    }

    @SubscribeEvent
    static void onScreenClosing(ScreenEvent.Closing event) {
        if (isOurs(event.getScreen())) {
            Minecraft minecraft = Minecraft.getInstance();
            CURSOR.save(minecraft.mouseHandler, minecraft.getWindow(), Util.getMillis());
        }
    }

    @SubscribeEvent
    static void onScreenInit(ScreenEvent.Init.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        CURSOR.opened(minecraft.mouseHandler, minecraft.getWindow());
        if (!isVanillaChest(event.getScreen())) {
            return;
        }
        ContainerScreen screen = (ContainerScreen) event.getScreen();
        Component label = Component.literal("Better view");
        int width = minecraft.font.width(label) + 10;
        int x = screen.getGuiLeft() + screen.getXSize() - width;
        int y = Math.max(1, screen.getGuiTop() - 16);
        event.addListener(Button.builder(label, button -> enhance(screen)).bounds(x, y, width, 14).build());
    }

    // Buttons that other mods add to every screen, such as inventory sorting, would cover our text.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void removeForeignButtons(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!isOurs(screen) && !Updates.isOurs(screen)) {
            return;
        }
        for (GuiEventListener listener : List.copyOf(event.getListenersList())) {
            if (isForeignButton(listener)) {
                if (screen.getFocused() == listener) {
                    screen.setFocused(null);
                }
                event.removeListener(listener);
            }
        }
    }

    // Every button on our own screens is a class of this package.
    private static boolean isForeignButton(GuiEventListener listener) {
        return listener instanceof AbstractButton
                && !listener.getClass().getPackageName().equals(ClientUi.class.getPackageName());
    }

    private static void enhance(ContainerScreen screen) {
        ChestMenu menu = screen.getMenu();
        MenuKind kind = isServerMenu(menu) ? detect(screen) : MenuKind.GENERIC;
        CLASSIC.remove(menu);
        Minecraft.getInstance().setScreen(new NativeMenuScreen(menu, screen.getTitle(), kind));
    }
}
