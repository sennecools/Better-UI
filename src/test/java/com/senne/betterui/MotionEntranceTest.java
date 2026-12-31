package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.CommandDispatcher;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

/** Samples whole entrances through the real screens, with the window tint and the card covers composited. */
class MotionEntranceTest {
    private static final int WIDTH = 960;
    private static final int HEIGHT = 540;
    private static final int STEP = 5;
    private static final int LAST = 800;
    // The font draws anything below this as opaque.
    private static final float THRESHOLD = 4 / 255F;
    private static final float TOLERANCE = 0.02F;
    private static final double SAME_PLACE = 30;

    private final NativeMenuScreenTest client = new NativeMenuScreenTest();
    private LongSupplier clock;
    private BooleanSupplier enabled;
    private long now;
    // The native screen tests and the hub page each have a client of their own.
    private static Object nativeClient;
    private static Object hubClient;

    /** Something drawn: {@code alpha} is its own, {@code seen} what is left of it under later covers. */
    private record Mark(String label, boolean text, float x, float y, float z, float alpha, int order) {
    }

    // An overlay has no depth test, so it lies over everything drawn before it.
    private record Cover(Rect area, float z, float top, float bottom, boolean overlay, int order) {
        float at(float y) {
            return top + (bottom - top) * (y - area.y()) / Math.max(1, area.height());
        }
    }

    private record Frame(int age, float panel, List<Mark> marks, List<Cover> covers) {
        float seen(Mark mark) {
            float seen = mark.alpha();
            for (Cover cover : covers) {
                boolean later = cover.order() > mark.order();
                boolean above = cover.overlay() ? later : cover.z() > mark.z() + 0.01F || cover.z() >= mark.z() - 0.01F && later;
                if (above && cover.area().contains(mark.x(), mark.y())) {
                    seen *= 1 - cover.at(mark.y());
                }
            }
            return seen;
        }

        float seenNear(Mark probe) {
            return (float) marks.stream()
                    .filter(mark -> mark.label().equals(probe.label()) && Math.hypot(mark.x() - probe.x(), mark.y() - probe.y()) <= SAME_PLACE)
                    .mapToDouble(this::seen).max().orElse(0);
        }
    }

    @BeforeAll
    static void startClient() throws Exception {
        HubPage.startClient();
        hubClient = Minecraft.getInstance();
        nativeClient = field(NativeMenuScreenTest.class, "minecraft").get(null);
        for (Object each : List.of(hubClient, nativeClient)) {
            field(Minecraft.class, "timer").set(each, new DeltaTracker.Timer(20, 0, millis -> millis));
        }
    }

    @AfterAll
    static void stopClient() throws Exception {
        HubPage.stopClient();
    }

    @BeforeEach
    void take() throws Exception {
        client.resetClient();
        clock = Motion.clock;
        enabled = Motion.enabled;
        Motion.clock = () -> now;
        Motion.enabled = () -> false;
        Motion.reset();
        now = 10_000;
    }

