package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.State;
import com.senne.betterui.Ui.Type;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** What the page of a listing and that of a buy order share: the item beside a card for every amount, and a band for a typed one. */
record OfferArt(GuiGraphics g, Font font) {
    static final Rect NOWHERE = new Rect(0, 0, 0, 0);
    static final int TALL = 280;
    static final int MEDIUM = 190;
    static final int ICON = 16;
    static final int GLYPH = 8;
    static final int TIGHT_LINE = 9;
    static final float DIM = 0.65F;
    private static final int BESIDE_FROM = 340;
    private static final int BESIDE_HEIGHT = 140;
    private static final int STRIP = 24;
    private static final int MAX_LINES = 3;
    private static final int TITLE_PLATE = 18;
    // Above items at z 150 and what dims them at z 200, below tooltips at z 400.
    private static final int OVERLAY_Z = 210;

    /** The item stands in a panel at the left or, in a small window, in a strip above the amounts. The one that is not there has no size. */
    record Page(PageFrame frame, Rect title, Rect panel, Rect strip, Rect amounts, Rect band) {
        static Page of(Rect area) {
            PageFrame frame = PageFrame.of(area);
            boolean large = frame.size() == PageFrame.Size.LARGE;
            int gap = frame.size().gap;
            Rect title = frame.title();
            Rect main = large ? below(frame.body(), title.height() + gap) : frame.body();
            Rect panel = NOWHERE;
            Rect strip = NOWHERE;
            Rect right;
            if (area.width() >= BESIDE_FROM && area.height() >= BESIDE_HEIGHT) {
                panel = new Rect(main.x(), main.y(), Math.clamp(area.width() * 236 / 647, 118, 240), main.height());
                right = new Rect(panel.right() + gap, main.y(), main.right() - panel.right() - gap, main.height());
            } else {
                strip = new Rect(main.x(), main.y(), main.width(), STRIP);
                right = below(main, STRIP + gap);
            }
            if (!large) {
                title = new Rect(right.x(), right.y(), right.width(), title.height());
                right = below(right, title.height() + Ui.TIGHT);
            }
            int low = right.height() >= TALL ? 52 : right.height() >= MEDIUM ? 36 : right.height() >= 110 ? 20 : 16;
            Rect band = new Rect(right.x(), right.bottom() - low, right.width(), low);
            return new Page(frame, title, panel, strip, new Rect(right.x(), right.y(), right.width(), band.y() - gap - right.y()), band);
        }

        boolean beside() {
            return shown(panel);
        }

        List<Rect> cards(int count) {
            int gap = frame.size().gap;
            return IntStream.range(0, count).mapToObj(i -> {
                int left = i * (amounts.width() + gap) / count;
                return new Rect(amounts.x() + left, amounts.y(), (i + 1) * (amounts.width() + gap) / count - gap - left, amounts.height());
            }).toList();
        }

        private static Rect below(Rect box, int used) {
            return new Rect(box.x(), box.y() + used, box.width(), box.height() - used);
        }
    }

