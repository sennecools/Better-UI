package com.senne.betterui;

import com.google.gson.JsonObject;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.Pictures.Reward;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

/** The podium and what can be won. The stage beside it borrows the community goal, and the types that can come next. */
final class EventBoard {
    static final int GAP = 6;
    private static final int SPLIT_WIDTH = 396;
    private static final int PAD = 10;
    private static final int FOOT = 6;
    private static final int LINE = 10;
    private static final int HEADING_SPACE = 5;
    private static final int SPACE = 4;
    private static final int ITEM = 16;
    private static final int TIP_WIDTH = 200;
    private static final int STAGE_ROOM = 116;
    private static final String GOAL = "Community goal";

    private final Font font;
    private final int viewportHeight;
    private final boolean split;
    private final Podium podium;
    @Nullable
    private final Prizes prizes;
    private final List<Kind> kinds;
    @Nullable
    private Types types;

    EventBoard(BetterUiScreen s, JsonObject events, int width, int viewportHeight) {
        font = s.font();
        this.viewportHeight = viewportHeight;
        JsonObject onStage = goalRow(events);
        List<JsonObject> rows = HubData.objects(events, "rewards").stream()
                .filter(row -> row != onStage && !rewards(row).isEmpty()).toList();
        split = width >= SPLIT_WIDTH && !rows.isEmpty();
        int podiumWidth = split ? (width - GAP) / 2 : width;
        podium = new Podium(font, events, podiumWidth);
        prizes = rows.isEmpty() ? null : new Prizes(font, rows, split ? width - GAP - podiumWidth : width);
        // The running event replaces the preview of what could come next.
        kinds = EventsView.live(events) ? List.of() : HubData.objects(events, "types").stream().map(Kind::of)
                .filter(kind -> !kind.name().isEmpty()).toList();
    }

    /** The least height at which everything fits. */
    int height() {
        if (prizes == null) {
            return podium.height();
        }
        return split ? Math.max(podium.height(), prizes.height) : podium.height() + GAP + prizes.height;
    }

    /** Fills the area, which is at least {@link #height} high. */
    void draw(BetterUiScreen s, Rect area) {
        if (prizes == null) {
            podium.draw(s.graphics(), area);
        } else if (split) {
            podium.draw(s.graphics(), new Rect(area.x(), area.y(), podium.width, area.height()));
            prizes.draw(s, new Rect(area.x() + podium.width + GAP, area.y(), prizes.width, area.height()));
        } else {
            int above = area.height() - prizes.height;
            podium.draw(s.graphics(), new Rect(area.x(), area.y(), area.width(), above - GAP));
            prizes.draw(s, new Rect(area.x(), area.y() + above, area.width(), prizes.height));
        }
    }

    /** What the panel with the types that can come next needs at this width; 0 when there is nothing to show. */
    int typesHeight(int width) {
        return kinds.isEmpty() ? 0 : types(width).height;
    }

    void drawTypes(BetterUiScreen s, Rect area) {
        if (!kinds.isEmpty()) {
            types(area.width()).draw(s, area);
        }
    }

    /** The community goal of the running event, to be drawn on the panel of the stage. */
    static Gift community(BetterUiScreen s, JsonObject events, int innerWidth) {
        HubExtras.Community total = EventsView.live(events) ? HubExtras.community(events).orElse(null) : null;
        return new Gift(s.font(), total, goalRow(events), innerWidth);
    }

    private Types types(int width) {
        if (types == null || types.width != width) {
            // The clock above the types and the gap between them take the rest of the window.
            types = Types.of(font, kinds, width, viewportHeight - STAGE_ROOM);
        }
        return types;
    }

    /** Only while an event runs, because without one the stage has no place for it. */
    @Nullable
    private static JsonObject goalRow(JsonObject events) {
        return !EventsView.live(events) ? null : HubData.objects(events, "rewards").stream()
                .filter(row -> HubData.string(row, "name").startsWith(GOAL) && !rewards(row).isEmpty()).findFirst().orElse(null);
    }

