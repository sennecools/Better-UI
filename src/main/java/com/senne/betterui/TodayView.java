package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.senne.betterui.HubLayout.Rect;
import com.senne.betterui.ShopArt.Icon;
import com.senne.betterui.ShopArt.Look;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Login streak, daily coins and XP above today's challenges, each with a big picture of its thing, and the bonus in gold. */
final class TodayView {
    static final int GAP = 6;
    static final int WIDE = 480;
    static final int PAIRED = 300;
    static final int ROW_WIDTH = 320;
    static final int TOP = 64;
    static final int STREAK_HEIGHT = 36;
    static final int COINS_HEIGHT = 42;
    static final int HEADING_HEIGHT = 11;
    static final int NOTICE_HEIGHT = 84;
    static final int POSTER = 140;
    static final int TALLEST = 200;
    static final int TALLEST_ROW = 64;
    static final int MAX_BUTTON = 200;
    static final long MIN_CONFIRM_MILLIS = 300;
    static final long MAX_CONFIRM_MILLIS = 5_000;

    private static final int EDGE = 6;
    private static final int PAD = 8;
    private static final int WIDE_PAD = 14;
    private static final int ROOMY = 200;
    private static final int GLYPH = 8;
    private static final int LINE = 10;
    private static final int LINE_GAP = LINE - GLYPH;
    private static final int LARGE_LINE = 14;
    private static final float LARGE = 1.5F;
    private static final int ITEM = 16;
    private static final int BUTTON = Ui.Button.SMALL.height;
    private static final int BUTTON_GAP = Ui.SMALL;
    private static final int LABEL_PAD = 8;
    private static final int ICON_GAP = 4;
    private static final int BAR = 8;
    private static final int LOW_BAR = 6;
    private static final int LEAST_BAR = 40;
    private static final int PIECES = 16;
    private static final double ROUNDING = 1e-9;
    private static final int FACT_GAP = 8;
    private static final int CHIP_GAP = 3;
    private static final int BIG_TOP = 56;
    private static final int BIG_WIDTH = (WIDE - 2 * GAP) / 3;
    private static final int INDENT = 4;
    private static final int COINS_WIDTH = 80;
    private static final int MENU_WIDTH = 130;
    private static final int SHOWN_PICTURES = 3;
    private static final float BEHIND = 0.75F;
    private static final float BEHIND_DEPTH = 12.5F;
    private static final int DONE_FILL = 0xFF17302A;
    private static final int BONUS_FILL = 0xFF2A2618;
    private static final String WARNING = "Loses progress";
    private static final String BONUS = "Bonus of the day";
    private static final String COINS_TITLE = "Daily coins";
    private static final String COINS = "One reward every day";
    private static final String OPEN_COINS = "Open daily coins";
    private static final String COLLECT = "Collect";
    private static final int FLASH_Z = 200;
    private static final String ON_SCREEN = "On screen";
    private static final String PINNED = "Pinned";
    private static final String BAR_OFF = "the Challenge bar is off";
    private static final String IN_DAILIES = "Swap in Dailies";
    private static final String XP_BOTTLE = "minecraft:experience_bottle";

    private final LongSupplier clock;
    private String armedOffer = "";
    private long armedAt;
    @Nullable
    private Page page;

    /** The least height that the content needs at a given width. */
    interface Measure {
        int coins(int width);

        int xp(int width);

        /** The cards beside each other, from the first one. */
        int row(boolean bonus, int first, List<Rect> cells);
    }

    /** The areas of the page; what is not there has no height. A streak that was not sent gives its room to the others. */
    record Layout(Rect streak, Rect coins, Rect xp, Rect hints, List<Rect> regular, Rect heading, List<Rect> bonus, Rect foot, Rect notice) {
        private enum Part {
            TOP, REGULAR, BONUS
        }

        /** Heights grow from the least to the goal, and then to the most. */
        private record Row(Part part, List<Rect> cells, int least, int goal, int most) {
        }

        /** The hints above the challenges and the lines at the foot have a fixed height, or 0 when there are none. */
        static Layout of(int width, int height, boolean streak, int regular, int bonus, int hints, int foot, Measure measure) {
            List<Row> rows = new ArrayList<>(top(width, streak, measure));
            int topRows = rows.size();
            rows.addAll(cards(Part.REGULAR, regular, width, measure));
            rows.addAll(cards(Part.BONUS, bonus, width, measure));
            boolean headed = bonus > 1 || bonus == 1 && width < ROW_WIDTH;

            int[] heights = rows.stream().mapToInt(Row::least).toArray();
            int hinted = hints == 0 ? 0 : hints + GAP;
            int tail = foot == 0 ? 0 : GAP + foot;
            int extra = height - IntStream.of(heights).sum() - GAP * (rows.size() - 1) - (headed ? HEADING_HEIGHT : 0) - hinted - tail;
            extra = grow(rows, heights, Part.REGULAR, Row::goal, extra);
            extra = grow(rows, heights, Part.TOP, Row::goal, extra);
            extra = grow(rows, heights, Part.BONUS, Row::goal, extra);
            grow(rows, heights, Part.REGULAR, Row::most, extra);

            Rect none = new Rect(0, 0, 0, 0);
            Rect heading = none;
            List<Rect> areas = new ArrayList<>();
            int y = 0;
            for (int row = 0; row < rows.size(); row++) {
                if (row == topRows) {
                    y += hinted;
                }
                if (headed && heading.height() == 0 && rows.get(row).part() == Part.BONUS) {
                    heading = new Rect(0, y, width, GLYPH);
                    y += HEADING_HEIGHT;
                }
                for (Rect cell : rows.get(row).cells()) {
                    areas.add(new Rect(cell.x(), y, cell.width(), heights[row]));
                }
                y += heights[row] + GAP;
            }
            Rect notice = none;
            if (rows.size() == topRows) {
                y += hinted;
                notice = new Rect(0, y, width, Math.max(NOTICE_HEIGHT, height - y - tail));
                y = notice.bottom() + GAP;
            }
            Rect last = foot == 0 ? none : new Rect(0, y, width, foot);
            int above = IntStream.of(heights).limit(topRows).sum() + GAP * topRows;
            Rect hint = hints == 0 ? none : new Rect(0, above, width, hints);
            int first = streak ? 3 : 2;
            return new Layout(streak ? areas.getFirst() : none, areas.get(first - 2), areas.get(first - 1), hint,
                    List.copyOf(areas.subList(first, first + regular)), heading, List.copyOf(areas.subList(first + regular, areas.size())), last, notice);
        }

        private static List<Row> top(int width, boolean streak, Measure measure) {
            int count = streak ? 3 : 2;
            if (width >= WIDE) {
                List<Rect> cells = cells(count, width);
                int least = Math.max(measure.coins(cells.get(count - 2).width()), measure.xp(cells.getLast().width()));
                return List.of(new Row(Part.TOP, cells, least, Math.max(TOP, least), least));
            }
            List<Row> rows = new ArrayList<>();
            if (streak && width >= PAIRED) {
                List<Rect> cells = cells(2, width);
                rows.add(fixed(cells, measure.coins(cells.getLast().width())));
            } else {
                if (streak) {
                    rows.add(fixed(cells(1, width), STREAK_HEIGHT));
                }
                rows.add(fixed(cells(1, width), measure.coins(width)));
            }
            rows.add(fixed(cells(1, width), measure.xp(width)));
            return rows;
        }

        private static Row fixed(List<Rect> cells, int height) {
            return new Row(Part.TOP, cells, height, height, height);
        }

        // The last row can hold fewer cards, which then share the full width.
        private static List<Row> cards(Part part, int count, int width, Measure measure) {
            int columns = width < WIDE ? 1 : count == 4 ? 2 : Math.clamp(count, 1, 3);
            List<Row> rows = new ArrayList<>();
            for (int first = 0; first < count; first += columns) {
                List<Rect> cells = cells(Math.min(columns, count - first), width);
                int least = measure.row(part == Part.BONUS, first, cells);
                boolean posters = part == Part.REGULAR && cells.size() > 1;
                rows.add(new Row(part, cells, least, Math.max(least, posters ? POSTER : TALLEST_ROW), Math.max(least, posters ? TALLEST : TALLEST_ROW)));
            }
            return rows;
        }

        private static List<Rect> cells(int count, int width) {
            return IntStream.range(0, count).mapToObj(i -> {
                int left = i * (width + GAP) / count;
                return new Rect(left, 0, (i + 1) * (width + GAP) / count - GAP - left, 0);
            }).toList();
        }

        /** Shares the extra height between the rows of one part and returns what is left. */
        private static int grow(List<Row> rows, int[] heights, Part part, ToIntFunction<Row> limit, int extra) {
            int[] own = IntStream.range(0, heights.length).filter(row -> rows.get(row).part() == part).toArray();
            int left = Math.max(0, extra);
            for (int i = 0; i < own.length; i++) {
                int more = Math.clamp(limit.applyAsInt(rows.get(own[i])) - heights[own[i]], 0, left / (own.length - i));
                heights[own[i]] += more;
                left -= more;
            }
            return left;
        }

        int height() {
            return Stream.of(List.of(xp, foot, notice), regular, bonus).flatMap(List::stream).mapToInt(Rect::bottom).max().orElseThrow();
        }
    }

