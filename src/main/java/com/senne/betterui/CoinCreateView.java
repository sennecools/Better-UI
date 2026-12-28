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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** A new coinflip: your side of the coin, what you both put in, and what the winner gets for it. */
final class CoinCreateView implements MenuView {
    /** The side you already have; pressing it changes nothing. */
    static final int CHOSEN_SIDE = FIRST_VIRTUAL;

    private static final int NONE = -1;
    private static final int BALANCE = 4;
    private static final int SIDE = 10;
    private static final int FIRST_PRESET = 12;
    private static final int CUSTOM = 16;
    private static final int BACK = 18;
    private static final int CREATE = 22;
    private static final int SLOTS_WITHOUT_PRESETS = 5;
    private static final String CREATING = "Creating...";
    private static final Pattern EXPIRES = Pattern.compile("Expires after (\\d{1,18})s");

    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final int GAP = 4;
    private static final int COIN_STEP = 11;
    private static final int TALL_FROM = 300;
    private static final int MEDIUM_FROM = 240;
    // The widths of the two panels of the sketch.
    private static final int SIDE_SHARE = 262;
    private static final int ALL_SHARES = 639;
    private static final int TABLE_FROM = 60;
    private static final int WIDE_TABLE_FROM = 400;
    private static final int STAKES_FROM = 500;
    private static final int TABLE_FOOT = 26;
    private static final int ONE_STACK = 3;

