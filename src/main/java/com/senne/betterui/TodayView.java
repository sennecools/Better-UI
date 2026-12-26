package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;

/** The Quest Board: login streak and daily XP above today's challenges, with the bonus choices under one heading. */
final class TodayView {
    static final int GAP = 6;
    static final int WIDE = 480;
    static final int ROW_WIDTH = 320;
    static final int STREAK_HEIGHT = 36;
    static final int XP_HEIGHT = 44;
    static final int HEADING_HEIGHT = 12;
    static final int NOTICE_HEIGHT = 72;
    static final long MIN_CONFIRM_MILLIS = 300;
    static final long MAX_CONFIRM_MILLIS = 5_000;
    private static final int MAX_TOP_EXTRA = 12;

    private static final int PAD = 8;
    private static final int LINE = 11;
    private static final int TEXT_HEIGHT = 8;
    private static final int LINE_GAP = LINE - TEXT_HEIGHT;
    private static final int BUTTON = 20;
    private static final int BUTTON_GAP = 4;
    private static final int BAR = 4;
    private static final int FACT_GAP = 8;
    private static final int LABEL_PAD = 8;
    private static final int TRACK_WIDTH = 50;
    private static final int FOOTER_WIDTH = 150;
    private static final int MAX_FOOTER_WIDTH = 200;
    private static final int COINS_WIDTH = 80;
    private static final int MENU_WIDTH = 130;
    private static final String FREE = "Free";

    private final LongSupplier clock;
    private String armedOffer = "";
    private long armedAt;

    /** The heights that the content needs at a given width. */
    interface Measure {
        int xp(int width);

        int card(boolean bonus, int index, int width);
    }

    record Layout(Rect streak, Rect xp, List<Rect> regular, Rect heading, List<Rect> bonus, Rect notice) {
        static Layout of(int width, int height, int regular, int bonus, Measure measure) {
            boolean wide = width >= WIDE;
            int half = (width - GAP) / 2;
            int xpX = wide ? half + GAP : 0;
            int xpHeight = measure.xp(width - xpX);
            List<List<Rect>> rows = rows(regular, false, width, measure);
            int regularRows = rows.size();
            rows.addAll(rows(bonus, true, width, measure));

            int top = wide ? Math.max(STREAK_HEIGHT, xpHeight) : STREAK_HEIGHT + GAP + xpHeight;
            int needed = top + (bonus > 0 ? HEADING_HEIGHT : 0) + rows.stream().mapToInt(row -> GAP + tallest(row)).sum();
            int extra = Math.max(0, height - needed);
            int topExtra = wide && !rows.isEmpty() ? Math.min(MAX_TOP_EXTRA, extra / 8) : 0;
            top += topExtra;
            extra -= topExtra;

            Rect streak = new Rect(0, 0, wide ? half : width, wide ? top : STREAK_HEIGHT);
            Rect xp = new Rect(xpX, wide ? 0 : STREAK_HEIGHT + GAP, width - xpX, wide ? top : xpHeight);
            int y = top + GAP;
            Rect none = new Rect(0, y, 0, 0);
            if (rows.isEmpty()) {
                return new Layout(streak, xp, List.of(), none, List.of(), new Rect(0, y, width, Math.max(NOTICE_HEIGHT, height - y)));
            }
            Rect heading = none;
            List<Rect> cards = new ArrayList<>();
            for (int row = 0; row < rows.size(); row++) {
                if (row == regularRows) {
                    heading = new Rect(0, y, width, TEXT_HEIGHT);
                    y += HEADING_HEIGHT;
                }
                int rowHeight = tallest(rows.get(row)) + extra / rows.size() + (row < extra % rows.size() ? 1 : 0);
                for (Rect cell : rows.get(row)) {
                    cards.add(new Rect(cell.x(), y, cell.width(), rowHeight));
                }
                y += rowHeight + GAP;
            }
            return new Layout(streak, xp, cards.subList(0, regular), heading, cards.subList(regular, cards.size()), none);
        }

