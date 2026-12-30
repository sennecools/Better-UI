package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.senne.betterui.UpdateJoinScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ConnectScreen.class)
abstract class ConnectScreenMixin {
    // Every way to join a server goes through here, also a direct connection and other mods.
    @WrapMethod(method = "startConnecting")
    private static void betterui$ask(Screen parent, Minecraft minecraft, ServerAddress address, ServerData server, boolean quickPlay,
            @Nullable TransferState transfer, Operation<Void> original) {
        UpdateJoinScreen.ask(parent, transfer != null, () -> original.call(parent, minecraft, address, server, quickPlay, transfer));
    }
}
