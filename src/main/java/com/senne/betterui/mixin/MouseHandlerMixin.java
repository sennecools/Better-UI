package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.senne.betterui.MenuScale;
import com.senne.betterui.NoticeKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @WrapMethod(method = "onPress")
    private void betterui$press(long window, int button, int action, int modifiers, Operation<Void> original) {
        if (!NoticeKeys.mouse(window, button, action)) {
            MenuScale.run(minecraft.screen, () -> original.call(window, button, action, modifiers));
        }
    }

    @WrapMethod(method = "onScroll")
    private void betterui$scroll(long window, double x, double y, Operation<Void> original) {
        MenuScale.run(minecraft.screen, () -> original.call(window, x, y));
    }

    // Moves and drags reach the screen from here; onMove only adds up raw window distances.
    @WrapMethod(method = "handleAccumulatedMovement")
    private void betterui$move(Operation<Void> original) {
        MenuScale.run(minecraft.screen, original::call);
    }
}
