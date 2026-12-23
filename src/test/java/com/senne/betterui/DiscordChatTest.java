package com.senne.betterui;

import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscordChatTest {
    private static final String ID = "1318000000000000123";
    private static final String URL = "https://example.com/page";
    private static final MessageSignature SIGNATURE = new MessageSignature(new byte[MessageSignature.BYTES]);
    private static final GuiMessageTag TAG = GuiMessageTag.chatNotSecure();
    private static final Style PLAYER = Style.EMPTY.withInsertion("Ally")
            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tell Ally "));
    private static final Style NAME = Style.EMPTY.withColor(ChatFormatting.RED)
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Ally")));
    private static final Style LINK = Style.EMPTY.withColor(ChatFormatting.AQUA).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, URL));
    private static final Style FILE = Style.EMPTY.withColor(ChatFormatting.AQUA)
            .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, "https://example.com/cat.png"));

    private final LocalChat local = new LocalChat();
    private final List<GuiMessage> received = new ArrayList<>();
    private int tick = 1000;

    /** A part of a message as the chat shows it. */
    private record Run(String text, Style style) {
    }

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void anEditReplacesTheBodyAndNothingElse() {
        Component before = reply(ID, white("old text"));
        List<GuiMessage> chat = chat(before);
        assertTrue(DiscordChat.edit(chat, ID, white("new text")));
        assertEquals("  ┌─ Reply: hello\n[Discord] Ally: new text (edited) [cat.png]", text(chat));
        List<Run> old = runs(before);
        List<Run> now = runs(chat.getFirst().content());
        assertEquals(old.subList(0, 5), now.subList(0, 5));
        assertEquals(old.subList(6, old.size()), now.subList(7, now.size()));
    }

    @Test
    void anUpdateKeepsTheTimeSignatureAndTag() {
        GuiMessageTag tag = GuiMessageTag.system();
        List<GuiMessage> chat = new ArrayList<>(List.of(new GuiMessage(4321, discord(ID, white("old")), SIGNATURE, tag)));
        assertTrue(DiscordChat.edit(chat, ID, white("new")));
        assertTrue(DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1)));
        GuiMessage message = chat.getFirst();
        assertEquals(4321, message.addedTime());
        assertSame(SIGNATURE, message.signature());
        assertSame(tag, message.tag());
    }

    @Test
    void theEditedLabelIsGrayAndItalicAndTheNewBodyKeepsItsLinks() {
        List<GuiMessage> chat = chat(discord(ID, white("old")));
        DiscordChat.edit(chat, ID, Component.empty().append(white("see ")).append(Component.literal(URL).withStyle(LINK)));
        List<Run> runs = runs(chat.getFirst().content());
        String marker = DiscordChat.MARKER + ID;
        assertEquals(List.of(
                new Run("see ", Style.EMPTY.withColor(ChatFormatting.WHITE).withInsertion(marker)),
                new Run(URL, LINK.withInsertion(marker)),
                new Run(" (edited)", Style.EMPTY.withColor(ChatFormatting.GRAY).withItalic(true).withInsertion(marker))),
                runs.subList(3, 6));
    }

    @Test
    void editingAgainReplacesTheEarlierEditAndItsLabel() {
        List<GuiMessage> chat = chat(discord(ID, white("one")));
        assertTrue(DiscordChat.edit(chat, ID, white("two")));
        assertTrue(DiscordChat.edit(chat, ID, white("three")));
        assertEquals("[Discord] Ally: three (edited) [cat.png]", text(chat));
    }

    @Test
    void reactionsGoOnTheirOwnLineBelowTheMessage() {
        List<GuiMessage> chat = chat(discord(ID, white("hi")));
        assertTrue(DiscordChat.reactions(chat, ID, List.of(":lul:", "👍", "<:kek:42>"), List.of(3, 1, 12)));
        assertEquals("[Discord] Ally: hi [cat.png]\nReactions: :lul: 3, 👍 1, <:kek:42> 12", text(chat));
        assertEquals(1, chat.size());
    }

    @Test
    void theReactionLineIsOneThatChatReactionsReads() {
        List<GuiMessage> chat = chat(reply(ID, white("hi")));
        DiscordChat.edit(chat, ID, white("changed"));
        DiscordChat.reactions(chat, ID, List.of(":lul:", ":kek:"), List.of(3, 12));
        List<ChatReactions.Reaction> read = ChatReactions.parse(text(chat));
        assertEquals(List.of("lul", "kek"), read.stream().map(ChatReactions.Reaction::emote).toList());
        assertEquals(List.of(3, 12), read.stream().map(ChatReactions.Reaction::count).toList());
    }

    @Test
    void newReactionsReplaceTheEarlierOnes() {
        List<GuiMessage> chat = chat(discord(ID, white("hi")));
        DiscordChat.reactions(chat, ID, List.of(":lul:", ":kek:"), List.of(1, 1));
        assertTrue(DiscordChat.reactions(chat, ID, List.of(":kek:"), List.of(2)));
        assertEquals("[Discord] Ally: hi [cat.png]\nReactions: :kek: 2", text(chat));
    }

    @Test
    void removingTheLastReactionLeavesTheMessageAsItWas() {
        Component before = discord(ID, white("hi"));
        List<GuiMessage> chat = chat(before);
        for (int round = 0; round < 3; round++) {
            assertTrue(DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1)));
            assertTrue(DiscordChat.reactions(chat, ID, List.of(), List.of()));
            assertEquals(before, chat.getFirst().content());
        }
    }

    @Test
    void reactionsWithoutAnyoneAreNotShown() {
        List<GuiMessage> chat = chat(discord(ID, white("hi")));
        assertTrue(DiscordChat.reactions(chat, ID, List.of(":lul:", ":kek:"), List.of(0, 2)));
        assertEquals("[Discord] Ally: hi [cat.png]\nReactions: :kek: 2", text(chat));
        assertTrue(DiscordChat.reactions(chat, ID, List.of(":kek:"), List.of(0)));
        assertEquals("[Discord] Ally: hi [cat.png]", text(chat));
    }

    @Test
    void editsAndReactionsKeepEachOtherInAnyOrder() {
        List<GuiMessage> chat = chat(discord(ID, white("one")));
        DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1));
        DiscordChat.edit(chat, ID, white("two"));
        assertEquals("[Discord] Ally: two (edited) [cat.png]\nReactions: :lul: 1", text(chat));
        DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(2));
        assertEquals("[Discord] Ally: two (edited) [cat.png]\nReactions: :lul: 2", text(chat));
        DiscordChat.edit(chat, ID, white("three"));
        assertEquals("[Discord] Ally: three (edited) [cat.png]\nReactions: :lul: 2", text(chat));
        DiscordChat.reactions(chat, ID, List.of(), List.of());
        assertEquals("[Discord] Ally: three (edited) [cat.png]", text(chat));
    }

    @Test
    void onlyTheMessageWithExactlyThatIdChanges() {
        Component unmarked = Component.literal("[Discord] Ally: same [cat.png]");
        List<GuiMessage> chat = chat(discord("1234", white("same")), discord("123", white("same")), unmarked, discord("12", white("same")));
        List<GuiMessage> before = List.copyOf(chat);
        assertTrue(DiscordChat.edit(chat, "123", white("new")));
        assertTrue(DiscordChat.reactions(chat, "123", List.of(":lul:"), List.of(1)));
        assertEquals("[Discord] Ally: new (edited) [cat.png]\nReactions: :lul: 1", chat.get(1).content().getString());
        for (int other : new int[] {0, 2, 3}) {
            assertSame(before.get(other), chat.get(other));
        }
    }

    @Test
    void everyCopyOfTheMessageChanges() {
        List<GuiMessage> chat = chat(discord(ID, white("hi")), Component.literal("between"), discord(ID, white("hi")));
        assertTrue(DiscordChat.edit(chat, ID, white("new")));
        assertEquals(List.of("[Discord] Ally: new (edited) [cat.png]", "between", "[Discord] Ally: new (edited) [cat.png]"),
                chat.stream().map(message -> message.content().getString()).toList());
    }

    @Test
    void updatesForAMessageThatLeftTheChatDoNothing() {
        List<GuiMessage> chat = chat(discord(ID, white("hi")));
        List<GuiMessage> before = List.copyOf(chat);
        assertFalse(DiscordChat.edit(chat, "404", white("new")));
        assertFalse(DiscordChat.reactions(chat, "404", List.of(":lul:"), List.of(1)));
        assertFalse(DiscordChat.edit(new ArrayList<>(), ID, white("new")));
        assertEquals(1, chat.size());
        assertSame(before.getFirst(), chat.getFirst());
    }

    @Test
    void anUpdateThatChangesNothingKeepsTheMessage() {
        List<GuiMessage> chat = chat(discord(ID, white("hi")));
        GuiMessage original = chat.getFirst();
        assertFalse(DiscordChat.reactions(chat, ID, List.of(), List.of()));
        assertSame(original, chat.getFirst());
        DiscordChat.edit(chat, ID, white("new"));
        DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1));
        GuiMessage updated = chat.getFirst();
        assertFalse(DiscordChat.edit(chat, ID, white("new")));
        assertFalse(DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1)));
        assertSame(updated, chat.getFirst());
    }

    @Test
    void everyEmojiNeedsACount() {
        List<GuiMessage> chat = chat(discord(ID, white("hi")));
        GuiMessage original = chat.getFirst();
        assertThrows(IllegalArgumentException.class, () -> DiscordChat.reactions(chat, ID, List.of(":lul:", ":kek:"), List.of(1)));
        assertThrows(IllegalArgumentException.class, () -> DiscordChat.reactions(chat, ID, List.of(), List.of(1)));
        assertSame(original, chat.getFirst());
    }

    @Test
    void theReceivedComponentIsNotModified() {
        Component received = reply(ID, white("hi"));
        List<GuiMessage> chat = chat(received);
        DiscordChat.edit(chat, ID, white("new"));
        DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1));
        assertEquals(reply(ID, white("hi")), received);
    }

    static Stream<UnaryOperator<Component>> transforms() {
        return Stream.of(
                message -> message,
                message -> Component.literal("[12:34] ").withStyle(ChatFormatting.GRAY).append(message),
                message -> Component.empty().append(Component.literal("[12:34] ")).append(Component.empty().append(message)),
                message -> Component.translatableWithFallback("test.stamped", "[12:34] %s", message),
                message -> Component.empty().append(Component.translatableWithFallback("test.nested", "[12:34] %s%s", message, 1).append("!")),
                message -> flat(Component.literal("[12:34] "), message),
                message -> flat(Component.empty(), message));
    }

    @ParameterizedTest
    @MethodSource("transforms")
    void findsTheBodyInMessagesThatOtherModsRebuilt(UnaryOperator<Component> transform) {
        Component body = Component.empty().append(white("see ")).append(Component.literal(URL).withStyle(LINK)).append(white(" now"));
        List<GuiMessage> chat = chat(transform.apply(reply(ID, body)));
        String before = text(chat);
        String edited = before.replace("see " + URL + " now", "new (edited)");
        assertTrue(DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1)));
        assertEquals(before + "\nReactions: :lul: 1", text(chat));
        assertTrue(DiscordChat.edit(chat, ID, white("new")));
        assertEquals(edited + "\nReactions: :lul: 1", text(chat));
        assertNull(runs(chat.getFirst().content()).stream().filter(run -> run.text.equals("new")).findFirst().orElseThrow().style.getClickEvent());
        assertTrue(DiscordChat.edit(chat, ID, white("newer")));
        assertTrue(DiscordChat.reactions(chat, ID, List.of(), List.of()));
        assertEquals(edited.replace("new (", "newer ("), text(chat));
    }

    @Test
    void reactionsThatOtherModsMovedAreStillReplaced() {
        List<GuiMessage> chat = chat(discord(ID, white("hi")));
        DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1));
        List<GuiMessage> moved = chat(Component.literal("[12:34] ").append(chat.getFirst().content()));
        assertTrue(DiscordChat.reactions(moved, ID, List.of(":lul:"), List.of(2)));
        assertEquals("[12:34] [Discord] Ally: hi [cat.png]\nReactions: :lul: 2", text(moved));
        assertTrue(DiscordChat.reactions(moved, ID, List.of(), List.of()));
        assertEquals("[12:34] [Discord] Ally: hi [cat.png]", text(moved));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aBodyWithoutTextIsFoundAfterItWasSent(boolean nbt) {
        Component sent = discord(ID, Component.empty());
        Component received = nbt
                ? ComponentSerialization.CODEC.parse(NbtOps.INSTANCE, ComponentSerialization.CODEC.encodeStart(NbtOps.INSTANCE, sent).getOrThrow()).getOrThrow()
                : ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, sent).getOrThrow()).getOrThrow();
        List<GuiMessage> chat = chat(received);
        assertTrue(DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1)));
        assertTrue(DiscordChat.edit(chat, ID, white("caption")));
        assertEquals("[Discord] Ally: caption (edited) [cat.png]\nReactions: :lul: 1", text(chat));
        assertTrue(DiscordChat.edit(chat, ID, Component.empty()));
        assertEquals("[Discord] Ally:  (edited) [cat.png]\nReactions: :lul: 1", text(chat));
    }

    // The chat is scrolled to a line of the message named there; lines are ordered from new to old.
    @ParameterizedTest
    @CsvSource({"0, one", "1, target", "2, two", "3, three"})
    void theBottomOfAScrolledChatStaysAtTheSameMessage(int scroll, String bottom) {
        List<GuiMessage> chat = chat(Component.literal("one"), discord(ID, white("target")), Component.literal("two"), Component.literal("three"));
        List<GuiMessage.Line> before = lines(chat);
        assertTrue(DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1)));
        List<GuiMessage.Line> reacted = lines(chat);
        assertEquals(before.size() + 1, reacted.size());
        int moved = InlineImages.scrollAfter(before, scroll, reacted);
        assertTrue(entry(reacted, moved).contains(bottom));
        DiscordChat.reactions(chat, ID, List.of(), List.of());
        assertEquals(scroll, InlineImages.scrollAfter(reacted, moved, lines(chat)));
    }

    @Test
    void aShiftClickNeverTypesTheMarker() {
        List<GuiMessage> chat = chat(discord(ID, Component.literal(URL).withStyle(LINK)));
        DiscordChat.reactions(chat, ID, List.of(":lul:"), List.of(1));
        List<Style> marked = runs(chat.getFirst().content()).stream().map(Run::style).filter(style -> style.getInsertion() != null).toList();
        assertEquals(2, marked.size());
        assertEquals(LINK, DiscordChat.withoutMarker(marked.getFirst()));
        assertEquals(Style.EMPTY, DiscordChat.withoutMarker(marked.getLast()));
        Style player = Style.EMPTY.withInsertion("Ally");
        assertSame(player, DiscordChat.withoutMarker(player));
        assertSame(NAME, DiscordChat.withoutMarker(NAME));
        assertNull(DiscordChat.withoutMarker(null));
    }

    static Stream<Component> publicChat() {
        Component name = Component.literal("Ally").withStyle(PLAYER);
        Component decorated = Component.empty().withStyle(PLAYER).append("★5 ").append(Component.literal("[Owner] ").withStyle(ChatFormatting.GOLD)).append(name);
        Component nickname = Component.literal("Queen").withStyle(PLAYER);
        Component ranked = Component.literal("[ATM10] ★5 [Owner] ").append(name).append(": ").append(white("gg wp"));
        Component title = Component.empty().append(Component.literal("Mythic").withStyle(ChatFormatting.GOLD)).append(" ").append(name).append(": gg wp");
        return Stream.concat(
                Stream.of(said(name, "gg wp"), said(decorated, "gg wp"), said(nickname, "gg wp")).flatMap(line -> transforms().map(change -> change.apply(line))),
                Stream.of(said("Ally", "gg wp"), said("[Owner] Ally", "gg wp"), ranked, title,
                        Component.literal("<Ally> gg wp"),
                        Component.literal("Ally: gg wp"),
                        Component.literal("[12:34] Ally: gg wp"),
                        Component.literal("[VIP] Ally » gg wp"),
                        Component.literal("[VIP] ").append(nickname).append(": gg wp")));
    }

    @ParameterizedTest
    @MethodSource("publicChat")
    void aLinkedMinecraftLineShowsItsReactionsAndIsNeverEdited(Component line) {
        for (boolean tagFirst : new boolean[] {true, false}) {
            local.clear();
            received.clear();
            if (tagFirst) {
                tag("a", "gg wp");
                arrive(line);
            } else {
                arrive(line);
                tag("a", "gg wp");
            }
            assertFalse(local.link(received, "a", ID));
            assertEquals(runs(line), runs(received.getFirst().content()));

            assertTrue(react(ID, 2));
            assertEquals(line.getString() + "\nReactions: :lul: 2", text(received));
            assertEquals(1, ChatReactions.parse(text(received)).size());
            assertTrue(react(ID, 3));
            assertEquals(line.getString() + "\nReactions: :lul: 3", text(received));
            GuiMessage reacted = received.getFirst();
            assertFalse(DiscordChat.edit(received, ID, white("changed on Discord")));
            assertSame(reacted, received.getFirst());
            assertTrue(local.reactions(received, ID, List.of(), List.of()));
            assertEquals(runs(line), runs(received.getFirst().content()));
        }
    }

    static Stream<Component> otherLines() {
        Component name = Component.literal("Ally").withStyle(PLAYER);
        Component bob = Component.literal("Bob").withStyle(style -> style.withInsertion("Bob"));
        Component impostor = Component.literal("Ally").withStyle(style -> style.withInsertion("Bob"));
        return Stream.of(
                said(name, "gg wp all"), said(name, "say gg wp"), said(name, "GG wp"), said(name, "Ally: gg wp"),
                said(bob, "gg wp"), said(bob, "Ally: gg wp"), said(bob, "<Ally> gg wp"), said(impostor, "gg wp"),
                said("Ally2", "gg wp"), said("xAlly", "gg wp"),
                Component.translatable("chat.type.emote", name, "gg wp"),
                Component.translatable("chat.type.announcement", name, "gg wp"),
                Component.translatable("chat.type.team.text", "Red", name, "gg wp"),
                Component.translatable("chat.type.team.sent", "Red", name, "gg wp"),
                Component.translatable("commands.message.display.incoming", name, "gg wp"),
                Component.translatable("commands.message.display.outgoing", name, "gg wp"),
                Component.translatable("multiplayer.player.joined", name),
                Component.literal("[VIP] ").append(impostor).append(": gg wp"),
                Component.literal("gg wp"),
                Component.literal("* Ally gg wp"),
                Component.literal("[Ally] gg wp"),
                Component.literal("Ally gg wp"),
                Component.literal("Ally whispers to you: gg wp"),
                Component.literal("You whisper to Ally: gg wp"),
                Component.literal("[Ally -> me] gg wp"),
                Component.literal("<Bob> Ally: gg wp"),
                Component.literal("Bob: Ally: gg wp"),
                Component.literal("[VIP] Bob: Ally: gg wp"),
                Component.literal("↳ Ally: gg wp"),
                Component.literal("[VIP] Ally2: gg wp"),
                Component.literal("[Discord] Ally: gg wp"),
                Component.literal("[DC] Ally: ").append(white("gg wp").withStyle(style -> style.withInsertion(DiscordChat.MARKER + "42"))));
    }

    @ParameterizedTest
    @MethodSource("otherLines")
    void linesThatAreNotThePublicChatOfThatPlayerStayUntouched(Component line) {
        tag("a", "gg wp");
        arrive(line);
        tag("b", "gg wp");
        local.link(received, "a", ID);
        local.link(received, "b", ID);
        react(ID, 1);
        assertSame(line, received.getFirst().content());
    }

    @Test
    void theLineTagLinkAndReactionsMayComeInAnyOrder() {
        List<Runnable> packets = List.of(() -> arrive(ally("gg")), () -> tag("a", "gg"), () -> local.link(received, "a", ID), () -> react(ID, 1));
        for (List<Runnable> order : permutations(packets)) {
            local.clear();
            received.clear();
            order.forEach(Runnable::run);
            assertEquals("<Ally> gg\nReactions: :lul: 1", text(received));
            react(ID, 2);
            assertEquals("<Ally> gg\nReactions: :lul: 2", text(received));
        }
    }

    // Letters are tags and dots are lines, in the order in which they arrive.
    @ParameterizedTest
    @ValueSource(strings = {"ab..", "a.b.", "..ab", ".ab.", ".a.b", "a..b"})
    void repeatedTextIsTaggedInOrder(String order) {
        for (char packet : order.toCharArray()) {
            if (packet == '.') {
                arrive(ally("gg"));
            } else {
                tag(String.valueOf(packet), "gg");
            }
        }
        local.link(received, "b", "2");
        local.link(received, "a", "1");
        react("1", 1);
        react("2", 2);
        assertEquals(List.of("<Ally> gg\nReactions: :lul: 2", "<Ally> gg\nReactions: :lul: 1"), shown());
    }

    @Test
    void theSameTextOfAnotherPlayerKeepsItsOwnReactions() {
        local.tag(received, "bob", "Bob", "gg", tick);
        tag("ally", "gg");
        arrive(ally("gg"));
        arrive(said("Bob", "gg"));
        local.link(received, "bob", "2");
        local.link(received, "ally", "1");
        react("1", 1);
        react("2", 2);
        assertEquals(List.of("<Bob> gg\nReactions: :lul: 2", "<Ally> gg\nReactions: :lul: 1"), shown());
    }

    @Test
    void aLineFromBeforeATaggedOneWasNotRelayed() {
        arrive(ally("gg"));
        arrive(ally("hi"));
        tag("a", "hi");
        tag("b", "gg");
        local.link(received, "b", ID);
        react(ID, 1);
        assertEquals(List.of("<Ally> hi", "<Ally> gg"), shown());
        arrive(ally("gg"));
        assertEquals(List.of("<Ally> gg\nReactions: :lul: 1", "<Ally> hi", "<Ally> gg"), shown());
    }

    @Test
    void repeatedPacketsDoNothing() {
        tag("a", "gg");
        tag("a", "gg");
        arrive(ally("gg"));
        tag("a", "gg");
        arrive(ally("gg"));
        local.link(received, "a", "1");
        local.link(received, "a", "1");
        GuiMessage linked = received.getLast();
        local.link(received, "a", "2");
        assertSame(linked, received.getLast());
        react("2", 2);
        react("1", 1);
        assertEquals(List.of("<Ally> gg", "<Ally> gg\nReactions: :lul: 1"), shown());
    }

    @Test
    void aMinecraftLineKeepsItsTimeSignatureTagAndComponent() {
        Component line = ally("gg");
        arrive(line);
        tag("a", "gg");
        local.link(received, "a", ID);
        react(ID, 1);
        GuiMessage message = received.getFirst();
        assertEquals(1000, message.addedTime());
        assertSame(SIGNATURE, message.signature());
        assertSame(TAG, message.tag());
        assertEquals(ally("gg"), line);
    }

    @Test
    void onlyReactionsNeedTheChatToBeLaidOutAgain() {
        arrive(ally("gg"));
        arrive(ally("hi"));
        assertFalse(local.tag(received, "a", "Ally", "gg", tick));
        assertFalse(local.link(received, "a", "1"));
        assertTrue(react("1", 1));
        react("2", 1);
        assertFalse(local.tag(received, "b", "Ally", "hi", tick));
        assertTrue(local.link(received, "b", "2"));
        arrive(ally("wp"));
        react("3", 1);
        local.link(received, "c", "3");
        assertTrue(local.tag(received, "c", "Ally", "wp", tick));
    }

    @ParameterizedTest
    @CsvSource({LocalChat.LATE + ", true", LocalChat.LATE + 1 + ", false"})
    void aTagWaitsForALimitedTime(int ticks, boolean found) {
        tag("a", "gg");
        local.link(received, "a", ID);
        react(ID, 1);
        tick += ticks;
        arrive(ally("gg"));
        assertEquals(found ? "<Ally> gg\nReactions: :lul: 1" : "<Ally> gg", text(received));
    }

    @ParameterizedTest
    @CsvSource({LocalChat.EARLY + ", true", LocalChat.EARLY + 1 + ", false"})
    void aTagOnlyFindsRecentLines(int ticks, boolean found) {
        arrive(ally("gg"));
        tick += ticks;
        tag("a", "gg");
        local.link(received, "a", ID);
        react(ID, 1);
        assertEquals(found ? "<Ally> gg\nReactions: :lul: 1" : "<Ally> gg", text(received));
    }

    @Test
    void onlyTheNewestTagsLinksAndReactionsAreKept() {
        for (int id = 0; id <= LocalChat.LIMIT; id++) {
            tag("tag" + id, "tagged " + id);
            local.link(received, "link" + id, "1" + id);
            react("1" + id, 1);
        }
        for (int id : new int[] {1, LocalChat.LIMIT, 0}) {
            arrive(ally("tagged " + id));
            arrive(ally("linked " + id));
            tag("link" + id, "linked " + id);
            local.link(received, "tag" + id, "5" + id);
            react("5" + id, 1);
        }
        arrive(ally("reacted 0"));
        tag("reacted0", "reacted 0");
        local.link(received, "reacted0", "10");
        assertEquals(List.of("reacted 0", "linked 0", "tagged 0",
                "linked 128\nReactions: :lul: 1", "tagged 128\nReactions: :lul: 1",
                "linked 1\nReactions: :lul: 1", "tagged 1\nReactions: :lul: 1"),
                shown().stream().map(line -> line.replace("<Ally> ", "")).toList());
    }

    @Test
    void clearingTheChatForgetsItsLinesButNotTheTagsThatStillWait() {
        arrive(ally("gg"));
        tag("a", "gg");
        tag("b", "hi");
        received.clear();
        local.link(received, "a", "1");
        assertFalse(react("1", 1));
        arrive(ally("gg"));
        arrive(ally("hi"));
        local.link(received, "b", "2");
        react("2", 2);
        assertEquals(List.of("<Ally> hi\nReactions: :lul: 2", "<Ally> gg"), shown());
    }

    private void arrive(Component line) {
        received.addFirst(local.arrive(new GuiMessage(tick, line, SIGNATURE, TAG)));
    }

    private void tag(String localId, String text) {
        local.tag(received, localId, "Ally", text, tick);
    }

    private boolean react(String discordId, int count) {
        return local.reactions(received, discordId, List.of(":lul:"), List.of(count));
    }

    private List<String> shown() {
        return received.stream().map(message -> message.content().getString()).toList();
    }

    private static Component ally(String text) {
        return said(Component.literal("Ally").withStyle(PLAYER), text);
    }

    // Like vanilla chat; a part without any style arrives as a plain string.
    private static Component said(Object name, String text) {
        return Component.translatable("chat.type.text", name, text);
    }

    private static List<List<Runnable>> permutations(List<Runnable> all) {
        if (all.isEmpty()) {
            return List.of(List.of());
        }
        List<List<Runnable>> orders = new ArrayList<>();
        for (Runnable first : all) {
            for (List<Runnable> rest : permutations(all.stream().filter(next -> next != first).toList())) {
                orders.add(Stream.concat(Stream.of(first), rest.stream()).toList());
            }
        }
        return orders;
    }

    // Like the message of Better-Discord-Link once the server marked its body.
    private static MutableComponent discord(String id, Component body) {
        return append(Component.empty(), id, body);
    }

    private static MutableComponent reply(String id, Component body) {
        return append(Component.empty().append(Component.literal("  ┌─ Reply: hello").withStyle(ChatFormatting.DARK_GRAY)).append("\n"), id, body);
    }

    private static MutableComponent append(MutableComponent line, String id, Component body) {
        return line.append(Component.literal("[Discord] ").withStyle(ChatFormatting.BLUE)).append(Component.literal("Ally").withStyle(NAME))
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                .append(body.copy().withStyle(style -> style.withInsertion(DiscordChat.MARKER + id)))
                .append(" ").append(Component.literal("[cat.png]").withStyle(FILE));
    }

    private static MutableComponent white(String text) {
        return Component.literal(text).withStyle(ChatFormatting.WHITE);
    }

    private static MutableComponent flat(MutableComponent start, Component message) {
        runs(message).forEach(run -> start.append(Component.literal(run.text).withStyle(run.style)));
        return start;
    }

    private static List<GuiMessage> chat(Component... newestFirst) {
        List<GuiMessage> chat = new ArrayList<>();
        for (Component content : newestFirst) {
            chat.add(new GuiMessage(100, content, null, null));
        }
        return chat;
    }

    private static String text(List<GuiMessage> chat) {
        return chat.getFirst().content().getString();
    }

    private static List<Run> runs(Component message) {
        List<Run> runs = new ArrayList<>();
        message.visit((style, text) -> {
            runs.add(new Run(text, style));
            return Optional.empty();
        }, Style.EMPTY);
        return runs;
    }

    private static List<GuiMessage.Line> lines(List<GuiMessage> chat) {
        List<GuiMessage.Line> lines = new ArrayList<>();
        for (GuiMessage message : chat) {
            List<String> rows = new ArrayList<>(message.content().getString().lines().toList());
            Collections.reverse(rows);
            for (int row = 0; row < rows.size(); row++) {
                lines.add(new GuiMessage.Line(100, FormattedCharSequence.forward(rows.get(row), Style.EMPTY), null, row == 0));
            }
        }
        return lines;
    }

    /** All text of the message that a line belongs to. */
    private static String entry(List<GuiMessage.Line> lines, int line) {
        int bottom = line;
        while (!lines.get(bottom).endOfEntry()) {
            bottom--;
        }
        StringBuilder text = new StringBuilder();
        for (int row = bottom; row < lines.size() && (row == bottom || !lines.get(row).endOfEntry()); row++) {
            lines.get(row).content().accept((index, style, codePoint) -> {
                text.appendCodePoint(codePoint);
                return true;
            });
        }
        return text.toString();
    }
}
