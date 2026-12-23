package com.senne.betterui;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatReactionsTest {
    private static final int FRAME = 2 * ChatReactions.PADDING + ChatReactions.ICON + ChatReactions.GAP;
    private static final int CHAR = 6;
    private static final int WIDE = 1000;
    private static final StringSplitter SPLITTER = new StringSplitter((codePoint, style) -> CHAR);
    private static final Font FONT = new Font(location -> null, false) {
        @Override
        public StringSplitter getSplitter() {
            return SPLITTER;
        }
    };
    private static final String PEPE = "https://cdn.discordapp.com/emojis/123456789012345678.png";
    private static final String PARTY = "https://cdn.discordapp.com/emojis/42.gif";
    private static final String MIXED = "Reactions: 👍 3, <:pepe:123456789012345678> 12, <a:party:42> 4";

    private Language originalLanguage;
    private Object originalConfig;
    private Object originalRenderThread;
    private Object originalPending;
    private Object originalEmotes;

    @BeforeEach
    void prepareClient() throws Exception {
        originalLanguage = Language.getInstance();
        originalConfig = field(ChatConfig.class, "values").get(null);
        originalRenderThread = field(RenderSystem.class, "renderThread").get(null);
        originalPending = field(ChatMedia.class, "pending").get(null);
        originalEmotes = field(EmoteCatalog.class, "emotes").get(null);
        Language.inject(ClientLanguage.loadFrom(ResourceManager.Empty.INSTANCE, List.of(), false));
        field(ChatConfig.class, "values").set(null, new ChatConfig.Values(false, false, "", UiStyle.MINECRAFT_PLUS, true, true, true, true));
        field(RenderSystem.class, "renderThread").set(null, Thread.currentThread());
        // A full queue keeps the tests from downloading anything.
        field(ChatMedia.class, "pending").set(null, Integer.MAX_VALUE);
        field(EmoteCatalog.class, "emotes").set(null, Map.of());
    }

    @AfterEach
    void restoreClient() throws Exception {
        images().clear();
        field(EmoteCatalog.class, "emotes").set(null, originalEmotes);
        field(ChatMedia.class, "pending").set(null, originalPending);
        field(RenderSystem.class, "renderThread").set(null, originalRenderThread);
        field(ChatConfig.class, "values").set(null, originalConfig);
        Language.inject(originalLanguage);
    }

    @Test
    void findsEveryReactionInOrder() {
        String text = "Reactions: :name: 3 :kek: 12";
        assertEquals(List.of(named(11, 17, "name", 19, 3), named(20, 25, "kek", 28, 12)),
                ChatReactions.parse(text));
        assertEquals(List.of(":name: 3", ":kek: 12"), slices(text));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Reactions: :pepe: 3                       | :pepe: 3
            Reactions: :pepe: x3                      | :pepe: x3
            Reactions: :pepe: ×3                      | :pepe: ×3
            └─ Reactions: :pepe: 3                    | :pepe: 3
            └─Reactions: :pepe: 3                     | :pepe: 3
            '  └─ Reactions: :pepe: 3'                | :pepe: 3
            [12:34] Reactions: :pepe: 3               | :pepe: 3
            [12:34:56] Reactions: :pepe: 3            | :pepe: 3
            [1:23 PM] Reactions: :pepe: 3             | :pepe: 3
            [12:34] └─ Reactions: :pepe: 3            | :pepe: 3
            '[12:34]   └─ Reactions: :pepe: ×3'       | :pepe: ×3
            """)
    void acceptsEveryPrefixAndCountStyle(String text, String slice) {
        assertEquals(List.of(slice), slices(text));
        ChatReactions.Reaction reaction = ChatReactions.parse(text).getFirst();
        assertEquals("pepe", reaction.emote());
        assertEquals(3, reaction.count());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Reactions: :a1: 1 :b2: 2 :c3: 3",
        "Reactions: :a1: 1, :b2: 2, :c3: 3",
        "Reactions: :a1: 1,:b2: 2,:c3: 3",
        "Reactions: :a1: 1  :b2: 2,  :c3: 3",
        "Reactions: :a1: x1, :b2: ×2 :c3: 3"
    })
    void keepsSeparatorsOutOfTheReactions(String text) {
        List<ChatReactions.Reaction> reactions = ChatReactions.parse(text);
        assertEquals(List.of("a1", "b2", "c3"), reactions.stream().map(ChatReactions.Reaction::emote).toList());
        assertEquals(List.of(1, 2, 3), reactions.stream().map(ChatReactions.Reaction::count).toList());
        assertEquals(List.of(":a1: 1", ":b2: 2", ":c3: 3"),
                slices(text).stream().map(slice -> slice.replaceAll("[x×]", "")).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "[Discord] SenNerd: hey\n",
        "[Discord] SenNerd: hey\n  └─ ",
        "[12:34] [Discord] SenNerd: hey :kek: 5\n",
        "  ┌─ Reply: 👋 look\n[Discord] 👨‍🦼: 🎉 yes\n",
        "Reactions: :old: 1\n",
        "\n"
    })
    void countsUtf16UnitsBeforeTheFinalLine(String before) {
        String text = before + "Reactions: :pepe: 3 :kek: ×12";
        int start = text.lastIndexOf(":pepe:");
        assertEquals(List.of(named(start, start + 6, "pepe", start + 8, 3),
                named(start + 9, start + 14, "kek", start + 18, 12)), ChatReactions.parse(text));
        assertEquals(List.of(":pepe: 3", ":kek: ×12"), slices(text));
    }

    @Test
    void namesEmotesLikeTheRestOfTheChat() {
        String longest = "a".repeat(32);
        String text = "Reactions: :Pog_2: 1 :" + longest + ": 2 <:pepe:123456789012345678> 3 <a:party:42> 4";
        assertEquals(List.of("Pog_2", longest, "pepe", "party"),
                ChatReactions.parse(text).stream().map(ChatReactions.Reaction::emote).toList());
        assertEquals("<:pepe:123456789012345678> 3", slices(text).get(2));
    }

    @Test
    void mixesUnicodeAndDiscordEmoji() {
        String text = "[Discord] SenNerd: hey 👍 3\nReactions: 👍 3, <:pepe:123456789012345678> 2, <a:party:42> 12, :lul: 1, ❤️ ×4";
        List<ChatReactions.Reaction> reactions = ChatReactions.parse(text);
        assertEquals(List.of("👍", "pepe", "party", "lul", "❤️"), reactions.stream().map(ChatReactions.Reaction::emote).toList());
        assertEquals(List.of(3, 2, 12, 1, 4), reactions.stream().map(ChatReactions.Reaction::count).toList());
        assertEquals(List.of("none", PEPE, PARTY, "none", "none"),
                reactions.stream().map(reaction -> reaction.emoji().image() == null ? "none" : reaction.emoji().image()).toList());
        assertEquals(List.of("👍 3", "<:pepe:123456789012345678> 2", "<a:party:42> 12", ":lul: 1", "❤️ ×4"), slices(text));
        assertTrue(ChatUrls.emote(PEPE) && ChatUrls.emote(PARTY));
    }

    @ParameterizedTest
    @ValueSource(strings = {"👍", "👍🏽", "❤", "❤️", "©️", "👨‍👩‍👧", "👩🏽‍🚀", "🏳️‍🌈", "🇧🇪", "🇦", "1️⃣", "#️⃣",
        "\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F", "\uD83E\uDEE9"})
    void readsOneUnicodeEmojiAsOneReaction(String emoji) {
        List<ChatReactions.Reaction> reactions = ChatReactions.parse("Reactions: " + emoji + " 3, " + emoji + " 12");
        assertEquals(List.of(emoji, emoji), reactions.stream().map(ChatReactions.Reaction::emote).toList());
        assertEquals(List.of(3, 12), reactions.stream().map(ChatReactions.Reaction::count).toList());
    }

    @Test
    void readsTheLargestCount() {
        assertEquals(999_999_999, ChatReactions.parse("Reactions: :pepe: 999999999").getFirst().count());
    }

    @Test
    void readsALongList() {
        String text = "Reactions: " + IntStream.rangeClosed(1, 5000).mapToObj(i -> ":e" + i + ": " + i).collect(Collectors.joining(" "));
        List<ChatReactions.Reaction> reactions = ChatReactions.parse(text);
        assertEquals(5000, reactions.size());
        assertEquals(named(text.length() - 12, text.length() - 5, "e5000", text.length(), 5000), reactions.getLast());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Reactions:",
        "Reactions: ",
        "Reactions: none",
        "Reactions: 3",
        "Reactions: :pepe:",
        "Reactions: :pepe: ",
        "Reactions: :pepe:3",
        "Reactions: :pepe:x3",
        "Reactions: :pepe:  3",
        "Reactions: :pepe: x",
        "Reactions: :pepe: x 3",
        "Reactions: :pepe: xx3",
        "Reactions: :pepe: 3x",
        "Reactions: :pepe: X3",
        "Reactions: :pepe: -3",
        "Reactions: :pepe: +3",
        "Reactions: :pepe: 3.5",
        "Reactions: :pepe: 1k",
        "Reactions: :pepe: ٣",
        "Reactions: :pepe: three",
        "Reactions: :pepe: 3 ",
        "Reactions: :pepe: 3,",
        "Reactions: :pepe: 3, ",
        "Reactions: :pepe: 3\r",
        "Reactions: :pepe: 3\n",
        "Reactions: :pepe: 3 :kek:",
        "Reactions: :pepe: :kek: 3",
        "Reactions: :pepe: 3:kek: 3",
        "Reactions: :pepe: 3 , :kek: 3",
        "Reactions: :pepe: 3,, :kek: 3",
        "Reactions: :pepe: 3; :kek: 3",
        "Reactions: :pepe: 3 and :kek: 3",
        "Reactions: :pepe: 3 thanks!",
        "Reactions: hey :pepe: 3",
        "Reactions: , :pepe: 3",
        "Reactions:  :pepe: 3",
        "Reactions::pepe: 3",
        "Reactions :pepe: 3",
        "Reactions: pepe 3",
        "Reactions: :pe-pe: 3",
        "Reactions: 👍",
        "Reactions: 👍3",
        "Reactions: 👍  3",
        "Reactions: 👍👍 3",
        "Reactions: 👍 3 thanks!",
        "Reactions: 👍 3 :pepe:",
        "Reactions: 🏽 3",
        "Reactions: \u200D 3",
        "Reactions: \uFE0F 3",
        "Reactions: 👍\u200D 3",
        "Reactions: 1 3",
        "Reactions: # 3",
        "Reactions: <:pepe:> 3",
        "Reactions: <b:pepe:42> 3",
        "Reactions: <:pepe:123456789012345678901> 3",
        "Reactions: https://example.com 3"
    })
    void ignoresMalformedLists(String text) {
        assertEquals(List.of(), ChatReactions.parse(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Reactions: :a: 3",
        "Reactions: :abcdefghijklmnopqrstuvwxyz1234567: 3",
        "Reactions: :pepe: 0",
        "Reactions: :pepe: 03",
        "Reactions: :pepe: 1000000000",
        "Reactions: :pepe: 99999999999999999999",
        "Reactions: :kek: 1 :pepe: 0"
    })
    void ignoresNamesAndCountsOutsideTheLimits(String text) {
        assertEquals(List.of(), ChatReactions.parse(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "\n",
        "hey",
        "hey :pepe: 3",
        ":pepe: 3",
        ":pepe: 3 :kek: 12",
        "reactions: :pepe: 3",
        "REACTIONS: :pepe: 3",
        "My Reactions: :pepe: 3",
        " Reactions: :pepe: 3",
        "<senne1009> Reactions: :pepe: 3",
        "[Owner] senne1009: Reactions: :pepe: 3",
        "[Discord] SenNerd: Reactions: :pepe: 3",
        "[Discord] Reactions: :pepe: 3",
        "[12:34]Reactions: :pepe: 3",
        "┌─ Reactions: :pepe: 3",
        "└─ └─ Reactions: :pepe: 3",
        "└─ [12:34] Reactions: :pepe: 3",
        "[Discord] SenNerd: hey └─ Reactions: :pepe: 3",
        "Reactions: :pepe: 3\n[Discord] SenNerd: hey",
        "Reactions:\n:pepe: 3"
    })
    void ignoresOrdinaryText(String text) {
        assertEquals(List.of(), ChatReactions.parse(text));
    }

    @ParameterizedTest
    @CsvSource({"1, 1", "9, 1", "10, 2", "99, 2", "100, 3", "999999999, 9"})
    void growsWithTheDigits(int count, int digits) {
        assertEquals(FRAME + 6 * digits, ChatReactions.width(new StringSplitter((codePoint, style) -> 6), count));
    }

    @Test
    void measuresEachDigitWithTheFont() {
        StringSplitter splitter = new StringSplitter((codePoint, style) -> codePoint == '1' ? 3 : 7);
        assertEquals(FRAME + 6, ChatReactions.width(splitter, 11));
        assertEquals(FRAME + 10, ChatReactions.width(splitter, 12));
    }

    @Test
    void roundsAPartialPixelUp() {
        StringSplitter splitter = new StringSplitter((codePoint, style) -> 5.25F);
        assertEquals(FRAME + 6, ChatReactions.width(splitter, 5));
        assertEquals(FRAME + 11, ChatReactions.width(splitter, 55));
        assertEquals(FRAME + 21, ChatReactions.width(splitter, 5555));
    }

    @Test
    void drawsEveryKindOfEmojiAsAPillUnderTheText() throws Exception {
        show(PEPE);
        List<FormattedCharSequence> lines = wrap("[Discord] SenNerd: hey\n" + MIXED, WIDE);
        assertEquals(List.of("[Discord] SenNerd: hey", MIXED), lines.stream().map(ChatReactionsTest::text).toList());
        assertEquals(List.of("pill 106-126", "109 👍", "117 3", "pill 132-159", "144 12", "pill 165-221", "168 :party:", "212 4", "end 221"),
                draw(lines.get(1)));
        show(PARTY);
        assertEquals(List.of("pill 106-126", "109 👍", "117 3", "pill 132-159", "144 12", "pill 165-186", "177 4", "end 186"),
                draw(lines.get(1)));
    }

    @ParameterizedTest
    @CsvSource({"👍🏽, 👍", "❤️, ❤", "👨‍👩‍👧, 👨👩👧", "🏳️‍🌈, 🏳🌈", "🇧🇪, 🇧🇪", "1️⃣, 1⃣"})
    void drawsOnlyTheGlyphsThatTheFontHas(String emoji, String glyphs) throws Exception {
        int count = 109 + glyphs.codePointCount(0, glyphs.length()) * CHAR + ChatReactions.GAP;
        int end = count + CHAR + ChatReactions.PADDING;
        List<FormattedCharSequence> lines = wrap("Reactions: " + emoji + " 3", WIDE);
        assertEquals("Reactions: " + emoji + " 3", text(lines.getFirst()));
        assertEquals(List.of("pill 106-" + end, "109 " + glyphs, count + " 3", "end " + end), draw(lines.getFirst()));
    }

    @Test
    void neverBreaksAPillOrMovesALineBreakWhenAnImageLoads() throws Exception {
        int widest = 2 * ChatReactions.PADDING + ChatReactions.GAP + ":party: 4".length() * CHAR;
        for (int width = widest; width <= 400; width++) {
            images().clear();
            List<String> before = wrap("hey\n" + MIXED, width).stream().map(ChatReactionsTest::text).toList();
            assertEquals(3, pills(wrap("hey\n" + MIXED, width), width), "width " + width);
            show(PEPE);
            show(PARTY);
            List<FormattedCharSequence> lines = wrap("hey\n" + MIXED, width);
            assertEquals(before, lines.stream().map(ChatReactionsTest::text).toList(), "width " + width);
            assertEquals(3, pills(lines, width), "width " + width);
        }
    }

    @Test
    void longDiscordTokensDoNotPushTheirPillsToTheNextLine() {
        String text = "Reactions: " + IntStream.rangeClosed(1, 5).mapToObj(i -> "<:pepe:12345678901234567" + i + "> " + i)
                .collect(Collectors.joining(", "));
        assertEquals(List.of(text), wrap(text, 320).stream().map(ChatReactionsTest::text).toList());
    }

    @Test
    void aPillThatIsWiderThanTheChatStaysText() throws Exception {
        List<FormattedCharSequence> lines = wrap("Reactions: <:pepe:123456789012345678> 12", 40);
        assertEquals("Reactions:<:pepe:123456789012345678>12",
                lines.stream().map(ChatReactionsTest::text).collect(Collectors.joining()).replace(" ", ""));
        for (FormattedCharSequence line : lines) {
            assertTrue(draw(line).stream().noneMatch(drawn -> drawn.startsWith("pill")));
        }
    }

    @Test
    void aRawDiscordEmoteInTheTextUsesItsOwnImage() throws Exception {
        assertEquals(List.of("100 hey <:pepe:123456789012345678>", "end 280"), draw(wrap("hey <:pepe:123456789012345678>", WIDE).getFirst()));
        show(PEPE);
        assertEquals(List.of("100 hey ", "end 134"), draw(wrap("hey <:pepe:123456789012345678>", WIDE).getFirst()));
    }

    private static ChatReactions.Reaction named(int start, int emoteEnd, String name, int end, int count) {
        return new ChatReactions.Reaction(new ChatTokens.Token(start, emoteEnd, name), end, count);
    }

    // A continued line is indented on top of the maximum width, and so is the label in front of the pills.
    private static long pills(List<FormattedCharSequence> lines, int maxWidth) throws Exception {
        long pills = 0;
        for (FormattedCharSequence line : lines) {
            if (line instanceof ChatLayout layout) {
                assertTrue(layout.width(SPLITTER) <= maxWidth + CHAR, "width " + maxWidth);
                pills += draw(line).stream().filter(drawn -> drawn.startsWith("pill")).count();
            }
        }
        return pills;
    }

    private static List<FormattedCharSequence> wrap(String text, int maxWidth) {
        return ChatLayout.wrap(Component.literal(text), maxWidth, 9, SPLITTER, true, message -> {
            List<FormattedCharSequence> lines = new ArrayList<>();
            SPLITTER.splitLines(message, maxWidth, Style.EMPTY, (line, continued) -> lines.add(Language.getInstance().getVisualOrder(line)));
            return lines;
        });
    }

    private static List<String> draw(FormattedCharSequence line) throws Exception {
        if (!(line instanceof ChatLayout layout)) {
            return List.of(text(line));
        }
        Canvas canvas = (Canvas) allocator().allocateInstance(Canvas.class);
        canvas.drawn = new ArrayList<>();
        int end = layout.draw(canvas, FONT, 100, 0, 255, (text, x) -> canvas.drawn.add(x + " " + text(text)));
        canvas.drawn.add("end " + end);
        return canvas.drawn;
    }

    private static String text(FormattedCharSequence line) {
        StringBuilder text = new StringBuilder();
        line.accept((index, style, codePoint) -> {
            text.appendCodePoint(codePoint);
            return true;
        });
        return text.toString();
    }

    // A closed frame is laid out like any other but skips the GPU when drawn.
    private static void show(String url) throws Exception {
        Object frame = allocator().allocateInstance(ChatMedia.Frame.class);
        field(ChatMedia.Frame.class, "closed").set(frame, true);
        Class<?> type = Class.forName("com.senne.betterui.ChatMedia$Entry");
        Constructor<?> constructor = type.getDeclaredConstructor(String.class);
        constructor.setAccessible(true);
        Object entry = constructor.newInstance(url);
        field(type, "frame").set(entry, frame);
        images().put(url, entry);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> images() throws Exception {
        return (Map<String, Object>) field(ChatMedia.class, "ENTRIES").get(null);
    }

    private static Unsafe allocator() throws Exception {
        return (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static List<String> slices(String text) {
        return ChatReactions.parse(text).stream().map(reaction -> text.substring(reaction.start(), reaction.end())).toList();
    }

    // Made without its constructor, which needs a running client.
    private static final class Canvas extends GuiGraphics {
        private List<String> drawn;

        private Canvas() {
            super(null, null);
        }

        // Only the middle of a pill is higher than one row, and it has the full width.
        @Override
        public void fill(int left, int top, int right, int bottom, int color) {
            if (bottom - top > 1) {
                drawn.add("pill " + left + "-" + right);
            }
        }
    }
}
