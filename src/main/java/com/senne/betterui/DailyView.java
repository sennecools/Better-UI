package com.senne.betterui;

import com.senne.betterui.DailyCalendar.Day;
import com.senne.betterui.DailyCalendar.Money;
import com.senne.betterui.DailyCalendar.State;
import com.senne.betterui.DailyCalendar.Status;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.MenuLayout.Cell;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The daily reward: the streak, the reward of today and the road to the next big one, seven days at a time. */
final class DailyView implements MenuView {
    static final int EARLIER = FIRST_VIRTUAL;
    static final int LATER = FIRST_VIRTUAL + 1;

    private static final int NONE = -1;
    private static final int WEEK = 7;
    private static final long MINUTE = 60_000;
    private static final long DOUBLE_CLICK = 250;
    private static final int HOUR = 60;
    private static final int DAY = 24 * HOUR;

    private static final int GAP = 6;
    private static final int GLYPH = 8;
    private static final int LINE = 10;
    private static final int TALL_FROM = 300;
    private static final int BACK_WIDTH = 70;
    private static final int MOST_ROAD = 164;
    private static final int FLAME = 132;
    private static final int ROOMY_ROAD = 120;
    private static final int PILL_ROAD = 65;
    private static final int AMOUNT_ROAD = 42;
    private static final int ARROW = 18;
    private static final int LEAST_TILE = 12;
    private static final int LEAST_TILE_GAP = 8;
    // The sizes of the sketch: a day with a bonus, today and any other day.
    private static final int PRIZE = 84;
    private static final int TODAY = 62;
    private static final int ORDINARY = 46;
    private static final int BADGE_FROM = 40;
    private static final int DASH = 6;
    private static final int LARGE_PANEL = 38;

    private static final int DONE_FILL = 0xFF17302A;
    private static final int GOLD_FILL = 0xFF2A2618;
    private static final int GOLD_EDGE = 0xFFB9802C;
    private static final int CLAIMED_SHADE = 0x73;
    private static final int LATER_SHADE = 0x4D;
    private static final int[] TITLE_SCALES = {3, 2, 1};
    private static final float[] AMOUNT_SCALES = {2, 1.5F, 1};
    private static final List<Rect> SHIELD = List.of(new Rect(0, 0, 4, 1), new Rect(5, 0, 4, 1), new Rect(4, 1, 1, 1),
            new Rect(0, 1, 1, 3), new Rect(8, 1, 1, 3), new Rect(1, 4, 1, 1), new Rect(7, 4, 1, 1),
            new Rect(2, 5, 1, 1), new Rect(6, 5, 1, 1), new Rect(3, 6, 3, 1));
    private static final int SHIELD_WIDTH = 13;

    /** How large the streak is written, from roomy to tight. */
    private enum Lettering {
        HUGE(7, 2, 8, 13), LARGE(5, 2, 5, 6), MEDIUM(5, 1, 4, 5), SMALL(4, 1, 3, 4), TINY(3, 1, 2, 3);

        private final int number;
        private final int caption;
        private final int afterNumber;
        private final int afterCaption;

        Lettering(int number, int caption, int afterNumber, int afterCaption) {
            this.number = number;
            this.caption = caption;
            this.afterNumber = afterNumber;
            this.afterCaption = afterCaption;
        }

        private int height() {
            return GLYPH * number + afterNumber + GLYPH * caption + afterCaption + GLYPH;
        }

        private static Lettering in(int height) {
            for (Lettering lettering : values()) {
                if (lettering.height() <= height) {
                    return lettering;
                }
            }
            return TINY;
        }
    }

    /** What the rule about missed days says, from long to short. */
    private record Rule(List<String> texts, int color) {
        private static final Rule NONE = new Rule(List.of(), 0);

        static Rule of(DailyCalendar.Streak streak) {
            return switch (streak.rule()) {
                case "" -> streak.grace().isEmpty() || streak.grace().equals("0") ? NONE
                        : new Rule(List.of("Grace days: " + streak.grace()), UiPalette.CYAN);
                case "Your grace day covers one missed day" -> new Rule(
                        List.of("You can miss one day and keep your streak", "You can miss one day", "1 grace day"), UiPalette.CYAN);
                case "Grace day in use, claim today to keep your streak" -> new Rule(
                        List.of("Collect today to keep your streak", "Collect today to keep it", "Collect today"), UiPalette.ORANGE);
                case "Streak lost, your next claim starts at day 1" -> new Rule(
                        List.of("Streak lost, you start at day 1 again", "Streak lost"), UiPalette.RED);
                case "Missing a day resets your streak" -> new Rule(
                        List.of("Missing a day resets your streak", "Do not miss a day"), UiPalette.CYAN);
                case "Missed days do not reset your streak" -> new Rule(
                        List.of("Missed days do not reset your streak", "You can miss days"), UiPalette.CYAN);
                default -> new Rule(List.of(streak.rule()), UiPalette.CYAN);
            };
        }

