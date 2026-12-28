package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.senne.betterui.HubLayout.Rect;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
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
    private static final int[] GROUND = {4, 4, 4, 5, 5, 5, 5, 4, 4, 4, 4, 4, 4, 4, 4, 5, 5, 6,
            6, 6, 6, 5, 5, 5, 4, 4, 4, 4, 5, 5, 4, 4, 4, 4, 4};
    private static final int[] CEILING = {3, 2, 2, 1, 1, 2, 3, 3, 4, 3, 2, 1, 1, 2, 2, 3, 2, 1, 1, 1, 2, 3, 4, 3, 2, 2};
    private static final int GROUND_HEIGHT = 16 * BLOCK;
    private static final int POOL = 4;
    private static final int POOL_FROM = 9;
    private static final int POOL_TO = 12;
    private static final int LEAST_POOL = 3;
    // Left of the pool there is room for its bank and the first tree.
    private static final int LEAST_SHORE = 3;
    private static final int[] TREES = {2, 13, 26};
    private static final int TREE_SPACE = 6;
    private static final int SUN_ROOM = 24;
    // In a landscape of 408 by 196; only the height of a cloud is always the same.
    private static final int CLOUDS_WIDTH = 408;
    private static final int CLOUDS_HEIGHT = 196;
    private static final List<Rect> CLOUDS = List.of(new Rect(160, 48, 44, 7), new Rect(236, 20, 70, 7));
    private static final int CLOUD_TOP = 5;
    private static final int CLOUD = 0x96FFFFFF;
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

    private record Key(Kind kind, Size size, @Nullable Over over) {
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

        /** The pool is one block deep, and the ground on both sides is as high as its surface. */
        private int ground(int column) {
            int surface = blocks(POOL);
            int from = poolFrom();
            int to = poolTo();
            if (surface > 1 && from >= LEAST_SHORE && column >= from - 1 && column <= to) {
                return column < from || column == to ? surface : surface - 1;
            }
            return blocks(GROUND[column * GROUND.length / columns()]);
        }

        private int poolFrom() {
            return Math.min(Math.ceilDiv(POOL_FROM * columns(), GROUND.length), poolTo() - LEAST_POOL);
        }

        /** The first column of ground after the pool. */
        private int poolTo() {
            return Math.ceilDiv(POOL_TO * columns(), GROUND.length);
        }

        private int sunY() {
            return height / 9 + SUN_ROOM / 2;
        }

        private int blocks(int height) {
            return Math.max(1, Math.round((float) height * this.height / GROUND_HEIGHT));
        }
    }

    /** What the view draws over a banner: its text, its picture and its button. */
    record Over(Rect text, Rect picture, Rect button) {
        /** In pixels of the texture; the text in whole blocks, so a clock in it does not bake a new one every second. */
        Over in(Rect area, Size size) {
            Rect said = in(text, area, size);
            return new Over(new Rect(0, 0, Math.ceilDiv(said.right(), BLOCK) * BLOCK, said.bottom()), in(picture, area, size), in(button, area, size));
        }

        private static Rect in(Rect part, Rect area, Size size) {
            return new Rect(Size.pixels(part.x() - area.x(), size.block()), Size.pixels(part.y() - area.y(), size.block()),
                    Size.pixels(part.width(), size.block()), Size.pixels(part.height(), size.block()));
        }
    }

    /**
     * Where everything stands in a banner, so nothing is half behind the text or crosses the picture. The tree has its column,
     * the ground under it and its logs; without room for a whole one there are no logs. The sun is -1 without room.
     */
    record Plan(int[] levels, int[] ceiling, int tree, int logs, int sun, List<Integer> plants) {
        private static final int CROWN = 5;
        private static final int LEAST_LOGS = 4;
        private static final int MOST_LOGS = 6;
        private static final int LEAST_HILL = 3;
        private static final int MARGIN = 4;

        static Plan of(Kind kind, Size size, Over over) {
            int height = size.height();
            Rect text = over.text();
            Rect picture = over.picture();
            // The button stands in the ground, and the picture never does.
            int plateau = Math.max(2, Math.ceilDiv(height - over.button().y(), BLOCK));
            int under = Math.max(1, (height - picture.bottom() - Ui.TIGHT) / BLOCK);
            int free = Math.clamp((picture.x() - 2 * MARGIN) / BLOCK, 0, size.columns());
            int said = text.right() / BLOCK;
            int crown = free - CROWN;
            boolean beside = crown >= said;
            int foot = beside ? Math.min(plateau - 1, under) : plateau;
            int roof = kind == Kind.NETHER ? height - (Math.ceilDiv(height, BLOCK) - 2) * BLOCK : 0;
            int top = beside ? roof : Math.max(roof, text.bottom());
            int room = crown < 0 || kind == Kind.OTHER ? 0 : Math.min(MOST_LOGS, (height - top) / BLOCK - foot - 1);
            int logs = room < LEAST_LOGS ? 0 : room;

            int slope = crown - 1;
            int hill = slope - Math.clamp(slope - said, LEAST_HILL, CROWN);
            int[] levels = IntStream.range(0, size.columns()).map(column -> {
                if (logs == 0) {
                    return column >= free ? Math.min(plateau, under) : column >= free - LEAST_HILL - 1 ? plateau + 1 : plateau;
                }
                if (!beside) {
                    return column >= free ? Math.min(plateau + 1, under) : plateau;
                }
                return column >= crown ? foot : column >= hill && column < slope ? plateau + 1 : plateau;
            }).toArray();
            int whole = logs == 0 ? 0 : (foot + logs + 1) * BLOCK;
            Rect tree = new Rect(crown * BLOCK, height - whole, logs == 0 ? 0 : CROWN * BLOCK, whole);
            int trunk = crown + CROWN / 2;
            int sun = sun(size, text, tree, picture);
            int[] ceiling = IntStream.range(0, size.columns()).map(column -> {
                Rect second = new Rect(column * BLOCK, 0, BLOCK, 2 * BLOCK);
                return CEILING[column * CEILING.length / size.columns()] > 2 && column != sun / BLOCK && !touch(second, picture, MARGIN) ? 2 : 1;
            }).toArray();
            return new Plan(levels, ceiling, trunk, logs, sun, plants(size, levels, over, logs == 0 ? -1 : trunk));
        }

        /** The middle of the widest free part of the sky at its height. */
        private static int sun(Size size, Rect text, Rect tree, Rect picture) {
            int from = 0;
            int start = 0;
            int end = 0;
            for (int x = 0; x <= size.width(); x++) {
                Rect strip = new Rect(x, size.sunY() - SUN_ROOM / 2, 1, SUN_ROOM);
                if (x == size.width() || touch(strip, text, 0) || touch(strip, tree, 0) || touch(strip, picture, MARGIN)) {
                    if (x - from > end - start) {
                        start = from;
                        end = x;
                    }
                    from = x + 1;
                }
            }
            return end - start < SUN_ROOM ? -1 : (start + end) / 2;
        }

        /** A few, only right of the button and clear of everything else. */
        private static List<Integer> plants(Size size, int[] levels, Over over, int trunk) {
            List<Integer> plants = new ArrayList<>();
            int column = Math.ceilDiv(over.button().right(), BLOCK);
            while ((column + 1) * BLOCK <= size.width()) {
                Rect plant = new Rect(column * BLOCK, size.height() - (levels[column] + 1) * BLOCK, BLOCK, BLOCK);
                boolean clear = column != trunk && !touch(plant, over.text(), MARGIN) && !touch(plant, over.picture(), MARGIN);
                if (clear) {
                    plants.add(column);
                }
                column += clear ? 2 + (plants.size() + 1) % 2 : 1;
            }
            return List.copyOf(plants);
        }

        private static boolean touch(Rect one, Rect other, int margin) {
            Rect shared = one.intersect(new Rect(other.x() - margin, other.y() - margin, other.width() + 2 * margin, other.height() + 2 * margin));
            return shared.width() > 0 && shared.height() > 0;
        }
    }

    /** Fills the whole area; what moves or stands in the landscape is drawn on top by the view. */
    static void draw(GuiGraphics g, Kind kind, Rect area) {
        draw(g, kind, area, null);
    }

    /** A landscape around what the view draws on top of it. */
    static void drawBanner(GuiGraphics g, Kind kind, Rect area, Over over) {
        draw(g, kind, area, over);
    }

    private static void draw(GuiGraphics g, Kind kind, Rect area, @Nullable Over over) {
        if (area.width() <= 0 || area.height() <= 0) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        // Null only in a unit test, where no texture can exist.
        if (client.getTextureManager() != null) {
            draw(g, kind, area, over, client.getTextureManager(), new Atlas(client));
        }
    }

    static void draw(GuiGraphics g, Kind kind, Rect area, @Nullable Over over, TextureManager textures, Source source) {
        Size size = Size.of(area);
        g.blit(texture(new Key(kind, size, over == null ? null : over.in(area, size)), textures, source), area.x(), area.y(), area.width(), area.height(),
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
        NativeImage image = bake(key.kind(), key.size(), key.over(), source);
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
    static NativeImage bake(Kind kind, Size size, @Nullable Over over, Source source) {
        Painter painter = new Painter(size, over == null ? null : Plan.of(kind, size, over), source);
        painter.sky(kind.skyTop, kind.skyBottom);
        switch (kind) {
            case OVERWORLD -> {
                List<Layer> grass = List.of(new Layer("short_grass", Blocks.GRASS_BLOCK));
                painter.sun();
                painter.clouds();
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
                painter.pillars(plain("obsidian"), plain("bedrock"));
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
        @Nullable
        private final Plan plan;
        private final int[] levels;
        private final int width;
        private final int height;
        private final Source source;
        private final int[] pixels;
        private final Map<Layer, int[]> textures = new HashMap<>();

        private Painter(Size size, @Nullable Plan plan, Source source) {
            this.size = size;
            this.plan = plan;
            levels = plan == null ? IntStream.range(0, size.columns()).map(size::ground).toArray() : plan.levels();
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
            if (plan != null && plan.sun() < 0) {
                return;
            }
            try (NativeImage picture = source.sun()) {
                if (picture == null) {
                    return;
                }
                int scale = height >= LARGE_SUN_FROM ? 2 : 1;
                int middle = plan != null ? plan.sun() : Math.min(width * 33 / 40 + SUN_ROOM / 2, width - SUN_PICTURE * scale / 8);
                int left = middle - SUN_PICTURE * scale / 2;
                int top = size.sunY() - SUN_PICTURE * scale / 2;
                int[] light = texture(picture, picture.getWidth(), picture.getHeight(), SUN_PICTURE);
                for (int i = 0; i < light.length * scale * scale; i++) {
                    int x = i % (SUN_PICTURE * scale);
                    int y = i / (SUN_PICTURE * scale);
                    add(left + x, top + y, light[y / scale * SUN_PICTURE + x / scale]);
                }
            }
        }

        /** None in a banner or in a landscape too low for trees. */
        private void clouds() {
            if (plan != null || trunkLength() == 0) {
                return;
            }
            for (Rect cloud : CLOUDS) {
                int x = cloud.x() * width / CLOUDS_WIDTH;
                int y = cloud.y() * height / CLOUDS_HEIGHT;
                int wide = cloud.width() * width / CLOUDS_WIDTH;
                fill(new Rect(x, y, wide, cloud.height()), CLOUD);
                fill(new Rect(x + wide / 5, y - CLOUD_TOP, wide * 3 / 5, CLOUD_TOP), CLOUD);
            }
        }

        private void fill(Rect area, int color) {
            for (int y = area.y(); y < area.bottom(); y++) {
                for (int x = area.x(); x < area.right(); x++) {
                    blend(x, y, color);
                }
            }
        }

        private void ground(List<Layer> top, List<Layer> middle, List<Layer> low) {
            for (int column = 0; column < size.columns(); column++) {
                int blocks = levels[column];
                for (int depth = 0; depth < blocks; depth++) {
                    // Only a hill of a banner is that deep, where one lower block would look lost.
                    tile(depth == 0 ? top : depth < 3 || plan != null ? middle : low, column, blocks - 1 - depth);
                }
            }
        }

        /** None in a banner, where a pool would be cut off at the edge. */
        private void pools(List<Layer> liquid, List<Layer> floor) {
            int level = plan == null ? size.blocks(POOL) : 0;
            for (int column = 0; column < size.columns(); column++) {
                int blocks = levels[column];
                if (blocks < level) {
                    tile(floor, column, blocks - 1);
                    for (int row = blocks; row < level; row++) {
                        tile(liquid, column, row);
                    }
                }
            }
        }

        /** In a banner it is thin, and its only lamp hangs where another dimension has the sun. */
        private void ceiling(List<Layer> rock, List<Layer> lamp) {
            int rows = Math.ceilDiv(height, BLOCK);
            for (int column = 0; column < size.columns(); column++) {
                int blocks = plan == null ? size.blocks(CEILING[column * CEILING.length / size.columns()]) : plan.ceiling()[column];
                for (int depth = 0; depth < blocks; depth++) {
                    tile(rock, column, rows - 1 - depth);
                }
                if (plan == null ? column % 7 == 3 : plan.sun() >= 0 && column == plan.sun() / BLOCK) {
                    tile(lamp, column, rows - 1 - blocks);
                }
            }
        }

        /** Fewer in a narrow landscape and none in a pool. */
        private void plants(List<List<Layer>> plants) {
            int step = Math.ceilDiv(PLANT_SPACE * PLANTS.length, size.columns());
            List<Integer> columns = plan != null ? plan.plants() : IntStream.range(0, PLANTS.length).filter(i -> i % step == 0)
                    .map(i -> PLANTS[i] * size.columns() / GROUND.length).filter(column -> levels[column] >= size.blocks(POOL)).boxed().toList();
            for (int i = 0; i < columns.size(); i++) {
                tile(plants.get(i % plants.size()), columns.get(i), levels[columns.get(i)]);
            }
        }

        private void trees(List<Layer> trunk, List<Layer> crown) {
            if (plan != null) {
                if (plan.logs() > 0) {
                    // The highest three logs are inside the leaves.
                    tree(plan.tree(), plan.logs() - 3, FULL_CROWN, trunk, crown);
                }
                return;
            }
            int length = trunkLength();
            int[] sides = length == MAX_TRUNK ? FULL_CROWN : SMALL_CROWN;
            int last = width / BLOCK - 1 - sides[0];
            if (last < sides[0]) {
                return;
            }
            for (int place : places(length)) {
                int column = Math.clamp(place, sides[0], last);
                tree(levels[column] < size.blocks(POOL) ? size.poolTo() : column, length, sides, trunk, crown);
            }
        }

        private void tree(int column, int length, int[] sides, List<Layer> trunk, List<Layer> crown) {
            int foot = levels[column];
            for (int i = 0; i < length; i++) {
                tile(trunk, column, foot + i);
            }
            for (int row = 0; row < sides.length; row++) {
                for (int side = -sides[row]; side <= sides[row]; side++) {
                    tile(crown, column + side, foot + length + row);
                }
            }
        }

        private void pillars(List<Layer> block, List<Layer> top) {
            if (plan != null) {
                for (int row = 0; row < plan.logs(); row++) {
                    for (int side = -1; side <= 1; side++) {
                        tile(block, plan.tree() + side, levels[plan.tree()] + row);
                    }
                }
                if (plan.logs() > 0) {
                    tile(top, plan.tree(), levels[plan.tree()] + plan.logs());
                }
                return;
            }
            int length = trunkLength();
            for (int column : places(length)) {
                for (int side = 0; side <= 1 && column + side < size.columns(); side++) {
                    for (int row = levels[column + side]; row < levels[column] + length + 2; row++) {
                        tile(block, column + side, row);
                    }
                }
            }
        }

        private int trunkLength() {
            return Math.min(MAX_TRUNK, height / TRUNK_HEIGHT);
        }

        /** Fewer in a narrow landscape and none in a low one. */
        private int[] places(int length) {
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
