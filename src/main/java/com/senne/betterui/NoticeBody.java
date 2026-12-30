package com.senne.betterui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

/** The box below the bar of a notice; a part that the server sent nothing for is left out and the box is smaller. */
final class NoticeBody {
    static final int GREY = 0xFFAAAAAA;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int LEFT = 14;
    private static final int RIGHT = 181;
    private static final int EDGE = 184;
    private static final int ROOM = RIGHT - LEFT;
    private static final int BESIDE = 36;
    private static final int TOP = 28;
    private static final int ROW = 10;
    private static final int BOTTOM = 10;
    private static final int BAR = 92;
    private static final int SHORTEST_BAR = 30;
    private static final int ITEM_PITCH = 21;

    /** How text is measured and cut; the game's font, or a plain one in a test. */
    interface Text {
        int width(String value);

        String fit(String value, int room);

        List<String> wrap(String value, int room, int most);

        static Text of(Font font) {
            return new Text() {
                @Override
                public int width(String value) {
                    return font.width(value);
                }

                @Override
                public String fit(String value, int room) {
                    return Ui.fit(font, value, room);
                }

                @Override
                public List<String> wrap(String value, int room, int most) {
                    return Ui.wrap(font, value, room, most);
                }
            };
        }
    }

    sealed interface Plan {
        int height();
    }

    record Daily(NoticeDaily.Plan path) implements Plan {
        @Override
        public int height() {
            return path.height();
        }
    }

    /** A line of a bar with its wording; {@code width} 0 means text only and {@code below} puts the text under the bar. */
    record Gauge(int y, int width, boolean below, String label) {
        int bottom() {
            return y + (below ? 9 : 0) + 8;
        }
    }

    record Sale(String bought, int textX, boolean twoRows, @Nullable String quantity, long sold, long stock,
            @Nullable Gauge gauge, int height) implements Plan {
    }

    record Order(List<String> lines, int textX, long delivered, long total, Gauge gauge, List<String> hints,
            int height) implements Plan {
    }

    record Inbox(List<String> items, int more, List<String> hints, int height) implements Plan {
    }

    record Plain(List<String> lines, List<String> hints, @Nullable String stock, int height) implements Plan {
    }

    private NoticeBody() {
    }

    /** The full height of the notice with this box open. */
    static int height(NoticeQueue.Card c) {
        return c.invitation() ? NoticeInvite.height(c) : plan(c, Minecraft.getInstance().font).height();
    }

    static void draw(GuiGraphics g, NoticeQueue.Card c, int x, int y, double q, long elapsed) {
        if (c.invitation()) {
            NoticeInvite.draw(g, c, x, y, q, elapsed);
            return;
        }
        Font font = Minecraft.getInstance().font;
        switch (plan(c, font)) {
            case Daily daily -> NoticeDaily.draw(g, font, daily.path(), x, y, q);
            case Sale sale -> sale(g, font, sale, c, x, y, q);
            case Order order -> order(g, font, order, c.item(), x, y, q);
            case Inbox inbox -> inbox(g, font, inbox, x, y, q);
            case Plain plain -> plain(g, font, plain, x, y);
        }
    }

    private static Plan plan(NoticeQueue.Card c, Font font) {
        return plan(c.kind(), c.text(), c.hint(), c.item(), c.head(), c.details(), Text.of(font));
    }

    static Plan plan(NoticeKind kind, String text, @Nullable String hint, @Nullable String item, @Nullable UUID head,
            NoticeDetails details, Text font) {
        if (kind == NoticeKind.DAILY_REWARD_REMINDER) {
            NoticeDaily.Plan path = NoticeDaily.plan(details, font);
            if (path != null) {
                return new Daily(path);
            }
        }
        if (kind == NoticeKind.SHOP_SALES && details.buyer() != null) {
            return salePlan(item, head, details, font);
        }
        if (kind == NoticeKind.SHOP_ORDERS && details.delivered() >= 0 && details.total() > 0) {
            return orderPlan(text, hint, item, details, font);
        }
        if (kind == NoticeKind.INBOX_ITEMS && !details.items().isEmpty()) {
            return inboxPlan(hint, details, font);
        }
        List<String> lines = font.wrap(text, ROOM, 3);
        List<String> hints = hints(hint, font);
        String stock = kind == NoticeKind.SHOP_SALES && details.stock() >= 0 ? left(details.stock()) : null;
        int rows = lines.size() + hints.size() + (stock == null ? 0 : 1);
        return new Plain(lines, hints, stock, TOP + rows * ROW - 2 + BOTTOM);
    }

