package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.gui.Font;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantments;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class OfferTooltipTest {
    private static final String CLICK = "to pick this offer";

    @BeforeAll
    static void startClient() throws Exception {
        NativeMenuScreenTest.startClient();
    }

    @AfterAll
    static void stopClient() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @Test
    void aBundleSaysItsPriceStockAndSeller() {
        OfferTooltip.Card card = sale("Price: 320 coins for 16 items, 20 coins each\nPer purchase: 16 items\nStock: 128");

        assertEquals(List.of("Price=16 for 320 coins", "Each=20 coins", "In stock=128", "Seller=Jade's shop"), rows(card));
        assertTrue(card.rows().getFirst().coin());
        assertEquals("Jade", card.rows().getLast().head());
    }

    @Test
    void aShortStockSaysWhyNothingCanBeBought() {
        assertTrue(rows(sale("Price: 5 coins each\nPer purchase: 1 item\nStock: 0")).contains("Stock=Sold out"));
        assertTrue(rows(sale("Price: 40 coins for 8 items, 5 coins each\nPer purchase: 8 items\nStock: 3"))
                .contains("Stock=Only 3 left, needs 8"));
    }

    @Test
    void aBuyOrderSaysWhatItPaysAndWhatThePlayerHas() {
        OfferTooltip.Card card = OfferTooltip.order(0, "Iron Ingot", "12 coins", 40, 24, 7, "Alex", "to sell to this order");

        assertEquals(List.of("Pays=12 coins each", "Wanted=40", "You have=7", "Bought=24 of 64", "Buyer=Alex"), rows(card));
        assertEquals(List.of("Pays=5 coins each", "Wanted=3", "You have=0"),
                rows(OfferTooltip.order(0, "Bone", "5 coins", 3, 0, 0, "", "")));
    }

    @Test
    void onlyLinesAboutTheItemItselfStay() {
        ItemStack potion = new ItemStack(Items.POTION);
        potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.SWIFTNESS));
        potion.set(DataComponents.LORE, lore("Brewed at dawn", "minecraft:potion", "Hold Shift for details", "3 component(s)",
                "#c:drinks", "Better Mod", "A long story about the brewer ".repeat(6), "Price: 5 coins each", "Stock: 5",
                "Shop: Wares (Alex)", "Click to view"));

        List<String> effects = effects(new OfferTooltip.Card(0, "Potion", 4, List.of(), ""), potion, "Better Mod");

        assertEquals(List.of("Speed (03:00)", "+20% Speed", "Brewed at dawn"), effects);
    }

    @Test
    void enchantmentsStayAndAttackValuesDoNot() {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        OfferTooltip.Card card = new OfferTooltip.Card(0, "Diamond Sword", 0, List.of(), "");
        assertEquals(List.of(), effects(card, sword, "Minecraft"));

        sword.enchant(VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);

        assertEquals(List.of("Sharpness V"), effects(card, sword, "Minecraft"));
    }

    @Test
    void theWearBarIsOnlyThereForADamagedItem() {
        ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
        ViewCanvas whole = draw(card("Diamond Pickaxe"), pickaxe, 640, 360, ViewCanvas.FONT);
        pickaxe.setDamageValue(pickaxe.getMaxDamage() / 2);
        ViewCanvas worn = draw(card("Diamond Pickaxe"), pickaxe, 640, 360, ViewCanvas.FONT);
        int bar = 0xFF000000 | pickaxe.getBarColor();

        assertFalse(whole.fills.stream().anyMatch(fill -> fill.color() == bar));
        assertTrue(worn.fills.stream().anyMatch(fill -> fill.color() == bar && fill.area().width() == 35), "half a bar");
    }

    @Test
    void theTooltipStandsBesideItsCardAndNeverOnIt() {
        for (int[] screen : new int[][]{{960, 540}, {640, 360}, {427, 240}}) {
            for (int x = 0; x + 96 <= screen[0]; x += 37) {
                for (int y = 0; y + 50 <= screen[1]; y += 23) {
                    Rect card = new Rect(x, y, 96, 50);
                    Rect box = OfferTooltip.place(card, x + 48, 176, 190, screen[0], screen[1]);
                    Rect over = box.intersect(card);
                    assertTrue(over.width() == 0 || over.height() == 0, box + " covers " + card);
                    assertEquals(box, box.intersect(new Rect(0, 0, screen[0], screen[1])), "leaves the window");
                }
            }
        }
        assertEquals(new Rect(113, 40, 176, 150), OfferTooltip.place(new Rect(10, 40, 100, 50), 60, 176, 150, 640, 360));
        assertEquals(new Rect(321, 40, 176, 150), OfferTooltip.place(new Rect(500, 40, 100, 50), 550, 176, 150, 640, 360));
        assertEquals(new Rect(62, 63, 176, 150), OfferTooltip.place(new Rect(100, 10, 100, 50), 150, 176, 150, 300, 240));
    }

    @Test
    void longNamesAndManyEffectsStayReadableInsideTheSmallestScreen() {
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        book.set(DataComponents.LORE, new ItemLore(IntStream.range(0, 20)
                .<Component>mapToObj(line -> Component.literal("Stored thing number " + line)).toList()));
        OfferTooltip.Card card = OfferTooltip.sale(0, "Enchanted Netherite Chestplate of the Deep", terms(
                "Price: 1,234,567,890 coins for 64 items, 19,290,123 coins each\nPer purchase: 64 items\nStock: 128"),
                "The longest shop name a player could ever want", "Maximilian", "to pick this offer");

        for (Font font : ShopViewTest.REAL_FONTS) {
            ViewCanvas canvas = draw(card, book, 320, 240, font);
            canvas.assertInside(new Rect(0, 0, 320, 240));
            canvas.assertTextsApart();
            assertTrue(canvas.joined().contains("more, hold Shift"), canvas.joined());
            assertTrue(canvas.stacks.stream().allMatch(stack -> stack.z() >= OfferTooltip.Z), "over the menu");
        }
    }

    private static OfferTooltip.Card sale(String lore) {
        return OfferTooltip.sale(0, "Diamond", terms(lore), "Jade's shop", "Jade", CLICK);
    }

    private static OfferTooltip.Card card(String name) {
        return OfferTooltip.sale(0, name, terms("Price: 5 coins each\nStock: 5"), "Wares", "Alex", CLICK);
    }

    private static ShopTerms terms(String lore) {
        return ShopTerms.of(lore);
    }

    private static List<String> rows(OfferTooltip.Card card) {
        return card.rows().stream().map(row -> row.label() + "=" + row.value()).toList();
    }

    private static ItemLore lore(String... lines) {
        List<Component> text = new ArrayList<>();
        for (String line : lines) {
            text.add(Component.literal(line));
        }
        return new ItemLore(text);
    }

    private static List<String> effects(OfferTooltip.Card card, ItemStack stack, String mod) {
        return OfferTooltip.effects(card, stack, mod, ViewCanvas.FONT).stream().map(Component::getString).toList();
    }

    private static ViewCanvas draw(OfferTooltip.Card card, ItemStack stack, int width, int height, Font font) {
        ViewCanvas canvas = new ViewCanvas();
        OfferTooltip.draw(canvas, font, card, stack, "Minecraft", new Rect(width / 2 - 40, 60, 80, 50), width / 2, width, height);
        return canvas;
    }
}
