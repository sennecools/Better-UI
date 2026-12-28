package com.senne.betterui;

import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;

/** Connect four: the board between both players, with the clock on the side whose turn it is. */
final class FourView implements MenuView {
    static final String TITLE = "Connect four";
    static final int COLUMNS = 7;
    static final int ROWS = 6;
    static final int WALL = 0xFF17120F;
    static final int WON = 0xFF17302A;
    static final int HOLE = 0xFF0E1830;
    static final int LAST = 0xFFFFFFFF;

    private static final int NONE = -1;
    private static final int MENU_ROWS = 6;
    // The server names these items, but they carry no tag.
    private static final int THEIR_STATUS = 9;
    private static final int YOUR_STATUS = 17;
    private static final int YOUR_STAKE = 44;
    private static final int RULES = 53;
    private static final int TICKS_PER_SECOND = 20;

    private static final int TALL_FROM = 300;
    private static final int MEDIUM_FROM = 200;
    private static final int LARGE_STAGE = 230;
    private static final int LARGE_SIDE = 130;
    private static final int LEAST_SIDE = 60;
    private static final int WANTED_SIDE = 72;
    private static final int LEAST_CELL = 8;
    private static final int MOST_CELL = 40;
    private static final int GLYPH = 8;
    private static final int GAP = 4;
    private static final int ITEM = 16;
    private static final int PLANK = 8;
    private static final float FADED = 0.4F;
    private static final String ELLIPSIS = "...";

    private static final int FRAME = 0xFF2C5CAB;
    private static final int FRAME_TOP = 0xFF6EA2EC;
    private static final int FRAME_LEFT = 0xFF4A80D2;
    private static final int FRAME_BOTTOM = 0xFF173463;
    private static final int FRAME_RIGHT = 0xFF1F4586;
    private static final int HOLE_EDGE = 0xFF1B3D78;
    private static final int SEAM = 0xFF0F0B09;
    private static final int LEDGE = 0xFF8A5F3A;
    private static final int LEDGE_FRONT = 0xFF5F3D20;

    private static final List<Rect> SMALL_STAR = List.of(new Rect(2, 0, 1, 1), new Rect(0, 1, 5, 1), new Rect(1, 2, 3, 1),
            new Rect(1, 3, 1, 1), new Rect(3, 3, 1, 1));
    private static final Map<Integer, List<Rect>> CIRCLES = new HashMap<>();

    private enum Phase { STARTING, PLAYING, SETTLING, DONE, HALTED, CANCELLED }

    enum Piece {
        RED("Red", 0xFF6E1420, 0xFFFF6B62, 0xFFA3222E, 0xFFD8404A, 0xFFFFC2B8),
        GOLD("Gold", 0xFF8A4F14, 0xFFF7BF45, 0xFFC97F22, 0xFFE9A733, 0xFFFFF0A6);

        final String label;
        final int edge;
        final int light;
        final int groove;
        final int face;
        final int shine;

        Piece(String label, int edge, int light, int groove, int face, int shine) {
            this.label = label;
            this.edge = edge;
            this.light = light;
            this.groove = groove;
            this.face = face;
            this.shine = shine;
        }

        Piece other() {
            return this == RED ? GOLD : RED;
        }

        @Nullable
        static Piece of(String id) {
            return switch (id) {
                case "red" -> RED;
                case "gold" -> GOLD;
                default -> null;
            };
        }
    }

    private record Spot(int column, int row) {
    }

    /** The stake and prize are the server's text with its currency; the short ones are the bare numbers of the tags. */
    private record Money(String stake, String prize, String shortStake, String shortWon) {
    }

    /** The grace is -1 while the player whose turn it is has a connection. */
    private record Clock(int ticks, int of, int grace, boolean warning) {
        int seconds() {
            return Math.ceilDiv(ticks, TICKS_PER_SECOND);
        }

        int turnSeconds() {
            return Math.max(1, Math.ceilDiv(of, TICKS_PER_SECOND));
        }
    }

    private record Side(ItemStack head, String name, Piece piece, boolean turn, String status, List<String> notes, boolean offline) {
    }

    private record Game(Phase phase, Side you, Side other, @Nullable Money money, String result, @Nullable Clock clock,
            Map<Spot, Piece> pieces, @Nullable Spot last, Set<Spot> winning, Map<String, Integer> acts) {
        boolean yourTurn() {
            return phase == Phase.PLAYING && you.turn();
        }

        boolean disconnected() {
            return other.offline() || clock != null && clock.grace() >= 0;
        }

        boolean open(int column) {
            return acts.containsKey("drop:" + column);
        }

        int landing(int column) {
            int row = ROWS - 1;
            while (row >= 0 && pieces.containsKey(new Spot(column, row))) {
                row--;
            }
            return row;
        }
    }

