package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.senne.betterui.MenuScale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LoadingOverlay.class)
abstract class LoadingOverlayMixin {
    // The overlay draws the screen below it without ClientHooks. Not required, because mods with their own loading screen change this too.
    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private void betterui$scale(Screen screen, GuiGraphics graphics, int mouseX, int mouseY, float partialTick,
            Operation<Void> original) {
        boolean ours = MenuScale.applies(screen);
        MenuScale.draw(screen, graphics, ours ? Integer.MAX_VALUE : mouseX, ours ? Integer.MAX_VALUE : mouseY,
                (x, y) -> original.call(screen, graphics, x, y, partialTick));
    }
}
