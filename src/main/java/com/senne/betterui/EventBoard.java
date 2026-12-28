package com.senne.betterui;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.senne.betterui.EventsView.Part;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.Pictures.Reward;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

/**
 * The results and what can be won, on one board beside a running event. Between events the page places the results, the
 * prizes and what could come next itself. The stage borrows the community goal.
 */
final class EventBoard implements Part {
    static final int GAP = 6;
    private static final int SPLIT_WIDTH = 396;
    private static final int PAD = 10;
    private static final int FOOT = 6;
    private static final int LINE = 10;
    private static final int HEADING_SPACE = 5;
    private static final int SPACE = 4;
    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final int TIP_WIDTH = 200;
    private static final int NO_PLACE = -1;
    private static final String GOAL = "Community goal";
    private static final String RANKING = "ranking";
    private static final String FINISH = "finish";
    private static final String ANSWER = "answer";
    private static final List<String> MODES = List.of(RANKING, FINISH, ANSWER);
    /** In the order of the modes. */
    private static final List<String> TITLES = List.of("Most points wins", "Finish the list", "Right answer");
    private static final String PRIZES = "What can you win?";

    private final boolean split;
    private final int resultsWidth;
    private final Part results;
    @Nullable
    private final Part prizes;

    EventBoard(Font font, JsonObject events, int width) {
        List<JsonObject> rows = rows(events);
        split = width >= SPLIT_WIDTH && !rows.isEmpty();
        resultsWidth = split ? (width - GAP) / 2 : width;
        results = results(font, events, resultsWidth);
        prizes = rows.isEmpty() ? null : list(font, events, rows, split ? width - GAP - resultsWidth : width);
    }

    static Part results(Font font, JsonObject events, int width) {
        return Winners.sent(events) ? new Winners(font, events, width) : new Podium(font, events, width);
    }

    /** A card per kind of event, as large as the room allows; a list for an older server and where a card is too narrow. */
    static Part prizes(Font font, JsonObject events, int width, int room) {
        List<JsonObject> rows = rows(events);
        if (rows.isEmpty()) {
            return Part.NOTHING;
        }
        Cards cards = rows.stream().allMatch(row -> MODES.contains(mode(row))) ? Cards.of(font, events, rows, width, room) : null;
        return cards == null ? list(font, events, rows, width) : cards;
    }

    /** What could come next, compact enough for the room if that is possible. */
    static Part types(Font font, JsonObject events, int width, int room) {
        List<Kind> kinds = kinds(events);
        return kinds.isEmpty() ? Part.NOTHING : Types.of(font, kinds, width, room);
    }

    static boolean hasTypes(JsonObject events) {
        return !kinds(events).isEmpty();
    }

    /** The least height at which everything fits. */
    @Override
    public int height() {
        if (prizes == null) {
            return results.height();
        }
        return split ? Math.max(results.height(), prizes.height()) : results.height() + GAP + prizes.height();
    }

    /** Fills the area, which is at least {@link #height} high. */
    @Override
    public void draw(BetterUiScreen s, Rect area) {
        if (prizes == null) {
            results.draw(s, area);
        } else if (split) {
            int left = resultsWidth + GAP;
            results.draw(s, new Rect(area.x(), area.y(), resultsWidth, area.height()));
            prizes.draw(s, new Rect(area.x() + left, area.y(), area.width() - left, area.height()));
        } else {
            int need = prizes.height();
            int rest = area.height() - GAP - need;
            results.draw(s, new Rect(area.x(), area.y(), area.width(), rest));
            prizes.draw(s, new Rect(area.x(), area.y() + rest + GAP, area.width(), need));
        }
    }

    /** The community goal of the running event, to be drawn on the panel of the stage. */
    static Gift community(BetterUiScreen s, JsonObject events, int innerWidth) {
        boolean shared = EventsView.live(events) && !EventsView.ranking(events);
        HubExtras.Community total = shared ? HubExtras.community(events).orElse(null) : null;
        return new Gift(s.font(), total, shared ? goalRow(events) : null, innerWidth);
    }

    /** What everyone with a point gets in a points event, for the stage; without height when the server does not tell. */
    static Flow takePart(Font font, JsonObject events, int innerWidth) {
        return takePart(font, events, innerWidth, ITEM);
    }

    /** The items are drawn at this size; coins and XP keep theirs. */
    static Flow takePart(Font font, JsonObject events, int innerWidth, int itemSize) {
        List<Chip> chips = HubData.objects(events, "rewards").stream().filter(row -> mode(row).equals(RANKING) && place(row) == 0)
                .findFirst().map(row -> Chip.of(font, row, itemSize, innerWidth)).orElse(List.of());
        return Flow.of(chips, innerWidth);
    }

    /** The prizes without the one that is on the stage. */
    private static List<JsonObject> rows(JsonObject events) {
        JsonObject onStage = goalRow(events);
        return HubData.objects(events, "rewards").stream().filter(row -> row != onStage && !rewards(row).isEmpty()).toList();
    }

    private static List<Kind> kinds(JsonObject events) {
        return HubData.objects(events, "types").stream().map(Kind::of).filter(kind -> !kind.name().isEmpty()).toList();
    }

    /** Only while an event runs, because without one the stage has no place for it. */
    @Nullable
    private static JsonObject goalRow(JsonObject events) {
        return !EventsView.live(events) ? null : HubData.objects(events, "rewards").stream()
                .filter(row -> HubData.string(row, "name").startsWith(GOAL) && !rewards(row).isEmpty()).findFirst().orElse(null);
    }

    /** Only newer servers tell which kind of event a row is for. */
    private static Part list(Font font, JsonObject events, List<JsonObject> rows, int width) {
        return rows.stream().anyMatch(row -> MODES.contains(mode(row))) ? new Groups(font, events, rows, width) : new Prizes(font, rows, width);
    }

    private static String mode(JsonObject row) {
        return HubData.string(row, "mode");
    }

    private static long place(JsonObject row) {
        return HubExtras.whole(row, "place").orElse(NO_PLACE);
    }

    /** What is left of the last event stays in the snapshot while the next one runs. */
    private static boolean after(JsonObject events, String mode) {
        return !EventsView.live(events) && HubData.string(events, "lastMode").equals(mode);
    }

