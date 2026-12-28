package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.senne.betterui.MenuScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Screen.class)
abstract class ScreenMixin {
    @WrapMethod(method = "init(Lnet/minecraft/client/Minecraft;II)V")
    private void betterui$init(Minecraft minecraft, int width, int height, Operation<Void> original) {
        MenuScale.layout((Screen) (Object) this, width, height, (w, h) -> original.call(minecraft, w, h));
    }

    @WrapMethod(method = "resize")
    private void betterui$resize(Minecraft minecraft, int width, int height, Operation<Void> original) {
        MenuScale.layout((Screen) (Object) this, width, height, (w, h) -> original.call(minecraft, w, h));
    }

    // A tick or a packet can rebuild a screen outside init and resize.
    @WrapMethod(method = "rebuildWidgets")
    private void betterui$rebuild(Operation<Void> original) {
        MenuScale.run((Screen) (Object) this, original::call);
    }
}
