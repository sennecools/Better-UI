package com.senne.betterui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PigModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** The pig race: four tracks with their backers, the pot and the stake, and the pigs that run between two server frames. */
final class RaceView implements MenuView {
    static final String TITLE = "Pig race";
    static final int ROWS = 6;
    static final int PIGS = 4;
    static final int TRACK = 1000;
    static final int FRAME_MILLIS = 200;
    static final int RUN_OUT_MILLIS = 600;

    // Places without a tag of their own, fixed in chest-layout.md.
    private static final int YOU = 40;
    private static final int RULES = 46;
    private static final int PRESETS = 47;
    private static final int PRESET_COUNT = 4;
    private static final int OTHER = 51;
    private static final int LEAVE = 52;
    private static final int ENTER = 53;

    private static final int NONE = -1;
    private static final int VERSION = 1;
    private static final int TICKS_PER_SECOND = 20;
    private static final int LAST_TICKS = 10 * TICKS_PER_SECOND;
    private static final int GLYPH = 8;
    private static final int PICKED_FILL = 0xFF16303F;
    private static final int WINNER_FILL = 0xFF17302A;
    private static final int POT_FILL = 0xFF2A2618;
    private static final int SHADOW = 0x5A000000;
    private static final int DUST = 0xFFD8C7A8;
    private static final int LOSER_SHADE = 0x5F;
    private static final int FACE_SHADE = 0x99;
    private static final int OVER_PIG_Z = 120;
    private static final int[] LANES = {0xFFE0503F, UiPalette.CYAN, UiPalette.GREEN, UiPalette.GOLD};
    private static final int[] CONFETTI = {UiPalette.GOLD, UiPalette.CYAN, UiPalette.GREEN, UiPalette.RED, UiPalette.TEXT};
    private static final String ELLIPSIS = "...";
    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?");
    private static final Map<String, String> SHORT = Map.of("Pick a pig first", "Pick a pig", "One moment...", "Wait...",
            "Choose another amount", "Change stake", "You have the maximum stake", "At the max");

    /** Draws what needs textures or models. */
    interface Scene {
        void track(GuiGraphics g, Rect area, int grass);

        /** The left and bottom edge of a pig that looks to the right; the stride goes on with the position. */
        void pig(GuiGraphics g, float left, float bottom, float size, int color, float position);
    }

    private enum Phase {
        IDLE, JOINING, CLOSING, LOCKING, RUNNING, SETTLING, DONE, HALTED;

        @Nullable
        static Phase of(String name) {
            return Arrays.stream(values()).filter(phase -> phase.name().equals(name)).findFirst().orElse(null);
        }

        boolean joinable() {
            return this == IDLE || this == JOINING;
        }
    }

    private record Backer(String id, String name, long stake, long payout) {
    }

    private record Runner(String name, List<String> lines, long total, int count, List<Backer> top, long would, int rank, boolean glints) {
    }

    /** What the items say now. A pig is null until its item was seen in this round. */
    private record Race(Phase phase, String round, String title, List<String> lines, long pot, int you, String result, int ticks, int of,
            Runner[] pigs, Map<String, Integer> acts) {
        boolean finished() {
            return Arrays.stream(pigs).anyMatch(pig -> pig != null && pig.rank() == 1 && pig.count() > 0);
        }

        int players() {
            return Arrays.stream(pigs).mapToInt(pig -> pig == null ? 0 : pig.count()).sum();
        }

        boolean mine(int lane) {
            Runner pig = pigs[lane];
            return you > 0 ? you == lane + 1 : phase.joinable() && pig != null && pig.glints();
        }

        int slot(String act) {
            return acts.getOrDefault(act, NONE);
        }
    }

    private record Frame(boolean tall, boolean wide, Rect header, List<Rect> lanes, Rect pot, Rect controls) {
        static Frame of(Rect area) {
            boolean tall = area.height() >= 300;
            boolean mid = area.height() >= 165;
            int header = tall ? 40 : mid ? 14 : 12;
            int pot = tall ? 48 : mid ? 22 : 20;
            int controls = tall ? 30 : mid ? 14 : 12;
            int gap = tall ? 5 : 2;
            int between = tall ? 3 : 2;
            int pitch = Math.max(0, (area.height() - header - pot - controls - 2 * gap + between) / PIGS);
            List<Rect> lanes = new ArrayList<>();
            for (int lane = 0; lane < PIGS; lane++) {
                lanes.add(new Rect(area.x(), area.y() + header + lane * pitch, area.width(), pitch - between));
            }
            int bottom = area.bottom() - controls;
            return new Frame(tall, area.width() >= 560, new Rect(area.x(), area.y(), area.width(), header), lanes,
                    new Rect(area.x(), bottom - gap - pot, area.width(), pot), new Rect(area.x(), bottom, area.width(), controls));
        }

        int nameWidth() {
            return Math.clamp(pot.width() * 17L / 100, 52, 94);
        }

        int backersWidth() {
            return Math.clamp(pot.width() * 26L / 100, 76, 168);
        }

        int potWidth() {
            return wide ? 108 : pot.width() >= 300 ? 66 : 48;
        }

        Rect track(int lane) {
            Rect row = lanes.get(lane);
            return new Rect(row.x() + nameWidth(), row.y() + 1, row.width() - nameWidth() - backersWidth(), row.height() - 2);
        }
    }

    /** Where the pigs are between two received frames. They never pass the last one. */
    private static final class Motion {
        private String round = "";
        private float[] from = new float[PIGS];
        @Nullable
        private int[] to;
        private long since;
        private int duration = FRAME_MILLIS;

        void receive(String round, int[] positions, boolean done, long now) {
            if (to == null || !round.equals(this.round)) {
                this.round = round;
                to = positions;
                for (int lane = 0; lane < PIGS; lane++) {
                    from[lane] = positions[lane];
                }
            } else if (!Arrays.equals(to, positions)) {
                float[] shown = new float[PIGS];
                for (int lane = 0; lane < PIGS; lane++) {
                    shown[lane] = at(lane, now);
                }
                from = shown;
                to = positions;
                since = now;
                duration = done ? RUN_OUT_MILLIS : FRAME_MILLIS;
            }
        }