    /** Where everything stands; the stage is the part between the headline and the buttons. */
    private record Plan(Rect headline, Rect left, Rect scene, Rect right, Rect rack, int cell, int disc, int rim, int floor, Rect caption, Rect foot) {
        static Plan of(Rect area) {
            boolean tall = area.height() >= TALL_FROM;
            boolean medium = area.height() >= MEDIUM_FROM;
            int head = tall ? 38 : medium ? 22 : 14;
            int foot = tall ? 26 : medium ? 20 : FlatButton.HEIGHT;
            int gap = tall ? 10 : medium ? 6 : GAP;
            Rect stage = new Rect(area.x(), area.y() + head, area.width(), area.height() - head - foot - gap);
            boolean large = stage.height() >= LARGE_STAGE;
            int caption = large ? 22 : 12;
            int below = caption + (large ? 8 : 3);
            int cell = MOST_CELL;
            while (cell > LEAST_CELL && (disc(cell) + cell / 4 + rackHeight(cell) + below > stage.height()
                    || rackWidth(cell) + GAP + 2 * LEAST_SIDE > stage.width())) {
                cell--;
            }
            int spare = (stage.width() - rackWidth(cell) - 2 * GAP) / 2;
            int side = Math.min(spare, Math.max(stage.width() * 26 / 100, WANTED_SIDE));
            Rect scene = new Rect(stage.x() + side, stage.y(), stage.width() - 2 * side, stage.height());
            int floor = stage.bottom() - below;
            Rect rack = new Rect(scene.x() + (scene.width() - rackWidth(cell)) / 2, floor - rackHeight(cell), rackWidth(cell), rackHeight(cell));
            return new Plan(new Rect(area.x(), area.y(), area.width(), head), new Rect(stage.x(), stage.y(), side, stage.height()), scene,
                    new Rect(scene.right(), stage.y(), side, stage.height()), rack, cell, disc(cell), rim(cell), floor,
                    new Rect(scene.x(), stage.bottom() - caption, scene.width(), caption),
                    new Rect(area.x(), area.bottom() - foot, area.width(), foot));
        }

        private static int disc(int cell) {
            return cell - Math.max(2, Math.round(cell / 6F));
        }

        private static int rim(int cell) {
            return Math.max(2, cell / 6);
        }

        private static int rackWidth(int cell) {
            return COLUMNS * cell + 2 * rim(cell);
        }

        private static int rackHeight(int cell) {
            return ROWS * cell + 2 * rim(cell);
        }

        Rect column(int column) {
            return new Rect(rack.x() + rim + column * cell, scene.y(), cell, floor - scene.y());
        }

        Rect hole(int column, int row) {
            int inset = (cell - disc) / 2;
            return new Rect(rack.x() + rim + column * cell + inset, rack.y() + rim + row * cell + inset, disc, disc);
        }

        Rect above(int column) {
            return new Rect(hole(column, 0).x(), scene.y() + (rack.y() - scene.y() - disc) / 2, disc, disc);
        }
    }

    private final IntFunction<ItemStack> items;
    private final Map<Integer, Rect> buttons = new TreeMap<>();
    @Nullable
    private Game game;
    private Plan plan = Plan.of(new Rect(0, 0, 0, 0));

    FourView(IntFunction<ItemStack> stacks) {
        items = stacks;
    }

    boolean supports(String title, int rows, List<MenuEntry> entries) {
        return title.equals(TITLE) && rows == MENU_ROWS && read(entries) != null;
    }

    /** What changed last: a move with whose turn it is, a clock that runs out, or the result. */
    String announcement() {
        if (game == null) {
            return "";
        }
        return switch (game.phase()) {
            case PLAYING -> {
                Clock clock = game.clock();
                if (game.disconnected()) {
                    yield headlines().getFirst() + ".";
                }
                yield game.yourTurn() && clock != null && clock.warning() ? "Hurry! Your time is almost up."
                        : sentence(lastMove(), game.yourTurn() ? "Your turn." : game.other().name() + "'s turn.");
            }
            case SETTLING -> sentence(lastMove(), game.winning().isEmpty() ? "" : "Four in a row!");
            case DONE, HALTED -> sentence(headlines().getFirst().endsWith("!") ? headlines().getFirst() : headlines().getFirst() + ".",
                    String.join(" ", Stream.concat(game.other().notes().stream(), game.you().notes().stream()).toList()));
            case STARTING, CANCELLED -> headlines().getFirst();
        };
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        game = read(entries);
        plan = Plan.of(area);
        buttons.clear();
        List<Cell> cells = new ArrayList<>();
        if (game != null) {
            if (game.phase() == Phase.PLAYING) {
                for (int column = 0; column < COLUMNS; column++) {
                    cells.add(cell(FIRST_VIRTUAL + column, plan.column(column)));
                }
            }
            placeButtons(entries);
            buttons.forEach((slot, box) -> cells.add(cell(slot, box)));
        }
        return new MenuLayout(cells, 0, 1, null);
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
        if (game == null || shift) {
            return NONE;
        }
        if (slot >= FIRST_VIRTUAL) {
            return game.acts().getOrDefault("drop:" + (slot - FIRST_VIRTUAL), NONE);
        }
        return buttons.containsKey(slot) && game.acts().containsValue(slot) ? slot : NONE;
    }

    @Override
    public void reset() {
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        int column = id - FIRST_VIRTUAL;
        if (game == null || column < 0 || column >= COLUMNS) {
            return List.of();
        }
        int number = column + 1;
        return List.of(game.open(column) ? "Drop in column " + number
                : "Column " + number + (game.landing(column) < 0 ? " is full" : ""));
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (game != null) {
            new Painter(g, UiFonts.select(font), pointed).draw();
        }
    }

