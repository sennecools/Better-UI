package com.senne.betterui;

import java.util.List;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettlementButtonTest {
    @BeforeAll
    static void startGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest(name = "{0}: {3}")
    @CsvSource({
            "Confirm purchase, 3, 11, Shift-click to buy, Confirm",
            "Confirm sale, 3, 11, Shift-click to sell, Confirm",
            "Buy a slot?, 3, 11, Shift-click to buy a slot, Confirm",
            "Feature listing?, 3, 11, Shift-click to feature listing, Confirm",
            "Cancel buy order?, 3, 11, Shift-click to cancel buy order, Confirm",
            "Remove listing?, 3, 11, Shift-click to remove listing, Confirm",
            "Accept request?, 3, 11, Shift-click to accept, Confirm",
            "Sell an item, 6, 49, Shift-click to list for sale, List for sale",
            "New buy order, 4, 31, Shift-click to place buy order: 16 items for 80 coins, Place buy order",
            "Confirm purchase, 3, 11, Shift-click to buy 32 items for 40 coins, Confirm",
            "Confirm trade, 6, 49, Shift-click to trade, Confirm"
    })
    void markedButtonReadsLikeAnOrdinaryOne(String title, int rows, int slot, String instruction, String label) {
        ItemStack marked = button("Shift-click", instruction, "Balance: 500 coins", "Tax: 2 coins");
        ItemStack before = marked.copy();
        SettlementButton button = SettlementButton.find(title, rows, slot, marked);
        assertNotNull(button);

        ItemStack shown = button.unmarked(marked);
        assertEquals(label, shown.getHoverName().getString());
        assertEquals(List.of("Balance: 500 coins", "Tax: 2 coins"), lore(shown));
        assertTrue(shown.is(Items.LIME_CONCRETE));
        assertTrue(ItemStack.matches(before, marked), "the item in the menu keeps its marker");
    }

    @Test
    void shownNameKeepsTheStyleOfTheServer() {
        ItemStack marked = button("Shift-click", "Shift-click to buy");
        Component name = SettlementButton.find("Confirm purchase", 3, 11, marked).unmarked(marked).getHoverName();
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GREEN), name.getStyle().getColor());
        assertFalse(name.getStyle().isItalic());
    }

    @ParameterizedTest(name = "{0}, {1} rows, slot {2}: {3} / {4}")
    @CsvSource({
            // Buttons of older servers, disabled buttons and buttons that settle nothing.
            "Confirm purchase, 3, 11, Confirm, ''",
            "Confirm purchase, 3, 11, Processing..., ''",
            "Remove listing?, 3, 11, Confirm, ''",
            "Sell an item, 6, 49, List for sale, Choose an item in your inventory",
            "New buy order, 4, 31, Place buy order, Held in escrow: 80 coins",
            // Half a marker, or the marker of another action.
            "Confirm purchase, 3, 11, Shift-click, ''",
            "Confirm purchase, 3, 11, Shift-click, Total: 40 coins",
            "Confirm purchase, 3, 11, Confirm, Shift-click to buy",
            "Confirm purchase, 3, 11, shift-click, Shift-click to buy",
            "Confirm purchase, 3, 11, Shift-click, Shift-click to sell",
            "Confirm sale, 3, 11, Shift-click, Shift-click to buy",
            // Another slot, layout or menu.
            "Confirm purchase, 3, 15, Shift-click, Shift-click to buy",
            "Confirm purchase, 3, 13, Shift-click, Shift-click to buy",
            "Confirm purchase, 4, 11, Shift-click, Shift-click to buy",
            "Sell an item, 4, 31, Shift-click, Shift-click to list for sale",
            "Sell an item, 6, 45, Shift-click, Shift-click to list for sale",
            "New buy order, 4, 27, Shift-click, Shift-click to place buy order",
            "Edit admin listing, 5, 40, Shift-click, Shift-click to list for sale",
            "Accept Coinflip?, 3, 11, Shift-click, Shift-click to buy",
            "Marketplace, 6, 49, Shift-click, Shift-click to list for sale",
            // The blocked and waiting states of a trade, and its other buttons.
            "Confirm trade, 6, 49, Read it first, ''",
            "Confirm trade, 6, 49, Waiting for Jade, ''",
            "Confirm trade, 6, 49, Shift-click, Shift-click to buy",
            "Confirm trade, 6, 48, Shift-click, Shift-click to trade",
            "Confirm trade, 6, 50, Shift-click, Shift-click to trade",
            "Confirm trade, 3, 11, Shift-click, Shift-click to trade",
            "Trade, 6, 49, Shift-click, Shift-click to trade"
    })
    void everyOtherItemIsLeftAlone(String title, int rows, int slot, String name, String instruction) {
        ItemStack stack = instruction.isEmpty() ? button(name) : button(name, instruction);
        assertNull(SettlementButton.find(title, rows, slot, stack));
    }

    @Test
    void instructionFurtherDownIsNotAMarker() {
        assertNull(SettlementButton.find("Confirm purchase", 3, 11, button("Shift-click", "Total: 40 coins", "Shift-click to buy")));
        assertNull(SettlementButton.find("Confirm purchase", 3, 11, ItemStack.EMPTY));
    }

    // Built like the server's own buttons, which wrap every text in an upright parent.
    private static ItemStack button(String name, String... lore) {
        ItemStack stack = new ItemStack(Items.LIME_CONCRETE);
        stack.set(DataComponents.CUSTOM_NAME, wrapped(name, ChatFormatting.GREEN));
        stack.set(DataComponents.LORE, new ItemLore(Stream.of(lore).map(line -> wrapped(line, ChatFormatting.GRAY)).toList()));
        return stack;
    }

    private static Component wrapped(String text, ChatFormatting color) {
        return Component.empty().withStyle(style -> style.withItalic(false)).append(Component.literal(text).withStyle(color));
    }

    private static List<String> lore(ItemStack stack) {
        return stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream().map(Component::getString).toList();
    }
}
