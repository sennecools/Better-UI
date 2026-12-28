package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;

/** Pixel art that fills its place as far as it fits, in the middle. A glow around it is up to the caller. */
final class CounterArt {
    private static final int MOST_COINS = 8;
    private static final int ONE_STACK = 3;
    private static final int COIN_RISE = 3;
    private static final int SECOND_STACK = 9;
    private static final char CLEAR = '.';

    /** The letters of the art, from a on. */
    private static final int[] INKS = {
            0xFF8E2A22, 0xFFD2452A, 0xFFF7A53A, 0xFFF0752F, 0xFFFFD45C, 0xFFFFF3C0, 0xFF3B2113, 0xFFFFE48A,
            0xFFA86B36, 0xFFF2B84B, 0xFF7A4A25, 0xFF2A170E, 0xFFFFF0A6, 0xFFF7BF45, 0xFFD9912B, 0xFFC97F22,
            0xFF8A4F14, 0xFF7D4712, 0xFFBD7A3E, 0xFF5A3210, 0xFF8D5629, 0xFF6D4120, 0xFF5F371B
    };

    private static final Sprite FLAME = sprite(
            ".................a................",
            "................aaa...............",
            "................aaa...............",
            "................aaaa..............",
            "............b...aabaa.............",
            "................aabaa......c......",
            "................abbbaa.....b......",
            "...............aabbbaa............",
            "..............aaabbbbaa...........",
            ".............aaabbbbbaa.......b...",
            "............aaabbdbbbaa...........",
            "......d....aaabbdddbbaa...........",
            "......b...aaabbddddbbbaa..........",
            "..........aabbbddddbbbaa....a.....",
            "..........aabbbddddbbbaa....aa....",
            "..........aabbddddddbbaa....aaa...",
            "..........aabbdddcddbbaa....aaa...",
            "..........aabbddccddbbaaa...aaa...",
            "....aa....aabdddccddbbaaa...aaaa..",
            "....aa....aabdddcccdbbbaa..aaaaa..",
            "...aaa....aabdddcccddbbaaaaaabaaa.",
            "...aaa....aabddccccddbbaaaaabbbaa.",
            "..aaaaa..aaabddccccddbbbaaabbbbaa.",
            "..aabbaaaaabbddccccddbbbbbbbbbbaa.",
            ".aaabbbaaabbbddccecddbbbbbbbdbbaaa",
            ".aaabbbaabbbbddcceccddbbbbddddbaaa",
            ".aabbbbbbbbbdddceeccddddddddddbaaa",
            ".aabbbbbbbbdddcceeecddddddddddbbaa",
            "aaabbddbbbddddcceeeccdddddddddbbaa",
            "aaabdddddddddcceeeecccddcccdddbbaa",
            "aaabddddddddccceeeeccccccccdddbbaa",
            "aabbbddddddccceeffeecccccccdddbbaa",
            ".aabbdddccccceeeffeeeccccccdddbaaa",
            ".aabbdddccceeeeffffeeeeecccddbbaa.",
            ".aabbbddccceeeeffffeeeeeccdddbaaa.",
            "..aabbddccceeefffffeeeeeccddbbaa..",
            "..aabbbddcceeeffffffeeeccdddbaaa..",
            "...aabbddccceeffffffeecccddbaaa...",
            "....aabbdddceefffffeeecdddaaaa....",
            ".....aabbbddcceefffeccddbaaa......",
            "......aaabbdddceeeecddbaaa........",
            "........aaaabbddddddaaaa..........",
            "...........aaaaaaaaa..............");