    private static List<Reward> rewards(JsonObject row) {
        return HubExtras.parts(row).map(EventBoard::pictured).filter(rewards -> !rewards.isEmpty())
                .orElseGet(() -> Pictures.rewards(HubData.string(row, "value")));
    }

    /** Empty when this client does not know an item, because only the text of the server has its name. */
    private static List<Reward> pictured(HubExtras.Parts parts) {
        List<Reward> rewards = new ArrayList<>();
        if (parts.coins() > 0) {
            rewards.add(new Reward(ShopArt.Icon.COIN, ItemStack.EMPTY, count(parts.coins())));
        }
        if (parts.xp() > 0) {
            rewards.add(new Reward(ShopArt.Icon.XP, ItemStack.EMPTY, count(parts.xp())));
        }
        for (HubExtras.Stack item : parts.items()) {
            ItemStack picture = Pictures.subject(new HubExtras.Subject(HubExtras.Kind.ITEM, item.id()));
            if (picture.isEmpty()) {
                return List.of();
            }
            rewards.add(new Reward(null, picture, count(item.count())));
        }
        return rewards;
    }

    private static String count(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    private static List<String> wrap(Font font, String value, int room) {
        return value.isEmpty() ? List.of()
                : font.getSplitter().splitLines(value, Math.max(1, room), Style.EMPTY).stream().map(FormattedText::getString).toList();
    }

    private static int widest(Font font, List<String> lines) {
        return lines.stream().mapToInt(font::width).max().orElse(0);
    }

    /** Returns the top of the line after these. */
    private static int lines(GuiGraphics g, Font font, List<String> lines, int x, int y, int color) {
        for (String line : lines) {
            ShopArt.text(g, font, line, x, y, 1, color);
            y += LINE;
        }
        return y;
    }

    private static void centered(GuiGraphics g, Font font, List<String> lines, int x, int y, int width, int color) {
        for (String line : lines) {
            ShopArt.text(g, font, line, x + (width - font.width(line)) / 2, y, 1, color);
            y += LINE;
        }
    }

    /** The label is "You" for the player, while the head needs the real name. */
    private record Scorer(String player, String label, String points) {
        static List<Scorer> of(JsonObject events) {
            // The rank is the place in this same list, but it says nothing about the last event.
            double own = EventsView.live(events) ? HubData.number(events, "rank").orElse(0) : 0;
            List<Scorer> scorers = new ArrayList<>();
            for (JsonObject row : EventsView.standings(events)) {
                String player = HubData.string(row, "name");
                scorers.add(new Scorer(player, scorers.size() + 1 == own ? "You" : player, points(HubData.string(row, "value"))));
            }
            return scorers;
        }

        private static String points(String value) {
            if (value.isEmpty() || !value.chars().allMatch(Character::isDigit)) {
                return value;
            }
            return value.equals("1") ? "1 point" : value + " points";
        }
    }

    /** Fourth and fifth place: the points stand beside the name, or below it when they do not fit. */
    private record Runner(Scorer scorer, List<String> name, List<String> points, boolean beside) {
        private static final int HEAD = 10;
        private static final int HEAD_X = 10;
        private static final int TEXT_X = 25;
        private static final int ROW_SPACE = 3;

        static Runner of(Font font, Scorer scorer, int width) {
            int room = width - TEXT_X;
            boolean beside = font.width(scorer.label()) + PAD + font.width(scorer.points()) <= room;
            return new Runner(scorer, wrap(font, scorer.label(), room), wrap(font, scorer.points(), room), beside);
        }

        int height() {
            return (beside ? 1 : name.size() + points.size()) * LINE + ROW_SPACE;
        }

        void draw(GuiGraphics g, Font font, int rank, int x, int y, int width) {
            ShopArt.text(g, font, Integer.toString(rank), x, y, 1, UiPalette.MUTED);
            ShopArt.head(g, font, scorer.player(), x + HEAD_X, y - 1, HEAD);
            int below = lines(g, font, name, x + TEXT_X, y, UiPalette.TEXT);
            int left = beside ? x + width - font.width(scorer.points()) : x + TEXT_X;
            lines(g, font, points, left, beside ? y : below, UiPalette.MUTED);
        }
    }

    /** Who is winning, or how the last event ended. A place that nobody has stays open. */
    private static final class Podium {
        private static final int PLACES = 3;
        private static final int[] COLUMN = {1, 0, 2};
        private static final int MAX_STEP_WIDTH = 64;
        private static final int STEP_GAP = 2;
        private static final int LOWEST_WINNER = 28;
        private static final int USUAL_WINNER = 64;
        private static final int HIGHEST_WINNER = 96;
        private static final int LOWEST_STEP = 15;
        private static final int HEAD = 24;
        private static final int LARGE_HEAD = 32;
        private static final int ROOM_FOR_LARGE = 24;
        private static final int HEAD_SPACE = 2;
        private static final int MOST_BELOW = 12;
        private static final int CROWN_ROOM = 8;
        private static final int LABEL_SPACE = 5;

        private final Font font;
        private final int width;
        private final List<String> heading;
        private final List<String> answer;
        private final int stepWidth;
        private final List<Scorer> scorers;
        private final List<List<String>> names;
        private final List<List<String>> points;
        private final int nameLines;
        private final List<String> none;
        private final List<Runner> runners;
        private final List<String> total;

        Podium(Font font, JsonObject events, int width) {
            this.font = font;
            this.width = width;
            int inner = width - 2 * PAD;
            boolean live = EventsView.live(events);
            String last = HubData.string(events, "lastTitle");
            String solution = live ? "" : HubData.string(events, "lastAnswer");
            String question = EventsView.quiz(events) ? "Who got it right?" : "Who is winning?";
            heading = wrap(font, live ? question : last.isEmpty() ? "Last event" : "Last event: " + last, inner);
            answer = wrap(font, solution.isEmpty() ? "" : "The answer was: " + StringUtils.capitalize(solution), inner);
            stepWidth = Math.min(MAX_STEP_WIDTH, (inner - (PLACES - 1) * STEP_GAP) / PLACES);
            scorers = Scorer.of(events);
            List<Scorer> winners = scorers.stream().limit(PLACES).toList();
            names = winners.stream().map(scorer -> wrap(font, scorer.label(), stepWidth - 2)).toList();
            points = winners.stream().map(scorer -> wrap(font, scorer.points(), stepWidth - 2)).toList();
            nameLines = most(names);
            none = scorers.isEmpty() ? wrap(font, EventsView.emptyPodium(events), inner) : List.of();
            runners = scorers.stream().skip(PLACES).map(scorer -> Runner.of(font, scorer, inner)).toList();
            total = wrap(font, live ? total(HubExtras.whole(events, "scorers").orElse(0)) : "", inner);
        }

        // The server counts only who has points, so this is not everybody who takes part.
        private static String total(long scorers) {
            return scorers == 0 ? "" : scorers == 1 ? "1 player has points" : count(scorers) + " players have points";
        }

        private static int most(List<List<String>> texts) {
            return texts.stream().mapToInt(List::size).max().orElse(0);
        }

        private int top() {
            return PAD + (heading.size() + answer.size()) * LINE + HEADING_SPACE;
        }

        private int labels() {
            return LABEL_SPACE + (none.size() + nameLines + most(points)) * LINE;
        }

        private int bottom() {
            int rows = runners.stream().mapToInt(Runner::height).sum();
            return (rows > 0 ? SPACE + rows : 0) + (total.isEmpty() ? 0 : SPACE + total.size() * LINE) + FOOT;
        }

        int height() {
            return top() + CROWN_ROOM + HEAD + HEAD_SPACE + LOWEST_WINNER + labels() + bottom();
        }

        void draw(GuiGraphics g, Rect area) {
            ShopArt.panel(g, area, UiPalette.RAISED, 0);
            int x = area.x() + PAD;
            int inner = area.width() - 2 * PAD;
            lines(g, font, answer, x, lines(g, font, heading, x, area.y() + PAD, UiPalette.TEXT), UiPalette.GREEN);

            int spare = area.height() - height();
            int usual = Math.min(USUAL_WINNER, LOWEST_WINNER + spare);
            int rest = spare - (usual - LOWEST_WINNER);
            int head = rest >= ROOM_FOR_LARGE ? LARGE_HEAD : HEAD;
            // Most of what is left goes above the winner, so the places below stay with the podium.
            int share = (rest - (head - HEAD)) / 4;
            int floor = area.bottom() - bottom() - labels() - Math.min(MOST_BELOW, share);
            steps(g, area, floor, Math.min(HIGHEST_WINNER, usual + share), head);

            int y = area.bottom() - bottom() + SPACE;
            for (int i = 0; i < runners.size(); i++) {
                runners.get(i).draw(g, font, PLACES + 1 + i, x, y, inner);
                y += runners.get(i).height();
            }
            lines(g, font, total, x, runners.isEmpty() ? y : y + SPACE, UiPalette.MUTED);
        }

        private void steps(GuiGraphics g, Rect area, int floor, int winner, int headSize) {
            int left = area.x() + (area.width() - PLACES * stepWidth - (PLACES - 1) * STEP_GAP) / 2;
            for (int i = 0; i < PLACES; i++) {
                int x = left + COLUMN[i] * (stepWidth + STEP_GAP);
                int height = stepHeight(winner, i);
                Rect head = new Rect(x + (stepWidth - headSize) / 2, floor - height - HEAD_SPACE - headSize, headSize, headSize);
                ShopArt.step(g, font, new Rect(x, floor - height, stepWidth, height), i + 1);
                if (i >= names.size()) {
                    ShopArt.dashed(g, head, UiPalette.DISABLED);
                    continue;
                }
                ShopArt.head(g, font, scorers.get(i).player(), head.x(), head.y(), headSize);
                if (i == 0) {
                    ShopArt.Icon crown = ShopArt.Icon.CROWN;
                    ShopArt.icon(g, crown, head.x() + (headSize - crown.width()) / 2, head.y() - CROWN_ROOM, 1, UiPalette.GOLD);
                }
                centered(g, font, names.get(i), x, floor + LABEL_SPACE, stepWidth, UiPalette.TEXT);
                centered(g, font, points.get(i), x, floor + LABEL_SPACE + nameLines * LINE, stepWidth, UiPalette.MUTED);
            }
            centered(g, font, none, area.x(), floor + LABEL_SPACE, area.width(), UiPalette.MUTED);
        }

        private static int stepHeight(int winner, int index) {
            return switch (index) {
                case 0 -> winner;
                case 1 -> winner * 2 / 3;
                default -> Math.max(LOWEST_STEP, winner * 7 / 16);
            };
        }
    }

    /** One part of a reward: a picture with its amount, or the words of the server when it has no picture. */
    private record Chip(Reward reward, List<String> words, int width, int height) {
        private static final int TEXT_Y = 4;
        private static final int ITEM_SPACE = 3;

        static Chip of(Font font, Reward reward, int room) {
            if (reward.icon() != null) {
                return new Chip(reward, List.of(), ShopArt.chipWidth(font, reward.icon(), reward.text()), ITEM);
            }
            if (!reward.stack().isEmpty()) {
                String amount = "x" + reward.text();
                return new Chip(reward, List.of(amount), ITEM + ITEM_SPACE + font.width(amount), ITEM);
            }
            List<String> words = wrap(font, reward.text(), room);
            return new Chip(reward, words, widest(font, words), Math.max(ITEM, TEXT_Y + words.size() * LINE));
        }

        void draw(GuiGraphics g, Font font, int x, int y) {
            if (reward.icon() != null) {
                int color = reward.icon() == ShopArt.Icon.COIN ? UiPalette.GOLD : UiPalette.GREEN;
                ShopArt.chip(g, font, reward.icon(), reward.text(), x, y + TEXT_Y, color);
                return;
            }
            boolean pictured = !reward.stack().isEmpty();
            ShopArt.item(g, font, reward.stack(), x, y, 1, 0, 0);
            lines(g, font, words, pictured ? x + ITEM + ITEM_SPACE : x, y + TEXT_Y, UiPalette.TEXT);
        }
    }

    /** The parts of a reward side by side, on more lines when there is no room. */
    private record Flow(List<Chip> chips, List<Rect> areas, int height) {
        private static final int SIDE_SPACE = 8;
        private static final int LINE_SPACE = 2;

        /** Keeps to the columns only when all of them fit. */
        static Flow of(List<Chip> chips, List<Integer> columns, int room) {
            boolean aligned = width(columns) <= room;
            List<Rect> areas = new ArrayList<>();
            int x = 0;
            int y = 0;
            int bottom = 0;
            for (int i = 0; i < chips.size(); i++) {
                Chip chip = chips.get(i);
                if (x > 0 && x + chip.width() > room) {
                    x = 0;
                    y = bottom + LINE_SPACE;
                }
                areas.add(new Rect(x, y, chip.width(), chip.height()));
                bottom = Math.max(bottom, y + chip.height());
                x += (aligned ? columns.get(i) : chip.width()) + SIDE_SPACE;
            }
            return new Flow(chips, areas, bottom);
        }

        static Flow of(List<Chip> chips, int room) {
            return of(chips, chips.stream().map(Chip::width).toList(), room);
        }

        static int width(List<Integer> columns) {
            return columns.stream().mapToInt(Integer::intValue).sum() + Math.max(0, columns.size() - 1) * SIDE_SPACE;
        }

        void draw(GuiGraphics g, Font font, int x, int y) {
            for (int i = 0; i < chips.size(); i++) {
                chips.get(i).draw(g, font, x + areas.get(i).x(), y + areas.get(i).y());
            }
        }
    }

    /** A row of the server; the tip has its words, because a picture does not name the item. */
    private record Prize(String name, int medal, List<String> tip, List<Chip> chips) {
        static Prize of(Font font, JsonObject row, int room) {
            String name = HubData.string(row, "name");
            int medal = switch (name) {
                case "1st place" -> 1;
                case "2nd place" -> 2;
                case "3rd place" -> 3;
                default -> 0;
            };
            int chipRoom = medal > 0 ? room - Prizes.MEDAL - Flow.SIDE_SPACE : room;
            return new Prize(name, medal, wrap(font, HubData.string(row, "value"), TIP_WIDTH),
                    rewards(row).stream().map(reward -> Chip.of(font, reward, chipRoom)).toList());
        }
    }

    private static final class Prizes {
        private static final int MEDAL = 14;
        private static final int ROW_PAD = 6;
        private static final int ROW_SPACE = 3;
        private static final int CHIP_Y = 3;
        private static final int NAME_Y = 2;

        /** Without lines for the name it stands beside the reward. */
        private record Row(Prize prize, List<String> above, Flow flow, int left, int height) {
        }

        private final Font font;
        private final int width;
        private final List<String> heading;
        private final List<Row> rows;
        private final int height;

        Prizes(Font font, List<JsonObject> sent, int width) {
            this.font = font;
            this.width = width;
            int room = width - 2 * PAD - 2 * ROW_PAD;
            heading = wrap(font, "What can you win?", width - 2 * PAD);
            List<Prize> prizes = sent.stream().map(row -> Prize.of(font, row, room)).toList();
            List<Integer> columns = columns(prizes);
            int medal = prizes.stream().anyMatch(prize -> prize.medal() > 0) ? MEDAL : 0;
            int name = prizes.stream().filter(prize -> prize.medal() == 0).mapToInt(prize -> font.width(prize.name())).max().orElse(0);
            boolean beside = Math.max(medal, name) + Flow.SIDE_SPACE + Flow.width(columns) <= room;
            int left = (beside ? Math.max(medal, name) : medal) + Flow.SIDE_SPACE;
            rows = prizes.stream().map(prize -> beside || prize.medal() > 0
                    ? beside(prize, columns, left, room) : below(font, prize, columns, room)).toList();
            height = PAD + heading.size() * LINE + HEADING_SPACE + rows.stream().mapToInt(Row::height).sum()
                    + (rows.size() - 1) * ROW_SPACE + FOOT;
        }

        /** The widest part at each place, so that coins stand under coins. */
        private static List<Integer> columns(List<Prize> prizes) {
            int most = prizes.stream().mapToInt(prize -> prize.chips().size()).max().orElse(0);
            return IntStream.range(0, most).map(i -> prizes.stream().filter(prize -> prize.chips().size() > i)
                    .mapToInt(prize -> prize.chips().get(i).width()).max().orElse(0)).boxed().toList();
        }

        private static Row beside(Prize prize, List<Integer> columns, int left, int room) {
            Flow flow = Flow.of(prize.chips(), columns, room - left);
            return new Row(prize, List.of(), flow, left, flow.height() + 2 * CHIP_Y);
        }

        private static Row below(Font font, Prize prize, List<Integer> columns, int room) {
            List<String> above = wrap(font, prize.name(), room);
            Flow flow = Flow.of(prize.chips(), columns, room);
            return new Row(prize, above, flow, 0, above.size() * LINE + flow.height() + NAME_Y);
        }

        void draw(BetterUiScreen s, Rect area) {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, area, UiPalette.RAISED, 0);
            int y = lines(g, font, heading, area.x() + PAD, area.y() + PAD, UiPalette.TEXT) + HEADING_SPACE;
            for (Row row : rows) {
                Rect place = new Rect(area.x() + PAD, y, area.width() - 2 * PAD, row.height());
                ShopArt.panel(g, place, UiPalette.BACKDROP, 0);
                draw(g, row, place.x() + ROW_PAD, y);
                s.hit(place, row.prize().name(), row.prize().tip(), null);
                y += row.height() + ROW_SPACE;
            }
        }

        private void draw(GuiGraphics g, Row row, int x, int y) {
            if (!row.above().isEmpty()) {
                int below = lines(g, font, row.above(), x, y + NAME_Y, UiPalette.TEXT);
                row.flow().draw(g, font, x, below - 1);
                return;
            }
            if (row.prize().medal() > 0) {
                ShopArt.step(g, font, new Rect(x, y + CHIP_Y, MEDAL, ITEM), row.prize().medal());
            } else {
                ShopArt.text(g, font, row.prize().name(), x, y + CHIP_Y + Chip.TEXT_Y, 1, UiPalette.TEXT);
            }
            row.flow().draw(g, font, x + row.left(), y + CHIP_Y);
        }
    }

