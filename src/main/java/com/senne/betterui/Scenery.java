package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.senne.betterui.HubLayout.Rect;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.SequencedMap;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

/** Landscapes from block textures, baked once per kind and size. */
final class Scenery {
    static final int KEPT = 8;
    static final int MAX_WIDTH = 1536;
    static final int MAX_HEIGHT = 384;

    private static final int BLOCK = 16;
    private static final int SMALL_BLOCK = 8;
    private static final int SMALL_BELOW = 96;
    // Heights in blocks for a landscape of 16 blocks high, stretched over the whole width.
    private static final int[] GROUND = {4, 4, 5, 5, 6, 6, 5, 4, 4, 3, 3, 3, 4, 4, 5, 6, 7, 8,
            8, 7, 6, 5, 5, 4, 4, 4, 5, 5, 4, 4, 3, 3, 4, 4, 5};
    private static final int GROUND_HEIGHT = 16 * BLOCK;
    private static final int POOL = 4;
    private static final int[] TREES = {2, 13, 26};
    private static final int TREE_SPACE = 4;
    private static final int BANNER_TREE = 25;
    private static final int[] HILLS = {5, 6, 7, 8, 9, 9, 8, 7, 6, 6, 7, 8, 9, 10, 9, 8, 7, 6, 5, 5, 6, 7, 8, 8, 7, 6};
    private static final int HILLS_HEIGHT = 18;

    private static final SequencedMap<Key, ResourceLocation> TEXTURES = new LinkedHashMap<>(KEPT * 2, 0.75F, true);

    private Scenery() {
    }

    enum Kind {
        OVERWORLD, NETHER, END, OTHER;

        static Kind of(ResourceLocation dimension) {
            if (dimension.equals(Level.OVERWORLD.location())) {
                return OVERWORLD;
            }
            if (dimension.equals(Level.NETHER.location())) {
                return NETHER;
            }
            return dimension.equals(Level.END.location()) ? END : OTHER;
        }
    }

    /** The block textures of the game; the sprites stay with their atlas, so never close one. */
    interface Source {
        SpriteContents sprite(ResourceLocation id);

        /** Without a position, as for the item of the block. */
        int tint(Block block);
    }

    private record Key(Kind kind, Size size, boolean banner) {
    }

    /** The size of the texture, and how wide its blocks of 16 pixels are on the screen. */
    record Size(int width, int height, int block) {
        static Size of(Rect area) {
            int block = area.height() < SMALL_BELOW ? SMALL_BLOCK : BLOCK;
            while (pixels(area.width(), block) > MAX_WIDTH || pixels(area.height(), block) > MAX_HEIGHT) {
                block *= 2;
            }
            return new Size(pixels(area.width(), block), pixels(area.height(), block), block);
        }

        private static int pixels(int units, int block) {
            return Math.ceilDiv(units * BLOCK, block);
        }

        private int columns() {
            return Math.max(1, Math.ceilDiv(width, BLOCK));
        }

        private int ground(int column) {
            return blocks(GROUND[column * GROUND.length / columns()]);
        }

        private int blocks(int height) {
            return Math.max(1, Math.round((float) height * this.height / GROUND_HEIGHT));
        }
    }

    /** Fills the whole area; what moves or stands in the landscape is drawn on top by the view. */
    static void draw(GuiGraphics g, Kind kind, Rect area) {
        draw(g, kind, area, false);
    }

    /** The same ground with room for a title on the left and a ring on the right, so with other trees and another sun. */
    static void drawBanner(GuiGraphics g, Kind kind, Rect area) {
        draw(g, kind, area, true);
    }

    private static void draw(GuiGraphics g, Kind kind, Rect area, boolean banner) {
        if (area.width() <= 0 || area.height() <= 0) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        // Null only in a unit test, where no texture can exist.
        if (client.getTextureManager() != null) {
            draw(g, kind, area, banner, client.getTextureManager(), new Atlas(client));
        }
    }