    @Nullable
    private Game read(List<MenuEntry> entries) {
        CompoundTag info = null;
        CompoundTag theirs = new CompoundTag();
        ItemStack yourHead = ItemStack.EMPTY;
        ItemStack theirHead = ItemStack.EMPTY;
        Clock clock = null;
        Map<Spot, Piece> pieces = new HashMap<>();
        Spot last = null;
        Set<Spot> winning = new HashSet<>();
        Map<String, Integer> acts = new HashMap<>();
        for (MenuEntry entry : entries) {
            ItemStack stack = items.apply(entry.slot());
            CompoundTag tag = GameData.read(stack);
            String act = GameData.string(tag, "act");
            if (!act.isEmpty()) {
                acts.putIfAbsent(act, entry.slot());
            }
            if (GameData.number(tag, "v") == 1 && GameData.string(tag, "game").equals("connect4")) {
                info = tag;
                yourHead = stack;
            } else if (tag.contains("ticks", Tag.TAG_ANY_NUMERIC)) {
                clock = new Clock(whole(tag, "ticks"), whole(tag, "of"), tag.contains("grace", Tag.TAG_ANY_NUMERIC) ? whole(tag, "grace") : -1,
                        stack.is(Items.RED_CONCRETE));
            } else if (tag.contains("col", Tag.TAG_ANY_NUMERIC) && tag.contains("row", Tag.TAG_ANY_NUMERIC)) {
                Spot spot = new Spot(tag.getInt("col"), tag.getInt("row"));
                Piece piece = Piece.of(GameData.string(tag, "piece"));
                if (piece == null || spot.column() < 0 || spot.column() >= COLUMNS || spot.row() < 0 || spot.row() >= ROWS) {
                    continue;
                }
                pieces.put(spot, piece);
                last = GameData.flag(tag, "last") ? spot : last;
                if (GameData.flag(tag, "win")) {
                    winning.add(spot);
                }
            } else if (!GameData.string(tag, "name").isEmpty() && Piece.of(GameData.string(tag, "piece")) != null) {
                theirs = tag;
                theirHead = stack;
            }
        }
        if (info == null) {
            return null;
        }
        Piece yours = Piece.of(GameData.string(info, "you"));
        Phase phase = phase(GameData.string(info, "phase"));
        if (yours == null || phase == null) {
            return null;
        }
        String name = GameData.string(theirs, "name");
        return new Game(phase, side(yourHead, "You", yours, info, YOUR_STATUS),
                side(theirHead, name.isEmpty() ? "Other player" : name, yours.other(), theirs, THEIR_STATUS),
                GameData.number(info, "stake") > 0 ? money(info) : null, GameData.string(info, "result"), clock,
                Map.copyOf(pieces), last, Set.copyOf(winning), Map.copyOf(acts));
    }

    private Side side(ItemStack head, String name, Piece piece, CompoundTag tag, int status) {
        ItemStack stack = items.apply(status);
        return new Side(head, name, piece, GameData.flag(tag, "turn"), name(stack), lore(stack), stack.is(Items.ORANGE_DYE));
    }

    private Money money(CompoundTag info) {
        ItemStack stack = items.apply(YOUR_STAKE);
        String prize = lore(stack).stream().filter(line -> line.startsWith("Winner gets ")).findFirst().orElse("");
        int decimals = GameData.decimals(info);
        String won = info.contains("won") ? GameData.amount(GameData.number(info, "won"), decimals) : "";
        return new Money(after(name(stack), "stake: "), after(prize, "Winner gets "), GameData.amount(GameData.number(info, "stake"), decimals), won);
    }

    @Nullable
    private static Phase phase(String name) {
        return Stream.of(Phase.values()).filter(phase -> phase.name().equals(name)).findFirst().orElse(null);
    }

    private static int whole(CompoundTag tag, String key) {
        return (int) Math.clamp(GameData.number(tag, key), 0, Integer.MAX_VALUE);
    }

    private static String name(ItemStack stack) {
        return stack.isEmpty() ? "" : MenuPainter.clean(stack.getHoverName().getString());
    }

    private static List<String> lore(ItemStack stack) {
        return stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream().map(Component::getString).map(MenuPainter::clean)
                .filter(line -> !line.isEmpty()).toList();
    }

    private static String after(String text, String label) {
        int at = text.indexOf(label);
        return at < 0 ? "" : text.substring(at + label.length());
    }

    private static String sentence(String... parts) {
        return Stream.of(parts).filter(part -> !part.isEmpty()).collect(Collectors.joining(" "));
    }

    private String lastMove() {
        if (game.last() == null) {
            return "";
        }
        String who = game.pieces().get(game.last()) == game.you().piece() ? "You" : game.other().name();
        return who + " played column " + (game.last().column() + 1) + ".";
    }

