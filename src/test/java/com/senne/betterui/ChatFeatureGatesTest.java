package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.senne.betterui.ChatConfig.Feature;
import com.senne.betterui.ChatConfig.Values;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Every switch has to work on the next layout, without a restart. */
class ChatFeatureGatesTest {
    private static final int CHAR = 6;
    private static final int WIDE = 2000;
    private static final StringSplitter SPLITTER = new StringSplitter((codePoint, style) -> CHAR);
    private static final Font FONT = new Font(location -> null, false) {
        @Override
        public StringSplitter getSplitter() {
            return SPLITTER;
        }
    };
    private static final String EMOTE = "https://cdn.discordapp.com/emojis/80351110224678912.png";
    private static final String IMAGE = "https://cdn.discordapp.com/attachments/1/2/cat.png?ex=1&hm=2";
    // Without heads and badges, so every difference in width comes from the switch under test.
    private static final Values ON = new Values(false, false, "", UiStyle.MINECRAFT_PLUS, true, true, true, true);

    @TempDir
    Path directory;

    private Values originalConfig;
    private Language originalLanguage;
    private Object originalRenderThread;
    private Object originalPending;
    private Object originalEmotes;

    @BeforeEach
    void prepareClient() throws Exception {
        originalConfig = ChatConfig.current();
        originalLanguage = Language.getInstance();
        originalRenderThread = field(RenderSystem.class, "renderThread").get(null);
        originalPending = field(ChatMedia.class, "pending").get(null);
        originalEmotes = field(EmoteCatalog.class, "emotes").get(null);
        Language.inject(ClientLanguage.loadFrom(ResourceManager.Empty.INSTANCE, List.of(), false));
        field(RenderSystem.class, "renderThread").set(null, Thread.currentThread());
        // A full queue keeps the tests from downloading anything.
        field(ChatMedia.class, "pending").set(null, Integer.MAX_VALUE);
        field(EmoteCatalog.class, "emotes").set(null, Map.of("lul", EMOTE));
        show(EMOTE);
    }

    @AfterEach
    void restoreClient() throws Exception {
        images().clear();
        InlineImages.onLoggingOut(null);
        field(EmoteCatalog.class, "emotes").set(null, originalEmotes);
        field(ChatMedia.class, "pending").set(null, originalPending);
        field(RenderSystem.class, "renderThread").set(null, originalRenderThread);
        Language.inject(originalLanguage);
        use(originalConfig);
    }

    @ParameterizedTest
    @ValueSource(strings = {":lul:", "<:lul:80351110224678912>"})
    void discordEmotesFollowTheirSwitch(String emote) {
        Component message = Component.literal("<Steve> hi " + emote + " yo");
        int text = "<Steve> hi  yo".length() * CHAR;
        use(ON);
        assertEquals(List.of(text + ChatLayout.EMOTE_ADVANCE), widths(wrap(message)));
        use(ON.toggled(Feature.DISCORD_EMOTES));
        assertPlain(message);
        use(ON);
        assertEquals(List.of(text + ChatLayout.EMOTE_ADVANCE), widths(wrap(message)));
    }

    @Test
    void reactionsFollowTheDiscordEmotesSwitch() {
        Component message = Component.literal("<Steve> hi\nReactions: :lul: 3");
        int pills = CHAR + ChatReactions.width(SPLITTER, 3);
        use(ON);
        assertEquals(pills, widths(wrap(message)).get(1));
        use(ON.toggled(Feature.DISCORD_EMOTES));
        assertPlain(message);
        use(ON);
        assertEquals(pills, widths(wrap(message)).get(1));
    }

    @Test
    void inlineImagesFollowTheirSwitch() {
        Component message = Component.literal("<Steve> look " + IMAGE);
        InlineImages.learn(IMAGE, new InlineImages.Size(100, 50));
        use(ON);
        assertEquals(InlineImageLine.MAX_LINES, imageLines(wrap(message)));
        use(ON.toggled(Feature.INLINE_IMAGES));
        assertPlain(message);
        use(ON);
        assertEquals(InlineImageLine.MAX_LINES, imageLines(wrap(message)));
    }

    @Test
    void anImageIsNotLoadedWhileInlineImagesAreOff() throws Exception {
        Component message = Component.literal("<Steve> look " + IMAGE);
        show(IMAGE);
        use(ON.toggled(Feature.INLINE_IMAGES));
        draw(wrap(message));
        assertNull(InlineImages.size(IMAGE));
        use(ON);
        draw(wrap(message));
        assertNotNull(InlineImages.size(IMAGE));
    }

