package com.senne.betterui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** The level menu: your level, the climb to the next reward and star, today's XP and what your levels gave you. */
final class LevelView implements MenuView {
    private static final int NONE = -1;
    private static final int PLAYER = 4;
    private static final int PROGRESS = 11;
    private static final int TODAY = 13;
    private static final int MILESTONE = 15;
    private static final int CHALLENGES = 20;
    private static final int PERKS = 22;
    private static final int WARDROBE = 24;

    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final int OVER_ITEMS = 200;
    // The sizes of the sketch.
    private static final int SKETCH_WIDTH = 647;
    private static final int SKETCH_HEIGHT = 345;
    private static final int PLAYER_SHARE = 236;
    private static final int SOURCES_SHARE = 440;
    private static final int CHALLENGES_SHARE = 146;
    private static final int WARDROBE_SHARE = 124;
    private static final int FOOT_SHARE = 50;
    private static final int TOP_SHARE = 146;
    private static final int BOTH_ROWS = 281;
    private static final int LARGE_FROM = 120;
    private static final int ROOMY_FROM = 80;

    private static final int MOST_STEPS = 8;
    private static final int LEAST_STEPS = 4;
    private static final int STEP_WIDTH = 30;
    private static final int LOWEST_STEP = 13;
    private static final int SKY_BANDS = 12;
    private static final int SKY_TOP = 0xFF14314F;
    private static final int SKY_BOTTOM = 0xFF3C8794;
    private static final int TREAD = 0xFF5A6680;
    private static final int BRICK_WIDTH = 16;
    private static final int BRICK_HEIGHT = 8;
    private static final Wall LIT = new Wall(0xFF626264, 0xFF757577, 0xFF414144);
    private static final Wall DARK = new Wall(0xFF404247, 0xFF4C4E54, 0xFF2A2B30);
    private static final int STEP_SHADE = 0x5A000000;

    private static final int GIFT_FILL = 0xFF2A2618;
    private static final int GIFT_COINS = 8;
    private static final int GIFT_ROW = 9;
    private static final int CHEST_WIDTH = 36;
    private static final int CHEST_HEIGHT = 32;
    private static final int SKIN = 64;
    private static final int BONUS_EDGE = 0xFF8A4F14;
    private static final int[] BALL_INKS = {0xFF20242E, 0xFFD8433B, 0xFFE8ECF5};

    private static final List<Dab> LARGE_STAR = star(33);
    private static final List<Dab> SMALL_STAR = star(17);
    private static final List<Dab> BALL = dabs(
            "................",
            ".....aaaaaa.....",
            "...aabbbbbbaa...",
            "..abbbbbbbbbba..",
            "..abbbbbbbbbba..",
            ".abbbbbbbbbbbba.",
            ".abbbbaaaabbbba.",
            ".aaaaaccccaaaaa.",
            ".aaaaaccccaaaaa.",
            ".accccaaaacccca.",
            ".acccccccccccca.",
            "..acccccccccca..",
            "..acccccccccca..",
            "...aaccccccaa...",
            ".....aaaaaa.....",
            "................");

    private static final Pattern LEVEL_TEXT = Pattern.compile("Level (\\d{1,9})\nTotal XP: (\\d{1,18})");
    private static final Pattern XP_TEXT = Pattern.compile("(\\d{1,18}) / (\\d{1,18}) XP to level (\\d{1,9})");
    private static final Pattern STAR_TEXT = Pattern.compile("Next star in (\\d{1,9}) levels?");
    private static final Pattern SOURCE_TEXT = Pattern.compile("(.+): (\\d{1,18}) / (\\d{1,18})");
    private static final Pattern MILESTONE_TEXT = Pattern.compile("Next milestone: level (\\d{1,9})");
    private static final Pattern PERK_TEXT = Pattern.compile("\\+(\\d{1,9}) (claim chunks|force-load chunks|homes)");
    private static final String TOP_LEVEL = "Maximum level reached";
    private static final String TOP_STAR = "Maximum star reached";
    private static final String NO_MILESTONE = "All milestones reached";

    private record Wall(int face, int light, int mortar) {
    }

    /** A horizontal line of pixel art; the ink is a place in the colors that it is painted with. */
    private record Dab(int x, int y, int width, int ink) {
    }

    /** Where XP comes from. The daily cap does not count the last two. */
    private enum Origin {
        LOGIN("Login", Items.OAK_DOOR, false, "Login"),
        PLAYTIME("Active time", Items.CLOCK, false, "Playtime", "Time"),
        QUESTS("Quest", Items.KNOWLEDGE_BOOK, false, "Quests"),
        MINING("Mining", Items.DIAMOND_PICKAXE, false, "Mining", "Mine"),
        COMBAT("Combat", Items.DIAMOND_SWORD, false, "Combat", "Fight"),
        COBBLEMON("Cobblemon", null, false, "Cobblemon", "Cobble"),
        CHALLENGES("Daily challenge", Items.WRITABLE_BOOK, true, "Challenges", "Daily"),
        BONUS("Daily bonus", null, true, "Bonus");

        private final String sent;
        @Nullable
        private final Item item;
        private final boolean onTop;
        private final List<String> names;

        Origin(String sent, @Nullable Item item, boolean onTop, String... names) {
            this.sent = sent;
            this.item = item;
            this.onTop = onTop;
            this.names = List.of(names);
        }

        @Nullable
        static Origin of(String sent) {
            for (Origin origin : values()) {
                if (origin.sent.equals(sent)) {
                    return origin;
                }
            }
            return null;
        }
    }

    private enum Gift { COINS, COSMETIC, CLAIMS, FORCE_LOADS, HOMES }

    /** The units go from long to short. */
    private record Reward(Gift gift, String value, List<String> units) {
        private static final String COINS = "Coins: ";
        private static final String COSMETIC = "Cosmetic: ";

        @Nullable
        static Reward of(String line) {
            if (line.startsWith(COINS)) {
                String sent = line.substring(COINS.length()).strip();
                DailyCalendar.Money money = DailyCalendar.Money.of(sent);
                return money == null ? new Reward(Gift.COINS, sent, List.of("coins"))
                        : new Reward(Gift.COINS, money.before() + money.number(),
                                List.of(money.after().isBlank() ? "coins" : money.after().strip()));
            }
            if (line.startsWith(COSMETIC)) {
                return new Reward(Gift.COSMETIC, line.substring(COSMETIC.length()).strip(), List.of("for Wardrobe", "Wardrobe"));
            }
            return perk(line);
        }

