package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.senne.betterui.MenuScale;
import com.senne.betterui.NoticeKeys;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

// Keys carry no position, but other mods look up the mouse when one is pressed.
@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @WrapMethod(method = "keyPress")
    private void betterui$press(long window, int key, int scanCode, int action, int modifiers, Operation<Void> original) {
        if (!NoticeKeys.key(window, key, scanCode, action)) {
            MenuScale.run(minecraft.screen, () -> original.call(window, key, scanCode, action, modifiers));
        }
    }

    @WrapMethod(method = "charTyped")
    private void betterui$type(long window, int codePoint, int modifiers, Operation<Void> original) {
        if (!NoticeKeys.text()) {
            MenuScale.run(minecraft.screen, () -> original.call(window, codePoint, modifiers));
        }
    }
}