    static void draw(GuiGraphics g, Kind kind, Rect area, boolean banner, TextureManager textures, Source source) {
        Size size = Size.of(area);
        g.blit(texture(new Key(kind, size, banner), textures, source), area.x(), area.y(), area.width(), area.height(),
                0, 0, size.width(), size.height(), size.width(), size.height());
    }

    /** The y of the ground under this x, for whatever stands in the landscape. */
    static int ground(Kind kind, Rect area, int x) {
        Size size = Size.of(area);
        int blocks = size.ground(Math.clamp((x - area.x()) / size.block(), 0, size.columns() - 1));
        return area.bottom() - size.block() * (kind == Kind.NETHER ? Math.max(blocks, size.blocks(POOL)) : blocks);
    }

    private static ResourceLocation texture(Key key, TextureManager textures, Source source) {
        ResourceLocation known = TEXTURES.get(key);
        if (known != null) {
            return known;
        }
        NativeImage image = bake(key.kind(), key.size(), key.banner(), source);
        ResourceLocation baked = textures.register("betterui_scenery", new DynamicTexture(image));
        TEXTURES.put(key, baked);
        if (TEXTURES.size() > KEPT) {
            textures.release(TEXTURES.pollFirstEntry().getValue());
        }
        return baked;
    }

    /** Releases every texture: after a resource reload and on logout. */
    static void clear() {
        while (!TEXTURES.isEmpty()) {
            Minecraft.getInstance().getTextureManager().release(TEXTURES.pollFirstEntry().getValue());
        }
    }

    /** The caller owns the image. */
    static NativeImage bake(Kind kind, Size size, boolean banner, Source source) {
        Painter painter = new Painter(size, banner, source);
        switch (kind) {
            case OVERWORLD -> {
                painter.sky(0xFF2D5F9E, 0xFF8FC6EA);
                painter.sun(0xFFFFF3B0);
                painter.hills(0x965B8BB5);
                painter.ground(List.of(new Layer("grass_block_side"), new Layer("grass_block_side_overlay", Blocks.GRASS_BLOCK)),
                        plain("dirt"), plain("stone"));
                painter.trees(plain("oak_log"), List.of(new Layer("oak_leaves", Blocks.OAK_LEAVES)));
            }
            case NETHER -> {
                painter.sky(0xFF240A0C, 0xFF7A2C18);
                painter.hills(0x96481410);
                painter.ceiling(plain("netherrack"), plain("glowstone"));
                painter.ground(plain("crimson_nylium_side"), plain("netherrack"), plain("blackstone"));
                painter.pools(plain("lava_still"), plain("netherrack"));
                painter.trees(plain("crimson_stem"), plain("nether_wart_block"));
            }
            case END -> {
                painter.sky(0xFF0A0713, 0xFF2A1E40);
                painter.stars(0xFFB9A8D8);
                painter.hills(0x963A2C56);
                painter.ground(plain("end_stone"), plain("end_stone"), plain("end_stone"));
                painter.pillars(plain("obsidian"));
            }
            case OTHER -> {
                painter.sky(0xFF1A2029, 0xFF39434F);
                painter.ground(plain("stone"), plain("stone"), plain("stone"));
            }
        }
        return painter.image();
    }

    private static List<Layer> plain(String texture) {
        return List.of(new Layer(texture));
    }

    /** A block is drawn as one or more of these on top of each other. */
    private record Layer(ResourceLocation sprite, @Nullable Block tint) {
        private Layer(String texture) {
            this(texture, null);
        }

        private Layer(String texture, @Nullable Block tint) {
            this(ResourceLocation.withDefaultNamespace("block/" + texture), tint);
        }
    }

    private record Atlas(Minecraft client) implements Source {
        @Override
        public SpriteContents sprite(ResourceLocation id) {
            return client.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(id).contents();
        }

