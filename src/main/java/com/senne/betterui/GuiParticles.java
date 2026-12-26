package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Draws the sprites of vanilla particles in menus, on paths that depend only on the time. */
final class GuiParticles {
    static final int TRAIL = 7;
    static final int SPARKS = 20;
    static final int BURST_MILLIS = 1100;
    // The flattening of the light on the floor, so the ring of particles lies in the same plane.
    static final float SLANT = 0.2F;

    private static final String SPARK = "minecraft:firework";
    private static final int WHITE = 0xFFFFFF;
    private static final int FRAMES = 60;
    // Early enough for a shrinking sprite to still be large, late enough for a soul to have its glow.
    private static final int SAMPLE_FRAME = 24;
    private static final int SAMPLE_PIXELS = 8;
    private static final int SAMPLE_GAP = 2;
    private static final int STAGGER = 130;
    private static final float GOLDEN_ANGLE = 2.3999632F;

    private static final Style PLAIN = new Style(Motion.HOVER, 0.17F, false);
    // The tints are the ones vanilla gives these particles in the world.
    private static final Map<String, Style> STYLES = Map.ofEntries(
            Map.entry("minecraft:flame", new Style(Motion.RISE, 0.22F, false)),
            Map.entry("minecraft:soul_fire_flame", new Style(Motion.RISE, 0.22F, false)),
            Map.entry("minecraft:heart", new Style(Motion.RISE, 0.22F, false)),
            Map.entry("minecraft:sculk_soul", new Style(Motion.RISE, 0.28F, false)),
            Map.entry("minecraft:note", new Style(Motion.RISE, 0.22F, false, 0x59E900)),
            Map.entry("minecraft:witch", new Style(Motion.RISE, 0.16F, false, 0xD900D9, 0xA600A6)),
            Map.entry("minecraft:cherry_leaves", new Style(Motion.FALL, 0.1F, true)),
            Map.entry("minecraft:snowflake", new Style(Motion.FALL, 0.18F, false, 0xEBF6FF)),
            Map.entry("minecraft:end_rod", new Style(Motion.HOVER, 0.15F, false)),
            Map.entry("minecraft:totem_of_undying", new Style(Motion.HOVER, 0.15F, false, 0x4DB333, 0xB3BF1A, 0x338C1A)),
            Map.entry("minecraft:crit", new Style(Motion.HOVER, 0.16F, false, 0xE6E6E6, 0xBFBFBF)),
            Map.entry("minecraft:electric_spark", new Style(Motion.HOVER, 0.17F, false, 0xFFE6FF)),
            Map.entry("minecraft:enchant", new Style(Motion.HOVER, 0.14F, true, 0xE6E6FF, 0xA1A1B3)));

    private GuiParticles() {
    }

    /** Draws the trail and what is left of the burst around a player who is already drawn. */
    static void around(GuiGraphics g, Stand stand, String trail, @Nullable Burst burst, long now) {
        VertexConsumer out = buffer(g);
        Matrix4f pose = g.pose().last().pose();
        Style style = style(trail);
        for (int slot = 0; slot < TRAIL; slot++) {
            draw(out, pose, stand, trail, trail(style, slot, now));
        }
        float progress = burst == null ? 1 : burst.progress(now);
        if (progress >= 0 && progress < 1) {
            for (int index = 0; index < SPARKS; index++) {
                draw(out, pose, stand, SPARK, spark(burst.colors(), index, progress));
            }
        }
        // A scissor only cuts off what is flushed before it ends.
        g.flush();
    }

    /** Draws a still picture of the particle in the middle of the area, or returns false when it has no sprite. */
    static boolean sample(GuiGraphics g, String id, int x, int y, int width, int height) {
        TextureAtlasSprite sprite = ParticleSprites.frame(id, SAMPLE_FRAME, FRAMES);
        if (sprite == null) {
            return false;
        }
        Style style = style(id);
        int pixels = sprite.contents().width();
        // Whole multiples keep the pixels of the sprite square.
        int zoom = Math.max(1, Math.min(width, height) / Math.max(SAMPLE_PIXELS, pixels));
        int size = pixels * zoom;
        int small = pixels * Math.max(1, zoom / 2);
        int left = x + (width - size) / 2;
        int top = y + (height - size) / 2;
        VertexConsumer out = buffer(g);
        Matrix4f pose = g.pose().last().pose();
        still(out, pose, sprite, left, top, size, style.tint(0));
        if (size + 2 * (SAMPLE_GAP + small) <= width) {
            still(out, pose, variant(style, id, sprite, 0), left - SAMPLE_GAP - small, top, small, style.tint(1));
            still(out, pose, variant(style, id, sprite, FRAMES), left + size + SAMPLE_GAP, top + size - small, small, style.tint(2));
        }
        g.flush();
        return true;
    }

    static Style style(String id) {
        return STYLES.getOrDefault(id, PLAIN);
    }

