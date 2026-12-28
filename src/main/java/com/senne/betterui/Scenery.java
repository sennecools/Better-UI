package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.senne.betterui.HubLayout.Rect;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    private static final int[] GROUND = {4, 4, 4, 5, 5, 5, 5, 4, 4, 3, 3, 3, 4, 4, 4, 5, 5, 6,
            6, 6, 6, 5, 5, 5, 4, 4, 4, 4, 5, 5, 4, 3, 3, 4, 4};
    private static final int[] CEILING = {3, 2, 2, 1, 1, 2, 3, 3, 4, 3, 2, 1, 1, 2, 2, 3, 2, 1, 1, 1, 2, 3, 4, 3, 2, 2};
    private static final int GROUND_HEIGHT = 16 * BLOCK;
    private static final int POOL = 4;
    private static final int[] TREES = {2, 13, 26};
    private static final int TREE_SPACE = 6;
    private static final int BANNER_TREE = 25;
    private static final int[] PLANTS = {5, 8, 15, 21, 23, 30};
    private static final int PLANT_SPACE = 4;
    private static final ResourceLocation SUN = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    // The color of water in most biomes; without a position the game has none.
    private static final int WATER = 0x3F76E4;

    private static final SequencedMap<Key, ResourceLocation> TEXTURES = new LinkedHashMap<>(KEPT * 2, 0.75F, true);

    private Scenery() {
    }

    enum Kind {
        OVERWORLD(0xFF2D5F9E, 0xFF8FC6EA), NETHER(0xFF240A0C, 0xFF7A2C18), END(0xFF0A0713, 0xFF2A1E40), OTHER(0xFF1A2029, 0xFF39434F);

        final int skyTop;
        final int skyBottom;

        Kind(int skyTop, int skyBottom) {
            this.skyTop = skyTop;
            this.skyBottom = skyBottom;
        }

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

        /** The picture of the sun, which the caller closes; null when it cannot be read. */
        @Nullable
        NativeImage sun();
    }

    private record Key(Kind kind, Size size, boolean banner) {
    }

    /** The size of the texture, and how wide its blocks of 16 pixels are on the screen. */
    record Size(int width, int height, int block) {
        static Size of(Rect area) {
            Window window = Minecraft.getInstance().getWindow();
            return of(area, window == null ? 0 : (int) window.getGuiScale());
        }

        // Half a pixel of the interface is only a whole one on the screen at an even scale.
        static Size of(Rect area, int guiScale) {
            int block = area.height() < SMALL_BELOW && guiScale % 2 == 0 ? SMALL_BLOCK : BLOCK;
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

    /** The y of the ground, water or lava under this x, for whatever stands in the landscape. */
    static int ground(Kind kind, Rect area, int x) {
        Size size = Size.of(area);
        int blocks = size.ground(Math.clamp((x - area.x()) / size.block(), 0, size.columns() - 1));
        return area.bottom() - size.block() * (kind == Kind.NETHER || kind == Kind.OVERWORLD ? Math.max(blocks, size.blocks(POOL)) : blocks);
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
        painter.sky(kind.skyTop, kind.skyBottom);
        switch (kind) {
            case OVERWORLD -> {
                List<Layer> grass = List.of(new Layer("short_grass", Blocks.GRASS_BLOCK));
                painter.sun();
                painter.ground(List.of(new Layer("grass_block_side"), new Layer("grass_block_side_overlay", Blocks.GRASS_BLOCK)),
                        plain("dirt"), plain("stone"));
                painter.pools(List.of(new Layer("water_still", Blocks.WATER)), plain("dirt"));
                painter.plants(List.of(grass, plain("poppy"), grass, plain("dandelion"), grass, plain("cornflower")));
                painter.trees(plain("oak_log"), List.of(new Layer("oak_leaves", Blocks.OAK_LEAVES, true), new Layer("oak_leaves", Blocks.OAK_LEAVES)));
            }
            case NETHER -> {
                painter.ceiling(plain("netherrack"), plain("glowstone"));
                painter.ground(plain("crimson_nylium_side"), plain("netherrack"), plain("blackstone"));
                painter.pools(plain("lava_still"), plain("netherrack"));
                painter.plants(List.of(plain("crimson_roots"), plain("crimson_fungus")));
                painter.trees(plain("crimson_stem"), plain("nether_wart_block"));
            }
            case END -> {
                painter.ground(plain("end_stone"), plain("end_stone"), plain("end_stone"));
                painter.pillars(plain("obsidian"));
            }
            case OTHER -> painter.ground(plain("stone"), plain("stone"), plain("stone"));
        }
        return painter.image();
    }

    private static List<Layer> plain(String texture) {
        return List.of(new Layer(texture));
    }

    /** A block is drawn as one or more of these on top of each other; what is behind is darker and fills the holes of the front. */
    private record Layer(ResourceLocation sprite, @Nullable Block tint, boolean behind) {
        private Layer(String texture) {
            this(texture, null);
        }

        private Layer(String texture, @Nullable Block tint) {
            this(texture, tint, false);
        }

        private Layer(String texture, @Nullable Block tint, boolean behind) {
            this(ResourceLocation.withDefaultNamespace("block/" + texture), tint, behind);
        }
    }

    private record Atlas(Minecraft client) implements Source {
        @Override
        public SpriteContents sprite(ResourceLocation id) {
            return client.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(id).contents();
        }

        @Override
        public int tint(Block block) {
            return block == Blocks.WATER ? WATER : client.getBlockColors().getColor(block.defaultBlockState(), null, null, 0);
        }

        @Override
        @Nullable
        public NativeImage sun() {
            try (InputStream picture = client.getResourceManager().open(SUN)) {
                return NativeImage.read(picture);
            } catch (IOException missing) {
                return null;
            }
        }
    }

    /** Works in ARGB; rows of blocks count from the bottom, so only the top row can be cut off. */
    private static final class Painter {
        private static final int SUN_ROOM = 24;
        // Only a quarter of the picture is the sun itself, the rest is its light.
        private static final int SUN_PICTURE = 32;
        private static final int LARGE_SUN_FROM = 112;
        private static final int BEHIND = 0xFF999999;
        private static final int MAX_TRUNK = 3;
        private static final int TRUNK_HEIGHT = 4 * BLOCK;
        // How many blocks of leaves stand on each side of the trunk, from the bottom up.
        private static final int[] FULL_CROWN = {2, 2, 1, 1};
        private static final int[] SMALL_CROWN = {1, 1, 0};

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
            for (int y = 0; y < height; y++) {
                Arrays.fill(pixels, y * width, (y + 1) * width, FastColor.ARGB32.lerp(y / Math.max(1F, height - 1), top, bottom));
            }
        }

        /** Adds its light to the sky, as the game does. */
        private void sun() {
            try (NativeImage picture = source.sun()) {
                if (picture == null) {
                    return;
                }
                int scale = height >= LARGE_SUN_FROM ? 2 : 1;
                int left = Math.min(sunLeft() + SUN_ROOM / 2, width - SUN_PICTURE * scale / 8) - SUN_PICTURE * scale / 2;
                int top = height / 9 + SUN_ROOM / 2 - SUN_PICTURE * scale / 2;
                int[] light = texture(picture, picture.getWidth(), picture.getHeight(), SUN_PICTURE);
                for (int i = 0; i < light.length * scale * scale; i++) {
                    int x = i % (SUN_PICTURE * scale);
                    int y = i / (SUN_PICTURE * scale);
                    add(left + x, top + y, light[y / scale * SUN_PICTURE + x / scale]);
                }
            }
        }

        private int sunLeft() {
            return banner ? width * 62 / 100 - SUN_ROOM / 2 : width * 33 / 40;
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
                int blocks = size.blocks(CEILING[column * CEILING.length / size.columns()]);
                for (int depth = 0; depth < blocks; depth++) {
                    tile(rock, column, rows - 1 - depth);
                }
                if (column % 7 == 3) {
                    tile(lamp, column, rows - 1 - blocks);
                }
            }
        }

        /** Fewer in a narrow landscape and none in a pool. */
        private void plants(List<List<Layer>> plants) {
            int step = Math.ceilDiv(PLANT_SPACE * PLANTS.length, size.columns());
            for (int i = 0; i < PLANTS.length; i += step) {
                int column = PLANTS[i] * size.columns() / GROUND.length;
                if (size.ground(column) >= size.blocks(POOL)) {
                    tile(plants.get(i % plants.size()), column, size.ground(column));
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
                int[] sides = length == MAX_TRUNK && !banner ? FULL_CROWN : SMALL_CROWN;
                for (int row = 0; row < sides.length; row++) {
                    for (int side = -sides[row]; side <= sides[row]; side++) {
                        tile(crown, column + side, foot + length + row);
                    }
                }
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
                int column = Math.max(BANNER_TREE * size.columns() / GROUND.length, Math.ceilDiv(sunLeft() + SUN_ROOM, BLOCK) + 1);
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

        private void blend(int x, int y, int color) {
            if (x < 0 || y < 0 || x >= width || y >= height) {
                return;
            }
            int i = y * width + x;
            int opaque = FastColor.ARGB32.opaque(color);
            int alpha = FastColor.ARGB32.alpha(color);
            pixels[i] = alpha == 255 ? opaque : FastColor.ARGB32.lerp(alpha / 255F, pixels[i], opaque);
        }

        private void add(int x, int y, int light) {
            if (x >= 0 && y >= 0 && x < width && y < height) {
                int i = y * width + x;
                int alpha = FastColor.ARGB32.alpha(light);
                pixels[i] = FastColor.ARGB32.color(255, Math.min(255, FastColor.ARGB32.red(pixels[i]) + FastColor.ARGB32.red(light) * alpha / 255),
                        Math.min(255, FastColor.ARGB32.green(pixels[i]) + FastColor.ARGB32.green(light) * alpha / 255),
                        Math.min(255, FastColor.ARGB32.blue(pixels[i]) + FastColor.ARGB32.blue(light) * alpha / 255));
            }
        }

        /** The first frame at 16x16. */
        private int[] texture(Layer layer) {
            SpriteContents sprite = source.sprite(layer.sprite());
            int tint = layer.tint() == null ? -1 : FastColor.ARGB32.opaque(source.tint(layer.tint()));
            int[] front = texture(sprite.getOriginalImage(), sprite.width(), sprite.height(), BLOCK);
            int[] texture = new int[front.length];
            for (int i = 0; i < texture.length; i++) {
                texture[i] = layer.behind() ? FastColor.ARGB32.multiply(FastColor.ARGB32.multiply(front[front.length - 1 - i], tint), BEHIND)
                        : FastColor.ARGB32.multiply(front[i], tint);
            }
            return texture;
        }

        /** The top left part of an image in this many pixels each way; larger pictures of a resource pack are averaged. */
        private static int[] texture(NativeImage image, int width, int height, int side) {
            int[] texture = new int[side * side];
            for (int i = 0; i < texture.length; i++) {
                texture[i] = average(image, width, height, side, i % side, i / side);
            }
            return texture;
        }

        private static int average(NativeImage image, int width, int height, int side, int x, int y) {
            int left = x * width / side;
            int top = y * height / side;
            int right = Math.max(left + 1, (x + 1) * width / side);
            int bottom = Math.max(top + 1, (y + 1) * height / side);
            long alpha = 0;
            long red = 0;
            long green = 0;
            long blue = 0;
            for (int py = top; py < bottom; py++) {
                for (int px = left; px < right; px++) {
                    int color = image.getPixelRGBA(px, py);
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
