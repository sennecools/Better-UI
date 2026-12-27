package com.senne.betterui;

import com.google.gson.JsonObject;
import com.senne.betterui.HubContent.Action;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

/** Draws Events: the running event with its podium, or the countdown to the next one with the last result. */
final class EventsView {
    static final int GAP = 10;
    static final int SIDE_BY_SIDE = 340;
    private static final int MAX_SIDE_WIDTH = 264;
    private static final int BIG_STAGE_WIDTH = 340;

    private static final int PAD = 8;
    private static final int SPACE = 4;
    private static final int LINE = 11;
    private static final int HEADING = 14;
    private static final int ROW = 12;
    private static final int BUTTON = 20;
    private static final int ICON = 16;
    private static final int BIG_HEADER = 32;
    private static final int TYPE_ROW = 20;
    private static final int KIND_LINE = 10;
    private static final int MIN_KIND_WIDTH = 200;
    private static final int STATUS = 13;
    private static final int PROGRESS_BAR = 6;
    private static final int MARK = 9;
    private static final String DONE = "✓";
    private static final String SEND = "Send";

    private static final int MIN_CLOCK = 31;
    private static final int CLOCK_CHROME = 19;
    private static final int MAX_DIGIT_SCALE = 14;
    private static final int URGENT_SECONDS = 30;
    private static final int LONGEST_CLOCK = 100 * 3_600;

    private static final int TOP_SIZE = 5;
    private static final int PODIUM_SIZE = 3;
    private static final int MIN_STEP_WIDTH = 60;
    private static final int MIN_CHART = 64;
    private static final int MAX_CHART = 162;
    private static final int MAX_RANK_SCALE = 5;
    private static final int[] STEP_PERCENT = {100, 70, 45};
    private static final int[] STEP_COLUMN = {1, 0, 2};
    private static final int MIN_INLINE_REWARD = 180;

    private static final int DIGIT_WIDTH = 3;
    private static final int DIGIT_HEIGHT = 5;
    private static final int[] DIGITS = {
        0b111_101_101_101_111, 0b010_110_010_010_111, 0b111_001_111_100_111, 0b111_001_111_001_111, 0b101_101_111_001_001,
        0b111_100_111_001_111, 0b111_100_111_101_111, 0b111_001_001_001_001, 0b111_101_111_101_111, 0b111_101_111_001_111};

    private final AnswerBox answer = new AnswerBox();

    /** What a stage that explains its event shows besides the task and the answer box. */
    private record Guide(boolean clock, boolean how, boolean reward) {
    }

    /** A part of the stage; its height includes the space below it. */
    private record Block(int height, Painter painter) {
    }

    private interface Painter {
        void draw(int x, int y);
    }

    private record Kind(String name, String about) {
    }

    /** The height each section needs at a given width; 0 leaves the section out. */
    record Needs(IntUnaryOperator stage, IntUnaryOperator podium, IntUnaryOperator types, IntUnaryOperator rewards) {
    }

    record Layout(Rect stage, Rect podium, Rect types, Rect rewards) {
        /** Fills the visible height; what does not fit beside the stage and podium moves below them. */
        static Layout of(int width, int height, Needs needs) {
            return of(width, height, needs, false);
        }

        /** Can keep the types under the stage when only the rewards have to move below. */
        static Layout of(int width, int height, Needs needs, boolean keepTypes) {
            if (width < SIDE_BY_SIDE) {
                return stacked(width, height, needs);
            }
            int side = Math.min(MAX_SIDE_WIDTH, width * 2 / 5);
            int main = width - GAP - side;
            int x = main + GAP;
            int stageNeed = needs.stage().applyAsInt(main);
            int podiumNeed = needs.podium().applyAsInt(side);
            int types = needs.types().applyAsInt(main);
            int rewards = needs.rewards().applyAsInt(side);
            int stageRoom = height - withGap(types);
            int podiumRoom = height - withGap(rewards);
            if (stageNeed <= stageRoom && podiumNeed <= podiumRoom) {
                return new Layout(new Rect(0, 0, main, stageRoom), new Rect(x, 0, side, podiumRoom),
                        new Rect(0, height - types, main, types), new Rect(x, height - rewards, side, rewards));
            }
            if (keepTypes && stageNeed <= stageRoom && podiumNeed <= height) {
                return new Layout(new Rect(0, 0, main, stageRoom), new Rect(x, 0, side, height),
                        new Rect(0, height - types, main, types), below(height, width, needs.rewards()));
            }
            int top = Math.max(height, Math.max(stageNeed, podiumNeed));
            Rect lowerTypes = below(top, width, needs.types());
            return new Layout(new Rect(0, 0, main, top), new Rect(x, 0, side, top),
                    lowerTypes, below(lowerTypes.bottom(), width, needs.rewards()));
        }