    /** One amount as a card; a part without room or without a value has no size. */
    record Card(Rect box, Rect art, Rect number, Rect unit, Rect price, Rect button, Rect reason) {
        static Card of(Rect box, boolean available, boolean valued) {
            int h = box.height();
            boolean roomy = h >= 150;
            boolean titled = h >= 100;
            int pad = h >= MEDIUM ? 8 : roomy ? 6 : titled ? 4 : 3;
            int gap = h >= MEDIUM ? 6 : roomy ? 4 : titled ? 3 : 2;
            int side = roomy ? Math.min(10, box.width() / 12) : 3;
            int x = box.x() + side;
            int width = box.width() - 2 * side;
            int y = box.bottom() - pad;
            Rect button = NOWHERE;
            Rect unit = NOWHERE;
            Rect price = NOWHERE;
            Rect reason = NOWHERE;
            int digits = GLYPH;
            if (available || titled) {
                if (h >= 80) {
                    int high = roomy ? Ui.Button.NORMAL.height : Ui.Button.SMALL.height;
                    button = new Rect(x, y - high, width, high);
                    y = button.y() - gap;
                }
                int plate = h >= MEDIUM ? 22 : roomy ? TITLE_PLATE : titled ? 14 : h >= 80 ? 12 : 10;
                price = new Rect(x, y - plate, width, plate);
                y = price.y() - gap;
                if (titled) {
                    unit = new Rect(x, y - GLYPH, width, GLYPH);
                    y = unit.y() - (roomy ? 4 : 2);
                }
                digits = GLYPH * (roomy ? 3 : h >= 56 ? 2 : 1);
                if (!available) {
                    boolean both = roomy && valued;
                    reason = both ? button : new Rect(x, price.y(), width, button.bottom() - price.y());
                    price = both ? price : NOWHERE;
                    button = NOWHERE;
                }
            } else {
                // In a low card the reason matters more than the value of what is not possible.
                int lines = Math.min(MAX_LINES * TIGHT_LINE - 1, h - 2 * pad - GLYPH - gap);
                reason = new Rect(x, y - lines, width, lines);
                y = reason.y() - gap;
            }
            Rect number = new Rect(x, y - digits, width, digits);
            return new Card(box, new Rect(box.x() + 3, box.y() + 3, box.width() - 6, number.y() - gap - box.y() - 3), number, unit, price, button,
                    reason);
        }
    }

    /** What a card says. The reasons are empty for an amount that is possible. */
    record Words(String number, List<String> units, @Nullable Money value, List<String> labels, List<String> reasons) {
    }

    /** The band for a typed amount. Only its button can be clicked, so nothing here lies under the next question. */
    record Band(Rect box, Rect icon, Rect words, Rect button) {
        static Band of(Rect box, boolean offered) {
            int h = box.height();
            boolean tall = h >= 48;
            boolean medium = h >= 30;
            int size = tall ? 2 * ICON : ICON;
            int high = medium ? Ui.Button.NORMAL.height : Ui.Button.SMALL.height;
            int wide = tall ? 112 : medium ? 98 : Math.clamp(box.width() * 2 / 5, 1, 88);
            int inset = tall ? Ui.WIDE : medium ? Ui.NORMAL : Ui.TIGHT;
            Rect button = offered ? new Rect(box.right() - inset - wide, box.y() + (h - high) / 2, wide, high) : NOWHERE;
            Rect icon = new Rect(box.x() + inset, box.y() + (h - size) / 2, size, size);
            int left = icon.right() + (medium ? Ui.NORMAL : Ui.SMALL);
            return new Band(box, icon, new Rect(left, box.y(), (offered ? button.x() : box.right()) - Ui.NORMAL - left, h), button);
        }
    }

    static boolean shown(Rect box) {
        return box.width() > 0 && box.height() > 0;
    }

    /** Only the pointer gives a card its border; the main button is on one card at most. */
    void card(Card card, Words words, boolean main, boolean hovered, Runnable pictures) {
        boolean open = words.reasons().isEmpty();
        Ui.card(g, card.box(), State.PLAIN, open && hovered);
        Rect art = card.art();
        float lit = Motion.hover(card.box(), open && hovered);
        try (Motion.Scope alive = Motion.lively(g, art.x() + art.width() / 2F, art.y() + art.height() / 2F, lit)) {
            pictures.run();
        }
        Type size = card.number().height() >= 3 * GLYPH ? Type.HERO : card.number().height() >= 2 * GLYPH ? Type.TITLE : Type.BODY;
        Ui.number(g, font, List.of(words.number()), card.number(), size, Align.CENTER, open ? UiPalette.TEXT : UiPalette.MUTED);
        if (shown(card.unit())) {
            Ui.text(g, font, Ui.fitting(font, words.units(), card.unit().width()), card.unit(), Type.BODY, Align.CENTER, UiPalette.MUTED);
        }
        if (shown(card.price()) && words.value() != null) {
            money(card.price(), words.value(), 0, open ? UiPalette.GOLD : UiPalette.MUTED);
        }
        if (shown(card.button())) {
            // Only on the card whose purchase the server just confirmed.
            boolean bought = Motion.bought(card.box());
            Ui.button(g, font, card.button(), null, bought ? List.of("Bought!", "Bought") : words.labels(),
                    bought ? Look.BOUGHT : main ? Look.PRIMARY : Look.QUIET, false);
        }
        if (!open) {
            paragraph(reason(words.reasons(), card.reason().width(), lines(card.reason())), card.reason(), UiPalette.RED);
        }
    }

