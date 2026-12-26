package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ParticleSpritesTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void indexesOnlySimpleVanillaParticles() {
        SpriteSet sprites = new Frames();
        Map<String, SpriteSet> index = ParticleSprites.index(Map.of(
                ResourceLocation.parse("minecraft:flame"), sprites,
                ResourceLocation.parse("minecraft:dust"), sprites,
                ResourceLocation.parse("minecraft:not_a_particle"), sprites,
                ResourceLocation.parse("othermod:flame"), sprites));

        assertEquals(Set.of("minecraft:flame"), index.keySet());
        assertSame(sprites, index.get("minecraft:flame"));
    }

    @Test
    void picksTheFrameForTheAge() {
        try (SpriteContents first = contents("first"); SpriteContents last = contents("last")) {
            SpriteSet sprites = new Frames(sprite(first), sprite(last));

            assertSame(first, ParticleSprites.frame(sprites, 0, 20).contents());
            assertSame(last, ParticleSprites.frame(sprites, 20, 20).contents());
        }
    }

    @ParameterizedTest
    @CsvSource({"-1, 20", "21, 20", "0, 0", "0, -5"})
    void hasNoFrameOutsideTheLifetime(int age, int lifetime) {
        try (SpriteContents contents = contents("flame")) {
            assertNull(ParticleSprites.frame(new Frames(sprite(contents)), age, lifetime));
        }
    }

    @Test
    void hasNoFrameWithoutSprites() {
        assertNull(ParticleSprites.frame((SpriteSet) null, 0, 20));
    }

    @Test
    void hidesTheMissingTexture() {
        try (SpriteContents missing = MissingTextureAtlasSprite.create()) {
            assertNull(ParticleSprites.frame(new Frames(sprite(missing)), 0, 20));
        }
    }

    private static SpriteContents contents(String name) {
        return new SpriteContents(ResourceLocation.withDefaultNamespace(name), new FrameSize(8, 8), new NativeImage(8, 8, false),
                ResourceMetadata.EMPTY);
    }

    private static TextureAtlasSprite sprite(SpriteContents contents) {
        return new TextureAtlasSprite(ResourceLocation.withDefaultNamespace("particles"), contents, 16, 16, 0, 0) {
        };
    }

    private record Frames(TextureAtlasSprite... sprites) implements SpriteSet {
        @Override
        public TextureAtlasSprite get(int age, int lifetime) {
            return sprites[age * (sprites.length - 1) / lifetime];
        }

        @Override
        public TextureAtlasSprite get(RandomSource random) {
            return sprites[random.nextInt(sprites.length)];
        }
    }
}