    /** What all players reach together. Older servers send only the reward, so then there is no bar. */
    static final class Gift {
        private static final int BUNDLE = 24;
        private static final int BUNDLE_SPACE = 6;
        private static final int BAR = 10;
        private static final int BAR_SPACE = 6;
        private static final int TEXT_SPACE = 8;
        private static final int PIECES = 20;
        private static final String TITLE = "Together";

        private final Font font;
        @Nullable
        private final HubExtras.Community total;
        @Nullable
        private final Prize prize;
        private final String amount;
        private final List<String> amountLines;
        private final boolean oneLine;
        private final int barY;
        private final List<String> text;
        private final int textY;
        private final Flow flow;
        private final int height;

        private Gift(Font font, @Nullable HubExtras.Community total, @Nullable JsonObject row, int width) {
            this.font = font;
            this.total = total;
            int room = total == null ? width - BUNDLE - BUNDLE_SPACE : width;
            prize = row == null ? null : Prize.of(font, row, room);
            flow = Flow.of(prize == null ? List.of() : prize.chips(), room);
            amount = total == null ? "" : count(total.points()) + " of " + count(total.goal()) + " points";
            oneLine = font.width(TITLE) + PAD + font.width(amount) <= width;
            amountLines = wrap(font, amount, width);
            barY = (oneLine ? 1 : 1 + amountLines.size()) * LINE + BAR_SPACE;
            text = prize == null ? List.of() : wrap(font, total == null ? prize.name() : promise(total), room);
            textY = total == null ? 0 : barY + BAR + TEXT_SPACE;
            if (prize == null) {
                height = total == null ? 0 : barY + BAR;
            } else {
                height = Math.max(BUNDLE, textY + text.size() * LINE + 2 + flow.height());
            }
        }