    /** The arg names the challenge and the exact price that was shown; the price is empty when the server sent no text for it. */
    record Offer(String arg, String price, boolean free) {
        String swap() {
            return "Swap: " + price;
        }

        String confirm() {
            return "Confirm: " + price;
        }

        /** The same for both presses, so that the button never moves between them. */
        int width(Font font) {
            return LABEL_PAD + Math.max(font.width(swap()), font.width(confirm()));
        }

        /** A price that is unknown or cut off must not be charged. */
        boolean readable(Font font, int width) {
            return !price.isEmpty() && width(font) <= width;
        }
    }

    /** Notes are any further lines of the description; tracked is null when the server does not report it. */
    record Quest(String id, String title, String difficulty, List<String> notes, List<ItemStack> pictures, String progress, double fraction, int places,
                 String xp, String coins, @Nullable Boolean tracked, boolean done, boolean closed, @Nullable Offer offer) {
        boolean open() {
            return !done && !closed;
        }

        boolean pinned() {
            return Boolean.TRUE.equals(tracked);
        }

        boolean canToggle() {
            return !id.isEmpty() && (pinned() || open() && tracked != null);
        }

        String name() {
            return title.isEmpty() ? "this challenge" : title;
        }

        /** Only for the card: a plain title like "Mine 2560 Stone" gets its goal written as in the progress. */
        String shown() {
            String goal = progress.substring(progress.lastIndexOf(' ') + 1);
            String plain = goal.replace(",", "");
            return !goal.equals(plain) && title.matches("\\p{L}+ " + plain + " .+") ? title.replaceFirst(plain, goal) : title;
        }

        /** What the card says, in words, for the tooltip and the narrator. */
        String summary() {
            return Stream.of(done ? "Done" : closed ? "Another bonus was done" : "", progress, xp, coins, difficulty)
                    .filter(fact -> !fact.isEmpty()).collect(Collectors.joining(", "));
        }
    }

    /** A picture above the text, a picture beside the title, or a whole row with its actions at the right. */
    private enum Shape {
        POSTER(4, 3, 2), SIDE(3, 2), SMALL_SIDE(2, 1.5F), ROW(3, 2);

        private final float[] scales;

        Shape(float... scales) {
            this.scales = scales;
        }

        static Shape of(boolean bonus, int cardWidth, int contentWidth) {
            return cardWidth == contentWidth && cardWidth >= ROW_WIDTH ? ROW : bonus ? SMALL_SIDE : SIDE;
        }

        int titleLines() {
            return this == POSTER ? 2 : 1;
        }

        boolean side() {
            return this == SIDE || this == SMALL_SIDE;
        }
    }

    /** With an icon it is a chip at the right of its line, else a text at the left. */
    private record Fact(@Nullable Icon icon, String text, int color) {
        int width(Font font) {
            return icon == null ? font.width(text) : ShopArt.chipWidth(font, icon, text);
        }
    }

    /** The same for all cards of a page: the width of buttons beside a row, rewards on a line of their own, and coins with their unit. */
    private record Plan(int actions, boolean apart, boolean worded) {
    }

    /** Where the parts of one card go. */
    private record Spots(int artX, int artY, int textX, int headerY, int textY, int textWidth, Rect bar, Rect facts, Rect actions) {
    }

    /** The content of one card, wrapped for its width. The chip line is the text line with the rewards, or -1; roomy means the coins fit with their unit. */
    private record Body(Quest quest, Shape shape, boolean headed, int pad, float scale, int art, List<String> title, boolean large, String corner,
                        List<String> details, int textWidth, int actionsWidth, int barWidth, List<List<Fact>> calm, List<List<Fact>> warning,
                        List<Fact> rewards, int chipLine, boolean stacked, boolean roomy) {
        static Body of(Font font, Quest quest, Shape shape, boolean headed, Plan plan, int width, float scale, boolean large) {
            int pad = shape == Shape.ROW && width >= WIDE || shape == Shape.POSTER && width >= ROOMY ? WIDE_PAD : PAD;
            int inner = width - 2 * pad;
            int front = Math.round(ITEM * scale);
            int art = quest.pictures().isEmpty() ? 0 : front + (quest.pictures().size() - 1) * step(front);
            int actionsWidth = shape == Shape.ROW ? plan.actions() : inner;
            int textWidth = shape == Shape.POSTER ? inner : inner - (art == 0 ? 0 : art + PAD) - (shape == Shape.ROW ? actionsWidth + PAD : 0);
            List<String> title = balanced(font, quest.shown(), large ? (int) (textWidth / LARGE) : textWidth);

            boolean cornered = shape == Shape.POSTER && font.width(quest.difficulty()) <= (width - art) / 2 - pad - CHIP_GAP;
            List<String> details = Stream.concat(Stream.of(cornered ? "" : quest.difficulty()), quest.notes().stream())
                    .filter(line -> !line.isEmpty()).flatMap(line -> split(font, line, textWidth).stream()).toList();

            int label = label(font, quest);
            boolean labelled = shape == Shape.ROW && quest.fraction() >= 0 && textWidth - label - FACT_GAP >= LEAST_BAR;
            boolean free = labelled || quest.progress().isEmpty() && quest.offer() == null;
            List<Fact> bare = chips(quest, false);
            List<Fact> worded = chips(quest, true);
            int chipLine = shape == Shape.ROW && free ? chipLine(font, bare, title, large, details, textWidth) : -1;
            int factWidth = shape == Shape.ROW ? textWidth : inner;
            boolean stacked = shape != Shape.ROW && plan.apart();
            // The unit of the coins never moves another part of the card.
            boolean roomy = chipLine >= 0 ? chipLine(font, worded, title, large, details, textWidth) == chipLine
                    : Stream.of(false, true).allMatch(warn -> facts(font, quest, warn, !labelled, stacked, worded, factWidth).size()
                            == facts(font, quest, warn, !labelled, stacked, bare, factWidth).size());
            List<Fact> rewards = plan.worded() && roomy ? worded : bare;
            List<Fact> below = chipLine < 0 ? rewards : List.of();
            return new Body(quest, shape, headed, pad, scale, art, title, large, cornered ? quest.difficulty() : "", details, textWidth, actionsWidth,
                    labelled ? textWidth - label - FACT_GAP : factWidth, facts(font, quest, false, !labelled, stacked, below, factWidth),
                    facts(font, quest, true, !labelled, stacked, below, factWidth), rewards, chipLine, stacked, roomy);
        }

        /** Holds the progress and the warning of a swap, so that nothing beside or below it moves. */
        private static int label(Font font, Quest quest) {
            return Math.max(font.width(quest.progress()), quest.offer() == null ? 0 : font.width(WARNING));
        }

        /** Beside a title of one line, else beside the last line of the text. */
        private static int chipLine(Font font, List<Fact> chips, List<String> title, boolean large, List<String> details, int width) {
            int room = width - chips.stream().mapToInt(chip -> chip.width(font) + FACT_GAP).sum();
            if (title.size() == 1 && font.width(title.getFirst()) * (large ? LARGE : 1) <= room) {
                return 0;
            }
            return !details.isEmpty() && font.width(details.getLast()) <= room ? title.size() + details.size() - 1 : -1;
        }

        private static List<List<Fact>> facts(Font font, Quest quest, boolean warn, boolean progress, boolean stacked, List<Fact> chips, int width) {
            if (!progress || quest.progress().isEmpty() && quest.offer() == null) {
                return wrap(font, chips, width);
            }
            List<List<Fact>> lines = wrap(font, List.of(progress(quest, warn && quest.offer() != null)), width);
            if (lines.isEmpty()) {
                lines.add(new ArrayList<>());
            }
            int beside = chips.stream().mapToInt(chip -> FACT_GAP + chip.width(font)).sum();
            if (!stacked && label(font, quest) + beside <= width) {
                lines.getLast().addAll(chips);
            } else {
                lines.addAll(wrap(font, chips, width));
            }
            return lines;
        }

        /** How far each picture at the back stands out beside the one in front. */
        static int step(int front) {
            return Math.round(front * BEHIND * 9 / 16);
        }

        boolean labelled() {
            return shape == Shape.ROW && barWidth < textWidth;
        }

        private int picture() {
            return quest.pictures().isEmpty() ? 0 : Math.round(ITEM * scale);
        }

        private int barHeight() {
            return quest.fraction() < 0 ? 0 : shape.side() ? LOW_BAR : BAR;
        }

        int factsHeight() {
            // Room for both states keeps the buttons in place between the two presses of a swap.
            return blockHeight(Math.max(calm.size(), warning.size()));
        }

        int textHeight() {
            return Math.max(0, title.size() * (large ? LARGE_LINE : LINE) + details.size() * LINE - LINE_GAP);
        }

        /** Where a line of the text starts, below the first one. */
        int lineY(int line) {
            int own = Math.min(line, title.size());
            return own * (large ? LARGE_LINE : LINE) + (line - own) * LINE;
        }

        private int columnHeight() {
            int height = (headed ? LINE + 1 : 0) + textHeight();
            for (int part : new int[] {barHeight(), factsHeight()}) {
                height += part == 0 ? 0 : 4 + part;
            }
            return height;
        }

        /** With the heights of the largest text and facts beside it. */
        int height(int text, int facts) {
            int bar = barHeight() == 0 ? 0 : barHeight() + (shape.side() ? 3 : 4);
            return switch (shape) {
                case POSTER -> EDGE + picture() + 4 + text + 4 + bar + facts + 5 + BUTTON + EDGE;
                case SIDE, SMALL_SIDE -> EDGE + Math.max(picture(), text) + 4 + bar + facts + 4 + BUTTON + EDGE;
                case ROW -> 2 * EDGE + Math.max(Math.max(picture(), 2 * BUTTON + BUTTON_GAP), columnHeight());
            };
        }

        Spots spots(Rect area, int text, int facts, int slack) {
            int left = area.x() + pad;
            int inner = area.width() - 2 * pad;
            int indent = art == 0 ? 0 : art + PAD;
            if (shape == Shape.ROW) {
                int middle = area.y() + area.height() / 2;
                int air = Math.clamp((area.height() - 2 * EDGE - columnHeight()) / 2, 0, 3);
                int textY = middle - columnHeight() / 2 + (headed ? LINE + 1 : -air / 2);
                int barY = textY + textHeight() + 4 + air;
                int factsY = barHeight() == 0 ? barY : barY + barHeight() + 4;
                int actions = 2 * BUTTON + BUTTON_GAP;
                return new Spots(left, middle - picture() / 2, left + indent, headed ? textY - LINE - 1 - air : textY, textY, textWidth,
                        new Rect(left + indent, barY, barWidth, barHeight()), new Rect(left + indent, factsY, textWidth, factsHeight()),
                        new Rect(area.right() - pad - actionsWidth, middle - actions / 2, actionsWidth, actions));
            }
            boolean poster = shape == Shape.POSTER;
            int step = poster ? Math.min(7, slack / 4) : 0;
            int actionsY = area.bottom() - EDGE - step - BUTTON;
            int factsY = actionsY - (poster ? 5 : 4) - step - facts;
            int barY = barHeight() == 0 ? factsY : factsY - (poster ? 4 : 3) - barHeight();
            // The text stands in the middle of the room for the largest one beside it.
            int head = poster ? text : Math.max(picture(), text);
            int headY = poster ? barY - 4 - step - text : area.y() + EDGE + (barY - 4 - area.y() - EDGE - head) / 2;
            int textY = headY + (head - textHeight()) / 2;
            int artX = poster ? area.x() + (area.width() - art) / 2 : left;
            int artY = poster ? area.y() + (headY - area.y() - picture()) / 2 : headY + (head - picture()) / 2;
            return new Spots(artX, artY, poster ? left : left + indent, textY, textY, textWidth,
                    new Rect(left, barY, inner, barHeight()), new Rect(left, factsY, inner, facts), new Rect(left, actionsY, inner, BUTTON));
        }
    }

