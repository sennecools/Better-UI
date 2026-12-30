package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.senne.betterui.ChatConfig;
import com.senne.betterui.Showcase;
import com.senne.betterui.TabList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerTabOverlay.class)
abstract class PlayerTabOverlayMixin {
    @Shadow
    @Nullable
    private Component header;
    @Shadow
    @Nullable
    private Component footer;

    @Shadow
    private List<PlayerInfo> getPlayerInfos() {
        throw new AssertionError();
    }

    @Shadow
    public abstract Component getNameForDisplay(PlayerInfo player);

    @ModifyReturnValue(method = "getPlayerInfos", at = @At("RETURN"))
    private List<PlayerInfo> betterui$showcase(List<PlayerInfo> online) {
        return ChatConfig.overridesEnabled() ? Showcase.withPlayers(online) : online;
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void betterui$render(GuiGraphics graphics, int width, Scoreboard scoreboard, @Nullable Objective objective,
            CallbackInfo callback) {
        if (ChatConfig.overridesEnabled()) {
            TabList.render(graphics, getPlayerInfos(), scoreboard, objective, header, footer, this::getNameForDisplay);
            callback.cancel();
        }
    }
}
