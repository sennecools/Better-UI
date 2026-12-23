package com.senne.betterui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.world.inventory.AnvilMenu;
import org.jetbrains.annotations.Nullable;

// Passes the text of a menu's own search bar to the anvil prompt behind the server's search item.
final class ServerSearch {
    static final int TIMEOUT_TICKS = 40;
    // Better-RTP ignores clicks in the first four ticks of a menu, so one click is not enough.
    static final int CLICK_INTERVAL_TICKS = 5;

    private final String text;
    @Nullable
    private AnvilScreen prompt;
    private int ticks;

    ServerSearch(String text) {
        this.text = text;
    }

    boolean accept(AnvilScreen opened) {
        if (prompt != null) {
            return false;
        }
        prompt = opened;
        ticks = 0;
        TextPromptScreen.type(text);
        return true;
    }

    boolean tick(Minecraft minecraft) {
        if (prompt == null) {
            return ++ticks < TIMEOUT_TICKS;
        }
        AnvilMenu menu = prompt.getMenu();
        if (minecraft.player.containerMenu != menu) {
            return false;
        }
        if (!TextPromptScreen.error(menu).isEmpty() || ticks >= TIMEOUT_TICKS) {
            minecraft.setScreen(new TextPromptScreen(menu, prompt.getTitle(), text));
            return false;
        }
        if (ticks++ % CLICK_INTERVAL_TICKS == 0) {
            TextPromptScreen.confirm(menu);
        }
        return true;
    }
}
