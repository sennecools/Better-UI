package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WardrobeModelTest {
    private static final String PLAYER = "Alex";
    private static final int TRAIL = 3;
    private static final String EQUIPPED = "Equipped - click to unequip";
    private static final String OWNED = "Owned - click to equip";
    private static final String BUY = "Click to buy";
    private static final String CONFIRM = "Click again to confirm";

    private final Map<Integer, MenuEntry> entries = new TreeMap<>();
    private final Map<Integer, ItemStack> stacks = new TreeMap<>();
    private final WardrobeModel model = new WardrobeModel();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void cosmeticsAreSortedByStateAndThenByServerSlot() {
        tab(WardrobeModel.TITLE);
        put(9, "Far", "Requires level 40");
        put(10, "Shop B", "Price: $5", BUY);
        put(11, "Mine B", OWNED);
        put(12, "Worn", EQUIPPED);
        put(13, "Shop A", "Price: $9", CONFIRM);
        put(44, "Mine A", OWNED);
        update("");

        assertEquals(List.of("Worn", "Mine B", "Mine A", "Shop B", "Shop A", "Far"), names());
        assertEquals(List.of(WardrobeModel.State.EQUIPPED, WardrobeModel.State.OWNED, WardrobeModel.State.OWNED,
                        WardrobeModel.State.BUYABLE, WardrobeModel.State.BUYABLE, WardrobeModel.State.LOCKED),
                model.items().stream().map(WardrobeModel.Item::state).toList());
    }

    @Test
    void sortingDoesNotDependOnTheOrderOfTheEntries() {
        put(9, "First", OWNED);
        put(10, "Second", OWNED);
        model.update(List.copyOf(entries.values()).reversed(), WardrobeModel.TITLE, "");

        assertEquals(List.of("First", "Second"), names());
    }

    @Test
    void tabsTogglesAndArrowsAreNotCosmetics() {
        tab(WardrobeModel.TITLE);
        put(9, "Legend", OWNED);
        arrow(45, "Page 1 / 3");
        put(48, "Level up effects: on", "Click to turn off");
        arrow(53, "Page 3 / 3");
        update("");

        assertEquals(List.of("Legend"), names());
        assertEquals(1, model.total());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Equipped - click to unequip                                              | EQUIPPED | ''  | Unequip             | false",
            "Owned - click to equip                                                   | OWNED    | ''  | Equip               | false",
            "Price: $1,500; Click to buy                                              | BUYABLE  | $1,500 | Buy · $1,500     | false",
            "Price: $1,500; Click again to confirm                                    | BUYABLE  | $1,500 | Confirm · $1,500 | true",
            "Price: $5; Unlocked by reaching level 20; Click to buy                   | BUYABLE  | $5  | Buy · $5            | false",
            "Price: $5; Requires level 15                                             | LOCKED   | $5  | Reach level 15      | false",
            "Price: $5; Unlocked by reaching level 20; Requires level 15              | LOCKED   | $5  | Reach level 15      | false",
            "Unlocked by reaching level 20                                            | LOCKED   | ''  | Unlocks at level 20 | false",
            "Price: $5; The economy is unavailable                                    | LOCKED   | $5  | Unavailable         | false",
            "Not for sale                                                             | LOCKED   | ''  | Not for sale        | false"
    })
    void theLastLoreLineDecidesStateAndAction(String status, WardrobeModel.State state, String price, String action,
            boolean confirmed) {
        put(9, "Legend", status.split("; "));
        update("");
        model.preview(9);

        assertEquals(new WardrobeModel.Item(entries.get(9), state, price, action, confirmed), model.selected());
        assertEquals(state != WardrobeModel.State.LOCKED, model.selected().enabled());
        assertEquals(state != WardrobeModel.State.LOCKED ? 9 : -1, model.actionSlot());
    }

    @Test
    void previewTextNeverCountsAsState() {
        entries.put(9, new MenuEntry(9, "Joker", "Equipped - not\nPrice: $5\nClick to buy", MenuKind.Role.CARD));
        entries.put(10, new MenuEntry(10, "Haggler", "Price: nothing\nPrice: $7\nClick to buy", MenuKind.Role.CARD));
        update("");

        assertEquals(List.of("Buy · $5", "Buy · $7"), model.items().stream().map(WardrobeModel.Item::action).toList());
    }

    @Test
    void unreadableCosmeticsAreLocked() {
        entries.put(9, new MenuEntry(9, "Blank", "", MenuKind.Role.CARD));
        update("");
        model.preview(9);

        assertEquals(WardrobeModel.State.LOCKED, model.selected().state());
        assertEquals(-1, model.actionSlot());
    }

    @Test
    void theQueryFiltersNamesAndLoreButNotTheCounts() {
        put(9, "Red Dragon", EQUIPPED);
        put(10, "Blue Dragon", OWNED);
        put(11, "Red Knight", "Requires level 15");

        update("  DRAGON red ");
        assertEquals(List.of("Red Dragon"), names());
        update("level 15");
        assertEquals(List.of("Red Knight"), names());
        update("wizard");
        assertEquals(List.of(), names());
        assertEquals(2, model.owned());
        assertEquals(3, model.total());
        update("");
        assertEquals(3, names().size());
    }

    @Test
    void nothingIsSelectedOrClickableAtFirst() {
        assertEquals(List.of(), model.items());
        assertNull(model.selected());
        assertEquals(-1, model.actionSlot());
    }

    @Test
    void onlyListedCosmeticsCanBeSelected() {
        tab(WardrobeModel.TITLE);
        put(9, "Legend", OWNED);
        put(10, "Knight", OWNED);
        update("legend");

        for (int slot : new int[]{-1, WardrobeModel.TITLE, 10, 11, 53}) {
            model.preview(9);
            model.preview(slot);
            assertNull(model.selected(), "slot " + slot);
            assertEquals(-1, model.actionSlot());
        }
    }

    @Test
    void theActionClicksTheServerSlotOfASortedCosmetic() {
        put(9, "Far", "Not for sale");
        put(30, "Worn", EQUIPPED);
        update("");
        model.preview(model.items().getFirst().entry().slot());

        assertEquals(30, model.actionSlot());
    }

    @Test
    void aPurchaseKeepsItsSelectionFromOfferToEquipped() {
        put(9, "Mine", OWNED);
        put(10, "Heart", "Price: $200", BUY);
        update("");
        model.preview(10);
        assertEquals("Buy · $200", model.selected().action());
        assertFalse(model.selected().confirmed());

        put(10, "Heart", "Price: $200", CONFIRM);
        update("");
        assertEquals("Confirm · $200", model.selected().action());
        assertTrue(model.selected().confirmed());

        put(10, "Heart", "Price: $200", BUY);
        update("");
        assertFalse(model.selected().confirmed());

        put(10, "Heart", OWNED);
        update("");
        assertEquals("Equip", model.selected().action());

        put(10, "Heart", EQUIPPED);
        update("");
        assertEquals("Unequip", model.selected().action());
        assertEquals(10, model.actionSlot());
        assertEquals("Heart", names().getFirst());
    }

    @Test
    void aSelectionThatBecomesLockedCanNoLongerBeClicked() {
        put(9, "Heart", "Price: $200", BUY);
        update("");
        model.preview(9);
        put(9, "Heart", "Price: $200", "The economy is unavailable");
        update("");

        assertEquals("Unavailable", model.selected().action());
        assertEquals(-1, model.actionSlot());
    }

    @Test
    void anotherCosmeticInTheSameSlotIsNotSelected() {
        put(9, "Heart", OWNED);
        update("");
        model.preview(9);
        put(9, "Sword", OWNED);
        update("");

        assertNull(model.selected());
        assertEquals(-1, model.actionSlot());
    }

    @Test
    void anotherCategoryClearsTheSelection() {
        put(9, "Ember", OWNED);
        update("");
        model.preview(9);
        model.update(List.copyOf(entries.values()), WardrobeModel.NAME_GRADIENT, "");

        assertNull(model.selected());
    }

    @Test
    void anotherPageClearsTheSelectionEvenForTheSameName() {
        put(9, "Ember", OWNED);
        arrow(53, "Page 2 / 3");
        update("");
        model.preview(9);
        update("");
        assertEquals(9, model.actionSlot());

        arrow(45, "Page 1 / 3");
        arrow(53, "Page 3 / 3");
        update("");
        assertNull(model.selected());
    }

    @Test
    void theSelectionOnlySurvivesAQueryItMatches() {
        put(9, "Red Dragon", OWNED);
        put(10, "Blue Dragon", OWNED);
        update("");
        model.preview(9);
        update("dragon");
        assertEquals(9, model.actionSlot());
        update("blue");
        assertNull(model.selected());
        update("");
        assertNull(model.selected());
    }

    @Test
    void theGlintingTabIsTheCategory() {
        assertEquals(-1, category());
        for (int tab = 0; tab <= 7; tab++) {
            tab(tab);
            assertEquals(tab, category());
        }
        tab(-1);
        put(9, "Worn", EQUIPPED);
        stacks.get(9).set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        assertEquals(-1, category());
    }

    @Test
    void thePreviewReplacesOnlyItsOwnPartOfTheEquippedName() {
        wear();

        open(WardrobeModel.TITLE);
        style(9, "Legend", "Legend", 0xFF55FF, EQUIPPED);
        style(10, "Knight", "Knight", 0x5555FF, "Requires level 15");
        update("");
        assertEquals(List.of("[VIP] gold", "✦#FFFF55", " ", "Legend#FF55FF", " ", "Alex#2193B0"), nameplate("&6[VIP] &r"));

        model.preview(10);
        assertEquals(List.of("[VIP] gold", "✦#FFFF55", " ", "Knight#5555FF", " ", "Alex#2193B0"), nameplate("&6[VIP] &r"));
        assertEquals(-1, model.actionSlot());

        model.preview(-1);
        assertEquals(List.of("✦#FFFF55", " ", "Legend#FF55FF", " ", "Alex#2193B0"), nameplate(""));
    }

    @Test
    void tabsThatDoNotStyleTheNameShowWhatIsEquipped() {
        wear();
        open(TRAIL);
        style(9, "Flames", "Particle: minecraft:flame", 0xAAAAAA, EQUIPPED);
        update("");
        model.preview(9);

        assertEquals(List.of("✦#FFFF55", " ", "Legend#FF55FF", " ", "Alex#2193B0"), nameplate(""));
        assertEquals(9, model.actionSlot());
    }

    @Test
    void aPreviewIsForgottenWhenItsTabIsLeft() {
        open(WardrobeModel.TITLE);
        style(9, "Knight", "Knight", 0x5555FF, OWNED);
        update("");
        model.preview(9);
        assertEquals(List.of("Knight#5555FF", " ", PLAYER), nameplate(""));

        open(WardrobeModel.BADGE);
        style(9, "Spark", "✦", 0xFFFF55, OWNED);
        update("");
        assertEquals(List.of(PLAYER), nameplate(""));
    }

    @Test
    void unequippingClearsThatPartOfTheName() {
        wear();
        open(WardrobeModel.BADGE);
        style(9, "Spark", "✦", 0xFFFF55, OWNED);
        update("");

        assertEquals(List.of("Legend#FF55FF", " ", "Alex#2193B0"), nameplate(""));
    }

    @Test
    void theEquippedCosmeticIsKeptAcrossPagesUntilSeenOtherwise() {
        open(WardrobeModel.TITLE);
        style(9, "Legend", "Legend", 0xFF55FF, EQUIPPED);
        arrow(53, "Page 2 / 2");
        update("");
        assertEquals(List.of("Legend#FF55FF", " ", PLAYER), nameplate(""));

        open(WardrobeModel.TITLE);
        style(9, "Knight", "Knight", 0x5555FF, OWNED);
        arrow(45, "Page 1 / 2");
        update("");
        assertEquals(List.of("Legend#FF55FF", " ", PLAYER), nameplate(""));

        open(WardrobeModel.TITLE);
        style(9, "Legend", "Legend", 0xFF55FF, OWNED);
        arrow(53, "Page 2 / 2");
        update("");
        assertEquals(List.of(PLAYER), nameplate(""));
    }

    @Test
    void theQueryDoesNotHideTheEquippedStyle() {
        open(WardrobeModel.TITLE);
        style(9, "Legend", "Legend", 0xFF55FF, EQUIPPED);
        update("knight");

        assertEquals(List.of("Legend#FF55FF", " ", PLAYER), nameplate(""));
    }

    @Test
    void theChatSampleShowsTheTriedOnPlateWithTheEquippedTextColor() {
        open(WardrobeModel.CHAT_COLOR);
        style(9, "Sky Text", "Good game, everyone", 0x9BD8FF, EQUIPPED);
        update("");
        nameplate("");

        open(WardrobeModel.NAME_PLATE);
        style(9, "Amethyst Plate", PLAYER, 0xFFFFFF, OWNED);
        stacks.get(9).set(DataComponents.LORE, new ItemLore(List.of(Component.literal(PLAYER + " ")
                .append(Component.literal("█").withColor(0x5A2FB0)).append(Component.literal("█").withColor(0xB48CFF)))));
        update("");
        model.preview(9);
        WardrobeModel.ChatSample sample = model.chatSample(List.copyOf(entries.values()), stacks::get, PLAYER);

        assertEquals(Optional.of(new NamePlates.Plate(0x5A2FB0, 0xB48CFF, PLAYER)), sample.plate());
        assertEquals(0x9BD8FF, sample.message().getSiblings().getFirst().getStyle().getColor().getValue());
    }

    private void wear() {
        open(WardrobeModel.TITLE);
        style(9, "Legend", "Legend", 0xFF55FF, EQUIPPED);
        update("");
        nameplate("");
        open(WardrobeModel.BADGE);
        style(9, "Spark", "✦", 0xFFFF55, EQUIPPED);
        update("");
        nameplate("");
        open(WardrobeModel.NAME_GRADIENT);
        style(9, "Ocean", PLAYER, 0x2193B0, EQUIPPED);
        update("");
        nameplate("");
    }

    private void open(int category) {
        entries.clear();
        stacks.clear();
        tab(category);
    }

    private void tab(int selected) {
        for (int slot : new int[]{0, 1, 2, 3, 4, 5, 6, 7, WardrobeModel.CHAT_COLOR, WardrobeModel.NAME_PLATE}) {
            ItemStack stack = new ItemStack(Items.PAPER);
            if (slot == selected) {
                stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }
            stacks.put(slot, stack);
            entries.put(slot, new MenuEntry(slot, "Tab " + slot, "", MenuKind.Role.SIDEBAR));
        }
    }

    private void arrow(int slot, String page) {
        entries.put(slot, new MenuEntry(slot, slot == 45 ? "Previous page" : "Next page", page, MenuKind.Role.CONTROL));
    }

    private void put(int slot, String name, String... status) {
        style(slot, name, name, 0xFFFFFF, status);
    }

    private void style(int slot, String name, String text, int color, String... status) {
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty().withStyle(style -> style.withItalic(false)).append(Component.literal(text).withColor(color)));
        for (String line : status) {
            lore.add(Component.literal(line));
        }
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.LORE, new ItemLore(lore));
        stacks.put(slot, stack);
        entries.put(slot, new MenuEntry(slot, name, text + "\n" + String.join("\n", status), MenuKind.Role.CARD));
    }

    private void update(String query) {
        model.update(List.copyOf(entries.values()), category(), query);
    }

    private int category() {
        return WardrobeModel.category(List.copyOf(entries.values()), stacks::get);
    }

    private List<String> names() {
        return model.items().stream().map(item -> item.entry().name()).toList();
    }

    private List<String> nameplate(String rankPrefix) {
        List<String> spans = new ArrayList<>();
        model.nameplate(List.copyOf(entries.values()), stacks::get, rankPrefix, PLAYER).visit((style, part) -> {
            spans.add(part + (style.getColor() == null ? "" : style.getColor().serialize()));
            return Optional.empty();
        }, Style.EMPTY);
        return spans;
    }
}
