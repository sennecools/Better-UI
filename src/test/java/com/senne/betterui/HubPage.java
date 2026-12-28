package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import sun.misc.Unsafe;

/** The real hub screen on one tab, recorded in content coordinates at any scroll position. Needs {@link #startClient}. */
final class HubPage extends BetterUiScreen {
    private static final int LARGEST_WINDOW = 1000;
    private static final int OFF_SCREEN = -1;

    private static Server server;
    private static HubPage current;

    private final List<Target> targets = new ArrayList<>();
    private final List<String> actions = new ArrayList<>();
    private final Set<Actions.Menu> menus = EnumSet.allOf(Actions.Menu.class);
    private final HubLayout layout;
    private ViewCanvas canvas;
    private Tab tab;
    private boolean closed;
    private int originY;
    private int mouseX = OFF_SCREEN;
    private int mouseY = OFF_SCREEN;

    /** Something to click, in content coordinates and also when scrolled out of view. */
    record Target(Rect area, String label, List<String> tip) {
    }

    private HubPage(Tab tab, int windowWidth, int windowHeight) {
        super(tab);
        this.tab = tab;
        layout = HubLayout.of(windowWidth, windowHeight);
        init((Client) Minecraft.getInstance(), windowWidth, windowHeight);
        draw();
    }