        @Nullable
        static Reward perk(String line) {
            Matcher perk = PERK_TEXT.matcher(line);
            if (!perk.matches()) {
                return null;
            }
            String s = Integer.parseInt(perk.group(1)) == 1 ? "" : "s";
            String value = "+" + perk.group(1);
            return switch (perk.group(2)) {
                case "claim chunks" -> new Reward(Gift.CLAIMS, value, List.of("claim chunk" + s, "claim" + s));
                case "force-load chunks" -> new Reward(Gift.FORCE_LOADS, value, List.of("force-load chunk" + s, "force-load" + s));
                default -> new Reward(Gift.HOMES, value, List.of("home" + s));
            };
        }

        @Nullable
        static List<Reward> perks(String lore) {
            List<Reward> perks = new ArrayList<>();
            for (String line : lore.split("\n")) {
                Reward perk = perk(line);
                if (perk == null) {
                    return null;
                }
                perks.add(perk);
            }
            return perks;
        }

        private boolean nothing() {
            return value.equals("+0");
        }

        /** On one line, from long to short. */
        private List<String> labels() {
            if (gift == Gift.COSMETIC) {
                return List.of(value);
            }
            List<String> labels = new ArrayList<>(units.stream().map(unit -> value + " " + unit).toList());
            labels.add(value);
            return labels;
        }
    }

    /** An unknown source has no origin and keeps the name that the server gave it. */
    private record Source(@Nullable Origin origin, List<String> names, double share, boolean any, List<String> amounts) {
        @Nullable
        static Source of(String line) {
            Matcher source = SOURCE_TEXT.matcher(line);
            if (!source.matches()) {
                return null;
            }
            long xp = Long.parseLong(source.group(2));
            long cap = Long.parseLong(source.group(3));
            Origin origin = Origin.of(source.group(1));
            return new Source(origin, origin == null ? List.of(source.group(1)) : origin.names,
                    cap == 0 ? 0 : Math.min(1, (double) xp / cap), xp > 0, List.of(number(xp) + "/" + number(cap), number(xp)));
        }

        private boolean onTop() {
            return origin != null && origin.onTop;
        }
    }

    private record Today(String total, String cap, List<Source> sources, int counted) {
        private static final String TOTAL = "Total";

        @Nullable
        static Today of(String lore) {
            String[] lines = lore.split("\n");
            Matcher total = SOURCE_TEXT.matcher(lines[0]);
            if (!total.matches() || !total.group(1).equals(TOTAL) || lines.length == 1) {
                return null;
            }
            List<Source> sources = new ArrayList<>();
            for (int i = 1; i < lines.length; i++) {
                Source source = Source.of(lines[i]);
                if (source == null) {
                    return null;
                }
                sources.add(source);
            }
            sources.sort(Comparator.comparing(Source::onTop));
            return new Today(number(Long.parseLong(total.group(2))), number(Long.parseLong(total.group(3))), List.copyOf(sources),
                    (int) sources.stream().filter(source -> !source.onTop()).count());
        }
    }

    private record Milestone(int level, List<Reward> rewards) {
        @Nullable
        static Milestone of(MenuEntry entry) {
            Matcher name = MILESTONE_TEXT.matcher(entry.name());
            if (!name.matches()) {
                return null;
            }
            List<Reward> rewards = new ArrayList<>();
            for (String line : entry.lore().split("\n")) {
                if (line.isEmpty()) {
                    continue;
                }
                Reward reward = Reward.of(line);
                if (reward == null) {
                    return null;
                }
                rewards.add(reward);
            }
            return new Milestone(Integer.parseInt(name.group(1)), rewards);
        }
    }

    /** The way to the next level; without one the highest level is reached. */
    private record Way(int level, double share, List<String> left, List<String> amounts) {
    }

