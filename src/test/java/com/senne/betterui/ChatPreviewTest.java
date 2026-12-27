package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.TimeSource;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatPreviewTest {
    private static final String FOLDER = "https://cdn.discordapp.com/attachments/1234567890123456789/9876543210987654321/";
    private static final String QUERY = "?ex=6a3f1b2c&is=6a3dc9ac&hm=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef&";
    private static final String PICTURE = FOLDER + "cat.png" + QUERY;
    private static final String VIDEO = FOLDER + "cat.mp4" + QUERY;
    private static final StringSplitter SPLITTER = new StringSplitter((codePoint, style) -> 6);
    private static final int SCREEN_WIDTH = 480;
    private static final int SCREEN_HEIGHT = 270;
    private static final int MOUSE_X = 240;
    private static final int MOUSE_Y = 200;
    private static final int FRAME = 4;
    private static final double SPACING = 0.5;

    private Unsafe allocator;
    private Object originalRenderThread;
    private Object originalPending;
    private Object originalConfig;
    private Object originalMinecraft;
    private TimeSource.NanoTimeSource originalClock;
    private long millis = 1_000_000;
    private Minecraft minecraft;
    private Chat chat;

    @BeforeEach
    void prepareClient() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        allocator = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        originalRenderThread = field(RenderSystem.class, "renderThread").get(null);
        originalPending = field(ChatMedia.class, "pending").get(null);
        originalConfig = field(ChatConfig.class, "values").get(null);
        originalMinecraft = field(Minecraft.class, "instance").get(null);
        originalClock = Util.timeSource;
        field(RenderSystem.class, "renderThread").set(null, Thread.currentThread());
        // A full queue keeps the tests from downloading anything.
        field(ChatMedia.class, "pending").set(null, Integer.MAX_VALUE);
        useInlineImages(true);
        Util.timeSource = () -> millis * 1_000_000;

        Object spacing = allocator.allocateInstance(OptionInstance.class);
        field(OptionInstance.class, "value").set(spacing, SPACING);
        Object options = allocator.allocateInstance(Options.class);
        field(Options.class, "chatLineSpacing").set(options, spacing);
        chat = (Chat) allocator.allocateInstance(Chat.class);
        Object gui = allocator.allocateInstance(Gui.class);
        field(Gui.class, "chat").set(gui, chat);
        minecraft = (Minecraft) allocator.allocateInstance(Minecraft.class);
        field(Minecraft.class, "options").set(minecraft, options);
        field(Minecraft.class, "gui").set(minecraft, gui);
        field(Minecraft.class, "instance").set(null, minecraft);
    }

    @AfterEach
    void restoreClient() throws Exception {
        ChatPreview.onScreenClosing(new ScreenEvent.Closing(new ChatScreen("")));
        images().clear();
        InlineImages.onLoggingOut(null);
        Util.timeSource = originalClock;
        field(Minecraft.class, "instance").set(null, originalMinecraft);
        field(ChatConfig.class, "values").set(null, originalConfig);
        field(ChatMedia.class, "pending").set(null, originalPending);
        field(RenderSystem.class, "renderThread").set(null, originalRenderThread);
    }

    @ParameterizedTest
    @CsvSource({
            // image width, image height, card width, card height
            "512, 288, 188, 109",
            "512, 512, 128, 128",
            "288, 512, 76, 128",
            "100, 50, 108, 58",
            "16, 16, 24, 24",
            "512, 1, 188, 9"
    })
    void aCardShowsAnImageAtMost180By120(int imageWidth, int imageHeight, int width, int height) {
        ChatPreview.Card card = ChatPreview.Card.place(SCREEN_WIDTH, SCREEN_HEIGHT, MOUSE_X, MOUSE_Y, imageWidth, imageHeight);
        assertEquals(width, card.width());
        assertEquals(height, card.height());
        assertTrue(card.y() + card.height() < MOUSE_Y);
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "479, 0", "0, 269", "479, 269", "240, 10"})
    void aCardStaysOnTheScreen(int mouseX, int mouseY) {
        ChatPreview.Card card = ChatPreview.Card.place(SCREEN_WIDTH, SCREEN_HEIGHT, mouseX, mouseY, 512, 288);
        assertTrue(card.x() >= 0 && card.x() + card.width() <= SCREEN_WIDTH, card.toString());
        assertTrue(card.y() >= 0 && card.y() + card.height() <= SCREEN_HEIGHT, card.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {PICTURE, VIDEO})
    void hoveringUsesTheOriginalLink(String url) {
        assertEquals(url, ChatPreview.previewUrl(link(url)));
        assertNull(ChatPreview.previewUrl(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, url))));
        assertNull(ChatPreview.previewUrl(null));
    }

    @Test
    void aHoveredPictureGetsACardWithoutAMark() throws Exception {
        List<Fill> drawn = hover(PICTURE);
        ChatPreview.Card card = card();
        assertFalse(drawn.isEmpty());
        assertEquals(new Fill(card.x(), card.y(), card.x() + card.width(), card.y() + card.height(), 255), drawn.getFirst());
        assertTrue(drawn.stream().noneMatch(fill -> insidePicture(fill, card)), drawn.toString());
    }

    @Test
    void aHoveredVideoGetsASmallMarkOnItsPicture() throws Exception {
        ChatPreview.Card card = card();
        List<Fill> drawn = hover(VIDEO);
        List<Fill> mark = drawn.stream().filter(fill -> insidePicture(fill, card)).toList();
        assertFalse(mark.isEmpty());
        assertSmall(mark, card.width() - 2 * FRAME, card.height() - 2 * FRAME);
        assertEquals(hover(PICTURE), drawn.stream().filter(fill -> !mark.contains(fill)).toList());
    }

    @Test
    void theMarkOfAHoveredVideoFadesInWithItsCard() throws Exception {
        show(VIDEO, 512, 288);
        chat.hovered = link(VIDEO);
        assertTrue(render().stream().allMatch(fill -> fill.alpha == 0));
        millis += 30;
        List<Fill> fading = render();
        int alpha = fading.getFirst().alpha;
        assertTrue(alpha > 0 && alpha < 255, "alpha " + alpha);
        assertTrue(fading.stream().allMatch(fill -> fill.alpha <= alpha), fading.toString());
    }

    @Test
    void aFailedImageHasNoCard() throws Exception {
        Object entry = entry(PICTURE);
        field(entry.getClass(), "failures").set(entry, 1);
        field(entry.getClass(), "retryAt").set(entry, Long.MAX_VALUE);
        chat.hovered = link(PICTURE);
        assertEquals(List.of(), render());
    }

    @Test
    void nothingIsHoveredWhileInlineImagesAreOff() throws Exception {
        useInlineImages(false);
        assertEquals(List.of(), hover(VIDEO));
    }

    @ParameterizedTest
    @CsvSource({"100, 50", "512, 288", "288, 512"})
    void anInlineVideoGetsASmallMarkOnItsPicture(int width, int height) throws Exception {
        assertEquals(List.of(), inline(PICTURE, width, height, 255));
        List<Fill> mark = inline(VIDEO, width, height, 255);
        assertFalse(mark.isEmpty());
        InlineImageLine first = lines(VIDEO).getFirst();
        assertSmall(mark, first.width(SPLITTER), lines(VIDEO).getLast().to());
    }

    @Test
    void theMarkOfAnInlineVideoFadesWithItsLine() throws Exception {
        assertTrue(inline(VIDEO, 512, 288, 64).stream().allMatch(fill -> fill.alpha <= 64));
    }

    @Test
    void aPlaceholderIsLaidOutAgainOnlyWhenItsImageArrivesOrFails() throws Exception {
        for (boolean fails : List.of(false, true)) {
            images().clear();
            InlineImages.onLoggingOut(null);
            List<InlineImageLine> placeholder = lines(VIDEO);
            assertPlaceholder(placeholder);
            assertEquals(false, field(InlineImages.class, "stale").get(null));
            if (fails) {
                Object entry = entry(VIDEO);
                field(entry.getClass(), "failures").set(entry, 1);
                field(entry.getClass(), "retryAt").set(entry, Long.MAX_VALUE);
            } else {
                show(VIDEO, 512, 288);
            }
            assertPlaceholder(placeholder);
            assertEquals(true, field(InlineImages.class, "stale").get(null));
            assertEquals(fails ? 0 : placeholder.size(), lines(VIDEO).size());
        }
    }

    /** One fill for every line, so a video that is not there yet has no mark. */
    private void assertPlaceholder(List<InlineImageLine> lines) {
        assertFalse(lines.isEmpty());
        for (InlineImageLine line : lines) {
            Recorder recorder = new Recorder(minecraft);
            assertEquals(100 + line.width(SPLITTER), line.draw(recorder, null, 100, 100, 255, null));
            assertEquals(1, recorder.fills.size());
            assertEquals(line.to() - line.from(), recorder.fills.getFirst().bottom - recorder.fills.getFirst().top);
        }
    }

    /** What is drawn for a loaded image in the chat, checked to stay on the rows of the line that draws it. */
    private List<Fill> inline(String url, int width, int height, int alpha) throws Exception {
        InlineImages.learn(url, new InlineImages.Size(width, height));
        show(url, width, height);
        int lineHeight = InlineImageLine.lineHeight(SPACING);
        List<Fill> drawn = new ArrayList<>();
        List<InlineImageLine> lines = lines(url);
        assertFalse(lines.isEmpty());
        for (int row = 0; row < lines.size(); row++) {
            InlineImageLine line = lines.get(row);
            int y = 100 + row * lineHeight;
            Recorder recorder = new Recorder(minecraft);
            line.draw(recorder, null, 100, y, alpha, null);
            int top = InlineImageLine.top(y, SPACING);
            for (Fill fill : recorder.fills) {
                assertTrue(fill.top >= top && fill.bottom <= top + lineHeight, "row " + row + " " + fill);
                assertTrue(fill.left >= 100 && fill.right <= 100 + line.width(SPLITTER), "row " + row + " " + fill);
            }
            drawn.addAll(recorder.fills);
        }
        return drawn;
    }

    private static List<InlineImageLine> lines(String url) {
        Component message = Component.literal("<Steve> " + url);
        List<FormattedCharSequence> lines = ChatLayout.wrap(message, 320, InlineImageLine.lineHeight(SPACING), SPLITTER, true, text -> {
            List<FormattedCharSequence> vanilla = new ArrayList<>();
            SPLITTER.splitLines(text, 320, Style.EMPTY, (line, continued) -> vanilla.add(Language.getInstance().getVisualOrder(line)));
            return vanilla;
        });
        return lines.stream().filter(InlineImageLine.class::isInstance).map(InlineImageLine.class::cast).toList();
    }

    private List<Fill> hover(String url) throws Exception {
        show(url, 512, 288);
        chat.hovered = link(url);
        render();
        millis += 10_000;
        return render();
    }

    private List<Fill> render() {
        Recorder recorder = new Recorder(minecraft);
        ChatPreview.onScreenRender(new ScreenEvent.Render.Post(new ChatScreen(""), recorder, MOUSE_X, MOUSE_Y, 0));
        return recorder.fills;
    }

    private static ChatPreview.Card card() {
        return ChatPreview.Card.place(SCREEN_WIDTH, SCREEN_HEIGHT, MOUSE_X, MOUSE_Y, 512, 288);
    }

    private static boolean insidePicture(Fill fill, ChatPreview.Card card) {
        return fill.left >= card.x() + FRAME && fill.right <= card.x() + card.width() - FRAME
                && fill.top >= card.y() + FRAME && fill.bottom <= card.y() + card.height() - FRAME;
    }

    private static void assertSmall(List<Fill> mark, int width, int height) {
        int markWidth = mark.stream().mapToInt(Fill::right).max().orElseThrow() - mark.stream().mapToInt(Fill::left).min().orElseThrow();
        int markHeight = mark.stream().mapToInt(Fill::bottom).max().orElseThrow() - mark.stream().mapToInt(Fill::top).min().orElseThrow();
        assertTrue(markWidth > 0 && markWidth <= width / 2, "width " + markWidth + " of " + width);
        assertTrue(markHeight > 0 && markHeight <= height / 2, "height " + markHeight + " of " + height);
        assertTrue(mark.stream().anyMatch(fill -> fill.alpha > 0));
    }

    private static Style link(String url) {
        return Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
    }

    private static void useInlineImages(boolean inlineImages) throws Exception {
        field(ChatConfig.class, "values").set(null,
                new ChatConfig.Values(true, true, "", UiStyle.MINECRAFT_PLUS, true, inlineImages, true, true));
    }

    // A closed frame is laid out like any other but skips the GPU when drawn.
    private void show(String url, int width, int height) throws Exception {
        NativeImage pixels = (NativeImage) allocator.allocateInstance(NativeImage.class);
        field(NativeImage.class, "width").set(pixels, width);
        field(NativeImage.class, "height").set(pixels, height);
        Constructor<?> decoded = Class.forName("com.senne.betterui.ChatMedia$Decoded").getDeclaredConstructors()[0];
        decoded.setAccessible(true);
        Object frame = allocator.allocateInstance(ChatMedia.Frame.class);
        field(ChatMedia.Frame.class, "decoded").set(frame, decoded.newInstance(List.of(pixels), null));
        field(ChatMedia.Frame.class, "closed").set(frame, true);
        Object entry = entry(url);
        field(entry.getClass(), "frame").set(entry, frame);
    }

    private static Object entry(String url) throws Exception {
        Constructor<?> constructor = Class.forName("com.senne.betterui.ChatMedia$Entry").getDeclaredConstructor(String.class);
        constructor.setAccessible(true);
        Object entry = constructor.newInstance(url);
        images().put(url, entry);
        return entry;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> images() throws Exception {
        return (Map<String, Object>) field(ChatMedia.class, "ENTRIES").get(null);
    }

    private static Field field(Class<?> owner, String fieldName) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(fieldName);
        field.setAccessible(true);
        return field;
    }

    private record Fill(int left, int top, int right, int bottom, int alpha) {
    }

    // Made without its constructor, which needs a running client.
    private static final class Chat extends ChatComponent {
        private Style hovered;

        private Chat() {
            super(null);
        }

        @Override
        public Style getClickedComponentStyleAt(double x, double y) {
            return hovered;
        }
    }

    /** Records every fill where it ends up on the screen. */
    private static final class Recorder extends GuiGraphics {
        private final List<Fill> fills = new ArrayList<>();
        private float shade = 1;

        private Recorder(Minecraft minecraft) {
            super(minecraft, null);
        }

        @Override
        public int guiWidth() {
            return SCREEN_WIDTH;
        }

        @Override
        public int guiHeight() {
            return SCREEN_HEIGHT;
        }

        @Override
        public void setColor(float red, float green, float blue, float alpha) {
            shade = alpha;
        }

        @Override
        public void fill(RenderType type, int left, int top, int right, int bottom, int z, int color) {
            Vector3f from = pose().last().pose().transformPosition(left, top, z, new Vector3f());
            Vector3f to = pose().last().pose().transformPosition(right, bottom, z, new Vector3f());
            fills.add(new Fill((int) Math.floor(from.x), (int) Math.floor(from.y), (int) Math.ceil(to.x), (int) Math.ceil(to.y),
                    Math.round((color >>> 24) * shade)));
        }
    }
}
