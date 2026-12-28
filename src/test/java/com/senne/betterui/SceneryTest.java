package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.Scenery.Kind;
import com.senne.betterui.Scenery.Over;
import com.senne.betterui.Scenery.Plan;
import com.senne.betterui.Scenery.Size;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.FastColor;
import net.minecraft.util.Unit;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class SceneryTest {
    private static final Rect AREA = new Rect(10, 39, 408, 196);
    private static final int GRASS = 0xFF7CBD6B;
    private static final int LEAVES = 0xFF48B518;
    private static final int GREY = 0xFF808080;
    private static final int DIRT = 0xFF866043;
    private static final int LATER_FRAME = 0xFFFF0000;
    private static final int SUN = 0xFFFFFFFF;
    private static final int TREE = 0xFF123456;

    private final Sprites sprites = new Sprites();
    private TextureManager textures;
    private Blits blits;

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
        setTextures(textures);
        Scenery.clear();
        setTextures(null);
        sprites.close();
    }

    @ParameterizedTest
    @CsvSource({"minecraft:overworld, OVERWORLD", "minecraft:the_nether, NETHER", "minecraft:the_end, END",
            "allthemodium:mining, OTHER", "othermod:overworld, OTHER"})
    void knowsOnlyTheDimensionsOfTheGame(String dimension, Kind kind) {
        assertEquals(kind, Kind.of(ResourceLocation.parse(dimension)));
    }

    @ParameterizedTest
    @CsvSource({
            "408, 196, 408, 196, 16", "421, 112, 421, 112, 16", "660, 350, 660, 350, 16", "200, 96, 200, 96, 16",
            "200, 95, 400, 190, 8", "660, 95, 1320, 190, 8", "1, 1, 2, 2, 8",
            "1537, 200, 769, 100, 32", "400, 1000, 100, 250, 64", "100000, 60, 782, 1, 2048"})
    void keepsPixelsSharpAndTheTextureSmall(int width, int height, int textureWidth, int textureHeight, int block) {
        Size size = Size.of(new Rect(5, 5, width, height));

        assertTrue(size.width() <= Scenery.MAX_WIDTH && size.height() <= Scenery.MAX_HEIGHT, size.toString());
        assertEquals(new Size(textureWidth, textureHeight, block), size);
    }

    @ParameterizedTest
    @CsvSource({"1, 16", "2, 8", "3, 16", "4, 8", "5, 16", "1.5, 16", "1.75, 16", "2.5, 16"})
    void neverSplitsAPixelOfTheScreen(double guiScale, int block) {
        assertEquals(block, Size.of(new Rect(0, 0, 200, 60), guiScale).block());
        assertEquals(16, Size.of(new Rect(0, 0, 200, 96), guiScale).block());

        Window window = Minecraft.getInstance().getWindow();
        double before = window.getGuiScale();
        window.setGuiScale(guiScale);
        try {
            assertEquals(block, Size.of(new Rect(0, 0, 200, 60)).block());
        } finally {
            window.setGuiScale(before);
        }
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void theSkyIsOneSmoothGradient(Kind kind) {
        for (int height : new int[] {112, 230, 350}) {
            try (NativeImage image = Scenery.bake(kind, Size.of(new Rect(0, 0, 408, height)), null, sprites)) {
                // The one column without a ceiling, a tree, the sun or a plant close to it.
                int x = 13 * 16;
                int from = kind == Kind.NETHER ? 64 : 0;
                for (int y = from + 1; y < height / 2; y++) {
                    int above = argb(image, x, y - 1);
                    int below = argb(image, x, y);
                    assertTrue(Math.abs(FastColor.ARGB32.red(above) - FastColor.ARGB32.red(below)) <= 2
                            && Math.abs(FastColor.ARGB32.blue(above) - FastColor.ARGB32.blue(below)) <= 2, kind + " has a step at " + y);
                }
            }
        }
    }

    @Test
    void staysWithoutASunWhenItsPictureIsMissing() {
        sprites.sunny = false;
        try (NativeImage image = Scenery.bake(Kind.OVERWORLD, Size.of(AREA), null, sprites)) {
            assertTrue(!contains(image, SUN));
        }
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void coversEveryPixelAtAnySize(Kind kind) {
        for (Rect area : List.of(AREA, new Rect(0, 0, 421, 112), new Rect(0, 0, 237, 150), new Rect(0, 0, 660, 60),
                new Rect(0, 0, 40, 200), new Rect(0, 0, 300, 9), new Rect(0, 0, 1, 1))) {
            Size size = Size.of(area);
            for (Over over : new Over[] {null, over(area, area.width() / 2).in(area, size)}) {
                try (NativeImage image = Scenery.bake(kind, size, over, sprites)) {
                    assertEquals(size.width(), image.getWidth());
                    assertEquals(size.height(), image.getHeight());
                    for (int color : image.getPixelsRGBA()) {
                        assertEquals(255, FastColor.ABGR32.alpha(color), kind + " in " + area);
                    }
                }
            }
        }
    }

    @Test
    void bakesTheSameLandscapeAgain() {
        try (NativeImage first = Scenery.bake(Kind.END, Size.of(AREA), null, sprites);
                NativeImage second = Scenery.bake(Kind.END, Size.of(AREA), null, sprites)) {
            assertArrayEquals(first.getPixelsRGBA(), second.getPixelsRGBA());
        }
    }

    @Test
    void stacksGrassDirtAndStoneUnderTheSky() {
        sprites.solid("dirt", DIRT);
        try (NativeImage image = Scenery.bake(Kind.OVERWORLD, Size.of(AREA), null, sprites)) {
            int x = 200;
            int ground = Scenery.ground(Kind.OVERWORLD, AREA, AREA.x() + x) - AREA.y();

            assertNotEquals(GRASS, argb(image, x, ground - 1));
            assertEquals(GRASS, argb(image, x, ground), "The tinted overlay covers the side of the grass");
            assertEquals(DIRT, argb(image, x, ground + 16));
            assertEquals(DIRT, argb(image, x, ground + 47));
            assertEquals(GREY, argb(image, x, ground + 48));
            assertEquals(GREY, argb(image, x, AREA.height() - 1));
        }
    }

    @Test
    void tintsOnlyWhatTheGameTints() {
        try (NativeImage image = Scenery.bake(Kind.OVERWORLD, Size.of(AREA), null, sprites)) {
            assertEquals(Set.of(Blocks.GRASS_BLOCK, Blocks.OAK_LEAVES, Blocks.WATER), sprites.tinted);
            assertTrue(contains(image, FastColor.ARGB32.multiply(0xFFFFFFFF, LEAVES)), "leaves");
        }
    }

    @Test
    void keepsTheSunAndTreesOfAPlainLandscape() {
        plantTrees();
        try (NativeImage image = Scenery.bake(Kind.OVERWORLD, Size.of(AREA), null, sprites)) {
            assertEquals(new Rect(340, 25, 16, 16), span(image, SUN));
            for (int column : new int[] {2, 9, 19}) {
                int foot = Scenery.ground(Kind.OVERWORLD, AREA, AREA.x() + column * 16) - AREA.y();
                assertEquals(TREE, argb(image, column * 16, foot - 1));
                assertEquals(TREE, argb(image, column * 16 + 15, foot - 48));
                assertEquals(LEAVES, argb(image, column * 16 - 32, foot - 49));
                assertEquals(LEAVES, argb(image, column * 16 + 47, foot - 80));
                assertEquals(LEAVES, argb(image, column * 16 + 31, foot - 112));
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"112, 7", "196, 16", "230, 16", "350, 16"})
    void everyTreeOfAPlainLandscapeIsWhole(int height, int leaves) {
        for (int width : new int[] {200, 240, 288, 300, 408, 417, 421, 660}) {
            try (NativeImage image = Scenery.bake(Kind.OVERWORLD, Size.of(new Rect(0, 0, width, height)), null, sprites)) {
                int trees = width < 288 ? 2 : 3;
                assertEquals(trees * leaves * 16 * 16, count(image, LEAVES), width + " x " + height);
            }
        }
    }

    @Test
    void hasNoTreeWithoutRoomForItsCrown() {
        try (NativeImage image = Scenery.bake(Kind.OVERWORLD, Size.of(new Rect(0, 0, 79, 196)), null, sprites)) {
            assertTrue(!contains(image, LEAVES));
        }
    }

    @Test
    void theCloudsAreBehindTheTreesOfTheOverworld() {
        int y = 50;
        for (Kind kind : List.of(Kind.OVERWORLD, Kind.END)) {
            try (NativeImage image = Scenery.bake(kind, Size.of(AREA), null, sprites)) {
                int sky = FastColor.ARGB32.lerp(y / (AREA.height() - 1F), kind.skyTop, kind.skyBottom);
                int cloud = FastColor.ARGB32.lerp(0x96 / 255F, sky, 0xFFFFFFFF);
                assertEquals(kind == Kind.OVERWORLD ? cloud : sky, argb(image, 190, y), "beside the tree");
                if (kind == Kind.OVERWORLD) {
                    assertEquals(LEAVES, argb(image, 165, y), "the same cloud behind the tree");
                }
            }
        }
    }

    @Test
    void theFullBannerHasAWholeOakAHillAndAFreeSunAndPicture() {
        Rect hero = new Rect(236, 39, 434, 115);
        Over over = over(hero, 204).in(hero, Size.of(hero));
        Plan plan = Plan.of(Kind.OVERWORLD, Size.of(hero), over);
        assertArrayEquals(new int[] {2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 3, 3, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1}, plan.levels());
        assertEquals(List.of(19, 5, 240), List.of(plan.tree(), plan.logs(), plan.sun()));

        plantTrees();
        try (NativeImage image = Scenery.bake(Kind.OVERWORLD, Size.of(hero), over, sprites)) {
            assertEquals(new Rect(232, 16, 16, 16), span(image, SUN));
            assertEquals(new Rect(272, 3, 80, 64), span(image, LEAVES));
            assertEquals(new Rect(304, 67, 16, 32), span(image, TREE));
        }
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void nothingInABannerIsCutOffOrCrossesItsTextAndPicture(Kind kind) {
        plantTrees();
        for (int width : new int[] {204, 299, 300, 364, 464, 465, 551, 660}) {
            for (int height : new int[] {120, 172, 178, 238, 271, 330, HomeView.HEIGHT}) {
                Rect hero = HomeView.Layout.of(width, height).hero();
                for (int share : new int[] {30, 47, 70, 100}) {
                    Size size = Size.of(hero);
                    Over over = over(hero, HomeView.Banner.of(hero).label().width() * share / 100).in(hero, size);
                    try (NativeImage image = Scenery.bake(kind, size, over, sprites)) {
                        assertClear(kind, image, over, Plan.of(kind, size, over), kind + " " + hero + " text " + share);
                    }
                }
            }
        }
        for (String left : List.of("stone", "water_still", "blackstone", "lava_still")) {
            assertTrue(kind == Kind.OTHER || !sprites.known.containsKey(ResourceLocation.withDefaultNamespace("block/" + left)), left);
        }
    }

    private static void assertClear(Kind kind, NativeImage image, Over over, Plan plan, String where) {
        Rect picture = over.picture();
        for (int y = picture.y(); y < picture.bottom(); y++) {
            int sky = FastColor.ARGB32.lerp(y / (image.getHeight() - 1F), kind.skyTop, kind.skyBottom);
            for (int x = picture.x(); x < picture.right(); x++) {
                assertEquals(sky, argb(image, x, y), where + " behind the picture at " + x + ", " + y);
            }
        }
        if (kind == Kind.OVERWORLD) {
            int whole = image.getHeight() >= 112 ? 16 * 16 : 8 * 8;
            assertEquals(plan.sun() < 0 ? 0 : whole, count(image, SUN), where);
            assertEquals(plan.logs() == 0 ? 0 : 16 * 16 * 16, count(image, LEAVES), where);
            for (int color : new int[] {SUN, LEAVES}) {
                if (contains(image, color)) {
                    Rect behind = span(image, color).intersect(over.text());
                    assertTrue(behind.width() == 0 || behind.height() == 0, where);
                }
            }
        }
        int[] levels = plan.levels();
        for (int from = 0, to; from < levels.length; from = to) {
            to = from;
            while (to < levels.length && levels[to] == levels[from]) {
                to++;
            }
            boolean hill = (from == 0 || levels[from - 1] < levels[from]) && (to == levels.length || levels[to] < levels[from]);
            assertTrue(!hill || to - from >= 3, where + " " + Arrays.toString(levels));
        }
    }

    /** The parts of a real banner, with a text of this width. */
    private static Over over(Rect hero, int textWidth) {
        HomeView.Banner banner = HomeView.Banner.of(hero);
        return new Over(new Rect(hero.x(), hero.y(), textWidth, banner.title().bottom() + 24 - hero.y()), HomeView.picture(banner.ring()), banner.button());
    }

    @Test
    void showsWhatIsBehindTheHolesOfLeaves() {
        sprites.solid("oak_leaves", 0);
        try (NativeImage image = Scenery.bake(Kind.OVERWORLD, Size.of(AREA), null, sprites)) {
            assertTrue(!contains(image, LEAVES) && !contains(image, 0xFF000000), "leaves are not black");
        }
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void usesOnlyTheFirstFrameAndKeepsTheSpriteOpen(Kind kind) {
        try (NativeImage image = Scenery.bake(kind, Size.of(AREA), null, sprites)) {
            assertTrue(!contains(image, LATER_FRAME) && !contains(image, FastColor.ARGB32.multiply(LATER_FRAME, GRASS)));
        }

        assertTrue(!sprites.known.isEmpty());
        sprites.known.values().forEach(sprite -> assertDoesNotThrow(() -> sprite.getOriginalImage().getPixelRGBA(0, 0)));
    }

    @Test
    void averagesTheTexturesOfALargeResourcePack() {
        NativeImage stripes = new NativeImage(64, 64, false);
        for (int i = 0; i < 64 * 64; i++) {
            stripes.setPixelRGBA(i % 64, i / 64, i % 2 == 0 ? 0xFF000000 : 0xFFC8C8C8);
        }
        sprites.add("stone", 64, stripes);
        try (NativeImage image = Scenery.bake(Kind.OTHER, Size.of(AREA), null, sprites)) {
            assertEquals(0xFF646464, argb(image, 0, AREA.height() - 1));
        }
    }

    @Test
    void promisesNothingAboutAnotherDimension() {
        Scenery.bake(Kind.OTHER, Size.of(AREA), null, sprites).close();

        assertEquals(Set.of(ResourceLocation.parse("minecraft:block/stone")), sprites.known.keySet());
    }

    @Test
    void knowsWhereToStand() {
        Rect low = new Rect(100, 20, 300, 60);

        for (Kind kind : Kind.values()) {
            for (int x = -50; x < 500; x += 7) {
                assertTrue(AREA.contains(AREA.x(), Scenery.ground(kind, AREA, x)), kind + " at " + x);
                assertTrue(low.contains(low.x(), Scenery.ground(kind, low, x)), kind + " at " + x);
            }
        }
        assertEquals(0, (AREA.bottom() - Scenery.ground(Kind.END, AREA, 200)) % 16);
        assertEquals(0, (low.bottom() - Scenery.ground(Kind.END, low, 200)) % 8);
        assertDoesNotThrow(() -> Scenery.ground(Kind.END, new Rect(5, 5, 0, 0), 5));
    }

    @ParameterizedTest
    @CsvSource({"NETHER, lava_still", "OVERWORLD, water_still"})
    void standsOnThePoolsOfItsDimension(Kind kind, String liquid) {
        int color = kind == Kind.NETHER ? 0xFFFF8000 : LEAVES;
        sprites.solid(liquid, kind == Kind.NETHER ? color : 0xFFFFFFFF);
        try (NativeImage image = Scenery.bake(kind, Size.of(AREA), null, sprites)) {
            int pools = 0;
            for (int x = 0; x < AREA.width(); x++) {
                int ground = Scenery.ground(kind, AREA, AREA.x() + x);
                if (argb(image, x, ground - AREA.y()) == color) {
                    pools++;
                    assertTrue(ground < Scenery.ground(Kind.END, AREA, AREA.x() + x));
                }
            }
            assertTrue(pools >= 16, pools + " columns of " + liquid);
        }
    }

    @ParameterizedTest
    @CsvSource({"NETHER, lava_still", "OVERWORLD, water_still"})
    void thePoolIsWideAndLevelWithTheGroundOnBothSides(Kind kind, String liquid) {
        int blue = 0xFF0000FF;
        int color = kind == Kind.NETHER ? blue : FastColor.ARGB32.multiply(blue, LEAVES);
        sprites.solid(liquid, blue);
        for (int width : new int[] {240, 288, 300, 408, 417, 421, 660}) {
            for (int height : new int[] {96, 112, 196, 217, 230, 350}) {
                Rect area = new Rect(0, 0, width, height);
                String where = width + " x " + height;
                try (NativeImage image = Scenery.bake(kind, Size.of(area), null, sprites)) {
                    int[] pool = IntStream.range(0, width).filter(x -> argb(image, x, Scenery.ground(kind, area, x)) == color).toArray();
                    assertTrue(pool.length >= 3 * 16, where);
                    int from = pool[0];
                    int to = from + pool.length;
                    assertEquals(to - 1, pool[pool.length - 1], where + " has one pool");
                    assertTrue(from >= 16 && to + 16 <= width, where + " cuts the pool off");
                    int surface = Scenery.ground(kind, area, from);
                    assertEquals(surface, Scenery.ground(kind, area, from - 1), where);
                    assertEquals(surface, Scenery.ground(kind, area, to), where);
                }
            }
        }
    }

    @Test
    void drawsOnePieceOverTheWholeArea() {
        Rect low = new Rect(7, 9, 300, 60);

        draw(Kind.OVERWORLD, AREA);
        draw(Kind.OVERWORLD, low);

        assertEquals(List.of(AREA, low), blits.drawn.stream().map(Blit::area).toList());
        assertEquals(new Size(408, 196, 0), blits.drawn.get(0).texture());
        assertEquals(new Size(600, 120, 0), blits.drawn.get(1).texture());
    }

    @ParameterizedTest
    @CsvSource({"0, 50", "50, 0", "0, 0", "-1, 50", "50, -1", "-408, -196"})
    void leavesTheTexturesAloneForAnEmptyArea(int width, int height) throws Exception {
        List<DynamicTexture> kept = new ArrayList<>();
        for (int i = 0; i < Scenery.KEPT; i++) {
            kept.add(draw(Kind.OTHER, sized(i)));
        }
        setTextures(new TextureManager(null) {
            @Override
            public void register(ResourceLocation path, AbstractTexture texture) {
                throw new AssertionError("Registers " + path);
            }

            @Override
            public void release(ResourceLocation path) {
                throw new AssertionError("Releases " + path);
            }
        });

        for (Kind kind : Kind.values()) {
            Scenery.draw(blits, kind, new Rect(10, 39, width, height));
            Scenery.drawBanner(blits, kind, new Rect(10, 39, width, height), over(AREA, 100));
        }

        assertEquals(Scenery.KEPT, blits.drawn.size());
        assertEquals(Scenery.KEPT, alive());
        assertTrue(kept.stream().allMatch(SceneryTest::open));
    }

    @Test
    void bakesOncePerKindAndSize() {
        draw(Kind.END, AREA);
        int baked = sprites.asked;
        draw(Kind.END, new Rect(300, 0, AREA.width(), AREA.height()));

        assertEquals(baked, sprites.asked);
        assertEquals(1, used().size());
        draw(Kind.OTHER, AREA);
        draw(Kind.END, new Rect(0, 0, 200, 100));
        assertEquals(3, used().size());
    }

    @Test
    void keepsABannerBesideThePlainLandscape() {
        DynamicTexture plain = draw(Kind.OVERWORLD, AREA);
        DynamicTexture banner = draw(Kind.OVERWORLD, AREA, over(AREA, 200));
        int baked = sprites.asked;

        assertNotSame(plain, banner);
        assertSame(plain, draw(Kind.OVERWORLD, AREA));
        assertSame(banner, draw(Kind.OVERWORLD, AREA, over(AREA, 200)));
        assertEquals(baked, sprites.asked);
        assertEquals(2, alive());
        assertEquals(List.of(AREA, AREA, AREA, AREA), blits.drawn.stream().map(Blit::area).toList());

        Scenery.clear();
        assertReleased(List.of(plain, banner));
    }

    @Test
    void bakesABannerAgainOnlyForAnotherBlockOfText() {
        DynamicTexture banner = draw(Kind.OVERWORLD, AREA, over(AREA, 196));

        assertSame(banner, draw(Kind.OVERWORLD, AREA, over(AREA, 203)));
        assertNotSame(banner, draw(Kind.OVERWORLD, AREA, over(AREA, 230)));
    }

    @Test
    void countsBannersForTheSameLimit() {
        for (int i = 0; i < Scenery.KEPT; i++) {
            draw(Kind.OTHER, sized(i), i % 2 == 0 ? over(sized(i), 20) : null);
        }
        DynamicTexture oldest = (DynamicTexture) textures.getTexture(blits.drawn.getFirst().location(), null);

        draw(Kind.OTHER, sized(0));

        assertEquals(Scenery.KEPT, alive());
        assertTrue(!open(oldest));
    }

    @Test
    void releasesTheOneThatWasDrawnLongestAgo() {
        List<DynamicTexture> kept = new ArrayList<>();
        for (int i = 0; i < Scenery.KEPT; i++) {
            kept.add(draw(Kind.OTHER, sized(i)));
        }
        draw(Kind.OTHER, sized(0));
        assertTrue(kept.stream().allMatch(SceneryTest::open));

        draw(Kind.OTHER, sized(Scenery.KEPT));

        assertNull(textures.getTexture(blits.drawn.get(1).location(), null));
        assertTrue(!open(kept.get(1)), "The pixels are released too");
        kept.remove(1);
        assertTrue(kept.stream().allMatch(SceneryTest::open));
        assertTrue(open(draw(Kind.OTHER, sized(1))), "It is baked again");
    }

    @Test
    void neverKeepsMoreThanTheLimit() {
        for (int i = 0; i < 50; i++) {
            draw(Kind.OTHER, sized(i));
            assertTrue(alive() <= Scenery.KEPT);
        }
        assertEquals(Scenery.KEPT, alive());
    }

    @Test
    void releasesAllOnLogout() {
        List<DynamicTexture> baked = drawEveryKind();

        ClientUi.onLoggingOut(new ClientPlayerNetworkEvent.LoggingOut(null, null, null));

        assertReleased(baked);
    }

    @Test
    void bakesAgainAfterAResourceReload() {
        ReloadableResourceManager resources = new ReloadableResourceManager(PackType.CLIENT_RESOURCES);
        ClientUi.registerReload(new RegisterClientReloadListenersEvent(resources));
        List<DynamicTexture> baked = drawEveryKind();

        resources.createReload(Runnable::run, Runnable::run, CompletableFuture.completedFuture(Unit.INSTANCE), List.of()).done().join();

        assertReleased(baked);
        sprites.solid("stone", DIRT);
        try (NativeImage changed = Scenery.bake(Kind.OTHER, Size.of(AREA), null, sprites)) {
            DynamicTexture again = draw(Kind.OTHER, AREA);
            assertEquals(DIRT, argb(changed, 0, AREA.height() - 1));
            assertEquals(DIRT, argb(again.getPixels(), 0, AREA.height() - 1));
        }
    }

    @Test
    void drawsNothingWithoutAWindow() throws Exception {
        setTextures(null);

        Scenery.draw(blits, Kind.OVERWORLD, AREA);
        Scenery.drawBanner(blits, Kind.OVERWORLD, AREA, over(AREA, 100));
        Scenery.clear();

        assertTrue(blits.drawn.isEmpty());
    }

    private List<DynamicTexture> drawEveryKind() {
        List<DynamicTexture> baked = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            baked.add(draw(kind, AREA));
        }
        assertEquals(Kind.values().length, alive());
        return baked;
    }

    private void assertReleased(List<DynamicTexture> baked) {
        assertEquals(0, alive());
        assertTrue(baked.stream().noneMatch(SceneryTest::open));
        sprites.known.values().forEach(sprite -> assertDoesNotThrow(() -> sprite.getOriginalImage().getPixelRGBA(0, 0)));
    }

    @Nullable
    private DynamicTexture draw(Kind kind, Rect area) {
        return draw(kind, area, null);
    }

    @Nullable
    private DynamicTexture draw(Kind kind, Rect area, @Nullable Over over) {
        Scenery.draw(blits, kind, area, over, textures, sprites);
        return blits.drawn.isEmpty() ? null : (DynamicTexture) textures.getTexture(blits.drawn.getLast().location(), null);
    }

    private Set<ResourceLocation> used() {
        return Set.copyOf(blits.drawn.stream().map(Blit::location).toList());
    }

    private long alive() {
        return used().stream().filter(location -> textures.getTexture(location, null) != null).count();
    }

    private static boolean open(DynamicTexture texture) {
        return texture.getPixels() != null;
    }

    private static Rect sized(int i) {
        return new Rect(0, 0, 40 + i, 100);
    }

    private static int argb(NativeImage image, int x, int y) {
        return FastColor.ABGR32.fromArgb32(image.getPixelRGBA(x, y));
    }

    private void plantTrees() {
        List.of("oak_log", "crimson_stem", "nether_wart_block", "obsidian").forEach(texture -> sprites.solid(texture, TREE));
    }

    private static int count(NativeImage image, int argb) {
        int wanted = FastColor.ABGR32.fromArgb32(argb);
        return (int) Arrays.stream(image.getPixelsRGBA()).filter(color -> color == wanted).count();
    }

    /** The width of the image when it has no such pixel. */
    private static int left(NativeImage image, int argb) {
        return contains(image, argb) ? span(image, argb).x() : image.getWidth();
    }

    private static Rect span(NativeImage image, int argb) {
        int wanted = FastColor.ABGR32.fromArgb32(argb);
        int[] pixels = image.getPixelsRGBA();
        int[] found = IntStream.range(0, pixels.length).filter(i -> pixels[i] == wanted).toArray();
        IntSummaryStatistics x = Arrays.stream(found).map(i -> i % image.getWidth()).summaryStatistics();
        IntSummaryStatistics y = Arrays.stream(found).map(i -> i / image.getWidth()).summaryStatistics();
        assertTrue(found.length > 0, "Missing " + Integer.toHexString(argb));
        return new Rect(x.getMin(), y.getMin(), x.getMax() - x.getMin() + 1, y.getMax() - y.getMin() + 1);
    }

    private static boolean contains(NativeImage image, int argb) {
        int wanted = FastColor.ABGR32.fromArgb32(argb);
        for (int color : image.getPixelsRGBA()) {
            if (color == wanted) {
                return true;
            }
        }
        return false;
    }

    private static void setTextures(@Nullable TextureManager textures) throws Exception {
        Field field = Minecraft.class.getDeclaredField("textureManager");
        field.setAccessible(true);
        field.set(Minecraft.getInstance(), textures);
    }

    /** Grey blocks with a red second frame; what the game tints is white. */
    private static final class Sprites implements Scenery.Source {
        private final Map<ResourceLocation, SpriteContents> known = new HashMap<>();
        private final Set<Block> tinted = new HashSet<>();
        private int asked;
        private boolean sunny = true;

        private void solid(String texture, int argb) {
            NativeImage image = new NativeImage(16, 32, false);
            for (int i = 0; i < 16 * 32; i++) {
                image.setPixelRGBA(i % 16, i / 16, FastColor.ABGR32.fromArgb32(i < 16 * 16 ? argb : LATER_FRAME));
            }
            add(texture, 16, image);
        }

        private void add(String texture, int size, NativeImage image) {
            ResourceLocation id = ResourceLocation.withDefaultNamespace("block/" + texture);
            SpriteContents old = known.put(id, new SpriteContents(id, new FrameSize(size, size), image, ResourceMetadata.EMPTY));
            if (old != null) {
                old.close();
            }
        }

        @Override
        public SpriteContents sprite(ResourceLocation id) {
            asked++;
            if (!known.containsKey(id)) {
                boolean white = id.getPath().endsWith("overlay") || id.getPath().endsWith("leaves");
                solid(id.getPath().substring("block/".length()), white ? 0xFFFFFFFF : GREY);
            }
            return known.get(id);
        }

        @Override
        public int tint(Block block) {
            tinted.add(block);
            return (block == Blocks.GRASS_BLOCK ? GRASS : LEAVES) & 0xFFFFFF;
        }

        /** White in the quarter where the game has the sun, black where it has no light. */
        @Override
        @Nullable
        public NativeImage sun() {
            if (!sunny) {
                return null;
            }
            NativeImage image = new NativeImage(32, 32, false);
            for (int i = 0; i < 32 * 32; i++) {
                boolean core = i % 32 >= 12 && i % 32 < 20 && i / 32 >= 12 && i / 32 < 20;
                image.setPixelRGBA(i % 32, i / 32, core ? 0xFFFFFFFF : 0xFF000000);
            }
            return image;
        }

        private void close() {
            known.values().forEach(SpriteContents::close);
        }
    }

    private record Blit(ResourceLocation location, Rect area, Size texture) {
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
            assertEquals(List.of(0F, 0F, textureWidth, textureHeight), List.of(u, v, uWidth, vHeight));
            drawn.add(new Blit(texture, new Rect(x, y, width, height), new Size(textureWidth, textureHeight, 0)));
        }
    }
}
