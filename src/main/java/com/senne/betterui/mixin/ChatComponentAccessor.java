package com.senne.betterui.mixin;

import java.util.List;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
    @Accessor("allMessages")
    List<GuiMessage> betterui$messages();

    @Accessor("trimmedMessages")
    List<GuiMessage.Line> betterui$lines();

    @Accessor("chatScrollbarPos")
    int betterui$scroll();

    @Accessor("newMessageSinceScroll")
    boolean betterui$unread();

    @Accessor("newMessageSinceScroll")
    void betterui$setUnread(boolean unread);

    @Invoker("refreshTrimmedMessages")
    void betterui$layOut();
}