    // From long to short, for windows with less room.
    private List<String> headlines() {
        String other = game.other().name();
        return switch (game.phase()) {
            case STARTING -> List.of("The game is starting...", "Starting...");
            case CANCELLED -> List.of("The game did not start", "Not started");
            case SETTLING -> game.winning().isEmpty() ? List.of("One moment...") : List.of("Four in a row!");
            case HALTED -> List.of(game.you().status().isEmpty() ? "Closed" : game.you().status(), "Closed");
            case DONE -> {
                String result = game.you().status().isEmpty() ? "The game is over" : game.you().status();
                yield game.winning().isEmpty() || !game.result().equals("won") ? List.of(result) : List.of("Four in a row! " + result, result);
            }
            case PLAYING -> {
                Clock clock = game.clock();
                if (game.disconnected()) {
                    yield List.of(other + " lost connection", "Lost connection");
                }
                if (!game.yourTurn()) {
                    yield List.of(other + "'s turn", "Their turn");
                }
                yield clock == null || !clock.warning() ? List.of("Your turn")
                        : List.of("Hurry! " + clock.seconds() + (clock.seconds() == 1 ? " second left" : " seconds left"), clock.seconds() + " s left");
            }
        };
    }

    private int headlineColor() {
        return switch (game.phase()) {
            case STARTING, CANCELLED, HALTED -> UiPalette.TEXT;
            case SETTLING -> game.winning().isEmpty() ? UiPalette.TEXT : youConnected() ? UiPalette.GREEN : UiPalette.RED;
            case DONE -> switch (game.result()) {
                case "won" -> UiPalette.GREEN;
                case "lost" -> UiPalette.RED;
                default -> UiPalette.TEXT;
            };
            case PLAYING -> game.disconnected() ? UiPalette.ORANGE
                    : game.yourTurn() ? turnColor() : UiPalette.TEXT;
        };
    }

    private int turnColor() {
        return game.clock() != null && game.clock().warning() ? UiPalette.RED : UiPalette.GOLD;
    }

    private boolean youConnected() {
        return game.winning().stream().anyMatch(spot -> game.pieces().get(spot) == game.you().piece());
    }

    // From long to short, like the headlines; nothing is better than a cut sentence.
    private List<String> captions() {
        if (!game.winning().isEmpty()) {
            return List.of((youConnected() ? "You" : game.other().name()) + " connected four", "Four in a row", "");
        }
        return switch (game.phase()) {
            case DONE -> {
                List<String> notes = game.result().equals("won") ? game.other().notes() : game.you().notes();
                yield List.of(game.result().equals("draw") ? "The board is full" : notes.isEmpty() ? "" : notes.getFirst(), "");
            }
            case HALTED, CANCELLED -> List.of("");
            case STARTING, PLAYING, SETTLING -> {
                if (game.money() == null) {
                    yield List.of("Free game");
                }
                String prize = game.money().prize();
                yield prize.isEmpty() ? List.of("") : List.of("Winner gets " + prize, "Winner: " + prize, prize, "");
            }
        };
    }

    private void placeButtons(List<MenuEntry> entries) {
        Rect foot = plan.foot();
        int left = foot.x();
        Integer giveUp = game.acts().get("giveup");
        Integer back = game.acts().get("back");
        boolean roomy = foot.width() >= 420;
        int third = foot.width() / 3;
        if (giveUp != null) {
            // The question is longer than the button, which only grows away from the pointer.
            int width = Math.min(third, name(items.apply(giveUp)).equals("Give up") ? 80 : 144);
            buttons.put(giveUp, new Rect(left, foot.y(), width, foot.height()));
            left += width + 2 * GAP;
        }
        if (back != null) {
            int width = roomy ? 96 : Math.min(third, 90);
            buttons.put(back, new Rect(left, foot.y(), width, foot.height()));
            left += width + 2 * GAP;
        }
        if (entries.stream().noneMatch(entry -> entry.slot() == RULES)) {
            return;
        }
        if (game.phase() == Phase.DONE) {
            buttons.put(RULES, new Rect(left, foot.y(), roomy ? 120 : Math.min(third, 104), foot.height()));
        } else if (game.phase() == Phase.PLAYING) {
            buttons.put(RULES, new Rect(left, foot.y(), foot.right() - left, foot.height()));
        }
    }

    private static Cell cell(int id, Rect box) {
        return new Cell(id, box.x(), box.y(), box.width(), box.height());
    }

    /** The runs of a filled circle, with equal rows joined. */
    private static List<Rect> circle(int size) {
        return CIRCLES.computeIfAbsent(size, FourView::runs);
    }

    private static List<Rect> runs(int size) {
        List<Rect> runs = new ArrayList<>();
        float radius = size / 2F;
        for (int y = 0; y < size; y++) {
            float away = y + 0.5F - radius;
            int left = Math.round(radius - (float) Math.sqrt(radius * radius - away * away));
            Rect before = runs.isEmpty() ? null : runs.getLast();
            if (before != null && before.x() == left) {
                runs.set(runs.size() - 1, new Rect(left, before.y(), before.width(), before.height() + 1));
            } else {
                runs.add(new Rect(left, y, size - 2 * left, 1));
            }
        }
        return List.copyOf(runs);
    }