    /** The star is the level of the next star, or 0 when the last one is reached. */
    private record Climb(String player, int level, String total, @Nullable Way way, int star, @Nullable Milestone milestone,
            @Nullable Today today, List<Reward> perks, Map<Integer, MenuEntry> sent) {
        // Anything more or less than the known items keeps the ordinary cards, so nothing gets lost.
        @Nullable
        static Climb of(List<MenuEntry> entries) {
            Map<Integer, MenuEntry> bySlot = new HashMap<>();
            entries.forEach(entry -> bySlot.put(entry.slot(), entry));
            MenuEntry player = bySlot.get(PLAYER);
            MenuEntry progress = bySlot.get(PROGRESS);
            MenuEntry next = bySlot.get(MILESTONE);
            if (player == null || progress == null || next == null || !progress.name().equals("Progress")
                    || !bySlot.keySet().stream().allMatch(LevelView::known) || !named(bySlot, TODAY, "XP today")
                    || !named(bySlot, PERKS, "Level perks") || !named(bySlot, CHALLENGES, "Daily Challenges")
                    || !named(bySlot, WARDROBE, "Wardrobe")) {
                return null;
            }
            Matcher level = LEVEL_TEXT.matcher(player.lore());
            Milestone milestone = Milestone.of(next);
            Today today = bySlot.containsKey(TODAY) ? Today.of(bySlot.get(TODAY).lore()) : null;
            List<Reward> perks = bySlot.containsKey(PERKS) ? Reward.perks(bySlot.get(PERKS).lore()) : List.of();
            if (!level.matches() || perks == null || today == null && bySlot.containsKey(TODAY)
                    || milestone == null && !next.name().equals(NO_MILESTONE)) {
                return null;
            }
            int now = Integer.parseInt(level.group(1));
            String[] lines = progress.lore().split("\n");
            String starLine = lines[lines.length - 1];
            Matcher star = STAR_TEXT.matcher(starLine);
            Way way = lines.length == 3 ? way(lines[1]) : null;
            boolean top = lines.length == 2 && lines[0].equals(TOP_LEVEL);
            if (way == null && !top || !star.matches() && !starLine.equals(TOP_STAR)
                    || milestone != null && milestone.level() <= now || way != null && way.level() <= now) {
                return null;
            }
            // The star icon of the server config comes before the name, which has no spaces.
            return new Climb(player.name().substring(player.name().lastIndexOf(' ') + 1), now, number(Long.parseLong(level.group(2))), way,
                    starLine.equals(TOP_STAR) ? 0 : now + Integer.parseInt(star.group(1)), milestone, today, List.copyOf(perks), bySlot);
        }

        private static boolean named(Map<Integer, MenuEntry> bySlot, int slot, String name) {
            MenuEntry entry = bySlot.get(slot);
            return entry == null || entry.name().equals(name);
        }

        @Nullable
        private static Way way(String line) {
            Matcher xp = XP_TEXT.matcher(line);
            if (!xp.matches()) {
                return null;
            }
            long has = Long.parseLong(xp.group(1));
            long needs = Long.parseLong(xp.group(2));
            if (needs == 0) {
                return null;
            }
            String left = number(Math.max(0, needs - has)) + " XP";
            return new Way(Integer.parseInt(xp.group(3)), Math.min(1, (double) has / needs),
                    List.of(left + " to level " + xp.group(3), left + " to go", left),
                    List.of(number(has) + " of " + number(needs) + " XP", number(has) + "/" + number(needs)));
        }

        private boolean has(int slot) {
            return sent.containsKey(slot);
        }
    }

    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);
    private static final MenuLayout EMPTY = new MenuLayout(List.of(), 0, 1, null);

    private final Map<Origin, ItemStack> tools = new HashMap<>();
    private final Map<Gift, ItemStack> gifts = Map.of(Gift.COSMETIC, new ItemStack(Items.NAME_TAG),
            Gift.CLAIMS, new ItemStack(Items.GRASS_BLOCK), Gift.FORCE_LOADS, new ItemStack(Items.ENDER_EYE),
            Gift.HOMES, new ItemStack(Items.RED_BED));
    private final ItemStack unknown = new ItemStack(Items.EXPERIENCE_BOTTLE);
    private final ItemStack finished = new ItemStack(Items.NETHER_STAR);
    private final ItemStack closet = new ItemStack(Items.ENDER_CHEST);

    @Nullable
    private Climb climb;
    private List<Integer> steps = List.of();
    // Read from the item once after every change; 0 is not read yet.
    private int starColor;
    private Rect me = NOWHERE;
    private Rect stairs = NOWHERE;
    private Rect sources = NOWHERE;
    private Rect unlock = NOWHERE;
    private Rect extras = NOWHERE;
    private Rect challenges = NOWHERE;
    private Rect wardrobe = NOWHERE;

    LevelView() {
        for (Origin origin : Origin.values()) {
            if (origin.item != null) {
                tools.put(origin, new ItemStack(origin.item));
            }
        }
    }

    /** Whether these are the items of the level menu in the words of a known server. */
    static boolean supports(List<MenuEntry> entries) {
        return Climb.of(entries) != null;
    }

    private static boolean known(int slot) {
        return switch (slot) {
            case PLAYER, PROGRESS, TODAY, MILESTONE, CHALLENGES, PERKS, WARDROBE -> true;
            default -> false;
        };
    }

    /** From low to high: your level, every goal above it, then the levels in between, and older ones if there is room left. */
    static List<Integer> steps(int level, List<Integer> goals, int most) {
        TreeSet<Integer> steps = new TreeSet<>(goals);
        steps.add(level);
        int end = steps.last();
        for (int next = level + 1; next < end && steps.size() < most; next++) {
            steps.add(next);
        }
        for (int past = level - 1; past > 0 && steps.size() < most; past--) {
            steps.add(past);
        }
        return List.copyOf(steps);
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        climb = Climb.of(entries);
        starColor = 0;
        if (climb == null) {
            return EMPTY;
        }
        place(area);
        List<Integer> goals = new ArrayList<>();
        if (climb.way() != null) {
            goals.add(climb.way().level());
        }
        if (climb.milestone() != null) {
            goals.add(climb.milestone().level());
        }
        if (climb.star() > climb.level()) {
            goals.add(climb.star());
        }
        steps = steps(climb.level(), goals, Math.clamp(stairs.width() / STEP_WIDTH, LEAST_STEPS, MOST_STEPS));

        List<Cell> cells = new ArrayList<>();
        cell(cells, CHALLENGES, challenges);
        cell(cells, WARDROBE, wardrobe);
        cell(cells, PLAYER, me);
        cell(cells, PROGRESS, stairs);
        cell(cells, TODAY, sources);
        cell(cells, MILESTONE, unlock);
        cell(cells, PERKS, extras);
        return new MenuLayout(cells, 0, 1, null);
    }

    private void cell(List<Cell> cells, int slot, Rect area) {
        if (climb.has(slot)) {
            cells.add(new Cell(slot, area.x(), area.y(), area.width(), area.height()));
        }
    }

    private void place(Rect area) {
        int gap = area.height() >= 300 ? 7 : area.height() >= 180 ? 4 : 3;
        int foot = Math.clamp(area.height() * FOOT_SHARE / SKETCH_HEIGHT, 16, 60);
        int rows = area.height() - foot - 2 * gap;
        int top = rows * TOP_SHARE / BOTH_ROWS;
        int second = area.y() + top + gap;
        int third = area.bottom() - foot;

        me = new Rect(area.x(), area.y(), area.width() * PLAYER_SHARE / SKETCH_WIDTH, top);
        stairs = new Rect(me.right() + gap, area.y(), area.right() - me.right() - gap, top);
        sources = new Rect(area.x(), second, area.width() * SOURCES_SHARE / SKETCH_WIDTH, rows - top);
        unlock = new Rect(sources.right() + gap, second, area.right() - sources.right() - gap, rows - top);

        int right = area.right();
        wardrobe = NOWHERE;
        challenges = NOWHERE;
        if (climb.has(WARDROBE)) {
            int width = Math.min(170, area.width() * WARDROBE_SHARE / SKETCH_WIDTH);
            wardrobe = new Rect(right - width, third, width, foot);
            right = wardrobe.x() - gap;
        }
        if (climb.has(CHALLENGES)) {
            int width = Math.min(200, area.width() * CHALLENGES_SHARE / SKETCH_WIDTH);
            challenges = new Rect(right - width, third, width, foot);
            right = challenges.x() - gap;
        }
        extras = new Rect(area.x(), third, right - area.x(), foot);
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        return !shift && climb != null && (slot == CHALLENGES || slot == WARDROBE) && climb.has(slot) ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (climb == null || !climb.has(id) || id == CHALLENGES || id == WARDROBE) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        lines.add(id == PLAYER ? climb.player() : climb.sent().get(id).name());
        climb.sent().get(id).lore().lines().filter(line -> !line.isEmpty()).forEach(lines::add);
        if (id == PROGRESS && climb.way() != null) {
            // The bar of the server is made of | and . signs.
            lines.remove(1);
        }
        return lines;
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (climb != null) {
            ItemStack head = stacks.apply(PLAYER);
            if (starColor == 0) {
                starColor = head.getHoverName().visit((style, text) -> Optional.ofNullable(style.getColor())
                        .map(color -> 0xFF000000 | color.getValue()), Style.EMPTY).orElse(UiPalette.GOLD);
            }
            new Painter(g, UiFonts.select(font), climb, head, pointed).draw();
        }
    }

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    private static String levels(int count) {
        return count + (count == 1 ? " level" : " levels");
    }

    /** In half steps, so the pixels stay even. */
    private static float halves(float scale) {
        return (int) (scale * 2) / 2F;
    }

    private static int mix(int from, int to, float share) {
        int color = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int start = from >> shift & 0xFF;
            color = color << 8 | Math.round(start + ((to >> shift & 0xFF) - start) * share);
        }
        return color;
    }

    /** Ink 0 is the star and ink 1 its edge. */
    private static List<Dab> star(int size) {
        String[] rows = new String[size];
        for (int y = 0; y < size; y++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < size; x++) {
                row.append(inStar(x, y, size, 0.76F) ? 'a' : inStar(x, y, size, 1) ? 'b' : '.');
            }
            rows[y] = row.toString();
        }
        return dabs(rows);
    }

    // Folds the star into half a point: the side runs from the tip to the dent at 36 degrees and half the radius.
    private static boolean inStar(int x, int y, int size, float part) {
        double dx = x + 0.5 - size / 2.0;
        double dy = size / 2.0 * 1.05 - (y + 0.5);
        double fifth = Math.PI * 2 / 5;
        double angle = Math.abs(Math.IEEEremainder(Math.atan2(dx, dy), fifth));
        double radius = size / 2.0 * part;
        double across = Math.hypot(dx, dy) * Math.sin(angle);
        double along = Math.hypot(dx, dy) * Math.cos(angle);
        double dentAcross = radius / 2 * Math.sin(fifth / 2);
        double dentAlong = radius / 2 * Math.cos(fifth / 2);
        return dentAcross * (along - radius) - (dentAlong - radius) * across <= 0;
    }

    private static List<Dab> dabs(String... rows) {
        List<Dab> dabs = new ArrayList<>();
        for (int y = 0; y < rows.length; y++) {
            String row = rows[y];
            for (int x = 0; x < row.length(); ) {
                char ink = row.charAt(x);
                int start = x;
                while (x < row.length() && row.charAt(x) == ink) {
                    x++;
                }
                if (ink != '.') {
                    dabs.add(new Dab(start, y, x - start, ink - 'a'));
                }
            }
        }
        return List.copyOf(dabs);
    }

    @Nullable
    private static PlayerSkin skin(String player) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo listed = connection == null ? null : connection.getPlayerInfo(player);
        return listed == null ? null : listed.getSkin();
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final Climb shown;
        private final ItemStack head;
        private final int pointed;

        Painter(GuiGraphics g, Font font, Climb shown, ItemStack head, int pointed) {
            this.g = g;
            this.font = font;
            this.shown = shown;
            this.head = head;
            this.pointed = pointed;
        }

        void draw() {
            player();
            stairs();
            sources();
            unlock();
            extras();
            if (shown.has(CHALLENGES)) {
                door(challenges, pointed == CHALLENGES, tools.get(Origin.CHALLENGES), "Daily Challenges", "Challenges");
            }
            if (shown.has(WARDROBE)) {
                door(wardrobe, pointed == WARDROBE, closet, "Wardrobe");
            }
        }

        private void player() {
            ShopArt.panel(g, me, UiPalette.RAISED, 0);
            boolean large = me.height() >= LARGE_FROM;
            boolean roomy = me.height() >= ROOMY_FROM;
            int pad = large ? 12 : roomy ? 6 : 4;
            int left = me.x() + pad;
            int room = me.width() - 2 * pad;
            Way way = shown.way();
            int y = me.bottom() - pad - GLYPH - (large ? 4 : 0);
            if (way != null && roomy) {
                ShopArt.text(g, font, ShopArt.fitting(font, way.amounts(), room), left, y, 1, UiPalette.MUTED);
                y -= large ? 15 : 11;
            }
            ShopArt.text(g, font, ShopArt.fitting(font, way == null ? List.of(TOP_LEVEL, "Maximum level", "Max level") : way.left(), room),
                    left, y, 1, way == null ? UiPalette.GOLD : UiPalette.TEXT);
            int thick = large ? 14 : roomy ? 8 : 5;
            int bar = y - (large ? 7 : 4) - thick;
            ShopArt.bar(g, new Rect(left, bar, room, thick), way == null ? 1 : way.share(), way == null ? UiPalette.GOLD : UiPalette.CYAN);
            level(new Rect(left, me.y() + pad, room, bar - (large ? 10 : 4) - me.y() - pad));
        }

        private void level(Rect area) {
            int size = Math.min(area.height(), area.width() / 3);
            int cx = area.x() + size / 2;
            int cy = area.y() + area.height() / 2;
            glow(me, cx, cy, size * 2 / 3, starColor);
            star(cx, cy, size, starColor, mix(0xFF000000, starColor, 0.48F));

            int left = area.x() + size + (area.height() >= 60 ? 10 : 6);
            int room = area.right() - left;
            int line = GLYPH + (area.height() >= 60 ? 6 : 3);
            String count = Integer.toString(shown.level());
            String word = "Level ";
            float scale = 0;
            for (float larger : new float[]{3, 2, 1.5F}) {
                if (scale == 0 && font.width(word + count) * larger <= room && GLYPH * larger + 2 * line <= area.height()) {
                    scale = larger;
                }
            }
            if (scale == 0) {
                scale = 1;
                word = font.width(word + count) <= room ? word : font.width("Lv. " + count) <= room ? "Lv. " : "";
            }
            int tall = Math.round(GLYPH * scale);
            boolean named = tall + 2 * line <= area.height();
            int y = cy - (tall + (named ? 2 : 1) * line) / 2;
            if (named) {
                ShopArt.text(g, font, cut(shown.player(), room), left, y, 1, UiPalette.MUTED);
                y += line;
            }
            ShopArt.text(g, font, word, left, y, scale, UiPalette.TEXT);
            ShopArt.text(g, font, count, left + Math.round(font.width(word) * scale), y, scale, starColor);
            String total = ShopArt.fitting(font, List.of(shown.total() + " XP in total", shown.total() + " XP"), room);
            ShopArt.text(g, font, total, left, y + tall + line - GLYPH, 1, UiPalette.MUTED);
        }

        private void stairs() {
            Rect r = stairs;
            int count = steps.size();
            int lowest = Math.max(LOWEST_STEP, r.height() * 30 / TOP_SHARE);
            int rise = Math.max(1, r.height() * 8 / TOP_SHARE);
            int edge = r.height() >= LARGE_FROM ? 3 : 2;
            int milestone = shown.milestone() == null ? 0 : shown.milestone().level();
            together(() -> {
                for (int band = 0; band < SKY_BANDS; band++) {
                    g.fill(r.x(), r.y() + r.height() * band / SKY_BANDS, r.right(), r.y() + r.height() * (band + 1) / SKY_BANDS,
                            mix(SKY_TOP, SKY_BOTTOM, band / (SKY_BANDS - 1F)));
                }
                for (int i = 0; i < count; i++) {
                    Rect step = step(i, lowest + i * rise);
                    int color = color(steps.get(i), milestone);
                    wall(step, color == 0 ? DARK : LIT);
                    g.fill(step.right() - 1, step.y(), step.right(), step.bottom(), STEP_SHADE);
                    g.fill(step.x(), step.y(), step.right(), step.y() + edge, color == 0 ? TREAD : color);
                }
            });
            for (int i = 0; i < count; i++) {
                Rect step = step(i, lowest + i * rise);
                int color = color(steps.get(i), milestone);
                String number = ShopArt.fitting(font, List.of(Integer.toString(steps.get(i))), step.width());
                centered(number, step.x() + step.width() / 2, step.y() + edge + Math.min(8, (step.height() - edge - GLYPH) / 2), 1,
                        color == 0 ? UiPalette.MUTED : color);
            }

            int pad = r.height() >= LARGE_FROM ? 12 : 5;
            int room = step(count - 1, lowest).x() - r.x() - pad;
            int under = r.y() + pad + (pad > 5 ? 15 : 11);
            String reward = ShopArt.fitting(font, reward(), room);
            String star = ShopArt.fitting(font, shown.star() == 0 ? List.of(TOP_STAR, "Maximum star") : List.of(
                    "Next star in " + levels(shown.star() - shown.level()), "Star in " + levels(shown.star() - shown.level())), room);
            ShopArt.text(g, font, reward, r.x() + pad, r.y() + pad, 1, UiPalette.GOLD);
            ShopArt.text(g, font, star, r.x() + pad, under, 1, UiPalette.TEXT);

            int textRight = r.x() + pad + Math.max(font.width(reward), font.width(star));
            for (int i = 0; i < count; i++) {
                int level = steps.get(i);
                Rect step = step(i, lowest + i * rise);
                int ceiling = step.x() < textRight ? under + GLYPH + 1 : r.y() + 2;
                Rect above = new Rect(step.x() + 1, ceiling, step.width() - 2, step.y() - ceiling);
                boolean chest = level == milestone && !shown.milestone().rewards().isEmpty();
                boolean next = level == shown.star() && level > shown.level();
                if (level == shown.level()) {
                    figure(above, r.height() * 48 / TOP_SHARE);
                }
                if (next) {
                    nextStar(chest ? new Rect(above.x(), above.y(), above.width(), above.height() * 2 / 5) : above);
                }
                if (chest) {
                    chest(next ? new Rect(above.x(), above.y() + above.height() * 2 / 5, above.width(), above.height() * 3 / 5) : above,
                            step.y());
                }
            }
        }

        private List<String> reward() {
            if (shown.milestone() == null) {
                return List.of(NO_MILESTONE, "All rewards");
            }
            String ahead = " in " + levels(shown.milestone().level() - shown.level());
            return shown.milestone().rewards().isEmpty() ? List.of("Next milestone" + ahead, "Milestone" + ahead)
                    : List.of("Next reward" + ahead, "Reward" + ahead);
        }

        private Rect step(int index, int height) {
            int left = stairs.x() + stairs.width() * index / steps.size();
            int right = stairs.x() + stairs.width() * (index + 1) / steps.size();
            return new Rect(left, stairs.bottom() - height, right - left, height);
        }

        /** 0 for a level where nothing special happens. */
        private int color(int level, int milestone) {
            return level == shown.level() ? UiPalette.CYAN : level == milestone ? UiPalette.GOLD
                    : level == shown.star() ? UiPalette.TEXT : 0;
        }

        private void wall(Rect r, Wall wall) {
            g.fill(r.x(), r.y(), r.right(), r.bottom(), wall.mortar());
            for (int row = 0; row * BRICK_HEIGHT < r.height(); row++) {
                int top = r.y() + row * BRICK_HEIGHT;
                int bottom = Math.min(r.bottom(), top + BRICK_HEIGHT - 1);
                for (int x = r.x() - row % 2 * BRICK_WIDTH / 2; x < r.right(); x += BRICK_WIDTH) {
                    int left = Math.max(r.x(), x);
                    int right = Math.min(r.right(), x + BRICK_WIDTH - 1);
                    if (left < right) {
                        g.fill(left, top, right, bottom, wall.face());
                        g.fill(left, top, right, top + 1, wall.light());
                    }
                }
            }
        }

        /** The player with their own skin; without room only the face, and without a skin the head that the server sent. */
        private void figure(Rect room, int height) {
            float scale = halves(Math.min(Math.min(room.height(), height) / 32F, room.width() / 16F));
            int cx = room.x() + room.width() / 2;
            PlayerSkin skin = skin(shown.player());
            if (skin != null && scale >= 1) {
                body(skin, cx - 8 * scale, room.bottom() - 32 * scale, scale);
                return;
            }
            int size = Math.min(Math.min(room.height(), room.width()), 32) / 8 * 8;
            if (size > 0 && skin != null) {
                ShopArt.head(g, font, shown.player(), cx - size / 2, room.bottom() - size, size);
            } else if (size > 0) {
                ShopArt.item(g, font, head, cx - size / 2, room.bottom() - size, (float) size / ITEM, 0, 0);
            }
        }

        private void body(PlayerSkin skin, float x, float y, float scale) {
            int arm = skin.model() == PlayerSkin.Model.SLIM ? 3 : 4;
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(scale, scale, 1);
            part(skin.texture(), 4, 0, 8, 8, 8, 8);
            part(skin.texture(), 4, 8, 8, 12, 20, 20);
            part(skin.texture(), 4 - arm, 8, arm, 12, 44, 20);
            part(skin.texture(), 12, 8, arm, 12, 36, 52);
            part(skin.texture(), 4, 20, 4, 12, 4, 20);
            part(skin.texture(), 8, 20, 4, 12, 20, 52);
            RenderSystem.enableBlend();
            part(skin.texture(), 4, 0, 8, 8, 40, 8);
            part(skin.texture(), 4, 8, 8, 12, 20, 36);
            part(skin.texture(), 4 - arm, 8, arm, 12, 44, 36);
            part(skin.texture(), 12, 8, arm, 12, 52, 52);
            part(skin.texture(), 4, 20, 4, 12, 4, 36);
            part(skin.texture(), 8, 20, 4, 12, 4, 52);
            RenderSystem.disableBlend();
            g.pose().popPose();
        }

        private void part(ResourceLocation texture, int x, int y, int width, int height, int u, int v) {
            g.blit(texture, x, y, width, height, u, v, width, height, SKIN, SKIN);
        }

        private void chest(Rect room, int floor) {
            float scale = Math.min(Math.min((float) room.width() / CHEST_WIDTH, (float) room.height() / CHEST_HEIGHT),
                    stairs.height() * 1.2F / TOP_SHARE);
            scale = scale < 1 ? scale : halves(scale);
            int width = (int) (CHEST_WIDTH * scale);
            int height = (int) (CHEST_HEIGHT * scale);
            if (height >= GLYPH) {
                CounterArt.chest(g, new Rect(room.x() + (room.width() - width) / 2, floor - height, width, height), true);
            }
        }

        private void nextStar(Rect room) {
            int size = Math.min(Math.min(room.width(), room.height() - 2), Math.max(17, stairs.height() * 36 / TOP_SHARE));
            if (size >= GLYPH) {
                int cx = room.x() + room.width() / 2;
                int cy = room.bottom() - 2 - size / 2;
                glow(stairs, cx, cy, size, UiPalette.TEXT);
                star(cx, cy, size, UiPalette.PANEL_BOTTOM, UiPalette.TEXT);
            }
        }

        private void sources() {
            Rect r = sources;
            ShopArt.panel(g, r, UiPalette.RAISED, 0);
            Today today = shown.today();
            if (today == null) {
                centered(ShopArt.fitting(font, List.of("XP today is not available", "No XP data"), r.width() - 8),
                        r.x() + r.width() / 2, r.y() + (r.height() - GLYPH) / 2, 1, UiPalette.MUTED);
                return;
            }
            boolean large = r.height() >= LARGE_FROM;
            boolean roomy = r.height() >= ROOMY_FROM;
            int pad = large ? 12 : 5;
            int room = r.width() - 2 * pad;
            List<String> totals = List.of(today.total() + " of " + today.cap() + " XP today", today.total() + "/" + today.cap() + " XP");
            ShopArt.text(g, font, ShopArt.fitting(font, roomy ? List.of("Where your XP came from today", "Your XP today", "XP today") : totals,
                    room), r.x() + pad, r.y() + (large ? 10 : 5), 1, UiPalette.TEXT);

            List<Source> all = today.sources();
            int counted = today.counted();
            boolean split = counted > 0 && counted < all.size();
            int foot = r.bottom() - (large ? 16 : 13);
            int amounts = roomy ? foot - (large ? 20 : 11) : r.bottom() - 12;
            int names = roomy ? amounts - (large ? 13 : 10) : amounts;
            int top = r.y() + (large ? 30 : 16);
            int bottom = names - (large ? 6 : 3);
            int between = split ? large ? 14 : 8 : 0;
            int pitch = (r.width() - 10 - between) / all.size();
            int tube = Math.max(6, Math.min(pitch - 6, (bottom - top) * 4 / 5));
            if (split) {
                int line = r.x() + 5 + pitch * counted + between / 2;
                g.fill(line, top, line + 1, amounts + GLYPH, UiPalette.BORDER);
            }
            if (roomy) {
                String total = ShopArt.fitting(font, totals, room);
                ShopArt.text(g, font, total, r.x() + pad, foot, 1, UiPalette.MUTED);
                String extra = split ? ShopArt.fitting(font, List.of("On top of the " + today.cap(), "On top"),
                        room - font.width(total) - GLYPH) : "";
                ShopArt.text(g, font, extra, r.right() - pad - font.width(extra), foot, 1, UiPalette.MUTED);
            }

            float nameScale = all.stream().allMatch(source -> !ShopArt.fitting(font, source.names(), pitch).isEmpty()) ? 1 : 0.75F;
            float amountScale = all.stream().allMatch(source -> font.width(source.amounts().getFirst()) <= pitch) ? 1 : 0.75F;
            for (int i = 0; i < all.size(); i++) {
                Source source = all.get(i);
                int cx = r.x() + 5 + pitch * i + pitch / 2 + (split && i >= counted ? between : 0);
                tube(source, new Rect(cx - tube / 2, top, tube, bottom - top));
                if (roomy) {
                    String name = ShopArt.fitting(font, source.names(), (int) (pitch / nameScale));
                    centered(name.isEmpty() ? cut(source.names().getLast(), (int) (pitch / nameScale)) : name, cx, names, nameScale,
                            source.any() ? UiPalette.TEXT : UiPalette.MUTED);
                }
                centered(ShopArt.fitting(font, source.amounts(), (int) (pitch / amountScale)), cx, amounts, amountScale,
                        source.any() ? UiPalette.GREEN : UiPalette.MUTED);
            }
        }

        private void tube(Source source, Rect r) {
            boolean full = source.any() && source.share() == 1;
            ShopArt.panel(g, r, UiPalette.BACKDROP, full ? UiPalette.GREEN : 0);
            int inside = r.height() - 2;
            int filled = source.any() ? Math.max(2, (int) (inside * source.share())) : 0;
            if (filled > 0) {
                int level = r.bottom() - 1 - filled;
                g.fill(r.x() + 1, level, r.right() - 1, r.bottom() - 1, MenuPainter.alpha(UiPalette.GREEN, 0x6E));
                g.fill(r.x() + 1, level, r.right() - 1, level + 2, UiPalette.GREEN);
            }
            float scale = Math.max(0.5F, halves(Math.min(r.width() - 10, r.height() - 4) / (float) ITEM));
            if (r.width() >= 10) {
                int size = Math.round(ITEM * scale);
                int x = r.x() + (r.width() - size) / 2;
                int y = r.y() + (r.height() - size) / 2;
                float shade = source.any() ? 0 : 0.6F;
                if (source.origin() == Origin.COBBLEMON) {
                    paint(BALL, x, y, scale, BALL_INKS);
                } else if (source.origin() == Origin.BONUS) {
                    star(x + size / 2, y + size / 2, size, UiPalette.GOLD, BONUS_EDGE);
                } else {
                    ShopArt.item(g, font, source.origin() == null ? unknown : tools.get(source.origin()), x, y, scale, shade, UiPalette.BACKDROP);
                    shade = 0;
                }
                if (shade > 0) {
                    g.fill(x, y, x + size, y + size, MenuPainter.alpha(UiPalette.BACKDROP, Math.round(255 * shade)));
                }
            }
            if (full && r.width() >= 26) {
                Rect badge = new Rect(r.right() - 10, r.bottom() - 9, 12, 10);
                g.pose().pushPose();
                g.pose().translate(0, 0, OVER_ITEMS);
                ShopArt.panel(g, badge, UiPalette.GREEN, 0);
                ShopArt.icon(g, Icon.CHECK, badge.x() + 2, badge.y() + 2, 1, UiPalette.BACKDROP);
                g.pose().popPose();
            }
        }

        private void unlock() {
            Rect r = unlock;
            ShopArt.panel(g, r, GIFT_FILL, UiPalette.GOLD);
            boolean large = r.height() >= LARGE_FROM;
            int cx = r.x() + r.width() / 2;
            Milestone next = shown.milestone();
            centered(ShopArt.fitting(font, next == null ? List.of(NO_MILESTONE, "All milestones", "All done")
                    : List.of("You get at level " + next.level(), "At level " + next.level()), r.width() - 6),
                    cx, r.y() + (large ? 10 : 5), 1, UiPalette.GOLD);
            int top = r.y() + (large ? 24 : 15);
            Rect body = new Rect(r.x() + 4, top, r.width() - 8, r.bottom() - (large ? 8 : 3) - top);
            if (next == null) {
                glow(r, cx, body.y() + body.height() / 2, 36, UiPalette.GOLD);
                item(finished, body, 3);
            } else if (next.rewards().isEmpty()) {
                centered(ShopArt.fitting(font, List.of("No rewards here", "No rewards"), body.width()), cx,
                        body.y() + (body.height() - GLYPH) / 2, 1, UiPalette.MUTED);
            } else if (next.rewards().size() <= 2 && body.height() >= 80) {
                pictures(next.rewards(), body);
            } else {
                rows(next.rewards(), body);
            }
        }

        private void pictures(List<Reward> rewards, Rect body) {
            int width = body.width() / rewards.size();
            for (int i = 0; i < rewards.size(); i++) {
                Reward reward = rewards.get(i);
                Rect picture = new Rect(body.x() + width * i + 4, body.y(), width - 8, body.height() - 38);
                int cx = picture.x() + picture.width() / 2;
                glow(unlock, cx, picture.y() + picture.height() / 2, Math.min(width / 2, 40), UiPalette.GOLD);
                gift(reward.gift(), picture, 3);
                float scale = ShopArt.scaleFor(font, reward.value(), width - 4, 2, 1.5F, 1, 0.75F);
                String value = scale > 0 ? reward.value() : reward.gift() == Gift.COSMETIC ? cut(reward.value(), width - 4) : "";
                scale = scale == 0 ? 1 : scale;
                centered(value, cx, body.bottom() - 13 - Math.round(GLYPH * scale), scale,
                        reward.gift() == Gift.COINS ? UiPalette.GOLD : UiPalette.TEXT);
                centered(ShopArt.fitting(font, reward.units(), width - 2), cx, body.bottom() - GLYPH, 1, UiPalette.MUTED);
            }
        }

        private void rows(List<Reward> rewards, Rect body) {
            int columns = rewards.size() > 2 ? 2 : 1;
            int places = columns * Math.max(1, body.height() / GIFT_ROW);
            int fitting = rewards.size() <= places ? rewards.size() : places - 1;
            int rows = Math.ceilDiv(Math.min(rewards.size(), places), columns);
            int height = Math.min(40, body.height() / rows);
            int top = body.y() + (body.height() - rows * height) / 2;
            int width = body.width() / columns;
            for (int i = 0; i < Math.min(rewards.size(), places); i++) {
                Rect place = new Rect(body.x() + i % columns * width, top + i / columns * height, width - 2, height);
                if (i == fitting) {
                    centered(ShopArt.fitting(font, List.of("+" + (rewards.size() - fitting) + " more"), place.width()),
                            place.x() + place.width() / 2, place.y() + (height - GLYPH) / 2, 1, UiPalette.MUTED);
                } else {
                    row(rewards.get(i), place);
                }
            }
        }

        private void row(Reward reward, Rect place) {
            int size = Math.round(ITEM * Math.min(2, halves((place.height() - 1) / (float) ITEM)));
            gift(reward.gift(), new Rect(place.x(), place.y() + (place.height() - size) / 2, size, size), 2);
            int left = place.x() + size + 3;
            int room = place.right() - left;
            int color = reward.gift() == Gift.COINS ? UiPalette.GOLD : UiPalette.TEXT;
            String unit = ShopArt.fitting(font, reward.units(), room);
            if (place.height() >= 20 && !unit.isEmpty()) {
                int y = place.y() + (place.height() - 2 * GLYPH - 2) / 2;
                value(reward, left, y, room, color);
                ShopArt.text(g, font, unit, left, y + GLYPH + 2, 1, UiPalette.MUTED);
            } else {
                String label = ShopArt.fitting(font, reward.labels(), room);
                int y = place.y() + (place.height() - GLYPH) / 2;
                if (label.isEmpty()) {
                    value(reward, left, y, room, color);
                } else {
                    ShopArt.text(g, font, label, left, y, 1, color);
                }
            }
        }

        private void value(Reward reward, int x, int y, int room, int color) {
            float scale = ShopArt.scaleFor(font, reward.value(), room, 1, 0.75F);
            if (scale > 0) {
                ShopArt.text(g, font, reward.value(), x, y, scale, color);
            } else if (reward.gift() == Gift.COSMETIC) {
                ShopArt.text(g, font, cut(reward.value(), room), x, y, 1, color);
            }
        }

        // The number of coins is only a picture.
        private void gift(Gift gift, Rect area, float most) {
            if (gift == Gift.COINS) {
                CounterArt.coins(g, area, GIFT_COINS);
            } else {
                item(gifts.get(gift), area, most);
            }
        }

        private void item(ItemStack stack, Rect area, float most) {
            float scale = Math.min(most, halves(Math.min(area.width(), area.height()) / (float) ITEM));
            if (scale > 0) {
                int size = Math.round(ITEM * scale);
                ShopArt.item(g, font, stack, area.x() + (area.width() - size) / 2, area.y() + (area.height() - size) / 2, scale, 0, 0);
            }
        }

        private void extras() {
            List<Reward> perks = shown.perks();
            if (perks.isEmpty()) {
                return;
            }
            boolean headed = extras.height() >= 44;
            int top = extras.y() + (headed ? 14 : 0);
            int height = extras.bottom() - top;
            if (headed) {
                ShopArt.text(g, font, ShopArt.fitting(font, List.of("Extra from your levels", "Extra"), extras.width()),
                        extras.x(), extras.y() + 2, 1, UiPalette.MUTED);
            }
            int icon = height < 28 ? ITEM : Math.round(ITEM * Math.min(2, halves(height / (float) ITEM)));
            for (float scale : height >= 28 ? new float[]{2, 1} : new float[]{1}) {
                for (int form = height >= 20 ? 0 : 2; form <= 2; form++) {
                    int needed = 0;
                    for (Reward perk : perks) {
                        needed += icon + 4 + perkWidth(perk, form, scale);
                    }
                    int free = extras.width() - needed - 6 * (perks.size() - 1);
                    if (free >= 0 && (form < 2 || scale == 1)) {
                        perks(perks, top, height, icon, form, scale, 6 + Math.min(18, free / perks.size()));
                        return;
                    }
                }
            }
        }

        /** Form 0 has the long unit, 1 the short one and 2 none. */
        private int perkWidth(Reward perk, int form, float scale) {
            return Math.max(Math.round(font.width(perk.value()) * scale), font.width(unit(perk, form)));
        }

        private static String unit(Reward perk, int form) {
            return form == 0 ? perk.units().getFirst() : form == 1 ? perk.units().getLast() : "";
        }

        private void perks(List<Reward> perks, int top, int height, int icon, int form, float scale, int gap) {
            int x = extras.x();
            int tall = Math.round(GLYPH * scale);
            int y = top + (height - tall - (form < 2 ? GLYPH + 2 : 0)) / 2;
            for (Reward perk : perks) {
                gift(perk.gift(), new Rect(x, top + (height - icon) / 2, icon, icon), 2);
                ShopArt.text(g, font, perk.value(), x + icon + 4, y, scale, perk.nothing() ? UiPalette.MUTED : UiPalette.GREEN);
                ShopArt.text(g, font, unit(perk, form), x + icon + 4, y + tall + 2, 1, UiPalette.MUTED);
                x += icon + 4 + perkWidth(perk, form, scale) + gap;
            }
        }

        private void door(Rect r, boolean hovered, ItemStack stack, String... labels) {
            ShopArt.panel(g, r, hovered ? UiPalette.HOVER : UiPalette.RAISED, UiPalette.CYAN);
            boolean large = r.height() >= 44;
            int pad = large ? 9 : 4;
            int size = Math.round(ITEM * Math.min(2, halves((r.height() - 8) / (float) ITEM)));
            int picture = size + (large ? 6 : 3);
            int arrow = Icon.RIGHT.width() + 3;
            int room = r.width() - 2 * pad;
            List<String> names = List.of(labels);
            // A name comes before the arrow, and the arrow before the picture.
            String label = ShopArt.fitting(font, names, room - picture - arrow);
            boolean pointing = !label.isEmpty();
            label = pointing ? label : ShopArt.fitting(font, names, room - picture);
            boolean pictured = !label.isEmpty();
            label = pictured ? label : ShopArt.fitting(font, names, room);
            label = label.isEmpty() ? cut(names.getLast(), room) : label;
            int left = pictured ? r.x() + pad + picture : r.x() + (r.width() - font.width(label)) / 2;
            if (pictured) {
                item(stack, new Rect(r.x() + pad, r.y() + (r.height() - size) / 2, size, size), 2);
            }
            if (pointing) {
                ShopArt.icon(g, Icon.RIGHT, r.right() - pad - Icon.RIGHT.width(), r.y() + (r.height() - Icon.RIGHT.height()) / 2, 1,
                        UiPalette.CYAN);
            }
            ShopArt.text(g, font, label, left, r.y() + (r.height() - GLYPH) / 2, 1, UiPalette.TEXT);
        }

        private void star(int cx, int cy, int size, int fill, int edge) {
            float large = size >= 33 ? halves(size / 33F) : 0;
            float small = size >= 17 ? halves(size / 17F) : size / 17F;
            boolean detailed = large * 33 >= small * 17 * 0.9F;
            float scale = detailed ? large : small;
            float drawn = (detailed ? 33 : 17) * scale;
            paint(detailed ? LARGE_STAR : SMALL_STAR, cx - drawn / 2, cy - drawn / 2, scale, fill, edge);
        }

        private void paint(List<Dab> art, float x, float y, float scale, int... colors) {
            g.pose().pushPose();
            g.pose().translate((int) x, (int) y, 0);
            g.pose().scale(scale, scale, 1);
            together(() -> {
                for (Dab dab : art) {
                    g.fill(dab.x(), dab.y(), dab.x() + dab.width(), dab.y() + 1, colors[dab.ink()]);
                }
            });
            g.pose().popPose();
        }

        /** Stays inside this frame. */
        private void glow(Rect frame, int cx, int cy, int radius, int color) {
            int most = Math.min(Math.min(cx - frame.x(), frame.right() - cx), Math.min(cy - frame.y(), frame.bottom() - cy));
            if (Math.min(radius, most) > 0) {
                ShopArt.glow(g, cx, cy, Math.min(radius, most), color);
            }
        }

        private void centered(String value, int cx, int y, float scale, int color) {
            ShopArt.text(g, font, value, cx - Math.round(font.width(value) * scale) / 2, y, scale, color);
        }

        /** Only for names; a number is never cut. */
        private String cut(String value, int room) {
            if (font.width(value) <= room) {
                return value;
            }
            int dots = font.width("...");
            return dots > room ? "" : font.plainSubstrByWidth(value, room - dots) + "...";
        }

        // On its own every fill is a draw call; this makes it one for the whole picture.
        @SuppressWarnings("deprecation")
        private void together(Runnable fills) {
            g.drawManaged(fills);
        }
    }
}
