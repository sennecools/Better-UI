package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** The economy menu: what you own on top, and below it one picture for every place to go. */
final class EconomyView implements MenuView {
    private static final int NONE = -1;
    private static final int PLAYER = 4;
    private static final int CLOSE = 22;
    private static final int LINKS = 5;
    private static final String BALANCE = "Balance: ";
    private static final String FORBIDDEN = "You don't have permission";
    private static final List<String> LOCKED = List.of(FORBIDDEN, "No permission");
    private static final List<String> CLOSE_LABELS = List.of("✕ Close", "Close");

    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final int GAP = 4;
    private static final int OVER_ITEMS = 200;
    private static final int TALL_FROM = 300;
    private static final int HEADINGS_FROM = 165;
    private static final int WIDE_FROM = 500;
    // The widths of the three columns of the sketch.
    private static final int MARKET_SHARE = 230;
    private static final int SHOP_SHARE = 198;
    private static final int EARN_SHARE = 194;
    private static final int ALL_SHARES = MARKET_SHARE + SHOP_SHARE + EARN_SHARE;
    private static final int NAMED_FROM = 36;
    private static final int ROOMY_PURSE = 50;
    private static final int CLOSED_SHADE = 0xA6;

    private static final float[] NAME_SCALES = {2, 1.5F, 1};
    private static final float[] BALANCE_SCALES = {3, 2, 1.5F, 1, 0.75F};
    private static final float MOST_GOODS = 2.5F;
    private static final float MOST_CHEST = 3;

    private static final int GOLD_FILL = 0xFF2A2618;
    private static final int WALL = 0xFF1A130E;
    private static final int WALL_LINE = 0xFF120D09;
    private static final int WALL_BOARD = 8;
    private static final int SHELF = 0xFF6B4A2B;
    private static final int SHELF_LIGHT = 0xFF8A6540;
    private static final int YELLOW = 0xFFF7BF2B;
    private static final int GREEN = 0xFF587A1C;
    private static final int STRIPE = 23;

    private static final int[] TOWERS = {2, 5, 8, 6, 9, 4, 1};
    private static final int TOWER_STEP = 13;
    private static final int COIN_RISE = 3;
    private static final int HEAP_WIDTH = 90;
    private static final int HEAP_HEIGHT = 33;
    private static final int PILE_WIDTH = 32;
    private static final int PILE = 8;
    private static final List<Dab> COIN = List.of(
            new Dab(2, 0, 7, 0xFFFFF0A6), new Dab(9, 0, 1, 0xFFF7BF45),
            new Dab(0, 1, 2, 0xFFFFF0A6), new Dab(2, 1, 2, 0xFFF7BF45), new Dab(4, 1, 4, 0xFFD9912B), new Dab(8, 1, 4, 0xFFF7BF45),
            new Dab(0, 2, 4, 0xFFF7BF45), new Dab(4, 2, 4, 0xFFD9912B), new Dab(8, 2, 4, 0xFFF7BF45),
            new Dab(0, 3, 2, 0xFFC97F22), new Dab(2, 3, 8, 0xFFF7BF45), new Dab(10, 3, 2, 0xFFC97F22),
            new Dab(0, 4, 2, 0xFF8A4F14), new Dab(2, 4, 8, 0xFFC97F22), new Dab(10, 4, 2, 0xFF8A4F14),
            new Dab(2, 5, 8, 0xFF8A4F14));

    private static final int PIG_SIZE = 8;
    private static final int PIG_SKIN = 0xFFF0A5A2;
    private static final List<Dab> PIG = List.of(
            new Dab(0, 0, 8, 0xFFF7BBB8), new Dab(0, 7, 8, 0xFFD98B88),
            new Dab(0, 3, 1, 0xFF1B1B1B), new Dab(1, 3, 1, 0xFFFFFFFF), new Dab(6, 3, 1, 0xFFFFFFFF), new Dab(7, 3, 1, 0xFF1B1B1B),
            new Dab(2, 4, 4, 0xFFE58F8C), new Dab(2, 5, 1, 0xFF8E3F42), new Dab(3, 5, 2, 0xFFE58F8C), new Dab(5, 5, 1, 0xFF8E3F42),
            new Dab(2, 6, 4, 0xFFC97572));

    private record Dab(int x, int y, int width, int color) {
    }

