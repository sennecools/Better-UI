package com.senne.betterui;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

/** The part of a challenge card that comes from another entry: its reroll button. */
final class MenuExtras {
    /** Height at the bottom of a card that {@link MenuPainter} leaves free for an extra. */
    static final int STRIP = 16;
    private static final int MIN_CARD_HEIGHT = STRIP + 14;
    private static final int MIN_CARD_WIDTH = 48;
    private static final int INSET = 4;
    private static final int BUTTON_WIDTH = 80;
    private static final int BUTTON_HEIGHT = 13;
    private static final int ROW_SLOTS = 9;
    private static final String EXHAUSTED = "No rerolls left";

    private MenuExtras() {
    }

    /** The slot of the reroll below a challenge, also when none are left, or -1. */
    static int rerollSlot(List<MenuEntry> entries, int challengeSlot) {
        MenuEntry challenge = find(entries, challengeSlot);
        MenuEntry offer = find(entries, challengeSlot + ROW_SLOTS);
        return challenge != null && offer != null && isChallenge(challenge) && (isReroll(offer) || isExhausted(offer))
                ? offer.slot() : -1;
    }

    /** The slot of the inline button at a position in the same coordinates as the cell, or -1. Never an exhausted reroll. */
    static int inlineSlot(List<MenuEntry> entries, MenuLayout.Cell cell, double x, double y) {
        MenuLayout.Cell button = rerollButton(entries, cell);
        return button != null && contains(button, x, y) ? button.slot() : -1;
    }

    /** Draws the extra of one card, on top of what {@link MenuPainter} drew for it. */
    static void draw(GuiGraphics g, Font font, MenuKind kind, List<MenuEntry> entries, MenuLayout.Cell cell, int mouseX, int mouseY) {
        if (kind != MenuKind.LEVELING) {
            return;
        }
        Font selected = UiFonts.select(font);
        MenuLayout.Cell button = rerollButton(entries, cell);
        if (button != null) {
            drawReroll(g, selected, button, rerollLabels(find(entries, button.slot())), contains(button, mouseX, mouseY));
        } else if (pairedReroll(entries, cell) >= 0) {
            drawExhausted(g, selected, cell);
        }
    }

    static int reserved(MenuKind kind, List<MenuEntry> entries, MenuLayout.Cell cell) {
        return kind == MenuKind.LEVELING && pairedReroll(entries, cell) >= 0 ? STRIP : 0;
    }

    @Nullable
    static MenuLayout.Cell rerollButton(List<MenuEntry> entries, MenuLayout.Cell cell) {
        int slot = pairedReroll(entries, cell);
        if (slot < 0 || isExhausted(find(entries, slot))) {
            return null;
        }
        int width = Math.min(BUTTON_WIDTH, cell.width() - 2 * INSET);
        return new MenuLayout.Cell(slot, cell.x() + cell.width() - INSET - width,
                cell.y() + cell.height() - 2 - BUTTON_HEIGHT, width, BUTTON_HEIGHT);
    }

    private static int pairedReroll(List<MenuEntry> entries, MenuLayout.Cell cell) {
        return fits(cell) ? rerollSlot(entries, cell.slot()) : -1;
    }

    static List<String> rerollLabels(MenuEntry offer) {
        MenuPainter.Details details = MenuPainter.Details.parse(offer.lore());
        String verb = details.action().equals("Reroll") ? "Reroll" : "Confirm";
        return List.of(verb + " (" + details.price() + ")", verb);
    }

    private static void drawReroll(GuiGraphics g, Font font, MenuLayout.Cell button, List<String> labels, boolean hovered) {
        UiPalette.tile(g, button.x(), button.y(), button.width(), button.height(), hovered);
        if (hovered) {
            g.renderOutline(button.x(), button.y(), button.width(), button.height(), UiPalette.CYAN);
        }
        String label = fitting(font, labels, button.width() - 4);
        g.drawString(font, label, button.x() + (button.width() - font.width(label)) / 2, button.y() + 3,
                hovered ? UiPalette.CYAN : UiPalette.TEXT, false);
    }

    private static void drawExhausted(GuiGraphics g, Font font, MenuLayout.Cell cell) {
        String label = fitting(font, List.of(EXHAUSTED, "None left"), cell.width() - 2 * INSET);
        g.drawString(font, label, cell.x() + cell.width() - INSET - font.width(label),
                cell.y() + cell.height() - 2 - BUTTON_HEIGHT + 3, UiPalette.DISABLED, false);
    }

    private static String fitting(Font font, List<String> labels, int room) {
        return labels.stream().filter(label -> font.width(label) <= room).findFirst()
                .orElseGet(() -> font.plainSubstrByWidth(labels.getLast(), room));
    }

    private static boolean isChallenge(MenuEntry entry) {
        MenuPainter.Details details = MenuPainter.Details.parse(entry.lore());
        return entry.role() == MenuKind.Role.CARD && !details.gauges().isEmpty() && !details.price().isEmpty();
    }

    private static boolean isReroll(MenuEntry entry) {
        String name = MenuPainter.clean(entry.name());
        MenuPainter.Details details = MenuPainter.Details.parse(entry.lore());
        return entry.role() == MenuKind.Role.CARD && (name.equals("Reroll") || name.startsWith("Reroll: "))
                && !details.price().isEmpty()
                && (details.action().equals("Reroll") || details.action().equals("Click again to confirm"));
    }

    private static boolean isExhausted(MenuEntry entry) {
        MenuPainter.Details details = MenuPainter.Details.parse(entry.lore());
        return entry.role() == MenuKind.Role.CARD && MenuPainter.clean(entry.name()).equals(EXHAUSTED)
                && details.price().isEmpty() && details.action().isEmpty();
    }

    private static boolean fits(MenuLayout.Cell cell) {
        return cell.height() >= MIN_CARD_HEIGHT && cell.width() >= MIN_CARD_WIDTH;
    }

    private static boolean contains(MenuLayout.Cell cell, double x, double y) {
        return x >= cell.x() && x < cell.x() + cell.width() && y >= cell.y() && y < cell.y() + cell.height();
    }

    @Nullable
    private static MenuEntry find(List<MenuEntry> entries, int slot) {
        return entries.stream().filter(entry -> entry.slot() == slot).findFirst().orElse(null);
    }
}
