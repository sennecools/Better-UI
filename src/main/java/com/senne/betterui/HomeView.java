package com.senne.betterui;

import com.google.gson.JsonObject;
import com.senne.betterui.HubContent.Action;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import org.jetbrains.annotations.Nullable;

/** Composes Home: the player on their stage, next to what is worth doing now. */
final class HomeView {
    static final int GAP = 10;
    static final int HEIGHT = 350;
    static final int TWO_COLUMNS = 420;
    static final int SIDE_BY_SIDE = 300;
    static final int HERO_HEIGHT = 110;
    static final int TILE_HEIGHT = 130;
    static final int PROGRESS_HEIGHT = 90;
    static final int MIN_HERO_HEIGHT = 80;
    static final int MIN_TILE_HEIGHT = 104;
    static final int MIN_PROGRESS_HEIGHT = 72;
    static final int MIN_HEIGHT = MIN_HERO_HEIGHT + MIN_TILE_HEIGHT + MIN_PROGRESS_HEIGHT + 2 * GAP;
    static final int COMPACT_PROGRESS_HEIGHT = 60;
    static final int MIN_TOP_HEIGHT = MIN_HERO_HEIGHT + GAP + COMPACT_PROGRESS_HEIGHT;
    static final int MAX_TOP_HEIGHT = HERO_HEIGHT + GAP + PROGRESS_HEIGHT;
    private static final int STACKED_STAGE_HEIGHT = 180;
    private static final int STAGE_WIDTH = 220;
    private static final int COMPACT_COLUMN_WIDTH = 200;

    private static final int PAD = 8;
    private static final int LINE = 11;
    private static final int BUTTON = 20;
    private static final int BUTTON_GAP = 4;
    private static final int HERO_BUTTON_WIDTH = 160;
    private static final int ICON = 8;
    private static final int ICON_GAP = 4;
    private static final int TEXT_GAP = 6;
    private static final String UNAVAILABLE = "Not available on this server";

    record Layout(Rect stage, Rect hero, Rect today, Rect events, Rect progress) {
        /** Shows everything at once where it fits; smaller screens keep the stage, hero and progress in view and scroll to the rest. */
        static Layout of(int width, int viewportHeight) {
            if (width < SIDE_BY_SIDE) {
                return stacked(width);
            }
            if (width < TWO_COLUMNS || viewportHeight < MIN_HEIGHT) {
                return compact(width, viewportHeight);
            }
            int height = Math.min(viewportHeight, HEIGHT);
            int missing = HEIGHT - height;
            int hero = HERO_HEIGHT - share(missing, HERO_HEIGHT - MIN_HERO_HEIGHT);
            int tiles = TILE_HEIGHT - share(missing, TILE_HEIGHT - MIN_TILE_HEIGHT);
            int stageWidth = Math.min(STAGE_WIDTH, width / 3);
            int x = stageWidth + GAP;
            int column = width - x;
            int half = (column - GAP) / 2;
            int tilesY = hero + GAP;
            int progressY = tilesY + tiles + GAP;
            return new Layout(new Rect(0, 0, stageWidth, height),
                    new Rect(x, 0, column, hero),
                    new Rect(x, tilesY, half, tiles),
                    new Rect(x + half + GAP, tilesY, column - half - GAP, tiles),
                    new Rect(x, progressY, column, height - progressY));
        }

        private static Layout compact(int width, int viewportHeight) {
            int top = Math.clamp(viewportHeight, MIN_TOP_HEIGHT, MAX_TOP_HEIGHT);
            int hero = Math.clamp(top - GAP - MIN_PROGRESS_HEIGHT, MIN_HERO_HEIGHT, HERO_HEIGHT);
            int stageWidth = Math.min(STAGE_WIDTH, Math.min(width * 2 / 5, width - GAP - COMPACT_COLUMN_WIDTH));
            int x = stageWidth + GAP;
            int progressY = hero + GAP;
            int tilesY = top + GAP;
            int half = (width - GAP) / 2;
            return new Layout(new Rect(0, 0, stageWidth, top),
                    new Rect(x, 0, width - x, hero),
                    new Rect(0, tilesY, half, MIN_TILE_HEIGHT),
                    new Rect(half + GAP, tilesY, width - half - GAP, MIN_TILE_HEIGHT),
                    new Rect(x, progressY, width - x, top - progressY));
        }

