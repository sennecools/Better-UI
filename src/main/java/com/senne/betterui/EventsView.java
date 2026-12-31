package com.senne.betterui;

import com.google.gson.JsonObject;
import com.senne.betterui.HubLayout.Rect;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

/**
 * Places the parts of Events: the stage with the event itself, and the board with who is winning and what there is to win.
 * Between events the prizes are below the clock, and what could come next is below the last result.
 */
final class EventsView {
    static final int GAP = 10;
    static final int SIDE_BY_SIDE = 490;
    static final String UNAVAILABLE = "Not available on this server";

    private static final int BOARD_PERCENT = 36;
    private static final int TOP_SIZE = 5;
    private static final int LONGEST_CLOCK = 100 * 3_600;
    private static final int PAD = 8;
    private static final int LINE = 11;
    private static final int PICTURE_SCALE = 3;
    private static final int PICTURE = 16 * PICTURE_SCALE;
    private static final float PICTURE_SHADE = 0.5F;

    private final AnswerBox answer = new AnswerBox();
    @Nullable
    private Page page;

    /** A panel beside or below the stage, which also fills an area that is higher than it needs. */
    interface Part {
        /** What is not there has no height, so nobody draws it. */
        Part NOTHING = new Part() {
            @Override
            public int height() {
                return 0;
            }

            @Override
            public void draw(BetterUiScreen s, Rect area) {
            }
        };

        int height();

        void draw(BetterUiScreen s, Rect area);
    }

    /** A part that is left out has no height; while an event runs the board also has the prizes. */
    record Layout(Rect stage, Rect board, Rect prizes, Rect types) {
        static int stageWidth(int width) {
            return width < SIDE_BY_SIDE ? width : width - GAP - boardWidth(width);
        }

        static int boardWidth(int width) {
            return width < SIDE_BY_SIDE ? width : (width - GAP) * BOARD_PERCENT / 100;
        }

        /** Takes the least height of both parts; the room that is left goes to the stage. */
        static Layout running(int width, int height, int stage, int board) {
            if (width < SIDE_BY_SIDE) {
                Rect top = new Rect(0, 0, width, stage + Math.max(0, height - stage - GAP - board));
                return running(top, below(top, board));
            }
            int total = Math.max(height, Math.max(stage, board));
            int left = stageWidth(width);
            return running(new Rect(0, 0, left, total), new Rect(left + GAP, 0, boardWidth(width), total));
        }

        private static Layout running(Rect stage, Rect board) {
            Rect none = new Rect(0, board.bottom(), board.width(), 0);
            return new Layout(stage, board, none, none);
        }

        /** Two columns that each fill the height, or everything below each other, where an empty result comes last. */
        static Layout between(int width, int height, int stage, int results, int prizes, int types, boolean resultsLast) {
            if (width < SIDE_BY_SIDE) {
                return stacked(width, height, stage, results, prizes, types, resultsLast);
            }
            if (prizes == 0 && types > 0) {
                return onlyTypes(width, height, Math.max(stage, results), types);
            }
            int total = Math.max(height, Math.max(column(stage, prizes), column(results, types)));
            int left = stageWidth(width);
            Rect clock = new Rect(0, 0, left, upper(total, stage, prizes));
            Rect board = new Rect(left + GAP, 0, boardWidth(width), upper(total, results, types));
            return new Layout(clock, board, below(clock, total - clock.height() - (prizes > 0 ? GAP : 0)),
                    below(board, total - board.height() - (types > 0 ? GAP : 0)));
        }

        /** Without prizes what could come next takes the whole width. */
        private static Layout onlyTypes(int width, int height, int top, int types) {
            int total = Math.max(height, column(top, types));
            Rect clock = new Rect(0, 0, stageWidth(width), upper(total, top, types));
            Rect board = new Rect(clock.right() + GAP, 0, boardWidth(width), clock.height());
            int y = clock.bottom() + GAP;
            return new Layout(clock, board, new Rect(0, y, width, 0), new Rect(0, y, width, total - y));
        }

        private static int column(int upper, int lower) {
            return upper + (lower > 0 ? GAP + lower : 0);
        }