    /** One centred line; the first text that fits is drawn, the last one is cut if none does. */
    private record Line(List<String> texts, int color, float[] scales) {
        static Line of(int color, List<String> texts, float... largestFirst) {
            return new Line(texts, color, largestFirst);
        }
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
            Rect top = plan.headline();
            float[] scales = top.height() > 30 ? new float[] {3, 2, 1.5F, 1} : top.height() > 20 ? new float[] {2, 1.5F, 1} : new float[] {1.5F, 1};
            line(Line.of(headlineColor(), headlines(), scales), new Rect(top.x(), top.y(), top.width(), top.height() - 2));
            side(plan.left(), game.other(), false);
            side(plan.right(), game.you(), true);
            scene();
            foot();
        }

        private void scene() {
            Rect scene = plan.scene();
            together(() -> {
                box(scene, UiPalette.RAISED);
                box(new Rect(scene.x(), scene.y(), scene.width(), plan.floor() - scene.y()), WALL);
                for (int y = scene.y() + PLANK - 1, row = 0; y < plan.floor(); y += PLANK, row++) {
                    box(new Rect(scene.x(), y, scene.width(), 1), SEAM);
                    for (int x = scene.x() + (row % 3 * 13 + 9); x < scene.right(); x += 41) {
                        box(new Rect(x, y - PLANK + 1, 1, PLANK - 1), SEAM);
                    }
                }
                int ledge = plan.caption().y() - plan.floor();
                box(new Rect(scene.x(), plan.floor(), scene.width(), ledge), LEDGE_FRONT);
                box(new Rect(scene.x(), plan.floor(), scene.width(), Math.max(1, ledge / 3)), LEDGE);
            });
            int radius = Math.min(scene.width(), plan.floor() - scene.y()) / 2;
            ShopArt.glow(g, scene.x() + scene.width() / 2, scene.y() + radius, radius, headlineColor());
            together(this::rack);
            int color = !game.winning().isEmpty() ? youConnected() ? UiPalette.GREEN : UiPalette.RED
                    : game.money() == null || game.phase() == Phase.DONE ? UiPalette.TEXT : UiPalette.GOLD;
            line(Line.of(color, captions(), plan.caption().height() > 20 ? new float[] {1.5F, 1} : new float[] {1}), plan.caption());
        }

        private void rack() {
            Rect r = plan.rack();
            int edge = plan.cell() >= 24 ? 2 : 1;
            box(r, FRAME);
            box(new Rect(r.right() - edge, r.y(), edge, r.height()), FRAME_RIGHT);
            box(new Rect(r.x(), r.y(), edge, r.height()), FRAME_LEFT);
            box(new Rect(r.x(), r.y(), r.width(), edge), FRAME_TOP);
            box(new Rect(r.x(), r.bottom() - edge, r.width(), edge), FRAME_BOTTOM);
            int hovered = pointed - FIRST_VIRTUAL;
            int target = hovered >= 0 && hovered < COLUMNS && game.open(hovered) ? hovered : NONE;
            int landing = target == NONE ? NONE : game.landing(target);
            for (int column = 0; column < COLUMNS; column++) {
                for (int row = 0; row < ROWS; row++) {
                    Rect hole = plan.hole(column, row);
                    round(grown(hole, 1), HOLE_EDGE);
                    round(hole, HOLE);
                    Piece piece = game.pieces().get(new Spot(column, row));
                    if (piece != null) {
                        piece(new Spot(column, row), piece, hole, edge);
                    } else if (column == target && row == landing) {
                        ghost(hole, game.you().piece());
                    }
                }
            }
            if (target != NONE) {
                disc(plan.above(target), game.you().piece(), 1, HOLE);
            }
        }

        private void piece(Spot spot, Piece piece, Rect hole, int edge) {
            boolean wins = game.winning().contains(spot);
            if (wins) {
                round(grown(hole, edge), UiPalette.GREEN);
            } else if (spot.equals(game.last()) && game.winning().isEmpty()) {
                round(grown(hole, edge), LAST);
            }
            disc(hole, piece, wins || game.winning().isEmpty() ? 1 : FADED, HOLE);
        }

        private void ghost(Rect r, Piece piece) {
            round(r, UiPalette.GOLD);
            round(grown(r, -1), mix(piece.face, FADED, HOLE));
            mark(r, piece, mix(piece.edge, FADED, HOLE));
        }

        private void disc(Rect r, Piece piece, float strength, int behind) {
            int size = r.width();
            round(r, mix(piece.edge, strength, behind));
            round(new Rect(r.x(), r.y(), size - 1, size - 1), mix(piece.light, strength, behind));
            if (size >= 16) {
                round(new Rect(r.x() + 1, r.y() + 1, size - 4, size - 4), mix(piece.shine, strength, behind));
                round(new Rect(r.x() + 2, r.y() + 2, size - 4, size - 4), mix(piece.groove, strength, behind));
                round(new Rect(r.x() + 3, r.y() + 3, size - 6, size - 6), mix(piece.face, strength, behind));
            } else {
                round(new Rect(r.x() + 1, r.y() + 1, size - 3, size - 3), mix(piece.face, strength, behind));
            }
            mark(r, piece, mix(piece.edge, strength, behind));
        }

