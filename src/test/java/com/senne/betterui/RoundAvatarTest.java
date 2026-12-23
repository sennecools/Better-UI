package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.FastColor;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoundAvatarTest {
    private static final int X = 20;
    private static final int Y = 30;
    private static final int SIZE = ChatHeads.SIZE;

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 6})
    void everyPixelIsCoveredLikeASmoothCircle(int scale) {
        Mesh mesh = mesh(1F / scale);
        int pixels = SIZE * scale;
        for (int row = 0; row < pixels; row++) {
            for (int column = 0; column < pixels; column++) {
                double distance = Math.hypot(column + 0.5 - pixels / 2.0, row + 0.5 - pixels / 2.0);
                double expected = Math.clamp(pixels / 2.0 - distance, 0, 1);
                float actual = mesh.alphaAt(X + (column + 0.5F) / scale, Y + (row + 0.5F) / scale);
                assertEquals(expected, actual, 0.08, "pixel " + column + ", " + row + " at scale " + scale);
            }
        }
    }

    @Test
    void theImageIsNotStretchedAndStaysInItsSquare() {
        for (Vertex vertex : mesh(0.5F).vertices) {
            assertEquals((vertex.x - X) / SIZE, vertex.u, 1e-5);
            assertEquals((vertex.y - Y) / SIZE, vertex.v, 1e-5);
            assertTrue(vertex.u >= -1e-5 && vertex.u <= 1 + 1e-5 && vertex.v >= -1e-5 && vertex.v <= 1 + 1e-5, vertex.toString());
        }
    }

    @Test
    void trianglesFaceTheScreenWithoutOverlap() {
        List<Vertex> vertices = mesh(0.5F).vertices;
        double area = 0;
        for (int i = 0; i < vertices.size(); i += 3) {
            double cross = cross(vertices.get(i), vertices.get(i + 1), vertices.get(i + 2).x, vertices.get(i + 2).y);
            assertTrue(cross < 0, "triangle " + i / 3 + " would be culled");
            area -= cross / 2;
        }
        double polygon = RoundAvatar.SEGMENTS / 2.0 * Math.pow(SIZE / 2.0, 2) * Math.sin(2 * Math.PI / RoundAvatar.SEGMENTS);
        assertEquals(polygon, area, 1e-3);
    }

    @Test
    void aFadeWiderThanTheCircleStartsAtItsCenter() {
        Mesh mesh = mesh(SIZE);
        assertEquals(0.5, mesh.alphaAt(X + SIZE * 0.75F, Y + SIZE / 2F + 0.01F), 0.02);
    }

    private static Mesh mesh(float fade) {
        Mesh mesh = new Mesh();
        RoundAvatar.circle(mesh, new Matrix4f(), X, Y, SIZE, fade);
        return mesh;
    }

    private static double cross(Vertex a, Vertex b, float x, float y) {
        return (double) (b.x - a.x) * (y - a.y) - (double) (b.y - a.y) * (x - a.x);
    }

    private static final class Vertex {
        final float x;
        final float y;
        float u;
        float v;
        int alpha;

        Vertex(float x, float y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public String toString() {
            return x + ", " + y + " at " + u + ", " + v;
        }
    }

    private static final class Mesh implements VertexConsumer {
        final List<Vertex> vertices = new ArrayList<>();

        float alphaAt(float x, float y) {
            for (int i = 0; i < vertices.size(); i += 3) {
                Vertex a = vertices.get(i);
                Vertex b = vertices.get(i + 1);
                Vertex c = vertices.get(i + 2);
                double area = cross(a, b, c.x, c.y);
                double toA = cross(b, c, x, y) / area;
                double toB = cross(c, a, x, y) / area;
                double toC = 1 - toA - toB;
                if (toA >= -1e-6 && toB >= -1e-6 && toC >= -1e-6) {
                    return (float) (toA * a.alpha + toB * b.alpha + toC * c.alpha) / 255;
                }
            }
            return 0;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertices.add(new Vertex(x, y));
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            assertEquals(0xFFFFFF, FastColor.ARGB32.color(0, red, green, blue));
            vertices.getLast().alpha = alpha;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            vertices.getLast().u = u;
            vertices.getLast().v = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