    private static Sale salePlan(@Nullable String item, @Nullable UUID head, NoticeDetails details, Text font) {
        int textX = head == null ? LEFT : BESIDE;
        long sold = details.quantity() > 0 ? details.quantity() : -1;
        String quantity = sold < 0 ? null : number(sold) + "x";
        int picture = item == null ? 0 : 19;
        int tail = picture + (quantity == null ? 0 : font.width(quantity));
        String suffix = " bought";
        String bought = font.fit(details.buyer(), EDGE - textX - font.width(suffix)) + suffix;
        boolean twoRows = tail > 0 && font.width(bought) + 5 + tail > EDGE - textX;
        // The row of the head, or of the item under it, ends the box when the stock is unknown.
        int bottom = twoRows ? 57 : 43;
        Gauge gauge = null;
        if (details.stock() >= 0) {
            long before = sold < 0 ? details.stock() : details.stock() + sold;
            gauge = gauge(twoRows ? 62 : 48, sold > 0, left(details.stock()), left(before), font);
            bottom = gauge.bottom();
        }
        return new Sale(bought, textX, twoRows, quantity, sold, details.stock(), gauge, bottom + BOTTOM);
    }

    private static Order orderPlan(String text, @Nullable String hint, @Nullable String item, NoticeDetails details,
            Text font) {
        int textX = item == null ? LEFT : BESIDE;
        List<String> lines = font.wrap(text, EDGE - textX, 2);
        int below = Math.max(item == null ? 31 + lines.size() * ROW : 48, 31 + lines.size() * ROW + 3);
        String label = number(details.delivered()) + " of " + number(details.total()) + " delivered";
        Gauge gauge = gauge(below, true, label, label, font);
        List<String> hints = hints(hint, font);
        int bottom = gauge.bottom() + (hints.isEmpty() ? 0 : 3 + hints.size() * ROW - 2);
        return new Order(lines, textX, details.delivered(), details.total(), gauge, hints, bottom + BOTTOM);
    }

    private static Inbox inboxPlan(@Nullable String hint, NoticeDetails details, Text font) {
        int lines = Math.max(details.itemLines(), details.items().size());
        int shown = Math.min(details.items().size(), NoticeDaily.DAYS);
        while (shown > 1 && lines > shown && shown * ITEM_PITCH + font.width("+" + number(lines - shown)) > EDGE - LEFT) {
            shown--;
        }
        List<String> hints = hints(hint, font);
        int bottom = TOP + 20 + (hints.isEmpty() ? 0 : 3 + hints.size() * ROW);
        return new Inbox(List.copyOf(details.items().subList(0, shown)), lines - shown, hints, bottom + BOTTOM);
    }

    // The bar shares the row with its words while it stays long enough, else the words go under it.
    private static Gauge gauge(int y, boolean bar, String label, String widest, Text font) {
        if (!bar) {
            return new Gauge(y, 0, false, label);
        }
        int beside = ROOM - 5 - font.width(widest);
        return beside >= SHORTEST_BAR ? new Gauge(y, Math.min(BAR, beside), false, label)
                : new Gauge(y, ROOM, true, font.fit(label, ROOM));
    }

    private static List<String> hints(@Nullable String hint, Text font) {
        return hint == null ? List.of() : new ArrayList<>(font.wrap(hint, ROOM, 2));
    }

    private static String left(long stock) {
        return number(stock) + " left in shop";
    }

