package com.senne.betterui;

import com.mojang.blaze3d.platform.NativeImage;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** The land around the player with the placed blocks of one page, north up. Reads only chunks that the client already has. */
final class AreaMap {
    /** In samples, over the whole width of the map. */
    static final int SIDE = 96;
    static final int SAMPLES_PER_FRAME = 1024;
    static final int READS_PER_FRAME = 8192;
    static final int MOVED = 16;
    static final long RETRY_MILLIS = 5000;
    static final int UNKNOWN = FastColor.ABGR32.fromArgb32(UiPalette.BACKDROP);
    static final int TILE = 18;

    // In blocks from the middle to an edge; each is a whole number of blocks per sample.
    private static final int[] RADII = {48, 96, 192, 288};
    // Leaves room for the tile of a block at the edge.
    private static final double HELD = 0.9;
    private static final int HEAD = 16;
    private static final int POINT = 3;
    private static final int BADGE_HEIGHT = 10;
    private static final int BADGE_LEFT = 13;
    private static final int BADGE_RISE = 5;
    private static final int OVER_ITEM_Z = 200;
    private static final int RINGS = 3;
    private static final int CELLS = 3;
    private static final int RING_EDGE = 5;
    private static final int INNER_RING = 0x59C8D7EB;
    private static final int OUTER_RING = 0x80FFFFFF;
    private static final int VEIL = MenuPainter.alpha(UiPalette.BACKDROP, 70);

    @Nullable
    private Survey survey;
    @Nullable
    private Picture picture;
    @Nullable
    private ResourceLocation texture;

    /** One dimension, as far as the client has it. */
    interface Land {
        String dimension();

        boolean hasCeiling();

        boolean hasSkyLight();

        /** Only then the land may show; elsewhere it would give away hidden ore and tunnels. */
        default boolean hasOpenSky() {
            return hasSkyLight() && !hasCeiling();
        }

        int floor();

        /** Null where the client has no chunk. */
        @Nullable
        Column column(int x, int z);
    }

    interface Column {
        /** The highest block that is not air, or below the floor. */
        int surface();

        /** None for what can be looked through from above. */
        MapColor color(int y);
    }

    /** A row of the page in this dimension, with its distance to the player in blocks. */
    record Mark(int number, double east, double south) {
        private double distance() {
            return Math.max(Math.abs(east), Math.abs(south));
        }
    }

    /** One tile for the rows that would cover each other, at the place of the first. */
    record Tag(List<Integer> numbers, Rect tile, Rect badge) {
        private static Tag of(Font font, Rect area, List<Integer> numbers, Rect tile) {
            int width = font.width(label(numbers)) + 3;
            int x = Math.min(tile.x() + BADGE_LEFT, area.right() - width);
            return new Tag(numbers, tile, new Rect(Math.max(area.x(), x), Math.max(area.y(), tile.y() - BADGE_RISE), width, BADGE_HEIGHT));
        }

        private boolean touches(Tag other) {
            return Stream.of(tile, badge).anyMatch(mine -> overlap(mine, other.tile) || overlap(mine, other.badge));
        }

        private static boolean overlap(Rect a, Rect b) {
            Rect both = a.intersect(b);
            return both.width() > 0 && both.height() > 0;
        }

        String label() {
            return label(numbers);
        }

        /** Such as 1-3,5. */
        private static String label(List<Integer> numbers) {
            StringBuilder label = new StringBuilder();
            for (int i = 0; i < numbers.size(); i++) {
                int first = i;
                while (i + 1 < numbers.size() && numbers.get(i + 1) == numbers.get(i) + 1) {
                    i++;
                }
                label.append(label.isEmpty() ? "" : ",").append(numbers.get(first));
                if (i > first) {
                    label.append(i > first + 1 ? "-" : ",").append(numbers.get(i));
                }
            }
            return label.toString();
        }
    }

    /** The square of land that one picture shows. */
    private record View(String dimension, Vec3 centre, int step) {
        private int west() {
            return edge(centre.x);
        }

        private int north() {
            return edge(centre.z);
        }

        // On the nearest whole step, so the same blocks are sampled again after a move.
        private int edge(double middle) {
            return ((int) Math.round(middle / step) - SIDE / 2) * step;
        }

