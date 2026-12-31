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
    private static final int NONE = -1;
    private static final int WEEK = 7;
    private static final long MINUTE = 60_000;
    private static final long DOUBLE_CLICK = 250;
    private static final int HOUR = 60;
    private static final int DAY = 24 * HOUR;

    private static final int GLYPH = 8;
    private static final int ROOMY_HERO = 100;
    private static final int MOST_ROAD = 164;
    private static final int TEXTURE = 16;
    private static final int MOST_FIRE_SCALE = 6;
    private static final int OVER_ITEM_Z = 200;
    private static final int ROOMY_ROAD = 120;
    private static final int PILL_ROAD = 65;
    private static final int AMOUNT_ROAD = 42;
    private static final int LEAST_TILE = 12;
    private static final int LEAST_TILE_GAP = 8;
    // The sizes of the sketch: a day with a bonus, today and any other day.
    private static final int PRIZE = 84;
    private static final int TODAY = 62;
    private static final int ORDINARY = 46;
    private static final int BADGE_FROM = 40;
    private static final int DASH = 6;

    private static final String STREAK_LOST = "Streak lost, your next claim starts at day 1";
    private static final int CLAIMED_SHADE = 0x73;
    private static final int LATER_SHADE = 0x4D;
    private static final List<Ui.Type> AMOUNT_SIZES = List.of(Ui.Type.TITLE, Ui.Type.HEADING, Ui.Type.BODY);
    private static final List<Rect> SHIELD = List.of(new Rect(0, 0, 4, 1), new Rect(5, 0, 4, 1), new Rect(4, 1, 1, 1),
            new Rect(0, 1, 1, 3), new Rect(8, 1, 1, 3), new Rect(1, 4, 1, 1), new Rect(7, 4, 1, 1),
            new Rect(2, 5, 1, 1), new Rect(6, 5, 1, 1), new Rect(3, 6, 3, 1));
    private static final int SHIELD_WIDTH = 13;

    /** How large the streak is written, from roomy to tight. */
    private enum Lettering {
        LARGE(4, Ui.Type.TITLE), MEDIUM(4, Ui.Type.BODY), SMALL(3, Ui.Type.BODY);

        private final int number;
        private final Ui.Type caption;

        Lettering(int number, Ui.Type caption) {
            this.number = number;
            this.caption = caption;
        }

        private int height() {
            return GLYPH * number + caption.height() + GLYPH + 2 * Ui.SMALL;
        }

        private static Lettering in(int height) {
            for (Lettering lettering : values()) {
                if (lettering.height() <= height) {
                    return lettering;
                }
            }
            return SMALL;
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
                case STREAK_LOST -> new Rule(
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
                     STREAK_LOST, "Missing a day resets your streak" ->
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
                    : List.of("Collect " + Ui.units(Icon.COIN, reward.text()), "Collect " + reward.number(), "Collect");
        }
    }

    private record Tile(Day day, String name, Rect box, int left, int right) {
        int center() {
            return box.x() + box.width() / 2;
        }

        int room() {
            return right - left - 2;
        }
    }

    /** How the amounts below the days are written, the fullest first. */
    private enum Wording {
        COIN_AND_UNIT(true, true), UNIT(false, true), COIN(true, false), NUMBER(false, false);

        private final boolean coin;
        private final boolean unit;

        Wording(boolean coin, boolean unit) {
            this.coin = coin;
            this.unit = unit;
        }

        private String of(Money money) {
            return unit ? Ui.units(Icon.COIN, money.text()) : money.number();
        }
    }

    private record Amount(Tile tile, String value, boolean coin, float scale, int left, int right) {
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
    private final Runnable collected;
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
    /** The page the player turned to, or -1 to follow today. */
    private int turned = NONE;

    private MenuLayout layout = EMPTY;
    private Rect hero = NOWHERE;
    private Rect fire = NOWHERE;
    private Rect side = NOWHERE;
    private Rect action = NOWHERE;
    private Rect road = NOWHERE;
    private Rect back = NOWHERE;
    private List<Tile> tiles = List.of();
    private int pillTop;
    private int warnings;

    DailyView() {
        this(InstantSource.system(), ClientUi::requestHeader);
    }

    DailyView(InstantSource clock, Runnable collected) {
        this.clock = clock;
        this.collected = collected;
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
        // Another page than the last answer means that the player turned it; the host resets the view for that too.
        if (page != layout.page()) {
            turned = page;
        }
        PageFrame frame = PageFrame.of(area);
        place(frame);
        List<Cell> cells = new ArrayList<>();
        cells.add(cell(DailyCalendar.ACTION, action));
        if (calendar.state().settled()) {
            tiles.forEach(tile -> cells.add(cell(tile.day().slot(), tile.box())));
            if (DailyCalendar.entry(read, DailyCalendar.STREAK) != null) {
                cells.add(cell(DailyCalendar.STREAK, new Rect(hero.x(), hero.y(), side.x() - Ui.NORMAL - hero.x(), hero.height())));
            }
        }
        if (DailyCalendar.entry(read, DailyCalendar.BACK) != null) {
            cells.add(cell(DailyCalendar.BACK, back));
        }
        boolean paged = calendar.state().settled() && pages() > 1;
        layout = paged ? new MenuLayout(cells, page(), pages(), frame.pager()) : new MenuLayout(cells, 0, 1, null);
        return layout;
    }

    @Override
    @Nullable
    public Rect searchFrame() {
        return null;
    }

    @Override
    public int press(int slot, int button, boolean shift) {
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

    // The host also calls this when the server answers, so the days that wait for a claim stay.
    @Override
    public void reset() {
        turned = NONE;
    }

    @Override
    public List<String> describe(int id, IntFunction<ItemStack> stacks) {
        if (calendar == null) {
            return List.of();
        }
        return switch (id) {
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
            // The server credits the coins before it sends the collected day, so the balance can be asked for now.
            if (board != null && board.state() == State.READY && calendar.state() == State.DONE) {
                collected.run();
            }
            board = calendar;
            rule = Rule.of(calendar.streak());
            caption = Rule.caption(calendar.streak());
            opensAt = calendar.opening().millis(clock.millis());
        } else if (!calendar.state().waiting()) {
            board = null;
        }
    }

    private boolean lost() {
        return board != null && board.streak().rule().equals(STREAK_LOST);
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

    private int pages() {
        return board == null ? 1 : Math.max(1, Math.ceilDiv(board.days().size(), WEEK));
    }

    private int page() {
        return turned >= 0 && turned < pages() ? turned : board == null ? 0 : Math.max(0, board.index(board.today())) / WEEK;
    }

    // The last week is filled up with the days before it, so a cycle of 30 days does not end with two.
    private int first() {
        return board == null ? 0 : Math.min(page() * WEEK, Math.max(0, board.days().size() - WEEK));
    }

    private void place(PageFrame frame) {
        Rect area = frame.body();
        back = frame.back();
        int roadHeight = Math.min(MOST_ROAD, (area.height() - Ui.NORMAL) * 52 / 100);
        road = new Rect(area.x(), area.bottom() - roadHeight, area.width(), roadHeight);
        hero = new Rect(area.x(), area.y(), area.width(), road.y() - Ui.NORMAL - area.y());

        int pad = Math.min(20, area.width() / 32);
        int texture = TEXTURE * Math.clamp((hero.height() - 4) / TEXTURE, 1, MOST_FIRE_SCALE);
        fire = new Rect(hero.x() + pad, hero.y() + (hero.height() - texture) / 4, texture, texture);
        int sideWidth = Math.clamp(area.width() * 36L / 100, 100, 232);
        side = new Rect(hero.right() - sideWidth, hero.y(), sideWidth, hero.height());

        int button = frame.size().main;
        int room = hero.height() - GLYPH - headingGap() - button - Ui.SMALL;
        warnings = calendar.state() == State.READY && calendar.mayPayNothing() ? Math.clamp(room / Ui.LINE, 0, 2) : 0;
        int block = GLYPH + headingGap() + button + (warnings > 0 ? Ui.SMALL + warnings * Ui.LINE : 0);
        int top = side.y() + Math.max(0, side.height() - block) / 3;
        action = new Rect(side.x(), top + GLYPH + headingGap(), side.width(), button);
        placeTiles();
    }

    private int headingGap() {
        return hero.height() >= ROOMY_HERO ? Ui.NORMAL : Ui.SMALL;
    }

    private void placeTiles() {
        tiles = List.of();
        if (board == null) {
            return;
        }
        List<Day> shown = board.days().subList(first(), Math.min(board.days().size(), first() + WEEK));
        boolean roomy = road.height() >= ROOMY_ROAD;
        boolean pills = road.height() >= PILL_ROAD;
        int above = roomy ? 38 : pills ? 27 : 14;
        int below = roomy ? 32 : road.height() >= AMOUNT_ROAD ? 14 : 3;

        int scale = Math.clamp(road.height() - above - below, LEAST_TILE, PRIZE);
        while (scale > LEAST_TILE && total(shown, scale) + shown.size() * LEAST_TILE_GAP > road.width()) {
            scale--;
        }
        int largest = 0;
        for (Day day : shown) {
            largest = Math.max(largest, size(day, scale));
        }
        int extra = Math.max(0, road.height() - above - below - largest) / 2;
        int line = road.y() + extra + above + largest / 2;
        pillTop = road.y() + extra + (roomy ? 8 : 3);

        int space = road.width() - total(shown, scale);
        int before = 0;
        List<Tile> placed = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            Day day = shown.get(i);
            int size = size(day, scale);
            int left = road.x() + before + i * space / shown.size();
            before += size;
            int right = road.x() + before + (i + 1) * space / shown.size();
            placed.add(new Tile(day, "Day " + day.number(), new Rect(left + (right - left - size) / 2, line - size / 2, size, size), left, right));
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
            Ui.card(g, road, Ui.State.PLAIN, false);
            road();
            if (DailyCalendar.entry(read, DailyCalendar.BACK) != null) {
                Ui.back(g, font, back, pointed == DailyCalendar.BACK);
            }
        }

        private void streak() {
            fire();
            int left = fire.right() + fire.x() - hero.x();
            int room = side.x() - Ui.NORMAL - left;
            if (late || board == null || board.streak().current().isEmpty()) {
                Ui.text(g, font, Ui.fitting(font, TITLES, room), new Rect(left, hero.y(), room, hero.height()), Ui.Type.HERO, Ui.Align.LEFT,
                        UiPalette.TEXT);
                return;
            }
            Lettering lettering = Lettering.in(hero.height());
            int y = hero.y() + Math.max(0, hero.height() - lettering.height()) / 4;
            String count = board.streak().current();
            float scale = Math.max(1, ShopArt.scaleFor(font, count, room, lettering.number, 3, 2, 1));
            ShopArt.text(g, font, count, left, y + (int) (GLYPH * (lettering.number - scale)), scale, UiPalette.TEXT);
            y += GLYPH * lettering.number + Ui.SMALL;
            Ui.text(g, font, Ui.fitting(font, caption, room), new Rect(left, y, room, lettering.caption.height()), lettering.caption, Ui.Align.LEFT,
                    UiPalette.TEXT);
            rule(left, y + lettering.caption.height() + Ui.SMALL, room);
        }

        private void fire() {
            if (lost()) {
                GameArt.campfire(g, fire);
                return;
            }
            int cx = fire.x() + fire.width() / 2;
            int cy = fire.y() + fire.height() * 6 / 10;
            ShopArt.glow(g, cx, cy, Math.min(cx - hero.x(), Math.min(cy - hero.y(), hero.bottom() - cy)), UiPalette.ORANGE);
            GameArt.fire(g, fire);
        }

        private void rule(int left, int y, int room) {
            if (rule.texts().isEmpty()) {
                return;
            }
            int color = rule.color() == UiPalette.CYAN ? UiPalette.MUTED : rule.color();
            String text = Ui.fitting(font, rule.texts(), room - SHIELD_WIDTH);
            if (!text.isEmpty()) {
                shield(left, y, rule.color());
                ShopArt.text(g, font, text, left + SHIELD_WIDTH, y, 1, color);
                return;
            }
            String bare = Ui.fitting(font, rule.texts(), room);
            ShopArt.text(g, font, bare.isEmpty() ? Ui.fit(font, rule.texts().getLast(), room) : bare, left, y, 1, color);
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
                case READY -> Ui.button(g, font, action, null, late ? words.lateButton() : words.button(), Look.GOLD,
                        pointed == DailyCalendar.ACTION);
                case FAILED -> Ui.button(g, font, action, null, words.button(), Look.PRIMARY, pointed == DailyCalendar.ACTION);
                case LOADING, CLAIMING, UNAVAILABLE -> Ui.button(g, font, action, null, words.button(), Look.OFF, false);
                case DONE -> waiting();
            }
            if (warnings > 0) {
                ShopArt.text(g, font, Ui.fitting(font, LIMIT, side.width()), side.x(), action.bottom() + Ui.SMALL, 1, UiPalette.RED);
            }
            if (warnings > 1) {
                ShopArt.text(g, font, Ui.fitting(font, USED_UP, side.width()), side.x(), action.bottom() + Ui.SMALL + Ui.LINE, 1, UiPalette.TEXT);
            }
        }

        private void heading(List<String> texts) {
            int y = action.y() - headingGap() - GLYPH;
            boolean done = shown.state() == State.DONE;
            int left = done ? Icon.CHECK.width() + Ui.SMALL : 0;
            if (done) {
                ShopArt.icon(g, Icon.CHECK, side.x(), y + 1, 1, UiPalette.GREEN);
            }
            ShopArt.text(g, font, Ui.fitting(font, texts, side.width() - left), side.x() + left, y, 1, switch (shown.state()) {
                case DONE -> UiPalette.GREEN;
                case FAILED, UNAVAILABLE -> UiPalette.RED;
                case READY, LOADING, CLAIMING -> UiPalette.TEXT;
            });
        }

        private void waiting() {
            Ui.card(g, action, Ui.State.PLAIN, false);
            boolean large = action.height() >= Ui.Button.LARGE.height;
            int pad = large ? Ui.NORMAL : Ui.SMALL;
            int icon = Icon.CLOCK.height() * (large ? 2 : 1);
            ShopArt.icon(g, Icon.CLOCK, action.x() + pad, action.y() + (action.height() - icon) / 2, large ? 2 : 1, UiPalette.MUTED);
            int left = action.x() + pad + icon + pad;
            int room = action.right() - Ui.TIGHT - left;
            String label = Ui.fitting(font, waitLabel(shown), room);
            List<String> values = waitValue();
            int scale = large && font.width(values.getFirst()) * 2 <= room ? 2 : 1;
            int gap = label.isEmpty() ? 0 : large ? Ui.TIGHT : 1;
            int block = (label.isEmpty() ? 0 : GLYPH + gap) + GLYPH * scale;
            int y = action.y() + (action.height() - block) / 2;
            if (!label.isEmpty()) {
                ShopArt.text(g, font, label, left, y, 1, UiPalette.MUTED);
                y += GLYPH + gap;
            }
            ShopArt.text(g, font, Ui.fitting(font, values, room / scale), left, y, scale, UiPalette.TEXT);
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
            if (road.height() >= AMOUNT_ROAD) {
                for (Amount amount : amounts()) {
                    amount(amount);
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
            Ui.State state = done ? Ui.State.DONE : gold ? Ui.State.GOLD : Ui.State.FIELD;
            Ui.card(g, box, state, hovered);
            if (state == Ui.State.GOLD) {
                ShopArt.panel(g, inset(box, 1), 0, state.border);
            }
            picture(day, box, state.fill, done && !today ? CLAIMED_SHADE : today && !stale || day.milestone() ? 0 : LATER_SHADE);
            if (done) {
                badge(box);
            }
            boolean roomy = road.height() >= ROOMY_ROAD;
            if (gold && (named || day.milestone()) && road.height() >= PILL_ROAD) {
                pill(tile, named ? TODAY_PILL : PRIZE_PILL, done ? UiPalette.GREEN : UiPalette.GOLD, roomy ? 13 : 11);
            }
            name(tile, box.y() - (roomy ? 12 : 11), named, gold ? UiPalette.TEXT : UiPalette.MUTED);
        }

        private void picture(Day day, Rect box, int fill, int shade) {
            Rect place = inset(box, Math.max(2, box.width() / (day.milestone() ? 14 : 8)));
            if (day.milestone()) {
                GameArt.chest(g, place);
            } else if (day.coins() > 0) {
                CounterArt.coins(g, place, day.coins());
            }
            if (shade > 0) {
                g.fill(place.x(), place.y(), place.right(), place.bottom(), OVER_ITEM_Z, MenuPainter.alpha(fill, shade));
            }
        }

        private void badge(Rect box) {
            boolean large = box.width() >= BADGE_FROM;
            Rect badge = large ? new Rect(box.right() - 11, box.bottom() - 10, 15, 13)
                    : new Rect(box.right() - 10, box.bottom() - 8, 10, 8);
            g.pose().pushPose();
            g.pose().translate(0, 0, OVER_ITEM_Z);
            ShopArt.panel(g, badge, UiPalette.GREEN, 0);
            ShopArt.icon(g, Icon.CHECK, badge.x() + (large ? 3 : 1), badge.y() + (large ? 3 : 1), 1, UiPalette.BACKDROP);
            g.pose().popPose();
        }

        private void pill(Tile tile, List<String> texts, int color, int height) {
            String text = Ui.fitting(font, texts, tile.room() - 10);
            if (!text.isEmpty()) {
                int width = font.width(text) + 10;
                Rect pill = new Rect(tile.center() - width / 2, pillTop, width, height);
                ShopArt.panel(g, pill, color, 0);
                ShopArt.text(g, font, text, pill.x() + 5, pillTop + (height - 7) / 2, 1, UiPalette.BACKDROP);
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
                ShopArt.text(g, font, text, tile.center() - font.width(text) / 2, y, 1, color);
            }
        }

        /** All days in the fullest wording that fits the whole row; a smaller size goes before a shorter wording. */
        private List<Amount> amounts() {
            List<Tile> paid = tiles.stream().filter(tile -> !stale(tile.day()) && tile.day().total() != null).toList();
            for (Wording wording : Wording.values()) {
                for (Ui.Type largest : AMOUNT_SIZES) {
                    List<Amount> row = paid.stream().map(tile -> amount(tile, wording, largest)).toList();
                    if (apart(row)) {
                        return row;
                    }
                }
            }
            return paid.stream().map(tile -> amount(tile, Wording.NUMBER, Ui.Type.BODY))
                    .filter(amount -> amount.right() - amount.left() <= amount.tile().room()).toList();
        }

        private Amount amount(Tile tile, Wording wording, Ui.Type largest) {
            boolean roomy = road.height() >= ROOMY_ROAD;
            Ui.Type type = roomy && tile.day().milestone() ? Ui.Type.TITLE : roomy && isToday(tile.day()) ? Ui.Type.HEADING : Ui.Type.BODY;
            float scale = (float) Math.min(type.height(), largest.height()) / GLYPH;
            String value = wording.of(tile.day().total());
            float width = (wording.coin ? ShopArt.chipWidth(font, Icon.COIN, value) : font.width(value)) * scale;
            int left = tile.center() - (int) (width / 2);
            return new Amount(tile, value, wording.coin, scale, left, left + (int) Math.ceil(width));
        }

        /** An amount may be wider than its day, but stays on the road and clear of the other days and amounts. */
        private boolean apart(List<Amount> row) {
            for (int i = 0; i < row.size(); i++) {
                Amount amount = row.get(i);
                if (amount.left() < road.x() + Ui.TIGHT || amount.right() > road.right() - Ui.TIGHT
                        || i > 0 && amount.left() < row.get(i - 1).right() + Ui.SMALL) {
                    return false;
                }
                for (Tile other : tiles) {
                    if (other != amount.tile() && amount.left() < other.box().right() + Ui.SMALL
                            && amount.right() > other.box().x() - Ui.SMALL) {
                        return false;
                    }
                }
            }
            return true;
        }

        private void amount(Amount amount) {
            Tile tile = amount.tile();
            int color = !claimed(tile) || isToday(tile.day()) ? UiPalette.GOLD : UiPalette.MUTED;
            g.pose().pushPose();
            g.pose().translate(amount.left(), tile.box().bottom() + (road.height() >= ROOMY_ROAD ? 8 : 3), 0);
            g.pose().scale(amount.scale(), amount.scale(), 1);
            if (amount.coin()) {
                ShopArt.chip(g, font, Icon.COIN, amount.value(), 0, 0, color);
            } else {
                ShopArt.text(g, font, amount.value(), 0, 0, 1, color);
            }
            g.pose().popPose();
        }

        private boolean stale(Day day) {
            return late && expires(day);
        }

        private boolean claimed(Tile tile) {
            return tile.day().status() == Status.CLAIMED;
        }
    }
}
