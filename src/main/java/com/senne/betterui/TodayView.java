package com.senne.betterui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.List;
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

/** The Quest Board: login streak and daily XP above today's challenges, with the bonus choices in one frame. */
final class TodayView {
    static final int GAP = 6;
    static final int WIDE = 480;
    static final int ROW_WIDTH = 280;
    static final int STREAK_HEIGHT = 36;
    static final int XP_HEIGHT = 44;
    static final int FULL_HEIGHT = 92;
    static final int ROW_HEIGHT = 52;
    static final int SMALL_HEIGHT = 60;
    static final int NOTICE_HEIGHT = 72;
    static final int FRAME_TOP = 22;
    static final int FRAME_PAD = 8;
    static final long MIN_CONFIRM_MILLIS = 300;
    static final long MAX_CONFIRM_MILLIS = 5_000;
    private static final int MAX_TOP_EXTRA = 12;

    private static final int PAD = 8;
    private static final int SMALL_PAD = 6;
    private static final int LINE = 11;
    private static final int TEXT_HEIGHT = 8;
    private static final int BUTTON = 20;
    private static final int BUTTON_GAP = 4;
    private static final int LABEL_PAD = 8;
    private static final int ICON = 32;
    private static final int SMALL_ICON = 16;
    private static final int TRACK_WIDTH = 50;
    private static final int FOOTER_WIDTH = 150;
    private static final int COINS_WIDTH = 80;
    private static final int MENU_WIDTH = 130;
    private static final String FREE = "Free";

    private final LongSupplier clock;
    private String armedOffer = "";
    private long armedAt;

    record Layout(Rect streak, Rect xp, List<Rect> regular, Rect frame, List<Rect> bonus, Rect notice) {
        static Layout of(int width, int height, int regular, int bonus) {
            boolean wide = width >= WIDE;
            int inner = width - 2 * FRAME_PAD;
            int regularRows = rows(regular, wide);
            int bonusRows = rows(bonus, wide);
            int rows = regularRows + bonusRows;
            int regularMin = wide || width < ROW_WIDTH ? FULL_HEIGHT : ROW_HEIGHT;
            int bonusMin = wide ? SMALL_HEIGHT : inner < ROW_WIDTH ? FULL_HEIGHT : ROW_HEIGHT;
            int top = wide ? XP_HEIGHT : STREAK_HEIGHT + GAP + XP_HEIGHT;
            int needed = top + regularRows * (GAP + regularMin) + bonusRows * (GAP + bonusMin) + (bonus > 0 ? FRAME_TOP + FRAME_PAD : 0);
            int extra = Math.max(0, height - needed);
            int topExtra = wide && rows > 0 ? Math.min(MAX_TOP_EXTRA, extra / 8) : 0;
            top += topExtra;
            extra -= topExtra;

            int half = (width - GAP) / 2;
            Rect streak = wide ? new Rect(0, 0, half, top) : new Rect(0, 0, width, STREAK_HEIGHT);
            Rect xp = wide ? new Rect(half + GAP, 0, width - half - GAP, top) : new Rect(0, STREAK_HEIGHT + GAP, width, XP_HEIGHT);
            int y = top + GAP;
            Rect none = new Rect(0, y, 0, 0);
            if (rows == 0) {
                return new Layout(streak, xp, List.of(), none, List.of(), new Rect(0, y, width, Math.max(NOTICE_HEIGHT, height - y)));
            }
            List<Rect> cards = new ArrayList<>();
            for (int row = 0; row < regularRows; row++) {
                y = row(cards, row, regular, wide, 0, y, width, regularMin + share(extra, rows, row));
            }
            if (bonus == 0) {
                return new Layout(streak, xp, cards, none, List.of(), none);
            }
            List<Rect> choices = new ArrayList<>();
            int frameY = y;
            y += FRAME_TOP;
            for (int row = 0; row < bonusRows; row++) {
                y = row(choices, row, bonus, wide, FRAME_PAD, y, inner, bonusMin + share(extra, rows, regularRows + row));
            }
            return new Layout(streak, xp, cards, new Rect(0, frameY, width, y - GAP + FRAME_PAD - frameY), choices, none);
        }

