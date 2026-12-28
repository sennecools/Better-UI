package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;

/** The coin of a coinflip: a head of nobody in particular on one side, a star on the other. */
final class FlipArt {
    private static final int SIZE = 24;
    private static final int STAR_AT = 7;
    private static final int ENGRAVED = 0xFF8A4F14;

    private static final List<Run> COIN = runs(0, 0,
            "........aaaaaaa.........",
            "......aabbbbbaaaac......",
            ".....abbaddddddaaac.....",
            "...aabaddeeeeeeddaaa....",
            "...abadeeeeeeeeeedaac...",
            "..abadeeeeeeeeeeeedaac..",
            ".abadeeeeeeeeeeeeeedaac.",
            ".abdeeeeeeeeeeeeeeeedac.",
            "abadeeeeeeeeeeeeeeeedaa.",
            "abdeeeeeeeeeeeeeeeeeedac",
            "abdeeeeeeeeeeeeeeeeeedac",
            "abdeeeeeeeeeeeeeeeeeedac",
            "aadeeeeeeeeeeeeeeeeeedac",
            "aadeeeeeeeeeeeeeeeeeedac",
            "aadeeeeeeeeeeeeeeeeeedac",
            ".aadeeeeeeeeeeeeeeeedac.",
            ".aadeeeeeeeeeeeeeeeedac.",
            ".caadeeeeeeeeeeeeeedacc.",
            "..caadeeeeeeeeeeeedacc..",
            "...aaadeeeeeeeeeedaac...",
            "....caaddeeeeeeddacc....",
            ".....caaaddddddaacc.....",
            "......ccaaaaaaaccc......",
            ".........cccccc.........");

    private static final List<Run> HEAD = runs(8, 7,
            "..cccc..",
            ".cccccc.",
            ".cccccc.",
            "ccccccc.",
            ".cccccc.",
            ".ccccc..",
            "..cccc..",
            ".cccccc.",
            "cccccccc");

    private record Run(int x, int y, int width, int color) {
    }

    private FlipArt() {
    }

    /** In the middle and as large as fits; a glow or shade around it is up to the caller. */
    static void coin(GuiGraphics g, Rect area, boolean heads) {
        float scale = fit(area);
        if (scale <= 0) {
            return;
        }
        int left = area.x() + (int) ((area.width() - SIZE * scale) / 2);
        int top = area.y() + (int) ((area.height() - SIZE * scale) / 2);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale(scale, scale, 1);
        paint(g, COIN);
        if (heads) {
            paint(g, HEAD);
        } else {
            ShopArt.icon(g, Icon.STAR, STAR_AT, STAR_AT, 1, ENGRAVED);
        }
        g.pose().popPose();
    }

    /** In half steps from 1 on, so the pixels stay even; only a smaller place squeezes them. */
    private static float fit(Rect area) {
        float room = (float) Math.min(area.width(), area.height()) / SIZE;
        return room < 1 ? room : (int) (room * 2) / 2F;
    }

    // On its own every fill is a draw call; this makes it one for all runs.
    @SuppressWarnings("deprecation")
    private static void paint(GuiGraphics g, List<Run> runs) {
        g.drawManaged(() -> {
            for (Run run : runs) {
                g.fill(run.x(), run.y(), run.x() + run.width(), run.y() + 1, run.color());
            }
        });
    }

    private static List<Run> runs(int left, int top, String... rows) {
        List<Run> runs = new ArrayList<>();
        for (int y = 0; y < rows.length; y++) {
            String row = rows[y];
            for (int x = 0; x < row.length(); ) {
                char ink = row.charAt(x);
                int start = x;
                while (x < row.length() && row.charAt(x) == ink) {
                    x++;
                }
                if (ink != '.') {
                    runs.add(new Run(left + start, top + y, x - start, color(ink)));
                }
            }
        }
        return List.copyOf(runs);
    }

    private static int color(char ink) {
        return switch (ink) {
            case 'a' -> 0xFFF7BF45;
            case 'b' -> 0xFFFFF0A6;
            case 'c' -> ENGRAVED;
            case 'd' -> 0xFFC97F22;
            case 'e' -> 0xFFE9A733;
            default -> throw new IllegalArgumentException("Unknown ink: " + ink);
        };
    }
}
