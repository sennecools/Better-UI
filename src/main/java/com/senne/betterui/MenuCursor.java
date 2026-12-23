package com.senne.betterui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.MouseHandler;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import org.jetbrains.annotations.Nullable;

// A server that closes one menu to open the next makes the client grab the mouse in between, which centers it.
final class MenuCursor {
    static final long MAX_AGE_MILLIS = 1000;

    private record Position(double x, double y, int windowWidth, int windowHeight, long savedAt) {
    }

    @Nullable
    private Position saved;
    private boolean restoring;

    void save(MouseHandler mouse, Window window, long now) {
        saved = new Position(mouse.xpos(), mouse.ypos(), window.getScreenWidth(), window.getScreenHeight(), now);
        restoring = false;
    }

    void forget() {
        saved = null;
        restoring = false;
    }

    void opening(MouseHandler mouse, Window window, long now, boolean menu) {
        restoring = menu && saved != null && mouse.isMouseGrabbed()
                && now - saved.savedAt() <= MAX_AGE_MILLIS
                && saved.windowWidth() == window.getScreenWidth() && saved.windowHeight() == window.getScreenHeight();
        if (!restoring) {
            saved = null;
        }
    }

    void opened(MouseHandler mouse, Window window) {
        if (restoring) {
            InputConstants.grabOrReleaseMouse(window.getWindow(), InputConstants.CURSOR_NORMAL, saved.x(), saved.y());
            // Moving the cursor does not reliably report the new position back.
            ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mouse, saved.x(), "xpos");
            ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mouse, saved.y(), "ypos");
        }
        forget();
    }
}
