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
    /** An answer of {@link #press}: do what Escape does. */
    int LEAVE = -2;

    MenuLayout arrange(HubLayout.Rect area, List<MenuEntry> entries, String query, int page);

    @Nullable
    HubLayout.Rect searchFrame();

    void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed);

    int press(int slot, int button, boolean shift);

    /** The mouse button that the server gets for the slot {@link #press} just answered; a view-local id can stand for a right click. */
    default int sentButton(int id, int button) {
        return button;
    }

    void reset();

    /** Whether the view draws its own title, so the menu leaves out the usual heading. */
    default boolean ownHeading() {
        return false;
    }

    /** Whether the view leaves room for the player's inventory itself, so it gets the whole area. */
    default boolean holdsInventory(HubLayout.Rect content) {
        return false;
    }

    /** Where the arranged view wants the inventory slots, or null for the usual place. */
    @Nullable
    default HubLayout.Rect inventory() {
        return null;
    }

    /** The container slot that opens the server's next or previous page, for when the last or first page shown here is reached; -1 is none. */
    default int serverPage(boolean next) {
        return -1;
    }

    /** Whether the tooltip of this slot is {@link #describe}, because the item behind it does not say what the view shows. */
    default boolean ownTooltip(int slot) {
        return false;
    }

    /** The container slot whose own tooltip a cell shows; a view-local id without an item stays itself and shows {@link #describe}. */
    default int tooltipSlot(int id) {
        return id;
    }

    /** Whether the arrow keys stop at this cell. */
    default boolean focusable(int id) {
        return true;
    }

    /** The shop offer behind a cell, drawn as its own tooltip unless Shift asks for the item's. */
    @Nullable
    default OfferTooltip.Card offerCard(int id, IntFunction<ItemStack> stacks) {
        return null;
    }

    /** What the narrator says about a cell, also the tooltip of a view-local id. Empty keeps the usual label. */
    default List<String> describe(int id, IntFunction<ItemStack> stacks) {
        return List.of();
    }
}