    /** The cards beside each other: with one size for their pictures and titles, and their bars and buttons on one line. */
    private record Deck(List<Body> bodies, int text, int facts) {
        static Deck of(Font font, List<Quest> quests, Shape shape, boolean headed, Plan plan, List<Rect> areas, float scale, boolean large) {
            List<Body> bodies = IntStream.range(0, quests.size())
                    .mapToObj(i -> Body.of(font, quests.get(i), shape, headed, plan, areas.get(i).width(), scale, large)).toList();
            if (shape != Shape.ROW && !plan.apart() && bodies.stream().anyMatch(body -> body.factsHeight() > GLYPH)) {
                return of(font, quests, shape, headed, new Plan(plan.actions(), true, plan.worded()), areas, scale, large);
            }
            int text = bodies.stream().mapToInt(Body::textHeight).max().orElseThrow();
            return new Deck(bodies, text, bodies.stream().mapToInt(Body::factsHeight).max().orElseThrow());
        }

        static Deck smallest(Font font, List<Quest> quests, Shape shape, boolean headed, Plan plan, List<Rect> areas) {
            return of(font, quests, shape, headed, plan, areas, shape.scales[shape.scales.length - 1], false);
        }

        /** The largest pictures and titles that fit in the areas, or null when even the smallest do not. */
        @Nullable
        static Deck fitting(Font font, List<Quest> quests, Shape shape, boolean headed, Plan plan, List<Rect> areas) {
            for (float scale : shape.scales) {
                for (boolean large : new boolean[] {true, false}) {
                    Deck deck = of(font, quests, shape, headed, plan, areas, scale, large);
                    boolean calm = !large || deck.bodies.stream().allMatch(body -> body.title().size() <= shape.titleLines());
                    boolean narrow = !shape.side() || deck.bodies.stream().allMatch(body -> body.art() <= areas.getFirst().width() / 3);
                    if (calm && narrow && deck.height() <= areas.getFirst().height()) {
                        return deck;
                    }
                }
            }
            return null;
        }

        int height() {
            return bodies.stream().mapToInt(body -> body.height(text, facts)).max().orElseThrow();
        }

        Stream<Card> cards(boolean bonus, List<Rect> areas) {
            return IntStream.range(0, bodies.size()).mapToObj(i -> {
                Rect area = areas.get(i);
                return new Card(bodies.get(i), bonus, area, bodies.get(i).spots(area, text, facts, area.height() - height()));
            });
        }
    }

    private record Card(Body body, boolean bonus, Rect area, Spots spots) {
    }

    /** The third card at the top: the XP of today, or the level when the server does not send that. */
    private record Experience(String title, String value, double fraction, boolean full, boolean daily, String note) {
        static Experience of(@Nullable JsonObject leveling) {
            OptionalDouble daily = HubData.number(leveling, "dailyXp");
            OptionalDouble level = HubData.number(leveling, "level");
            String current = level.isPresent() ? "Level " + HubData.amount(level.getAsDouble()) : "";
            String levelXp = HubContent.xpLabel(leveling, " XP");
            String unlock = unlock(HubData.string(leveling, "nextUnlock"));
            if (daily.isPresent()) {
                double cap = HubData.number(leveling, "dailyCap").orElse(0);
                String note = unlock.isEmpty() ? Stream.of(current, levelXp).filter(text -> !text.isEmpty()).collect(Collectors.joining(", ")) : unlock;
                return new Experience("XP today", HubData.amount(daily.getAsDouble()) + (cap > 0 ? " of " + HubData.amount(cap) : " XP"),
                        cap > 0 ? daily.getAsDouble() / cap : -1, cap > 0 && daily.getAsDouble() >= cap, true, note);
            }
            if (!current.isEmpty()) {
                double needed = HubData.number(leveling, "needed").orElse(0);
                return new Experience(current, levelXp, needed > 0 ? HubData.number(leveling, "xp").orElse(0) / needed : -1, false, false, unlock);
            }
            return new Experience("Leveling", "", -1, false, false,
                    leveling == null ? "Not available on this server" : "Your level is not known yet");
        }

        // The server writes "Level 65: Unbroken, 650 coins".
        private static String unlock(String sent) {
            return sent.isEmpty() ? "" : sent.startsWith("Level ") && sent.contains(": ") ? "At l" + sent.substring(1) : "Next unlock: " + sent;
        }

        String worded() {
            return !daily || value.endsWith(" XP") ? value : value + " XP";
        }

        static int textWidth(int cardWidth) {
            return cardWidth - 2 * PAD - 2 * ITEM - EDGE;
        }

        private int height(int bar, int gap, int lines) {
            return GLYPH + (fraction < 0 ? 0 : gap + bar) + (lines == 0 ? 0 : gap + blockHeight(lines));
        }

        int least(Font font, int cardWidth) {
            return 2 * EDGE + Math.max(2 * ITEM, height(LOW_BAR, 3, split(font, note, textWidth(cardWidth)).size()));
        }
    }

    /** The daily coins of a server that says how they stand; the reward already includes a bonus. */
    private record Daily(boolean claimed, long day, long streak, String reward, boolean blocked) {
        /** Null when the server does not send this or anything in it cannot be read. */
        @Nullable
        static Daily of(JsonObject root) {
            JsonObject sent = HubData.section(HubData.section(root, "economy"), "daily");
            if (sent == null || !(sent.get("claimed") instanceof JsonPrimitive claimed) || !claimed.isBoolean()
                    || !(sent.get("reward") instanceof JsonPrimitive reward) || !reward.isString() || reward.getAsString().isBlank()) {
                return null;
            }
            OptionalLong day = HubExtras.whole(sent, "day");
            OptionalLong streak = HubExtras.whole(sent, "currentStreak");
            if (day.orElse(0) < 1 || streak.isEmpty()) {
                return null;
            }
            boolean blocked = sent.get("payoutMayBeBlocked") instanceof JsonPrimitive sure && sure.isBoolean() && sure.getAsBoolean();
            return new Daily(claimed.getAsBoolean(), day.getAsLong(), streak.getAsLong(), Ui.units(Icon.COIN, reward.getAsString().strip()),
                    blocked && !claimed.getAsBoolean());
        }

        String dayName() {
            return "Day " + HubData.amount(day);
        }

        String streakText() {
            return "Coin streak: " + HubData.amount(streak);
        }

        /** The button only opens the menu, where the coins are really collected. */
        List<String> tip() {
            return claimed ? List.of(dayName() + " is done", streakText(), "Opens the daily menu")
                    : TodayView.tip(dayName() + " is ready, " + reward, streakText(),
                    blocked ? "Your balance limit may stop the coins, the day still counts" : "", "Opens the daily menu to collect");
        }
    }

