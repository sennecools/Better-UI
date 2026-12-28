package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.senne.betterui.MenuScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    // Sets the player's own scale, also when a menu of ours causes the resize.
    @WrapMethod(method = "resizeDisplay")
    private void betterui$scale(Operation<Void> original) {
        MenuScale.run(null, () -> original.call());
    }

    // Other mods, such as FancyMenu, give the next screen a scale of its own in here, and that has to outlive our click.
    @WrapMethod(method = "setScreen")
    private void betterui$open(@Nullable Screen screen, Operation<Void> original) {
        MenuScale.run(null, () -> original.call(screen));
    }
}