        float at(int lane, long now) {
            if (to == null) {
                return 0;
            }
            float part = Math.clamp((now - since) / (float) duration, 0F, 1F);
            return from[lane] + (to[lane] - from[lane]) * part;
        }
    }

    private final IntFunction<ItemStack> stacks;
    private final Supplier<String> self;
    private final Scene scene;
    private final Motion motion = new Motion();
    private Map<Integer, MenuEntry> entries = Map.of();
    private MenuLayout layout = new MenuLayout(List.of(), 0, 1, null);
    private Frame frame = Frame.of(new Rect(0, 0, 0, 0));
    private Rect area = new Rect(0, 0, 0, 0);
    private int decimals;
    @Nullable
    private Race race;

    RaceView(IntFunction<ItemStack> stacks) {
        this(stacks, RaceView::localPlayer, new ModelScene());
    }

    RaceView(IntFunction<ItemStack> stacks, Supplier<String> self, Scene scene) {
        this.stacks = stacks;
        this.self = self;
        this.scene = scene;
    }

    private static String localPlayer() {
        Minecraft client = Minecraft.getInstance();
        return client.player == null ? "" : client.player.getUUID().toString();
    }

    /** A phase of a newer server keeps the ordinary cards. */
    boolean supports(String title, int rows, List<MenuEntry> entries) {
        return title.equals(TITLE) && rows == ROWS && info(entries) != null;
    }

    @Nullable
    private MenuEntry info(List<MenuEntry> entries) {
        return entries.stream().filter(entry -> entry.slot() < ROWS * 9).filter(entry -> {
            CompoundTag tag = tag(entry.slot());
            return GameData.number(tag, "v") == VERSION && GameData.string(tag, "game").equals("race")
                    && Phase.of(GameData.string(tag, "phase")) != null;
        }).findFirst().orElse(null);
    }

    private CompoundTag tag(int slot) {
        return GameData.read(stacks.apply(slot));
    }

