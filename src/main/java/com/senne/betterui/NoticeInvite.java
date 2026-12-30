package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

/** The box below the bar of a request: who asks or which game, the answer keys and the time left. The stake is on the bar. */
final class NoticeInvite {
    private static final int LEFT = 14;
    private static final int RIGHT = 181;
    private static final int ROOM = RIGHT - LEFT;
    private static final int TOP = 28;
    private static final int LINE = 10;
    private static final int PICTURE = 16;
    private static final int PICTURE_TEXT = LEFT + PICTURE + 6;
    private static final int KEY_SPACE = 3;
    private static final int KEY_GAP = 10;
    private static final int KEY_ROW = 12;
    private static final int BAR_WIDTH = 146;
    private static final float HALF_TURNS_PER_SECOND = 2.5F;
    private static final float EDGE_ON = 0.12F;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFAAAAAA;
    private static final int GREEN = 0xFF55FF55;
    private static final int RED = 0xFFFF5555;
    private static final int TRACK = 0xFF0C0C0C;
    private static final int TIME = 0xFF1B9BD1;
    private static final int TIME_LIGHT = 0xFF6FD0F5;
    private static final String FOUR = "Connect four";
    private static final Pattern SENDER = Pattern.compile("^(\\S+) wants ");

    private record Label(String text, int x, int y, int color) {
    }

    /** Positions from the corner of the frame; {@code keysY} is -1 without answer keys and {@code barY} without a known time. */
    private record Plan(@Nullable String game, boolean coin, List<Label> labels, int keysY, int barY, int height) {
    }

    private NoticeInvite() {
    }

    /** The names of the two keys as the player has them bound. */
    record Keys(String accept, String decline) {
        static Keys bound() {
            return new Keys(NoticeKeys.acceptLabel(), NoticeKeys.declineLabel());
        }
    }

    static int height(NoticeQueue.Card card) {
        return height(Minecraft.getInstance().font, Keys.bound(), card);
    }

    static int height(Font font, Keys keys, NoticeQueue.Card card) {
        return plan(font, keys, card).height();
    }

    static void draw(GuiGraphics g, NoticeQueue.Card card, int x, int y, double q, long elapsed) {
        draw(g, Minecraft.getInstance().font, Keys.bound(), card, x, y, q, elapsed);
    }

    static void draw(GuiGraphics g, Font font, Keys keys, NoticeQueue.Card card, int x, int y, double q, long elapsed) {
        Plan plan = plan(font, keys, card);
        if (plan.coin()) {
            coin(g, x + LEFT + PICTURE / 2, y + TOP + PICTURE / 2, q);
        } else if (FOUR.equalsIgnoreCase(plan.game())) {
            fourInARow(g, x + LEFT, y + TOP);
        }
        boolean expired = plan.keysY() >= 0 && card.expired(elapsed);
        for (Label label : plan.labels()) {
            if (!expired || label.y() < plan.keysY()) {
                g.drawString(font, label.text(), x + label.x(), y + label.y(), label.color());
            }
        }
        if (expired) {
            g.drawString(font, "Expired", x + LEFT, y + plan.keysY(), GREY);
        }
        if (plan.barY() >= 0) {
            bar(g, font, card.details(), x, y + plan.barY(), elapsed);
        }
    }

    private static Plan plan(Font font, Keys keys, NoticeQueue.Card card) {
        NoticeDetails details = card.details();
        List<Label> labels = new ArrayList<>();
        boolean coin = card.kind() == NoticeKind.COINFLIP_INVITE;
        String game = card.kind() == NoticeKind.TRADE_REQUEST ? null
                : details.game() != null ? details.game() : coin ? "Coinflip" : null;
        int next = game == null ? text(font, card, labels) : game(font, card, game, coin, labels);
        int keysY = card.requestId() == null ? -1 : next;
        if (card.requestId() != null) {
            next = answers(font, keys, next, labels);
        } else if (card.hint() != null) {
            for (String line : Ui.wrap(font, card.hint(), ROOM, 2)) {
                labels.add(new Label(line, LEFT, next, GREY));
                next += LINE;
            }
            next += 5;
        }
        boolean timed = details.expiresAt() >= 0 && details.sentAt() >= 0 && total(details) > 0;
        int bottom = labels.stream().mapToInt(label -> label.y() + 9).max().orElse(TOP);
        if (coin || FOUR.equalsIgnoreCase(game)) {
            bottom = Math.max(bottom, TOP + PICTURE);
        }
        return timed ? new Plan(game, coin, labels, keysY, next, next + 14)
                : new Plan(game, coin, labels, keysY, -1, bottom + 8);
    }