        private boolean serves(View wanted, int reach) {
            Vec3 moved = wanted.centre.subtract(centre);
            return dimension.equals(wanted.dimension) && step == wanted.step
                    && Math.max(Math.abs(moved.x), Math.abs(moved.z)) < reach;
        }
    }

    private record Picture(View view, boolean missesChunks, long made) {
    }

    /** Where one axis of the picture lies in the area, and which part of it that shows. */
    record Span(int from, int length, float offset, int shown, int whole) {
        /** Counts the picture in blocks times the room, so every edge on the screen has an exact place in it. */
        static Span of(double player, int radius, int edge, int step, int room) {
            double start = (player - radius - edge) * room;
            int perPixel = 2 * radius;
            int whole = SIDE * step * room;
            int from = Math.clamp((long) Math.ceil(-start / perPixel), 0, room);
            int to = Math.clamp((long) Math.floor((whole - start) / perPixel), from, room);
            return new Span(from, to - from, (float) (start + (double) from * perPixel), (to - from) * perPixel, whole);
        }
    }

    /** False without a player or world, or when no block of the page is on the map. */
    static boolean available(List<LimitsView.Block> page) {
        Minecraft client = Minecraft.getInstance();
        return client.player != null && client.level != null
                && !marks(page, client.level.dimension().location().toString(), client.player.position()).isEmpty();
    }

