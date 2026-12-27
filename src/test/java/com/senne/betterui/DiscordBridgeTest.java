package com.senne.betterui;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GuiMessage;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscordBridgeTest {
    private static final String ID = "1318273645546372819";
    private static final String MARKER = "betterui:discord:" + ID;
    private static final String LOCAL_ID = "0b6a9a52-6f0e-4c39-9d0a-3f1f5d1c7e42";
    private static final int BODY = 3;

    private static final Set<CustomPacketPayload.Type<?>> UPDATE_CHANNELS =
            Set.of(Network.DiscordEditPayload.TYPE, Network.DiscordReactionsPayload.TYPE);
    private static final Set<CustomPacketPayload.Type<?>> LINK_CHANNELS =
            Set.of(Network.TagLocalChatPayload.TYPE, Network.LinkChatMessagePayload.TYPE);

    private TestPlayer player;
    private TestConnection connection;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        connection = allocate(TestConnection.class);
        connection.channels = UPDATE_CHANNELS;
        connection.sent = new ArrayList<>();
        player = allocate(TestPlayer.class);
        player.chat = new ArrayList<>();
        player.connection = connection;
    }

    @Test
    void exposesTheSignaturesThatBetterDiscordLinkReflects() throws ReflectiveOperationException {
        assertTrue(Modifier.isPublic(DiscordBridge.class.getModifiers()));
        assertStatic(boolean.class, "sendChat", ServerPlayer.class, String.class, Component.class, int.class);
        assertStatic(void.class, "sendEdit", ServerPlayer.class, String.class, Component.class);
        assertStatic(void.class, "sendReactions", ServerPlayer.class, String.class, List.class, List.class);
        assertStatic(void.class, "sendLocalChat", ServerPlayer.class, String.class, String.class, String.class);
        assertStatic(void.class, "sendLink", ServerPlayer.class, String.class, String.class);
    }

    @Test
    void clientLooksForTheSameMarker() {
        assertEquals(DiscordChat.MARKER, DiscordBridge.MARKER_PREFIX);
    }

    @Test
    void chatMarksOnlyTheBody() {
        Component line = line();
        assertTrue(DiscordBridge.sendChat(player, ID, line, BODY));

        assertEquals(1, player.chat.size());
        Component sent = player.chat.getFirst();
        assertEquals(line.getString(), sent.getString());
        assertEquals(line.getStyle(), sent.getStyle());
        assertEquals(line.getSiblings().size(), sent.getSiblings().size());
        for (int i = 0; i < line.getSiblings().size(); i++) {
            Component original = line.getSiblings().get(i);
            Component sibling = sent.getSiblings().get(i);
            assertEquals(i == BODY ? MARKER : null, sibling.getStyle().getInsertion());
            assertEquals(original.getSiblings(), sibling.getSiblings());
            assertEquals(original.getStyle(), sibling.getStyle().withInsertion(null));
        }
        assertTrue(connection.sent.isEmpty());
    }

    @Test
    void chatMarkerReachesEverySegmentOfTheBody() {
        DiscordBridge.sendChat(player, ID, line(), BODY);

        List<String> marked = new ArrayList<>();
        player.chat.getFirst().visit((style, text) -> {
            if (MARKER.equals(style.getInsertion())) {
                marked.add(text);
            }
            return Optional.empty();
        }, Style.EMPTY);
        assertEquals(List.of("see ", "https://example.org"), marked);
    }

    @Test
    void chatLeavesTheOriginalLineAlone() {
        Component line = line();
        Component body = line.getSiblings().get(BODY);
        DiscordBridge.sendChat(player, ID, line, BODY);

        assertEquals(line(), line);
        assertSame(body, line.getSiblings().get(BODY));
        assertNull(body.getStyle().getInsertion());
    }

    @Test
    void chatIsLeftToTheCallerWithoutBothChannels() {
        for (Set<CustomPacketPayload.Type<?>> channels : incompleteChannels()) {
            connection.channels = channels;
            assertFalse(DiscordBridge.sendChat(player, ID, line(), BODY));
        }
        assertNothingSent();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 5, Integer.MAX_VALUE})
    void chatIsLeftToTheCallerWithoutABody(int bodyIndex) {
        assertFalse(DiscordBridge.sendChat(player, ID, line(), bodyIndex));
        assertNothingSent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "abc", "12 ", "123456789012345678901"})
    void nothingIsSentForAnInvalidId(String id) {
        assertFalse(DiscordBridge.sendChat(player, id, line(), BODY));
        DiscordBridge.sendEdit(player, id, Component.literal("new"));
        DiscordBridge.sendReactions(player, id, List.of("👍"), List.of(1));
        assertNothingSent();
    }

    @Test
    void editSendsAMarkedCopyAndNoChat() {
        MutableComponent content = Component.empty().append(Component.literal("new").withStyle(ChatFormatting.WHITE));
        DiscordBridge.sendEdit(player, ID, content);

        assertEquals(1, connection.sent.size());
        Network.DiscordEditPayload payload = (Network.DiscordEditPayload) connection.sent.getFirst();
        assertEquals(ID, payload.messageId());
        assertEquals(MARKER, payload.content().getStyle().getInsertion());
        assertEquals(content.getSiblings(), payload.content().getSiblings());
        assertNull(content.getStyle().getInsertion());
        assertTrue(player.chat.isEmpty());
    }

    @Test
    void aLinkSwapReachesTheClientWithoutAnEditedLabel() {
        String gif = "https://media.tenor.com/abc/cat-dance.gif";
        DiscordBridge.sendChat(player, ID, line(), BODY);
        List<GuiMessage> chat = new ArrayList<>(List.of(new GuiMessage(1, player.chat.getFirst(), null, null)));
        DiscordBridge.sendEdit(player, ID, body(gif));

        Network.DiscordEditPayload payload = (Network.DiscordEditPayload) connection.sent.getFirst();
        assertEquals(body(gif).getSiblings(), payload.content().getSiblings());
        assertTrue(DiscordChat.edit(chat, payload.messageId(), payload.content()));
        assertEquals("[Discord] Ally: see " + gif + " [image.png]", chat.getFirst().content().getString());

        DiscordBridge.sendEdit(player, ID, Component.literal("real edit"));
        payload = (Network.DiscordEditPayload) connection.sent.getLast();
        assertTrue(DiscordChat.edit(chat, payload.messageId(), payload.content()));
        assertEquals("[Discord] Ally: real edit (edited) [image.png]", chat.getFirst().content().getString());
    }

    @Test
    void reactionsSendOnePayloadAndNoChat() {
        DiscordBridge.sendReactions(player, ID, List.of("👍", ":party:"), List.of(3, 1));
        DiscordBridge.sendReactions(player, ID, List.of(), List.of());

        assertEquals(List.of(
                new Network.DiscordReactionsPayload(ID, List.of("👍", ":party:"), List.of(3, 1)),
                new Network.DiscordReactionsPayload(ID, List.of(), List.of())), connection.sent);
        assertTrue(player.chat.isEmpty());
    }

    @Test
    void updatesAreDroppedWithoutBothChannels() {
        for (Set<CustomPacketPayload.Type<?>> channels : incompleteChannels()) {
            connection.channels = channels;
            DiscordBridge.sendEdit(player, ID, Component.literal("new"));
            DiscordBridge.sendReactions(player, ID, List.of("👍"), List.of(1));
        }
        assertNothingSent();
    }

    @Test
    void invalidUpdatesNeverReachTheConnection() {
        DiscordBridge.sendEdit(player, ID, Component.literal("x".repeat(4_097)));
        DiscordBridge.sendReactions(player, ID, List.of("👍"), List.of());
        DiscordBridge.sendReactions(player, ID, List.of("👍"), List.of(-1));
        assertNothingSent();
    }

    @Test
    void localChatAndItsLinkSendOnePayloadEachWithoutTheUpdateChannels() {
        connection.channels = LINK_CHANNELS;
        DiscordBridge.sendLocalChat(player, LOCAL_ID, "Ally", "hello 🎉");
        DiscordBridge.sendLink(player, LOCAL_ID, ID);

        assertEquals(List.of(
                new Network.TagLocalChatPayload(LOCAL_ID, "Ally", "hello 🎉"),
                new Network.LinkChatMessagePayload(LOCAL_ID, ID)), connection.sent);
        assertTrue(player.chat.isEmpty());
    }

    @Test
    void linkChannelsDoNotEnableUpdates() {
        connection.channels = LINK_CHANNELS;
        assertFalse(DiscordBridge.sendChat(player, ID, line(), BODY));
        DiscordBridge.sendEdit(player, ID, Component.literal("new"));
        DiscordBridge.sendReactions(player, ID, List.of("👍"), List.of(1));
        assertNothingSent();
    }

    @Test
    void localChatAndLinksAreDroppedWithoutBothLinkChannels() {
        for (Set<CustomPacketPayload.Type<?>> channels : List.<Set<CustomPacketPayload.Type<?>>>of(Set.of(), UPDATE_CHANNELS,
                Set.of(Network.TagLocalChatPayload.TYPE), Set.of(Network.LinkChatMessagePayload.TYPE))) {
            connection.channels = channels;
            DiscordBridge.sendLocalChat(player, LOCAL_ID, "Ally", "hello");
            DiscordBridge.sendLink(player, LOCAL_ID, ID);
        }
        assertNothingSent();
    }

    @Test
    void invalidLocalChatAndLinksNeverReachTheConnection() {
        connection.channels = LINK_CHANNELS;
        DiscordBridge.sendLocalChat(player, "not an id", "Ally", "hello");
        DiscordBridge.sendLocalChat(player, LOCAL_ID, "", "hello");
        DiscordBridge.sendLocalChat(player, LOCAL_ID, "Ally", "x".repeat(257));
        DiscordBridge.sendLink(player, "not an id", ID);
        DiscordBridge.sendLink(player, LOCAL_ID, "abc");
        assertNothingSent();
    }

    private static List<Set<CustomPacketPayload.Type<?>>> incompleteChannels() {
        return List.of(Set.of(), Set.of(Network.DiscordEditPayload.TYPE), Set.of(Network.DiscordReactionsPayload.TYPE));
    }

    // The shape Better Discord Link builds: prefix, author, separator, linkified body and one attachment.
    private static Component line() {
        return Component.empty()
                .append(Component.literal("[Discord] ").withStyle(ChatFormatting.BLUE))
                .append(Component.literal("Ally"))
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                .append(body("https://example.org"))
                .append(Component.literal(" [image.png]").withStyle(ChatFormatting.DARK_GRAY));
    }

    private static MutableComponent body(String url) {
        return Component.empty()
                .append(Component.literal("see ").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(url).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))));
    }

    private void assertNothingSent() {
        assertTrue(player.chat.isEmpty());
        assertTrue(connection.sent.isEmpty());
    }

    private static void assertStatic(Class<?> result, String name, Class<?>... parameters) throws ReflectiveOperationException {
        Method method = DiscordBridge.class.getMethod(name, parameters);
        assertTrue(Modifier.isStatic(method.getModifiers()));
        assertEquals(result, method.getReturnType());
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(((Unsafe) unsafe.get(null)).allocateInstance(type));
    }

    // The stubs are allocated without running constructors, which would need a live server.
    private static final class TestPlayer extends ServerPlayer {
        private List<Component> chat;

        private TestPlayer() {
            super(null, null, null, null);
        }

        @Override
        public void sendSystemMessage(Component message) {
            chat.add(message);
        }
    }

    private static final class TestConnection extends ServerGamePacketListenerImpl {
        private Set<CustomPacketPayload.Type<?>> channels;
        private List<CustomPacketPayload> sent;

        private TestConnection() {
            super(null, null, null, null);
        }

        @Override
        public boolean hasChannel(CustomPacketPayload.Type<?> type) {
            return channels.contains(type);
        }

        @Override
        public void send(Packet<?> packet) {
            sent.add(((ClientboundCustomPayloadPacket) packet).payload());
        }
    }
}