        // The last row can hold fewer cards, which then share the full width.
        private static List<List<Rect>> rows(int count, boolean bonus, int width, Measure measure) {
            int columns = width < WIDE ? 1 : count == 4 ? 2 : Math.clamp(count, 1, 3);
            List<List<Rect>> rows = new ArrayList<>();
            for (int first = 0; first < count; first += columns) {
                int inRow = Math.min(columns, count - first);
                List<Rect> row = new ArrayList<>();
                for (int i = 0; i < inRow; i++) {
                    int left = i * (width + GAP) / inRow;
                    int cell = (i + 1) * (width + GAP) / inRow - GAP - left;
                    row.add(new Rect(left, 0, cell, measure.card(bonus, first + i, cell)));
                }
                rows.add(row);
            }
            return rows;
        }

        private static int tallest(List<Rect> row) {
            return row.stream().mapToInt(Rect::height).max().orElseThrow();
        }

        int height() {
            return Stream.of(List.of(xp, notice), regular, bonus).flatMap(List::stream).mapToInt(Rect::bottom).max().orElseThrow();
        }
    }

    /** The arg names the challenge and the exact price that was shown; the price is empty when the server sent no text for it. */
    record Offer(String arg, String price) {
    }

    /** Details are the difficulty and any further lines of the description; tracked is null when the server does not report it. */
    record Quest(String id, String title, List<String> details, String icon, String progress, double fraction, String xp, String coins,
                 @Nullable Boolean tracked, boolean done, boolean closed, @Nullable Offer offer) {
        boolean open() {
            return !done && !closed;
        }

        boolean pinned() {
            return Boolean.TRUE.equals(tracked);
        }

        boolean canToggle() {
            return !id.isEmpty() && (pinned() || open() && tracked != null);
        }
    }

    private enum Shape {
        LARGE(32, 8, 8), SMALL(16, 4, 6), ROW(32, 8, 8);

        private final int icon;
        private final int iconGap;
        private final int pad;

        Shape(int icon, int iconGap, int pad) {
            this.icon = icon;
            this.iconGap = iconGap;
            this.pad = pad;
        }

        /** A card with a row to itself has room for its actions beside the text. */
        static Shape of(boolean bonus, int contentWidth, int cardWidth) {
            if (cardWidth < contentWidth) {
                return bonus ? SMALL : LARGE;
            }
            return contentWidth >= ROW_WIDTH ? ROW : LARGE;
        }
    }

    private record Label(String text, int color) {
    }

    /** The text of one card, wrapped for its width. */
    private record Body(Shape shape, int indent, int textWidth, int footerWidth, List<Label> heading, List<List<Label>> facts, int factLines) {
        int headingHeight() {
            return Math.max(indent == 0 ? 0 : shape.icon, linesHeight(heading.size()));
        }

        int progressHeight() {
            return linesHeight(factLines) + LINE_GAP + BAR;
        }

        int columnHeight() {
            return linesHeight(heading.size()) + LINE_GAP + progressHeight();
        }