    private static String number(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    /** From 0 before {@code from} to 1 after {@code length} seconds, shooting past on the way. */
    static float pop(double q, double from, double length, double overshoot) {
        if (q <= from) {
            return 0;
        }
        double t = Math.min(1, (q - from) / length) - 1;
        return (float) (1 + t * t * ((overshoot + 1) * t + overshoot));
    }

    private static double ease(double t) {
        double left = 1 - Math.clamp(t, 0, 1);
        return 1 - left * left * left;
    }

    private static void sale(GuiGraphics g, Font font, Sale sale, NoticeQueue.Card c, int x, int y, double q) {
        if (c.head() != null) {
            float scale = pop(q, 0.8, 0.3, 2);
            if (scale > 0) {
                NoticeArt.head(g, c.head(), x + 22, y + 35, scale);
            }
        }
        g.drawString(font, sale.bought(), x + sale.textX(), y + 31, WHITE);
        int tail = sale.twoRows() ? x + sale.textX() : x + sale.textX() + font.width(sale.bought()) + 5;
        int row = sale.twoRows() ? y + 49 : y + 35;
        if (c.item() != null) {
            double fall = (q - 1) / 0.35;
            if (fall > 0) {
                NoticeArt.item(g, c.item(), tail + 8, row - (int) Math.round((1 - ease(fall)) * 12), 1);
            }
            tail += 19;
        }
        if (sale.quantity() != null) {
            g.drawString(font, sale.quantity(), tail, row - 4, YELLOW);
        }
        Gauge gauge = sale.gauge();
        if (gauge == null) {
            return;
        }
        if (gauge.width() == 0) {
            g.drawString(font, gauge.label(), x + LEFT, y + gauge.y(), GREY);
            return;
        }
        long draining = sale.sold() - Math.round(sale.sold() * ease((q - 1.5) / 0.6));
        double before = (double) sale.stock() + sale.sold();
        int inner = gauge.width() - 2;
        int kept = (int) (inner * (sale.stock() / before));
        int yellow = (int) Math.round(inner * (draining / before));
        bar(g, x + LEFT, y + gauge.y() + 1, gauge.width(), kept);
        if (yellow > 0) {
            g.fill(x + LEFT + 1 + kept, y + gauge.y() + 2, x + LEFT + 1 + Math.min(inner, kept + yellow),
                    y + gauge.y() + 5, 0xFFFFD257);
        }
        words(g, font, gauge, left(sale.stock() + draining), x, y);
    }

    private static void order(GuiGraphics g, Font font, Order order, @Nullable String item, int x, int y, double q) {
        if (item != null) {
            float scale = pop(q, 0.8, 0.3, 2);
            if (scale > 0) {
                NoticeArt.item(g, item, x + 22, y + 35, scale);
            }
        }
        int row = y + 31;
        for (String line : order.lines()) {
            g.drawString(font, line, x + order.textX(), row, WHITE);
            row += ROW;
        }
        Gauge gauge = order.gauge();
        double share = Math.clamp((double) order.delivered() / order.total(), 0, 1);
        bar(g, x + LEFT, y + gauge.y() + 1, gauge.width(), (int) ((gauge.width() - 2) * share * ease((q - 1) / 0.6)));
        words(g, font, gauge, gauge.label(), x, y);
        lines(g, font, order.hints(), x + LEFT, y + gauge.bottom() + 3, GREY);
    }

    private static void inbox(GuiGraphics g, Font font, Inbox inbox, int x, int y, double q) {
        int left = x + LEFT;
        for (int index = 0; index < inbox.items().size(); index++) {
            NoticeArt.box(g, "advancements/title_box", left, y + TOP, 20, 20);
            float scale = pop(q, 0.85 + index * 0.09, 0.3, 2);
            if (scale > 0) {
                String snbt = inbox.items().get(index);
                NoticeArt.item(g, snbt, left + 10, y + TOP + 10, scale);
                if (q >= 1.15 + index * 0.09) {
                    g.renderItemDecorations(font, ChatIcons.stack(snbt), left + 2, y + TOP + 2);
                }
            }
            left += ITEM_PITCH;
        }
        if (inbox.more() > 0) {
            g.drawString(font, "+" + number(inbox.more()), left, y + TOP + 6, GREY);
        }
        lines(g, font, inbox.hints(), x + LEFT, y + TOP + 23, GREY);
    }

    private static void plain(GuiGraphics g, Font font, Plain plain, int x, int y) {
        int row = lines(g, font, plain.lines(), x + LEFT, y + TOP, WHITE);
        row = lines(g, font, plain.hints(), x + LEFT, row, GREY);
        if (plain.stock() != null) {
            g.drawString(font, plain.stock(), x + LEFT, row, GREY);
        }
    }

    private static int lines(GuiGraphics g, Font font, List<String> lines, int x, int y, int color) {
        for (String line : lines) {
            g.drawString(font, line, x, y, color);
            y += ROW;
        }
        return y;
    }

    private static void bar(GuiGraphics g, int x, int y, int width, int filled) {
        g.fill(x, y, x + width, y + 5, 0xFF0C0C0C);
        g.fill(x + 1, y + 1, x + width - 1, y + 4, 0xFF3A3A3A);
        if (filled > 0) {
            g.fill(x + 1, y + 1, x + 1 + filled, y + 4, 0xFF55C04A);
            g.fill(x + 1, y + 1, x + 1 + filled, y + 2, 0xFF8BE07F);
        }
    }

    private static void words(GuiGraphics g, Font font, Gauge gauge, String label, int x, int y) {
        int left = gauge.below() ? x + LEFT : x + RIGHT - font.width(label);
        g.drawString(font, label, left, y + gauge.y() + (gauge.below() ? 9 : 0), GREY);
    }
}
