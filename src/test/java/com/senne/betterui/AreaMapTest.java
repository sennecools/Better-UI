package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.NativeImage;
import com.senne.betterui.AreaMap.Mark;
import com.senne.betterui.AreaMap.Tag;
import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AreaMapTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final String ISLANDS = "othermod:islands";
    private static final Rect AREA = new Rect(350, 65, 190, 190);
    private static final Vec3 HERE = new Vec3(0, 64, 0);
    private static final int GROUND = 63;
    private static final int FRAMES = AreaMap.SIDE * AreaMap.SIDE / AreaMap.SAMPLES_PER_FRAME;
    private static final int GRASS = MapColor.GRASS.calculateRGBColor(MapColor.Brightness.NORMAL);

    private final AreaMap map = new AreaMap();
    private final FakeLand land = new FakeLand();
    private TextureManager textures;
    private Blits blits;
    private long now = 100_000;

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void openWindow() throws Exception {
        textures = new TextureManager(null);
        setTextures(textures);
        blits = new Blits();
    }

    @AfterEach
    void closeWindow() throws Exception {
        map.close();
        setTextures(null);
    }

    @Test
    void isNotThereWithoutAPlayer() {
        assertFalse(AreaMap.available(List.of(block(OVERWORLD, 1, 1))));
        assertFalse(AreaMap.available(List.of()));
    }

    @Test
    void marksKeepTheNumbersOfAMixedPage() {
        List<Mark> marks = AreaMap.marks(List.of(block(NETHER, 1, 1), block(OVERWORLD, 10, -20), block("", 1, 1),
                block(OVERWORLD, 289, 0), block(OVERWORLD, -5, 288), block(OVERWORLD, 0, -400)), OVERWORLD, new Vec3(0.5, 64, 0.5));

        assertEquals(List.of(new Mark(2, 10, -20), new Mark(5, -5, 288)), marks);
        assertTrue(AreaMap.marks(List.of(block(OVERWORLD, 0, 0)), "othermod:overworld", HERE).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"0, 48", "43, 48", "44, 96", "86, 96", "87, 192", "172, 192", "173, 288", "256, 288", "288, 288"})
    void takesTheSmallestMapThatHoldsTheMarks(int distance, int radius) {
        assertEquals(radius, AreaMap.radius(List.of(new Mark(1, 0, 3), new Mark(2, -distance, 0))));
        assertEquals(radius, AreaMap.radius(List.of(new Mark(1, 1, distance))));
        assertEquals(48, AreaMap.radius(List.of()));
    }

    @Test
    void isReadyInNineFrames() {
        assertEquals(List.of(96, 1024, 8192), List.of(AreaMap.SIDE, AreaMap.SAMPLES_PER_FRAME, AreaMap.READS_PER_FRAME));
        frames(HERE, 48, 8);
        assertNull(drawn(HERE, 48));
        frames(HERE, 48, 1);

        assertEquals(AREA, drawn(HERE, 48).area());
        assertEquals(96 * 96, land.asked);
        assertEquals(96 * 96, land.heights);
        assertEquals(96 * 96, land.reads);
        NativeImage image = texture(drawn(HERE, 48).texture()).getPixels();
        assertEquals(List.of(96, 96), List.of(image.getWidth(), image.getHeight()));
    }

    @Test
    void readsAPartPerFrameAndShowsOnlyACompletePicture() {
        for (int frame = 1; frame <= FRAMES; frame++) {
            assertNull(drawn(HERE, 48));
            land.asked = 0;
            map.explore(land, HERE, 48, textures, now);
            assertEquals(AreaMap.SAMPLES_PER_FRAME, land.asked);
        }

        assertEquals(AREA, drawn(HERE, 48).area());
        land.asked = 0;
        frames(HERE, 48, 100);
        now += 10 * AreaMap.RETRY_MILLIS;
        frames(HERE, 48, 100);
        assertEquals(0, land.asked, "Nothing is read while the player stands still");
    }

    @Test
    void highGlassTakesMoreFramesAndNotLongerOnes() {
        land.surface = (x, z) -> 300;
        int frames = 0;
        while (drawn(HERE, 48) == null) {
            land.reads = 0;
            map.explore(land, HERE, 48, textures, now);
            frames++;
            assertTrue(land.reads < AreaMap.READS_PER_FRAME + 384, land.reads + " reads");
            assertTrue(frames < 1000);
        }

        assertTrue(frames > FRAMES);
        assertEquals(GRASS, color(HERE, 48, 5.5, 5.5), "The ground shows through glass");
    }

    @Test
    void startsAgainOnlyAfterSixteenBlocks() {
        complete(HERE, 48);
        land.asked = 0;
        frames(HERE.add(15, 200, -15), 48, 3);
        assertEquals(0, land.asked);

        frames(HERE.add(0, 0, -16), 48, 1);
        assertEquals(AreaMap.SAMPLES_PER_FRAME, land.asked);
    }

    @ParameterizedTest
    @ValueSource(ints = {48, 96, 192, 288})
    void landAndMarksStayTogetherWhileThePlayerMoves(int radius) {
        int step = 2 * radius / AreaMap.SIDE;
        for (Vec3 start : List.of(HERE, new Vec3(-1003.3, 70, 29_999_000.7))) {
            int x = Math.floorDiv((int) start.x + radius / 2, step) * step;
            int z = Math.floorDiv((int) start.z - radius / 3, step) * step;
            land.color = (atX, y, atZ) -> Math.floorDiv(atX, step) * step == x && Math.floorDiv(atZ, step) * step == z
                    ? MapColor.FIRE : MapColor.GRASS;
            map.close();
            complete(start, radius);

            land.asked = 0;
            for (double moved = -14.9; moved < 15; moved += 1.37) {
                Vec3 at = start.add(moved, 0, -moved / 2);
                map.explore(land, at, radius, textures, now);
                assertGap(moved, radius, step, drawn(at, radius).area());
                for (double[] inside : new double[][] {{0.1, 0.1}, {0.9, 0.9}}) {
                    assertEquals(MapColor.FIRE.calculateRGBColor(MapColor.Brightness.NORMAL),
                            color(at, radius, x + inside[0] * step, z + inside[1] * step));
                }
                for (double[] outside : new double[][] {{-0.1, 0.5}, {1.1, 0.5}, {0.5, -0.1}, {0.5, 1.1}}) {
                    assertEquals(GRASS, color(at, radius, x + outside[0] * step, z + outside[1] * step));
                }
            }
            assertEquals(0, land.asked);
        }
    }

    @Test
    void whatThePictureDoesNotReachStaysDark() {
        complete(HERE, 48);

        assertEquals(new Rect(350, 65, 170, 190), drawn(HERE.add(10, 0, 0), 48).area());
        assertEquals(new Rect(370, 65, 170, 190), drawn(HERE.add(-10, 0, 0), 48).area());
        assertEquals(new Rect(350, 85, 190, 170), drawn(HERE.add(0, 0, -10), 48).area());
    }

    @ParameterizedTest
    @ValueSource(ints = {48, 96, 192, 288})
    void aPlayerWhoStandsStillMissesAtMostOnePixel(int radius) {
        for (double x = -7; x < 7; x += 0.31) {
            Vec3 at = new Vec3(x, 64, -3 * x);
            map.close();
            frames(at, radius, FRAMES);
            Rect area = drawn(at, radius).area();
            assertTrue(area.width() >= AREA.width() - 1 && area.height() >= AREA.height() - 1, at + " shows " + area);
        }
    }

    @Test
    void marksLieWhereTheirBlockIs() {
        Vec3 at = new Vec3(100.25, 64, -40.75);
        List<Mark> marks = AreaMap.marks(List.of(block(OVERWORLD, 130, -40), block(OVERWORLD, 80, -75)), OVERWORLD, at);

        List<Tag> tags = AreaMap.tags(ViewCanvas.FONT, AREA, marks, 48);

        assertMiddle(350 + 95 + 30.25 * 190 / 96, 65 + 95 + 1.25 * 190 / 96, tags.get(0).tile());
        assertMiddle(350 + 95 - 19.75 * 190 / 96, 65 + 95 - 33.75 * 190 / 96, tags.get(1).tile());
    }

    @Test
    void anotherRadiusFirstShowsTheOldPictureAtItsRightSize() {
        land.color = (x, y, z) -> x == 20 && z == 30 ? MapColor.FIRE : MapColor.GRASS;
        complete(HERE, 48);
        map.explore(land, HERE, 192, textures, now);

        Rect small = drawn(HERE, 192).area();
        assertTrue(small.width() >= 46 && small.width() <= 48, small + " is 96 of 384 blocks");
        assertEquals(MapColor.FIRE.calculateRGBColor(MapColor.Brightness.NORMAL), color(HERE, 192, 20.5, 30.5));

        frames(HERE, 192, FRAMES);
        assertEquals(AREA, drawn(HERE, 192).area());
    }

    @Test
    void aTeleportOrAnotherDimensionNeverShowsTheOldLand() {
        complete(HERE, 48);
        Vec3 far = HERE.add(10_000, 0, 0);
        map.explore(land, far, 48, textures, now);
        assertNull(drawn(far, 48));

        complete(far, 48);
        land.dimension = ISLANDS;
        map.explore(land, far, 48, textures, now);
        assertNull(drawn(far, 48));
        complete(far, 48);
        assertNotNull(drawn(far, 48));
    }

    @Test
    void aTeleportStopsTheSurveyOfTheOldPlace() {
        frames(HERE, 48, FRAMES - 1);
        Vec3 far = HERE.add(0, 0, 500);
        frames(far, 48, FRAMES - 1);
        assertNull(drawn(far, 48));
        frames(far, 48, 1);
        assertEquals(AREA, drawn(far, 48).area());
    }

    @Test
    void aFastPlayerStillGetsPictures() {
        Vec3 at = HERE;
        for (int frame = 0; frame < FRAMES; frame++) {
            at = at.add(3, 0, 0);
            map.explore(land, at, 48, textures, now);
        }

        Blit part = drawn(at, 48);
        assertTrue(part.area().width() > 0 && part.area().width() < AREA.width());
        assertEquals(AREA.x(), part.area().x(), "The land behind the player is known");
        assertEquals(GRASS, color(at, 48, at.x - 40, at.z));
    }

    @Test
    void looksAgainForMissingChunksEveryFiveSeconds() {
        land.missing = true;
        complete(HERE, 48);
        assertEquals(GRASS, color(HERE, 48, -0.5, 0.5));
        assertEquals(AreaMap.UNKNOWN, color(HERE, 48, 16.5, 0.5));

        land.missing = false;
        land.asked = 0;
        now += AreaMap.RETRY_MILLIS - 1;
        frames(HERE, 48, 5);
        assertEquals(0, land.asked);
        now++;
        frames(HERE, 48, FRAMES);
        assertEquals(GRASS, color(HERE, 48, 16.5, 0.5));

        land.asked = 0;
        now += 10 * AreaMap.RETRY_MILLIS;
        frames(HERE, 48, 5);
        assertEquals(0, land.asked, "Nothing is missing any more");
    }

    @Test
    void theVoidIsDarkAndNotMissing() {
        land.surface = (x, z) -> x < 0 ? GROUND : land.floor() - 1;
        complete(HERE, 48);
        assertEquals(AreaMap.UNKNOWN, color(HERE, 48, 5.5, 0.5));
        assertEquals(GRASS, color(HERE, 48, -5.5, 0.5));

        land.asked = 0;
        now += AreaMap.RETRY_MILLIS;
        frames(HERE, 48, 1);
        assertEquals(0, land.asked);
    }

    @Test
    void lightShowsTheSlopes() {
        land.surface = (x, z) -> z == 5 ? GROUND + 1 : GROUND;
        land.color = (x, y, z) -> MapColor.GRASS;
        complete(HERE, 48);

        assertEquals(GRASS, color(HERE, 48, 3.5, 4.5));
        assertEquals(MapColor.GRASS.calculateRGBColor(MapColor.Brightness.HIGH), color(HERE, 48, 3.5, 5.5));
        assertEquals(MapColor.GRASS.calculateRGBColor(MapColor.Brightness.LOW), color(HERE, 48, 3.5, 6.5));
        assertEquals(GRASS, color(HERE, 48, 3.5, 7.5));
    }

    @ParameterizedTest
    @CsvSource({"minecraft:the_nether, true, false", "othermod:roofed, true, true", "minecraft:the_end, false, false",
            "othermod:deep_dark, false, false"})
    void withoutAnOpenSkyNeitherTheRockNorTheHeightShows(String dimension, boolean ceiling, boolean skyLight) {
        List<Colors> rocks = List.of((x, y, z) -> MapColor.NETHER,
                (x, y, z) -> y <= 60 ? MapColor.FIRE : y < 120 && Math.floorMod(z, 7) < 3 ? MapColor.NONE : MapColor.NETHER,
                (x, y, z) -> y >= 120 ? MapColor.NETHER : Math.floorMod(x + y + z, 5) == 0 ? MapColor.GOLD
                        : Math.floorMod(x * z, 11) == 0 ? MapColor.DIAMOND : MapColor.NONE);
        List<LimitsView.Block> page = List.of(block(dimension, 30, -20), block(OVERWORLD, 5, 5), block(dimension, -60, 40));
        ItemStack hopper = new ItemStack(Items.HOPPER);
        land.dimension = dimension;
        land.ceiling = ceiling;
        land.skyLight = skyLight;
        land.surface = (x, z) -> 127;
        ViewCanvas first = render(page, HERE, hopper);

        for (Colors rock : rocks) {
            land.color = rock;
            for (double y : new double[] {5, 33, 64.5, 90, 119, 130}) {
                for (int frame = 0; frame <= FRAMES; frame++) {
                    ViewCanvas shown = render(page, new Vec3(HERE.x, y, HERE.z), hopper);
                    assertEquals(first.fills, shown.fills);
                    assertEquals(first.quads(), shown.quads());
                    assertEquals(first.texts, shown.texts);
                    assertEquals(first.stacks, shown.stacks);
                }
            }
        }
        assertEquals(List.of(0, 0, 0), List.of(land.asked, land.heights, land.reads), "Chunks, heights and colors");

        first.assertInside(AREA);
        assertEquals(List.of("1", "3", "A"), first.texts.stream().map(ViewCanvas.Text::value).sorted().toList());
        assertMiddle(445 + 30.5 * 190 / 192, 160 - 19.5 * 190 / 192, first.stacks.get(0).area());
        assertMiddle(445 - 59.5 * 190 / 192, 160 + 40.5 * 190 / 192, first.stacks.get(1).area());

        land.ceiling = false;
        land.skyLight = true;
        land.surface = (x, z) -> 100;
        Set<Integer> pictures = new HashSet<>();
        for (Colors rock : rocks) {
            land.color = rock;
            map.close();
            complete(HERE, 48);
            pictures.add(Arrays.hashCode(current(HERE, 48).getPixels().getPixelsRGBA()));
        }
        assertEquals(rocks.size(), pictures.size(), "In the open these rocks do look different");
        assertTrue(land.asked > 0 && land.heights > 0 && land.reads > 0);
    }

    @Test
    void aTunnelBelowTheSurfaceStaysHidden() {
        complete(HERE, 48);
        int[] solid = current(HERE, 48).getPixels().getPixelsRGBA();

        land.color = (x, y, z) -> y > GROUND ? MapColor.NONE : y == GROUND ? MapColor.GRASS
                : y >= 38 && y <= 44 && Math.abs(z) < 4 ? MapColor.NONE : Math.floorMod(x + y, 3) == 0 ? MapColor.DIAMOND : MapColor.STONE;
        for (double y : new double[] {-60, 38, 41, 62, 64, 200}) {
            Vec3 at = new Vec3(HERE.x, y, HERE.z);
            map.close();
            land.lowest = Integer.MAX_VALUE;
            complete(at, 48);
            assertArrayEquals(solid, current(at, 48).getPixels().getPixelsRGBA(), "With the player at " + y);
            assertEquals(GROUND, land.lowest, "Nothing below the surface is read");
        }
    }

    @Test
    void looksThroughGlassButNotThroughRockWithoutAColor() {
        assertEquals(MapColor.STONE, AreaMap.fromAbove(Blocks.DIRT.defaultBlockState(), MapColor.NONE));
        assertEquals(MapColor.DIRT, AreaMap.fromAbove(Blocks.DIRT.defaultBlockState(), MapColor.DIRT));
        for (Block open : List.of(Blocks.AIR, Blocks.CAVE_AIR, Blocks.GLASS, Blocks.TORCH, Blocks.RAIL)) {
            assertEquals(MapColor.NONE, AreaMap.fromAbove(open.defaultBlockState(), MapColor.NONE));
        }
    }

    @Test
    void theGridWithoutAnOpenSkyStaysWithTheWorld() {
        land.ceiling = true;

        assertEquals(List.of(350, 381, 413, 445, 476, 508), columns(render(List.of(), HERE, ItemStack.EMPTY)));
        assertEquals(List.of(373, 405, 437, 468, 500, 532), columns(render(List.of(), HERE.add(4, 0, 0), ItemStack.EMPTY)));
    }

    @Test
    void aCeilingDropsTheSurfaceOfTheOtherDimension() {
        complete(HERE, 48);
        ResourceLocation location = drawn(HERE, 48).texture();
        DynamicTexture surface = texture(location);
        enter(NETHER, true);
        render(List.of(), HERE, ItemStack.EMPTY);

        assertNull(drawn(HERE, 48));
        assertNull(texture(location));
        assertNull(surface.getPixels(), "The pixels are released too");
        assertEquals(List.of(0, 0, 0), List.of(land.asked, land.heights, land.reads));

        enter(OVERWORLD, false);
        frames(HERE, 48, FRAMES - 1);
        assertNull(drawn(HERE, 48), "The old surface does not come back");
        frames(HERE, 48, 1);
        assertEquals(AREA, drawn(HERE, 48).area());
    }

    @Test
    void aCeilingStopsAHalfSurvey() {
        frames(HERE, 48, FRAMES - 1);
        enter(NETHER, true);
        frames(HERE, 48, FRAMES);
        assertEquals(0, land.asked);

        enter(OVERWORLD, false);
        frames(HERE, 48, FRAMES - 1);
        assertNull(drawn(HERE, 48));
        frames(HERE, 48, 1);
        assertEquals(96 * 96, land.asked);
        assertEquals(AREA, drawn(HERE, 48).area());
    }

    @Test
    void hasOneTextureAndReleasesIt() {
        complete(HERE, 48);
        ResourceLocation location = drawn(HERE, 48).texture();
        DynamicTexture first = texture(location);
        Vec3 next = HERE.add(16, 0, 0);
        frames(next, 48, FRAMES);

        assertEquals(location, drawn(next, 48).texture());
        assertNotSame(first, texture(location));
        assertNull(first.getPixels(), "The old pixels are released");

        DynamicTexture second = texture(location);
        frames(next.add(40, 0, 0), 48, 2);
        map.close();
        assertNull(texture(location));
        assertNull(second.getPixels());
        assertNull(drawn(next, 48));
        assertDoesNotThrow(map::close);

        complete(next, 48);
        assertNotNull(texture(drawn(next, 48).texture()), "It can be opened again");
    }

    @Test
    void closesWithoutAWindow() throws Exception {
        setTextures(null);
        frames(HERE, 48, 3);

        assertDoesNotThrow(map::close);
    }

    @Test
    void blocksNextToEachOtherShareATile() {
        List<Tag> tags = AreaMap.tags(ViewCanvas.FONT, AREA, List.of(new Mark(1, 30, 30), new Mark(2, -30, 0),
                new Mark(3, 31, 30), new Mark(4, 31, 31), new Mark(5, 32, 30), new Mark(7, -30, 1)), 48);

        assertEquals(List.of("1,3-5", "2,7"), tags.stream().map(Tag::label).sorted().toList());
        Tag first = tags.stream().filter(tag -> tag.numbers().contains(1)).findFirst().orElseThrow();
        assertMiddle(350 + 95 + 30 * 190 / 96.0, 65 + 95 + 30 * 190 / 96.0, first.tile());
    }

    @Test
    void tagsNeverCoverEachOtherOrLeaveTheMap() {
        Random random = new Random(3);
        for (int round = 0; round < 2000; round++) {
            int count = 1 + random.nextInt(9);
            List<Mark> marks = IntStream.rangeClosed(1, count)
                    .mapToObj(number -> new Mark(number, random.nextInt(577) - 288, random.nextInt(577) - 288)).toList();
            List<Tag> tags = AreaMap.tags(ViewCanvas.FONT, AREA, marks, 288);

            assertEquals(IntStream.rangeClosed(1, count).boxed().toList(),
                    tags.stream().flatMap(tag -> tag.numbers().stream()).sorted().toList());
            for (int i = 0; i < tags.size(); i++) {
                for (Rect part : List.of(tags.get(i).tile(), tags.get(i).badge())) {
                    assertEquals(part, part.intersect(AREA));
                    for (Tag other : tags.subList(i + 1, tags.size())) {
                        assertTrue(apart(part, other.tile()) && apart(part, other.badge()), tags.toString());
                    }
                }
            }
        }
    }

    @Test
    void drawsTheHeadTheRingsAndTheNumberedBlocks() {
        ViewCanvas canvas = new ViewCanvas();
        ItemStack hopper = new ItemStack(Items.HOPPER);
        List<Mark> marks = List.of(new Mark(1, -40, -20), new Mark(3, 43, -43), new Mark(4, 20, 30), new Mark(5, 28, 30));

        AreaMap.overlay(canvas, ViewCanvas.FONT, AREA, "Alex", marks, 48, hopper);

        canvas.assertInside(AREA);
        assertEquals(List.of("1", "3", "4,5", "A"), canvas.texts.stream().map(ViewCanvas.Text::value).sorted().toList());
        assertEquals(3, canvas.stacks.size());
        assertTrue(canvas.stacks.stream().allMatch(stack -> stack.stack() == hopper));
        assertEquals(UiPalette.BACKDROP, canvas.color("4,5"));
        assertTrue(canvas.text("4,5").z() > canvas.stacks.getFirst().z(), "The number is over the item");
        assertMiddle(445, 160, canvas.text("A").area());
        assertTrue(canvas.fills.stream().anyMatch(fill -> fill.area().equals(new Rect(499, 218, 3, 3)) && fill.color() == UiPalette.CYAN),
                "Block 5 shows as a point next to the tile of 4");
        assertFalse(canvas.quads().isEmpty());
    }

    private void frames(Vec3 at, int radius, int count) {
        for (int i = 0; i < count; i++) {
            map.explore(land, at, radius, textures, now);
        }
    }

    private void enter(String dimension, boolean ceiling) {
        land.dimension = dimension;
        land.ceiling = ceiling;
        land.asked = 0;
        land.heights = 0;
        land.reads = 0;
    }

    /** One frame of the whole map, in the order of the screen; this canvas refuses a texture. */
    private ViewCanvas render(List<LimitsView.Block> page, Vec3 at, ItemStack icon) {
        ViewCanvas canvas = new ViewCanvas();
        List<Mark> marks = AreaMap.marks(page, land.dimension(), at);
        int radius = AreaMap.radius(marks);
        map.explore(land, at, radius, textures, now);
        map.background(canvas, AREA, land, at, radius);
        AreaMap.overlay(canvas, ViewCanvas.FONT, AREA, "Alex", marks, radius, icon);
        return canvas;
    }

    private static List<Integer> columns(ViewCanvas canvas) {
        return canvas.fills.stream().filter(fill -> fill.area().width() == 1 && fill.area().height() == AREA.height()
                && fill.color() == UiPalette.BORDER).map(fill -> fill.area().x()).toList();
    }

    private void complete(Vec3 at, int radius) {
        DynamicTexture before = current(at, radius);
        for (int i = 0; i < 100; i++) {
            map.explore(land, at, radius, textures, now);
            DynamicTexture after = current(at, radius);
            if (after != null && after != before) {
                return;
            }
        }
        throw new AssertionError("No picture after 100 frames");
    }

    @Nullable
    private DynamicTexture current(Vec3 at, int radius) {
        Blit blit = drawn(at, radius);
        return blit == null ? null : texture(blit.texture());
    }

    @Nullable
    private DynamicTexture texture(ResourceLocation location) {
        return (DynamicTexture) textures.getTexture(location, null);
    }

    @Nullable
    private Blit drawn(Vec3 at, int radius) {
        blits.drawn.clear();
        map.land(blits, AREA, at, radius);
        assertTrue(blits.drawn.size() <= 1);
        return blits.drawn.isEmpty() ? null : blits.drawn.getFirst();
    }

    /** The color on the screen where this place in the world belongs. */
    private int color(Vec3 at, int radius, double x, double z) {
        Blit blit = drawn(at, radius);
        double screenX = AREA.x() + AREA.width() / 2.0 + (x - at.x) * AREA.width() / (2 * radius);
        double screenY = AREA.y() + AREA.height() / 2.0 + (z - at.z) * AREA.height() / (2 * radius);
        assertTrue(blit.area().contains(screenX, screenY), "Not on the map: " + x + ", " + z);
        double u = (blit.u() + (screenX - blit.area().x()) * blit.uWidth() / blit.area().width()) / blit.textureWidth();
        double v = (blit.v() + (screenY - blit.area().y()) * blit.vHeight() / blit.area().height()) / blit.textureHeight();
        return texture(blit.texture()).getPixels().getPixelRGBA((int) (u * AreaMap.SIDE), (int) (v * AreaMap.SIDE));
    }

    /** Only the side the player moves to is dark, as far as the move and half a sample. */
    private static void assertGap(double moved, int radius, int step, Rect shown) {
        double most = (Math.abs(moved) + step / 2.0) * AREA.width() / (2 * radius) + 1;
        double least = (Math.abs(moved) - step / 2.0) * AREA.width() / (2 * radius);
        int gap = AREA.width() - shown.width();
        assertTrue(gap >= least && gap <= most, shown + " after a move of " + moved);
        assertTrue(moved < 0 ? shown.right() == AREA.right() || gap <= 1 : shown.x() == AREA.x() || gap <= 1, shown + " after " + moved);
    }

    private static void assertMiddle(double x, double y, Rect area) {
        assertEquals(x, area.x() + area.width() / 2.0, 1.01);
        assertEquals(y, area.y() + area.height() / 2.0, 1.01);
    }

    private static boolean apart(Rect a, Rect b) {
        Rect both = a.intersect(b);
        return both.width() == 0 || both.height() == 0;
    }

    private static LimitsView.Block block(String dimension, int x, int z) {
        return new LimitsView.Block(dimension, x, 64, z, OptionalDouble.empty(), "");
    }

    private static void setTextures(@Nullable TextureManager textures) throws Exception {
        Field field = Minecraft.class.getDeclaredField("textureManager");
        field.setAccessible(true);
        field.set(Minecraft.getInstance(), textures);
    }

    private interface Heights {
        int at(int x, int z);
    }

    private interface Colors {
        MapColor at(int x, int y, int z);
    }

    /** Flat grass; when chunks are missing it is only there west of 0. */
    private static final class FakeLand implements AreaMap.Land {
        private String dimension = OVERWORLD;
        private boolean ceiling;
        private boolean skyLight = true;
        private boolean missing;
        private Heights surface = (x, z) -> GROUND;
        private Colors color = (x, y, z) -> y <= GROUND ? MapColor.GRASS : MapColor.NONE;
        private int asked;
        private int heights;
        private int reads;
        private int lowest = Integer.MAX_VALUE;

        @Override
        public String dimension() {
            return dimension;
        }

        @Override
        public boolean hasCeiling() {
            return ceiling;
        }

        @Override
        public boolean hasSkyLight() {
            return skyLight;
        }

        @Override
        public int floor() {
            return -64;
        }

        @Override
        @Nullable
        public AreaMap.Column column(int x, int z) {
            asked++;
            return missing && x >= 0 ? null : new AreaMap.Column() {
                @Override
                public int surface() {
                    heights++;
                    return surface.at(x, z);
                }

                @Override
                public MapColor color(int y) {
                    reads++;
                    lowest = Math.min(lowest, y);
                    return color.at(x, y, z);
                }
            };
        }
    }

    private record Blit(ResourceLocation texture, Rect area, float u, float v, int uWidth, int vHeight, int textureWidth, int textureHeight) {
    }

    private static final class Blits extends GuiGraphics {
        private final List<Blit> drawn = new ArrayList<>();

        private Blits() {
            super(Minecraft.getInstance(), null);
        }

        @Override
        public void blit(ResourceLocation texture, int x, int y, int width, int height, float u, float v, int uWidth, int vHeight,
                int textureWidth, int textureHeight) {
            assertNotNull(Minecraft.getInstance().getTextureManager().getTexture(texture, null), "Drawn after its release");
            assertTrue(u >= 0 && v >= 0 && u + uWidth <= textureWidth && v + vHeight <= textureHeight, "Outside the picture, where it repeats");
            drawn.add(new Blit(texture, new Rect(x, y, width, height), u, v, uWidth, vHeight, textureWidth, textureHeight));
        }
    }
}
