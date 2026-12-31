package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Draws the lit stage with the local player and their name tag, shared by Home and Wardrobe. */
final class PlayerStage {
    /** Height at the bottom that stays free for the actions and progress of the caller. */
    static final int RESERVED = 64;
    private static final int TOP = 0xFF141926;
    private static final int BOTTOM = 0xFF10141F;
    private static final int BEVEL = 0xFF2C3547;
    private static final int EDGE = 0xFF090C12;
    private static final int EDGE_HEIGHT = 2;
    private static final int VIGNETTE = 0x48000000;
    private static final int LIGHT = 0x486F8FD8;
    private static final int SHADOW = 0x78000000;
    private static final int BAR = 0xB00A0D14;
    private static final int TEXT = 0xFFE6E8EC;

    private static final int MARGIN = 8;
    private static final int PAD = 5;
    private static final int GLYPH = 8;
    private static final int BAR_HEIGHT = 14;

    // Sizes of the player in blocks, so they grow with the scale.
    private static final float FIGURE_HEIGHT = 2.2F;
    private static final float FIGURE_WIDTH = 1.4F;
    private static final float FEET = 0.1375F;
    private static final float REACH = 1.3F;
    private static final float Y_OFFSET = 0.0625F;
    private static final float ENTITY_Z = 50;
    private static final int RIM_POINTS = 32;

    /** What the name line shows: the whole decorated name, and the plate its player name stands on. */
    record Tag(Component name, @Nullable NamePlates.Plate plate) {
    }

    private PlayerStage() {
    }

    static void render(GuiGraphics g, int x, int y, int width, int height, int mouseX, int mouseY,
            @Nullable Tag tag, String trailParticle, @Nullable GuiParticles.Burst burst) {
        render(g, x, y, width, height, mouseX, mouseY, tag, trailParticle, burst, 1);
    }

    /** {@code pop} scales the player around the feet, for a fresh equip. */
    static void render(GuiGraphics g, int x, int y, int width, int height, int mouseX, int mouseY,
            @Nullable Tag tag, String trailParticle, @Nullable GuiParticles.Burst burst, float pop) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int floor = y + height - RESERVED;
        int scale = (int) Math.min((floor - y - MARGIN - BAR_HEIGHT) / FIGURE_HEIGHT, width / FIGURE_WIDTH);
        backdrop(g, x, y, width, height);
        if (scale > 0) {
            float centerX = x + width / 2F;
            float feet = floor - FEET * scale;
            ellipse(g, centerX, feet, 0.7F * scale, FEET * scale, LIGHT);
            ellipse(g, centerX, feet, 0.35F * scale, 0.07F * scale, SHADOW);
        }
        g.fill(x, y, x + width, y + 1, BEVEL);
        g.fill(x, y + height - EDGE_HEIGHT, x + width, y + height, EDGE);
        if (scale <= 0) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        int head = floor - Math.round(FIGURE_HEIGHT * scale);
        if (minecraft.player != null) {
            g.pose().pushPose();
            // A figure this large would otherwise sink into the backdrop when it leans back.
            g.pose().translate(0, 0, REACH * scale - ENTITY_Z);
            try (Motion.Scope popped = Motion.scaled(g, x + width / 2F, floor - FEET * scale, pop)) {
                InventoryScreen.renderEntityInInventoryFollowsMouse(g, x, head, x + width, floor, scale, Y_OFFSET,
                        mouseX, mouseY, minecraft.player);
            }
            g.pose().popPose();
            // The figure tilts around its feet by this angle, and the particles have to pass in front of and behind it.
            float tilt = (float) Math.atan(((head + floor) / 2F - mouseY) / 40F) * 20 * Mth.DEG_TO_RAD;
            g.enableScissor(x, y, x + width, floor);
            GuiParticles.around(g, new GuiParticles.Stand(x + width / 2F, floor - FEET * scale, REACH * scale, scale, Mth.sin(tilt)),
                    trailParticle, burst, Util.getMillis());
            g.disableScissor();
        }
        if (tag != null) {
            nameTag(g, UiFonts.select(minecraft.font), tag, x, width, head, 2 * REACH * scale);
        }
    }

    private static void backdrop(GuiGraphics g, int x, int y, int width, int height) {
        int side = width / 4;
        int cap = height / 6;
        g.fillGradient(x, y, x + width, y + height, TOP, BOTTOM);
        g.fillGradient(x, y, x + width, y + cap, VIGNETTE, 0);
        g.fillGradient(x, y + height - cap, x + width, y + height, 0, VIGNETTE);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        // Gradients only run downwards, so the sides are drawn a quarter turn to the left.
        g.pose().mulPose(Axis.ZP.rotationDegrees(-90));
        g.fillGradient(-height, 0, 0, side, VIGNETTE, 0);
        g.fillGradient(-height, width - side, 0, width, 0, VIGNETTE);
        g.pose().popPose();
    }

    // Fades from the colour in the middle to nothing at the rim; every quad covers two slices.
    private static void ellipse(GuiGraphics g, float x, float y, float radiusX, float radiusY, int color) {
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = g.pose().last().pose();
        int faded = MenuPainter.alpha(color, 0);
        for (int slice = 0; slice < RIM_POINTS; slice += 2) {
            out.addVertex(pose, x, y, 0).setColor(color);
            for (int point = slice; point <= slice + 2; point++) {
                float angle = -Mth.TWO_PI * point / RIM_POINTS;
                out.addVertex(pose, x + Mth.cos(angle) * radiusX, y + Mth.sin(angle) * radiusY, 0).setColor(faded);
            }
        }
    }

    /** The scale at which a name line of {@code contentWidth} pixels, plate or bar padding included, fits the stage. */
    static float nameScale(int width, int contentWidth) {
        return Math.min(1F, (float) (width - 2 * MARGIN) / contentWidth);
    }

    /** The name line standing on {@code bottom}; the dark bar stops where a name plate is its own backdrop. */
    static void nameTag(GuiGraphics g, Font font, Tag tag, int x, int width, int bottom, float z) {
        int textWidth = NameBadges.width(font, tag.name(), tag.plate());
        if (width <= 2 * MARGIN || textWidth == 0) {
            return;
        }
        NameBadges.Span plate = tag.plate() == null ? null : NameBadges.plateSpan(font, tag.name(), tag.plate());
        int left = plate == null || plate.from() > 0 ? PAD : 0;
        int right = plate == null || plate.to() < textWidth ? PAD : 0;
        int content = left + textWidth + right;
        float scale = nameScale(width, content);
        g.pose().pushPose();
        g.pose().translate(x + (width - Math.round(content * scale)) / 2 + left * scale, bottom - BAR_HEIGHT * scale, z);
        g.pose().scale(scale, scale, 1);
        if (plate == null) {
            g.fill(-PAD, 0, textWidth + PAD, BAR_HEIGHT, BAR);
        } else {
            if (left > 0) {
                g.fill(-PAD, 0, plate.from(), BAR_HEIGHT, BAR);
            }
            if (right > 0) {
                g.fill(plate.to(), 0, textWidth + PAD, BAR_HEIGHT, BAR);
            }
        }
        int textY = (BAR_HEIGHT - GLYPH) / 2;
        if (!NameBadges.draw(g, font, tag.name(), 0, textY, TEXT, tag.plate())) {
            g.drawString(font, tag.name(), 0, textY, TEXT, false);
        }
        g.pose().popPose();
    }
}
