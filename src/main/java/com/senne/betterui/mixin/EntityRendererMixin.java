package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.senne.betterui.ChatConfig;
import com.senne.betterui.NameBadges;
import com.senne.betterui.UiFonts;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
    @Unique
    private Component betterui$playerName;

    // PlayerRenderer also sends the below-name score through renderNameTag, so only the component passed here is the name.
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;renderNameTag(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V"))
    private void betterui$nameTag(EntityRenderer<?> renderer, Entity entity, Component name, PoseStack pose,
            MultiBufferSource buffers, int light, float partialTick, Operation<Void> original) {
        Component shown = ChatConfig.overridesEnabled() && entity instanceof AbstractClientPlayer player
                ? NameBadges.nameTag(renderer.getFont(), player, name) : name;
        betterui$playerName = ChatConfig.overridesEnabled() && entity instanceof Player ? shown : null;
        original.call(renderer, entity, shown, pose, buffers, light, partialTick);
        betterui$playerName = null;
    }

    // Also covers the below-name score, so both lines above a player share one font.
    @ModifyExpressionValue(method = "renderNameTag", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;getFont()Lnet/minecraft/client/gui/Font;"))
    private Font betterui$font(Font font) {
        return betterui$playerName == null ? font : UiFonts.select(font);
    }

    @WrapOperation(method = "renderNameTag", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Lnet/minecraft/network/chat/FormattedText;)I"))
    private int betterui$width(Font font, FormattedText text, Operation<Integer> original) {
        return text == betterui$playerName ? NameBadges.worldWidth(font, betterui$playerName) : original.call(font, text);
    }

    @WrapOperation(method = "renderNameTag", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;drawInBatch(Lnet/minecraft/network/chat/Component;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)I"))
    private int betterui$draw(Font font, Component text, float x, float y, int color, boolean shadow, Matrix4f pose,
            MultiBufferSource buffers, Font.DisplayMode mode, int background, int light, Operation<Integer> original) {
        return text == betterui$playerName
                        && NameBadges.drawInWorld(font, text, x, y, color, pose, buffers, mode, background, light)
                ? (int) x + NameBadges.worldWidth(font, text)
                : original.call(font, text, x, y, color, shadow, pose, buffers, mode, background, light);
    }
}