    /** The prize with the same parts also has the words of the server; empty when nothing was sent. */
    private static JsonObject earned(JsonObject events) {
        JsonObject unnamed = new JsonObject();
        JsonObject parts = HubData.section(events, "lastReward");
        if (parts == null) {
            return unnamed;
        }
        unnamed.add("parts", parts);
        return HubData.objects(events, "rewards").stream().filter(row -> parts.equals(row.get("parts"))).findFirst().orElse(unnamed);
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

    /** What the results are about, with the answer of a quiz that is over. */
    private record Title(List<String> heading, List<String> answer) {
        static Title of(Font font, JsonObject events, int room) {
            boolean live = EventsView.live(events);
            String last = HubData.string(events, "lastTitle");
            String solution = live ? "" : HubData.string(events, "lastAnswer");
            String question = EventsView.quiz(events) ? "Who got it right?" : "Who is winning?";
            return new Title(wrap(font, live ? question : last.isEmpty() ? "Last event" : "Last event: " + last, room),
                    wrap(font, solution.isEmpty() ? "" : "The answer was: " + StringUtils.capitalize(solution), room));
        }

        /** From the top of the panel to what stands below. */
        int height() {
            return PAD + (heading.size() + answer.size()) * LINE + HEADING_SPACE;
        }

        void draw(GuiGraphics g, Font font, Rect area) {
            int x = area.x() + PAD;
            lines(g, font, answer, x, lines(g, font, heading, x, area.y() + PAD, UiPalette.TEXT), UiPalette.GREEN);
        }
    }

    /** The label is "You" for the player, while the head needs the real name. */
    private record Scorer(int place, String player, String label, String points) {
        /** The own place counts in this same list; 0 when it is not known. */
        static List<Scorer> of(JsonObject events, long own) {
            List<JsonObject> rows = EventsView.standings(events);
            boolean podium = after(events, RANKING);
            boolean placed = podium && rows.stream().anyMatch(row -> row.has("place"));
            List<Scorer> scorers = new ArrayList<>();
            for (JsonObject row : rows) {
                long place = placed ? HubExtras.whole(row, "place").orElse(0) : scorers.size() + 1;
                if (podium && (place < 1 || place > Podium.PLACES || scorers.stream().anyMatch(s -> s.place() == place))) {
                    continue;
                }
                String player = HubData.string(row, "name");
                scorers.add(new Scorer((int) place, player, place == own ? "You" : player, points(HubData.string(row, "value"))));
            }
            if (placed) {
                scorers.sort(Comparator.comparingInt(Scorer::place));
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

    /** What this player reached in the last points event, only from what the server says about them. */
    private record Own(int rank, List<String> praise, Line score) {
        @Nullable
        static Own of(Font font, JsonObject events, int room) {
            int rank = Math.clamp(HubExtras.whole(events, "lastRank").orElse(0), 0, Integer.MAX_VALUE);
            OptionalLong points = HubExtras.whole(events, "lastScore");
            if (!after(events, RANKING) || rank == 0 || points.isEmpty()) {
                return null;
            }
            long all = HubExtras.whole(events, "lastScorers").orElse(0);
            String among = all > 1 && all >= rank ? " of " + count(all) : "";
            JsonObject reward = earned(events);
            Award score = new Award(0, List.of(Scorer.points(Long.toString(points.getAsLong()))), 0, ITEM, "Your reward",
                    wrap(font, HubData.string(reward, "value"), TIP_WIDTH), Chip.of(font, reward, ITEM, room));
            return new Own(rank, wrap(font, "Well done, you came " + EventStage.ordinal(rank) + among + "!", room),
                    Line.table(font, List.of(score), room).getFirst());
        }

        int height() {
            return praise.size() * LINE + score.height();
        }

        void draw(BetterUiScreen s, int x, int y, int width) {
            score.draw(s, x, lines(s.graphics(), s.font(), praise, x, y, UiPalette.GOLD), width);
        }
    }

    /** Who is winning, or how the last event ended. A place that nobody has stays open. */
    private static final class Podium implements Part {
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
        private final Title title;
        private final int stepWidth;
        private final List<Scorer> scorers;
        private final List<List<String>> names;
        private final List<List<String>> points;
        private final int nameLines;
        private final List<String> none;
        private final List<Runner> runners;
        @Nullable
        private final Own own;
        private final List<String> total;

        Podium(Font font, JsonObject events, int width) {
            this.font = font;
            int inner = width - 2 * PAD;
            title = Title.of(font, events, inner);
            stepWidth = Math.min(MAX_STEP_WIDTH, (inner - (PLACES - 1) * STEP_GAP) / PLACES);
            own = Own.of(font, events, inner);
            long live = EventsView.live(events) ? HubExtras.whole(events, "rank").orElse(0) : 0;
            scorers = Scorer.of(events, own == null ? live : own.rank());
            List<Scorer> winners = scorers.stream().limit(PLACES).toList();
            names = winners.stream().map(scorer -> wrap(font, scorer.label(), stepWidth - 2)).toList();
            points = winners.stream().map(scorer -> wrap(font, scorer.points(), stepWidth - 2)).toList();
            nameLines = most(names);
            none = scorers.isEmpty() ? wrap(font, EventsView.emptyPodium(events), inner) : List.of();
            runners = scorers.stream().skip(PLACES).map(scorer -> Runner.of(font, scorer, inner)).toList();
            total = wrap(font, own == null ? total(events) : "", inner);
        }

        // The server counts only who has points, so this is not everybody who takes part.
        private static String total(JsonObject events) {
            boolean live = EventsView.live(events);
            long scorers = live || after(events, RANKING) ? HubExtras.whole(events, live ? "scorers" : "lastScorers").orElse(0) : 0;
            if (scorers == 0) {
                return "";
            }
            String players = scorers == 1 ? "1 player" : count(scorers) + " players";
            return players + (!live ? " scored" : scorers == 1 ? " has points" : " have points");
        }

        private static int most(List<List<String>> texts) {
            return texts.stream().mapToInt(List::size).max().orElse(0);
        }

        private int labels() {
            return LABEL_SPACE + (none.size() + nameLines + most(points)) * LINE;
        }

        private int bottom() {
            int rows = runners.stream().mapToInt(Runner::height).sum();
            return (rows > 0 ? SPACE + rows : 0) + (own == null ? 0 : SPACE + own.height())
                    + (total.isEmpty() ? 0 : SPACE + total.size() * LINE) + FOOT;
        }

        @Override
        public int height() {
            return title.height() + CROWN_ROOM + HEAD + HEAD_SPACE + LOWEST_WINNER + labels() + bottom();
        }

        @Override
        public void draw(BetterUiScreen s, Rect area) {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, area, UiPalette.RAISED, 0);
            title.draw(g, font, area);
            int x = area.x() + PAD;
            int inner = area.width() - 2 * PAD;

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
            y += runners.isEmpty() ? 0 : SPACE;
            if (own != null) {
                own.draw(s, x, y, inner);
            }
            lines(g, font, total, x, y, UiPalette.MUTED);
        }

        private void steps(GuiGraphics g, Rect area, int floor, int winner, int headSize) {
            int left = area.x() + (area.width() - PLACES * stepWidth - (PLACES - 1) * STEP_GAP) / 2;
            int row = 0;
            for (int i = 0; i < PLACES; i++) {
                int x = left + COLUMN[i] * (stepWidth + STEP_GAP);
                int height = stepHeight(winner, i);
                Rect head = new Rect(x + (stepWidth - headSize) / 2, floor - height - HEAD_SPACE - headSize, headSize, headSize);
                ShopArt.step(g, font, new Rect(x, floor - height, stepWidth, height), i + 1);
                if (row >= names.size() || scorers.get(row).place() != i + 1) {
                    ShopArt.dashed(g, head, UiPalette.DISABLED);
                    continue;
                }
                ShopArt.head(g, font, scorers.get(row).player(), head.x(), head.y(), headSize);
                if (i == 0) {
                    ShopArt.Icon crown = ShopArt.Icon.CROWN;
                    ShopArt.icon(g, crown, head.x() + (headSize - crown.width()) / 2, head.y() - CROWN_ROOM, 1, UiPalette.GOLD);
                }
                centered(g, font, names.get(row), x, floor + LABEL_SPACE, stepWidth, UiPalette.TEXT);
                centered(g, font, points.get(row), x, floor + LABEL_SPACE + nameLines * LINE, stepWidth, UiPalette.MUTED);
                row++;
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

    /** Everyone who finished the list or had it right got the same, so nobody stands higher. */
    private static final class Winners implements Part {
        private static final int FLOOR = 3;

        private final Font font;
        private final Title title;
        private final List<String> players;
        private final int cell;
        private final List<List<String>> names;
        private final int nameRoom;
        private final String more;
        private final List<String> total;
        private final List<String> tip;

        Winners(Font font, JsonObject events, int width) {
            this.font = font;
            int inner = width - 2 * PAD;
            title = Title.of(font, events, inner);
            players = winners(events);
            long all = HubExtras.whole(events, "lastWinners").orElse(0);
            long hidden = players.isEmpty() ? 0 : all - players.size();
            more = hidden == 0 ? "" : "+" + count(hidden);
            int columns = Math.max(1, players.size());
            int room = Math.min(Podium.MAX_STEP_WIDTH, (inner - moreRoom() - (columns - 1) * SPACE) / columns);
            cell = room;
            List<List<String>> wrapped = players.stream().map(player -> wrap(font, player, room - 2)).toList();
            boolean named = players.size() <= Podium.PLACES || wrapped.stream().allMatch(name -> name.size() == 1);
            names = named ? wrapped : List.of();
            nameRoom = names.isEmpty() ? 0 : Podium.LABEL_SPACE + Podium.most(names) * LINE;
            tip = named ? List.of() : wrap(font, String.join(", ", players) + (hidden == 0 ? "" : " and " + count(hidden) + " more"), TIP_WIDTH);
            String what = after(events, ANSWER) ? "had it right" : "finished the list";
            total = wrap(font, all == 0 ? "Nobody " + what + " this time" : (all == 1 ? "1 player " : count(all) + " players ") + what, inner);
        }

        /** Points do not tell who won, so without these fields the podium stays. */
        static boolean sent(JsonObject events) {
            OptionalLong all = HubExtras.whole(events, "lastWinners");
            return (after(events, FINISH) || after(events, ANSWER)) && all.isPresent() && winners(events).size() <= all.getAsLong()
                    && EventsView.standings(events).stream().allMatch(row -> row.get("won") instanceof JsonPrimitive won && won.isBoolean());
        }

        private static List<String> winners(JsonObject events) {
            return EventsView.standings(events).stream().filter(row -> HubData.string(row, "won").equals("true"))
                    .map(row -> HubData.string(row, "name")).toList();
        }

        private int moreRoom() {
            return more.isEmpty() ? 0 : SPACE + font.width(more);
        }

        @Override
        public int height() {
            int heads = players.isEmpty() ? 0 : Podium.HEAD + Podium.HEAD_SPACE + FLOOR + nameRoom + HEADING_SPACE;
            return title.height() + heads + total.size() * LINE + FOOT;
        }

        @Override
        public void draw(BetterUiScreen s, Rect area) {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, area, UiPalette.RAISED, 0);
            title.draw(g, font, area);
            int spare = area.height() - height();
            int y = area.y() + title.height();
            if (players.isEmpty()) {
                y += spare / 2;
            } else {
                boolean large = cell >= Podium.LARGE_HEAD && spare >= Podium.ROOM_FOR_LARGE;
                int head = large ? Podium.LARGE_HEAD : Math.min(cell, Podium.HEAD);
                y = heads(s, area, y + (spare - (large ? head - Podium.HEAD : 0)) / 2, head);
            }
            centered(g, font, total, area.x(), y, area.width(), UiPalette.TEXT);
        }

        /** Returns the top of what stands below. */
        private int heads(BetterUiScreen s, Rect area, int top, int head) {
            GuiGraphics g = s.graphics();
            int width = players.size() * (cell + SPACE) - SPACE;
            int left = area.x() + (area.width() - width - moreRoom()) / 2;
            int floor = top + head + Podium.HEAD_SPACE;
            for (int i = 0; i < players.size(); i++) {
                int x = left + i * (cell + SPACE);
                ShopArt.head(g, font, players.get(i), x + (cell - head) / 2, top, head);
                if (!names.isEmpty()) {
                    centered(g, font, names.get(i), x, floor + FLOOR + Podium.LABEL_SPACE, cell, UiPalette.TEXT);
                }
            }
            ShopArt.panel(g, new Rect(left, floor, width, FLOOR), UiPalette.GREEN, 0);
            ShopArt.text(g, font, more, left + width + SPACE, top + (head - GLYPH) / 2, 1, UiPalette.MUTED);
            if (!tip.isEmpty()) {
                s.hit(new Rect(left, top, width + moreRoom(), floor + FLOOR - top), String.join(" ", total), tip, null);
            }
            return floor + FLOOR + nameRoom + HEADING_SPACE;
        }
    }

    /** One part of a reward: a picture with its amount, or the words of the server when it has no picture. */
    private record Chip(Reward reward, List<String> words, int size, float scale, int lead, int width, int height) {
        private static final int PICTURE_SPACE = 3;

        static Chip of(Font font, Reward reward, int size, int room) {
            if (reward.icon() != null) {
                return pictured(font, reward, reward.text(), size, 1, reward.icon().width() + PICTURE_SPACE);
            }
            if (!reward.stack().isEmpty()) {
                return pictured(font, reward, "x" + reward.text(), size, 1, size + PICTURE_SPACE);
            }
            List<String> words = wrap(font, reward.text(), room);
            return new Chip(reward, words, size, 1, 0, widest(font, words), Math.max(size, textY(size) + words.size() * LINE));
        }

        /** With the amount at this scale beside a whole item; coins and XP are only as high as their amount. */
        static Chip scaled(Font font, Reward reward, float scale, int room) {
            if (reward.icon() != null) {
                return pictured(font, reward, reward.text(), Math.round(GLYPH * scale), scale, reward.icon().width() + Ui.TIGHT);
            }
            return reward.stack().isEmpty() ? of(font, reward, GLYPH, room)
                    : pictured(font, reward, "x" + reward.text(), ITEM, scale, ITEM + Ui.TIGHT);
        }

        private static Chip pictured(Font font, Reward reward, String amount, int size, float scale, int lead) {
            return new Chip(reward, List.of(amount), size, scale, lead, lead + Math.round(font.width(amount) * scale), size);
        }

        static List<Chip> of(Font font, JsonObject row, int size, int room) {
            return rewards(row).stream().map(reward -> of(font, reward, size, room)).toList();
        }

        /** Puts one line in the middle of a picture of this size. */
        static int textY(int size) {
            return (size - GLYPH) / 2;
        }

        /** What it needs when its amount starts here; words without a picture always start at the left. */
        int width(int amountX) {
            return lead == 0 ? width : amountX + width - lead;
        }

        void draw(GuiGraphics g, Font font, int x, int y, int amountX) {
            int pictureX = x + (amountX - lead) / 2;
            int digits = Math.round(GLYPH * scale);
            int textY = y + (size - digits) / 2;
            int color = UiPalette.TEXT;
            ShopArt.Icon icon = reward.icon();
            if (icon != null) {
                color = icon == ShopArt.Icon.COIN ? UiPalette.GOLD : UiPalette.GREEN;
                ShopArt.icon(g, icon, pictureX, textY + Math.floorDiv(digits - icon.height(), 2), 1, color);
            } else {
                ShopArt.item(g, font, reward.stack(), pictureX, y, (float) size / ITEM, 0, 0);
            }
            for (String line : words) {
                ShopArt.text(g, font, line, lead == 0 ? x : x + amountX, textY, scale, color);
                textY += LINE;
            }
        }
    }

    /** One place in the rows of prizes: the pictures share their middle and the amounts their left edge. */
    private record Column(int amountX, int width) {
        static Column of(List<Chip> chips) {
            int amountX = chips.stream().mapToInt(Chip::lead).max().orElse(0);
            return new Column(amountX, chips.stream().mapToInt(chip -> chip.width(amountX)).max().orElse(0));
        }
    }

    /** The parts of a reward side by side, on more lines when there is no room. */
    record Flow(List<Chip> chips, List<Column> columns, List<Rect> areas, int width, int height) {
        private static final int SIDE_SPACE = 8;
        private static final int LINE_SPACE = 2;

        /** Keeps to the columns only when all of them fit. */
        static Flow of(List<Chip> chips, List<Column> columns, int room) {
            return width(columns) <= room ? placed(chips, columns, room) : of(chips, room);
        }

        static Flow of(List<Chip> chips, int room) {
            return placed(chips, chips.stream().map(chip -> Column.of(List.of(chip))).toList(), room);
        }

        private static Flow placed(List<Chip> chips, List<Column> columns, int room) {
            List<Rect> areas = new ArrayList<>();
            int x = 0;
            int y = 0;
            int right = 0;
            int bottom = 0;
            for (int i = 0; i < chips.size(); i++) {
                Column column = columns.get(i);
                int width = chips.get(i).width(column.amountX());
                if (x > 0 && x + width > room) {
                    x = 0;
                    y = bottom + LINE_SPACE;
                }
                Rect area = new Rect(x, y, width, chips.get(i).height());
                areas.add(area);
                right = Math.max(right, area.right());
                bottom = Math.max(bottom, area.bottom());
                x += column.width() + SIDE_SPACE;
            }
            return new Flow(chips, columns, areas, right, bottom);
        }

        /** So that coins stand under coins. */
        static List<Column> columns(List<List<Chip>> rows) {
            int most = rows.stream().mapToInt(List::size).max().orElse(0);
            return IntStream.range(0, most).mapToObj(i -> Column.of(rows.stream().filter(chips -> chips.size() > i)
                    .map(chips -> chips.get(i)).toList())).toList();
        }

        static int width(List<Column> columns) {
            return columns.stream().mapToInt(Column::width).sum() + Math.max(0, columns.size() - 1) * SIDE_SPACE;
        }

        void draw(GuiGraphics g, Font font, int x, int y) {
            for (int i = 0; i < chips.size(); i++) {
                chips.get(i).draw(g, font, x + areas.get(i).x(), y + areas.get(i).y(), columns.get(i).amountX());
            }
        }
    }

    /** A prize of a newer server: its mode and place make the size and the labels, best first, because its name is for a plain list. */
    private record Award(int group, List<String> labels, int medal, int size, String spoken, List<String> tip, List<Chip> chips) {
        private static final int LARGE = 24;
        private static final int SMALL = 12;
        /** With less room the large picture would push the short labels out of their column. */
        private static final int ROOM_FOR_LARGE = 170;
        private static final String GROUP_GOAL = "Group goal";
        private static final Pattern GOAL_POINTS = Pattern.compile("\\((\\d{1,10}) points?\\)");

        /** The shared goal is 0 when the server does not send it apart from the names. */
        static Award of(Font font, JsonObject row, int sharedGoal, int room) {
            String name = HubData.string(row, "name");
            String mode = mode(row);
            int group = MODES.contains(mode) ? MODES.indexOf(mode) : MODES.size();
            long place = place(row);
            int medal = mode.equals(RANKING) && place > 0 && place <= Podium.PLACES ? (int) place : 0;
            boolean goal = StringUtils.containsIgnoreCase(name, GOAL);
            boolean small = goal || place == 0;
            String label = group == MODES.size() ? name : small ? "Take part" : switch (mode) {
                case FINISH, ANSWER -> TITLES.get(group);
                default -> name;
            };
            List<String> labels = goal && group < MODES.size() ? together(name, sharedGoal) : List.of(label);
            // The short label does not tell how many points the community goal takes.
            List<String> tip = new ArrayList<>();
            if (goal) {
                tip.addAll(wrap(font, name, TIP_WIDTH));
            }
            tip.addAll(wrap(font, HubData.string(row, "value"), TIP_WIDTH));
            int size = small ? SMALL : switch (medal) {
                case 1 -> room >= ROOM_FOR_LARGE ? LARGE : 18;
                case 3 -> 14;
                default -> ITEM;
            };
            int chipRoom = medal > 0 ? room - Line.MEDAL_ROOM : room;
            return new Award(group, labels, medal, size, name.isEmpty() ? label : name, tip, Chip.of(font, row, size, chipRoom));
        }

        /** The same prize for a card. */
        static Award scaled(Font font, JsonObject row, int sharedGoal, int room, float scale) {
            Award award = of(font, row, sharedGoal, room);
            return new Award(award.group, award.labels, award.medal, ITEM, award.spoken, award.tip,
                    rewards(row).stream().map(reward -> Chip.scaled(font, reward, scale, room)).toList());
        }

        private static List<String> together(String name, int sharedGoal) {
            Matcher named = GOAL_POINTS.matcher(name);
            long points = sharedGoal > 0 ? sharedGoal : named.find() ? Long.parseLong(named.group(1)) : 0;
            return points == 0 ? List.of(GROUP_GOAL)
                    : List.of("All together " + count(points) + (points == 1 ? " point" : " points"), GROUP_GOAL);
        }

        int order() {
            return medal > 0 ? medal : Podium.PLACES + 1;
        }
    }

    /** The label or medal beside the reward, or the label above it when that needs the room. */
    private record Line(Award award, String label, List<String> above, Flow flow, int left) {
        private static final int LABEL_SPACE = 6;
        private static final int LARGE_MEDAL = 20;
        private static final int MEDAL_ROOM = LARGE_MEDAL + LABEL_SPACE;

        /** All rewards stand in the same columns, right of the longest label that fits beside them. */
        static List<Line> table(Font font, List<Award> awards, int room) {
            List<Column> columns = Flow.columns(awards.stream().map(Award::chips).toList());
            int most = room - Flow.width(columns);
            List<String> labels = awards.stream().map(award -> label(font, award, most, room)).toList();
            int left = IntStream.range(0, awards.size()).map(i -> labelRoom(font, awards.get(i), labels.get(i)))
                    .filter(label -> label <= most).max().orElse(0);
            return IntStream.range(0, awards.size()).mapToObj(i -> of(font, awards.get(i), labels.get(i), columns, left, room)).toList();
        }

        /** The first that fits beside the rewards, else the first that fits on a line above them. */
        private static String label(Font font, Award award, int most, int room) {
            return Stream.of(most - LABEL_SPACE, room).flatMap(width -> award.labels().stream().filter(label -> font.width(label) <= width))
                    .findFirst().orElse(award.labels().getLast());
        }

        private static Line of(Font font, Award award, String label, List<Column> columns, int left, int room) {
            boolean medal = award.medal() > 0;
            int from = medal ? Math.max(left, MEDAL_ROOM) : left;
            List<String> above = medal || labelRoom(font, award, label) <= left ? List.of() : wrap(font, label, room);
            return new Line(award, label, above, Flow.of(award.chips(), columns, room - from), from);
        }

        private static int labelRoom(Font font, Award award, String label) {
            return award.medal() > 0 ? MEDAL_ROOM : font.width(label) + LABEL_SPACE;
        }

        private int labelHeight() {
            // The number must still fit below the medal edge when the item is smaller.
            return award.medal() > 0 ? Math.max(ITEM, award.size()) : award.size();
        }

        int height() {
            return above.isEmpty() ? Math.max(labelHeight(), flow.height()) : above.size() * LINE + flow.height();
        }

        void draw(BetterUiScreen s, int x, int y, int width) {
            GuiGraphics g = s.graphics();
            Font font = s.font();
            int size = award.size();
            int color = size < ITEM ? UiPalette.MUTED : UiPalette.TEXT;
            int rewardY = y;
            if (award.medal() > 0) {
                int medal = size > ITEM ? LARGE_MEDAL : Prizes.MEDAL;
                ShopArt.step(g, font, new Rect(x + (LARGE_MEDAL - medal) / 2, y, medal, labelHeight()), award.medal());
                rewardY += (height() - flow.height()) / 2;
            } else if (above.isEmpty()) {
                ShopArt.text(g, font, label, x, y + Chip.textY(size), 1, color);
            }
            flow.draw(g, font, x + left, lines(g, font, above, x, rewardY, color));
            if (!award.chips().isEmpty()) {
                s.hit(new Rect(x, y, width, height()), award.spoken(), award.tip(), null);
            }
        }
    }

    /** A row of an older server; the tip has its words, because a picture does not name the item. */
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
                    Chip.of(font, row, ITEM, chipRoom));
        }
    }

    /** The prizes per kind of event, without boxes: the podium first, and what is small stays small. */
    private static final class Groups implements Part {
        private static final int LINE_SPACE = 1;
        private static final int GROUP_SPACE = 2;
        private static final int DIVIDER = 1;

        private record Group(List<String> title, List<Line> rows) {
            int height() {
                return title.size() * LINE + rows.stream().mapToInt(Line::height).sum() + (rows.size() - 1) * LINE_SPACE;
            }
        }

        private final Font font;
        private final List<String> heading;
        private final List<Group> groups;
        private final int height;

        Groups(Font font, JsonObject events, List<JsonObject> sent, int width) {
            this.font = font;
            int room = width - 2 * PAD;
            heading = wrap(font, PRIZES, room);
            int sharedGoal = HubExtras.community(events).map(HubExtras.Community::goal).orElse(0);
            List<Award> awards = sent.stream().map(row -> Award.of(font, row, sharedGoal, room))
                    .sorted(Comparator.comparingInt(Award::group).thenComparingInt(Award::order)).toList();
            List<Line> rows = Line.table(font, awards, room);
            int[] kinds = awards.stream().mapToInt(Award::group).distinct().toArray();
            // Only beside other kinds of events does it need words that these places are for points.
            groups = IntStream.of(kinds).mapToObj(kind -> new Group(
                    kinds.length > 1 && kind == MODES.indexOf(RANKING) ? wrap(font, TITLES.getFirst(), room) : List.of(),
                    rows.stream().filter(row -> row.award().group() == kind).toList())).toList();
            height = PAD + heading.size() * LINE + HEADING_SPACE + groups.stream().mapToInt(Group::height).sum()
                    + (groups.size() - 1) * (2 * GROUP_SPACE + DIVIDER) + FOOT;
        }

        @Override
        public int height() {
            return height;
        }

        @Override
        public void draw(BetterUiScreen s, Rect area) {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, area, UiPalette.RAISED, 0);
            int x = area.x() + PAD;
            int room = area.width() - 2 * PAD;
            int y = lines(g, font, heading, x, area.y() + PAD, UiPalette.TEXT) + HEADING_SPACE;
            for (Group group : groups) {
                if (group != groups.getFirst()) {
                    y += GROUP_SPACE;
                    g.fill(x, y, x + room, y + DIVIDER, UiPalette.BORDER);
                    y += DIVIDER + GROUP_SPACE;
                }
                int top = lines(g, font, group.title(), x, y, UiPalette.MUTED);
                for (Line row : group.rows()) {
                    row.draw(s, x, top, room);
                    top += row.height() + LINE_SPACE;
                }
                y += group.height();
            }
        }
    }

    /** Where the amounts of all cards stand: coins and items left, XP and every second item right. */
    private record Grid(Column left, Column right, int rightX) {
        private static final int MOST_SPACE = 8;
        private static final int LEAST_SPACE = 6;

        static Grid of(List<List<Chip>> prizes, int room) {
            Column left = Column.of(prizes.stream().flatMap(chips -> side(chips, false)).toList());
            Column right = Column.of(prizes.stream().flatMap(chips -> side(chips, true)).toList());
            return new Grid(left, right, left.width() + Math.clamp(room - left.width() - right.width(), LEAST_SPACE, MOST_SPACE));
        }

        private static Stream<Chip> side(List<Chip> chips, boolean right) {
            return IntStream.range(0, chips.size()).filter(i -> chips.get(i).lead() > 0 && right(chips, i) == right).mapToObj(chips::get);
        }

        private static boolean right(List<Chip> chips, int index) {
            ShopArt.Icon icon = chips.get(index).reward().icon();
            return icon == null ? items(chips.subList(0, index)) % 2 == 1 : icon == ShopArt.Icon.XP;
        }

        private static int items(List<Chip> chips) {
            return (int) chips.stream().filter(chip -> !chip.reward().stack().isEmpty()).count();
        }

        int width() {
            return right.width() == 0 ? left.width() : rightX + right.width();
        }

        /** Coins and XP on the first line, the items below them and then what has only words. */
        Flow place(List<Chip> sent) {
            List<Chip> chips = sent.stream().sorted(Comparator.comparing(chip -> chip.lead() == 0)).toList();
            int money = chips.stream().filter(chip -> chip.reward().icon() != null).mapToInt(Chip::height).max().orElse(0);
            int below = money == 0 ? 0 : money + Flow.LINE_SPACE;
            int bottom = money;
            List<Column> columns = new ArrayList<>();
            List<Rect> areas = new ArrayList<>();
            for (int i = 0; i < chips.size(); i++) {
                Chip chip = chips.get(i);
                boolean words = chip.lead() == 0;
                boolean second = !words && right(chips, i);
                Column column = words ? Column.of(List.of(chip)) : second ? right : left;
                int y = words ? bottom == 0 ? 0 : bottom + Flow.LINE_SPACE
                        : chip.reward().icon() != null ? 0 : below + items(chips.subList(0, i)) / 2 * (ITEM + Flow.LINE_SPACE);
                Rect area = new Rect(second ? rightX : 0, y, chip.width(column.amountX()), chip.height());
                columns.add(column);
                areas.add(area);
                bottom = Math.max(bottom, area.bottom());
            }
            return new Flow(chips, columns, areas, areas.stream().mapToInt(Rect::right).max().orElse(0), bottom);
        }
    }

    /**
     * The same prizes between events: a card per kind of event, side by side on one grid. The amounts have the same columns in
     * every card, and the prizes for taking part and for the group goal each start at one height.
     */
    private static final class Cards implements Part {
        private static final float LARGE = 1.5F;
        private static final int MEDAL_WIDTH = 18;
        private static final int PAD_INSIDE = Ui.NORMAL;
        private static final int MOST_SPACE = Ui.WIDE;
        private static final int LEAST_SPACE = Ui.SMALL;
        private static final int TITLE_LINES = 2;
        private static final String SHORT_RANKING = "Most points";
        /** The places or the first prize, then the group goal and then everything else. */
        private static final int FIRST = 0;
        private static final int GROUP = 1;
        private static final int REST = 2;

        private record Entry(Award award, int zone, List<String> label, Flow flow) {
        }

        private record Card(List<String> title, List<ItemStack> pictures, List<Entry> entries, int left) {
        }

        /** From the first prize down, per card and prize. */
        private record Plan(List<int[]> tops, int height) {
        }

        private final Font font;
        private final List<String> heading;
        private final int width;
        private final Rect medal;
        /** From the top of a first prize to its amounts, so they stand beside the middle of a medal. */
        private final int lift;
        private final boolean fits;
        /** The same in every card, so the first prizes start at one height. */
        private final int titleHeight;
        private final List<Card> cards;
        private final Plan plan;

        private Cards(Font font, JsonObject events, List<JsonObject> rows, int width, float scale, int available, boolean pictured) {
            this.font = font;
            boolean large = scale > 1;
            heading = wrap(font, PRIZES, width - 2 * PAD);
            int[] kinds = rows.stream().mapToInt(row -> MODES.indexOf(mode(row))).distinct().sorted().toArray();
            this.width = (width - 2 * PAD - (kinds.length - 1) * GAP) / kinds.length;
            int room = room();
            int sharedGoal = HubExtras.community(events).map(HubExtras.Community::goal).orElse(0);
            Rect step = large ? new Rect(0, 0, MEDAL_WIDTH, Award.LARGE) : new Rect(0, 0, Prizes.MEDAL, ITEM);
            int beside = step.width() + Ui.SMALL;
            List<List<Award>> awards = IntStream.of(kinds).mapToObj(kind -> rows.stream().filter(row -> MODES.indexOf(mode(row)) == kind)
                    .map(row -> Award.scaled(font, row, sharedGoal, kind == MODES.indexOf(RANKING) ? room - beside : room, scale))
                    .sorted(Comparator.comparingInt(Award::order)).toList()).toList();
            boolean medals = awards.stream().anyMatch(Cards::medals);
            medal = medals ? step : new Rect(0, 0, 0, 0);
            lift = medals ? (step.height() - Math.round(GLYPH * scale)) / 2 : 0;
            int narrowest = medals ? room - beside : room;
            Grid grid = Grid.of(awards.stream().flatMap(List::stream).map(Award::chips).toList(), narrowest);
            cards = awards.stream().map(list -> card(font, events, list, grid, room, medals(list) ? beside : 0, pictured)).toList();
            titleHeight = cards.stream().mapToInt(card -> card.title().size()).max().orElseThrow() * LINE - (LINE - GLYPH);
            fits = grid.width() <= narrowest && cards.stream().allMatch(card -> !card.title().isEmpty() && card.entries().stream()
                    .allMatch(entry -> entry.flow().width() <= room - card.left() && single(entry.award().chips())));
            Plan chosen = plan(MOST_SPACE);
            for (int space = MOST_SPACE; large && space >= LEAST_SPACE; space--) {
                Plan closer = plan(space);
                if (around() + closer.height() <= available) {
                    chosen = closer;
                    break;
                }
            }
            plan = chosen;
        }

        /** With large amounts where they fit, else with small ones; null when a card is too narrow for both. */
        @Nullable
        static Cards of(Font font, JsonObject events, List<JsonObject> rows, int width, int available) {
            Cards large = new Cards(font, events, rows, width, LARGE, available, true);
            if (large.fits) {
                // The pictures can take a second line of the titles, which alone must not make the page scroll.
                Cards plain = new Cards(font, events, rows, width, LARGE, available, false);
                return large.height() > available && plain.height() <= available ? plain : large;
            }
            Cards small = new Cards(font, events, rows, width, 1, available, false);
            return small.fits ? small : null;
        }

        private static boolean medals(List<Award> awards) {
            return awards.stream().anyMatch(award -> award.medal() > 0);
        }

        /** Coins and XP each have one place. */
        private static boolean single(List<Chip> chips) {
            List<ShopArt.Icon> icons = chips.stream().map(chip -> chip.reward().icon()).filter(icon -> icon != null).toList();
            return icons.stream().distinct().count() == icons.size();
        }

        private static Card card(Font font, JsonObject events, List<Award> awards, Grid grid, int room, int left, boolean pictured) {
            int kind = awards.getFirst().group();
            String full = TITLES.get(kind);
            List<String> titles = kind == MODES.indexOf(RANKING) ? List.of(full, SHORT_RANKING) : List.of(full);
            List<ItemStack> pictures = pictured ? pictures(events, MODES.get(kind)) : List.of();
            List<String> title = pictures.isEmpty() ? List.of() : title(font, titles, room - width(pictures) - Ui.SMALL, TITLE_LINES);
            if (title.isEmpty()) {
                pictures = List.of();
                title = title(font, titles, room, 1);
            }
            List<Entry> entries = new ArrayList<>();
            for (Award award : awards) {
                // The title of the card already says what its first prize is for.
                boolean first = award.medal() > 0 || entries.isEmpty() && award.labels().contains(full);
                String label = award.labels().stream().filter(text -> font.width(text) <= room - left).findFirst().orElse(award.labels().getLast());
                entries.add(new Entry(award, first ? FIRST : award.labels().contains(Award.GROUP_GOAL) ? GROUP : REST,
                        first ? List.of() : wrap(font, label, room - left), grid.place(award.chips())));
            }
            entries.sort(Comparator.comparingInt(Entry::zone));
            return new Card(title, pictures, List.copyOf(entries), left);
        }

        /** The first wording that fits on so many lines without breaking a word; empty when none does. */
        private static List<String> title(Font font, List<String> longestFirst, int room, int most) {
            return longestFirst.stream().filter(text -> Stream.of(text.split(" ")).allMatch(word -> font.width(word) <= room))
                    .map(text -> wrap(font, text, room)).filter(lines -> lines.size() <= most).findFirst().orElse(List.of());
        }

        private static int width(List<ItemStack> pictures) {
            return pictures.size() * (ITEM + Ui.TIGHT) - Ui.TIGHT;
        }

        /** All events of this kind that the server can start, without the ones that this client does not know. */
        private static List<ItemStack> pictures(JsonObject events, String mode) {
            return HubData.objects(events, "types").stream().filter(type -> mode(type).equals(mode)).map(type -> HubData.string(type, "id"))
                    .filter(Kind.BRIEF::containsKey).map(id -> Pictures.event(id, "")).toList();
        }

        private int room() {
            return width - 2 * PAD_INSIDE;
        }

        private int top() {
            return PAD + heading.size() * LINE + HEADING_SPACE;
        }

        /** Everything above and below the prizes. */
        private int around() {
            return top() + 3 * PAD_INSIDE + titleHeight + Ui.NORMAL;
        }

        private static int labelHeight(Entry entry) {
            return entry.label().size() * LINE + Ui.TIGHT;
        }

        private int height(Entry entry) {
            return entry.zone() == FIRST ? Math.max(medal.height(), lift + entry.flow().height()) : labelHeight(entry) + entry.flow().height();
        }

        /** The same zone starts at the same height in every card that has it. */
        private Plan plan(int space) {
            List<int[]> tops = cards.stream().map(card -> new int[card.entries().size()]).toList();
            int[] next = new int[cards.size()];
            for (int zone = FIRST; zone <= REST; zone++) {
                int start = 0;
                for (int i = 0; i < next.length; i++) {
                    for (Entry entry : cards.get(i).entries()) {
                        start = entry.zone() == zone ? Math.max(start, next[i]) : start;
                    }
                }
                for (int i = 0; i < next.length; i++) {
                    int y = start;
                    for (int j = 0; j < tops.get(i).length; j++) {
                        Entry entry = cards.get(i).entries().get(j);
                        if (entry.zone() == zone) {
                            tops.get(i)[j] = y;
                            y += height(entry) + space;
                            next[i] = y;
                        }
                    }
                }
            }
            return new Plan(tops, IntStream.of(next).max().orElseThrow() - space);
        }

        @Override
        public int height() {
            return around() + plan.height();
        }

        @Override
        public void draw(BetterUiScreen s, Rect area) {
            ShopArt.panel(s.graphics(), area, UiPalette.RAISED, 0);
            lines(s.graphics(), font, heading, area.x() + PAD, area.y() + PAD, UiPalette.TEXT);
            int x = area.x() + PAD;
            for (int i = 0; i < cards.size(); i++) {
                draw(s, cards.get(i), plan.tops().get(i), new Rect(x, area.y() + top(), width, area.height() - top() - Ui.NORMAL));
                x += width + GAP;
            }
        }

        private void draw(BetterUiScreen s, Card card, int[] tops, Rect box) {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, box, UiPalette.BACKDROP, 0);
            int x = box.x() + PAD_INSIDE;
            int y = box.y() + PAD_INSIDE;
            lines(g, font, card.title(), x, y + (titleHeight + LINE - GLYPH - card.title().size() * LINE) / 2, UiPalette.TEXT);
            int pictureX = x + room() - width(card.pictures());
            for (ItemStack picture : card.pictures()) {
                ShopArt.item(g, font, picture, pictureX, y + (titleHeight - ITEM) / 2, 1, 0, 0);
                pictureX += ITEM + Ui.TIGHT;
            }
            for (int i = 0; i < tops.length; i++) {
                Entry entry = card.entries().get(i);
                Award award = entry.award();
                int top = y + titleHeight + PAD_INSIDE + tops[i];
                if (award.medal() > 0) {
                    ShopArt.step(g, font, new Rect(x, top, medal.width(), medal.height()), award.medal());
                }
                lines(g, font, entry.label(), x + card.left(), top, UiPalette.MUTED);
                entry.flow().draw(g, font, x + card.left(), top + (entry.zone() == FIRST ? lift : labelHeight(entry)));
                s.hit(new Rect(x, top, room(), height(entry)), award.spoken(), award.tip(), null);
            }
        }
    }

