package com.senne.betterui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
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
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
    private static final int PLAYER_SHARE = 236;
    private static final int SOURCES_SHARE = 440;
    private static final int TOP_SHARE = 146;
    private static final int BOTH_ROWS = 281;
    private static final int LARGE_FROM = 120;
    private static final int ROOMY_FROM = 80;

    private static final int MOST_STEPS = 8;
    private static final int LEAST_STEPS = 4;
    private static final int LEAST_BLOCK = 20;
    private static final int MOST_BLOCK = 48;
    private static final int TINY_BLOCK = 8;
    private static final int ITEM_Z = 150;
    private static final int LARGE_PLATE_FROM = 32;
    private static final int DIGIT = 7;
    private static final int PLATE = 0xD7;
    private static final int REST = 0xFFC8D0E0;
    private static final int STAR_LIGHT = 0xFFD2E1FF;
    private static final int SOFT_CELLS = 16;

    // Shares of the width of a block that is drawn like an item in a slot: turned by 45 and tilted by 30 degrees.
    private static final float BLOCK_SCALE = 0.0707F;
    private static final float BLOCK_HEIGHT = 1.112F;
    private static final float BLOCK_FACE = 0.25F;
    private static final float BLOCK_GAP = 0.2F;
    private static final float SHADOW_ROOM = 0.2F;
    private static final float MOST_RISE = 0.2F;
    private static final float LEAST_RISE = 0.1F;
    private static final float CHEST_SHARE = 0.75F;
    private static final float CHEST_MIDDLE = 0.23F;
    private static final float CHEST_ABOVE = 0.32F;
    private static final float CHEST_FORWARD = 0.31F;

    // The star itself fills three quarters of its square, so it becomes about two thirds of the block.
    private static final float STAR_SHARE = 0.89F;
    private static final float STAR_AIR = 0.06F;

    private static final float FIGURE_SCALE = 0.6F;
    private static final float FIGURE_ABOVE = 0.88F;
    private static final float SHORT_FIGURE_ABOVE = 0.7F;
    // In blocks, so it grows with the scale of the player.
    private static final float FIGURE_TALL = 1.9F;
    private static final float BODY_TURN = -22;
    private static final float HEAD_TURN = -44;
    // Turned along with the player, whose face the usual lights of a menu would leave dark.
    private static final Vector3f FRONT_LIGHT = new Vector3f(0.45F, -0.45F, 1).normalize();
    private static final Vector3f SIDE_LIGHT = new Vector3f(-0.5F, -1, 0).normalize();

    private static final int GIFT_COINS = 8;
    private static final int GIFT_ROW = 9;
    private static final ResourceLocation POKE_BALL = ResourceLocation.fromNamespaceAndPath("cobblemon", "poke_ball");

    private static final Pattern LEVEL_TEXT = Pattern.compile("Level (\\d{1,9})\nTotal XP: (\\d{1,18})");
    private static final Pattern XP_TEXT = Pattern.compile("(\\d{1,18}) / (\\d{1,18}) XP to level (\\d{1,9})");
    private static final Pattern STAR_TEXT = Pattern.compile("Next star in (\\d{1,9}) levels?");
    private static final Pattern SOURCE_TEXT = Pattern.compile("(.+): (\\d{1,18}) / (\\d{1,18})");
    private static final Pattern MILESTONE_TEXT = Pattern.compile("Next milestone: level (\\d{1,9})");
    private static final Pattern PERK_TEXT = Pattern.compile("\\+(\\d{1,9}) (claim chunks|force-load chunks|homes)");
    private static final String TOP_LEVEL = "Maximum level reached";
    private static final String TOP_STAR = "Maximum star reached";
    private static final String NO_MILESTONE = "All milestones reached";

    /** Where XP comes from. The daily cap does not count the last two. */
    private enum Origin {
        LOGIN("Login", Items.OAK_DOOR, false, "Login"),
        PLAYTIME("Active time", Items.CLOCK, false, "Playtime", "Time"),
        QUESTS("Quest", Items.KNOWLEDGE_BOOK, false, "Quests", "Quest"),
        MINING("Mining", Items.DIAMOND_PICKAXE, false, "Mining", "Mine"),
        COMBAT("Combat", Items.DIAMOND_SWORD, false, "Combat", "Fight"),
        COBBLEMON("Cobblemon", null, false, "Cobblemon", "Cobble", "Mons"),
        CHALLENGES("Daily challenge", Items.WRITABLE_BOOK, true, "Challenges", "Daily"),
        BONUS("Daily bonus", Items.NETHER_STAR, true, "Bonus");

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

    /** Floating blocks from left to right that rise evenly, below or beside the two lines at the top left. */
    private record Trail(Rect frame, Climb climb, List<Integer> levels, int size, float rise) {
        static Trail of(Rect frame, Climb climb) {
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
            int count = MOST_STEPS;
            while (count > LEAST_STEPS && widest(frame, count) < LEAST_BLOCK) {
                count--;
            }
            List<Integer> levels = steps(climb.level(), goals, count);
            int size = Math.clamp(widest(frame, levels.size()), 1, MOST_BLOCK);
            Trail trail = new Trail(frame, climb, levels, size, 0);
            while (size > TINY_BLOCK && trail.highestRise() < size * LEAST_RISE) {
                trail = new Trail(frame, climb, levels, --size, 0);
            }
            return new Trail(frame, climb, levels, size, Math.max(0, trail.highestRise()));
        }

        private static int widest(Rect frame, int count) {
            return (int) ((frame.width() - 2 * margin(frame)) / (count + BLOCK_GAP * (count - 1)));
        }

        private static int margin(Rect frame) {
            return Math.max(3, frame.width() / 68);
        }

        /** Below 0 when the first block has no room either. */
        private float highestRise() {
            float rise = size * MOST_RISE;
            for (int i = 0; i < levels.size(); i++) {
                float free = lowestTop() - above(i) - ceiling(i);
                if (i > 0) {
                    rise = Math.min(rise, free / i);
                } else if (free < 0) {
                    return -1;
                }
            }
            return rise;
        }

        private float lowestTop() {
            return frame.bottom() - size * (SHADOW_ROOM + BLOCK_HEIGHT);
        }

        private float pitch() {
            return (float) (frame.width() - 2 * margin(frame) - size) / Math.max(1, levels.size() - 1);
        }

        private float middle(int index) {
            return frame.x() + margin(frame) + size / 2F + index * pitch();
        }

        private float top(int index) {
            return lowestTop() - index * rise;
        }

        private float face(int index) {
            return top(index) + size * BLOCK_FACE;
        }

        private int pad() {
            return frame.height() >= LARGE_FROM ? 12 : 5;
        }

        private int secondLine() {
            return frame.y() + pad() + (pad() > 5 ? 15 : 11);
        }

        /** The first half stays below the lines, the rest may stand beside them. */
        private boolean underLines(int index) {
            return index <= levels.size() / 2;
        }

        private int ceiling(int index) {
            return underLines(index) ? secondLine() + GLYPH + 1 : frame.y() + 2;
        }

        /** How far the things on this block reach above it. */
        private float above(int index) {
            float above = now(index) ? size * (underLines(index) ? SHORT_FIGURE_ABOVE : FIGURE_ABOVE) : 0;
            return above + (chest(index) ? size * CHEST_ABOVE : 0) + (star(index) ? starSize() + size * STAR_AIR : 0);
        }

        /** In half steps of an item, so the pixels stay even. */
        private int starSize() {
            return Math.max(ITEM, Math.round(size * STAR_SHARE / GLYPH) * GLYPH);
        }

        private float starBottom(int index) {
            return top(index) - size * (STAR_AIR + (chest(index) ? CHEST_ABOVE : 0));
        }

        private int lineRoom() {
            float right = frame.right() - pad();
            for (int i = 0; i < levels.size(); i++) {
                if (!underLines(i) && top(i) - above(i) < secondLine() + GLYPH + 1) {
                    right = Math.min(right, middle(i) - size / 2F - 2);
                }
            }
            return (int) right - frame.x() - pad();
        }

        private boolean now(int index) {
            return levels.get(index) == climb.level();
        }

        private boolean reward(int index) {
            return climb.milestone() != null && levels.get(index) == climb.milestone().level();
        }

        private boolean chest(int index) {
            return reward(index) && !climb.milestone().rewards().isEmpty();
        }

        private boolean star(int index) {
            return climb.star() > climb.level() && levels.get(index) == climb.star();
        }

        private int color(int index) {
            return now(index) ? UiPalette.CYAN : reward(index) ? UiPalette.GOLD : star(index) ? UiPalette.TEXT : REST;
        }

        private List<Item> blocks() {
            List<Item> blocks = new ArrayList<>();
            boolean purpur = true;
            for (int i = 0; i < levels.size(); i++) {
                if (now(i) || reward(i) || star(i)) {
                    blocks.add(now(i) ? Items.END_STONE : reward(i) ? Items.GOLD_BLOCK : Items.QUARTZ_BLOCK);
                } else {
                    blocks.add(purpur ? Items.PURPUR_BLOCK : Items.END_STONE_BRICKS);
                    purpur = !purpur;
                }
            }
            return blocks;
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

    @Nullable
    private Climb climb;
    @Nullable
    private Trail trail;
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
        BuiltInRegistries.ITEM.getOptional(POKE_BALL).ifPresent(ball -> tools.put(Origin.COBBLEMON, new ItemStack(ball)));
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
        trail = Trail.of(stairs, climb);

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
        PageFrame frame = PageFrame.of(area);
        Rect body = frame.body();
        int gap = frame.size().gap;
        int rows = body.height() - gap;
        int top = rows * TOP_SHARE / BOTH_ROWS;
        int second = body.y() + top + gap;

        me = new Rect(body.x(), body.y(), body.width() * PLAYER_SHARE / SKETCH_WIDTH, top);
        stairs = new Rect(me.right() + gap, body.y(), body.right() - me.right() - gap, top);
        sources = new Rect(body.x(), second, body.width() * SOURCES_SHARE / SKETCH_WIDTH, rows - top);
        unlock = new Rect(sources.right() + gap, second, body.right() - sources.right() - gap, rows - top);

        boolean large = frame.size() == PageFrame.Size.LARGE;
        Rect foot = frame.foot();
        challenges = climb.has(CHALLENGES) ? link(foot, large, large ? "Daily Challenges" : "Challenges") : NOWHERE;
        foot = climb.has(CHALLENGES) ? rest(foot, challenges, gap) : foot;
        wardrobe = climb.has(WARDROBE) ? link(foot, large, "Wardrobe") : NOWHERE;
        extras = climb.has(WARDROBE) ? rest(foot, wardrobe, gap) : foot;
    }

    private static Rect link(Rect row, boolean large, String label) {
        int width = (large ? Ui.Button.NORMAL : Ui.Button.SMALL).width(SettingButton.font(), null, label);
        return new Rect(row.x(), row.y(), width, row.height());
    }

    private static Rect rest(Rect row, Rect taken, int gap) {
        int left = taken.right() + gap;
        return new Rect(left, row.y(), row.right() - left, row.height());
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
            new Painter(g, UiFonts.select(font), climb, trail, head, pointed).draw();
        }
    }

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    private static String levels(int count) {
        return count + (count == 1 ? " level" : " levels");
    }

    /** The largest whole number of times an item, so its pixels are equally large. */
    private static int whole(int size) {
        return Math.max(0, size / ITEM * ITEM);
    }

    /** In half steps, so the pixels stay even. */
    private static float halves(float scale) {
        return (int) (scale * 2) / 2F;
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final Climb shown;
        private final Trail trail;
        private final ItemStack head;
        private final int pointed;

        Painter(GuiGraphics g, Font font, Climb shown, Trail trail, ItemStack head, int pointed) {
            this.g = g;
            this.font = font;
            this.shown = shown;
            this.trail = trail;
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
                Ui.button(g, font, challenges, null, List.of("Daily Challenges", "Challenges"), Look.QUIET, pointed == CHALLENGES);
            }
            if (shown.has(WARDROBE)) {
                Ui.button(g, font, wardrobe, null, List.of("Wardrobe"), Look.QUIET, pointed == WARDROBE);
            }
        }

        private void player() {
            Ui.card(g, me, Ui.State.PLAIN, false);
            boolean large = me.height() >= LARGE_FROM;
            boolean roomy = me.height() >= ROOMY_FROM;
            int pad = large ? 12 : roomy ? 6 : 4;
            int left = me.x() + pad;
            int room = me.width() - 2 * pad;
            Way way = shown.way();
            int y = me.bottom() - pad - GLYPH - (large ? 4 : 0);
            if (way != null && roomy) {
                ShopArt.text(g, font, Ui.fitting(font, way.amounts(), room), left, y, 1, UiPalette.MUTED);
                y -= large ? 15 : 11;
            }
            ShopArt.text(g, font, Ui.fitting(font, way == null ? List.of(TOP_LEVEL, "Maximum level", "Max level") : way.left(), room),
                    left, y, 1, way == null ? UiPalette.GOLD : UiPalette.TEXT);
            int thick = large ? 14 : roomy ? 8 : 5;
            int bar = y - (large ? 7 : 4) - thick;
            ShopArt.bar(g, new Rect(left, bar, room, thick), way == null ? 1 : way.share(), way == null ? UiPalette.GOLD : UiPalette.CYAN);
            level(new Rect(left, me.y() + pad, room, bar - (large ? 10 : 4) - me.y() - pad));
        }

        private void level(Rect area) {
            int size = whole(Math.min(area.height(), area.width() / 3));
            int cx = area.x() + size / 2;
            int cy = area.y() + area.height() / 2;
            glow(me, cx, cy, size * 2 / 3, starColor);
            GameArt.netherStar(g, new Rect(area.x(), cy - size / 2, size, size), false);

            int left = area.x() + size + (area.height() >= 60 ? 10 : 6);
            int room = area.right() - left;
            int line = GLYPH + (area.height() >= 60 ? 6 : 3);
            String count = Integer.toString(shown.level());
            String word = "Level ";
            Ui.Type type = area.height() >= 60 ? Ui.Type.HERO : area.height() >= 38 ? Ui.Type.TITLE : Ui.Type.BODY;
            float scale = type.in(font, word + count, room);
            if (scale == 0) {
                scale = 1;
                word = font.width(word + count) <= room ? word : font.width("Lv. " + count) <= room ? "Lv. " : "";
            }
            int tall = Math.round(GLYPH * scale);
            boolean named = tall + 2 * line <= area.height();
            int y = cy - (tall + (named ? 2 : 1) * line) / 2;
            if (named) {
                ShopArt.text(g, font, Ui.fit(font, shown.player(), room), left, y, 1, UiPalette.MUTED);
                y += line;
            }
            ShopArt.text(g, font, word, left, y, scale, UiPalette.TEXT);
            ShopArt.text(g, font, count, left + Math.round(font.width(word) * scale), y, scale, starColor);
            String total = Ui.fitting(font, List.of(shown.total() + " XP in total", shown.total() + " XP"), room);
            ShopArt.text(g, font, total, left, y + tall + line - GLYPH, 1, UiPalette.MUTED);
        }

        private void stairs() {
            GameArt.end(g, stairs);
            int size = trail.size();
            int count = trail.levels().size();
            for (int i = 0; i < count; i++) {
                float cx = trail.middle(i);
                float top = trail.top(i);
                soft(cx, top + size * (BLOCK_HEIGHT + 0.04F), size * 0.5F, size * 0.16F, 0, 0xC8);
                if (trail.now(i)) {
                    soft(cx, top - size * 0.12F, size * 1.07F, size * 1.07F, UiPalette.CYAN, 0x5A);
                }
                if (trail.chest(i)) {
                    soft(cx, top - size * 0.05F, size * 1.3F, size * 1.3F, UiPalette.GOLD, 0xAA);
                }
                if (trail.star(i)) {
                    soft(cx, trail.starBottom(i) - trail.starSize() / 2F, size * 2.26F, size * 2.26F, STAR_LIGHT, 0x96);
                }
            }
            g.flush();

            List<Item> blocks = trail.blocks();
            for (int i = 0; i < count; i++) {
                float cx = trail.middle(i);
                float top = trail.top(i);
                solid(new ItemStack(blocks.get(i)), cx, top + size * BLOCK_HEIGHT / 2, size * BLOCK_SCALE, 0);
                if (trail.now(i)) {
                    figure(cx, trail.face(i), trail.ceiling(i));
                }
                if (trail.chest(i)) {
                    solid(new ItemStack(Items.CHEST), cx, trail.face(i) - size * CHEST_MIDDLE, size * BLOCK_SCALE * CHEST_SHARE,
                            size * CHEST_FORWARD + 1);
                }
                if (trail.star(i)) {
                    int star = trail.starSize();
                    ShopArt.item(g, font, finished, Math.round(cx - star / 2F), Math.round(trail.starBottom(i)) - star,
                            (float) star / ITEM, 0, 0);
                }
            }
            numbers();

            int left = stairs.x() + trail.pad();
            int room = trail.lineRoom();
            ShopArt.text(g, font, Ui.fitting(font, reward(), room), left, stairs.y() + trail.pad(), 1, UiPalette.GOLD);
            ShopArt.text(g, font, Ui.fitting(font, star(), room), left, trail.secondLine(), 1, UiPalette.TEXT);
        }

        /** Equally large plates low on the front edge of every block. */
        private void numbers() {
            int around = trail.size() >= LARGE_PLATE_FROM ? 2 : 1;
            int beside = around + 1;
            int room = (int) trail.pitch() - 2 * beside;
            List<String> numbers = trail.levels().stream().map(level -> trail.levels().size() == 1 ? Integer.toString(level)
                    : Ui.fitting(font, List.of(Integer.toString(level)), room)).toList();
            // The last pixel of a text is its spacing.
            int width = numbers.stream().mapToInt(font::width).max().orElse(1) - 1 + 2 * beside;
            int height = DIGIT + 2 * around;
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEMS);
            for (int i = 0; i < numbers.size(); i++) {
                String number = numbers.get(i);
                if (!number.isEmpty()) {
                    int x = Math.round(trail.middle(i) - width / 2F);
                    int y = Math.round(trail.top(i)) + trail.size() - height;
                    g.fill(x, y, x + width, y + height, MenuPainter.alpha(UiPalette.BACKDROP, PLATE));
                    ShopArt.text(g, font, number, x + (width - font.width(number) + 1) / 2, y + around, 1, trail.color(i));
                }
            }
            g.pose().popPose();
        }

        private List<String> reward() {
            if (shown.milestone() == null) {
                return List.of(NO_MILESTONE, "All rewards");
            }
            int left = shown.milestone().level() - shown.level();
            String name = shown.milestone().rewards().isEmpty() ? "milestone" : "reward";
            return ahead(name, left);
        }

        private List<String> star() {
            return shown.star() == 0 ? List.of(TOP_STAR, "Maximum star", "Max star") : ahead("star", shown.star() - shown.level());
        }

        private static List<String> ahead(String name, int left) {
            String alone = Character.toUpperCase(name.charAt(0)) + name.substring(1) + " in ";
            return List.of("Next " + name + " in " + levels(left), alone + levels(left), alone + left);
        }

        /** The player as in the wardrobe, turned to the higher blocks; before the game has one, the head that the server sent. */
        private void figure(float cx, float feet, int ceiling) {
            LivingEntity player = Minecraft.getInstance().player;
            if (player == null) {
                float size = Math.min(trail.size() * CHEST_SHARE, feet - ceiling);
                if (size > 0) {
                    solid(head, cx, feet - size / 2, size / ITEM, trail.size() * CHEST_FORWARD);
                }
                return;
            }
            int scale = (int) Math.min(trail.size() * FIGURE_SCALE, (feet - ceiling) / FIGURE_TALL);
            if (scale <= 0) {
                return;
            }
            float body = player.yBodyRot;
            float yaw = player.getYRot();
            float pitch = player.getXRot();
            float headBefore = player.yHeadRotO;
            float headNow = player.yHeadRot;
            player.yBodyRot = 180 + BODY_TURN;
            player.setYRot(180 + HEAD_TURN);
            player.setXRot(0);
            player.yHeadRot = player.getYRot();
            player.yHeadRotO = player.getYRot();
            render(player, cx, feet, scale / player.getScale());
            player.yBodyRot = body;
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.yHeadRotO = headBefore;
            player.yHeadRot = headNow;
        }

        // Like InventoryScreen, which always sets its own lights.
        private void render(LivingEntity player, float cx, float feet, float scale) {
            EntityRenderDispatcher entities = Minecraft.getInstance().getEntityRenderDispatcher();
            PoseStack pose = g.pose();
            g.enableScissor(stairs.x(), stairs.y(), stairs.right(), stairs.bottom());
            pose.pushPose();
            pose.translate(cx, feet, ITEM_Z + trail.size());
            pose.scale(scale, scale, -scale);
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            g.flush();
            RenderSystem.setShaderLights(FRONT_LIGHT, SIDE_LIGHT);
            entities.overrideCameraOrientation(new Quaternionf().rotateY(Mth.PI));
            entities.setRenderShadow(false);
            RenderSystem.runAsFancy(() -> entities.render(player, 0, 0, 0, 0, 1, pose, g.bufferSource(), LightTexture.FULL_BRIGHT));
            g.flush();
            entities.setRenderShadow(true);
            Lighting.setupFor3DItems();
            pose.popPose();
            g.disableScissor();
        }

        /** An item around this middle at any scale, brought forward to stand in front of the block below it. */
        private void solid(ItemStack stack, float cx, float cy, float scale, float forward) {
            g.pose().pushPose();
            g.pose().translate(cx - ITEM * scale / 2, cy - ITEM * scale / 2, forward);
            ShopArt.item(g, font, stack, 0, 0, scale, 0, 0);
            g.pose().popPose();
        }

        /** Light or shadow that fades out towards its rim and stops at the edge of the stairs. */
        private void soft(float cx, float cy, float radiusX, float radiusY, int color, int alpha) {
            VertexConsumer out = g.bufferSource().getBuffer(RenderType.gui());
            Matrix4f pose = g.pose().last().pose();
            for (int row = 0; row < SOFT_CELLS; row++) {
                for (int column = 0; column < SOFT_CELLS; column++) {
                    for (int corner = 0; corner < 4; corner++) {
                        float across = (column + corner / 2) * 2F / SOFT_CELLS - 1;
                        float down = (row + (corner == 1 || corner == 2 ? 1 : 0)) * 2F / SOFT_CELLS - 1;
                        float x = Math.clamp(cx + across * radiusX, stairs.x(), stairs.right());
                        float y = Math.clamp(cy + down * radiusY, stairs.y(), stairs.bottom());
                        double fade = Math.max(0, 1 - Math.hypot((x - cx) / radiusX, (y - cy) / radiusY));
                        out.addVertex(pose, x, y, 0).setColor(MenuPainter.alpha(color, (int) Math.round(alpha * fade * fade)));
                    }
                }
            }
        }

        private void sources() {
            Rect r = sources;
            Ui.card(g, r, Ui.State.PLAIN, false);
            Today today = shown.today();
            if (today == null) {
                centered(Ui.fitting(font, List.of("XP today is not available", "No XP data"), r.width() - 8),
                        r.x() + r.width() / 2, r.y() + (r.height() - GLYPH) / 2, UiPalette.MUTED);
                return;
            }
            boolean large = r.height() >= LARGE_FROM;
            boolean roomy = r.height() >= ROOMY_FROM;
            int pad = large ? 12 : 5;
            int room = r.width() - 2 * pad;
            List<String> totals = List.of(today.total() + " of " + today.cap() + " XP today", today.total() + "/" + today.cap() + " XP");
            ShopArt.text(g, font, Ui.fitting(font, roomy ? List.of("Where your XP came from today", "Your XP today", "XP today") : totals,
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
                String total = Ui.fitting(font, totals, room);
                ShopArt.text(g, font, total, r.x() + pad, foot, 1, UiPalette.MUTED);
                String extra = split ? Ui.fitting(font, List.of("On top of the " + today.cap(), "On top"),
                        room - font.width(total) - GLYPH) : "";
                ShopArt.text(g, font, extra, r.right() - pad - font.width(extra), foot, 1, UiPalette.MUTED);
            }

            boolean whole = all.stream().allMatch(source -> font.width(source.amounts().getFirst()) <= pitch);
            for (int i = 0; i < all.size(); i++) {
                Source source = all.get(i);
                int cx = r.x() + 5 + pitch * i + pitch / 2 + (split && i >= counted ? between : 0);
                tube(source, new Rect(cx - tube / 2, top, tube, bottom - top));
                if (roomy) {
                    String name = Ui.fitting(font, source.names(), pitch);
                    centered(name.isEmpty() ? Ui.fit(font, source.names().getLast(), pitch) : name, cx, names,
                            source.any() ? UiPalette.TEXT : UiPalette.MUTED);
                }
                centered(whole ? source.amounts().getFirst() : Ui.fitting(font, List.of(source.amounts().getLast()), pitch), cx, amounts,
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
                ItemStack tool = source.origin() == null ? unknown : tools.getOrDefault(source.origin(), unknown);
                ShopArt.item(g, font, tool, x, y, scale, source.any() ? 0 : 0.6F, UiPalette.BACKDROP);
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
            Ui.card(g, r, Ui.State.GOLD, false);
            boolean large = r.height() >= LARGE_FROM;
            int cx = r.x() + r.width() / 2;
            Milestone next = shown.milestone();
            centered(Ui.fitting(font, next == null ? List.of(NO_MILESTONE, "All milestones", "All done")
                    : List.of("You get at level " + next.level(), "At level " + next.level()), r.width() - 6),
                    cx, r.y() + (large ? 10 : 5), UiPalette.GOLD);
            int top = r.y() + (large ? 24 : 15);
            Rect body = new Rect(r.x() + 4, top, r.width() - 8, r.bottom() - (large ? 8 : 3) - top);
            if (next == null) {
                glow(r, cx, body.y() + body.height() / 2, 36, UiPalette.GOLD);
                item(finished, body, 3);
            } else if (next.rewards().isEmpty()) {
                centered(Ui.fitting(font, List.of("No rewards here", "No rewards"), body.width()), cx,
                        body.y() + (body.height() - GLYPH) / 2, UiPalette.MUTED);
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
                Rect value = new Rect(cx - width / 2 + 2, body.bottom() - 13 - Ui.Type.TITLE.height(), width - 4, Ui.Type.TITLE.height());
                if (reward.gift() == Gift.COSMETIC || font.width(reward.value()) <= value.width()) {
                    Ui.text(g, font, reward.value(), value, Ui.Type.TITLE, Ui.Align.CENTER,
                            reward.gift() == Gift.COINS ? UiPalette.GOLD : UiPalette.TEXT);
                }
                centered(Ui.fitting(font, reward.units(), width - 2), cx, body.bottom() - GLYPH, UiPalette.MUTED);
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
                    centered(Ui.fitting(font, List.of("+" + (rewards.size() - fitting) + " more"), place.width()),
                            place.x() + place.width() / 2, place.y() + (height - GLYPH) / 2, UiPalette.MUTED);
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
            String unit = Ui.fitting(font, reward.units(), room);
            if (place.height() >= 20 && !unit.isEmpty()) {
                int y = place.y() + (place.height() - 2 * GLYPH - 2) / 2;
                value(reward, left, y, room, color);
                ShopArt.text(g, font, unit, left, y + GLYPH + 2, 1, UiPalette.MUTED);
            } else {
                String label = Ui.fitting(font, reward.labels(), room);
                int y = place.y() + (place.height() - GLYPH) / 2;
                if (label.isEmpty()) {
                    value(reward, left, y, room, color);
                } else {
                    ShopArt.text(g, font, label, left, y, 1, color);
                }
            }
        }

        private void value(Reward reward, int x, int y, int room, int color) {
            if (reward.gift() == Gift.COSMETIC || font.width(reward.value()) <= room) {
                ShopArt.text(g, font, Ui.fit(font, reward.value(), room), x, y, 1, color);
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
            for (int form = extras.height() >= Ui.Button.NORMAL.height ? 0 : 2; form <= 2; form++) {
                int gap = form < 2 ? Ui.WIDE : Ui.SMALL;
                int needed = gap * (perks.size() - 1);
                for (Reward perk : perks) {
                    needed += ITEM + Ui.SMALL + perkWidth(perk, form);
                }
                if (needed <= extras.width()) {
                    perks(perks, form, gap);
                    return;
                }
            }
        }

        /** Form 0 has the long unit, 1 the short one and 2 none. */
        private int perkWidth(Reward perk, int form) {
            return Math.max(font.width(perk.value()), font.width(unit(perk, form)));
        }

        private static String unit(Reward perk, int form) {
            return form == 0 ? perk.units().getFirst() : form == 1 ? perk.units().getLast() : "";
        }

        private void perks(List<Reward> perks, int form, int gap) {
            int x = extras.x();
            int y = extras.y() + (extras.height() - GLYPH - (form < 2 ? GLYPH + Ui.TIGHT : 0)) / 2;
            for (Reward perk : perks) {
                gift(perk.gift(), new Rect(x, extras.y() + (extras.height() - ITEM) / 2, ITEM, ITEM), 1);
                int left = x + ITEM + Ui.SMALL;
                ShopArt.text(g, font, perk.value(), left, y, 1, perk.nothing() ? UiPalette.MUTED : UiPalette.GREEN);
                ShopArt.text(g, font, unit(perk, form), left, y + GLYPH + Ui.TIGHT, 1, UiPalette.MUTED);
                x = left + perkWidth(perk, form) + gap;
            }
        }

        /** Stays inside this frame. */
        private void glow(Rect frame, int cx, int cy, int radius, int color) {
            int most = Math.min(Math.min(cx - frame.x(), frame.right() - cx), Math.min(cy - frame.y(), frame.bottom() - cy));
            if (Math.min(radius, most) > 0) {
                ShopArt.glow(g, cx, cy, Math.min(radius, most), color);
            }
        }

        private void centered(String value, int cx, int y, int color) {
            ShopArt.text(g, font, value, cx - font.width(value) / 2, y, 1, color);
        }
    }
}