        int height() {
            int content = shape == Shape.ROW ? Math.max(Math.max(shape.icon, BUTTON), columnHeight())
                    : headingHeight() + BUTTON_GAP + progressHeight() + BUTTON_GAP + BUTTON;
            return content + 2 * shape.pad;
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
        JsonObject leveling = HubData.section(root, "leveling");
        boolean listed = leveling != null && leveling.get("challenges") instanceof JsonArray;
        Map<Boolean, List<JsonObject>> challenges = HubData.objects(leveling, "challenges").stream()
                .collect(Collectors.partitioningBy(challenge -> isTrue(challenge, "bonus")));
        boolean paid = isTrue(leveling, "bonusPaid");
        boolean finished = paid || challenges.get(true).stream().anyMatch(TodayView::isDone);
        List<Quest> regular = challenges.get(false).stream().map(challenge -> quest(challenge, false)).toList();
        List<Quest> bonus = challenges.get(true).stream().map(challenge -> quest(challenge, finished)).toList();

        Layout layout = Layout.of(width, height, regular.size(), bonus.size(), new Measure() {
            @Override
            public int xp(int area) {
                return xpHeight(s, leveling, area);
            }

            @Override
            public int card(boolean extra, int index, int area) {
                return body(s, (extra ? bonus : regular).get(index), Shape.of(extra, width, area), width, area).height();
            }
        });
        streak(s, leveling, listed, layout.streak());
        xp(s, leveling, layout.xp());
        if (regular.isEmpty() && bonus.isEmpty()) {
            notice(s, listed, layout.notice());
            return layout.height();
        }
        for (int i = 0; i < regular.size(); i++) {
            card(s, regular.get(i), false, width, "Completed", layout.regular().get(i));
        }
        if (!bonus.isEmpty()) {
            heading(s, bonus.size(), paid, finished, layout.heading());
        }
        for (int i = 0; i < bonus.size(); i++) {
            card(s, bonus.get(i), true, width, paid ? "Bonus paid" : "Completed", layout.bonus().get(i));
        }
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
        List<String> details = Stream.concat(Stream.of(HubData.string(challenge, "difficulty")), lines.stream().skip(1))
                .filter(line -> !line.isEmpty()).toList();
        return new Quest(id, lines.isEmpty() ? "" : lines.getFirst(), details, HubData.string(challenge, "icon"),
                known ? grouped(reached) + " / " + grouped(target.getAsDouble()) : "",
                known ? reached / target.getAsDouble() : -1,
                xp.isPresent() ? "+" + grouped(xp.getAsDouble()) + " XP" : "", HubData.string(challenge, "coins"),
                switch (HubData.string(challenge, "tracked")) {
                    case "true" -> Boolean.TRUE;
                    case "false" -> Boolean.FALSE;
                    default -> null;
                }, done, closed, done || closed || id.isEmpty() ? null : offer(challenge, id));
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
        return new Offer(id + ' ' + price, price == 0 ? FREE : HubData.string(challenge, "rerollLabel"));
    }

    private static boolean isTrue(@Nullable JsonObject parent, String key) {
        return HubData.string(parent, key).equals("true");
    }

    private static boolean isDone(JsonObject challenge) {
        double target = HubData.number(challenge, "target").orElse(0);
        return target > 0 && HubData.number(challenge, "progress").orElse(0) >= target;
    }

    private static void streak(BetterUiScreen s, @Nullable JsonObject leveling, boolean listed, Rect area) {
        s.card(area.x(), area.y(), area.width(), area.height());
        int buttonX = area.right() - PAD - COINS_WIDTH;
        s.button("Daily coins", buttonX, area.y() + (area.height() - BUTTON) / 2, COINS_WIDTH, canOpen(Actions.Menu.DAILY_REWARD), () -> {
            // An older server only knows the menu action.
            if (listed) {
                s.action("today_claim", "");
            } else {
                openMenu(s, Actions.Menu.DAILY_REWARD);
            }
        });
        int x = area.x() + PAD;
        int width = buttonX - GAP - x;
        OptionalDouble days = HubData.number(leveling, "streak");
        String count = HubData.amount(days.orElse(0));
        String title = days.isEmpty() ? "Daily rewards" : days.getAsDouble() > 0
                ? fitting(s, width, count + "-day login streak", count + "-day streak") : fitting(s, width, "No login streak yet", "No streak yet");
        // Better-Leveling awards the login XP by itself; only the coins need a claim.
        String claimed = HubData.string(leveling, "claimed");
        String login = switch (claimed) {
            case "true" -> fitting(s, width, "Login XP auto-claimed", "Login XP earned");
            case "false" -> fitting(s, width, "Login XP not claimed yet", "Login XP pending", "Login pending");
            default -> "";
        };
        int y = area.y() + (area.height() - TEXT_HEIGHT - (login.isEmpty() ? 0 : LINE)) / 2;
        s.text(title, x, y, width, UiPalette.TEXT);
        if (!login.isEmpty()) {
            s.text(login, x, y + LINE, width, claimed.equals("true") ? UiPalette.GREEN : UiPalette.MUTED);
        }
    }

    private static List<String> unlock(BetterUiScreen s, @Nullable JsonObject leveling, int width) {
        String unlock = HubData.string(leveling, "nextUnlock");
        return unlock.isEmpty() ? List.of() : split(s, "Next unlock: " + unlock, width);
    }

    private static int xpHeight(BetterUiScreen s, @Nullable JsonObject leveling, int width) {
        return XP_HEIGHT + LINE * Math.max(0, unlock(s, leveling, width - 2 * PAD).size() - 1);
    }

