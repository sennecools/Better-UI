package com.senne.betterui;

import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// Cells carry a real container slot or a view-local id from FIRST_VIRTUAL up; the first cell under the pointer wins.
interface MenuView {
    int FIRST_VIRTUAL = 1000;

    MenuLayout arrange(HubLayout.Rect area, List<MenuEntry> entries, String query, int page);

    @Nullable
    HubLayout.Rect searchFrame();

    void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed);

    int press(int slot, int button, boolean shift);

    void reset();
}
