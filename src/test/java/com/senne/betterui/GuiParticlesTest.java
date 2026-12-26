package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.GuiParticles.Burst;
import com.senne.betterui.GuiParticles.Mote;
import com.senne.betterui.GuiParticles.Style;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GuiParticlesTest {
    // The room PlayerStage leaves around the feet on its narrowest stage, in blocks.
    private static final float SIDE = 0.7F;
    private static final float BELOW = 0.1375F;
    private static final float ABOVE = 2.0625F;
    // How far something may lie behind the player, who leans back by at most half a block per block of height.
    private static final float REACH = 1.3F;
    private static final float LEAN = 0.52F;
    private static final int FRAME = 16;

    @ParameterizedTest
    @ValueSource(strings = {"minecraft:flame", "minecraft:soul_fire_flame", "minecraft:heart", "minecraft:sculk_soul",
            "minecraft:note", "minecraft:witch", "minecraft:cherry_leaves", "minecraft:snowflake", "minecraft:end_rod",
            "minecraft:totem_of_undying", "minecraft:crit", "minecraft:electric_spark", "minecraft:enchant", "minecraft:other"})
    void trailsStayAroundThePlayer(String id) {
        Style style = GuiParticles.style(id);
        for (int slot = 0; slot < GuiParticles.TRAIL; slot++) {
            for (long now = -5_000; now < 60_000; now += FRAME) {
                assertInside(GuiParticles.trail(style, slot, now));
            }
        }
    }

    @Test
    void trailsOnlyJumpWhileInvisible() {
        for (String id : new String[] {"minecraft:flame", "minecraft:cherry_leaves", "minecraft:end_rod"}) {
            Style style = GuiParticles.style(id);
            for (int slot = 0; slot < GuiParticles.TRAIL; slot++) {
                Mote last = GuiParticles.trail(style, slot, 0);
                for (long now = 1; now < 20_000; now++) {
                    Mote mote = GuiParticles.trail(style, slot, now);
                    boolean still = Math.hypot(mote.x() - last.x(), mote.y() - last.y()) < 0.01;
                    assertTrue(still || mote.alpha() < 0.02F && last.alpha() < 0.02F, id + " jumps at " + now);
                    last = mote;
                }
            }
        }
    }

    @Test
    void trailsRepeatForTheSameTimeAndVaryBetweenParticles() {
        Style style = GuiParticles.style("minecraft:flame");
        Set<Mote> motes = new HashSet<>();
        for (int slot = 0; slot < GuiParticles.TRAIL; slot++) {
            Mote mote = GuiParticles.trail(style, slot, 12_345);
            assertEquals(mote, GuiParticles.trail(style, slot, 12_345));
            motes.add(mote);
        }
        assertEquals(GuiParticles.TRAIL, motes.size());
    }

    @Test
    void burstShowsEveryColourAndFadesOut() {
        int[] colors = {0xFF5555, 0x55FF55, 0x5555FF};
        Set<Integer> shown = new HashSet<>();
        for (int index = 0; index < GuiParticles.SPARKS; index++) {
            for (float age = 0; age < 1; age += 0.01F) {
                Mote mote = GuiParticles.spark(colors, index, age);
                assertTrue(Math.abs(mote.x()) <= SIDE && mote.y() > 0 && mote.y() + mote.size() / 2 < ABOVE, mote.toString());
                assertTrue(mote.y() * LEAN - mote.z() < REACH, mote.toString());
                shown.add(mote.tint());
            }
            assertTrue(GuiParticles.spark(colors, index, 0.999F).alpha() < 0.01F);
        }
        assertEquals(Set.of(0xFF5555, 0x55FF55, 0x5555FF), shown);
    }

    @Test
    void burstPlaysOnce() {
        Burst burst = new Burst(1_000, new int[] {0xFFD700});

        assertTrue(burst.progress(999) < 0);
        assertEquals(0, burst.progress(1_000));
        assertEquals(0.5F, burst.progress(1_000 + GuiParticles.BURST_MILLIS / 2));
        assertEquals(1, burst.progress(1_000 + GuiParticles.BURST_MILLIS));
        assertTrue(burst.progress(1_000_000) > 1);
    }

    private static void assertInside(Mote mote) {
        float half = mote.size() / 2;
        assertTrue(Math.abs(mote.x()) + half <= SIDE + 0.02F, mote.toString());
        assertTrue(mote.y() - mote.z() * GuiParticles.SLANT - half >= -BELOW - 0.02F, mote.toString());
        assertTrue(mote.y() * LEAN - mote.z() < REACH, mote.toString());
        assertTrue(mote.alpha() >= 0 && mote.alpha() <= 1 && mote.frame() >= 0, mote.toString());
    }
}