        /** Most of what is left goes to the lower part; without one the upper part has the whole column. */
        private static int upper(int total, int upper, int lower) {
            return lower > 0 ? upper + (total - column(upper, lower)) / 3 : total;
        }

        /** The lowest part takes the room that is left. */
        private static Layout stacked(int width, int height, int stage, int results, int prizes, int types, boolean resultsLast) {
            int need = stage + GAP + results + (prizes > 0 ? GAP + prizes : 0) + (types > 0 ? GAP + types : 0);
            int spare = Math.max(0, height - need);
            Rect clock = new Rect(0, 0, width, stage);
            Rect first = resultsLast ? clock : below(clock, results + (prizes + types == 0 ? spare : 0));
            Rect won = below(first, prizes + (prizes > 0 && types == 0 && !resultsLast ? spare : 0));
            Rect next = below(won, types + (types > 0 && !resultsLast ? spare : 0));
            return new Layout(clock, resultsLast ? below(next, results + spare) : first, won, next);
        }

        private static Rect below(Rect above, int height) {
            return new Rect(above.x(), above.bottom() + (height > 0 ? GAP : 0), above.width(), height);
        }

        int height() {
            return Stream.of(stage, board, prizes, types).mapToInt(Rect::bottom).max().orElseThrow();
        }
    }

    /** Stays the same until the next snapshot, size or font; the host counts the times down inside the same events. */
    record Page(JsonObject events, int width, int height, Font font, EventStage stage, Part board, Part prizes, Part types, Layout layout) {
        static Page of(BetterUiScreen s, JsonObject events, int width, int height, AnswerBox answer) {
            Font font = s.font();
            int left = Layout.stageWidth(width);
            int right = Layout.boardWidth(width);
            EventStage stage = new EventStage(s, events, left, height, answer);
            if (live(events)) {
                Part board = new EventBoard(font, events, right);
                return new Page(events, width, height, font, stage, board, Part.NOTHING, Part.NOTHING,
                        Layout.running(width, height, stage.height(), board.height()));
            }
            Part results = EventBoard.results(font, events, right);
            // Parts below each other scroll anyway.
            boolean beside = width >= SIDE_BY_SIDE;
            Part prizes = EventBoard.prizes(font, events, left, beside ? height - stage.height() - GAP : Integer.MAX_VALUE);
            boolean alone = prizes == Part.NOTHING;
            int above = alone ? Math.max(stage.height(), results.height()) : results.height();
            int column = Math.max(height, Layout.column(stage.height(), prizes.height()));
            Part types = EventBoard.types(font, events, alone ? width : right, beside ? column - above - GAP : Integer.MAX_VALUE);
            return new Page(events, width, height, font, stage, results, prizes, types,
                    Layout.between(width, height, stage.height(), results.height(), prizes.height(), types.height(), emptyLast(events)));
        }

        boolean shows(JsonObject events, int width, int height, Font font) {
            return this.events == events && this.width == width && this.height == height && this.font == font;
        }

        void draw(BetterUiScreen s) {
            arrive(s, stage::draw, layout.stage(), 0);
            arrive(s, board::draw, layout.board(), 1);
            if (layout.prizes().height() > 0) {
                arrive(s, prizes::draw, layout.prizes(), 2);
            }
            if (layout.types().height() > 0) {
                arrive(s, types::draw, layout.types(), 3);
            }
        }

        private static void arrive(BetterUiScreen s, BiConsumer<BetterUiScreen, Rect> part, Rect area, int index) {
            try (Motion.Scope in = Motion.enter(s.graphics(), area, index)) {
                part.accept(s, area);
            }
        }
    }

    /** Draws the page in content coordinates and returns the content height. */
    int draw(BetterUiScreen s, JsonObject root, int width, int height) {
        JsonObject events = HubData.section(root, "events");
        // The stage asks whether the answer box is open, so the box follows the snapshot first.
        answer.sync(s, events);
        if (events == null) {
            page = null;
            unavailable(s, width, height);
            return height;
        }
        if (page == null || !page.shows(events, width, height, s.font())) {
            page = Page.of(s, events, width, height, answer);
        }
        page.draw(s);
        return page.layout().height();
    }

