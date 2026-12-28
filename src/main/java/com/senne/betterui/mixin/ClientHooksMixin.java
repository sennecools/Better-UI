package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.senne.betterui.MenuScale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ClientHooks.class)
abstract class ClientHooksMixin {
    // The public drawScreen draws every layer at once, and those can belong to different mods.
    @WrapMethod(method = "drawScreenInternal")
    private static void betterui$scale(Screen screen, GuiGraphics graphics, int mouseX, int mouseY, float partialTick,
            Operation<Void> original) {
        MenuScale.draw(screen, graphics, mouseX, mouseY, (x, y) -> original.call(screen, graphics, x, y, partialTick));
    }
}
