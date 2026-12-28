package com.senne.betterui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.senne.betterui.HubLayout.Rect;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.TheEndPortalRenderer;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Pictures from the running game, so a resource pack changes them too. */
final class GameArt {
    private static final int PIXELS = 16;
    private static final int ITEM_Z = 150;
    private static final float DIM = 0.4F;
    private static final int END_TOP = 0xFF110A21;
    private static final int END_BOTTOM = 0xFF3F1C63;

    private GameArt() {
    }

    /** One moving flame of two layers, as large as fits at a whole scale, centred and standing on the bottom of the area. */
    static void fire(GuiGraphics g, Rect area) {
        int size = Math.round(PIXELS * fit(area));
        Rect flame = new Rect(area.x() + (area.width() - size) / 2, area.bottom() - size, size, size);
        texture(g, flame, "block/fire_1", size, flame.x(), flame.y());
        texture(g, flame, "block/fire_0", size, flame.x(), flame.y());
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

    /** The block without fire, turned like an item in a slot, as large as fits at a whole scale and in the middle of the area. */
    static void campfire(GuiGraphics g, Rect area) {
        float scale = fit(area);
        if (scale == 0) {
            return;
        }
        float size = PIXELS * scale;
        Minecraft client = Minecraft.getInstance();
        if (client.getModelManager() == null) {
            int side = Math.round(size);
            int left = area.x() + (area.width() - side) / 2;
            int top = area.y() + (area.height() - side) / 2;
            g.fill(left, top, left + side, top + side, UiPalette.PANEL_BOTTOM);
            return;
        }
        BlockState state = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false);
        BlockRenderDispatcher blocks = client.getBlockRenderer();
        // The logs fill only the lower part of the cube, so their own middle goes to the middle of the area.
        Vec3 middle = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).bounds().getCenter();
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(area.x() + area.width() / 2F, area.y() + area.height() / 2F, ITEM_Z);
        pose.scale(size, -size, size);
        blocks.getBlockModel(state).applyTransform(ItemDisplayContext.GUI, pose, false);
        pose.translate(-middle.x, -middle.y, -middle.z);
        blocks.renderSingleBlock(state, pose, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        pose.popPose();
    }

    /** One smooth gradient from the top to the bottom color, both ARGB. */
    static void sky(GuiGraphics g, Rect area, int top, int bottom) {
        g.fillGradient(area.x(), area.y(), area.right(), area.bottom(), top, bottom);
    }

    /** The purple starry sky of the End, its layers drifting apart; it stands still while the animations are off. */
    static void end(GuiGraphics g, Rect area) {
        long now = ChatConfig.chatAnimations() ? Util.getMillis() : 0;
        sky(g, area, END_TOP, END_BOTTOM);
        End.SKY.draw(g, area, now);
        End.FAR.draw(g, area, now);
        End.NEAR.draw(g, area, now);
        // A scissor only cuts off what is flushed before it ends.
        g.flush();
    }

    /** Repeats a texture such as {@code block/stone_bricks} from the top left; the right and bottom edges cut it off. */
    static void tiles(GuiGraphics g, Rect area, String block, int scale) {
        tiles(g, area, block, scale, area.x(), area.y());
    }

    /** The same on a grid with a corner at the origin, so areas that share an origin join up; every edge cuts it off. */
    static void tiles(GuiGraphics g, Rect area, String block, int scale, int originX, int originY) {
        texture(g, area, block, PIXELS * Math.max(1, scale), originX, originY);
    }

    private static void texture(GuiGraphics g, Rect area, String block, int side, int originX, int originY) {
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
        int left = area.x() - Math.floorMod(area.x() - originX, side);
        int top = area.y() - Math.floorMod(area.y() - originY, side);
        for (int y = top; y < area.bottom(); y += side) {
            for (int x = left; x < area.right(); x += side) {
                tile(out, pose, sprite, new Rect(x, y, side, side), area);
            }
        }
        // A scissor only cuts off what is flushed before it ends.
        g.flush();
    }

    private static void tile(VertexConsumer out, Matrix4f pose, TextureAtlasSprite sprite, Rect whole, Rect area) {
        Rect shown = whole.intersect(area);
        float side = whole.width();
        float left = sprite.getU((shown.x() - whole.x()) / side);
        float right = sprite.getU((shown.right() - whole.x()) / side);
        float top = sprite.getV((shown.y() - whole.y()) / side);
        float bottom = sprite.getV((shown.bottom() - whole.y()) / side);
        vertex(out, pose, shown.x(), shown.y(), left, top);
        vertex(out, pose, shown.x(), shown.bottom(), left, bottom);
        vertex(out, pose, shown.right(), shown.bottom(), right, bottom);
        vertex(out, pose, shown.right(), shown.y(), right, top);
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

    /** A repeating texture whose light is added to what is behind it; it moves by one whole texture per loop, so it never jumps. */
    private enum End {
        SKY(TheEndPortalRenderer.END_SKY_LOCATION, 128, 0xFF271C36, 85_000, 0, 0),
        FAR(TheEndPortalRenderer.END_PORTAL_LOCATION, 256, 0xFF4A4C80, 83_000, 0, 0),
        NEAR(TheEndPortalRenderer.END_PORTAL_LOCATION, 512, 0xFFA8A0F0, 90_000, 0.31F, 0.62F);

        private final RenderType type;
        private final float size;
        private final int tint;
        private final int loopMillis;
        private final float startU;
        private final float startV;

        End(ResourceLocation texture, float size, int tint, int loopMillis, float startU, float startV) {
            type = RenderType.create("betterui_end", DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS,
                    RenderType.TRANSIENT_BUFFER_SIZE, RenderType.CompositeState.builder()
                            .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                            .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                            .setTransparencyState(RenderStateShard.ADDITIVE_TRANSPARENCY)
                            .createCompositeState(false));
            this.size = size;
            this.tint = tint;
            this.loopMillis = loopMillis;
            this.startU = startU;
            this.startV = startV;
        }

        private void draw(GuiGraphics g, Rect area, long now) {
            float moved = (float) Math.floorMod(now, loopMillis) / loopMillis;
            float left = startU + moved;
            float top = startV - moved;
            float right = left + area.width() / size;
            float bottom = top + area.height() / size;
            VertexConsumer out = g.bufferSource().getBuffer(type);
            Matrix4f pose = g.pose().last().pose();
            out.addVertex(pose, area.x(), area.y(), 0).setUv(left, top).setColor(tint);
            out.addVertex(pose, area.x(), area.bottom(), 0).setUv(left, bottom).setColor(tint);
            out.addVertex(pose, area.right(), area.bottom(), 0).setUv(right, bottom).setColor(tint);
            out.addVertex(pose, area.right(), area.y(), 0).setUv(right, top).setColor(tint);
        }
    }
}