    private static final class Prizes implements Part {
        private static final int MEDAL = 14;
        private static final int ROW_PAD = 6;
        private static final int ROW_SPACE = 3;
        private static final int CHIP_Y = 3;
        private static final int NAME_Y = 2;

        /** Without lines for the name it stands beside the reward. */
        private record Row(Prize prize, List<String> above, Flow flow, int left, int height) {
        }

        private final Font font;
        private final List<String> heading;
        private final List<Row> rows;
        private final int height;

        Prizes(Font font, List<JsonObject> sent, int width) {
            this.font = font;
            int room = width - 2 * PAD - 2 * ROW_PAD;
            heading = wrap(font, PRIZES, width - 2 * PAD);
            List<Prize> prizes = sent.stream().map(row -> Prize.of(font, row, room)).toList();
            List<Column> columns = Flow.columns(prizes.stream().map(Prize::chips).toList());
            int medal = prizes.stream().anyMatch(prize -> prize.medal() > 0) ? MEDAL : 0;
            int name = prizes.stream().filter(prize -> prize.medal() == 0).mapToInt(prize -> font.width(prize.name())).max().orElse(0);
            boolean beside = Math.max(medal, name) + Flow.SIDE_SPACE + Flow.width(columns) <= room;
            int left = (beside ? Math.max(medal, name) : medal) + Flow.SIDE_SPACE;
            rows = prizes.stream().map(prize -> beside || prize.medal() > 0
                    ? beside(prize, columns, left, room) : below(font, prize, columns, room)).toList();
            height = PAD + heading.size() * LINE + HEADING_SPACE + rows.stream().mapToInt(Row::height).sum()
                    + (rows.size() - 1) * ROW_SPACE + FOOT;
        }