        @Override
        public int tint(Block block) {
            return client.getBlockColors().getColor(block.defaultBlockState(), null, null, 0);
        }
    }

    /** Works in ARGB; rows of blocks count from the bottom, so only the top row can be cut off. */
    private static final class Painter {
        private static final int BANDS = 12;
        private static final int SUN = 24;
        private static final int STAR_SPACE = 900;
        private static final int MAX_TRUNK = 3;
        private static final int TRUNK_HEIGHT = 4 * BLOCK;

        private final Size size;
        private final boolean banner;
        private final int width;
        private final int height;
        private final Source source;
        private final int[] pixels;
        private final Map<Layer, int[]> textures = new HashMap<>();

        private Painter(Size size, boolean banner, Source source) {
            this.size = size;
            this.banner = banner;
            this.source = source;
            width = size.width();
            height = size.height();
            pixels = new int[width * height];
        }

        private NativeImage image() {
            NativeImage image = new NativeImage(width, height, false);
            for (int i = 0; i < pixels.length; i++) {
                image.setPixelRGBA(i % width, i / width, FastColor.ABGR32.fromArgb32(pixels[i]));
            }
            return image;
        }

        private void sky(int top, int bottom) {
            for (int band = 0; band < BANDS; band++) {
                int from = height * band / BANDS;
                int to = height * (band + 1) / BANDS;
                Arrays.fill(pixels, from * width, to * width, FastColor.ARGB32.lerp(band / (BANDS - 1F), top, bottom));
            }
        }

        private void sun(int color) {
            fill(sunLeft(), height / 9, SUN, SUN, color);
        }

        private int sunLeft() {
            return banner ? width * 62 / 100 - SUN / 2 : width * 33 / 40;
        }

        private void stars(int color) {
            Random places = new Random(1);
            for (int i = 0; i < pixels.length / STAR_SPACE; i++) {
                fill(places.nextInt(width), places.nextInt(height), 1, 1, color);
            }
        }

        private void hills(int color) {
            for (int column = 0; column < size.columns(); column++) {
                int hill = hill(column) * height / HILLS_HEIGHT;
                fill(column * BLOCK, height - hill, BLOCK, hill, color);
            }
        }

        private int hill(int column) {
            return HILLS[column * HILLS.length / size.columns()];
        }

        private void ground(List<Layer> top, List<Layer> middle, List<Layer> low) {
            for (int column = 0; column < size.columns(); column++) {
                int blocks = size.ground(column);
                for (int depth = 0; depth < blocks; depth++) {
                    tile(depth == 0 ? top : depth < 3 ? middle : low, column, blocks - 1 - depth);
                }
            }
        }

        private void pools(List<Layer> liquid, List<Layer> floor) {
            int level = size.blocks(POOL);
            for (int column = 0; column < size.columns(); column++) {
                int blocks = size.ground(column);
                if (blocks < level) {
                    tile(floor, column, blocks - 1);
                    for (int row = blocks; row < level; row++) {
                        tile(liquid, column, row);
                    }
                }
            }
        }

        private void ceiling(List<Layer> rock, List<Layer> lamp) {
            int rows = Math.ceilDiv(height, BLOCK);
            for (int column = 0; column < size.columns(); column++) {
                int blocks = size.blocks(hill(column) - 5);
                for (int depth = 0; depth <= blocks; depth++) {
                    tile(depth == blocks && column % 7 == 3 ? lamp : rock, column, rows - 1 - depth);
                }
            }
        }

        private void trees(List<Layer> trunk, List<Layer> crown) {
            int length = Math.min(MAX_TRUNK, height / TRUNK_HEIGHT);
            for (int column : places(length)) {
                int foot = size.ground(column);
                for (int i = 0; i < length; i++) {
                    tile(trunk, column, foot + i);
                }
                for (int side = -1; side <= 1; side++) {
                    tile(crown, column + side, foot + length);
                    tile(crown, column + side, foot + length + 1);
                }
                tile(crown, column, foot + length + 2);
            }
        }