    private static final Sprite OPEN_CHEST = sprite(
            "....gggghhhgggggggggggggghhhgggg....",
            "....giiijjjiiiiiiiiiiiiiijjjiiig....",
            "....giiijjjiiiiiiiiiiiiiijjjiiig....",
            "....gkkkjjjkkkkkkkkkkkkkkjjjkkkg....",
            "....gkkllllllllllllllllllllllkkg....",
            "....gkklllllllmmmmmmmnlllllllkkg....",
            "....gkklllllmmnnoooonnnnlllllkkg....",
            "....gkklllllnnnnoooonnnnlllllkkg....",
            "....gkklmmmmmmmnnnnnmmmmmmmnlkkg....",
            "....gkmmnnoooommmmmmmnoooonnnnkg....",
            "....gknnnnoommnnoooonnnnoonnnnkg....",
            "....gmmmmmmmnnnnoooonnnmmmmmmmng....",
            "...mmnnoooommmmmmmmmmmmmnoooonnnn...",
            "...nnnnoommnnoommnnoooonnnnoonnnn...",
            "...ppnnnnnnnnoonnnnoooonnnnnnnnpp...",
            "...qqppppppnnnnrrrrrrnnnnppppppqq...",
            "..ggggeooggggggrmmmmrggggggeoogggg..",
            "..gssseoossssssrjjjjrsssssseoosssg..",
            "..gssseoossssssrjttjrsssssseoosssg..",
            "..guuueoouuuuuurjttjruuuuuueoouuug..",
            "..guuueoouuuuuurjttjruuuuuueoouuug..",
            "..guuueoouuuuuurjjjjruuuuuueoouuug..",
            "..guuueoouuuuuurjjjjruuuuuueoouuug..",
            "..gvvveoovvvvvvrrrrrrvvvvvveoovvvg..",
            "..guuueoouuuuuuuuuuuuuuuuuueoouuug..",
            "..guuueoouuuuuuuuuuuuuuuuuueoouuug..",
            "..guuueoouuuuuuuuuuuuuuuuuueoouuug..",
            "..guuueoouuuuuuuuuuuuuuuuuueoouuug..",
            "..gwwweoowwwwwwwwwwwwwwwwwweoowwwnnn",
            "nnnwwweoowwwwwwwwwwwwwwwwwweoowwwnnn",
            "nnngggeooggggggggggggggggggeoogggppp",
            "ppp.................................");

    /** As large as the open one, so the chest itself stays in place when it opens. */
    private static final Sprite CLOSED_CHEST = sprite(
            "....................................",
            "....................................",
            "....................................",
            "....................................",
            "....................................",
            "...ggghhhgggggggggggggggggghhhggg...",
            "..ggsseoosssssssssssssssssseoossgg..",
            "..giiieooiiiiiiiiiiiiiiiiiieooiiig..",
            "..giiieooiiiiiiiiiiiiiiiiiieooiiig..",
            "..gkkkeookkkkkkkkkkkkkkkkkkeookkkg..",
            "..gkkkeookkkkkkkkkkkkkkkkkkeookkkg..",
            "..gkkkeookkkkkkkkkkkkkkkkkkeookkkg..",
            "..gvvveoovvvvvvvvvvvvvvvvvveoovvvg..",
            "..gkkkeookkkkkkrrrrrrkkkkkkeookkkg..",
            "..gkkkeookkkkkkrmmmmrkkkkkkeookkkg..",
            "..ggggeooggggggrjjjjrggggggeoogggg..",
            "..ggggeooggggggrjjjjrggggggeoogggg..",
            "..gssseoossssssrjjjjrsssssseoosssg..",
            "..gssseoossssssrjttjrsssssseoosssg..",
            "..guuueoouuuuuurjttjruuuuuueoouuug..",
            "..guuueoouuuuuurjttjruuuuuueoouuug..",
            "..guuueoouuuuuurjjjjruuuuuueoouuug..",
            "..guuueoouuuuuurjjjjruuuuuueoouuug..",
            "..gvvveoovvvvvvrrrrrrvvvvvveoovvvg..",
            "..guuueoouuuuuuuuuuuuuuuuuueoouuug..",
            "..guuueoouuuuuuuuuuuuuuuuuueoouuug..",
            "..guuueoouuuuuuuuuuuuuuuuuueoouuug..",
            "..guuueoouuuuuuuuuuuuuuuuuueoouuug..",
            "..gwwweoowwwwwwwwwwwwwwwwwweoowwwg..",
            "..gwwweoowwwwwwwwwwwwwwwwwweoowwwg..",
            "..ggggeooggggggggggggggggggeoogggg..",
            "....................................");