    void leave() {
        answer.close();
        page = null;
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

    /** Whether most points wins the running event. It has no goal, so nobody reaches or finishes anything. */
    static boolean ranking(JsonObject events) {
        return live(events) && HubData.string(events, "mode").equals("ranking");
    }

    // Older servers send no mode, so there the unit of the goal tells it.
    static boolean quiz(JsonObject events) {
        return switch (HubData.string(events, "mode")) {
            case "answer" -> true;
            case "ranking", "finish" -> false;
            default -> HubData.string(events, "goalUnit").equals("answer");
        };
    }

    static boolean reached(JsonObject events) {
        return !ranking(events) && HubData.string(events, "reached").equals("true");
    }

    // Older servers do not report which events take items, so they keep the button; newer ones also report it for a finished hunt.
    static boolean canSubmit(JsonObject events) {
        boolean finishedHunt = reached(events) && HubData.string(events, "id").equals("scavenger_hunt");
        boolean unknown = !events.has("canSubmit") && !ranking(events);
        return live(events) && !finishedHunt && (unknown || HubData.string(events, "canSubmit").equals("true"));
    }

    static List<JsonObject> standings(JsonObject events) {
        List<JsonObject> rows = HubData.objects(events, live(events) ? "top" : "lastTop");
        return rows.subList(0, Math.min(TOP_SIZE, rows.size()));
    }

    /** Whether there is no result of the last event to show, so the prizes and what could come next matter more. */
    static boolean emptyLast(JsonObject events) {
        boolean own = HubData.number(events, "lastRank").isPresent() || HubData.number(events, "lastScore").isPresent()
                || HubData.section(events, "lastReward") != null;
        boolean played = HubExtras.whole(events, "lastWinners").orElse(0) > 0 || HubExtras.whole(events, "lastScorers").orElse(0) > 0;
        return !live(events) && !own && !played && standings(events).isEmpty() && HubData.string(events, "lastAnswer").isEmpty();
    }

    static String emptyPodium(JsonObject events) {
        boolean running = live(events);
        if (HubExtras.whole(events, running ? "scorers" : "lastScorers").orElse(0) > 0
                || HubExtras.whole(events, running ? "rank" : "lastRank").orElse(0) > 0
                || HubExtras.whole(events, running ? "score" : "lastScore").orElse(0) > 0) {
            return "Standings unavailable";
        }
        if (running) {
            return quiz(events) ? "Nobody yet" : "No scores yet";
        }
        return HubData.string(events, "lastTitle").isEmpty() ? "No results yet" : "Nobody scored";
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

    /** Says who gets the reward, because everyone who reaches the goal gets the same. */
    static String rewardLine(JsonObject events) {
        String reward = HubData.string(events, "reward");
        if (reward.isEmpty() || ranking(events)) {
            return "";
        }
        if (reached(events)) {
            return (quiz(events) ? "Your reward: " : "Your reward when the event ends: ") + reward;
        }
        OptionalDouble goal = HubData.number(events, "goal");
        String who = switch (HubData.string(events, "goalUnit")) {
            case "answer" -> "gets it right";
            case "items", "mobs" -> "finishes the list";
            case "points" -> goal.isPresent() ? "reaches " + HubData.amount(goal.getAsDouble()) + " points" : "reaches the goal";
            default -> "reaches the goal";
        };
        return "Everyone who " + who + " wins " + reward;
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

    private static void unavailable(BetterUiScreen s, int width, int height) {
        GuiGraphics g = s.graphics();
        ShopArt.panel(g, new Rect(0, 0, width, height), UiPalette.RAISED, 0);
        int picture = height >= PICTURE + LINE + 3 * PAD ? PICTURE + PAD : 0;
        int y = (height - picture - LINE) / 2;
        if (picture > 0) {
            ShopArt.item(g, s.font(), Pictures.event("", "Events"), (width - PICTURE) / 2, y, PICTURE_SCALE, PICTURE_SHADE, UiPalette.RAISED);
        }
        int room = width - 2 * PAD;
        s.text(UNAVAILABLE, (width - Math.min(room, s.font().width(UNAVAILABLE))) / 2, y + picture + 1, room, UiPalette.MUTED);
    }
}
