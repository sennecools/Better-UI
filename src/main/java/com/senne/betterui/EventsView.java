package com.senne.betterui;

import com.google.gson.JsonObject;
import com.senne.betterui.HubContent.Action;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.function.IntUnaryOperator;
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
    private static final int STAT = 17;
    private static final int ICON = 16;
    private static final int BIG_HEADER = 32;
    private static final int TYPE_ROW = 20;

    private static final int MIN_WELL = 31;
    private static final int WELL_CHROME = 19;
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
    private static final int[] RANK_COLORS = {UiPalette.GOLD, UiPalette.MUTED, UiPalette.ORANGE};
    private static final int MIN_INLINE_REWARD = 180;

    private static final int DIGIT_WIDTH = 3;
    private static final int DIGIT_HEIGHT = 5;
    private static final int[] DIGITS = {
        0b111_101_101_101_111, 0b010_110_010_010_111, 0b111_001_111_100_111, 0b111_001_111_001_111, 0b101_101_111_001_001,
        0b111_100_111_001_111, 0b111_100_111_101_111, 0b111_001_001_001_001, 0b111_101_111_101_111, 0b111_101_111_001_111};

    /** The height each section needs at a given width; 0 leaves the section out. */
    record Needs(IntUnaryOperator stage, IntUnaryOperator podium, IntUnaryOperator types, IntUnaryOperator rewards) {
    }

    record Layout(Rect stage, Rect podium, Rect types, Rect rewards) {
        /** Fills the visible height; what does not fit beside the stage and podium moves below them. */
        static Layout of(int width, int height, Needs needs) {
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
        if (events == null) {
            s.card(0, 0, width, height);
            centered(s, "Not available on this server", PAD, (height - LINE) / 2, width - 2 * PAD, UiPalette.MUTED);
            return height;
        }
        List<JsonObject> standings = standings(events);
        List<String> types = types(events);
        List<JsonObject> rewards = HubData.objects(events, "rewards");
        Layout layout = Layout.of(width, height, new Needs(w -> stageHeight(s, events, w),
                w -> podiumHeight(events, standings.size(), w), w -> typesHeight(s, types, w), w -> rewardsHeight(s, rewards, w)));
        stage(s, events, layout.stage());
        podium(s, events, standings, layout.podium());
        types(s, types, layout.types());
        rewards(s, rewards, layout.rewards());
        return layout.height();
    }

    static boolean live(JsonObject events) {
        return !HubData.string(events, "title").isEmpty();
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
        return live(events) ? "No scores yet" : HubData.string(events, "lastTitle").isEmpty() ? "No results yet" : "Nobody scored";
    }

    private static List<String> types(JsonObject events) {
        // The running event replaces the preview of what could come next.
        return live(events) ? List.of() : HubData.objects(events, "types").stream()
                .map(type -> HubData.string(type, "name")).filter(name -> !name.isEmpty()).toList();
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
        return aboveWell(events, width) + MIN_WELL + belowWell(s, events, width);
    }

    private static int aboveWell(JsonObject events, int width) {
        return PAD + (live(events) ? headerHeight(width) + SPACE : 0);
    }

    private static int headerHeight(int width) {
        return big(width) ? BIG_HEADER : ICON;
    }

    private static int belowWell(BetterUiScreen s, JsonObject events, int width) {
        int height = SPACE + BUTTON + PAD + (big(width) ? LINE + SPACE : 0);
        if (live(events)) {
            int objective = objective(s, events, width).size() * LINE;
            height += STAT + SPACE + (objective > 0 ? objective + SPACE + (big(width) ? HEADING : 0) : 0);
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
        s.bar(area.x(), area.y(), area.width(), 1, live ? UiPalette.CYAN : UiPalette.BORDER);
        if (live) {
            String title = HubData.string(events, "title");
            int icon = headerHeight(area.width());
            int textX = x + icon + PAD;
            int titleY = area.y() + PAD + (big ? LINE + SPACE + 2 : SPACE);
            s.icon(icon(title), x, area.y() + PAD, icon);
            if (big) {
                s.text("Live event", textX, titleY - LINE, inner - icon - PAD, UiPalette.CYAN);
            }
            s.text(title, textX, titleY, inner - icon - PAD, UiPalette.TEXT);
        }

        int wellY = area.y() + aboveWell(events, area.width());
        Rect well = new Rect(x, wellY, inner, area.bottom() - belowWell(s, events, area.width()) - wellY);
        countdown(s, events, live, well);

        int y = well.bottom() + SPACE;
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
            int half = (inner - SPACE) / 2;
            OptionalDouble score = HubData.number(events, "score");
            OptionalDouble rank = HubData.number(events, "rank");
            stat(s, "Score", score.isPresent() ? HubData.amount(score.getAsDouble()) : "-", UiPalette.TEXT, x, y, half);
            stat(s, "Rank", rank.orElse(0) > 0 ? "#" + (int) rank.getAsDouble() : "Unranked",
                    rank.orElse(0) > 0 ? UiPalette.GOLD : UiPalette.MUTED, x + inner - half, y, half);
            y += STAT + SPACE;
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

    private static void stat(BetterUiScreen s, String label, String value, int color, int x, int y, int width) {
        s.fill(x, y, width, STAT, UiPalette.BACKDROP);
        HubContent.pair(s, label, UiPalette.MUTED, value, color, x + SPACE, y + 5, width - 2 * SPACE);
    }

    private static void countdown(BetterUiScreen s, JsonObject events, boolean live, Rect well) {
        s.fill(well.x(), well.y(), well.width(), well.height(), UiPalette.BACKDROP);
        int x = well.x() + PAD;
        int inner = well.width() - 2 * PAD;
        OptionalDouble seconds = HubData.number(events, live ? "remaining" : "next");
        if (seconds.isEmpty()) {
            centered(s, live ? "Time left unknown" : "No event is running", x, well.y() + (well.height() - LINE) / 2 + 1, inner, UiPalette.MUTED);
            return;
        }
        String caption = live ? "Time left" : "Next event in";
        int color = !live ? UiPalette.CYAN : seconds.getAsDouble() <= URGENT_SECONDS ? UiPalette.ORANGE : UiPalette.TEXT;
        String clock = clock(seconds.getAsDouble());
        if (clock.isEmpty()) {
            int y = well.y() + (well.height() - 2 * LINE) / 2 + 1;
            centered(s, caption, x, y, inner, UiPalette.MUTED);
            centered(s, HubData.duration(seconds.getAsDouble()), x, y + LINE, inner, color);
            return;
        }
        int scale = digitScale(clock, inner, well.height());
        int y = well.y() + (well.height() - (LINE + (DIGIT_HEIGHT + 1) * scale)) / 2;
        centered(s, caption, x, y, inner, UiPalette.MUTED);
        digits(s, clock, x + (inner - digitUnits(clock) * scale) / 2, y + LINE + scale, scale, color);
    }

    static int digitScale(String clock, int width, int wellHeight) {
        return Math.clamp(Math.min(width / digitUnits(clock), (wellHeight - WELL_CHROME) / (DIGIT_HEIGHT + 1)), 1, MAX_DIGIT_SCALE);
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

    private static int podiumHeading(JsonObject events) {
        return HEADING + (live(events) || HubData.string(events, "lastTitle").isEmpty() ? 0 : LINE);
    }

    private static int stepWidth(int width) {
        return (width - 2 * PAD - (PODIUM_SIZE - 1) * SPACE) / PODIUM_SIZE;
    }

    private static int podiumHeight(JsonObject events, int entries, int width) {
        int height = 2 * PAD + podiumHeading(events);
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
        s.text(live(events) ? "Leaderboard" : "Last event", x, y, inner, UiPalette.MUTED);
        if (!live(events) && !last.isEmpty()) {
            s.text(last, x, y + LINE, inner, UiPalette.TEXT);
        }
        y += podiumHeading(events);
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
        s.fill(x, top, width, 2, rankColor(index));
        digits(s, Integer.toString(index + 1), x + (width - DIGIT_WIDTH * scale) / 2, top + 4, scale, rankColor(index));
    }

    private static int rankColor(int index) {
        return index < RANK_COLORS.length ? RANK_COLORS[index] : UiPalette.DISABLED;
    }

    private static int typeColumns(BetterUiScreen s, List<String> types, int width) {
        int cell = ICON + SPACE + types.stream().mapToInt(s.font()::width).max().orElse(0);
        return Math.clamp((width - PAD) / (cell + PAD), 1, types.size());
    }

    private static int typesHeight(BetterUiScreen s, List<String> types, int width) {
        return types.isEmpty() ? 0 : 2 * PAD + HEADING + Math.ceilDiv(types.size(), typeColumns(s, types, width)) * TYPE_ROW - SPACE;
    }

    private static void types(BetterUiScreen s, List<String> types, Rect area) {
        if (types.isEmpty()) {
            return;
        }
        int x = area.x() + PAD;
        int y = area.y() + PAD;
        int inner = area.width() - 2 * PAD;
        int columns = typeColumns(s, types, area.width());
        int cell = (inner - PAD * (columns - 1)) / columns;
        s.card(area.x(), area.y(), area.width(), area.height());
        s.text("Possible events", x, y, inner, UiPalette.MUTED);
        for (int i = 0; i < types.size(); i++) {
            int cellX = x + i % columns * (cell + PAD);
            int cellY = y + HEADING + i / columns * TYPE_ROW;
            s.icon(icon(types.get(i)), cellX, cellY, ICON);
            s.text(types.get(i), cellX + ICON + SPACE, cellY + 4, cell - ICON - SPACE, UiPalette.TEXT);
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
            String name = HubData.string(reward, "name");
            List<String> value = rewardValue(s, reward, inner - column);
            s.text(name, x, y, column > 0 ? column - PAD : inner, rewardColor(name));
            int lineY = column > 0 ? y : y + LINE;
            for (String line : value) {
                s.text(line, x + column, lineY, inner - column, UiPalette.TEXT);
                lineY += LINE;
            }
            y += rewardHeight(value, column);
        }
    }

    private static int rewardColor(String name) {
        return switch (name) {
            case "1st place" -> UiPalette.GOLD;
            case "2nd place" -> UiPalette.MUTED;
            case "3rd place" -> UiPalette.ORANGE;
            default -> UiPalette.CYAN;
        };
    }

    private static List<String> wrap(BetterUiScreen s, String value, int width) {
        return value.isEmpty() ? List.of()
                : s.font().getSplitter().splitLines(value, width, Style.EMPTY).stream().map(FormattedText::getString).toList();
    }

    private static void centered(BetterUiScreen s, String value, int x, int y, int width, int color) {
        s.text(value, x + (width - Math.min(width, s.font().width(value))) / 2, y, width, color);
    }
}