    private static final Sprite COIN = sprite(
            "..mmmmmmmn..",
            "mmnnoooonnnn",
            "nnnnoooonnnn",
            "ppnnnnnnnnpp",
            "qqppppppppqq",
            "..qqqqqqqq..");

    private static final int PILE_WIDTH = SECOND_STACK + COIN.width();
    private static final int PILE_HEIGHT = stackHeight(MOST_COINS / 2) + 1;

    private record Run(int x, int y, int width, int color) {
    }

    private record Sprite(int width, int height, List<Run> runs) {
    }

    private CounterArt() {
    }

    static void flame(GuiGraphics g, Rect area) {
        whole(g, area, FLAME);
    }

    static void chest(GuiGraphics g, Rect area, boolean open) {
        whole(g, area, open ? OPEN_CHEST : CLOSED_CHEST);
    }

    /** One to eight coins; every level has the same scale, so more coins are also a larger pile. */
    static void coins(GuiGraphics g, Rect area, int levels) {
        int count = Math.clamp(levels, 1, MOST_COINS);
        int second = count > ONE_STACK ? count / 2 : 0;
        int first = count - second;
        int width = second > 0 ? PILE_WIDTH : COIN.width();
        int height = stackHeight(first) + (second > 0 ? 1 : 0);
        place(g, area, fit(area, PILE_WIDTH, PILE_HEIGHT), width, height, () -> together(g, () -> {
            stack(g, 0, stackHeight(first), first);
            stack(g, SECOND_STACK, height, second);
        }));
    }

    static void arrow(GuiGraphics g, Rect area, int argb, boolean left) {
        Icon icon = left ? Icon.LEFT : Icon.RIGHT;
        place(g, area, fit(area, icon.width(), icon.height()), icon.width(), icon.height(),
                () -> ShopArt.icon(g, icon, 0, 0, 1, argb));
    }

    private static void whole(GuiGraphics g, Rect area, Sprite sprite) {
        place(g, area, fit(area, sprite.width(), sprite.height()), sprite.width(), sprite.height(),
                () -> together(g, () -> paint(g, sprite, 0, 0)));
    }

    /** In half steps from 1 on, so the pixels stay even; only a smaller place squeezes them. */
    private static float fit(Rect area, int width, int height) {
        float room = Math.min((float) area.width() / width, (float) area.height() / height);
        return room < 1 ? room : (int) (room * 2) / 2F;
    }

    private static void place(GuiGraphics g, Rect area, float scale, int width, int height, Runnable drawing) {
        if (scale <= 0) {
            return;
        }
        int left = area.x() + (int) ((area.width() - width * scale) / 2);
        int top = area.y() + (int) ((area.height() - height * scale) / 2);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale(scale, scale, 1);
        drawing.run();
        g.pose().popPose();
    }

    private static int stackHeight(int coins) {
        return COIN.height() + (coins - 1) * COIN_RISE;
    }

    private static void stack(GuiGraphics g, int x, int bottom, int coins) {
        for (int i = 0; i < coins; i++) {
            paint(g, COIN, x, bottom - COIN.height() - i * COIN_RISE);
        }
    }

    private static void paint(GuiGraphics g, Sprite sprite, int x, int y) {
        for (Run run : sprite.runs()) {
            g.fill(x + run.x(), y + run.y(), x + run.x() + run.width(), y + run.y() + 1, run.color());
        }
    }

    // On its own every fill is a draw call; this makes it one for the whole picture.
    @SuppressWarnings("deprecation")
    private static void together(GuiGraphics g, Runnable fills) {
        g.drawManaged(fills);
    }

    private static Sprite sprite(String... rows) {
        List<Run> runs = new ArrayList<>();
        for (int y = 0; y < rows.length; y++) {
            String row = rows[y];
            for (int x = 0; x < row.length(); ) {
                char ink = row.charAt(x);
                int start = x;
                while (x < row.length() && row.charAt(x) == ink) {
                    x++;
                }
                if (ink != CLEAR) {
                    runs.add(new Run(start, y, x - start, INKS[ink - 'a']));
                }
            }
        }
        return new Sprite(rows[0].length(), rows.length, List.copyOf(runs));
    }
}
