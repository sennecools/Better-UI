package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.jetbrains.annotations.Nullable;

/** Where every part of the level-up is after {@code t} seconds, in mock-up pixels from the middle of the number line. */
final class LevelUpMotion {
    /** When the old level is knocked away and the new one lands. */
    static final float SLAM = LevelUpQueue.SLAM_MILLIS / 1000F;
    private static final float FIRST_LETTER = 0.25F;
    private static final float LEAVE = 4.15F;
    private static final int RING_PARTS = 40;
    private static final float[][] ORBS = orbSeeds();
    private static final float[][] BURST = burstSeeds();
    private static final float[][] TWINKLES = twinkleSeeds();

    /** A letter: its middle, size, clockwise turn in degrees, opacity and how white it is. */
    record Letter(float x, float y, float scale, float angle, float alpha, float flash) {
    }

    record Orb(float x, float y, int frame, float colorTime) {
    }

    record Spark(float x, float y, int frame, int size, int rgb) {
    }

    record Dot(float x, float y, int size, float alpha) {
    }

    private LevelUpMotion() {
    }

    static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }

    static float back(float t, float overshoot) {
        float u = clamp(t) - 1;
        return 1 + u * u * ((overshoot + 1) * u + overshoot);
    }

    private static float easeOut(float t) {
        float u = 1 - clamp(t);
        return 1 - u * u * u;
    }

    /** How far the whole animation is on its way out, from 0 to 1. */
    static float leaving(float t) {
        return clamp((t - LEAVE) / 0.5F);
    }

    static float shakeX(float t) {
        return (float) Math.round(Math.sin(t * 95) * shake(t));
    }

    static float shakeY(float t) {
        return (float) Math.round(Math.cos(t * 80) * shake(t));
    }

    private static float shake(float t) {
        return t > SLAM ? (1 - clamp((t - SLAM) / 0.35F)) * 7 : 0;
    }

    /** Letter {@code index} of the word, which rests at {@code x}; null before it shows. */
    @Nullable
    static Letter word(int index, float x, float fromFirst, float t) {
        float u = (t - FIRST_LETTER - index * 0.085F) / 0.42F;
        if (u <= 0) {
            return null;
        }
        float in = back(u, 2.2F);
        float land = clamp((u - 0.55F) / 0.45F);
        float gone = clamp((t - LEAVE - index * 0.035F) / 0.3F);
        int side = index % 2 == 1 ? 1 : -1;
        float wave = wave(index, t) * (1 - leaving(t));
        float squash = 1 + (float) Math.sin(land * Math.PI) * 0.1F;
        return new Letter(x + shakeX(t), shakeY(t) - (1 - easeOut(u)) * 150 + wave + gone * gone * 90,
                (2.1F - 1.1F * in) * squash * (1 - gone * 0.5F),
                -((1 - in) * (side > 0 ? 38 : -44) + gone * side * 30),
                clamp(u * 3) * (1 - gone), Math.max(sweep(fromFirst, t) * 0.8F, (1 - land) * 0.7F));
    }

    /** Digit {@code index} of the level before; null before it shows and once it is knocked away. */
    @Nullable
    static Letter oldDigit(int index, float x, float t) {
        float u = (t - FIRST_LETTER - 0.45F - index * 0.085F) / 0.42F;
        if (u <= 0 || t >= SLAM) {
            return null;
        }
        float in = back(u, 2.2F);
        float hit = clamp((t - (SLAM - 0.55F)) / 0.55F);
        return new Letter(x + (float) Math.sin(t * 70) * hit * 4, -(1 - easeOut(u)) * 150,
                (2.1F - 1.1F * in) * (1 + hit * 0.1F), -(1 - in) * 40, clamp(u * 3), hit * 0.75F);
    }

    /** Digit {@code index} of the new level; {@code place} counts on from the letters of the word. */
    @Nullable
    static Letter newDigit(int index, int place, float x, float fromFirst, float t) {
        if (t < SLAM) {
            return null;
        }
        float in = back((t - SLAM) / 0.38F, 1.5F);
        float gone = clamp((t - LEAVE - (place - 1) * 0.035F) / 0.3F);
        return new Letter(x + shakeX(t), shakeY(t) + wave(place, t) + gone * gone * 90,
                (2.6F - 1.48F * in) * (1 - gone * 0.5F),
                -((1 - in) * (index % 2 == 1 ? -16 : 16) + gone * 24), 1 - gone,
                Math.max(1 - clamp((t - SLAM) / 0.28F), sweep(fromFirst, t) * 0.8F));
    }

    private static float wave(int place, float t) {
        return (float) Math.sin(t * 4.2F - place * 0.55F) * 4 * clamp((t - 2) / 0.4F);
    }

    // A light that runs over the letters from left to right.
    private static float sweep(float fromFirst, float t) {
        return Math.max(0, 1 - Math.abs((t - 2.35F) * 900 - fromFirst - 60) / 70);
    }

    /** The ring that opens around the number when it lands. */
    static List<Dot> ring(float number, float t) {
        List<Dot> dots = new ArrayList<>();
        if (t <= SLAM || t >= SLAM + 0.55F) {
            return dots;
        }
        float u = (t - SLAM) / 0.55F;
        float radius = 40 + easeOut(u) * 300;
        for (int i = 0; i < RING_PARTS; i++) {
            double angle = i * Math.PI * 2 / RING_PARTS;
            dots.add(new Dot(number + (float) Math.cos(angle) * radius, (float) Math.sin(angle) * radius * 0.55F,
                    (int) (12 * (1 - u)) + 2, 230F / 255 * (1 - u)));
        }
        return dots;
    }

    /** The XP orbs that spiral into the number just before it changes. */
    static List<Orb> orbs(float number, float t) {
        List<Orb> orbs = new ArrayList<>();
        for (float[] orb : ORBS) {
            float u = (t - (SLAM - orb[2] - 0.08F)) / orb[2];
            if (u > 0 && u < 1) {
                float rest = 1 - u * u;
                float angle = orb[0] + u * 2.4F;
                orbs.add(new Orb(number + (float) Math.cos(angle) * orb[1] * rest,
                        (float) Math.sin(angle) * orb[1] * 0.62F * rest, (int) orb[3], t + orb[0]));
            }
        }
        return orbs;
    }

    /** The glint particles thrown out of the number, and the later twinkles around the text. */
    static List<Spark> sparks(float number, float t) {
        List<Spark> sparks = new ArrayList<>();
        for (float[] spark : BURST) {
            float u = (t - SLAM) / spark[2];
            if (u >= 0 && u < 1) {
                float far = spark[1] * easeOut(u);
                sparks.add(new Spark(number + (float) Math.cos(spark[0]) * far * 0.9F,
                        (float) Math.sin(spark[0]) * far * 0.6F + u * u * 120, (int) (u * 8), (int) spark[3],
                        (int) spark[4]));
            }
        }
        for (float[] twinkle : TWINKLES) {
            float u = (t - twinkle[2]) / 0.55F;
            if (u > 0 && u < 1 && leaving(t) == 0) {
                sparks.add(new Spark(twinkle[0], twinkle[1], (int) (Math.abs(u - 0.5F) * 14), 3, 0xFFE28A));
            }
        }
        return sparks;
    }

    // Each orb: angle, distance, flight time and frame of the orb texture.
    private static float[][] orbSeeds() {
        Random random = new Random(5);
        int[] frames = {1, 3, 5, 7, 9};
        float[][] seeds = new float[16][];
        for (int i = 0; i < seeds.length; i++) {
            seeds[i] = new float[] {between(random, 0, 6.28F), between(random, 330, 520), between(random, 0.35F, 0.75F),
                    frames[random.nextInt(frames.length)]};
        }
        return seeds;
    }

    // Each particle: angle, speed, life, size and color.
    private static float[][] burstSeeds() {
        Random random = new Random(11);
        int[] sizes = {2, 3, 3, 4};
        int[] colors = {0xFFD75A, 0xFFF3B8, 0xFF9D1C, 0x9DFF6A};
        float[][] seeds = new float[54][];
        for (int i = 0; i < seeds.length; i++) {
            seeds[i] = new float[] {between(random, 0, 6.28F), between(random, 140, 560), between(random, 0.5F, 1.05F),
                    sizes[random.nextInt(sizes.length)], colors[random.nextInt(colors.length)]};
        }
        return seeds;
    }

    // Each twinkle: place and the moment it shows.
    private static float[][] twinkleSeeds() {
        Random random = new Random(23);
        float[][] seeds = new float[22][];
        for (int i = 0; i < seeds.length; i++) {
            seeds[i] = new float[] {between(random, -510, 510), between(random, -155, 145), between(random, 1.9F, 3.7F)};
        }
        return seeds;
    }

    private static float between(Random random, float from, float to) {
        return from + random.nextFloat() * (to - from);
    }
}