        // The two kinds of pieces also differ in shape, not only in color.
        private void mark(Rect r, Piece piece, int color) {
            int size = r.width();
            if (piece == Piece.GOLD) {
                boolean small = size < 16;
                int wide = small ? 5 : Icon.STAR.width();
                float scale = small ? 1 : size >= 30 ? 2 : size >= 24 ? 1.5F : 1;
                g.pose().pushPose();
                g.pose().translate(r.x() + (int) ((size - wide * scale) / 2), r.y() + (int) ((size - wide * scale) / 2), 0);
                g.pose().scale(scale, scale, 1);
                for (Rect run : small ? SMALL_STAR : Icon.STAR.runs()) {
                    box(run, color);
                }
                g.pose().popPose();
                return;
            }
            int thick = size >= 20 ? 2 : 1;
            int steps = Math.max(4, Math.round(size * 0.35F));
            int wide = steps + thick - 1;
            int left = r.x() + (size - wide) / 2;
            int top = r.y() + (size - wide) / 2;
            for (int i = 0; i < steps; i++) {
                box(new Rect(left + i, top + i, thick, thick), color);
                box(new Rect(left + steps - 1 - i, top + i, thick, thick), color);
            }
        }

        private void side(Rect r, Side side, boolean you) {
            boolean over = game.phase() == Phase.DONE;
            boolean won = over && game.result().equals(you ? "won" : "lost");
            boolean lost = over && game.result().equals(you ? "lost" : "won");
            boolean turn = game.phase() == Phase.PLAYING && side.turn();
            int lit = won ? UiPalette.GREEN : turn ? you ? turnColor() : UiPalette.MUTED : 0;
            int back = won ? WON : UiPalette.RAISED;
            int ink = lost ? UiPalette.MUTED : UiPalette.TEXT;
            ShopArt.panel(g, r, back, lit);

            boolean large = r.height() >= LARGE_STAGE && r.width() >= LARGE_SIDE;
            int pad = large ? 12 : GAP;
            Rect room = new Rect(r.x() + pad, r.y(), r.width() - 2 * pad, r.height());
            float scale = headScale(r, large);
            int size = Math.round(ITEM * scale);
            int middle = r.x() + r.width() / 2;
            int y = r.y() + (large ? 11 : 3);
            if (lit != 0) {
                int center = y + size / 2;
                ShopArt.glow(g, middle, center, Math.min(r.width() / 2, center - r.y()) - 1, lit);
            }
            ShopArt.item(g, font, side.head(), middle - size / 2, y, scale, lost ? 1 - FADED : 0, back);
            y += size + (large ? 8 : 1);
            y = row(room, y, large ? 18 : 10, Line.of(ink, List.of(side.name()), large ? new float[] {2, 1.5F, 1} : new float[] {1}));
            y = plays(room, y, side.piece(), you, large, ink, lost ? FADED : 1, back);
            if (game.money() != null) {
                y = stake(room, y, large);
            }
            if (large) {
                rule(room, y);
            }
            status(new Rect(room.x(), y + 1, room.width(), r.bottom() - 2 - y), side, you, large, won, lost);
        }

        private float headScale(Rect r, boolean large) {
            int rest = large ? 160 : 58 + (game.money() == null ? 0 : 11);
            for (float scale : new float[] {4, 3, 2, 1.5F}) {
                if (ITEM * scale + rest <= r.height() && ITEM * scale <= r.width() - 2 * GAP) {
                    return scale;
                }
            }
            return 1;
        }

        private int plays(Rect room, int y, Piece piece, boolean you, boolean large, int ink, float strength, int back) {
            if (!large) {
                int size = 9;
                int left = room.x() + (room.width() - size - 3 - font.width(piece.label)) / 2;
                together(() -> disc(new Rect(left, y, size, size), piece, strength, back));
                ShopArt.text(g, font, piece.label, left + size + 3, y + 1, 1, ink);
                return y + 11;
            }
            int size = 33;
            int words = Math.max(font.width("You play"), 2 * font.width(piece.label));
            int left = room.x() + (room.width() - size - 11 - words) / 2;
            together(() -> disc(new Rect(left, y + 3, size, size), piece, strength, back));
            ShopArt.text(g, font, you ? "You play" : "Plays", left + size + 11, y + 6, 1, UiPalette.MUTED);
            ShopArt.text(g, font, piece.label, left + size + 11, y + 18, 2, ink);
            return y + 45;
        }

        private int stake(Rect room, int y, boolean large) {
            String amount = game.money().shortStake();
            if (large) {
                rule(room, y);
            }
            int top = large ? y + 11 : y + 1;
            int chip = ShopArt.chipWidth(font, Icon.COIN, amount);
            int label = font.width("Stake") + (large ? 12 : 5);
            if (!amount.isEmpty() && chip <= room.width()) {
                boolean labelled = label + chip <= room.width();
                int left = room.x() + (room.width() - chip - (labelled ? label : 0)) / 2;
                if (labelled) {
                    ShopArt.text(g, font, "Stake", left, top, 1, UiPalette.MUTED);
                    left += label;
                }
                ShopArt.chip(g, font, Icon.COIN, amount, left, top, UiPalette.GOLD);
            }
            return y + (large ? 29 : 11);
        }