    private static void xp(BetterUiScreen s, @Nullable JsonObject leveling, Rect area) {
        s.card(area.x(), area.y(), area.width(), area.height());
        int x = area.x() + PAD;
        int y = area.y() + PAD + (area.height() - xpHeight(s, leveling, area.width())) / 2;
        int width = area.width() - 2 * PAD;
        OptionalDouble daily = HubData.number(leveling, "dailyXp");
        OptionalDouble level = HubData.number(leveling, "level");
        String current = level.isPresent() ? "Level " + HubData.amount(level.getAsDouble()) : "";
        String levelXp = HubContent.xpLabel(leveling, " XP");
        List<String> unlock = unlock(s, leveling, width);
        if (daily.isPresent()) {
            double cap = HubData.number(leveling, "dailyCap").orElse(0);
            boolean full = cap > 0 && daily.getAsDouble() >= cap;
            HubContent.pair(s, "Daily XP", UiPalette.TEXT, HubData.amount(daily.getAsDouble()) + (cap > 0 ? " / " + HubData.amount(cap) : ""),
                    full ? UiPalette.GREEN : UiPalette.MUTED, x, y, width);
            if (cap > 0) {
                s.bar(x, y + 12, width, daily.getAsDouble() / cap, full ? UiPalette.GREEN : UiPalette.CYAN);
            }
        } else if (!current.isEmpty()) {
            HubContent.pair(s, current, UiPalette.TEXT, levelXp, UiPalette.MUTED, x, y, width);
            double needed = HubData.number(leveling, "needed").orElse(0);
            if (needed > 0) {
                s.bar(x, y + 12, width, HubData.number(leveling, "xp").orElse(0) / needed, UiPalette.CYAN);
            }
        } else {
            s.text("Leveling", x, y, width, UiPalette.TEXT);
            s.text(leveling == null ? "Not available on this server" : "Your level is not known yet", x, y + LINE, width, UiPalette.MUTED);
        }
        if (unlock.isEmpty() && daily.isPresent()) {
            HubContent.pair(s, current, UiPalette.MUTED, levelXp, UiPalette.MUTED, x, y + 21, width);
        }
        for (int i = 0; i < unlock.size(); i++) {
            s.text(unlock.get(i), x, y + 21 + i * LINE, width, UiPalette.MUTED);
        }
    }

    private static void notice(BetterUiScreen s, boolean listed, Rect area) {
        s.card(area.x(), area.y(), area.width(), area.height());
        List<Actions.Menu> menus = Stream.of(Actions.Menu.TODAY, Actions.Menu.DAILIES).filter(TodayView::canOpen).toList();
        int y = area.y() + PAD + (area.height() - NOTICE_HEIGHT) / 2;
        int inner = area.width() - 2 * PAD;
        centered(s, "Daily challenges", area, y, UiPalette.TEXT);
        centered(s, listed ? "No challenges for today yet" : menus.isEmpty() ? "Not available on this server" : "Open them in the server menu",
                area, y + LINE, UiPalette.MUTED);
        if (menus.isEmpty()) {
            return;
        }
        int width = Math.min(MENU_WIDTH, (inner - BUTTON_GAP * (menus.size() - 1)) / menus.size());
        int x = area.x() + (area.width() - menus.size() * (width + BUTTON_GAP) + BUTTON_GAP) / 2;
        for (Actions.Menu menu : menus) {
            String label = menu == Actions.Menu.TODAY ? "Today's overview" : "Daily Challenges";
            s.button(fitting(s, width - LABEL_PAD, label, menu.label()), x, y + 36, width, true, () -> openMenu(s, menu));
            x += width + BUTTON_GAP;
        }
    }

    private static void centered(BetterUiScreen s, String text, Rect area, int y, int color) {
        int width = Math.min(s.font().width(text), area.width() - 2 * PAD);
        s.text(text, area.x() + (area.width() - width) / 2, y, width, color);
    }

    private static void heading(BetterUiScreen s, int choices, boolean paid, boolean finished, Rect area) {
        String state = paid ? "Bonus paid" : "Bonus completed";
        String title;
        if (choices == 1) {
            title = finished ? state : "Daily bonus";
        } else {
            title = finished ? fitting(s, area.width(), state + ", the others are closed", state)
                    : fitting(s, area.width(), "Finish any ONE bonus, the others then close", "Finish any ONE bonus");
        }
        s.text(title, area.x(), area.y(), area.width(), finished ? UiPalette.GREEN : UiPalette.TEXT);
    }

