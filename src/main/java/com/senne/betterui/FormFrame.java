package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopFacts.Money;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * The places of a form that starts with an item of the player: the title and the category at the top, the inventory at
 * the left, the terms at the right with the main button below them. Its parts look the same on each of these forms.
 */
record FormFrame(PageFrame page, int gap, Rect side) {
    static final Rect NOWHERE = new Rect(0, 0, 0, 0);
    static final int ICON = 16;
    static final int GLYPH = 8;

    private static final int LEAST_WIDTH = 500;
    private static final int LEAST_HEIGHT = 230;
    private static final int SPACED_FROM = 300;
    private static final int INVENTORY_WIDTH = 162;
    private static final int INVENTORY_HEIGHT = 76;
    private static final int CATEGORY = 150;
    private static final int MAIN = 240;
    private static final int PENNED = 90;
    private static final int LARGEST_ITEM = 6;

    /** Whether the whole form fits with the inventory in it; a smaller window shows them one at a time. */
    static boolean fits(Rect content) {
        return content.width() >= LEAST_WIDTH && content.height() >= LEAST_HEIGHT;
    }

    static FormFrame of(Rect area) {
        PageFrame page = PageFrame.of(area);
        int gap = area.height() >= SPACED_FROM ? Ui.NORMAL : Ui.SMALL;
        int top = page.title().bottom() + gap;
        return new FormFrame(page, gap, new Rect(area.x(), top, INVENTORY_WIDTH + 2 * Ui.NORMAL, page.back().y() - gap - top));
    }

    Rect category() {
        Rect title = page.title();
        return new Rect(title.right() - CATEGORY, title.y(), CATEGORY, title.height());
    }

    Rect inventory() {
        return new Rect(side.x() + Ui.NORMAL, side.y() + gap + Ui.WIDE, INVENTORY_WIDTH, INVENTORY_HEIGHT);
    }

    /** One line right below the inventory. */
    Rect hint() {
        Rect inventory = inventory();
        return new Rect(inventory.x(), inventory.bottom() + Ui.TIGHT, inventory.width(), ICON);
    }

    /** What is left of the panel below that line. */
    Rect below() {
        Rect hint = hint();
        int top = hint.bottom() + Ui.SMALL;
        return new Rect(hint.x(), top, hint.width(), side.bottom() - gap - top);
    }

    Rect terms() {
        int left = side.right() + Ui.WIDE;
        return new Rect(left, side.y(), page.area().right() - left, main().y() - gap - side.y());
    }

    Rect main() {
        return page.main(Math.min(MAIN, (page.area().right() - side.right() - Ui.WIDE) / 2));
    }

    /** What the main button costs or gives, left of it. */
    Rect note() {
        Rect main = main();
        int left = side.right() + Ui.WIDE;
        return new Rect(left, main.y(), main.x() - Ui.NORMAL - left, main.height());
    }

    /** The small button after the way back, up to the edge of the panel above it. */
    Rect second() {
        Rect back = page.back();
        return page.after(back, side.right() - back.right() - Ui.NORMAL);
    }

    void draw(GuiGraphics g, Font font, String title, String hint) {
        Rect row = page.title();
        Rect name = new Rect(row.x(), row.y(), category().x() - Ui.NORMAL - row.x(), row.height());
        Ui.text(g, font, title, name, Ui.Type.TITLE, Ui.Align.LEFT, UiPalette.TEXT);
        Ui.card(g, side, Ui.State.PLAIN, false);
        Rect label = new Rect(inventory().x(), side.y() + gap, INVENTORY_WIDTH, GLYPH);
        Ui.text(g, font, "Your inventory", label, Ui.Type.BODY, Ui.Align.LEFT, UiPalette.TEXT);
        if (!hint.isEmpty()) {
            Ui.text(g, font, hint, hint(), Ui.Type.BODY, Ui.Align.CENTER, UiPalette.MUTED);
        }
    }

    /** The chosen item, large below the inventory; no stack means that nothing is chosen. */
    void picked(GuiGraphics g, Font font, @Nullable ItemStack stack, String name) {
        Rect room = below();
        int line = Ui.Type.HEADING.height();
        Rect label = new Rect(room.x(), room.bottom() - line, room.width(), line);
        int height = label.y() - Ui.SMALL - room.y();
        float scale = pictureScale(Math.min(height, room.width()), LARGEST_ITEM);
        int size = Math.round(ICON * scale);
        int middle = room.x() + room.width() / 2;
        int top = room.y() + (height - size) / 2;
        if (stack != null) {
            ShopArt.glow(g, middle, top + size / 2, size / 2, UiPalette.CYAN);
        }
        picture(g, font, stack, middle - size / 2, top, scale);
        Ui.text(g, font, name, label, Ui.Type.HEADING, Ui.Align.CENTER, UiPalette.TEXT);
    }

