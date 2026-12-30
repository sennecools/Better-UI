package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import org.joml.Matrix4f;

/** The level-up above the crosshair: two lines open, the level types out, small pluses drift and it all fades. */
@EventBusSubscriber(modid = "betterui", value = Dist.CLIENT)
final class LevelUpOverlay {
    private static final LevelUpQueue QUEUE = new LevelUpQueue();

    private static final String LABEL = "LEVEL UP";
    private static final int GOLD = 0xFFC23D;
    private static final int PALE_GOLD = 0xFFF3C4;
    private static final int TYPING = 0xFFE08A;
    private static final int WHITE = 0xFFFFFF;
    private static final int PLAIN_FROM = 0xA9B9E6;
    private static final int PLAIN_TO = 0x7F97FF;
    private static final int LINE_LENGTH = 50;
    private static final float NUMBER_SCALE = 3;
    static final int SHADE_WIDTH = 144;
    static final int SHADE_HEIGHT = 64;
    // Just above what the soft edge still has at the border of its grid, so that border is fully clear.
    private static final float SHADE_FLOOR = 0.045F;
    // Each plus: its place from the middle of the number line, and its strength.
    private static final float[][] PLUSES = {
            {-110, 10, 1F}, {-87, 26, 0.6F}, {-72, 3, 0.45F}, {110, 11, 1F},
            {86, 28, 0.6F}, {71, 1, 0.45F}, {134, -2, 0.5F}, {-135, -1, 0.5F}};

    private LevelUpOverlay() {
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        NoticeHandlers.level(data -> {
            LevelUpQueue.Notice notice = LevelUpQueue.read(data);
            if (notice != null) {
                QUEUE.add(notice, Util.getMillis());
            }
        });
    }

