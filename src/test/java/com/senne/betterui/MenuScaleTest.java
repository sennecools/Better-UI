package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sun.misc.Unsafe;

class MenuScaleTest {
    private static final Matrix4f PROJECTION = new Matrix4f().setOrtho(0, 480, 270, 0, 1000, 21000);

    private Object originalMinecraft;
    private Object originalRenderThread;
    private Matrix4f originalProjection;
    private VertexSorting originalSorting;
    private Window window;
    private MouseHandler mouse;
    private Screen ours;
    private Screen foreign;

    @BeforeAll
    static void startGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void openWindow() throws Exception {
        originalMinecraft = field(Minecraft.class, "instance").get(null);
        originalRenderThread = field(RenderSystem.class, "renderThread").get(null);
        field(RenderSystem.class, "renderThread").set(null, Thread.currentThread());
        originalProjection = RenderSystem.getProjectionMatrix();
        originalSorting = RenderSystem.getVertexSorting();

        Minecraft minecraft = allocate(Minecraft.class);
        window = allocate(Window.class);
        mouse = allocate(MouseHandler.class);
        set(Minecraft.class, minecraft, "window", window);
        set(Minecraft.class, minecraft, "mouseHandler", mouse);
        field(Minecraft.class, "instance").set(null, minecraft);
        ours = allocate(NoticeScreen.class);
        foreign = new Screen(Component.empty()) {
        };
        framebuffer(1920, 1080);
        set(Window.class, window, "width", 1920);
        set(Window.class, window, "height", 1080);
        window.setGuiScale(4);
        RenderSystem.setProjectionMatrix(PROJECTION, VertexSorting.ORTHOGRAPHIC_Z);
    }

    @AfterEach
    void closeWindow() throws Exception {
        RenderSystem.setProjectionMatrix(originalProjection, originalSorting);
        field(RenderSystem.class, "renderThread").set(null, originalRenderThread);
        field(Minecraft.class, "instance").set(null, originalMinecraft);
    }

    @ParameterizedTest
    @CsvSource({
            "640, 400, 1, 1", "640, 480, 2, 1", "854, 480, 2, 1", "1280, 720, 3, 1.5", "1366, 768, 3, 1.75",
            "1920, 1080, 4, 2.5", "2560, 1440, 6, 3", "3840, 2160, 9, 5",
            "1391, 832, 4, 1.75", "1392, 832, 4, 2", "1739, 1039, 4, 2", "1740, 1040, 4, 2.5", "2436, 1456, 6, 3.5",
            "2560, 1440, 2, 2", "2560, 1440, 3, 3",
            "1920, 1080, 1, 1", "1920, 1080, 2, 2", "1920, 1080, 3, 2.5", "870, 520, 4, 1.25", "1, 1, 1, 1"
    })
    void theWholePanelFits(int width, int height, double player, double expected) {
        assertEquals(expected, MenuScale.of(width, height, player));
    }

    @Test
    void theWindowHoldsOurScaleOnlyInside() {
        MenuScale.run(ours, () -> assertWindow(2.5, 768, 432));
        assertWindow(4, 480, 270);
    }

    @Test
    void theUpdateScreenIsOurs() throws Exception {
        MenuScale.run(allocate(UpdateScreen.class), () -> assertWindow(2.5, 768, 432));
    }

    @Test
    void otherScreensAreLeftAlone() throws Exception {
        field(Minecraft.class, "instance").set(null, null);
        List<String> ran = new ArrayList<>();
        MenuScale.run(foreign, () -> ran.add("foreign"));
        MenuScale.run(null, () -> ran.add("none"));
        assertEquals(List.of("foreign", "none"), ran);
    }

    @Test
    void nestedScreensEachGetTheirOwnScale() {
        MenuScale.run(ours, () -> {
            MenuScale.run(foreign, () -> {
                assertWindow(4, 480, 270);
                MenuScale.run(ours, () -> assertWindow(2.5, 768, 432));
                assertWindow(4, 480, 270);
            });
            assertWindow(2.5, 768, 432);
            MenuScale.run(ours, () -> assertWindow(2.5, 768, 432));
            assertWindow(2.5, 768, 432);
        });
        assertWindow(4, 480, 270);
    }