        // The server pays this to who scored, so not to everybody who is online.
        private static String promise(HubExtras.Community total) {
            return total.points() >= total.goal() ? "Goal reached! Everyone with points gets"
                    : "Reach " + count(total.goal()) + " together and everyone with points gets";
        }

        /** Exact at the width it was made for; 0 when there is no community goal. */
        int height() {
            return height;
        }

        void draw(BetterUiScreen s, Rect area) {
            if (height == 0) {
                return;
            }
            GuiGraphics g = s.graphics();
            int x = area.x();
            if (total != null) {
                progress(g, area, total);
            }
            if (prize == null) {
                return;
            }
            // Beside the bar the gift is what waits at its end; without a bar it stands in front of the words.
            int bundleX = total == null ? x : area.right() - BUNDLE;
            int bundleY = total == null ? area.y() : area.y() + barY + (BAR - BUNDLE) / 2;
            ShopArt.item(g, font, Pictures.item("minecraft:bundle"), bundleX, bundleY, (float) BUNDLE / ITEM, 0, 0);
            int left = total == null ? x + BUNDLE + BUNDLE_SPACE : x;
            int below = lines(g, font, text, left, area.y() + textY, total == null ? UiPalette.TEXT : UiPalette.MUTED);
            flow.draw(g, font, left, below + 2);

            List<String> tip = new ArrayList<>(prize.tip());
            if (!amount.isEmpty()) {
                tip.addFirst(amount);
            }
            s.hit(new Rect(x, area.y(), area.width(), height), prize.name(), tip, null);
        }