    private static int linesHeight(int lines) {
        return Math.max(0, lines * LINE - LINE_GAP);
    }

    private static List<String> split(BetterUiScreen s, String text, int width) {
        return s.font().getSplitter().splitLines(text, width, Style.EMPTY).stream().map(FormattedText::getString).toList();
    }

    /** On wide screens every footer is as wide as the one in the last of three columns, so the actions line up. */
    private static int footerWidth(int contentWidth) {
        if (contentWidth >= WIDE) {
            return contentWidth - 2 * (contentWidth + GAP) / 3 - 2 * PAD;
        }
        return contentWidth >= ROW_WIDTH ? FOOTER_WIDTH : MAX_FOOTER_WIDTH;
    }

    private Body body(BetterUiScreen s, Quest quest, Shape shape, int contentWidth, int width) {
        int indent = quest.icon().isEmpty() ? 0 : shape.icon + shape.iconGap;
        int inner = width - 2 * PAD;
        int footerWidth = Math.min(inner, footerWidth(contentWidth));
        int textWidth = inner - indent - (shape == Shape.ROW ? footerWidth + GAP : 0);
        int factWidth = shape == Shape.ROW ? textWidth : inner;
        List<Label> heading = new ArrayList<>();
        split(s, quest.title(), textWidth).forEach(line -> heading.add(new Label(line, quest.open() ? UiPalette.TEXT : UiPalette.MUTED)));
        for (String detail : quest.details()) {
            split(s, detail, textWidth).forEach(line -> heading.add(new Label(line, UiPalette.MUTED)));
        }
        List<List<Label>> calm = wrap(s, facts(quest, false), factWidth);
        List<List<Label>> warning = quest.offer() == null ? calm : wrap(s, facts(quest, true), factWidth);
        // Room for both states keeps the reroll button in place between its two presses.
        int factLines = Math.max(calm.size(), warning.size());
        boolean warn = quest.offer() != null && armed(quest.offer().arg());
        return new Body(shape, indent, textWidth, footerWidth, heading, warn ? warning : calm, factLines);
    }

    private static List<Label> facts(Quest quest, boolean warn) {
        return Stream.of(warn ? new Label("Loses progress", UiPalette.RED) : new Label(quest.progress(), UiPalette.MUTED),
                        new Label(quest.xp(), quest.closed() ? UiPalette.MUTED : UiPalette.TEXT),
                        new Label(quest.coins(), quest.closed() ? UiPalette.MUTED : UiPalette.GOLD))
                .filter(fact -> !fact.text().isEmpty()).toList();
    }

    /** Puts as many labels on each line as fit; a label that is too wide continues on the next line. */
    private static List<List<Label>> wrap(BetterUiScreen s, List<Label> labels, int width) {
        List<List<Label>> lines = new ArrayList<>();
        int used = 0;
        for (Label label : labels) {
            for (String part : split(s, label.text(), width)) {
                int partWidth = s.font().width(part);
                if (lines.isEmpty() || used + FACT_GAP + partWidth > width) {
                    lines.add(new ArrayList<>());
                    used = partWidth;
                } else {
                    used += FACT_GAP + partWidth;
                }
                lines.getLast().add(new Label(part, label.color()));
            }
        }
        return lines;
    }

    private void card(BetterUiScreen s, Quest quest, boolean bonus, int contentWidth, String completed, Rect area) {
        s.card(area.x(), area.y(), area.width(), area.height());
        if (quest.pinned()) {
            s.fill(area.x(), area.y(), 2, area.height(), UiPalette.CYAN);
        }
        Body body = body(s, quest, Shape.of(bonus, contentWidth, area.width()), contentWidth, area.width());
        int x = area.x() + PAD;
        if (body.shape() == Shape.ROW) {
            row(s, quest, body, completed, x, area);
        } else {
            stacked(s, quest, body, completed, x, area);
        }
    }