    /** The notes say how many are possible or, when it is closed, why not. */
    void band(Band band, ItemStack stack, boolean open, List<String> notes, boolean hovered) {
        ShopArt.panel(g, band.box(), UiPalette.RAISED, 0);
        ShopArt.item(g, font, stack, band.icon().x(), band.icon().y(), band.icon().width() / (float) ICON, open ? 0 : DIM, UiPalette.RAISED);
        Rect room = band.words();
        String title = Ui.fitting(font, List.of("Another amount", "Other amount", "Other"), room.width());
        String note = open ? Ui.fitting(font, notes, room.width()) : String.join(" ", reason(notes, room.width(), 1));
        int titleColor = open ? UiPalette.TEXT : UiPalette.MUTED;
        int noteColor = open ? UiPalette.MUTED : UiPalette.RED;
        if (room.height() >= 30 && !note.isEmpty()) {
            Rect line = new Rect(room.x(), room.y() + room.height() / 2 - Ui.WIDE, room.width(), Ui.WIDE);
            Ui.text(g, font, title, line, Type.BODY, Align.LEFT, titleColor);
            Ui.text(g, font, note, new Rect(line.x(), line.bottom(), line.width(), line.height()), Type.BODY, Align.LEFT, noteColor);
        } else {
            boolean both = font.width(title) + Ui.NORMAL + font.width(note) <= room.width();
            if (both || open) {
                Ui.text(g, font, title, room, Type.BODY, Align.LEFT, titleColor);
            }
            if (both || !open) {
                int left = both ? room.x() + font.width(title) + Ui.NORMAL : room.x();
                Ui.text(g, font, note, new Rect(left, room.y(), room.right() - left, room.height()), Type.BODY, Align.LEFT, noteColor);
            }
        }
        if (shown(band.button())) {
            Ui.button(g, font, band.button(), Icon.PEN, List.of("Type amount", "Type"), open ? Look.QUIET : Look.OFF, open && hovered);
        }
    }

    /** A price on its plate, with its unit when that fits. Words such as "Free" have no coin, and an amount without room is left to the tooltip. */
    void money(Rect plate, Money money, int border, int color) {
        Rect room = new Rect(plate.x() + Ui.SMALL, plate.y(), plate.width() - 2 * Ui.SMALL, plate.height());
        if (font.width(money.amount()) > room.width()) {
            return;
        }
        ShopArt.panel(g, plate, UiPalette.BACKDROP, border);
        Type size = size(plate);
        if (!hasNumber(money) || !Ui.amountExact(g, font, words(money), room, size, Align.CENTER, color)) {
            Ui.number(g, font, words(money), room, size, Align.CENTER, color);
        }
    }

    /** The width of a plate that shows this price with its unit at its largest. */
    int moneyWidth(Money money, Rect plate) {
        return Math.round(fullWidth(money) * size(plate).largest()) + 2 * Ui.NORMAL;
    }

    /** False when a plate of at most this size leaves out the unit, so another line has to say it. */
    boolean named(Money money, Rect plate) {
        return money.unit().isEmpty() || fullWidth(money) <= plate.width() - 2 * Ui.SMALL;
    }

