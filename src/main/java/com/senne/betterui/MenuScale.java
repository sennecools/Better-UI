package com.senne.betterui;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Gives our screens their own scale while Minecraft works with them; the window holds the player's scale the rest of the time. */
public final class MenuScale {
    private static final int FULL_WIDTH = ModalShell.MAX_WIDTH + 2 * ModalShell.MARGIN;
    private static final int FULL_HEIGHT = ModalShell.MAX_HEIGHT + 2 * ModalShell.MARGIN;

    private static boolean active;
    private static double base;

    @FunctionalInterface
    public interface Pointed {
        void accept(int x, int y);
    }

    private MenuScale() {
    }

    /** Runs what Minecraft does with a screen at the scale of that screen; null is the player's own scale. */
    public static void run(@Nullable Screen screen, Runnable body) {
        boolean before = active;
        boolean ours = applies(screen);
        if (!before && !ours) {
            body.run();
            return;
        }
        enter(ours);
        try {
            body.run();
        } finally {
            enter(before);
        }
    }

    /** Same, plus the projection and the mouse. */
    public static void draw(Screen screen, GuiGraphics g, int mouseX, int mouseY, Pointed body) {
        Window window = Minecraft.getInstance().getWindow();
        double before = window.getGuiScale();
        run(screen, () -> {
            double scale = window.getGuiScale();
            if (scale == before) {
                body.accept(mouseX, mouseY);
                return;
            }
            // From the raw position, because the given one is already rounded at the other scale.
            MouseHandler mouse = Minecraft.getInstance().mouseHandler;
            int x = pointer(mouseX, mouse.xpos(), window.getGuiScaledWidth(), window.getScreenWidth());
            int y = pointer(mouseY, mouse.ypos(), window.getGuiScaledHeight(), window.getScreenHeight());
            project(g, (float) (scale / before), () -> body.accept(x, y));
        });
    }

    /** Same as run, and passes the size the screen has to be laid out in. */
    public static void layout(Screen screen, int width, int height, Pointed body) {
        Window window = Minecraft.getInstance().getWindow();
        double before = window.getGuiScale();
        run(screen, () -> {
            if (window.getGuiScale() == before) {
                body.accept(width, height);
            } else {
                body.accept(window.getGuiScaledWidth(), window.getGuiScaledHeight());
            }
        });
    }

    static double of(int framebufferWidth, int framebufferHeight, double playerScale) {
        double room = Math.min((double) framebufferWidth / FULL_WIDTH, (double) framebufferHeight / FULL_HEIGHT);
        // Quarter steps blur pixel art, so only where a half step would shrink the menu by about 15% or more.
        int steps = room < 2 ? 4 : 2;
        return Math.min(playerScale, Math.max(1, Math.floor(steps * room) / steps));
    }

    /** Whether this screen gets our scale. */
    public static boolean applies(@Nullable Screen screen) {
        return ClientUi.isOurs(screen) || screen instanceof UpdateScreen;
    }

    private static void enter(boolean ours) {
        Window window = Minecraft.getInstance().getWindow();
        // Outside our scope the window holds the player's scale, also after a resize halfway.
        if (!active) {
            base = window.getGuiScale();
        }
        active = ours;
        window.setGuiScale(ours ? of(window.getWidth(), window.getHeight(), base) : base);
    }

    private static int pointer(int given, double position, int scaledSize, int screenSize) {
        // NeoForge passes this value to a layer that the mouse is not over.
        return given == Integer.MAX_VALUE ? given : (int) (position * (double) scaledSize / (double) screenSize);
    }

    private static void project(GuiGraphics g, float ratio, Runnable body) {
        g.flush();
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f(projection).scale(ratio, ratio, 1), sorting);
        try {
            body.run();
            g.flush();
        } finally {
            RenderSystem.setProjectionMatrix(projection, sorting);
        }
    }
}
