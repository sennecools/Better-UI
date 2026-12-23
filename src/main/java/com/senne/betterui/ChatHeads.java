package com.senne.betterui;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Optional;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;

/** Draws the face or Discord avatar of a chat sender. */
final class ChatHeads {
    static final int SIZE = 8;
    private static final Pattern LINK = Pattern.compile("https://[^\\s<>\"]+");

    private ChatHeads() {
    }

    /** False when there is no head to show, or it is still loading. */
    static boolean draw(GuiGraphics g, Component original, ChatTokens.Sender sender, int x, int y, int alpha) {
        PlayerInfo player = sender.discord() ? null : skinned(sender.name());
        if (player != null) {
            g.setColor(1, 1, 1, alpha / 255F);
            RenderSystem.enableBlend();
            PlayerFaceRenderer.draw(g, player.getSkin(), x, y, SIZE);
            g.setColor(1, 1, 1, 1);
            return true;
        }
        String url = sender.discord() ? discordAvatar(original, sender) : ChatUrls.head(sender.name());
        ChatMedia.Frame frame = url == null ? null : ChatMedia.get(url);
        if (frame == null) {
            return false;
        }
        if (sender.discord()) {
            frame.drawCircle(g, x, y, SIZE, alpha);
        } else {
            frame.draw(g, x, y, SIZE, SIZE, alpha);
        }
        return true;
    }

    // Tab entries mirrored from other servers can lack a skin and would show a default face.
    @Nullable
    private static PlayerInfo skinned(String name) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo player = connection == null ? null : connection.getPlayerInfo(name);
        return player != null && player.getProfile().getProperties().containsKey("textures") ? player : null;
    }

    /** Ignores the message and quoted reply, where anyone could post the avatar of someone else. */
    @Nullable
    static String discordAvatar(Component original, ChatTokens.Sender sender) {
        int name = sender.start();
        int line = original.getString().lastIndexOf('\n', name) + 1;
        return avatarBetween(original, name, name + sender.name().length())
                .or(() -> avatarBetween(original, line, name))
                .orElse(null);
    }

    private static Optional<String> avatarBetween(Component original, int from, int to) {
        int[] end = {0};
        return original.visit((style, text) -> {
            int start = end[0];
            end[0] += text.length();
            return start < to && end[0] > from ? links(style).filter(ChatUrls::avatar).findFirst() : Optional.empty();
        }, Style.EMPTY);
    }

    private static Stream<String> links(Style style) {
        ClickEvent click = style.getClickEvent();
        HoverEvent hover = style.getHoverEvent();
        Component tooltip = hover == null ? null : hover.getValue(HoverEvent.Action.SHOW_TEXT);
        return Stream.concat(
                click != null && click.getAction() == ClickEvent.Action.OPEN_URL ? Stream.of(click.getValue()) : Stream.empty(),
                tooltip == null ? Stream.empty() : LINK.matcher(tooltip.getString()).results().map(MatchResult::group));
    }
}