        // Only a server that says so breaks the streak on a missed day, else the days need not be in a row.
        static List<String> caption(DailyCalendar.Streak streak) {
            boolean one = streak.current().equals("1");
            return switch (streak.rule()) {
                case "Your grace day covers one missed day", "Grace day in use, claim today to keep your streak",
                     "Streak lost, your next claim starts at day 1", "Missing a day resets your streak" ->
                        List.of(one ? "day in a row" : "days in a row", "in a row");
                default -> List.of("day streak", "streak");
            };
        }
    }

    /** The texts of one answer of the server, made once instead of on every frame. */
    private record Words(List<String> heading, List<String> late, List<String> button, List<String> lateButton) {
        private static final List<String> NEW_DAY = List.of("A new day has started", "New day");
        private static final List<String> COLLECT = List.of("Collect today's reward", "Collect");

        static Words of(DailyCalendar calendar) {
            String day = "Day " + calendar.today();
            return switch (calendar.state()) {
                case LOADING -> same(List.of(), List.of("Loading..."));
                case CLAIMING -> same(List.of(), List.of("Collecting...", "Wait..."));
                case FAILED -> same(List.of("Could not load your streak", "Could not load"), List.of("Try again"));
                case UNAVAILABLE -> same(List.of("Economy unavailable", "Unavailable"), List.of("Try again later", "Try later"));
                case DONE -> same(List.of(day + " is done", day), List.of());
                case READY -> new Words(List.of(day + " is ready", day), NEW_DAY, collect(calendar), COLLECT);
            };
        }

        private static Words same(List<String> heading, List<String> button) {
            return new Words(heading, heading, button, button);
        }

        // An amount on the button is a promise, so it is left out when the server may pay nothing.
        private static List<String> collect(DailyCalendar calendar) {
            Money reward = calendar.reward();
            return reward == null || calendar.mayPayNothing() ? List.of("Collect day " + calendar.today(), "Collect")
                    : List.of("Collect " + reward.text(), "Collect " + reward.number(), "Collect");
        }
    }

    private record Tile(Day day, String name, String number, Rect box, int left, int right) {
        int center() {
            return box.x() + box.width() / 2;
        }

        int room() {
            return right - left - 2;
        }
    }

    private static final Rect NOWHERE = new Rect(0, 0, 0, 0);
    private static final MenuLayout EMPTY = new MenuLayout(List.of(), 0, 1, null);
    private static final List<String> TITLES = List.of("Daily Rewards", "Rewards");
    private static final List<String> LIMIT = List.of("Balance limit: this may pay no coins", "This may pay no coins", "May pay no coins");
    private static final List<String> USED_UP = List.of("It still uses up today's reward", "Uses up today");
    private static final List<String> BIG_NEXT = List.of("Big reward in", "Big one in");
    private static final List<String> NEXT = List.of("Next reward in", "Next in");
    private static final List<String> NEXT_OPEN = List.of("The next day is here", "Next day");
    private static final List<String> REOPEN = List.of("Open this menu again", "Open again");
    private static final List<String> TOMORROW = List.of("Come back tomorrow", "Tomorrow");
    private static final List<String> TODAY_PILL = List.of("Today");
    private static final List<String> PRIZE_PILL = List.of("Big reward", "Big");

    private final InstantSource clock;
    private List<MenuEntry> read = List.of();
    @Nullable
    private DailyCalendar calendar;
    // Stays on the screen while the server works on a claim, which sends no days.
    @Nullable
    private DailyCalendar board;
    private Words words = new Words(List.of(), List.of(), List.of(), List.of());
    private Rule rule = Rule.NONE;
    private List<String> caption = List.of();
    private long opensAt = DailyCalendar.Opening.UNKNOWN;
    private long minutesShown = -1;
    private List<String> timeLeft = List.of();
    @Nullable
    private Instant retriedAt;
    /** The first day shown, or -1 to follow today. */
    private int from = NONE;

    private MenuLayout layout = EMPTY;
    private Rect hero = NOWHERE;
    private Rect flame = NOWHERE;
    private Rect side = NOWHERE;
    private Rect action = NOWHERE;
    private Rect road = NOWHERE;
    private Rect back = NOWHERE;
    private List<Tile> tiles = List.of();
    private int pillTop;
    private int warnings;

    DailyView() {
        this(InstantSource.system());
    }

    DailyView(InstantSource clock) {
        this.clock = clock;
    }