        private static Layout stacked(int width) {
            Rect stage = new Rect(0, 0, width, STACKED_STAGE_HEIGHT);
            Rect hero = new Rect(0, stage.bottom() + GAP, width, MIN_HERO_HEIGHT);
            Rect today = new Rect(0, hero.bottom() + GAP, width, MIN_TILE_HEIGHT);
            Rect events = new Rect(0, today.bottom() + GAP, width, MIN_TILE_HEIGHT);
            return new Layout(stage, hero, today, events, new Rect(0, events.bottom() + GAP, width, MIN_PROGRESS_HEIGHT));
        }

        // Rounds up, so the progress card that takes the rest never drops below its minimum.
        private static int share(int missing, int room) {
            return Math.ceilDiv(missing * room, HEIGHT - MIN_HEIGHT);
        }

        int height() {
            return Math.max(events.bottom(), progress.bottom());
        }
    }

    /** The task is empty when there is nothing to explain, also for an event on an older server. */
    record Hero(String label, int labelColor, String title, String task, String detail, int detailColor, String action, boolean enabled,
                Consumer<BetterUiScreen> run) {
    }

    record Goal(String level, String next, String left, double fraction, int color, String unlock) {
    }

    record Line(String left, int leftColor, String right, int rightColor) {
        boolean isEmpty() {
            return left.isEmpty() && right.isEmpty();
        }
    }

    /** Lines that belong together, next to one icon if there is an item id. */
    record Entry(String icon, List<Line> lines) {
    }

    private HomeView() {
    }

    /** Draws everything but the stage in content coordinates and returns the content height. */
    static int draw(BetterUiScreen s, JsonObject root, int width, int height) {
        Layout layout = Layout.of(width, height);
        JsonObject leveling = HubData.section(root, "leveling");
        Goal goal = goal(leveling);
        stageControls(s, leveling, goal, layout.stage());
        hero(s, hero(root), layout.hero());
        today(s, leveling, layout.today());
        events(s, HubData.section(root, "events"), destination(root).isEmpty(), layout.events());
        progress(s, leveling, goal, layout.progress());
        return layout.height();
    }

    /** Draws the stage in screen coordinates; call it before {@link #draw}, outside the scrolled pose. */
    static void stage(GuiGraphics g, JsonObject root, Rect viewport, int scroll, int mouseX, int mouseY) {
        Rect area = stageArea(viewport, scroll);
        if (area.bottom() > viewport.y()) {
            String trail = EquippedTrail.current(HubData.string(HubData.section(root, "leveling"), "trailParticle"));
            PlayerStage.render(g, area.x(), area.y(), area.width(), area.height(), mouseX, mouseY, nameplate(), trail, null);
        }
    }

    static Rect stageArea(Rect viewport, int scroll) {
        Rect stage = Layout.of(Math.max(HubLayout.MIN_CONTENT_WIDTH, viewport.width()), viewport.height()).stage();
        return new Rect(viewport.x() + stage.x(), viewport.y() - scroll + stage.y(), stage.width(), stage.height());
    }