    /** The numbers on the map are the places in the page, from 1. */
    void draw(BetterUiScreen s, Rect area, List<LimitsView.Block> page, ItemStack icon) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        ClientLevel level = client.level;
        if (player == null || level == null) {
            return;
        }
        Vec3 at = player.getPosition(client.getTimer().getGameTimeDeltaPartialTick(true));
        Land land = new Loaded(level);
        List<Mark> marks = marks(page, land.dimension(), at);
        int radius = radius(marks);
        explore(land, at, radius, client.getTextureManager(), Util.getMillis());
        background(s.graphics(), area, land, at, radius);
        overlay(s.graphics(), s.font(), area, player.getGameProfile().getName(), marks, radius, icon);
    }

    /** Releases the texture; the next draw starts again. */
    void close() {
        survey = null;
        picture = null;
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(texture);
            texture = null;
        }
    }

    static List<Mark> marks(List<LimitsView.Block> page, String dimension, Vec3 at) {
        List<Mark> marks = new ArrayList<>();
        for (int i = 0; i < page.size(); i++) {
            LimitsView.Block block = page.get(i);
            Mark mark = new Mark(i + 1, block.x() + 0.5 - at.x, block.z() + 0.5 - at.z);
            if (block.dimension().equals(dimension) && mark.distance() <= RADII[RADII.length - 1]) {
                marks.add(mark);
            }
        }
        return marks;
    }

    /** The smallest map that holds all of these. */
    static int radius(List<Mark> marks) {
        double farthest = marks.stream().mapToDouble(Mark::distance).max().orElse(0);
        return Arrays.stream(RADII).filter(radius -> farthest <= radius * HELD).findFirst().orElse(RADII[RADII.length - 1]);
    }

    /** Works on the next picture, a part of it per frame; until it is complete the old one stays. */
    void explore(Land land, Vec3 at, int radius, TextureManager textures, long now) {
        if (!land.hasOpenSky()) {
            close();
            return;
        }
        View wanted = new View(land.dimension(), at, 2 * radius / SIDE);
        if (picture != null && !picture.view().dimension().equals(wanted.dimension())) {
            picture = null;
        }
        // A fast player may leave the middle of a survey, or it would never be complete.
        if (survey != null && !survey.view.serves(wanted, SIDE / 2 * wanted.step())) {
            survey = null;
        }
        if (survey == null && (picture == null || !picture.view().serves(wanted, MOVED)
                || picture.missesChunks() && now - picture.made() >= RETRY_MILLIS)) {
            survey = new Survey(wanted);
        }
        if (survey != null && survey.advance(land)) {
            show(textures, survey.image());
            picture = new Picture(survey.view, survey.missesChunks, now);
            survey = null;
        }
    }

    private void show(TextureManager textures, NativeImage image) {
        DynamicTexture next = new DynamicTexture(image);
        if (texture == null) {
            texture = textures.register("betterui_area", next);
        } else {
            // Closes the one it replaces.
            textures.register(texture, next);
        }
    }

    /** Without an open sky a plain grid takes the place of the land. */
    void background(GuiGraphics g, Rect area, Land land, Vec3 at, int radius) {
        g.fill(area.x(), area.y(), area.right(), area.bottom(), UiPalette.BACKDROP);
        if (land.hasOpenSky()) {
            land(g, area, at, radius);
        } else {
            grid(g, area, at, radius);
        }
    }

    // Managed, because on its own every line is a draw call.
    @SuppressWarnings("deprecation")
    private static void grid(GuiGraphics g, Rect area, Vec3 at, int radius) {
        g.drawManaged(() -> {
            lines(at.x, radius, area.width()).map(x -> area.x() + x)
                    .forEach(x -> g.fill(x, area.y(), x + 1, area.bottom(), UiPalette.BORDER));
            lines(at.z, radius, area.height()).map(y -> area.y() + y)
                    .forEach(y -> g.fill(area.x(), y, area.right(), y + 1, UiPalette.BORDER));
        });
    }

    /** They stay at their place in the world, so they pass by when the player moves. */
    private static IntStream lines(double player, int radius, int room) {
        int cell = radius / CELLS;
        return IntStream.rangeClosed(Mth.ceil((player - radius) / cell), Mth.floor((player + radius) / cell))
                .map(line -> Mth.floor((line * cell - player + radius) * room / (2 * radius)))
                .filter(pixel -> pixel >= 0 && pixel < room);
    }

    /** The part of the picture around the player now; what it does not reach stays dark. */
    void land(GuiGraphics g, Rect area, Vec3 at, int radius) {
        if (picture == null || texture == null) {
            return;
        }
        View view = picture.view();
        Span x = Span.of(at.x, radius, view.west(), view.step(), area.width());
        Span y = Span.of(at.z, radius, view.north(), view.step(), area.height());
        if (x.length() > 0 && y.length() > 0) {
            g.blit(texture, area.x() + x.from(), area.y() + y.from(), x.length(), y.length(),
                    x.offset(), y.offset(), x.shown(), y.shown(), x.whole(), y.whole());
        }
    }

    static void overlay(GuiGraphics g, Font font, Rect area, String player, List<Mark> marks, int radius, ItemStack icon) {
        g.fill(area.x(), area.y(), area.right(), area.bottom(), VEIL);
        int cx = area.x() + area.width() / 2;
        int cy = area.y() + area.height() / 2;
        int widest = Math.min(area.width(), area.height()) / 2 - RING_EDGE;
        for (int ring = 1; ring <= RINGS; ring++) {
            ShopArt.arc(g, cx, cy, widest * ring / RINGS, 1, 0, 360, ring == RINGS ? OUTER_RING : INNER_RING);
        }
        ShopArt.head(g, font, player, cx - HEAD / 2, cy - HEAD / 2, HEAD);

        List<Tag> tags = tags(font, area, marks, radius);
        for (Mark mark : marks) {
            Rect point = around(area, mark, radius, POINT);
            if (tags.stream().noneMatch(tag -> tag.tile().contains(point.x() + POINT / 2, point.y() + POINT / 2))) {
                g.fill(point.x(), point.y(), point.right(), point.bottom(), UiPalette.CYAN);
            }
        }
        for (Tag tag : tags) {
            ShopArt.panel(g, tag.tile(), UiPalette.BACKDROP, UiPalette.CYAN);
            ShopArt.item(g, font, icon, tag.tile().x() + 1, tag.tile().y() + 1, 1, 0, 0);
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            ShopArt.panel(g, tag.badge(), UiPalette.CYAN, 0);
            ShopArt.text(g, font, tag.label(), tag.badge().x() + 2, tag.badge().y() + 1, 1, UiPalette.BACKDROP);
            g.pose().popPose();
        }
    }

    static List<Tag> tags(Font font, Rect area, List<Mark> marks, int radius) {
        List<Tag> tags = new ArrayList<>();
        for (Mark mark : marks) {
            Tag tag = Tag.of(font, area, List.of(mark.number()), around(area, mark, radius, TILE));
            for (int i = 0; i < tags.size(); i++) {
                if (tags.get(i).touches(tag)) {
                    Tag other = tags.remove(i);
                    List<Integer> numbers = Stream.of(other, tag).flatMap(part -> part.numbers().stream()).sorted().toList();
                    tag = Tag.of(font, area, numbers, numbers.getFirst().equals(tag.numbers().getFirst()) ? tag.tile() : other.tile());
                    // The joined one can reach a tag that was already passed.
                    i = -1;
                }
            }
            tags.add(tag);
        }
        return tags;
    }

    /** A square around the block, moved inside when it would stick out. */
    private static Rect around(Rect area, Mark mark, int radius, int size) {
        double x = area.x() + area.width() / 2.0 + mark.east() * area.width() / (2 * radius);
        double y = area.y() + area.height() / 2.0 + mark.south() * area.height() / (2 * radius);
        return new Rect(inside(x, size, area.x(), area.right()), inside(y, size, area.y(), area.bottom()), size, size);
    }

    private static int inside(double middle, int size, int from, int to) {
        return Math.max(from, Math.min(to - size, Mth.floor(middle - size / 2.0 + 0.5)));
    }

    /** One picture in the making, row by row from the north. */
    private static final class Survey {
        private final View view;
        private final int[] colors = new int[SIDE * SIDE];
        // Of the sample to the north, for the light on a slope.
        private final int[] heights = new int[SIDE];
        private int next;
        private int reads;
        private boolean missesChunks;

        private Survey(View view) {
            this.view = view;
            Arrays.fill(heights, Integer.MIN_VALUE);
        }

        /** Whether the picture is complete now. */
        private boolean advance(Land land) {
            reads = 0;
            for (int i = 0; i < SAMPLES_PER_FRAME && reads < READS_PER_FRAME && next < colors.length; i++) {
                colors[next] = sample(land, next % SIDE, next / SIDE);
                next++;
            }
            return next == colors.length;
        }

        private int sample(Land land, int column, int row) {
            int north = heights[column];
            heights[column] = Integer.MIN_VALUE;
            int half = view.step() / 2;
            Column found = land.column(view.west() + column * view.step() + half, view.north() + row * view.step() + half);
            if (found == null) {
                missesChunks = true;
                return UNKNOWN;
            }
            for (int y = found.surface(); y >= land.floor(); y--) {
                reads++;
                MapColor color = found.color(y);
                if (color != MapColor.NONE) {
                    heights[column] = y;
                    return color.calculateRGBColor(light(y, north));
                }
            }
            return UNKNOWN;
        }

        private static MapColor.Brightness light(int height, int north) {
            if (north == Integer.MIN_VALUE || height == north) {
                return MapColor.Brightness.NORMAL;
            }
            return height > north ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW;
        }

        /** The caller owns the image. */
        private NativeImage image() {
            NativeImage image = new NativeImage(SIDE, SIDE, false);
            for (int i = 0; i < colors.length; i++) {
                image.setPixelRGBA(i % SIDE, i / SIDE, colors[i]);
            }
            return image;
        }
    }

    private record Loaded(ClientLevel level) implements Land {
        @Override
        public String dimension() {
            return level.dimension().location().toString();
        }

        @Override
        public boolean hasCeiling() {
            return level.dimensionType().hasCeiling();
        }

        @Override
        public boolean hasSkyLight() {
            return level.dimensionType().hasSkyLight();
        }

        @Override
        public int floor() {
            return level.getMinBuildHeight();
        }

        @Override
        @Nullable
        public Column column(int x, int z) {
            LevelChunk chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
            return chunk == null ? null : new LoadedColumn(chunk, new BlockPos.MutableBlockPos(x, 0, z));
        }
    }

    private record LoadedColumn(LevelChunk chunk, BlockPos.MutableBlockPos at) implements Column {
        @Override
        public int surface() {
            return chunk.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
        }

        // The chunk stands in for the level, so a modded block cannot reach for a neighbour that is not there.
        @Override
        public MapColor color(int y) {
            BlockState state = chunk.getBlockState(at.setY(y));
            return fromAbove(state, state.getMapColor(chunk, at));
        }
    }

    /** A solid block without a map color, as in some mods, still hides what is below it. */
    static MapColor fromAbove(BlockState state, MapColor color) {
        return color == MapColor.NONE && state.canOcclude() ? MapColor.STONE : color;
    }
}
