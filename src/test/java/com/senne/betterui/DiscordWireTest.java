package com.senne.betterui;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.GuiMessage;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs Discord messages and their updates from the server API through the real packet codecs into the client's chat. */
class DiscordWireTest {
    private static final String ID = "1318273645546372819";
    private static final String OTHER_ID = "18446744073709551615";
    private static final String LOCAL_ID = "0b6a9a52-6f0e-4c39-9d0a-3f1f5d1c7e42";
    private static final String URL = "https://example.org/page";
    private static final int MAX_LOCAL_ID = 64;
    private static final int MAX_SENDER = 64;
    private static final int MAX_CHAT = 256;

    private ServerPlayer player;
    private TestConnection connection;
    private List<GuiMessage> chat;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        connection = allocate(TestConnection.class);
        connection.sent = new ArrayList<>();
        player = allocate(ServerPlayer.class);
        player.connection = connection;
        chat = new ArrayList<>();
    }

    @Test
    void everySegmentOfALinkifiedBodyArrivesMarkedAndCanBeUpdated() {
        send(ID, linkified(), "cat.png");
        assertEquals("[Discord] Ally: see " + URL + " now [cat.png]", text(0));
        assertEquals(List.of("see ", URL, " now"), marked(0, ID));
        assertEquals(List.of(URL, "https://cdn.example.org/cat.png"), links(0));

        edit(ID, Component.empty().append(white("moved to ")).append(link(URL + "/2", URL + "/2")));
        react(ID, List.of("👍"), List.of(2));
        assertEquals("[Discord] Ally: moved to " + URL + "/2 (edited) [cat.png]\nReactions: 👍 2", text(0));
        assertEquals(List.of(URL + "/2", "https://cdn.example.org/cat.png"), links(0));

        edit(ID, white("done"));
        react(ID, List.of(), List.of());
        assertEquals("[Discord] Ally: done (edited) [cat.png]", text(0));
    }

    @Test
    void messagesThatLookTheSameAreUpdatedById() {
        send(ID, linkified(), "cat.png");
        send(OTHER_ID, linkified(), "cat.png");
        assertEquals(text(0), text(1));
        GuiMessage older = chat.get(1);

        edit(OTHER_ID, white("newer"));
        react(OTHER_ID, List.of("👍"), List.of(1));
        assertEquals("[Discord] Ally: newer (edited) [cat.png]\nReactions: 👍 1", text(0));
        assertSame(older, chat.get(1));

        GuiMessage newer = chat.get(0);
        edit(ID, white("older"));
        assertEquals("[Discord] Ally: older (edited) [cat.png]", text(1));
        assertSame(newer, chat.get(0));
    }

    @Test
    void aMessageWithOnlyAttachmentsCanBeUpdated() {
        send(ID, Component.empty(), "cat.png", "dog.png");
        assertEquals("[Discord] Ally:  [cat.png] [dog.png]", text(0));

        react(ID, List.of("👍"), List.of(1));
        edit(ID, white("caption"));
        assertEquals("[Discord] Ally: caption (edited) [cat.png] [dog.png]\nReactions: 👍 1", text(0));
        assertEquals(List.of("https://cdn.example.org/cat.png", "https://cdn.example.org/dog.png"), links(0));
    }

    @Test
    void localChatAndItsLinkArriveUnchanged() {
        DiscordBridge.sendLocalChat(player, LOCAL_ID, "Ally", "größe 🎉");
        Network.TagLocalChatPayload tag = assertInstanceOf(Network.TagLocalChatPayload.class, sentPayload());
        assertEquals(new Network.TagLocalChatPayload(LOCAL_ID, "Ally", "größe 🎉"),
                overTheWire(Network.TagLocalChatPayload.STREAM_CODEC, tag));

        DiscordBridge.sendLink(player, LOCAL_ID, OTHER_ID);
        Network.LinkChatMessagePayload link = assertInstanceOf(Network.LinkChatMessagePayload.class, sentPayload());
        assertEquals(new Network.LinkChatMessagePayload(LOCAL_ID, OTHER_ID),
                overTheWire(Network.LinkChatMessagePayload.STREAM_CODEC, link));
    }

    @Test
    void localChatAcceptsItsLimits() {
        Network.TagLocalChatPayload tag = new Network.TagLocalChatPayload(
                "x".repeat(MAX_LOCAL_ID), "漢".repeat(MAX_SENDER), "漢".repeat(MAX_CHAT));
        assertEquals(tag, overTheWire(Network.TagLocalChatPayload.STREAM_CODEC, tag));
        Network.LinkChatMessagePayload link = new Network.LinkChatMessagePayload("aZ09_-", "1");
        assertEquals(link, overTheWire(Network.LinkChatMessagePayload.STREAM_CODEC, link));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "a b", "a\n", "a:b", "é", "１"})
    void otherLocalIdsAreRejectedOnBothSides(String localId) {
        assertThrows(IllegalArgumentException.class, () -> new Network.TagLocalChatPayload(localId, "Ally", "hello"));
        assertThrows(IllegalArgumentException.class, () -> new Network.LinkChatMessagePayload(localId, ID));
        assertDecodeRejected(IllegalArgumentException.class, Network.TagLocalChatPayload.STREAM_CODEC, localId, "Ally", "hello");
        assertDecodeRejected(IllegalArgumentException.class, Network.LinkChatMessagePayload.STREAM_CODEC, localId, ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "012", "12a", "1\n", "١٢"})
    void linksRejectOtherDiscordIdsOnBothSides(String id) {
        assertThrows(IllegalArgumentException.class, () -> new Network.LinkChatMessagePayload(LOCAL_ID, id));
        assertDecodeRejected(IllegalArgumentException.class, Network.LinkChatMessagePayload.STREAM_CODEC, LOCAL_ID, id);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void blankLocalChatIsRejectedOnBothSides(String blank) {
        assertThrows(IllegalArgumentException.class, () -> new Network.TagLocalChatPayload(LOCAL_ID, blank, "hello"));
        assertThrows(IllegalArgumentException.class, () -> new Network.TagLocalChatPayload(LOCAL_ID, "Ally", blank));
        assertDecodeRejected(IllegalArgumentException.class, Network.TagLocalChatPayload.STREAM_CODEC, LOCAL_ID, blank, "hello");
        assertDecodeRejected(IllegalArgumentException.class, Network.TagLocalChatPayload.STREAM_CODEC, LOCAL_ID, "Ally", blank);
    }

    @Test
    void oversizedFieldsAreRejectedOnBothSides() {
        String localId = "x".repeat(MAX_LOCAL_ID + 1);
        String sender = "x".repeat(MAX_SENDER + 1);
        String text = "x".repeat(MAX_CHAT + 1);
        String discordId = "1".repeat(21);
        assertThrows(IllegalArgumentException.class, () -> new Network.TagLocalChatPayload(localId, "Ally", "hello"));
        assertThrows(IllegalArgumentException.class, () -> new Network.TagLocalChatPayload(LOCAL_ID, sender, "hello"));
        assertThrows(IllegalArgumentException.class, () -> new Network.TagLocalChatPayload(LOCAL_ID, "Ally", text));
        assertThrows(IllegalArgumentException.class, () -> new Network.LinkChatMessagePayload(localId, ID));
        assertThrows(IllegalArgumentException.class, () -> new Network.LinkChatMessagePayload(LOCAL_ID, discordId));

        assertDecodeRejected(DecoderException.class, Network.TagLocalChatPayload.STREAM_CODEC, localId, "Ally", "hello");
        assertDecodeRejected(DecoderException.class, Network.TagLocalChatPayload.STREAM_CODEC, LOCAL_ID, sender, "hello");
        assertDecodeRejected(DecoderException.class, Network.TagLocalChatPayload.STREAM_CODEC, LOCAL_ID, "Ally", text);
        assertDecodeRejected(DecoderException.class, Network.LinkChatMessagePayload.STREAM_CODEC, localId, ID);
        assertDecodeRejected(DecoderException.class, Network.LinkChatMessagePayload.STREAM_CODEC, LOCAL_ID, discordId);
    }

    private void send(String id, Component body, String... attachments) {
        MutableComponent line = Component.empty()
                .append(Component.literal("[Discord] ").withStyle(ChatFormatting.BLUE))
                .append(white("Ally"))
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                .append(body);
        for (String name : attachments) {
            line.append(Component.literal(" ")).append(link("[" + name + "]", "https://cdn.example.org/" + name));
        }
        assertTrue(DiscordBridge.sendChat(player, id, line, 3));
        ClientboundSystemChatPacket packet = assertInstanceOf(ClientboundSystemChatPacket.class, connection.sent.removeFirst());
        Component received = overTheWire(ClientboundSystemChatPacket.STREAM_CODEC, packet).content();
        chat.addFirst(new GuiMessage(100, received, null, null));
    }

    private void edit(String id, Component content) {
        DiscordBridge.sendEdit(player, id, content);
        Network.DiscordEditPayload sent = assertInstanceOf(Network.DiscordEditPayload.class, sentPayload());
        Network.DiscordEditPayload received = overTheWire(Network.DiscordEditPayload.STREAM_CODEC, sent);
        assertTrue(DiscordChat.edit(chat, received.messageId(), received.content()));
    }

    private void react(String id, List<String> emoji, List<Integer> counts) {
        DiscordBridge.sendReactions(player, id, emoji, counts);
        Network.DiscordReactionsPayload sent = assertInstanceOf(Network.DiscordReactionsPayload.class, sentPayload());
        Network.DiscordReactionsPayload received = overTheWire(Network.DiscordReactionsPayload.STREAM_CODEC, sent);
        assertTrue(DiscordChat.reactions(chat, received.messageId(), received.emoji(), received.counts()));
    }

    private CustomPacketPayload sentPayload() {
        return assertInstanceOf(ClientboundCustomPayloadPacket.class, connection.sent.removeFirst()).payload();
    }

    private static void assertDecodeRejected(Class<? extends RuntimeException> reason,
            StreamCodec<? super RegistryFriendlyByteBuf, ?> codec, String... fields) {
        RegistryFriendlyByteBuf buffer = buffer();
        for (String field : fields) {
            buffer.writeUtf(field);
        }
        assertThrows(reason, () -> codec.decode(buffer));
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
    }

    private static <T> T overTheWire(StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T value) {
        RegistryFriendlyByteBuf buffer = buffer();
        codec.encode(buffer, value);
        T received = codec.decode(buffer);
        assertEquals(0, buffer.readableBytes());
        return received;
    }

    private static Component linkified() {
        return Component.empty().append(white("see ")).append(link(URL, URL)).append(white(" now"));
    }

    private static Component white(String text) {
        return Component.literal(text).withStyle(ChatFormatting.WHITE);
    }

    private static Component link(String text, String url) {
        return Component.literal(text).withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Open link"))));
    }

    private String text(int index) {
        return chat.get(index).content().getString();
    }

    private List<String> marked(int index, String id) {
        List<String> found = new ArrayList<>();
        chat.get(index).content().visit((style, text) -> {
            if ((DiscordBridge.MARKER_PREFIX + id).equals(style.getInsertion())) {
                found.add(text);
            }
            return Optional.empty();
        }, Style.EMPTY);
        return found;
    }

    private List<String> links(int index) {
        List<String> found = new ArrayList<>();
        chat.get(index).content().visit((style, text) -> {
            if (style.getClickEvent() != null) {
                found.add(style.getClickEvent().getValue());
            }
            return Optional.empty();
        }, Style.EMPTY);
        return found;
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(((Unsafe) unsafe.get(null)).allocateInstance(type));
    }

    // Allocated without running constructors, which would need a live server.
    private static final class TestConnection extends ServerGamePacketListenerImpl {
        private List<Packet<?>> sent;

        private TestConnection() {
            super(null, null, null, null);
        }

        @Override
        public boolean hasChannel(CustomPacketPayload.Type<?> type) {
            return true;
        }

        @Override
        public void send(Packet<?> packet) {
            sent.add(packet);
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {
            sent.add(packet);
        }
    }
}