    /** Replaces the game by one without a player or world, on a server that offers every menu. */
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        Unsafe unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        Client client = (Client) unsafe.allocateInstance(Client.class);
        for (String name : List.of("window", "soundManager", "narrator", "options")) {
            Field field = field(Minecraft.class, name);
            field.set(client, field.get(Minecraft.getInstance()));
        }
        field(Minecraft.class, "font").set(client, ViewCanvas.FONT);
        field(Minecraft.class, "instance").set(null, client);
        server = (Server) unsafe.allocateInstance(Server.class);
    }

    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    /** A page with exactly this much room for the view: 204 to 660 wide and up to 350 high. */
    static HubPage of(Tab tab, int width, int height) {
        return window(tab, size(width, size -> HubLayout.of(size, size).viewport().width() == width && width >= HubLayout.MIN_CONTENT_WIDTH),
                size(height, size -> HubLayout.of(size, size).viewport().height() == height));
    }

    /** A page in a window of this size, in GUI pixels. */
    static HubPage window(Tab tab, int width, int height) {
        return new HubPage(tab, width, height);
    }

    private static int size(int wanted, IntPredicate fits) {
        return IntStream.rangeClosed(1, LARGEST_WINDOW).filter(fits).findFirst()
                .orElseThrow(() -> new AssertionError("No window has " + wanted + " pixels for the view"));
    }

    /** Receives a snapshot; until the first one the page shows "Loading...". */
    HubPage show(String json) {
        update(json);
        draw();
        return this;
    }

    /** Chooses which menus the server offers from now on. */
    HubPage offer(Actions.Menu... offered) {
        menus.clear();
        menus.addAll(List.of(offered));
        draw();
        return this;
    }

    /** Draws a new frame; every input here already does so, but {@link #tick} and {@link #select} do not. */
    void draw() {
        current = this;
        targets.clear();
        originY = layout.originY(number("scroll"));
        canvas = new ViewCanvas(layout.viewport());
        canvas.pose().translate(-layout.viewport().x(), -originY, 0);
        render(canvas, mouseX, mouseY, 0);
    }

    /** What the last frame drew inside the viewport, also the parts that the game clips. */
    ViewCanvas canvas() {
        return canvas;
    }

    /** The whole page, as high as the view said it is. */
    Rect content() {
        return new Rect(0, 0, layout.contentWidth(), (int) number("contentHeight"));
    }

    /** The part of the page that the player sees now. */
    Rect visible() {
        Rect view = layout.viewport();
        return new Rect(0, view.y() - originY, view.width(), view.height());
    }

    /** In drawing order, so where two overlap the last one gets the click. */
    List<Target> targets() {
        return List.copyOf(targets);
    }

    Optional<Target> target(String label) {
        return targets.stream().filter(target -> target.label().equals(label)).findFirst();
    }

    /** What a click at the mouse would press. */
    Optional<Target> hovered() {
        int x = mouseX - layout.viewport().x();
        int y = mouseY - originY;
        return targets.reversed().stream().filter(target -> target.area().contains(x, y)).findFirst();
    }

    /** Scrolls there when needed and puts the mouse on the middle. */
    void point(Rect area) {
        int x = area.x() + area.width() / 2;
        int y = area.y() + area.height() / 2;
        int notches = y < visible().y() ? 1 : -1;
        while (!visible().contains(x, y)) {
            int before = originY;
            scroll(notches);
            assertTrue(originY != before, area + " cannot be scrolled into view");
        }
        mouseX = layout.viewport().x() + x;
        mouseY = originY + y;
        draw();
    }

    void click(Rect area) {
        point(area);
        assertTrue(input(() -> mouseClicked(mouseX, mouseY, InputConstants.MOUSE_BUTTON_LEFT)), "Nothing to click at " + area);
        input(() -> mouseReleased(mouseX, mouseY, InputConstants.MOUSE_BUTTON_LEFT));
    }

    void click(Target target) {
        point(target.area());
        assertEquals(target.area(), hovered().map(Target::area).orElse(null), "Something else covers " + target);
        click(target.area());
    }

    /** Clicks the first target with this label, or else the first text that reads so. */
    void click(String label) {
        Optional<Target> target = target(label);
        if (target.isPresent()) {
            click(target.get());
        } else {
            click(canvas.text(label).area());
        }
    }

    /** Turns the mouse wheel, up when positive. */
    void scroll(int notches) {
        input(() -> mouseScrolled(layout.viewport().x(), layout.viewport().y(), 0, notches));
    }

    /** Presses a key of {@link InputConstants}; false when nothing used it. */
    boolean press(int key) {
        return press(key, 0);
    }

    boolean press(int key, int modifiers) {
        return input(() -> keyPressed(key, 0, modifiers));
    }

    void type(String text) {
        text.chars().forEach(character -> assertTrue(input(() -> charTyped((char) character, 0)), "Nothing takes the text " + text));
    }

    private boolean input(BooleanSupplier event) {
        current = this;
        boolean used = event.getAsBoolean();
        draw();
        return used;
    }

    /** What went to the server so far, as "action:argument". */
    List<String> actions() {
        return List.copyOf(actions);
    }

    Tab tab() {
        return tab;
    }

    boolean closed() {
        return closed;
    }

    @Override
    void select(Tab target) {
        super.select(target);
        tab = target;
    }

    @Override
    void hit(Rect content, String label, List<String> tip, Runnable onClick) {
        super.hit(content, label, tip, onClick);
        targets.add(new Target(content, label, List.copyOf(tip)));
    }

    @Override
    public void onClose() {
        closed = true;
    }

    private double number(String name) {
        try {
            return ((Number) field(BetterUiScreen.class, name).get(this)).doubleValue();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class Client extends Minecraft {
        private Client() {
            super(null);
        }

        @Override
        public ClientPacketListener getConnection() {
            return server;
        }

        @Override
        public InputType getLastInputType() {
            return InputType.MOUSE;
        }

        @Override
        public void setScreen(@Nullable Screen shown) {
            screen = shown;
        }
    }

    private static final class Server extends ClientPacketListener {
        private Server() {
            super(null, null, null);
        }

        @Override
        public CommandDispatcher<SharedSuggestionProvider> getCommands() {
            CommandDispatcher<SharedSuggestionProvider> commands = new CommandDispatcher<>();
            current.menus.forEach(menu -> commands.register(
                    LiteralArgumentBuilder.<SharedSuggestionProvider>literal(menu.command()).executes(context -> 1)));
            return commands;
        }

        // The tab list is empty.
        @Override
        public Collection<PlayerInfo> getOnlinePlayers() {
            return List.of();
        }

        @Override
        @Nullable
        public PlayerInfo getPlayerInfo(UUID id) {
            return null;
        }

        @Override
        @Nullable
        public PlayerInfo getPlayerInfo(String name) {
            return null;
        }

        @Override
        public boolean hasChannel(ResourceLocation payloadId) {
            return true;
        }

        @Override
        public void send(Packet<?> packet) {
            if (packet instanceof ServerboundCustomPayloadPacket custom && custom.payload() instanceof Network.UiActionPayload action) {
                current.actions.add(action.action() + ":" + action.arg());
            }
        }
    }
}
