package com.senne.betterui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** The server that the player is on, as the tab list knows it: by the Better-TabList tag in front of their own name. */
final class ChatOrigin {
    private ChatOrigin() {
    }

    /** The icon badge of the own server, or null while it is unknown. */
    static @Nullable RankBadges.Badge local() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null) {
            return null;
        }
        PlayerInfo own = minecraft.player.connection.getPlayerInfo(minecraft.player.getUUID());
        return own == null ? null : of(minecraft.gui.getTabList().getNameForDisplay(own));
    }

    static @Nullable RankBadges.Badge of(Component tabName) {
        TabList.Server server = TabList.untag(tabName).server();
        if (server == null) {
            return null;
        }
        String label = "[" + server.name() + "]";
        return RankBadges.find(Component.literal(label), 0, label.length()).getFirst();
    }
}