    @SubscribeEvent
    static void onRegisterLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("betterui", "level_up"), LevelUpOverlay::render);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        QUEUE.clear();
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft client = Minecraft.getInstance();
        LevelUpQueue.Frame frame = QUEUE.frame(client.screen != null, Util.getMillis());
        if (frame != null && !client.options.hideGui) {
            draw(g, client.font, frame.notice(), frame.seconds());
        }
    }

    static void draw(GuiGraphics g, Font font, LevelUpQueue.Notice notice, float t) {
        float out = clamp((t - LevelUpQueue.OUT_MILLIS / 1000F) / 0.4F);
        float left = 1 - out;
        int cx = g.guiWidth() / 2;
        int top = Math.max(12, g.guiHeight() / 2 - 70) - (int) (out * 8);
        shade(g, cx, top + 18, 150 * clamp(t / 0.4F) * left);
        heading(g, cx, top, t, left);
        number(g, font, cx, top + 12, notice.level(), t, left);
        if (t > 0.55F) {
            pluses(g, cx, top + 12, t, left);
        }
        if (t > 1.05F && !notice.unlocks().isEmpty()) {
            unlockLine(g, font, cx, top + 45, notice, left * clamp((t - 1.05F) / 0.25F));
        }
    }

    private static void heading(GuiGraphics g, int cx, int top, float t, float left) {
        float open = 1 - (float) Math.pow(1 - clamp(t / 0.35F), 3);
        int length = (int) (LINE_LENGTH * open);
        int edge = Ui.smallWidth(LABEL) / 2 + 5;
        int gold = argb(left, GOLD);
        g.fill(cx - edge - 1, top + 2, cx - edge + 1, top + 3, gold);
        g.fill(cx + edge - 1, top + 2, cx + edge + 1, top + 3, gold);
        g.fill(cx - edge - 3 - length, top + 2, cx - edge - 3, top + 3, gold);
        g.fill(cx + edge + 3, top + 2, cx + edge + 3 + length, top + 3, gold);
        int letters = Math.min(LABEL.length(), Math.max(0, (int) ((t - 0.12F) / 0.05F)));
        if (letters > 0) {
            Ui.small(g, LABEL.substring(0, letters), cx - Ui.smallWidth(LABEL) / 2, top, gold);
        }
    }

    private static void number(GuiGraphics g, Font font, int cx, int top, int level, float t, float left) {
        String full = "Level " + level;
        int letters = Math.min(full.length(), Math.max(0, (int) ((t - 0.3F) / 0.06F)));
        if (letters == 0 || alpha(left) < 4) {
            return;
        }
        Component text = letters < full.length()
                ? Component.literal(full.substring(0, letters)).withColor(TYPING)
                : gradient(full, PALE_GOLD, GOLD);
        g.pose().pushPose();
        g.pose().translate(cx - font.width(full) * NUMBER_SCALE / 2, top, 0);
        g.pose().scale(NUMBER_SCALE, NUMBER_SCALE, 1);
        g.drawString(font, text, 0, 0, argb(left, WHITE));
        g.pose().popPose();
    }

    private static void pluses(GuiGraphics g, int cx, int top, float t, float left) {
        int drift = (int) ((t - 0.55F) * 6) / 2;
        for (int i = 0; i < PLUSES.length; i++) {
            float strength = PLUSES[i][2];
            float seen = left * strength * clamp((t - 0.55F - i * 0.05F) / 0.25F);
            if (seen <= 0) {
                continue;
            }
            int color = argb(seen, GOLD);
            int x = cx + (int) PLUSES[i][0];
            int y = top + (int) PLUSES[i][1] - drift;
            if (strength == 1) {
                g.fill(x - 3, y, x + 4, y + 2, color);
                g.fill(x, y - 3, x + 2, y, color);
                g.fill(x, y + 2, x + 2, y + 5, color);
            } else {
                g.fill(x - 2, y, x + 3, y + 1, color);
                g.fill(x, y - 2, x + 1, y, color);
                g.fill(x, y + 1, x + 1, y + 3, color);
            }
        }
    }

    private static void unlockLine(GuiGraphics g, Font font, int cx, int top, LevelUpQueue.Notice notice, float seen) {
        if (alpha(seen) < 4) {
            return;
        }
        LevelUpQueue.Unlock first = notice.unlocks().get(0);
        String lead = first.label() + " unlocked: ";
        String more = notice.unlocks().size() > 1 ? " +" + (notice.unlocks().size() - 1) + " more" : "";
        String name = Ui.fit(font, first.name(), g.guiWidth() - 16 - font.width(lead) - font.width(more));
        int from = first.colors().isEmpty() ? PLAIN_FROM : first.colors().get(0);
        int to = first.colors().isEmpty() ? PLAIN_TO : first.colors().get(first.colors().size() - 1);
        Component line = Component.literal(lead).append(gradient(name, from, to)).append(more);
        g.drawString(font, line, cx - font.width(line) / 2, top, argb(seen, WHITE));
    }

    private static MutableComponent gradient(String text, int from, int to) {
        MutableComponent out = Component.empty();
        int[] letters = text.codePoints().toArray();
        for (int i = 0; i < letters.length; i++) {
            float place = letters.length == 1 ? 0 : (float) i / (letters.length - 1);
            out.append(Component.literal(Character.toString(letters[i]))
                    .withColor(FastColor.ARGB32.lerp(place, from, to) & WHITE));
        }
        return out;
    }

    // A soft dark ellipse behind the text, so it reads against a bright sky and the world still shows through.
    private static void shade(GuiGraphics g, int cx, int cy, float strength) {
        if (strength < 1) {
            return;
        }
        VertexConsumer buffer = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        int cell = 8;
        for (int x = -SHADE_WIDTH; x < SHADE_WIDTH; x += cell) {
            for (int y = -SHADE_HEIGHT; y < SHADE_HEIGHT; y += cell) {
                corner(buffer, pose, cx, cy, x, y, strength);
                corner(buffer, pose, cx, cy, x, y + cell, strength);
                corner(buffer, pose, cx, cy, x + cell, y + cell, strength);
                corner(buffer, pose, cx, cy, x + cell, y, strength);
            }
        }
        g.flush();
    }

    private static void corner(VertexConsumer buffer, Matrix4f pose, int cx, int cy, int x, int y, float strength) {
        buffer.addVertex(pose, cx + x, cy + y, 0).setColor((int) (strength * shadeAt(x, y)) << 24 | 0x080A12);
    }

    /** How dark the shade is at a place from its middle, from 0 to 1. */
    static float shadeAt(int x, int y) {
        float rx = 113;
        float ry = 35;
        float radius = (float) Math.hypot(x / rx, y / ry);
        float slope = (float) Math.hypot(x / (rx * rx), y / (ry * ry));
        float outside = radius < 0.01F ? -ry : (radius - 1) * radius / slope;
        float soft = 1 / (1 + (float) Math.exp(outside / 9));
        return Math.max(0, soft - SHADE_FLOOR) / (1 - SHADE_FLOOR);
    }

    private static int alpha(float seen) {
        return (int) (clamp(seen) * 255);
    }

    private static int argb(float seen, int rgb) {
        return alpha(seen) << 24 | rgb;
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }
}
