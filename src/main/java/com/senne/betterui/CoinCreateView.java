package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** A new coinflip: your side of the coin, the stake of both players, and what the winner gets for it. */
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
    private static final int LEAST_CHIP = 40;
    private static final int CREATE_WIDTH = 264;
    private static final int SMALL_CREATE_WIDTH = 190;
    // The widths of the two panels of the sketch.
    private static final int SIDE_SHARE = 262;
    private static final int ALL_SHARES = 639;
    private static final int TABLE_FROM = 60;
    private static final int WIDE_TABLE_FROM = 400;
    private static final int STAKES_FROM = 500;
    private static final int TABLE_FOOT = 26;
    private static final int ONE_STACK = 3;

    private static final int LEDGE = 8;
    private static final int STRANGER = 0xFF6C7CA0;
    private static final int UNCHOSEN_SHADE = 0x8C;
    private static final int POINTED_SHADE = 0x40;

    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);
    private static final MenuLayout EMPTY = new MenuLayout(List.of(), 0, 1, null);

    /** An amount of the server with its unit, and the number for where the unit does not fit; one in an unknown form stays whole. */
    record Amount(String text, String number, String unit, @Nullable DailyCalendar.Money money) {
        static Amount of(String text) {
            DailyCalendar.Money money = DailyCalendar.Money.of(text);
            boolean apart = money != null && money.after().startsWith(" ");
            return new Amount(Ui.units(Icon.COIN, text), apart ? money.before() + money.number() : text,
                    apart ? money.after().strip() : "", money);
        }

        /** Another number in the same currency. */
        Amount with(String other) {
            boolean coins = unit.isEmpty() || unit.equals("coin") || unit.equals("coins");
            return new Amount(Ui.units(Icon.COIN, coins ? other : other + " " + unit), other, unit, null);
        }

        /** The wordings of a line around it, from long to short. */
        List<String> in(String before, String after) {
            return List.of(before + text + after, before + number + after);
        }

        String fitting(Font font, int room) {
            return font.width(text) <= room ? text : number;
        }

        /** With a coin when that fits; false when not even the number does. */
        boolean draw(GuiGraphics g, Font font, Rect box, Ui.Type type, Ui.Align align, int color) {
            // Ui.amount would call the bare number of any other currency coins.
            boolean coins = text.equals(Ui.units(Icon.COIN, number));
            return Ui.amount(g, font, coins ? List.of(text, number) : List.of(text), box, type, align, color)
                    || Ui.number(g, font, List.of(number), box, type, align, color);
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

    // Without its amount in full on the page nobody can agree to pay it.
    private boolean priced = true;
    private boolean large;
    private Rect heading = NOWHERE;
    private Rect sidePanel = NOWHERE;
    private Rect headsBox = NOWHERE;
    private Rect tailsBox = NOWHERE;
    private Rect stakePanel = NOWHERE;
    private Rect stakeBox = NOWHERE;
    private final List<Rect> chips = new ArrayList<>();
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
        for (int i = 0; i < chips.size(); i++) {
            cells.add(cell(chip(i), chips.get(i)));
        }
        cells.add(cell(CREATE, create));
        cells.add(cell(BACK, back));
        return new MenuLayout(cells, 0, 1, null);
    }

    private void place(Rect area) {
        PageFrame frame = PageFrame.of(area);
        large = frame.size() == PageFrame.Size.LARGE;
        int gap = frame.size().gap;
        heading = large ? frame.title() : new Rect(area.x(), area.y(), area.width(), GLYPH);
        back = frame.back();
        create = frame.main(Math.min(large ? CREATE_WIDTH : SMALL_CREATE_WIDTH, area.width() * 45 / 100));
        note = new Rect(back.right() + gap, create.y(), create.x() - back.right() - 2 * gap, create.height());

        int top = heading.bottom() + gap;
        int room = create.y() - gap - top - gap;
        int table = room >= 100 ? room * (large ? 40 : 36) / 100 : 22;
        scene = new Rect(area.x(), create.y() - gap - table, area.width(), table);
        int panel = room - table;
        int left = (area.width() - gap) * SIDE_SHARE / ALL_SHARES;
        sidePanel = new Rect(area.x(), top, left, panel);
        stakePanel = new Rect(sidePanel.right() + gap, top, area.width() - left - gap, panel);
        placePanels(gap);
    }

    private void placePanels(int gap) {
        int top = sidePanel.y() + gap + GLYPH + Ui.SMALL;
        int height = sidePanel.bottom() - gap - top;
        int side = (sidePanel.width() - 3 * gap) / 2;
        headsBox = new Rect(sidePanel.x() + gap, top, side, height);
        tailsBox = new Rect(sidePanel.right() - gap - side, top, side, height);

        int count = offer.presets().size() + 1;
        int width = stakePanel.width() - 2 * gap + Ui.SMALL;
        int columns = width / count - Ui.SMALL >= LEAST_CHIP ? count : Math.ceilDiv(count, 2);
        int step = Ui.Button.SMALL.height + Ui.TIGHT;
        int first = top + height + Ui.TIGHT - Math.ceilDiv(count, columns) * step;
        stakeBox = new Rect(stakePanel.x() + gap, top, width - Ui.SMALL, first - Ui.SMALL - top);
        chips.clear();
        for (int i = 0; i < count; i++) {
            int from = i % columns * width / columns;
            int to = (i % columns + 1) * width / columns - Ui.SMALL;
            chips.add(new Rect(stakeBox.x() + from, first + i / columns * step, to - from, Ui.Button.SMALL.height));
        }
    }

    /** The amounts of the server and then any other amount. */
    private int chip(int index) {
        return index < offer.presets().size() ? FIRST_PRESET + index : CUSTOM;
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
        boolean offered = slot == SIDE || slot == CUSTOM || slot == CREATE && button == 0 && priced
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
            case CUSTOM -> List.of("Stake: " + terms.stake().text() + " each", "Click to type an amount", offer.range().getFirst(),
                    "You have " + offer.balance().text());
            case CREATE -> List.of("Create for " + terms.stake().text(), "Your side: " + side(offer.heads()),
                    "Winner gets " + terms.winner().text(), refund());
            default -> {
                int preset = id - FIRST_PRESET;
                yield preset < 0 || preset >= offer.presets().size() ? List.of()
                        : List.of("Stake " + offer.presets().get(preset).text());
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
            new Painter(g, UiFonts.select(font), offer.terms() == null && pointed != BACK ? NONE : pointed).draw();
        }
    }

    private static Ui.Type numbers(int height) {
        return height >= Ui.Type.HERO.height() ? Ui.Type.HERO : height >= Ui.Type.TITLE.height() ? Ui.Type.TITLE : Ui.Type.BODY;
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final int pointed;

        Painter(GuiGraphics g, Font font, int pointed) {
            this.g = g;
            this.font = font;
            this.pointed = pointed;
        }

        void draw() {
            Ui.text(g, font, "New coinflip", heading, large ? Ui.Type.TITLE : Ui.Type.BODY, Ui.Align.LEFT, UiPalette.TEXT);
            Ui.card(g, sidePanel, Ui.State.PLAIN, false);
            line(List.of("Your side"), new Rect(headsBox.x(), headsBox.y() - Ui.SMALL - GLYPH, tailsBox.right() - headsBox.x(), GLYPH),
                    Ui.Align.LEFT, UiPalette.TEXT);
            side(headsBox, true);
            side(tailsBox, false);
            stake();
            chips();
            if (scene.height() >= TABLE_FROM && scene.width() >= WIDE_TABLE_FROM) {
                table();
            } else {
                strip();
            }
            note();
            boolean ready = offer.terms() != null;
            Ui.button(g, font, create, null, ready ? List.of("Create for " + terms.stake().text(), "Create for " + terms.stake().number(), "Create")
                    : List.of(CREATING), ready && priced ? Look.PRIMARY : Look.OFF, pointed == CREATE);
            Ui.back(g, font, back, pointed == BACK);
        }

        private void side(Rect box, boolean heads) {
            boolean chosen = heads == offer.heads();
            boolean hovered = !chosen && pointed == SIDE;
            Ui.card(g, box, chosen ? Ui.State.CHOSEN : Ui.State.FIELD, hovered);
            Ui.Type type = box.height() >= 80 ? Ui.Type.HEADING : Ui.Type.BODY;
            int below = type.height() + Ui.SMALL;
            Rect coin = new Rect(box.x() + 3, box.y() + 3, box.width() - 6, box.height() - below - 5);
            if (chosen) {
                glow(coin);
            }
            FlipArt.coin(g, coin, heads);
            if (chosen) {
                ShopArt.icon(g, Icon.CHECK, box.right() - Icon.CHECK.width() - Ui.SMALL, box.y() + Ui.SMALL, 1, UiPalette.CYAN);
            } else {
                g.fill(coin.x(), coin.y(), coin.right(), coin.bottom(),
                        MenuPainter.alpha(UiPalette.BACKDROP, hovered ? POINTED_SHADE : UNCHOSEN_SHADE));
            }
            Ui.text(g, font, CoinCreateView.side(heads), new Rect(box.x() + 2, box.bottom() - below, box.width() - 4, type.height()), type,
                    Ui.Align.CENTER, chosen || hovered ? UiPalette.TEXT : UiPalette.MUTED);
        }

        private void stake() {
            Ui.card(g, stakePanel, Ui.State.PLAIN, false);
            Rect row = new Rect(stakeBox.x(), stakeBox.y() - Ui.SMALL - GLYPH, stakeBox.width(), GLYPH);
            int label = font.width("Stake") + Ui.NORMAL;
            line(List.of("Stake"), row, Ui.Align.LEFT, UiPalette.TEXT);
            line(offer.range(), new Rect(row.x() + label, row.y(), row.width() - label, GLYPH), Ui.Align.RIGHT, UiPalette.TEXT);
            if (terms == null) {
                line(List.of(CREATING), stakeBox, Ui.Align.CENTER, UiPalette.MUTED);
                return;
            }
            String amount = terms.stake().text();
            Ui.Type type = numbers(stakeBox.height());
            int coins = Math.clamp((stakeBox.height() - Ui.WIDE) / 12, 0, 4);
            int pile = 12 * coins + Ui.WIDE;
            int width = Math.round(font.width(amount) * type.in(font, amount, stakeBox.width() - pile));
            Rect room = stakeBox;
            if (coins > 1 && width > 0) {
                int left = stakeBox.x() + (stakeBox.width() - pile - width) / 2;
                stack(left + 6 * coins, stakeBox.y() + stakeBox.height() / 2 + 6 * coins, coins);
                room = new Rect(left + pile, stakeBox.y(), width, stakeBox.height());
            }
            priced = Ui.number(g, font, List.of(amount, terms.stake().number()), room, type, Ui.Align.CENTER, UiPalette.GOLD);
        }

        private void chips() {
            boolean other = terms != null;
            int room = chips.stream().mapToInt(Rect::width).min().orElse(0) - 2 * Ui.TIGHT;
            int beside = room - 2 * Ui.TIGHT - Icon.COIN.width() - Ui.SMALL;
            // One look for the whole row: the word matters more than the coin and the padding.
            boolean words = widest(Amount::text) <= room;
            Function<Amount, String> wording = words ? Amount::text : Amount::number;
            int widest = widest(wording);
            Icon icon = widest > beside && widest <= room ? null : Icon.COIN;
            for (int i = 0; i < offer.presets().size(); i++) {
                Amount amount = offer.presets().get(i);
                boolean chosen = terms != null && amount.text().equals(terms.stake().text());
                other &= !chosen;
                chip(i, icon, wording.apply(amount), chosen);
            }
            chip(chips.size() - 1, Icon.PEN, "Other", other);
        }

        private int widest(Function<Amount, String> wording) {
            return offer.presets().stream().mapToInt(amount -> font.width(wording.apply(amount))).max().orElse(0);
        }

        private void chip(int index, @Nullable Icon icon, String label, boolean chosen) {
            Rect box = chips.get(index);
            Look look = chosen ? Look.OUTLINED : Look.QUIET;
            // A button keeps more padding than a label without a picture may need here.
            Ui.button(g, font, box, icon, List.of(icon == null ? "" : label), look, pointed == CoinCreateView.this.chip(index));
            if (icon == null) {
                Ui.text(g, font, label, box, Ui.Type.BODY, Ui.Align.CENTER, look.text());
            }
        }

        /** Only pictures and the terms of the server: the piles are always the same. */
        private void table() {
            int wall = scene.height() - TABLE_FOOT;
            Ui.card(g, scene, Ui.State.PLAIN, false);
            FlipArt.table(g, new Rect(scene.x() + 1, scene.y() + 1, scene.width() - 2, wall - 1 + LEDGE), LEDGE);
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
                int width = size * size / ShopArt.cubeHeight(size) / 8 * 8;
                ShopArt.cube(g, font, CoinGameView.playing(), middle - width / 2, floor - ShopArt.cubeHeight(width), width, true);
            } else {
                stranger(middle, floor, size * 7 / 8);
            }
            boolean heads = you == offer.heads();
            int token = middle + inwards * 62;
            int coin = FlipArt.size(size * 5 / 6);
            FlipArt.coin(g, new Rect(token - coin / 2, floor - coin, coin, coin), heads);
            int y = scene.bottom() - GLYPH - 5;
            line(List.of(you ? "You" : "Any player"), new Rect(middle - 32, y, 64, GLYPH), Ui.Align.CENTER, UiPalette.TEXT);
            line(List.of(CoinCreateView.side(heads)), new Rect(token - 20, y, 40, GLYPH), Ui.Align.CENTER, UiPalette.TEXT);
            if (stakes) {
                int pile = middle + inwards * 116;
                stack(pile, floor, Math.max(1, size / 24));
                line(terms.stake().in("", ""), new Rect(pile - 29, y, 58, GLYPH), Ui.Align.CENTER, UiPalette.GOLD);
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
            Ui.card(g, scene, Ui.State.PLAIN, false);
            int coin = Math.min(scene.height() - 6, 36);
            int third = scene.width() * 3 / 10;
            int label = third - coin - Ui.WIDE;
            int top = scene.y() + (scene.height() - coin) / 2;
            FlipArt.coin(g, new Rect(scene.x() + Ui.SMALL, top, coin, coin), offer.heads());
            FlipArt.coin(g, new Rect(scene.right() - Ui.SMALL - coin, top, coin, coin), !offer.heads());
            line(List.of("You"), new Rect(scene.x() + coin + Ui.NORMAL, scene.y(), label, scene.height()), Ui.Align.LEFT, UiPalette.TEXT);
            line(List.of("Any player", "Anyone"), new Rect(scene.right() - Ui.NORMAL - coin - label, scene.y(), label, scene.height()),
                    Ui.Align.RIGHT, UiPalette.TEXT);
            winner(new Rect(scene.x() + third, scene.y() + 3, scene.width() - 2 * third, scene.height() - 6));
        }

        private void winner(Rect area) {
            if (terms == null) {
                line(List.of(CREATING), area, Ui.Align.CENTER, UiPalette.MUTED);
            } else if (area.height() < 26) {
                line(List.of("Winner gets " + terms.winner().text(), "Wins " + terms.winner().text(),
                                "Winner gets " + terms.winner().number(), "Wins " + terms.winner().number()),
                        area, Ui.Align.CENTER, UiPalette.GOLD);
            } else {
                int above = area.height() >= 46 ? 16 : GLYPH + Ui.TIGHT;
                line(List.of("Winner gets"), new Rect(area.x(), area.y() + above - GLYPH - Ui.TIGHT, area.width(), GLYPH), Ui.Align.CENTER,
                        UiPalette.TEXT);
                Rect room = new Rect(area.x(), area.y() + above, area.width(), area.height() - above);
                terms.winner().draw(g, font, room, numbers(room.height()), Ui.Align.CENTER, UiPalette.GOLD);
            }
        }

        private void note() {
            boolean poor = terms != null && offer.balance().lessThan(terms.stake());
            Amount owned = offer.balance();
            List<String> balance = List.of("You only have " + owned.text(), "You have " + owned.text(), "Only " + owned.text(),
                    "You have " + owned.number(), "Only " + owned.number());
            List<String> refund = terms == null ? List.of(CREATING) : List.of(refund(), "Open for " + terms.time(), terms.seconds() + " s");
            int scale = large ? 2 : 1;
            int icon = Icon.CLOCK.width() * scale + Ui.NORMAL;
            ShopArt.icon(g, Icon.CLOCK, note.x(), note.y() + (note.height() - Icon.CLOCK.height() * scale) / 2, scale, UiPalette.MUTED);
            Rect text = new Rect(note.x() + icon, note.y(), note.width() - icon, note.height());
            if (terms != null && large) {
                line(poor ? balance : List.of("You set aside " + terms.stake().text() + " until the flip.", "Set aside until the flip."),
                        new Rect(text.x(), text.y(), text.width(), text.height() / 2), Ui.Align.LEFT, poor ? UiPalette.ORANGE : UiPalette.TEXT);
                line(refund, new Rect(text.x(), text.y() + text.height() / 2, text.width(), text.height() / 2), Ui.Align.LEFT, UiPalette.TEXT);
            } else {
                line(poor ? balance : refund, text, Ui.Align.LEFT, poor ? UiPalette.ORANGE : UiPalette.TEXT);
            }
        }

        /** The first wording that fits, else nothing, so a number is never cut. */
        private void line(List<String> longestFirst, Rect room, Ui.Align align, int color) {
            Ui.text(g, font, Ui.fitting(font, longestFirst, room.width()), room, Ui.Type.BODY, align, color);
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
    }
}