        private void pillars(List<Layer> block) {
            int length = Math.min(MAX_TRUNK, height / TRUNK_HEIGHT);
            for (int column : places(length)) {
                for (int side = 0; side <= 1 && column + side < size.columns(); side++) {
                    for (int row = size.ground(column + side); row < size.ground(column) + length + 2; row++) {
                        tile(block, column + side, row);
                    }
                }
            }
        }

        /** Fewer in a narrow landscape and none in a low one; a banner has at most one, to the right of its sun. */
        private int[] places(int length) {
            if (banner) {
                int column = Math.max(BANNER_TREE * size.columns() / GROUND.length, Math.ceilDiv(sunLeft() + SUN, BLOCK) + 1);
                return length == 0 || column >= size.columns() ? new int[0] : new int[] {column};
            }
            int step = Math.ceilDiv(TREE_SPACE * TREES.length, size.columns());
            return IntStream.range(0, length == 0 ? 0 : TREES.length).filter(i -> i % step == 0)
                    .map(i -> TREES[i] * size.columns() / GROUND.length).toArray();
        }

        private void tile(List<Layer> block, int column, int row) {
            for (Layer layer : block) {
                int[] texture = textures.computeIfAbsent(layer, this::texture);
                for (int i = 0; i < texture.length; i++) {
                    blend(column * BLOCK + i % BLOCK, height - (row + 1) * BLOCK + i / BLOCK, texture[i]);
                }
            }
        }

        private void fill(int left, int top, int columns, int rows, int color) {
            for (int y = top; y < top + rows; y++) {
                for (int x = left; x < left + columns; x++) {
                    blend(x, y, color);
                }
            }
        }

        private void blend(int x, int y, int color) {
            if (x < 0 || y < 0 || x >= width || y >= height) {
                return;
            }
            int i = y * width + x;
            int opaque = FastColor.ARGB32.opaque(color);
            int alpha = FastColor.ARGB32.alpha(color);
            pixels[i] = alpha == 255 ? opaque : FastColor.ARGB32.lerp(alpha / 255F, pixels[i], opaque);
        }

        /** The first frame at 16x16; larger textures of a resource pack are averaged. */
        private int[] texture(Layer layer) {
            SpriteContents sprite = source.sprite(layer.sprite());
            int tint = layer.tint() == null ? -1 : FastColor.ARGB32.opaque(source.tint(layer.tint()));
            int[] texture = new int[BLOCK * BLOCK];
            for (int i = 0; i < texture.length; i++) {
                texture[i] = FastColor.ARGB32.multiply(average(sprite, i % BLOCK, i / BLOCK), tint);
            }
            return texture;
        }

        private static int average(SpriteContents sprite, int x, int y) {
            int left = x * sprite.width() / BLOCK;
            int top = y * sprite.height() / BLOCK;
            int right = Math.max(left + 1, (x + 1) * sprite.width() / BLOCK);
            int bottom = Math.max(top + 1, (y + 1) * sprite.height() / BLOCK);
            long alpha = 0;
            long red = 0;
            long green = 0;
            long blue = 0;
            for (int py = top; py < bottom; py++) {
                for (int px = left; px < right; px++) {
                    int color = sprite.getOriginalImage().getPixelRGBA(px, py);
                    int weight = FastColor.ABGR32.alpha(color);
                    alpha += weight;
                    red += (long) weight * FastColor.ABGR32.red(color);
                    green += (long) weight * FastColor.ABGR32.green(color);
                    blue += (long) weight * FastColor.ABGR32.blue(color);
                }
            }
            return alpha == 0 ? 0 : FastColor.ARGB32.color((int) (alpha / ((right - left) * (bottom - top))),
                    (int) (red / alpha), (int) (green / alpha), (int) (blue / alpha));
        }
    }
}