    /** The chosen item on one line, which stands out while nothing is chosen. */
    static void item(GuiGraphics g, Font font, Rect box, @Nullable ItemStack stack, String name) {
        int lead = stack == null ? Ui.SMALL : ICON + Ui.SMALL;
        Rect room = new Rect(box.x() + lead, box.y(), box.width() - lead - Ui.SMALL, box.height());
        List<String> labels = List.of(name);
        if (stack == null) {
            Ui.card(g, box, Ui.State.CHOSEN, false);
            labels = List.of("Choose an item in your inventory", name);
        } else {
            picture(g, font, stack, box.x(), box.y() + (box.height() - ICON) / 2, 1);
        }
        String shown = Ui.fitting(font, labels, room.width());
        Ui.text(g, font, shown.isEmpty() ? name : shown, room, Ui.Type.BODY, Ui.Align.LEFT, UiPalette.TEXT);
    }

    /** A field that lets the player type the number, with a pen when a press works. Answers the room for the number. */
    static Rect field(GuiGraphics g, Font font, Rect box, String number, boolean enabled, boolean hovered, int color) {
        Ui.card(g, box, Ui.State.FIELD, enabled && hovered);
        boolean high = high(box);
        Rect inside = new Rect(box.x() + Ui.SMALL, box.y(), box.width() - 2 * Ui.SMALL, box.height());
        Rect beside = new Rect(inside.x(), box.y(), inside.width() - Icon.PEN.width() - Ui.SMALL, box.height());
        boolean fits = font.width(number) <= beside.width();
        if (!enabled || !high && (box.width() < PENNED || !fits)) {
            return inside;
        }
        ShopArt.icon(g, Icon.PEN, inside.right() - Icon.PEN.width(), box.y() + (high ? Ui.SMALL : (box.height() - Icon.PEN.height()) / 2), 1, color);
        // In a high field the pen stands in the corner, above a number that needs the whole width.
        return fits ? beside : inside;
    }

    /** Coins or a number of items in the middle of a field, as large as fits. False when there is no room for the whole number. */
    static boolean amount(GuiGraphics g, Font font, Rect room, Money value, boolean coins, @Nullable ItemStack stack, int color) {
        if (!high(room)) {
            return Ui.number(g, font, words(value), room, Ui.Type.BODY, Ui.Align.CENTER, color);
        }
        if (coins) {
            return coins(g, font, value, room, Ui.Type.HERO, Ui.Align.CENTER, color);
        }
        // The picture already says what the number is.
        List<String> number = List.of(value.amount());
        float scale = pictureScale(room.height() - Ui.SMALL, 3);
        int size = Math.round(ICON * scale);
        int lead = size + Ui.NORMAL;
        float text = Ui.Type.HERO.in(font, value.amount(), room.width() - lead);
        if (text == 0) {
            return Ui.number(g, font, number, room, Ui.Type.HERO, Ui.Align.CENTER, color);
        }
        int left = room.x() + (room.width() - lead - Math.round(font.width(value.amount()) * text)) / 2;
        picture(g, font, stack, left, room.y() + (room.height() - size) / 2, scale);
        Rect rest = new Rect(left + lead, room.y(), room.right() - left - lead, room.height());
        return Ui.number(g, font, number, rest, Ui.Type.HERO, Ui.Align.LEFT, color);
    }

    /** Money with a coin before it when that fits, in the unit of the server. */
    static boolean coins(GuiGraphics g, Font font, Money value, Rect room, Ui.Type type, Ui.Align align, int color) {
        List<String> words = words(value);
        return Ui.amountExact(g, font, words, room, type, align, color) || Ui.number(g, font, words, room, type, align, color);
    }

    /** The amount with the unit of the server, then the number alone. */
    static List<String> words(Money value) {
        return value.unit().isEmpty() ? List.of(value.amount()) : List.of(value.amount() + " " + value.unit(), value.amount());
    }

    /** The amount with its unit when that fits, else the number alone. The room is for the text without an icon. */
    static String wording(Font font, Money value, int room) {
        String full = words(value).getFirst();
        return font.width(full) <= room ? full : value.amount();
    }

    /** The menu shows a glass pane while nothing is chosen; that is no item, so it becomes an empty place. */
    static void picture(GuiGraphics g, Font font, @Nullable ItemStack stack, int left, int top, float scale) {
        int size = Math.round(ICON * scale);
        if (stack == null) {
            ShopArt.dashed(g, new Rect(left, top, size, size), UiPalette.BORDER);
        } else {
            ShopArt.item(g, font, stack, left, top, scale, 0, 0);
        }
    }

    /** Half steps keep the pixels of an item even. */
    static float pictureScale(int room, float most) {
        return Math.clamp(room * 2 / ICON / 2F, 1, most);
    }

    /** Every sentence gets at least one line while there is room. Answers where the next line would stand. */
    static int sentences(GuiGraphics g, Font font, List<String> said, Rect area, int color) {
        int capacity = (area.height() + Ui.LINE - GLYPH) / Ui.LINE;
        int y = area.y();
        for (int i = 0; i < said.size() && capacity > 0; i++) {
            List<String> lines = Ui.wrap(font, said.get(i), area.width(), Math.max(1, capacity - (said.size() - 1 - i)));
            for (String line : lines) {
                ShopArt.text(g, font, line, area.x(), y, 1, color);
                y += Ui.LINE;
            }
            capacity -= lines.size();
        }
        return y;
    }

    private static boolean high(Rect box) {
        return box.height() > Ui.Button.NORMAL.height;
    }
}
