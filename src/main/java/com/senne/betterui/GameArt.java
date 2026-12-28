package com.senne.betterui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.HubLayout.Rect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Pictures from the running game, so a resource pack changes them too. */
final class GameArt {
    private static final int PIXELS = 16;
    private static final float DIM = 0.4F;

    private GameArt() {
    }

    /** One moving flame at the largest whole scale that fits, in the middle and standing on the bottom of the area. */
    static void fire(GuiGraphics g, Rect area) {
        int size = Math.round(PIXELS * fit(area));
        texture(g, new Rect(area.x() + (area.width() - size) / 2, area.bottom() - size, size, size), "block/fire_0", size);
    }

    /** The item with its glint, as large as fits at a whole scale and in the middle of the area. */
    static void netherStar(GuiGraphics g, Rect area, boolean dim) {
        if (!dim) {
            item(g, area, Items.NETHER_STAR);
            return;
        }
        g.flush();
        RenderSystem.setShaderColor(DIM, DIM, DIM, 1);
        item(g, area, Items.NETHER_STAR);
        g.flush();
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    /** The item, as large as fits at a whole scale and in the middle of the area. */
    static void chest(GuiGraphics g, Rect area) {
        item(g, area, Items.CHEST);
    }

    /** One smooth gradient from the top to the bottom color, both ARGB. */
    static void sky(GuiGraphics g, Rect area, int top, int bottom) {
        g.fillGradient(area.x(), area.y(), area.right(), area.bottom(), top, bottom);
    }

    /** Repeats a texture such as {@code block/stone_bricks} from the top left; the right and bottom edges cut it off. */
    static void tiles(GuiGraphics g, Rect area, String block, int scale) {
        texture(g, area, block, PIXELS * Math.max(1, scale));
    }

    private static void texture(GuiGraphics g, Rect area, String block, int side) {
        if (area.width() == 0 || area.height() == 0) {
            return;
        }
        TextureAtlasSprite sprite = sprite(ResourceLocation.parse(block));
        if (sprite == null) {
            g.fill(area.x(), area.y(), area.right(), area.bottom(), UiPalette.PANEL_BOTTOM);
            return;
        }
        VertexConsumer out = g.bufferSource().getBuffer(RenderType.text(InventoryMenu.BLOCK_ATLAS));
        Matrix4f pose = g.pose().last().pose();
        for (int y = area.y(); y < area.bottom(); y += side) {
            for (int x = area.x(); x < area.right(); x += side) {
                tile(out, pose, sprite, new Rect(x, y, side, side).intersect(area), side);
            }
        }
        // A scissor only cuts off what is flushed before it ends.
        g.flush();
    }

    private static void tile(VertexConsumer out, Matrix4f pose, TextureAtlasSprite sprite, Rect shown, int side) {
        float right = sprite.getU((float) shown.width() / side);
        float bottom = sprite.getV((float) shown.height() / side);
        vertex(out, pose, shown.x(), shown.y(), sprite.getU0(), sprite.getV0());
        vertex(out, pose, shown.x(), shown.bottom(), sprite.getU0(), bottom);
        vertex(out, pose, shown.right(), shown.bottom(), right, bottom);
        vertex(out, pose, shown.right(), shown.y(), right, sprite.getV0());
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, int x, int y, float u, float v) {
        out.addVertex(pose, x, y, 0).setColor(-1).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }

    private static void item(GuiGraphics g, Rect area, Item item) {
        float scale = fit(area);
        if (scale == 0) {
            return;
        }
        int size = Math.round(PIXELS * scale);
        ShopArt.item(g, Minecraft.getInstance().font, new ItemStack(item), area.x() + (area.width() - size) / 2,
                area.y() + (area.height() - size) / 2, scale, 0, 0);
    }

    /** A whole scale, or the part of a picture that fits when there is no room for all 16 pixels. */
    private static float fit(Rect area) {
        int room = Math.min(area.width(), area.height());
        return room < PIXELS ? (float) room / PIXELS : room / PIXELS;
    }

    // Asked again for every frame, because Sodium only animates the sprites that were looked up.
    @Nullable
    private static TextureAtlasSprite sprite(ResourceLocation id) {
        ModelManager models = Minecraft.getInstance().getModelManager();
        if (models == null) {
            return null;
        }
        TextureAtlasSprite sprite = models.getAtlas(InventoryMenu.BLOCK_ATLAS).getSprite(id);
        return sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation()) ? null : sprite;
    }
}