    @Test
    void aResizeInsideOurScopeSticks() {
        MenuScale.run(ours, () -> {
            MenuScale.run(null, () -> {
                framebuffer(1280, 720);
                window.setGuiScale(3);
                MenuScale.layout(ours, window.getGuiScaledWidth(), window.getGuiScaledHeight(), (width, height) -> {
                    assertEquals(List.of(854, 480), List.of(width, height));
                    assertWindow(1.5, 854, 480);
                });
                assertWindow(3, 427, 240);
            });
            assertWindow(1.5, 854, 480);
        });
        assertWindow(3, 427, 240);
    }

    @Test
    void aResizeInsideANestedForeignScreenSticks() {
        MenuScale.run(ours, () -> {
            MenuScale.run(foreign, () -> MenuScale.run(null, () -> window.setGuiScale(2)));
            assertWindow(2, 960, 540);
        });
        assertWindow(2, 960, 540);
    }

    @Test
    void aScaleSetByAnotherModInsideOurScopeDoesNotLeak() {
        MenuScale.run(ours, () -> window.setGuiScale(1));
        assertWindow(4, 480, 270);
    }

    // Minecraft.setScreen runs inside run(null), and FancyMenu sets the scale of the next screen in there.
    @Test
    void theScaleAnotherModGivesTheNextScreenStays() {
        MenuScale.run(ours, () -> {
            MenuScale.run(null, () -> {
                assertWindow(4, 480, 270);
                window.setGuiScale(2);
                assertEquals(List.of(960, 540), layout(foreign, 960, 540));
            });
            assertWindow(2, 960, 540);
        });
        assertWindow(2, 960, 540);
    }

    @Test
    void ourNextScreenGetsOurScaleAndLeavesThePlayersScale() {
        window.setGuiScale(2);
        MenuScale.run(ours, () -> {
            MenuScale.run(null, () -> {
                window.setGuiScale(4);
                assertEquals(List.of(768, 432), layout(ours, 480, 270));
                assertWindow(4, 480, 270);
            });
            assertWindow(2.5, 768, 432);
        });
        assertWindow(4, 480, 270);
    }

    @Test
    void anErrorWhileOpeningKeepsTheScopesInOrder() {
        IllegalStateException error = new IllegalStateException();
        MenuScale.run(ours, () -> {
            assertThrows(IllegalStateException.class, () -> MenuScale.run(null, () -> {
                window.setGuiScale(2);
                throw error;
            }));
            assertWindow(2, 960, 540);
        });
        assertWindow(2, 960, 540);
        MenuScale.run(foreign, () -> assertWindow(2, 960, 540));
    }

    @Test
    void anErrorRestoresTheScaleAndTheProjection() {
        IllegalStateException error = new IllegalStateException();
        Canvas canvas = new Canvas();
        assertSame(error, assertThrows(IllegalStateException.class, () -> MenuScale.draw(ours, canvas, 0, 0, (x, y) -> {
            MenuScale.run(foreign, () -> {
                throw error;
            });
        })));
        assertWindow(4, 480, 270);
        assertProjection(PROJECTION);
        MenuScale.run(foreign, () -> assertWindow(4, 480, 270));
    }

    @Test
    void layoutPassesTheSizeThatBelongsToTheScreen() {
        assertEquals(List.of(768, 432), layout(ours, 480, 270));
        assertEquals(List.of(480, 270), layout(foreign, 480, 270));
        MenuScale.run(ours, () -> {
            assertEquals(List.of(480, 270), layout(foreign, 768, 432));
            assertEquals(List.of(768, 432), layout(ours, 768, 432));
        });
    }

    @Test
    void layoutKeepsTheGivenSizeWhenTheScaleStays() {
        window.setGuiScale(2);
        assertEquals(List.of(700, 300), layout(ours, 700, 300));
        assertEquals(List.of(700, 300), layout(foreign, 700, 300));
    }

    @Test
    void theMouseComesFromItsRawPosition() throws Exception {
        point(1919.6, 1079.6);
        assertEquals(List.of(767, 431), draw(ours, 479, 269));
        point(1003, 601);
        assertEquals(List.of(401, 240), draw(ours, 250, 150));
        assertEquals(List.of(250, 150), draw(foreign, 250, 150));
    }

    @Test
    void theMouseFollowsTheWindowAndNotTheFramebuffer() throws Exception {
        set(Window.class, window, "width", 960);
        set(Window.class, window, "height", 540);
        point(480, 270);
        assertEquals(List.of(384, 216), draw(ours, 240, 135));
    }