        private static int columns(int count, boolean wide) {
            return !wide ? 1 : count == 4 ? 2 : Math.clamp(count, 1, 3);
        }

        private static int rows(int count, boolean wide) {
            return Math.ceilDiv(count, columns(count, wide));
        }

        private static int share(int extra, int rows, int row) {
            return extra / rows + (row < extra % rows ? 1 : 0);
        }

        // The last row can hold fewer cards, which then share the full width.
        private static int row(List<Rect> cells, int row, int count, boolean wide, int x, int y, int width, int height) {
            int columns = columns(count, wide);
            int inRow = Math.min(columns, count - row * columns);
            for (int i = 0; i < inRow; i++) {
                int left = i * (width + GAP) / inRow;
                cells.add(new Rect(x + left, y, (i + 1) * (width + GAP) / inRow - GAP - left, height));
            }
            return y + height + GAP;
        }

        int height() {
            return Stream.concat(Stream.of(xp, frame, notice), regular.stream()).mapToInt(Rect::bottom).max().orElseThrow();
        }
    }

    /** The arg names the challenge and the exact price that was shown; the price is empty when the server sent no text for it. */
    record Offer(String arg, String price) {
    }

    /** Tracked is null when the server does not report it. */
    record Quest(String id, String title, String icon, String progress, double fraction, String xp, @Nullable Boolean tracked,
                 boolean done, boolean closed, @Nullable Offer offer) {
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
        List<JsonObject> regular = challenges.get(false);
        List<JsonObject> bonus = challenges.get(true);
        boolean paid = isTrue(leveling, "bonusPaid");
        boolean finished = paid || bonus.stream().anyMatch(TodayView::isDone);

        Layout layout = Layout.of(width, height, regular.size(), bonus.size());
        streak(s, leveling, listed, layout.streak());
        xp(s, leveling, layout.xp());
        if (regular.isEmpty() && bonus.isEmpty()) {
            notice(s, listed, layout.notice());
            return layout.height();
        }
        for (int i = 0; i < regular.size(); i++) {
            card(s, quest(regular.get(i), false), "Completed", layout.regular().get(i));
        }
        if (!bonus.isEmpty()) {
            frame(s, leveling, bonus.size(), paid, finished, layout.frame());
        }
        for (int i = 0; i < bonus.size(); i++) {
            card(s, quest(bonus.get(i), finished), paid ? "Bonus paid" : "Completed", layout.bonus().get(i));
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
        return new Quest(id, HubData.string(challenge, "title"), HubData.string(challenge, "icon"),
                known ? HubData.amount(reached) + " / " + HubData.amount(target.getAsDouble()) : "",
                known ? reached / target.getAsDouble() : -1,
                xp.isPresent() ? "+" + HubData.amount(xp.getAsDouble()) + " XP" : "",
                switch (HubData.string(challenge, "tracked")) {
                    case "true" -> Boolean.TRUE;
                    case "false" -> Boolean.FALSE;
                    default -> null;
                }, done, closed, done || closed || id.isEmpty() ? null : offer(challenge, id));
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
            case "false" -> fitting(s, width, "Login XP not claimed yet", "Login XP pending");
            default -> "";
        };
        int y = area.y() + (area.height() - TEXT_HEIGHT - (login.isEmpty() ? 0 : LINE)) / 2;
        s.text(title, x, y, width, days.orElse(0) > 0 ? UiPalette.GOLD : UiPalette.TEXT);
        if (!login.isEmpty()) {
            s.text(login, x, y + LINE, width, claimed.equals("true") ? UiPalette.GREEN : UiPalette.MUTED);
        }
    }

