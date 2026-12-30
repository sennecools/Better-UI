package com.senne.betterui;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

public final class Network {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String VERSION = "v1";
    private static final int MAX_TAB_LENGTH = 32;
    static final int MAX_NOTICE_LENGTH = 8192;
    static final int MAX_EVENT_HUD_LENGTH = 32_768;
    private static final int MAX_ACTION_LENGTH = 64;
    private static final int MAX_ARG_LENGTH = 256;
    private static final int MAX_VERSION_LENGTH = 64;
    // UTF-8 needs at most 3 bytes per char, which keeps a snapshot under the 1 MiB custom payload limit.
    private static final int MAX_JSON_LENGTH = 262_144;
    // Discord allows 4000 characters in a message and 20 different reactions on it.
    private static final int MAX_CONTENT_LENGTH = 4_096;
    private static final int MAX_REACTIONS = 20;
    private static final int MAX_EMOJI_LENGTH = 64;
    private static final int MAX_SENDER_LENGTH = 64;
    // The longest chat message that a vanilla client can send.
    private static final int MAX_CHAT_LENGTH = 256;
    // Weak keys end each budget with its connection; only the server thread touches this map.
    private static final Map<Connection, RateLimit> RATE_LIMITS = new WeakHashMap<>();

    private Network() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(VERSION).optional()
                .playToClient(OpenUiPayload.TYPE, OpenUiPayload.STREAM_CODEC,
                        (payload, context) -> ClientUi.open(Tab.parse(payload.tab())))
                .playToClient(SnapshotPayload.TYPE, SnapshotPayload.STREAM_CODEC,
                        (payload, context) -> ClientUi.snapshot(payload.json()))
                .playToClient(DiscordEditPayload.TYPE, DiscordEditPayload.STREAM_CODEC,
                        (payload, context) -> DiscordChat.edit(payload.messageId(), payload.content()))
                .playToClient(DiscordReactionsPayload.TYPE, DiscordReactionsPayload.STREAM_CODEC,
                        (payload, context) -> DiscordChat.reactions(payload.messageId(), payload.emoji(), payload.counts()))
                .playToClient(TagLocalChatPayload.TYPE, TagLocalChatPayload.STREAM_CODEC,
                        (payload, context) -> DiscordChat.tagLocal(payload.localMessageId(), payload.senderName(), payload.text()))
                .playToClient(LinkChatMessagePayload.TYPE, LinkChatMessagePayload.STREAM_CODEC,
                        (payload, context) -> DiscordChat.link(payload.localMessageId(), payload.discordMessageId()))
                .playToClient(ApiBasePayload.TYPE, ApiBasePayload.STREAM_CODEC,
                        (payload, context) -> ChatConfig.setServerApiBaseUrl(payload.url()))
                .playToClient(ServerVersionPayload.TYPE, ServerVersionPayload.STREAM_CODEC,
                        (payload, context) -> Updates.onServerVersion(payload.version()))
                .playToClient(ShowNoticePayload.TYPE, ShowNoticePayload.STREAM_CODEC,
                        (payload, context) -> NoticeHandlers.receive(payload.kind(), payload.json()))
                .playToClient(Welcome.TYPE, Welcome.STREAM_CODEC,
                        (payload, context) -> WelcomeBanner.show(payload))
                .playToClient(EventHudPayload.TYPE, EventHudPayload.STREAM_CODEC,
                        (payload, context) -> EventHudData.parse(payload.json()).ifPresentOrElse(
                                data -> EventOverlay.receive(data),
                                () -> LOGGER.warn("Ignoring an event HUD message that this version cannot read")))
                .playToServer(RequestSnapshotPayload.TYPE, RequestSnapshotPayload.STREAM_CODEC, Network::onRequest)
                .playToServer(UiActionPayload.TYPE, UiActionPayload.STREAM_CODEC, Network::onAction);
    }

    /** Opens the UI for the player; false when their client cannot show it. Server thread only. */
    public static boolean open(ServerPlayer player, Tab tab) {
        if (!canOpen(player)) {
            return false;
        }
        PacketDistributor.sendToPlayer(player, new OpenUiPayload(tab.id()));
        sendSnapshot(player);
        return true;
    }

    /** Opens Today only when the client can show it and there are challenges to show. Server thread only. */
    static boolean openToday(ServerPlayer player, Function<ServerPlayer, JsonObject> snapshots) {
        // The original open_ui channel predates Today. Clients with server_version all have the tab.
        if (player.isFakePlayer() || !canOpen(player) || !player.connection.hasChannel(ServerVersionPayload.TYPE)) {
            return false;
        }
        JsonObject snapshot = snapshots.apply(player);
        if (HubData.objects(HubData.section(snapshot, "leveling"), "challenges").stream()
                .noneMatch(challenge -> !HubData.string(challenge, "title").isEmpty())) {
            return false;
        }
        SnapshotPayload payload = payload(snapshot);
        if (payload == null) {
            return false;
        }
        PacketDistributor.sendToPlayer(player, new OpenUiPayload(Tab.TODAY.id()));
        PacketDistributor.sendToPlayer(player, payload);
        return true;
    }

    /** False for a player whose mod has no notices yet. */
    static boolean sendNotice(ServerPlayer player, String kind, String json) {
        if (player.isFakePlayer() || !player.connection.hasChannel(ShowNoticePayload.TYPE)) {
            return false;
        }
        PacketDistributor.sendToPlayer(player, new ShowNoticePayload(kind, json));
        return true;
    }

    /** False for a player whose mod cannot draw the welcome. */
    static boolean sendWelcome(ServerPlayer player, Welcome welcome) {
        if (player.isFakePlayer() || !player.connection.hasChannel(Welcome.TYPE)) {
            return false;
        }
        PacketDistributor.sendToPlayer(player, welcome);
        return true;
    }

    /** False for a player whose mod cannot draw the event HUD, who keeps the vanilla boss bar and title. */
    public static boolean canShowEvent(ServerPlayer player) {
        return !player.isFakePlayer() && player.connection.hasChannel(EventHudPayload.TYPE);
    }

    /** False when nothing was sent. Server thread only. */
    public static boolean showEvent(ServerPlayer player, String json) {
        if (!canShowEvent(player)) {
            return false;
        }
        if (json.length() > MAX_EVENT_HUD_LENGTH) {
            LOGGER.error("Not sending an event HUD message of {} characters, the limit is {}", json.length(), MAX_EVENT_HUD_LENGTH);
            return false;
        }
        PacketDistributor.sendToPlayer(player, new EventHudPayload(json));
        return true;
    }

    private static boolean canOpen(ServerPlayer player) {
        return player.connection.hasChannel(OpenUiPayload.TYPE) && player.connection.hasChannel(SnapshotPayload.TYPE);
    }

    /** Tells the player's client where the bot of this server is; older clients do not know this message. */
    static void sendApiBase(ServerPlayer player, String url) {
        if (player.connection.hasChannel(ApiBasePayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new ApiBasePayload(url));
        }
    }

    /** Tells the player's client which version the server runs; clients before 3.3.0 do not know this message. */
    static void sendVersion(ServerPlayer player, String version) {
        if (player.connection.hasChannel(ServerVersionPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new ServerVersionPayload(version));
        }
    }

    /** Asks the server for a fresh snapshot; false when not connected or the server lacks this mod. Client only. */
    public static boolean request(Tab tab) {
        return Client.send(new RequestSnapshotPayload(tab.id()));
    }

    /** Runs an action on the server, which answers with a fresh snapshot. Client only. */
    public static void action(String action, String arg) {
        Client.send(new UiActionPayload(action, arg));
    }

    private static void onRequest(RequestSnapshotPayload payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        if (admit(player)) {
            sendSnapshot(player);
        }
    }

    private static void onAction(UiActionPayload payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        if (admit(player)) {
            UiCommand.withServerMenus(() -> Actions.run(player, payload.action(), payload.arg()));
            sendSnapshot(player);
        }
    }

    private static boolean admit(ServerPlayer player) {
        return !player.hasDisconnected()
                && RATE_LIMITS.computeIfAbsent(player.connection.getConnection(), connection -> new RateLimit()).tryAcquire();
    }

    private static void sendSnapshot(ServerPlayer player) {
        if (!player.connection.hasChannel(SnapshotPayload.TYPE)) {
            return;
        }
        SnapshotPayload payload = payload(Bridge.snapshot(player));
        if (payload != null) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    /** Null when the snapshot is too large to send. */
    @Nullable
    private static SnapshotPayload payload(JsonObject snapshot) {
        String json = snapshot.toString();
        if (json.length() > MAX_JSON_LENGTH) {
            LOGGER.error("Not sending a UI snapshot of {} characters, the limit is {}", json.length(), MAX_JSON_LENGTH);
            return null;
        }
        return new SnapshotPayload(json);
    }

    static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BetterUi.MOD_ID, path));
    }

    public record OpenUiPayload(String tab) implements CustomPacketPayload {
        public static final Type<OpenUiPayload> TYPE = Network.type("open_ui");
        public static final StreamCodec<ByteBuf, OpenUiPayload> STREAM_CODEC =
                ByteBufCodecs.stringUtf8(MAX_TAB_LENGTH).map(OpenUiPayload::new, OpenUiPayload::tab);

        @Override
        public Type<OpenUiPayload> type() {
            return TYPE;
        }
    }

    public record RequestSnapshotPayload(String tab) implements CustomPacketPayload {
        public static final Type<RequestSnapshotPayload> TYPE = Network.type("request_snapshot");
        public static final StreamCodec<ByteBuf, RequestSnapshotPayload> STREAM_CODEC =
                ByteBufCodecs.stringUtf8(MAX_TAB_LENGTH).map(RequestSnapshotPayload::new, RequestSnapshotPayload::tab);

        @Override
        public Type<RequestSnapshotPayload> type() {
            return TYPE;
        }
    }

    public record SnapshotPayload(String json) implements CustomPacketPayload {
        public static final Type<SnapshotPayload> TYPE = Network.type("snapshot");
        public static final StreamCodec<ByteBuf, SnapshotPayload> STREAM_CODEC =
                ByteBufCodecs.stringUtf8(MAX_JSON_LENGTH).map(SnapshotPayload::new, SnapshotPayload::json);

        @Override
        public Type<SnapshotPayload> type() {
            return TYPE;
        }
    }

    public record UiActionPayload(String action, String arg) implements CustomPacketPayload {
        public static final Type<UiActionPayload> TYPE = Network.type("ui_action");
        public static final StreamCodec<ByteBuf, UiActionPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(MAX_ACTION_LENGTH), UiActionPayload::action,
                ByteBufCodecs.stringUtf8(MAX_ARG_LENGTH), UiActionPayload::arg,
                UiActionPayload::new);

        @Override
        public Type<UiActionPayload> type() {
            return TYPE;
        }
    }

    /** The new body of a Discord message that the client already shows. */
    public record DiscordEditPayload(String messageId, Component content) implements CustomPacketPayload {
        public static final Type<DiscordEditPayload> TYPE = Network.type("discord_edit");
        public static final StreamCodec<RegistryFriendlyByteBuf, DiscordEditPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(DiscordBridge.MAX_ID_LENGTH), DiscordEditPayload::messageId,
                ComponentSerialization.STREAM_CODEC, DiscordEditPayload::content,
                DiscordEditPayload::new);

        public DiscordEditPayload {
            DiscordBridge.requireId(messageId);
            if (content.getString(MAX_CONTENT_LENGTH + 1).length() > MAX_CONTENT_LENGTH) {
                throw new IllegalArgumentException("Discord message content exceeds " + MAX_CONTENT_LENGTH + " characters");
            }
        }

        @Override
        public Type<DiscordEditPayload> type() {
            return TYPE;
        }
    }

    /** All reactions on a Discord message, where each count belongs to the emoji at the same index. */
    public record DiscordReactionsPayload(String messageId, List<String> emoji, List<Integer> counts)
            implements CustomPacketPayload {
        public static final Type<DiscordReactionsPayload> TYPE = Network.type("discord_reactions");
        public static final StreamCodec<ByteBuf, DiscordReactionsPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(DiscordBridge.MAX_ID_LENGTH), DiscordReactionsPayload::messageId,
                ByteBufCodecs.stringUtf8(MAX_EMOJI_LENGTH).apply(ByteBufCodecs.list(MAX_REACTIONS)), DiscordReactionsPayload::emoji,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX_REACTIONS)), DiscordReactionsPayload::counts,
                DiscordReactionsPayload::new);

        public DiscordReactionsPayload {
            DiscordBridge.requireId(messageId);
            emoji = List.copyOf(emoji);
            counts = List.copyOf(counts);
            if (emoji.size() != counts.size() || emoji.size() > MAX_REACTIONS) {
                throw new IllegalArgumentException(
                        "Got " + emoji.size() + " Discord reactions with " + counts.size() + " counts, the limit is " + MAX_REACTIONS);
            }
            if (emoji.stream().anyMatch(name -> name.isBlank() || name.length() > MAX_EMOJI_LENGTH)) {
                throw new IllegalArgumentException("A Discord reaction needs an emoji of 1 to " + MAX_EMOJI_LENGTH + " characters");
            }
            if (counts.stream().anyMatch(count -> count < 0)) {
                throw new IllegalArgumentException("A Discord reaction cannot have a negative count");
            }
        }

        @Override
        public Type<DiscordReactionsPayload> type() {
            return TYPE;
        }
    }

    /** Names a player's chat line that the client already shows, so that it can be linked to its Discord message. */
    public record TagLocalChatPayload(String localMessageId, String senderName, String text) implements CustomPacketPayload {
        public static final Type<TagLocalChatPayload> TYPE = Network.type("tag_local_chat");
        public static final StreamCodec<ByteBuf, TagLocalChatPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(DiscordBridge.MAX_LOCAL_ID_LENGTH), TagLocalChatPayload::localMessageId,
                ByteBufCodecs.stringUtf8(MAX_SENDER_LENGTH), TagLocalChatPayload::senderName,
                ByteBufCodecs.stringUtf8(MAX_CHAT_LENGTH), TagLocalChatPayload::text,
                TagLocalChatPayload::new);

        public TagLocalChatPayload {
            DiscordBridge.requireLocalId(localMessageId);
            requireText("sender name", senderName, MAX_SENDER_LENGTH);
            requireText("text", text, MAX_CHAT_LENGTH);
        }

        private static void requireText(String field, String value, int limit) {
            if (value.isBlank() || value.length() > limit) {
                throw new IllegalArgumentException(
                        "A local chat " + field + " needs 1 to " + limit + " characters, got " + value.length());
            }
        }

        @Override
        public Type<TagLocalChatPayload> type() {
            return TYPE;
        }
    }

    /** Gives a chat line named by {@link TagLocalChatPayload} the id of its Discord message. */
    public record LinkChatMessagePayload(String localMessageId, String discordMessageId) implements CustomPacketPayload {
        public static final Type<LinkChatMessagePayload> TYPE = Network.type("link_chat_message");
        public static final StreamCodec<ByteBuf, LinkChatMessagePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(DiscordBridge.MAX_LOCAL_ID_LENGTH), LinkChatMessagePayload::localMessageId,
                ByteBufCodecs.stringUtf8(DiscordBridge.MAX_ID_LENGTH), LinkChatMessagePayload::discordMessageId,
                LinkChatMessagePayload::new);

        public LinkChatMessagePayload {
            DiscordBridge.requireLocalId(localMessageId);
            DiscordBridge.requireId(discordMessageId);
        }

        @Override
        public Type<LinkChatMessagePayload> type() {
            return TYPE;
        }
    }

    /** The address of the bot that provides the emotes, stickers and GIFs of this server. */
    /** A notice for this player: a {@link NoticeKind} id and the JSON object that the mod draws it from. */
    public record ShowNoticePayload(String kind, String json) implements CustomPacketPayload {
        public static final Type<ShowNoticePayload> TYPE = Network.type("show_notice");
        public static final StreamCodec<ByteBuf, ShowNoticePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(NoticeChoice.MAX_ID_LENGTH), ShowNoticePayload::kind,
                ByteBufCodecs.stringUtf8(MAX_NOTICE_LENGTH), ShowNoticePayload::json,
                ShowNoticePayload::new);

        @Override
        public Type<ShowNoticePayload> type() {
            return TYPE;
        }
    }

    /** The JSON object that {@link EventHudData} reads. */
    public record EventHudPayload(String json) implements CustomPacketPayload {
        public static final Type<EventHudPayload> TYPE = Network.type("event_hud");
        public static final StreamCodec<ByteBuf, EventHudPayload> STREAM_CODEC =
                ByteBufCodecs.stringUtf8(MAX_EVENT_HUD_LENGTH).map(EventHudPayload::new, EventHudPayload::json);

        @Override
        public Type<EventHudPayload> type() {
            return TYPE;
        }
    }

    public record ApiBasePayload(String url) implements CustomPacketPayload {
        public static final Type<ApiBasePayload> TYPE = Network.type("api_base");
        public static final StreamCodec<ByteBuf, ApiBasePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(ServerSettings.MAX_LENGTH), ApiBasePayload::url, ApiBasePayload::new);

        @Override
        public Type<ApiBasePayload> type() {
            return TYPE;
        }
    }

    /** The version of this mod on the server, which only makes the client look for an update sooner. */
    public record ServerVersionPayload(String version) implements CustomPacketPayload {
        public static final Type<ServerVersionPayload> TYPE = Network.type("server_version");
        public static final StreamCodec<ByteBuf, ServerVersionPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(MAX_VERSION_LENGTH), ServerVersionPayload::version, ServerVersionPayload::new);

        @Override
        public Type<ServerVersionPayload> type() {
            return TYPE;
        }
    }

    private static final class RateLimit {
        private static final double BURST = 10;
        private static final double PER_SECOND = 4;

        private double tokens = BURST;
        private long updatedAt = System.nanoTime();

        boolean tryAcquire() {
            long now = System.nanoTime();
            tokens = Math.min(BURST, tokens + (now - updatedAt) / 1e9 * PER_SECOND);
            updatedAt = now;
            if (tokens < 1) {
                return false;
            }
            tokens--;
            return true;
        }
    }

    // Keeps client classes out of Network itself, which a dedicated server loads.
    private static final class Client {
        static boolean send(CustomPacketPayload payload) {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            if (connection == null || !connection.hasChannel(payload.type())) {
                return false;
            }
            connection.send(payload);
            return true;
        }
    }
}