        private void progress(GuiGraphics g, Rect area, HubExtras.Community total) {
            ShopArt.text(g, font, TITLE, area.x(), area.y(), 1, UiPalette.TEXT);
            lines(g, font, amountLines, oneLine ? area.right() - font.width(amount) : area.x(), oneLine ? area.y() : area.y() + LINE,
                    UiPalette.MUTED);
            int width = prize == null ? area.width() : area.width() - BUNDLE - SPACE;
            int pieces = Math.min(PIECES, total.goal());
            ShopArt.pieces(g, new Rect(area.x(), area.y() + barY, width, BAR), filled(total, pieces), pieces, UiPalette.GOLD);
        }

        /** Full only when the goal is reached, and a little is never hidden. */
        private static int filled(HubExtras.Community total, int pieces) {
            long share = (long) total.points() * pieces / total.goal();
            return Math.clamp(share, total.points() > 0 ? 1 : 0, pieces);
        }
    }

    private record Kind(ItemStack picture, String name, String about) {
        static Kind of(JsonObject type) {
            String id = HubData.string(type, "id");
            String name = HubData.string(type, "name");
            return new Kind(Pictures.event(id, name), name, about(id, name, HubData.string(type, "about")));
        }

        /** The server explains how to answer in chat, but this page has an answer box. */
        private static String about(String id, String name, String sent) {
            if (!sent.contains("in chat")) {
                return sent;
            }
            // Only without an id does the name say which event it is.
            if (id.equals("trivia") || id.isEmpty() && name.equals("Trivia")) {
                return "Type the answer to a question.";
            }
            if (id.equals("word_scramble") || id.isEmpty() && name.equals("Word Scramble")) {
                return "Put the letters in order and type the word.";
            }
            return sent;
        }
    }