    /** The text and button beside the picture of the daily coins, wrapped for one size. */
    private record Coins(boolean ready, boolean big, List<Fact> lines, String label, List<String> tip) {
        static Coins of(Font font, Daily daily, int width, boolean big, boolean titled) {
            int room = width - indent(big) - PAD;
            List<Fact> lines = new ArrayList<>();
            if (titled) {
                lines.add(new Fact(null, COINS_TITLE, UiPalette.TEXT));
            }
            String day = daily.dayName();
            if (daily.claimed()) {
                lines.add(new Fact(Icon.CHECK, ShopArt.fitting(font, List.of(day + " is done", day + " done", "Done"),
                        room - ShopArt.chipWidth(font, Icon.CHECK, "")), UiPalette.GREEN));
            } else {
                lines.add(new Fact(null, ShopArt.fitting(font, List.of(day + " is ready", day + " ready", "Ready"), room), UiPalette.GOLD));
            }
            String streak = ShopArt.fitting(font, List.of(daily.streakText(), "Streak: " + HubData.amount(daily.streak())), room);
            (streak.isEmpty() ? split(font, daily.streakText(), room) : List.of(streak)).forEach(line -> lines.add(new Fact(null, line, UiPalette.MUTED)));
            if (daily.claimed()) {
                return new Coins(false, big, List.copyOf(lines), "Open", daily.tip());
            }
            String label = ShopArt.fitting(font, List.of(COLLECT + " " + daily.reward(), COLLECT + " " + ShopFacts.Money.of(daily.reward()).amount(), COLLECT),
                    Math.min(MAX_BUTTON, room) - LABEL_PAD);
            if (label.equals(COLLECT)) {
                split(font, daily.reward(), room).forEach(line -> lines.add(new Fact(null, line, UiPalette.GOLD)));
            }
            if (daily.blocked()) {
                split(font, "Coins may not fit", room).forEach(line -> lines.add(new Fact(null, line, UiPalette.ORANGE)));
            }
            return new Coins(true, big, List.copyOf(lines), label, daily.tip());
        }

        static int least(Font font, Daily daily, int width) {
            return Math.max(COINS_HEIGHT, of(font, daily, width, false, false).height());
        }

        /** The title and then the big picture give way to what the server says about today; the big picture also to the unit of the reward. */
        static Coins fitting(Font font, Daily daily, Rect area) {
            for (boolean titled : new boolean[] {true, false}) {
                List<Coins> sizes = Stream.of(true, false).map(big -> of(font, daily, area.width(), big, titled))
                        .filter(coins -> (!coins.big() || isBig(area)) && coins.height() <= area.height()).toList();
                if (!sizes.isEmpty()) {
                    return sizes.stream().filter(coins -> coins.whole(daily)).findFirst().orElse(sizes.getFirst());
                }
            }
            return of(font, daily, area.width(), false, false);
        }

        /** Without room for any amount on the button, the whole reward has its own line. */
        private boolean whole(Daily daily) {
            return !ready || label.equals(COLLECT) || label.equals(COLLECT + " " + daily.reward());
        }

        static int indent(boolean big) {
            return PAD + (big ? ITEM * 5 / 2 + PAD : ITEM * 2 + EDGE);
        }

        private int textHeight() {
            return blockHeight(lines.size());
        }

        int height() {
            return 2 * EDGE + textHeight() + BUTTON_GAP + BUTTON;
        }
    }

    /** Something above the challenges that keeps them from counting or from being seen. */
    private record Hint(Icon icon, String text, int color, List<String> lines) {
        static Hint of(Font font, Icon icon, String text, int color, int width) {
            return new Hint(icon, text, color, split(font, text, width - 2 * INDENT - ShopArt.chipWidth(font, icon, "")));
        }

        static List<Hint> all(Font font, String paused, boolean unseen, int width) {
            List<Hint> hints = new ArrayList<>();
            if (!paused.isEmpty()) {
                hints.add(of(font, Icon.CLOCK, paused, UiPalette.RED, width));
            }
            if (unseen) {
                hints.add(of(font, Icon.PIN, "Your pin won't show, " + BAR_OFF + " in Notifications", UiPalette.ORANGE, width));
            }
            return hints;
        }
    }

    /** All texts and places for one snapshot at one size, so that a frame only draws. */
    private record Page(JsonObject root, int width, int height, Font font, boolean modern, boolean barOff, @Nullable JsonObject leveling,
                        boolean listed, boolean paid, boolean finished, @Nullable Coins coins, Experience experience, List<String> note, List<Hint> hints,
                        String reset, String noSwaps, Layout layout, List<Card> cards) {
        boolean shows(JsonObject current, int currentWidth, int currentHeight, Font currentFont, boolean currentBarOff) {
            return root == current && width == currentWidth && height == currentHeight && font == currentFont && modern == ChatConfig.modern()
                    && barOff == currentBarOff;
        }

        static Page of(JsonObject root, int width, int height, Font font, boolean barOff) {
            JsonObject leveling = HubData.section(root, "leveling");
            Map<Boolean, List<JsonObject>> challenges = HubData.objects(leveling, "challenges").stream()
                    .collect(Collectors.partitioningBy(challenge -> isTrue(challenge, "bonus")));
            boolean paid = isTrue(leveling, "bonusPaid");
            boolean finished = paid || challenges.get(true).stream().anyMatch(TodayView::isDone);
            List<Quest> regular = challenges.get(false).stream().map(challenge -> quest(challenge, false)).toList();
            List<Quest> bonus = challenges.get(true).stream().map(challenge -> quest(challenge, finished)).toList();
            boolean headed = bonus.size() == 1 && width >= ROW_WIDTH;
            int actions = actions(font, Stream.concat(regular.stream(), bonus.stream()), width);

            Daily daily = Daily.of(root);
            Experience experience = Experience.of(leveling);
            String reset = ShopArt.fitting(font, TodayView.reset(HubExtras.whole(leveling, "resetIn")),
                    width - INDENT - ShopArt.chipWidth(font, Icon.CLOCK, ""));
            List<Quest> quests = Stream.concat(regular.stream(), bonus.stream()).toList();
            List<Hint> hints = Hint.all(font, paused(leveling), barOff && quests.stream().anyMatch(Quest::pinned), width);
            OptionalLong left = HubExtras.whole(leveling, "swapsLeft");
            boolean none = left.isPresent() && left.getAsLong() == 0 && quests.stream().anyMatch(Quest::open);
            String noSwaps = none ? swapsLeft(left, OptionalLong.empty()) : "";
            boolean streak = HubData.number(leveling, "streak").isPresent() || !HubData.string(leveling, "claimed").isEmpty();
            Function<Boolean, Layout> layouts = apart -> Layout.of(width, height, streak, regular.size(), bonus.size(),
                    blockHeight(hints.stream().mapToInt(hint -> hint.lines().size()).sum()), blockHeight(footLines(font, reset, noSwaps, width)), new Measure() {
                @Override
                public int coins(int area) {
                    return daily == null ? COINS_HEIGHT : Coins.least(font, daily, area);
                }

                @Override
                public int xp(int area) {
                    return experience.least(font, area);
                }

                @Override
                public int row(boolean extra, int first, List<Rect> cells) {
                    List<Quest> own = (extra ? bonus : regular).subList(first, first + cells.size());
                    return Deck.smallest(font, own, Shape.of(extra, cells.getFirst().width(), width), extra && headed,
                            new Plan(actions, apart, false), cells).height();
                }
            });
            // One line for progress and rewards only where that saves the player from scrolling.
            boolean apart = layouts.apply(true).height() <= height || layouts.apply(false).height() > height;
            Layout layout = layouts.apply(apart);
            Function<Boolean, List<Card>> decks = worded -> {
                Plan plan = new Plan(actions, apart, worded);
                return Stream.concat(cards(font, regular, false, false, plan, layout.regular(), width),
                        cards(font, bonus, true, headed, plan, layout.bonus(), width)).toList();
            };
            List<Card> cards = alike(decks.apply(true), decks.apply(false));
            List<String> note = split(font, experience.note(), Experience.textWidth(layout.xp().width()));
            Coins coins = daily == null ? null : Coins.fitting(font, daily, layout.coins());
            boolean listed = leveling != null && leveling.get("challenges") instanceof JsonArray;
            return new Page(root, width, height, font, ChatConfig.modern(), barOff, leveling, listed, paid, finished, coins, experience, note, hints,
                    reset, noSwaps, layout, cards);
        }

        /** Cards of one shape all name the unit of their coins, or none of them does. */
        private static List<Card> alike(List<Card> worded, List<Card> bare) {
            Set<Shape> tight = worded.stream().map(Card::body).filter(body -> !body.roomy()).map(Body::shape).collect(Collectors.toSet());
            return IntStream.range(0, worded.size()).mapToObj(i -> (tight.contains(worded.get(i).body().shape()) ? bare : worded).get(i)).toList();
        }

        /** One width for the buttons beside a whole row, so that they line up below each other. */
        private static int actions(Font font, Stream<Quest> quests, int width) {
            int most = Math.min(MAX_BUTTON, width * 2 / 5);
            return quests.map(Quest::offer).filter(offer -> offer != null && offer.readable(font, most)).mapToInt(offer -> offer.width(font))
                    .reduce(width >= WIDE ? 122 : 100, Math::max);
        }

        private static Stream<Card> cards(Font font, List<Quest> quests, boolean bonus, boolean headed, Plan plan, List<Rect> areas, int width) {
            Map<Integer, List<Integer>> rows = IntStream.range(0, areas.size()).boxed()
                    .collect(Collectors.groupingBy(i -> areas.get(i).y(), TreeMap::new, Collectors.toList()));
            return rows.values().stream().flatMap(row -> {
                List<Quest> own = row.stream().map(quests::get).toList();
                List<Rect> places = row.stream().map(areas::get).toList();
                return deck(font, own, Shape.of(bonus, places.getFirst().width(), width), headed, plan, places).cards(bonus, places);
            });
        }

        private static Deck deck(Font font, List<Quest> quests, Shape shape, boolean headed, Plan plan, List<Rect> areas) {
            boolean pictured = quests.stream().noneMatch(quest -> quest.pictures().isEmpty());
            Deck posters = shape == Shape.SIDE && pictured ? Deck.fitting(font, quests, Shape.POSTER, false, plan, areas) : null;
            Deck deck = posters != null ? posters : Deck.fitting(font, quests, shape, headed, plan, areas);
            return deck != null ? deck : Deck.smallest(font, quests, shape, headed, plan, areas);
        }
    }

