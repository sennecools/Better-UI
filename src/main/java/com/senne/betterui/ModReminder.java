package com.senne.betterui;

import java.time.Duration;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Tells players without the mod, or with a version that cannot update itself, where to get it, when the server wants that. */
final class ModReminder {
    static final String DISMISS = "dismiss";
    static final Duration DISMISSED = Duration.ofDays(7);
    // A player who ignores the message sees it at most once a day, however often they rejoin or respawn.
    static final Duration IGNORED = Duration.ofDays(1);
    // One minute, so that the message is not lost while a large modpack still loads in.
    private static final int DELAY_TICKS = 60 * 20;
    private static final String NEXT = "betterui_reminder_after";

    private ModReminder() {
    }

    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity().tickCount == DELAY_TICKS && event.getEntity() instanceof ServerPlayer player
                && ServerSettings.current().downloadReminder()) {
            remind(player, System.currentTimeMillis());
        }
    }

    static void remind(ServerPlayer player, long now) {
        boolean installed = player.connection.hasChannel(Network.OpenUiPayload.TYPE);
        boolean current = player.connection.hasChannel(Network.ServerVersionPayload.TYPE);
        if (current || now < saved(player).getLong(NEXT)) {
            return;
        }
        pause(player, now, IGNORED);
        String title = installed ? "Your Better-UI is out of date.\n" : "Better-UI is not installed in your game yet.\n";
        String reason = installed
                ? "Download the new version once. After that, Better-UI can update itself.\n"
                : "This optional mod gives you a better menu, chat and GIFs on this server.\n";
        player.sendSystemMessage(Component.empty()
                .append(Component.literal(title).withStyle(ChatFormatting.AQUA))
                .append(reason)
                .append(UiCommand.button("Download", GitHubReleases.PAGE,
                        new ClickEvent(ClickEvent.Action.OPEN_URL, GitHubReleases.PAGE)))
                .append(UiCommand.button("Dismiss", "Hide this message for " + DISMISSED.toDays() + " days",
                        new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ui " + DISMISS))));
    }

    static int dismiss(ServerPlayer player, long now) {
        pause(player, now, DISMISSED);
        player.sendSystemMessage(Component.literal("You will not see this message for " + DISMISSED.toDays() + " days.")
                .withStyle(ChatFormatting.GRAY));
        return 1;
    }

    private static void pause(ServerPlayer player, long now, Duration time) {
        CompoundTag saved = saved(player);
        saved.putLong(NEXT, now + time.toMillis());
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
    }

    // This part of the player data also survives a death.
    private static CompoundTag saved(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }
}