    // --- reading

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> shown, String query, int page) {
        this.area = area;
        frame = Frame.of(area);
        entries = new HashMap<>();
        shown.stream().filter(entry -> entry.slot() < ROWS * 9).forEach(entry -> entries.put(entry.slot(), entry));
        MenuEntry info = info(shown);
        race = info == null ? null : read(info);
        layout = new MenuLayout(race == null ? List.of() : cells(), 0, 1, null);
        return layout;
    }

    private Race read(MenuEntry info) {
        CompoundTag tag = tag(info.slot());
        Phase phase = Phase.of(GameData.string(tag, "phase"));
        String round = GameData.string(tag, "round");
        // A moving pig is gone for a moment between two slot packets, so its last item in this round stays.
        Runner[] pigs = race != null && race.round().equals(round) && race.phase() != Phase.HALTED ? race.pigs().clone() : new Runner[PIGS];
        Map<String, Integer> acts = new HashMap<>();
        CompoundTag clock = new CompoundTag();
        MenuEntry said = info;
        decimals = GameData.decimals(tag);
        for (int slot = 0; slot < ROWS * 9; slot++) {
            MenuEntry entry = entries.get(slot);
            if (entry == null) {
                continue;
            }
            CompoundTag item = tag(slot);
            String act = GameData.string(item, "act");
            if (!act.isEmpty()) {
                acts.putIfAbsent(act, slot);
            }
            if (item.contains("ticks")) {
                clock = item;
                said = entry;
            }
            long pig = GameData.number(item, "pig");
            if (pig >= 1 && pig <= PIGS) {
                pigs[(int) pig - 1] = runner(entry, item);
            }
        }
        int[] positions = GameData.ints(clock, "pos");
        boolean waiting = phase.ordinal() < Phase.RUNNING.ordinal();
        if (positions.length == PIGS || waiting) {
            int limit = phase == Phase.DONE ? TRACK : TRACK - 1;
            int[] next = positions.length == PIGS ? Arrays.stream(positions).map(at -> Math.clamp(at, 0, limit)).toArray() : new int[PIGS];
            motion.receive(round, next, phase == Phase.DONE, Util.getMillis());
        }
        return new Race(phase, round, MenuPainter.clean(said.name()), lines(said), GameData.number(tag, "pot"),
                (int) Math.clamp(GameData.number(tag, "you"), 0, PIGS), GameData.string(tag, "result"),
                (int) Math.clamp(GameData.number(clock, "ticks"), 0, Integer.MAX_VALUE),
                (int) Math.clamp(GameData.number(clock, "of"), 0, Integer.MAX_VALUE), pigs, acts);
    }

    private Runner runner(MenuEntry entry, CompoundTag tag) {
        List<String> lines = lines(entry);
        long total = GameData.number(tag, "total");
        long would = tag.contains("would") ? GameData.number(tag, "would") : NONE;
        List<Backer> top = GameData.list(tag, "top").stream().limit(3).map(backer -> new Backer(GameData.string(backer, "id"),
                GameData.string(backer, "name"), GameData.number(backer, "stake"), GameData.number(backer, "payout"))).toList();
        int count = (int) Math.clamp(GameData.number(tag, "count"), top.size(), Integer.MAX_VALUE / PIGS);
        return new Runner(MenuPainter.clean(entry.name()), lines, total, count, top, would, (int) Math.clamp(GameData.number(tag, "rank"), 0, PIGS),
                Boolean.TRUE.equals(stacks.apply(entry.slot()).get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)));
    }

    private static List<String> lines(MenuEntry entry) {
        return entry.lore().lines().map(MenuPainter::clean).filter(line -> !line.isBlank()).toList();
    }

    private static String number(String text) {
        Matcher number = NUMBER.matcher(MenuPainter.clean(text));
        return number.find() ? number.group() : "";
    }

    private String amount(long units) {
        return GameData.amount(units, decimals);
    }

    // --- places

    private List<Cell> cells() {
        List<Cell> cells = new ArrayList<>();
        Rect row = frame.controls();
        int gap = frame.wide() ? 8 : 4;
        int back = race.slot("back");
        if (race.phase() == Phase.HALTED) {
            add(cells, back, new Rect(row.x(), row.y(), frame.wide() ? 81 : 48, row.height()));
            return cells;
        }
        for (int lane = 0; lane < PIGS; lane++) {
            add(cells, FIRST_VIRTUAL + lane, frame.lanes().get(lane));
        }
        if (race.phase() == Phase.DONE) {
            int next = frame.wide() ? 170 : 96;
            int leave = frame.wide() ? 81 : 48;
            int left = row.x() + (row.width() - next - gap - leave) / 2;
            add(cells, race.slot("new"), new Rect(left, row.y(), next, row.height()));
            add(cells, back, new Rect(left + next + gap, row.y(), leave, row.height()));
            return cells;
        }
        if (race.phase().joinable()) {
            stakes(cells);
        }
        int left = row.x();
        int width = frame.wide() ? 70 : 44;
        if (entries.containsKey(LEAVE)) {
            int wide = frame.wide() ? 170 : 66;
            add(cells, LEAVE, new Rect(left + width + gap, row.y(), wide, row.height()));
            add(cells, back, new Rect(left, row.y(), width, row.height()));
            left += wide + gap;
        } else {
            add(cells, back, new Rect(left, row.y(), width, row.height()));
        }
        left += width + gap;
        if (entries.containsKey(RULES)) {
            add(cells, RULES, new Rect(left, row.y(), row.right() - left, row.height()));
        }
        return cells;
    }

    private void stakes(List<Cell> cells) {
        Rect pot = frame.pot();
        int width = frame.wide() ? 44 : pot.width() >= 300 ? 24 : 20;
        int gap = frame.wide() ? 4 : 2;
        int other = frame.wide() ? 72 : pot.width() >= 300 ? 44 : 22;
        int height = frame.tall() ? 18 : pot.height() - 6;
        int top = frame.tall() ? pot.y() + 22 : pot.y() + 3;
        int left = pot.x() + frame.potWidth();
        for (int i = 0; i < PRESET_COUNT; i++) {
            // A preset outside the limits leaves its place free, so the others stay where they are.
            if (entries.containsKey(PRESETS + i)) {
                add(cells, PRESETS + i, new Rect(left + i * (width + gap), top, width, height));
            }
        }
        left += PRESET_COUNT * (width + gap);
        if (entries.containsKey(OTHER)) {
            add(cells, OTHER, new Rect(left, top, other, height));
        }
        left += other + (frame.wide() ? 14 : 4);
        if (entries.containsKey(ENTER)) {
            int inset = frame.tall() ? 7 : 3;
            add(cells, ENTER, new Rect(left, pot.y() + inset, pot.right() - inset - left, pot.height() - 2 * inset));
        }
    }

    private static void add(List<Cell> cells, int id, Rect place) {
        if (id != NONE && place.width() > 0 && place.height() > 0) {
            cells.add(new Cell(id, place.x(), place.y(), place.width(), place.height()));
        }
    }

    // --- input and narrator

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int id, int button, boolean shift) {
        if (shift || race == null || layout.cells().stream().noneMatch(cell -> cell.slot() == id)) {
            return NONE;
        }
        return id >= FIRST_VIRTUAL ? race.slot("pick:" + (id - FIRST_VIRTUAL + 1)) : race.acts().containsValue(id) ? id : NONE;
    }

    // Called on every change of the menu, so what moves must survive it.
    @Override
    public void reset() {
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        int lane = id - FIRST_VIRTUAL;
        if (race == null || lane < 0 || lane >= PIGS || race.pigs()[lane] == null) {
            return List.of();
        }
        Runner pig = race.pigs()[lane];
        return Stream.concat(Stream.of(pig.name()), pig.lines().stream()).toList();
    }

    /** Changes only with the state, never with a frame or a second. */
    String announcement() {
        if (race == null) {
            return "";
        }
        return switch (race.phase()) {
            case IDLE -> "";
            case JOINING -> race.ticks() <= LAST_TICKS ? "Last 10 seconds before the race starts" : "";
            case CLOSING, LOCKING, SETTLING -> race.title();
            case RUNNING -> "And they're off!";
            case HALTED -> race.title() + ". " + String.join(" ", race.lines());
            case DONE -> String.join(" ", race.lines()) + (race.you() > 0 ? " " + text(YOU) : "");
        };
    }

    private String text(int slot) {
        MenuEntry entry = entries.get(slot);
        return entry == null ? "" : MenuPainter.clean(entry.name());
    }

    // --- drawing

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (race == null) {
            return;
        }
        Painter painter = new Painter(g, font, pointed, Util.getMillis());
        if (race.phase() == Phase.HALTED) {
            painter.halted();
        } else {
            painter.header();
            for (int lane = 0; lane < PIGS; lane++) {
                painter.lane(lane);
            }
            painter.pot();
        }
        layout.cells().stream().filter(cell -> cell.slot() < FIRST_VIRTUAL).forEach(painter::control);
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final int pointed;
        private final long now;
        private final String own = self.get();

        Painter(GuiGraphics g, Font font, int pointed, long now) {
            this.g = g;
            this.font = font;
            this.pointed = pointed;
            this.now = now;
        }

        void halted() {
            Rect panel = new Rect(area.x(), area.y(), area.width(), frame.pot().bottom() - area.y());
            ShopArt.panel(g, panel, UiPalette.RAISED, UiPalette.BORDER);
            int room = panel.width() - 16;
            List<String> lines = race.lines().stream().flatMap(line -> wrap(line, room, 2).stream()).toList();
            float scale = ShopArt.scaleFor(font, race.title(), room, frame.tall() ? 3 : 2, 1);
            int y = panel.y() + Math.max(2, (panel.height() - Math.round(GLYPH * scale) - 8 - lines.size() * 12) / 2);
            centered(race.title(), panel, y, UiPalette.RED, scale);
            y += Math.round(GLYPH * scale) + 8;
            for (String line : lines) {
                if (y + GLYPH <= panel.bottom()) {
                    centered(line, panel, y, UiPalette.MUTED, 1);
                }
                y += 12;
            }
        }

        void header() {
            Rect header = frame.header();
            boolean joining = race.phase() == Phase.JOINING;
            boolean counting = joining || race.phase() == Phase.RUNNING;
            String time = Math.ceilDiv(race.ticks(), TICKS_PER_SECOND) + " s";
            int side = 0;
            if (joining) {
                side = Math.max(side, side(Integer.toString(race.players()), "Players in", " in", false));
            }
            if (counting) {
                side = Math.max(side, side(time, joining ? "Race starts in" : "Time left", "", true));
            }
            String title = switch (race.phase()) {
                case JOINING -> race.you() > 0 ? "You are in!" : "Pick your pig";
                case RUNNING -> "And they're off!";
                case DONE -> race.lines().isEmpty() ? race.title() : race.lines().getFirst();
                default -> race.title();
            };
            boolean won = race.phase() == Phase.DONE && race.finished() && !race.result().equals("lost");
            Rect room = new Rect(header.x() + side, header.y(), header.width() - 2 * side, header.height());
            float[] scales = frame.tall() ? new float[] {3, 2, 1.5F, 1} : new float[] {1};
            float scale = ShopArt.scaleFor(font, title, room.width(), scales);
            centered(title, room, header.y() + (frame.tall() ? 14 - Math.round(4 * scale) : 0), won ? UiPalette.GREEN : UiPalette.GOLD, scale);
            if (joining && race.of() > 0) {
                int thick = frame.tall() ? 3 : 2;
                int top = header.bottom() - (frame.tall() ? 7 : thick + 1);
                ShopArt.bar(g, new Rect(header.x(), top, header.width(), thick), (double) race.ticks() / race.of(), UiPalette.GOLD);
            }
        }

        // Returns the width that the title leaves free on both sides.
        private int side(String value, String label, String unit, boolean right) {
            Rect header = frame.header();
            if (!frame.tall() || !frame.wide()) {
                String all = value + unit;
                int width = font.width(all);
                ShopArt.text(g, font, all, right ? header.right() - width : header.x(), header.y(), 1, UiPalette.TEXT);
                return width + 6;
            }
            int width = font.width(label);
            int number = 2 * font.width(value);
            ShopArt.text(g, font, label, right ? header.right() - 2 - width : header.x() + 2, header.y(), 1, UiPalette.MUTED);
            ShopArt.text(g, font, value, right ? header.right() - 2 - number : header.x() + 2, header.y() + 12, 2, UiPalette.TEXT);
            return Math.max(width, number) + 10;
        }

        void lane(int lane) {
            Rect row = frame.lanes().get(lane);
            Runner pig = race.pigs()[lane];
            boolean done = race.phase() == Phase.DONE;
            boolean winner = done && pig != null && pig.rank() == 1;
            boolean mine = race.mine(lane);
            boolean pickable = race.slot("pick:" + (lane + 1)) != NONE;
            boolean hovered = pickable && pointed == FIRST_VIRTUAL + lane;
            int outline = winner ? UiPalette.GREEN : mine && !done ? UiPalette.CYAN : hovered ? UiPalette.MUTED : 0;
            int fill = winner ? WINNER_FILL : mine && !done ? PICKED_FILL : hovered ? UiPalette.HOVER : UiPalette.RAISED;
            ShopArt.panel(g, row, fill, outline);
            name(lane, row, pig, mine, pickable, hovered);
            track(lane, pig, winner, done && race.finished() && !winner);
            if (pig != null) {
                Rect place = new Rect(row.right() - frame.backersWidth(), row.y(), frame.backersWidth(), row.height());
                backers(place, pig, winner);
                if (race.phase().joinable() && pig.would() >= 0) {
                    would(frame.track(lane), pig.would(), mine);
                }
            }
        }

        private void name(int lane, Rect row, @Nullable Runner pig, boolean mine, boolean pickable, boolean hovered) {
            boolean roomy = row.height() >= 40;
            int inset = roomy ? 5 : 3;
            int left = row.x() + (roomy && frame.wide() ? 15 : 9);
            int room = row.x() + frame.nameWidth() - left - 2;
            g.fill(row.x() + 3, row.y() + inset, row.x() + (roomy ? 7 : 6), row.bottom() - inset, LANES[lane]);
            String name = pig == null ? "Lane " + (lane + 1) : pig.name();
            float scale = roomy ? ShopArt.scaleFor(font, name, room, 1.5F, 1) : 1;
            int top = row.y() + (roomy ? 13 : 3);
            ShopArt.text(g, font, scale == 0 ? fit(name, room) : name, left, top, scale == 0 ? 1 : scale, UiPalette.TEXT);
            int line = roomy ? row.y() + 31 : row.bottom() - GLYPH - 2;
            if (race.phase() == Phase.DONE && pig != null && pig.rank() > 0) {
                String place = List.of("1st", "2nd", "3rd", "4th").get(pig.rank() - 1);
                String said = ShopArt.fitting(font, mine ? List.of(place + ", yours", place) : List.of(place), room);
                ShopArt.text(g, font, said, left, line, 1, pig.rank() == 1 ? UiPalette.GREEN : mine ? UiPalette.CYAN : UiPalette.MUTED);
                int crown = left + font.width(said) + 4;
                if (pig.rank() == 1 && crown + Icon.CROWN.width() <= left + room) {
                    ShopArt.icon(g, Icon.CROWN, crown, line + 1, 1, UiPalette.GOLD);
                }
            } else if (mine && race.you() == 0) {
                int check = Icon.CHECK.width() + 3;
                boolean fits = check + font.width("Your pick") <= room;
                if (fits) {
                    ShopArt.icon(g, Icon.CHECK, left, line + 1, 1, UiPalette.CYAN);
                }
                ShopArt.text(g, font, ShopArt.fitting(font, List.of("Your pick", "Picked"), room), left + (fits ? check : 0), line, 1, UiPalette.CYAN);
            } else if (pickable) {
                if (roomy) {
                    Rect button = new Rect(left, row.y() + 28, Math.min(66, room), 17);
                    ShopArt.panel(g, button, hovered ? UiPalette.BORDER : UiPalette.HOVER, hovered ? UiPalette.CYAN : 0);
                    centered("Pick", button, button.y() + 5, UiPalette.CYAN, 1);
                } else {
                    ShopArt.text(g, font, "Pick", left, line, 1, UiPalette.CYAN);
                }
            } else if (mine) {
                ShopArt.text(g, font, ShopArt.fitting(font, List.of("Your pig", "Yours"), room), left, line, 1, UiPalette.CYAN);
            } else if (pig != null) {
                ShopArt.text(g, font, "Lane " + (lane + 1), left, line, 1, UiPalette.MUTED);
            }
        }

        private void track(int lane, @Nullable Runner pig, boolean winner, boolean lost) {
            Rect track = frame.track(lane);
            if (track.width() <= 0 || track.height() <= 0) {
                return;
            }
            boolean roomy = track.height() >= 38;
            int grass = roomy ? 5 : 2;
            scene.track(g, track, grass);
            int top = track.y() + grass;
            int bottom = track.bottom() - grass;
            int start = track.x() + (roomy ? 10 : 4);
            int square = roomy ? 5 : 3;
            int step = roomy ? 4 : 3;
            int finish = track.right() - (roomy ? 30 : 14);
            float size = track.height() * 0.68F;
            float width = ModelScene.WIDTH * size;
            float position = motion.at(lane, now);
            float left = start + 4 + position / TRACK * Math.max(0, track.right() - 5 - width - start - 4);
            float ground = bottom - 1;
            batch(() -> {
                g.fill(track.x(), top, track.right(), top + (roomy ? 2 : 1), MenuPainter.alpha(0, 0x3C));
                g.fill(start, top, start + (roomy ? 2 : 1), bottom, MenuPainter.alpha(UiPalette.TEXT, 0x96));
                for (int y = top, line = 0; y < bottom; y += step, line++) {
                    for (int column = 0; column < 3; column++) {
                        int x = finish + column * square;
                        g.fill(x, y, x + square, Math.min(bottom, y + step), (line + column) % 2 == 0 ? UiPalette.BACKDROP : UiPalette.TEXT);
                    }
                }
                int shadow = Math.round(left + width * 0.12F);
                g.fill(shadow, Math.round(ground - size * 0.12F), Math.round(left + width * 0.88F), Math.round(ground), SHADOW);
                if (position > 0) {
                    dust(track, left, ground, size / 34);
                }
            });
            scene.pig(g, left, ground, size, LANES[lane], position);
            if (lost) {
                g.fill(track.x(), track.y(), track.right(), track.bottom(), OVER_PIG_Z, MenuPainter.alpha(UiPalette.BACKDROP, LOSER_SHADE));
            } else if (winner && race.finished() && position >= TRACK) {
                batch(() -> confetti(new Rect(track.x() + track.width() / 2, top, track.width() / 2, bottom - top)));
            }
        }

        private void dust(Rect track, float left, float ground, float scale) {
            int[][] puffs = {{8, 6, 4}, {15, 3, 3}, {19, 9, 3}, {25, 5, 2}};
            for (int i = 0; i < puffs.length; i++) {
                int x = Math.round(left - puffs[i][0] * scale);
                int y = Math.round(ground - (puffs[i][1] + puffs[i][2]) * scale);
                int size = Math.max(1, Math.round(puffs[i][2] * scale));
                if (x >= track.x()) {
                    g.fill(x, y, x + size, y + size, MenuPainter.alpha(DUST, 190 - 35 * i));
                }
            }
        }

        private void confetti(Rect place) {
            int width = Math.max(1, place.width() - 2);
            int height = Math.max(1, place.height() - 2);
            for (int i = 0; i < 40; i++) {
                int random = Mth.murmurHash3Mixer(i + 1);
                int x = place.x() + (random & 0xFFFF) % width;
                int y = place.y() + (int) (((random >>> 16) + now / (40 + i % 3 * 15)) % height);
                g.fill(x, y, x + 2, y + 2, OVER_PIG_Z, CONFETTI[i % CONFETTI.length]);
            }
        }

        private void would(Rect track, long units, boolean mine) {
            String amount = amount(units);
            boolean roomy = track.height() >= 38;
            float pig = track.x() + (roomy ? 14 : 8) + ModelScene.WIDTH * track.height() * 0.68F;
            int right = track.right() - (roomy ? 65 : 18);
            int room = right - Math.round(pig) - 4;
            int value = Icon.COIN.width() + 3 + font.width(amount);
            String label = "You would get";
            boolean labelled = font.width(label) + value + 28 <= room;
            int pad = roomy ? 9 : 3;
            int width = labelled ? Math.max(roomy ? 146 : 0, font.width(label) + value + 28) : value + 2 * pad;
            if (amount.isEmpty() || Math.min(width, value + 2 * pad) > room) {
                return;
            }
            width = Math.min(width, room);
            int height = roomy ? 24 : 14;
            Rect box = new Rect(right - width, track.y() + (track.height() - height) / 2, width, height);
            ShopArt.panel(g, box, MenuPainter.alpha(UiPalette.BACKDROP, 0xD7), mine ? UiPalette.CYAN : 0);
            int y = box.y() + (height - GLYPH) / 2;
            if (labelled) {
                ShopArt.text(g, font, label, box.x() + pad, y, 1, mine ? UiPalette.TEXT : UiPalette.MUTED);
            }
            ShopArt.chip(g, font, Icon.COIN, amount, box.right() - pad - value, y, UiPalette.GOLD);
        }

        private void backers(Rect place, Runner pig, boolean winner) {
            boolean roomy = place.height() >= 46;
            int face = roomy ? 16 : 8;
            int pitch = roomy ? 23 : 11;
            int left = place.x() + (roomy && frame.wide() ? 11 : 4);
            int right = place.right() - (roomy && frame.wide() ? 11 : 4);
            int middle = place.y() + place.height() / 2;
            if (pig.count() == 0) {
                ShopArt.text(g, font, ShopArt.fitting(font, List.of("Nobody yet", "Nobody"), right - left), left, middle - GLYPH / 2, 1, UiPalette.DISABLED);
                return;
            }
            boolean lost = race.phase() == Phase.DONE && race.finished() && !winner;
            if (pig.count() > 2) {
                int top = middle - pitch / 2;
                int x = left;
                for (Backer backer : pig.top()) {
                    face(backer, x, top - face / 2, face, lost);
                    x += face + (roomy ? 4 : 2);
                }
                int more = pig.count() - pig.top().size();
                if (more > 0) {
                    String text = ShopArt.fitting(font, List.of("+" + more + " more", "+" + more), right - x);
                    ShopArt.text(g, font, text, x, top - GLYPH / 2, 1, UiPalette.TEXT);
                }
                int free = coins(amount(pig.total()), left, right, top + pitch - GLYPH / 2, lost ? UiPalette.MUTED : UiPalette.GOLD);
                ShopArt.text(g, font, ShopArt.fitting(font, List.of("Total"), free - left - 4), left, top + pitch - GLYPH / 2, 1, UiPalette.MUTED);
                return;
            }
            int top = middle - (pig.top().size() - 1) * pitch / 2;
            for (Backer backer : pig.top()) {
                face(backer, left, top - face / 2, face, lost);
                backer(backer, left + face + (roomy ? 8 : 3), right, top - GLYPH / 2, winner, lost);
                top += pitch;
            }
        }

        private void backer(Backer backer, int left, int right, int y, boolean winner, boolean lost) {
            boolean me = !own.isEmpty() && own.equals(backer.id());
            boolean paid = winner && race.finished();
            int free;
            String verb = "";
            if (lost) {
                String stake = amount(backer.stake());
                String text = stake.isEmpty() ? "" : ShopArt.fitting(font, List.of("Lost " + stake, "-" + stake), right - left);
                free = right - font.width(text);
                ShopArt.text(g, font, text, free, y, 1, UiPalette.MUTED);
            } else {
                free = coins(amount(paid ? backer.payout() : backer.stake()), left, right, y, paid ? UiPalette.GREEN : UiPalette.GOLD);
                verb = paid ? me ? "get" : "gets" : race.phase() == Phase.DONE ? "back" : "";
            }
            String name = me ? "You" : backer.name();
            int verbRoom = font.width(verb) + 6;
            if (!verb.isEmpty() && left + font.width(name) + 4 + verbRoom <= free) {
                ShopArt.text(g, font, verb, free - verbRoom, y, 1, UiPalette.MUTED);
                free -= verbRoom;
            }
            String shown = fit(name, free - left - 3);
            // The face says more than one letter with dots.
            boolean readable = shown.equals(name) || shown.length() >= 3 + ELLIPSIS.length();
            ShopArt.text(g, font, readable ? shown : "", left, y, 1, lost ? UiPalette.MUTED : me ? UiPalette.CYAN : UiPalette.TEXT);
        }

        private void face(Backer backer, int x, int y, int size, boolean dim) {
            ShopArt.head(g, font, backer.name(), x, y, size);
            if (dim) {
                g.fill(x, y, x + size, y + size, MenuPainter.alpha(UiPalette.RAISED, FACE_SHADE));
            }
        }

        // Returns the left edge. An amount is never cut, so one without room is left to the tooltip.
        private int coins(String amount, int left, int right, int y, int color) {
            int width = ShopArt.chipWidth(font, Icon.COIN, amount);
            if (amount.isEmpty() || width > right - left) {
                return right;
            }
            ShopArt.chip(g, font, Icon.COIN, amount, right - width, y, color);
            return right - width;
        }

        void pot() {
            Rect pot = frame.pot();
            ShopArt.panel(g, pot, POT_FILL, UiPalette.GOLD);
            String amount = amount(race.pot());
            int left = pot.x() + (frame.wide() ? 14 : 4);
            int room = frame.potWidth() - (left - pot.x()) - 3;
            if (frame.tall()) {
                ShopArt.text(g, font, "In the pot", left, pot.y() + 10, 1, UiPalette.MUTED);
                boolean large = 2 * (Icon.COIN.width() + 3) + 2 * font.width(amount) <= room;
                if (large) {
                    ShopArt.icon(g, Icon.COIN, left, pot.y() + 23, 2, UiPalette.GOLD);
                    ShopArt.text(g, font, amount, left + 2 * (Icon.COIN.width() + 3), pot.y() + 23, 2, UiPalette.GOLD);
                } else {
                    potLine(amount, left, room, pot.y() + 27);
                }
            } else {
                potLine(amount, left, room, pot.y() + (pot.height() - GLYPH) / 2);
            }
            Rect rest = new Rect(pot.x() + frame.potWidth(), pot.y(), pot.width() - frame.potWidth() - 6, pot.height());
            if (!race.phase().joinable()) {
                outcome(rest);
            } else if (frame.tall()) {
                ShopArt.text(g, font, race.you() > 0 ? "Add to your stake" : "Your stake", rest.x(), pot.y() + 10, 1, UiPalette.MUTED);
            }
        }

        private void potLine(String amount, int left, int room, int y) {
            if (!amount.isEmpty() && ShopArt.chipWidth(font, Icon.COIN, amount) <= room) {
                ShopArt.chip(g, font, Icon.COIN, amount, left, y, UiPalette.GOLD);
            } else {
                ShopArt.text(g, font, ShopArt.fitting(font, List.of(amount), room), left, y, 1, UiPalette.GOLD);
            }
        }

        private void outcome(Rect rest) {
            String said = text(YOU);
            int color = switch (race.result()) {
                case "won" -> UiPalette.GREEN;
                case "lost" -> UiPalette.MUTED;
                default -> UiPalette.TEXT;
            };
            float large = frame.tall() ? ShopArt.scaleFor(font, said, rest.width(), race.phase() == Phase.DONE ? 2 : 1.5F, 1.5F) : 0;
            List<String> lines = large > 0 ? List.of(said) : wrap(said, rest.width(), 2);
            MenuEntry entry = entries.get(YOU);
            List<String> more = frame.tall() && entry != null && lines.size() == 1 ? wrap(String.join(" ", lines(entry)), rest.width(), 1) : List.of();
            int pitch = large > 0 ? Math.round(GLYPH * large) + 6 : frame.tall() ? 14 : 9;
            int height = lines.size() * pitch + more.size() * GLYPH - (more.isEmpty() ? pitch - Math.round(GLYPH * Math.max(1, large)) : 0);
            int y = rest.y() + (rest.height() - height) / 2;
            for (String line : lines) {
                centered(line, rest, y, color, Math.max(1, large));
                y += pitch;
            }
            for (String line : more) {
                centered(line, rest, y, UiPalette.MUTED, 1);
            }
        }

        void control(Cell cell) {
            Rect place = new Rect(cell.x(), cell.y(), cell.width(), cell.height());
            int slot = cell.slot();
            boolean active = race.acts().containsValue(slot);
            boolean hovered = active && pointed == slot;
            if (slot == RULES) {
                rules(place);
            } else if (slot == race.slot("back")) {
                ShopArt.button(g, font, place, Icon.BACK, List.of("Back"), Look.QUIET, hovered);
            } else if (slot == ENTER) {
                ShopArt.button(g, font, place, null, labels(text(slot)), active ? Look.PRIMARY : Look.OFF, hovered);
            } else if (slot == LEAVE) {
                ShopArt.button(g, font, place, null, labels(text(slot)), active ? Look.DANGER : Look.OFF, hovered);
            } else if (slot == OTHER) {
                other(place, active, hovered);
            } else {
                stake(place, number(text(slot)), stacks.apply(slot).is(Items.GOLD_BLOCK), active, hovered, null);
            }
        }

        private void other(Rect place, boolean active, boolean hovered) {
            String typed = lines(entries.get(OTHER)).stream().filter(line -> line.startsWith("Now: ")).map(RaceView::number).findFirst().orElse("");
            stake(place, typed.isEmpty() ? "Other" : typed, !typed.isEmpty(), active, hovered, Icon.PEN);
        }

        private void stake(Rect place, String value, boolean chosen, boolean active, boolean hovered, @Nullable Icon icon) {
            ShopArt.panel(g, place, chosen ? PICKED_FILL : UiPalette.BACKDROP, chosen || hovered ? UiPalette.CYAN : UiPalette.BORDER);
            int color = !active ? UiPalette.DISABLED : chosen ? UiPalette.GOLD : hovered ? UiPalette.TEXT : UiPalette.MUTED;
            String text = ShopArt.fitting(font, List.of(value), place.width() - 2);
            int width = font.width(text);
            boolean both = icon != null && (text.isEmpty() || width + icon.width() + 8 <= place.width());
            int left = place.x() + (place.width() - width - (both ? icon.width() + (text.isEmpty() ? 0 : 4) : 0)) / 2;
            if (both) {
                ShopArt.icon(g, icon, left, place.y() + (place.height() - icon.height()) / 2, 1, active ? UiPalette.CYAN : UiPalette.DISABLED);
                left += icon.width() + 4;
            }
            ShopArt.text(g, font, text, left, place.y() + (place.height() - GLYPH + 1) / 2, 1, color);
        }

        // Whole sentences only, and a question never without its answer; the tooltip has all of them.
        private void rules(Rect place) {
            List<String> sentences = new ArrayList<>();
            for (String line : lines(entries.get(RULES))) {
                if (!sentences.isEmpty() && sentences.getLast().endsWith("?")) {
                    sentences.set(sentences.size() - 1, sentences.getLast() + " " + line);
                } else {
                    sentences.add(line);
                }
            }
            int most = frame.tall() ? 2 : 1;
            List<String> shown = new ArrayList<>();
            for (String sentence : sentences) {
                String joined = shown.isEmpty() ? sentence : shown.getLast() + " " + sentence;
                if (!shown.isEmpty() && font.width(joined) <= place.width()) {
                    shown.set(shown.size() - 1, joined);
                } else if (shown.size() < most && font.width(sentence) <= place.width()) {
                    shown.add(sentence);
                } else {
                    break;
                }
            }
            if (shown.isEmpty()) {
                shown.add(fit(text(RULES), place.width()));
            }
            int y = place.y() + (place.height() - shown.size() * 14 + 6) / 2;
            for (String line : shown) {
                ShopArt.text(g, font, line, place.x(), y, 1, pointed == RULES ? UiPalette.TEXT : UiPalette.MUTED);
                y += 14;
            }
        }

        private void centered(String value, Rect room, int y, int color, float scale) {
            String text = scale == 0 ? fit(value, room.width()) : value;
            float size = scale == 0 ? 1 : scale;
            ShopArt.text(g, font, text, room.x() + Math.round((room.width() - font.width(text) * size) / 2), y, size, color);
        }

        private String fit(String value, int width) {
            if (font.width(value) <= width) {
                return value;
            }
            int head = width - font.width(ELLIPSIS);
            return head <= 0 ? "" : font.plainSubstrByWidth(value, head).stripTrailing() + ELLIPSIS;
        }

        private List<String> wrap(String value, int width, int most) {
            List<String> lines = font.getSplitter().splitLines(value, Math.max(1, width), Style.EMPTY).stream().map(FormattedText::getString).toList();
            if (lines.size() <= most) {
                return lines;
            }
            List<String> shown = new ArrayList<>(lines.subList(0, most - 1));
            shown.add(fit(String.join(" ", lines.subList(most - 1, lines.size())), width));
            return shown;
        }

        // On its own every fill is a draw call.
        @SuppressWarnings("deprecation")
        private void batch(Runnable fills) {
            g.drawManaged(fills);
        }
    }

    // From long to short: "Put 100 on Biscuit", "Put 100", "Put".
    private static List<String> labels(String name) {
        List<String> labels = new ArrayList<>(List.of(name));
        for (String joint : List.of(" on ", " to ", " your ")) {
            int at = name.lastIndexOf(joint);
            if (at > 0) {
                labels.add(name.substring(0, at));
            }
        }
        if (SHORT.containsKey(name)) {
            labels.add(SHORT.get(name));
        } else {
            labels.add(name.split(" ", 2)[0]);
        }
        return labels;
    }

    /** The pig of the game itself, with its saddle in the color of the lane. */
    private static final class ModelScene implements Scene {
        /** The width of the drawn pig in blocks. */
        private static final float WIDTH = 1.65F;

        private static final Logger LOGGER = LogUtils.getLogger();
        private static final ResourceLocation PATH = ResourceLocation.withDefaultNamespace("textures/block/dirt_path_top.png");
        private static final ResourceLocation GRASS = ResourceLocation.withDefaultNamespace("textures/block/grass_block_top.png");
        private static final ResourceLocation SKIN = ResourceLocation.withDefaultNamespace("textures/entity/pig/pig.png");
        private static final ResourceLocation SADDLE = ResourceLocation.withDefaultNamespace("textures/entity/pig/pig_saddle.png");
        private static final ResourceLocation BLANKET = ResourceLocation.fromNamespaceAndPath("betterui", "race/saddle");
        private static final int TILE = 16;
        private static final int BRIGHTEST = 150;
        private static final float PIG_Z = 50;
        private static final float YAW = -66;
        private static final float PITCH = 20;
        private static final float CENTER = 0.72F;
        private static final float FEET = 0.16F;
        private static final float MODEL_FEET = 1.5F;
        private static final float STRIDE = 0.31F;
        private static final float SWING = 0.42F;

        @Nullable
        private PigModel<Pig> body;
        private PigModel<Pig> saddle;
        private ResourceLocation blanket = SADDLE;

        @Override
        public void track(GuiGraphics g, Rect area, int grass) {
            g.setColor(0.73F, 0.67F, 0.6F, 1);
            g.blit(PATH, area.x(), area.y(), 0, 0, area.width(), area.height(), TILE, TILE);
            // The texture is grey, the game itself gives it the color of the biome.
            g.setColor(0.38F, 0.54F, 0.22F, 1);
            g.blit(GRASS, area.x(), area.y(), 0, 0, area.width(), grass, TILE, TILE);
            g.blit(GRASS, area.x(), area.bottom() - grass, 0, 0, area.width(), grass, TILE, TILE);
            g.setColor(1, 1, 1, 1);
        }

        @Override
        public void pig(GuiGraphics g, float left, float bottom, float size, int color, float position) {
            if (body == null) {
                load(Minecraft.getInstance());
            }
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(left + CENTER * size, bottom - FEET * size, PIG_Z);
            pose.scale(size, size, -size);
            pose.mulPose(Axis.XP.rotationDegrees(PITCH));
            pose.mulPose(Axis.YP.rotationDegrees(YAW));
            pose.translate(0, -MODEL_FEET, 0);
            g.flush();
            Lighting.setupForEntityInInventory();
            part(g, body, SKIN, -1, position);
            part(g, saddle, blanket, color, position);
            g.flush();
            Lighting.setupFor3DItems();
            pose.popPose();
        }

        private static void part(GuiGraphics g, PigModel<Pig> model, ResourceLocation texture, int color, float position) {
            model.setupAnim(null, position * STRIDE, position > 0 ? SWING : 0, 0, 0, 0);
            model.renderToBuffer(g.pose(), g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(texture)),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
        }

        private void load(Minecraft client) {
            body = new PigModel<>(client.getEntityModels().bakeLayer(ModelLayers.PIG));
            saddle = new PigModel<>(client.getEntityModels().bakeLayer(ModelLayers.PIG_SADDLE));
            body.young = false;
            saddle.young = false;
            try (InputStream in = client.getResourceManager().open(SADDLE)) {
                NativeImage image = NativeImage.read(in);
                grey(image);
                client.getTextureManager().register(BLANKET, new DynamicTexture(image));
                blanket = BLANKET;
            } catch (IOException unreadable) {
                LOGGER.warn("Pigs keep a brown saddle, because its texture cannot be read", unreadable);
            }
        }

        // Brown times a lane color would be mud, so the color goes over a grey saddle.
        private static void grey(NativeImage image) {
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int pixel = image.getPixelRGBA(x, y);
                    int light = Math.max(FastColor.ABGR32.red(pixel), Math.max(FastColor.ABGR32.green(pixel), FastColor.ABGR32.blue(pixel)));
                    int level = Math.min(255, light * 255 / BRIGHTEST);
                    image.setPixelRGBA(x, y, FastColor.ABGR32.color(FastColor.ABGR32.alpha(pixel), level, level, level));
                }
            }
        }
    }
}