    private int fullWidth(Money money) {
        return font.width(words(money).getFirst()) + (hasNumber(money) ? Icon.COIN.width() + Ui.SMALL : 0);
    }

    private static List<String> words(Money money) {
        return Stream.of(Ui.units(Icon.COIN, FormFrame.words(money).getFirst()), money.amount()).distinct().toList();
    }

    private static Type size(Rect plate) {
        return plate.height() >= TITLE_PLATE ? Type.TITLE : Type.BODY;
    }

    static boolean hasNumber(Money money) {
        return money.amount().chars().anyMatch(Character::isDigit);
    }

    /** How many, over the lower right corner of the picture. */
    void times(long count, Rect picture, int edge) {
        String times = "x" + count;
        Type size = picture.width() >= 5 * ICON ? Type.HERO : picture.width() >= 3 * ICON ? Type.TITLE : Type.BODY;
        float scale = size.in(font, times, edge - picture.x());
        if (scale > 0) {
            int left = Math.min(picture.right() - picture.width() / 5, edge - Math.round(font.width(times) * scale));
            above(() -> ShopArt.text(g, font, times, left, picture.bottom() - Math.round(GLYPH * scale), scale, UiPalette.TEXT));
        }
    }

    /** The name of the item: large on one line, else over as many lines as there is room for. */
    void name(String name, Rect box) {
        if (box.height() >= 2 * GLYPH && font.width(name) * Type.HEADING.largest() <= box.width()) {
            Ui.text(g, font, name, box, Type.TITLE, Align.CENTER, UiPalette.TEXT);
        } else {
            paragraph(Ui.wrap(font, name, box.width(), lines(box)), box, UiPalette.TEXT);
        }
    }

    /** What happens next, at the bottom right. */
    void promise(List<String> words, Rect room) {
        int space = Icon.SHIELD.width() + Ui.SMALL;
        String shown = Ui.fitting(font, words, room.width() - space);
        if (!shown.isEmpty()) {
            ShopArt.icon(g, Icon.SHIELD, room.right() - font.width(shown) - space, room.y() + (room.height() - Icon.SHIELD.height()) / 2, 1,
                    UiPalette.MUTED);
            Ui.text(g, font, shown, room, Type.BODY, Align.RIGHT, UiPalette.TEXT);
        }
    }

    /** The light behind a picture, which never comes outside its panel. */
    void glow(Rect item, Rect inside, int wanted, int color) {
        int x = item.x() + item.width() / 2;
        int y = item.y() + item.height() / 2;
        int edge = Math.min(Math.min(x - inside.x(), inside.right() - x), Math.min(y - inside.y(), inside.bottom() - y)) - 1;
        if (edge > 0) {
            ShopArt.glow(g, x, y, Math.min(wanted, edge), color);
        }
    }

    void above(Runnable drawing) {
        g.pose().pushPose();
        g.pose().translate(0, 0, OVERLAY_Z);
        drawing.run();
        g.pose().popPose();
    }

    private static int lines(Rect box) {
        return Math.max(1, (box.height() + 1) / TIGHT_LINE);
    }

    private void paragraph(List<String> lines, Rect box, int color) {
        int y = box.y() + Math.max(0, box.height() - lines.size() * TIGHT_LINE + 1) / 2;
        for (String line : lines) {
            Ui.text(g, font, line, new Rect(box.x(), y, box.width(), GLYPH), Type.BODY, Align.CENTER, color);
            y += TIGHT_LINE;
        }
    }

    /** The first reason that fits without a cut word or number. */
    private List<String> reason(List<String> reasons, int room, int most) {
        for (String reason : reasons) {
            List<String> lines = Ui.wrap(font, reason, room, Integer.MAX_VALUE);
            if (lines.size() <= most && Stream.of(reason.split(" ")).allMatch(word -> font.width(word) <= room)) {
                return lines;
            }
        }
        return reasons.isEmpty() ? List.of() : Ui.wrap(font, reasons.getLast(), room, most);
    }
}
