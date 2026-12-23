package com.senne.betterui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/** Draws a square chat image as a circle with a smooth edge. */
final class RoundAvatar {
    static final int SEGMENTS = 48;
    private static final int OPAQUE = 0xFFFFFFFF;
    private static final int CLEAR = 0x00FFFFFF;

    private RoundAvatar() {
    }

    /** Like {@link GuiGraphics#blit}, leaves blending and color to the caller. */
    static void blit(GuiGraphics graphics, ResourceLocation texture, int x, int y, int size) {
        Matrix4f pose = graphics.pose().last().pose();
        float pixel = (float) (1 / (Minecraft.getInstance().getWindow().getGuiScale() * pose.m00()));
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
        circle(buffer, pose, x, y, size, pixel);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    /** Fades out over the outermost {@code fade} units, so the circle never leaves its square. */
    static void circle(VertexConsumer out, Matrix4f pose, int x, int y, int size, float fade) {
        float outer = size / 2F;
        float inner = Math.max(0, outer - fade);
        Rim rim = new Rim(out, pose, x, y, size);
        for (int segment = 0; segment < SEGMENTS; segment++) {
            int next = segment + 1;
            rim.vertex(0, segment, OPAQUE);
            rim.vertex(inner, segment, OPAQUE);
            rim.vertex(inner, next, OPAQUE);

            rim.vertex(inner, segment, OPAQUE);
            rim.vertex(outer, segment, CLEAR);
            rim.vertex(outer, next, CLEAR);

            rim.vertex(inner, segment, OPAQUE);
            rim.vertex(outer, next, CLEAR);
            rim.vertex(inner, next, OPAQUE);
        }
    }

    private record Rim(VertexConsumer out, Matrix4f pose, int x, int y, int size) {
        void vertex(float radius, int step, int color) {
            // Counterclockwise on screen, because the back of a triangle is not drawn.
            float angle = -Mth.TWO_PI * (step % SEGMENTS) / SEGMENTS;
            float dx = size / 2F + radius * (float) Math.cos(angle);
            float dy = size / 2F + radius * (float) Math.sin(angle);
            out.addVertex(pose, x + dx, y + dy, 0).setUv(dx / size, dy / size).setColor(color);
        }
    }
}
