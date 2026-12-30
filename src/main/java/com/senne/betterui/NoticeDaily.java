package com.senne.betterui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

/** The path of a daily reward cycle: at most seven days around today, the day of the streak and what tomorrow gives. */
final class NoticeDaily {
    static final int DAYS = 7;
    private static final int PITCH = 25;
    private static final int SLOT = 20;
    private static final int LEFT = 14;
    private static final int PATH = DAYS * PITCH - (PITCH - SLOT);
    private static final int GOLD_LINE = 0xFFD9A531;
    private static final int GREY_LINE = 0xFF4A4A4A;
    private static final String TODAY = "{count:1,id:\"minecraft:gold_ingot\"}";
    private static final String BONUS = "{count:1,id:\"minecraft:gold_block\"}";
    private static final int[][] CHECK = {{0, 3}, {1, 4}, {2, 5}, {3, 4}, {4, 3}, {5, 2}, {6, 1}, {7, 0}};

    /** Days are places in the cycle from 1; {@code below} puts tomorrow on a row of its own. */
    record Plan(int today, int first, int count, int cycle, boolean bonus, String day, @Nullable String tomorrow,
            boolean below) {
        int left() {
            return LEFT + (PATH - (count * PITCH - (PITCH - SLOT))) / 2;
        }

        int height() {
            return below ? 81 : 71;
        }
    }

    private NoticeDaily() {
    }

    /** Null without a real day and cycle length. */
    @Nullable
    static Plan plan(NoticeDetails details, NoticeBody.Text text) {
        int cycle = details.cycle();
        if (details.day() < 1 || cycle < 1) {
            return null;
        }
        int today = (details.day() - 1) % cycle + 1;
        int count = Math.min(cycle, DAYS);
        int first = Math.clamp(today - DAYS / 2, 1, cycle - count + 1);
        String day = "Day " + details.day();
        String tomorrow = details.tomorrow() == null ? null : "Tomorrow " + details.tomorrow();
        boolean below = tomorrow != null && text.width(day) + 8 + text.width(tomorrow) > PATH;
        return new Plan(today, first, count, cycle, details.bonus(), day,
                tomorrow == null ? null : text.fit(tomorrow, PATH), below);
    }

    static void draw(GuiGraphics g, Font font, Plan plan, int x, int y, double q) {
        for (int step = 1; step <= plan.count(); step++) {
            int day = plan.first() + step - 1;
            double start = 0.85 + step * 0.09;
            int left = x + plan.left() + (step - 1) * PITCH;
            if (step < plan.count()) {
                boolean walked = day < plan.today() && q > start + 0.05;
                g.fill(left + SLOT, y + 37, left + PITCH, y + 39, walked ? GOLD_LINE : GREY_LINE);
            }
            boolean on = day <= plan.today() && q > start;
            int up = day == plan.today() && q > start + 0.1 ? (int) Math.round(Math.abs(Math.sin((q - start) * 4.2)) * 3) : 0;
            NoticeArt.box(g, on ? "advancements/box_obtained" : "advancements/title_box", left, y + 28 - up, SLOT, SLOT);
            boolean bonus = plan.bonus() && day == plan.cycle();
            if (day < plan.today() && on) {
                for (int[] dot : CHECK) {
                    g.fill(left + 6 + dot[0], y + 34 + dot[1], left + 7 + dot[0], y + 36 + dot[1], 0xFFFFFFFF);
                }
            } else if (day == plan.today() && on) {
                float scale = NoticeBody.pop(q, start, 0.3, 2.4);
                if (scale > 0) {
                    NoticeArt.item(g, bonus ? BONUS : TODAY, left + 10, y + 38 - up, scale);
                }
            } else if (bonus) {
                NoticeArt.item(g, BONUS, left + 10, y + 38, 1);
            }
        }
        if (q > 1.6) {
            g.drawString(font, plan.day(), x + LEFT, y + 53, 0xFFFFFF55);
            if (plan.tomorrow() != null) {
                int left = plan.below() ? x + LEFT : x + LEFT + PATH - font.width(plan.tomorrow());
                g.drawString(font, plan.tomorrow(), left, y + (plan.below() ? 63 : 53), NoticeBody.GREY);
            }
        }
    }
}