    TodayView() {
        this(Util::getMillis);
    }

    TodayView(LongSupplier clock) {
        this.clock = clock;
    }

    /** Draws in content coordinates and returns the content height. */
    int draw(BetterUiScreen s, JsonObject root, int width, int height) {
        NoticeState notices = ClientUi.notices();
        boolean barOff = notices != null && !notices.on(NoticeKind.CHALLENGE_BAR);
        if (page == null || !page.shows(root, width, height, s.font(), barOff)) {
            page = Page.of(root, width, height, s.font(), barOff);
        }
        Layout layout = page.layout();
        if (layout.streak().height() > 0) {
            try (Motion.Scope in = Motion.enter(s.graphics(), layout.streak(), 0)) {
                streak(s, page.leveling(), layout.streak());
            }
        }
        try (Motion.Scope in = Motion.enter(s.graphics(), layout.coins(), 1)) {
            if (page.coins() != null && canOpen(Actions.Menu.DAILY_REWARD)) {
                coins(s, page.coins(), layout.coins());
                collected(s.graphics(), page.coins(), layout.coins());
            } else {
                coins(s, page.listed(), layout.coins());
            }
        }
        try (Motion.Scope in = Motion.enter(s.graphics(), layout.xp(), 2)) {
            xp(s, page.experience(), page.note(), layout.xp());
        }
        hints(s, page.hints(), layout.hints());
        if (page.cards().isEmpty()) {
            notice(s, page.listed(), layout.notice());
        }
        int order = 3;
        for (Card card : page.cards()) {
            try (Motion.Scope in = Motion.enter(s.graphics(), card.area(), order++)) {
                finishing(s, card, page.paid());
            }
        }
        if (layout.heading().height() > 0) {
            heading(s, page.paid(), page.finished(), layout.bonus().size() > 1, layout.heading());
        }
        foot(s, page.reset(), page.noSwaps(), layout.foot());
        return layout.height();
    }

    /** The first finished bonus closes the other choices for the rest of the day. */
    static Quest quest(JsonObject challenge, boolean bonusFinished) {
        String id = HubData.string(challenge, "id");
        OptionalDouble target = HubData.number(challenge, "target");
        OptionalDouble progress = HubData.number(challenge, "progress");
        OptionalDouble xp = HubData.number(challenge, "xp");
        boolean known = target.isPresent() && target.getAsDouble() > 0 && progress.isPresent();
        double reached = known ? Math.min(progress.getAsDouble(), target.getAsDouble()) : 0;
        boolean done = isDone(challenge);
        boolean closed = bonusFinished && !done;
        List<String> lines = HubData.string(challenge, "title").lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
        String title = lines.isEmpty() ? "" : lines.getFirst();
        return new Quest(id, title, HubData.string(challenge, "difficulty"), lines.stream().skip(1).toList(), pictures(challenge, title),
                known ? grouped(reached) + " of " + grouped(target.getAsDouble()) : "",
                known ? reached / target.getAsDouble() : -1, known ? (int) Math.clamp(target.getAsDouble(), 1, PIECES) : 0,
                xp.isPresent() ? "+" + grouped(xp.getAsDouble()) + " XP" : "", Ui.units(Icon.COIN, HubData.string(challenge, "coins")),
                switch (HubData.string(challenge, "tracked")) {
                    case "true" -> Boolean.TRUE;
                    case "false" -> Boolean.FALSE;
                    default -> null;
                }, done, closed, done || closed || id.isEmpty() ? null : offer(challenge, id));
    }

    /** The things that count when the server names them, else what the title or the kind of challenge shows. */
    private static List<ItemStack> pictures(JsonObject challenge, String title) {
        List<ItemStack> things = new ArrayList<>();
        for (HubExtras.Subject subject : HubExtras.subjects(challenge)) {
            ItemStack thing = Pictures.subject(subject);
            if (!thing.isEmpty() && things.size() < SHOWN_PICTURES && things.stream().noneMatch(other -> ItemStack.isSameItem(other, thing))) {
                things.add(thing);
            }
        }
        if (things.isEmpty()) {
            ItemStack thing = Pictures.challenge(title, HubData.string(challenge, "icon"));
            return thing.isEmpty() ? List.of() : List.of(thing);
        }
        return List.copyOf(things);
    }

    /** A challenge counts single items, so its amounts are never rounded to thousands. */
    private static String grouped(double amount) {
        return String.format(Locale.ROOT, "%,.0f", amount);
    }

    @Nullable
    private static Offer offer(JsonObject challenge, String id) {
        if (HubData.number(challenge, "rerollPrice").isEmpty()) {
            return null;
        }
        long price = challenge.get("rerollPrice").getAsLong();
        return new Offer(id + ' ' + price, price == 0 ? "free" : HubData.string(challenge, "rerollLabel"), price == 0);
    }

    private static boolean isTrue(@Nullable JsonObject parent, String key) {
        return HubData.string(parent, key).equals("true");
    }

    private static boolean isDone(JsonObject challenge) {
        double target = HubData.number(challenge, "target").orElse(0);
        return target > 0 && HubData.number(challenge, "progress").orElse(0) >= target;
    }

    /** From long to short; empty when the server does not say when the challenges end. */
    static List<String> reset(OptionalLong seconds) {
        if (seconds.isEmpty()) {
            return List.of();
        }
        long minutes = Math.ceilDiv(seconds.getAsLong(), 60L);
        if (minutes == 0) {
            return List.of("New challenges soon");
        }
        String left = Stream.of(counted(minutes / 60, "hour"), counted(minutes % 60, "minute"))
                .filter(part -> !part.isEmpty()).collect(Collectors.joining(" "));
        return List.of("New challenges in " + left, "New challenges in " + (minutes < 60 ? "" : minutes / 60 + "h ") + minutes % 60 + "m");
    }

    /** The server's own text; anything else than a text says nothing. */
    private static String paused(@Nullable JsonObject leveling) {
        boolean sent = leveling != null && leveling.get("paused") instanceof JsonPrimitive text && text.isString();
        return sent ? HubData.string(leveling, "paused").replaceAll("\\s+", " ") : "";
    }

    /** The free swaps are a part of all that are left; empty when the server sends neither. */
    private static String swapsLeft(OptionalLong left, OptionalLong free) {
        if (left.isEmpty()) {
            return free.isEmpty() ? "" : (free.getAsLong() == 0 ? "No free swaps" : counted(free.getAsLong(), "free swap")) + " left today";
        }
        long all = left.getAsLong();
        String total = (all == 0 ? "No swaps" : counted(all, "swap")) + " left today";
        return all == 0 || free.isEmpty() || free.getAsLong() > all ? total : total + ", " + (free.getAsLong() == 0 ? "none" : free.getAsLong()) + " free";
    }

    private static String counted(long amount, String unit) {
        return amount == 0 ? "" : amount + " " + unit + (amount == 1 ? "" : "s");
    }

    private static void hints(BetterUiScreen s, List<Hint> hints, Rect area) {
        int y = area.y();
        for (Hint hint : hints) {
            int x = area.x() + INDENT;
            ShopArt.chip(s.graphics(), s.font(), hint.icon(), hint.lines().getFirst(), x, y, hint.color());
            for (int i = 1; i < hint.lines().size(); i++) {
                ShopArt.text(s.graphics(), s.font(), hint.lines().get(i), x + ShopArt.chipWidth(s.font(), hint.icon(), ""), y + i * LINE, 1, hint.color());
            }
            detail(s, new Rect(area.x(), y, area.width(), blockHeight(hint.lines().size())), hint.text());
            y += hint.lines().size() * LINE;
        }
    }

    /** One line when both texts fit beside each other. */
    private static int footLines(Font font, String reset, String noSwaps, int width) {
        if (reset.isEmpty() || noSwaps.isEmpty()) {
            return reset.isEmpty() && noSwaps.isEmpty() ? 0 : 1;
        }
        int both = ShopArt.chipWidth(font, Icon.CLOCK, reset) + FACT_GAP + ShopArt.chipWidth(font, Icon.DICE, noSwaps);
        return 2 * INDENT + both <= width ? 1 : 2;
    }

