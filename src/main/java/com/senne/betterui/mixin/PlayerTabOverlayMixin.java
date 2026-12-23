package com.senne.betterui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.senne.betterui.ChatConfig;
import com.senne.betterui.NameBadges;
import com.senne.betterui.Showcase;
import com.senne.betterui.TabPlaytime;
import com.senne.betterui.UiFonts;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerTabOverlay.class)
abstract class PlayerTabOverlayMixin {
    @Unique
    private static final int betterui$PANEL = 0xD02B2D31;
    @Unique
    private static final int betterui$ROW = 0x12FFFFFF;
    @Unique
    private static final int betterui$VANILLA_ROW = 0x20FFFFFF;
    @Unique
    private static final int betterui$CORNER = 2;
    // How far modern glyphs and their shadows can reach above and below their line.
    @Unique
    private static final int betterui$OVERHANG = 2;
    @Shadow
    @Nullable
    private Component header;
    @Shadow
    @Nullable
    private Component footer;

    @ModifyReturnValue(method = "getPlayerInfos", at = @At("RETURN"))
    private List<PlayerInfo> betterui$showcase(List<PlayerInfo> online) {
        return ChatConfig.overridesEnabled() ? Showcase.withPlayers(online) : online;
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void betterui$start(GuiGraphics graphics, int width, Scoreboard scoreboard, @Nullable Objective objective,
            CallbackInfo callback, @Share("columns") LocalRef<TabPlaytime.Columns> columns) {
        if (ChatConfig.overridesEnabled()) {
            columns.set(new TabPlaytime.Columns(objective == null ? null : objective.getRenderType()));
        }
    }

    @ModifyExpressionValue(method = {"render", "renderTablistScore", "renderTablistHearts"}, at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;font:Lnet/minecraft/client/gui/Font;", opcode = Opcodes.GETFIELD))
    private Font betterui$font(Font font) {
        return UiFonts.select(font);
    }

    // Ordinal 0 measures the player name, ordinal 1 its score.
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Lnet/minecraft/network/chat/FormattedText;)I", ordinal = 0))
    private int betterui$width(Font font, FormattedText text, Operation<Integer> original,
            @Share("columns") LocalRef<TabPlaytime.Columns> columns) {
        return columns.get() != null && text instanceof Component line ? columns.get().add(font, line) : original.call(font, text);
    }

    // Ordinal 0 is the widest name, ordinal 1 the widest score.
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I", ordinal = 1))
    private int betterui$scoreWidth(int width, @Share("columns") LocalRef<TabPlaytime.Columns> columns) {
        if (columns.get() != null) {
            columns.get().setScoreWidth(width);
        }
        return width;
    }

    // Ordinal 0 is the background of the header, 1 that of the list, 2 that of a row and 3 that of the footer.
    @WrapOperation(method = "render", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 1),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 3)})
    private void betterui$panel(GuiGraphics graphics, int left, int top, int right, int bottom, int color, Operation<Void> original,
            @Share("panelParts") LocalIntRef parts) {
        if (!ChatConfig.modern()) {
            original.call(graphics, left, top, right, bottom, color);
            return;
        }
        // The parts touch each other, so only the outer corners of the first and the last one are round.
        parts.set(parts.get() + 1);
        boolean first = parts.get() == 1;
        boolean last = parts.get() == 1 + (header == null ? 0 : 1) + (footer == null ? 0 : 1);
        int corner = Math.min(betterui$CORNER, (bottom - top) / 2);
        int from = first ? top + corner : top;
        int to = last ? bottom - corner : bottom;
        for (int inset = 1; inset <= corner; inset++) {
            if (first) {
                original.call(graphics, left + inset, from - inset, right - inset, from - inset + 1, betterui$PANEL);
            }
            if (last) {
                original.call(graphics, left + inset, to + inset - 1, right - inset, to + inset, betterui$PANEL);
            }
        }
        original.call(graphics, left, from, right, to, betterui$PANEL);
    }

    // Any other color comes from the text background in the accessibility settings.
    @ModifyArg(method = "render", index = 4, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 2))
    private int betterui$rowColor(int color) {
        return ChatConfig.modern() && color == betterui$VANILLA_ROW ? betterui$ROW : color;
    }

    @ModifyArg(method = "render", index = 2, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 2))
    private int betterui$rowEnd(int right, @Share("rowEnd") LocalIntRef rowEnd) {
        rowEnd.set(right);
        return right;
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)I"))
    private int betterui$draw(GuiGraphics graphics, Font font, Component line, int x, int y, int color, Operation<Integer> original,
            @Share("columns") LocalRef<TabPlaytime.Columns> columns, @Share("rowEnd") LocalIntRef rowEnd,
            @Share("row") LocalRef<TabPlaytime.Row> placed) {
        if (columns.get() == null) {
            return original.call(graphics, font, line, x, y, color);
        }
        TabPlaytime playtime = TabPlaytime.of(line);
        Component name = playtime == null ? line : playtime.name();
        TabPlaytime.Row row = columns.get().row(font, playtime, x, rowEnd.get());
        placed.set(row);
        int end = x + NameBadges.width(font, name);
        boolean cut = row != null && end > row.nameEnd();
        if (cut) {
            int overhang = ChatConfig.modern() ? betterui$OVERHANG : 0;
            graphics.enableScissor(x, y - overhang, Math.max(x, row.nameEnd()), y + font.lineHeight + overhang);
        }
        if (!NameBadges.draw(graphics, font, name, x, y, color)) {
            original.call(graphics, font, name, x, y, color);
        }
        if (cut) {
            graphics.disableScissor();
        }
        if (playtime != null) {
            graphics.drawString(font, playtime.hours(), row.hoursX(), y, color);
        }
        return end;
    }

    @ModifyArg(method = "render", index = 3, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;renderTablistScore(Lnet/minecraft/world/scores/Objective;ILnet/minecraft/client/gui/components/PlayerTabOverlay$ScoreDisplayEntry;IILjava/util/UUID;Lnet/minecraft/client/gui/GuiGraphics;)V"))
    private int betterui$scoreStart(int x, @Share("row") LocalRef<TabPlaytime.Row> row) {
        return row.get() == null ? x : row.get().scoreX();
    }

    @ModifyArg(method = "render", index = 4, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;renderTablistScore(Lnet/minecraft/world/scores/Objective;ILnet/minecraft/client/gui/components/PlayerTabOverlay$ScoreDisplayEntry;IILjava/util/UUID;Lnet/minecraft/client/gui/GuiGraphics;)V"))
    private int betterui$scoreEnd(int x, @Share("row") LocalRef<TabPlaytime.Row> row) {
        return row.get() == null ? x : row.get().scoreEnd();
    }
}
