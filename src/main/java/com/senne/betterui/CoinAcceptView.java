package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import com.senne.betterui.Ui.Align;
import com.senne.betterui.Ui.State;
import com.senne.betterui.Ui.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The question before a coinflip: both players with their side and stake, and what the winner gets. */
final class CoinAcceptView implements MenuView {
    private static final int NONE = -1;
    private static final int ACCEPT_SLOT = 11;
    private static final int ITEM = 13;
    private static final String ACCEPT = "Accept";
    private static final String CANCEL = "Cancel";
    private static final String FLIPPING = "Flipping...";
    private static final String GONE = "That challenge is no longer open";

    private static final int GLYPH = 8;
    private static final int ICON = 16;

    private static final int MAX_PANEL = 200;
    private static final int FULL_WIDTH = 647;
    private static final int SIDE = 170;
    private static final int MOST_NOTES = 2;
    private static final float[] HEAD_SCALES = {4, 3, 2, 1.5F, 1};

    private static final int COINS = 8;
    private static final int COINS_WIDTH = 21;
    private static final int COINS_HEIGHT = 16;
    private static final int NOT_IN_YET = 0xA0;
    private static final int BOARD = 8;
    private static final int WALL = 0xFF1A130E;
    private static final int WALL_LINE = 0xFF120D09;
    private static final int TABLE = 0xFF6B4A2B;
    private static final int TABLE_LIGHT = 0xFF8A6540;

    private static final int DASH = 6;
    private static final int DASH_STEP = 9;
    private static final int ARROW = 14;
    private static final int MIN_LANE = 22;

    /** What the server says about one open challenge; the other player has the other side of the coin. */
    record Terms(String creator, String stake, boolean heads, String prize, List<String> notes) {
        private static final String STAKE = "Stake: ";
        private static final String YOUR_SIDE = "Your side: ";
        private static final String PRIZE = "Winner receives: ";

        @Nullable
        static Terms of(MenuEntry entry) {
            String stake = "";
            String side = "";
            String prize = "";
            List<String> notes = new ArrayList<>();
            for (String line : entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isEmpty()).toList()) {
                if (line.startsWith(STAKE)) {
                    stake = line.substring(STAKE.length());
                } else if (line.startsWith(YOUR_SIDE)) {
                    side = line.substring(YOUR_SIDE.length());
                } else if (line.startsWith(PRIZE)) {
                    prize = line.substring(PRIZE.length());
                } else {
                    notes.add(line);
                }
            }
            String creator = MenuPainter.clean(entry.name());
            boolean heads = side.equals("Heads");
            boolean complete = !creator.isEmpty() && !stake.isEmpty() && !prize.isEmpty() && (heads || side.equals("Tails"));
            return complete ? new Terms(creator, stake, heads, prize, List.copyOf(notes)) : null;
        }