    /** Whether slot 4 says one of the known things; anything else keeps the ordinary layout. */
    static boolean supports(List<MenuEntry> entries) {
        return DailyCalendar.of(entries) != null;
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public MenuLayout arrange(Rect area, List<MenuEntry> entries, String query, int page) {
        // The same items on a later day still belong to the day on which they were sent.
        if (!entries.equals(read)) {
            read(entries);
        }
        if (calendar == null) {
            layout = EMPTY;
            return layout;
        }
        place(area);
        List<Cell> cells = new ArrayList<>();
        cells.add(cell(DailyCalendar.ACTION, action));
        if (calendar.state().settled()) {
            tiles.forEach(tile -> cells.add(cell(tile.day().slot(), tile.box())));
            if (pages() && first() > 0) {
                cells.add(cell(EARLIER, arrow(true)));
            }
            if (pages() && first() < lastFirst()) {
                cells.add(cell(LATER, arrow(false)));
            }
            if (DailyCalendar.entry(read, DailyCalendar.STREAK) != null) {
                cells.add(cell(DailyCalendar.STREAK, new Rect(hero.x(), hero.y(), side.x() - GAP - hero.x(), hero.height())));
            }
        }
        if (DailyCalendar.entry(read, DailyCalendar.BACK) != null) {
            cells.add(cell(DailyCalendar.BACK, back));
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
        if (slot == EARLIER || slot == LATER) {
            if (calendar != null && calendar.state().settled() && pages()) {
                from = turned(slot);
            }
            return NONE;
        }
        if (shift || !pressable(slot) || slot == DailyCalendar.ACTION && justRetried()) {
            return NONE;
        }
        if (slot == DailyCalendar.ACTION && calendar.state() == State.FAILED) {
            retriedAt = clock.instant();
        }
        return slot;
    }

    // The server can answer a retry between two clicks, and the second one must not collect.
    private boolean justRetried() {
        if (retriedAt == null) {
            return false;
        }
        long since = Duration.between(retriedAt, clock.instant()).toMillis();
        return since >= 0 && since < DOUBLE_CLICK;
    }

    private int turned(int arrow) {
        return arrow == EARLIER ? Math.max(0, first() - 1) / WEEK * WEEK : Math.min((first() / WEEK + 1) * WEEK, lastFirst());
    }

    // The host also calls this when the server answers, so the days that wait for a claim stay.
    @Override
    public void reset() {
        from = NONE;
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (calendar == null) {
            return List.of();
        }
        return switch (id) {
            case EARLIER, LATER -> describeArrow(id);
            case DailyCalendar.ACTION -> describeAction(calendar);
            case DailyCalendar.STREAK -> describeStreak(calendar.streak());
            default -> tiles.stream().filter(tile -> tile.day().slot() == id).findFirst().map(this::describeDay).orElse(List.of());
        };
    }

    @Override
    public void draw(GuiGraphics g, Font font, IntFunction<ItemStack> stacks, int pointed) {
        if (calendar != null) {
            new Painter(g, UiFonts.select(font), calendar, pointed).draw();
        }
    }

    private boolean pressable(int slot) {
        if (calendar == null) {
            return false;
        }
        if (slot == DailyCalendar.BACK) {
            return DailyCalendar.entry(read, DailyCalendar.BACK) != null;
        }
        return switch (calendar.state()) {
            case READY -> slot == DailyCalendar.ACTION
                    || calendar.days().stream().anyMatch(day -> day.slot() == slot && day.status() == Status.READY);
            case FAILED -> slot == DailyCalendar.ACTION;
            case LOADING, CLAIMING, DONE, UNAVAILABLE -> false;
        };
    }

    private void read(List<MenuEntry> entries) {
        read = List.copyOf(entries);
        calendar = DailyCalendar.of(read);
        minutesShown = -1;
        if (calendar == null) {
            board = null;
            return;
        }
        words = Words.of(calendar);
        if (calendar.state().settled()) {
            board = calendar;
            rule = Rule.of(calendar.streak());
            caption = Rule.caption(calendar.streak());
            opensAt = calendar.opening().millis(clock.millis());
        } else if (!calendar.state().waiting()) {
            board = null;
        }
    }

    private boolean late() {
        return opensAt != DailyCalendar.Opening.UNKNOWN && clock.millis() >= opensAt;
    }

    // The server does not redraw an open menu at midnight. Use the same message as the narrator.
    @Override
    public boolean ownTooltip(int slot) {
        if (calendar == null || !late()) {
            return false;
        }
        if (slot == DailyCalendar.ACTION || slot == DailyCalendar.STREAK) {
            return true;
        }
        for (Tile tile : tiles) {
            if (tile.day().slot() == slot) {
                return expires(tile.day());
            }
        }
        return false;
    }

    /** Written again only when another minute starts. */
    private List<String> timeLeft() {
        long minutes = Math.ceilDiv(opensAt - clock.millis(), MINUTE);
        if (minutes != minutesShown) {
            minutesShown = minutes;
            long days = minutes / DAY;
            long hours = minutes % DAY / HOUR;
            long rest = minutes % HOUR;
            timeLeft = List.of(days > 0 ? days + (days == 1 ? " day " : " days ") + hours + " h"
                    : hours > 0 ? hours + " h " + rest + " min" : rest + " min");
        }
        return timeLeft;
    }

    private List<String> waitLabel(DailyCalendar shown) {
        if (opensAt == DailyCalendar.Opening.UNKNOWN) {
            return List.of();
        }
        Day next = shown.next();
        return late() ? NEXT_OPEN : next != null && next.milestone() ? BIG_NEXT : NEXT;
    }

    private List<String> waitValue() {
        return opensAt == DailyCalendar.Opening.UNKNOWN ? TOMORROW : late() ? REOPEN : timeLeft();
    }

    private boolean pages() {
        return board != null && board.days().size() > WEEK;
    }

    private int lastFirst() {
        return board == null ? 0 : Math.max(0, board.days().size() - WEEK);
    }

    // The last week is filled up with the days before it, so a cycle of 30 days does not end with two.
    private int first() {
        if (board == null) {
            return 0;
        }
        int start = from >= 0 ? from : Math.max(0, board.index(board.today())) / WEEK * WEEK;
        return Math.min(start, lastFirst());
    }

    private void place(Rect area) {
        boolean tall = area.height() >= TALL_FROM;
        int footer = tall ? 20 : FlatButton.HEIGHT;
        int footerGap = tall ? 11 : 5;
        back = new Rect(area.x(), area.bottom() - footer, Math.min(BACK_WIDTH, area.width()), footer);
        int free = area.height() - footer - footerGap - GAP;
        int roadHeight = Math.min(MOST_ROAD, free * 52 / 100);
        road = new Rect(area.x(), back.y() - footerGap - roadHeight, area.width(), roadHeight);
        hero = new Rect(area.x(), area.y(), area.width(), road.y() - GAP - area.y());

        int pad = Math.min(20, area.width() / 32);
        int flameHeight = Math.min(FLAME, hero.height() - 4);
        flame = new Rect(hero.x() + pad, hero.y() + 3, flameHeight * 34 / 43, flameHeight);
        int sideWidth = Math.clamp(area.width() * 36L / 100, 100, 232);
        side = new Rect(hero.right() - sideWidth, hero.y(), sideWidth, hero.height());

        int headingGap = hero.height() >= 100 ? 8 : 3;
        int button = Math.clamp(hero.height() * 35L / 100, 18, 50);
        int room = hero.height() - GLYPH - headingGap - button - 4;
        warnings = calendar.state() == State.READY && calendar.mayPayNothing() ? Math.clamp(room / LINE, 0, 2) : 0;
        int block = GLYPH + headingGap + button + (warnings > 0 ? 4 + warnings * LINE : 0);
        int top = side.y() + Math.max(0, side.height() - block) / 3;
        action = new Rect(side.x(), top + GLYPH + headingGap, side.width(), button);
        placeTiles();
    }

    private void placeTiles() {
        tiles = List.of();
        if (board == null) {
            return;
        }
        List<Day> shown = board.days().subList(first(), Math.min(board.days().size(), first() + WEEK));
        Rect inner = pages() ? new Rect(road.x() + ARROW, road.y(), road.width() - 2 * ARROW, road.height()) : road;
        boolean roomy = road.height() >= ROOMY_ROAD;
        boolean pills = road.height() >= PILL_ROAD;
        int above = roomy ? 38 : pills ? 27 : 14;
        int below = roomy ? 32 : road.height() >= AMOUNT_ROAD ? 14 : 3;

        int scale = Math.clamp(road.height() - above - below, LEAST_TILE, PRIZE);
        while (scale > LEAST_TILE && total(shown, scale) + shown.size() * LEAST_TILE_GAP > inner.width()) {
            scale--;
        }
        int largest = 0;
        for (Day day : shown) {
            largest = Math.max(largest, size(day, scale));
        }
        int extra = Math.max(0, road.height() - above - below - largest) / 2;
        int line = road.y() + extra + above + largest / 2;
        pillTop = road.y() + extra + (roomy ? 8 : 3);

        int space = inner.width() - total(shown, scale);
        int before = 0;
        List<Tile> placed = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            Day day = shown.get(i);
            int size = size(day, scale);
            int left = inner.x() + before + i * space / shown.size();
            before += size;
            int right = inner.x() + before + (i + 1) * space / shown.size();
            placed.add(new Tile(day, "Day " + day.number(), day.total() == null ? "" : day.total().number(),
                    new Rect(left + (right - left - size) / 2, line - size / 2, size, size), left, right));
        }
        tiles = List.copyOf(placed);
    }

    private int total(List<Day> shown, int scale) {
        int total = 0;
        for (Day day : shown) {
            total += size(day, scale);
        }
        return total;
    }

    private int size(Day day, int scale) {
        return day.milestone() ? scale : scale * (isToday(day) ? TODAY : ORDINARY) / PRIZE;
    }

    private boolean isToday(Day day) {
        return board != null && day.number() == board.today();
    }

    /** Whether midnight changes what the server said about this day: the open one, or the one after a collected day. */
    private boolean expires(Day day) {
        return board != null && day.number() == (board.state() == State.DONE ? board.today() + 1 : board.today());
    }

    private Rect arrow(boolean left) {
        int height = Math.min(40, road.height() - 4);
        return new Rect(left ? road.x() + 2 : road.right() - ARROW, road.y() + (road.height() - height) / 2, ARROW - 2, height);
    }

    private List<String> describeArrow(int arrow) {
        String name = arrow == EARLIER ? "Earlier days" : "Later days";
        if (!pages()) {
            return List.of(name);
        }
        int start = turned(arrow);
        return List.of(name, "Day " + board.days().get(start).number() + " to " + board.days().get(start + WEEK - 1).number());
    }

    private List<String> describeAction(DailyCalendar shown) {
        List<String> lines = new ArrayList<>();
        boolean late = late();
        List<String> heading = late ? words.late() : words.heading();
        if (!heading.isEmpty()) {
            lines.add(heading.getFirst());
        }
        if (shown.state() == State.DONE) {
            List<String> label = waitLabel(shown);
            String value = waitValue().getFirst();
            lines.add(label.isEmpty() ? value : late ? label.getFirst() + ". " + value : label.getFirst() + " " + value);
        } else {
            lines.add((late ? words.lateButton() : words.button()).getFirst());
        }
        if (shown.state() == State.READY && shown.mayPayNothing()) {
            lines.add(LIMIT.getFirst());
            lines.add(USED_UP.getFirst());
        }
        return List.copyOf(lines);
    }

    private List<String> describeStreak(DailyCalendar.Streak streak) {
        List<String> lines = new ArrayList<>();
        lines.add("Daily reward streak");
        boolean late = late();
        if (!late && !streak.current().isEmpty()) {
            lines.add(streak.current() + " " + caption.getFirst());
        }
        if (!streak.best().isEmpty()) {
            lines.add("Best: " + streak.best());
        }
        if (late) {
            lines.add(Words.NEW_DAY.getFirst());
        } else if (!rule.texts().isEmpty()) {
            lines.add(rule.texts().getFirst());
        }
        return List.copyOf(lines);
    }

    private List<String> describeDay(Tile tile) {
        Day day = tile.day();
        List<String> lines = new ArrayList<>();
        boolean late = late();
        lines.add(tile.name() + (isToday(day) && !late ? ", today" : ""));
        if (late && expires(day)) {
            lines.add(Words.NEW_DAY.getFirst());
            lines.add(day.status() == Status.READY ? Words.COLLECT.getFirst() : REOPEN.getFirst());
        } else {
            if (day.total() != null) {
                lines.add(day.total().text());
            }
            if (day.milestone()) {
                lines.add("Big reward");
            }
            lines.add(switch (day.status()) {
                case CLAIMED -> "Collected";
                case READY -> "Ready to collect";
                case TOMORROW -> "Tomorrow";
                case UPCOMING -> "Later";
            });
        }
        if (day.status() == Status.READY && board != null && board.mayPayNothing()) {
            lines.add(LIMIT.getFirst());
            lines.add(USED_UP.getFirst());
        }
        return List.copyOf(lines);
    }

    private static Cell cell(int slot, Rect area) {
        return new Cell(slot, area.x(), area.y(), area.width(), area.height());
    }

    private static Rect inset(Rect r, int by) {
        return new Rect(r.x() + by, r.y() + by, r.width() - 2 * by, r.height() - 2 * by);
    }

    private final class Painter {
        private final GuiGraphics g;
        private final Font font;
        private final DailyCalendar shown;
        private final int pointed;
        private final boolean late = late();

        Painter(GuiGraphics g, Font font, DailyCalendar shown, int pointed) {
            this.g = g;
            this.font = font;
            this.shown = shown;
            this.pointed = pointed;
        }

        void draw() {
            streak();
            side();
            ShopArt.panel(g, road, UiPalette.RAISED, 0);
            road();
            if (DailyCalendar.entry(read, DailyCalendar.BACK) != null) {
                ShopArt.button(g, font, back, Icon.BACK, List.of("Back"), Look.QUIET, pointed == DailyCalendar.BACK);
            }
        }

        private void streak() {
            int cx = flame.x() + flame.width() / 2;
            int cy = flame.y() + flame.height() * 56 / 100;
            int light = Math.min(Math.min(cx - hero.x(), cy - hero.y()), Math.min(hero.bottom() - cy, flame.height() * 62 / 100));
            ShopArt.glow(g, cx, cy, light, UiPalette.ORANGE);
            CounterArt.flame(g, flame);
            int left = flame.right() + flame.x() - hero.x();
            int room = side.x() - GAP - left;
            if (late || board == null || board.streak().current().isEmpty()) {
                title(left, room);
                return;
            }
            Lettering lettering = Lettering.in(hero.height());
            int y = hero.y() + Math.max(0, hero.height() - lettering.height()) / 4;
            number(board.streak().current(), left, y, room, lettering.number);
            y += GLYPH * lettering.number + lettering.afterNumber;
            caption(left, y, room, lettering.caption);
            y += GLYPH * lettering.caption + lettering.afterCaption;
            rule(left, y, room);
        }

        private void title(int left, int room) {
            for (int scale : TITLE_SCALES) {
                String text = ShopArt.fitting(font, TITLES, room / scale);
                if (!text.isEmpty() && GLYPH * scale <= hero.height()) {
                    ShopArt.text(g, font, text, left, hero.y() + (hero.height() - GLYPH * scale) / 2, scale, UiPalette.TEXT);
                    return;
                }
            }
        }

        private void number(String value, int left, int top, int room, int largest) {
            int scale = largest;
            while (scale > 1 && font.width(value) * scale > room) {
                scale--;
            }
            int y = top + GLYPH * (largest - scale);
            int depth = Math.max(1, scale / 2);
            unshaded(value, left + depth, y + depth, scale, UiPalette.BORDER);
            unshaded(value, left, y, scale, UiPalette.TEXT);
        }

        // The shadow of the font is one pixel of the letters, which is too little for a number this large.
        private void unshaded(String value, int x, int y, int scale, int color) {
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(scale, scale, 1);
            g.drawString(font, value, 0, 0, color, false);
            g.pose().popPose();
        }

        private void caption(int left, int y, int room, int largest) {
            for (int scale = largest; scale > 0; scale--) {
                String text = ShopArt.fitting(font, caption, room / scale);
                if (!text.isEmpty()) {
                    ShopArt.text(g, font, text, left, y + GLYPH * (largest - scale) / 2, scale, UiPalette.TEXT);
                    return;
                }
            }
        }

        private void rule(int left, int y, int room) {
            if (rule.texts().isEmpty()) {
                return;
            }
            int color = rule.color() == UiPalette.CYAN ? UiPalette.MUTED : rule.color();
            String text = ShopArt.fitting(font, rule.texts(), room - SHIELD_WIDTH);
            if (!text.isEmpty()) {
                shield(left, y, rule.color());
                text(text, left + SHIELD_WIDTH, y, color);
                return;
            }
            String bare = ShopArt.fitting(font, rule.texts(), room);
            text(bare.isEmpty() ? cut(rule.texts().getLast(), room) : bare, left, y, color);
        }

        private String cut(String value, int room) {
            int left = room - font.width("...");
            return left <= 0 ? "" : font.plainSubstrByWidth(value, left) + "...";
        }

        @SuppressWarnings("deprecation")
        private void shield(int x, int y, int color) {
            g.drawManaged(() -> {
                for (Rect part : SHIELD) {
                    g.fill(x + part.x(), y + part.y(), x + part.right(), y + part.bottom(), color);
                }
            });
        }

        private void side() {
            heading(late ? words.late() : words.heading());
            switch (shown.state()) {
                case READY -> {
                    boolean hovered = pointed == DailyCalendar.ACTION;
                    ShopArt.button(g, font, action, null, late ? words.lateButton() : words.button(), Look.GOLD, hovered);
                    g.fill(action.x() + 1, action.bottom() - 2, action.right() - 1, action.bottom(), GOLD_EDGE);
                }
                case FAILED -> ShopArt.button(g, font, action, null, words.button(), Look.OUTLINED, pointed == DailyCalendar.ACTION);
                case LOADING, CLAIMING, UNAVAILABLE -> ShopArt.button(g, font, action, null, words.button(), Look.OFF, false);
                case DONE -> waiting();
            }
            if (warnings > 0) {
                text(ShopArt.fitting(font, LIMIT, side.width()), side.x(), action.bottom() + 4, UiPalette.RED);
            }
            if (warnings > 1) {
                text(ShopArt.fitting(font, USED_UP, side.width()), side.x(), action.bottom() + 4 + LINE, UiPalette.MUTED);
            }
        }

        private void heading(List<String> texts) {
            int y = action.y() - (hero.height() >= 100 ? 8 : 3) - GLYPH;
            switch (shown.state()) {
                case DONE -> {
                    ShopArt.icon(g, Icon.CHECK, side.x(), y + 1, 1, UiPalette.GREEN);
                    int left = Icon.CHECK.width() + 5;
                    text(ShopArt.fitting(font, texts, side.width() - left), side.x() + left, y, UiPalette.GREEN);
                }
                case FAILED, UNAVAILABLE -> text(ShopArt.fitting(font, texts, side.width()), side.x(), y, UiPalette.RED);
                case READY, LOADING, CLAIMING -> text(ShopArt.fitting(font, texts, side.width()), side.x(), y, UiPalette.TEXT);
            }
        }

        private void waiting() {
            ShopArt.panel(g, action, UiPalette.RAISED, 0);
            boolean large = action.height() >= LARGE_PANEL;
            int iconScale = large ? 2 : 1;
            int pad = large ? 14 : 5;
            int icon = Icon.CLOCK.height() * iconScale;
            ShopArt.icon(g, Icon.CLOCK, action.x() + pad, action.y() + (action.height() - icon) / 2, iconScale, UiPalette.MUTED);
            int left = action.x() + pad + icon + (large ? 12 : 5);
            int room = action.right() - 3 - left;
            String label = ShopArt.fitting(font, waitLabel(shown), room);
            List<String> values = waitValue();
            int scale = large && font.width(values.getFirst()) * 2 <= room ? 2 : 1;
            int gap = label.isEmpty() ? 0 : large ? 6 : 1;
            int block = (label.isEmpty() ? 0 : GLYPH + gap) + GLYPH * scale;
            int y = action.y() + (action.height() - block) / 2;
            if (!label.isEmpty()) {
                text(label, left, y, UiPalette.MUTED);
                y += GLYPH + gap;
            }
            ShopArt.text(g, font, ShopArt.fitting(font, values, room / scale), left, y, scale, UiPalette.TEXT);
        }

        private void road() {
            if (tiles.isEmpty()) {
                return;
            }
            dashes();
            for (Tile tile : tiles) {
                boolean light = tile.day().milestone() || isToday(tile.day()) && !claimed(tile);
                if (light && !stale(tile.day())) {
                    Rect box = tile.box();
                    int cy = box.y() + box.height() / 2;
                    int radius = Math.min(Math.min(tile.center() - road.x(), road.right() - tile.center()),
                            Math.min(cy - road.y(), road.bottom() - cy));
                    ShopArt.glow(g, tile.center(), cy, Math.min(radius, box.width() * 72 / 100), UiPalette.GOLD);
                }
            }
            for (Tile tile : tiles) {
                tile(tile);
            }
            if (shown.state().settled() && pages()) {
                if (first() > 0) {
                    CounterArt.arrow(g, inset(arrow(true), 1), pointed == EARLIER ? UiPalette.CYAN : UiPalette.MUTED, true);
                }
                if (first() < lastFirst()) {
                    CounterArt.arrow(g, inset(arrow(false), 1), pointed == LATER ? UiPalette.CYAN : UiPalette.MUTED, false);
                }
            }
        }

        @SuppressWarnings("deprecation")
        private void dashes() {
            int y = tiles.getFirst().box().y() + tiles.getFirst().box().height() / 2;
            int thick = road.height() >= ROOMY_ROAD ? 6 : 3;
            g.drawManaged(() -> {
                for (int i = 1; i <= tiles.size(); i++) {
                    Tile next = i < tiles.size() ? tiles.get(i) : null;
                    if (next == null && pages()) {
                        return;
                    }
                    int start = tiles.get(i - 1).box().right() + 1;
                    int end = next == null ? road.right() - 3 : next.box().x() - 1;
                    int color = next == null ? UiPalette.BORDER : claimed(next) ? UiPalette.GREEN
                            : isToday(next.day()) && !late ? UiPalette.GOLD : UiPalette.BORDER;
                    for (int x = start; x < end; x += DASH) {
                        g.fill(x, y - thick / 2, Math.min(x + DASH - 1, end), y - thick / 2 + thick, color);
                    }
                }
            });
        }

        private void tile(Tile tile) {
            Day day = tile.day();
            Rect box = tile.box();
            boolean today = isToday(day);
            boolean done = claimed(tile);
            boolean stale = stale(day);
            boolean named = today && !late;
            boolean gold = !stale && (today || day.milestone());
            boolean hovered = pointed == day.slot() && pressable(day.slot());
            int fill = done ? DONE_FILL : gold ? GOLD_FILL : UiPalette.BACKDROP;
            int edge = done ? UiPalette.GREEN : gold ? UiPalette.GOLD : UiPalette.BORDER;
            ShopArt.panel(g, box, fill, hovered ? UiPalette.TEXT : edge);
            if (gold && !done) {
                ShopArt.panel(g, inset(box, 1), 0, edge);
            }
            picture(day, box, fill, done && !today ? CLAIMED_SHADE : done || gold ? 0 : LATER_SHADE);
            if (done) {
                badge(box);
            }
            boolean roomy = road.height() >= ROOMY_ROAD;
            if (gold && (named || day.milestone()) && road.height() >= PILL_ROAD) {
                pill(tile, named ? TODAY_PILL : PRIZE_PILL, done ? UiPalette.GREEN : UiPalette.GOLD, roomy ? 13 : 11);
            }
            name(tile, box.y() - (roomy ? 12 : 11), named, gold ? UiPalette.TEXT : UiPalette.MUTED);
            if (!stale && road.height() >= AMOUNT_ROAD) {
                amount(tile, box.bottom() + (roomy ? 8 : 3), !roomy ? 1 : day.milestone() ? 2 : today ? 1.5F : 1,
                        !done || today ? UiPalette.GOLD : UiPalette.MUTED);
            }
        }

        private void picture(Day day, Rect box, int fill, int shade) {
            Rect place = inset(box, Math.max(2, box.width() / (day.milestone() ? 14 : 8)));
            if (day.milestone()) {
                CounterArt.chest(g, place, true);
            } else if (day.coins() > 0) {
                CounterArt.coins(g, place, day.coins());
            }
            if (shade > 0) {
                g.fill(place.x(), place.y(), place.right(), place.bottom(), MenuPainter.alpha(fill, shade));
            }
        }

        private void badge(Rect box) {
            boolean large = box.width() >= BADGE_FROM;
            Rect badge = large ? new Rect(box.right() - 11, box.bottom() - 10, 15, 13)
                    : new Rect(box.right() - 10, box.bottom() - 8, 10, 8);
            ShopArt.panel(g, badge, UiPalette.GREEN, 0);
            ShopArt.icon(g, Icon.CHECK, badge.x() + (large ? 3 : 1), badge.y() + (large ? 3 : 1), 1, UiPalette.BACKDROP);
        }

        private void pill(Tile tile, List<String> texts, int color, int height) {
            String text = ShopArt.fitting(font, texts, tile.room() - 10);
            if (!text.isEmpty()) {
                int width = font.width(text) + 10;
                Rect pill = new Rect(tile.center() - width / 2, pillTop, width, height);
                ShopArt.panel(g, pill, color, 0);
                text(text, pill.x() + 5, pillTop + (height - 7) / 2, UiPalette.BACKDROP);
            }
        }

        // Without room for the mark above it, the name itself says which day is today.
        private void name(Tile tile, int y, boolean today, int color) {
            String text = tile.name();
            if (today && road.height() < PILL_ROAD && font.width("Today") <= tile.room()) {
                text = "Today";
            } else if (font.width(text) > tile.room()) {
                text = text.substring("Day ".length());
            }
            if (font.width(text) <= tile.room()) {
                text(text, tile.center() - font.width(text) / 2, y, color);
            }
        }

        private void amount(Tile tile, int y, float largest, int color) {
            if (tile.number().isEmpty()) {
                return;
            }
            int width = ShopArt.chipWidth(font, Icon.COIN, tile.number());
            for (float scale : AMOUNT_SCALES) {
                if (scale <= largest && width * scale <= tile.room()) {
                    g.pose().pushPose();
                    g.pose().translate(tile.center() - (int) (width * scale / 2), y, 0);
                    g.pose().scale(scale, scale, 1);
                    ShopArt.chip(g, font, Icon.COIN, tile.number(), 0, 0, color);
                    g.pose().popPose();
                    return;
                }
            }
            int bare = font.width(tile.number());
            if (bare <= tile.room()) {
                text(tile.number(), tile.center() - bare / 2, y, color);
            }
        }

        private boolean stale(Day day) {
            return late && expires(day);
        }

        private boolean claimed(Tile tile) {
            return tile.day().status() == Status.CLAIMED;
        }

        private void text(String value, int x, int y, int color) {
            if (!value.isEmpty()) {
                ShopArt.text(g, font, value, x, y, 1, color);
            }
        }
    }
}
