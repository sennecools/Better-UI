package com.senne.betterui;

import com.google.gson.JsonObject;
import com.senne.betterui.HubContent.Action;
import com.senne.betterui.HubLayout.Rect;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Composes Home: the player on their stage, next to what happens now, today's challenges and the road to the next unlocks. */
final class HomeView {
    static final int GAP = 10;
    static final int ROW_GAP = 6;
    static final int HEIGHT = 350;
    static final int TWO_COLUMNS = 465;
    static final int SIDE_BY_SIDE = 300;
    static final int HERO_HEIGHT = 115;
    static final int TODAY_HEIGHT = 115;
    static final int ROAD_HEIGHT = 108;
    static final int MIN_HERO_HEIGHT = 86;
    static final int MIN_TODAY_HEIGHT = 86;
    static final int MIN_ROAD_HEIGHT = 78;
    static final int MIN_HEIGHT = MIN_HERO_HEIGHT + MIN_TODAY_HEIGHT + MIN_ROAD_HEIGHT + 2 * ROW_GAP;
    static final int MIN_TOP_HEIGHT = 150;
    private static final int MAX_TOP_HEIGHT = 190;
    private static final int TWO_ROWS = MIN_HERO_HEIGHT + ROW_GAP + MIN_TODAY_HEIGHT;
    private static final int LOW_TODAY_HEIGHT = 102;
    private static final int LOW_ROAD_HEIGHT = 94;
    private static final int STACKED_STAGE_HEIGHT = 180;
    private static final int STACKED_HERO_HEIGHT = 120;
    private static final int STAGE_WIDTH = 216;

    private static final int PAD = 8;
    private static final int LARGE_PAD = 12;
    private static final int LARGE_CARD = 104;
    private static final int LINE = 11;
    private static final int ROW = 10;
    private static final int GLYPH = 8;
    private static final int ITEM = 16;
    private static final int BUTTON = Ui.Button.NORMAL.height;
    private static final int SPACE = 6;
    private static final int OVER_ITEM_Z = 200;
    private static final String UNAVAILABLE = "Not available on this server";

    private static final int BADGE = 30;
    private static final int BADGE_PAD = 3;
    private static final int LEVEL_BAR = 9;

    private static final int WIDE_BANNER = 300;
    private static final int HERO_BUTTON_WIDTH = 150;
    /** Dark enough for every color of text, also over a white block of a resource pack. */
    private static final int BACKING = MenuPainter.alpha(UiPalette.BACKDROP, 0xDC);
    private static final int RING = 30;
    private static final int SMALL_RING = 22;
    private static final int RING_LINE = 4;
    private static final int CAPTION_WIDTH = 66;
    private static final int LIVE_DOT = 5;
    private static final int SLOT = 26;
    private static final int SLOT_GAP = 4;
    private static final int MIN_SLOT = 18;
    private static final int TIP_WIDTH = 220;
    private static final String MOB_LIST = "variety_mob_bounty";
    private static final int PODIUM = 3;

    private static final int QUESTS = 3;
    private static final int QUEST_WIDTH = 84;
    private static final int QUEST_RING = 28;
    private static final int QUEST_LINE = 5;
    private static final int TWO_LINE_RING = 40;
    private static final int TURN_MILLIS = 2_000;
    private static final String ALL_DONE = "All done";
    private static final Pattern COUNTED = Pattern.compile("(\\S+) (\\d[\\d,]*) (.+)");

    private static final int STOPS = 4;
    private static final int STOP_WIDTH = 78;
    private static final int STOP_EDGE = 40;
    private static final int WIDE_STOP_EDGE = 56;
    private static final int STOP_BOX = 34;
    private static final int MIN_STOP_BOX = 20;
    private static final int ROAD_LINE = 4;
    private static final int LINK_HEIGHT = 14;
    private static final int FAR = 0x73;
    private static final Pattern UNLOCK = Pattern.compile("Level (\\d{1,9})(?:: (.+))?");

    // What one snapshot shows at one size, so a frame only draws it.
    @Nullable
    private static Page page;

    record Layout(Rect stage, Rect hero, Rect today, Rect road) {
        /** Shows everything at once where it fits; smaller screens keep the stage and hero in view and scroll to the rest. */
        static Layout of(int width, int viewportHeight) {
            if (width < SIDE_BY_SIDE) {
                return stacked(width);
            }
            if (width < TWO_COLUMNS || viewportHeight < TWO_ROWS) {
                return compact(width, viewportHeight);
            }
            int stageWidth = Math.min(STAGE_WIDTH, width / 3);
            int x = stageWidth + GAP;
            int column = width - x;
            if (viewportHeight < MIN_HEIGHT) {
                int hero = (viewportHeight - ROW_GAP) / 2;
                return new Layout(new Rect(0, 0, stageWidth, viewportHeight),
                        new Rect(x, 0, column, hero),
                        new Rect(x, hero + ROW_GAP, column, viewportHeight - ROW_GAP - hero),
                        new Rect(0, viewportHeight + ROW_GAP, width, LOW_ROAD_HEIGHT));
            }
            int height = Math.min(viewportHeight, HEIGHT);
            int missing = HEIGHT - height;
            int hero = HERO_HEIGHT - share(missing, HERO_HEIGHT - MIN_HERO_HEIGHT);
            int today = TODAY_HEIGHT - share(missing, TODAY_HEIGHT - MIN_TODAY_HEIGHT);
            int todayY = hero + ROW_GAP;
            int roadY = todayY + today + ROW_GAP;
            return new Layout(new Rect(0, 0, stageWidth, height),
                    new Rect(x, 0, column, hero),
                    new Rect(x, todayY, column, today),
                    new Rect(x, roadY, column, height - roadY));
        }

        private static Layout compact(int width, int viewportHeight) {
            int below = 2 * ROW_GAP + LOW_TODAY_HEIGHT + LOW_ROAD_HEIGHT;
            int top = viewportHeight - below >= MIN_TOP_HEIGHT ? viewportHeight - below
                    : Math.clamp(viewportHeight, MIN_TOP_HEIGHT, MAX_TOP_HEIGHT);
            int stageWidth = Math.min(STAGE_WIDTH, width * 2 / 5);
            int x = stageWidth + GAP;
            Rect today = new Rect(0, top + ROW_GAP, width, LOW_TODAY_HEIGHT);
            return new Layout(new Rect(0, 0, stageWidth, top), new Rect(x, 0, width - x, top), today,
                    new Rect(0, today.bottom() + ROW_GAP, width, LOW_ROAD_HEIGHT));
        }

        private static Layout stacked(int width) {
            Rect stage = new Rect(0, 0, width, STACKED_STAGE_HEIGHT);
            Rect hero = new Rect(0, stage.bottom() + ROW_GAP, width, STACKED_HERO_HEIGHT);
            Rect today = new Rect(0, hero.bottom() + ROW_GAP, width, LOW_TODAY_HEIGHT);
            return new Layout(stage, hero, today, new Rect(0, today.bottom() + ROW_GAP, width, LOW_ROAD_HEIGHT));
        }

        // Rounds up, so the road that takes the rest never drops below its minimum.
        private static int share(int missing, int room) {
            return Math.ceilDiv(missing * room, HEIGHT - MIN_HEIGHT);
        }

        int height() {
            return road.bottom();
        }
    }

