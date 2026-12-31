package com.senne.betterui;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopArtTest {
    private static final String DEAL = "Price: 20 coins for 16 items, 1.25 coins each\nPer purchase: 16 items\n";

    private static final List<String> COIN = List.of("..aaaa..", ".abbeea.", "abebdeec", "abebdeec", "aeebdeec", "aeebdedc", ".ceeddc.", "..cccc..");
    private static final Map<Character, Integer> COIN_INKS = Map.of('a', 0xFFF7BF45, 'b', 0xFFFFF0A6, 'c', 0xFF8A4F14, 'd', 0xFFC97F22, 'e', 0xFFE9A733);
    /** How light each ink is without its color. */
    private static final Map<Character, Integer> COIN_LIGHT = Map.of('a', 194, 'b', 236, 'c', 90, 'd', 138, 'e', 174);
    private static final int ORB_TINT = 0xFFC8FF3C;

    private final ViewCanvas canvas = new ViewCanvas();

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @ParameterizedTest
    @EnumSource(ShopArt.Icon.class)
    void iconStandsAtItsPlaceAtEveryScale(Icon icon) {
        ShopArt.icon(canvas, icon, 10, 20, 1, UiPalette.MUTED);
        ShopArt.icon(canvas, icon, 100, 20, 4, UiPalette.CYAN);

        assertEquals(List.of(new Rect(10, 20, icon.width(), icon.height()), new Rect(100, 20, 4 * icon.width(), 4 * icon.height())),
                canvas.icons(icon));
    }

    @ParameterizedTest
    @EnumSource(value = ShopArt.Icon.class, mode = EnumSource.Mode.EXCLUDE, names = {"COIN", "XP"})
    void iconIsOneFillPerRunInTheAskedColor(Icon icon) {
        ShopArt.icon(canvas, icon, 10, 20, 1, UiPalette.MUTED);
        ShopArt.icon(canvas, icon, 100, 20, 4, UiPalette.CYAN);

        int runs = icon.runs().size();
        assertEquals(2 * runs, canvas.fills.size());
        assertTrue(canvas.fills.subList(0, runs).stream().allMatch(fill -> fill.color() == UiPalette.MUTED));
        assertTrue(canvas.fills.subList(runs, 2 * runs).stream().allMatch(fill -> fill.color() == UiPalette.CYAN));
        assertTrue(canvas.quads().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {UiPalette.GOLD, UiPalette.TEXT, UiPalette.GREEN, UiPalette.RED})
    void coinKeepsItsOwnColors(int color) {
        ShopArt.icon(canvas, Icon.COIN, 10, 20, 1, color);
        ShopArt.icon(canvas, Icon.COIN, 100, 20, 3, color);

        assertCoin(10, 20, 1, COIN_INKS);
        assertCoin(100, 20, 3, COIN_INKS);
        assertTrue(canvas.quads().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {UiPalette.MUTED, UiPalette.DISABLED})
    void coinTurnsGreyButKeepsItsShading(int color) {
        ShopArt.icon(canvas, Icon.COIN, 10, 20, 1, color);
        ShopArt.icon(canvas, Icon.COIN, 100, 20, 3, color);

        assertCoin(10, 20, 1, greyInks(color));
        assertCoin(100, 20, 3, greyInks(color));
    }

    @ParameterizedTest
    @CsvSource({"1, false", "3, false", "1, true", "3, true"})
    void orbIsTheSmallestOneOfTheGame(int scale, boolean grey) {
        for (int color : grey ? new int[] {UiPalette.MUTED, UiPalette.DISABLED} : new int[] {UiPalette.GREEN, UiPalette.CYAN, UiPalette.TEXT}) {
            ViewCanvas drawn = new ViewCanvas();
            ShopArt.icon(drawn, Icon.XP, 10, 20, scale, color);

            int far = 8 * scale;
            int tint = grey ? color : ORB_TINT;
            assertTrue(drawn.fills.isEmpty());
            assertEquals(1, drawn.quads().size());
            ViewCanvas.Quad orb = drawn.quads().getFirst();
            assertEquals(RenderType.text(ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png")), orb.type());
            assertEquals(List.of(new ViewCanvas.Vertex(10, 20, 0, tint), new ViewCanvas.Vertex(10, 20 + far, 0, tint),
                    new ViewCanvas.Vertex(10 + far, 20 + far, 0, tint), new ViewCanvas.Vertex(10 + far, 20, 0, tint)), orb.corners());
            assertEquals(List.of(new ViewCanvas.Uv(0.0625F, 0.0625F), new ViewCanvas.Uv(0.0625F, 0.1875F),
                    new ViewCanvas.Uv(0.1875F, 0.1875F), new ViewCanvas.Uv(0.1875F, 0.0625F)), orb.uvs());
        }
    }

    @ParameterizedTest
    @CsvSource({"QUIET, false, false", "QUIET, true, false", "OFF, false, true", "OFF, true, true"})
    void coinAndOrbAreOnlyGreyOnAButtonThatIsOff(Look look, boolean hovered, boolean grey) {
        ShopArt.button(canvas, ViewCanvas.FONT, new Rect(0, 0, 100, 17), Icon.COIN, List.of("Collect"), look, hovered);
        ShopArt.button(canvas, ViewCanvas.FONT, new Rect(0, 40, 100, 17), Icon.XP, List.of("Collect"), look, hovered);

        assertEquals(1, canvas.icons(Icon.COIN).size());
        Rect coin = canvas.icons(Icon.COIN).getFirst();
        assertInks(coin.x(), coin.y(), 1, grey ? greyInks(UiPalette.DISABLED) : COIN_INKS);
        assertEquals(List.of(new Rect(coin.x(), coin.y() + 40, 8, 8)), canvas.icons(Icon.XP));
        assertTrue(canvas.orbs().getFirst().corners().stream().allMatch(corner -> corner.color() == (grey ? UiPalette.DISABLED : ORB_TINT)));
    }

    @Test
    void panelHasCutCornersAndAnOutlineOnTop() {
        Rect r = new Rect(10, 20, 30, 12);
        ShopArt.panel(canvas, r, UiPalette.RAISED, UiPalette.RED);

        canvas.assertInside(r);
        assertEquals(0, colorAt(10, 20));
        assertEquals(0, colorAt(39, 20));
        assertEquals(0, colorAt(10, 31));
        assertEquals(0, colorAt(39, 31));
        assertEquals(UiPalette.RED, colorAt(11, 20));
        assertEquals(UiPalette.RED, colorAt(39, 30));
        assertEquals(UiPalette.RAISED, colorAt(11, 21));
        assertEquals(UiPalette.RAISED, colorAt(38, 30));
    }

    @Test
    void panelLeavesOutWhatHasNoColor() {
        Rect r = new Rect(0, 0, 30, 12);
        ShopArt.panel(canvas, r, 0, UiPalette.BORDER);
        assertEquals(0, colorAt(15, 6));
        assertEquals(UiPalette.BORDER, colorAt(15, 0));

        canvas.fills.clear();
        ShopArt.panel(canvas, r, UiPalette.RAISED, 0);
        assertEquals(UiPalette.RAISED, colorAt(15, 0));
        assertTrue(canvas.fills.stream().allMatch(fill -> fill.color() == UiPalette.RAISED));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void nothingLeavesATinyPlace(int size) {
        Rect r = new Rect(50, 50, size, size);
        ShopArt.panel(canvas, r, UiPalette.RAISED, UiPalette.BORDER);
        ShopArt.dashed(canvas, r, UiPalette.GOLD);
        ShopArt.pieces(canvas, r, 1, 5, UiPalette.GREEN);
        ShopArt.bar(canvas, r, 0.01, UiPalette.GREEN);
        ShopArt.coins(canvas, r);
        ShopArt.pile(canvas, ViewCanvas.FONT, steak(16), r);

        canvas.assertInside(r);
        assertTrue(canvas.stacks.isEmpty());
    }

    @Test
    void dashesAreThreeOnAndThreeOff() {
        Rect r = new Rect(5, 5, 124, 128);
        ShopArt.dashed(canvas, r, UiPalette.GOLD);

        canvas.assertInside(r);
        for (int i = 0; i < 12; i++) {
            int expected = i % 6 < 3 ? UiPalette.GOLD : 0;
            assertEquals(expected, colorAt(11 + i, 5), "top " + i);
            assertEquals(expected, colorAt(11 + i, 132), "bottom " + i);
            assertEquals(expected, colorAt(5, 11 + i), "left " + i);
            assertEquals(expected, colorAt(128, 11 + i), "right " + i);
        }
        assertEquals(0, colorAt(60, 60));
    }

    @Test
    void glowFadesFromTheMiddleToNothingAtTheRadius() {
        ShopArt.glow(canvas, 100, 80, 40, UiPalette.GOLD);

        List<ViewCanvas.Quad> quads = canvas.quads();
        assertEquals(new ViewCanvas.Vertex(100, 80, 0, 46 << 24 | UiPalette.GOLD & 0xFFFFFF), quads.getFirst().corners().getFirst());
        for (ViewCanvas.Quad quad : quads) {
            assertEquals(RenderType.gui(), quad.type());
            for (ViewCanvas.Vertex corner : quad.corners()) {
                int ring = (int) Math.round(Math.hypot(corner.x() - 100, corner.y() - 80) / 10);
                assertEquals(new int[] {46, 31, 17, 7, 0}[ring], corner.color() >>> 24);
                assertEquals(UiPalette.GOLD & 0xFFFFFF, corner.color() & 0xFFFFFF);
            }
        }
        canvas.assertInside(new Rect(60, 40, 80, 80));
        assertTrue(canvas.fills.isEmpty());
    }

    @Test
    void everyTriangleOfTheGlowFacesTheViewer() {
        ShopArt.glow(canvas, 0, 0, 58, UiPalette.CYAN);

        for (ViewCanvas.Quad quad : canvas.quads()) {
            List<ViewCanvas.Vertex> c = quad.corners();
            assertTrue(turn(c.get(0), c.get(1), c.get(2)) < 0, quad.toString());
            assertTrue(turn(c.get(2), c.get(3), c.get(0)) < 0, quad.toString());
        }
    }

    @ParameterizedTest
    @CsvSource({"0.75, 12", "1, 16", "1.5, 24", "3, 48", "5, 80"})
    void itemKeepsItsDepthAtEveryScaleAndHasNoCount(float scale, int size) {
        ShopArt.item(canvas, ViewCanvas.FONT, steak(64), 30, 40, scale, 0, 0);

        assertEquals(1, canvas.stacks.size());
        assertEquals(new Rect(30, 40, size, size), canvas.stacks.getFirst().area());
        assertEquals(150, canvas.stacks.getFirst().z(), 0.001F);
        assertTrue(canvas.texts.isEmpty());
        assertTrue(canvas.fills.isEmpty());
    }

    @Test
    void shadeCoversTheItemInTheColorBehindIt() {
        ShopArt.item(canvas, ViewCanvas.FONT, steak(1), 30, 40, 3, 0.65F, UiPalette.RAISED);

        assertEquals(List.of(new ViewCanvas.Fill(new Rect(30, 40, 48, 48), 0xA6000000 | UiPalette.RAISED & 0xFFFFFF, 200)), canvas.fills);
    }

    @Test
    void noItemHasNoShadeEither() {
        ShopArt.item(canvas, ViewCanvas.FONT, ItemStack.EMPTY, 0, 0, 3, 0.65F, UiPalette.RAISED);
        ShopArt.pile(canvas, ViewCanvas.FONT, ItemStack.EMPTY, new Rect(0, 0, 100, 60));

        assertTrue(canvas.all().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"18, 16", "14, 12"})
    void slotShowsTheStackWithItsCountOverIt(int size, int item) {
        Rect r = new Rect(100, 50, size, size);
        ShopArt.slot(canvas, ViewCanvas.FONT, r, steak(64), false);

        canvas.assertInside(r);
        assertEquals(UiPalette.BORDER, colorAt(100, 50));
        assertEquals(UiPalette.BACKDROP, colorAt(101, 51));
        assertEquals(new Rect(101, 51, item, item), canvas.stacks.getFirst().area());
        assertEquals(new ViewCanvas.Text("64", new Rect(r.right() - 12, r.bottom() - 8, 12, 8), UiPalette.TEXT, 1, 200), canvas.text("64"));
    }

    @Test
    void dimSlotIsShadedAndKeepsAReadableCount() {
        ShopArt.slot(canvas, ViewCanvas.FONT, new Rect(0, 0, 18, 18), steak(7), true);

        assertEquals(new ViewCanvas.Fill(new Rect(1, 1, 16, 16), 0xA6000000 | UiPalette.BACKDROP & 0xFFFFFF, 200), canvas.fills.getLast());
        assertEquals(UiPalette.DISABLED, canvas.color("7"));
    }

    @Test
    void slotWithOneItemOrNoneHasNoCount() {
        ShopArt.slot(canvas, ViewCanvas.FONT, new Rect(0, 0, 18, 18), steak(1), false);
        ShopArt.slot(canvas, ViewCanvas.FONT, new Rect(18, 0, 18, 18), ItemStack.EMPTY, true);

        assertEquals(1, canvas.stacks.size());
        assertTrue(canvas.texts.isEmpty());
        assertEquals(4, canvas.fills.size());
    }

    @ParameterizedTest
    @CsvSource({"1, 1", "3, 3", "5, 5", "16, 5", "64, 5"})
    void pileHasAtMostFiveItems(int count, int drawn) {
        Rect r = new Rect(12, 38, 100, 54);
        ShopArt.pile(canvas, ViewCanvas.FONT, steak(count), r);

        assertEquals(drawn, canvas.stacks.size());
        canvas.assertInside(r);
        assertTrue(canvas.texts.isEmpty());
        assertTrue(canvas.stacks.stream().allMatch(stack -> stack.area().width() == 32));
    }

    @Test
    void pileLeansAsInTheSketchAndComesForwardBelowTheOverlays() {
        ShopArt.pile(canvas, ViewCanvas.FONT, steak(16), new Rect(0, 0, 60, 35));

        assertEquals(List.of(new Rect(0, 3, 32, 32), new Rect(7, 0, 32, 32), new Rect(14, 3, 32, 32), new Rect(21, 0, 32, 32),
                new Rect(28, 3, 32, 32)), canvas.stacks.stream().map(ViewCanvas.Stack::area).toList());
        assertEquals(List.of(130F, 140F, 150F, 160F, 170F), canvas.stacks.stream().map(ViewCanvas.Stack::z).toList());
    }

    @ParameterizedTest
    @CsvSource({"60, 35, 32", "59, 35, 24", "60, 34, 24", "32, 18, 16", "31, 18, 0", "32, 17, 0"})
    void pileShrinksToItsPlace(int width, int height, int size) {
        Rect r = new Rect(7, 9, width, height);
        ShopArt.pile(canvas, ViewCanvas.FONT, steak(16), r);

        canvas.assertInside(r);
        assertEquals(size == 0 ? 0 : 5, canvas.stacks.size());
        assertTrue(canvas.stacks.stream().allMatch(stack -> stack.area().width() == size));
    }

    @Test
    void coinsStandInAPyramid() {
        ShopArt.coins(canvas, new Rect(0, 0, 32, 28));

        assertEquals(List.of(new Rect(12, 0, 8, 8), new Rect(6, 10, 8, 8), new Rect(18, 10, 8, 8), new Rect(0, 20, 8, 8),
                new Rect(12, 20, 8, 8), new Rect(24, 20, 8, 8)), canvas.icons(ShopArt.Icon.COIN));
        for (Rect coin : canvas.icons(ShopArt.Icon.COIN)) {
            assertCoin(coin.x(), coin.y(), 1, COIN_INKS);
        }
    }

    @ParameterizedTest
    @CsvSource({"100, 54, 6", "31, 28, 3", "32, 27, 3", "20, 18, 3", "19, 18, 1", "8, 8, 1", "7, 8, 0"})
    void coinsLoseRowsInASmallPlace(int width, int height, int coins) {
        Rect r = new Rect(3, 4, width, height);
        ShopArt.coins(canvas, r);

        canvas.assertInside(r);
        assertEquals(coins, canvas.icons(ShopArt.Icon.COIN).size());
    }

    @Test
    void piecesFillTheWholeWidth() {
        ShopArt.pieces(canvas, new Rect(13, 118, 162, 5), 4, 4, UiPalette.GREEN);
        assertEquals(List.of(new Rect(13, 118, 39, 5), new Rect(54, 118, 39, 5), new Rect(95, 118, 39, 5), new Rect(136, 118, 39, 5)),
                canvas.fills.stream().map(ViewCanvas.Fill::area).toList());

        canvas.fills.clear();
        ShopArt.pieces(canvas, new Rect(112, 67, 115, 5), 5, 9, UiPalette.CYAN);
        assertEquals(List.of(11), canvas.fills.stream().map(fill -> fill.area().width()).distinct().toList());
        assertEquals(5, canvas.fills.stream().filter(fill -> fill.color() == UiPalette.CYAN).count());
        assertEquals(4, canvas.fills.stream().filter(fill -> fill.color() == UiPalette.BORDER).count());
        assertEquals(UiPalette.BORDER, canvas.fills.getLast().color());
    }

    @ParameterizedTest
    @CsvSource({"162, 7", "162, 10", "115, 27", "53, 18", "40, 18"})
    void piecesStayApartInAnyWidth(int width, int places) {
        Rect r = new Rect(5, 0, width, 5);
        ShopArt.pieces(canvas, r, places, places, UiPalette.CYAN);

        assertEquals(places, canvas.fills.size());
        assertEquals(r.x(), canvas.fills.getFirst().area().x());
        assertEquals(r.right(), canvas.fills.getLast().area().right());
        for (int i = 1; i < places; i++) {
            assertTrue(canvas.fills.get(i - 1).area().right() < canvas.fills.get(i).area().x());
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "-1, 0", "0.001, 1", "0.2, 20", "0.6, 62", "1, 104", "3, 104"})
    void barShowsAFractionAndNeverHidesALittle(double fraction, int length) {
        Rect r = new Rect(10, 103, 104, 4);
        ShopArt.bar(canvas, r, fraction, UiPalette.ORANGE);

        canvas.assertInside(r);
        assertTrue(canvas.fills(r, UiPalette.BACKDROP));
        assertEquals(length, canvas.fills.stream().filter(fill -> fill.color() == UiPalette.ORANGE).mapToInt(fill -> fill.area().width()).sum());
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "-1, 0", "NaN, 0", "0.001, 3", "0.25, 90", "0.72, 259.2", "1, 360", "7, 360"})
    void ringGoesClockwiseFromTheTopOverAFullTrack(double fraction, float degrees) {
        ShopArt.ring(canvas, 100, 80, 29, 4, fraction, UiPalette.CYAN);

        canvas.assertInside(new Rect(71, 51, 58, 58));
        assertEquals(360, sweep(UiPalette.BACKDROP), 0.1F);
        assertEquals(degrees, sweep(UiPalette.CYAN), 0.1F);
        List<ViewCanvas.Quad> done = quads(UiPalette.CYAN);
        if (degrees > 0) {
            assertEquals(100, done.getFirst().corners().getLast().x(), 0.01F);
            assertEquals(51, done.getFirst().corners().getLast().y(), 0.01F);
            assertTrue(done.getFirst().corners().get(2).x() > 100);
        }
        for (ViewCanvas.Quad quad : canvas.quads()) {
            assertEquals(List.of(25L, 25L, 29L, 29L),
                    quad.corners().stream().map(corner -> Math.round(Math.hypot(corner.x() - 100, corner.y() - 80))).toList());
        }
    }

    @Test
    void ringThatIsWiderThanItsRadiusIsADisc() {
        ShopArt.ring(canvas, 0, 0, 5, 9, 1, UiPalette.CYAN);

        canvas.assertInside(new Rect(-5, -5, 10, 10));
        assertTrue(canvas.quads().stream().allMatch(quad -> quad.corners().getFirst().x() == 0 && quad.corners().getFirst().y() == 0));
    }

    @Test
    void arcsMakeAMeterAboveTheMiddle() {
        ShopArt.arc(canvas, 100, 80, 76, 11, -90, -18, UiPalette.GREEN);
        ShopArt.arc(canvas, 100, 80, 76, 11, -16, 90, UiPalette.RED);

        canvas.assertInside(new Rect(24, 4, 152, 76));
        assertEquals(72, sweep(UiPalette.GREEN), 0.1F);
        assertEquals(106, sweep(UiPalette.RED), 0.1F);
        assertEquals(24, quads(UiPalette.GREEN).getFirst().corners().getLast().x(), 0.01F);
        assertEquals(176, quads(UiPalette.RED).getLast().corners().get(2).x(), 0.01F);
    }

    @ParameterizedTest
    @CsvSource({"10, 10, 0", "10, -10, 0", "NaN, 10, 0", "0, NaN, 0", "0, 1, 1", "-90, 900, 360"})
    void arcIsAtMostOneTurnAndNeverGoesBack(float from, float to, float degrees) {
        ShopArt.arc(canvas, 0, 0, 20, 3, from, to, UiPalette.GOLD);

        assertEquals(degrees, sweep(UiPalette.GOLD), 0.1F);
    }

    @ParameterizedTest
    @CsvSource({"0, 42, 100", "0.5, 100, 42", "1, 158, 100", "-3, 42, 100", "9, 158, 100", "NaN, 42, 100"})
    void needlePointsFromLeftOverUpToRight(double fraction, float tipX, float tipY) {
        ShopArt.needle(canvas, 100, 100, 58, fraction);

        canvas.assertInside(new Rect(42, 42, 116, 64));
        List<ViewCanvas.Vertex> hand = canvas.quads().getFirst().corners();
        assertEquals(tipX, (hand.get(2).x() + hand.get(3).x()) / 2, 0.01F);
        assertEquals(tipY, (hand.get(2).y() + hand.get(3).y()) / 2, 0.01F);
        assertEquals(3, Math.hypot(hand.get(2).x() - hand.get(3).x(), hand.get(2).y() - hand.get(3).y()), 0.01F);
        assertTrue(canvas.quads().stream().flatMap(quad -> quad.corners().stream()).allMatch(corner -> corner.color() == UiPalette.TEXT));
    }

    @Test
    void everyShapeFacesTheViewer() {
        ShopArt.ring(canvas, 0, 0, 29, 4, 0.7, UiPalette.CYAN);
        ShopArt.arc(canvas, 0, 0, 76, 11, -90, 90, UiPalette.RED);
        for (int i = 0; i <= 10; i++) {
            ShopArt.needle(canvas, 0, 0, 58, i / 10.0);
        }
        ShopArt.prism(canvas, 0, 0, 40, 26, UiPalette.ORANGE);

        for (ViewCanvas.Quad quad : canvas.quads()) {
            assertEquals(RenderType.gui(), quad.type());
            List<ViewCanvas.Vertex> c = quad.corners();
            float first = turn(c.get(0), c.get(1), c.get(2));
            float second = turn(c.get(2), c.get(3), c.get(0));
            assertTrue(first <= 0 && second <= 0 && first + second < 0, quad.toString());
        }
    }

    @Test
    void badgeShowsTheLevelInTheMiddle() {
        ShopArt.badge(canvas, ViewCanvas.FONT, new Rect(100, 50, 34, 34), "63", true);
        ShopArt.badge(canvas, ViewCanvas.FONT, new Rect(200, 50, 34, 34), "64", false);

        assertEquals(new ViewCanvas.Text("63", new Rect(108, 61, 18, 12), UiPalette.CYAN, 1.5F, 0), canvas.text("63"));
        assertEquals(UiPalette.MUTED, canvas.color("64"));
        assertEquals(List.of(UiPalette.CYAN, UiPalette.BORDER), List.of(colorAt(101, 50), colorAt(201, 50)));
        assertEquals(List.of(0xFF16303F, UiPalette.BACKDROP), List.of(colorAt(102, 52), colorAt(202, 52)));
    }

    @ParameterizedTest
    @CsvSource({"999, 34, 1.5", "1000, 34, 1", "63, 16, 1", "63, 15, 0", "100000, 34, 0"})
    void badgeNeverCutsALevel(String level, int size, float scale) {
        Rect r = new Rect(0, 0, size, size);
        ShopArt.badge(canvas, ViewCanvas.FONT, r, level, true);

        canvas.assertInside(r);
        assertEquals(scale == 0 ? List.of() : List.of(scale), canvas.texts.stream().map(ViewCanvas.Text::scale).toList());
    }

    @ParameterizedTest
    @CsvSource({"COIN, 0", "XP, 0", "CLOCK, 0", "CHECK, 1", "CROWN, 1", "FLAME, -1"})
    void chipHasItsIconInTheMiddleOfTheLine(Icon icon, int lower) {
        int right = ShopArt.chip(canvas, ViewCanvas.FONT, icon, "250", 40, 60, UiPalette.GREEN);

        assertEquals(List.of(new Rect(40, 60 + lower, icon.width(), icon.height())), canvas.icons(icon));
        assertEquals(new ViewCanvas.Text("250", new Rect(43 + icon.width(), 60, 18, 8), UiPalette.GREEN, 1, 0), canvas.text("250"));
        assertEquals(canvas.text("250").area().right(), right);
        assertEquals(40 + ShopArt.chipWidth(ViewCanvas.FONT, icon, "250"), right);
    }

    @Test
    void heapHasTheFirstTwoBehindTheOtherFour() {
        List<ItemStack> blocks = blocks(8);
        ShopArt.heap(canvas, ViewCanvas.FONT, blocks, new Rect(0, 0, 229, 90));

        assertEquals(blocks.subList(0, 6), canvas.stacks.stream().map(ViewCanvas.Stack::stack).toList());
        assertEquals(List.of(new Rect(76, 14, 40, 40), new Rect(112, 14, 40, 40), new Rect(40, 36, 40, 40), new Rect(76, 36, 40, 40),
                new Rect(112, 36, 40, 40), new Rect(148, 36, 40, 40)), canvas.stacks.stream().map(ViewCanvas.Stack::area).toList());
        assertEquals(List.of(118.75F, 118.75F, 150F, 150F, 150F, 150F), canvas.stacks.stream().map(ViewCanvas.Stack::z).toList());
        assertTrue(canvas.texts.isEmpty());
        assertTrue(canvas.pose().clear());
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 0", "2, 0", "3, 1", "4, 1", "5, 1", "6, 2"})
    void heapOfFewerBlocksKeepsItsShape(int count, int behind) {
        Rect r = new Rect(10, 20, 148, 62);
        List<ItemStack> blocks = blocks(count);
        blocks.add(0, ItemStack.EMPTY);
        ShopArt.heap(canvas, ViewCanvas.FONT, blocks, r);

        canvas.assertInside(r);
        assertEquals(count, canvas.stacks.size());
        assertEquals(behind, canvas.stacks.stream().filter(stack -> stack.z() < 150).count());
    }

    @ParameterizedTest
    @CsvSource({"148, 62, 40", "147, 62, 32", "148, 61, 32", "119, 50, 32", "118, 50, 24", "90, 37, 24", "89, 37, 16", "58, 25, 16", "57, 25, 0",
            "58, 24, 0"})
    void heapShrinksToItsPlace(int width, int height, int size) {
        Rect r = new Rect(7, 9, width, height);
        ShopArt.heap(canvas, ViewCanvas.FONT, blocks(6), r);

        canvas.assertInside(r);
        assertEquals(size == 0 ? 0 : 6, canvas.stacks.size());
        assertTrue(canvas.stacks.stream().allMatch(stack -> stack.area().width() == size));
    }

    @Test
    void placeIsTheSameItemInTheDarkWhenItIsFree() {
        ShopArt.place(canvas, ViewCanvas.FONT, new Rect(100, 50, 30, 30), steak(1), true);
        assertEquals(new Rect(103, 53, 24, 24), canvas.stacks.getFirst().area());
        assertEquals(UiPalette.BACKDROP, colorAt(101, 50));
        assertTrue(canvas.fills.stream().allMatch(fill -> fill.z() == 0));

        ShopArt.place(canvas, ViewCanvas.FONT, new Rect(200, 50, 30, 30), steak(1), false);
        assertEquals(new Rect(203, 53, 24, 24), canvas.stacks.getLast().area());
        assertEquals(UiPalette.BORDER, colorAt(201, 50));
        assertEquals(new ViewCanvas.Fill(new Rect(203, 53, 24, 24), 0xCC000000 | UiPalette.BACKDROP & 0xFFFFFF, 200), canvas.fills.getLast());
    }

    @ParameterizedTest
    @CsvSource({"3, 1", "10, 8", "17, 15", "18, 16", "25, 16", "26, 24", "33, 24", "34, 32", "50, 48"})
    void placeShowsItsItemInHalfSteps(int size, int item) {
        Rect r = new Rect(5, 6, size, size);
        ShopArt.place(canvas, ViewCanvas.FONT, r, steak(3), false);

        canvas.assertInside(r);
        assertEquals(item, canvas.stacks.getFirst().area().width());
        assertTrue(canvas.texts.isEmpty());
    }

    @Test
    void prismStandsOnItsDiamondWithALightTop() {
        ShopArt.prism(canvas, 100, 200, 40, 26, 0xFFFFFFFF);

        assertEquals(List.of(new Rect(80, 164, 20, 36), new Rect(100, 164, 20, 36), new Rect(80, 154, 40, 20), new Rect(82, 155, 36, 18)),
                canvas.quads().stream().map(ViewCanvas.Quad::area).toList());
        assertEquals(List.of(0xFF9E9E9E, 0xFF737373, 0xFFB3B3B3, 0xFFF2F2F2),
                canvas.quads().stream().map(quad -> quad.corners().getFirst().color()).toList());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -4})
    void prismWithoutHeightIsAFlatTile(int height) {
        ShopArt.prism(canvas, 100, 200, 40, height, UiPalette.HOVER);

        assertEquals(2, canvas.quads().size());
        canvas.assertInside(new Rect(80, 180, 40, 20));
    }

    @Test
    void prismsNextToEachOtherShareTheirEdge() {
        ShopArt.prism(canvas, 100, 200, 40, 0, UiPalette.HOVER);
        ShopArt.prism(canvas, 120, 210, 40, 0, UiPalette.HOVER);

        List<ViewCanvas.Vertex> first = canvas.quads().getFirst().corners();
        List<ViewCanvas.Vertex> second = canvas.quads().get(2).corners();
        assertEquals(first.get(2), second.get(1));
        assertEquals(first.get(3), second.get(0));
    }

    @ParameterizedTest
    @CsvSource({"52, 2, 8", "34, 2, 8", "23, 2, 5", "22, 1, 9", "15, 1, 5", "14, 0, 0"})
    void stepHasItsNumberBelowTheEdge(int height, float scale, int top) {
        Rect r = new Rect(20, 100, 60, height);
        ShopArt.step(canvas, ViewCanvas.FONT, r, 1);

        canvas.assertInside(r);
        assertEquals(List.of(UiPalette.GOLD, UiPalette.GOLD, UiPalette.HOVER),
                List.of(colorAt(20, 100), colorAt(79, 102), colorAt(20, 103)));
        int width = Math.round(6 * scale);
        assertEquals(scale == 0 ? List.of() : List.of(new ViewCanvas.Text("1", new Rect(50 - width / 2, 100 + top, width, Math.round(8 * scale)),
                UiPalette.GOLD, scale, 0)), canvas.texts);
    }

    @Test
    void everyRankHasItsOwnMetal() {
        for (int rank = 1; rank <= 5; rank++) {
            ShopArt.step(canvas, ViewCanvas.FONT, new Rect(100 * rank, 0, 60, 34), rank);
        }

        assertEquals(List.of(UiPalette.GOLD, 0xFFB9C4D6, 0xFFC98553, UiPalette.MUTED, UiPalette.MUTED),
                canvas.texts.stream().map(ViewCanvas.Text::color).toList());
        assertEquals("1 2 3 4 5", canvas.joined());
    }

    @ParameterizedTest
    @CsvSource({"8, 1", "12, 1", "16, 1.5", "24, 2", "32, 3", "40, 4", "7, 0"})
    void headIsTheFirstLetterWithoutATabList(int size, float scale) {
        Rect r = new Rect(30, 40, size, size);
        ShopArt.head(canvas, ViewCanvas.FONT, ".alex", 30, 40, size);

        canvas.assertInside(r);
        assertEquals(UiPalette.DISABLED, colorAt(31, 41));
        assertEquals(scale == 0 ? "" : "A", canvas.joined());
        assertTrue(canvas.texts.stream().allMatch(text -> text.scale() == scale));
    }

    @Test
    void headWithoutALetterOrAGameIsAPlainTile() throws Exception {
        during(null, () -> {
            ShopArt.head(canvas, ViewCanvas.FONT, "", 0, 0, 24);
            ShopArt.head(canvas, ViewCanvas.FONT, "___", 30, 0, 24);
        });

        assertEquals(List.of(UiPalette.DISABLED, UiPalette.DISABLED), List.of(colorAt(12, 12), colorAt(42, 12)));
        assertTrue(canvas.texts.isEmpty());
    }

    @Test
    void headIsTheFaceOfAPlayerInTheTabList() throws Exception {
        Unsafe unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        Online online = (Online) unsafe.allocateInstance(Online.class);
        online.connection = (TabList) unsafe.allocateInstance(TabList.class);
        Calls calls = new Calls();
        during(online, () -> {
            assertThrows(FaceDrawn.class, () -> ShopArt.head(calls, ViewCanvas.FONT, "Alex", 5, 6, 24));
            ShopArt.head(canvas, ViewCanvas.FONT, "Kai", 5, 6, 24);
        });

        assertEquals(new Rect(5, 6, 24, 24), calls.face);
        assertEquals(TabList.SKIN, calls.texture);
        assertEquals("K", canvas.joined());
    }

    @Test
    void neverCutsOrRoundsANumber() {
        Rect box = new Rect(0, 0, ViewCanvas.FONT.width("1,250") + 12, 16);
        assertTrue(Ui.number(canvas, ViewCanvas.FONT, List.of("1,250 coins", "1,250"), box, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.GOLD));
        assertTrue(Ui.amount(canvas, ViewCanvas.FONT, List.of("1,250 coins", "1,250"), box, Ui.Type.TITLE, Ui.Align.RIGHT, UiPalette.GOLD));
        assertEquals("1,250 1,250", canvas.joined());
        assertFalse(Ui.number(canvas, ViewCanvas.FONT, List.of("1,250,000"), box, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.GOLD));
        assertFalse(Ui.amount(canvas, ViewCanvas.FONT, List.of("1,250,0"), box, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.GOLD));
    }

    @ParameterizedTest
    @CsvSource({"500, 132, 500 coins, 2", "500, 131, 500 coins, 1.5", "500, 66, 500 coins, 1", "500, 65, 500, 2", "1, 48, 1 coin, 1", "1, 47, 1, 2"})
    void amountHasItsUnitWhenThatFitsAtAnySize(String value, int width, String shown, float scale) {
        Rect box = new Rect(10, 20, width, 20);
        assertTrue(Ui.amount(canvas, ViewCanvas.FONT, List.of(value), box, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.GOLD));

        canvas.assertInside(box);
        assertEquals(shown, canvas.joined());
        assertEquals(scale, canvas.text(shown).scale());
        int size = 8 * (int) scale;
        assertEquals(List.of(new Rect(10, 20 + (20 - size) / 2, size, size)), canvas.icons(Icon.COIN));
    }

    @ParameterizedTest
    @CsvSource({"214, 38, Random teleport, 2, 17, 12", "250, 34, Hand in what I have, 2, 11, 10", "150, 22, Join in, 1, 54, 7",
            "80, 17, Collect, 1, 19, 5", "150, 38, Random teleport, 1.5, 7, 13"})
    void buttonWritesAsLargeAsItsHeightAllows(int width, int height, String label, float scale, int left, int top) {
        ShopArt.button(canvas, ViewCanvas.FONT, new Rect(100, 50, width, height), null, List.of(label), Look.PRIMARY, false);

        ViewCanvas.Text text = canvas.text(label);
        assertEquals(scale, text.scale());
        assertEquals(List.of(100 + left, 50 + top), List.of(text.area().x(), text.area().y()));
        canvas.assertInside(new Rect(100, 50, width, height));
    }

    @ParameterizedTest
    @CsvSource({"104, Swap: 40 coins, true", "103, Swap: 40 coins, false", "92, Swap: 40 coins, false", "91, Swap, true", "44, Swap, true",
            "43, Swap, false", "32, Swap, false", "31, '', true", "16, '', true", "15, '', false"})
    void buttonDropsItsIconBeforeItsWords(int width, String label, boolean pictured) {
        Rect r = new Rect(3, 4, width, 17);
        ShopArt.button(canvas, ViewCanvas.FONT, r, Icon.DICE, List.of("Swap: 40 coins", "Swap"), Look.QUIET, false);

        canvas.assertInside(r);
        assertEquals(label, canvas.joined());
        assertEquals(pictured ? 1 : 0, canvas.icons(Icon.DICE).size());
        if (pictured && !label.isEmpty()) {
            assertEquals(4, canvas.text(label).area().x() - canvas.icons(Icon.DICE).getFirst().right());
        }
    }

    @Test
    void arrowButtonNeedsNoLabel() {
        ShopArt.button(canvas, ViewCanvas.FONT, new Rect(10, 20, 17, 17), Icon.RIGHT, List.of(), Look.QUIET, false);
        ShopArt.button(canvas, ViewCanvas.FONT, new Rect(100, 20, 40, 38), Icon.LEFT, List.of(), Look.QUIET, false);

        assertEquals(List.of(new Rect(15, 25, 7, 7)), canvas.icons(Icon.RIGHT));
        assertEquals(List.of(new Rect(113, 32, 14, 14)), canvas.icons(Icon.LEFT));
        assertTrue(canvas.texts.isEmpty());
    }

    @ParameterizedTest
    @EnumSource(Look.class)
    void buttonLightsUpOnlyWhenItCanBePressed(Look look) {
        Rect r = new Rect(10, 20, 88, 17);
        ShopArt.button(canvas, ViewCanvas.FONT, r, Icon.PIN, List.of("Show"), look, false);
        int fill = colorAt(12, 22);
        int color = canvas.color("Show");
        List<ViewCanvas.Fill> resting = List.copyOf(canvas.fills);
        assertEquals(switch (look) {
            case PRIMARY -> UiPalette.CYAN;
            case GOLD -> UiPalette.GOLD;
            case BOUGHT -> UiPalette.GREEN;
            case DANGER -> 0xFF2A1A26;
            case QUIET, OUTLINED, OFF -> UiPalette.BACKDROP;
        }, fill);
        assertEquals(switch (look) {
            case PRIMARY, GOLD, BOUGHT -> UiPalette.BACKDROP;
            case QUIET -> UiPalette.TEXT;
            case OUTLINED -> UiPalette.CYAN;
            case DANGER -> UiPalette.RED;
            case OFF -> UiPalette.DISABLED;
        }, color);

        canvas.fills.clear();
        ShopArt.button(canvas, ViewCanvas.FONT, r, Icon.PIN, List.of("Show"), look, true);
        assertEquals(look == Look.OFF, canvas.fills.equals(resting));
        assertEquals(color, canvas.texts.getLast().color());
        canvas.assertInside(r);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 7, 9, 12, 15})
    void newPartsStayInsideATinyPlace(int size) {
        Rect r = new Rect(50, 50, size, size);
        ShopArt.badge(canvas, ViewCanvas.FONT, r, "63", true);
        ShopArt.place(canvas, ViewCanvas.FONT, r, steak(1), false);
        ShopArt.step(canvas, ViewCanvas.FONT, r, 1);
        ShopArt.head(canvas, ViewCanvas.FONT, "Alex", 50, 50, size);
        ShopArt.heap(canvas, ViewCanvas.FONT, blocks(1), r);
        for (Look look : Look.values()) {
            ShopArt.button(canvas, ViewCanvas.FONT, r, Icon.FLAME, List.of("Show", "S"), look, true);
        }
        canvas.assertInside(r);

        ShopArt.ring(canvas, 50, 50, size, 4, 0.5, UiPalette.CYAN);
        ShopArt.arc(canvas, 50, 50, size, 4, -90, 90, UiPalette.CYAN);
        ShopArt.needle(canvas, 50, 50, size, 0.3);
        ShopArt.prism(canvas, 50, 50, size, size / 2, UiPalette.GREEN);
        canvas.assertInside(new Rect(50 - size, 50 - size, 2 * size, 2 * size));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5})
    void nothingIsDrawnWithoutASize(int size) {
        ShopArt.ring(canvas, 50, 50, size, 4, 0.5, UiPalette.CYAN);
        ShopArt.ring(canvas, 50, 50, 20, size, 0.5, UiPalette.CYAN);
        ShopArt.arc(canvas, 50, 50, size, 4, -90, 90, UiPalette.CYAN);
        ShopArt.needle(canvas, 50, 50, size, 0.3);
        ShopArt.prism(canvas, 50, 50, size, 20, UiPalette.GREEN);
        ShopArt.head(canvas, ViewCanvas.FONT, "Alex", 50, 50, size);

        assertTrue(canvas.all().isEmpty());
    }

    @Test
    void everyPartIsOneDrawCallPlusItsText() {
        Calls calls = new Calls();
        Rect r = new Rect(0, 0, 100, 40);

        assertEquals(1, calls.of(() -> ShopArt.ring(calls, 0, 0, 29, 4, 0.7, UiPalette.CYAN)));
        assertEquals(1, calls.of(() -> ShopArt.arc(calls, 0, 0, 76, 11, -90, 90, UiPalette.RED)));
        assertEquals(1, calls.of(() -> ShopArt.needle(calls, 0, 0, 58, 0.2)));
        assertEquals(1, calls.of(() -> ShopArt.prism(calls, 0, 0, 40, 26, UiPalette.RED)));
        assertEquals(1, calls.of(() -> ShopArt.panel(calls, r, UiPalette.RAISED, UiPalette.CYAN)));
        assertEquals(2, calls.of(() -> ShopArt.badge(calls, ViewCanvas.FONT, r, "63", true)));
        assertEquals(2, calls.of(() -> ShopArt.chip(calls, ViewCanvas.FONT, Icon.COIN, "10", 0, 0, UiPalette.GOLD)));
        assertEquals(2, calls.of(() -> ShopArt.chip(calls, ViewCanvas.FONT, Icon.XP, "10", 0, 0, UiPalette.GREEN)));
        assertEquals(2, calls.of(() -> ShopArt.step(calls, ViewCanvas.FONT, r, 1)));
        assertEquals(2, calls.of(() -> ShopArt.head(calls, ViewCanvas.FONT, "Alex", 0, 0, 24)));
        assertEquals(2, calls.of(() -> ShopArt.button(calls, ViewCanvas.FONT, r, Icon.PIN, List.of("Show"), Look.QUIET, true)));
        assertEquals(0, calls.items);
    }

    @Test
    void itemsAreDrawnOnceEach() {
        Calls calls = new Calls();

        assertEquals(1, calls.of(() -> ShopArt.place(calls, ViewCanvas.FONT, new Rect(0, 0, 30, 30), steak(1), true)));
        assertEquals(2, calls.of(() -> ShopArt.place(calls, ViewCanvas.FONT, new Rect(0, 0, 30, 30), steak(1), false)));
        assertEquals(2, calls.items);
        assertEquals(0, calls.of(() -> ShopArt.heap(calls, ViewCanvas.FONT, blocks(6), new Rect(0, 0, 148, 62))));
        assertEquals(8, calls.items);
    }

    @Test
    void textScalesFromItsTopLeftCorner() {
        ShopArt.text(canvas, ViewCanvas.FONT, "x16", 40, 98, 2, UiPalette.TEXT);
        ShopArt.text(canvas, ViewCanvas.FONT, "20", 100, 54, 3, UiPalette.GOLD);

        assertEquals(new ViewCanvas.Text("x16", new Rect(40, 98, 36, 16), UiPalette.TEXT, 2, 0), canvas.text("x16"));
        assertEquals(new ViewCanvas.Text("20", new Rect(100, 54, 36, 24), UiPalette.GOLD, 3, 0), canvas.text("20"));
    }

    @Test
    void everythingFollowsThePoseOfTheScreen() {
        canvas.pose().pushPose();
        canvas.pose().translate(100, 50, 0);
        canvas.pose().scale(2, 2, 1);
        ShopArt.slot(canvas, ViewCanvas.FONT, new Rect(10, 10, 18, 18), steak(64), true);
        ShopArt.icon(canvas, ShopArt.Icon.PEN, 40, 10, 1, UiPalette.CYAN);
        ShopArt.text(canvas, ViewCanvas.FONT, "16", 60, 10, 3, UiPalette.TEXT);
        ShopArt.glow(canvas, 20, 20, 10, UiPalette.GOLD);
        ShopArt.icon(canvas, Icon.XP, 60, 40, 1, UiPalette.GREEN);
        canvas.pose().popPose();

        assertEquals(new Rect(122, 72, 32, 32), canvas.stacks.getFirst().area());
        assertTrue(canvas.fills(new Rect(122, 72, 32, 32), 0xA6000000 | UiPalette.BACKDROP & 0xFFFFFF));
        assertEquals(new Rect(132, 90, 24, 16), canvas.text("64").area());
        assertEquals(List.of(new Rect(180, 70, 18, 16)), canvas.icons(ShopArt.Icon.PEN));
        assertEquals(List.of(new Rect(220, 130, 16, 16)), canvas.icons(Icon.XP));
        assertEquals(new Rect(220, 70, 72, 48), canvas.text("16").area());
        assertEquals(6, canvas.text("16").scale());
        assertEquals(140, canvas.quads().getFirst().corners().getFirst().x());
        assertTrue(canvas.pose().clear());
    }

    @ParameterizedTest
    @CsvSource({"1.25, 1", "1.5, 2", "1.75, 2", "2, 2", "2.5, 3", "3, 3", "3.5, 4"})
    void everySlotBorderIsAsThickOnTheScreen(double scale, int line) throws Exception {
        Pixels screen = new Pixels(scale);
        screen.pose().translate(0.3F, 0.7F, 0);
        atGuiScale(scale, () -> {
            for (int i = 0; i < 27; i++) {
                ShopArt.slot(screen, ViewCanvas.FONT, new Rect(5 + i % 9 * 18, 3 + i / 9 * 18, 18, 18), steak(64), i % 2 == 0);
            }
        });

        int middle = (int) (12 * scale);
        List<Integer> across = new ArrayList<>(List.of(line));
        across.addAll(Collections.nCopies(8, 2 * line));
        across.add(line);
        assertEquals(across, screen.lines(UiPalette.BORDER, middle, true));
        assertEquals(List.of(line, 2 * line, 2 * line, line), screen.lines(UiPalette.BORDER, middle, false));
    }

    @ParameterizedTest
    @ValueSource(doubles = {1.25, 1.5, 1.75, 2.5, 3.5})
    void countStaysOffTheBorderAtAFractionalScale(double scale) throws Exception {
        for (int at = 0; at < 8; at++) {
            Pixels screen = new Pixels(scale);
            Rect r = new Rect(at, at, 18, 18);
            atGuiScale(scale, () -> ShopArt.slot(screen, ViewCanvas.FONT, r, steak(64), false));

            for (int y = screen.textTop; y < screen.textBottom; y++) {
                for (int x = screen.textLeft; x < screen.textRight; x++) {
                    assertEquals(UiPalette.BACKDROP, screen.colors[y][x], at + ": " + x + ", " + y);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"1.75, 2", "2, 2", "2.5, 3"})
    void everyOutlineIsAsThickOnTheScreen(double scale, int line) throws Exception {
        Rect[] places = new Rect[8];
        for (int at = 0; at < places.length; at++) {
            places[at] = new Rect(at, at, 31 + at, 23 + at);
        }
        for (Rect r : places) {
            List<Consumer<GuiGraphics>> parts = List.of(
                    g -> ShopArt.panel(g, r, UiPalette.BACKDROP, UiPalette.BORDER),
                    g -> ShopArt.outline(g, r, UiPalette.BORDER),
                    g -> ShopArt.button(g, ViewCanvas.FONT, r, null, List.of(), Look.QUIET, false));
            for (Consumer<GuiGraphics> part : parts) {
                Pixels screen = new Pixels(scale);
                atGuiScale(scale, () -> part.accept(screen));
                assertEquals(List.of(line, line), screen.lines(UiPalette.BORDER, (int) ((r.y() + 10.5) * scale), true), r.toString());
                assertEquals(List.of(line, line), screen.lines(UiPalette.BORDER, (int) ((r.x() + 10.5) * scale), false), r.toString());
            }
            Pixels screen = new Pixels(scale);
            atGuiScale(scale, () -> ShopArt.dashed(screen, r, UiPalette.BORDER));
            assertEquals(line, screen.lines(UiPalette.BORDER, (int) ((r.y() + 7.5) * scale), true).getFirst(), r.toString());
            assertEquals(line, screen.lines(UiPalette.BORDER, (int) ((r.x() + 7.5) * scale), false).getFirst(), r.toString());
        }
    }

    @Test
    void scaleIsTheFirstThatFits() {
        assertEquals(3, ShopArt.scaleFor(ViewCanvas.FONT, "16", 36, 3, 2, 1));
        assertEquals(2, ShopArt.scaleFor(ViewCanvas.FONT, "16", 35, 3, 2, 1));
        assertEquals(1.5F, ShopArt.scaleFor(ViewCanvas.FONT, "16", 18, 3, 2, 1.5F, 1));
        assertEquals(0, ShopArt.scaleFor(ViewCanvas.FONT, "16", 11, 3, 2, 1));
    }

    @Test
    void fittingNeverCutsAText() {
        List<String> labels = List.of("64 items = 4 purchases", "64 items", "64");

        assertEquals("64 items = 4 purchases", ShopArt.fitting(ViewCanvas.FONT, labels, 132));
        assertEquals("64 items", ShopArt.fitting(ViewCanvas.FONT, labels, 131));
        assertEquals("64", ShopArt.fitting(ViewCanvas.FONT, labels, 12));
        assertEquals("", ShopArt.fitting(ViewCanvas.FONT, labels, 11));
    }

    @ParameterizedTest
    @CsvSource({"0, OUT", "15, OUT", "16, LOW", "47, LOW", "48, GOOD", "64, GOOD", "Unlimited, GOOD"})
    void stockHasTheColorOfThePurchasesLeft(String stock, ShopFacts.Level level) {
        assertEquals(level, facts(DEAL + "Stock: " + stock).level());
        int color = switch (level) {
            case OUT -> UiPalette.RED;
            case LOW -> 0xFFF28C4B;
            case GOOD -> UiPalette.GREEN;
        };
        assertEquals(color, ShopArt.color(level));
    }

    @Test
    void factsOfAListing() {
        ShopFacts facts = facts(DEAL + "Stock: 70\nSold: 3\nFeatured until 2026-12-28 18:00 UTC");

        assertEquals("Steak", facts.name());
        assertEquals("20 coins", facts.terms().price());
        assertEquals(16, facts.terms().bundleSize());
        assertEquals(List.of(70L, 4L, 6L), List.of(facts.stock(), facts.purchases(), facts.rest()));
        assertEquals("3", facts.sold());
        assertTrue(facts.featured());
    }

    @Test
    void soldOutKeepsTheItemsThatAreTooFewForAPurchase() {
        ShopFacts facts = facts(DEAL + "Stock: 5\nSold out: 5 left, a purchase needs 16\nSold: 0");

        assertEquals(ShopFacts.Level.OUT, facts.level());
        assertEquals(List.of(5L, 0L, 5L), List.of(facts.stock(), facts.purchases(), facts.rest()));
        assertEquals("0", facts.sold());
    }

    @Test
    void olderServerSellsOneAtATimeAndItemLoreIsNotTheListing() {
        ShopFacts facts = facts("Featured\nStock: 900\nPrice: 3 coins each\nStock: 1\nSold: 9\nClick to manage");

        assertEquals(1, facts.terms().bundleSize());
        assertEquals(List.of(1L, 1L, 0L), List.of(facts.stock(), facts.purchases(), facts.rest()));
        assertEquals("9", facts.sold());
        assertFalse(facts.featured());
        assertTrue(facts("Price: 3 coins each\nStock: 1\nSold: 9\nFeatured").featured());
    }

    @Test
    void stockWithoutANumberIsUnknown() {
        ShopFacts facts = facts("Price: 3 coins each\nStock: Unlimited");

        assertEquals(List.of(-1L, -1L, 0L), List.of(facts.stock(), facts.purchases(), facts.rest()));
        assertEquals("", facts.sold());
        assertNull(facts("Click to view"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"20 coins|20|coins", "1,234,567.89 coins|1,234,567.89|coins", "3 gold bars|3|gold bars", "5 €|5|€",
            "$20.00|$20.00|''"})
    void priceIsSplitIntoANumberAndItsUnit(String price, String amount, String unit) {
        assertEquals(new ShopFacts.Money(amount, unit), ShopFacts.Money.of(price));
    }

    private static Map<Character, Integer> greyInks(int tint) {
        return COIN_LIGHT.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                ink -> FastColor.ARGB32.multiply(FastColor.ARGB32.color(255, ink.getValue(), ink.getValue(), ink.getValue()), tint)));
    }

    /** Every pixel of the coin, and nothing in its corners. */
    private void assertCoin(int left, int top, int scale, Map<Character, Integer> inks) {
        assertInks(left, top, scale, inks);
        for (int y = 0; y < 8 * scale; y++) {
            for (int x = 0; x < 8 * scale; x++) {
                if (COIN.get(y / scale).charAt(x / scale) == '.') {
                    assertEquals(0, colorAt(left + x, top + y), x + ", " + y);
                }
            }
        }
    }

    private void assertInks(int left, int top, int scale, Map<Character, Integer> inks) {
        for (int y = 0; y < 8 * scale; y++) {
            for (int x = 0; x < 8 * scale; x++) {
                char ink = COIN.get(y / scale).charAt(x / scale);
                if (ink != '.') {
                    assertEquals(inks.get(ink), colorAt(left + x, top + y), x + ", " + y);
                }
            }
        }
    }

    private int colorAt(int x, int y) {
        return canvas.fills.reversed().stream().filter(fill -> fill.area().contains(x, y)).mapToInt(ViewCanvas.Fill::color).findFirst().orElse(0);
    }

    private List<ViewCanvas.Quad> quads(int color) {
        return canvas.quads().stream().filter(quad -> quad.corners().getFirst().color() == color).toList();
    }

    /** The degrees that all parts of a ring in this color cover together. */
    private double sweep(int color) {
        return quads(color).stream().mapToDouble(quad -> {
            ViewCanvas.Vertex end = quad.corners().get(2);
            ViewCanvas.Vertex start = quad.corners().get(3);
            double chord = Math.hypot(end.x() - start.x(), end.y() - start.y());
            return Math.toDegrees(2 * Math.asin(chord / 2 / radius(quad)));
        }).sum();
    }

    /** From three corners on the edges, because the middle is not in the quad. */
    private static double radius(ViewCanvas.Quad quad) {
        List<ViewCanvas.Vertex> c = quad.corners();
        double width = Math.hypot(c.get(3).x() - c.get(0).x(), c.get(3).y() - c.get(0).y());
        double inner = Math.hypot(c.get(1).x() - c.get(0).x(), c.get(1).y() - c.get(0).y());
        double outer = Math.hypot(c.get(2).x() - c.get(3).x(), c.get(2).y() - c.get(3).y());
        return width * outer / (outer - inner);
    }

    private static float turn(ViewCanvas.Vertex a, ViewCanvas.Vertex b, ViewCanvas.Vertex c) {
        return (b.x() - a.x()) * (c.y() - a.y()) - (b.y() - a.y()) * (c.x() - a.x());
    }

    private static ItemStack steak(int count) {
        return new ItemStack(Items.COOKED_BEEF, count);
    }

    private static List<ItemStack> blocks(int count) {
        return Stream.of(Items.GRASS_BLOCK, Items.SAND, Items.SNOW_BLOCK, Items.PODZOL, Items.MYCELIUM, Items.RED_SAND, Items.STONE, Items.DIRT)
                .limit(count).map(ItemStack::new).collect(Collectors.toCollection(ArrayList::new));
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void during(Minecraft client, Runnable drawing) throws Exception {
        Field instance = field(Minecraft.class, "instance");
        Object before = instance.get(null);
        instance.set(null, client);
        try {
            drawing.run();
        } finally {
            instance.set(null, before);
        }
    }

    private static void atGuiScale(double scale, Runnable drawing) throws Exception {
        Field guiScale = field(Window.class, "guiScale");
        Window window = Minecraft.getInstance().getWindow();
        Object before = guiScale.get(window);
        guiScale.set(window, scale);
        try {
            drawing.run();
        } finally {
            guiScale.set(window, before);
        }
    }

    private static ShopFacts facts(String lore) {
        return ShopFacts.of(new MenuEntry(4, "§eSteak ", lore, MenuKind.Role.CARD));
    }

    /** Fills the pixels whose middle is inside, as the graphics card does. Items are left out. */
    private static final class Pixels extends GuiGraphics {
        private final int[][] colors;
        private final float scale;
        private int textLeft;
        private int textTop;
        private int textRight;
        private int textBottom;

        private Pixels(double scale) {
            this(scale, new int[300][700]);
        }

        private Pixels(double scale, int[][] colors) {
            super(Minecraft.getInstance(), new Corners((float) scale, colors));
            this.scale = (float) scale;
            this.colors = colors;
        }

        /** How long each stretch of this color is along one row or column. */
        List<Integer> lines(int color, int at, boolean across) {
            List<Integer> lines = new ArrayList<>();
            int length = 0;
            for (int i = 0; i < (across ? colors[0].length : colors.length); i++) {
                if ((across ? colors[at][i] : colors[i][at]) == color) {
                    length++;
                } else if (length > 0) {
                    lines.add(length);
                    length = 0;
                }
            }
            return lines;
        }

        @Override
        public void flush() {
        }

        @Override
        public int drawString(Font font, String text, float x, float y, int color, boolean shadow) {
            Vector3f from = pose().last().pose().transformPosition(x, y, 0, new Vector3f()).mul(scale);
            Vector3f to = pose().last().pose().transformPosition(x + font.width(text), y + 8, 0, new Vector3f()).mul(scale);
            textLeft = first(from.x);
            textTop = first(from.y);
            textRight = first(to.x);
            textBottom = first(to.y);
            return 0;
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
        }

        @Override
        public void renderItemDecorations(Font font, ItemStack stack, int x, int y, String count) {
        }

        private static int first(float edge) {
            return (int) Math.ceil(edge - 0.5F - 0.0005F);
        }
    }

    private static final class Corners extends MultiBufferSource.BufferSource {
        private final List<Vector3f> corners = new ArrayList<>();
        private final VertexConsumer consumer;

        private Corners(float scale, int[][] colors) {
            super(null, new LinkedHashMap<>());
            consumer = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(), new Class<?>[] {VertexConsumer.class},
                    (proxy, method, arguments) -> {
                        if (method.getName().equals("addVertex")) {
                            corners.add(((Matrix4f) arguments[0]).transformPosition((float) arguments[1], (float) arguments[2], 0, new Vector3f()).mul(scale));
                        } else if (corners.size() == 4) {
                            Vector3f from = corners.get(0).min(corners.get(2), new Vector3f());
                            Vector3f to = corners.get(0).max(corners.get(2), new Vector3f());
                            for (int y = Pixels.first(from.y); y < Pixels.first(to.y); y++) {
                                for (int x = Pixels.first(from.x); x < Pixels.first(to.x); x++) {
                                    colors[y][x] = (int) arguments[0];
                                }
                            }
                            corners.clear();
                        }
                        return proxy;
                    });
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return consumer;
        }
    }

    /** Counts draw calls as the game makes them: one for everything of one type until the next flush. */
    private static final class Calls extends GuiGraphics {
        private final Batches batches;
        private int items;
        private Rect face;
        private ResourceLocation texture;

        private Calls() {
            this(new Batches());
        }

        private Calls(Batches batches) {
            super(Minecraft.getInstance(), batches);
            this.batches = batches;
        }

        int of(Runnable drawing) {
            batches.calls = 0;
            drawing.run();
            assertNull(batches.open, "Not flushed");
            return batches.calls;
        }

        @Override
        public void flush() {
            batches.endBatch();
        }

        @Override
        public int drawString(Font font, String text, float x, float y, int color, boolean shadow) {
            if (!text.isEmpty()) {
                batches.endBatch();
                batches.calls++;
            }
            return 0;
        }

        @Override
        public void renderItem(ItemStack stack, int x, int y) {
            items++;
        }

        // Stops here, because the hat over the face needs a window.
        @Override
        public void blit(ResourceLocation location, int x, int y, int width, int height, float u, float v, int uWidth, int vHeight,
                int textureWidth, int textureHeight) {
            face = new Rect(x, y, width, height);
            texture = location;
            throw new FaceDrawn();
        }
    }

    private static final class Batches extends MultiBufferSource.BufferSource {
        private static final VertexConsumer NOWHERE = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[] {VertexConsumer.class}, (proxy, method, arguments) -> method.getReturnType() == VertexConsumer.class ? proxy : null);

        private RenderType open;
        private int calls;

        private Batches() {
            super(null, new LinkedHashMap<>());
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            if (open != type) {
                endBatch();
                open = type;
            }
            return NOWHERE;
        }

        @Override
        public void endBatch() {
            calls += open == null ? 0 : 1;
            open = null;
        }
    }

    private static final class FaceDrawn extends RuntimeException {
        private static final long serialVersionUID = 1;
    }

    private static final class Online extends Minecraft {
        private ClientPacketListener connection;

        private Online() {
            super(null);
        }

        @Override
        public ClientPacketListener getConnection() {
            return connection;
        }
    }

    /** Only Alex is online. */
    private static final class TabList extends ClientPacketListener {
        private static final ResourceLocation SKIN = ResourceLocation.withDefaultNamespace("skins/alex");

        private TabList() {
            super(null, null, null);
        }

        @Override
        public PlayerInfo getPlayerInfo(String name) {
            return !name.equals("Alex") ? null : new PlayerInfo(new GameProfile(new UUID(0, 1), name), false) {
                @Override
                public PlayerSkin getSkin() {
                    return new PlayerSkin(SKIN, null, null, null, PlayerSkin.Model.SLIM, true);
                }
            };
        }
    }
}