    /** A server has either Coinflip or Games. Known is its text with a plainer one here; any other text is shown as it was sent. */
    private enum Place {
        MARKET(10, "Market", "Browse player and server shops", List.of("Market"), List.of("Player and server shops", "All shops")),
        SHOP(11, "My Shop", "Manage your listings", List.of("My shop"), List.of("Manage your listings", "Your listings")),
        INBOX(12, "Inbox", "Claim waiting items", List.of("Inbox"), List.of("Claim waiting items", "Waiting items")),
        DAILY(14, "Daily Reward", "Claim and view your streak", List.of("Daily reward", "Daily"),
                List.of("Claim and see your streak", "Claim your reward", "Your streak")),
        COINFLIP(16, "Coinflip", "Wager against other players", List.of("Coinflip"),
                List.of("Bet against other players", "Bet against players")),
        GAMES(16, "Games", "Play against other players", List.of("Games"),
                List.of("Play against other players", "Play against players"));

        private final int slot;
        private final String sent;
        private final String known;
        private final List<String> names;
        private final List<String> texts;

        Place(int slot, String sent, String known, List<String> names, List<String> texts) {
            this.slot = slot;
            this.sent = sent;
            this.known = known;
            this.names = names;
            this.texts = texts;
        }
    }

    private record Door(List<String> texts, boolean open) {
        static Door of(Place place, String lore) {
            return lore.equals(FORBIDDEN) ? new Door(LOCKED, false)
                    : new Door(lore.equals(place.known) ? place.texts : List.of(lore.replace('\n', ' ')), true);
        }
    }

    /** The amount stands large and its unit small behind it; an amount in an unknown form is shown whole. */
    private record Hub(String player, String balance, String amount, String unit, Map<Place, Door> doors) {
        // Anything more or less than the known items keeps the ordinary cards, so no link gets lost.
        @Nullable
        static Hub of(List<MenuEntry> entries) {
            Map<Integer, MenuEntry> bySlot = new HashMap<>();
            entries.forEach(entry -> bySlot.put(entry.slot(), entry));
            MenuEntry player = bySlot.get(PLAYER);
            MenuEntry close = bySlot.get(CLOSE);
            if (bySlot.size() != LINKS + 2 || player == null || close == null || !close.name().equals("Close")
                    || !player.lore().startsWith(BALANCE) || player.lore().contains("\n")) {
                return null;
            }
            String balance = player.lore().substring(BALANCE.length()).strip();
            if (balance.isEmpty()) {
                return null;
            }
            Map<Place, Door> doors = new EnumMap<>(Place.class);
            for (Place place : Place.values()) {
                MenuEntry entry = bySlot.get(place.slot);
                if (entry != null && entry.name().equals(place.sent)) {
                    doors.put(place, Door.of(place, entry.lore()));
                }
            }
            if (doors.size() != LINKS) {
                return null;
            }
            DailyCalendar.Money money = DailyCalendar.Money.of(balance);
            return new Hub(player.name(), balance, money == null ? balance : money.before() + money.number(),
                    money == null ? "" : money.after().strip(), doors);
        }
    }

    /** How the lower part of a door is written: its height, the margins and where the text under the name starts. */
    private record Lettering(int height, int pad, int arrow, float name, int text) {
        private static final Lettering LARGE = new Lettering(42, 12, 2, 2, 15);
        private static final Lettering MEDIUM = new Lettering(28, 7, 1, 1.5F, 11);
        private static final Lettering SMALL = new Lettering(14, 4, 1, 1, 0);

        static Lettering in(int door) {
            return door >= 90 ? LARGE : door >= 60 ? MEDIUM : SMALL;
        }

        private int nameBottom() {
            return text == 0 ? 3 : text + (arrow > 1 ? GAP : 2);
        }