    @AfterEach
    void putBack() {
        Motion.reset();
        Motion.clock = clock;
        Motion.enabled = enabled;
        Util.timeSource = System::nanoTime;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Kai's Shop", "Shops", "Trade", "Progress", "Home"})
    void nothingOfAnOpeningMenuIsMoreVisibleThanItsPanel(String page) throws Exception {
        List<String> faults = new ArrayList<>();
        for (Frame frame : opening(screen(page))) {
            for (Mark mark : frame.marks()) {
                if (frame.panel() < THRESHOLD || mark.alpha() < THRESHOLD) {
                    faults.add(frame.age() + " ms: " + mark.label() + " drawn, panel " + frame.panel() + ", own " + mark.alpha());
                } else if (mark.text() && mark.alpha() > frame.panel() + TOLERANCE) {
                    faults.add(frame.age() + " ms: " + mark.label() + " at " + mark.alpha() + " over panel " + frame.panel());
                }
            }
        }
        assertNone(faults);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Kai's Shop", "Shops", "Trade", "Progress", "Home"})
    void nothingOfAnOpeningMenuEverBecomesLessVisible(String page) throws Exception {
        assertOnlyAppears(opening(screen(page)));
    }

    @ParameterizedTest(name = "to {0}")
    @ValueSource(strings = {"OVERVIEW"})
    void nothingOfANewTabEverBecomesLessVisible(String tab) throws Exception {
        HubPage page = (HubPage) screen("Progress");
        Motion.enabled = () -> true;
        sample(page);
        now += 1_000;
        sample(page);
        page.select(Tab.valueOf(tab));
        assertOnlyAppears(frames(page));
    }

    private static void assertOnlyAppears(List<Frame> frames) {
        Frame last = frames.getLast();
        List<Mark> probes = last.marks().stream().filter(mark -> last.seen(mark) > 0.9F).toList();
        assertFalse(probes.isEmpty(), "Nothing to follow");
        List<String> faults = new ArrayList<>();
        for (Mark probe : probes) {
            float best = 0;
            for (Frame frame : frames) {
                float seen = frame.seenNear(probe);
                if (seen < best - TOLERANCE) {
                    faults.add(probe.label() + " falls from " + best + " to " + seen + " at " + frame.age() + " ms");
                    break;
                }
                best = Math.max(best, seen);
            }
        }
        assertNone(faults);
    }

    private static void assertNone(List<String> faults) {
        assertTrue(faults.isEmpty(), () -> faults.size() + " faults, first:\n" + String.join("\n", faults.subList(0, Math.min(8, faults.size()))));
    }

    private List<Frame> opening(Screen screen) {
        Motion.reset();
        Motion.enabled = () -> true;
        return frames(screen);
    }

    private List<Frame> frames(Screen screen) {
        List<Frame> frames = new ArrayList<>();
        long start = now;
        for (int age = 0; age <= LAST; age += STEP) {
            now = start + age;
            frames.add(sample(screen).at(age));
        }
        return frames;
    }

    private Canvas sample(Screen screen) {
        Canvas canvas = new Canvas();
        screen.render(canvas, -1000, -1000, 0);
        return canvas;
    }

    private Screen screen(String page) throws Exception {
        Util.timeSource = () -> now * 1_000_000;
        boolean inHub = page.equals("Progress") || page.equals("Home");
        field(Minecraft.class, "instance").set(null, inHub ? hubClient : nativeClient);
        if (inHub) {
            HubPage hub = HubPage.window(page.equals("Home") ? Tab.OVERVIEW : Tab.PROGRESS, WIDTH, HEIGHT);
            return hub.show("""
                    {"leveling":{"level":3,"challenges":[{"id":"craft","title":"Craft 8 chests","icon":"minecraft:chest","progress":2,"target":8,"xp":50}]}}""");
        }
        switch (page) {
            case "Kai's Shop" -> {
                call("openShop", new Class<?>[] {String.class, int.class, int.class}, page, WIDTH, HEIGHT);
                put(2, "Obsidian", "Price: $9.00 each", "Stock: 7", "Click to view");
                put(3, "Lamp", "Price: $11.00 each", "Stock: 3", "Click to view");
            }
            case "Shops" -> {
                call("open", new Class<?>[] {String.class, int.class, Map.class}, page, 6, Map.of());
                put(0, "Kai's Shop", "Owner: Kai", "Listings: 4", "Left click to open", "Right click to favorite");
                put(1, "Alex's Shop", "Owner: Alex", "Listings: 2", "Left click to open", "Right click to favorite");
                put(49, "Back");
            }
            default -> {
                call("openTrade", new Class<?>[] {String.class, int.class, int.class}, page, WIDTH, HEIGHT);
                knowPlayers();
            }
        }
        LocalPlayer player = (LocalPlayer) Minecraft.getInstance().player;
        field(Player.class, "cooldowns").set(player, new ItemCooldowns());
        ((ChestMenu) field(NativeMenuScreenTest.class, "menu").get(client)).incrementStateId();
        NativeMenuScreen screen = (NativeMenuScreen) field(NativeMenuScreenTest.class, "screen").get(client);
        screen.containerTick();
        // Past the time in which the second half of a double-click is dropped.
        now += 1_000;
        return screen;
    }

    // Trade draws real heads only for players in the tab list.
    private static void knowPlayers() throws Exception {
        Unsafe unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        Players players = (Players) unsafe.allocateInstance(Players.class);
        PlayerInfo info = (PlayerInfo) unsafe.allocateInstance(PlayerInfo.class);
        PlayerSkin skin = new PlayerSkin(ResourceLocation.withDefaultNamespace("skin"), null, null, null, PlayerSkin.Model.WIDE, true);
        field(PlayerInfo.class, "profile").set(info, new GameProfile(new UUID(1, 2), "Alex"));
        field(PlayerInfo.class, "skinLookup").set(info, (Supplier<PlayerSkin>) () -> skin);
        players.info = info;
        field(Player.class, "gameProfile").set(Minecraft.getInstance().player, new GameProfile(new UUID(3, 4), "Sam"));
        field(ClientPacketListener.class, "commands").set(players, new CommandDispatcher<>());
        field(LocalPlayer.class, "connection").set(Minecraft.getInstance().player, players);
    }

    private void put(int slot, String name, String... lore) throws Exception {
        call("put", new Class<?>[] {int.class, String.class, String[].class}, slot, name, lore);
    }

    private void call(String name, Class<?>[] types, Object... arguments) throws Exception {
        Method method = NativeMenuScreenTest.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        method.invoke(client, arguments);
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class Players extends ClientPacketListener {
        private PlayerInfo info;

        private Players() {
            super(null, null, null);
        }

        @Override
        public PlayerInfo getPlayerInfo(String name) {
            return info;
        }

        @Override
        public PlayerInfo getPlayerInfo(UUID id) {
            return info;
        }

        @Override
        public boolean hasChannel(ResourceLocation payload) {
            return false;
        }

        @Override
        public java.util.Collection<PlayerInfo> getOnlinePlayers() {
            return List.of(info);
        }
    }

    private static final class Canvas extends GuiGraphics {
        private final List<Mark> marks = new ArrayList<>();
        private final List<Cover> covers = new ArrayList<>();
        private final Deque<Rect> clips = new ArrayDeque<>();
        private float tint = 1;
        private float panel;
        private int largest;
        private int order;

        private Canvas() {
            super(Minecraft.getInstance(), new Nowhere());
        }

        private Frame at(int age) {
            return new Frame(age, panel, marks, covers);
        }

        @Override
        public void setColor(float red, float green, float blue, float alpha) {
            tint = alpha;
        }

        @Override
        public void fill(RenderType type, int left, int top, int right, int bottom, int z, int color) {
            cover(type, left, top, right, bottom, z, color, color);
        }

        @Override
        public void fillGradient(RenderType type, int left, int top, int right, int bottom, int from, int to, int z) {
            cover(type, left, top, right, bottom, z, from, to);
        }

        private void cover(RenderType type, int left, int top, int right, int bottom, int z, int first, int last) {
            if (clippedAway()) {
                return;
            }
            Vector3f from = placed(left, top, z);
            Vector3f to = placed(right, bottom, z);
            Rect area = new Rect(Math.round(from.x), Math.round(from.y), Math.round(to.x - from.x), Math.round(to.y - from.y));
            if (!clips.isEmpty()) {
                area = intersection(area, clips.peek());
            }
            boolean overlay = type == RenderType.guiOverlay();
            float alpha = (first >>> 24) / 255F * tint;
            int size = area.width() * area.height();
            // The dim behind the window covers the whole screen and is not the panel.
            if (!overlay && size > largest && (area.width() < WIDTH || area.height() < HEIGHT)) {
                largest = size;
                panel = alpha;
            }
            covers.add(new Cover(area, from.z, alpha, (last >>> 24) / 255F * tint, overlay, order++));
        }

        private boolean clippedAway() {
            Rect clip = clips.peek();
            return clip != null && (clip.width() <= 0 || clip.height() <= 0);
        }

        private static Rect intersection(Rect first, Rect second) {
            int x = Math.max(first.x(), second.x());
            int y = Math.max(first.y(), second.y());
            return new Rect(x, y, Math.max(0, Math.min(first.right(), second.right()) - x),
                    Math.max(0, Math.min(first.bottom(), second.bottom()) - y));
        }

        @Override
        public int drawString(Font font, String text, float x, float y, int color, boolean shadow) {
            if (text == null) {
                return 0;
            }
            write(text, font.width(text), x, y, color);
            return (int) x + font.width(text);
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
            StringBuilder value = new StringBuilder();
            text.accept((index, style, character) -> {
                value.appendCodePoint(character);
                return true;
            });
            write(value.toString(), font.width(text), x, y, color);
            return (int) x + font.width(text);
        }

        private void write(String value, int width, float x, float y, int color) {
            if (!value.isBlank()) {
                float own = (color & 0xFC000000) == 0 ? 1 : (color >>> 24) / 255F;
                mark("text " + value, true, x + width / 2F, y + 4, 0, own * tint);
            }
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
            item(stack, x, y);
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y, int seed) {
            item(stack, x, y);
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y, int seed, int offset) {
            item(stack, x, y);
        }

        @Override
        public void renderItem(LivingEntity entity, ItemStack stack, int x, int y, int seed) {
            item(stack, x, y);
        }

        @Override
        public void renderFakeItem(ItemStack stack, int x, int y) {
            item(stack, x, y);
        }

        @Override
        public void renderFakeItem(ItemStack stack, int x, int y, int seed) {
            item(stack, x, y);
        }

        private void item(ItemStack stack, int x, int y) {
            if (!stack.isEmpty()) {
                mark("item " + BuiltInRegistries.ITEM.getKey(stack.getItem()), false, x + 8, y + 8, 150, tint);
            }
        }

        @Override
        public void blit(ResourceLocation texture, int x, int y, int width, int height, float u, float v, int uWidth, int vHeight,
                int textureWidth, int textureHeight) {
            mark("picture " + texture + " " + u + " " + v, false, x + width / 2F, y + height / 2F, 0, tint);
        }

        @Override
        public void blit(ResourceLocation texture, int x, int y, int z, float u, float v, int width, int height, int textureWidth,
                int textureHeight) {
            mark("picture " + texture + " " + u + " " + v, false, x + width / 2F, y + height / 2F, z, tint);
        }

        private void mark(String label, boolean text, float x, float y, float z, float alpha) {
            if (clippedAway()) {
                return;
            }
            Vector3f at = placed(x, y, z);
            marks.add(new Mark(label, text, at.x, at.y, at.z, alpha, order++));
        }

        private Vector3f placed(float x, float y, float z) {
            return pose().last().pose().transformPosition(x, y, z, new Vector3f());
        }

        @Override
        public void flush() {
        }

        @Override
        public void enableScissor(int left, int top, int right, int bottom) {
            Rect clip = new Rect(left, top, Math.max(0, right - left), Math.max(0, bottom - top));
            clips.push(clips.isEmpty() ? clip : intersection(clip, clips.peek()));
        }

        @Override
        public void disableScissor() {
            clips.pop();
        }
    }

    private static final class Nowhere extends MultiBufferSource.BufferSource {
        private Nowhere() {
            super(null, new LinkedHashMap<>());
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return new VertexConsumer() {
                @Override
                public VertexConsumer addVertex(float x, float y, float z) {
                    return this;
                }

                @Override
                public VertexConsumer setColor(int red, int green, int blue, int alpha) {
                    return this;
                }

                @Override
                public VertexConsumer setUv(float u, float v) {
                    return this;
                }

                @Override
                public VertexConsumer setUv1(int u, int v) {
                    return this;
                }

                @Override
                public VertexConsumer setUv2(int u, int v) {
                    return this;
                }

                @Override
                public VertexConsumer setNormal(float x, float y, float z) {
                    return this;
                }
            };
        }
    }
}