        private static Layout stacked(int width, int height, Needs needs) {
            int others = withGap(needs.podium().applyAsInt(width)) + withGap(needs.types().applyAsInt(width))
                    + withGap(needs.rewards().applyAsInt(width));
            Rect stage = new Rect(0, 0, width, Math.max(needs.stage().applyAsInt(width), height - others));
            Rect podium = below(stage.bottom(), width, needs.podium());
            Rect types = below(podium.bottom(), width, needs.types());
            return new Layout(stage, podium, types, below(types.bottom(), width, needs.rewards()));
        }

        private static Rect below(int bottom, int width, IntUnaryOperator need) {
            int height = need.applyAsInt(width);
            return new Rect(0, height > 0 ? bottom + GAP : bottom, width, height);
        }

        private static int withGap(int need) {
            return need > 0 ? need + GAP : 0;
        }

        int height() {
            return Math.max(podium.bottom(), Math.max(types.bottom(), rewards.bottom()));
        }
    }

    /** Draws the page in content coordinates and returns the content height. */
    int draw(BetterUiScreen s, JsonObject root, int width, int height) {
        JsonObject events = HubData.section(root, "events");
        answer.sync(s, events);
        if (events == null) {
            s.card(0, 0, width, height);
            centered(s, "Not available on this server", PAD, (height - LINE) / 2, width - 2 * PAD, UiPalette.MUTED);
            return height;
        }
        List<JsonObject> standings = standings(events);
        List<Kind> types = types(events);
        List<JsonObject> rewards = HubData.objects(events, "rewards");
        boolean guided = guided(events);
        Layout layout = Layout.of(width, height, new Needs(
                w -> guided ? guideHeight(s, events, w, guide(s, events, w, height)) : stageHeight(s, events, w),
                w -> podiumHeight(s, events, standings.size(), w), w -> typesHeight(s, types, w), w -> rewardsHeight(s, rewards, w)),
                explained(types));
        if (guided) {
            guidedStage(s, events, layout.stage());
        } else {
            stage(s, events, layout.stage());
        }
        podium(s, events, standings, layout.podium());
        types(s, types, layout.types());
        rewards(s, rewards, layout.rewards());
        return layout.height();
    }

    void leave() {
        answer.close();
    }

    boolean keyPressed(BetterUiScreen s, int key, int scanCode, int modifiers) {
        return answer.keyPressed(s, key, scanCode, modifiers);
    }

    boolean charTyped(char character, int modifiers) {
        return answer.charTyped(character, modifiers);
    }

    /** Takes a click in content coordinates. */
    boolean click(BetterUiScreen s, double x, double y) {
        return answer.click(s, x, y);
    }

    static boolean live(JsonObject events) {
        return !HubData.string(events, "title").isEmpty();
    }

    // Only newer servers explain the event, so without a task the page stays as those servers expect it.
    static boolean guided(JsonObject events) {
        return live(events) && !HubData.string(events, "task").isEmpty();
    }

    private static boolean quiz(JsonObject events) {
        return HubData.string(events, "goalUnit").equals("answer");
    }

    private static boolean reached(JsonObject events) {
        return HubData.string(events, "reached").equals("true");
    }

    // Older servers do not report which events take items, so they keep the button.
    static boolean canSubmit(JsonObject events) {
        return live(events) && (!events.has("canSubmit") || HubData.string(events, "canSubmit").equals("true"));
    }

    static List<Action> actions(BetterUiScreen s, JsonObject events) {
        List<Action> actions = new ArrayList<>();
        if (canSubmit(events)) {
            actions.add(new Action("Submit items", true, () -> s.action("event_submit", "")));
        }
        String state = switch (HubData.string(events, "bossbar")) {
            case "true" -> " [ON]";
            case "false" -> " [OFF]";
            default -> "";
        };
        actions.add(new Action("BossBar" + state, true, () -> s.action("event_toggle_bossbar", "")));
        return actions;
    }

    static List<JsonObject> standings(JsonObject events) {
        List<JsonObject> rows = HubData.objects(events, live(events) ? "top" : "lastTop");
        return rows.subList(0, Math.min(TOP_SIZE, rows.size()));
    }