    @Test
    void anImageThatIsAlreadyInTheChatStopsDrawingRightAway() {
        InlineImageLine line = InlineImageLine.lines(IMAGE, new InlineImages.Size(100, 50), WIDE, 9).getFirst();
        use(ON.toggled(Feature.INLINE_IMAGES));
        assertEquals(7, line.draw(null, FONT, 7, 0, 255, null));
        use(ON.withStyle(UiStyle.VANILLA));
        assertEquals(7, line.draw(null, FONT, 7, 0, 255, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"↳ ", "┌─ ", "Reply: "})
    void replyBannersFollowTheirSwitch(String marker) {
        Component message = Component.literal(marker + "Bob: hey\n<Steve> yo");
        int banner = ChatLayout.REPLY_ADVANCE + "Bob: hey".length() * CHAR;
        use(ON);
        assertEquals(banner, widths(wrap(message)).getFirst());
        use(ON.toggled(Feature.REPLY_BANNERS));
        assertPlain(message);
        use(ON);
        assertEquals(banner, widths(wrap(message)).getFirst());
    }

    @ParameterizedTest
    @EnumSource(value = Feature.class, names = {"DISCORD_EMOTES", "INLINE_IMAGES", "REPLY_BANNERS"})
    void aSwitchLeavesTheOtherFeaturesOn(Feature off) {
        Component message = Component.literal("↳ Bob: hey\n<Steve> look " + IMAGE + "\nReactions: :lul: 3");
        InlineImages.learn(IMAGE, new InlineImages.Size(100, 50));
        use(ON.toggled(off));
        List<FormattedCharSequence> lines = wrap(message);
        List<Integer> widths = widths(lines);
        int pills = CHAR + ChatReactions.width(SPLITTER, 3);
        int banner = ChatLayout.REPLY_ADVANCE + "Bob: hey".length() * CHAR;
        assertEquals(off != Feature.REPLY_BANNERS, widths.getFirst() == banner);
        assertEquals(off != Feature.DISCORD_EMOTES, widths.get(2) == pills);
        assertEquals(off == Feature.INLINE_IMAGES ? 0 : InlineImageLine.MAX_LINES, imageLines(lines));
    }

    @Test
    void theVanillaStyleReturnsTheLinesOfVanillaUntouched() {
        Component message = Component.literal("↳ Bob: hey\n<Steve> [Owner] hi :lul: " + IMAGE + "\nReactions: :lul: 3");
        InlineImages.learn(IMAGE, new InlineImages.Size(100, 50));
        Values everything = new Values(true, true, "", UiStyle.VANILLA, true, true, true, true);
        List<FormattedCharSequence> vanilla = vanilla(message);
        List<FormattedText> asked = new ArrayList<>();
        use(everything);
        List<FormattedCharSequence> lines = ChatLayout.wrap(message, WIDE, 9, SPLITTER, true, text -> {
            asked.add(text);
            return vanilla;
        });
        assertEquals(1, asked.size());
        assertSame(message, asked.getFirst());
        assertEquals(vanilla.size(), lines.size());
        for (int line = 0; line < lines.size(); line++) {
            assertSame(vanilla.get(line), lines.get(line));
        }
        use(everything.withStyle(UiStyle.MINECRAFT_PLUS));
        assertFalse(widths(vanilla).equals(widths(wrap(message))));
    }

    private void use(Values values) {
        ChatConfig.set(directory.resolve("betterui-client.json"), values);
    }

    private static void assertPlain(Component message) {
        List<FormattedCharSequence> vanilla = vanilla(message);
        List<FormattedCharSequence> lines = wrap(message);
        assertEquals(vanilla.stream().map(ChatFeatureGatesTest::text).toList(), lines.stream().map(ChatFeatureGatesTest::text).toList());
        assertEquals(widths(vanilla), widths(lines));
    }

    private static List<FormattedCharSequence> wrap(Component message) {
        return ChatLayout.wrap(message, WIDE, 9, SPLITTER, true, ChatFeatureGatesTest::vanilla);
    }

    private static List<FormattedCharSequence> vanilla(FormattedText message) {
        List<FormattedCharSequence> lines = new ArrayList<>();
        SPLITTER.splitLines(message, WIDE, Style.EMPTY, (line, continued) -> lines.add(Language.getInstance().getVisualOrder(line)));
        return lines;
    }

    private static List<Integer> widths(List<FormattedCharSequence> lines) {
        return lines.stream().map(line -> line instanceof ChatLine own ? own.width(SPLITTER) : (int) SPLITTER.stringWidth(line)).toList();
    }

    private static int imageLines(List<FormattedCharSequence> lines) {
        return (int) lines.stream().filter(InlineImageLine.class::isInstance).count();
    }

    // Lines with only text never touch the graphics.
    private static void draw(List<FormattedCharSequence> lines) {
        for (FormattedCharSequence line : lines) {
            if (line instanceof ChatLayout layout) {
                layout.draw(null, FONT, 0, 0, 255, (text, x) -> {
                });
            }
        }
    }

    private static String text(FormattedCharSequence line) {
        StringBuilder text = new StringBuilder();
        line.accept((index, style, codePoint) -> {
            text.appendCodePoint(codePoint);
            return true;
        });
        return text.toString();
    }

    private static void show(String url) throws Exception {
        Unsafe allocator = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        Class<?> type = Class.forName("com.senne.betterui.ChatMedia$Entry");
        Constructor<?> constructor = type.getDeclaredConstructor(String.class);
        constructor.setAccessible(true);
        Object entry = constructor.newInstance(url);
        Constructor<?> decoded = Class.forName("com.senne.betterui.ChatMedia$Decoded").getDeclaredConstructors()[0];
        decoded.setAccessible(true);
        Object frame = allocator.allocateInstance(ChatMedia.Frame.class);
        field(ChatMedia.Frame.class, "decoded").set(frame, decoded.newInstance(List.of(allocator.allocateInstance(NativeImage.class)), null));
        field(type, "frame").set(entry, frame);
        images().put(url, entry);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> images() throws Exception {
        return (Map<String, Object>) field(ChatMedia.class, "ENTRIES").get(null);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
