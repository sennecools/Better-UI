package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.senne.betterui.MenuScale;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    // Sets the player's own scale, also when a menu of ours causes the resize.
    @WrapMethod(method = "resizeDisplay")
    private void betterui$scale(Operation<Void> original) {
        MenuScale.run(null, () -> original.call());
    }
}