    private static void xp(BetterUiScreen s, @Nullable JsonObject leveling, Rect area) {
        s.card(area.x(), area.y(), area.width(), area.height());
        int x = area.x() + PAD;
        int y = area.y() + PAD + (area.height() - XP_HEIGHT) / 2;
        int width = area.width() - 2 * PAD;
        OptionalDouble daily = HubData.number(leveling, "dailyXp");
        OptionalDouble level = HubData.number(leveling, "level");
        String current = level.isPresent() ? "Level " + HubData.amount(level.getAsDouble()) : "";
        String levelXp = HubContent.xpLabel(leveling, " XP");
        String unlock = HubData.string(leveling, "nextUnlock");
        if (daily.isPresent()) {
            double cap = HubData.number(leveling, "dailyCap").orElse(0);
            int color = cap > 0 && daily.getAsDouble() >= cap ? UiPalette.GREEN : UiPalette.VIOLET;
            HubContent.pair(s, "Daily XP", UiPalette.TEXT, HubData.amount(daily.getAsDouble()) + (cap > 0 ? " / " + HubData.amount(cap) : ""),
                    color, x, y, width);
            if (cap > 0) {
                s.bar(x, y + 12, width, daily.getAsDouble() / cap, color);
            }
        } else if (!current.isEmpty()) {
            HubContent.pair(s, current, UiPalette.TEXT, levelXp, UiPalette.MUTED, x, y, width);
            double needed = HubData.number(leveling, "needed").orElse(0);
            if (needed > 0) {
                s.bar(x, y + 12, width, HubData.number(leveling, "xp").orElse(0) / needed, UiPalette.VIOLET);
            }
        } else {
            s.text("Leveling", x, y, width, UiPalette.TEXT);
            s.text(leveling == null ? "Not available on this server" : "Your level is not known yet", x, y + LINE, width, UiPalette.MUTED);
        }
        if (!unlock.isEmpty()) {
            s.text("Next unlock: " + unlock, x, y + 21, width, UiPalette.GOLD);
        } else if (daily.isPresent()) {
            HubContent.pair(s, current, UiPalette.MUTED, levelXp, UiPalette.MUTED, x, y + 21, width);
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

    private static void frame(BetterUiScreen s, @Nullable JsonObject leveling, int choices, boolean paid, boolean finished, Rect area) {
        int color = finished ? UiPalette.GREEN : UiPalette.GOLD;
        s.fill(area.x(), area.y(), area.width(), area.height(), color);
        s.fill(area.x() + 1, area.y() + 1, area.width() - 2, area.height() - 2, UiPalette.BACKDROP);
        OptionalDouble xp = HubData.number(leveling, "bonusXp");
        String reward = xp.isPresent() ? "+" + HubData.amount(xp.getAsDouble()) + " XP" : "";
        int width = area.width() - 2 * FRAME_PAD;
        int room = width - s.font().width(reward) - GAP;
        String state = paid ? "Bonus paid" : "Bonus completed";
        String title;
        if (choices == 1) {
            title = finished ? state : "Daily bonus";
        } else {
            title = finished ? fitting(s, room, state + ", the others are closed", state)
                    : fitting(s, room, "Finish any ONE bonus, the others then close", "Finish any ONE bonus");
        }
        HubContent.pair(s, title, color, reward, color, area.x() + FRAME_PAD, area.y() + PAD, width);
    }

    private void card(BetterUiScreen s, Quest quest, String completed, Rect area) {
        s.card(area.x(), area.y(), area.width(), area.height());
        if (quest.pinned()) {
            s.fill(area.x(), area.y(), 2, area.height(), UiPalette.CYAN);
        }
        if (area.height() >= FULL_HEIGHT) {
            full(s, quest, completed, area);
        } else if (area.width() >= ROW_WIDTH) {
            row(s, quest, completed, area);
        } else {
            small(s, quest, completed, area);
        }
    }

    private void full(BetterUiScreen s, Quest quest, String completed, Rect area) {
        int x = area.x() + PAD;
        int inner = area.width() - 2 * PAD;
        int y = area.y() + PAD + (area.height() - FULL_HEIGHT) / 2;
        int indent = icon(s, quest, x, y, ICON);
        int lines = title(s, quest, x + indent, y, inner - indent);
        s.text(quest.xp(), x + indent, y + lines * LINE, inner - indent, quest.closed() ? UiPalette.DISABLED : UiPalette.GOLD);
        counter(s, quest, quest.pinned() ? "Tracked" : "", UiPalette.CYAN, x, area.bottom() - 48, inner);
        bar(s, quest, x, area.bottom() - 37, inner);
        footer(s, quest, completed, x, area.bottom() - PAD - BUTTON, inner);
    }

    private void row(BetterUiScreen s, Quest quest, String completed, Rect area) {
        int x = area.x() + PAD;
        int y = area.y() + (area.height() - ROW_HEIGHT) / 2;
        int footerX = area.right() - PAD - FOOTER_WIDTH;
        int indent = icon(s, quest, x, y + 10, ICON);
        int width = footerX - GAP - x - indent;
        title(s, quest, x + indent, y + 7, width);
        counter(s, quest, quest.xp(), quest.closed() ? UiPalette.DISABLED : UiPalette.GOLD, x + indent, y + 29, width);
        bar(s, quest, x + indent, y + 40, width);
        footer(s, quest, completed, footerX, y + 16, FOOTER_WIDTH);
    }

    private void small(BetterUiScreen s, Quest quest, String completed, Rect area) {
        int x = area.x() + SMALL_PAD;
        int inner = area.width() - 2 * SMALL_PAD;
        int indent = icon(s, quest, x, area.y() + 7, SMALL_ICON);
        s.text(quest.title(), x + indent, area.y() + SMALL_PAD, inner - indent, titleColor(quest));
        counter(s, quest, quest.xp(), quest.closed() ? UiPalette.DISABLED : UiPalette.GOLD, x + indent, area.bottom() - 43, inner - indent);
        bar(s, quest, x, area.bottom() - 32, inner);
        footer(s, quest, completed, x, area.bottom() - 4 - BUTTON, inner);
    }

    /** Returns how far the text next to the icon has to move. */
    private static int icon(BetterUiScreen s, Quest quest, int x, int y, int size) {
        if (quest.icon().isEmpty()) {
            return 0;
        }
        s.icon(quest.icon(), x, y, size);
        return size + (size == ICON ? PAD : BUTTON_GAP);
    }

    private static int titleColor(Quest quest) {
        return quest.closed() ? UiPalette.DISABLED : quest.done() ? UiPalette.GREEN : UiPalette.TEXT;
    }

    /** Uses at most two lines and returns how many. */
    private static int title(BetterUiScreen s, Quest quest, int x, int y, int width) {
        List<String> lines = s.font().getSplitter().splitLines(quest.title(), width, Style.EMPTY).stream()
                .map(FormattedText::getString).toList();
        if (lines.size() > 2) {
            lines = List.of(lines.getFirst(), String.join(" ", lines.subList(1, lines.size())));
        }
        for (int i = 0; i < lines.size(); i++) {
            s.text(lines.get(i), x, y + i * LINE, width, titleColor(quest));
        }
        return lines.size();
    }

    private void counter(BetterUiScreen s, Quest quest, String right, int rightColor, int x, int y, int width) {
        boolean warn = quest.offer() != null && armed(quest.offer().arg());
        HubContent.pair(s, warn ? "Loses progress" : quest.progress(), warn ? UiPalette.ORANGE : quest.closed() ? UiPalette.DISABLED : UiPalette.MUTED,
                right, rightColor, x, y, width);
    }

    private static void bar(BetterUiScreen s, Quest quest, int x, int y, int width) {
        if (quest.fraction() >= 0) {
            s.bar(x, y, width, quest.fraction(), quest.done() ? UiPalette.GREEN : quest.closed() ? UiPalette.DISABLED
                    : quest.pinned() ? UiPalette.CYAN : UiPalette.VIOLET);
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
                    quest.done() ? UiPalette.GREEN : UiPalette.DISABLED);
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