    static String emptyPodium(JsonObject events) {
        return live(events) ? quiz(events) ? "Nobody yet" : "No scores yet" : HubData.string(events, "lastTitle").isEmpty() ? "No results yet" : "Nobody scored";
    }

    private static List<Kind> types(JsonObject events) {
        // The running event replaces the preview of what could come next.
        return live(events) ? List.of() : HubData.objects(events, "types").stream()
                .map(type -> new Kind(HubData.string(type, "name"), HubData.string(type, "about")))
                .filter(kind -> !kind.name().isEmpty()).toList();
    }

    /** Hours only when needed; empty when the time is too long for a clock. */
    static String clock(double value) {
        double rounded = Math.max(0, Math.ceil(value));
        if (rounded >= LONGEST_CLOCK) {
            return "";
        }
        int seconds = (int) rounded;
        return seconds >= 3_600
                ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3_600, seconds % 3_600 / 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    static String icon(String event) {
        return switch (event) {
            case "Scavenger Hunt" -> "minecraft:spyglass";
            case "Fishing Derby" -> "minecraft:fishing_rod";
            case "Trivia" -> "minecraft:book";
            case "Word Scramble" -> "minecraft:name_tag";
            case "Variety Mob Bounty" -> "minecraft:iron_sword";
            case "Precision Craft" -> "minecraft:crafting_table";
            case "Type Catch Contest" -> "cobblemon:poke_ball";
            case "Battle Blitz" -> "cobblemon:great_ball";
            case "Apricorn Harvest" -> "cobblemon:red_apricorn";
            default -> "minecraft:firework_rocket";
        };
    }

    private static boolean big(int stageWidth) {
        return stageWidth >= BIG_STAGE_WIDTH;
    }

    private static int stageHeight(BetterUiScreen s, JsonObject events, int width) {
        return aboveClock(events, width) + MIN_CLOCK + belowClock(s, events, width);
    }

    private static int aboveClock(JsonObject events, int width) {
        return PAD + (live(events) ? headerHeight(width) + SPACE : 0);
    }

    private static int headerHeight(int width) {
        return big(width) ? BIG_HEADER : ICON;
    }

    private static int belowClock(BetterUiScreen s, JsonObject events, int width) {
        int height = SPACE + BUTTON + PAD + (big(width) ? LINE + SPACE : 0);
        if (live(events)) {
            int objective = objective(s, events, width).size() * LINE;
            height += ROW + SPACE + (objective > 0 ? objective + SPACE + (big(width) ? HEADING : 0) : 0);
        }
        return height;
    }

    private static List<String> objective(BetterUiScreen s, JsonObject events, int width) {
        return wrap(s, HubData.string(events, "objective"), width - 2 * PAD);
    }

    private static void stage(BetterUiScreen s, JsonObject events, Rect area) {
        int x = area.x() + PAD;
        int inner = area.width() - 2 * PAD;
        boolean big = big(area.width());
        boolean live = live(events);
        s.card(area.x(), area.y(), area.width(), area.height());
        if (live) {
            header(s, events, area, big ? "" : "Live", UiPalette.CYAN);
        }

        int clockY = area.y() + aboveClock(events, area.width());
        Rect clock = new Rect(x, clockY, inner, area.bottom() - belowClock(s, events, area.width()) - clockY);
        countdown(s, events, live, clock);

        int y = clock.bottom() + SPACE;
        if (live) {
            List<String> objective = objective(s, events, area.width());
            if (!objective.isEmpty()) {
                if (big) {
                    s.text("Objective", x, y + 2, inner, UiPalette.MUTED);
                    y += HEADING;
                }
                for (String line : objective) {
                    s.text(line, x, y + 1, inner, UiPalette.TEXT);
                    y += LINE;
                }
                y += SPACE;
            }
            int half = inner / 2;
            OptionalDouble score = HubData.number(events, "score");
            OptionalDouble rank = HubData.number(events, "rank");
            stat(s, "Score", score.isPresent() ? HubData.amount(score.getAsDouble()) : "-", x, y, half);
            stat(s, "Rank", rank.orElse(0) > 0 ? "#" + (int) rank.getAsDouble() : "Unranked", x + half, y, half);
            y += ROW + SPACE;
        }
        if (big) {
            s.text("The BossBar button also hides event titles", x, y + 1, inner, UiPalette.MUTED);
            y += LINE + SPACE;
        }
        List<Action> actions = actions(s, events);
        int width = (inner - SPACE * (actions.size() - 1)) / actions.size();
        for (int i = 0; i < actions.size(); i++) {
            Action action = actions.get(i);
            s.button(action.label(), x + i * (width + SPACE), y, width, action.enabled(), action.run());
        }
    }

    private static void header(BetterUiScreen s, JsonObject events, Rect area, String right, int rightColor) {
        boolean big = big(area.width());
        String title = HubData.string(events, "title");
        int icon = headerHeight(area.width());
        int textX = area.x() + PAD + icon + PAD;
        int titleY = area.y() + PAD + (big ? LINE + SPACE + 2 : SPACE);
        int room = area.right() - PAD - textX;
        s.icon(icon(title), area.x() + PAD, area.y() + PAD, icon);
        if (big) {
            s.text("Live event", textX, titleY - LINE, room, UiPalette.CYAN);
        }
        HubContent.pair(s, title, UiPalette.TEXT, right, rightColor, textX, titleY, room);
    }

    /** The fullest version that fits the room. The answer box says how to take part, and the reward also has its own card. */
    private Guide guide(BetterUiScreen s, JsonObject events, int width, int room) {
        List<Guide> guides = List.of(new Guide(true, true, true), new Guide(false, true, true),
                new Guide(false, !answer.open(), answer.open()), new Guide(false, false, false));
        return guides.stream().filter(guide -> guideHeight(s, events, width, guide) <= room).findFirst().orElse(guides.getLast());
    }

    private int guideHeight(BetterUiScreen s, JsonObject events, int width, Guide guide) {
        int inner = width - 2 * PAD;
        return PAD + headerHeight(width) + SPACE + task(s, events, inner).height() + (guide.clock() ? MIN_CLOCK + SPACE : 0)
                + height(details(s, events, width, guide)) + BUTTON + PAD;
    }

    private static int height(List<Block> blocks) {
        return blocks.stream().mapToInt(Block::height).sum();
    }

    private void guidedStage(BetterUiScreen s, JsonObject events, Rect area) {
        int x = area.x() + PAD;
        int inner = area.width() - 2 * PAD;
        int buttonY = area.bottom() - PAD - BUTTON;
        Guide guide = guide(s, events, area.width(), area.height());
        List<Block> details = details(s, events, area.width(), guide);
        s.card(area.x(), area.y(), area.width(), area.height());
        OptionalDouble remaining = HubData.number(events, "remaining");
        String time = guide.clock() ? "" : remaining.isPresent() ? timeLeft(remaining.getAsDouble()) : "Live";
        header(s, events, area, time, remaining.orElse(0) <= URGENT_SECONDS ? UiPalette.CYAN : UiPalette.TEXT);

        int y = area.y() + PAD + headerHeight(area.width()) + SPACE;
        Block task = task(s, events, inner);
        task.painter().draw(x, y);
        y += task.height();
        if (guide.clock()) {
            Rect clock = new Rect(x, y, inner, buttonY - height(details) - SPACE - y);
            countdown(s, events, true, clock);
            y = clock.bottom() + SPACE;
        }
        for (Block block : details) {
            block.painter().draw(x, y);
            y += block.height();
        }

        List<Action> actions = actions(s, events);
        Action toggle = actions.getLast();
        int toggleWidth = Math.min(inner, s.font().width(toggle.label()) + 2 * PAD);
        s.button(toggle.label(), x + inner - toggleWidth, buttonY, toggleWidth, toggle.enabled(), toggle.run());
        if (actions.size() > 1) {
            Action submit = actions.getFirst();
            s.button(submit.label(), x, buttonY, inner - toggleWidth - SPACE, submit.enabled(), submit.run());
        }
    }

    private static String timeLeft(double seconds) {
        String clock = clock(seconds);
        return clock.isEmpty() ? HubData.duration(seconds) : clock;
    }

    private static Block task(BetterUiScreen s, JsonObject events, int inner) {
        return lines(s, HubData.string(events, "task"), inner, UiPalette.TEXT);
    }

    /** Everything between the clock and the buttons, from top to bottom. */
    private List<Block> details(BetterUiScreen s, JsonObject events, int width, Guide guide) {
        int inner = width - 2 * PAD;
        List<Block> blocks = new ArrayList<>();
        boolean answered = quiz(events) && !answer.open();
        if (guide.how() && !answered) {
            blocks.add(lines(s, HubData.string(events, "how"), inner, UiPalette.MUTED));
        }
        if (!quiz(events)) {
            blocks.add(progress(s, events, inner));
        }
        if (guide.reward()) {
            blocks.add(lines(s, rewardLine(events), inner, UiPalette.TEXT));
        }
        if (answer.open()) {
            blocks.add(new Block(BUTTON + STATUS + SPACE, (x, y) -> answerRow(s, events, x, y, inner)));
        } else if (answered && reached(events)) {
            blocks.add(lines(s, "Right! Your reward comes when the round ends.", inner, UiPalette.CYAN));
        }
        if (guide.clock() && big(width)) {
            blocks.add(lines(s, "The BossBar button also hides event titles", inner, UiPalette.MUTED));
        }
        return blocks;
    }

    private static Block lines(BetterUiScreen s, String value, int inner, int color) {
        List<String> lines = wrap(s, value, inner);
        return new Block(lines.isEmpty() ? 0 : lines.size() * LINE + SPACE, (x, y) -> {
            for (int i = 0; i < lines.size(); i++) {
                s.text(lines.get(i), x, y + i * LINE + 1, inner, color);
            }
        });
    }

    /** Says who gets the reward, because everyone who reaches the goal gets the same. */
    static String rewardLine(JsonObject events) {
        String reward = HubData.string(events, "reward");
        if (reward.isEmpty()) {
            return "";
        }
        if (reached(events)) {
            return (quiz(events) ? "Your reward: " : "Your reward when the event ends: ") + reward;
        }
        String goal = switch (HubData.string(events, "goalUnit")) {
            case "answer" -> "gets it right";
            case "items", "mobs" -> "finishes the list";
            case "points" -> "reaches " + HubData.amount(HubData.number(events, "goal").orElse(0)) + " points";
            default -> "reaches the goal";
        };
        return "Everyone who " + goal + " wins " + reward;
    }

    static String answerStatus(JsonObject events, boolean waiting) {
        if (waiting) {
            return "Checking...";
        }
        if (!HubData.string(HubData.section(events, "answer"), "result").equals("wrong")) {
            return "Press Enter to send";
        }
        return HubData.string(events, "id").equals("word_scramble") ? "Not the word, try again." : "Not right, try again.";
    }

    private void answerRow(BetterUiScreen s, JsonObject events, int x, int y, int inner) {
        int send = s.font().width(SEND) + 2 * PAD;
        answer.draw(s, x, y, inner - send - SPACE);
        s.button(SEND, x + inner - send, y, send, true, () -> answer.send(s));

        String status = answerStatus(events, answer.waiting());
        double count = HubData.number(HubData.section(events, "answer"), "count").orElse(0);
        String tries = count > 1 ? HubData.amount(count) + " tries" : "";
        boolean room = s.font().width(status) + PAD + s.font().width(tries) <= inner;
        boolean refused = !answer.waiting() && count > 0;
        HubContent.pair(s, status, refused ? UiPalette.TEXT : UiPalette.MUTED, room ? tries : "", UiPalette.MUTED, x, y + BUTTON + 3, inner);
    }

    private static Block progress(BetterUiScreen s, JsonObject events, int inner) {
        OptionalDouble goal = HubData.number(events, "goal");
        if (goal.isEmpty()) {
            return new Block(0, (x, y) -> { });
        }
        double done = HubData.number(events, "progress").orElse(0);
        String value = HubData.amount(done) + "/" + HubData.amount(goal.getAsDouble()) + " " + HubData.string(events, "goalUnit");
        boolean reached = reached(events);
        List<JsonObject> steps = HubData.objects(events, "steps");
        int columns = stepColumns(s, steps, inner);
        int below = steps.isEmpty() ? PROGRESS_BAR : Math.ceilDiv(steps.size(), columns) * ROW;
        return new Block(ROW + below + SPACE, (x, y) -> {
            HubContent.pair(s, reached ? "Goal reached!" : "Your progress", reached ? UiPalette.CYAN : UiPalette.MUTED,
                    value.strip(), UiPalette.TEXT, x, y + 1, inner);
            if (steps.isEmpty()) {
                s.bar(x, y + ROW, inner, goal.getAsDouble() > 0 ? done / goal.getAsDouble() : 1);
                return;
            }
            int cell = (inner - PAD * (columns - 1)) / columns;
            for (int i = 0; i < steps.size(); i++) {
                checklistRow(s, steps.get(i), x + i % columns * (cell + PAD), y + ROW + i / columns * ROW, cell);
            }
        });
    }

    private static int stepColumns(BetterUiScreen s, List<JsonObject> steps, int inner) {
        int names = steps.stream().mapToInt(step -> s.font().width(HubData.string(step, "name"))).max().orElse(0);
        return Math.clamp((inner + PAD) / (MARK + SPACE + names + PAD), 1, Math.max(1, steps.size()));
    }

    private static void checklistRow(BetterUiScreen s, JsonObject step, int x, int y, int width) {
        boolean done = HubData.string(step, "done").equals("true");
        s.fill(x, y + 1, MARK, MARK, UiPalette.BACKDROP);
        if (done) {
            s.text(DONE, x + 2, y + 1, MARK, UiPalette.CYAN);
        }
        s.text(HubData.string(step, "name"), x + MARK + SPACE, y + 1, width - MARK - SPACE, done ? UiPalette.MUTED : UiPalette.TEXT);
    }

    private static void stat(BetterUiScreen s, String label, String value, int x, int y, int width) {
        int labelWidth = s.font().width(label);
        s.text(label, x, y + 1, labelWidth, UiPalette.MUTED);
        s.text(value, x + labelWidth + SPACE, y + 1, width - labelWidth - 2 * SPACE, UiPalette.TEXT);
    }

    private static void countdown(BetterUiScreen s, JsonObject events, boolean live, Rect area) {
        int x = area.x();
        int inner = area.width();
        OptionalDouble seconds = HubData.number(events, live ? "remaining" : "next");
        if (seconds.isEmpty()) {
            centered(s, live ? "Time left unknown" : "No event is running", x, area.y() + (area.height() - LINE) / 2 + 1, inner, UiPalette.MUTED);
            return;
        }
        boolean urgent = live && seconds.getAsDouble() <= URGENT_SECONDS;
        String caption = urgent ? "Ending soon" : live ? "Time left" : "Next event in";
        int color = urgent ? UiPalette.CYAN : UiPalette.TEXT;
        String clock = clock(seconds.getAsDouble());
        if (clock.isEmpty()) {
            int y = area.y() + (area.height() - 2 * LINE) / 2 + 1;
            centered(s, caption, x, y, inner, UiPalette.MUTED);
            centered(s, HubData.duration(seconds.getAsDouble()), x, y + LINE, inner, color);
            return;
        }
        int scale = digitScale(clock, inner, area.height());
        int y = area.y() + (area.height() - (LINE + (DIGIT_HEIGHT + 1) * scale)) / 2;
        centered(s, caption, x, y, inner, UiPalette.MUTED);
        digits(s, clock, x + (inner - digitUnits(clock) * scale) / 2, y + LINE + scale, scale, color);
    }

    static int digitScale(String clock, int width, int height) {
        return Math.clamp(Math.min(width / digitUnits(clock), (height - CLOCK_CHROME) / (DIGIT_HEIGHT + 1)), 1, MAX_DIGIT_SCALE);
    }

    static int digitUnits(String value) {
        return value.chars().map(EventsView::advance).sum() - 1;
    }

    private static int advance(int character) {
        return character == ':' ? 2 : DIGIT_WIDTH + 1;
    }

    // The shared text call has one size, so large numbers are drawn as pixels.
    private static void digits(BetterUiScreen s, String value, int x, int y, int scale, int color) {
        for (char character : value.toCharArray()) {
            if (character == ':') {
                s.fill(x, y + scale, scale, scale, color);
                s.fill(x, y + 3 * scale, scale, scale, color);
            } else {
                int pixels = DIGITS[character - '0'];
                for (int i = 0; i < DIGIT_WIDTH * DIGIT_HEIGHT; i++) {
                    if ((pixels >> (DIGIT_WIDTH * DIGIT_HEIGHT - 1 - i) & 1) == 1) {
                        s.fill(x + i % DIGIT_WIDTH * scale, y + i / DIGIT_WIDTH * scale, scale, scale, color);
                    }
                }
            }
            x += advance(character) * scale;
        }
    }

    private static int podiumHeading(BetterUiScreen s, JsonObject events, int width) {
        return HEADING + (live(events) || HubData.string(events, "lastTitle").isEmpty() ? 0 : LINE)
                + lastAnswer(s, events, width).size() * LINE;
    }

    private static List<String> lastAnswer(BetterUiScreen s, JsonObject events, int width) {
        String answer = HubData.string(events, "lastAnswer");
        return live(events) || answer.isEmpty() ? List.of() : wrap(s, "The answer was: " + answer, width - 2 * PAD);
    }

    private static int stepWidth(int width) {
        return (width - 2 * PAD - (PODIUM_SIZE - 1) * SPACE) / PODIUM_SIZE;
    }

    private static int podiumHeight(BetterUiScreen s, JsonObject events, int entries, int width) {
        int height = 2 * PAD + podiumHeading(s, events, width);
        if (entries == 0) {
            return height + LINE;
        }
        return height + (stepWidth(width) >= MIN_STEP_WIDTH ? MIN_CHART + runnersUp(entries) : entries * ROW);
    }

    private static int runnersUp(int entries) {
        return entries > PODIUM_SIZE ? SPACE + (entries - PODIUM_SIZE) * ROW : 0;
    }

    private static void podium(BetterUiScreen s, JsonObject events, List<JsonObject> standings, Rect area) {
        int x = area.x() + PAD;
        int y = area.y() + PAD;
        int inner = area.width() - 2 * PAD;
        String last = HubData.string(events, "lastTitle");
        s.card(area.x(), area.y(), area.width(), area.height());
        if (guided(events)) {
            double rank = HubData.number(events, "rank").orElse(0);
            HubContent.pair(s, quiz(events) ? "Got it right" : "Leaderboard", UiPalette.MUTED,
                    rank > 0 ? "You: #" + (int) rank : "", UiPalette.TEXT, x, y, inner);
        } else {
            s.text(live(events) ? "Leaderboard" : "Last event", x, y, inner, UiPalette.MUTED);
        }
        int lineY = y + LINE;
        if (!live(events) && !last.isEmpty()) {
            s.text(last, x, lineY, inner, UiPalette.TEXT);
            lineY += LINE;
        }
        for (String line : lastAnswer(s, events, area.width())) {
            s.text(line, x, lineY, inner, UiPalette.TEXT);
            lineY += LINE;
        }
        y += podiumHeading(s, events, area.width());
        if (standings.isEmpty()) {
            s.text(emptyPodium(events), x, y, inner, UiPalette.MUTED);
            return;
        }
        int listed = 0;
        int step = stepWidth(area.width());
        if (step >= MIN_STEP_WIDTH) {
            int chart = Math.min(MAX_CHART, area.bottom() - PAD - runnersUp(standings.size()) - y);
            listed = Math.min(PODIUM_SIZE, standings.size());
            for (int i = 0; i < listed; i++) {
                step(s, standings.get(i), i, x + STEP_COLUMN[i] * (step + SPACE), y, step, chart);
            }
            y += chart + SPACE;
        }
        for (int i = listed; i < standings.size(); i++) {
            JsonObject entry = standings.get(i);
            s.text(Integer.toString(i + 1), x, y + 1, ROW, rankColor(i));
            HubContent.pair(s, HubData.string(entry, "name"), UiPalette.TEXT, HubData.string(entry, "value"), UiPalette.MUTED,
                    x + ROW, y + 1, inner - ROW);
            y += ROW;
        }
    }

    private static void step(BetterUiScreen s, JsonObject entry, int index, int x, int y, int width, int chart) {
        int room = chart - 2 * LINE;
        int height = room * STEP_PERCENT[index] / 100;
        int top = y + chart - height;
        int lowest = room * STEP_PERCENT[PODIUM_SIZE - 1] / 100;
        int scale = Math.clamp((lowest - 6) / DIGIT_HEIGHT, 1, MAX_RANK_SCALE);
        centered(s, HubData.string(entry, "name"), x, top - 2 * LINE + 1, width, UiPalette.TEXT);
        centered(s, HubData.string(entry, "value"), x, top - LINE, width, UiPalette.MUTED);
        s.fill(x, top, width, height, UiPalette.BACKDROP);
        digits(s, Integer.toString(index + 1), x + (width - DIGIT_WIDTH * scale) / 2, top + 3, scale, rankColor(index));
    }

    private static int rankColor(int index) {
        return index == 0 ? UiPalette.TEXT : UiPalette.MUTED;
    }

    private static boolean explained(List<Kind> types) {
        return types.stream().anyMatch(kind -> !kind.about().isEmpty());
    }

    private static int typeColumns(BetterUiScreen s, List<Kind> types, int width) {
        int cell = explained(types) ? MIN_KIND_WIDTH
                : ICON + SPACE + types.stream().mapToInt(kind -> s.font().width(kind.name())).max().orElse(0);
        return Math.clamp((width - PAD) / (cell + PAD), 1, types.size());
    }

    private static int typeCell(int columns, int width) {
        return (width - 2 * PAD - PAD * (columns - 1)) / columns;
    }

    private static int typesHeight(BetterUiScreen s, List<Kind> types, int width) {
        if (types.isEmpty()) {
            return 0;
        }
        int columns = typeColumns(s, types, width);
        int rows = Math.ceilDiv(types.size(), columns);
        if (!explained(types)) {
            return 2 * PAD + HEADING + rows * TYPE_ROW - SPACE;
        }
        return 2 * PAD + HEADING - 1 + IntStream.range(0, rows).map(row -> kindRow(s, types, row, columns, typeCell(columns, width))).sum();
    }

    private static List<String> about(BetterUiScreen s, Kind kind, int cell) {
        return wrap(s, kind.about(), cell - ICON - SPACE);
    }

    private static int kindRow(BetterUiScreen s, List<Kind> types, int row, int columns, int cell) {
        int lines = types.stream().skip((long) row * columns).limit(columns).mapToInt(kind -> about(s, kind, cell).size()).max().orElse(0);
        return Math.max(ICON, (1 + lines) * KIND_LINE) + 1;
    }

    private static void types(BetterUiScreen s, List<Kind> types, Rect area) {
        if (types.isEmpty()) {
            return;
        }
        int x = area.x() + PAD;
        int y = area.y() + PAD;
        int columns = typeColumns(s, types, area.width());
        int cell = typeCell(columns, area.width());
        s.card(area.x(), area.y(), area.width(), area.height());
        s.text("Possible events", x, y, area.width() - 2 * PAD, UiPalette.MUTED);
        y += HEADING;
        boolean explained = explained(types);
        for (int i = 0; i < types.size(); i++) {
            Kind kind = types.get(i);
            int cellX = x + i % columns * (cell + PAD);
            int textX = cellX + ICON + SPACE;
            int room = cell - ICON - SPACE;
            s.icon(icon(kind.name()), cellX, y, ICON);
            s.text(kind.name(), textX, y + (explained ? 0 : 4), room, UiPalette.TEXT);
            List<String> about = about(s, kind, cell);
            for (int line = 0; line < about.size(); line++) {
                s.text(about.get(line), textX, y + (1 + line) * KIND_LINE, room, UiPalette.MUTED);
            }
            if (i % columns == columns - 1) {
                y += explained ? kindRow(s, types, i / columns, columns, cell) : TYPE_ROW;
            }
        }
    }

    // Names get their own column when that leaves the values enough room, else they go above the values.
    private static int rewardColumn(BetterUiScreen s, List<JsonObject> rewards, int inner) {
        int names = rewards.stream().mapToInt(reward -> s.font().width(HubData.string(reward, "name"))).max().orElse(0) + PAD;
        return inner - names >= MIN_INLINE_REWARD ? names : 0;
    }

    private static int rewardsHeight(BetterUiScreen s, List<JsonObject> rewards, int width) {
        if (rewards.isEmpty()) {
            return 0;
        }
        int inner = width - 2 * PAD;
        int column = rewardColumn(s, rewards, inner);
        return 2 * PAD + HEADING - SPACE + rewards.stream().mapToInt(reward -> rewardHeight(rewardValue(s, reward, inner - column), column)).sum();
    }

    private static int rewardHeight(List<String> value, int column) {
        return (value.size() + (column > 0 ? 0 : 1)) * LINE + SPACE;
    }

    private static List<String> rewardValue(BetterUiScreen s, JsonObject reward, int width) {
        return wrap(s, HubData.string(reward, "value"), width);
    }

    private static void rewards(BetterUiScreen s, List<JsonObject> rewards, Rect area) {
        if (rewards.isEmpty()) {
            return;
        }
        int x = area.x() + PAD;
        int y = area.y() + PAD;
        int inner = area.width() - 2 * PAD;
        int column = rewardColumn(s, rewards, inner);
        s.card(area.x(), area.y(), area.width(), area.height());
        s.text("Rewards", x, y, inner, UiPalette.MUTED);
        y += HEADING;
        for (JsonObject reward : rewards) {
            List<String> value = rewardValue(s, reward, inner - column);
            s.text(HubData.string(reward, "name"), x, y, column > 0 ? column - PAD : inner, UiPalette.TEXT);
            int lineY = column > 0 ? y : y + LINE;
            for (String line : value) {
                s.text(line, x + column, lineY, inner - column, UiPalette.MUTED);
                lineY += LINE;
            }
            y += rewardHeight(value, column);
        }
    }

    private static List<String> wrap(BetterUiScreen s, String value, int width) {
        return value.isEmpty() ? List.of()
                : s.font().getSplitter().splitLines(value, width, Style.EMPTY).stream().map(FormattedText::getString).toList();
    }

    private static void centered(BetterUiScreen s, String value, int x, int y, int width, int color) {
        s.text(value, x + (width - Math.min(width, s.font().width(value))) / 2, y, width, color);
    }
}
