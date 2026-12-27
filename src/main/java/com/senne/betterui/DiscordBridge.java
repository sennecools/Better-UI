package com.senne.betterui;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/** The server side API that Better Discord Link calls by reflection, so signatures must not change. Server thread only. */
public final class DiscordBridge {
    /** The insertion on the body of a Discord message is this prefix followed by the message id. */
    static final String MARKER_PREFIX = "betterui:discord:";
    /** The number of digits in the largest unsigned 64-bit id. */
    static final int MAX_ID_LENGTH = 20;
    static final int MAX_LOCAL_ID_LENGTH = 64;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern ID = Pattern.compile("[1-9][0-9]{0," + (MAX_ID_LENGTH - 1) + "}");
    private static final Pattern LOCAL_ID = Pattern.compile("[A-Za-z0-9_-]{1," + MAX_LOCAL_ID_LENGTH + "}");

    private DiscordBridge() {}

    /** Sends the line with its body sibling marked for later updates; false when the caller must send the line itself. */
    public static boolean sendChat(ServerPlayer player, String discordMessageId, Component line, int bodyIndex) {
        if (!supportsUpdates(player)) {
            return false;
        }
        if (!isId(discordMessageId) || bodyIndex < 0 || bodyIndex >= line.getSiblings().size()) {
            LOGGER.error("Not marking a Discord message with id '{}' and body {} of {} siblings",
                    discordMessageId, bodyIndex, line.getSiblings().size());
            return false;
        }
        MutableComponent marked = line.copy();
        marked.getSiblings().set(bodyIndex, mark(line.getSiblings().get(bodyIndex), discordMessageId));
        player.sendSystemMessage(marked);
        return true;
    }

    /** Replaces the body of a message sent by {@link #sendChat}, or swaps links in a line linked by {@link #sendLink}, if the client can. */
    public static void sendEdit(ServerPlayer player, String discordMessageId, Component newContent) {
        if (supportsUpdates(player)) {
            send(player, () -> new Network.DiscordEditPayload(discordMessageId, mark(newContent, discordMessageId)));
        }
    }

    /** Replaces all reactions on a message sent by {@link #sendChat}; empty lists remove them. */
    public static void sendReactions(ServerPlayer player, String discordMessageId, List<String> emoji, List<Integer> counts) {
        if (supportsUpdates(player)) {
            send(player, () -> new Network.DiscordReactionsPayload(discordMessageId, emoji, counts));
        }
    }

    /** Names a chat line that the player already received, for {@link #sendLink}; does nothing for a client that cannot link it. */
    public static void sendLocalChat(ServerPlayer player, String localMessageId, String senderName, String text) {
        if (supportsLinks(player)) {
            send(player, () -> new Network.TagLocalChatPayload(localMessageId, senderName, text));
        }
    }

    /** Links a line named by {@link #sendLocalChat} to its Discord message; does nothing for a client that cannot link it. */
    public static void sendLink(ServerPlayer player, String localMessageId, String discordMessageId) {
        if (supportsLinks(player)) {
            send(player, () -> new Network.LinkChatMessagePayload(localMessageId, discordMessageId));
        }
    }

    static void requireId(String discordMessageId) {
        if (!isId(discordMessageId)) {
            throw new IllegalArgumentException("Not a Discord message id: '" + discordMessageId + "'");
        }
    }

    static void requireLocalId(String localMessageId) {
        if (!LOCAL_ID.matcher(localMessageId).matches()) {
            throw new IllegalArgumentException("Not a local message id: '" + localMessageId + "'");
        }
    }

    private static boolean isId(String discordMessageId) {
        return ID.matcher(discordMessageId).matches();
    }

    private static Component mark(Component body, String discordMessageId) {
        return body.copy().withStyle(style -> style.withInsertion(MARKER_PREFIX + discordMessageId));
    }

    private static boolean supportsUpdates(ServerPlayer player) {
        return player.connection.hasChannel(Network.DiscordEditPayload.TYPE)
                && player.connection.hasChannel(Network.DiscordReactionsPayload.TYPE);
    }

    private static boolean supportsLinks(ServerPlayer player) {
        return player.connection.hasChannel(Network.TagLocalChatPayload.TYPE)
                && player.connection.hasChannel(Network.LinkChatMessagePayload.TYPE);
    }

    private static void send(ServerPlayer player, Supplier<CustomPacketPayload> update) {
        CustomPacketPayload payload;
        try {
            payload = update.get();
        } catch (IllegalArgumentException e) {
            LOGGER.error("Not sending an invalid Discord message update", e);
            return;
        }
        PacketDistributor.sendToPlayer(player, payload);
    }
}