        private void status(Rect room, Side side, boolean you, boolean large, boolean won, boolean lost) {
            Clock clock = game.clock();
            float[] plain = {1};
            float[] big = large ? new float[] {2, 1.5F, 1} : plain;
            if (game.phase() == Phase.DONE) {
                Money money = game.money() == null ? new Money("", "", "", "") : game.money();
                Line line = won ? Line.of(UiPalette.GREEN, amounts("Won", you ? money.shortWon() : money.prize()), big)
                        : lost ? Line.of(UiPalette.MUTED, amounts("Lost", money.stake(), money.shortStake()), plain)
                        : Line.of(UiPalette.MUTED, returned(money), plain);
                stack(room, List.of(line), 0);
            } else if (game.phase() == Phase.HALTED) {
                if (you && !side.notes().isEmpty()) {
                    List<Line> all = wrapped(String.join(" ", side.notes()), room);
                    stack(room, all.size() * (GLYPH + 2) <= room.height() ? all : wrapped(side.notes().getFirst(), room), 2);
                }
            } else if (game.phase() != Phase.PLAYING) {
                return;
            } else if (side.offline() || side.turn() && clock != null && clock.grace() >= 0) {
                List<Line> lines = new ArrayList<>();
                lines.add(Line.of(UiPalette.ORANGE, List.of("Lost connection", "Offline"), plain));
                if (side.turn() && clock != null && clock.grace() > 0) {
                    int seconds = Math.ceilDiv(clock.grace(), TICKS_PER_SECOND);
                    lines.add(Line.of(UiPalette.MUTED, List.of(seconds + " s to come back", seconds + " s left"), plain));
                } else if (side.turn() && clock != null) {
                    lines.add(Line.of(UiPalette.MUTED, List.of(clock.seconds() + " s left"), plain));
                }
                stack(room, lines, large ? 8 : 3);
            } else if (side.turn() && clock != null) {
                clock(room, clock, you, large);
            } else if (!side.turn()) {
                waiting(room, large);
            }
        }

        private void clock(Rect room, Clock clock, boolean you, boolean large) {
            int color = clock.warning() ? UiPalette.RED : you ? UiPalette.GOLD : UiPalette.TEXT;
            float[] scales = !large ? new float[] {2, 1} : game.money() == null ? new float[] {5, 3, 2} : new float[] {3, 2};
            Line time = Line.of(color, List.of(clock.seconds() + " s"), scales);
            Line hint = clock.warning() && you ? Line.of(color, List.of("Drop a piece now!", "Drop now!"), 1)
                    : Line.of(UiPalette.MUTED, List.of(clock.turnSeconds() + " seconds per turn", clock.turnSeconds() + " s per turn", ""), 1);
            int bar = large ? 6 : 3;
            int gap = large ? 8 : 2;
            int tall = height(time, room.width());
            boolean hinted = tall + 2 * gap + bar + GLYPH <= room.height();
            int all = tall + gap + bar + (hinted ? gap + GLYPH : 0);
            int y = room.y() + Math.max(0, (room.height() - all) / 2);
            line(time, new Rect(room.x(), y, room.width(), tall));
            y += tall + gap;
            Rect track = new Rect(room.x(), y, room.width(), bar);
            double left = clock.of() == 0 ? 0 : (double) clock.ticks() / clock.of();
            if (room.width() >= 3 * clock.turnSeconds()) {
                ShopArt.pieces(g, track, Math.min(clock.seconds(), clock.turnSeconds()), clock.turnSeconds(), color);
            } else {
                ShopArt.bar(g, track, left, color);
            }
            if (hinted) {
                line(hint, new Rect(room.x(), y + bar + gap, room.width(), GLYPH));
            }
        }

        private void waiting(Rect room, boolean large) {
            String label = "Last move";
            int ring = 9;
            int width = ring + 4 + font.width(label);
            boolean legend = game.last() != null && width <= room.width();
            Line waiting = Line.of(UiPalette.MUTED, List.of("Waiting"), large ? new float[] {1.5F, 1} : new float[] {1});
            int tall = height(waiting, room.width());
            int gap = large ? 13 : 3;
            int y = room.y() + Math.max(0, (room.height() - tall - (legend ? gap + ring : 0)) / 2);
            line(waiting, new Rect(room.x(), y, room.width(), tall));
            if (legend) {
                int left = room.x() + (room.width() - width) / 2;
                int top = y + tall + gap;
                together(() -> {
                    round(new Rect(left, top, ring, ring), LAST);
                    round(new Rect(left + 2, top + 2, ring - 4, ring - 4), UiPalette.RAISED);
                });
                ShopArt.text(g, font, label, left + ring + 4, top + 1, 1, UiPalette.MUTED);
            }
        }

        private void foot() {
            Rect foot = plan.foot();
            int left = foot.x();
            for (Map.Entry<Integer, Rect> button : buttons.entrySet()) {
                int slot = button.getKey();
                Rect box = button.getValue();
                boolean hovered = slot == pointed;
                String name = name(items.apply(slot));
                if (slot == RULES && game.phase() == Phase.PLAYING) {
                    note(box, List.of(List.of("You can close this, but your turn clock keeps running.", "Closing leaves the clock running.",
                            "The clock keeps running.", "Rules"), playRules()), hovered ? UiPalette.CYAN : UiPalette.TEXT);
                    continue;
                }
                boolean works = game.acts().containsValue(slot);
                if (slot == RULES) {
                    ShopArt.button(g, font, box, null, works ? List.of("Rematch") : List.of(name, name.split(" ")[0]), works ? Look.QUIET : Look.OFF,
                            hovered && works);
                } else if (game.acts().containsKey("giveup")) {
                    ShopArt.button(g, font, box, null, List.of(name, "Click again", "Sure?"), Look.DANGER, hovered);
                } else {
                    ShopArt.button(g, font, box, null, List.of("Back to lobby", "Lobby"), Look.PRIMARY, hovered);
                }
                left = box.right() + 2 * GAP;
            }
            if (game.phase() == Phase.DONE && game.acts().containsKey("rematch")) {
                List<String> lore = lore(items.apply(RULES));
                note(new Rect(left, foot.y(), foot.right() - left, foot.height()), lore.reversed().stream().map(List::of).toList(), UiPalette.TEXT);
            }
        }