        private static Row beside(Prize prize, List<Column> columns, int left, int room) {
            Flow flow = Flow.of(prize.chips(), columns, room - left);
            return new Row(prize, List.of(), flow, left, flow.height() + 2 * CHIP_Y);
        }

        private static Row below(Font font, Prize prize, List<Column> columns, int room) {
            List<String> above = wrap(font, prize.name(), room);
            Flow flow = Flow.of(prize.chips(), columns, room);
            return new Row(prize, above, flow, 0, above.size() * LINE + flow.height() + NAME_Y);
        }

        @Override
        public int height() {
            return height;
        }

        @Override
        public void draw(BetterUiScreen s, Rect area) {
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
                ShopArt.text(g, font, row.prize().name(), x, y + CHIP_Y + Chip.textY(ITEM), 1, UiPalette.TEXT);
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

    private record Kind(ItemStack picture, String name, String about, String brief) {
        /** For a narrow list; the tip has the explanation of the server. */
        private static final Map<String, String> BRIEF = Map.of(
                "scavenger_hunt", "Find a list of items",
                "fishing_derby", "Catch fish for points",
                "trivia", "Answer a question",
                "word_scramble", "Unscramble a word",
                "variety_mob_bounty", "Defeat a list of mobs",
                "precision_craft", "Craft a list of items",
                "type_catch_contest", "Catch one Pokémon type",
                "battle_blitz", "Win Pokémon battles",
                "apricorn_harvest", "Pick apricorns");

        static Kind of(JsonObject type) {
            String id = HubData.string(type, "id");
            String name = HubData.string(type, "name");
            return new Kind(Pictures.event(id, name), name, about(id, name, HubData.string(type, "about")), BRIEF.getOrDefault(id, ""));
        }

        /** The explanation if it fits on so many lines, else the brief one; nothing when that does not fit either. */
        List<String> about(Font font, int room, int most) {
            for (int lines = 1; lines <= most && !about.isEmpty(); lines++) {
                for (String text : List.of(about, brief)) {
                    List<String> wrapped = wrap(font, text, room);
                    if (!wrapped.isEmpty() && wrapped.size() <= lines) {
                        return wrapped;
                    }
                }
            }
            return List.of();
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

    /** A list with a picture, the name and one short line per type of event. The whole explanation is always in the tip. */
    private static final class Types implements Part {
        private static final int COLUMN_SPACE = 8;
        private static final int TEXT_SPACE = 6;
        private static final int MOST_SPREAD = 12;

        /** From the best to the most compact; the pictures are whole or twice the size of an item. */
        private enum Shape {
            ROOMY(32, 2, 160, 32, 4),
            CLOSE(32, 2, 160, 32, 0),
            NAMES(32, 0, 95, 32, 4),
            SMALL(16, 1, 130, 2 * LINE, 0),
            SMALL_NAMES(16, 0, 80, 2 * LINE, 0);

            private final int picture;
            private final int aboutLines;
            private final int leastWidth;
            private final int leastRow;
            private final int gap;

            Shape(int picture, int aboutLines, int leastWidth, int leastRow, int gap) {
                this.picture = picture;
                this.aboutLines = aboutLines;
                this.leastWidth = leastWidth;
                this.leastRow = leastRow;
                this.gap = gap;
            }
        }

        private record Tile(Kind kind, List<String> name, List<String> about, List<String> tip) {
            int lines() {
                return name.size() + about.size();
            }
        }

        private final Font font;
        private final Shape shape;
        private final int tileWidth;
        private final boolean whole;
        private final List<String> heading;
        private final List<List<Tile>> rows = new ArrayList<>();
        private final int height;

        private Types(Font font, List<Kind> kinds, int width, Shape shape) {
            this.font = font;
            this.shape = shape;
            int inner = width - 2 * PAD;
            int most = Math.clamp((inner + COLUMN_SPACE) / (shape.leastWidth + COLUMN_SPACE), 1, kinds.size());
            // Fewer columns with the same number of rows leave a smaller hole and give more room.
            int columns = Math.ceilDiv(kinds.size(), Math.ceilDiv(kinds.size(), most));
            tileWidth = (inner - (columns - 1) * COLUMN_SPACE) / columns;
            int room = tileWidth - shape.picture - TEXT_SPACE;
            whole = kinds.stream().flatMap(kind -> Stream.of(kind.name().split(" "))).allMatch(word -> font.width(word) <= room);
            heading = wrap(font, "What could come next?", inner);
            List<Tile> tiles = kinds.stream().map(kind -> new Tile(kind, wrap(font, kind.name(), room),
                    kind.about(font, room, shape.aboutLines), wrap(font, kind.about(), TIP_WIDTH))).toList();
            for (int from = 0; from < tiles.size(); from += columns) {
                rows.add(tiles.subList(from, Math.min(tiles.size(), from + columns)));
            }
            height = PAD + heading.size() * LINE + HEADING_SPACE + rows.stream().mapToInt(this::rowHeight).sum()
                    + (rows.size() - 1) * shape.gap + FOOT;
        }

        /** The best that fits in the room without breaking a word, else the best to scroll through. */
        static Types of(Font font, List<Kind> kinds, int width, int room) {
            return Stream.of(Shape.values()).map(shape -> new Types(font, kinds, width, shape))
                    .filter(types -> types.whole && types.height <= room).findFirst().orElseGet(() -> new Types(font, kinds, width, Shape.ROOMY));
        }

        private int rowHeight(List<Tile> row) {
            return Math.max(shape.leastRow, row.stream().mapToInt(Tile::lines).max().orElse(0) * LINE);
        }

        @Override
        public int height() {
            return height;
        }

        @Override
        public void draw(BetterUiScreen s, Rect area) {
            GuiGraphics g = s.graphics();
            ShopArt.panel(g, area, UiPalette.RAISED, 0);
            int y = lines(g, font, heading, area.x() + PAD, area.y() + PAD, UiPalette.TEXT) + HEADING_SPACE;
            int spread = Math.min(MOST_SPREAD, (area.height() - height) / rows.size());
            for (List<Tile> row : rows) {
                int height = rowHeight(row) + spread;
                for (int i = 0; i < row.size(); i++) {
                    Rect place = new Rect(area.x() + PAD + i * (tileWidth + COLUMN_SPACE), y, tileWidth, height);
                    tile(g, row.get(i), place);
                    if (!row.get(i).tip().isEmpty()) {
                        s.hit(place, row.get(i).kind().name(), row.get(i).tip(), null);
                    }
                }
                y += height + shape.gap;
            }
        }

        private void tile(GuiGraphics g, Tile tile, Rect place) {
            int picture = shape.picture;
            ShopArt.item(g, font, tile.kind().picture(), place.x(), place.y() + (place.height() - picture) / 2, (float) picture / ITEM, 0, 0);
            int x = place.x() + picture + TEXT_SPACE;
            int y = place.y() + (place.height() - tile.lines() * LINE) / 2 + 1;
            lines(g, font, tile.about(), x, lines(g, font, tile.name(), x, y, UiPalette.TEXT), UiPalette.MUTED);
        }
    }
}
