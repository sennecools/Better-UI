package com.senne.betterui;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;

/** A shop button that settles money or items. The server marks it and only accepts a shift click; here a plain click is enough. */
record SettlementButton(String title, int rows, int slot, String action, String label) {
    private static final String MARKER = "Shift-click";
    private static final List<SettlementButton> ALL = List.of(
            confirm("Confirm purchase", "buy"),
            confirm("Confirm sale", "sell"),
            confirm("Buy a slot?", "buy a slot"),
            confirm("Feature listing?", "feature listing"),
            confirm("Cancel buy order?", "cancel buy order"),
            confirm("Remove listing?", "remove listing"),
            confirm("Accept request?", "accept"),
            new SettlementButton("Sell an item", 6, 49, "list for sale", "List for sale"),
            new SettlementButton("New buy order", 4, 31, "place buy order", "Place buy order"),
            new SettlementButton("Confirm trade", 6, 49, "trade", "Confirm"));

    private static SettlementButton confirm(String title, String action) {
        return new SettlementButton(title, 3, 11, action, "Confirm");
    }

    /** The button this item is, or null for every other item, such as the unmarked buttons of servers up to 2.1.0. */
    @Nullable
    static SettlementButton find(String title, int rows, int slot, ItemStack stack) {
        return ALL.stream()
                .filter(button -> button.slot == slot && button.rows == rows && button.title.equals(title) && button.marks(stack))
                .findFirst().orElse(null);
    }

    // An amount and a price can follow the action.
    private boolean marks(ItemStack stack) {
        List<Component> lore = lore(stack);
        return stack.getHoverName().getString().equals(MARKER)
                && !lore.isEmpty() && lore.getFirst().getString().startsWith(MARKER + " to " + action);
    }

    /** A copy to show, with the ordinary name and without the instruction. */
    ItemStack unmarked(ItemStack stack) {
        ItemStack shown = stack.copy();
        List<Component> lore = lore(stack);
        shown.set(DataComponents.CUSTOM_NAME,
                Component.literal(label).withStyle(stack.getHoverName().toFlatList().getFirst().getStyle()));
        shown.set(DataComponents.LORE, new ItemLore(List.copyOf(lore.subList(1, lore.size()))));
        return shown;
    }

    private static List<Component> lore(ItemStack stack) {
        return stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
    }
}
