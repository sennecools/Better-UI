package com.senne.betterui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.senne.betterui.HubLayout.Rect;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

/** The movement of the wardrobe cards. Only what is drawn inside the clip of the cards is recorded. */
class DressRoomMotionTest {
    private static final Rect FULL = new Rect(100, 50, 660, 350);
    private static final String EQUIPPED = "Equipped - click to unequip";
    private static final String OWNED = "Owned - click to equip";
    private static final int FRAME = 16;
    private static final int LIFT = 2;

    private final Map<Integer, MenuEntry> entries = new TreeMap<>();
    private final Map<Integer, ItemStack> stacks = new TreeMap<>();
    private final DressRoom room = new DressRoom(() -> 0, line -> {
    });
    private LongSupplier clock;
    private BooleanSupplier enabled;
    // Motion keeps its state between tests, so this clock only goes forward.
    private static long now = 100_000;
    private boolean moving = true;
    private int mouseX;
    private int mouseY;

    @BeforeAll
    static void start() throws Exception {
        NativeMenuScreenTest.startClient();
        Field user = Minecraft.class.getDeclaredField("user");
        user.setAccessible(true);
        user.set(Minecraft.getInstance(),
                new User("Tester", UUID.randomUUID(), "", Optional.empty(), Optional.empty(), User.Type.LEGACY));
    }

    @AfterAll
    static void stop() throws Exception {
        NativeMenuScreenTest.stopClient();
    }

    @BeforeEach
    void menu() {
        now += 10_000;
        clock = Motion.clock;
        enabled = Motion.enabled;
        Motion.clock = () -> now;
        Motion.enabled = () -> moving;
        put(0, "Title");
        stacks.get(0).set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        put(1, "Badge");
        put(9, "Item 9", OWNED);
        put(10, "Item 10", OWNED);
        put(11, "Item 11", OWNED);
    }

    @AfterEach
    void restore() {
        Motion.clock = clock;
        Motion.enabled = enabled;
    }

    @Test
    void cardsComeInAfterAnotherAndAreInPlaceWithinHalfASecond() {
        update("");

        ViewCanvas first = frame();
        assertFalse(at(first, card(0)));
        assertFalse(at(first, card(2)));
        ViewCanvas rested = run(500);
        assertTrue(at(rested, card(0)));
        assertTrue(at(rested, card(1)));
        assertTrue(at(rested, card(2)));
    }

    @Test
    void theHoveredCardRisesAndItsEdgeLightsUp() {
        update("");
        run(600);
        pointAt(card(0));

        ViewCanvas hovered = run(600);

        assertTrue(hovered.fills(raised(card(0)), UiPalette.HOVER));
        Rect edge = new Rect(card(0).x(), card(0).y() - LIFT, card(0).width(), 1);
        assertTrue(hovered.fills(edge, Motion.mix(UiPalette.HOVER, UiPalette.CYAN, 0.45F)));
        assertTrue(hovered.fills(card(1), UiPalette.RAISED));
    }

    @Test
    void theKeyboardFocusRisesTheSameWay() {
        update("");
        run(600);

        room.key(GLFW.GLFW_KEY_DOWN);
        ViewCanvas focused = run(600);

        assertTrue(focused.fills(raised(card(0)), UiPalette.HOVER));
    }

    @Test
    void withoutMenuAnimationsEverythingIsInPlaceAtOnce() {
        moving = false;
        update("");
        assertTrue(frame().fills(card(0), UiPalette.RAISED));

        pointAt(card(0));
        ViewCanvas hovered = frame();

        assertTrue(hovered.fills(card(0), UiPalette.HOVER));
        assertFalse(at(hovered, raised(card(0))));
    }

    @Test
    void anEquipFromTheServerPopsTheCardOverTheClip() {
        update("");
        run(600);

        put(10, "Item 10", EQUIPPED);
        update("");
        ViewCanvas popping = run(100);

        assertFalse(popping.shows("Item 10"), "the grown card is drawn outside the clip");
        assertTrue(popping.shows("Item 9"));
        assertTrue(run(400).shows("Item 10"));
        update("");
        assertTrue(run(100).shows("Item 10"), "a refresh does not pop again");
    }

    @Test
    void anItemThatWasAlreadyEquippedDoesNotPop() {
        put(10, "Item 10", EQUIPPED);
        update("");
        assertTrue(run(100).shows("Item 10"));
        run(600);

        update("Item 9");
        run(100);
        update("");

        assertTrue(run(100).shows("Item 10"), "coming back from a search is no new equip");
    }

    @Test
    void theButtonSaysBoughtOnlyForTheCosmeticTheServerConfirmed() {
        update("");
        room.model().preview(9);
        List<String> before = actionLabels();

        Motion.asked(Motion.Question.cosmetic(1, "Item 9"));
        assertEquals(before, actionLabels(), "asking is no purchase yet");
        Motion.answer(Component.literal("Purchased Item 10").withStyle(ChatFormatting.GREEN));
        assertEquals(before, actionLabels(), "another cosmetic was bought");

        Motion.asked(Motion.Question.cosmetic(1, "Item 9"));
        Motion.answer(Component.literal("Purchased Item 9").withStyle(ChatFormatting.GREEN));
        assertEquals(List.of("Bought!", "Bought"), actionLabels());
        assertEquals(9, room.enter(), "the button still equips");

        put(9, "Item 9", EQUIPPED);
        update("");
        assertEquals(List.of("Unequip", "Unequip"), actionLabels());
    }

    private List<String> actionLabels() {
        return DressRoom.actionLabels(room.model().selected());
    }

    private ViewCanvas frame() {
        Motion.frame();
        Rect cards = room.layout().cards();
        int headroom = moving ? LIFT : 0;
        ViewCanvas canvas = new ViewCanvas(new Rect(cards.x(), cards.y() - headroom, cards.width(), cards.height() + headroom));
        room.draw(canvas, ViewCanvas.FONT, mouseX, mouseY, new HeaderStats("", "", ""));
        return canvas;
    }

    // Longer steps would look like a closed menu to Motion.
    private ViewCanvas run(int millis) {
        ViewCanvas canvas = frame();
        for (int passed = 0; passed < millis; passed += FRAME) {
            now += FRAME;
            canvas = frame();
        }
        return canvas;
    }

    private static boolean at(ViewCanvas canvas, Rect area) {
        return canvas.fills.stream().anyMatch(fill -> fill.area().equals(area));
    }

    private static Rect raised(Rect area) {
        return new Rect(area.x(), area.y() - LIFT, area.width(), area.height());
    }

    private Rect card(int index) {
        return room.layout().card(index, room.scrolled());
    }

    private void pointAt(Rect area) {
        mouseX = area.x() + area.width() / 2;
        mouseY = area.y() + area.height() / 2;
    }

    private void put(int slot, String name, String... lore) {
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(List.of(lore).stream().<Component>map(Component::literal).toList()));
        stacks.put(slot, stack);
        entries.put(slot, new MenuEntry(slot, name, String.join("\n", lore), MenuKind.Role.CARD));
    }

    private void update(String query) {
        room.update(FULL, List.copyOf(entries.values()), stacks::get, query);
    }
}