    private static int text(Font font, NoticeQueue.Card card, List<Label> labels) {
        String text = card.text();
        if (card.kind() == NoticeKind.TRADE_REQUEST && text.endsWith("wants to trade")) {
            text += " with you";
        }
        int y = TOP;
        for (String line : Ui.wrap(font, text, ROOM, 3)) {
            labels.add(new Label(line, LEFT, y, WHITE));
            y += LINE;
        }
        return y + 4;
    }

    private static int game(Font font, NoticeQueue.Card card, String game, boolean coin, List<Label> labels) {
        int left = coin || FOUR.equalsIgnoreCase(game) ? PICTURE_TEXT : LEFT;
        Matcher sender = SENDER.matcher(card.text());
        boolean named = sender.find();
        labels.add(new Label(Ui.fit(font, game, RIGHT - left), left, named ? TOP : TOP + 4, WHITE));
        if (named) {
            labels.add(new Label(Ui.fit(font, "from " + sender.group(1), RIGHT - left), left, TOP + LINE, GREY));
        }
        return TOP + PICTURE + 6;
    }

    // Two rows when the real key names do not fit beside each other.
    private static int answers(Font font, Keys keys, int y, List<Label> labels) {
        String accept = key(font, keys.accept(), "Accept");
        String decline = key(font, keys.decline(), "Decline");
        int first = font.width(accept) + KEY_SPACE + font.width("Accept");
        int second = font.width(decline) + KEY_SPACE + font.width("Decline");
        boolean stacked = first + KEY_GAP + second > ROOM;
        int x = stacked ? LEFT : LEFT + first + KEY_GAP;
        int row = stacked ? y + KEY_ROW : y;
        labels.add(new Label(accept, LEFT, y, GREEN));
        labels.add(new Label("Accept", LEFT + font.width(accept) + KEY_SPACE, y, WHITE));
        labels.add(new Label(decline, x, row, RED));
        labels.add(new Label("Decline", x + font.width(decline) + KEY_SPACE, row, WHITE));
        return row + 15;
    }

    private static String key(Font font, String name, String action) {
        int room = ROOM - KEY_SPACE - font.width(action) - font.width("[]");
        return "[" + Ui.fit(font, name, room) + "]";
    }

    private static long total(NoticeDetails details) {
        return details.expiresAt() - (details.createdAt() >= 0 ? details.createdAt() : details.sentAt());
    }

    private static void bar(GuiGraphics g, Font font, NoticeDetails details, int x, int y, long elapsed) {
        long left = Math.max(0, details.expiresAt() - details.sentAt() - Math.max(0, elapsed));
        String time = time((left + 999) / 1000);
        int width = Math.min(BAR_WIDTH, ROOM - 4 - font.width(time));
        int filled = Math.round(width * Math.min(1, (float) left / total(details)));
        g.fill(x + LEFT, y, x + LEFT + width, y + 3, TRACK);
        if (filled > 0) {
            g.fill(x + LEFT, y, x + LEFT + filled, y + 3, TIME);
            g.fill(x + LEFT, y, x + LEFT + filled, y + 1, TIME_LIGHT);
        }
        g.drawString(font, time, x + RIGHT - font.width(time), y - 2, GREY);
    }

    static String time(long seconds) {
        if (seconds < 100) {
            return seconds + "s";
        }
        long rest = seconds % 60;
        return seconds / 60 + (rest < 10 ? ":0" : ":") + rest;
    }

    private static void coin(GuiGraphics g, int centerX, int centerY, double q) {
        double turn = Math.max(0, q) * HALF_TURNS_PER_SECOND;
        float open = Math.max(EDGE_ON, (float) Math.abs(Math.cos(Math.PI * turn)));
        g.pose().pushPose();
        g.pose().translate(centerX, centerY, 0);
        g.pose().scale(1, open, 1);
        FlipArt.coin(g, new Rect(-PICTURE / 2, -PICTURE / 2, PICTURE, PICTURE), (long) (turn + 0.5) % 2 == 0);
        g.pose().popPose();
    }

    private static void fourInARow(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + PICTURE, y + PICTURE, 0xFF2F5FD0);
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                int color = row + column == 2 ? RED : row == 2 ? 0xFFFFD257 : 0xFF14244F;
                g.fill(x + 1 + column * 5, y + 1 + row * 5, x + 5 + column * 5, y + 5 + row * 5, color);
            }
        }
    }
}