        private int room(int width) {
            return width - 2 * pad - Icon.RIGHT.width() * arrow - GAP;
        }
    }

    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);
    private static final MenuLayout EMPTY = new MenuLayout(List.of(), 0, 1, null);

    private final List<List<ItemStack>> goods = List.of(
            List.of(new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.REDSTONE_LAMP), new ItemStack(Items.GOLDEN_CARROT),
                    new ItemStack(Items.ENDER_PEARL)),
            List.of(new ItemStack(Items.OAK_LOG), new ItemStack(Items.BREAD), new ItemStack(Items.DIAMOND),
                    new ItemStack(Items.QUARTZ_BLOCK)));
    private final ItemStack barrel = new ItemStack(Items.BARREL);
    private final ItemStack chest = new ItemStack(Items.ENDER_CHEST);

    @Nullable
    private Hub hub;
    private final Map<Place, Rect> boxes = new EnumMap<>(Place.class);
    private Rect purse = NOWHERE;
    private Rect close = NOWHERE;
    private int headingsTop = NONE;
    private Lettering lettering = Lettering.SMALL;

    /** Whether these are exactly the player, the five links and the close button. */
    static boolean supports(List<MenuEntry> entries) {
        return Hub.of(entries) != null;
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        hub = Hub.of(entries);
        boxes.clear();
        if (hub == null) {
            return EMPTY;
        }
        place(area);
        List<Cell> cells = new ArrayList<>();
        boxes.forEach((place, box) -> cells.add(cell(place.slot, box)));
        cells.add(cell(PLAYER, purse));
        cells.add(cell(CLOSE, close));
        return new MenuLayout(cells, 0, 1, null);
    }

    private void place(Rect area) {
        boolean tall = area.height() >= TALL_FROM;
        boolean headed = area.height() >= HEADINGS_FROM;
        int foot = tall ? 26 : FlatButton.HEIGHT;
        close = new Rect(area.x(), area.bottom() - foot, Math.min(tall ? 80 : 60, area.width()), foot);
        purse = new Rect(area.x(), area.y(), area.width(), tall ? 62 : Math.max(20, area.height() * 18 / 100));
        headingsTop = headed ? purse.bottom() + (tall ? 9 : 5) : NONE;
        int top = headed ? headingsTop + GLYPH + (tall ? 8 : 3) : purse.bottom() + GAP;
        int full = close.y() - (tall ? 10 : GAP) - top;
        int half = (full - (tall ? 2 * GAP : GAP)) / 2;
        int lower = top + full - half;
        lettering = Lettering.in(half);

        boolean wide = area.width() >= WIDE_FROM;
        int gap = wide ? 2 * GAP : GAP;
        int groupGap = wide ? 17 : GAP + 2;
        int room = area.width() - gap - groupGap;
        int market = room * MARKET_SHARE / ALL_SHARES;
        int shop = room * SHOP_SHARE / ALL_SHARES;
        int second = area.x() + market + gap;
        int third = second + shop + groupGap;
        int earn = area.right() - third;
        boxes.put(Place.MARKET, new Rect(area.x(), top, market, full));
        boxes.put(Place.SHOP, new Rect(second, top, shop, half));
        boxes.put(Place.INBOX, new Rect(second, lower, shop, half));
        boxes.put(Place.DAILY, new Rect(third, top, earn, half));
        boxes.put(hub.doors().containsKey(Place.GAMES) ? Place.GAMES : Place.COINFLIP, new Rect(third, lower, earn, half));
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        return !shift && hub != null && (slot == CLOSE || open(slot)) ? slot : NONE;
    }

    private boolean open(int slot) {
        Place place = at(slot);
        return place != null && hub.doors().get(place).open();
    }

    @Nullable
    private Place at(int slot) {
        for (Place place : hub.doors().keySet()) {
            if (place.slot == slot) {
                return place;
            }
        }
        return null;
    }

    @Override
    public void reset() {
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (hub == null) {
            return List.of();
        }
        if (id == PLAYER) {
            return List.of(hub.player(), BALANCE + hub.balance());
        }
        Place place = at(id);
        if (place == null) {
            return List.of();
        }
        String text = hub.doors().get(place).texts().getFirst();
        return text.isBlank() ? List.of(place.names.getFirst()) : List.of(place.names.getFirst(), text);
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (hub != null) {
            new Painter(g, UiFonts.select(font), hub, stacks.apply(PLAYER), pointed).draw();
        }
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private static Rect middle(Rect area, int width, int height) {
        return new Rect(area.x() + (area.width() - width) / 2, area.y() + (area.height() - height) / 2, width, height);
    }

    /** In half steps, so the pixels of an item stay even. */
    private static float itemScale(int room, float most) {
        return Math.min(most, room * 2 / ITEM / 2F);
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final Hub shown;
        private final ItemStack head;
        private final int pointed;

        Painter(GuiGraphics g, Font font, Hub shown, ItemStack head, int pointed) {
            this.g = g;
            this.font = font;
            this.shown = shown;
            this.head = head;
            this.pointed = pointed;
        }

        void draw() {
            purse();
            if (headingsTop >= 0) {
                heading(List.of("Buy and sell", "Trade"), boxes.get(Place.MARKET).x(), boxes.get(Place.SHOP).right());
                heading(List.of("Earn and play", "Earn"), boxes.get(Place.DAILY).x(), boxes.get(Place.DAILY).right());
            }
            float nameScale = nameScale();
            boxes.forEach((place, box) -> door(place, box, nameScale));
            ShopArt.button(g, font, close, null, CLOSE_LABELS, Look.QUIET, pointed == CLOSE);
        }

        private void purse() {
            ShopArt.panel(g, purse, GOLD_FILL, UiPalette.GOLD);
            int height = purse.height();
            boolean named = height >= NAMED_FROM;
            boolean roomy = height >= ROOMY_PURSE;
            int size = roomy ? height - 24 : height - 8;
            int pad = roomy ? 12 : GAP;
            ShopArt.head(g, font, shown.player(), purse.x() + pad, purse.y() + (height - size) / 2, size);

            int left = purse.x() + pad + size + pad;
            int room = purse.right() - pad - left;
            float heap = (height - 10) * 2 / HEAP_HEIGHT / 2F;
            int coins = heap >= 1 ? Math.round(HEAP_WIDTH * heap) : PILE_WIDTH;
            int most = height - 10 - (named ? GLYPH : 0);
            float scale = balanceScale(room - coins - pad, most);
            boolean pictured = scale >= 1;
            if (pictured) {
                coins(new Rect(purse.right() - pad - coins, purse.y() + 3, coins, height - 6), heap);
            } else {
                scale = balanceScale(room, most);
            }
            if (scale == 0) {
                scale = Math.min(BALANCE_SCALES[BALANCE_SCALES.length - 1], (float) room / Math.max(1, balanceWidth(1)));
            }
            int block = (named ? GLYPH + GAP : 0) + Math.round(GLYPH * scale);
            int y = purse.y() + (height - block) / 2;
            if (named) {
                int free = pictured ? room - coins - pad : room;
                ShopArt.text(g, font, font.plainSubstrByWidth(shown.player(), free), left, y, 1, UiPalette.MUTED);
                y += GLYPH + GAP;
            }
            balance(left, y, scale);
        }

        private float balanceScale(int room, int height) {
            for (float scale : BALANCE_SCALES) {
                if (GLYPH * scale <= height && balanceWidth(scale) <= room) {
                    return scale;
                }
            }
            return 0;
        }

        private int balanceWidth(float scale) {
            return (int) Math.ceil(font.width(shown.amount()) * scale
                    + (shown.unit().isEmpty() ? 0 : unitGap(scale) + font.width(shown.unit()) * unitScale(scale)));
        }

        private static float unitGap(float scale) {
            return GAP * Math.min(2, scale);
        }

        private static float unitScale(float scale) {
            return scale > 1 ? Math.max(1, scale / 2) : scale;
        }

        private void balance(int left, int y, float scale) {
            ShopArt.text(g, font, shown.amount(), left, y, scale, UiPalette.GOLD);
            if (!shown.unit().isEmpty()) {
                float unit = unitScale(scale);
                int x = left + (int) (font.width(shown.amount()) * scale + unitGap(scale));
                ShopArt.text(g, font, shown.unit(), x, y + (int) ((GLYPH - 1) * (scale - unit)), unit, UiPalette.GOLD);
            }
        }

        // Only a picture: the number of coins says nothing about the balance.
        private void coins(Rect area, float scale) {
            glow(area, UiPalette.GOLD);
            if (scale < 1) {
                CounterArt.coins(g, area, PILE);
                return;
            }
            Rect heap = middle(area, Math.round(HEAP_WIDTH * scale), Math.round(HEAP_HEIGHT * scale));
            g.pose().pushPose();
            g.pose().translate(heap.x(), heap.y(), 0);
            g.pose().scale(scale, scale, 1);
            together(() -> {
                for (int tower = 0; tower < TOWERS.length; tower++) {
                    for (int coin = 0; coin < TOWERS[tower]; coin++) {
                        int x = tower * TOWER_STEP;
                        int y = HEAP_HEIGHT - 6 - coin * COIN_RISE;
                        for (Dab dab : COIN) {
                            g.fill(x + dab.x(), y + dab.y(), x + dab.x() + dab.width(), y + dab.y() + 1, dab.color());
                        }
                    }
                }
            });
            g.pose().popPose();
        }

        private void heading(List<String> texts, int left, int right) {
            String text = ShopArt.fitting(font, texts, right - left);
            ShopArt.text(g, font, text, left, headingsTop, 1, UiPalette.MUTED);
            int line = left + (text.isEmpty() ? 0 : font.width(text) + 2 * GAP);
            if (line < right) {
                g.fill(line, headingsTop + GAP, right, headingsTop + GAP + 1, UiPalette.BORDER);
            }
        }

        /** The same for every door, so none looks more important because its name is short. */
        private float nameScale() {
            for (float scale : NAME_SCALES) {
                if (scale <= lettering.name() && boxes.entrySet().stream().allMatch(box ->
                        font.width(box.getKey().names.getFirst()) * scale <= lettering.room(box.getValue().width()))) {
                    return scale;
                }
            }
            return 1;
        }

        private void door(Place place, Rect box, float nameScale) {
            Door door = shown.doors().get(place);
            boolean hovered = door.open() && pointed == place.slot;
            int fill = hovered ? UiPalette.HOVER : UiPalette.RAISED;
            ShopArt.panel(g, box, fill, hovered || door.open() && place == Place.MARKET ? UiPalette.CYAN : 0);
            Rect picture = new Rect(box.x() + 1, box.y() + 1, box.width() - 2, box.height() - lettering.height() - 1);
            switch (place) {
                case MARKET -> stall(picture, YELLOW, picture.height() * 14 / 100, goods);
                case SHOP -> stall(picture, GREEN, picture.height() * 22 / 100, List.of(List.of(barrel, head, barrel)));
                case INBOX -> inbox(picture);
                case DAILY -> daily(picture);
                case COINFLIP -> coinflip(picture);
                case GAMES -> games(picture);
            }
            if (!door.open()) {
                g.fill(picture.x(), picture.y(), picture.right(), picture.bottom(), OVER_ITEMS, MenuPainter.alpha(fill, CLOSED_SHADE));
            }
            caption(place, door, box, nameScale);
        }

        private void caption(Place place, Door door, Rect box, float scale) {
            int left = box.x() + lettering.pad();
            int room = lettering.room(box.width());
            String name = ShopArt.fitting(font, place.names, (int) (room / scale));
            int y = box.bottom() - lettering.nameBottom() - Math.round(GLYPH * scale);
            ShopArt.text(g, font, name, left, y, scale, door.open() ? UiPalette.TEXT : UiPalette.DISABLED);
            if (lettering.text() > 0) {
                ShopArt.text(g, font, ShopArt.fitting(font, door.texts(), room), left, box.bottom() - lettering.text(), 1,
                        door.open() ? UiPalette.MUTED : UiPalette.RED);
            }
            if (door.open()) {
                int arrow = lettering.arrow();
                int color = place == Place.MARKET || place == Place.SHOP || place == Place.INBOX ? UiPalette.CYAN : UiPalette.GOLD;
                ShopArt.icon(g, Icon.RIGHT, box.right() - lettering.pad() - Icon.RIGHT.width() * arrow,
                        box.bottom() - (lettering.height() + Icon.RIGHT.height() * arrow) / 2, arrow, color);
            }
        }

        private void stall(Rect box, int color, int awning, List<List<ItemStack>> rows) {
            int row = (box.height() - awning) / rows.size();
            int shelf = row >= 60 ? 8 : row >= 40 ? 6 : row >= 24 ? 4 : 2;
            int first = box.bottom() - row * rows.size();
            together(() -> {
                g.fill(box.x(), box.y(), box.right(), box.bottom(), WALL);
                for (int y = first + WALL_BOARD; y < box.bottom(); y += WALL_BOARD) {
                    g.fill(box.x(), y, box.right(), y + 1, WALL_LINE);
                }
                for (int i = 1; i <= rows.size(); i++) {
                    int top = first + i * row - shelf;
                    g.fill(box.x(), top, box.right(), top + shelf, SHELF);
                    g.fill(box.x(), top, box.right(), top + Math.max(1, shelf / 4), SHELF_LIGHT);
                }
                int stripes = Math.max(4, box.width() / STRIPE);
                for (int i = 0; i < stripes; i++) {
                    int from = box.x() + i * box.width() / stripes;
                    int to = box.x() + (i + 1) * box.width() / stripes;
                    g.fill(from, box.y(), to, first, i % 2 == 0 ? color : UiPalette.TEXT);
                    g.fill(from, first - 2, to, first, MenuPainter.alpha(UiPalette.BACKDROP, 0x40));
                }
            });
            glow(new Rect(box.x(), first, box.width(), box.bottom() - first), UiPalette.GOLD);
            for (int i = 0; i < rows.size(); i++) {
                goods(rows.get(i), box, first + (i + 1) * row - shelf, row - shelf - 1);
            }
        }

        private void goods(List<ItemStack> stacks, Rect box, int bottom, int height) {
            float scale = itemScale(Math.min(height, box.width() / stacks.size() - 2), MOST_GOODS);
            int size = Math.round(ITEM * scale);
            if (size == 0) {
                return;
            }
            for (int i = 0; i < stacks.size(); i++) {
                int center = box.x() + (2 * i + 1) * box.width() / (2 * stacks.size());
                ShopArt.item(g, font, stacks.get(i), center - size / 2, bottom - size, scale, 0, 0);
            }
        }

        private void inbox(Rect box) {
            glow(box, UiPalette.CYAN);
            float scale = itemScale(Math.min(box.width(), box.height()) - GAP, MOST_CHEST);
            int size = Math.round(ITEM * scale);
            if (size > 0) {
                Rect place = middle(box, size, size);
                ShopArt.item(g, font, chest, place.x(), place.y(), scale, 0, 0);
            }
        }

        private void daily(Rect box) {
            glow(box, UiPalette.GOLD);
            int height = box.height() - GAP;
            int gold = Math.min(height * 36 / 32, box.width() * 56 / 100);
            int fire = Math.min(height * 34 / 43, box.width() * 36 / 100);
            Rect both = middle(box, gold + GAP + fire, height);
            CounterArt.chest(g, new Rect(both.x(), both.y(), gold, height), true);
            CounterArt.flame(g, new Rect(both.right() - fire, both.y(), fire, height));
        }

        private void coinflip(Rect box) {
            glow(box, UiPalette.GOLD);
            int size = Math.min((box.height() - GAP) * 10 / 11, (box.width() - GAP) * 6 / 11);
            int step = size * 5 / 6;
            Rect both = middle(box, size + step, size + size / 10);
            FlipArt.coin(g, new Rect(both.x() + step, both.y(), size, size), false);
            FlipArt.coin(g, new Rect(both.x(), both.bottom() - size, size, size), true);
        }

        private void games(Rect box) {
            glow(box, UiPalette.GOLD);
            int height = box.height() - GAP;
            int pixel = Math.max(1, Math.min(height * 5 / 6, box.width() * 2 / 5) / PIG_SIZE);
            int pig = PIG_SIZE * pixel;
            int coin = Math.min(height, box.width() * 2 / 5);
            Rect both = middle(box, coin + GAP + pig, height);
            FlipArt.coin(g, new Rect(both.x(), both.y(), coin, height), true);
            Rect face = new Rect(both.right() - pig, both.y() + (height - pig) / 2, pig, pig);
            together(() -> {
                g.fill(face.x(), face.y(), face.right(), face.bottom(), PIG_SKIN);
                for (Dab dab : PIG) {
                    int x = face.x() + dab.x() * pixel;
                    int y = face.y() + dab.y() * pixel;
                    g.fill(x, y, x + dab.width() * pixel, y + pixel, dab.color());
                }
            });
        }

        private void glow(Rect box, int color) {
            int radius = Math.min(box.width(), box.height()) / 2;
            if (radius > 0) {
                ShopArt.glow(g, box.x() + box.width() / 2, box.y() + box.height() / 2, radius, color);
            }
        }

        // On its own every fill is a draw call; this makes it one for the whole picture.
        @SuppressWarnings("deprecation")
        private void together(Runnable fills) {
            g.drawManaged(fills);
        }
    }
}
