package com.senne.betterui;

import com.senne.betterui.mixin.ParticleEngineAccessor;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Sprites of simple vanilla particles, for drawing them in a menu without spawning any. */
final class ParticleSprites {
    // A resource reload rebinds these same sets to the new sprites, so the index never goes stale.
    @Nullable
    private static Map<String, SpriteSet> index;

    private ParticleSprites() {
    }

    @Nullable
    static TextureAtlasSprite frame(String id, int age, int lifetime) {
        if (index == null) {
            index = index(((ParticleEngineAccessor) Minecraft.getInstance().particleEngine).betterui$spriteSets());
        }
        return frame(index.get(id), age, lifetime);
    }

    static Map<String, SpriteSet> index(Map<ResourceLocation, ? extends SpriteSet> spriteSets) {
        Map<String, SpriteSet> vanilla = new HashMap<>();
        spriteSets.forEach((id, sprites) -> {
            if (id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)
                    && BuiltInRegistries.PARTICLE_TYPE.get(id) instanceof SimpleParticleType) {
                vanilla.put(id.toString(), sprites);
            }
        });
        return vanilla;
    }

    @Nullable
    static TextureAtlasSprite frame(@Nullable SpriteSet sprites, int age, int lifetime) {
        if (sprites == null || lifetime <= 0 || age < 0 || age > lifetime) {
            return null;
        }
        TextureAtlasSprite sprite = sprites.get(age, lifetime);
        return sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation()) ? null : sprite;
    }
}