    private static void foot(BetterUiScreen s, String reset, String noSwaps, Rect area) {
        if (!reset.isEmpty()) {
            ShopArt.chip(s.graphics(), s.font(), Icon.CLOCK, reset, area.x() + INDENT, area.y(), UiPalette.MUTED);
            detail(s, atIcon(new Rect(area.x(), area.y(), area.width(), GLYPH), Icon.CLOCK), reset);
        }
        if (!noSwaps.isEmpty()) {
            boolean beside = !reset.isEmpty() && area.height() == GLYPH;
            int x = beside ? area.right() - INDENT - ShopArt.chipWidth(s.font(), Icon.DICE, noSwaps) : area.x() + INDENT;
            int y = area.bottom() - GLYPH;
            ShopArt.chip(s.graphics(), s.font(), Icon.DICE, noSwaps, x, y, UiPalette.MUTED);
            detail(s, atIcon(new Rect(x - INDENT, y, area.width(), GLYPH), Icon.DICE), noSwaps);
        }
    }

    private static void streak(BetterUiScreen s, @Nullable JsonObject leveling, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        ShopArt.panel(g, area, UiPalette.RAISED, 0);
        OptionalDouble days = HubData.number(leveling, "streak");
        boolean burning = days.orElse(0) > 0;
        boolean big = isBig(area);
        int x = area.x() + (big ? WIDE_PAD : PAD);
        if (days.isPresent()) {
            int size = ITEM * (big && area.width() >= ROOMY ? 3 : 2);
            Rect picture = new Rect(x, area.y() + (area.height() - size) / 2, size, size);
            if (burning) {
                int cx = x + size / 2;
                ShopArt.glow(g, cx, area.y() + area.height() / 2, Math.min(cx - area.x(), area.height() / 2), UiPalette.ORANGE);
                GameArt.fire(g, picture);
            } else {
                GameArt.campfire(g, picture);
            }
            x = picture.right() + PAD;
        }

        int room = area.right() - PAD - x;
        String count = HubData.amount(days.orElse(0)) + (days.orElse(0) == 1 ? " day" : " days");
        // Better-Leveling awards the login XP by itself; only the coins need a claim.
        String claimed = HubData.string(leveling, "claimed");
        String login = switch (claimed) {
            case "true" -> ShopArt.fitting(font, List.of("Login XP is in", "XP is in"), room);
            case "false" -> ShopArt.fitting(font, List.of("Login XP is not in yet", "No login XP yet"), room);
            default -> "";
        };
        String title = days.isEmpty() ? "Daily login" : !burning ? "No streak yet" : big ? count
                : ShopArt.fitting(font, List.of(count + " in a row", count), room);
        float size = big ? Math.max(1, ShopArt.scaleFor(font, title, room, 2, LARGE)) : 1;
        boolean counted = big && burning;
        int height = Math.round(GLYPH * size) + (counted ? 5 + GLYPH : 0) + (login.isEmpty() ? 0 : 4 + GLYPH);
        int y = area.y() + (area.height() - height) / 2;
        ShopArt.text(g, font, title, x, y, size, UiPalette.TEXT);
        y += Math.round(GLYPH * size);
        if (counted) {
            ShopArt.text(g, font, "in a row", x, y + 5, 1, UiPalette.MUTED);
            y += 5 + GLYPH;
        }
        if (!login.isEmpty()) {
            ShopArt.text(g, font, login, x, y + 4, 1, claimed.equals("true") ? UiPalette.GREEN : UiPalette.TEXT);
        }
        detail(s, area, burning ? count + " in a row" : title, login);
    }

    private static boolean isBig(Rect card) {
        return card.height() >= BIG_TOP && card.width() >= BIG_WIDTH;
    }

    private static void coins(BetterUiScreen s, Coins coins, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        ShopArt.panel(g, area, UiPalette.RAISED, coins.ready() ? UiPalette.GOLD : 0);
        chest(g, area, coins.big());
        int x = area.x() + Coins.indent(coins.big());
        int gap = Math.clamp(area.height() - 2 * EDGE - coins.textHeight() - BUTTON, BUTTON_GAP, 5);
        int y = area.y() + (area.height() - coins.textHeight() - gap - BUTTON) / 2;
        for (int i = 0; i < coins.lines().size(); i++) {
            Fact line = coins.lines().get(i);
            if (line.icon() == null) {
                ShopArt.text(g, font, line.text(), x, y + i * LINE, 1, line.color());
            } else {
                ShopArt.chip(g, font, line.icon(), line.text(), x, y + i * LINE, line.color());
            }
        }
        int width = Math.min(area.right() - PAD - x, Math.max(COINS_WIDTH, font.width(coins.label()) + LABEL_PAD));
        button(s, new Rect(x, y + coins.textHeight() + gap, width, BUTTON), null, List.of(coins.label()), coins.ready() ? Look.GOLD : Look.QUIET,
                OPEN_COINS, coins.tip(), () -> s.action("today_claim", ""));
    }

    /** An older server does not say whether the coins are ready, so this only opens their menu. */
    private static void coins(BetterUiScreen s, boolean listed, Rect area) {
        GuiGraphics g = s.graphics();
        boolean offered = canOpen(Actions.Menu.DAILY_REWARD);
        boolean big = area.height() >= BIG_TOP;
        ShopArt.panel(g, area, UiPalette.RAISED, offered ? UiPalette.GOLD : 0);
        chest(g, area, big);
        int x = area.x() + Coins.indent(big);
        int room = area.right() - PAD - x;
        List<String> state = big ? split(s.font(), offered ? COINS : "Not on this server", room) : List.of();
        int height = GLYPH + (state.isEmpty() ? 0 : 5 + blockHeight(state.size())) + 5 + BUTTON;
        int y = area.y() + (area.height() - height) / 2;
        ShopArt.text(g, s.font(), COINS_TITLE, x, y, 1, UiPalette.TEXT);
        for (int i = 0; i < state.size(); i++) {
            ShopArt.text(g, s.font(), state.get(i), x, y + GLYPH + 5 + i * LINE, 1, UiPalette.MUTED);
        }
        Rect button = new Rect(x, y + height - BUTTON, Math.min(COINS_WIDTH, room), BUTTON);
        button(s, button, null, List.of("Open"), offered ? Look.GOLD : Look.OFF, OPEN_COINS, List.of(COINS), () -> {
            // An older server only knows the menu action.
            if (listed) {
                s.action("today_claim", "");
            } else {
                openMenu(s, Actions.Menu.DAILY_REWARD);
            }
        });
        if (!offered) {
            detail(s, area, COINS_TITLE, "Not on this server");
        }
    }

    /** Halfway the height of its card, in the middle of the room that {@link Coins#indent} keeps free. */
    private static void chest(GuiGraphics g, Rect area, boolean big) {
        int size = ITEM * (big ? 3 : 2);
        int cx = area.x() + PAD + (big ? 20 : ITEM);
        GameArt.chest(g, new Rect(cx - size / 2, area.y() + (area.height() - size) / 2, size, size));
    }

    private static void xp(BetterUiScreen s, Experience experience, List<String> note, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        ShopArt.panel(g, area, UiPalette.RAISED, 0);
        boolean big = area.height() >= 2 * EDGE + experience.height(BAR, 5, note.size()) && area.height() >= BIG_TOP;
        float scale = big ? 2.5F : 2;
        int bottle = Math.round(ITEM * scale);
        ShopArt.item(g, font, Pictures.item(XP_BOTTLE), area.x() + PAD + ITEM - bottle / 2, area.y() + (area.height() - bottle) / 2, scale, 0, 0);
        int width = Experience.textWidth(area.width());
        int x = area.right() - PAD - width;
        int gap = big ? 5 : 3;
        int bar = big ? BAR : LOW_BAR;
        int y = area.y() + (area.height() - experience.height(bar, gap, note.size())) / 2;
        int valueWidth = font.width(experience.value());
        String title = ShopArt.fitting(font, experience.daily() ? List.of(experience.title(), "XP") : List.of(experience.title()), width - valueWidth - EDGE);
        ShopArt.text(g, font, title, x, y, 1, UiPalette.TEXT);
        String value = experience.worded();
        if (font.width(title) + EDGE + font.width(value) > width) {
            value = experience.value();
        }
        ShopArt.text(g, font, value, x + width - font.width(value), y, 1, experience.full() ? UiPalette.GREEN : UiPalette.TEXT);
        y += GLYPH;
        if (experience.fraction() >= 0) {
            int color = experience.daily() ? UiPalette.GREEN : UiPalette.CYAN;
            Rect pieces = new Rect(x, y + gap, width, bar);
            ShopArt.pieces(g, pieces, (int) Motion.fill(pieces, filled(experience.fraction(), PIECES)), PIECES, color);
            y += gap + bar;
        }
        for (String line : note) {
            ShopArt.text(g, font, line, x, y + gap, 1, UiPalette.MUTED);
            y += LINE;
        }
        detail(s, area, experience.title(), experience.value(), experience.note());
    }

    /** A little progress is never hidden, and only a full bar looks full. */
    private static int filled(double fraction, int places) {
        return fraction >= 1 ? places : Math.min(places - 1, (int) Math.ceil(fraction * places - ROUNDING));
    }

