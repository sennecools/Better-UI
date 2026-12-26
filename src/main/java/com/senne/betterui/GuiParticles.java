package com.senne.betterui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.Map;
import net.minecraft.Util;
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
    private static final int SAMPLE_MILLIS = 1800;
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

    /** Draws a few moving particles that never leave the area, or returns false when the particle has no sprite. */
    static boolean sample(GuiGraphics g, String id, int x, int y, int width, int height) {
        TextureAtlasSprite sprite = ParticleSprites.frame(id, SAMPLE_FRAME, FRAMES);
        if (sprite == null) {
            return false;
        }
        Style style = style(id);
        int size = sampleSize(sprite.contents().width(), width, height);
        // Every particle starts at its own moment, so neighbouring samples do not move in step.
        long now = Util.getMillis() + (id.hashCode() & 0xFFFF);
        VertexConsumer out = buffer(g);
        Matrix4f pose = g.pose().last().pose();
        for (int slot = 0; slot < sampleCount(size, width); slot++) {
            Mote mote = sample(style, slot, now, size, width, height);
            TextureAtlasSprite frame = ParticleSprites.frame(id, mote.frame(), FRAMES);
            quad(out, pose, frame == null ? sprite : frame, x + width / 2F + mote.x(), y + height / 2F - mote.y(), 0,
                    mote.size() / 2, mote.roll(), mote.color());
        }
        g.flush();
        return true;
    }

    /** The size on screen, which leaves room to move and does not grow with the resolution of a resource pack. */
    static int sampleSize(int pixels, int width, int height) {
        return Math.min(width, height) * 3 / 4 * Math.clamp(pixels, 4, 8) / 8;
    }

    static int sampleCount(int size, int width) {
        return 2 * (size + SAMPLE_GAP) <= width ? 3 : 1;
    }

    /** The large particle in the middle, which is always visible, or one of the small ones that come and go beside it. */
    static Mote sample(Style style, int slot, long now, int size, int width, int height) {
        Motion motion = style.motion();
        if (slot == 0) {
            float phase = Mth.TWO_PI * Math.floorMod(now, SAMPLE_MILLIS) / SAMPLE_MILLIS;
            float wave = Mth.sin(phase);
            float shown = size * (1 - motion.pulse * (1 + wave) / 2);
            float roll = 0.15F * motion.spin * Mth.cos(phase);
            int frame = SAMPLE_FRAME + (style.variants() ? 0 : (int) (SAMPLE_FRAME / 2 * wave));
            return new Mote(0, motion.bob * wave * room(height, shown, roll), 0, shown, roll, 1, frame, style.tint(0));
        }
        int side = slot == 1 ? -1 : 1;
        int period = SAMPLE_MILLIS + side * STAGGER;
        long time = now + (long) period * slot / 3;
        long seed = Math.floorDiv(time, period) * 3 + slot;
        float age = Math.floorMod(time, period) / (float) period;
        float shown = size / 2F;
        float roll = motion.spin * (age + noise(seed, 5)) * side;
        float sway = SAMPLE_GAP * Mth.sin(Mth.TWO_PI * (age + noise(seed, 2)));
        float edge = room(width, shown, roll);
        float across = Mth.clamp(side * (size / 2F + SAMPLE_GAP + shown / 2) + sway, -edge, edge);
        int frame = (int) (FRAMES * (style.variants() ? noise(seed, 6) : age));
        return new Mote(across, motion.drift * (2 * age - 1) * room(height, shown, roll), 0, shown, roll, fade(age), frame,
                style.tint(slot));
    }

    // How far the middle of a turned square can move from the middle of the area.
    private static float room(int length, float size, float roll) {
        return Math.max(0, (length - size * (Math.abs(Mth.cos(roll)) + Math.abs(Mth.sin(roll)))) / 2);
    }

    private static float fade(float age) {
        return Math.min(1, Math.min(age / 0.15F, (1 - age) / 0.35F));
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
        int frame = (int) (FRAMES * (style.variants() ? noise(seed, 6) : age));
        return new Mote(Mth.cos(angle) * radius + sway, height, Mth.sin(angle) * radius, size, roll, fade(age), frame,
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

    private static void draw(VertexConsumer out, Matrix4f pose, Stand stand, String id, Mote mote) {
        TextureAtlasSprite sprite = ParticleSprites.frame(id, mote.frame(), FRAMES);
        if (sprite == null) {
            return;
        }
        float scale = stand.scale();
        float x = stand.x() + mote.x() * scale;
        float y = stand.feet() - (mote.y() - mote.z() * SLANT) * scale;
        float z = stand.z() + (mote.z() - mote.y() * stand.lean()) * scale;
        quad(out, pose, sprite, x, y, z, mote.size() * scale / 2, mote.roll(), mote.color());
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

    /** One particle, in blocks from the feet of the player or in pixels from the middle of a sample; y is up, z towards the viewer. */
    record Mote(float x, float y, float z, float size, float roll, float alpha, int frame, int tint) {
        int color() {
            return MenuPainter.alpha(tint, (int) (255 * alpha));
        }
    }

    /** How a particle looks; with variants every particle keeps one random frame instead of playing them all. */
    record Style(Motion motion, float size, boolean variants, int... tints) {
        int tint(int index) {
            return tints.length == 0 ? WHITE : tints[index % tints.length];
        }
    }

    enum Motion {
        RISE(2200, 0.14F, 0.55F, 0.12F, 0.03F, 0, 1, 1, 0.1F),
        HOVER(1900, 0.14F, 0.24F, 0.35F, 0.02F, 0, 0.5F, 0.4F, 0.3F),
        FALL(3200, 0.85F, 0.14F, 0.2F, 0.07F, 2, -1, 0.7F, 0);

        private final int millis;
        private final float from;
        private final float to;
        private final float spread;
        private final float sway;
        private final float spin;
        // Only for samples: the way the small ones go, and how much the large one bobs and shrinks.
        private final float drift;
        private final float bob;
        private final float pulse;

        Motion(int millis, float from, float to, float spread, float sway, float spin, float drift, float bob, float pulse) {
            this.millis = millis;
            this.from = from;
            this.to = to;
            this.spread = spread;
            this.sway = sway;
            this.spin = spin;
            this.drift = drift;
            this.bob = bob;
            this.pulse = pulse;
        }
    }
}