    /** Where the parts of the hero stand: a wide one has its ring beside the title, a narrow one below it. */
    record Banner(Rect label, Rect title, Rect middle, Rect ring, Rect button) {
        static Banner of(Rect area) {
            boolean wide = area.width() >= WIDE_BANNER;
            boolean large = wide && area.height() >= LARGE_CARD;
            int pad = large ? LARGE_PAD : PAD;
            int x = area.x() + pad;
            int inner = area.width() - 2 * pad;
            int buttonHeight = (large ? Ui.Button.NORMAL : Ui.Button.SMALL).height;
            Rect button = new Rect(x, area.bottom() - pad - buttonHeight, Math.min(inner, HERO_BUTTON_WIDTH), buttonHeight);
            int ringHeight = 2 * (wide ? RING : SMALL_RING) + LINE;
            int ringWidth = Math.max(CAPTION_WIDTH, 2 * (wide ? RING : SMALL_RING));
            Rect label = new Rect(x, area.y() + pad, wide ? inner - ringWidth - GAP : inner, GLYPH);
            Rect title = new Rect(x, label.bottom() + 4, label.width(), large ? 16 : 12);
            int top = title.bottom() + (large ? SPACE : 4);
            Rect ring = new Rect(x + inner - ringWidth, wide ? area.y() + (area.height() - ringHeight) / 2 : top, ringWidth, ringHeight);
            return new Banner(label, title, new Rect(x, top, inner - ringWidth - GAP, button.y() - 4 - top), ring, button);
        }
    }

    enum Topic {
        LIVE, TELEPORT, UPCOMING, PROGRESS
    }

    record Note(ShopArt.Icon icon, String text, int color) {
    }

    record Hero(Topic topic, String label, String title, List<Note> notes, String action, boolean enabled,
                Consumer<BetterUiScreen> run) {
    }

    /** The needed XP is 0 at the highest level. */
    record Goal(double level, double xp, double needed) {
        boolean highest() {
            return needed <= 0;
        }

        double fraction() {
            return highest() ? 1 : Math.clamp(xp / needed, 0.0, 1.0);
        }

        String left() {
            return HubData.amount(Math.max(0, needed - xp)) + " XP";
        }
    }

    /** One picture in the hero: an item to bring, or an event that can come. */
    record Slot(String name, ItemStack picture, boolean done, List<String> tip) {
    }

    /** The titles go from long to short, and never repeat the number that the progress already has. */
    record Quest(String title, List<String> titles, List<ItemStack> pictures, double progress, double target, boolean tracked, boolean bonus,
                 List<String> tip) {
        boolean done() {
            return target > 0 && progress >= target;
        }

        double fraction() {
            return target > 0 ? progress / target : 0;
        }

        /** From long to short, and never rounded to a number that looks finished. */
        List<String> counts() {
            return done() ? List.of("Done") : target <= 0 ? List.of()
                    : List.of(reached() + "/" + needed(), HubData.amount(Math.ceil(target - Math.max(0, progress))) + " to go");
        }

        // Down for the progress and up for the target, so only a finished challenge has two equal numbers.
        private String reached() {
            return String.format(Locale.ROOT, "%,.0f", Math.floor(Math.max(0, progress)));
        }

        private String needed() {
            return String.format(Locale.ROOT, "%,.0f", Math.ceil(target));
        }

        List<String> facts() {
            return target <= 0 ? tip : Stream.concat(Stream.of(reached() + " of " + needed()), tip.stream()).toList();
        }
    }

    /** One picture on the road, of the first reward; the level is 0 when the server only sent a text. */
    record Stop(int level, List<String> rewards, boolean next, Optional<HubExtras.UnlockIcon> icon) {
        String place() {
            return level > 0 ? "Lv. " + HubData.amount(level) : "Next";
        }

        String label() {
            return (level > 0 ? "Level " + HubData.amount(level) : "Next unlock") + ": " + rewards.getFirst();
        }

        List<String> others() {
            return rewards.subList(1, rewards.size());
        }
    }

    private record Title(String text, float scale) {
    }

    private record Caption(List<String> lines, List<String> tip) {
        boolean cut() {
            return !tip.isEmpty();
        }
    }

    private record Page(JsonObject root, Font font, Layout layout, Banner banner, Scenery.Kind scenery, boolean ring, List<Slot> slots,
                        ItemStack picture, List<Note> standing, String told, Caption taskText, boolean pictured, List<Quest> quests, List<Caption> questTitles,
                        String goals, @Nullable Goal goal, List<Stop> road, List<Caption> stopTexts) {
    }

    private HomeView() {
    }

    /** Draws everything but the stage in content coordinates and returns the content height. */
    static int draw(BetterUiScreen s, JsonObject root, int width, int height) {
        Page shown = page(s.font(), root, Layout.of(width, height));
        Layout layout = shown.layout();
        try (Motion.Scope in = Motion.enter(s.graphics(), layout.hero(), 0)) {
            hero(s, shown, hero(root), layout.hero());
        }
        try (Motion.Scope in = Motion.enter(s.graphics(), layout.today(), 1)) {
            today(s, shown, layout.today());
        }
        List<Action> links = links(s);
        boolean linksInRoad;
        try (Motion.Scope in = Motion.enter(s.graphics(), layout.road(), 2)) {
            linksInRoad = road(s, shown, links, layout.road());
        }
        stageControls(s, shown.goal(), layout.stage());
        int bottom = layout.height();
        if (!linksInRoad) {
            for (Action link : links) {
                button(s, link, 0, bottom + ROW_GAP, width);
                bottom += ROW_GAP + BUTTON;
            }
        }
        return bottom;
    }

    /** Draws the stage in screen coordinates; call it before {@link #draw}, outside the scrolled pose. */
    static void stage(GuiGraphics g, JsonObject root, Rect viewport, int scroll, int mouseX, int mouseY) {
        Rect area = stageArea(viewport, scroll);
        if (area.bottom() > viewport.y()) {
            String trail = EquippedTrail.current(HubData.string(HubData.section(root, "leveling"), "trailParticle"));
            PlayerStage.render(g, area.x(), area.y(), area.width(), area.height(), mouseX, mouseY, nameTag(), trail, null);
        }
    }

    static Rect stageArea(Rect viewport, int scroll) {
        Rect stage = Layout.of(Math.max(HubLayout.MIN_CONTENT_WIDTH, viewport.width()), viewport.height()).stage();
        return new Rect(viewport.x() + stage.x(), viewport.y() - scroll + stage.y(), stage.width(), stage.height());
    }

