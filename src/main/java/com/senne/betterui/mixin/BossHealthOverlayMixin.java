package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.senne.betterui.EventOverlay;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BossHealthOverlay.class)
abstract class BossHealthOverlayMixin {
    @ModifyExpressionValue(method = "render", at = @At(value = "CONSTANT", args = "intValue=12", ordinal = 0))
    private int betterui$belowEvent(int top, GuiGraphics graphics) {
        return top + EventOverlay.bossBarOffset(graphics.guiWidth());
    }

    // Bars stop at a third of this height, so that limit moves down as far as the bars do.
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;guiHeight()I"))
    private int betterui$sameNumberOfBars(int height, GuiGraphics graphics) {
        return height + 3 * EventOverlay.bossBarOffset(graphics.guiWidth());
    }
}