    private static void notice(BetterUiScreen s, boolean listed, Rect area) {
        GuiGraphics g = s.graphics();
        ShopArt.panel(g, area, UiPalette.RAISED, 0);
        List<Actions.Menu> menus = Stream.of(Actions.Menu.TODAY, Actions.Menu.DAILIES).filter(TodayView::canOpen).toList();
        int inner = area.width() - 2 * PAD;
        int y = area.y() + (area.height() - NOTICE_HEIGHT) / 2 + PAD;
        int middle = area.x() + area.width() / 2;
        ShopArt.icon(g, Icon.CLOCK, middle - Icon.CLOCK.width(), y, 2, UiPalette.DISABLED);
        centered(s, "Daily challenges", middle, y + 21, UiPalette.TEXT);
        String state = listed ? "No challenges for today yet" : menus.isEmpty() ? "Not available on this server" : "Open them in the server menu";
        centered(s, state, middle, y + 33, UiPalette.MUTED);
        detail(s, new Rect(area.x(), y, area.width(), 33 + GLYPH), "Daily challenges", state);
        if (menus.isEmpty()) {
            return;
        }
        int width = Math.min(MENU_WIDTH, (inner - BUTTON_GAP * (menus.size() - 1)) / menus.size());
        int x = middle - (menus.size() * (width + BUTTON_GAP) - BUTTON_GAP) / 2;
        for (Actions.Menu menu : menus) {
            String label = menu == Actions.Menu.TODAY ? "Today's overview" : "Daily Challenges";
            button(s, new Rect(x, y + 49, width, BUTTON), null, List.of(label, menu.label()), Look.QUIET, label, List.of(), () -> openMenu(s, menu));
            x += width + BUTTON_GAP;
        }
    }

    private static void centered(BetterUiScreen s, String text, int middle, int y, int color) {
        ShopArt.text(s.graphics(), s.font(), text, middle - s.font().width(text) / 2, y, 1, color);
    }

    private static void heading(BetterUiScreen s, boolean paid, boolean finished, boolean choices, Rect area) {
        String state = paid ? "Bonus paid" : "Bonus done";
        int room = area.width() - INDENT - ShopArt.chipWidth(s.font(), Icon.STAR, "");
        String title = ShopArt.fitting(s.font(), !choices ? List.of(finished ? state : BONUS) : finished ? List.of(state + ", the others are closed", state)
                : List.of("Finish one of these for the bonus, the others then close", "Finish one, the others then close", "Finish one of these"), room);
        ShopArt.chip(s.graphics(), s.font(), Icon.STAR, title, area.x() + INDENT, area.y(), finished ? UiPalette.GREEN : UiPalette.GOLD);
        detail(s, atIcon(area, Icon.STAR), title);
    }

    /** Without the gap below the last line. */
    private static int blockHeight(int lines) {
        return Math.max(0, lines * LINE - LINE_GAP);
    }

    private static List<String> split(Font font, String text, int width) {
        return font.getSplitter().splitLines(text, width, Style.EMPTY).stream().map(FormattedText::getString).toList();
    }

    /** Two lines break where the widest of them is shortest, so that no single word is left over. */
    private static List<String> balanced(Font font, String text, int width) {
        List<String> lines = split(font, text, width);
        if (lines.size() != 2) {
            return lines;
        }
        return IntStream.range(0, text.length()).filter(i -> text.charAt(i) == ' ').mapToObj(i -> List.of(text.substring(0, i), text.substring(i + 1)))
                .min(Comparator.comparingInt(pair -> widest(font, pair))).filter(pair -> widest(font, pair) <= width).orElse(lines);
    }

    private static int widest(Font font, List<String> lines) {
        return lines.stream().mapToInt(font::width).max().orElse(0);
    }

    private static Fact progress(Quest quest, boolean warn) {
        return warn ? new Fact(null, WARNING, UiPalette.RED) : new Fact(null, quest.progress(), quest.closed() ? UiPalette.MUTED : UiPalette.TEXT);
    }

    private static List<Fact> chips(Quest quest, boolean worded) {
        return Stream.of(new Fact(Icon.XP, quest.xp(), quest.closed() ? UiPalette.MUTED : UiPalette.GREEN),
                        new Fact(Icon.COIN, worded ? quest.coins() : ShopFacts.Money.of(quest.coins()).amount(),
                                quest.closed() ? UiPalette.MUTED : UiPalette.GOLD))
                .filter(chip -> !chip.text().isEmpty()).toList();
    }

    /** Puts as many facts on each line as fit; one that is too wide continues on the next line. */
    private static List<List<Fact>> wrap(Font font, List<Fact> facts, int width) {
        List<List<Fact>> lines = new ArrayList<>();
        int used = 0;
        for (Fact fact : facts) {
            int room = width - (fact.icon() == null ? 0 : ShopArt.chipWidth(font, fact.icon(), ""));
            for (String part : split(font, fact.text(), room)) {
                Fact shown = new Fact(fact.icon(), part, fact.color());
                if (lines.isEmpty() || used + FACT_GAP + shown.width(font) > width) {
                    lines.add(new ArrayList<>());
                    used = shown.width(font);
                } else {
                    used += FACT_GAP + shown.width(font);
                }
                lines.getLast().add(shown);
            }
        }
        return lines;
    }

    /** A challenge that finishes while the page is open pops, flashes green and throws sparks. */
    private void finishing(BetterUiScreen s, Card card, boolean paid) {
        GuiGraphics g = s.graphics();
        Quest quest = card.body().quest();
        Rect area = card.area();
        float t = Motion.flash(List.of(quest.id(), quest.name()), quest.done());
        if (t < 0) {
            card(s, card, paid);
            return;
        }
        int cx = area.x() + area.width() / 2;
        int cy = area.y() + area.height() / 2;
        float pop = 1 + 0.025F * (float) Math.sin(Math.min(1, t * Motion.FLASH / Motion.POP) * Math.PI);
        try (Motion.Scope popped = Motion.scaled(g, cx, cy, pop)) {
            card(s, card, paid);
            flash(g, area, UiPalette.GREEN, t);
        }
        Motion.sparks(g, cx, cy, area.width() / 2, area.height() / 2, t, 0xFF5AD584, 0xFFC9FFDC);
    }

    /** The coin card flashes gold once the server says the coins are no longer waiting. */
    private static void collected(GuiGraphics g, Coins coins, Rect area) {
        float t = Motion.flash("today-collected", !coins.ready());
        if (t >= 0) {
            flash(g, area, UiPalette.GOLD, t);
        }
    }

    private static void flash(GuiGraphics g, Rect area, int color, float t) {
        g.fill(area.x(), area.y(), area.right(), area.bottom(), FLASH_Z, MenuPainter.alpha(color, Math.round(90 * (1 - t))));
    }

    private void card(BetterUiScreen s, Card card, boolean paid) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Body body = card.body();
        Quest quest = body.quest();
        Spots at = card.spots();
        boolean gold = card.bonus() && quest.open();
        int accent = quest.done() ? UiPalette.GREEN : quest.closed() ? UiPalette.DISABLED : gold ? UiPalette.GOLD : UiPalette.CYAN;
        ShopArt.panel(g, card.area(), quest.done() ? DONE_FILL : gold ? BONUS_FILL : UiPalette.RAISED,
                quest.done() || gold || quest.pinned() ? accent : 0);
        art(g, font, body, at, card.area(), accent);

        ShopArt.text(g, font, body.corner(), card.area().x() + body.pad(), card.area().y() + PAD, 1, UiPalette.MUTED);
        if (body.headed()) {
            ShopArt.chip(g, font, Icon.STAR, BONUS, at.textX(), at.headerY(), UiPalette.GOLD);
        }
        for (int i = 0; i < body.title().size(); i++) {
            line(g, font, body, at, body.title().get(i), i, body.large() ? LARGE : 1, quest.closed() ? UiPalette.MUTED : UiPalette.TEXT);
        }
        for (int i = 0; i < body.details().size(); i++) {
            line(g, font, body, at, body.details().get(i), body.title().size() + i, 1, UiPalette.MUTED);
        }

