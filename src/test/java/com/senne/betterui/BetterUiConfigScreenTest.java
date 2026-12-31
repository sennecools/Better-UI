package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.CommandDispatcher;
import com.senne.betterui.HubLayout.Rect;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BetterUiConfigScreenTest {
    private static final ChatConfig.Values MIXED = new ChatConfig.Values(
            true, false, "https://example.com/emotes", UiStyle.MODERN, false, true, false, true);

    private static Minecraft minecraft;
    private static Language originalLanguage;
    private static ChatConfig.Values originalConfig;

    @TempDir
    Path directory;
    private final List<ChatConfig.Values> saved = new ArrayList<>();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
        minecraft = Minecraft.getInstance();
        originalLanguage = Language.getInstance();
        originalConfig = ChatConfig.current();
        Language.inject(new English(originalLanguage));
    }

    @AfterAll
    static void stopClient() throws Exception {
        Language.inject(originalLanguage);
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void enterWorld() throws Exception {
        // A page without a world draws the panorama, which needs a real window.
        minecraft.level = allocate(ClientLevel.class);
        minecraft.setLastInputType(InputType.MOUSE);
        use(ChatConfig.DEFAULTS);
    }

    @AfterEach
    void leaveWorld() {
        ChatConfig.set(directory.resolve("restore.json"), originalConfig);
        minecraft.player = null;
        minecraft.level = null;
        minecraft.screen = null;
    }

    @Test
    void openingTheScreenDoesNotSave() {
        BetterUiConfigScreen.State state = state(MIXED);
        assertEquals(MIXED, state.values());
        assertEquals(List.of(), saved);
    }

    @Test
    void everyStyleTransitionSavesOnceAndKeepsTheOtherPreferences() {
        for (UiStyle from : UiStyle.values()) {
            for (UiStyle to : UiStyle.values()) {
                if (from == to) {
                    continue;
                }
                saved.clear();
                BetterUiConfigScreen.State state = state(withStyle(from));
                state.select(to);
                assertEquals(withStyle(to), state.values(), from + " to " + to);
                assertEquals(List.of(withStyle(to)), saved, from + " to " + to);
            }
        }
    }

    @Test
    void returningFromVanillaRestoresTheIndividualPreferences() {
        BetterUiConfigScreen.State state = state(MIXED);
        state.select(UiStyle.VANILLA);
        state.select(UiStyle.MINECRAFT_PLUS);
        state.select(UiStyle.MODERN);
        assertEquals(MIXED, state.values());
        assertEquals(List.of(withStyle(UiStyle.VANILLA), withStyle(UiStyle.MINECRAFT_PLUS), MIXED), saved);
    }

    @Test
    void eachToggleFlipsOnlyItsOwnPreferenceAndSavesEveryChange() {
        for (ChatConfig.Feature feature : ChatConfig.Feature.values()) {
            saved.clear();
            BetterUiConfigScreen.State state = state(MIXED);
            ChatConfig.Values flipped = flipped(feature);
            state.toggle(feature);
            assertEquals(flipped, state.values(), feature.name());
            assertEquals(List.of(flipped), saved, feature.name());
            state.toggle(feature);
            assertEquals(MIXED, state.values(), feature.name());
            assertEquals(List.of(flipped, MIXED), saved, feature.name());
        }
    }

    @Test
    void stylesAndTogglesAccumulate() {
        BetterUiConfigScreen.State state = state(MIXED);
        state.toggle(ChatConfig.Feature.CHAT_HEADS);
        state.select(UiStyle.MINECRAFT_PLUS);
        state.toggle(ChatConfig.Feature.REPLY_BANNERS);
        ChatConfig.Values expected = new ChatConfig.Values(
                false, false, MIXED.emotesUrl(), UiStyle.MINECRAFT_PLUS, false, true, false, false);
        assertEquals(expected, state.values());
        assertEquals(3, saved.size());
        assertEquals(expected, saved.getLast());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "460, 240", "480, 270", "667, 393", "960, 540"})
    void everyPartFitsWithoutCoveringAnother(int width, int height) {
        BetterUiConfigScreen.Layout layout = BetterUiConfigScreen.Layout.of(width, height);
        List<Rect> parts = new ArrayList<>(List.of(layout.note(), layout.example(), layout.notices(), layout.done()));
        for (UiStyle style : UiStyle.values()) {
            parts.add(layout.style(style));
        }
        for (ChatConfig.Feature feature : ChatConfig.Feature.values()) {
            parts.add(layout.feature(feature));
            assertTrue(layout.feature(feature).height() >= BetterUiConfigScreen.Layout.MIN_ROW);
        }
        for (Rect part : parts) {
            assertEquals(part, part.intersect(layout.shell().content()), "outside the page");
            for (Rect other : parts) {
                Rect overlap = part.intersect(other);
                assertTrue(part == other || overlap.width() == 0 || overlap.height() == 0, part + " covers " + other);
            }
        }
        assertEquals(PageFrame.of(layout.shell().content()).back(), layout.done());
        assertEquals(width > 320, layout.example().height() >= 80);
    }

    @ParameterizedTest(name = "{0}x{1} {2}")
    @CsvSource({"480, 270, MINECRAFT_PLUS", "667, 393, MINECRAFT_PLUS", "960, 540, MINECRAFT_PLUS", "480, 270, VANILLA", "960, 540, VANILLA"})
    void everyNameIsDrawnWhole(int width, int height, UiStyle style) {
        use(ChatConfig.DEFAULTS.withStyle(style));
        BetterUiConfigScreen screen = open(width, height);
        Canvas canvas = draw(screen);

        List<String> names = new ArrayList<>(List.of("Modern", "Minecraft+", "Vanilla", "Notifications", "Example", "Done"));
        for (ChatConfig.Feature feature : ChatConfig.Feature.values()) {
            names.add(name(feature));
        }
        for (String name : names) {
            assertTrue(canvas.texts.containsKey(name), name + " is missing in " + canvas.texts.keySet());
        }
        assertFalse(canvas.texts.containsKey("ON") || canvas.texts.containsKey("OFF"), "Only the narrator says it");
        ModalShell shell = ModalShell.of(width, height);
        Rect page = new Rect(shell.x(), shell.y(), shell.width(), shell.height());
        canvas.texts.forEach((text, area) -> {
            assertFalse(text.endsWith("..."), text);
            assertEquals(area, area.intersect(page), text);
        });
    }

    @Test
    void aClickOnARowSavesOnlyThatChoice() {
        for (ChatConfig.Feature feature : ChatConfig.Feature.values()) {
            use(ChatConfig.DEFAULTS);
            BetterUiConfigScreen screen = open(960, 540);
            click(screen, BetterUiConfigScreen.Layout.of(960, 540).feature(feature));
            assertEquals(List.of(ChatConfig.DEFAULTS.toggled(feature)), saved, feature.name());
        }
    }

    @Test
    void theVanillaStyleOnlyLeavesTheUpdateCheck() {
        BetterUiConfigScreen screen = open(480, 270);
        BetterUiConfigScreen.Layout layout = BetterUiConfigScreen.Layout.of(480, 270);
        click(screen, layout.style(UiStyle.VANILLA));
        assertEquals(List.of(ChatConfig.DEFAULTS.withStyle(UiStyle.VANILLA)), saved);

        screen.mouseClicked(layout.feature(ChatConfig.Feature.CHAT_HEADS).x() + 20, layout.feature(ChatConfig.Feature.CHAT_HEADS).y() + 5, 0);
        assertEquals(1, saved.size(), "a choice that does nothing now cannot change");
        click(screen, layout.feature(ChatConfig.Feature.UPDATE_CHECK));
        assertEquals(ChatConfig.DEFAULTS.withStyle(UiStyle.VANILLA).toggled(ChatConfig.Feature.UPDATE_CHECK), saved.getLast());
    }

    @ParameterizedTest(name = "{0}x{1}")
    @CsvSource({"320, 240", "480, 270", "960, 540"})
    void menuAnimationsSitsBetweenTheChatAndTheUpdateSwitches(int width, int height) {
        BetterUiConfigScreen.Layout layout = BetterUiConfigScreen.Layout.of(width, height);
        Rect row = layout.feature(ChatConfig.Feature.MENU_ANIMATIONS);
        assertTrue(layout.feature(ChatConfig.Feature.REPLY_BANNERS).bottom() <= row.y());
        assertTrue(row.bottom() <= layout.feature(ChatConfig.Feature.UPDATE_CHECK).y());
    }

    @Test
    void theLowestWindowPutsNotificationsBesideDone() {
        BetterUiConfigScreen.Layout layout = BetterUiConfigScreen.Layout.of(320, 240);
        assertEquals(layout.done().y(), layout.notices().y());
        Canvas canvas = draw(open(320, 240));
        assertTrue(canvas.texts.containsKey("Notifications"), canvas.texts.keySet().toString());
        assertTrue(canvas.texts.containsKey("Menu animations"), canvas.texts.keySet().toString());
    }

    @Test
    void theVanillaStyleHasNoMenuAnimations() {
        assertTrue(ChatConfig.menuAnimations());
        BetterUiConfigScreen screen = open(960, 540);
        BetterUiConfigScreen.Layout layout = BetterUiConfigScreen.Layout.of(960, 540);
        click(screen, layout.style(UiStyle.VANILLA));
        Rect row = layout.feature(ChatConfig.Feature.MENU_ANIMATIONS);
        screen.mouseClicked(row.x() + 20, row.y() + 5, 0);

        assertFalse(ChatConfig.menuAnimations());
        assertEquals(List.of(ChatConfig.DEFAULTS.withStyle(UiStyle.VANILLA)), saved);
        assertTrue(ChatConfig.current().menuAnimations(), "the choice is kept for the other styles");
    }

    @Test
    void withoutTheCheckNothingUpdatesByItself() {
        use(ChatConfig.DEFAULTS.toggled(ChatConfig.Feature.UPDATE_CHECK));
        assertFalse(ChatConfig.autoUpdate());
        BetterUiConfigScreen screen = open(960, 540);
        Rect row = BetterUiConfigScreen.Layout.of(960, 540).feature(ChatConfig.Feature.AUTO_UPDATE);
        screen.mouseClicked(row.x() + 20, row.y() + 5, 0);
        assertEquals(List.of(), saved, "a choice that does nothing now cannot change");
    }

    @Test
    void theExampleFollowsTheChoices() {
        BetterUiConfigScreen screen = open(960, 540);
        Canvas before = draw(screen);
        assertTrue(before.texts.containsKey("Kai: Who sells steak?"));
        assertFalse(before.texts.containsKey(":smile:"));

        BetterUiConfigScreen.Layout layout = BetterUiConfigScreen.Layout.of(960, 540);
        for (ChatConfig.Feature feature : List.of(ChatConfig.Feature.REPLY_BANNERS, ChatConfig.Feature.DISCORD_EMOTES,
                ChatConfig.Feature.INLINE_IMAGES, ChatConfig.Feature.CHAT_HEADS)) {
            click(screen, layout.feature(feature));
        }
        Canvas after = draw(screen);
        assertFalse(after.texts.containsKey("Kai: Who sells steak?"));
        assertTrue(after.texts.containsKey(":smile:"));
        assertTrue(after.texts.containsKey("example.com/base.png"));
        assertTrue(after.faces < before.faces);

        click(screen, layout.style(UiStyle.VANILLA));
        assertTrue(draw(screen).texts.containsKey("<Kai> "));
    }

    @Test
    void theBarIsOnlyThereOnAServer() throws Exception {
        BetterUiConfigScreen screen = open(960, 540);
        Canvas offline = draw(screen);
        assertTrue(offline.texts.containsKey("Better-UI Settings"));
        assertFalse(offline.texts.containsKey("Home"));

        join();
        assertTrue(draw(screen).texts.containsKey("Home"));
        assertTrue(screen.isPauseScreen());
        Rect close = ModalShell.of(960, 540).closeArea(minecraft.font::width);
        assertTrue(screen.mouseClicked(close.x() + 3, close.y() + 5, 0));
        assertNull(minecraft.screen);
        assertFalse(screen.isPauseScreen());
    }

    @Test
    void theKeyboardReachesEveryChoiceAndDoneGoesBack() {
        Screen parent = new PauseScreen(true);
        BetterUiConfigScreen screen = new BetterUiConfigScreen(parent, this::save);
        minecraft.screen = screen;
        screen.init(minecraft, 480, 270);
        minecraft.setLastInputType(InputType.KEYBOARD_TAB);

        Set<GuiEventListener> reached = new HashSet<>();
        for (int i = 0; i < screen.children().size(); i++) {
            screen.keyPressed(InputConstants.KEY_TAB, 0, 0);
            reached.add(screen.getFocused());
        }
        assertEquals(Set.copyOf(screen.children()), reached);
        assertEquals(List.of(), saved);

        click(screen, BetterUiConfigScreen.Layout.of(480, 270).done());
        assertSame(parent, minecraft.screen);
    }

    private BetterUiConfigScreen open(int width, int height) {
        BetterUiConfigScreen screen = new BetterUiConfigScreen(null, this::save);
        minecraft.screen = screen;
        screen.init(minecraft, width, height);
        return screen;
    }

    private void save(ChatConfig.Values values) {
        saved.add(values);
        ChatConfig.set(directory.resolve("betterui-client.json"), values);
    }

    private void use(ChatConfig.Values values) {
        save(values);
        saved.clear();
    }

    private static void click(Screen screen, Rect area) {
        assertTrue(screen.mouseClicked(area.x() + 20, area.y() + 5, 0));
    }

    private static Canvas draw(Screen screen) {
        Canvas canvas = new Canvas();
        screen.render(canvas, 0, 0, 0);
        return canvas;
    }

    private static String name(ChatConfig.Feature feature) {
        return Component.translatable("options.betterui." + feature.name().toLowerCase(Locale.ROOT)).getString();
    }

    private static void join() throws ReflectiveOperationException {
        LocalPlayer player = allocate(LocalPlayer.class);
        set(LocalPlayer.class, player, "connection", allocate(Connection.class));
        minecraft.player = player;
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

    private BetterUiConfigScreen.State state(ChatConfig.Values initial) {
        return new BetterUiConfigScreen.State(saved::add, initial);
    }

    private static ChatConfig.Values withStyle(UiStyle style) {
        return new ChatConfig.Values(true, false, MIXED.emotesUrl(), style, false, true, false, true);
    }

    private static ChatConfig.Values flipped(ChatConfig.Feature feature) {
        return new ChatConfig.Values(
                feature != ChatConfig.Feature.CHAT_HEADS,
                feature == ChatConfig.Feature.RANK_BADGES,
                MIXED.emotesUrl(),
                UiStyle.MODERN,
                feature == ChatConfig.Feature.DISCORD_EMOTES,
                feature != ChatConfig.Feature.INLINE_IMAGES,
                feature == ChatConfig.Feature.CHAT_ANIMATIONS,
                feature != ChatConfig.Feature.REPLY_BANNERS,
                "",
                feature != ChatConfig.Feature.UPDATE_CHECK,
                feature != ChatConfig.Feature.AUTO_UPDATE,
                feature != ChatConfig.Feature.MENU_ANIMATIONS);
    }

    private static final class Connection extends ClientPacketListener {
        private Connection() {
            super(null, null, null);
        }

        @Override
        public boolean hasChannel(ResourceLocation payloadId) {
            return true;
        }

        @Override
        public CommandDispatcher<SharedSuggestionProvider> getCommands() {
            return new CommandDispatcher<>();
        }
    }

    /** The texts of this mod over those of the game. */
    private static final class English extends Language {
        private final Language game;
        private final Map<String, String> own = new HashMap<>();

        private English(Language game) throws IOException {
            this.game = game;
            try (InputStream file = BetterUiConfigScreen.class.getResourceAsStream("/assets/betterui/lang/en_us.json")) {
                Language.loadFromJson(file, own::put);
            }
        }

        @Override
        public String getOrDefault(String key, String fallback) {
            String text = own.get(key);
            return text == null ? game.getOrDefault(key, fallback) : text;
        }

        @Override
        public boolean has(String key) {
            return own.containsKey(key) || game.has(key);
        }

        @Override
        public boolean isDefaultRightToLeft() {
            return false;
        }

        @Override
        public FormattedCharSequence getVisualOrder(FormattedText text) {
            return game.getVisualOrder(text);
        }
    }

    /** Records where every text ends up, and counts the textures of faces. */
    private static final class Canvas extends GuiGraphics {
        private final Map<String, Rect> texts = new LinkedHashMap<>();
        private int faces;

        private Canvas() {
            super(minecraft, new NoBuffers());
        }

        @Override
        public void fill(RenderType type, int left, int top, int right, int bottom, int z, int color) {
        }

        @Override
        public int drawString(Font font, @Nullable String text, float x, float y, int color, boolean shadow) {
            return write(text, font.width(text), x, y);
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
            StringBuilder plain = new StringBuilder();
            text.accept((index, style, codePoint) -> {
                plain.appendCodePoint(codePoint);
                return true;
            });
            return write(plain.toString(), font.width(text), x, y);
        }

        private int write(String text, int width, float x, float y) {
            Vector3f from = pose().last().pose().transformPosition(x, y, 0, new Vector3f());
            Vector3f to = pose().last().pose().transformPosition(x + width, y + 8, 0, new Vector3f());
            if (!text.isEmpty()) {
                texts.put(text, new Rect((int) from.x, (int) from.y, (int) (to.x - from.x), (int) (to.y - from.y)));
            }
            return 0;
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
        }

        @Override
        public void renderItemDecorations(Font font, ItemStack stack, int x, int y, @Nullable String text) {
        }

        @Override
        public void blit(ResourceLocation texture, int x, int y, int width, int height, float u, float v, int uWidth, int vHeight,
                int textureWidth, int textureHeight) {
            faces++;
        }

        @Override
        public void flush() {
        }
    }

    private static final class NoBuffers extends MultiBufferSource.BufferSource {
        private NoBuffers() {
            super(null, new LinkedHashMap<>());
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return new NoVertices();
        }
    }

    private static final class NoVertices implements VertexConsumer {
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
    }
}