    /** A gallery with a large picture per type of event. The explanation is always in the tip, and in view when there is room. */
    private static final class Types {
        private static final int LARGE = 64;
        private static final int MEDIUM = 48;
        private static final int LEAST_BESIDE = 180;
        private static final int LEAST_BELOW = 88;
        private static final int SIDE_SPACE = 8;
        private static final int TEXT_SPACE = 6;
        private static final int NAME_SPACE = 2;

        private record Tile(Kind kind, List<String> name, List<String> about, List<String> tip) {
            int lines() {
                return name.size() + about.size();
            }
        }

        private final Font font;
        private final int width;
        private final int picture;
        private final boolean beside;
        private final int tileWidth;
        private final List<String> heading;
        private final List<List<Tile>> rows = new ArrayList<>();
        private final int height;

        /** With the words beside the picture the explanation is in view, else there is only the name below it. */
        private Types(Font font, List<Kind> kinds, int width, int picture, boolean beside) {
            this.font = font;
            this.width = width;
            this.picture = picture;
            this.beside = beside;
            int inner = width - 2 * PAD;
            int most = Math.clamp((inner + SIDE_SPACE) / ((beside ? LEAST_BESIDE : LEAST_BELOW) + SIDE_SPACE), 1, kinds.size());
            // Fewer columns with the same number of rows leave a smaller hole and give more room.
            int columns = Math.ceilDiv(kinds.size(), Math.ceilDiv(kinds.size(), most));
            tileWidth = (inner - (columns - 1) * SIDE_SPACE) / columns;
            int room = beside ? tileWidth - picture - TEXT_SPACE : tileWidth;
            heading = wrap(font, "What could come next?", inner);
            List<Tile> tiles = kinds.stream().map(kind -> new Tile(kind, wrap(font, kind.name(), room),
                    beside ? wrap(font, kind.about(), room) : List.of(), wrap(font, kind.about(), TIP_WIDTH))).toList();
            for (int from = 0; from < tiles.size(); from += columns) {
                rows.add(tiles.subList(from, Math.min(tiles.size(), from + columns)));
            }
            height = PAD + heading.size() * LINE + HEADING_SPACE + rows.stream().mapToInt(row -> height(row, picture, beside)).sum()
                    + (rows.size() - 1) * SPACE + FOOT;
        }

