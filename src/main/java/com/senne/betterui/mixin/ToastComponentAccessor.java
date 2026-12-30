package com.senne.betterui.mixin;

import java.util.BitSet;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ToastComponent.class)
public interface ToastComponentAccessor {
    @Accessor("occupiedSlots")
    BitSet betterui$slots();
}