    private void stacked(BetterUiScreen s, Quest quest, Body body, String completed, int x, Rect area) {
        int inner = area.width() - 2 * PAD;
        int y = area.y() + body.shape().pad;
        int footerY = area.bottom() - body.shape().pad - BUTTON;
        icon(s, quest, x, y, body.shape().icon);
        title(s, body, x + body.indent(), y + (body.headingHeight() - linesHeight(body.heading().size())) / 2);
        progress(s, quest, body, x, footerY - BUTTON_GAP - body.progressHeight(), inner);
        footer(s, quest, completed, x, footerY, body.footerWidth());
    }

    private void row(BetterUiScreen s, Quest quest, Body body, String completed, int x, Rect area) {
        int textX = x + body.indent();
        int y = area.y() + (area.height() - body.columnHeight()) / 2;
        icon(s, quest, x, area.y() + (area.height() - body.shape().icon) / 2, body.shape().icon);
        title(s, body, textX, y);
        progress(s, quest, body, textX, y + linesHeight(body.heading().size()) + LINE_GAP, body.textWidth());
        footer(s, quest, completed, area.right() - PAD - body.footerWidth(), area.y() + (area.height() - BUTTON) / 2, body.footerWidth());
    }

    private static void icon(BetterUiScreen s, Quest quest, int x, int y, int size) {
        if (!quest.icon().isEmpty()) {
            s.icon(quest.icon(), x, y, size);
        }
    }

    private static void title(BetterUiScreen s, Body body, int x, int y) {
        for (Label line : body.heading()) {
            s.text(line.text(), x, y, body.textWidth(), line.color());
            y += LINE;
        }
    }

    private static void progress(BetterUiScreen s, Quest quest, Body body, int x, int y, int width) {
        int lineY = y;
        for (List<Label> line : body.facts()) {
            int at = x;
            for (Label fact : line) {
                s.text(fact.text(), at, lineY, x + width - at, fact.color());
                at += s.font().width(fact.text()) + FACT_GAP;
            }
            lineY += LINE;
        }
        if (quest.fraction() >= 0) {
            s.bar(x, y + body.progressHeight() - BAR, width, quest.fraction(),
                    quest.done() ? UiPalette.GREEN : quest.closed() ? UiPalette.DISABLED : UiPalette.CYAN);
        }
    }

    private void footer(BetterUiScreen s, Quest quest, String completed, int x, int y, int width) {
        int used = 0;
        if (quest.canToggle()) {
            int toggle = quest.open() && quest.offer() == null ? width : TRACK_WIDTH;
            s.button(quest.pinned() ? "Untrack" : "Track", x, y, toggle, true, () -> s.action("today_track", quest.id()));
            used = toggle + BUTTON_GAP;
        }
        int room = width - used;
        if (quest.offer() != null) {
            reroll(s, quest.offer(), x + used, y, room);
        } else if (!quest.open()) {
            s.text(quest.done() ? completed : fitting(s, room, "Another bonus was done", "Closed"), x + used, y + (BUTTON - TEXT_HEIGHT) / 2, room,
                    quest.done() ? UiPalette.GREEN : UiPalette.MUTED);
        }
    }

    private void reroll(BetterUiScreen s, Offer offer, int x, int y, int width) {
        int room = width - LABEL_PAD;
        // A price that is unknown or cut off must not be charged from here; the server's own menu shows it in full.
        if (offer.price().isEmpty() || s.font().width(offer.price()) > room) {
            s.button(fitting(s, room, "Reroll in Dailies", "Open Dailies", "Dailies"), x, y, width, canOpen(Actions.Menu.DAILIES),
                    () -> openMenu(s, Actions.Menu.DAILIES));
            return;
        }
        String label = armed(offer.arg()) ? fitting(s, room, "Confirm " + offer.price(), "Confirm")
                : fitting(s, room, "Reroll " + offer.price(), offer.price());
        s.button(label, x, y, width, true, () -> {
            if (confirm(offer.arg())) {
                s.action("today_reroll", offer.arg());
            }
        });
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

    /** The first text that fits, or else the last one, which the screen then shortens. */
    private static String fitting(BetterUiScreen s, int width, String... texts) {
        for (String text : texts) {
            if (s.font().width(text) <= width) {
                return text;
            }
        }
        return texts[texts.length - 1];
    }
}