    private static final int CHOSEN_FILL = 0xFF16303F;
    private static final int WALL = 0xFF1A130E;
    private static final int WALL_LINE = 0xFF120D09;
    private static final int WALL_BOARD = 8;
    private static final int LEDGE = 0xFF6B4A2B;
    private static final int LEDGE_LIGHT = 0xFF8A6540;
    private static final int STRANGER = 0xFF6C7CA0;
    private static final int UNCHOSEN_SHADE = 0x8C;
    private static final int POINTED_SHADE = 0x40;

    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);
    private static final MenuLayout EMPTY = new MenuLayout(List.of(), 0, 1, null);

    /** An amount as the server wrote it; one in an unknown form has no unit. */
    private record Amount(String text, String number, String unit, @Nullable DailyCalendar.Money money) {
        static Amount of(String text) {
            DailyCalendar.Money money = DailyCalendar.Money.of(text);
            return money == null ? new Amount(text, text, "", null)
                    : new Amount(text, money.before() + money.number(), money.after().strip(), money);
        }

        private boolean lessThan(Amount other) {
            return money != null && other.money != null && money.value().compareTo(other.money.value()) < 0;
        }
    }

    private record Terms(boolean heads, Amount stake, Amount winner, String seconds) {
        @Nullable
        static Terms of(String lore) {
            String[] lines = lore.split("\n");
            if (lines.length != 4) {
                return null;
            }
            String stake = fact(lines[0], "Stake: ");
            String side = fact(lines[1], "Side: ");
            String winner = fact(lines[2], "Winner receives: ");
            Matcher expires = EXPIRES.matcher(lines[3]);
            return stake == null || winner == null || !sides(side) || !expires.matches() ? null
                    : new Terms(side.equals("Heads"), Amount.of(stake), Amount.of(winner), expires.group(1));
        }

        private String time() {
            return seconds + (seconds.equals("1") ? " second" : " seconds");
        }
    }

    /** What the menu offers; the terms are missing while the server creates the coinflip. */
    private record Offer(Amount balance, boolean heads, List<Amount> presets, Amount least, Amount most, @Nullable Terms terms) {
        // Anything more or less than the known items keeps the ordinary cards, so nothing gets lost.
        @Nullable
        static Offer of(List<MenuEntry> entries) {
            Map<Integer, MenuEntry> bySlot = new HashMap<>();
            entries.forEach(entry -> bySlot.put(entry.slot(), entry));
            List<Amount> presets = presets(bySlot);
            String balance = lore(bySlot, BALANCE, "Your balance");
            String range = lore(bySlot, CUSTOM, "Custom amount");
            String create = lore(bySlot, CREATE, "Create challenge");
            boolean creating = "".equals(lore(bySlot, CREATE, CREATING));
            String side = bySlot.containsKey(SIDE) ? fact(bySlot.get(SIDE).name(), "Side: ") : null;
            if (presets.isEmpty() || bySlot.size() != SLOTS_WITHOUT_PRESETS + presets.size() || balance == null || balance.isBlank()
                    || balance.contains("\n") || range == null || !sides(side) || !"".equals(lore(bySlot, BACK, "Back"))
                    || create == null && !creating) {
                return null;
            }
            String[] limits = range.split("\n");
            String least = fact(limits[0], "Min: ");
            String most = limits.length == 2 ? fact(limits[1], "Max: ") : null;
            Terms terms = creating ? null : Terms.of(create);
            boolean heads = side.equals("Heads");
            if (least == null || most == null || !creating && (terms == null || terms.heads() != heads)) {
                return null;
            }
            return new Offer(Amount.of(balance), heads, presets, Amount.of(least), Amount.of(most), terms);
        }

        private static List<Amount> presets(Map<Integer, MenuEntry> bySlot) {
            List<Amount> presets = new ArrayList<>();
            for (int slot = FIRST_PRESET; slot < CUSTOM && bySlot.containsKey(slot); slot++) {
                MenuEntry entry = bySlot.get(slot);
                if (!entry.lore().isEmpty()) {
                    return List.of();
                }
                presets.add(Amount.of(entry.name()));
            }
            return List.copyOf(presets);
        }

        private List<String> range() {
            return List.of(least.number() + " to " + most.text(), least.number() + " to " + most.number());
        }
    }

    @Nullable
    private Offer offer;
    // While it is being created the server leaves the terms out, but they are still those of the last click.
    @Nullable
    private Terms terms;

    private boolean tall;
    private int pad;
    private Rect heading = NOWHERE;
    private Rect sidePanel = NOWHERE;
    private Rect headsBox = NOWHERE;
    private Rect tailsBox = NOWHERE;
    private Rect stakePanel = NOWHERE;
    private Rect stakeBox = NOWHERE;
    private final List<Rect> presetBoxes = new ArrayList<>();
    private Rect scene = NOWHERE;
    private Rect note = NOWHERE;
    private Rect create = NOWHERE;
    private Rect back = NOWHERE;

    /** Whether these are exactly the items of a new coinflip, also while it is being created. */
    static boolean supports(List<MenuEntry> entries) {
        return Offer.of(entries) != null;
    }

    private static boolean sides(@Nullable String side) {
        return "Heads".equals(side) || "Tails".equals(side);
    }

    @Nullable
    private static String fact(String line, String prefix) {
        return line.startsWith(prefix) && line.length() > prefix.length() ? line.substring(prefix.length()) : null;
    }

    @Nullable
    private static String lore(Map<Integer, MenuEntry> bySlot, int slot, String name) {
        MenuEntry entry = bySlot.get(slot);
        return entry != null && entry.name().equals(name) ? entry.lore() : null;
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        offer = Offer.of(entries);
        if (offer == null) {
            terms = null;
            return EMPTY;
        }
        if (offer.terms() != null) {
            terms = offer.terms();
        } else if (terms != null && terms.heads() != offer.heads()) {
            terms = null;
        }
        place(area);
        List<Cell> cells = new ArrayList<>();
        cells.add(cell(offer.heads() ? CHOSEN_SIDE : SIDE, headsBox));
        cells.add(cell(offer.heads() ? SIDE : CHOSEN_SIDE, tailsBox));
        cells.add(cell(CUSTOM, stakeBox));
        for (int i = 0; i < presetBoxes.size(); i++) {
            cells.add(cell(FIRST_PRESET + i, presetBoxes.get(i)));
        }
        cells.add(cell(CREATE, create));
        cells.add(cell(BACK, back));
        return new MenuLayout(cells, 0, 1, null);
    }

    private void place(Rect area) {
        tall = area.height() >= TALL_FROM;
        boolean medium = area.height() >= MEDIUM_FROM;
        int gap = tall ? 8 : medium ? 6 : GAP;
        int foot = medium ? 26 : FlatButton.HEIGHT;
        heading = new Rect(area.x(), area.y(), area.width(), tall ? 20 : GLYPH);
        back = new Rect(area.x(), area.bottom() - foot, Math.min(tall ? 70 : 50, area.width() / 4), foot);
        if (tall) {
            int width = Math.min(257, area.width() * 45 / 100);
            create = new Rect(area.right() - width, back.y() - gap - 36, width, 36);
            note = new Rect(area.x(), create.y(), create.x() - 2 * gap - area.x(), create.height());
        } else {
            int width = Math.min(190, area.width() * 45 / 100);
            create = new Rect(area.right() - width, back.y(), width, foot);
            note = new Rect(back.right() + 2 * GAP, back.y(), create.x() - back.right() - 4 * GAP, foot);
        }

        int top = heading.bottom() + (tall ? 5 : GAP);
        int room = create.y() - gap - top - gap;
        int table = tall ? room * 40 / 100 : room >= 180 ? room * 42 / 100 : room >= 100 ? room * 36 / 100 : 22;
        scene = new Rect(area.x(), create.y() - gap - table, area.width(), table);
        int panel = room - table;
        int left = (area.width() - gap) * SIDE_SHARE / ALL_SHARES;
        sidePanel = new Rect(area.x(), top, left, panel);
        stakePanel = new Rect(sidePanel.right() + gap, top, area.width() - left - gap, panel);
        placePanels(gap);
    }

    private void placePanels(int gap) {
        pad = tall ? 10 : 5;
        int top = sidePanel.y() + pad + GLYPH + (tall ? 6 : 3);
        int height = sidePanel.bottom() - pad - top;
        int side = (sidePanel.width() - 2 * pad - gap) / 2;
        headsBox = new Rect(sidePanel.x() + pad, top, side, height);
        tailsBox = new Rect(sidePanel.right() - pad - side, top, side, height);

        int row = height >= 100 ? 30 : height >= 80 ? 24 : 14;
        int width = stakePanel.width() - 2 * pad;
        stakeBox = new Rect(stakePanel.x() + pad, top, width, height - row - gap);
        presetBoxes.clear();
        int count = offer.presets().size();
        for (int i = 0; i < count; i++) {
            int from = i * (width + gap) / count;
            int to = (i + 1) * (width + gap) / count - gap;
            presetBoxes.add(new Rect(stakeBox.x() + from, stakeBox.bottom() + gap, to - from, row));
        }
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    /** Creating spends coins, so it takes a plain left click on terms that the server just sent. */
    @Override
    public int press(int slot, int button, boolean shift) {
        if (shift || offer == null) {
            return NONE;
        }
        if (slot == BACK) {
            return slot;
        }
        boolean offered = slot == SIDE || slot == CUSTOM || slot == CREATE && button == 0
                || slot >= FIRST_PRESET && slot < FIRST_PRESET + offer.presets().size();
        return offered && offer.terms() != null ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (offer == null) {
            return List.of();
        }
        if (id == CHOSEN_SIDE) {
            return List.of(side(offer.heads()), "Your side");
        }
        if (id == BACK) {
            return List.of("Back");
        }
        if (offer.terms() == null) {
            return List.of(CREATING);
        }
        return switch (id) {
            case SIDE -> List.of(side(!offer.heads()), "Click to pick this side");
            case CUSTOM -> List.of("You each put in " + terms.stake().text(), "Click to type an amount", offer.range().getFirst(),
                    "You have " + offer.balance().text());
            case CREATE -> List.of("Create for " + terms.stake().text(), "Your side: " + side(offer.heads()),
                    "Winner gets " + terms.winner().text(), refund());
            default -> {
                int preset = id - FIRST_PRESET;
                yield preset < 0 || preset >= offer.presets().size() ? List.of()
                        : List.of("Put in " + offer.presets().get(preset).text());
            }
        };
    }

    private String refund() {
        return "Nobody joins in " + terms.time() + "? You get it back.";
    }

    private static String side(boolean heads) {
        return heads ? "Heads" : "Tails";
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (offer != null) {
            new Painter(g, UiFonts.select(font), stacks.apply(BALANCE), offer.terms() == null && pointed != BACK ? NONE : pointed).draw();
        }
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final ItemStack head;
        private final int pointed;

        Painter(GuiGraphics g, Font font, ItemStack head, int pointed) {
            this.g = g;
            this.font = font;
            this.head = head;
            this.pointed = pointed;
        }

        void draw() {
            pair(heading, List.of("New coinflip"), tall ? 2 : 1, UiPalette.TEXT, List.of("Any player can accept", "Open to anyone"));
            side(headsBox, true);
            side(tailsBox, false);
            stake();
            for (int i = 0; i < presetBoxes.size(); i++) {
                preset(presetBoxes.get(i), offer.presets().get(i), pointed == FIRST_PRESET + i);
            }
            if (scene.height() >= TABLE_FROM && scene.width() >= WIDE_TABLE_FROM) {
                table();
            } else {
                strip();
            }
            note();
            boolean ready = offer.terms() != null;
            ShopArt.button(g, font, create, null, ready ? List.of("Create for " + terms.stake().text(),
                    "Create for " + terms.stake().number(), "Create") : List.of(CREATING), ready ? Look.PRIMARY : Look.OFF, pointed == CREATE);
            ShopArt.button(g, font, back, Icon.BACK, List.of("Back"), Look.QUIET, pointed == BACK);
        }

        private void side(Rect box, boolean heads) {
            if (heads) {
                ShopArt.panel(g, sidePanel, UiPalette.RAISED, 0);
                line(List.of("Your side"), new Rect(headsBox.x(), sidePanel.y() + pad - 1, sidePanel.width() - 2 * pad, GLYPH), 0,
                        UiPalette.TEXT, 1);
            }
            boolean chosen = heads == offer.heads();
            boolean hovered = !chosen && pointed == SIDE;
            ShopArt.panel(g, box, chosen ? CHOSEN_FILL : UiPalette.BACKDROP, chosen || hovered ? UiPalette.CYAN : UiPalette.BORDER);
            boolean large = box.height() >= 80;
            int name = large ? 12 : GLYPH;
            int below = name + (large ? 8 : GAP);
            Rect coin = new Rect(box.x() + 3, box.y() + 3, box.width() - 6, box.height() - below - 5);
            if (chosen) {
                glow(coin);
            }
            FlipArt.coin(g, coin, heads);
            if (chosen) {
                ShopArt.icon(g, Icon.CHECK, box.right() - Icon.CHECK.width() - 3, box.y() + GAP, 1, UiPalette.CYAN);
            } else {
                g.fill(coin.x(), coin.y(), coin.right(), coin.bottom(),
                        MenuPainter.alpha(UiPalette.BACKDROP, hovered ? POINTED_SHADE : UNCHOSEN_SHADE));
            }
            line(List.of(CoinCreateView.side(heads)), new Rect(box.x() + 2, box.bottom() - below, box.width() - 4, name), 0.5F,
                    chosen || hovered ? UiPalette.TEXT : UiPalette.MUTED, 1.5F, 1);
        }

        private void stake() {
            ShopArt.panel(g, stakePanel, UiPalette.RAISED, 0);
            pair(new Rect(stakeBox.x(), stakePanel.y() + pad - 1, stakeBox.width(), GLYPH), List.of("You each put in", "Each puts in", "Stake"), 1,
                    UiPalette.TEXT, offer.range());
            ShopArt.panel(g, stakeBox, pointed == CUSTOM ? UiPalette.HOVER : UiPalette.BACKDROP, UiPalette.CYAN);
            int side = Icon.PEN.width() + 2 * GAP;
            if (offer.terms() != null) {
                ShopArt.icon(g, Icon.PEN, stakeBox.right() - side + GAP, stakeBox.y() + GAP, 1, UiPalette.CYAN);
            }
            Rect room = new Rect(stakeBox.x() + side, stakeBox.y() + 3, stakeBox.width() - 2 * side, stakeBox.height() - 6);
            if (terms == null) {
                line(List.of(CREATING), room, 0.5F, UiPalette.MUTED, 1.5F, 1);
                return;
            }
            int coins = Math.min(4, (room.height() - 12) / 12);
            int pile = coins < 2 ? 0 : 12 * coins + 5 * GAP;
            Amount stake = terms.stake();
            for (float scale : new float[]{4, 3, 2, 1.5F, 1}) {
                float width = stakeWidth(stake, scale);
                if (GLYPH * scale <= room.height() - 4 && width <= room.width()) {
                    boolean pictured = pile > 0 && width + pile <= room.width();
                    int left = room.x() + (int) ((room.width() - width - (pictured ? pile : 0)) / 2);
                    if (pictured) {
                        stack(left + 6 * coins, room.y() + room.height() / 2 + 6 * coins, coins);
                        left += pile;
                    }
                    int y = room.y() + (int) ((room.height() - GLYPH * scale) / 2);
                    ShopArt.text(g, font, stake.number(), left, y, scale, UiPalette.GOLD);
                    float unit = unitScale(scale);
                    ShopArt.text(g, font, stake.unit(), left + (int) (font.width(stake.number()) * scale + GAP * unit),
                            y + (int) ((GLYPH - 1) * (scale - unit)), unit, UiPalette.GOLD);
                    return;
                }
            }
            line(List.of(stake.text()), room, 0.5F, UiPalette.GOLD, 1);
        }

        private float stakeWidth(Amount stake, float scale) {
            return font.width(stake.number()) * scale + (stake.unit().isEmpty() ? 0 : (GAP + font.width(stake.unit())) * unitScale(scale));
        }

        private static float unitScale(float scale) {
            return scale >= 3 ? 1.5F : 1;
        }

        private void preset(Rect box, Amount amount, boolean hovered) {
            boolean chosen = terms != null && amount.text().equals(terms.stake().text());
            ShopArt.panel(g, box, chosen ? CHOSEN_FILL : hovered ? UiPalette.BORDER : UiPalette.HOVER, chosen || hovered ? UiPalette.CYAN : 0);
            amount(amount, new Rect(box.x() + 2, box.y() + 1, box.width() - 4, box.height() - 2), 1);
        }

        /** Only pictures and the terms of the server: the piles are always the same. */
        private void table() {
            int wall = scene.height() - TABLE_FOOT;
            ShopArt.panel(g, scene, UiPalette.RAISED, 0);
            together(() -> {
                g.fill(scene.x() + 1, scene.y() + 1, scene.right() - 1, scene.y() + wall, WALL);
                for (int y = scene.y() + WALL_BOARD; y < scene.y() + wall; y += WALL_BOARD) {
                    g.fill(scene.x() + 1, y, scene.right() - 1, y + 1, WALL_LINE);
                }
                g.fill(scene.x() + 1, scene.y() + wall, scene.right() - 1, scene.y() + wall + WALL_BOARD, LEDGE);
                g.fill(scene.x() + 1, scene.y() + wall, scene.right() - 1, scene.y() + wall + 2, LEDGE_LIGHT);
            });
            boolean stakes = terms != null && scene.width() >= STAKES_FROM;
            int taken = stakes ? 205 : 148;
            Rect middle = new Rect(scene.x() + taken, scene.y() + 4, scene.width() - 2 * taken, wall - 8);
            glow(middle);
            winner(middle);
            int floor = scene.y() + wall + 2;
            int size = Math.min(48, wall - 8);
            player(scene.x() + 60, 1, floor, size, true, stakes);
            player(scene.right() - 60, -1, floor, size, false, stakes);
        }

        private void player(int middle, int inwards, int floor, int size, boolean you, boolean stakes) {
            if (you) {
                float scale = size * 2 / ITEM / 2F;
                int width = Math.round(ITEM * scale);
                ShopArt.item(g, font, head, middle - width / 2, floor - width, scale, 0, 0);
            } else {
                stranger(middle, floor, size * 7 / 8);
            }
            boolean heads = you == offer.heads();
            int token = middle + inwards * 62;
            int coin = size * 5 / 6;
            FlipArt.coin(g, new Rect(token - coin / 2, floor - coin, coin, coin), heads);
            int y = scene.bottom() - GLYPH - 5;
            line(List.of(you ? "You" : "Any player"), new Rect(middle - 32, y, 64, GLYPH), 0.5F, UiPalette.TEXT, 1);
            line(List.of(CoinCreateView.side(heads)), new Rect(token - 20, y, 40, GLYPH), 0.5F, UiPalette.TEXT, 1);
            if (stakes) {
                int pile = middle + inwards * 116;
                stack(pile, floor, Math.max(1, size / 24));
                line(List.of(terms.stake().number()), new Rect(pile - 29, y, 58, GLYPH), 0.5F, UiPalette.GOLD, 1);
            }
        }

        private void stranger(int middle, int floor, int width) {
            int height = width * 6 / 10;
            ShopArt.prism(g, middle, floor, width, height, STRANGER);
            float scale = width >= 36 ? 2 : 1;
            int x = middle - width / 4 - (int) (font.width("?") * scale / 2);
            ShopArt.text(g, font, "?", x, floor - height / 2 - width / 8 - (int) (GLYPH * scale / 2), scale, UiPalette.TEXT);
        }

        /** The same without room for a table. */
        private void strip() {
            ShopArt.panel(g, scene, UiPalette.RAISED, 0);
            int coin = Math.min(scene.height() - 6, 36);
            int third = scene.width() * 3 / 10;
            int label = third - coin - 3 * GAP;
            int top = scene.y() + (scene.height() - coin) / 2;
            FlipArt.coin(g, new Rect(scene.x() + GAP, top, coin, coin), offer.heads());
            FlipArt.coin(g, new Rect(scene.right() - GAP - coin, top, coin, coin), !offer.heads());
            int y = scene.y() + (scene.height() - GLYPH) / 2;
            line(List.of("You"), new Rect(scene.x() + coin + 2 * GAP, y, label, GLYPH), 0, UiPalette.TEXT, 1);
            line(List.of("Any player", "Anyone"), new Rect(scene.right() - 2 * GAP - coin - label, y, label, GLYPH), 1, UiPalette.TEXT, 1);
            winner(new Rect(scene.x() + third, scene.y() + 3, scene.width() - 2 * third, scene.height() - 6));
        }

        private void winner(Rect area) {
            if (terms == null) {
                line(List.of(CREATING), area, 0.5F, UiPalette.MUTED, 1);
            } else if (area.height() < 26) {
                line(List.of("Winner gets " + terms.winner().text(), "Winner gets " + terms.winner().number(), "Wins " + terms.winner().number()),
                        area, 0.5F, UiPalette.GOLD, 1);
            } else {
                int above = area.height() >= 46 ? 16 : GLYPH + 2;
                line(List.of("Winner gets"), new Rect(area.x(), area.y() + above - GLYPH - 2, area.width(), GLYPH), 0.5F, UiPalette.MUTED, 1);
                amount(terms.winner(), new Rect(area.x(), area.y() + above, area.width(), area.height() - above), 3, 2, 1.5F, 1);
            }
        }

        private void note() {
            boolean known = terms != null;
            boolean poor = known && offer.balance().lessThan(terms.stake());
            List<String> balance = List.of("You only have " + offer.balance().text(), "You have " + offer.balance().number());
            List<String> refund = !known ? List.of(CREATING) : List.of(refund(), "Open for " + terms.time(), terms.seconds() + " s");
            int scale = note.height() >= 36 ? 2 : 1;
            int icon = Icon.CLOCK.width() * scale;
            ShopArt.icon(g, Icon.CLOCK, note.x(), note.y() + (note.height() - Icon.CLOCK.height() * scale) / 2, scale, UiPalette.MUTED);
            Rect text = new Rect(note.x() + icon + 2 * GAP, note.y(), note.width() - icon - 2 * GAP, note.height());
            if (known && note.height() >= 36) {
                Rect first = new Rect(text.x(), text.y() + 5, text.width(), GLYPH);
                line(poor ? balance : List.of("You set aside " + terms.stake().text() + " until the flip.", "Set aside until the flip."),
                        first, 0, poor ? UiPalette.ORANGE : UiPalette.TEXT, 1);
                line(refund, new Rect(text.x(), text.y() + 19, text.width(), GLYPH), 0, UiPalette.MUTED, 1);
            } else {
                line(poor ? balance : refund, text, 0, poor ? UiPalette.ORANGE : UiPalette.MUTED, 1);
            }
        }

        /** Two texts on one line; the right one is left out when even its shortest form does not fit. */
        private void pair(Rect area, List<String> left, float scale, int color, List<String> right) {
            for (String name : left) {
                int room = area.width() - (int) (font.width(name) * scale) - 2 * GAP;
                String other = ShopArt.fitting(font, right, room);
                if (!other.isEmpty() || name.equals(left.getLast())) {
                    line(List.of(name), area, 0, color, scale, 1);
                    ShopArt.text(g, font, other, area.right() - font.width(other), area.bottom() - GLYPH, 1, UiPalette.MUTED);
                    return;
                }
            }
        }

        private void amount(Amount amount, Rect room, float... largestFirst) {
            int number = font.width(amount.number());
            for (float scale : largestFirst) {
                float width = (COIN_STEP + number) * scale;
                if (width <= room.width() && GLYPH * scale <= room.height()) {
                    g.pose().pushPose();
                    g.pose().translate(room.x() + (int) ((room.width() - width) / 2), room.y() + (int) ((room.height() - GLYPH * scale) / 2), 0);
                    g.pose().scale(scale, scale, 1);
                    ShopArt.icon(g, Icon.COIN, 0, 0, 1, UiPalette.GOLD);
                    ShopArt.text(g, font, amount.number(), COIN_STEP, 0, 1, UiPalette.GOLD);
                    g.pose().popPose();
                    return;
                }
            }
            line(List.of(amount.number()), room, 0.5F, UiPalette.GOLD, 1);
        }

        /** The first text that fits, from long to short; the last one is made smaller rather than cut. */
        private void line(List<String> longestFirst, Rect room, float align, int color, float... largestFirst) {
            for (String value : longestFirst) {
                for (float scale : largestFirst) {
                    if (font.width(value) * scale <= room.width() && GLYPH * scale <= room.height()) {
                        write(value, room, align, color, scale);
                        return;
                    }
                }
            }
            String last = longestFirst.getLast();
            write(last, room, align, color, Math.min(1, (float) room.width() / Math.max(1, font.width(last))));
        }

        private void write(String value, Rect room, float align, int color, float scale) {
            if (scale > 0) {
                ShopArt.text(g, font, value, room.x() + (int) ((room.width() - font.width(value) * scale) * align),
                        room.y() + (int) ((room.height() - GLYPH * scale) / 2), scale, color);
            }
        }

        /** One tower of coins that stands on the floor; its frame in the art is wider and higher than the tower. */
        private void stack(int middle, int floor, int scale) {
            CounterArt.coins(g, new Rect(middle - 21 * scale / 2, floor - 14 * scale, 21 * scale, 16 * scale), ONE_STACK);
        }

        private void glow(Rect box) {
            int radius = Math.min(box.width(), box.height()) / 2;
            if (radius > 0) {
                ShopArt.glow(g, box.x() + box.width() / 2, box.y() + box.height() / 2, radius, UiPalette.GOLD);
            }
        }

        // On its own every fill is a draw call; this makes it one for the whole table.
        @SuppressWarnings("deprecation")
        private void together(Runnable fills) {
            g.drawManaged(fills);
        }
    }
}