        private List<String> playRules() {
            String late = "Too late? You lose.";
            if (game.money() == null) {
                return List.of(late + " Full board? It is a draw.", late);
            }
            String stake = game.money().shortStake();
            return stake.isEmpty() ? List.of(late) : List.of(late + " Full board? You both get " + stake + " back.", late);
        }

        // At the right edge, as many lines as the row is high.
        private void note(Rect box, List<List<String>> lines, int first) {
            int shown = Math.min(lines.size(), (box.height() + GAP) / (GLYPH + GAP));
            int y = box.y() + (box.height() - shown * (GLYPH + GAP) + GAP) / 2;
            for (int i = 0; i < shown; i++) {
                String text = ShopArt.fitting(font, lines.get(i), box.width());
                if (!text.isEmpty()) {
                    ShopArt.text(g, font, text, box.right() - font.width(text), y + i * (GLYPH + GAP), 1, i == 0 ? first : UiPalette.MUTED);
                }
            }
        }

        private List<String> amounts(String verb, String... amounts) {
            return Stream.concat(Stream.of(amounts).filter(amount -> !amount.isEmpty()).map(amount -> verb + " " + amount), Stream.of(verb)).toList();
        }

        private List<String> returned(Money money) {
            Stream<String> coins = Stream.of(money.stake(), money.shortStake()).filter(amount -> !amount.isEmpty()).map(amount -> amount + " back");
            return Stream.concat(coins, Stream.of(game.result().equals("draw") ? "Draw" : "")).toList();
        }

        private List<Line> wrapped(String text, Rect room) {
            return font.getSplitter().splitLines(text, Math.max(1, room.width()), Style.EMPTY).stream()
                    .map(part -> Line.of(UiPalette.MUTED, List.of(part.getString()), 1)).toList();
        }

        private void stack(Rect room, List<Line> lines, int gap) {
            int all = lines.stream().mapToInt(line -> height(line, room.width()) + gap).sum() - gap;
            int y = room.y() + Math.max(0, (room.height() - all) / 2);
            for (Line line : lines) {
                int tall = height(line, room.width());
                if (y + tall > room.bottom()) {
                    return;
                }
                line(line, new Rect(room.x(), y, room.width(), tall));
                y += tall + gap;
            }
        }

        private int row(Rect room, int y, int height, Line line) {
            line(line, new Rect(room.x(), y, room.width(), height));
            return y + height;
        }

        private int height(Line line, int room) {
            return Math.round(GLYPH * scale(line, room));
        }

        private float scale(Line line, int room) {
            for (String text : line.texts()) {
                float scale = ShopArt.scaleFor(font, text, room, line.scales());
                if (scale > 0) {
                    return scale;
                }
            }
            return 1;
        }

        private void line(Line line, Rect box) {
            float scale = scale(line, box.width());
            String text = line.texts().stream().filter(value -> font.width(value) * scale <= box.width()).findFirst()
                    .orElseGet(() -> cut(line.texts().getLast(), box.width()));
            if (!text.isEmpty()) {
                ShopArt.text(g, font, text, box.x() + (int) ((box.width() - font.width(text) * scale) / 2),
                        box.y() + Math.max(0, (int) ((box.height() - GLYPH * scale) / 2)), scale, line.color());
            }
        }

        private String cut(String text, int room) {
            int head = room - font.width(ELLIPSIS);
            return head < 0 ? "" : font.plainSubstrByWidth(text, head).stripTrailing() + ELLIPSIS;
        }

        private void rule(Rect room, int y) {
            g.fill(room.x(), y, room.right(), y + 1, UiPalette.BORDER);
        }

        private void round(Rect r, int color) {
            for (Rect run : circle(r.width())) {
                box(new Rect(r.x() + run.x(), r.y() + run.y(), run.width(), run.height()), color);
            }
        }

        private void box(Rect r, int color) {
            g.fill(r.x(), r.y(), r.right(), r.bottom(), color);
        }

        // On its own every fill is a draw call; this makes it one for the whole part.
        @SuppressWarnings("deprecation")
        private void together(Runnable fills) {
            g.drawManaged(fills);
        }

        private static Rect grown(Rect r, int by) {
            return new Rect(r.x() - by, r.y() - by, r.width() + 2 * by, r.height() + 2 * by);
        }

        private static int mix(int color, float strength, int behind) {
            return strength >= 1 ? color : FastColor.ARGB32.lerp(strength, behind, color);
        }
    }
}