        boolean warn = quest.offer() != null && armed(quest.offer().arg());
        if (at.bar().height() > 0) {
            int shown = (int) Motion.fill(at.bar(), filled(quest.fraction(), quest.places()));
            ShopArt.pieces(g, at.bar(), shown, quest.places(), accent);
            if (body.labelled()) {
                Fact progress = progress(quest, warn);
                ShopArt.text(g, font, progress.text(), at.bar().right() + FACT_GAP, at.bar().y(), 1, progress.color());
            }
        }
        if (body.chipLine() >= 0) {
            boolean lower = body.large() && body.chipLine() < body.title().size();
            facts(g, font, body.rewards(), at.textX(), at.textY() + body.lineY(body.chipLine()) + (lower ? LINE_GAP : 0), body.textWidth());
        }
        int lineY = at.facts().y();
        for (List<Fact> line : warn ? body.warning() : body.calm()) {
            int used = body.stacked() ? line.stream().mapToInt(fact -> fact.width(font) + FACT_GAP).sum() - FACT_GAP : at.facts().width();
            int indent = body.shape() == Shape.POSTER ? (at.facts().width() - used) / 2 : 0;
            facts(g, font, line, at.facts().x() + indent, lineY, used);
            lineY += LINE;
        }
        actions(s, quest, card.bonus() && paid, body.shape() == Shape.ROW, at.actions());
        if (!quest.canToggle() && quest.offer() == null) {
            Rect area = card.area();
            detail(s, switch (body.shape()) {
                case POSTER -> area;
                case SIDE, SMALL_SIDE -> new Rect(area.x(), area.y(), area.width() / 2, at.actions().y() - area.y());
                case ROW -> at.actions();
            }, quest.name(), quest.summary());
        }
    }

    private static void line(GuiGraphics g, Font font, Body body, Spots at, String text, int line, float scale, int color) {
        int offset = body.shape() == Shape.POSTER ? (int) (at.textWidth() - font.width(text) * scale) / 2 : 0;
        ShopArt.text(g, font, text, at.textX() + offset, at.textY() + body.lineY(line), scale, color);
    }

    /** The first picture stands in front, the others behind it at its right and left. */
    private static void art(GuiGraphics g, Font font, Body body, Spots at, Rect area, int accent) {
        List<ItemStack> pictures = body.quest().pictures();
        if (pictures.isEmpty()) {
            return;
        }
        int front = Math.round(ITEM * body.scale());
        int step = Body.step(front);
        int cx = at.artX() + body.art() / 2;
        int cy = at.artY() + front / 2;
        int radius = Stream.of(front * 3 / 4, cx - area.x(), cy - area.y(), area.bottom() - cy).min(Integer::compare).orElseThrow();
        ShopArt.glow(g, cx, cy, radius, accent);
        int x = at.artX() + (pictures.size() == SHOWN_PICTURES ? step : 0);
        int back = Math.round(front * BEHIND);
        g.pose().pushPose();
        // Far enough back that no corner of these blocks cuts through the one in front.
        g.pose().translate(0, 0, -BEHIND_DEPTH * body.scale());
        for (int i = 1; i < pictures.size(); i++) {
            ShopArt.item(g, font, pictures.get(i), i == 1 ? x + front - back + step : x - step, at.artY() + front - back, body.scale() * BEHIND, 0, 0);
        }
        g.pose().popPose();
        ShopArt.item(g, font, pictures.getFirst(), x, at.artY(), body.scale(), 0, 0);
    }

    private static void facts(GuiGraphics g, Font font, List<Fact> facts, int x, int y, int width) {
        int right = x + width - facts.stream().filter(fact -> fact.icon() != null).mapToInt(fact -> fact.width(font) + FACT_GAP).sum() + FACT_GAP;
        for (Fact fact : facts) {
            if (fact.icon() == null) {
                ShopArt.text(g, font, fact.text(), x, y, 1, fact.color());
            } else {
                right = ShopArt.chip(g, font, fact.icon(), fact.text(), right, y, fact.color()) + FACT_GAP;
            }
        }
    }

    private void actions(BetterUiScreen s, Quest quest, boolean paid, boolean stacked, Rect room) {
        boolean second = quest.offer() != null || !quest.open();
        int single = Math.min(MAX_BUTTON, room.width());
        Rect first = new Rect(room.x() + (room.width() - single) / 2, room.y() + (room.height() - BUTTON) / 2, single, BUTTON);
        Rect last = first;
        if (quest.canToggle() && second) {
            int right = stacked ? room.width() : swapWidth(s.font(), quest.offer(), room.width());
            int left = stacked ? room.width() : Math.min(MAX_BUTTON, room.width() - BUTTON_GAP - right);
            first = new Rect(room.x(), room.y(), left, BUTTON);
            last = new Rect(room.right() - right, room.bottom() - BUTTON, right, BUTTON);
        }
        if (quest.canToggle()) {
            // The label stays the same after a press, so the keyboard keeps its choice.
            boolean barOff = page.barOff();
            String effect = quest.pinned() ? barOff ? "Pinned, but " + BAR_OFF : "Shown now, takes it off your screen"
                    : barOff ? "Pins it, but " + BAR_OFF : "Keeps its progress on your screen";
            button(s, first, Icon.PIN, quest.pinned() ? List.of(barOff ? PINNED : ON_SCREEN, "On") : List.of(barOff ? "Pin" : "Show"),
                    quest.pinned() ? Look.OUTLINED : Look.QUIET, "On screen: " + quest.name(), tip(effect, quest),
                    () -> s.action("today_track", quest.id()));
        }
        if (quest.offer() != null) {
            swap(s, quest, quest.offer(), last);
        } else if (quest.done()) {
            String done = ShopArt.fitting(s.font(), paid ? List.of("Done! Bonus is in", "Done!") : List.of("Done!"),
                    last.width() - ShopArt.chipWidth(s.font(), Icon.CHECK, ""));
            int width = ShopArt.chipWidth(s.font(), Icon.CHECK, done);
            ShopArt.chip(s.graphics(), s.font(), Icon.CHECK, done, last.x() + (last.width() - width) / 2, last.y() + (BUTTON - GLYPH) / 2, UiPalette.GREEN);
        } else if (quest.closed()) {
            String closed = ShopArt.fitting(s.font(), List.of("Another bonus was done", "Closed"), last.width());
            centered(s, closed, last.x() + last.width() / 2, last.y() + (BUTTON - GLYPH) / 2, UiPalette.MUTED);
        }
    }

    /** Half of the room, or more for the words of the swap; the pin gives up its words before a price is cut off. */
    private static int swapWidth(Font font, @Nullable Offer offer, int room) {
        int half = Math.min(MAX_BUTTON, (room - BUTTON_GAP) / 2);
        if (offer == null) {
            return half;
        }
        int most = Math.min(MAX_BUTTON, room - BUTTON_GAP - BUTTON);
        int words = offer.readable(font, most) ? offer.width(font) : LABEL_PAD + font.width(IN_DAILIES);
        int dice = Icon.DICE.width() + ICON_GAP;
        int pin = LABEL_PAD + font.width(ON_SCREEN) + Icon.PIN.width() + ICON_GAP;
        return Math.clamp(words + dice + BUTTON_GAP + pin <= room ? words + dice : words, half, most);
    }

    private void swap(BetterUiScreen s, Quest quest, Offer offer, Rect area) {
        String left = swapsLeft(HubExtras.whole(page.leveling(), "swapsLeft"), HubExtras.whole(page.leveling(), "freeSwapsLeft"));
        if (!offer.readable(s.font(), area.width())) {
            // The server's own menu shows the price in full.
            button(s, area, Icon.DICE, List.of(IN_DAILIES, "Dailies"), canOpen(Actions.Menu.DAILIES) ? Look.QUIET : Look.OFF,
                    IN_DAILIES + ": " + quest.name(), tip("Opens the server menu with the price", left), () -> openMenu(s, Actions.Menu.DAILIES));
            return;
        }
        boolean armed = armed(offer.arg());
        String price = offer.free() ? "free" : "for " + offer.price();
        button(s, area, Icon.DICE, List.of(armed ? offer.confirm() : offer.swap()),
                armed ? Look.DANGER : Look.QUIET, "Swap: " + quest.name(),
                armed ? List.of(WARNING, "Press again to swap " + price) : tip("Another challenge, " + price, quest.summary(), left), () -> {
                    if (confirm(offer.arg())) {
                        s.action("today_reroll", offer.arg());
                    } else {
                        Minecraft.getInstance().getNarrator().sayNow(WARNING + ". Press again to swap " + price);
                    }
                });
    }

    private static List<String> tip(String action, Quest quest) {
        return tip(action, quest.summary());
    }

    private static List<String> tip(String... lines) {
        return Stream.of(lines).filter(line -> !line.isEmpty()).toList();
    }

    private static void button(BetterUiScreen s, Rect area, @Nullable Icon icon, List<String> labels, Look look, String label, List<String> tip,
                               Runnable action) {
        Ui.button(s.graphics(), s.font(), area, icon, labels, look, s.pointed(area));
        if (look != Look.OFF) {
            s.hit(area, label, tip, action);
        }
    }

    private static Rect atIcon(Rect line, Icon icon) {
        return new Rect(line.x(), line.y(), 2 * INDENT + icon.width(), line.height());
    }

    /** For the keyboard and the narrator; the arrows go to the nearest middle, so it stays in line with the buttons or away from them. */
    private static void detail(BetterUiScreen s, Rect area, String... texts) {
        s.hit(area, Stream.of(texts).filter(text -> !text.isEmpty()).collect(Collectors.joining(". ")), List.of(), null);
    }

    private boolean armed(String offer) {
        return offer.equals(armedOffer) && clock.getAsLong() - armedAt <= MAX_CONFIRM_MILLIS;
    }

    /** True on the second press, like the Better-Leveling menu; the minimum delay keeps a double-click from confirming. */
    private boolean confirm(String offer) {
        long now = clock.getAsLong();
        if (!armed(offer)) {
            armedOffer = offer;
            armedAt = now;
            return false;
        }
        if (now - armedAt < MIN_CONFIRM_MILLIS) {
            return false;
        }
        armedOffer = "";
        return true;
    }

    private static boolean canOpen(Actions.Menu menu) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && HubContent.canOpen(connection.getCommands().getRoot(), menu);
    }

    private static void openMenu(BetterUiScreen s, Actions.Menu menu) {
        s.action("menu", menu.id());
    }
}
