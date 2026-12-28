package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** A running coinflip: both players beside the coin, and who won once the server shows it. */
final class CoinGameView implements MenuView {
    private static final int NONE = -1;
    private static final int CREATOR = 11;
    private static final int COIN = 13;
    private static final int ACCEPTOR = 15;
    private static final int BACK = 22;
    private static final int CREATOR_WON_TOP = 2;
    private static final int CREATOR_WON_BOTTOM = 20;
    private static final int ACCEPTOR_WON_TOP = 6;
    private static final int ACCEPTOR_WON_BOTTOM = 24;
    private static final String BACK_NAME = "Back to lobby";
    private static final String WINNER = "Winner";
    private static final String STAKE = "Stake: ";
    private static final String HEADS = "Heads";
    private static final String TAILS = "Tails";
    private static final String FLIPPING = "Flipping...";

    private static final List<String> NOTES = List.of("You can close this. The result also comes in chat.",
            "The result also comes in chat", "Result also in chat");
    private static final List<String> PAID = List.of("The payout is in chat", "Payout in chat");
    private static final List<String> TOLD = List.of("The result is also in chat", "Also in chat");
    private static final List<String> OWN_SIDE = List.of("You win on", "Wins on");
    private static final List<String> OTHER_SIDE = List.of("Wins on");
    private static final List<String> BACK_LABELS = List.of(BACK_NAME, "Back");

    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final int CARD_PERCENT = 26;
    private static final int NARROW_CARD_PERCENT = 30;
    private static final int WIDE_FROM = 500;
    private static final int MOST_STAGE = 200;
    private static final int COIN_GRID = 24;
    private static final int COIN_STEP = 12;
    private static final int MOST_COIN = 96;
    private static final int PILE_WIDTH = 21;
    private static final int PILE_HEIGHT = 16;
    private static final int FULL_PILE = 8;
    private static final int TWO_PILES_FROM = 260;
    private static final int[] SPEED_LINES = {0, 7, 11, 7, 0};

    /** How far the lower half of the coin is from the left of its place, from the middle down. */
    private static final int[] RIM = {0, 0, 0, 1, 1, 1, 2, 3, 4, 5, 6, 9};
    private static final int RIM_LIGHT = 0xFFC97F22;
    private static final int RIM_DARK = 0xFF8A4F14;

    private static final float EDGE_ON = 0.12F;
    private static final float TILTED = 0.62F;
    private static final float TURN_MILLIS = 90;
    private static final float SLIDE_MILLIS = 350;

