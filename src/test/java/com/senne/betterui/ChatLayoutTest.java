package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatLayoutTest {
    private static final int CHAR = 6;
    private static final int WIDE = 1000;
    private static final StringSplitter SPLITTER = new StringSplitter((codePoint, style) -> CHAR);
    private static final Font FONT = new Font(location -> null, false) {
        @Override
        public StringSplitter getSplitter() {
            return SPLITTER;
        }
    };
    private static final String AVATAR = "https://cdn.discordapp.com/avatars/80351110224678912/8342729096ea3675442027381ff50dfe.png";
    private static final String EMOTE = "https://cdn.discordapp.com/emojis/80351110224678912.png";
    private static final String IMAGE = "https://cdn.discordapp.com/attachments/1/2/cat.png?ex=1&hm=2";
    private static final String GIF = "https://cdn.discordapp.com/attachments/1234567890123456789/9876543210987654321/party_cat.gif"
            + "?ex=6a3f1b2c&is=6a3dc9ac&hm=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef&";
    private static final Style BODY = Style.EMPTY.withColor(ChatFormatting.AQUA);
    private static final Style QUOTE = Style.EMPTY.withColor(ChatFormatting.GREEN)
            .withInsertion("Bob")
            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tell Bob "))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Bob")));
    private static final TextColor MUTED = TextColor.fromRgb(MenuPainter.Tone.IDLE.color & 0xFFFFFF);
    private static final double SPACING = 0.5;
    private static Component plated(String player, String body) {
        Component mark = Component.literal("")
                .withStyle(style -> style.withInsertion("betterleveling:plate:5a2fb0:b48cff:" + player));
        Component sender = Component.empty().append(mark).append(Component.literal(player).withStyle(name));
        return Component.literal("<").append(sender).append("> " + body);
    }

    private static final ChatConfig.Values BADGES = legacy(true, true);
    private static final ChatConfig.Values NO_BADGES = legacy(true, false);
    private static final String OWNER = "<gradient:#ff0000:#0000ff>[Owner]</gradient>";
    private static final String MYTHIC = "<gradient:#FF5555:#FFAA00:#FFFF55>Mythic</gradient> ";
    private static final Style RANK = Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/ranks"));
    private static final Style LAUGH = BODY.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/laugh"));
    private static Style name;
    private static Unsafe allocator;
    private static Object originalRenderThread;
    private static Object originalPending;
    private static Object originalEmotes;
    private static Object originalConfig;
    private static Object originalMinecraft;
    private static Language originalLanguage;
    private static Supplier<RankBadges.Badge> originalServer;
    private static Predicate<String> originalOnline;

    @BeforeAll
    static void prepareMedia() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Client visual ordering coalesces equal adjacent styles, unlike the default test language.
        originalLanguage = Language.getInstance();
        Language.inject(ClientLanguage.loadFrom(ResourceManager.Empty.INSTANCE, List.of(), false));
        name = Style.EMPTY.withColor(ChatFormatting.RED)
                .withInsertion("Ally")
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tell Ally "))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(AVATAR)));
        allocator = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        originalRenderThread = field(RenderSystem.class, "renderThread").get(null);
        field(RenderSystem.class, "renderThread").set(null, Thread.currentThread());
        // A full queue keeps every image that show() did not add unavailable, without any download.
        originalPending = field(ChatMedia.class, "pending").get(null);
        field(ChatMedia.class, "pending").set(null, Integer.MAX_VALUE);
        originalEmotes = field(EmoteCatalog.class, "emotes").get(null);
        field(EmoteCatalog.class, "emotes").set(null, Map.of("lul", EMOTE, "pepeheart", EMOTE, "catjam", EMOTE, "tnt", EMOTE));
        originalConfig = field(ChatConfig.class, "values").get(null);
        originalServer = ChatLayout.ownServer;
        originalOnline = RankBadges.online;
        ChatLayout.ownServer = () -> null;
        RankBadges.online = player -> false;
        useConfig(NO_BADGES);
        Object spacing = allocator.allocateInstance(OptionInstance.class);
        field(OptionInstance.class, "value").set(spacing, SPACING);
        Object options = allocator.allocateInstance(Options.class);
        field(Options.class, "chatLineSpacing").set(options, spacing);
        Object minecraft = allocator.allocateInstance(Minecraft.class);
        field(Minecraft.class, "options").set(minecraft, options);
        originalMinecraft = field(Minecraft.class, "instance").get(null);
        field(Minecraft.class, "instance").set(null, minecraft);
    }

    @AfterAll
    static void restoreMedia() throws Exception {
        Language.inject(originalLanguage);
        ChatLayout.ownServer = originalServer;
        RankBadges.online = originalOnline;
        field(Minecraft.class, "instance").set(null, originalMinecraft);
        field(ChatConfig.class, "values").set(null, originalConfig);
        field(EmoteCatalog.class, "emotes").set(null, originalEmotes);
        field(ChatMedia.class, "pending").set(null, originalPending);
        field(RenderSystem.class, "renderThread").set(null, originalRenderThread);
    }

    @AfterEach
    void forgetImages() throws Exception {
        images().clear();
        InlineImages.onLoggingOut(null);
        ChatLayout.ownServer = () -> null;
        RankBadges.online = player -> false;
        useConfig(NO_BADGES);
    }

    @Test
    void aPlateTakesThePlaceOfTheSenderNameAndKeepsItsClicks() throws Exception {
        Component message = plated("Alex", "hello there");
        ChatLayout line = line(message);
        assertEquals("<Alex> hello there", text(line));
        assertEquals(List.of("109 Alex", "142 :", "148  hello there", "end 220"), draw(line));
        assertEquals(120, line.width(SPLITTER));
        assertEquals(name, line.styleAt(SPLITTER, 0));
        assertEquals(name, line.styleAt(SPLITTER, 41));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 42));
        // Wrapping reserves the head on top, so no width lets the plate overflow.
        assertEquals(1, wrap(message, 131).size());
        assertTrue(wrap(message, 130).size() > 1);
        useConfig(legacy(false, false));
        assertEquals(List.of("100 <", "115 Alex", "148 > hello there", "end 226"), draw(line(message)));
    }

    @Test
    void aPlateForAnotherNameIsNotDrawn() {
        Component mark = Component.literal("")
                .withStyle(style -> style.withInsertion("betterleveling:plate:5a2fb0:b48cff:Sam"));
        Component message = Component.literal("<").append(mark).append("Alex> hello");

        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(wrap(message, WIDE).getFirst()));
    }

    @Test
    void aDiscordReplyNamesWhomItAnswersAndKeepsTheQuoteAsItsHover() throws Exception {
        useConfig(legacy(true, true));
        show(AVATAR);
        HoverEvent quote = tooltip("Replying to Zuri\nwho is in?");

        ChatLayout line = line(quoted(quote).append(discord("me")));

        assertEquals("[Discord] Ally to Zuri: me", text(line));
        // The server icon, then the head, then the name.
        assertEquals(List.of("122 Ally to Zuri: me", "end 218"), draw(line));
        Style to = line.styleAt(SPLITTER, 22 + 5 * CHAR);
        assertEquals(TextColor.fromRgb(DiscordReply.GREY), to.getColor());
        assertEquals(quote, to.getHoverEvent());
        assertEquals(name.getHoverEvent(), line.styleAt(SPLITTER, 22).getHoverEvent());
    }

    @Test
    void aDiscordReplyInBracketsReadsTheSameWay() throws Exception {
        useConfig(legacy(true, true));
        Component message = Component.literal("[Discord] ").append(Component.literal("Ally").withStyle(name))
                .append(" (replying to Zuri): ").append(Component.literal("me").withStyle(BODY));

        assertEquals("[Discord] Ally to Zuri: me", text(line(message)));
    }

    @Test
    void aQuoteWithoutAnAuthorOrWithoutBannersStays() throws Exception {
        useConfig(legacy(true, true));
        Component nameless = quoted(tooltip("Replying to:\nwho is in?")).append(discord("me"));
        assertEquals(List.of("┌─ Reply: who?", "[Discord] Ally: me"), texts(wrap(nameless, WIDE)));

        useConfig(new ChatConfig.Values(true, true, "", UiStyle.MINECRAFT_PLUS, true, true, true, false));
        Component named = quoted(tooltip("Replying to Zuri\nwho?")).append(discord("me"));
        assertEquals(List.of("┌─ Reply: who?", "[Discord] Ally: me"), texts(wrap(named, WIDE)));
    }

    @Test
    void aDiscordReplyKeepsItsLinksAndReactions() throws Exception {
        useConfig(legacy(true, true));
        ClickEvent link = open("https://example.com/a");
        Component body = DiscordChat.marked(DiscordChat.MARKER + "1")
                .append(Component.literal("see ").append(Component.literal(link.getValue()).withStyle(BODY.withClickEvent(link))));
        Component message = quoted(tooltip("Replying to Zuri\nwho?")).append("[Discord] ")
                .append(Component.literal("Ally").withStyle(name)).append(": ").append(body);

        List<FormattedCharSequence> lines = wrap(DiscordChat.reacted("1", List.of("👍"), List.of(2)).apply(message), WIDE);

        assertEquals(List.of("[Discord] Ally to Zuri: see https://example.com/a", "Reactions: 👍 2"),
                texts(lines).stream().map(text -> text.replace('\u00A0', ' ')).toList());
        assertTrue(cells(lines.getFirst()).stream().anyMatch(cell -> link.equals(cell.getValue().getClickEvent())));
    }

    @Test
    void ordinaryLinesAreTheOnesVanillaMade() {
        Component message = Component.literal("The server restarts §csoon§r, see https://example.com/cat.png");
        List<FormattedCharSequence> vanilla = vanilla(message, 120);
        List<FormattedCharSequence> lines = ChatLayout.wrap(message, 120, 9, SPLITTER, true, text -> vanilla);
        assertEquals(vanilla.size(), lines.size());
        IntStream.range(0, lines.size()).forEach(index -> assertSame(vanilla.get(index), lines.get(index)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hi :lul: yo", "hi :unknown: yo", "§lhi§r :lul: §ayo :unknown:"})
    void unavailableImagesLeaveTheVanillaTextAndHitTests(String body) throws Exception {
        Component message = discord(body);
        FormattedCharSequence vanilla = vanilla(message, WIDE).getFirst();
        ChatLayout line = line(message);
        assertEquals(cells(vanilla), cells(line));
        int width = text(vanilla).length() * CHAR;
        assertEquals(List.of("100 " + text(vanilla), "end " + (100 + width)), draw(line));
        assertEquals(width, line.width(SPLITTER));
        for (int x = -1; x <= width + 1; x++) {
            assertEquals(SPLITTER.componentStyleAtWidth(vanilla, x), line.styleAt(SPLITTER, x), "x " + x);
        }
    }

    @Test
    void markedIconsTakeTheirRoomAndKeepTheTextAndItsHover() {
        ChatLayout line = line(sale());
        assertEquals("+ Sold Pearl for 180 coins", text(line));
        assertEquals((24 * CHAR) + 3 * ChatIcons.ADVANCE, line.width(SPLITTER));
        assertEquals(RANK.getClickEvent(), line.styleAt(SPLITTER, 0).getClickEvent());
        // The pearl icon stands between "Sold " and its name and belongs to the name.
        assertEquals("betterui:icon:pearl", line.styleAt(SPLITTER, ChatIcons.ADVANCE + 5 * CHAR).getInsertion());
    }

    @Test
    void aCoinIsDrawnInFrontOfTheAmount() throws Exception {
        List<ChatReply.Box> boxes = new ArrayList<>();
        ChatLayout line = line(Component.literal("for ").append(marked("180 coins", "betterui:icon:coin")));
        assertEquals(List.of("100 for ", "135 180 coins", "end 189"), draw(line, boxes));
        assertTrue(!boxes.isEmpty() && boxes.stream().allMatch(box -> box.left() >= 124 && box.right() <= 133), boxes.toString());
    }

    @Test
    void iconsNeverMakeAWrappedLineTooWide() {
        for (int width = 60; width <= 200; width++) {
            for (FormattedCharSequence line : wrap(sale(), width)) {
                assertTrue(assertInstanceOf(ChatLayout.class, line).width(SPLITTER) <= width + CHAR, "width " + width);
            }
        }
    }

    @Test
    void anIconKeepsItsWordWhenAnImageInFrontOfItIsRemoved() {
        List<FormattedCharSequence> lines = wrap(Component.literal(IMAGE + " ").append(marked("Pearl", "betterui:icon:pearl")), WIDE);
        ChatLayout line = assertInstanceOf(ChatLayout.class, lines.getFirst());
        assertEquals("betterui:icon:pearl", line.styleAt(SPLITTER, line.width(SPLITTER) - 5 * CHAR - 1).getInsertion());
    }

    @Test
    void anAvailableHeadStandsAtTheLeftEdge() throws Exception {
        ChatLayout line = line(discord("hi"));
        show(AVATAR);
        assertEquals(List.of("111 [Discord] Ally: hi", "end 219"), draw(line));
        assertEquals(119, line.width(SPLITTER));
        assertEquals("[Discord] Ally: hi", text(line));
        assertEquals(name, line.styleAt(SPLITTER, 0));
        assertEquals(name, line.styleAt(SPLITTER, 10));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 11));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 70));
        assertEquals(name, line.styleAt(SPLITTER, 71));
        assertEquals(name, line.styleAt(SPLITTER, 94));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 95));
        assertEquals(BODY, line.styleAt(SPLITTER, 118));
        assertNull(line.styleAt(SPLITTER, 119));
    }

    @Test
    void aHeadThatDisappearsLeavesNoGap() throws Exception {
        ChatLayout line = line(discord("hi"));
        show(AVATAR);
        draw(line);
        images().clear();
        assertEquals(List.of("100 [Discord] Ally: hi", "end 208"), draw(line));
        assertEquals(108, line.width(SPLITTER));
        assertEquals(name, line.styleAt(SPLITTER, 83));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 84));
    }

    @Test
    void anAvailableEmoteTakesTenPixelsInsteadOfItsText() throws Exception {
        ChatLayout line = line(discord("hi :lul: :unknown:"));
        show(EMOTE);
        assertEquals(List.of("100 [Discord] Ally: hi ", "224  :unknown:", "end 284"), draw(line));
        assertEquals(184, line.width(SPLITTER));
        assertEquals("[Discord] Ally: hi :lul: :unknown:", text(line));
        assertEquals(BODY, line.styleAt(SPLITTER, 114));
        assertEquals(BODY, line.styleAt(SPLITTER, 123));
        assertNull(line.styleAt(SPLITTER, 184));
    }

    @Test
    void wrappingReservesTheHeadBeforeItIsAvailable() throws Exception {
        Component message = Component.literal("<Steve> yo");
        int text = "Steve: yo".length() * CHAR;
        assertEquals(List.of("<Steve>", " yo"), texts(wrap(message, text + 10)));
        assertEquals(List.of("<Steve> yo"), texts(wrap(message, text + 11)));
        useConfig(legacy(false, true));
        assertEquals(List.of("<Steve>", " yo"), texts(wrap(message, text - 1)));
        assertEquals(List.of("<Steve> yo"), texts(wrap(message, text)));
    }

    @Test
    void availableImagesNeverMoveLineBreaksOrOverflow() throws Exception {
        Component message = discord("hi :lul: there :lul::lul: and some more words :lul:");
        for (int width = 60; width <= 400; width++) {
            images().clear();
            List<String> before = texts(wrap(message, width));
            show(AVATAR);
            show(EMOTE);
            List<FormattedCharSequence> lines = wrap(message, width);
            assertEquals(before, texts(lines), "width " + width);
            for (FormattedCharSequence line : lines) {
                if (line instanceof ChatLayout layout) {
                    draw(layout);
                    // Vanilla indents continued lines by one space on top of the maximum.
                    assertTrue(layout.width(SPLITTER) <= width + CHAR, "width " + width);
                }
            }
        }
    }

    @Test
    void theHeadOfAReplyIsOnTheLineOfItsSender() throws Exception {
        show(AVATAR);
        Component message = Component.literal("┌─ Bob: hey\n").append(discord("yo"));
        List<FormattedCharSequence> lines = wrap(message, WIDE);
        assertEquals(List.of("┌─ Bob: hey", "[Discord] Ally: yo"), texts(lines));
        assertEquals(List.of("116 Bob: hey", "end 164"), draw(assertInstanceOf(ChatLayout.class, lines.getFirst())));
        assertEquals(List.of("111 [Discord] Ally: yo", "end 219"), draw(assertInstanceOf(ChatLayout.class, lines.get(1))));
    }

    @Test
    void aWrappedMediaLinkOpensTheWholeUrl() {
        Component message = Component.literal("<Steve> look (" + IMAGE + "), not https://example.com/cat.png");
        List<FormattedCharSequence> lines = wrap(message, 150);
        assertTrue(lines.size() > 3);
        StringBuilder linked = new StringBuilder();
        lines.forEach(line -> line.accept((index, style, codePoint) -> {
            if (style.getClickEvent() != null) {
                assertEquals(new ClickEvent(ClickEvent.Action.OPEN_URL, IMAGE), style.getClickEvent());
                linked.appendCodePoint(codePoint);
            }
            return true;
        }));
        assertEquals(IMAGE, linked.toString());
    }

    @Test
    void aMediaLinkKeepsTheClickEventItAlreadyHas() {
        ClickEvent copy = new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, IMAGE);
        Component message = Component.literal("<Steve> ").append(Component.literal(IMAGE).withStyle(BODY.withClickEvent(copy)));
        FormattedCharSequence line = wrap(message, WIDE).getFirst();
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(line));
        assertSame(copy, assertInstanceOf(ChatLayout.class, line).styleAt(SPLITTER, 7 * CHAR).getClickEvent());
    }

    @ParameterizedTest
    @ValueSource(ints = {60, 150, 320, WIDE})
    void aWrappedSignedGifIsFoundWithItsWholeQuery(int width) throws Exception {
        Component plain = Component.literal("<Steve> " + GIF);
        Component linked = discord("").append(Component.literal(GIF).withStyle(BODY.withClickEvent(open(GIF))));
        for (Component message : List.of(plain, linked)) {
            assertEquals(GIF, linkText(wrapFailed(message, width, GIF), GIF));
            forgetImages();
            InlineImages.learn(GIF, new InlineImages.Size(100, 50));
            List<FormattedCharSequence> lines = wrap(message, width);
            assertEquals("", linkText(lines, GIF));
            assertEquals(open(GIF), imageLines(lines).getFirst().styleAt(SPLITTER, 0).getClickEvent());
            forgetImages();
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            <Steve> %s              | <Steve>
            <Steve> look %s at this | <Steve> look at this
            <Steve> look §b%s§r now | <Steve> look now
            <Steve> (%s)            | <Steve> (%s)
            <Steve> see:%s          | <Steve> see:%s
            %s                      |
            """)
    void aKnownImageTakesThePlaceOfABareLink(String body, String expected) {
        InlineImages.learn(IMAGE, new InlineImages.Size(100, 50));
        List<FormattedCharSequence> lines = wrap(Component.literal(body.replace("%s", IMAGE)), WIDE);
        List<InlineImageLine> image = imageLines(lines);
        assertEquals(6, image.size());
        assertEquals(image, lines.subList(lines.size() - 6, lines.size()));
        String text = String.join("\n", texts(lines.subList(0, lines.size() - 6))).stripTrailing();
        assertEquals(expected == null ? "" : expected.replace("%s", IMAGE), text);
    }

    @Test
    void anImageBelowTheTextLeavesNoEmptyLine() {
        InlineImages.learn(IMAGE, new InlineImages.Size(100, 50));
        List<FormattedCharSequence> lines = wrap(discord("hi\n" + IMAGE), WIDE);
        assertEquals("[Discord] Ally: hi", text(lines.getFirst()));
        assertEquals(6, imageLines(lines).size());
        assertEquals(7, lines.size());
    }

    @Test
    void aNamedAttachmentKeepsItsLabel() {
        InlineImages.learn(IMAGE, new InlineImages.Size(100, 50));
        Component message = discord("hi ").append(Component.literal("[cat.png]").withStyle(BODY.withClickEvent(open(IMAGE))));
        List<FormattedCharSequence> lines = wrap(message, WIDE);
        assertEquals("[Discord] Ally: hi [cat.png]", text(lines.getFirst()));
        assertEquals(6, imageLines(lines).size());
    }

    @ParameterizedTest
    @ValueSource(ints = {60, 150, 320, WIDE})
    void aLoadingImageIsAPlaceholderThatOpensTheOriginal(int width) throws Exception {
        for (boolean loading : List.of(false, true)) {
            if (loading) {
                load(GIF, true, 0);
            }
            List<FormattedCharSequence> lines = wrap(discord("hi " + GIF), width);
            List<InlineImageLine> placeholder = imageLines(lines);
            assertFalse(placeholder.isEmpty());
            assertEquals("", linkText(lines, GIF));
            for (InlineImageLine line : placeholder) {
                int right = line.width(SPLITTER);
                assertTrue(right > 0 && right <= width, "width " + right);
                assertEquals(open(GIF), line.styleAt(SPLITTER, 0).getClickEvent());
                assertEquals(open(GIF), line.styleAt(SPLITTER, right - 1).getClickEvent());
                assertNull(line.styleAt(SPLITTER, right));
            }
            drawAll(lines);
        }
    }

    @ParameterizedTest
    @CsvSource({"10, 5", "100, 50", "512, 288", "288, 512", "512, 1", "1, 512"})
    void anImageThatArrivesKeepsTheLinesOfItsPlaceholder(int width, int height) throws Exception {
        Component message = discord("hi " + IMAGE);
        List<FormattedCharSequence> loading = wrap(message, 320);
        assertFalse(imageLines(loading).isEmpty());
        drawAll(loading);
        show(IMAGE, width, height);
        drawAll(loading);
        List<FormattedCharSequence> ready = wrap(message, 320);
        assertEquals(texts(loading), texts(ready));
        assertEquals(imageLines(loading).size(), imageLines(ready).size());
        assertEquals(new InlineImages.Size(width, height), InlineImages.size(IMAGE));
        assertEquals(open(IMAGE), imageLines(ready).getFirst().styleAt(SPLITTER, 0).getClickEvent());
    }

    @ParameterizedTest
    @CsvSource({
            // original size, size of the loaded copy, chat width, size in the chat
            "5120, 1440, 512, 144, 320, 180, 51",
            "5120, 1440, 512, 144, 100, 100, 28",
            "1440, 5120, 144, 512, 320, 15, 52",
            "1920, 1080, 512, 288, 320, 92, 52",
            "40, 20, 40, 20, 320, 40, 20"
    })
    void aPlaceholderHasTheProportionsInItsUrl(int width, int height, int copyWidth, int copyHeight, int chatWidth,
            int shownWidth, int shownHeight) throws Exception {
        String url = GIF + "width=" + width + "&height=" + height;
        Component message = discord("hi " + url);
        List<FormattedCharSequence> loading = wrap(message, chatWidth);
        assertPicture(loading, url, shownWidth, shownHeight);
        drawAll(loading);
        show(url, copyWidth, copyHeight);
        drawAll(loading);
        List<FormattedCharSequence> ready = wrap(message, chatWidth);
        assertPicture(ready, url, shownWidth, shownHeight);
        assertEquals(texts(loading), texts(ready));
        assertEquals(imageLines(loading).size(), imageLines(ready).size());
        assertEquals(new InlineImages.Size(copyWidth, copyHeight), InlineImages.size(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {"width=5120", "height=1440", "width=0&height=1440", "width=-5120&height=1440", "width=wide&height=1440"})
    void aPlaceholderIgnoresProportionsThatMakeNoSense(String hint) {
        InlineImageLine usual = imageLines(wrap(discord(GIF), 320)).getLast();
        assertPicture(wrap(discord(GIF + hint), 320), GIF + hint, usual.width(SPLITTER), usual.to());
    }

    @Test
    void anImageThatFailedIsAReadableLinkAgain() throws Exception {
        Component message = discord("look " + IMAGE + " now");
        assertFalse(imageLines(wrap(message, WIDE)).isEmpty());
        List<FormattedCharSequence> lines = wrapFailed(message, WIDE, IMAGE);
        assertEquals(List.of("[Discord] Ally: look " + IMAGE + " now"), texts(lines));
        ChatLayout line = assertInstanceOf(ChatLayout.class, lines.getFirst());
        assertEquals(open(IMAGE), line.styleAt(SPLITTER, 21 * CHAR).getClickEvent());
        assertEquals(open(IMAGE), line.styleAt(SPLITTER, (21 + IMAGE.length()) * CHAR - 1).getClickEvent());
    }

    @Test
    void aFailedImageStaysALinkWhileItIsTriedAgain() throws Exception {
        Component message = discord(IMAGE);
        List<FormattedCharSequence> failed = wrapFailed(message, WIDE, IMAGE);
        load(IMAGE, true, 1);
        drawAll(failed);
        assertEquals(List.of("[Discord] Ally: " + IMAGE), texts(wrap(message, WIDE)));
    }

    @Test
    void aFailedImageThatLoadsLaterIsShown() throws Exception {
        Component message = discord(IMAGE);
        List<FormattedCharSequence> failed = wrapFailed(message, WIDE, IMAGE);
        assertTrue(imageLines(failed).isEmpty());
        show(IMAGE, 100, 50);
        drawAll(failed);
        List<FormattedCharSequence> lines = wrap(message, WIDE);
        assertFalse(imageLines(lines).isEmpty());
        assertEquals("", linkText(lines, IMAGE));
    }

    @Test
    void oneFailedImageLeavesTheOthersInPlace() throws Exception {
        List<FormattedCharSequence> lines = wrapFailed(discord(IMAGE + " " + GIF), WIDE * 2, IMAGE);
        assertEquals("[Discord] Ally: " + IMAGE, text(lines.getFirst()).stripTrailing());
        assertFalse(imageLines(lines).isEmpty());
        assertTrue(imageLines(lines).stream().allMatch(line -> open(GIF).equals(line.styleAt(SPLITTER, 0).getClickEvent())));
    }

    @Test
    void aMessageShowsEachImageOnceAndFourAtMost() {
        List<String> urls = IntStream.range(0, 5).mapToObj(index -> "https://cdn.discordapp.com/attachments/1/2/" + index + ".png").toList();
        urls.forEach(url -> InlineImages.learn(url, new InlineImages.Size(10, 5)));
        List<FormattedCharSequence> lines = wrap(Component.literal("<Steve> " + urls.getFirst() + " " + String.join(" ", urls)), WIDE);
        assertEquals("<Steve> " + urls.getLast(), text(lines.getFirst()));
        assertEquals(urls.subList(0, 4), imageLines(lines).stream()
                .map(line -> line.styleAt(SPLITTER, 0).getClickEvent().getValue())
                .toList());
    }

    @Test
    void legacyColorsFollowTheChatColorsOption() {
        Component message = Component.literal("<Steve> §csoon§r now :lul: §lbold");
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(wrap(message, WIDE).getFirst()));
        List<FormattedCharSequence> plain = ChatLayout.wrap(message, WIDE, 9, SPLITTER, false, text -> vanilla(text, WIDE));
        assertEquals(cells(vanilla(Component.literal("<Steve> soon now :lul: bold"), WIDE).getFirst()), cells(plain.getFirst()));
    }

    @Test
    void aServerCannotPlaceAHeadItself() throws Exception {
        show(AVATAR);
        Style forged = Style.EMPTY.withInsertion("betterui:mark0");
        Component message = discord("").append(Component.literal("Bob: yo").withStyle(forged));
        ChatLayout line = line(message);
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(line));
        assertEquals(List.of("111 [Discord] Ally: Bob: yo", "end 249"), draw(line));
    }

    @ParameterizedTest
    @ValueSource(strings = {"┌─ ", "↳ ", "Reply: ", "  ┌─ Reply: ", "┌── ↳ Reply:  ", "[12:34] ↳ "})
    void aConnectorTakesThePlaceOfAnyReplyMarker(String marker) throws Exception {
        String clock = marker.startsWith("[") ? "[12:34] " : "";
        int start = clock.length() * CHAR;
        List<FormattedCharSequence> lines = wrap(reply(marker, "Bob: hey", "yo"), WIDE);
        assertEquals(List.of(marker + "Bob: hey", "[Discord] Ally: yo"), texts(lines));
        ChatLayout quote = assertInstanceOf(ChatLayout.class, lines.getFirst());
        List<String> expected = new ArrayList<>();
        if (!clock.isEmpty()) {
            expected.add("100 " + clock);
        }
        expected.add(100 + start + 16 + " Bob: hey");
        expected.add("end " + (100 + start + 16 + 8 * CHAR));
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(expected, draw(quote, boxes));
        assertEquals(ChatReply.connector(100 + start, 0, 16, SPACING), boxes);
        assertEquals(3, boxes.size());
        assertEquals(start + 16 + 8 * CHAR, quote.width(SPLITTER));
        assertEquals(Style.EMPTY.withColor(MUTED), quote.styleAt(SPLITTER, start));
        assertEquals(Style.EMPTY.withColor(MUTED), quote.styleAt(SPLITTER, start + 15));
        assertEquals(QUOTE.withColor(MUTED), quote.styleAt(SPLITTER, start + 16));
        assertEquals(QUOTE.withColor(MUTED), quote.styleAt(SPLITTER, start + 16 + 8 * CHAR - 1));
        assertNull(quote.styleAt(SPLITTER, start + 16 + 8 * CHAR));
    }

    @Test
    void aQuoteIsMutedAndTheBodyKeepsItsStyles() {
        List<FormattedCharSequence> lines = wrap(reply("↳ ", "Bob: §chey", "yo"), WIDE);
        Component quote = Component.literal("↳ ").append(Component.literal("Bob: §chey").withStyle(QUOTE));
        List<Map.Entry<String, Style>> expected = cells(vanilla(quote, WIDE).getFirst()).stream()
                .map(cell -> Map.entry(cell.getKey(), cell.getValue().withColor(MUTED)))
                .toList();
        assertEquals(expected, cells(lines.getFirst()));
        assertEquals(cells(vanilla(discord("yo"), WIDE).getFirst()), cells(lines.get(1)));
    }

    @Test
    void aReplyIsDrawnWithoutChatHeads() throws Exception {
        show(AVATAR);
        useConfig(legacy(false, false));
        List<FormattedCharSequence> lines = wrap(reply("↳ ", "Bob: hey", "yo"), WIDE);
        assertEquals(List.of("116 Bob: hey", "end 164"), draw(assertInstanceOf(ChatLayout.class, lines.getFirst())));
        assertEquals(List.of("100 [Discord] Ally: yo", "end 208"), draw(assertInstanceOf(ChatLayout.class, lines.get(1))));
    }

    @Test
    void aMarkerWithoutAQuoteStaysText() {
        Component message = Component.literal("↳ \n").append(discord("yo"));
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(wrap(message, WIDE).getFirst()));
        assertEquals("↳ ", text(wrap(message, WIDE).getFirst()));
    }

    @Test
    void aQuotedImageStaysALinkThatIsNeverLoaded() throws Exception {
        show(IMAGE);
        ChatLayout unknown = assertInstanceOf(ChatLayout.class, wrap(reply("↳ ", "Bob: " + IMAGE, "yo"), WIDE).getFirst());
        draw(unknown);
        assertNull(InlineImages.size(IMAGE));
        InlineImages.learn(IMAGE, new InlineImages.Size(100, 50));
        Component quote = Component.literal("↳ Bob: " + IMAGE + "\n").append(discord("yo"));
        List<FormattedCharSequence> lines = wrap(quote, WIDE);
        assertEquals(List.of("↳ Bob: " + IMAGE, "[Discord] Ally: yo"), texts(lines));
        ChatLayout line = assertInstanceOf(ChatLayout.class, lines.getFirst());
        assertEquals(Style.EMPTY.withColor(MUTED).withClickEvent(open(IMAGE)), line.styleAt(SPLITTER, 16 + 5 * CHAR));
    }

    @Test
    void theBodyOfAReplyKeepsItsLinksAndImages() throws Exception {
        InlineImages.learn(IMAGE, new InlineImages.Size(100, 50));
        List<FormattedCharSequence> lines =
                wrapFailed(reply("↳ ", "Bob: " + IMAGE, "look " + IMAGE + " and " + GIF), WIDE * 2, GIF);
        assertEquals(List.of("↳ Bob: " + IMAGE, "[Discord] Ally: look and " + GIF), texts(lines.subList(0, 2)));
        assertEquals(open(GIF), assertInstanceOf(ChatLayout.class, lines.get(1)).styleAt(SPLITTER, 25 * CHAR).getClickEvent());
        assertEquals(6, imageLines(lines).size());
        assertEquals(8, lines.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Reactions: ", "└─ Reactions: ", "  └─ Reactions: "})
    void reactionsTakeThePlaceOfTheirTokensAndLabel(String label) throws Exception {
        show(EMOTE);
        Style hover = BODY.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Bob")));
        Component message = discord("hi\n").append(label).append(Component.literal(":lul: 3").withStyle(hover)).append(", :unknown: 12, :lul: ×45");
        List<FormattedCharSequence> lines = wrap(message, WIDE);
        assertEquals(cells(vanilla(message, WIDE).get(1)), cells(lines.get(1)));
        ChatLayout line = assertInstanceOf(ChatLayout.class, lines.get(1));
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(List.of("118 3", "133 :unknown: 12", "223 45", "end 238"), draw(line, boxes));
        assertEquals(List.of("106-127", "211-238"), pills(boxes));
        assertEquals(138, line.width(SPLITTER));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 5));
        for (int x = 6; x < 27; x++) {
            assertEquals(hover, line.styleAt(SPLITTER, x), "x " + x);
        }
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 27));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 137));
        assertNull(line.styleAt(SPLITTER, 138));
    }

    @Test
    void aReactionWithoutItsImageStaysText() throws Exception {
        List<FormattedCharSequence> lines = wrap(discord("hi\nReactions: :lul: 3 :unknown: 2"), WIDE);
        List<ChatReply.Box> boxes = new ArrayList<>();
        ChatLayout line = assertInstanceOf(ChatLayout.class, lines.get(1));
        assertEquals(List.of("106 :lul: 3", "154 :unknown: 2", "end 220"), draw(line, boxes));
        assertEquals(List.of(), boxes);
        assertEquals(BODY, line.styleAt(SPLITTER, 119));
    }

    @Test
    void aLabelWithoutReactionsStaysText() throws Exception {
        List<FormattedCharSequence> lines = wrap(discord("hi\n  └─ Reactions: none"), WIDE);
        assertEquals(List.of("100   └─ Reactions: none", "end 220"), draw(assertInstanceOf(ChatLayout.class, lines.get(1))));
    }

    @Test
    void aReactionBrokenOverTwoLinesStaysText() throws Exception {
        show(EMOTE);
        List<FormattedCharSequence> lines = wrap(Component.literal("Reactions: :lul: 345"), 7 * CHAR);
        assertEquals(List.of("Reactions: :lul: 3", " 45"), texts(lines));
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(List.of("116  3", "end 128"), draw(assertInstanceOf(ChatLayout.class, lines.getFirst()), boxes));
        assertEquals(List.of("100  45", "end 118"), draw(assertInstanceOf(ChatLayout.class, lines.get(1)), boxes));
        assertEquals(List.of(), boxes);
    }

    @Test
    void wrappingReservesAPillThatIsWiderThanItsToken() throws Exception {
        StringSplitter narrow = new StringSplitter((codePoint, style) -> 2);
        Component message = Component.literal("Reactions: :lul: 3, :lul: 4");
        show(EMOTE);
        int pill = ChatReactions.width(narrow, 3);
        int both = pill + 2 + pill;
        List<FormattedCharSequence> broken = ChatLayout.wrap(message, both - 1, 9, narrow, true, text -> List.of());
        assertEquals(List.of("Reactions: :lul: 3,", " :lul: 4"), texts(broken));
        assertEquals(2 + pill, assertInstanceOf(ChatLayout.class, broken.getFirst()).width(narrow));
        assertEquals(2 + pill, assertInstanceOf(ChatLayout.class, broken.get(1)).width(narrow));
        List<FormattedCharSequence> lines = ChatLayout.wrap(message, both, 9, narrow, true, text -> List.of());
        assertEquals(List.of("Reactions: :lul: 3, :lul: 4"), texts(lines));
        assertEquals(2 + both, assertInstanceOf(ChatLayout.class, lines.getFirst()).width(narrow));
    }

    @Test
    void aWholeConversationNeverOverflowsOrMovesItsLineBreaks() throws Exception {
        Component message = reply("↳ ", "Bobbbbbbbbbbbbbbbbbbbb: what do you think :lul: of this", "hi :lul: there")
                .append("\nReactions: :lul: 3, :unknown: 12, :lul: 45");
        String everything = message.getString().replaceAll("\\s", "");
        for (int width = 16 + CHAR; width <= 400; width++) {
            images().clear();
            List<String> before = texts(wrap(message, width));
            show(AVATAR);
            show(EMOTE);
            List<FormattedCharSequence> lines = wrap(message, width);
            assertEquals(before, texts(lines), "width " + width);
            assertEquals(everything, String.join("", before).replaceAll(" ", ""), "width " + width);
            assertTrue(before.getFirst().startsWith("↳ B"), "width " + width);
            for (FormattedCharSequence line : lines) {
                assertTrue(cells(line).stream().map(cell -> cell.getValue().getInsertion())
                        .allMatch(insertion -> insertion == null || List.of("Bob", "Ally").contains(insertion)), "width " + width);
                assertFits(line, width);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {60, 150, WIDE})
    void unknownBracketedTextIsPreserved(int width) throws Exception {
        useConfig(BADGES);
        Component message = Component.literal("<Steve> ").append(Component.literal("[random] hi").withStyle(BODY));
        List<FormattedCharSequence> lines = wrap(message, width);
        assertEquals(message.getString().replace(" ", ""), String.join("", texts(lines)).replace(" ", ""));
        ChatLayout line = line(message);
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(line));
        assertEquals(List.of("100 Steve", "130 :", "136  [random] hi", "end 208"), draw(line));
        assertEquals(BODY, line.styleAt(SPLITTER, 7 * CHAR));
    }

    @ParameterizedTest
    @ValueSource(ints = {60, 150, WIDE})
    void disabledRankBadgesLeaveTheGradientText(int width) throws Exception {
        useConfig(legacy(false, false));
        Component message = Component.empty()
                .append(ColoredText.parse(OWNER + " "))
                .append(Component.literal("Ally").withStyle(name))
                .append(": hello there");
        List<FormattedCharSequence> lines = wrap(message, width);
        assertEquals(vanilla(message, width).stream().map(ChatLayoutTest::cells).toList(),
                lines.stream().map(ChatLayoutTest::cells).toList());
        assertTrue(lines.stream().noneMatch(ChatLayout.class::isInstance));
    }

    @Test
    void aGradientBadgeTakesItsOwnWidthAndClicks() throws Exception {
        useConfig(BADGES);
        Component message = ranked("hi");
        FormattedCharSequence vanilla = vanilla(message, WIDE).getFirst();
        ChatLayout line = line(message);
        assertEquals(cells(vanilla), cells(line));
        int owner = widths(message).getFirst();
        int ally = owner + 3;
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(List.of((100 + ally) + " Ally: hi", "end " + (148 + ally)), draw(line, boxes));
        assertBadges(message, leading(100, message), boxes);
        assertEquals(ally + 48, line.width(SPLITTER));
        Style badge = cells(vanilla).get(1).getValue();
        assertEquals(RANK.getClickEvent(), badge.getClickEvent());
        for (int x = 0; x < owner; x++) {
            assertEquals(badge, line.styleAt(SPLITTER, x), "x " + x);
        }
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, owner));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, ally - 1));
        assertEquals(name, line.styleAt(SPLITTER, ally));
        assertEquals(name, line.styleAt(SPLITTER, ally + 23));
        assertEquals(BODY, line.styleAt(SPLITTER, ally + 47));
        assertNull(line.styleAt(SPLITTER, ally + 48));
    }

    @Test
    void aGradientSenderKeepsItsLineForTheGlintWithoutMovingAnything() throws Exception {
        Component message = Component.literal("<")
                .append(ColoredText.parse("<gradient:#ff0000:#0000ff>Ally</gradient>"))
                .append("> look");
        useConfig(legacy(false, false));
        FormattedCharSequence line = wrap(message, WIDE).getFirst();
        ChatLayout layout = assertInstanceOf(ChatLayout.class, line);
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(layout));
        assertEquals(SPLITTER.stringWidth(vanilla(message, WIDE).getFirst()), layout.width(SPLITTER), 0.5F);
    }

    @Test
    void aVanillaSenderLosesItsBracketsAndKeepsItsClicks() throws Exception {
        Component message = Component.empty().append("<").append(gradientOwner()).append(" ")
                .append(Component.literal("Ally").withStyle(name))
                .append(Component.literal(">").withStyle(RANK)).append(" ")
                .append(Component.literal("look <here>").withStyle(BODY));
        useConfig(legacy(false, false));
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(wrap(message, WIDE).getFirst()));
        assertFalse(wrap(message, WIDE).getFirst() instanceof ChatLayout);
        useConfig(BADGES);
        ChatLayout line = line(message);
        assertEquals("<[Owner] Ally> look <here>", text(line));
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(line));
        int owner = widths(message).getFirst();
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(sender(103 + owner, "Ally", " look <here>"), draw(line, boxes));
        assertBadges(message, drawn(100, badges(message).getFirst()), boxes);
        show(ChatUrls.head("Ally"));
        boxes.clear();
        assertEquals(sender(114 + owner, "Ally", " look <here>"), draw(line, boxes));
        assertBadges(message, drawn(111, badges(message).getFirst()), boxes);
        int ally = owner + 14;
        for (int x = 0; x < 11; x++) {
            assertEquals(name, line.styleAt(SPLITTER, x), "x " + x);
        }
        assertEquals(RANK.getClickEvent(), line.styleAt(SPLITTER, 11).getClickEvent());
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, ally - 1));
        assertEquals(name, line.styleAt(SPLITTER, ally));
        assertEquals(name, line.styleAt(SPLITTER, ally + 23));
        assertEquals(RANK, line.styleAt(SPLITTER, ally + 24));
        assertEquals(RANK, line.styleAt(SPLITTER, ally + 29));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, ally + 30));
        assertEquals(BODY, line.styleAt(SPLITTER, ally + 36));
        assertNull(line.styleAt(SPLITTER, ally + 102));
    }

    @Test
    void onlySpacesBehindABadgeAndInFrontOfABadgeOrNameShrink() throws Exception {
        useConfig(BADGES);
        Component message = Component.literal("[Mons]  [Owner]   [VIP] Ally: hi [VIP]  yo");
        List<Integer> widths = widths(message);
        int owner = 100 + widths.getFirst() + 3;
        int vip = owner + widths.get(1) + 3;
        int ally = vip + widths.get(2) + 3;
        int last = ally + 9 * CHAR;
        int rest = last + widths.get(3);
        ChatLayout line = line(message);
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(message.getString(), text(line));
        assertEquals(List.of(ally + " Ally: hi ", rest + "   yo", "end " + (rest + 24)), draw(line, boxes));
        List<RankBadges.Badge> badges = badges(message);
        assertBadges(message, runs(drawn(100, badges.getFirst()), drawn(owner, badges.get(1)), drawn(vip, badges.get(2)),
                drawn(last, badges.get(3))), boxes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[VIP][Mod]Ally: hi", "[VIP][Mod] Ally: hi", "<[VIP][Mod]Ally> hi"})
    void badgesWithoutSpacesStillGetTheirGap(String text) throws Exception {
        useConfig(BADGES);
        Component message = Component.literal(text);
        ChatLayout line = line(message);
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(line));
        List<Integer> widths = widths(message);
        int ally = 100 + widths.getFirst() + 3 + widths.get(1) + 3;
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertTrue(draw(line, boxes).getFirst().startsWith(ally + " Ally"));
        assertBadges(message, leading(100, message), boxes);
        show(ChatUrls.head("Ally"));
        boxes.clear();
        assertTrue(draw(line, boxes).getFirst().startsWith((ally + 11) + " Ally"));
        assertBadges(message, leading(111, message), boxes);
        for (int width = ally - 100; width <= 200; width++) {
            for (FormattedCharSequence wrapped : wrap(message, width)) {
                assertFits(wrapped, width);
            }
        }
    }

    @Test
    void colorCodesBetweenBadgesDoNotHideTheirGap() throws Exception {
        useConfig(BADGES);
        for (String text : List.of("§a[VIP]§r§b[Mod]§r hi", "§a[VIP] §r §b[Mod]§r hi")) {
            Component message = Component.literal(text);
            List<ChatReply.Box> boxes = new ArrayList<>();
            draw(line(message), boxes);
            assertBadges(message, leading(100, message), boxes);
        }
    }

    @Test
    void aLineBreaksAtTheGapBetweenBadges() throws Exception {
        useConfig(BADGES);
        Component message = Component.literal("[Owner] [VIP]");
        int width = widths(message).stream().mapToInt(Integer::intValue).sum() + 3;
        assertEquals(List.of("[Owner]", " [VIP]"), texts(wrap(message, width - 1)));
        assertEquals(List.of("[Owner] [VIP]"), texts(wrap(message, width)));
        assertEquals(width, line(message).width(SPLITTER));
    }

    @ParameterizedTest
    @ValueSource(strings = {MYTHIC, "&8[ATM10] " + MYTHIC, MYTHIC + OWNER + " ", "&8[ATM10] " + MYTHIC + OWNER + " "})
    void aTitleWithoutBracketsStandsBehindTheHead(String labels) throws Exception {
        useConfig(BADGES);
        show(ChatUrls.head("Steve"));
        Component message = ColoredText.parse(labels + "&fSteve&7: &fhi");
        ChatLayout line = line(message);
        List<ChatReply.Box> boxes = new ArrayList<>();
        int text = 111 + widths(message).stream().mapToInt(width -> width + 3).sum();
        assertEquals(List.of(text + " Steve: hi", "end " + (text + 54)), draw(line, boxes));
        assertBadges(-1, message, aroundHead(message), boxes);
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(line));
    }

    private static Stream<String> earnedLabels() {
        return Stream.of("&#FFFF55✦&r ", "&#26C6DA🔱&r ", MYTHIC, "&#FFD700♛&r " + MYTHIC,
                        "&#FF5577❤&r <gradient:#8C9EFF:#8C9EFF>Night Owl</gradient>&r ")
                .flatMap(earned -> Stream.of(earned, OWNER + "&r " + earned, earned + OWNER + "&r "))
                .flatMap(labels -> Stream.of(labels, "&8[ATM10]&r " + labels));
    }

    @ParameterizedTest
    @MethodSource("earnedLabels")
    void everyEarnedLabelKeepsTheHeadTheReplyTheReactionsAndTheOwnMessage(String labels) throws Exception {
        useConfig(BADGES);
        show(ChatUrls.head("Ally"));
        show(EMOTE);
        String body = "hi ✦ Kai: [Owner] Bob: yo";
        for (boolean vanilla : List.of(false, true)) {
            Component line = Component.literal(vanilla ? "<" : "").append(ColoredText.parse(labels))
                    .append(Component.literal("Ally").withStyle(name)).append(vanilla ? "> " : ": ").append(body);
            assertHead(wrap(line, WIDE).getFirst(), line);
            Component answer = Component.literal("  ┌─ Reply: I <3 [VIP] Bob: hey\n").append(line);
            assertHead(wrap(answer, WIDE).get(1), answer);
            Component liked = Component.empty().append(line).append("\n  └─ Reactions: :lul: 3");
            List<FormattedCharSequence> lines = wrap(liked, WIDE);
            assertHead(lines.getFirst(), liked);
            List<ChatReply.Box> boxes = new ArrayList<>();
            draw(assertInstanceOf(ChatLayout.class, lines.get(1)), boxes);
            assertEquals(1, pills(boxes).size(), liked.getString());
            GuiMessage original = new GuiMessage(0, line, null, null);
            List<GuiMessage> messages = new ArrayList<>(List.of(original));
            new LocalChat().tag(messages, "id", "Ally", body, 0);
            assertNotSame(original, messages.getFirst(), line.getString());
        }
    }

    private static void assertHead(FormattedCharSequence line, Component message) throws Exception {
        ChatLayout layout = assertInstanceOf(ChatLayout.class, line, message.getString());
        draw(layout);
        int head = text(layout).contains("[ATM10]") ? 11 : 0;
        assertEquals(name, layout.styleAt(SPLITTER, head), message.getString());
        assertEquals(name, layout.styleAt(SPLITTER, head + 10), message.getString());
    }

    private static void playOnMons() {
        RankBadges.Badge mons = badges(Component.literal("[Mons]")).getFirst();
        ChatLayout.ownServer = () -> mons;
    }

    @Test
    void aLineFromTheOwnServerStartsWithItsLogoInFrontOfTheHead() throws Exception {
        useConfig(BADGES);
        playOnMons();
        ChatLayout line = line(Component.literal("<Ally> hi"));
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(sender(111, "Ally", " hi"), draw(line, boxes));
        assertEquals(List.of("100-108"), columns(boxes));
        show(ChatUrls.head("Ally"));
        assertEquals(sender(122, "Ally", " hi"), draw(line));
        assertEquals("<Ally> hi", text(line));
        useConfig(NO_BADGES);
        assertEquals(sender(111, "Ally", " hi"), draw(line(Component.literal("<Ally> hi"))));
    }

    @ParameterizedTest
    @CsvSource({"[ATM10] Ally: hi, atm10", "[Mons] Ally: hi, mons", "[Discord] Ally: hi, discord"})
    void aLineWithItsOwnServerLabelShowsOnlyThatLogo(String text, String icon) throws Exception {
        useConfig(BADGES);
        playOnMons();
        RankBadges.online = "Ally"::equals;
        Component message = Component.literal(text);
        assertEquals(icon, badges(message).getFirst().icon());
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(List.of("111 Ally: hi", "end 159"), draw(line(message), boxes));
        assertEquals(List.of("100-108"), columns(boxes));
    }

    @Test
    void outsideTheVanillaFormatOnlyAListedPlayerGetsTheOwnLogo() throws Exception {
        useConfig(BADGES);
        playOnMons();
        Component message = Component.literal("[Owner] Ally: hi");
        List<ChatReply.Box> boxes = new ArrayList<>();
        draw(line(message), boxes);
        assertBadges(message, leading(100, message), boxes);
        RankBadges.online = "Ally"::equals;
        boxes.clear();
        draw(line(message), boxes);
        assertBadges(message, runs(List.of("100-108"), leading(111, message)), boxes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"&#FFFF55✦&r " + OWNER + "&r ", OWNER + "&r &#FFFF55✦&r ", "&8[ATM10]&r &#FFFF55✦&r " + OWNER + "&r "})
    void anEarnedBadgeStandsBetweenTheRankAndTheNameInItsOwnColor(String labels) throws Exception {
        useConfig(BADGES);
        Component message = Component.empty().append(ColoredText.parse(labels)).append("Ally: hi");
        ChatLayout line = line(message);
        List<ChatReply.Box> boxes = new ArrayList<>();
        int badge = 100 + widths(message).stream().mapToInt(width -> width + 3).sum();
        assertEquals(List.of((badge + 10) + " Ally: hi", "end " + (badge + 58)), draw(line, boxes));
        assertEquals(runs(leading(100, message), List.of(badge + "-" + (badge + 8))), columns(boxes));
        List<ChatReply.Box> expected = new ArrayList<>();
        CosmeticBadges.paint((left, top, right, bottom, color) -> expected.add(new ChatReply.Box(left, top, right, bottom, color)),
                '✦', 0xFFFF55, badge, 0, 255);
        assertTrue(boxes.containsAll(expected), boxes.toString());
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(line));
    }

    @ParameterizedTest
    @ValueSource(strings = {"<♞ Ally> hi", "<✦12 Ally> hi", "<✦ 12 Ally> hi", "<Ally> hi ✦ all"})
    void otherGlyphsStayInTheTextFont(String text) throws Exception {
        useConfig(BADGES);
        ChatLayout line = line(Component.literal(text));
        List<ChatReply.Box> boxes = new ArrayList<>();
        draw(line, boxes);
        assertEquals(List.of(), boxes);
        // Only the opening bracket goes away.
        assertEquals((text.length() - 1) * CHAR, line.width(SPLITTER));
    }

    @Test
    void theLogoTheHeadAndTheEarnedBadgeNeverOverflow() throws Exception {
        useConfig(BADGES);
        playOnMons();
        Component message = Component.literal("<").append(ColoredText.parse("&#FFD700♛&r " + MYTHIC + OWNER + "&r "))
                .append(Component.literal("Ally").withStyle(name)).append("> some words that have to wrap");
        String everything = message.getString().replace(" ", "");
        for (int width = 60; width <= 400; width++) {
            images().clear();
            List<String> before = texts(wrap(message, width));
            show(ChatUrls.head("Ally"));
            List<FormattedCharSequence> lines = wrap(message, width);
            assertEquals(before, texts(lines), "width " + width);
            assertEquals(everything, String.join("", before).replace(" ", ""), "width " + width);
            for (FormattedCharSequence line : lines) {
                assertFits(line, width);
            }
        }
    }

    @Test
    void aTitleNeedsItsColorButNotItsBadgeToMarkASender() throws Exception {
        show(ChatUrls.head("Steve"));
        assertEquals(List.of("111 Mythic Steve: hi", "end 207"), draw(line(ColoredText.parse(MYTHIC + "&fSteve&7: &fhi"))));
        useConfig(BADGES);
        assertFalse(wrap(Component.literal("Mythic Steve: hi"), WIDE).getFirst() instanceof ChatLayout);
    }

    @ParameterizedTest
    @CsvSource({"0, Steve", "6, Makena", "7, Kai", "8, Efe", "9, Olive"})
    void vanillaShowcaseSendersStandBehindTheirHeadAndBadges(int index, String player) throws Exception {
        useConfig(BADGES);
        show(ChatUrls.head(player));
        Component message = showcase().get(index);
        ChatLayout line = line(message);
        List<ChatReply.Box> boxes = new ArrayList<>();
        boolean crown = message.getString().contains("♛ ");
        int behind = 11 + widths(message).stream().mapToInt(width -> width + 3).sum();
        int text = behind + (crown ? 10 : 0);
        String body = message.getString().substring(message.getString().indexOf('>') + 1);
        assertEquals(sender(100 + text, player, body), draw(line, boxes));
        List<String> badge = crown ? List.of((100 + behind) + "-" + (108 + behind)) : List.of();
        assertEquals(runs(leading(111, message), badge), columns(boxes));
        List<Map.Entry<String, Style>> cells = cells(vanilla(message, WIDE).getFirst());
        assertEquals(cells, cells(line));
        int first = message.getString().indexOf(player);
        Style last = cells.get(first + player.length() - 1).getValue();
        assertEquals(last, line.styleAt(SPLITTER, 0));
        assertEquals(last, line.styleAt(SPLITTER, 10));
        assertEquals(cells.get(first).getValue(), line.styleAt(SPLITTER, text));
        assertEquals(last, line.styleAt(SPLITTER, text + player.length() * CHAR - 1));
    }

    @ParameterizedTest
    @CsvSource({"10, Milo, ★128", "11, Robin, ★57"})
    void serverShowcaseSendersStandBehindTheirLogoHeadLevelAndRank(int index, String player, String level) throws Exception {
        useConfig(BADGES);
        show(ChatUrls.head(player));
        Component message = showcase().get(index);
        List<Integer> widths = widths(message);
        int text = 122;
        int rank = text + (level.length() + 1) * CHAR;
        int name = rank + widths.get(1) + 3;
        String literal = message.getString().lines().findFirst().orElseThrow();
        String rest = literal.substring(literal.indexOf(player));
        List<ChatReply.Box> boxes = new ArrayList<>();
        ChatLayout line = assertInstanceOf(ChatLayout.class, wrap(message, WIDE).getFirst());
        assertEquals(List.of(text + " " + level + " ", name + " " + rest, "end " + (name + rest.length() * CHAR)), draw(line, boxes));
        assertBadges(message, runs(List.of("100-108"), drawn(rank, badges(message).get(1))), boxes);
    }

    @Test
    void discordShowcaseMessagesKeepTheirQuoteAndIndentTheirReactions() throws Exception {
        useConfig(BADGES);
        show(EMOTE);
        List<FormattedCharSequence> reply = wrap(showcase().get(12), WIDE);
        assertEquals(List.of("116 Where do I start?", "end 218"), draw(assertInstanceOf(ChatLayout.class, reply.getFirst())));
        assertEquals("111 Jamie: The wiki has a good guide", draw(assertInstanceOf(ChatLayout.class, reply.get(1))).getFirst());
        List<FormattedCharSequence> reactions = wrap(showcase().get(13), WIDE);
        assertEquals("111 Charlie: We beat the final boss!", draw(assertInstanceOf(ChatLayout.class, reactions.getFirst())).getFirst());
        List<ChatReply.Box> boxes = new ArrayList<>();
        int second = 106 + ChatReactions.width(SPLITTER, 12) + CHAR;
        int third = second + ChatReactions.width(SPLITTER, 3) + CHAR;
        int end = third + ChatReactions.width(SPLITTER, 1);
        assertEquals(List.of("118 12", (second + 12) + " 3", (third + 12) + " 1", "end " + end),
                draw(assertInstanceOf(ChatLayout.class, reactions.get(1)), boxes));
        assertEquals(List.of("106-" + (second - CHAR), second + "-" + (third - CHAR), third + "-" + end), pills(boxes));
    }

    @Test
    void theShowcaseNeverOverflowsOrMovesItsLineBreaks() throws Exception {
        useConfig(BADGES);
        for (Component message : showcase()) {
            String everything = message.getString().replaceAll("\\s", "");
            for (int width = 60; width <= 400; width++) {
                images().clear();
                List<String> before = texts(wrap(message, width));
                assertEquals(everything, String.join("", before).replace(" ", ""), "width " + width);
                for (String player : List.of("Steve", "Alex", "Noor", "Sunny", "Ari", "Zuri", "Makena", "Kai", "Efe", "Olive", "Milo", "Robin")) {
                    show(ChatUrls.head(player));
                }
                show(EMOTE);
                List<FormattedCharSequence> lines = wrap(message, width);
                assertEquals(before, texts(lines), "width " + width);
                for (FormattedCharSequence line : lines) {
                    assertFits(line, width);
                }
            }
        }
    }

    @Test
    void badgesHeadsAndEmotesStayAlignedWithTheirClicks() throws Exception {
        useConfig(BADGES);
        show(ChatUrls.head("Ally"));
        show(EMOTE);
        Component message = ranked("hi ").append(Component.literal(":lul:").withStyle(LAUGH))
                .append(" ").append(Component.literal("[VIP]").withStyle(RANK)).append(" yo");
        ChatLayout line = line(message);
        assertEquals(cells(vanilla(message, WIDE).getFirst()), cells(line));
        int owner = widths(message).getFirst();
        int ally = owner + 14;
        int emote = ally + 9 * CHAR;
        int vip = emote + 10 + CHAR;
        int rest = vip + widths(message).get(1);
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(List.of((100 + ally) + " Ally: hi ", (110 + emote) + "  ", (100 + rest) + "  yo", "end " + (118 + rest)), draw(line, boxes));
        assertBadges(message, runs(drawn(111, badges(message).getFirst()), drawn(100 + vip, badges(message).get(1))), boxes);
        assertEquals(rest + 18, line.width(SPLITTER));
        for (int x = 0; x < 11; x++) {
            assertEquals(name, line.styleAt(SPLITTER, x), "x " + x);
        }
        assertEquals(RANK.getClickEvent(), line.styleAt(SPLITTER, 11).getClickEvent());
        assertEquals(RANK.getClickEvent(), line.styleAt(SPLITTER, owner + 10).getClickEvent());
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, ally - 1));
        assertEquals(name, line.styleAt(SPLITTER, ally));
        assertEquals(name, line.styleAt(SPLITTER, ally + 23));
        assertEquals(BODY, line.styleAt(SPLITTER, emote - 1));
        for (int x = emote; x < emote + 10; x++) {
            assertEquals(LAUGH, line.styleAt(SPLITTER, x), "x " + x);
        }
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, vip - 1));
        for (int x = vip; x < rest; x++) {
            assertEquals(RANK, line.styleAt(SPLITTER, x), "x " + x);
        }
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, rest));
        assertNull(line.styleAt(SPLITTER, rest + 18));
    }

    @Test
    void aDiscordAvatarStandsBehindTheLogo() throws Exception {
        useConfig(BADGES);
        show(AVATAR);
        ChatLayout line = line(discord("hi"));
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(List.of("122 Ally: hi", "end 170"), draw(line, boxes));
        assertBadges(discord("hi"), List.of("100-108"), boxes);
        assertEquals("[Discord] Ally: hi", text(line));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 0));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 10));
        assertEquals(name, line.styleAt(SPLITTER, 11));
        assertEquals(name, line.styleAt(SPLITTER, 21));
        assertEquals(name, line.styleAt(SPLITTER, 22));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theHeadIsOnlyDrawnOnTheFirstLineOfItsSender(boolean badges) throws Exception {
        useConfig(badges ? BADGES : NO_BADGES);
        Component message = reply("  ┌─ Reply: ", "where do I start", "the wiki has a good guide for that")
                .append("\n  └─ Reactions: :lul: 3, :lul: 45");
        for (int width = 60; width <= 400; width++) {
            images().clear();
            show(EMOTE);
            List<FormattedCharSequence> lines = wrap(message, width);
            List<Integer> expected = new ArrayList<>();
            for (FormattedCharSequence line : lines) {
                expected.add(drawnWidth(line) + (text(line).startsWith("[") ? 11 : 0));
            }
            show(AVATAR);
            List<Integer> widths = new ArrayList<>();
            for (FormattedCharSequence line : lines) {
                widths.add(drawnWidth(line));
            }
            assertEquals(expected, widths, "width " + width);
            assertEquals(1, texts(lines).stream().filter(line -> line.startsWith("[")).count(), "width " + width);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aHeadStandsInFrontOfAClock(boolean badges) throws Exception {
        useConfig(badges ? BADGES : NO_BADGES);
        show(AVATAR);
        ChatLayout line = line(Component.literal("[12:34] ").append(discord("hi")));
        int head = badges ? 11 : 0;
        assertTrue(draw(line).getFirst().startsWith((111 + head) + " [12:34] "));
        assertEquals(name, line.styleAt(SPLITTER, head));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, head + 11));
    }

    @Test
    void aHeadStaysAtTheLeftEdgeOfARightToLeftMessage() throws Exception {
        show(ChatUrls.head("Ally"));
        ChatLayout line = line(Component.literal("[\u05e9\u05e8\u05ea] ").append(Component.literal("Ally").withStyle(name))
                .append(": \u05e9\u05dc\u05d5\u05dd"));
        String visual = "\u05dd\u05d5\u05dc\u05e9 :Ally [\u05ea\u05e8\u05e9]";
        assertEquals(List.of("111 " + visual, "end 207"), draw(line));
        assertEquals(name, line.styleAt(SPLITTER, 0));
        assertEquals(name, line.styleAt(SPLITTER, 10));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 11));
        assertEquals(name, line.styleAt(SPLITTER, 11 + 6 * CHAR));
    }

    @Test
    void aBadgeAtTheStartOfASenderNameStandsBehindItsHead() throws Exception {
        useConfig(BADGES);
        Component message = Component.literal("[Discord] ")
                .append(Component.literal("[Owner]").withStyle(RANK))
                .append(Component.literal(" Ally").withStyle(name))
                .append(": ")
                .append(Component.literal("hi").withStyle(BODY));
        ChatLayout line = line(message);
        assertEquals("[Discord] [Owner] Ally: hi", text(line));
        int owner = widths(message).get(1);
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(List.of((114 + owner) + " Ally: hi", "end " + (162 + owner)), draw(line, boxes));
        assertBadges(message, runs(List.of("100-108"), drawn(111, badges(message).get(1))), boxes);
        show(AVATAR);
        boxes.clear();
        assertEquals(List.of((125 + owner) + " Ally: hi", "end " + (173 + owner)), draw(line, boxes));
        assertBadges(message, runs(List.of("100-108"), drawn(122, badges(message).get(1))), boxes);
        assertEquals(73 + owner, line.width(SPLITTER));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 0));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 10));
        assertEquals(name, line.styleAt(SPLITTER, 11));
        assertEquals(name, line.styleAt(SPLITTER, 21));
        for (int x = 22; x < 22 + owner; x++) {
            assertEquals(RANK, line.styleAt(SPLITTER, x), "x " + x);
        }
        assertEquals(name, line.styleAt(SPLITTER, 22 + owner));
        assertEquals(name, line.styleAt(SPLITTER, 48 + owner));
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 49 + owner));
        assertNull(line.styleAt(SPLITTER, 73 + owner));
    }

    @Test
    void aQuotedRankStaysMutedTextAndTheBodyGetsItsBadge() throws Exception {
        useConfig(BADGES);
        List<FormattedCharSequence> lines = wrap(reply("↳ ", "Bob: [Owner] hey", "[Admin] yo"), WIDE);
        assertEquals(List.of("↳ Bob: [Owner] hey", "[Discord] Ally: [Admin] yo"), texts(lines));
        ChatLayout quote = assertInstanceOf(ChatLayout.class, lines.getFirst());
        List<ChatReply.Box> boxes = new ArrayList<>();
        assertEquals(List.of("116 Bob: [Owner] hey", "end 212"), draw(quote, boxes));
        assertEquals(ChatReply.connector(100, 0, 16, SPACING), boxes);
        for (int x = 16; x < 112; x++) {
            assertEquals(QUOTE.withColor(MUTED), quote.styleAt(SPLITTER, x), "x " + x);
        }
        ChatLayout body = assertInstanceOf(ChatLayout.class, lines.get(1));
        boxes.clear();
        int end = 147 + widths(Component.literal("[Admin]")).getFirst();
        assertEquals(List.of("111 Ally: ", end + "  yo", "end " + (end + 18)), draw(body, boxes));
        assertBadges(Component.literal("[Admin]"), runs(List.of("100-108"), drawn(147, badges(Component.literal("[Admin]")).getFirst())), boxes);
        assertEquals(Style.EMPTY, body.styleAt(SPLITTER, 46));
        assertEquals(BODY, body.styleAt(SPLITTER, 47));
        assertEquals(BODY, body.styleAt(SPLITTER, end - 83));
        assertNull(body.styleAt(SPLITTER, end - 82));
    }

    @Test
    void aBadgeMovesToTheNextLineAsAWhole() throws Exception {
        useConfig(BADGES);
        Component message = Component.literal("hello there ").append(gradientOwner()).append(" yo");
        List<FormattedCharSequence> lines = wrap(message, 80);
        assertEquals(List.of("hello there", " [Owner] yo"), texts(lines));
        ChatLayout line = assertInstanceOf(ChatLayout.class, lines.get(1));
        List<ChatReply.Box> boxes = new ArrayList<>();
        int end = CHAR + widths(message).getFirst();
        assertEquals(List.of("100  ", (100 + end) + "  yo", "end " + (118 + end)), draw(line, boxes));
        assertBadges(message, drawn(106, badges(message).getFirst()), boxes);
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, 5));
        assertEquals(RANK.getClickEvent(), line.styleAt(SPLITTER, 6).getClickEvent());
        assertEquals(RANK.getClickEvent(), line.styleAt(SPLITTER, end - 1).getClickEvent());
        assertEquals(Style.EMPTY, line.styleAt(SPLITTER, end));
    }

    @Test
    void wrappingReservesABadgeThatIsWiderThanItsTag() throws Exception {
        useConfig(BADGES);
        StringSplitter narrow = new StringSplitter((codePoint, style) -> 1);
        Component message = Component.literal("[VIP] hi");
        int width = widths(message).getFirst() + 3;
        assertEquals(List.of("[VIP]", " hi"), texts(ChatLayout.wrap(message, width - 1, 9, narrow, true, text -> List.of())));
        List<FormattedCharSequence> lines = ChatLayout.wrap(message, width, 9, narrow, true, text -> List.of());
        assertEquals(List.of("[VIP] hi"), texts(lines));
        assertEquals(width, assertInstanceOf(ChatLayout.class, lines.getFirst()).width(narrow));
    }

    @Test
    void badgesNeverOverflowOrBreakAtAnyWidth() throws Exception {
        useConfig(BADGES);
        Component message = ranked("hi :lul: from [All The Mods 10] and :lul: [VIP] friends");
        String everything = message.getString().replace(" ", "");
        for (int width = 17 * CHAR; width <= 400; width++) {
            images().clear();
            List<String> before = texts(wrap(message, width));
            show(ChatUrls.head("Ally"));
            show(EMOTE);
            List<FormattedCharSequence> lines = wrap(message, width);
            assertEquals(before, texts(lines), "width " + width);
            assertEquals(everything, String.join("", before).replace(" ", ""), "width " + width);
            for (String tag : List.of("[Owner]", "[All The Mods 10]", "[VIP]")) {
                assertEquals(1, before.stream().filter(line -> line.contains(tag)).count(), tag + " width " + width);
            }
            for (FormattedCharSequence line : lines) {
                assertFits(line, width);
            }
        }
    }

    // Pixel positions are pinned to the Minecraft+ style, which keeps the original look.
    private static ChatConfig.Values legacy(boolean chatHeads, boolean rankBadges) {
        return new ChatConfig.Values(chatHeads, rankBadges, "", UiStyle.MINECRAFT_PLUS, true, true, true, true);
    }

    private static void useConfig(ChatConfig.Values values) throws Exception {
        field(ChatConfig.class, "values").set(null, values);
    }

    private static MutableComponent gradientOwner() {
        return Component.empty().withStyle(RANK).append(ColoredText.parse(OWNER));
    }

    private static MutableComponent ranked(String body) {
        return Component.empty().append(gradientOwner()).append(" ")
                .append(Component.literal("Ally").withStyle(name))
                .append(": ")
                .append(Component.literal(body).withStyle(BODY));
    }

    @SuppressWarnings("unchecked")
    private static List<Component> showcase() throws Exception {
        return ((List<String>) field(Showcase.class, "CHAT").get(null)).stream().<Component>map(ColoredText::parse).toList();
    }

    private static List<RankBadges.Badge> badges(Component message) {
        return RankBadges.find(message, 0, message.getString().length());
    }

    private static List<Integer> widths(Component message) {
        return badges(message).stream().map(RankBadges::width).toList();
    }

    /** The columns a badge at {@code x} covers: a rank casts a shadow one column wide. */
    private static List<String> drawn(int x, RankBadges.Badge badge) {
        int end = x + RankBadges.width(badge);
        if (badge.title() || badge.icon() != null) {
            return List.of(x + "-" + end);
        }
        return List.of(x + "-" + (end + 1));
    }

    @SafeVarargs
    private static List<String> runs(List<String>... badges) {
        return Stream.of(badges).flatMap(List::stream).toList();
    }

    /** The columns of the badges of a message that starts with all of them, the first one at {@code x}. */
    private static List<String> leading(int x, Component message) {
        List<String> columns = new ArrayList<>();
        int left = x;
        for (RankBadges.Badge badge : badges(message)) {
            columns.addAll(drawn(left, badge));
            left += RankBadges.width(badge) + 3;
        }
        return columns;
    }

    /** The columns of the badges of a line with a head, which stands between the logo of a server and the rest. */
    private static List<String> aroundHead(Component message) {
        List<String> columns = new ArrayList<>();
        int left = 100;
        boolean headed = false;
        for (RankBadges.Badge badge : badges(message)) {
            if (!headed && badge.icon() == null) {
                left += 11;
                headed = true;
            }
            columns.addAll(drawn(left, badge));
            left += RankBadges.width(badge) + 3;
        }
        return columns;
    }

    /** What is drawn from the name of a vanilla sender on. */
    private static List<String> sender(int x, String player, String body) {
        int colon = x + player.length() * CHAR;
        int text = colon + CHAR;
        return List.of(x + " " + player, colon + " :", text + " " + body, "end " + (text + body.length() * CHAR));
    }

    private static List<String> pills(List<ChatReply.Box> boxes) {
        return boxes.stream().filter(box -> box.bottom() - box.top() > 1).map(box -> box.left() + "-" + box.right()).toList();
    }

    private static void assertFits(FormattedCharSequence line, int width) throws Exception {
        ChatLayout layout = assertInstanceOf(ChatLayout.class, line);
        List<String> drawn = draw(layout);
        int end = layout.width(SPLITTER);
        assertEquals("end " + (100 + end), drawn.getLast(), "width " + width);
        // Vanilla indents continued lines by one space on top of the maximum.
        assertTrue(end <= width + CHAR, "width " + width);
        assertNull(layout.styleAt(SPLITTER, end), "width " + width);
        assertFalse(end > 0 && layout.styleAt(SPLITTER, end - 1) == null, "width " + width);
    }

    private static int drawnWidth(FormattedCharSequence line) throws Exception {
        ChatLayout layout = assertInstanceOf(ChatLayout.class, line);
        draw(layout);
        return layout.width(SPLITTER);
    }

    private static void assertBadges(Component message, List<String> expected, List<ChatReply.Box> boxes) {
        assertBadges(0, message, expected, boxes);
    }

    /** A title starts one pixel above its text line, a rank and a logo on it. */
    private static void assertBadges(int top, Component message, List<String> expected, List<ChatReply.Box> boxes) {
        assertEquals(expected, columns(boxes));
        assertEquals(top, boxes.stream().mapToInt(ChatReply.Box::top).min().orElseThrow());
        // The tails of a ribbon rank and their shadow reach one row further down than any other badge.
        boolean ribbon = badges(message).stream().anyMatch(badge -> !badge.title() && badge.shape() == RankBadges.Shape.RIBBON);
        assertEquals(ribbon ? 9 : 8, boxes.stream().mapToInt(ChatReply.Box::bottom).max().orElseThrow());
    }

    private static List<String> columns(List<ChatReply.Box> boxes) {
        TreeSet<Integer> columns = new TreeSet<>();
        boxes.forEach(box -> IntStream.range(box.left(), box.right()).forEach(columns::add));
        List<String> runs = new ArrayList<>();
        for (int column : columns) {
            if (!columns.contains(column - 1)) {
                int right = column;
                while (columns.contains(right)) {
                    right++;
                }
                runs.add(column + "-" + right);
            }
        }
        return runs;
    }

    private static MutableComponent reply(String marker, String quote, String body) {
        return Component.literal(marker).append(Component.literal(quote).withStyle(QUOTE)).append("\n").append(discord(body));
    }

    private static HoverEvent tooltip(String text) {
        return new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(text));
    }

    // As Better Discord Link puts a quote above a reply.
    private static MutableComponent quoted(HoverEvent quote) {
        return Component.empty().append(Component.literal("┌─ Reply: who?").withStyle(style -> style.withHoverEvent(quote))).append("\n");
    }

    private static MutableComponent discord(String body) {
        return Component.literal("[Discord] ")
                .append(Component.literal("Ally").withStyle(name))
                .append(": ")
                .append(Component.literal(body).withStyle(BODY));
    }

    private static ClickEvent open(String url) {
        return new ClickEvent(ClickEvent.Action.OPEN_URL, url);
    }

    private static List<InlineImageLine> imageLines(List<FormattedCharSequence> lines) {
        return lines.stream().filter(InlineImageLine.class::isInstance).map(InlineImageLine.class::cast).toList();
    }

    private static void assertPicture(List<FormattedCharSequence> lines, String url, int width, int height) {
        List<InlineImageLine> image = imageLines(lines);
        assertFalse(image.isEmpty());
        assertTrue(image.stream().allMatch(line -> line.width(SPLITTER) == width), "width " + image.getFirst().width(SPLITTER));
        assertEquals(height, image.getLast().to());
        assertEquals(open(url), image.getFirst().styleAt(SPLITTER, 0).getClickEvent());
        assertEquals("", linkText(lines, url));
    }

    private static String linkText(List<FormattedCharSequence> lines, String url) {
        StringBuilder linked = new StringBuilder();
        lines.forEach(line -> line.accept((index, style, codePoint) -> {
            if (open(url).equals(style.getClickEvent())) {
                linked.appendCodePoint(codePoint);
            }
            return true;
        }));
        return linked.toString();
    }

    private static ChatLayout line(Component message) {
        List<FormattedCharSequence> lines = wrap(message, WIDE);
        assertEquals(1, lines.size());
        return assertInstanceOf(ChatLayout.class, lines.getFirst());
    }

    private static List<FormattedCharSequence> wrap(Component message, int width) {
        return ChatLayout.wrap(message, width, 9, SPLITTER, true, text -> vanilla(text, width));
    }

    /** The lines after an image failed and the chat that showed it was laid out again. */
    private static List<FormattedCharSequence> wrapFailed(Component message, int width, String url) throws Exception {
        load(url, false, 1);
        drawAll(wrap(message, width));
        return wrap(message, width);
    }

    // Same as ComponentRenderUtils.wrapComponents, which needs a running client for its options.
    private static List<FormattedCharSequence> vanilla(FormattedText message, int width) {
        List<FormattedCharSequence> lines = new ArrayList<>();
        SPLITTER.splitLines(message, width, Style.EMPTY, (line, continued) -> {
            FormattedCharSequence visual = Language.getInstance().getVisualOrder(line);
            lines.add(continued ? FormattedCharSequence.composite(FormattedCharSequence.codepoint(' ', Style.EMPTY), visual) : visual);
        });
        return lines;
    }

    private static List<String> draw(ChatLayout line) throws Exception {
        return draw(line, new ArrayList<>());
    }

    private static MutableComponent marked(String text, String mark) {
        return Component.literal(text).withStyle(style -> style.withInsertion(mark));
    }

    private static MutableComponent sale() {
        return Component.empty().withStyle(RANK)
                .append(marked("+ ", "betterui:icon-instead:emerald"))
                .append("Sold ")
                .append(marked("Pearl", "betterui:icon:pearl"))
                .append(" for ")
                .append(marked("180 coins", "betterui:icon:coin"));
    }

    private static List<String> draw(ChatLayout line, List<ChatReply.Box> boxes) throws Exception {
        Canvas canvas = canvas(boxes);
        List<String> drawn = new ArrayList<>();
        int end = line.draw(canvas, FONT, 100, 0, 255, (text, x) ->
                drawn.add((int) canvas.pose.last().pose().transformPosition(x, 0, 0, new Vector3f()).x + " " + text(text)));
        drawn.add("end " + end);
        return drawn;
    }

    private static Canvas canvas(List<ChatReply.Box> boxes) throws Exception {
        Canvas canvas = (Canvas) allocator.allocateInstance(Canvas.class);
        canvas.boxes = boxes;
        canvas.pose = new PoseStack();
        return canvas;
    }

    private static void drawAll(List<FormattedCharSequence> lines) throws Exception {
        Canvas canvas = canvas(new ArrayList<>());
        for (FormattedCharSequence line : lines) {
            if (line instanceof ChatLine own) {
                own.draw(canvas, FONT, 100, 0, 255, (text, x) -> { });
            }
        }
    }

    private static List<String> texts(List<FormattedCharSequence> lines) {
        return lines.stream().map(ChatLayoutTest::text).toList();
    }

    private static String text(FormattedCharSequence line) {
        StringBuilder text = new StringBuilder();
        line.accept((index, style, codePoint) -> {
            text.appendCodePoint(codePoint);
            return true;
        });
        return text.toString();
    }

    private static List<Map.Entry<String, Style>> cells(FormattedCharSequence line) {
        List<Map.Entry<String, Style>> cells = new ArrayList<>();
        line.accept((index, style, codePoint) -> cells.add(Map.entry(Character.toString(codePoint), style)));
        return cells;
    }

    private static void show(String url) throws Exception {
        show(url, 16, 16);
    }

    // A closed frame is laid out like any other but skips the GPU when drawn.
    private static void show(String url, int width, int height) throws Exception {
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

    private static void load(String url, boolean loading, int failures) throws Exception {
        Object entry = entry(url);
        field(entry.getClass(), "loading").set(entry, loading);
        field(entry.getClass(), "failures").set(entry, failures);
        field(entry.getClass(), "retryAt").set(entry, Long.MAX_VALUE);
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

    // Made without its constructor, which needs a running client.
    private static final class Canvas extends GuiGraphics {
        private List<ChatReply.Box> boxes;
        private PoseStack pose;

        private Canvas() {
            super(null, null);
        }

        @Override
        public void fill(int left, int top, int right, int bottom, int color) {
            boxes.add(new ChatReply.Box(left, top, right, bottom, color));
        }

        @Override
        public PoseStack pose() {
            return pose;
        }

        @Override
        public MultiBufferSource.BufferSource bufferSource() {
            return new Quads(boxes);
        }

        // The shadow of a name on a plate.
        @Override
        public int drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
            return 0;
        }

        // Only the glint over a gradient name draws like this, and whether it shows depends on the clock.
        @Override
        public void enableScissor(int minX, int minY, int maxX, int maxY) {
        }

        @Override
        public void disableScissor() {
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
            return 0;
        }

        @Override
        public void flush() {
        }
    }

    /** Records every four vertices as one box instead of uploading them. */
    private static final class Quads extends MultiBufferSource.BufferSource implements VertexConsumer {
        private final List<ChatReply.Box> boxes;
        private final List<float[]> corners = new ArrayList<>();

        private Quads(List<ChatReply.Box> boxes) {
            super(null, null);
            this.boxes = boxes;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return this;
        }

        @Override
        public void endLastBatch() {
        }

        @Override
        public void endBatch() {
        }

        @Override
        public void endBatch(RenderType type) {
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            corners.add(new float[] {x, y});
            if (corners.size() == 4) {
                boxes.add(new ChatReply.Box(bound(0, false), bound(1, false), bound(0, true), bound(1, true), 0));
                corners.clear();
            }
            return this;
        }

        private int bound(int axis, boolean upper) {
            var values = corners.stream().mapToDouble(corner -> corner[axis]);
            return (int) (upper ? Math.ceil(values.max().orElseThrow()) : Math.floor(values.min().orElseThrow()));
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
