package com.senne.betterui;

import com.google.gson.JsonObject;
import com.senne.betterui.HubLayout.Rect;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

/** Places the parts of Events: the stage with the event itself, and the board with who is winning and what there is to win. */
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

    /** The types that can come next have no height when they are left out. */
    record Layout(Rect stage, Rect board, Rect types) {
        static int stageWidth(int width) {
            return width < SIDE_BY_SIDE ? width : width - GAP - boardWidth(width);
        }

        static int boardWidth(int width) {
            return width < SIDE_BY_SIDE ? width : (width - GAP) * BOARD_PERCENT / 100;
        }

        /** Takes the least height of each part; the room that is left goes to the types, or without them to the stage. */
        static Layout of(int width, int height, int stage, int board, int types) {
            int stageWidth = stageWidth(width);
            int boardWidth = boardWidth(width);
            int typesNeed = types > 0 ? GAP + types : 0;
            if (width < SIDE_BY_SIDE) {
                int spare = Math.max(0, height - stage - GAP - board - typesNeed);
                Rect top = new Rect(0, 0, width, types > 0 ? stage : stage + spare);
                Rect middle = new Rect(0, top.bottom() + GAP, width, board);
                return new Layout(top, middle, below(middle.bottom(), width, types > 0 ? types + spare : 0));
            }
            int total = Math.max(height, Math.max(stage + typesNeed, board));
            Rect left = new Rect(0, 0, stageWidth, types > 0 ? stage : total);
            return new Layout(left, new Rect(stageWidth + GAP, 0, boardWidth, total),
                    below(left.bottom(), stageWidth, types > 0 ? total - stage - GAP : 0));
        }

        private static Rect below(int bottom, int width, int height) {
            return new Rect(0, height > 0 ? bottom + GAP : bottom, width, height);
        }

        /** Changes only a page where the parts stand below each other. */
        Layout typesFirst() {
            if (types.height() == 0 || board.x() > 0) {
                return this;
            }
            Rect next = new Rect(0, board.y(), types.width(), types.height());
            return new Layout(stage, new Rect(0, next.bottom() + GAP, board.width(), board.height()), next);
        }

        int height() {
            return Math.max(board.bottom(), types.bottom());
        }
    }

    /** Stays the same until the next snapshot, size or font; the host counts the times down inside the same events. */
    record Page(JsonObject events, int width, int height, Font font, EventStage stage, EventBoard board, Layout layout) {
        static Page of(BetterUiScreen s, JsonObject events, int width, int height, AnswerBox answer) {
            int stageWidth = Layout.stageWidth(width);
            EventStage stage = new EventStage(s, events, stageWidth, height, answer);
            EventBoard board = new EventBoard(s, events, Layout.boardWidth(width), height);
            Layout layout = Layout.of(width, height, stage.height(), board.height(), board.typesHeight(stageWidth));
            return new Page(events, width, height, s.font(), stage, board, emptyLast(events) ? layout.typesFirst() : layout);
        }

        boolean shows(JsonObject events, int width, int height, Font font) {
            return this.events == events && this.width == width && this.height == height && this.font == font;
        }

        void draw(BetterUiScreen s) {
            stage.draw(s, layout.stage());
            board.draw(s, layout.board());
            if (layout.types().height() > 0) {
                board.drawTypes(s, layout.types());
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

    /** Whether there is no result of the last event to show, so what could come next matters more. */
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
