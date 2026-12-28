package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import com.senne.betterui.ShopFacts.Money;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jetbrains.annotations.Nullable;

/** The question before a coinflip: both players with their side and stake, and what the winner gets. */
final class CoinAcceptView implements MenuView {
    private static final int NONE = -1;
    private static final int ACCEPT_SLOT = 11;
    private static final int ITEM = 13;
    private static final String ACCEPT = "Accept";
    private static final String FLIPPING = "Flipping...";
    private static final String GONE = "That challenge is no longer open";

    private static final int GAP = 4;
    private static final int LINE = 10;
    private static final int GLYPH = 8;
    private static final int ICON = 16;
    private static final String ELLIPSIS = "...";

    private static final int ROOMY = 240;
    private static final int LARGE = 300;
    private static final int MAX_PANEL = 200;
    private static final int FULL_WIDTH = 647;
    private static final int SIDE = 170;
    private static final int BUTTONS_WIDTH = 407;
    private static final int ACCEPT_SHARE = 63;
    private static final int ONE_BUTTON = 139;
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
    private record Column(int padding, int head, int nameHeight, int coin, boolean rule, int spare) {
    }

    private record Places(Rect title, Rect left, Rect stage, Rect right, Column column, int table, int foot, Rect notes) {
    }

    private final ItemStack unknownHead = new ItemStack(Items.PLAYER_HEAD);
    @Nullable
    private ItemStack ownHead;
    private ItemStack creatorHead = unknownHead;
    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);
    private List<MenuEntry> actions = List.of();
    // Stays while the server flips, because its menu then only says that.
    @Nullable
    private Terms terms;
    private String message = "";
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
        if (terms != null || !message.isEmpty()) {
            int buttonHeight = area.height() >= LARGE ? 36 : area.height() >= ROOMY ? 28 : area.height() >= 140 ? 20 : FlatButton.HEIGHT;
            places = places(new Rect(area.x(), area.y(), area.width(), area.height() - buttonHeight - GAP));
            if (terms != null && message.isEmpty()) {
                Rect left = places.left();
                cells.add(cell(ITEM, new Rect(left.x(), left.y(), left.width(), Math.min(left.height(), places.column().head() + 2 * GAP))));
            }
            int width = Math.min(area.width(), actions.size() == 1 ? ONE_BUTTON : BUTTONS_WIDTH);
            placeActions(cells, new Rect(area.x() + (area.width() - width) / 2, area.bottom() - buttonHeight, width, buttonHeight));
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
        return !shift && actions.stream().anyMatch(action -> action.slot() == slot) ? slot : NONE;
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
        if (id != ACCEPT_SLOT || terms == null || actions.stream().noneMatch(CoinAcceptView::accepts)) {
            return List.of();
        }
        return List.of("Accept for " + terms.stake(), title(), "You win on " + Terms.side(terms.heads()), "Winner gets " + terms.prize());
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (places == null) {
            return;
        }
        if (message.isEmpty()) {
            creatorHead = stacks.apply(ITEM);
        }
        new Painter(g, UiFonts.select(font), pointed, places).draw();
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

    private void placeActions(List<Cell> cells, Rect row) {
        int left = row.x();
        for (int i = 0; i < actions.size(); i++) {
            int right = i == actions.size() - 1 ? row.right() : row.x() + row.width() * ACCEPT_SHARE / 100;
            cells.add(cell(actions.get(i).slot(), new Rect(left, row.y(), right - left, row.height())));
            left = right + GAP;
        }
    }

    private Places places(Rect area) {
        boolean roomy = area.height() >= 200;
        Rect title = new Rect(area.x(), area.y(), area.width(), roomy ? 3 * GLYPH : 2 * GLYPH);
        int top = title.bottom() + (roomy ? 3 * GAP : GAP + 2);
        int notes = terms == null ? 0 : Math.min(MOST_NOTES, terms.notes().size()) * LINE;
        int room = Math.max(0, area.bottom() - top - notes);
        int height = Math.min(room, MAX_PANEL);
        top += (room - height) / 3;
        int width = Math.min(SIDE, area.width() * SIDE / FULL_WIDTH);
        Rect left = new Rect(area.x(), top, width, height);
        Rect right = new Rect(area.right() - width, top, width, height);
        Rect stage = new Rect(left.right(), top, right.x() - left.right(), height);
        boolean tall = height >= 150;
        return new Places(title, left, stage, right, column(height), tall ? 10 : 5, tall ? 30 : 12,
                new Rect(area.x(), top + height + GAP, area.width(), notes));
    }

    private static Column column(int height) {
        boolean tall = height >= 150;
        int padding = tall ? 2 * GAP : GAP;
        int name = tall ? 2 * GLYPH : height >= 110 ? 12 : GLYPH;
        int coin = tall ? 36 : 24;
        int fixed = 2 * padding + name + coin + GLYPH + 3 * 2 + (tall ? 3 * GAP : 0);
        int head = ICON;
        for (float scale : HEAD_SCALES) {
            if (fixed + ICON * scale <= height) {
                head = Math.round(ICON * scale);
                break;
            }
        }
        return new Column(padding, head, name, coin, tall, Math.max(0, height - fixed - head) / 4);
    }

    // The tab list has the profile with the skin.
    private ItemStack ownHead() {
        if (ownHead == null) {
            LocalPlayer player = Minecraft.getInstance().player;
            PlayerInfo listed = player == null || player.connection == null ? null : player.connection.getPlayerInfo(player.getUUID());
            if (listed == null) {
                return unknownHead;
            }
            ownHead = new ItemStack(Items.PLAYER_HEAD);
            ownHead.set(DataComponents.PROFILE, new ResolvableProfile(listed.getProfile()));
        }
        return ownHead;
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
                player(at.left(), creatorHead, terms.creator(), List.of("Wins on"), !terms.heads(), terms.stake());
                player(at.right(), ownHead(), "You", List.of("You win on", "Wins on"), terms.heads(), terms.stake());
                int y = at.notes().y();
                for (int i = 0; i < terms.notes().size() && i < MOST_NOTES; i++) {
                    line(terms.notes().get(i), at.notes().x(), y, at.notes().width(), 1, UiPalette.MUTED);
                    y += LINE;
                }
            }
            int color = message.isEmpty() ? UiPalette.TEXT : message.equals(FLIPPING) ? UiPalette.GOLD : UiPalette.RED;
            line(title(), at.title().x(), at.title().y(), at.title().width(), at.title().height() / GLYPH, color);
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

            int amountScale = wall.height() >= 140 ? 4 : wall.height() >= 85 ? 3 : 2;
            int y = wall.y() + (wall.height() >= 140 ? 4 * GAP : wall.height() >= 100 ? 2 * GAP : 2);
            line("Winner gets", stage.x() + 2, y, stage.width() - 4, 1, UiPalette.MUTED);
            y += LINE;
            Money prize = Money.of(shown.prize());
            coins(prize.amount(), stage.x() + GAP, y, stage.width() - 2 * GAP, amountScale);
            y += amountScale * GLYPH + 2;
            if (!prize.unit().isEmpty()) {
                line(prize.unit(), stage.x() + 2, y, stage.width() - 4, 1, UiPalette.GOLD);
                y += LINE;
            }

            int free = wall.bottom() - y;
            int scale = free >= 2 * COINS_HEIGHT && stage.width() >= 8 * COINS_WIDTH ? 2 : 1;
            int quarter = stage.width() / 4;
            int pile = free >= COINS_HEIGHT ? scale * COINS_HEIGHT : 0;
            pile(stage.x() + quarter, wall.bottom(), scale, pile, true);
            pile(stage.right() - quarter, wall.bottom(), scale, pile, false);
            int laneY = wall.bottom() - pile - GAP - ARROW / 2;
            if (laneY - ARROW / 2 >= y) {
                lane(stage.right() - quarter - ARROW, stage.right() - 2 * GAP, laneY);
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
            String text = ShopArt.fitting(font, texts, width - GAP);
            ShopArt.text(g, font, text, x + (width - font.width(text)) / 2, y, 1, color);
        }

        private void player(Rect area, ItemStack head, String name, List<String> winsOn, boolean heads, String stake) {
            Column column = at.column();
            ShopArt.panel(g, area, UiPalette.RAISED, 0);
            int left = area.x() + column.padding() / 2;
            int width = area.width() - column.padding();
            int y = area.y() + column.padding() + column.spare() / 2;
            ShopArt.item(g, font, head, area.x() + (area.width() - column.head()) / 2, y, (float) column.head() / ICON, 0, 0);
            y += column.head() + 2 + column.spare();
            line(name, left, y, width, (float) column.nameHeight() / GLYPH, UiPalette.TEXT);
            y += column.nameHeight() + 2 + column.spare();
            side(left, y, width, winsOn, heads);
            y += column.coin() + 2 + column.spare();
            if (column.rule()) {
                g.fill(area.x() + 3 * GAP, y + GAP, area.right() - 3 * GAP, y + GAP + 1, UiPalette.BORDER);
                y += 3 * GAP;
            }
            stake(stake, left, y, width);
        }

        private void side(int left, int y, int width, List<String> winsOn, boolean heads) {
            int coin = at.column().coin();
            int room = width - coin - GAP;
            String side = Terms.side(heads);
            String label = ShopArt.fitting(font, winsOn, room);
            float scale = coin >= 36 ? ShopArt.scaleFor(font, side, room, 2, 1.5F, 1) : ShopArt.scaleFor(font, side, room, 1.5F, 1);
            int text = Math.max(font.width(label), Math.round(font.width(side) * scale));
            int from = left + (width - (scale == 0 ? coin : coin + GAP + text)) / 2;
            FlipArt.coin(g, new Rect(from, y, coin, coin), heads);
            if (scale == 0) {
                return;
            }
            int height = Math.round(GLYPH * scale) + (label.isEmpty() ? 0 : LINE);
            int top = y + (coin - height) / 2;
            int x = from + coin + GAP;
            if (!label.isEmpty()) {
                ShopArt.text(g, font, label, x, top, 1, UiPalette.MUTED);
                top += LINE;
            }
            ShopArt.text(g, font, side, x, top, scale, UiPalette.TEXT);
        }

        private void stake(String stake, int left, int y, int width) {
            String amount = Money.of(stake).amount();
            int label = font.width("Stake") + 2 * GAP;
            int value = ShopArt.chipWidth(font, Icon.COIN, amount);
            if (label + value > width) {
                coins(amount, left, y, width, 1);
                return;
            }
            int from = left + (width - label - value) / 2;
            ShopArt.text(g, font, "Stake", from, y, 1, UiPalette.MUTED);
            ShopArt.chip(g, font, Icon.COIN, amount, from + label, y, UiPalette.GOLD);
        }

        // An amount gives up its coin and then its size before a digit is lost.
        private void coins(String amount, int left, int y, int width, int most) {
            for (int scale = most; scale > 0; scale--) {
                int coin = (Icon.COIN.width() + 3) * scale;
                int full = coin + font.width(amount) * scale;
                if (full <= width) {
                    int x = left + (width - full) / 2;
                    int top = y + (most - scale) * GLYPH / 2;
                    ShopArt.icon(g, Icon.COIN, x, top, scale, UiPalette.GOLD);
                    ShopArt.text(g, font, amount, x + coin, top, scale, UiPalette.GOLD);
                    return;
                }
            }
            float scale = Math.min(1, (float) width / Math.max(1, font.width(amount)));
            ShopArt.text(g, font, amount, left + (int) ((width - font.width(amount) * scale) / 2),
                    y + (int) ((most - scale) * GLYPH / 2), scale, UiPalette.GOLD);
        }

        // In the middle, smaller when it is long; only a name or a note is ever cut off.
        private void line(String value, int left, int y, int width, float most, int color) {
            float scale = most;
            while (scale > 1 && font.width(value) * scale > width) {
                scale = Math.max(1, scale - 0.5F);
            }
            String text = fit(value, width, scale);
            ShopArt.text(g, font, text, left + (int) ((width - font.width(text) * scale) / 2),
                    y + (int) ((most - scale) * GLYPH / 2), scale, color);
        }

        private String fit(String value, int width, float scale) {
            if (font.width(value) * scale <= width) {
                return value;
            }
            int head = width - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + ELLIPSIS;
        }

        private void action(MenuEntry action, Cell cell) {
            String name = MenuPainter.clean(action.name());
            Rect box = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
            boolean accept = accepts(action);
            List<String> labels = accept ? List.of("Accept for " + terms.stake(), "Accept for " + Money.of(terms.stake()).amount(), ACCEPT)
                    : List.of(name);
            ShopArt.button(g, font, box, null, labels, accept ? Look.PRIMARY : Look.QUIET, cell.slot() == pointed);
        }

        // On its own every fill is a draw call; this makes it one for the whole part.
        @SuppressWarnings("deprecation")
        private void together(Runnable fills) {
            g.drawManaged(fills);
        }
    }
}