    private static final int WON_FILL = 0xFF17302A;
    private static final int LOST_SHADE = 0x99;
    private static final int WALL = 0xFF1C1817;
    private static final int WALL_LINE = 0xFF151112;
    private static final int WALL_BRICK = 8;
    private static final int TABLE = 0xFF583B1E;
    private static final int TABLE_LIGHT = 0xFF7F6449;
    private static final int TABLE_DARK = 0xFF382513;

    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);
    private static final MenuLayout EMPTY = new MenuLayout(List.of(), 0, 1, null);

    /** The two columns of the server: the creator of the flip on the left. */
    private enum Seat {
        LEFT, RIGHT
    }

    private record Player(String name, boolean heads) {
        String side() {
            return side(heads);
        }

        static String side(boolean heads) {
            return heads ? HEADS : TAILS;
        }

        @Nullable
        static Player of(@Nullable MenuEntry entry) {
            return entry == null || entry.name().isBlank() || !isSide(entry.lore()) ? null
                    : new Player(entry.name(), entry.lore().equals(HEADS));
        }

        static boolean isSide(String text) {
            return text.equals(HEADS) || text.equals(TAILS);
        }
    }

    /** Without a winner until the whole result is there; the stake is the text of the server. */
    private record Match(Player left, Player right, boolean heads, String stake, @Nullable Seat winner, boolean back) {
        // Any item that is not known here keeps the ordinary cards, so nothing gets lost.
        @Nullable
        static Match of(List<MenuEntry> entries) {
            Map<Integer, MenuEntry> bySlot = new HashMap<>();
            for (MenuEntry entry : entries) {
                if (!known(entry) || bySlot.put(entry.slot(), entry) != null) {
                    return null;
                }
            }
            Player left = Player.of(bySlot.get(CREATOR));
            Player right = Player.of(bySlot.get(ACCEPTOR));
            MenuEntry coin = bySlot.get(COIN);
            if (left == null || right == null || left.heads() == right.heads() || coin == null || !Player.isSide(coin.name())
                    || !coin.lore().startsWith(STAKE) || coin.lore().contains("\n")) {
                return null;
            }
            String stake = coin.lore().substring(STAKE.length()).strip();
            boolean heads = coin.name().equals(HEADS);
            boolean back = bySlot.containsKey(BACK);
            return stake.isEmpty() ? null
                    : new Match(left, right, heads, stake, back ? winner(bySlot, left.heads() == heads) : null, back);
        }

        private static boolean known(MenuEntry entry) {
            return switch (entry.slot()) {
                case CREATOR, COIN, ACCEPTOR -> true;
                case BACK -> entry.name().equals(BACK_NAME);
                // The menu adds the name of the player to it.
                case CREATOR_WON_TOP, CREATOR_WON_BOTTOM, ACCEPTOR_WON_TOP, ACCEPTOR_WON_BOTTOM ->
                        entry.name().equals(WINNER) || entry.name().startsWith(WINNER + ": ");
                default -> false;
            };
        }

        @Nullable
        private static Seat winner(Map<Integer, MenuEntry> bySlot, boolean leftSideUp) {
            boolean leftTop = bySlot.containsKey(CREATOR_WON_TOP);
            boolean leftBottom = bySlot.containsKey(CREATOR_WON_BOTTOM);
            boolean rightTop = bySlot.containsKey(ACCEPTOR_WON_TOP);
            boolean rightBottom = bySlot.containsKey(ACCEPTOR_WON_BOTTOM);
            if (leftTop && leftBottom && !rightTop && !rightBottom && leftSideUp) {
                return Seat.LEFT;
            }
            return rightTop && rightBottom && !leftTop && !leftBottom && !leftSideUp ? Seat.RIGHT : null;
        }

        Player player(Seat seat) {
            return seat == Seat.LEFT ? left : right;
        }

        /** The amount without a unit behind it; an amount in an unknown form stays whole. */
        String amount() {
            DailyCalendar.Money money = DailyCalendar.Money.of(stake);
            return money == null ? stake : money.before() + money.number();
        }
    }

    /** The sizes that go with a height of the stage. */
    private record Size(int most, float name, int coin, float side, boolean labelled, int gap, int foot, int caption, int table,
                        int lane, float pile, float arrow) {
        private static final Size LARGE = new Size(72, 2, 40, 2, true, 7, 13, 32, 10, 22, 2, 2);
        private static final Size MEDIUM = new Size(64, 1, 24, 1, true, 4, 5, 18, 6, 14, 1.5F, 1);
        private static final Size SMALL = new Size(48, 1, 16, 1, false, 3, 3, 14, 4, 10, 1, 1);

        static Size in(int stage) {
            return stage >= 188 ? LARGE : stage >= 110 ? MEDIUM : SMALL;
        }

        /** The height of a card above its line. */
        int body(int stage) {
            return stage - 2 * foot - GLYPH - 1;
        }

        int belowHead() {
            return gap + Math.round(GLYPH * name) + gap + coin;
        }

        /** In half steps of an item, so its pixels stay even. */
        int head(int stage, int width) {
            int room = Math.min(width - 2 * gap, body(stage) - belowHead() - gap);
            return Math.clamp(room / GLYPH * GLYPH, 0, most);
        }
    }

    private final Supplier<String> self;
    @Nullable
    private Match match;
    @Nullable
    private Seat own;
    private String headline = "";
    private String amount = "";
    private long since;
    private Rect area = NOWHERE;
    private Rect stage = NOWHERE;
    private Rect left = NOWHERE;
    private Rect right = NOWHERE;
    private Rect back = NOWHERE;
    private float title = 1;
    private Size size = Size.SMALL;

    CoinGameView() {
        this(CoinGameView::playing);
    }

    CoinGameView(Supplier<String> self) {
        this.self = self;
    }

    private static String playing() {
        User user = Minecraft.getInstance().getUser();
        // Null only in a unit test.
        return user == null ? "" : user.getName();
    }

    /** Whether these are two players, a coin with its stake and at most the marks of a result. */
    static boolean supports(List<MenuEntry> entries) {
        return Match.of(entries) != null;
    }

    /** Whether the server shows the whole result; a part of it or anything unknown does not count. */
    static boolean revealed(List<MenuEntry> entries) {
        Match match = Match.of(entries);
        return match != null && match.winner() != null;
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        Match before = match;
        match = Match.of(entries);
        if (match == null) {
            return EMPTY;
        }
        if (before == null || before.heads() != match.heads() || before.winner() != match.winner()) {
            since = Util.getMillis();
        }
        own = seat(self.get());
        headline = headline();
        amount = match.amount();
        place(area);
        List<Cell> cells = new ArrayList<>(List.of(cell(CREATOR, left), cell(COIN, middle()), cell(ACCEPTOR, right)));
        if (match.back()) {
            cells.add(cell(BACK, back));
        }
        return new MenuLayout(cells, 0, 1, null);
    }

    @Nullable
    private Seat seat(String name) {
        boolean creator = match.left().name().equals(name);
        boolean acceptor = match.right().name().equals(name);
        return creator == acceptor ? null : creator ? Seat.LEFT : Seat.RIGHT;
    }

    // The server does not send what the winner gets, so the headline names no amount.
    private String headline() {
        if (match.winner() == null) {
            return FLIPPING;
        }
        String result = own == null ? match.player(match.winner()).name() + " won" : own == match.winner() ? "You won" : "You lost";
        return Player.side(match.heads()) + "! " + result;
    }

    private void place(Rect area) {
        this.area = area;
        boolean tall = area.height() >= 300;
        boolean low = area.height() < 160;
        title = tall ? 3 : low ? 1.5F : 2;
        int gap = tall ? 12 : low ? 5 : 7;
        int button = tall ? 36 : low ? FlatButton.HEIGHT : 24;
        int top = area.y() + Math.round(GLYPH * title) + gap;
        int height = Math.max(0, Math.min(MOST_STAGE, area.bottom() - button - gap - top));
        stage = new Rect(area.x(), top, area.width(), height);
        size = Size.in(height);
        int card = area.width() * (area.width() >= WIDE_FROM ? CARD_PERCENT : NARROW_CARD_PERCENT) / 100;
        left = new Rect(area.x(), top, card, height);
        right = new Rect(area.right() - card, top, card, height);
        int width = Math.min(area.width(), tall ? 260 : low ? 120 : 180);
        back = new Rect(area.x() + (area.width() - width) / 2,
                stage.bottom() + (area.bottom() - stage.bottom() - button) / 2, width, button);
    }

    private Rect middle() {
        return new Rect(left.right(), stage.y(), right.x() - left.right(), stage.height());
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        return slot == BACK && !shift && match != null && match.back() ? BACK : NONE;
    }

    // The menu resets its view on every change, and a turn of the coin is one.
    @Override
    public void reset() {
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (match == null) {
            return List.of();
        }
        return switch (id) {
            case CREATOR -> describe(Seat.LEFT);
            case ACCEPTOR -> describe(Seat.RIGHT);
            case COIN -> List.of(headline, STAKE + match.stake());
            default -> List.of();
        };
    }

    private List<String> describe(Seat seat) {
        Player player = match.player(seat);
        String name = seat == own ? "You" : player.name();
        String side = (seat == own ? "You win on " : "Wins on ") + player.side();
        String outcome = match.winner() == null ? STAKE + match.stake() : seat == match.winner() ? WINNER : "Lost " + match.stake();
        return List.of(name, side, outcome);
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (match != null) {
            new Painter(g, UiFonts.select(font), match, Util.getMillis() - since).draw(stacks, pointed);
        }
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final Match shown;
        private final long age;

        Painter(GuiGraphics g, Font font, Match shown, long age) {
            this.g = g;
            this.font = font;
            this.shown = shown;
            this.age = age;
        }

        void draw(IntFunction<ItemStack> stacks, int pointed) {
            boolean settled = shown.winner() != null;
            int color = !settled || own == null ? UiPalette.GOLD : own == shown.winner() ? UiPalette.GREEN : UiPalette.RED;
            centered(headline, area, area.y(), color, title, 2, 1.5F, 1);
            card(Seat.LEFT, left, stacks.apply(CREATOR));
            card(Seat.RIGHT, right, stacks.apply(ACCEPTOR));
            table(middle());
            if (shown.back()) {
                ShopArt.button(g, font, back, null, BACK_LABELS, Look.PRIMARY, pointed == BACK);
            } else {
                String note = ShopArt.fitting(font, NOTES, area.width());
                centered(note, area, back.y() + (back.height() - GLYPH) / 2, UiPalette.MUTED, 1);
            }
        }

        private void card(Seat seat, Rect card, ItemStack head) {
            Player player = shown.player(seat);
            boolean won = seat == shown.winner();
            boolean lost = shown.winner() != null && !won;
            ShopArt.panel(g, card, won ? WON_FILL : UiPalette.RAISED, won ? UiPalette.GREEN : 0);

            int face = size.head(card.height(), card.width());
            int y = card.y() + (size.body(card.height()) - face - size.belowHead()) / 2;
            int center = card.x() + card.width() / 2;
            if (won) {
                int radius = Math.min(card.width() / 2 - 1, y + face / 2 - card.y() - 1);
                if (radius > 0) {
                    ShopArt.glow(g, center, y + face / 2, radius, UiPalette.GREEN);
                }
            }
            if (face > 0) {
                ShopArt.item(g, font, head, center - face / 2, y, (float) face / ITEM, lost ? LOST_SHADE / 255F : 0, UiPalette.RAISED);
            }
            y += face + size.gap();
            int text = lost ? UiPalette.MUTED : UiPalette.TEXT;
            name(seat == own ? "You" : player.name(), card, y, text);
            y += Math.round(GLYPH * size.name()) + size.gap();
            side(player, seat == own, card, y, text, lost);

            int foot = card.bottom() - size.foot() - GLYPH;
            g.fill(card.x() + size.gap(), foot - size.foot() - 1, card.right() - size.gap(), foot - size.foot(), UiPalette.BORDER);
            if (won) {
                centered(WINNER, card, foot, UiPalette.GREEN, 1);
            } else if (lost) {
                Rect row = new Rect(card.x() + size.gap(), foot, card.width() - 2 * size.gap(), GLYPH);
                String whole = "Lost " + shown.stake();
                centered(font.width(whole) <= row.width() ? whole : "Lost " + amount, row, foot, UiPalette.MUTED, 1, 0.75F);
            } else {
                stake(card, foot);
            }
        }

        private void name(String name, Rect card, int y, int color) {
            int room = card.width() - 2 * size.gap();
            float least = 0.75F;
            String fitting = font.width(name) * least <= room ? name : font.plainSubstrByWidth(name, (int) (room / least));
            centered(fitting, card, y, color, size.name(), 1.5F, 1, least);
        }

        private void side(Player player, boolean mine, Rect card, int y, int color, boolean lost) {
            int gap = 2 * size.gap() - 2;
            int room = card.width() - 2 * size.gap() - size.coin() - gap;
            String label = size.labelled() ? ShopArt.fitting(font, mine ? OWN_SIDE : OTHER_SIDE, room) : "";
            float scale = ShopArt.scaleFor(font, player.side(), room, size.side(), 1);
            int width = size.coin() + gap + Math.max(font.width(label), (int) (font.width(player.side()) * scale));
            Rect coin = new Rect(card.x() + (card.width() - width) / 2, y, size.coin(), size.coin());
            FlipArt.coin(g, coin, player.heads());
            if (lost) {
                g.fill(coin.x(), coin.y(), coin.right(), coin.bottom(), MenuPainter.alpha(UiPalette.RAISED, LOST_SHADE));
            }
            int height = (label.isEmpty() ? 0 : GLYPH + size.gap() / 2) + Math.round(GLYPH * scale);
            int top = y + (size.coin() - height) / 2;
            int x = coin.right() + gap;
            if (!label.isEmpty()) {
                ShopArt.text(g, font, label, x, top, 1, UiPalette.MUTED);
            }
            if (scale > 0) {
                ShopArt.text(g, font, player.side(), x, top + height - Math.round(GLYPH * scale), scale, color);
            }
        }

        private void stake(Rect card, int y) {
            int room = card.width() - 2 * size.gap();
            int chip = ShopArt.chipWidth(font, Icon.COIN, amount);
            int label = font.width("Stake") + GLYPH;
            if (chip > room) {
                centered(amount, card, y, UiPalette.GOLD, 1, Math.min(1, (float) room / font.width(amount)));
                return;
            }
            boolean named = label + chip <= room;
            int x = card.x() + (card.width() - chip - (named ? label : 0)) / 2;
            if (named) {
                ShopArt.text(g, font, "Stake", x, y, 1, UiPalette.MUTED);
                x += label;
            }
            ShopArt.chip(g, font, Icon.COIN, amount, x, y, UiPalette.GOLD);
        }

        private void table(Rect box) {
            Rect wall = new Rect(box.x(), box.y(), box.width(), box.height() - size.caption() - size.table());
            together(() -> {
                g.fill(box.x(), box.y(), box.right(), box.bottom(), UiPalette.RAISED);
                g.fill(wall.x(), wall.y(), wall.right(), wall.bottom(), WALL);
                for (int y = wall.y() + WALL_BRICK - 1; y < wall.bottom(); y += WALL_BRICK) {
                    g.fill(wall.x(), y, wall.right(), y + 1, WALL_LINE);
                }
                int edge = Math.max(1, size.table() / 5);
                int bottom = wall.bottom() + size.table();
                g.fill(wall.x(), wall.bottom(), wall.right(), bottom, TABLE);
                g.fill(wall.x(), wall.bottom(), wall.right(), wall.bottom() + edge, TABLE_LIGHT);
                g.fill(wall.x(), bottom - edge, wall.right(), bottom, TABLE_DARK);
            });
            int pileHeight = Math.round(PILE_HEIGHT * size.pile());
            int room = wall.height() - pileHeight - size.lane() - 4;
            int coin = Math.min(MOST_COIN, Math.min(room, wall.width() / 2)) / COIN_STEP * COIN_STEP;
            int radius = Math.min(wall.width(), wall.height()) / 2;
            if (radius > 0) {
                ShopArt.glow(g, wall.x() + wall.width() / 2, wall.y() + wall.height() / 2, radius, UiPalette.GOLD);
            }
            Rect place = new Rect(wall.x() + (wall.width() - coin) / 2, wall.y() + 2 + (room - coin) / 2, coin, coin);
            Rect lane = new Rect(wall.x(), wall.bottom() - pileHeight - size.lane(), wall.width(), size.lane());
            piles(wall, pileHeight);
            if (coin > 0) {
                coin(place, lane.bottom());
            }
            if (shown.winner() != null) {
                arrow(lane, coin / 2 + size.gap());
            }
            caption(new Rect(box.x(), box.bottom() - size.caption(), box.width(), size.caption()));
        }

        private void caption(Rect row) {
            int room = row.width() - 2 * size.gap();
            int y = row.y() + (row.height() - GLYPH) / 2;
            if (shown.winner() != null) {
                List<String> texts = own == shown.winner() ? PAID : TOLD;
                centered(ShopArt.fitting(font, texts, room), row, y, UiPalette.MUTED, 1);
                return;
            }
            // Not the sum: the server can keep a part of it.
            String each = shown.stake() + " each";
            float scale = ShopArt.scaleFor(font, each, room, size == Size.LARGE ? 1.5F : 1, 1, 0.75F);
            if (scale > 0) {
                centered(each, row, row.y() + (int) ((row.height() - GLYPH * scale) / 2), UiPalette.GOLD, scale);
            }
        }

        /** Both stakes in the middle, and with the winner after the result; the number of coins says nothing. */
        private void piles(Rect wall, int height) {
            int each = wall.width() >= TWO_PILES_FROM ? 2 : 1;
            int pile = Math.round(PILE_WIDTH * size.pile());
            int gap = size.gap();
            int width = 2 * each * (pile + 2) - 2 + gap;
            float x = wall.x() + (wall.width() - width) / 2F;
            if (shown.winner() != null) {
                int end = shown.winner() == Seat.LEFT ? wall.x() + gap : wall.right() - gap - width;
                x += (end - x) * eased(SLIDE_MILLIS);
            }
            for (int i = 0; i < 2 * each; i++) {
                int from = Math.round(x) + i * (pile + 2) + (i >= each ? gap : 0);
                CounterArt.coins(g, new Rect(from, wall.bottom() - height, pile, height), FULL_PILE);
            }
        }

        private void coin(Rect place, int floor) {
            boolean settled = shown.winner() != null;
            float open = EDGE_ON + ((settled ? 1 : TILTED) - EDGE_ON) * eased(TURN_MILLIS);
            float rim = place.height() / 8F * (float) Math.sqrt(Math.max(0, 1 - open * open));
            float height = place.height() * open;
            float top = place.y() + (place.height() - height - rim) / 2;
            if (!settled) {
                speedLines(place, Math.round(top + height + rim) + 3, floor);
            }
            rim(place, top, height, rim, RIM_DARK);
            rim(place, top, height, rim * 2 / 3, RIM_LIGHT);
            g.pose().pushPose();
            g.pose().translate(place.x(), top, 0);
            g.pose().scale(1, open, 1);
            FlipArt.coin(g, new Rect(0, 0, place.width(), place.height()), shown.heads());
            g.pose().popPose();
        }

        /** The side of a coin that lies tilted: its lower half again, this much lower. */
        private void rim(Rect place, float top, float height, float drop, int color) {
            if (drop < 0.5F) {
                return;
            }
            int half = COIN_GRID / 2;
            g.pose().pushPose();
            g.pose().translate(place.x(), top + height / 2, 0);
            together(() -> {
                g.pose().pushPose();
                g.pose().scale((float) place.width() / COIN_GRID, drop, 1);
                g.fill(0, 0, COIN_GRID, 1, color);
                g.pose().popPose();
                g.pose().pushPose();
                g.pose().translate(0, drop, 0);
                g.pose().scale((float) place.width() / COIN_GRID, height / COIN_GRID, 1);
                for (int row = 0; row < half; row++) {
                    g.fill(RIM[row], row, COIN_GRID - RIM[row], row + 1, color);
                }
                g.pose().popPose();
            });
            g.pose().popPose();
        }

        private void speedLines(Rect coin, int top, int floor) {
            int step = coin.width() / 5;
            int center = coin.x() + coin.width() / 2;
            together(() -> {
                for (int i = 0; i < SPEED_LINES.length; i++) {
                    int x = center + (i - SPEED_LINES.length / 2) * step - 1;
                    int from = top + SPEED_LINES[i] * coin.width() / MOST_COIN;
                    for (int y = from, alpha = 150; y + 4 <= floor && alpha > 30; y += 6, alpha -= 30) {
                        g.fill(x, y, x + 3, y + 4, MenuPainter.alpha(UiPalette.GOLD, alpha));
                    }
                }
            });
        }

        private void arrow(Rect lane, int fromCenter) {
            boolean toLeft = shown.winner() == Seat.LEFT;
            int head = Math.round(Icon.RIGHT.width() * size.arrow());
            int center = lane.x() + lane.width() / 2;
            int near = center + (toLeft ? -fromCenter : fromCenter);
            int far = toLeft ? lane.x() + size.gap() : lane.right() - size.gap();
            int length = Math.abs(far - near) - head;
            if (length < 0) {
                return;
            }
            int dash = 3 * (int) size.arrow();
            int thick = 2 * (int) size.arrow();
            int y = lane.y() + (lane.height() - thick) / 2;
            together(() -> {
                for (int at = 0; at + dash <= length; at += dash * 3 / 2) {
                    int x = toLeft ? near - at - dash : near + at;
                    g.fill(x, y, x + dash, y + thick, UiPalette.GOLD);
                }
            });
            CounterArt.arrow(g, new Rect(toLeft ? far : far - head, lane.y() + (lane.height() - head) / 2, head, head),
                    UiPalette.GOLD, toLeft);
        }

        /** From 0 to 1 since the last turn or the result, fast at first. */
        private float eased(float millis) {
            float left = 1 - Math.clamp(age / millis, 0F, 1F);
            return 1 - left * left;
        }

        /** At the first scale that fits, else at the last one. */
        private void centered(String value, Rect room, int y, int color, float... largestFirst) {
            if (value.isEmpty()) {
                return;
            }
            float fitting = ShopArt.scaleFor(font, value, room.width(), largestFirst);
            float scale = fitting > 0 ? fitting : Math.min(largestFirst[largestFirst.length - 1], (float) room.width() / font.width(value));
            int down = Math.round(GLYPH * (largestFirst[0] - scale) / 2);
            ShopArt.text(g, font, value, room.x() + (int) ((room.width() - font.width(value) * scale) / 2), y + down, scale, color);
        }

        // On its own every fill is a draw call; this makes it one for the whole part.
        @SuppressWarnings("deprecation")
        private void together(Runnable fills) {
            g.drawManaged(fills);
        }
    }
}
