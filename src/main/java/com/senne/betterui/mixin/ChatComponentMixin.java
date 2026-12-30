package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.senne.betterui.ChatAnimation;
import com.senne.betterui.ChatConfig;
import com.senne.betterui.ChatIcons;
import com.senne.betterui.ChatLayout;
import com.senne.betterui.ChatLine;
import com.senne.betterui.DiscordChat;
import com.senne.betterui.UiFonts;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
abstract class ChatComponentMixin {
    @Unique
    private final ChatAnimation betterui$animation = new ChatAnimation();

    // Before the message is laid out or stored, and after other mods changed its text.
    @ModifyExpressionValue(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V", at = @At(value = "NEW", target = "net/minecraft/client/GuiMessage"))
    private GuiMessage betterui$tag(GuiMessage message) {
        return DiscordChat.arrive(message);
    }

    // Laying out again skips addMessage, so only messages that are really new start an animation.
    @WrapOperation(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessageToDisplayQueue(Lnet/minecraft/client/GuiMessage;)V"))
    private void betterui$arrive(ChatComponent chat, GuiMessage message, Operation<Void> original) {
        betterui$animation.arrive(message, Util.getMillis());
        original.call(chat, message);
    }

    @ModifyExpressionValue(method = "addMessageToDisplayQueue", at = @At(value = "NEW", target = "net/minecraft/client/GuiMessage$Line"))
    private GuiMessage.Line betterui$follow(GuiMessage.Line line, @Local(argsOnly = true) GuiMessage message) {
        betterui$animation.follow(line, message);
        return line;
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void betterui$frame(CallbackInfo callback, @Local(argsOnly = true) boolean focused) {
        betterui$animation.frame(Util.getMillis(), focused);
    }

    // Every font read, because text that is measured and drawn with different fonts wraps and clicks in the wrong place.
    @ModifyExpressionValue(method = {"render", "addMessageToDisplayQueue", "getTagIconLeft", "getClickedComponentStyleAt"}, at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;font:Lnet/minecraft/client/gui/Font;"), require = 5)
    private Font betterui$font(Font font) {
        return UiFonts.select(font);
    }

    // The lines and the queue below them; the fill in between is the colored bar of a message tag.
    @WrapOperation(method = "render", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 2)}, require = 2)
    private void betterui$tint(GuiGraphics graphics, int left, int top, int right, int bottom, int color, Operation<Void> original) {
        original.call(graphics, left, top, right, bottom, ChatLine.background(color));
    }

    // The vanilla opacity also fades the background, and vanilla skips lines too faint for the font to draw transparent.
    @ModifyVariable(method = "render", at = @At("STORE"), ordinal = 3)
    private double betterui$fade(double opacity, @Local GuiMessage.Line line) {
        return opacity * betterui$animation.opacity(line);
    }

    @WrapOperation(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ComponentRenderUtils;wrapComponents(Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/client/gui/Font;)Ljava/util/List;"))
    private List<FormattedCharSequence> betterui$wrap(FormattedText content, int maxWidth, Font font,
            Operation<List<FormattedCharSequence>> original) {
        return ChatConfig.overridesEnabled() && content instanceof Component message
                ? ChatLayout.wrap(message, maxWidth, font, text -> original.call(text, maxWidth, font))
                : original.call(content, maxWidth, font);
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)I"))
    private int betterui$draw(GuiGraphics graphics, Font font, FormattedCharSequence line, int x, int y, int color,
            Operation<Integer> original, @Local GuiMessage.Line message) {
        if (!ChatConfig.overridesEnabled()) {
            return original.call(graphics, font, line, x, y, color);
        }
        graphics.pose().pushPose();
        graphics.pose().translate(betterui$animation.offset(message), 0, 0);
        int end = line instanceof ChatLine own
                ? own.draw(graphics, font, x, y, color >>> 24, (text, textX) -> original.call(graphics, font, text, textX, y, color))
                : original.call(graphics, font, line, x, y, color);
        graphics.pose().popPose();
        return end;
    }

    @WrapOperation(method = "getTagIconLeft", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Lnet/minecraft/util/FormattedCharSequence;)I"))
    private int betterui$width(Font font, FormattedCharSequence line, Operation<Integer> original) {
        return ChatConfig.overridesEnabled() && line instanceof ChatLine own ? own.width(font.getSplitter()) : original.call(font, line);
    }

    @WrapOperation(method = "getClickedComponentStyleAt", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/StringSplitter;componentStyleAtWidth(Lnet/minecraft/util/FormattedCharSequence;I)Lnet/minecraft/network/chat/Style;"))
    private Style betterui$styleAt(StringSplitter splitter, FormattedCharSequence line, int x, Operation<Style> original) {
        return ChatConfig.overridesEnabled() && line instanceof ChatLine own ? own.styleAt(splitter, x) : original.call(splitter, line, x);
    }

    @ModifyReturnValue(method = "getClickedComponentStyleAt", at = @At("RETURN"))
    private Style betterui$hideMarker(Style style) {
        return ChatIcons.withoutMarker(DiscordChat.withoutMarker(style));
    }
}