    @Nullable
    private static PlayerStage.Tag nameTag() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        return tag(listed(), ClientUi.header().rankPrefix(), player.getGameProfile().getName());
    }

    /** The own name in the tab list, or null while the server sends none. */
    static @Nullable Component listed() {
        LocalPlayer player = Minecraft.getInstance().player;
        PlayerInfo info = player == null ? null : player.connection.getPlayerInfo(player.getUUID());
        return info == null ? null : info.getTabListDisplayName();
    }

    static PlayerStage.Tag tag(@Nullable Component listed, String rankPrefix, String username) {
        NamePlates.Plate plate = listed == null ? null : NamePlates.find(listed).orElse(null);
        return new PlayerStage.Tag(name(listed, rankPrefix, username), plate);
    }

    // Outside the wardrobe only the tab list name carries the level, title, badge, gradient and plate.
    static Component name(@Nullable Component listed, String rankPrefix, String username) {
        if (listed == null) {
            return ColoredText.parse(rankPrefix + username);
        }
        TabPlaytime playtime = TabPlaytime.of(listed);
        return playtime == null ? listed : playtime.name();
    }

    private static Page page(Font font, JsonObject root, Layout layout) {
        if (page == null || page.root() != root || page.font() != font || !page.layout().equals(layout)) {
            page = read(font, root, layout);
        }
        return page;
    }

    private static Page read(Font font, JsonObject root, Layout layout) {
        JsonObject events = HubData.section(root, "events");
        JsonObject leveling = HubData.section(root, "leveling");
        Banner banner = Banner.of(layout.hero());
        Topic topic = topic(root);
        boolean ring = topic == Topic.LIVE && lasts(events) > 0 && HubData.number(events, "remaining").isPresent();
        List<Slot> slots = topic == Topic.LIVE ? steps(events) : topic == Topic.UPCOMING ? types(events) : List.of();
        String task = topic == Topic.LIVE && slots.isEmpty() ? HubData.string(events, "task") : "";

        int room = banner.middle().width();
        int besidePicture = room - pictureRoom(banner.middle());
        List<Note> standing = topic == Topic.LIVE && slots.isEmpty() ? standing(font, events, room) : List.of();
        int taskRows = Math.max(1, (banner.middle().height() + ROW - GLYPH) / ROW);
        Caption beside = caption(font, List.of(task), besidePicture, taskRows);
        // The whole question or standing matters more than a picture next to it.
        boolean pictured = ring && slots.isEmpty()
                && (standing.isEmpty() ? !beside.cut() : standing.equals(standing(font, events, besidePicture)));
        Caption taskText = !standing.isEmpty() ? new Caption(List.of(), lines(font, task, TIP_WIDTH, Integer.MAX_VALUE))
                : pictured ? beside : caption(font, List.of(task), room, taskRows);
        String told = standing.isEmpty() ? task
                : standing(font, events, Integer.MAX_VALUE).stream().map(Note::text).collect(Collectors.joining(", "));

        List<Quest> quests = quests(leveling);
        int questRoom = layout.today().width() / Math.max(1, questColumns(layout.today(), quests.size())) - 2 * PAD;
        int questRows = questRing(layout.today(), 2) >= TWO_LINE_RING ? 2 : 1;
        Goal goal = goal(leveling);
        List<Stop> road = road(leveling, goal, (layout.road().width() - 2 * stopEdge(layout.road())) / STOP_WIDTH);
        int stopRoom = Math.min(2 * stopEdge(layout.road()), stopStep(layout.road(), road.size())) - PAD;
        return new Page(root, font, layout, banner, scenery(root, topic), ring, slots, picture(topic, events), standing, told, taskText, pictured,
                quests, quests.stream().limit(QUESTS).map(quest -> caption(font, quest.titles(), questRoom, questRows)).toList(), goals(quests),
                goal, road, road.stream().map(stop -> stopText(font, stop, stopRoom)).toList());
    }

    /** The first text that fits on one line, else the last one over more lines; only a text that is cut gets a tooltip. */
    private static Caption caption(Font font, List<String> longestFirst, int room, int rows) {
        for (String text : longestFirst) {
            if (font.width(text) <= room) {
                return new Caption(text.isEmpty() ? List.of() : List.of(text), List.of());
            }
        }
        List<String> all = lines(font, longestFirst.getLast(), room, Integer.MAX_VALUE);
        return all.size() <= rows ? new Caption(all, List.of())
                : new Caption(lines(font, longestFirst.getLast(), room, rows), lines(font, longestFirst.getFirst(), TIP_WIDTH, Integer.MAX_VALUE));
    }

    private static List<String> lines(Font font, String text, int room, int limit) {
        return DressRoom.wrap(font.getSplitter(), Component.literal(text), room, limit).stream().map(FormattedText::getString).toList();
    }

    private static void stageControls(BetterUiScreen s, @Nullable Goal goal, Rect stage) {
        int pad = stage.width() >= STAGE_WIDTH ? LARGE_PAD : PAD;
        int inner = stage.width() - 2 * pad;
        if (goal != null) {
            level(s, goal, new Rect(stage.x() + pad, stage.bottom() - PlayerStage.RESERVED, inner, BADGE));
        }
        button(s, menu(s, "Wardrobe", Actions.Menu.WARDROBE), stage.x() + pad, stage.bottom() - PAD - BUTTON, inner);
    }

    private static void level(BetterUiScreen s, Goal goal, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        String current = HubData.amount(goal.level());
        String following = HubData.amount(goal.level() + 1);
        if (s.pointed(area)) {
            ShopArt.panel(g, area, UiPalette.HOVER, 0);
        }
        Rect badge = new Rect(area.x(), area.y(), Math.max(BADGE, font.width(current) + 2 * BADGE_PAD), BADGE);
        ShopArt.badge(g, font, badge, current, true);
        int left = badge.right() + SPACE;
        int right = area.right();
        if (!goal.highest()) {
            int width = Math.max(BADGE, font.width(following) + 2 * BADGE_PAD);
            ShopArt.badge(g, font, new Rect(area.right() - width, area.y(), width, BADGE), following, false);
            right -= width + SPACE;
        }
        ShopArt.bar(g, new Rect(left, area.y() + SPACE, right - left, LEVEL_BAR), goal.fraction(), goal.highest() ? UiPalette.GREEN : UiPalette.CYAN);
        String below = ShopArt.fitting(font, goal.highest() ? List.of("Max level reached", "Max level", "Max") : List.of(goal.left() + " to go", goal.left()),
                right - left);
        ShopArt.text(g, font, below, left + (right - left - font.width(below)) / 2, area.y() + 19, 1, UiPalette.MUTED);
        s.hit(area, "Level " + current, goal.highest() ? List.of("Max level reached")
                : List.of(String.format(Locale.ROOT, "%,.0f/%,.0f XP", Math.floor(goal.xp()), Math.ceil(goal.needed())),
                        goal.left() + " to level " + following),
                () -> s.select(Tab.PROGRESS));
    }

    /** What deserves the most attention: a live event, else a random teleport, else the next event, else the levels. */
    private static Topic topic(JsonObject root) {
        JsonObject events = HubData.section(root, "events");
        return !HubData.string(events, "title").isEmpty() ? Topic.LIVE : destination(root).isPresent() ? Topic.TELEPORT
                : events != null ? Topic.UPCOMING : Topic.PROGRESS;
    }

    static Hero hero(JsonObject root) {
        JsonObject events = HubData.section(root, "events");
        OptionalDouble next = HubData.number(events, "next");
        String upcoming = next.isPresent() ? "Next event in " + HubData.duration(next.getAsDouble()) : "";
        return switch (topic(root)) {
            case LIVE -> new Hero(Topic.LIVE, "LIVE NOW", HubData.string(events, "title"), List.of(),
                    HubData.string(events, "canAnswer").equals("true") ? "Answer now" : "View event", true, s -> s.select(Tab.EVENTS));
            case TELEPORT -> teleport(root, upcoming);
            case UPCOMING -> new Hero(Topic.UPCOMING, "Events", upcoming.isEmpty() ? "No live event" : upcoming, List.of(),
                    "View events", true, s -> s.select(Tab.EVENTS));
            case PROGRESS -> new Hero(Topic.PROGRESS, "Progress", "Levels and leaderboards", List.of(), "View progress", true,
                    s -> s.select(Tab.PROGRESS));
        };
    }

    private static Hero teleport(JsonObject root, String upcoming) {
        JsonObject destination = destination(root).orElseThrow();
        String id = HubData.string(destination, "id");
        String name = HubData.string(destination, "name");
        JsonObject rtp = HubData.section(root, "rtp");
        double cooldown = HubData.number(rtp, "cooldown").orElse(0);
        boolean check = checksPrice(rtp);
        List<Note> notes = new ArrayList<>();
        notes.add(cooldown > 0 ? new Note(ShopArt.Icon.CLOCK, "Ready in " + HubData.duration(cooldown), UiPalette.ORANGE)
                : new Note(ShopArt.Icon.CHECK, "Ready", UiPalette.GREEN));
        if (!upcoming.isEmpty()) {
            notes.add(new Note(ShopArt.Icon.CLOCK, upcoming, UiPalette.TEXT));
        }
        return new Hero(Topic.TELEPORT, "Random teleport", "Explore " + (name.isEmpty() ? id : name), List.copyOf(notes),
                check ? "Check price" : "Teleport now", cooldown <= 0,
                check ? s -> s.action("menu", Actions.Menu.RTP_PICKER.id()) : s -> s.action("rtp", id));
    }

    /** Older servers send no price at all; when one is sent, only a zero is known to be free. */
    private static boolean checksPrice(JsonObject rtp) {
        return rtp.has("randomPrice") && HubExtras.whole(HubData.section(rtp, "randomPrice"), "amount").orElse(-1) != 0;
    }

    private static Optional<JsonObject> destination(JsonObject root) {
        return HubData.objects(HubData.section(root, "rtp"), "dimensions").stream()
                .filter(dimension -> !HubData.string(dimension, "id").isEmpty()).findFirst();
    }

    private static double lasts(@Nullable JsonObject events) {
        return HubData.number(events, "duration").orElse(0);
    }

    /** The points and place of the player while most points wins, in words that fit; what the server did not send is left out. */
    private static List<Note> standing(Font font, JsonObject events, int room) {
        if (!EventsView.ranking(events)) {
            return List.of();
        }
        List<Note> standing = new ArrayList<>();
        HubData.number(events, "score").ifPresent(points -> {
            String amount = HubData.amount(points);
            List<String> texts = points > 0 ? List.of(amount + (points == 1 ? " point" : " points"), amount) : List.of("No points yet", "0 points");
            standing.add(note(font, ShopArt.Icon.STAR, texts, UiPalette.TEXT, room));
        });
        int rank = (int) HubData.number(events, "rank").orElse(0);
        if (rank > 0) {
            String place = EventStage.ordinal(rank);
            standing.add(note(font, ShopArt.Icon.CROWN, List.of(place + " place", place), rank <= PODIUM ? UiPalette.GOLD : UiPalette.TEXT, room));
        }
        return List.copyOf(standing);
    }

    private static Note note(Font font, ShopArt.Icon icon, List<String> longestFirst, int color, int room) {
        return new Note(icon, ShopArt.fitting(font, longestFirst, room - ShopArt.chipWidth(font, icon, "")), color);
    }

    private static List<Slot> steps(@Nullable JsonObject events) {
        boolean mobs = HubData.string(events, "id").equals(MOB_LIST);
        return HubData.objects(events, "steps").stream().map(step -> {
            String name = HubData.string(step, "name");
            ItemStack sent = HubExtras.step(step).map(Pictures::subject).orElse(ItemStack.EMPTY);
            boolean done = HubData.string(step, "done").equals("true");
            return new Slot(name, sent.isEmpty() ? mobs ? Pictures.mob(name) : Pictures.item(name) : sent, done, List.of(name, done ? "Done" : "Still to do"));
        }).filter(step -> !step.name().isEmpty()).toList();
    }

    private static List<Slot> types(@Nullable JsonObject events) {
        return HubData.objects(events, "types").stream().map(type -> {
            String name = HubData.string(type, "name");
            String about = HubData.string(type, "about");
            return new Slot(name, Pictures.event(HubData.string(type, "id"), name), false, about.isEmpty() ? List.of(name) : List.of(name, about));
        }).filter(type -> !type.name().isEmpty()).toList();
    }

    private static ItemStack picture(Topic topic, @Nullable JsonObject events) {
        return switch (topic) {
            case LIVE -> Pictures.event(HubData.string(events, "id"), HubData.string(events, "title"));
            case TELEPORT -> Pictures.item("minecraft:ender_pearl");
            case UPCOMING -> Pictures.item("minecraft:firework_rocket");
            case PROGRESS -> Pictures.item("minecraft:experience_bottle");
        };
    }

    /** A teleport shows where it leads, everything else the dimension of the player. */
    private static Scenery.Kind scenery(JsonObject root, Topic topic) {
        if (topic == Topic.TELEPORT) {
            ResourceLocation id = destination(root).map(destination -> ResourceLocation.tryParse(HubData.string(destination, "id"))).orElse(null);
            return id == null ? Scenery.Kind.OTHER : Scenery.Kind.of(id);
        }
        return dimension();
    }

    private static Scenery.Kind dimension() {
        Minecraft client = Minecraft.getInstance();
        return client.level == null ? Scenery.Kind.OVERWORLD : Scenery.Kind.of(client.level.dimension().location());
    }

    private static void hero(BetterUiScreen s, Page shown, Hero hero, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Banner at = shown.banner();
        Rect label = at.label();
        Title title = title(font, hero.title(), at.title());
        List<Note> notes = notes(font, shown, hero);
        Rect backing = backing(font, shown, hero, title, notes);
        Rect picture = picture(at.ring());
        String time = HubContent.eventTime(HubData.section(shown.root(), "events"));
        boolean live = hero.topic() == Topic.LIVE;
        Rect ring = at.ring();
        int wider = shown.ring() ? 0 : Math.max(0, Math.ceilDiv(font.width(time) - ring.width(), 2));
        Rect timed = around(new Rect(ring.x() - wider, ring.y(), ring.width() + 2 * wider, ring.height()), area);
        Rect text = shown.slots().isEmpty() ? backing : new Rect(backing.x(), backing.y(),
                Math.max(backing.right(), at.middle().right()) - backing.x(), at.middle().bottom() - backing.y());
        Scenery.drawBanner(g, shown.scenery(), area, new Scenery.Over(text, live || shown.ring() ? timed : picture, at.button()));
        ShopArt.panel(g, backing, BACKING, 0);
        if (live) {
            ShopArt.panel(g, timed, BACKING, 0);
            g.fill(label.x(), label.y() + 1, label.x() + LIVE_DOT, label.y() + 1 + LIVE_DOT, UiPalette.RED);
            ShopArt.text(g, font, hero.label(), label.x() + LIVE_DOT + 4, label.y(), 1, UiPalette.RED);
        } else {
            ShopArt.text(g, font, hero.label(), label.x(), label.y(), 1, UiPalette.TEXT);
        }
        ShopArt.text(g, font, title.text(), at.title().x(), at.title().y() + (int) (at.title().height() - GLYPH * title.scale()) / 2, title.scale(), UiPalette.TEXT);
        List<String> tip = Stream.concat(Stream.of(hero.title()), hero.notes().stream().map(Note::text)).toList();
        press(s, at.button(), hero.enabled() ? ShopArt.Look.PRIMARY : ShopArt.Look.OFF, new Action(hero.action(), hero.enabled(), () -> hero.run().accept(s)), tip);
        if (shown.ring()) {
            timeRing(s, HubData.section(shown.root(), "events"), at.ring());
        } else {
            ShopArt.item(g, font, shown.picture(), picture.x(), picture.y(), (float) picture.width() / ITEM, 0, 0);
            if (live) {
                caption(g, font, time, at.ring());
            }
        }
        if (shown.slots().isEmpty()) {
            explain(s, shown, notes, at.middle());
        } else {
            slots(s, hero.topic(), shown.slots(), at.middle());
        }
    }

    private static Title title(Font font, String title, Rect room) {
        float scale = room.height() >= 2 * GLYPH ? ShopArt.scaleFor(font, title, room.width(), 2, 1.5F, 1) : ShopArt.scaleFor(font, title, room.width(), 1.5F, 1);
        return scale > 0 ? new Title(title, scale) : new Title(lines(font, title, room.width(), 1).getFirst(), 1);
    }

    /** What there is room for in the middle. */
    private static List<Note> notes(Font font, Page shown, Hero hero) {
        Rect middle = shown.banner().middle();
        int room = middle.width() - (shown.pictured() ? pictureRoom(middle) : 0);
        return (shown.standing().isEmpty() ? hero.notes() : shown.standing()).stream()
                .filter(note -> ShopArt.chipWidth(font, note.icon(), note.text()) <= room)
                .limit((middle.height() + ROW - GLYPH) / ROW).toList();
    }

    /** Only behind the words, so the rest of the landscape stays in view; slots have their own backing. */
    private static Rect backing(Font font, Page shown, Hero hero, Title title, List<Note> notes) {
        Banner at = shown.banner();
        int width = Math.max((hero.topic() == Topic.LIVE ? LIVE_DOT + 4 : 0) + font.width(hero.label()), Math.round(font.width(title.text()) * title.scale()));
        int bottom = at.title().bottom();
        if (shown.slots().isEmpty()) {
            List<String> task = shown.taskText().lines();
            int picture = shown.pictured() ? pictureRoom(at.middle()) : 0;
            int told = IntStream.concat(notes.stream().mapToInt(note -> ShopArt.chipWidth(font, note.icon(), note.text())),
                    task.stream().mapToInt(font::width)).max().orElse(0);
            int height = Math.max((notes.size() + task.size()) * ROW - (ROW - GLYPH), picture - SPACE);
            width = Math.max(width, picture + told);
            bottom = height > 0 ? at.middle().y() + height : bottom;
        }
        return around(new Rect(at.label().x(), at.label().y(), width, bottom - at.label().y()), shown.layout().hero());
    }

    /** With a small edge, which leaves the parts of a narrow hero apart. */
    private static Rect around(Rect part, Rect hero) {
        int edge = hero.width() >= WIDE_BANNER ? Ui.SMALL : Ui.TIGHT;
        return new Rect(part.x() - edge, part.y() - edge, part.width() + 2 * edge, part.height() + 2 * edge);
    }

    private static void timeRing(BetterUiScreen s, @Nullable JsonObject events, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        double left = HubData.number(events, "remaining").orElse(0);
        int radius = (area.height() - LINE) / 2;
        int room = 2 * (radius - RING_LINE) - 4;
        int x = area.x() + area.width() / 2;
        int y = area.y() + radius;
        ShopArt.ring(g, x, y, radius, RING_LINE, left / lasts(events), UiPalette.CYAN);
        String time = left < 3_600 ? clock(left) : HubData.duration(left);
        String shown = ShopArt.fitting(font, List.of(time, time.split(" ")[0]), room);
        ShopArt.text(g, font, shown, x - font.width(shown) / 2, y - GLYPH / 2, 1, UiPalette.TEXT);
        caption(g, font, "time left", area);
        s.hit(area, "Time left", List.of(HubContent.eventTime(events)), () -> s.select(Tab.EVENTS));
    }

    private static void caption(GuiGraphics g, Font font, String text, Rect ring) {
        ShopArt.text(g, font, text, ring.x() + (ring.width() - font.width(text)) / 2, ring.bottom() - GLYPH, 1, UiPalette.TEXT);
    }

    private static String clock(double value) {
        int seconds = (int) Math.max(0, Math.ceil(value));
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** Where the large picture stands in the room of the ring. */
    static Rect picture(Rect ring) {
        int size = ITEM * (ring.height() >= 2 * RING ? 3 : 2);
        return new Rect(ring.x() + (ring.width() - size) / 2, ring.y() + (ring.height() - size) / 2, size, size);
    }

    private static int pictureRoom(Rect area) {
        return Math.round(ITEM * pictureScale(area.height())) + SPACE;
    }

    private static float pictureScale(int room) {
        return room >= 2 * ITEM ? 2 : room >= 1.5F * ITEM ? 1.5F : 1;
    }

    /** What is known about the moment, above the task of an event; the standing of the player takes the place of the task. */
    private static void explain(BetterUiScreen s, Page shown, List<Note> notes, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        int x = area.x();
        int y = area.y();
        if (shown.pictured()) {
            ShopArt.item(g, font, shown.picture(), x, y, pictureScale(area.height()), 0, 0);
            x += pictureRoom(area);
        }
        for (Note note : notes) {
            ShopArt.chip(g, font, note.icon(), note.text(), x, y, note.color());
            y += ROW;
        }
        int top = shown.standing().isEmpty() ? y : area.y();
        for (String line : shown.taskText().lines()) {
            ShopArt.text(g, font, line, x, y, 1, UiPalette.TEXT);
            y += ROW;
        }
        if (y > top) {
            s.hit(new Rect(x, top, area.right() - x, y - top), shown.told(), shown.taskText().tip(), () -> s.select(Tab.EVENTS));
        }
    }

    /** As large as fits, in as few rows as possible; what is left over becomes a number. */
    private static void slots(BetterUiScreen s, Topic topic, List<Slot> slots, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        int rows = 1;
        while (slotSize(area, rows + 1) >= MIN_SLOT && rows * perRow(area, slotSize(area, rows)) < slots.size()) {
            rows++;
        }
        int size = slotSize(area, rows);
        int places = Math.max(1, perRow(area, size));
        int room = rows * places;
        int shown = slots.size() <= room ? slots.size() : room - 1;
        String kind = topic == Topic.LIVE ? "Step " : "Event ";
        for (int i = 0; i < shown; i++) {
            Slot slot = slots.get(i);
            Rect at = slotAt(area, size, places, i);
            ShopArt.panel(g, at, BACKING, slot.done() ? UiPalette.GREEN : 0);
            float scale = size - 2 >= 1.5F * ITEM ? 1.5F : 1;
            int inset = (size - Math.round(ITEM * scale)) / 2;
            if (slot.picture().isEmpty()) {
                ShopArt.text(g, font, "?", at.x() + (size - font.width("?")) / 2 + 1, at.y() + (size - GLYPH) / 2 + 1, 1, UiPalette.MUTED);
            }
            ShopArt.item(g, font, slot.picture(), at.x() + inset, at.y() + inset, scale, 0, 0);
            if (slot.done()) {
                Rect check = new Rect(at.right() - ShopArt.Icon.CHECK.width() - 3, at.bottom() - ShopArt.Icon.CHECK.height() - 3,
                        ShopArt.Icon.CHECK.width() + 2, ShopArt.Icon.CHECK.height() + 2);
                above(g, () -> {
                    ShopArt.panel(g, check, UiPalette.BACKDROP, 0);
                    ShopArt.icon(g, ShopArt.Icon.CHECK, check.x() + 1, check.y() + 1, 1, UiPalette.GREEN);
                });
            }
            s.hit(at, kind + (i + 1) + " of " + slots.size(), slot.tip(), () -> s.select(Tab.EVENTS));
        }
        if (shown < slots.size()) {
            String more = "+" + (slots.size() - shown);
            Rect at = slotAt(area, size, places, shown);
            ShopArt.panel(g, at, BACKING, 0);
            ShopArt.text(g, font, more, at.x() + (size - font.width(more)) / 2, at.y() + (size - GLYPH) / 2, 1, UiPalette.TEXT);
        }
    }

    private static int slotSize(Rect area, int rows) {
        return Math.min(SLOT, (area.height() + SLOT_GAP) / rows - SLOT_GAP);
    }

    private static int perRow(Rect area, int size) {
        return (area.width() + SLOT_GAP) / (size + SLOT_GAP);
    }

    private static Rect slotAt(Rect area, int size, int perRow, int index) {
        return new Rect(area.x() + index % perRow * (size + SLOT_GAP), area.y() + index / perRow * (size + SLOT_GAP), size, size);
    }

    private static void above(GuiGraphics g, Runnable drawing) {
        g.pose().pushPose();
        g.pose().translate(0, 0, OVER_ITEM_Z);
        drawing.run();
        g.pose().popPose();
    }

    private static int pad(Rect card) {
        return card.height() >= LARGE_CARD ? LARGE_PAD : PAD;
    }

    /** The dailies with the most useful one first, without closed ones; empty when the server only sends the level. */
    static List<Quest> quests(@Nullable JsonObject leveling) {
        List<Quest> sent = HubData.objects(leveling, "challenges").stream().map(HomeView::quest).toList();
        // The first finished bonus closes the other choices for the rest of the day.
        boolean closed = HubData.string(leveling, "bonusPaid").equals("true") || sent.stream().anyMatch(quest -> quest.bonus() && quest.done());
        return sent.stream().filter(quest -> !quest.title().isEmpty() && (quest.done() || !quest.bonus() || !closed))
                .sorted(Comparator.comparingInt(HomeView::challengeOrder)).toList();
    }

    private static Quest quest(JsonObject challenge) {
        String title = HubData.string(challenge, "title").lines().findFirst().orElse("").strip();
        double target = HubData.number(challenge, "target").orElse(0);
        double progress = HubData.number(challenge, "progress").orElse(0);
        double xp = HubData.number(challenge, "xp").orElse(0);
        boolean tracked = HubData.string(challenge, "tracked").equals("true");
        boolean bonus = HubData.string(challenge, "bonus").equals("true");
        List<ItemStack> sent = HubExtras.subjects(challenge).stream().map(Pictures::subject).filter(stack -> !stack.isEmpty()).toList();
        String reward = Stream.of(xp > 0 ? "+" + HubData.amount(xp) + " XP" : "", Ui.units(ShopArt.Icon.COIN, HubData.string(challenge, "coins")))
                .filter(part -> !part.isEmpty()).collect(Collectors.joining(", "));
        List<String> tip = Stream.of(reward, HubData.string(challenge, "difficulty"), bonus ? "Bonus" : "", tracked ? "Pinned" : "").filter(line -> !line.isEmpty()).toList();
        return new Quest(title, titles(title, target), sent.isEmpty() ? List.of(Pictures.challenge(title, HubData.string(challenge, "icon"))) : sent,
                progress, target, tracked, bonus, tip);
    }

    // "Craft 4 Enchanting Tables" with a target of 4 can lose its number, and then its verb.
    private static List<String> titles(String title, double target) {
        Matcher counted = COUNTED.matcher(title);
        if (!counted.matches() || !counted.group(2).replace(",", "").equals(String.format(Locale.ROOT, "%.0f", target))) {
            return List.of(title);
        }
        return List.of(counted.group(1) + " " + counted.group(3), counted.group(3));
    }

    private static int challengeOrder(Quest quest) {
        return quest.done() ? 2 : quest.tracked() ? 0 : 1;
    }

    /** Empty without challenges. */
    static String goals(List<Quest> quests) {
        long all = goals(quests.stream());
        long done = goals(quests.stream().filter(Quest::done));
        return all == 0 ? "" : done == all ? ALL_DONE : done + " of " + all + " done";
    }

    // Only one of the bonus choices can be completed, so together they are one goal.
    private static long goals(Stream<Quest> quests) {
        Map<Boolean, Long> byBonus = quests.collect(Collectors.partitioningBy(Quest::bonus, Collectors.counting()));
        return byBonus.get(false) + Math.min(1, byBonus.get(true));
    }

    private static int questColumns(Rect card, int quests) {
        return Math.min(quests, Math.clamp((card.width() - 2 * PAD) / QUEST_WIDTH, 1, QUESTS));
    }

    /** The diameter that leaves room for this many lines of title and the progress. */
    private static int questRing(Rect card, int titleRows) {
        int rest = pad(card) + GLYPH + SPACE + 3 + titleRows * ROW + GLYPH + PAD;
        return Math.min(2 * QUEST_RING, (card.height() - rest) / 2 * 2);
    }

    private static void today(BetterUiScreen s, Page shown, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        int pad = pad(area);
        int columns = questColumns(area, shown.quests().size());
        ShopArt.panel(g, area, UiPalette.RAISED, 0);
        int right = area.right() - pad;
        int more = shown.quests().size() - columns;
        if (more > 0) {
            String text = "+" + more + " more";
            right -= font.width(text);
            Rect link = new Rect(right - 3, area.y() + pad - 3, font.width(text) + 6, GLYPH + 6);
            ShopArt.text(g, font, text, right, area.y() + pad, 1, s.pointed(link) ? UiPalette.TEXT : UiPalette.CYAN);
            s.hit(link, more + (more == 1 ? " more challenge" : " more challenges"), List.of(), () -> s.select(Tab.TODAY));
            right -= GAP;
        }
        String title = shown.quests().isEmpty() ? "Today" : ShopArt.fitting(font, List.of("Your challenges today", "Challenges today", "Today"),
                right - area.x() - pad - font.width(shown.goals()) - GAP);
        ShopArt.text(g, font, title, area.x() + pad, area.y() + pad, 1, UiPalette.TEXT);
        ShopArt.text(g, font, shown.goals(), right - font.width(shown.goals()), area.y() + pad, 1,
                shown.goals().equals(ALL_DONE) ? UiPalette.GREEN : UiPalette.MUTED);
        if (columns == 0) {
            dailies(s, area);
            return;
        }
        int rows = shown.questTitles().stream().limit(columns).mapToInt(text -> text.lines().size()).max().orElse(1);
        int cell = (area.width() - PAD) / columns;
        for (int i = 0; i < columns; i++) {
            quest(s, shown.quests().get(i), shown.questTitles().get(i), questRing(area, Math.max(1, rows)) / 2,
                    new Rect(area.x() + PAD / 2 + i * cell, area.y() + pad + GLYPH + 2, cell, area.height() - pad - GLYPH - 5));
        }
    }

    private static void quest(BetterUiScreen s, Quest quest, Caption title, int radius, Rect cell) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        if (s.pointed(cell)) {
            ShopArt.panel(g, cell, UiPalette.HOVER, 0);
        }
        int x = cell.x() + cell.width() / 2;
        int y = cell.y() + 4 + radius;
        int color = quest.done() ? UiPalette.GREEN : UiPalette.CYAN;
        ShopArt.ring(g, x, y, radius, QUEST_LINE, quest.fraction(), color);
        float scale = radius - QUEST_LINE >= 1.2F * ITEM ? 2 : radius - QUEST_LINE >= 0.9F * ITEM ? 1.5F : 1;
        int half = Math.round(ITEM * scale / 2);
        int turn = ChatConfig.chatAnimations() ? (int) (Util.getMillis() / TURN_MILLIS % quest.pictures().size()) : 0;
        ShopArt.item(g, font, quest.pictures().get(turn), x - half, y - half, scale, 0, 0);
        if (quest.tracked()) {
            ShopArt.icon(g, ShopArt.Icon.PIN, x + radius, y - radius, 1, UiPalette.CYAN);
        }
        if (quest.bonus()) {
            ShopArt.icon(g, ShopArt.Icon.STAR, x - radius - ShopArt.Icon.STAR.width(), y - radius, 1, UiPalette.GOLD);
        }
        int lineY = y + radius + 3;
        for (String line : title.lines()) {
            ShopArt.text(g, font, line, x - font.width(line) / 2, lineY, 1, quest.done() ? UiPalette.GREEN : UiPalette.TEXT);
            lineY += ROW;
        }
        String count = ShopArt.fitting(font, quest.counts(), cell.width() - SPACE);
        if (quest.done()) {
            ShopArt.chip(g, font, ShopArt.Icon.CHECK, count, x - ShopArt.chipWidth(font, ShopArt.Icon.CHECK, count) / 2, lineY, UiPalette.GREEN);
        } else {
            ShopArt.text(g, font, count, x - font.width(count) / 2, lineY, 1, UiPalette.MUTED);
        }
        s.hit(cell, quest.title(), Stream.concat(title.tip().stream(), quest.facts().stream()).toList(), () -> s.select(Tab.TODAY));
    }

    /** Without daily values the card only leads to the menus that this server has. */
    private static void dailies(BetterUiScreen s, Rect area) {
        List<Daily> ways = Stream.of(new Daily("Today", "minecraft:clock", new Action("Today's overview", true, () -> s.select(Tab.TODAY))),
                new Daily("Challenges", "minecraft:writable_book", menu(s, "Daily Challenges", Actions.Menu.DAILIES)),
                new Daily("Reward", "minecraft:chest", menu(s, "Daily Reward", Actions.Menu.DAILY_REWARD)))
                .filter(way -> way.action().enabled()).toList();
        GuiGraphics g = s.graphics();
        Font font = s.font();
        int cellWidth = (area.width() - PAD) / ways.size();
        int top = area.y() + pad(area) + GLYPH + 2;
        for (int i = 0; i < ways.size(); i++) {
            Daily way = ways.get(i);
            Rect cell = new Rect(area.x() + PAD / 2 + i * cellWidth, top, cellWidth, area.bottom() - 3 - top);
            boolean pointed = s.pointed(cell);
            if (pointed) {
                ShopArt.panel(g, cell, UiPalette.HOVER, 0);
            }
            int x = cell.x() + cellWidth / 2;
            int y = cell.y() + (cell.height() - 2 * ITEM - SPACE - GLYPH) / 2;
            ShopArt.item(g, font, Pictures.item(way.picture()), x - ITEM, y, 2, 0, 0);
            String label = ShopArt.fitting(font, List.of(way.action().label(), way.name()), cellWidth - 2);
            ShopArt.text(g, font, label, x - font.width(label) / 2, y + 2 * ITEM + SPACE, 1, pointed ? UiPalette.TEXT : UiPalette.CYAN);
            s.hit(cell, way.action().label(), List.of(), way.action().run());
        }
    }

    private record Daily(String name, String picture, Action action) {
    }

    /** Null without a known level. */
    @Nullable
    static Goal goal(@Nullable JsonObject leveling) {
        OptionalDouble level = HubData.number(leveling, "level");
        OptionalDouble xp = HubData.number(leveling, "xp");
        return level.isEmpty() || xp.isEmpty() ? null
                : new Goal(level.getAsDouble(), xp.getAsDouble(), HubData.number(leveling, "needed").orElse(0));
    }

    /** A single place on the road shows its rewards one by one; empty when the server does not tell what is ahead. */
    static List<Stop> road(@Nullable JsonObject leveling, @Nullable Goal goal, int room) {
        List<HubExtras.Milestone> ahead = HubExtras.milestones(leveling).stream().filter(milestone -> !milestone.rewards().isEmpty()).toList();
        if (ahead.isEmpty()) {
            ahead = unlock(HubData.string(leveling, "nextUnlock")).stream().toList();
        }
        if (goal == null || ahead.isEmpty()) {
            return List.of();
        }
        int shown = Math.clamp(room, 1, STOPS);
        HubExtras.Milestone first = ahead.getFirst();
        List<Stop> stops = new ArrayList<>();
        if (ahead.size() == 1) {
            List<String> rewards = first.rewards();
            for (int i = 0; i < Math.min(shown, rewards.size()); i++) {
                stops.add(new Stop(first.level(), i == shown - 1 ? rewards.subList(i, rewards.size()) : List.of(rewards.get(i)), true,
                        i == 0 ? first.icon() : Optional.empty()));
            }
        } else {
            ahead.stream().limit(shown).forEach(milestone -> stops.add(new Stop(milestone.level(), milestone.rewards(),
                    milestone.level() == first.level(), milestone.icon())));
        }
        return List.copyOf(stops);
    }

    private static Optional<HubExtras.Milestone> unlock(String text) {
        Matcher known = UNLOCK.matcher(text);
        if (!known.matches()) {
            return text.isEmpty() ? Optional.empty() : Optional.of(new HubExtras.Milestone(0, List.of(text)));
        }
        return known.group(2) == null ? Optional.empty()
                : Optional.of(new HubExtras.Milestone(Integer.parseInt(known.group(1)), List.of(known.group(2).split(", "))));
    }

    /** From the side of the card to the middle of the first and the last stop. */
    private static int stopEdge(Rect card) {
        return Math.clamp(card.width() / 9, STOP_EDGE, WIDE_STOP_EDGE);
    }

    private static int stopStep(Rect card, int stops) {
        return (card.width() - 2 * stopEdge(card)) / Math.max(1, stops);
    }

    /** The first reward, and below it the second one or how many more there are. */
    private static Caption stopText(Font font, Stop stop, int room) {
        String first = stop.rewards().getFirst();
        List<String> others = stop.others();
        if (others.isEmpty()) {
            return caption(font, List.of(first), room, 2);
        }
        Caption name = caption(font, List.of(first), room, 1);
        String more = others.size() == 1 && font.width(others.getFirst()) <= room ? others.getFirst() : "+" + others.size() + " more";
        return new Caption(List.of(name.lines().getFirst(), more), name.cut() ? stop.rewards() : others);
    }

    /** Whether the links found a place in the header. */
    private static boolean road(BetterUiScreen s, Page shown, List<Action> links, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        Goal goal = shown.goal();
        int x = area.x() + pad(area);
        int y = area.y() + (area.height() >= LARGE_CARD ? GAP : PAD);
        ShopArt.panel(g, area, UiPalette.RAISED, 0);
        String title = goal == null ? "Levels" : !shown.road().isEmpty() ? "What you unlock next" : goal.highest() ? "Highest level reached" : "Your next level";
        ShopArt.text(g, font, title, x, y, 1, UiPalette.TEXT);
        int linksWidth = links.stream().mapToInt(link -> font.width(link.label()) + 2 * SPACE + SLOT_GAP).sum();
        boolean fits = font.width(title) + GAP + linksWidth <= area.right() - PAD - x;
        if (fits) {
            int left = area.right() - PAD - linksWidth + SLOT_GAP;
            for (Action link : links) {
                Rect at = new Rect(left, y - 3, font.width(link.label()) + 2 * SPACE, LINK_HEIGHT);
                press(s, at, ShopArt.Look.QUIET, link, List.of());
                left = at.right() + SLOT_GAP;
            }
        }
        if (goal == null) {
            Rect notice = new Rect(x, area.y() + (area.height() - GLYPH) / 2 + SPACE, font.width(UNAVAILABLE), GLYPH);
            ShopArt.text(g, font, UNAVAILABLE, notice.x(), notice.y(), 1, UiPalette.MUTED);
            s.hit(notice, title + ": " + UNAVAILABLE, List.of(), null);
        } else {
            stops(s, shown, goal, area);
        }
        return fits;
    }

    private static void stops(BetterUiScreen s, Page shown, Goal goal, Rect area) {
        GuiGraphics g = s.graphics();
        Font font = s.font();
        List<Stop> stops = shown.road();
        int textRows = shown.stopTexts().stream().mapToInt(text -> text.lines().size()).max().orElse(1);
        int around = PAD + LINE + GLYPH + 2 + 3 + (textRows - 1) * ROW + GLYPH + SPACE;
        int size = Math.clamp(area.height() - around, MIN_STOP_BOX, STOP_BOX);
        int top = area.y() + PAD + LINE + (area.height() - around - size) / 2;
        int edge = stopEdge(area);
        int start = area.x() + edge;
        int step = stopStep(area, stops.size());
        Rect line = new Rect(start, top + GLYPH + 2 + (size - ROAD_LINE) / 2, area.width() - 2 * edge, ROAD_LINE);
        ShopArt.bar(g, line, 0, UiPalette.CYAN);
        // The boxes cover the ends of each part, so only what is between them counts.
        int between = step - size;
        ShopArt.bar(g, new Rect(start + size / 2, line.y(), between, ROAD_LINE), towards(goal, stops), goal.highest() ? UiPalette.GREEN : UiPalette.CYAN);

        Rect you = stop(g, font, "Lv. " + HubData.amount(goal.level()), List.of("You"), start, top, size, UiPalette.CYAN, UiPalette.CYAN, UiPalette.TEXT);
        LocalPlayer player = Minecraft.getInstance().player;
        int face = size >= 28 ? 24 : 16;
        ShopArt.head(g, font, player == null ? "You" : player.getGameProfile().getName(), you.x() + (size - face) / 2, you.y() + (size - face) / 2, face);
        if (stops.isEmpty()) {
            String level = HubData.amount(goal.highest() ? goal.level() : goal.level() + 1);
            Rect box = stop(g, font, "Lv. " + level, List.of(goal.highest() ? "Max level" : "Next level"), start + step, top, size,
                    goal.highest() ? UiPalette.GREEN : UiPalette.CYAN, goal.highest() ? UiPalette.GREEN : UiPalette.BORDER, UiPalette.TEXT);
            icon(g, goal.highest() ? ShopArt.Icon.CROWN : ShopArt.Icon.XP, inside(box), goal.highest() ? UiPalette.GREEN : UiPalette.CYAN);
        }
        for (int i = 0; i < stops.size(); i++) {
            Stop stop = stops.get(i);
            Rect box = stop(g, font, stop.place(), shown.stopTexts().get(i).lines(), start + (i + 1) * step, top, size,
                    stop.next() ? UiPalette.GOLD : UiPalette.MUTED, stop.next() ? UiPalette.GOLD : UiPalette.BORDER, stop.next() ? UiPalette.TEXT : UiPalette.MUTED);
            prize(g, font, stop, box);
            int half = Math.min(edge, step / 2);
            Rect whole = new Rect(box.x() + size / 2 - half, top, 2 * half, area.bottom() - 2 - top);
            if (s.pointed(whole)) {
                ShopArt.panel(g, box, 0, UiPalette.CYAN);
            }
            s.hit(whole, stop.label(), shown.stopTexts().get(i).tip(), () -> s.select(Tab.PROGRESS));
        }
    }

    /** How far the player is from the current level to the first stop. */
    private static double towards(Goal goal, List<Stop> stops) {
        if (stops.isEmpty()) {
            return goal.fraction();
        }
        int level = stops.getFirst().level();
        return level <= 0 ? 0 : goal.fraction() / Math.max(1, level - goal.level());
    }

    private static Rect stop(GuiGraphics g, Font font, String place, List<String> text, int middle, int top, int size, int color, int outline, int textColor) {
        ShopArt.text(g, font, place, middle - font.width(place) / 2, top, 1, color);
        Rect box = new Rect(middle - size / 2, top + GLYPH + 2, size, size);
        ShopArt.panel(g, box, UiPalette.BACKDROP, outline);
        int y = box.bottom() + 3;
        for (String line : text) {
            ShopArt.text(g, font, line, middle - font.width(line) / 2, y, 1, textColor);
            y += ROW;
        }
        return box;
    }

    /** The first reward as the server describes it, else what its text tells, else a star; what is further away is dimmed. */
    private static void prize(GuiGraphics g, Font font, Stop stop, Rect box) {
        Rect inside = inside(box);
        if (stop.icon().filter(icon -> unlock(g, font, icon, inside)).isEmpty()) {
            reward(g, font, stop.rewards().getFirst(), inside);
        }
        if (!stop.next()) {
            g.fill(inside.x(), inside.y(), inside.right(), inside.bottom(), OVER_ITEM_Z, MenuPainter.alpha(UiPalette.BACKDROP, FAR));
        }
    }

    /** Whether this client can show the described reward. */
    private static boolean unlock(GuiGraphics g, Font font, HubExtras.UnlockIcon icon, Rect area) {
        return switch (icon.kind()) {
            case "COINS" -> {
                ShopArt.coins(g, area);
                yield true;
            }
            case "BADGE" -> badge(g, font, icon, area);
            case "TITLE" -> item(g, font, Pictures.item("minecraft:name_tag"), area);
            case "NAME_GRADIENT" -> item(g, font, Pictures.item("minecraft:magenta_dye"), area);
            case "JOIN_MESSAGE", "LEAVE_MESSAGE", "DEATH_MESSAGE" -> item(g, font, Pictures.item("minecraft:feather"), area);
            case "TRAIL" -> particle(g, icon, area) || item(g, font, Pictures.item("minecraft:glowstone_dust"), area);
            case "LEVEL_UP_EFFECT" -> particle(g, icon, area) || item(g, font, Pictures.item("minecraft:firework_rocket"), area);
            default -> false;
        };
    }

    // A color of 0 also means that the server sent none.
    private static boolean badge(GuiGraphics g, Font font, HubExtras.UnlockIcon icon, Rect area) {
        float scale = icon.text().isEmpty() ? 0 : ShopArt.scaleFor(font, icon.text(), area.width(), 2, 1.5F, 1, 0.75F, 0.5F);
        if (scale > 0) {
            int color = icon.color() == 0 ? UiPalette.TEXT : MenuPainter.alpha(icon.color(), 0xFF);
            ShopArt.text(g, font, icon.text(), area.x() + Math.round((area.width() - font.width(icon.text()) * scale) / 2),
                    area.y() + Math.round((area.height() - GLYPH * scale) / 2), scale, color);
        }
        return scale > 0;
    }

    private static boolean particle(GuiGraphics g, HubExtras.UnlockIcon icon, Rect area) {
        return GuiParticles.sample(g, icon.resourceId(), area.x(), area.y(), area.width(), area.height());
    }

    private static void reward(GuiGraphics g, Font font, String reward, Rect area) {
        List<Pictures.Reward> known = Pictures.rewards(reward);
        ShopArt.Icon icon = known.size() == 1 ? known.getFirst().icon() : null;
        ItemStack stack = known.size() == 1 ? known.getFirst().stack() : ItemStack.EMPTY;
        if (icon == ShopArt.Icon.COIN) {
            ShopArt.coins(g, area);
        } else if (icon != null) {
            icon(g, icon, area, UiPalette.CYAN);
        } else if (!item(g, font, stack.isEmpty() ? perk(reward) : stack, area)) {
            icon(g, ShopArt.Icon.STAR, area, UiPalette.GOLD);
        }
    }

    private static boolean item(GuiGraphics g, Font font, ItemStack stack, Rect area) {
        float scale = area.width() >= 1.5F * ITEM ? 1.5F : 1;
        int size = Math.round(ITEM * scale);
        ShopArt.item(g, font, stack, area.x() + (area.width() - size) / 2, area.y() + (area.height() - size) / 2, scale, 0, 0);
        return !stack.isEmpty();
    }

    // The server itself writes these perks, always in English.
    private static ItemStack perk(String reward) {
        return reward.endsWith(" claim chunks") ? Pictures.item("minecraft:grass_block")
                : reward.endsWith(" force-load chunks") ? Pictures.item("minecraft:ender_eye")
                : reward.endsWith(" homes") ? Pictures.item("minecraft:red_bed") : ItemStack.EMPTY;
    }

    private static Rect inside(Rect box) {
        return new Rect(box.x() + 2, box.y() + 2, box.width() - 4, box.height() - 4);
    }

    private static void icon(GuiGraphics g, ShopArt.Icon icon, Rect box, int color) {
        int scale = Math.max(1, box.width() / Math.max(icon.width(), icon.height()) - 1);
        ShopArt.icon(g, icon, box.x() + (box.width() - icon.width() * scale) / 2, box.y() + (box.height() - icon.height() * scale) / 2, scale, color);
    }

    /** The level and coins in the top bar lead there too, but a small window or an older server does not show them. */
    private static List<Action> links(BetterUiScreen s) {
        ModalShell.Nav bar = ModalShell.of(s.width, s.height).nav(s.font()::width);
        HeaderStats known = ClientUi.header();
        List<Action> links = new ArrayList<>();
        if (bar.level() == null || known.level().isEmpty()) {
            links.add(new Action("Progress", true, () -> s.select(Tab.PROGRESS)));
        }
        Action economy = menu(s, "Economy", Actions.Menu.ECONOMY_HUB);
        if (economy.enabled() && (bar.coins() == null || known.coins().isEmpty())) {
            links.add(economy);
        }
        return links;
    }

    private static Action menu(BetterUiScreen s, String label, Actions.Menu menu) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return new Action(label, connection != null && HubContent.canOpen(connection.getCommands().getRoot(), menu),
                HubContent.opener(s, menu));
    }

    private static void press(BetterUiScreen s, Rect area, ShopArt.Look look, Action action, List<String> tip) {
        Ui.button(s.graphics(), s.font(), area, null, List.of(action.label()), look, action.enabled() && s.pointed(area));
        // Without an action the reason can still be read and heard.
        s.hit(area, action.label(), tip, action.enabled() ? action.run() : null);
    }

    private static void button(BetterUiScreen s, Action action, int x, int y, int width) {
        s.button(action.label(), x, y, width, action.enabled(), action.run());
    }
}
