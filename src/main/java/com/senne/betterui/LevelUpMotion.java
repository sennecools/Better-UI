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
    private static final int RING_PARTS = 40;
    private static final int ORB_COUNT = 16;
    private static final int MAJOR_ORB_COUNT = 28;
    private static final float[][] ORBS = orbSeeds();
    private static final float[][] BURST = burstSeeds();
    private static final float[][] TWINKLES = twinkleSeeds(22, 3.7F);
    private static final float[][] MILESTONE_TWINKLES = twinkleSeeds(26, 5.6F);

    /** When the letters start to leave, and whether the new level lands with the harder slam of a major milestone. */
    record Pace(float leave, boolean major) {
        static final Pace NORMAL = new Pace(4.15F, false);

        static Pace of(LevelUpQueue.Notice notice) {
            return notice.milestone() ? new Pace(6.1F, notice.major()) : NORMAL;
        }
    }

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
    static float leaving(float t, Pace pace) {
        return clamp((t - pace.leave()) / 0.5F);
    }

    static float shakeX(float t, Pace pace) {
        return (float) Math.round(Math.sin(t * 95) * shake(t, pace));
    }

    static float shakeY(float t, Pace pace) {
        return (float) Math.round(Math.cos(t * 80) * shake(t, pace));
    }

    private static float shake(float t, Pace pace) {
        return t > SLAM ? (1 - clamp((t - SLAM) / 0.35F)) * (pace.major() ? 11 : 7) : 0;
    }

    @Nullable
    static Letter word(int index, float x, float fromFirst, float t) {
        return word(index, x, fromFirst, t, Pace.NORMAL);
    }

    /** Letter {@code index} of the word, which rests at {@code x}; null before it shows. */
    @Nullable
    static Letter word(int index, float x, float fromFirst, float t, Pace pace) {
        float u = (t - FIRST_LETTER - index * 0.085F) / 0.42F;
        if (u <= 0) {
            return null;
        }
        float in = back(u, 2.2F);
        float land = clamp((u - 0.55F) / 0.45F);
        float gone = clamp((t - pace.leave() - index * 0.035F) / 0.3F);
        int side = index % 2 == 1 ? 1 : -1;
        float wave = wave(index, t) * (1 - leaving(t, pace));
        float squash = 1 + (float) Math.sin(land * Math.PI) * 0.1F;
        return new Letter(x + shakeX(t, pace), shakeY(t, pace) - (1 - easeOut(u)) * 150 + wave + gone * gone * 90,
                (2.1F - 1.1F * in) * squash * (1 - gone * 0.5F),
                -((1 - in) * (side > 0 ? 38 : -44) + gone * side * 30),
                clamp(u * 3) * (1 - gone), Math.max(sweep(fromFirst, t, pace) * 0.8F, (1 - land) * 0.7F));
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

    @Nullable
    static Letter newDigit(int index, int place, float x, float fromFirst, float t) {
        return newDigit(index, place, x, fromFirst, t, Pace.NORMAL);
    }

    /** Digit {@code index} of the new level; {@code place} counts on from the letters of the word. */
    @Nullable
    static Letter newDigit(int index, int place, float x, float fromFirst, float t, Pace pace) {
        if (t < SLAM) {
            return null;
        }
        float in = back((t - SLAM) / 0.38F, 1.5F);
        float gone = clamp((t - pace.leave() - (place - 1) * 0.035F) / 0.3F);
        float big = pace.major() ? 3.4F : 2.6F;
        return new Letter(x + shakeX(t, pace), shakeY(t, pace) + wave(place, t) + gone * gone * 90,
                (big - (big - 1.12F) * in) * (1 - gone * 0.5F),
                -((1 - in) * (index % 2 == 1 ? -16 : 16) + gone * 24), 1 - gone,
                Math.max(1 - clamp((t - SLAM) / 0.28F), sweep(fromFirst, t, pace) * 0.8F));
    }

    private static float wave(int place, float t) {
        return (float) Math.sin(t * 4.2F - place * 0.55F) * 4 * clamp((t - 2) / 0.4F);
    }

    // A light that runs over the letters from left to right, and once more over a milestone, which stays longer.
    private static float sweep(float fromFirst, float t, Pace pace) {
        float first = sweepFrom(2.35F, fromFirst, t);
        return pace.leave() > Pace.NORMAL.leave() ? Math.max(first, sweepFrom(4.2F, fromFirst, t)) : first;
    }

    private static float sweepFrom(float start, float fromFirst, float t) {
        return Math.max(0, 1 - Math.abs((t - start) * 900 - fromFirst - 60) / 70);
    }

    /** The ring that opens around the number when it lands, with a wider one after it for a major milestone. */
    static List<Dot> ring(float number, float t, Pace pace) {
        List<Dot> dots = new ArrayList<>();
        ring(dots, number, t - SLAM, 300);
        if (pace.major()) {
            ring(dots, number, t - SLAM - 0.16F, 420);
        }
        return dots;
    }

    private static void ring(List<Dot> dots, float number, float since, float reach) {
        float u = since / 0.55F;
        if (u <= 0 || u >= 1) {
            return;
        }
        float radius = 40 + easeOut(u) * reach;
        for (int i = 0; i < RING_PARTS; i++) {
            double angle = i * Math.PI * 2 / RING_PARTS;
            dots.add(new Dot(number + (float) Math.cos(angle) * radius, (float) Math.sin(angle) * radius * 0.55F,
                    (int) (12 * (1 - u)) + 2, 230F / 255 * (1 - u)));
        }
    }

    /** The XP orbs that spiral into the number just before it changes. */
    static List<Orb> orbs(float number, float t, Pace pace) {
        List<Orb> orbs = new ArrayList<>();
        for (int i = 0; i < (pace.major() ? MAJOR_ORB_COUNT : ORB_COUNT); i++) {
            float[] orb = ORBS[i];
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

    static List<Spark> sparks(float number, float t) {
        return sparks(number, t, Pace.NORMAL, LevelPalette.GOLD);
    }

    /** The glint particles thrown out of the number, and the later twinkles around the text. */
    static List<Spark> sparks(float number, float t, Pace pace, LevelPalette palette) {
        List<Spark> sparks = new ArrayList<>();
        for (float[] spark : BURST) {
            float u = (t - SLAM) / spark[2];
            if (u >= 0 && u < 1) {
                float far = spark[1] * easeOut(u);
                sparks.add(new Spark(number + (float) Math.cos(spark[0]) * far * 0.9F,
                        (float) Math.sin(spark[0]) * far * 0.6F + u * u * 120, (int) (u * 8), (int) spark[3],
                        palette.sparks().get((int) (spark[4] * palette.sparks().size()))));
            }
        }
        for (float[] twinkle : pace.leave() > Pace.NORMAL.leave() ? MILESTONE_TWINKLES : TWINKLES) {
            float u = (t - twinkle[2]) / 0.55F;
            if (u > 0 && u < 1 && leaving(t, pace) == 0) {
                sparks.add(new Spark(twinkle[0], twinkle[1], (int) (Math.abs(u - 0.5F) * 14), 3, palette.light()));
            }
        }
        return sparks;
    }

    // Each orb: angle, distance, flight time and frame of the orb texture.
    private static float[][] orbSeeds() {
        Random random = new Random(5);
        int[] frames = {1, 3, 5, 7, 9};
        float[][] seeds = new float[MAJOR_ORB_COUNT][];
        for (int i = 0; i < seeds.length; i++) {
            seeds[i] = new float[] {between(random, 0, 6.28F), between(random, 330, 520), between(random, 0.35F, 0.75F),
                    frames[random.nextInt(frames.length)]};
        }
        return seeds;
    }

    // Each particle: angle, speed, life, size and its place in the list of colors, from 0 to 1.
    private static float[][] burstSeeds() {
        Random random = new Random(11);
        int[] sizes = {2, 3, 3, 4};
        float[][] seeds = new float[54][];
        for (int i = 0; i < seeds.length; i++) {
            seeds[i] = new float[] {between(random, 0, 6.28F), between(random, 140, 560), between(random, 0.5F, 1.05F),
                    sizes[random.nextInt(sizes.length)], random.nextFloat()};
        }
        return seeds;
    }

    // Each twinkle: place and the moment it shows.
    private static float[][] twinkleSeeds(int count, float until) {
        Random random = new Random(23);
        float[][] seeds = new float[count][];
        for (int i = 0; i < seeds.length; i++) {
            seeds[i] = new float[] {between(random, -510, 510), between(random, -155, 145),
                    between(random, 1.9F, until)};
        }
        return seeds;
    }

    private static float between(Random random, float from, float to) {
        return from + random.nextFloat() * (to - from);
    }
}