    static Mote trail(Style style, int slot, long now) {
        Motion motion = style.motion();
        int period = motion.millis + slot * STAGGER;
        long time = now + (long) period * slot / TRAIL;
        long seed = Math.floorDiv(time, period) * TRAIL + slot;
        float age = Math.floorMod(time, period) / (float) period;

        // Stepping by three spreads particles that start after each other around the player.
        float angle = Mth.TWO_PI * (slot * 3 + noise(seed, 0)) / TRAIL;
        float radius = Mth.lerp(noise(seed, 1), 0.3F, 0.5F);
        float sway = motion.sway * Mth.sin(Mth.TWO_PI * (age + noise(seed, 2)));
        float height = Mth.lerp(age, motion.from, motion.to) + motion.spread * noise(seed, 3);
        float size = style.size() * Mth.lerp(noise(seed, 4), 0.8F, 1.2F) * (1 - 0.3F * age * age);
        float roll = motion.spin * (age + noise(seed, 5)) * (slot % 2 == 0 ? 1 : -1);
        float alpha = Math.min(1, Math.min(age / 0.15F, (1 - age) / 0.35F));
        int frame = (int) (FRAMES * (style.variants() ? noise(seed, 6) : age));
        return new Mote(Mth.cos(angle) * radius + sway, height, Mth.sin(angle) * radius, size, roll, alpha, frame,
                style.tint((int) (seed & Integer.MAX_VALUE)));
    }

    static Mote spark(int[] colors, int index, float age) {
        float up = 1 - 2 * (index + 0.5F) / SPARKS;
        float ring = Mth.sqrt(1 - up * up);
        float angle = index * GOLDEN_ANGLE;
        float left = 1 - age;
        float reach = 1 - left * left * left;
        return new Mote(Mth.cos(angle) * ring * 0.64F * reach, 0.95F + 0.75F * up * reach - 0.15F * age * age,
                Mth.sin(angle) * ring * 0.35F * reach, 0.17F * (1 - 0.4F * age), 0, Math.min(1, left / 0.45F),
                (int) (FRAMES * age), colors.length == 0 ? WHITE : colors[index % colors.length]);
    }

    private static float noise(long seed, int salt) {
        return (HashCommon.murmurHash3(seed * 8 + salt) >>> 40) / (float) (1 << 24);
    }

    private static VertexConsumer buffer(GuiGraphics g) {
        return g.bufferSource().getBuffer(RenderType.text(TextureAtlas.LOCATION_PARTICLES));
    }

    private static TextureAtlasSprite variant(Style style, String id, TextureAtlasSprite sprite, int frame) {
        TextureAtlasSprite other = style.variants() ? ParticleSprites.frame(id, frame, FRAMES) : null;
        return other == null ? sprite : other;
    }

    private static void draw(VertexConsumer out, Matrix4f pose, Stand stand, String id, Mote mote) {
        TextureAtlasSprite sprite = ParticleSprites.frame(id, mote.frame(), FRAMES);
        if (sprite == null) {
            return;
        }
        float scale = stand.scale();
        float x = stand.x() + mote.x() * scale;
        float y = stand.feet() - (mote.y() - mote.z() * SLANT) * scale;
        float z = stand.z() + (mote.z() - mote.y() * stand.lean()) * scale;
        quad(out, pose, sprite, x, y, z, mote.size() * scale / 2, mote.roll(), MenuPainter.alpha(mote.tint(), (int) (255 * mote.alpha())));
    }

    private static void still(VertexConsumer out, Matrix4f pose, TextureAtlasSprite sprite, int x, int y, int size, int tint) {
        quad(out, pose, sprite, x + size / 2F, y + size / 2F, 0, size / 2F, 0, MenuPainter.alpha(tint, 255));
    }

    private static void quad(VertexConsumer out, Matrix4f pose, TextureAtlasSprite sprite, float x, float y, float z, float half,
            float roll, int color) {
        float cos = Mth.cos(roll) * half;
        float sin = Mth.sin(roll) * half;
        vertex(out, pose, x - cos + sin, y - sin - cos, z, sprite.getU0(), sprite.getV0(), color);
        vertex(out, pose, x - cos - sin, y - sin + cos, z, sprite.getU0(), sprite.getV1(), color);
        vertex(out, pose, x + cos - sin, y + sin + cos, z, sprite.getU1(), sprite.getV1(), color);
        vertex(out, pose, x + cos + sin, y + sin - cos, z, sprite.getU1(), sprite.getV0(), color);
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, float x, float y, float z, float u, float v, int color) {
        out.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }

    /** Coloured sparks that fly from the player once; {@code startedAt} is in the time of {@code Util.getMillis()}. */
    record Burst(long startedAt, int[] colors) {
        /** From 0 to 1 while the sparks fly, and outside that range before and after. */
        float progress(long now) {
            return (now - startedAt) / (float) BURST_MILLIS;
        }
    }

    /** The feet of the player in pixels, the pixels per block and how far the player leans back per block of height. */
    record Stand(float x, float feet, float z, float scale, float lean) {
    }

    /** One particle, measured in blocks from the feet of the player, with z towards the viewer. */
    record Mote(float x, float y, float z, float size, float roll, float alpha, int frame, int tint) {
    }

    /** How a particle looks; with variants every particle keeps one random frame instead of playing them all. */
    record Style(Motion motion, float size, boolean variants, int... tints) {
        int tint(int index) {
            return tints.length == 0 ? WHITE : tints[index % tints.length];
        }
    }

    enum Motion {
        RISE(2200, 0.14F, 0.55F, 0.12F, 0.03F, 0),
        HOVER(1900, 0.14F, 0.24F, 0.35F, 0.02F, 0),
        FALL(3200, 0.85F, 0.14F, 0.2F, 0.07F, 2);

        private final int millis;
        private final float from;
        private final float to;
        private final float spread;
        private final float sway;
        private final float spin;

        Motion(int millis, float from, float to, float spread, float sway, float spin) {
            this.millis = millis;
            this.from = from;
            this.to = to;
            this.spread = spread;
            this.sway = sway;
            this.spin = spin;
        }
    }
}
