package com.senne.betterui;

import com.senne.betterui.mixin.ToastComponentAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.jetbrains.annotations.Nullable;

/** Draws the notices below toasts, boss bars and effect icons, and only where no menu is open. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class NoticeOverlay {
    static final int WIDTH = 190;
    private static final int MARGIN = 2;
    private static final int GAP = 2;
    private static final int TOP = 12;
    private static final int TOAST_SLOT = 32;

    private static final NoticeQueue QUEUE = new NoticeQueue();
    private static final List<NoticeQueue.Entry> DRAWN = new ArrayList<>();
    private static long lastFrame;
    private static int bossBottom;
    private static int bossRight;

    private NoticeOverlay() {
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        NoticeHandlers.notices((kind, data) -> {
            NoticeQueue.Card card = NoticeQueue.Card.read(kind, data);
            if (card != null) {
                QUEUE.add(card, Util.getMillis());
            }
        });
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        QUEUE.clear();
        DRAWN.clear();
    }

    /** The topmost invitation on screen that keys can answer; null while a menu or the chat is open. */
    @Nullable
    static NoticeQueue.Card actionable() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null || hidden(minecraft)) {
            return null;
        }
        long now = Util.getMillis();
        for (NoticeQueue.Entry entry : DRAWN) {
            if (entry.answerable(now)) {
                return entry.card;
            }
        }
        return null;
    }

    static void dismiss(NoticeQueue.Card card) {
        QUEUE.dismiss(card);
    }

    @SubscribeEvent
    static void beforeGui(RenderGuiEvent.Pre event) {
        bossBottom = 0;
        bossRight = 0;
    }

    @SubscribeEvent
    static void onBossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        int half = Math.max(91, Minecraft.getInstance().font.width(event.getBossEvent().getName()) / 2 + 1);
        bossBottom = Math.max(bossBottom, event.getY() + 5);
        bossRight = Math.max(bossRight, event.getWindow().getGuiScaledWidth() / 2 + half);
    }

    @SubscribeEvent
    static void onRegisterLayers(RegisterGuiLayersEvent event) {
        // A layer of its own above the others: the HUD stacks layers in depth, so a later draw would sit under them.
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("betterui", "notices"),
                (g, delta) -> render(g));
    }

    private static boolean hidden(Minecraft minecraft) {
        return minecraft.player == null || minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen()
                || minecraft.options.keyPlayerList.isDown();
    }

    private static void render(GuiGraphics g) {
        Minecraft minecraft = Minecraft.getInstance();
        DRAWN.clear();
        if (hidden(minecraft) || minecraft.screen != null && !(minecraft.screen instanceof ChatScreen)) {
            return;
        }
        int top = top(((ToastComponentAccessor) minecraft.getToasts()).betterui$slots().length(), bossBottom, bossRight,
                g.guiWidth(), effectsBottom(minecraft));
        // With this many toasts the notices would hang in the lower half, so they wait.
        if (top > g.guiHeight() / 2) {
            return;
        }
        long now = Util.getMillis();
        long millis = Math.clamp(now - lastFrame, 0, 100);
        lastFrame = now;
        int y = top;
        for (NoticeQueue.Entry entry : QUEUE.advance(millis, g.guiHeight() - top, GAP, NoticeArt::height)) {
            int x = g.guiWidth() - WIDTH - MARGIN + Math.round(entry.outside() * (WIDTH + MARGIN + 2));
            if (x < g.guiWidth()) {
                DRAWN.add(entry);
            }
            y += NoticeArt.render(g, entry.card, x, y, entry.seen() / 1000.0, entry.elapsed(now)) + GAP;
        }
    }

    /** The first free row: {@code toastSlots} are the toast rows in use and the bars only count when they reach this far right. */
    static int top(int toastSlots, int bossBottom, int bossRight, int width, int effectsBottom) {
        int top = Math.max(TOP, effectsBottom + 3);
        if (toastSlots > 0) {
            top = Math.max(top, toastSlots * TOAST_SLOT + 4);
        }
        if (bossRight > width - WIDTH - 4) {
            top = Math.max(top, bossBottom + 4);
        }
        return top;
    }

    // Where vanilla draws the icons: good effects in the first row, the others below it.
    private static int effectsBottom(Minecraft minecraft) {
        int bottom = 0;
        for (MobEffectInstance effect : minecraft.player.getActiveEffects()) {
            if (effect.showIcon()) {
                bottom = Math.max(bottom, effect.getEffect().value().isBeneficial() ? 25 : 51);
            }
        }
        return bottom;
    }
}