    @Test
    void aLayerWithoutTheMouseStaysWithoutIt() throws Exception {
        point(1000, 600);
        int none = Integer.MAX_VALUE;
        assertEquals(List.of(none, none), draw(ours, none, none));
        assertEquals(List.of(none, none), draw(foreign, none, none));
    }

    @Test
    void drawingLandsOnTheSamePixelsAsTheMouse() throws Exception {
        point(1000, 600);
        Canvas canvas = new Canvas();
        MenuScale.draw(ours, canvas, 250, 150, (x, y) -> {
            Vector3f corner = RenderSystem.getProjectionMatrix().transformPosition(new Vector3f(768, 432, -11000));
            assertEquals(1, corner.x, 1e-5);
            assertEquals(-1, corner.y, 1e-5);
            assertEquals(PROJECTION.transformPosition(new Vector3f(0, 0, -11000)).z, corner.z, 1e-5);
            assertSame(VertexSorting.ORTHOGRAPHIC_Z, RenderSystem.getVertexSorting());
        });
        assertProjection(PROJECTION);
        assertEquals(List.of(PROJECTION, new Matrix4f(PROJECTION).scale(0.625F, 0.625F, 1)), canvas.flushed);
    }

    @Test
    void aNestedDrawFollowsTheProjectionAroundIt() throws Exception {
        point(1000, 600);
        Matrix4f scaled = new Matrix4f(PROJECTION).scale(0.625F, 0.625F, 1);
        Canvas canvas = new Canvas();
        MenuScale.draw(ours, canvas, 250, 150, (x, y) -> {
            MenuScale.draw(ours, canvas, x, y, (sameX, sameY) -> {
                assertEquals(List.of(x, y), List.of(sameX, sameY));
                assertProjection(scaled);
            });
            MenuScale.draw(foreign, canvas, x, y, (otherX, otherY) -> {
                assertEquals(List.of(250, 150), List.of(otherX, otherY));
                assertProjection(PROJECTION);
            });
            assertProjection(scaled);
        });
        assertProjection(PROJECTION);
    }

    @Test
    void nothingIsFlushedWhenTheScaleStays() {
        Canvas canvas = new Canvas();
        MenuScale.draw(foreign, canvas, 1, 2, (x, y) -> assertProjection(PROJECTION));
        window.setGuiScale(2);
        MenuScale.draw(ours, canvas, 1, 2, (x, y) -> assertEquals(List.of(1, 2), List.of(x, y)));
        assertEquals(List.of(), canvas.flushed);
    }

    private List<Integer> layout(Screen screen, int width, int height) {
        List<Integer> passed = new ArrayList<>();
        MenuScale.layout(screen, width, height, (x, y) -> passed.addAll(List.of(x, y)));
        return passed;
    }

    private List<Integer> draw(Screen screen, int mouseX, int mouseY) {
        List<Integer> passed = new ArrayList<>();
        MenuScale.draw(screen, new Canvas(), mouseX, mouseY, (x, y) -> passed.addAll(List.of(x, y)));
        return passed;
    }

    private void assertWindow(double scale, int width, int height) {
        assertEquals(scale, window.getGuiScale());
        assertEquals(List.of(width, height), List.of(window.getGuiScaledWidth(), window.getGuiScaledHeight()));
    }

    private static void assertProjection(Matrix4f expected) {
        Matrix4f actual = RenderSystem.getProjectionMatrix();
        assertTrue(expected.equals(actual, 1e-6F), () -> "Expected:\n" + expected + "but was:\n" + actual);
    }

    private void framebuffer(int width, int height) {
        try {
            set(Window.class, window, "framebufferWidth", width);
            set(Window.class, window, "framebufferHeight", height);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void point(double x, double y) throws Exception {
        set(MouseHandler.class, mouse, "xpos", x);
        set(MouseHandler.class, mouse, "ypos", y);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        return type.cast(((Unsafe) field(Unsafe.class, "theUnsafe").get(null)).allocateInstance(type));
    }

    private static void set(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
        field(owner, name).set(target, value);
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** Remembers the projection each batch is drawn with. */
    private static final class Canvas extends GuiGraphics {
        private final List<Matrix4f> flushed = new ArrayList<>();

        private Canvas() {
            super(Minecraft.getInstance(), null);
        }

        @Override
        public void flush() {
            flushed.add(new Matrix4f(RenderSystem.getProjectionMatrix()));
        }
    }
}
