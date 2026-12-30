package com.senne.betterui;

import com.senne.betterui.mixin.ToastComponentAccessor;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** Draws the notices below toasts, boss bars and effect icons, and only where no menu is open. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class NoticeOverlay {
    static final int WIDTH = 180;
    private static final int LOW = 37;
    private static final int GAP = 7;
    private static final int TOP = 12;
    private static final int TOAST_SLOT = 32;
    private static final int TEXT_X = 37;
    private static final int TEXT_Y = 15;
    private static final int TEXT_WIDTH = WIDTH - TEXT_X - 6;
    private static final int ROW = 10;
    private static final int FILL = 0xEE141A29;
    private static final int EDGE = 0xFF05070C;
    private static final int PLATE = 0xFF0B0F19;
    private static final int MONEY = 0xFFFFB938;
    private static final int HINT = 0xFF9AA6BF;

    private static final NoticeQueue QUEUE = new NoticeQueue();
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
                QUEUE.add(card);
            }
        });
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        QUEUE.clear();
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

    private static void render(GuiGraphics g) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen()
                || minecraft.options.keyPlayerList.isDown()
                || minecraft.screen != null && !(minecraft.screen instanceof ChatScreen)) {
            return;
        }
        int top = top(((ToastComponentAccessor) minecraft.getToasts()).betterui$slots().length(), bossBottom, bossRight,
                g.guiWidth(), effectsBottom(minecraft));
        // With this many toasts the notices would hang in the lower half, so they wait.
        if (top > g.guiHeight() / 2) {
            return;
        }
        long now = Util.getMillis();
        QUEUE.advance(Math.clamp(now - lastFrame, 0, 100));
        lastFrame = now;
        int y = top;
        for (NoticeQueue.Entry entry : QUEUE.shown()) {
            y += draw(g, minecraft, entry.card, g.guiWidth() - WIDTH + Math.round(entry.outside() * (WIDTH + 2)), y) + GAP;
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

    private static int draw(GuiGraphics g, Minecraft minecraft, NoticeQueue.Card card, int x, int y) {
        Font font = minecraft.font;
        List<String> lines = Ui.wrap(font, card.text(), TEXT_WIDTH, 3);
        int rows = lines.size() + (card.money() == null ? 0 : 1) + (card.hint() == null ? 0 : 1);
        int height = Math.max(LOW, TEXT_Y + rows * ROW + 2);
        g.fill(x - 1, y - 1, x + WIDTH, y, EDGE);
        g.fill(x - 1, y + height, x + WIDTH, y + height + 1, EDGE);
        g.fill(x - 1, y, x, y + height, EDGE);
        g.fill(x + 80, y, x + WIDTH, y + height, FILL);
        int glow = FastColor.ARGB32.lerp(0.7F, card.accent() & 0xFFFFFF | 0xEE000000, FILL);
        for (int step = 0; step < 40; step++) {
            g.fill(x + step * 2, y, x + step * 2 + 2, y + height, FastColor.ARGB32.lerp(step / 39F, glow, FILL));
        }
        g.fill(x, y, x + 2, y + height, card.accent());
        g.fill(x + 7, y + 6, x + 32, y + 31, PLATE);
        if (card.head() != null) {
            PlayerFaceRenderer.draw(g, skin(minecraft, card), x + 11, y + 10, 16);
        } else {
            g.renderItem(ChatIcons.stack(card.picture()), x + 11, y + 10);
        }
        Ui.small(g, card.title(), x + TEXT_X, y + 6, card.accent());
        int row = y + TEXT_Y;
        for (String line : lines) {
            g.drawString(font, line, x + TEXT_X, row, 0xFFFFFFFF);
            row += ROW;
        }
        if (card.money() != null) {
            ShopArt.icon(g, ShopArt.Icon.COIN, x + TEXT_X, row, 1, UiPalette.GOLD);
            g.drawString(font, Ui.fit(font, card.money(), TEXT_WIDTH - 11), x + TEXT_X + 11, row, MONEY);
            row += ROW;
        }
        if (card.hint() != null) {
            g.drawString(font, Ui.fit(font, card.hint(), TEXT_WIDTH), x + TEXT_X, row, HINT);
        }
        return height;
    }

    private static PlayerSkin skin(Minecraft minecraft, NoticeQueue.Card card) {
        PlayerInfo player = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(card.head());
        return player != null ? player.getSkin() : DefaultPlayerSkin.get(card.head());
    }
}