        static String side(boolean heads) {
            return heads ? "Heads" : "Tails";
        }
    }

    // One height for both players, so their pictures stand side by side.
    private record Column(int padding, int head, Type name, int coin, boolean rule, int spare) {
    }

    private record Places(Rect title, Rect left, Rect stage, Rect right, Column column, int table, int foot, Rect notes) {
    }

    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);
    private List<MenuEntry> actions = List.of();
    // Stays while the server flips, because its menu then only says that.
    @Nullable
    private Terms terms;
    private String message = "";
    // Nobody accepts a stake that the window has no room for; only drawing knows the font.
    private boolean priced = true;
    @Nullable
    private Places places;

    /** Whether slot 13 has the full terms or one of the two messages; anything else keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        MenuEntry item = item(entries);
        return item != null && (!message(item).isEmpty() || Terms.of(item) != null);
    }

    @Nullable
    private static MenuEntry item(List<MenuEntry> entries) {
        return entries.stream().filter(entry -> entry.slot() == ITEM).findFirst().orElse(null);
    }

    // A challenge has lore, so a player cannot be named like a message.
    private static String message(MenuEntry item) {
        String name = MenuPainter.clean(item.name());
        return item.lore().isBlank() && (name.equals(FLIPPING) || name.equals(GONE)) ? name : "";
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        read(entries);
        List<Cell> cells = new ArrayList<>();
        places = null;
        priced = true;
        if (terms != null || !message.isEmpty()) {
            PageFrame frame = PageFrame.of(area);
            PageFrame.Answers answers = frame.answers();
            places = places(new Rect(area.x(), area.y(), area.width(), answers.note().bottom() - area.y()));
            if (terms != null && message.isEmpty()) {
                Rect left = places.left();
                cells.add(cell(ITEM, new Rect(left.x(), left.y(), left.width(), Math.min(left.height(), places.column().head() + Ui.NORMAL))));
            }
            Rect other = terms == null ? frame.answer() : answers.no();
            actions.forEach(action -> cells.add(cell(action.slot(), action.slot() == ACCEPT_SLOT ? answers.yes() : other)));
        }
        layout = new MenuLayout(cells, 0, 1, null);
        return layout;
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        return !shift && (slot != ACCEPT_SLOT || priced) && actions.stream().anyMatch(action -> action.slot() == slot) ? slot : NONE;
    }

    // The terms stay on purpose: the host also resets when the server starts to flip.
    @Override
    public void reset() {
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (terms == null || actions.stream().noneMatch(action -> action.slot() == id)) {
            return List.of();
        }
        if (id != ACCEPT_SLOT) {
            return List.of(CANCEL);
        }
        if (!priced) {
            return List.of("Accept for " + terms.stake(), DecisionView.HIDDEN);
        }
        return List.of("Accept for " + terms.stake(), title(), "You win on " + Terms.side(terms.heads()), "Winner gets " + terms.prize());
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (places != null) {
            new Painter(g, UiFonts.select(font), pointed, places).draw();
        }
    }

    private void read(List<MenuEntry> entries) {
        MenuEntry item = item(entries);
        message = item == null ? "" : message(item);
        if (!message.equals(FLIPPING)) {
            terms = item == null || !message.isEmpty() ? null : Terms.of(item);
        }
        // A menu that is half updated must not offer to accept again.
        boolean open = terms != null && message.isEmpty();
        actions = entries.stream().filter(entry -> entry.role() == MenuKind.Role.CONTROL)
                .filter(entry -> entry.slot() != ACCEPT_SLOT || open && accepts(entry)).toList();
    }

    private static boolean accepts(MenuEntry action) {
        return action.slot() == ACCEPT_SLOT && MenuPainter.clean(action.name()).equals(ACCEPT);
    }

    private String title() {
        return message.isEmpty() ? "Flip a coin against " + terms.creator() + "?" : message;
    }

    private Places places(Rect area) {
        boolean roomy = area.height() >= 200;
        Rect title = new Rect(area.x(), area.y(), area.width(), (roomy ? Type.HERO : Type.TITLE).height());
        int top = title.bottom() + (roomy ? Ui.WIDE : Ui.SMALL + 2);
        int notes = terms == null ? 0 : Math.min(MOST_NOTES, terms.notes().size()) * Ui.LINE;
        int room = Math.max(0, area.bottom() - top - (notes == 0 ? 0 : notes + Ui.SMALL));
        int height = Math.min(room, MAX_PANEL);
        top += (room - height) / 2;
        int width = Math.min(SIDE, area.width() * SIDE / FULL_WIDTH);
        Rect left = new Rect(area.x(), top, width, height);
        Rect right = new Rect(area.right() - width, top, width, height);
        Rect stage = new Rect(left.right(), top, right.x() - left.right(), height);
        boolean tall = height >= 150;
        return new Places(title, left, stage, right, column(height), tall ? 10 : 5, tall ? 30 : 12,
                new Rect(area.x(), area.bottom() - notes + Ui.LINE - GLYPH, area.width(), notes));
    }

    private static Column column(int height) {
        boolean tall = height >= 150;
        int padding = tall ? Ui.NORMAL : Ui.SMALL;
        Type name = tall ? Type.TITLE : height >= 110 ? Type.HEADING : Type.BODY;
        int coin = tall ? 36 : 24;
        int fixed = 2 * padding + name.height() + coin + GLYPH + 3 * 2 + (tall ? Ui.WIDE : 0);
        int head = ICON;
        for (float scale : HEAD_SCALES) {
            if (fixed + ICON * scale <= height) {
                head = Math.round(ICON * scale);
                break;
            }
        }
        return new Column(padding, head, name, coin, tall, Math.max(0, height - fixed - head) / 4);
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final int pointed;
        private final Places at;

        Painter(GuiGraphics g, Font font, int pointed, Places at) {
            this.g = g;
            this.font = font;
            this.pointed = pointed;
            this.at = at;
        }

        void draw() {
            if (terms == null) {
                onlyMessage();
            } else {
                stage(terms);
                player(at.left(), terms.creator(), terms.creator(), List.of("Wins on"), !terms.heads(), terms.stake());
                player(at.right(), "", "You", List.of("You win on", "Wins on"), terms.heads(), terms.stake());
                int y = at.notes().y();
                for (int i = 0; i < terms.notes().size() && i < MOST_NOTES; i++) {
                    line(terms.notes().get(i), at.notes().x(), y, at.notes().width(), Type.BODY, UiPalette.MUTED);
                    y += Ui.LINE;
                }
            }
            int color = message.isEmpty() ? UiPalette.TEXT : message.equals(FLIPPING) ? UiPalette.GOLD : UiPalette.RED;
            Ui.text(g, font, title(), at.title(), at.title().height() == Type.HERO.height() ? Type.HERO : Type.TITLE, Align.CENTER, color);
            for (Cell cell : layout.cells()) {
                actions.stream().filter(action -> action.slot() == cell.slot()).findFirst().ifPresent(action -> action(action, cell));
            }
        }

        private void onlyMessage() {
            Rect area = new Rect(at.left().x(), at.left().y(), at.right().right() - at.left().x(), at.left().height());
            int size = Math.min(88, Math.min(area.width(), area.height()));
            FlipArt.coin(g, new Rect(area.x() + (area.width() - size) / 2, area.y() + (area.height() - size) / 2, size, size), true);
        }

        private void stage(Terms shown) {
            Rect stage = at.stage();
            Rect wall = new Rect(stage.x(), stage.y(), stage.width(), Math.max(0, stage.height() - at.table() - at.foot()));
            together(() -> {
                g.fill(stage.x(), stage.y(), stage.right(), stage.bottom(), UiPalette.RAISED);
                g.fill(wall.x(), wall.y(), wall.right(), wall.bottom(), WALL);
                for (int y = wall.y() + BOARD; y < wall.bottom(); y += BOARD) {
                    g.fill(wall.x(), y, wall.right(), y + 1, WALL_LINE);
                }
                g.fill(wall.x(), wall.bottom(), wall.right(), wall.bottom() + at.table(), TABLE);
                g.fill(wall.x(), wall.bottom(), wall.right(), wall.bottom() + 2, TABLE_LIGHT);
            });
            int middle = stage.x() + stage.width() / 2;
            int glow = Math.min(wall.width(), wall.height()) / 2;
            if (glow > 0) {
                ShopArt.glow(g, middle, wall.y() + wall.height() / 2, glow, UiPalette.GOLD);
            }

            Type amount = wall.height() >= 85 ? Type.HERO : Type.TITLE;
            int y = wall.y() + (wall.height() >= 140 ? 2 * Ui.NORMAL : wall.height() >= 100 ? Ui.NORMAL : 2);
            line("Winner gets", stage.x() + 2, y, stage.width() - 4, Type.BODY, UiPalette.MUTED);
            y += Ui.LINE;
            Money prize = Money.of(shown.prize());
            DecisionView.coins(g, font, List.of(prize.amount()), new Rect(stage.x() + Ui.SMALL, y, stage.width() - Ui.NORMAL, amount.height()),
                    amount, UiPalette.GOLD);
            y += amount.height() + 2;
            if (!prize.unit().isEmpty()) {
                line(prize.unit(), stage.x() + 2, y, stage.width() - 4, Type.BODY, UiPalette.GOLD);
                y += Ui.LINE;
            }

            int free = wall.bottom() - y;
            int scale = free >= 2 * COINS_HEIGHT && stage.width() >= 8 * COINS_WIDTH ? 2 : 1;
            int quarter = stage.width() / 4;
            int pile = free >= COINS_HEIGHT ? scale * COINS_HEIGHT : 0;
            pile(stage.x() + quarter, wall.bottom(), scale, pile, true);
            pile(stage.right() - quarter, wall.bottom(), scale, pile, false);
            int laneY = wall.bottom() - pile - Ui.SMALL - ARROW / 2;
            if (laneY - ARROW / 2 >= y) {
                lane(stage.right() - quarter - ARROW, stage.right() - Ui.NORMAL, laneY);
            }
            int foot = wall.bottom() + at.table() + (at.foot() - GLYPH) / 2;
            int half = stage.width() / 2;
            label(List.of("Already in", "In"), stage.x(), foot, half, UiPalette.GOLD);
            label(message.isEmpty() ? List.of("Goes in when you accept", "If you accept", "On accept") : List.of("Going in"),
                    stage.x() + half, foot, stage.width() - half, UiPalette.TEXT);
        }

        // The number of coins is only a picture; both players put in the same.
        private void pile(int middle, int bottom, int scale, int height, boolean in) {
            if (height == 0) {
                return;
            }
            Rect area = new Rect(middle - COINS_WIDTH * scale / 2, bottom - height, COINS_WIDTH * scale, height);
            CounterArt.coins(g, area, COINS);
            if (!in) {
                g.fill(area.x(), area.y(), area.right(), area.bottom(), MenuPainter.alpha(WALL, NOT_IN_YET));
            }
        }

        private void lane(int from, int to, int y) {
            if (to - from < MIN_LANE) {
                return;
            }
            together(() -> {
                for (int x = from + ARROW + 2; x + DASH <= to; x += DASH_STEP) {
                    g.fill(x, y - 2, x + DASH, y + 2, UiPalette.GOLD);
                }
            });
            CounterArt.arrow(g, new Rect(from, y - ARROW / 2, ARROW, ARROW), UiPalette.GOLD, true);
        }

        private void label(List<String> texts, int x, int y, int width, int color) {
            String text = Ui.fitting(font, texts, width - Ui.SMALL);
            ShopArt.text(g, font, text, x + (width - font.width(text)) / 2, y, 1, color);
        }

        private void player(Rect area, String profile, String name, List<String> winsOn, boolean heads, String stake) {
            Column column = at.column();
            Ui.card(g, area, State.PLAIN, false);
            int left = area.x() + column.padding() / 2;
            int width = area.width() - column.padding();
            int y = area.y() + column.padding() + column.spare() / 2;
            Rect head = new Rect(area.x() + (area.width() - column.head()) / 2, y, column.head(), column.head());
            DecisionView.cube(g, font, profile, head, !profile.isEmpty());
            y += column.head() + 2 + column.spare();
            line(name, left, y, width, column.name(), UiPalette.TEXT);
            y += column.name().height() + 2 + column.spare();
            side(left, y, width, winsOn, heads);
            y += column.coin() + 2 + column.spare();
            if (column.rule()) {
                g.fill(area.x() + Ui.WIDE, y + Ui.SMALL, area.right() - Ui.WIDE, y + Ui.SMALL + 1, UiPalette.BORDER);
                y += Ui.WIDE;
            }
            stake(stake, left, y, width);
        }

        private void side(int left, int y, int width, List<String> winsOn, boolean heads) {
            int coin = at.column().coin();
            int room = width - coin - Ui.SMALL;
            String side = Terms.side(heads);
            String label = Ui.fitting(font, winsOn, room);
            float scale = (coin >= 36 ? Type.TITLE : Type.HEADING).in(font, side, room);
            int text = Math.max(font.width(label), Math.round(font.width(side) * scale));
            int from = left + (width - (scale == 0 ? coin : coin + Ui.SMALL + text)) / 2;
            FlipArt.coin(g, new Rect(from, y, coin, coin), heads);
            if (scale == 0) {
                return;
            }
            int height = Math.round(GLYPH * scale) + (label.isEmpty() ? 0 : Ui.LINE);
            int top = y + (coin - height) / 2;
            int x = from + coin + Ui.SMALL;
            if (!label.isEmpty()) {
                ShopArt.text(g, font, label, x, top, 1, UiPalette.MUTED);
                top += Ui.LINE;
            }
            ShopArt.text(g, font, side, x, top, scale, UiPalette.TEXT);
        }

        private void stake(String stake, int left, int y, int width) {
            String amount = Money.of(stake).amount();
            int label = font.width("Stake") + Ui.NORMAL;
            int value = ShopArt.chipWidth(font, Icon.COIN, amount);
            if (label + value > width) {
                priced = DecisionView.coins(g, font, List.of(amount), new Rect(left, y, width, GLYPH), Type.BODY, UiPalette.GOLD);
                return;
            }
            int from = left + (width - label - value) / 2;
            ShopArt.text(g, font, "Stake", from, y, 1, UiPalette.MUTED);
            ShopArt.chip(g, font, Icon.COIN, amount, from + label, y, UiPalette.GOLD);
        }

        private void line(String value, int left, int y, int width, Type type, int color) {
            Ui.text(g, font, value, new Rect(left, y, width, type.height()), type, Align.CENTER, color);
        }

        private void action(MenuEntry action, Cell cell) {
            boolean accept = accepts(action);
            List<String> labels = !accept ? terms == null ? List.of("Back to lobby", "Back") : List.of(CANCEL) : !priced ? List.of(ACCEPT)
                    : List.of("Accept for " + terms.stake(), "Accept for " + Money.of(terms.stake()).amount(), ACCEPT);
            Look look = accept && !priced ? Look.OFF : accept || terms == null ? Look.PRIMARY : Look.QUIET;
            Ui.button(g, font, new Rect(cell.x(), cell.y(), cell.width(), cell.height()), null, labels, look, cell.slot() == pointed);
        }

        // On its own every fill is a draw call; this makes it one for the whole part.
        @SuppressWarnings("deprecation")
        private void together(Runnable fills) {
            g.drawManaged(fills);
        }
    }
}