        /** The largest pictures that fit in the room, with the explanations when those fit too. */
        static Types of(Font font, List<Kind> kinds, int width, int room) {
            if (kinds.stream().anyMatch(kind -> !kind.about().isEmpty())) {
                Types explained = new Types(font, kinds, width, LARGE, true);
                if (explained.height <= room) {
                    return explained;
                }
            }
            Types large = new Types(font, kinds, width, LARGE, false);
            return large.height <= room ? large : new Types(font, kinds, width, MEDIUM, false);
        }

        private static int height(List<Tile> row, int picture, boolean beside) {
            int words = row.stream().mapToInt(Tile::lines).max().orElse(0) * LINE;
            return beside ? Math.max(picture, words) : picture + NAME_SPACE + words;
        }

        void draw(BetterUiScreen s, Rect area) {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, area, UiPalette.RAISED, 0);
            int y = lines(g, font, heading, area.x() + PAD, area.y() + PAD, UiPalette.TEXT) + HEADING_SPACE;
            int spare = (area.height() - height) / rows.size();
            for (List<Tile> row : rows) {
                int height = height(row, picture, beside) + spare;
                int used = row.size() * (tileWidth + SIDE_SPACE) - SIDE_SPACE;
                int left = area.x() + (beside ? PAD : (area.width() - used) / 2);
                for (int i = 0; i < row.size(); i++) {
                    Rect place = new Rect(left + i * (tileWidth + SIDE_SPACE), y, tileWidth, height);
                    if (beside) {
                        beside(g, row.get(i), place);
                    } else {
                        below(g, row.get(i), place, y + spare / 2);
                    }
                    if (!row.get(i).tip().isEmpty()) {
                        s.hit(place, row.get(i).kind().name(), row.get(i).tip(), null);
                    }
                }
                y += height + SPACE;
            }
        }

        private void beside(GuiGraphics g, Tile tile, Rect place) {
            picture(g, tile, place.x(), place.y() + (place.height() - picture) / 2);
            int x = place.x() + picture + TEXT_SPACE;
            int y = place.y() + (place.height() - tile.lines() * LINE) / 2 + 1;
            lines(g, font, tile.about(), x, lines(g, font, tile.name(), x, y, UiPalette.TEXT), UiPalette.MUTED);
        }

        private void below(GuiGraphics g, Tile tile, Rect place, int top) {
            picture(g, tile, place.x() + (place.width() - picture) / 2, top);
            centered(g, font, tile.name(), place.x(), top + picture + NAME_SPACE, place.width(), UiPalette.TEXT);
        }

        private void picture(GuiGraphics g, Tile tile, int x, int y) {
            ShopArt.item(g, font, tile.kind().picture(), x, y, (float) picture / ITEM, 0, 0);
        }
    }
}