    @Nullable
    private static Component nameplate() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        PlayerInfo info = player.connection.getPlayerInfo(player.getUUID());
        return name(info == null ? null : info.getTabListDisplayName(), ClientUi.header().rankPrefix(), player.getGameProfile().getName());
    }

    // Only the tab list name carries the equipped title, badge and gradient outside the wardrobe.
    static Component name(@Nullable Component listed, String rankPrefix, String username) {
        if (listed == null) {
            return ColoredText.parse(rankPrefix + username);
        }
        TabPlaytime playtime = TabPlaytime.of(listed);
        return playtime == null ? listed : playtime.name();
    }

    private static void stageControls(BetterUiScreen s, @Nullable JsonObject leveling, @Nullable Goal goal, Rect stage) {
        int x = stage.x() + PAD;
        int y = stage.bottom() - PlayerStage.RESERVED;
        int inner = stage.width() - 2 * PAD;
        if (goal != null) {
            HubContent.pair(s, goal.level(), UiPalette.TEXT, HubContent.xpLabel(leveling, " XP"), UiPalette.MUTED, x, y + 8, inner);
            s.bar(x, y + 22, inner, goal.fraction(), goal.color());
        }
        row(s, List.of(menu("Wardrobe", Actions.Menu.WARDROBE)), stage);
    }

    /** What deserves the most attention: a live event, else a random teleport, else the next event, else the levels. */
    static Hero hero(JsonObject root) {
        JsonObject events = HubData.section(root, "events");
        String event = HubData.string(events, "title");
        if (!event.isEmpty()) {
            boolean canAnswer = HubData.string(events, "canAnswer").equals("true");
            return new Hero("Live event", UiPalette.CYAN, event, HubData.string(events, "task"), HubContent.eventTime(events), UiPalette.TEXT,
                    canAnswer ? "Answer now" : "View event", true, s -> s.select(Tab.EVENTS));
        }
        Optional<JsonObject> destination = destination(root);
        if (destination.isPresent()) {
            String id = HubData.string(destination.get(), "id");
            String name = HubData.string(destination.get(), "name");
            double cooldown = HubData.number(HubData.section(root, "rtp"), "cooldown").orElse(0);
            boolean ready = cooldown <= 0;
            return new Hero("Random teleport", UiPalette.MUTED, "Explore " + (name.isEmpty() ? id : name), "",
                    ready ? "Ready" : "Ready in " + HubData.duration(cooldown), ready ? UiPalette.TEXT : UiPalette.MUTED,
                    "Teleport now", ready, s -> s.action("rtp", id));
        }
        if (events == null) {
            return new Hero("Progress", UiPalette.MUTED, "Levels and leaderboards", "", "", UiPalette.MUTED,
                    "View progress", true, s -> s.select(Tab.PROGRESS));
        }
        return new Hero("Events", UiPalette.MUTED, "No live event", "", HubContent.eventTime(events), UiPalette.TEXT,
                "View events", true, s -> s.select(Tab.EVENTS));
    }

    private static Optional<JsonObject> destination(JsonObject root) {
        return HubData.objects(HubData.section(root, "rtp"), "dimensions").stream()
                .filter(dimension -> !HubData.string(dimension, "id").isEmpty()).findFirst();
    }

    private static void hero(BetterUiScreen s, Hero hero, Rect area) {
        int x = area.x() + PAD;
        int y = area.y() + PAD;
        int inner = area.width() - 2 * PAD;
        int top = area.bottom() - PAD - BUTTON;
        s.card(area.x(), area.y(), area.width(), area.height());
        if (hero.task().isEmpty()) {
            s.text(hero.label(), x, y, inner, hero.labelColor());
            s.text(hero.title(), x, y + LINE + 2, inner, UiPalette.TEXT);
            s.text(hero.detail(), x, y + 2 * LINE + 2, inner, hero.detailColor());
        } else {
            HubContent.pair(s, hero.label(), hero.labelColor(), hero.detail(), hero.detailColor(), x, y, inner);
            s.text(hero.title(), x, y + LINE, inner, UiPalette.TEXT);
            int lineY = y + 2 * LINE;
            for (FormattedText line : DressRoom.wrap(s.font().getSplitter(), Component.literal(hero.task()), inner, (top - lineY) / LINE)) {
                s.text(line.getString(), x, lineY, inner, UiPalette.TEXT);
                lineY += LINE;
            }
        }
        primary(s, new Action(hero.action(), hero.enabled(), () -> hero.run().accept(s)), x, top, Math.min(inner, HERO_BUTTON_WIDTH));
    }

    // The shared button below handles clicks, and its hover outline stays visible around the fill.
    private static void primary(BetterUiScreen s, Action action, int x, int y, int width) {
        if (!action.enabled()) {
            button(s, action, x, y, width);
            return;
        }
        s.button("", x, y, width, true, action.run());
        s.fill(x + 2, y + 2, width - 4, BUTTON - 4, UiPalette.CYAN);
        int room = width - PAD;
        int left = x + (width - Math.min(s.font().width(action.label()), room)) / 2;
        s.text(action.label(), left, y + (BUTTON - s.font().lineHeight) / 2 + 1, room, UiPalette.BACKDROP);
    }

    private static void today(BetterUiScreen s, @Nullable JsonObject leveling, Rect area) {
        int x = area.x() + PAD;
        int y = area.y() + PAD;
        int inner = area.width() - 2 * PAD;
        s.card(area.x(), area.y(), area.width(), area.height());
        s.text("Today", x, y, inner, UiPalette.TEXT);
        y += LINE + 2;
        List<Entry> entries = todayEntries(leveling);
        if (entries.isEmpty()) {
            int top = column(s, List.of(openToday(s, "Today's overview"), menu("Daily Challenges", Actions.Menu.DAILIES),
                    menu("Daily Reward", Actions.Menu.DAILY_REWARD)), area);
            if (y + LINE <= top) {
                s.text("Your daily goals", x, y, inner, UiPalette.MUTED);
            }
            return;
        }
        int top = todayButtons(s, area);
        for (Entry entry : entries) {
            if (y + entry.lines().size() * LINE > top) {
                return;
            }
            int indent = 0;
            if (!entry.icon().isEmpty()) {
                int size = entry.lines().size() * ICON;
                s.icon(entry.icon(), x, y, size);
                indent = size + ICON_GAP;
            }
            for (Line line : entry.lines()) {
                line(s, line, x + indent, y, inner - indent);
                y += LINE;
            }
        }
    }

    /** One row, or Today above the other two when a third of the card is too narrow for a label. */
    private static int todayButtons(BetterUiScreen s, Rect area) {
        Action today = openToday(s, "Today");
        List<Action> menus = List.of(menu("Dailies", Actions.Menu.DAILIES), menu("Reward", Actions.Menu.DAILY_REWARD));
        List<Action> all = Stream.concat(Stream.of(today), menus.stream()).toList();
        int widest = all.stream().mapToInt(action -> s.font().width(action.label())).max().orElse(0);
        if (widest + PAD <= rowWidth(all.size(), area)) {
            return row(s, all, area);
        }
        int top = row(s, menus, area) - BUTTON - BUTTON_GAP;
        button(s, today, area.x() + PAD, top, area.width() - 2 * PAD);
        return top;
    }

    // Unlike HubContent.pair, only the left text is shortened, so counts and prices stay readable.
    private static void line(BetterUiScreen s, Line line, int x, int y, int width) {
        int right = Math.min(s.font().width(line.right()), width);
        if (!line.left().isEmpty()) {
            s.text(line.left(), x, y, right > 0 ? width - right - TEXT_GAP : width, line.leftColor());
        }
        if (right > 0) {
            s.text(line.right(), x + width - right, y, right, line.rightColor());
        }
    }

    private static Action openToday(BetterUiScreen s, String label) {
        return new Action(label, true, () -> s.select(Tab.TODAY));
    }

    /** Today's values with the most useful challenge first; empty when the server only sends the level. */
    static List<Entry> todayEntries(@Nullable JsonObject leveling) {
        List<JsonObject> challenges = HubData.objects(leveling, "challenges").stream()
                .sorted(Comparator.comparingInt(HomeView::challengeOrder)).toList();
        List<Entry> entries = new ArrayList<>();
        Stream.of(login(leveling), dailyXp(leveling), challengeSummary(leveling, challenges))
                .filter(line -> !line.isEmpty()).forEach(line -> entries.add(new Entry("", List.of(line))));
        for (int i = 0; i < challenges.size(); i++) {
            entries.add(challenge(challenges.get(i), i == 0));
        }
        return entries;
    }

    // Better-Leveling awards this XP on joining; the coin reward behind /daily is a separate claim.
    private static Line login(@Nullable JsonObject leveling) {
        String claimed = HubData.string(leveling, "claimed");
        OptionalDouble streak = HubData.number(leveling, "streak");
        return new Line(switch (claimed) {
            case "true" -> "Login XP earned";
            case "false" -> "Login XP pending";
            default -> "";
        }, claimed.equals("true") ? UiPalette.GREEN : UiPalette.MUTED,
                streak.isPresent() ? "Streak " + HubData.amount(streak.getAsDouble()) : "", UiPalette.MUTED);
    }

    private static Line dailyXp(@Nullable JsonObject leveling) {
        OptionalDouble xp = HubData.number(leveling, "dailyXp");
        if (xp.isEmpty()) {
            return new Line("", UiPalette.MUTED, "", UiPalette.MUTED);
        }
        double cap = HubData.number(leveling, "dailyCap").orElse(0);
        return new Line("Daily XP", UiPalette.TEXT, HubData.amount(xp.getAsDouble()) + (cap > 0 ? "/" + HubData.amount(cap) : ""),
                cap > 0 && xp.getAsDouble() >= cap ? UiPalette.GREEN : UiPalette.MUTED);
    }

    private static Line challengeSummary(@Nullable JsonObject leveling, List<JsonObject> challenges) {
        boolean paid = HubData.string(leveling, "bonusPaid").equals("true");
        double xp = HubData.number(leveling, "bonusXp").orElse(0);
        String bonus = paid ? "Bonus earned" : xp > 0 ? "Bonus +" + HubData.amount(xp) + " XP" : "";
        String done = challenges.isEmpty() ? "" : "Goals " + goals(challenges.stream().filter(HomeView::isDone)) + "/" + goals(challenges.stream());
        return new Line(done, UiPalette.TEXT, bonus, paid ? UiPalette.GREEN : UiPalette.MUTED);
    }

    // Only one of the bonus choices can be completed, so together they are one goal.
    private static long goals(Stream<JsonObject> challenges) {
        Map<Boolean, Long> byBonus = challenges.collect(Collectors.partitioningBy(
                challenge -> HubData.string(challenge, "bonus").equals("true"), Collectors.counting()));
        return byBonus.get(false) + Math.min(1, byBonus.get(true));
    }

    private static Entry challenge(JsonObject challenge, boolean detailed) {
        boolean done = isDone(challenge);
        boolean tracked = isTracked(challenge);
        double target = HubData.number(challenge, "target").orElse(0);
        double progress = Math.min(target, HubData.number(challenge, "progress").orElse(0));
        Line line = new Line(HubData.string(challenge, "title"), done ? UiPalette.GREEN : tracked ? UiPalette.CYAN : UiPalette.TEXT,
                done ? "Done" : target > 0 ? HubData.amount(progress) + "/" + HubData.amount(target) : "",
                done ? UiPalette.GREEN : UiPalette.MUTED);
        String icon = HubData.string(challenge, "icon");
        if (!detailed || done) {
            return new Entry(icon, List.of(line));
        }
        double xp = HubData.number(challenge, "xp").orElse(0);
        String reward = xp > 0 ? "+" + HubData.amount(xp) + " XP" : "";
        Line details = new Line(tracked ? reward.isEmpty() ? "Tracked" : reward + ", tracked" : reward, UiPalette.MUTED,
                reroll(challenge), UiPalette.MUTED);
        return new Entry(icon, details.isEmpty() ? List.of(line) : List.of(line, details));
    }

    private static String reroll(JsonObject challenge) {
        OptionalDouble price = HubData.number(challenge, "rerollPrice");
        if (price.isEmpty()) {
            return "";
        }
        if (price.getAsDouble() <= 0) {
            return "Free reroll";
        }
        // rerollPrice is in minor units, so only the label from the server is fit to show.
        String label = HubData.string(challenge, "rerollLabel");
        return label.isEmpty() ? "Paid reroll" : "Reroll: " + label;
    }

    private static int challengeOrder(JsonObject challenge) {
        return isDone(challenge) ? 2 : isTracked(challenge) ? 0 : 1;
    }

    private static boolean isTracked(JsonObject challenge) {
        return HubData.string(challenge, "tracked").equals("true");
    }

    private static boolean isDone(JsonObject challenge) {
        double target = HubData.number(challenge, "target").orElse(0);
        return target > 0 && HubData.number(challenge, "progress").orElse(0) >= target;
    }

    // The hero already names the running event, or the next one without a teleport, so this card adds only the rest.
    private static void events(BetterUiScreen s, @Nullable JsonObject events, boolean nextInHero, Rect area) {
        int x = area.x() + PAD;
        int y = area.y() + PAD;
        int inner = area.width() - 2 * PAD;
        boolean live = isLive(events);
        s.card(area.x(), area.y(), area.width(), area.height());
        s.text(live ? "Event standings" : "Events", x, y, inner, UiPalette.TEXT);
        if (live) {
            OptionalDouble score = HubData.number(events, "score");
            String points = score.isPresent() ? "Score: " + HubData.amount(score.getAsDouble()) : "No score yet";
            boolean reached = HubData.string(events, "reached").equals("true");
            HubContent.pair(s, points, UiPalette.TEXT, standing(s, events, inner - s.font().width(points) - TEXT_GAP),
                    reached ? UiPalette.GREEN : UiPalette.MUTED, x, y + LINE + 2, inner);
            leader(s, events, x, y + 2 * LINE + 2, inner);
        } else if (events == null || !nextInHero) {
            String next = HubContent.eventTime(events);
            s.text(events == null ? UNAVAILABLE : next.isEmpty() ? "No event is running" : next, x, y + LINE + 2, inner, UiPalette.MUTED);
        }
        column(s, eventActions(s, events, nextInHero), area);
    }

    /** The way to the player's own goal, without its unit on a narrow card; older servers only have a rank. */
    private static String standing(BetterUiScreen s, JsonObject events, int room) {
        OptionalDouble goal = HubData.number(events, "goal");
        if (goal.isEmpty()) {
            OptionalDouble rank = HubData.number(events, "rank");
            return rank.isPresent() ? "#" + (int) rank.getAsDouble() : "Unranked";
        }
        String count = HubData.amount(HubData.number(events, "progress").orElse(0)) + "/" + HubData.amount(goal.getAsDouble());
        String full = count + " " + HubData.string(events, "goalUnit");
        return s.font().width(full) <= room ? full : count;
    }

    static List<Action> eventActions(BetterUiScreen s, @Nullable JsonObject events, boolean nextInHero) {
        Action toggle = HubContent.toggleBossBar(events);
        Stream<Action> actions = isLive(events) ? Stream.of(HubContent.submitItem(events), toggle)
                : Stream.of(toggle, new Action("View events", events != null && !nextInHero, () -> s.select(Tab.EVENTS)));
        return actions.filter(Action::enabled).toList();
    }

    private static boolean isLive(@Nullable JsonObject events) {
        return !HubData.string(events, "title").isEmpty();
    }

    private static void leader(BetterUiScreen s, @Nullable JsonObject section, int x, int y, int width) {
        List<JsonObject> top = HubData.objects(section, "top");
        if (!top.isEmpty()) {
            HubContent.pair(s, "Top: " + HubData.string(top.getFirst(), "name"), UiPalette.MUTED,
                    HubData.string(top.getFirst(), "value"), UiPalette.MUTED, x, y, width);
        }
    }

    /** Null without a known level. */
    @Nullable
    static Goal goal(@Nullable JsonObject leveling) {
        OptionalDouble level = HubData.number(leveling, "level");
        OptionalDouble xp = HubData.number(leveling, "xp");
        if (level.isEmpty() || xp.isEmpty()) {
            return null;
        }
        String current = "Level " + HubData.amount(level.getAsDouble());
        String unlock = HubData.string(leveling, "nextUnlock");
        double needed = HubData.number(leveling, "needed").orElse(0);
        if (needed <= 0) {
            return new Goal(current, "Max level reached", "", 1, UiPalette.GREEN, unlock);
        }
        return new Goal(current, "Next: level " + HubData.amount(level.getAsDouble() + 1),
                HubData.amount(Math.max(0, needed - xp.getAsDouble())) + " XP to go",
                Math.clamp(xp.getAsDouble() / needed, 0.0, 1.0), UiPalette.CYAN, unlock);
    }

    // The level and its bar are on the stage, so this card only looks ahead.
    private static void progress(BetterUiScreen s, @Nullable JsonObject leveling, @Nullable Goal goal, Rect area) {
        int x = area.x() + PAD;
        int y = area.y() + PAD;
        int inner = area.width() - 2 * PAD;
        s.card(area.x(), area.y(), area.width(), area.height());
        if (goal == null) {
            s.text("Leveling", x, y, inner, UiPalette.TEXT);
            s.text(UNAVAILABLE, x, y + LINE + 2, inner, UiPalette.MUTED);
        } else {
            HubContent.pair(s, goal.next(), UiPalette.TEXT, goal.left(), UiPalette.MUTED, x, y, inner);
        }
        int top = row(s, List.of(new Action("Progress", true, () -> s.select(Tab.PROGRESS)), menu("Economy", Actions.Menu.ECONOMY_HUB)), area);
        int lineY = y + LINE + 2;
        if (goal != null && !goal.unlock().isEmpty() && lineY + LINE <= top) {
            s.text("Next unlock: " + goal.unlock(), x, lineY, inner, UiPalette.TEXT);
            lineY += LINE;
        }
        if (goal != null && lineY + LINE <= top) {
            leader(s, leveling, x, lineY, inner);
        }
    }

    private static Action menu(String label, Actions.Menu menu) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return new Action(label, connection != null && HubContent.canOpen(connection.getCommands().getRoot(), menu),
                () -> Network.action("menu", menu.id()));
    }

    // Both fill the bottom of the area and return where the buttons start.
    private static int column(BetterUiScreen s, List<Action> actions, Rect area) {
        int top = area.bottom() - PAD - actions.size() * (BUTTON + BUTTON_GAP) + BUTTON_GAP;
        for (int i = 0; i < actions.size(); i++) {
            button(s, actions.get(i), area.x() + PAD, top + i * (BUTTON + BUTTON_GAP), area.width() - 2 * PAD);
        }
        return top;
    }

    private static int row(BetterUiScreen s, List<Action> actions, Rect area) {
        int top = area.bottom() - PAD - BUTTON;
        int width = rowWidth(actions.size(), area);
        for (int i = 0; i < actions.size(); i++) {
            button(s, actions.get(i), area.x() + PAD + i * (width + BUTTON_GAP), top, width);
        }
        return top;
    }

    private static int rowWidth(int buttons, Rect area) {
        return (area.width() - 2 * PAD - BUTTON_GAP * (buttons - 1)) / buttons;
    }

    private static void button(BetterUiScreen s, Action action, int x, int y, int width) {
        s.button(action.label(), x, y, width, action.enabled(), action.run());
    }
}
