package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** The coin of a coinflip, a head of nobody in particular on one side and a star on the other, and the table it is played on. */
final class FlipArt {
    private static final int GRID = 24;
    private static final int PILE_WIDTH = 21;
    private static final int PILE_HEIGHT = 16;
    private static final int PILE_COINS = 8;
    private static final int WALL_PER_PILE = 80;
    private static final int PLANK_SCALE = 2;
    private static final int WALL_SHADE = 0x90000000;
    private static final int EDGE_LIGHT = 0x58FFE2B0;
    private static final int EDGE_DARK = 0x70000000;

    private static final List<Run> COIN = runs(0, 0,
            ".........aaaaaa.........",
            "......aabbbbbaaaac......",
            ".....abbaddddddaaac.....",
            "....abaddeeeeeeddaac....",
            "...abadeeeeeeeeeedaac...",
            "..abadeeeeeeeeeeeedaac..",
            ".abadeeeeeeeeeeeeeedaac.",
            ".abdeeeeeeeeeeeeeeeedac.",
            ".abdeeeeeeeeeeeeeeeedac.",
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
            "...caadeeeeeeeeeedaac...",
            "....caaddeeeeeeddacc....",
            ".....caaaddddddaacc.....",
            "......ccaaaaaaaccc......",
            ".........cccccc.........");

    private static final List<Run> HEAD = runs(7, 6,
            "...ccff...",
            "..ccccff..",
            ".cccccfff.",
            ".cccccfff.",
            ".cccccfff.",
            "cccccccff.",
            ".ccccccff.",
            ".ccccccf..",
            "...cccff..",
            "...cccff..",
            ".cccccfff.",
            "cccccccfff");

    // Not 12 high: the middle of a star with five points lies below half its height.
    private static final List<Run> STAR = runs(6, 6,
            ".....cf.....",
            ".....cf.....",
            "....ccff....",
            "ccccccffffff",
            ".cccccfffff.",
            "..ccccffff..",
            "...cccfff...",
            "...cccfff...",
            "..ccccffff..",
            "..ccc..fff..",
            ".cc......ff.");

    private record Run(int x, int y, int width, int color) {
    }

    private FlipArt() {
    }

    /** In the middle and as large as {@link #size} allows; a glow or shade around it is up to the caller. */
    static void coin(GuiGraphics g, Rect area, boolean heads) {
        int room = Math.min(area.width(), area.height());
        if (room <= 0) {
            return;
        }
        double guiScale = guiScale();
        int cell = cell(room, guiScale);
        float scale = cell == 0 ? (float) room / GRID : (float) (cell / guiScale);
        g.pose().pushPose();
        g.pose().translate(start(area.x(), area.width(), room, cell, guiScale), start(area.y(), area.height(), room, cell, guiScale), 0);
        g.pose().scale(scale, scale, 1);
        paint(g, COIN);
        paint(g, heads ? HEAD : STAR);
        g.pose().popPose();
    }

    /** The room for the largest coin whose pixels are all as large on the screen; only a smaller room squeezes them. */
    static int size(int room) {
        double guiScale = guiScale();
        int cell = cell(room, guiScale);
        return cell == 0 ? room : (int) Math.ceil(cell * GRID / guiScale);
    }

    private static double guiScale() {
        return Math.max(1.0, Minecraft.getInstance().getWindow().getGuiScale());
    }

    /** How many pixels of the screen one pixel of the coin takes, 0 when there is not even room for one. */
    private static int cell(int room, double guiScale) {
        return (int) (room * guiScale / GRID);
    }

    /** Where the coin starts to be in the middle, on a whole pixel of the screen unless it is squeezed. */
    private static double start(int from, int length, int room, int cell, double guiScale) {
        return cell == 0 ? from + (length - room) / 2 : Math.floor(from * guiScale + (length * guiScale - cell * GRID) / 2) / guiScale;
    }

    /** A dark wall of planks with a table along its lower edge, this high. */
    static void table(GuiGraphics g, Rect area, int high) {
        int top = area.bottom() - high;
        GameArt.tiles(g, new Rect(area.x(), area.y(), area.width(), area.height() - high), "block/dark_oak_planks", PLANK_SCALE);
        g.fill(area.x(), area.y(), area.right(), top, WALL_SHADE);
        GameArt.tiles(g, new Rect(area.x(), top, area.width(), high), "block/spruce_planks", PLANK_SCALE);
        int edge = Math.max(1, high / 8);
        g.fill(area.x(), top, area.right(), top + edge, EDGE_LIGHT);
        g.fill(area.x(), area.bottom() - edge, area.right(), area.bottom(), EDGE_DARK);
    }

    /** The table of a coinflip as a picture: both sides of the coin in the middle, and a stake at each end of the table. */
    static void preview(GuiGraphics g, Rect box) {
        if (box.width() <= 0 || box.height() <= 0) {
            return;
        }
        int high = Math.min(box.height(), Math.max(3, box.height() / 9));
        table(g, box, high);
        int wall = box.height() - high;
        int inset = Math.max(2, box.width() / 24);
        int gap = Math.max(2, box.width() / 40);
        int most = size(Math.min(wall - 4, (box.width() - 2 * inset - gap) / 2));
        if (most <= 0) {
            return;
        }
        int middle = box.y() + wall / 2;
        ShopArt.glow(g, box.x() + box.width() / 2, middle, Math.min(box.width(), wall) / 2, UiPalette.GOLD);

        int floor = box.y() + wall + high / 4;
        int coin = most;
        for (int scale = Math.max(1, wall / WALL_PER_PILE); scale > 0; scale--) {
            int pile = PILE_WIDTH * scale;
            int above = 2 * (floor - PILE_HEIGHT * scale - middle);
            int between = (box.width() - 2 * (2 * inset + pile) - gap) / 2;
            int beside = Math.min(most, size(Math.max(above, between)));
            // Without room for both, the coins matter more than the stakes.
            if (beside >= most * 2 / 3) {
                coin = beside;
                pile(g, box.x() + inset, floor, scale);
                pile(g, box.right() - inset - pile, floor, scale);
                break;
            }
        }
        int left = box.x() + (box.width() - 2 * coin - gap) / 2;
        coin(g, new Rect(left, middle - coin / 2, coin, coin), true);
        coin(g, new Rect(left + coin + gap, middle - coin / 2, coin, coin), false);
    }

    private static void pile(GuiGraphics g, int left, int floor, int scale) {
        CounterArt.coins(g, new Rect(left, floor - PILE_HEIGHT * scale, PILE_WIDTH * scale, PILE_HEIGHT * scale), PILE_COINS);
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
            case 'c' -> 0xFF8A4F14;
            case 'd' -> 0xFFC97F22;
            case 'e' -> 0xFFE9A733;
            case 'f' -> 0xFF6E3B0F;
            default -> throw new IllegalArgumentException("Unknown ink: " + ink);
        };
    }
}
