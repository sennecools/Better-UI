package com.senne.betterui;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkTest {

    private static final int MAX_TAB = 32;
    private static final int MAX_ACTION = 64;
    private static final int MAX_ARG = 256;
    private static final int MAX_VERSION = 64;
    private static final int MAX_JSON = 262_144;
    private static final int MAX_CONTENT = 4_096;
    private static final int MAX_REACTIONS = 20;
    private static final int MAX_EMOJI = 64;
    private static final int CLIENTBOUND_PAYLOAD_LIMIT = 1_048_576;
    private static final String MESSAGE_ID = "1318273645546372819";

    @ParameterizedTest
    @EnumSource(Tab.class)
    void tabPayloadsRoundTripEveryTab(Tab tab) {
        assertRoundTrip(Network.OpenUiPayload.STREAM_CODEC, new Network.OpenUiPayload(tab.id()));
        assertRoundTrip(Network.RequestSnapshotPayload.STREAM_CODEC, new Network.RequestSnapshotPayload(tab.id()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"events\":{\"title\":\"Größe ⛏ 🎉\",\"remaining\":12}}",
            "{\"economy\":{\"balance\":\"$1,234.50\"}}"
    })
    void snapshotRoundTrips(String json) {
        assertRoundTrip(Network.SnapshotPayload.STREAM_CODEC, new Network.SnapshotPayload(json));
    }

    @Test
    void apiBaseRoundTripsUpToTheLimit() {
        assertRoundTrip(Network.ApiBasePayload.STREAM_CODEC, new Network.ApiBasePayload("https://bot.example.org"));
        assertRoundTrip(Network.ApiBasePayload.STREAM_CODEC, new Network.ApiBasePayload("x".repeat(ServerSettings.MAX_LENGTH)));
    }

    @Test
    void serverVersionRoundTripsUpToTheLimit() {
        assertRoundTrip(Network.ServerVersionPayload.STREAM_CODEC, new Network.ServerVersionPayload("3.3.0"));
        assertRoundTrip(Network.ServerVersionPayload.STREAM_CODEC, new Network.ServerVersionPayload("9".repeat(MAX_VERSION)));
        assertEncodeRejected(Network.ServerVersionPayload.STREAM_CODEC, new Network.ServerVersionPayload("9".repeat(MAX_VERSION + 1)));
    }

    @Test
    void aNoticeIsBoundedInItsKindAndItsText() {
        String kind = "k".repeat(NoticeChoice.MAX_ID_LENGTH);
        String json = "x".repeat(Network.MAX_NOTICE_LENGTH);
        assertRoundTrip(Network.ShowNoticePayload.STREAM_CODEC, new Network.ShowNoticePayload(kind, json));
        assertEncodeRejected(Network.ShowNoticePayload.STREAM_CODEC, new Network.ShowNoticePayload(kind + "k", "{}"));
        assertEncodeRejected(Network.ShowNoticePayload.STREAM_CODEC, new Network.ShowNoticePayload(kind, json + "x"));
    }

    // A payload that is not optional would keep out everybody with another version of the mod, or without it.
    @Test
    void everyPayloadIsOptionalAndKeepsItsProtocolVersion() throws ReflectiveOperationException {
        Field field = NetworkRegistry.class.getDeclaredField("PAYLOAD_REGISTRATIONS");
        field.setAccessible(true);
        Map<?, ?> phases = (Map<?, ?>) field.get(null);
        List<PayloadRegistration<?>> ours = phases.values().stream()
                .flatMap(phase -> ((Map<?, ?>) phase).values().stream())
                .<PayloadRegistration<?>>map(PayloadRegistration.class::cast)
                .filter(registration -> registration.id().getNamespace().equals(BetterUi.MOD_ID))
                .toList();

        assertTrue(ours.stream().anyMatch(registration -> registration.type().equals(Network.ServerVersionPayload.TYPE)));
        ours.forEach(registration -> {
            assertTrue(registration.optional(), registration.id().toString());
            assertEquals("v1", registration.version(), registration.id().toString());
        });
    }

    @Test
    void acceptsStringsAtTheLimit() {
        assertRoundTrip(Network.OpenUiPayload.STREAM_CODEC, new Network.OpenUiPayload("x".repeat(MAX_TAB)));
        assertRoundTrip(Network.RequestSnapshotPayload.STREAM_CODEC,
                new Network.RequestSnapshotPayload("x".repeat(MAX_TAB)));
        assertRoundTrip(Network.UiActionPayload.STREAM_CODEC,
                new Network.UiActionPayload("x".repeat(MAX_ACTION), "y".repeat(MAX_ARG)));
        assertRoundTrip(Network.SnapshotPayload.STREAM_CODEC, new Network.SnapshotPayload("x".repeat(MAX_JSON)));
    }

    @Test
    void largestMultibyteSnapshotFitsInACustomPayload() {
        Network.SnapshotPayload payload = new Network.SnapshotPayload("漢".repeat(MAX_JSON));
        RegistryFriendlyByteBuf buffer = buffer();
        Network.SnapshotPayload.STREAM_CODEC.encode(buffer, payload);

        assertTrue(buffer.readableBytes() < CLIENTBOUND_PAYLOAD_LIMIT);
        assertEquals(payload, Network.SnapshotPayload.STREAM_CODEC.decode(buffer));
    }

    @Test
    void actionsRoundTripWithAndWithoutArgument() {
        for (String action : List.of("event_submit", "event_toggle_bossbar", "lagwatch_scan", "lagwatch_overlay_toggle")) {
            assertRoundTrip(Network.UiActionPayload.STREAM_CODEC, new Network.UiActionPayload(action, ""));
        }
        assertRoundTrip(Network.UiActionPayload.STREAM_CODEC,
                new Network.UiActionPayload("rtp", "minecraft:the_nether"));
    }

    @Test
    void actionIsWrittenBeforeArgument() {
        RegistryFriendlyByteBuf buffer = buffer();
        Network.UiActionPayload.STREAM_CODEC.encode(buffer, new Network.UiActionPayload("rtp", "minecraft:overworld"));

        assertEquals("rtp", buffer.readUtf());
        assertEquals("minecraft:overworld", buffer.readUtf());
        assertEquals(0, buffer.readableBytes());
    }

    @Test
    void rejectsOversizedTabs() {
        String oversized = "x".repeat(MAX_TAB + 1);
        assertEncodeRejected(Network.OpenUiPayload.STREAM_CODEC, new Network.OpenUiPayload(oversized));
        assertEncodeRejected(Network.RequestSnapshotPayload.STREAM_CODEC, new Network.RequestSnapshotPayload(oversized));
        assertDecodeRejected(Network.OpenUiPayload.STREAM_CODEC, oversized);
        assertDecodeRejected(Network.RequestSnapshotPayload.STREAM_CODEC, oversized);
    }

    @Test
    void rejectsOversizedSnapshots() {
        String oversized = "x".repeat(MAX_JSON + 1);
        assertEncodeRejected(Network.SnapshotPayload.STREAM_CODEC, new Network.SnapshotPayload(oversized));
        assertDecodeRejected(Network.SnapshotPayload.STREAM_CODEC, oversized);
    }

    @Test
    void rejectsOversizedActionAndArgumentIndependently() {
        String action = "x".repeat(MAX_ACTION + 1);
        String arg = "x".repeat(MAX_ARG + 1);
        assertEncodeRejected(Network.UiActionPayload.STREAM_CODEC, new Network.UiActionPayload(action, ""));
        assertEncodeRejected(Network.UiActionPayload.STREAM_CODEC, new Network.UiActionPayload("rtp", arg));
        assertDecodeRejected(Network.UiActionPayload.STREAM_CODEC, action, "");
        assertDecodeRejected(Network.UiActionPayload.STREAM_CODEC, "rtp", arg);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", MESSAGE_ID, "18446744073709551615"})
    void discordPayloadsRoundTripDecimalIds(String id) {
        assertRoundTrip(Network.DiscordEditPayload.STREAM_CODEC,
                new Network.DiscordEditPayload(id, Component.empty().append(link("https://example.org/größe")).append(" 🎉")));
        assertRoundTrip(Network.DiscordEditPayload.STREAM_CODEC, new Network.DiscordEditPayload(id, Component.empty()));
        assertRoundTrip(Network.DiscordReactionsPayload.STREAM_CODEC,
                new Network.DiscordReactionsPayload(id, List.of("👍", "<a:party:" + MESSAGE_ID + ">"), List.of(0, Integer.MAX_VALUE)));
        assertRoundTrip(Network.DiscordReactionsPayload.STREAM_CODEC,
                new Network.DiscordReactionsPayload(id, List.of(), List.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "012", "-1", "+1", " 1", "1\n", "12a", "١٢", "123456789012345678901"})
    void discordPayloadsRejectOtherIds(String id) {
        assertThrows(IllegalArgumentException.class, () -> new Network.DiscordEditPayload(id, Component.empty()));
        assertThrows(IllegalArgumentException.class, () -> new Network.DiscordReactionsPayload(id, List.of(), List.of()));

        RegistryFriendlyByteBuf edit = buffer();
        edit.writeUtf(id);
        ComponentSerialization.STREAM_CODEC.encode(edit, Component.empty());
        assertThrows(RuntimeException.class, () -> Network.DiscordEditPayload.STREAM_CODEC.decode(edit));
        assertThrows(RuntimeException.class,
                () -> Network.DiscordReactionsPayload.STREAM_CODEC.decode(reactions(id, List.of(), List.of())));
    }

    @Test
    void discordEditLimitsItsText() {
        assertRoundTrip(Network.DiscordEditPayload.STREAM_CODEC,
                new Network.DiscordEditPayload(MESSAGE_ID, Component.literal("漢".repeat(MAX_CONTENT))));

        Component oversized = Component.literal("x".repeat(MAX_CONTENT)).append("y");
        assertThrows(IllegalArgumentException.class, () -> new Network.DiscordEditPayload(MESSAGE_ID, oversized));
        RegistryFriendlyByteBuf buffer = buffer();
        buffer.writeUtf(MESSAGE_ID);
        ComponentSerialization.STREAM_CODEC.encode(buffer, oversized);
        assertThrows(IllegalArgumentException.class, () -> Network.DiscordEditPayload.STREAM_CODEC.decode(buffer));
    }

    @Test
    void discordEditFullOfLinksFitsInACustomPayload() {
        MutableComponent content = Component.empty();
        for (int length = 0; length + 9 <= MAX_CONTENT; length += 9) {
            content.append(link("http://a")).append(" ");
        }
        Network.DiscordEditPayload payload = new Network.DiscordEditPayload(MESSAGE_ID, content);
        RegistryFriendlyByteBuf buffer = buffer();
        Network.DiscordEditPayload.STREAM_CODEC.encode(buffer, payload);

        assertTrue(buffer.readableBytes() < CLIENTBOUND_PAYLOAD_LIMIT);
        assertEquals(payload, Network.DiscordEditPayload.STREAM_CODEC.decode(buffer));
    }

    @Test
    void discordReactionsAcceptTheLimits() {
        assertRoundTrip(Network.DiscordReactionsPayload.STREAM_CODEC, new Network.DiscordReactionsPayload(MESSAGE_ID,
                Collections.nCopies(MAX_REACTIONS, "x".repeat(MAX_EMOJI)), Collections.nCopies(MAX_REACTIONS, 1)));
    }

    @Test
    void discordReactionsRejectMismatchedOrOutOfRangeLists() {
        assertReactionsRejected(List.of("👍"), List.of());
        assertReactionsRejected(List.of(), List.of(1));
        assertReactionsRejected(List.of(""), List.of(1));
        assertReactionsRejected(List.of(" "), List.of(1));
        assertReactionsRejected(List.of("x".repeat(MAX_EMOJI + 1)), List.of(1));
        assertReactionsRejected(List.of("👍"), List.of(-1));
        assertReactionsRejected(Collections.nCopies(MAX_REACTIONS + 1, "👍"), Collections.nCopies(MAX_REACTIONS + 1, 1));
    }

    @Test
    void discordReactionsKeepTheirOwnLists() {
        List<String> emoji = new ArrayList<>(List.of("👍"));
        List<Integer> counts = new ArrayList<>(List.of(2));
        Network.DiscordReactionsPayload payload = new Network.DiscordReactionsPayload(MESSAGE_ID, emoji, counts);
        emoji.clear();
        counts.set(0, -1);

        assertEquals(List.of("👍"), payload.emoji());
        assertEquals(List.of(2), payload.counts());
    }

    @Test
    void rejectsTruncatedAndNegativeLengthStrings() {
        for (StreamCodec<? super RegistryFriendlyByteBuf, ?> codec : codecs()) {
            RegistryFriendlyByteBuf truncated = buffer();
            truncated.writeVarInt(10);
            truncated.writeBytes(new byte[3]);
            assertThrows(DecoderException.class, () -> codec.decode(truncated));

            RegistryFriendlyByteBuf negative = buffer();
            negative.writeVarInt(-1);
            assertThrows(DecoderException.class, () -> codec.decode(negative));
        }
    }

    @Test
    void payloadTypesAreDistinctAndNamespaced() {
        List<CustomPacketPayload> payloads = List.of(
                new Network.OpenUiPayload("overview"),
                new Network.RequestSnapshotPayload("overview"),
                new Network.SnapshotPayload("{}"),
                new Network.UiActionPayload("rtp", ""),
                new Network.ServerVersionPayload("3.3.0"),
                new Network.DiscordEditPayload(MESSAGE_ID, Component.empty()),
                new Network.DiscordReactionsPayload(MESSAGE_ID, List.of(), List.of()));
        Set<Object> ids = payloads.stream().map(payload -> payload.type().id()).collect(Collectors.toSet());

        assertEquals(payloads.size(), ids.size());
        payloads.forEach(payload -> assertEquals("betterui", payload.type().id().getNamespace()));
    }

    private static List<StreamCodec<? super RegistryFriendlyByteBuf, ?>> codecs() {
        return List.of(
                Network.OpenUiPayload.STREAM_CODEC,
                Network.RequestSnapshotPayload.STREAM_CODEC,
                Network.SnapshotPayload.STREAM_CODEC,
                Network.UiActionPayload.STREAM_CODEC,
                Network.ServerVersionPayload.STREAM_CODEC,
                Network.DiscordEditPayload.STREAM_CODEC,
                Network.DiscordReactionsPayload.STREAM_CODEC);
    }

    private static Component link(String url) {
        return Component.literal(url).withStyle(style -> style.withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Open link"))));
    }

    private static RegistryFriendlyByteBuf reactions(String id, List<String> emoji, List<Integer> counts) {
        RegistryFriendlyByteBuf buffer = buffer();
        buffer.writeUtf(id);
        buffer.writeCollection(emoji, (target, name) -> target.writeUtf(name));
        buffer.writeCollection(counts, (target, count) -> target.writeVarInt(count));
        return buffer;
    }

    private static void assertReactionsRejected(List<String> emoji, List<Integer> counts) {
        assertThrows(IllegalArgumentException.class, () -> new Network.DiscordReactionsPayload(MESSAGE_ID, emoji, counts));
        assertThrows(RuntimeException.class,
                () -> Network.DiscordReactionsPayload.STREAM_CODEC.decode(reactions(MESSAGE_ID, emoji, counts)));
    }

    private static <T> void assertRoundTrip(StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T payload) {
        RegistryFriendlyByteBuf buffer = buffer();
        codec.encode(buffer, payload);
        assertEquals(payload, codec.decode(buffer));
        assertEquals(0, buffer.readableBytes());
    }

    private static <T> void assertEncodeRejected(StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T payload) {
        assertThrows(EncoderException.class, () -> codec.encode(buffer(), payload));
    }

    private static void assertDecodeRejected(StreamCodec<? super RegistryFriendlyByteBuf, ?> codec, String... fields) {
        RegistryFriendlyByteBuf buffer = buffer();
        for (String field : fields) {
            buffer.writeUtf(field, Math.max(1, field.length()));
        }
        assertThrows(DecoderException.class, () -> codec.decode(buffer));
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
    }
}
