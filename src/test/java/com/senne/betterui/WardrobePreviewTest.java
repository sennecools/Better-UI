package com.senne.betterui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.client.StringSplitter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WardrobePreviewTest {
    private static final String PLAYER = "Alex";
    private static final int TITLE = WardrobeModel.TITLE;
    private static final int BADGE = WardrobeModel.BADGE;
    private static final int GRADIENT = WardrobeModel.NAME_GRADIENT;
    private static final int TRAIL = 3;
    private static final int NONE = -1;

    private final Map<Integer, ItemStack> stacks = new HashMap<>();
    private final List<MenuEntry> entries = new ArrayList<>();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void clear() {
        stacks.clear();
        entries.clear();
    }

    @Test
    void hoveredTitleKeepsItsGradientInFrontOfTheName() {
        tabs(TITLE);
        put(9, "Legend", gradient("Hi", 0xFF55FF, 0x5555FF), "Owned - click to equip");

        assertEquals(List.of("H#FF55FF", "i#5555FF", " ", PLAYER), spans(9));
    }

    @Test
    void hoveredBadgeStandsInFrontOfTheName() {
        tabs(BADGE);
        put(9, "Spark", gradient("✦", 0xFFFF55), "Price: $5", "Click to buy");

        assertEquals(List.of("✦#FFFF55", " ", PLAYER), spans(9));
    }

    @Test
    void previewedBadgeTakesTheRoomOfItsIcon() {
        tabs(BADGE);
        put(9, "Spark", gradient("✦", 0xFFFF55), "Price: $5", "Click to buy");
        WardrobeModel model = new WardrobeModel();
        model.update(entries, WardrobeModel.category(entries, stacks::get), "");
        model.preview(9);

        assertTrue(NameBadges.badged(model.nameplate(entries, stacks::get, "", PLAYER)));
    }

    @Test
    void hoveredGradientIsTheNameItself() {
        tabs(GRADIENT);
        put(9, "Ocean", gradient("Al", 0x2193B0, 0x6DD5ED), "Requires level 15");

        assertEquals(List.of("A#2193B0", "l#6DD5ED"), spans(9));
    }

    @Test
    void equippedCosmeticShowsUntilAnotherIsPointedAt() {
        tabs(BADGE);
        put(9, "Spark", gradient("✦", 0xFFFF55), "Owned - click to equip");
        put(10, "Crown", gradient("♛", 0xFFD700), "Equipped - click to unequip");

        assertEquals(List.of("♛#FFD700", " ", PLAYER), spans(NONE));
        assertEquals(List.of("♛#FFD700", " ", PLAYER), spans(TITLE));
        assertEquals(List.of("✦#FFFF55", " ", PLAYER), spans(9));
    }

    @Test
    void bareNameShowsWhenNothingIsPointedAtOrEquipped() {
        tabs(TITLE);
        put(9, "Legend", gradient("Hi", 0xFF55FF), "Not for sale");

        assertEquals(List.of(PLAYER), spans(NONE));
    }

    @Test
    void rankStandsInFrontOfTheTitleOrBadge() {
        for (int tab : List.of(TITLE, BADGE)) {
            clear();
            tabs(tab);
            put(9, "Legend", gradient("Hi", 0xFF55FF, 0x5555FF), "Owned - click to equip");
            put(10, "Crown", gradient("♛", 0xFFD700), "Equipped - click to unequip");

            assertEquals(List.of("[Patreon] light_purple", "H#FF55FF", "i#5555FF", " ", PLAYER),
                    spans(9, "&d[Patreon] &r"));
            assertEquals(List.of("[Patreon] light_purple", "♛#FFD700", " ", PLAYER), spans(NONE, "&d[Patreon] &r"));
        }
    }

    @Test
    void rankStandsInFrontOfTheNameGradient() {
        tabs(GRADIENT);
        put(9, "Ocean", gradient("Al", 0x2193B0, 0x6DD5ED), "Requires level 15");

        assertEquals(List.of("[Admin] red", "A#2193B0", "l#6DD5ED"), spans(9, "&c[Admin] &r"));
        assertEquals(List.of("[Admin] red", PLAYER), spans(NONE, "&c[Admin] &r"));
    }

    @Test
    void nameContinuesInTheLastColourOfTheRank() {
        tabs(TITLE);

        assertEquals(List.of(PLAYER + "gray"), spans(NONE, "&7"));
        assertEquals(List.of("[VIP] gold", PLAYER + "white"), spans(NONE, "§6[VIP] §f"));

        clear();
        tabs(BADGE);
        put(9, "Crown", gradient("♛", 0xFFD700), "Equipped - click to unequip");
        assertEquals(List.of("♛#FFD700", " ", PLAYER + "gray"), spans(NONE, "&7"));
        assertEquals(List.of("[VIP] gold", "♛#FFD700", " ", PLAYER + "white"), spans(NONE, "§6[VIP] §f"));
    }

    @Test
    void gradientRankIsColouredInFrontOfTheName() {
        String rank = "<gradient:#000000:#646464>VIP</gradient> ";
        tabs(TITLE);
        assertEquals(List.of("V#000000", "I#323232", "P#646464", " " + PLAYER + "#646464"), spans(NONE, rank));

        clear();
        tabs(GRADIENT);
        put(9, "Ocean", gradient("Al", 0x2193B0, 0x6DD5ED), "Requires level 15");
        assertEquals(List.of("V#000000", "I#323232", "P#646464", " #646464", "A#2193B0", "l#6DD5ED"), spans(9, rank));
    }

    @Test
    void rankColoursFollowTheTabListFormats() {
        assertEquals(List.of("A#12ABEF"), spans(ColoredText.parse("&#12abefA")));
        assertEquals(List.of("A#12ABEF"), spans(ColoredText.parse("<#12abef>A")));
        assertEquals(List.of("A#12ABEF"), spans(ColoredText.parse("§x§1§2§a§b§e§fA")));
        assertEquals(List.of("a#000000", "b#808080", "c#FFFFFF", "d#FFFFFF"),
                spans(ColoredText.parse("<gradient:#000000:#FFFFFF>abc</gradient>d")));
        assertEquals(List.of("a#FF0000", "b#00FF00", "c#0000FF"),
                spans(ColoredText.parse("<gradient:#FF0000:#00FF00:#0000FF>abc</gradient>")));
        assertEquals(List.of("a#FF0000", "b#0000FF", "c"), spans(ColoredText.parse("<#FF0000>ab</#0000FF>&rc")));
        assertEquals(List.of("Tom & <3"), spans(ColoredText.parse("Tom & <3")));
    }

    @Test
    void rankKeepsItsFormattingInsideAGradient() {
        List<Boolean> bold = new ArrayList<>();
        ColoredText.parse("<gradient:#FF0000:#0000FF>&la✦</gradient>&ab").visit((style, part) -> {
            bold.add(style.isBold());
            return Optional.empty();
        }, Style.EMPTY);

        assertEquals(List.of(true, true, false), bold);
    }

    @Test
    void otherTabsLeaveTheNameUnstyled() {
        tabs(TRAIL);
        put(9, "Flames", gradient("Particle: minecraft:flame", 0xAAAAAA), "Equipped - click to unequip");

        assertEquals(List.of(PLAYER), spans(9));
        assertEquals(List.of("[VIP] gold", PLAYER), spans(9, "&6[VIP] &r"));
    }

    @Test
    void longPreviewsAreCutWithTheirColours() {
        StringSplitter splitter = new StringSplitter((codePoint, style) -> 6);
        Component line = gradient("abcdefgh", 0xFF0000);

        assertEquals(line, WardrobePreview.fit(splitter, line, 48));
        FormattedText cut = WardrobePreview.fit(splitter, line, 47);
        assertEquals("abcd...", cut.getString());
        assertEquals("a#FF0000", spans(cut).getFirst());
        assertEquals("...", WardrobePreview.fit(splitter, line, 1).getString());
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 427, 640, 776, 777, 1200})
    void stageLinesUpWithTheMenuContentAndHoldsTheCutName(int width) {
        HubLayout.Rect content = ModalShell.of(width, 400).content();
        HubLayout.Rect stage = DressLayout.of(content, false, false, 9, 4).stage();
        StringSplitter splitter = new StringSplitter((codePoint, style) -> 6);
        FormattedText shown = WardrobePreview.fit(splitter, gradient("Legend ".repeat(20), 0xFF55FF), stage.width());

        assertEquals(content.x(), stage.x());
        assertEquals(content.y(), stage.y());
        assertEquals(content.height(), stage.height());
        assertTrue(shown.getString().startsWith("Legend"));
        assertTrue(shown.getString().endsWith("..."));
        assertTrue(splitter.stringWidth(shown) <= stage.width());
    }

    private void tabs(int selected) {
        List<String> names = List.of("Title", "Badge", "Name gradient", "Trail");
        for (int slot = 0; slot < names.size(); slot++) {
            ItemStack stack = new ItemStack(Items.PAPER);
            if (slot == selected) {
                stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }
            stacks.put(slot, stack);
            entries.add(new MenuEntry(slot, names.get(slot), "", MenuKind.Role.SIDEBAR));
        }
    }

    // Better-Leveling wraps every lore line in a non-italic parent and starts with the preview.
    private void put(int slot, String name, Component preview, String... status) {
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty().withStyle(style -> style.withItalic(false)).append(preview));
        for (String line : status) {
            lore.add(Component.literal(line));
        }
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.LORE, new ItemLore(lore));
        stacks.put(slot, stack);
        entries.add(new MenuEntry(slot, name, preview.getString() + "\n" + String.join("\n", status), MenuKind.Role.CARD));
    }

    private static Component gradient(String text, int... colors) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < text.length(); i++) {
            out.append(Component.literal(text.substring(i, i + 1)).withColor(colors[Math.min(i, colors.length - 1)]));
        }
        return out;
    }

    private List<String> spans(int hoveredSlot) {
        return spans(hoveredSlot, "");
    }

    private List<String> spans(int hoveredSlot, String rankPrefix) {
        WardrobeModel model = new WardrobeModel();
        model.update(entries, WardrobeModel.category(entries, stacks::get), "");
        model.preview(hoveredSlot);
        return spans(model.nameplate(entries, stacks::get, rankPrefix, PLAYER));
    }

    private static List<String> spans(FormattedText text) {
        List<String> spans = new ArrayList<>();
        text.visit((style, part) -> {
            spans.add(part + (style.getColor() == null ? "" : style.getColor().serialize()));
            return Optional.empty();
        }, Style.EMPTY);
        return spans;
    }
}
